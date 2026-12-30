package com.akf.tradeexpansion.core;

import java.util.List;
import java.util.Map;

/**
 * AC-1: what the village's villagers make. Each profession brings in some goods: the restock r of those goods grows with
 * the levels (novice 1 .. master 5) of the villagers of that profession, up to a cap.
 */
public final class VillageWorkMath {
	/** Profession (the path of its id) → goods ids it brings in. Goods missing from the catalog are ignored. */
	public static final Map<String, List<String>> GOODS = Map.ofEntries(
			Map.entry("farmer", List.of("wheat", "bread", "carrot", "potato", "beetroot", "pumpkin", "melon_slice", "apple", "pumpkin_pie", "sugar_cane")),
			Map.entry("butcher", List.of("beef", "porkchop", "chicken", "mutton", "rabbit")),
			Map.entry("fisherman", List.of("cod", "salmon")),
			Map.entry("shepherd", List.of("white_wool", "white_bed", "dyed_cloth", "shears")),
			Map.entry("leatherworker", List.of("leather", "rabbit_hide", "fur", "saddle")),
			Map.entry("armorer", List.of("iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots", "shield")),
			Map.entry("weaponsmith", List.of("iron_sword", "iron_axe")),
			Map.entry("toolsmith", List.of("iron_pickaxe", "iron_shovel", "iron_axe", "bucket")),
			Map.entry("fletcher", List.of("bow", "arrow", "flint", "feather", "string")),
			Map.entry("librarian", List.of("book")),
			Map.entry("cartographer", List.of("glass")),
			Map.entry("cleric", List.of("redstone", "lapis_lazuli", "glowstone_dust", "rotten_flesh")),
			Map.entry("mason", List.of("clay_ball", "cobblestone", "sandstone")));

	/** AC-2 (v1.48): the village's trait is the family of professions doing the most work (at least {@link #TRAIT_MIN_WORK}). */
	public static final Map<String, List<String>> TRAITS = Map.of(
			"farm", List.of("farmer", "butcher"),
			"fishing", List.of("fisherman"),
			"smith", List.of("armorer", "weaponsmith", "toolsmith"),
			"pasture", List.of("shepherd", "leatherworker"),
			"learning", List.of("librarian", "cartographer", "cleric"),
			"craft", List.of("mason", "fletcher"));
	/** AC-2: the least work (sum of levels) a family needs to become the village's trait. */
	public static final int TRAIT_MIN_WORK = 6;
	/** AC-2: villagers of this level or higher (expert, master) bring extra goods. */
	public static final int SKILLED_LEVEL = 4;
	/** AC-3 (v1.50): what one villager buys from the market's stock per day (goods id path → items). */
	public static final Map<String, Double> NEEDS = Map.ofEntries(
			Map.entry("bread", 0.2), Map.entry("potato", 0.1), Map.entry("carrot", 0.1), Map.entry("beetroot", 0.05),
			Map.entry("apple", 0.05), Map.entry("beef", 0.05), Map.entry("porkchop", 0.05), Map.entry("chicken", 0.05),
			Map.entry("mutton", 0.05), Map.entry("cod", 0.05), Map.entry("salmon", 0.05), Map.entry("torch", 0.1),
			Map.entry("white_wool", 0.02), Map.entry("leather", 0.02), Map.entry("book", 0.01));
	/** AC-3: villagers never slow the restock below this share of r. */
	public static final double MIN_RESTOCK_SHARE = 0.25;
	private static final List<String> TRAIT_ORDER = List.of("farm", "fishing", "smith", "pasture", "learning", "craft");

	private VillageWorkMath() {
	}

	/** AC-2: the trait of a village with {@code levels}, or "" (the first in a fixed order wins a tie). */
	public static String trait(Map<String, Integer> levels) {
		String best = "";
		int bestWork = TRAIT_MIN_WORK - 1;
		for (String trait : TRAIT_ORDER) {
			int work = 0;
			for (String profession : TRAITS.get(trait)) work += Math.max(0, levels.getOrDefault(profession, 0));
			if (work > bestWork) {
				best = trait;
				bestWork = work;
			}
		}
		return best;
	}

	/** AC-2: multiplier of B: {@code 1 − min(work × perLevel, max)} (never below 0.1). */
	public static double priceMultiplier(int work, double perLevel, double max) {
		if (work <= 0 || perLevel <= 0 || max <= 0) return 1.0;
		return Math.max(0.1, 1.0 - Math.min(work * perLevel, max));
	}

	/** AC-2: extra goods the skilled villagers bring: one each, at most {@code max}. */
	public static int extraGoods(Map<String, Integer> skilled, int max) {
		int sum = 0;
		for (Map.Entry<String, Integer> e : skilled.entrySet()) {
			if (GOODS.containsKey(e.getKey())) sum += Math.max(0, e.getValue());
		}
		return Math.max(0, Math.min(sum, max));
	}

	/** Sum of the levels of the professions that bring in {@code goodsPath} (the path of the goods id). */
	public static int work(Map<String, Integer> levels, String goodsPath) {
		int sum = 0;
		for (Map.Entry<String, Integer> e : levels.entrySet()) {
			List<String> goods = GOODS.get(e.getKey());
			if (goods != null && goods.contains(goodsPath)) sum += Math.max(0, e.getValue());
		}
		return sum;
	}

	/** Multiplier of the restock r: {@code 1 + min(work × perLevel, max)}. */
	public static double restockMultiplier(int work, double perLevel, double max) {
		if (work <= 0 || perLevel <= 0 || max <= 0) return 1.0;
		return 1.0 + Math.min(work * perLevel, max);
	}

	/** AC-3: items of {@code goodsPath} the village buys per day: villagers × need × scale (0 if not needed). */
	public static double shoppingPerDay(int villagers, String goodsPath, double scale) {
		Double need = NEEDS.get(goodsPath);
		if (need == null || villagers <= 0 || scale <= 0) return 0.0;
		return villagers * need * scale;
	}

	/**
	 * AC-3: multiplier of B for buying {@code perDay} items a day. Buying steadily holds the pressure at
	 * X = −b × H / ln 2, so the price settles at B × exp(b × H / (ln 2 × τ)); that factor is put into B instead, which keeps
	 * the lazy recovery and the client's preview unchanged. At most {@code 1 + max}.
	 */
	public static double shoppingPriceMultiplier(double perDay, double halfLifeDays, double elasticity, double max) {
		if (perDay <= 0 || halfLifeDays <= 0 || elasticity <= 0 || max <= 0) return 1.0;
		return Math.min(Math.exp(perDay * halfLifeDays / (Math.log(2) * elasticity)), 1.0 + max);
	}

	/** AC-3: restock r once the village buys {@code perDay}: {@code max(r × MIN_RESTOCK_SHARE, r − b)}. */
	public static double shoppingRestock(double restock, double perDay) {
		if (perDay <= 0) return restock;
		return Math.max(restock * MIN_RESTOCK_SHARE, restock - perDay);
	}

	/** AC-4 (v1.51): days of carts a market makes up for when it was not touched for a while. */
	public static final int TRANSPORT_CATCH_UP_DAYS = 3;
	/** AC-4: how many of the nearest markets the carts take turns with. */
	public static final int TRANSPORT_PARTNERS = 3;

	/** AC-4: items the village's carts carry per day: {@code min(villagers × perVillager, max)}, rounded down. */
	public static int transportCapacity(int villagers, double perVillager, int max) {
		if (villagers <= 0 || perVillager <= 0 || max <= 0) return 0;
		return (int) Math.min(max, Math.floor(villagers * perVillager + 1e-9));
	}

	/** AC-4: one load the carts could take: {@code amount} whole items of candidate {@code index}. */
	public record Load(int index, int amount) {
	}

	/**
	 * AC-4: shares {@code capacity} among the loads, largest first (ties by index), each taking what is left.
	 *
	 * @return the loads taken, with the amounts carried
	 */
	public static List<Load> plan(List<Load> wanted, int capacity) {
		List<Load> sorted = new java.util.ArrayList<>(wanted);
		sorted.sort(java.util.Comparator.comparingInt(Load::amount).reversed().thenComparingInt(Load::index));
		List<Load> taken = new java.util.ArrayList<>();
		int left = capacity;
		for (Load l : sorted) {
			if (left <= 0) break;
			int q = Math.min(l.amount(), left);
			if (q <= 0) continue;
			taken.add(new Load(l.index(), q));
			left -= q;
		}
		return taken;
	}

	/** AC-4: which of the {@code count} nearest markets the carts go to on {@code day} (they take turns). */
	public static int partnerIndex(long day, long marketId, int count) {
		if (count <= 0) return -1;
		return (int) Math.floorMod(day + marketId, (long) Math.min(count, TRANSPORT_PARTNERS));
	}

	/** Chance that a good is passed over when shortages are chosen: {@code 1 − 1 / multiplier} (×2 → half as often). */
	public static double shortageSkipChance(double multiplier) {
		return multiplier <= 1.0 ? 0.0 : 1.0 - 1.0 / multiplier;
	}

	/** K (v2.08): as {@link #shortageSkipChance(double)}, for a good picked only {@code weight} (0..1) as often as the others. */
	public static double shortageSkipChance(double multiplier, double weight) {
		return 1.0 - (1.0 - shortageSkipChance(multiplier)) * Math.clamp(weight, 0.0, 1.0);
	}
}
