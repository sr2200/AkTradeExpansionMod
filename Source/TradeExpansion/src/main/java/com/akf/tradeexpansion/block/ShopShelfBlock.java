package com.akf.tradeexpansion.block;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.registry.ModBlockEntities;
import com.akf.tradeexpansion.shop.ShopService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * The shop shelf (design AA-1): the player's own shop. Only the owner opens it (to stock it, price the goods and
 * collect the takings) and only the owner breaks it (creative players too).
 */
public class ShopShelfBlock extends HorizontalDirectionalBlock implements EntityBlock {
	/** Counter and back board, defined facing north and rotated per facing. */
	private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
			Block.box(0, 0, 0, 16, 9, 16),
			Block.box(0, 9, 11, 16, 16, 16)));

	public ShopShelfBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(FACING));
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new ShopShelfBlockEntity(pos, state);
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide() || type != ModBlockEntities.SHOP_SHELF) return null;
		return (BlockEntityTicker<T>) (BlockEntityTicker<ShopShelfBlockEntity>) ShopShelfBlockEntity::serverTick;
	}

	/** AA-1: the placer owns the shelf; tells whether customers come here (inside a market). */
	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (!(level instanceof ServerLevel serverLevel) || !(placer instanceof ServerPlayer player)) return;
		if (!(level.getBlockEntity(pos) instanceof ShopShelfBlockEntity shelf)) return;
		shelf.setOwner(player);
		ShopService.update(serverLevel, shelf, false); // starts the clock
		Market market = Reputation.marketNear(serverLevel, pos);
		Component message = market == null
				? Component.translatable("message.ak_trade_expansion.shop.placed_outside", TradeExpansionConfig.get().market.levelRadius)
				: Component.translatable("message.ak_trade_expansion.shop.placed", MarketNames.name(market));
		player.sendSystemMessage(message.copy().withStyle(market == null ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
	}

	/** AA-1: only the owner breaks the shelf (also in creative, so that nobody takes another's goods by mistake). */
	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		if (level.getBlockEntity(pos) instanceof ShopShelfBlockEntity shelf && shelf.owner() != null && !shelf.isOwner(player)) return 0.0f;
		return super.getDestroyProgress(state, player, level, pos);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		// The goods and takings drop in preRemoveSideEffects; update first so that the latest sales are paid.
		if (level instanceof ServerLevel serverLevel && level.getBlockEntity(pos) instanceof ShopShelfBlockEntity shelf) {
			ShopService.update(serverLevel, shelf, false);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer
				&& level.getBlockEntity(pos) instanceof ShopShelfBlockEntity shelf) {
			ShopService.open(serverLevel, serverPlayer, shelf);
		}
		return InteractionResult.SUCCESS;
	}
}
