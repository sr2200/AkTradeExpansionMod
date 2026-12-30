package com.akf.tradeexpansion.block;

import com.akf.tradeexpansion.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Keeps the name and the lore of the statue's item (the components every block entity saves), so that breaking it gives the same statue back. */
public class CompanyStatueBlockEntity extends BlockEntity {
	public CompanyStatueBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.COMPANY_STATUE, pos, state);
	}
}
