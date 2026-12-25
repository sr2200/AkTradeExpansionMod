package com.akf.tradeexpansion.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * AD-4: where a settlement could be founded. Candidates are the points between two markets the player knows (moved aside
 * when the middle is too close to them), a ring around each of those markets and the player's surroundings; the best ones
 * are near several known markets, not far from the player and on flat ground. Minecraft-independent.
 */
public final class SpotMath {
	/** Extra blocks beyond the least distance, so that snapping to the middle of a chunk keeps a spot allowed. */
	static final double MARGIN = 24;
	/** A spot is at least this much further away than the least distance. */
	static final double SLACK = 8;
	private static final int RING = 8;
	/** Two spots "between" markets: the way over the spot is at most this many times the direct way. */
	private static final double BETWEEN = 1.25;
	/** Ground this uneven (blocks between the highest and the lowest sample) is worth nothing. */
	private static final double ROUGH = 24;
	/** Markets of the same dimension taken into account for pairs, nearest to the player first. */
	private static final int MAX_MARKETS = 16;

	private SpotMath() {
	}

	/** A market: {@code known} to the player or not (an unknown one only rules spots out and is never named). */
	public record Place(long id, double x, double z, boolean known) {
	}

	/**
	 * A possible spot.
	 *
	 * @param distance from the player
	 * @param near     the known markets it links (nearest first, at most 2)
	 * @param between  it lies between the two markets of {@code near}
	 */
	public record Spot(int x, int z, double distance, List<Long> near, boolean between, double score) {
	}

	/** Blocks within which a spot counts as near a market. */
	public static double linkRadius(double minDistance) {
		return Math.max(768, minDistance * 3);
	}

	/** How far from the player spots are looked for. */
	public static double reach(double minDistance) {
		return Math.max(1536, minDistance * 3);
	}

	/** Every allowed spot around the player, best first, without looking at the ground. */
	public static List<Spot> candidates(Collection<Place> markets, double px, double pz, double minDistance) {
		double reach = reach(minDistance);
		double link = linkRadius(minDistance);
		double r = minDistance + MARGIN;
		List<Place> known = markets.stream().filter(Place::known)
				.filter(m -> DistanceModel.horizontalDistance(m.x(), m.z(), px, pz) <= reach + link)
				.sorted(Comparator.comparingDouble((Place m) -> DistanceModel.horizontalDistance(m.x(), m.z(), px, pz)).thenComparingLong(Place::id))
				.limit(MAX_MARKETS).toList();
		List<double[]> points = new ArrayList<>();
		for (int i = 0; i < known.size(); i++) {
			for (int j = i + 1; j < known.size(); j++) between(points, known.get(i), known.get(j), r, link);
		}
		for (Place m : known) ring(points, m.x(), m.z(), r);
		points.add(new double[] {px, pz});
		ring(points, px, pz, Math.max(r, 128));

		List<Spot> spots = new ArrayList<>();
		java.util.Set<Long> seen = new java.util.HashSet<>();
		for (double[] p : points) {
			int x = snap(p[0]), z = snap(p[1]);
			if (!seen.add(((long) x << 32) ^ (z & 0xFFFFFFFFL))) continue;
			double distance = DistanceModel.horizontalDistance(x, z, px, pz);
			if (distance > reach) continue;
			if (markets.stream().anyMatch(m -> DistanceModel.horizontalDistance(m.x(), m.z(), x, z) < minDistance + SLACK)) continue;
			spots.add(spot(known, x, z, distance, minDistance, link, reach));
		}
		spots.sort(Comparator.comparingDouble(Spot::score).reversed().thenComparingDouble(Spot::distance).thenComparingInt(Spot::x).thenComparingInt(Spot::z));
		return spots;
	}

	/** The middle of two markets, or the two points beside it that are {@code r} away from both. */
	private static void between(List<double[]> points, Place a, Place b, double r, double link) {
		double d = DistanceModel.horizontalDistance(a.x(), a.z(), b.x(), b.z());
		if (d <= 0 || d > 2 * link) return;
		double mx = (a.x() + b.x()) / 2, mz = (a.z() + b.z()) / 2;
		double aside = r * r - d * d / 4;
		if (aside <= 0) {
			points.add(new double[] {mx, mz});
			return;
		}
		double h = Math.sqrt(aside);
		double nx = -(b.z() - a.z()) / d, nz = (b.x() - a.x()) / d;
		points.add(new double[] {mx + nx * h, mz + nz * h});
		points.add(new double[] {mx - nx * h, mz - nz * h});
	}

	private static void ring(List<double[]> points, double x, double z, double r) {
		for (int i = 0; i < RING; i++) {
			double angle = 2 * Math.PI * i / RING;
			points.add(new double[] {x + r * Math.cos(angle), z + r * Math.sin(angle)});
		}
	}

	/** The middle of the chunk. */
	private static int snap(double v) {
		return Math.floorDiv((int) Math.floor(v), 16) * 16 + 8;
	}

	private static Spot spot(List<Place> known, int x, int z, double distance, double minDistance, double link, double reach) {
		List<Place> near = known.stream()
				.filter(m -> DistanceModel.horizontalDistance(m.x(), m.z(), x, z) <= link)
				.sorted(Comparator.comparingDouble((Place m) -> DistanceModel.horizontalDistance(m.x(), m.z(), x, z)).thenComparingLong(Place::id))
				.limit(2).toList();
		double score = -0.5 * distance / reach; // light, so that the middle of two markets beats a place a little nearer
		// 1 for a market right at the least distance, 0.3 at the link radius: a second market is worth more than a nearer one.
		// Squared, so that the middle of two markets is worth more than a place close to one of them.
		for (Place m : near) {
			double d = DistanceModel.horizontalDistance(m.x(), m.z(), x, z);
			double t = Math.clamp((d - minDistance) / Math.max(1, link - minDistance), 0, 1);
			score += 1 - 0.7 * t * t;
		}
		boolean between = near.size() == 2 && DistanceModel.horizontalDistance(near.get(0).x(), near.get(0).z(), x, z)
				+ DistanceModel.horizontalDistance(near.get(1).x(), near.get(1).z(), x, z)
				<= BETWEEN * DistanceModel.horizontalDistance(near.get(0).x(), near.get(0).z(), near.get(1).x(), near.get(1).z());
		return new Spot(x, z, distance, near.stream().map(Place::id).toList(), between, score);
	}

	/**
	 * The {@code count} best spots, at least {@code spacing} apart.
	 *
	 * @param ground how good the ground is (0..0.5, see {@link #ground}), negative = cannot be built on. Asked for the
	 *               first {@code samples} spots at most, as it is slow
	 */
	public static List<Spot> pick(List<Spot> candidates, int count, double spacing, int samples, ToDoubleFunction<Spot> ground) {
		List<Spot> usable = new ArrayList<>();
		for (Spot s : candidates.subList(0, Math.min(samples, candidates.size()))) {
			double g = ground.applyAsDouble(s);
			if (g >= 0) usable.add(new Spot(s.x(), s.z(), s.distance(), s.near(), s.between(), s.score() + g));
		}
		usable.sort(Comparator.comparingDouble(Spot::score).reversed()); // stable: equal ones keep their order
		List<Spot> picked = new ArrayList<>();
		for (Spot s : usable) {
			if (picked.size() >= count) break;
			if (picked.stream().allMatch(p -> DistanceModel.horizontalDistance(p.x(), p.z(), s.x(), s.z()) >= spacing)) picked.add(s);
		}
		return picked;
	}

	/**
	 * How good the ground is, from the heights of the solid ground at the spot (first) and around it: 0.5 flat .. 0 rough,
	 * -1 when the spot itself or two of the others are under water.
	 */
	public static double ground(int[] heights, int seaLevel) {
		int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE, wet = 0;
		for (int h : heights) {
			min = Math.min(min, h);
			max = Math.max(max, h);
			if (h < seaLevel) wet++;
		}
		if (heights[0] < seaLevel || wet >= 2) return -1;
		return 0.5 * Math.clamp(1 - (max - min) / ROUGH, 0, 1);
	}
}
