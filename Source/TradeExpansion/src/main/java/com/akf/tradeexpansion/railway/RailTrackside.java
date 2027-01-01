package com.akf.tradeexpansion.railway;

import com.akf.tradeexpansion.core.RailPlanner;
import com.akf.tradeexpansion.core.RailPlanner.Shape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

/** C-9: what stands beside and under the rails: the redstone torch of a powered rail, torches for light, the pillars of bridges. */
final class RailTrackside {
	/** Rails from one torch for light to the next. */
	static final int LIGHT_EVERY = 10;
	/** Bridge blocks from one pillar to the next; only where the ground is at least {@link #PILLAR_FROM} below. */
	static final int PILLAR_EVERY = 6;
	static final int PILLAR_FROM = 3;
	static final int PILLAR_MAX = 20;

	private final ServerLevel level;
	private final ServerPlayer owner;
	private final RailWorks.Work work;
	private final RailDigging digging;

	RailTrackside(ServerLevel level, ServerPlayer owner, RailWorks.Work work, RailDigging digging) {
		this.level = level;
		this.owner = owner;
		this.work = work;
		this.digging = digging;
	}

	/** The line goes on here, up to two blocks higher or lower: what stands here would be in its way. */
	private boolean onLine(BlockPos p) {
		return work.queue.stream().anyMatch(c -> c.x() == p.getX() && c.z() == p.getZ() && Math.abs(c.y() - p.getY()) <= 2);
	}

	/** A block under a torch at {@code p} would hang low over a rail: of the line to come, or one that lies there. */
	private boolean overRail(BlockPos p) {
		for (int down = 2; down <= RailPlanner.APART; down++) if (level.getBlockState(p.below(down)).getBlock() instanceof BaseRailBlock) return true;
		return work.queue.stream().anyMatch(c -> c.x() == p.getX() && c.z() == p.getZ() && c.y() < p.getY() && p.getY() - c.y() <= RailPlanner.APART);
	}

	private BlockPos[] sides(BlockPos pos, Shape shape) {
		return new BlockPos[] {pos.relative(Direction.from2DDataValue((shape.a() + 1) & 3)), pos.relative(Direction.from2DDataValue((shape.a() + 3) & 3))};
	}

	/**
	 * Beside the rail, where a redstone torch powers it: free, on firm ground, and not where the line goes on
	 * (also two below: the block under the torch would be in its way, where a line winds down a hill). In a tunnel a
	 * niche is dug for it, on a bridge ({@code blocks} to spare) a block is added; else it may go {@link #under} the rail.
	 */
	BlockPos torchSpot(BlockPos pos, Shape shape, boolean blocks) {
		BlockPos niche = null, bridge = null;
		for (BlockPos p : sides(pos, shape)) {
			BlockState state = level.getBlockState(p);
			BlockState under = level.getBlockState(p.below());
			boolean open = RailTerrain.clear(under);
			if (under.hasBlockEntity() || !open && !under.isFaceSturdy(level, p.below(), Direction.UP)) continue;
			if (!level.mayInteract(owner, p) || onLine(p)) continue;
			if (!RailTerrain.clear(state)) {
				if (!open && niche == null && digging.canDig(p, state)) niche = p;
				continue;
			}
			if (!open) return p;
			if (bridge == null && !overRail(p)) bridge = p;
		}
		if (niche != null) return niche;
		if (blocks && work.bridges && bridge != null) return bridge;
		return under(pos) ? pos.below(2) : null;
	}

	/** Earth on both sides: the torch goes under the block the rail lies on, which it powers. All of it natural and dry. */
	private boolean under(BlockPos rail) {
		BlockPos p = rail.below(2);
		BlockState on = level.getBlockState(rail.below()), here = level.getBlockState(p), floor = level.getBlockState(p.below());
		if (!RailTerrain.natural(on) || on.getBlock() instanceof FallingBlock || !on.isRedstoneConductor(level, rail.below())) return false;
		if (!RailTerrain.natural(here) || !RailTerrain.natural(floor) || !floor.isFaceSturdy(level, p.below(), Direction.UP) || !level.mayInteract(owner, p)) return false;
		for (Direction d : Direction.values()) {
			BlockState s = level.getBlockState(p.relative(d));
			if (!RailTerrain.natural(s)) return false; // water, a cave, something built
		}
		for (int down = 1; down <= 3; down++) if (level.getBlockState(p.below(down)).getBlock() instanceof BaseRailBlock) return false;
		// neither the line to come nor what it leans on
		return work.queue.stream().noneMatch(c -> Math.abs(c.x() - p.getX()) + Math.abs(c.z() - p.getZ()) <= 1 && c.y() >= p.getY() - 3 && c.y() <= p.getY() + 1);
	}

	/** Makes room for the torch {@link #under} the rail; the block goes into the container. */
	void bury(BlockPos p, Container chest) {
		BlockState state = level.getBlockState(p);
		for (ItemStack drop : Block.getDrops(state, level, p, null, owner, new ItemStack(Items.DIAMOND_PICKAXE))) RailChest.store(level, chest, drop, p);
		level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
	}

	/** A torch beside the rail: on the ground, on the block beside it, or in a niche dug into the wall of a tunnel. */
	void light(BlockPos pos, Shape shape, Container chest, RailLine line) {
		BlockPos p = chest.countItem(Items.TORCH) == 0 ? null : lightSpot(pos, shape);
		if (p == null || !RailTerrain.clear(level.getBlockState(p)) && !digging.dig(p, chest)) return;
		RailBuilder.clearAway(level, p);
		RailChest.take(chest, Items.TORCH);
		level.setBlock(p, Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
		line.add(p, RailLine.Kind.TORCH);
		work.sinceLight = 0;
	}

	/** Where {@link #light} puts the torch beside this rail; null where there is no room for one. */
	BlockPos lightSpot(BlockPos pos, Shape shape) {
		if (!shape.straight()) return null;
		for (BlockPos side : sides(pos, shape)) {
			for (BlockPos p : new BlockPos[] {side, side.above()}) {
				BlockState under = level.getBlockState(p.below());
				if (RailTerrain.clear(under) || under.hasBlockEntity() || !under.isFaceSturdy(level, p.below(), Direction.UP)) continue;
				if (!level.mayInteract(owner, p) || onLine(p)) continue;
				BlockState state = level.getBlockState(p);
				if (RailTerrain.clear(state) || p != side && digging.canDig(p, state)) return p;
			}
		}
		return null;
	}

	/** From the bridge block at {@code bridge} down to natural ground, also through water; nothing where that is too deep or something is in the way. */
	void pillar(BlockPos bridge, Container chest, RailLine line) {
		int depth = 1;
		for (; depth <= PILLAR_MAX; depth++) {
			BlockPos p = bridge.below(depth);
			BlockState s = level.getBlockState(p);
			if (s.getFluidState().is(FluidTags.WATER) && s.canBeReplaced()) continue;
			if (RailTerrain.clear(s)) continue;
			if (!RailTerrain.natural(s)) return;
			break;
		}
		if (depth < PILLAR_FROM || depth > PILLAR_MAX || RailChest.fullBlocks(chest) < depth) return;
		if (work.queue.stream().anyMatch(c -> c.x() == bridge.getX() && c.z() == bridge.getZ())) return; // the line comes back below
		for (int i = depth - 1; i >= 1; i--) {
			BlockPos p = bridge.below(i);
			RailBuilder.clearAway(level, p);
			level.setBlock(p, RailChest.takeBlock(chest, true), Block.UPDATE_ALL);
			line.add(p, RailLine.Kind.BLOCK);
		}
		work.sincePillar = 0;
	}
}
