package com.akf.tradeexpansion.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * AB-21 (v1.65): what an appraiser pays for antiques: one of every kind of an age together (a set) brings more than the
 * same antiques one by one. Minecraft-independent.
 */
public final class AntiqueMath {
	private AntiqueMath() {
	}

	/**
	 * One antique.
	 *
	 * @param source where it comes from (the inventory slot)
	 * @param age    the age it is from
	 * @param kind   which antique of its age, from 0
	 * @param value  what it is worth alone (copper, not rounded)
	 */
	public record Piece(int source, int age, int kind, double value) {
	}

	/** What is bought: the pieces, how many sets they make and the total price. */
	public record Deal(List<Piece> pieces, int sets, long price) {
		public static final Deal NONE = new Deal(List.of(), 0, 0);
	}

	/**
	 * Picks at most {@code limit} of {@code pieces}: whole sets first (the most valuable first), then the most valuable
	 * single pieces. A piece of a set brings its value × {@code setMultiplier}; each piece is rounded down.
	 *
	 * @param kinds how many kinds make a set
	 */
	public static Deal deal(List<Piece> pieces, int kinds, double setMultiplier, int limit) {
		if (limit <= 0) return Deal.NONE;
		Comparator<Piece> best = Comparator.comparingDouble(Piece::value).reversed().thenComparingInt(Piece::source);
		List<Piece> singles = new ArrayList<>(pieces.stream().filter(p -> p.value() >= 1).sorted(best).toList());
		List<Piece> taken = new ArrayList<>();
		int sets = 0;
		long price = 0;
		List<List<Piece>> found = kinds > 1 ? sets(singles, kinds) : List.of();
		for (List<Piece> set : found) {
			if (taken.size() + kinds > limit) break;
			sets++;
			for (Piece p : set) {
				taken.add(p);
				singles.remove(p);
				price += round(p.value() * Math.max(1.0, setMultiplier));
			}
		}
		for (Piece p : singles) {
			if (taken.size() >= limit) break;
			taken.add(p);
			price += round(p.value());
		}
		return new Deal(List.copyOf(taken), sets, price);
	}

	/** Every set in {@code sorted} (best pieces first), the most valuable set first. */
	private static List<List<Piece>> sets(List<Piece> sorted, int kinds) {
		Map<Integer, List<List<Piece>>> ages = new TreeMap<>();
		for (Piece p : sorted) {
			if (p.kind() < 0 || p.kind() >= kinds) continue;
			ages.computeIfAbsent(p.age(), a -> {
				List<List<Piece>> lists = new ArrayList<>();
				for (int k = 0; k < kinds; k++) lists.add(new ArrayList<>());
				return lists;
			}).get(p.kind()).add(p);
		}
		List<List<Piece>> sets = new ArrayList<>();
		for (List<List<Piece>> byKind : ages.values()) {
			int count = byKind.stream().mapToInt(List::size).min().orElse(0);
			for (int i = 0; i < count; i++) {
				List<Piece> set = new ArrayList<>();
				for (List<Piece> kind : byKind) set.add(kind.get(i));
				sets.add(set);
			}
		}
		sets.sort(Comparator.comparingDouble((List<Piece> set) -> set.stream().mapToDouble(Piece::value).sum()).reversed());
		return sets;
	}

	private static long round(double value) {
		return (long) Math.floor(value + 1e-9);
	}
}
