package com.akf.tradeexpansion.loot;

import com.akf.tradeexpansion.registry.ModItems;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;

/**
 * Antiques in ruins (design AB-15, v1.45). Like the ancient coins (AB-9): chests get one at a chance, suspicious sand
 * and gravel give one instead of their item at a chance (unless an ancient coin already took the place). The chances
 * are those below × {@code adventure.antiques}, read when the loot is rolled.
 */
public final class Antiques {
	/** One antique a table may give, at the roll's chance. */
	public record Find(Item item, AncientCoins.Roll roll) {
	}

	private static Find find(Item item, double chance, boolean replace) {
		return new Find(item, new AncientCoins.Roll(chance, 1, 1, replace));
	}

	/** Loot table path (namespace minecraft) to the antiques it may give; v1.65 (AB-21): the other two of the age at half the chance. */
	public static final Map<String, List<Find>> TABLES = Map.ofEntries(
			Map.entry("chests/desert_pyramid", List.of(find(ModItems.ANTIQUE_GOBLET, 0.12, false), find(ModItems.ANTIQUE_SCARAB, 0.06, false), find(ModItems.ANTIQUE_TABLET, 0.06, false))),
			Map.entry("archaeology/desert_pyramid", List.of(find(ModItems.ANTIQUE_GOBLET, 0.06, true), find(ModItems.ANTIQUE_SCARAB, 0.03, true), find(ModItems.ANTIQUE_TABLET, 0.03, true))),
			Map.entry("archaeology/desert_well", List.of(find(ModItems.ANTIQUE_GOBLET, 0.06, true), find(ModItems.ANTIQUE_SCARAB, 0.03, true), find(ModItems.ANTIQUE_TABLET, 0.03, true))),
			Map.entry("chests/shipwreck_treasure", List.of(find(ModItems.ANTIQUE_NECKLACE, 0.12, false), find(ModItems.ANTIQUE_CONCH, 0.06, false), find(ModItems.ANTIQUE_COMPASS, 0.06, false))),
			Map.entry("chests/underwater_ruin_big", List.of(find(ModItems.ANTIQUE_NECKLACE, 0.12, false), find(ModItems.ANTIQUE_CONCH, 0.06, false), find(ModItems.ANTIQUE_COMPASS, 0.06, false))),
			Map.entry("archaeology/ocean_ruin_cold", List.of(find(ModItems.ANTIQUE_NECKLACE, 0.06, true), find(ModItems.ANTIQUE_CONCH, 0.03, true), find(ModItems.ANTIQUE_COMPASS, 0.03, true))),
			Map.entry("archaeology/ocean_ruin_warm", List.of(find(ModItems.ANTIQUE_NECKLACE, 0.06, true), find(ModItems.ANTIQUE_CONCH, 0.03, true), find(ModItems.ANTIQUE_COMPASS, 0.03, true))),
			Map.entry("chests/jungle_temple", List.of(find(ModItems.ANTIQUE_FIGURINE, 0.12, false), find(ModItems.ANTIQUE_BELL, 0.06, false), find(ModItems.ANTIQUE_LAMP, 0.06, false))),
			Map.entry("archaeology/trail_ruins_common", List.of(find(ModItems.ANTIQUE_FIGURINE, 0.04, true), find(ModItems.ANTIQUE_BELL, 0.02, true), find(ModItems.ANTIQUE_LAMP, 0.02, true))),
			Map.entry("archaeology/trail_ruins_rare", List.of(find(ModItems.ANTIQUE_FIGURINE, 0.10, true), find(ModItems.ANTIQUE_BELL, 0.05, true), find(ModItems.ANTIQUE_LAMP, 0.05, true))),
			Map.entry("chests/ancient_city", List.of(find(ModItems.ANTIQUE_MASK, 0.15, false), find(ModItems.ANTIQUE_KEY, 0.075, false), find(ModItems.ANTIQUE_ORB, 0.075, false))));

	private Antiques() {
	}

	/**
	 * Rolls the antiques of the table at {@code path}. {@code replaced}: a coin already took the place of a brushed
	 * block's item (then the block gives nothing more).
	 */
	public static void apply(String path, double multiplier, boolean replaced, RandomSource random, List<ItemStack> drops) {
		for (Find find : TABLES.getOrDefault(path, List.of())) {
			if (find.roll().replace() && replaced) continue;
			if (AncientCoins.roll(find.roll(), multiplier, random, drops, find.item()) && find.roll().replace()) replaced = true;
		}
	}
}
