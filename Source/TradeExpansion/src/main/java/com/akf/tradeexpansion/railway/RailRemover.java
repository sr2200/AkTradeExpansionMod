package com.akf.tradeexpansion.railway;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.railway.RailLine.Kind;
import com.akf.tradeexpansion.railway.RailLine.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * C-9 (v2.34): takes up a railway a station laid, from its far end, with its bridges and torches; all goes into the
 * container beside the station. What somebody changed since stays. Trees and what was dug away do not come back.
 */
final class RailRemover {
	/** Places looked at in one go when nothing is left of them. */
	private static final int SKIP = 64;

	private RailRemover() {
	}

	static void step(RailWorks data, RailLine line, ServerLevel level, ServerPlayer owner, int tick, TicketType ticket) {
		BlockPos at = line.parts.isEmpty() ? line.station : line.parts.getLast().pos();
		if (tick % 40 == 0) {
			level.getChunkSource().addTicketWithRadius(ticket, ChunkPos.containing(line.station), 1);
			level.getChunkSource().addTicketWithRadius(ticket, ChunkPos.containing(at), 2);
		}
		int speed = Math.max(1, TradeExpansionConfig.get().route.railBuildSpeed);
		if (tick % Math.max(1, 20 / speed) != 0 || !RailChest.loaded(level, ChunkPos.containing(line.station), 0)) return;
		Container chest = RailChest.find(level, line.station, true);
		if (chest == null) return; // waits; the screen says so
		for (int i = 0; i < SKIP && !line.parts.isEmpty(); i++) {
			Part part = line.parts.getLast();
			if (!RailChest.loaded(level, ChunkPos.containing(part.pos()), 1)) return;
			line.parts.removeLast();
			data.setDirty();
			if (take(level, owner, part, chest, line.station) && part.kind() == Kind.RAIL) return;
		}
		if (!line.parts.isEmpty()) return;
		data.lines().remove(line);
		Market to = MarketRegistry.get(level.getServer()).get(line.toMarket);
		owner.sendSystemMessage(Component.translatable("message.ak_trade_expansion.railwork.removed", to == null ? "?" : MarketNames.name(to), line.total)
				.withStyle(ChatFormatting.GREEN));
		TradeExpansionConfig.logPlay("RAILWORK {} REMOVED market#{} rails={}", owner.getPlainTextName(), line.toMarket, line.total);
	}

	/** False when it is not there any more. */
	private static boolean take(ServerLevel level, ServerPlayer owner, Part part, Container chest, BlockPos station) {
		BlockPos pos = part.pos();
		BlockState state = level.getBlockState(pos);
		ItemStack item = new ItemStack(state.getBlock().asItem());
		boolean same = switch (part.kind()) {
			case RAIL -> state.getBlock() instanceof BaseRailBlock;
			case BLOCK -> RailChest.isBlock(item) && !(level.getBlockState(pos.above()).getBlock() instanceof BaseRailBlock); // another line on it
			case REDSTONE_TORCH -> state.is(Blocks.REDSTONE_TORCH);
			case TORCH -> state.getBlock() instanceof TorchBlock;
		};
		if (!same || !level.mayInteract(owner, pos)) return false;
		if (part.kind() == Kind.RAIL) state.getSounds(level).breakSound().ifPresent(s -> level.playSound(null, pos, s.value(), SoundSource.BLOCKS, 0.6f, 1.0f));
		level.setBlock(pos, part.kind() == Kind.BLOCK && water(level, pos) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		RailChest.store(level, chest, item, station);
		return true;
	}

	/** A pillar that stood in the water. */
	private static boolean water(ServerLevel level, BlockPos pos) {
		for (Direction d : Direction.values()) {
			if (d != Direction.DOWN && level.getFluidState(pos.relative(d)).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER)) return true;
		}
		return false;
	}
}
