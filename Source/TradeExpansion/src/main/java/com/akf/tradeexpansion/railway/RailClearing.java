package com.akf.tradeexpansion.railway;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * C-9 (v2.33): what a railway may clear out of its way when the player allows it: whole trees (the logs go into the
 * container beside the station) and torches (moved beside the line, or into the container). A tree is natural logs with
 * leaves that grew on them; where anything built touches it, it may be part of a house and stays.
 */
public final class RailClearing {
	/** What the player allows for this railway. */
	public record Allowed(boolean trees, boolean torches) {
		public static final Allowed NONE = new Allowed(false, false);
		static final Codec<Allowed> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.optionalFieldOf("trees", false).forGetter(Allowed::trees),
				Codec.BOOL.optionalFieldOf("torches", false).forGetter(Allowed::torches)
		).apply(i, Allowed::new));
		public static final StreamCodec<ByteBuf, Allowed> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.BOOL, Allowed::trees,
				ByteBufCodecs.BOOL, Allowed::torches,
				Allowed::new);
	}

	/** More logs than this hang together: a forest grown into one, or something built. */
	private static final int MAX_LOGS = 300;
	private static final int MIN_LEAVES = 4;
	/** How far a torch is moved at most. */
	private static final int TORCH_RADIUS = 3;

	/** {@code torches}: those on the logs, moved first. */
	private record Tree(List<BlockPos> logs, List<BlockPos> torches) {
	}

	private final ServerLevel level;
	private final ServerPlayer owner;
	private final RailWorks.Work work;
	private final List<BoundingBox> sites;
	/** Logs looked at: their tree, or null where they stay. */
	private final Map<BlockPos, Tree> trees = new HashMap<>();

	RailClearing(ServerLevel level, ServerPlayer owner, RailWorks.Work work, List<BoundingBox> sites) {
		this.level = level;
		this.owner = owner;
		this.work = work;
		this.sites = sites;
	}

	static boolean log(BlockState state) {
		return state.is(BlockTags.OVERWORLD_NATURAL_LOGS);
	}

	/** Any torch that gives light only (redstone torches may be part of a machine). */
	static boolean torch(BlockState state) {
		return state.getBlock() instanceof TorchBlock;
	}

	boolean canMove(BlockState state) {
		return work.allowed.torches() && torch(state);
	}

	boolean canFell(BlockPos pos, BlockState state) {
		return work.allowed.trees() && log(state) && tree(pos) != null;
	}

	private Tree tree(BlockPos pos) {
		BlockPos key = pos.immutable();
		if (trees.containsKey(key)) return trees.get(key);
		Set<BlockPos> logs = new HashSet<>();
		Tree tree = find(key, logs);
		for (BlockPos p : logs) trees.put(p, tree);
		return tree;
	}

	/** {@code logs}: filled with the logs found, also when they are no tree. */
	private Tree find(BlockPos start, Set<BlockPos> logs) {
		Set<BlockPos> leaves = new HashSet<>();
		Set<BlockPos> torches = new HashSet<>();
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		logs.add(start);
		open.add(start);
		boolean tree = true;
		while (!open.isEmpty() && tree) {
			BlockPos p = open.poll();
			if (!level.mayInteract(owner, p)) tree = false;
			for (BoundingBox site : sites) if (site.isInside(p)) tree = false;
			for (Direction d : Direction.values()) {
				BlockPos n = p.relative(d);
				if (!loaded(n)) continue;
				BlockState s = level.getBlockState(n);
				if (RailTerrain.leaves(s)) {
					leaves.add(n);
				} else if (s.getBlock() instanceof WallTorchBlock ? s.getValue(WallTorchBlock.FACING) == d : d == Direction.UP && torch(s)) {
					if (work.allowed.torches()) torches.add(n);
					else tree = false;
				} else if (built(n, s)) {
					tree = false;
				}
			}
			for (BlockPos n : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
				if (logs.contains(n) || !loaded(n) || !log(level.getBlockState(n))) continue;
				if (logs.size() >= MAX_LOGS) tree = false;
				BlockPos next = n.immutable();
				logs.add(next);
				open.add(next);
			}
		}
		return tree && leaves.size() >= MIN_LEAVES ? new Tree(new ArrayList<>(logs), new ArrayList<>(torches)) : null;
	}

	private boolean loaded(BlockPos p) {
		return level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null;
	}

	/** Beside a log: something a tree does not grow with. Blocks this mod does not know count as built. */
	private boolean built(BlockPos p, BlockState s) {
		if (s.isAir() || log(s) || RailTerrain.natural(s) || s.is(Blocks.DIRT_PATH) || s.is(BlockTags.SAPLINGS)) return false;
		if (s.is(BlockTags.LEAVES)) return true; // placed by a player: the others were found before
		if (s.is(Blocks.BEE_NEST) || s.is(Blocks.COCOA) || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.MUDDY_MANGROVE_ROOTS) || s.is(Blocks.MOSS_CARPET)
				|| s.is(Blocks.PALE_MOSS_CARPET) || s.is(Blocks.CREAKING_HEART) || s.is(Blocks.SNOW) || s.is(Blocks.RED_MUSHROOM_BLOCK)
				|| s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.BAMBOO) || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON)) return false;
		if (s.is(BlockTags.ALL_SIGNS) || s.is(BlockTags.BUTTONS)) return true;
		// the railway itself: a bridge, or what the torch of a powered rail stands on
		BlockState above = level.getBlockState(p.above());
		if (above.getBlock() instanceof BaseRailBlock || above.is(Blocks.REDSTONE_TORCH)) return false;
		return !s.getCollisionShape(level, p).isEmpty();
	}

	/** Takes what is at {@code pos} out of the way; nothing happens where the railway may not. */
	void clear(BlockPos pos, Container chest) {
		BlockState state = level.getBlockState(pos);
		if (canMove(state)) {
			moveTorch(pos, chest);
		} else if (canFell(pos, state)) {
			fell(tree(pos), pos, chest);
		}
	}

	private void fell(Tree tree, BlockPos pos, Container chest) {
		for (BlockPos p : tree.torches()) moveTorch(p, chest);
		Map<Item, Integer> items = new LinkedHashMap<>();
		for (BlockPos p : tree.logs()) {
			BlockState s = level.getBlockState(p);
			if (!log(s)) continue;
			items.merge(s.getBlock().asItem(), 1, Integer::sum);
			level.destroyBlock(p, false);
		}
		items.forEach((item, n) -> {
			for (int left = n; left > 0; left -= 64) store(chest, new ItemStack(item, Math.min(64, left)), pos);
		});
		TradeExpansionConfig.logPlay("RAILWORK {} cut a tree at {}: {} logs", work.ownerName, pos.toShortString(), tree.logs().size());
	}

	/** To the nearest free place beside the line, or into the container. */
	private void moveTorch(BlockPos pos, Container chest) {
		BlockState state = level.getBlockState(pos);
		if (!torch(state)) return;
		Item item = state.getBlock().asItem();
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		BlockPos to = item instanceof BlockItem ? torchPlace(pos, ((BlockItem) item).getBlock().defaultBlockState()) : null;
		if (to != null) {
			level.setBlock(to, ((BlockItem) item).getBlock().defaultBlockState(), Block.UPDATE_ALL);
		} else {
			store(chest, new ItemStack(item), pos);
		}
		TradeExpansionConfig.logPlay("RAILWORK {} moved a torch at {} to {}", work.ownerName, pos.toShortString(), to == null ? "the chest" : to.toShortString());
	}

	private BlockPos torchPlace(BlockPos from, BlockState torch) {
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(from.offset(-TORCH_RADIUS, -2, -TORCH_RADIUS), from.offset(TORCH_RADIUS, 1, TORCH_RADIUS))) {
			if (best != null && best.distSqr(from) <= p.distSqr(from)) continue;
			BlockState s = level.getBlockState(p);
			if (!s.isAir() && !(s.canBeReplaced() && s.getFluidState().isEmpty())) continue;
			if (!torch.canSurvive(level, p) || log(level.getBlockState(p.below())) || !level.mayInteract(owner, p) || onLine(p)) continue;
			best = p.immutable();
		}
		return best;
	}

	private boolean onLine(BlockPos p) {
		return over(work.head, p) || work.queue.stream().anyMatch(c -> over(c, p));
	}

	private static boolean over(com.akf.tradeexpansion.core.RailPlanner.Cell c, BlockPos p) {
		return c != null && c.x() == p.getX() && c.z() == p.getZ() && Math.abs(c.y() - p.getY()) <= 2;
	}

	private void store(Container chest, ItemStack stack, BlockPos at) {
		ItemStack left = chest == null ? stack : HopperBlockEntity.addItem(null, chest, stack, null);
		if (!left.isEmpty()) Block.popResource(level, at, left);
	}
}
