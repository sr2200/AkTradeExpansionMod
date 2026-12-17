package com.akf.tradeexpansion.block;

import com.akf.tradeexpansion.freight.Stations;
import com.akf.tradeexpansion.market.RailService;
import com.akf.tradeexpansion.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** C-6: a station block looks for minecarts beside it every few ticks ({@link RailService#scanBlock}). Saves nothing. */
public class StationBlockEntity extends BlockEntity {
	/** C-8: recorded with its market once since it was loaded (blocks placed before v1.08 were not recorded). */
	private boolean registered;

	public StationBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.STATION, pos, state);
	}

	static void serverTick(Level level, BlockPos pos, BlockState state, StationBlockEntity entity) {
		if (!entity.registered && level instanceof ServerLevel serverLevel) {
			entity.registered = true;
			Stations.register(serverLevel, pos);
		}
		// Spread the stations over the ticks of the interval.
		if (level instanceof ServerLevel serverLevel && (level.getGameTime() + Math.floorMod(pos.asLong(), RailService.SCAN_INTERVAL)) % RailService.SCAN_INTERVAL == 0) {
			RailService.scanBlock(serverLevel, pos);
		}
	}
}
