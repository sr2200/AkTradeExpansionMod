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

	/** Chance that a good is passed over when shortages are chosen: {@code 1 − 1 / multiplier} (×2 → half as often). */
	public static double shortageSkipChance(double multiplier) {
		return multiplier <= 1.0 ? 0.0 : 1.0 - 1.0 / multiplier;
	}
}
