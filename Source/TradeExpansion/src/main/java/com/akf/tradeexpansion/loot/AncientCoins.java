package com.akf.tradeexpansion.loot;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.registry.ModItems;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;

/**
 * Ancient coins in ruins (design AB-9, v1.37). Chests of ruins get a few coins at a chance; suspicious sand and gravel
 * give a coin instead of their item at a chance (a brushed block keeps one item only). The chances are those below ×
 * {@code adventure.ancientCoins}, read when the loot is rolled (no reload needed).
 */
public final class AncientCoins {
	/** Chance and count of coins in one roll of a table. */
	public record Roll(double chance, int min, int max, boolean replace) {
	}

	/** Loot table path (namespace minecraft) to its roll. */
	public static final Map<String, Roll> TABLES = Map.ofEntries(
			Map.entry("chests/desert_pyramid", new Roll(0.4, 1, 3, false)),
			Map.entry("chests/jungle_temple", new Roll(0.4, 1, 3, false)),
			Map.entry("chests/buried_treasure", new Roll(0.6, 2, 5, false)),
			Map.entry("chests/shipwreck_treasure", new Roll(0.5, 1, 4, false)),
			Map.entry("chests/underwater_ruin_big", new Roll(0.3, 1, 2, false)),
			Map.entry("chests/underwater_ruin_small", new Roll(0.2, 1, 1, false)),
			Map.entry("chests/woodland_mansion", new Roll(0.3, 1, 3, false)),
			Map.entry("chests/ancient_city", new Roll(0.3, 1, 3, false)),
			Map.entry("chests/ruined_portal", new Roll(0.15, 1, 1, false)),
			Map.entry("chests/trial_chambers/reward", new Roll(0.15, 1, 2, false)),
			Map.entry("chests/trial_chambers/reward_ominous", new Roll(0.25, 1, 3, false)),
			Map.entry("archaeology/desert_pyramid", new Roll(0.15, 1, 1, true)),
			Map.entry("archaeology/desert_well", new Roll(0.15, 1, 1, true)),
			Map.entry("archaeology/ocean_ruin_cold", new Roll(0.15, 1, 1, true)),
			Map.entry("archaeology/ocean_ruin_warm", new Roll(0.15, 1, 1, true)),
			Map.entry("archaeology/trail_ruins_common", new Roll(0.15, 1, 1, true)),
			Map.entry("archaeology/trail_ruins_rare", new Roll(0.2, 1, 1, true)));

	private AncientCoins() {
	}

	public static void init() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> table.unwrapKey().ifPresent(key -> {
			if (!key.identifier().getNamespace().equals("minecraft")) return;
			String path = key.identifier().getPath();
			Roll roll = TABLES.get(path);
			TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
			boolean replaced = roll != null && apply(roll, config.ancientCoins, context.getRandom(), drops) && roll.replace();
			Antiques.apply(path, config.antiques, replaced, context.getRandom(), drops); // AB-15 (v1.45)
			com.akf.tradeexpansion.adventure.ProvenanceService.mark(path, context, drops); // AB-19 (v1.60)
			if (roll != null && context.getLevel().getServer().isSameThread()) logFinds(path, context, drops);
		}));
	}

	/** Every roll is logged, also those without a find: the log shows how often there is one. */
	private static void logFinds(String path, LootContext context, List<ItemStack> drops) {
		if (!TradeExpansionConfig.get().log.trades) return;
		TradeExpansionConfig.logPlay("Ruin loot {}: [{}]{}", path, String.join(", ", drops.stream()
				.filter(s -> s.is(ModItems.ANCIENT_COIN) || s.is(GoodsGroups.RELIC_ITEMS))
				.map(s -> BuiltInRegistries.ITEM.getKey(s.getItem()) + " x" + s.getCount()).toList()), whereInRuin(context));
	}

	/** How far the find is from the start of its structure: requests for a ruin's relics point there (AB-10). */
	private static String whereInRuin(LootContext context) {
		Vec3 origin = context.getOptional(LootContextParams.ORIGIN);
		if (origin == null) return "";
		BlockPos pos = BlockPos.containing(origin);
		StructureStart start = context.getLevel().structureManager().getStructureWithPieceAt(pos, h -> true);
		if (start == null || start.getStructure() == null || start.getPieces().isEmpty()) return "";
		double distance = Math.hypot(pos.getX() - start.getChunkPos().getMinBlockX(), pos.getZ() - start.getChunkPos().getMinBlockZ());
		return " " + Math.round(distance) + " blocks from the start of " + context.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE)
				.getKey(start.getStructure());
	}

	/**
	 * Adds (or, for a brushed block, puts in place of its item) coins at the roll's chance × {@code multiplier}; true
	 * when it did.
	 */
	public static boolean apply(Roll roll, double multiplier, RandomSource random, List<ItemStack> drops) {
		return roll(roll, multiplier, random, drops, ModItems.ANCIENT_COIN);
	}

	/** {@link #apply} for any item (the antiques of AB-15 too). */
	static boolean roll(Roll roll, double multiplier, RandomSource random, List<ItemStack> drops, net.minecraft.world.item.Item item) {
		if (multiplier <= 0 || random.nextDouble() >= Math.min(1.0, roll.chance() * multiplier)) return false;
		int count = roll.min() + (roll.max() > roll.min() ? random.nextInt(roll.max() - roll.min() + 1) : 0);
		if (roll.replace()) drops.clear();
		drops.add(new ItemStack(item, count));
		return true;
	}
}
