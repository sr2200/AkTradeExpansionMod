package com.akf.tradeexpansion.freight;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Where the stations of each market are (design C-8): station blocks are recorded with their market
 * ({@link Market#stationBlocks()}) when placed (and when their block entity first ticks, for blocks placed before
 * v1.08), forgotten when removed. A completed station building is a station too (its front). The coach arrives there.
 */
public final class Stations {
	private Stations() {
	}

	/** A station block at {@code pos}: record it with the nearest market within distance.mergeRadius. */
	public static Market register(ServerLevel level, BlockPos pos) {
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Market market = registry.nearestWithin(level.dimension(), pos, TradeExpansionConfig.get().distance.mergeRadius);
		if (market == null) return null;
		if (market.stationBlocks().add(pos.immutable())) registry.setDirty();
		return market;
	}

	/** The station block at {@code pos} is gone. */
	public static void unregister(ServerLevel level, BlockPos pos) {
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		for (Market market : registry.inDimension(level.dimension())) {
			if (market.stationBlocks().remove(pos)) registry.setDirty();
		}
	}

	/** The market has a station: a recorded station block, or a completed station building. */
	public static boolean has(Market market) {
		return !market.stationBlocks().isEmpty() || building(market) != null;
	}

	private static Facility building(Market market) {
		for (Facility f : market.facilities().values()) {
			if (f.kind() == FacilityKind.STATION && f.complete()) return f;
		}
		return null;
	}

	/**
	 * Where a player arriving at {@code market} stands: beside one of its station blocks (the oldest that still stands;
	 * records of blocks that are gone are dropped), else in front of its station building. Loads the chunks it looks at.
	 * {@code null} when there is no safe place.
	 */
	public static Vec3 arrival(ServerLevel level, Market market) {
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		for (Iterator<BlockPos> it = market.stationBlocks().iterator(); it.hasNext(); ) {
			BlockPos pos = it.next();
			BlockState state = level.getBlockState(pos); // loads the chunk
			if (!state.is(ModBlocks.STATION)) {
				it.remove();
				registry.setDirty();
				continue;
			}
			BlockPos spot = standBeside(level, pos);
			if (spot != null) return Vec3.atBottomCenterOf(spot);
		}
		Facility f = building(market);
		if (f != null) {
			BlockPos spot = standBeside(level, f.front());
			if (spot != null) return Vec3.atBottomCenterOf(spot);
		}
		return null;
	}

	/** A place next to {@code pos} where a player can stand (not on the rails), nearest first; {@code null} if none. */
	static BlockPos standBeside(ServerLevel level, BlockPos pos) {
		List<BlockPos> candidates = new ArrayList<>();
		for (int r = 1; r <= 3; r++) {
			for (int dy : new int[] {0, 1, -1}) {
				for (int dx = -r; dx <= r; dx++) {
					for (int dz = -r; dz <= r; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
						candidates.add(pos.offset(dx, dy, dz));
					}
				}
			}
		}
		candidates.add(0, pos.above()); // never chosen while the station block stands (it is not free), but useful for the building front
		candidates.add(1, pos);
		for (BlockPos spot : candidates) {
			if (canStand(level, spot)) return spot;
		}
		return null;
	}

	static boolean canStand(ServerLevel level, BlockPos feet) {
		BlockState below = level.getBlockState(feet.below());
		BlockState at = level.getBlockState(feet);
		BlockState head = level.getBlockState(feet.above());
		if (at.getBlock() instanceof BaseRailBlock || below.getBlock() instanceof BaseRailBlock) return false;
		if (!below.isFaceSturdy(level, feet.below(), Direction.UP)) return false;
		if (!at.getCollisionShape(level, feet).isEmpty() || !head.getCollisionShape(level, feet.above()).isEmpty()) return false;
		return at.getFluidState().isEmpty() && head.getFluidState().isEmpty();
	}
}
