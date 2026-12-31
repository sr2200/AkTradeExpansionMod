package com.akf.tradeexpansion.block;

import com.akf.tradeexpansion.railway.RailWorks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** C-9 (v2.27): a stake a railway laid by a station goes through ({@link RailWorks}), in the order they were placed. */
public class RailStakeBlock extends Block {
	private static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 15, 10);

	public RailStakeBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	/** Where a rail can lie. */
	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return Block.canSupportRigidBlock(level, pos.below());
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighborPos, BlockState neighborState, RandomSource random) {
		return direction == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
				: super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (level instanceof ServerLevel serverLevel && placer instanceof ServerPlayer player) {
			RailWorks.get(serverLevel.getServer()).addStake(level.dimension(), pos, player.getUUID());
			describe(player, serverLevel, pos);
		}
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) describe(serverPlayer, serverLevel, pos);
		return InteractionResult.SUCCESS;
	}

	private static void describe(ServerPlayer player, ServerLevel level, BlockPos pos) {
		int number = RailWorks.get(level.getServer()).stakes(level.dimension(), player.getUUID()).indexOf(pos) + 1;
		player.sendOverlayMessage(number == 0
				? Component.translatable("message.ak_trade_expansion.rail_stake.other").withStyle(ChatFormatting.GRAY)
				: Component.translatable("message.ak_trade_expansion.rail_stake.number", number));
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
		super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
		RailWorks.get(level.getServer()).removeStake(level.dimension(), pos);
	}
}
