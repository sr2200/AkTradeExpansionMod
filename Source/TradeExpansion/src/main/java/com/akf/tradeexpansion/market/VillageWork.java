package com.akf.tradeexpansion.market;

import java.util.Map;
import java.util.TreeMap;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.core.VillageWorkMath;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.phys.AABB;

/**
 * AC-1 (v1.48): the village's villagers bring in the goods of their professions. They are counted with the level check
 * ({@link MarketFactory#resize}), since unloaded villagers cannot be counted when the market is touched later.
 */
public final class VillageWork {
	private VillageWork() {
	}

	/** Profession (path of its id) → sum of the levels of its villagers around {@code center} (no jobless / nitwits). */
	public static Map<String, Integer> count(ServerLevel level, BlockPos center) {
		Map<String, Integer> work = new TreeMap<>();
		int radius = TradeExpansionConfig.get().market.levelRadius;
		AABB box = new AABB(center).inflate(radius, MarketFactory.VILLAGER_HEIGHT, radius);
		for (Villager v : level.getEntitiesOfClass(Villager.class, box,
				v -> DistanceModel.horizontalDistance(v.getX(), v.getZ(), center.getX() + 0.5, center.getZ() + 0.5) <= radius)) {
			var data = v.getVillagerData();
			var key = data.profession().unwrapKey().orElse(null);
			if (key == null || key.equals(VillagerProfession.NONE) || key.equals(VillagerProfession.NITWIT)) continue;
			work.merge(key.identifier().getPath(), Math.max(1, data.level()), Integer::sum);
		}
		return work;
	}

	/** Multiplier of the restock r of {@code goodsId} at {@code market} (1 when off or nobody makes it). */
	public static double restockMultiplier(Market market, Identifier goodsId) {
		TradeExpansionConfig.Villager c = TradeExpansionConfig.get().villager;
		if (!c.production || market.villageWork().isEmpty() || !goodsId.getNamespace().equals("ak_trade_expansion")) return 1.0;
		return VillageWorkMath.restockMultiplier(VillageWorkMath.work(market.villageWork(), goodsId.getPath()), c.productionPerLevel, c.productionMax);
	}
}
