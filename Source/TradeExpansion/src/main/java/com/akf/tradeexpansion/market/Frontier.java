package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.registry.ModItems;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * AB-11 (v1.40): frontier markets. A market whose center is within {@code adventure.frontierRadius} blocks of one of the
 * {@code adventure.frontierStructures} (a Nether fortress, a bastion, an ancient city, a woodland mansion) is a frontier
 * market: the supplies (item tag {@link #SUPPLIES}: food, torches, arrows) fetch {@code adventure.frontierMultiplier}
 * times their price there, and it deals in {@code adventure.frontierExtraGoods} more goods, supplies first. The structure is
 * looked for once per market (when it is created, or the first time an older market is touched) and saved.
 */
public final class Frontier {
	/** The supplies a frontier market pays more for. */
	public static final TagKey<Item> SUPPLIES = TagKey.create(Registries.ITEM, TradeExpansion.id("frontier_supplies"));

	/** AB-24 (v1.74): what the snapshot's {@code frontier} says of the camp of an expedition (no structure has this id). */
	public static final String CAMP = "camp";

	private Frontier() {
	}

	/** AB-24: what a camp sells dear: the supplies, and the permit that lets one stay longer, the insurance (AB-25). */
	private static boolean isCampSupply(GoodsDefinition def) {
		return isSupply(def) || def.item().equals(BuiltInRegistries.ITEM.getKey(ModItems.EXPEDITION_PERMIT))
				|| def.item().equals(BuiltInRegistries.ITEM.getKey(ModItems.EXPEDITION_INSURANCE));
	}

	/** AB-24: whether {@code def} is one of the finds a camp only buys (all but its supplies and the coins). */
	public static boolean isCampFind(Market market, GoodsDefinition def) {
		return market.isCamp() && def != null && def.unit() == 1 && !isCampSupply(def);
	}

	/** Multiplier of B of a goods at {@code market}: {@code adventure.frontierMultiplier} for the supplies at a frontier market; AB-24: those of a camp. */
	public static double multiplier(Market market, GoodsDefinition def) {
		if (market.isCamp()) { // AB-24
			if (def == null || def.unit() != 1) return 1.0;
			TradeExpansionConfig.Adventure a = TradeExpansionConfig.get().adventure;
			return isCampSupply(def) ? a.campSupplyMultiplier : a.campFindMultiplier;
		}
		if (!market.isFrontier()) return 1.0;
		TradeExpansionConfig.Adventure c = TradeExpansionConfig.get().adventure;
		if (!c.frontier || !isSupply(def)) return 1.0;
		return Math.max(1.0, c.frontierMultiplier);
	}

	/** Whether a goods is one of the supplies (its item is in {@link #SUPPLIES}, plain and one by one). */
	public static boolean isSupply(GoodsDefinition def) {
		if (def == null || def.components().isPresent() || def.unit() != 1) return false;
		Item item = BuiltInRegistries.ITEM.getValue(def.item());
		return item != null && new ItemStack(item).is(SUPPLIES);
	}

	/** Whether {@code goodsId} is a supply that fetches more at {@code market} (for the screen and the advancement). */
	public static boolean raised(Market market, Identifier goodsId) {
		return !market.isCamp() && multiplier(market, GoodsCatalog.get(goodsId)) > 1.0;
	}

	/** Goods {@code adventure.frontierExtraGoods} adds at a frontier market (0 elsewhere or when the frontier is off). */
	public static int extraGoods(Market market) {
		TradeExpansionConfig.Adventure c = TradeExpansionConfig.get().adventure;
		return c.frontier && market.isFrontier() ? Math.max(0, c.frontierExtraGoods) : 0;
	}

	/**
	 * The supplies a frontier market lists first, in an order fixed by the market (so a market that shrinks and grows
	 * again gets the same ones). Empty for other markets.
	 */
	public static List<Identifier> supplies(Market market) {
		if (extraGoods(market) == 0) return List.of();
		List<Identifier> out = new ArrayList<>();
		for (Map.Entry<Identifier, GoodsDefinition> e : GoodsCatalog.all().entrySet()) {
			if (e.getValue().autoAdd().isEmpty() && isSupply(e.getValue())) out.add(e.getKey());
		}
		Collections.shuffle(out, new Random(market.id() * 0x9E3779B97F4A7C15L ^ 0xF407L));
		return out;
	}

	/**
	 * Looks for a frontier structure near the market when it was not looked for yet; saves the answer ("" for none).
	 *
	 * @return {@code true} when the market has just become a frontier market
	 */
	public static boolean check(ServerLevel level, Market market) {
		if (market.frontier() != null) return false;
		TradeExpansionConfig.Adventure c = TradeExpansionConfig.get().adventure;
		if (!c.frontier) return false; // looked for when it is switched on
		String found = find(level, market.center(), c);
		market.setFrontier(found);
		if (!found.isEmpty()) TradeExpansion.LOGGER.info("Market #{} is a frontier market (near {})", market.id(), found);
		return !found.isEmpty();
	}

	/** The id of the nearest frontier structure within the radius, or "". */
	static String find(ServerLevel level, BlockPos center, TradeExpansionConfig.Adventure c) {
		var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		List<Holder<Structure>> holders = new ArrayList<>();
		for (String s : c.frontierStructures) {
			Identifier id = Identifier.tryParse(s);
			if (id == null) continue;
			registry.get(ResourceKey.create(Registries.STRUCTURE, id)).ifPresent(holder -> {
				// Only structures this dimension generates (the Nether's in the Nether, the others in the Overworld)
				if (!level.getChunkSource().getGeneratorState().getPlacementsForStructure(holder).isEmpty()) holders.add(holder);
			});
		}
		if (holders.isEmpty()) return "";
		Pair<BlockPos, Holder<Structure>> nearest;
		try {
			// Only as far as the radius reaches: a structure further away is not wanted.
			int rings = 1;
			for (Holder<Structure> holder : holders) {
				for (StructurePlacement placement : level.getChunkSource().getGeneratorState().getPlacementsForStructure(holder)) {
					if (placement instanceof RandomSpreadStructurePlacement spread) rings = Math.max(rings, AdventureMath.searchRings(c.frontierRadius, spread.spacing()));
				}
			}
			nearest = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(holders), center, rings, false);
		} catch (RuntimeException e) {
			TradeExpansion.LOGGER.warn("Frontier structure search near {} failed: {}", center, e.toString());
			return "";
		}
		if (nearest == null) return "";
		double dx = nearest.getFirst().getX() - center.getX(), dz = nearest.getFirst().getZ() - center.getZ();
		if (dx * dx + dz * dz > (double) c.frontierRadius * c.frontierRadius) return "";
		return nearest.getSecond().unwrapKey().map(k -> k.identifier().toString()).orElse("");
	}

	/** The structure's name for the screen and the chat ("ネザー要塞"), or the id when it has none. */
	public static Component structureName(String id) {
		Identifier parsed = Identifier.tryParse(id);
		return parsed == null ? Component.literal(id) : com.akf.tradeexpansion.adventure.AdventureNames.structure(parsed);
	}
}
