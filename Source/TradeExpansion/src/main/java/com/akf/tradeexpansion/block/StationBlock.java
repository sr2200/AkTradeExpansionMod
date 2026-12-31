package com.akf.tradeexpansion.block;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.freight.CoachService;
import com.akf.tradeexpansion.freight.Stations;
import com.akf.tradeexpansion.freight.Waybill;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.TradeRoutes;
import com.akf.tradeexpansion.registry.ModBlockEntities;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.registry.ModItems;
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
 * Station (design C-6, v1.04): placed beside the rails within a market, it makes that market's station. A minecart
 * (ridden by a player, or a chest minecart) that runs from one market's station to another's makes a railway between
 * them ({@link com.akf.tradeexpansion.market.RailService}). A completed station building is a station too.
 * <p>
 * v1.08: right-click opens the coach (C-8, {@link com.akf.tradeexpansion.freight.CoachService}); Sneak + right-click (or
 * right-click with the coach off) shows the market's railways. Using a waybill on it writes the market as the waybill's
 * destination (C-7). The block is recorded with its market ({@link com.akf.tradeexpansion.freight.Stations}): the
 * coach arrives beside it.
 */
public class StationBlock extends HorizontalDirectionalBlock implements EntityBlock {
	/** Two posts and a name board across them (defined facing north: the board faces north and south). */
	private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
			Block.box(1, 0, 7, 3, 16, 9),
			Block.box(13, 0, 7, 15, 16, 9),
			Block.box(0, 9, 6.5, 16, 15, 9.5)));

	public StationBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	/** The board faces the player who places it (so it reads from the platform). */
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
		return new StationBlockEntity(pos, state);
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide() || type != ModBlockEntities.STATION) return null;
		return (BlockEntityTicker<T>) (BlockEntityTicker<StationBlockEntity>) StationBlockEntity::serverTick;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
			com.akf.tradeexpansion.railway.RailBuilder.at(serverPlayer, serverLevel, pos); // C-9: the railway screen, opened from the coach screen
			if (!player.isShiftKeyDown() && CoachService.enabled()) {
				Stations.register(serverLevel, pos);
				CoachService.open(serverPlayer, serverLevel, pos);
			} else if (!player.isShiftKeyDown() && com.akf.tradeexpansion.railway.RailBuilder.enabled()) {
				Stations.register(serverLevel, pos);
				com.akf.tradeexpansion.railway.RailBuilder.open(serverPlayer);
			} else {
				describe(serverPlayer, serverLevel, pos);
			}
		}
		return InteractionResult.SUCCESS;
	}

	/** C-7: a waybill used on the station gets this market as its destination (and the player's name when blank). */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
			net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
		if (!stack.is(ModItems.WAYBILL)) return super.useItemOn(stack, state, level, pos, player, hand, hit);
		if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
			Market market = Stations.register(serverLevel, pos);
			Waybill waybill = Waybill.of(stack);
			if (market == null) {
				serverPlayer.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.station.no_market",
						(int) TradeExpansionConfig.get().distance.mergeRadius)
						.withStyle(net.minecraft.ChatFormatting.RED));
				return InteractionResult.FAIL;
			}
			if (waybill != null && !waybill.owner().equals(player.getUUID())) {
				serverPlayer.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.waybill.not_yours", waybill.ownerName())
						.withStyle(net.minecraft.ChatFormatting.RED));
				return InteractionResult.FAIL;
			}
			if (waybill == null) waybill = Waybill.signed(player.getUUID(), player.getPlainTextName());
			Component name = MarketNames.name(market);
			stack.set(ModDataComponents.WAYBILL, waybill.withDestination(market.id(), name));
			serverPlayer.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.waybill.destination_set", name)
					.withStyle(net.minecraft.ChatFormatting.GREEN));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (level instanceof ServerLevel serverLevel) {
			Stations.register(serverLevel, pos); // C-8
			if (placer instanceof ServerPlayer player) describe(player, serverLevel, pos);
		}
	}

	/** C-8: the station block is gone (broken, blown up, replaced). */
	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
		super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
		Stations.unregister(level, pos);
	}

	private static void describe(ServerPlayer player, ServerLevel level, BlockPos pos) {
		for (Component line : TradeRoutes.stationLines(MarketRegistry.get(level.getServer()), level.dimension(), pos, MarketClock.now(level))) {
			player.sendSystemMessage(line);
		}
	}
}
