package com.akf.tradeexpansion.railway;

import com.akf.tradeexpansion.core.RailPlanner;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * C-9: where the works may lay rails. Nothing anybody built is changed: only grass, flowers, snow and the leaves of
 * trees give way (and, where the player allows it, whole trees and torches: {@link RailClearing}), and a dirt path under a rail becomes dirt. Water and dips are crossed on bridges of the blocks in the
 * container. The blocks of a building in a village are left alone, and
 * so is its site.
 */
final class RailTerrain implements RailPlanner.Terrain {
	private static final double BUILT_GROUND = 3;
	private static final double PATH_GROUND = 2;
	private static final double LEAVES = 0.7;
	/** Cutting a tree, moving a torch: rather a few blocks around it. */
	private static final double TREE = 2;
	private static final double TORCH = 0.5;
	private static final double BRIDGE = 0.6;
	private static final double BRIDGE_DEPTH = 0.4;
	/** Over the ground a bridge is for dips: going around a torch or a fence is better than climbing over it. */
	private static final double BRIDGE_DRY = 2.5;
	/** How high a bridge may be over water, and over the ground. */
	private static final int OVER_WATER = 2;
	private static final int OVER_GROUND = 3;
	/** Chunks loaded around one that is needed. */
	private static final int AHEAD = 2;
	/** Blocks around a place that have to be loaded: with trees to cut, the whole tree. */
	private static final int AROUND = 1;
	private static final int AROUND_TREE = 8;

	private final ServerLevel level;
	private final ServerPlayer owner;
	private final RailWorks.Work work;
	private final TicketType ticket;
	private final List<BoundingBox> sites = new ArrayList<>();
	final RailClearing clearing;
	private final Map<Long, Double> known = new HashMap<>();
	private final Set<Long> taken = new HashSet<>();
	/** Places looked at that have no ground (kept, as the chunks may be gone by the time the way is known). */
	private final Set<Long> bridges = new HashSet<>();
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

	RailTerrain(ServerLevel level, ServerPlayer owner, RailWorks.Work work, TicketType ticket) {
		this.level = level;
		this.owner = owner;
		this.work = work;
		this.ticket = ticket;
		for (Market market : MarketRegistry.get(level.getServer()).inDimension(level.dimension())) {
			for (Facility f : market.facilities().values()) {
				if (f.kind() != FacilityKind.STATION) sites.add(f.box());
			}
		}
		clearing = new RailClearing(level, owner, work, sites);
	}

	/** Loaded, or asked for with the chunks around (some of them are needed next). */
	@Override
	public boolean ready(int x, int z) {
		var chunks = level.getChunkSource();
		int r = work.allowed.trees() ? AROUND_TREE : AROUND;
		for (int cx = (x - r) >> 4; cx <= (x + r) >> 4; cx++) {
			for (int cz = (z - r) >> 4; cz <= (z + r) >> 4; cz++) {
				if (chunks.getChunkNow(cx, cz) == null) {
					chunks.addTicketWithRadius(ticket, new ChunkPos(cx, cz), AHEAD);
					return false;
				}
			}
		}
		return true;
	}

	/** There is no ground under this rail. */
	boolean bridged(RailPlanner.Cell c) {
		return bridges.contains(BlockPos.asLong(c.x(), c.y(), c.z()));
	}

	/** The way found so far: the next part keeps clear of it. */
	void take(RailPlanner.Cell c) {
		for (int dy = -2; dy <= 2; dy++) taken.add(BlockPos.asLong(c.x(), c.y() + dy, c.z()));
	}

	@Override
	public double cost(int x, int y, int z) {
		if (taken.contains(BlockPos.asLong(x, y, z))) return -1;
		return known.computeIfAbsent(BlockPos.asLong(x, y, z), k -> look(x, y, z));
	}

	/** The world as it is now (a rail is laid some time after the way was found). */
	double look(int x, int y, int z) {
		BlockState below = level.getBlockState(pos.set(x, y - 1, z));
		double cost;
		if (below.is(Blocks.DIRT_PATH)) {
			cost = PATH_GROUND;
		} else if (clear(below)) {
			cost = work.bridges ? bridge(x, y, z) : -1;
			if (cost < 0) return -1;
			bridges.add(BlockPos.asLong(x, y, z));
		} else if (clearing.canFell(pos, below) || below.hasBlockEntity() || below.is(Blocks.MAGMA_BLOCK) || !Block.canSupportRigidBlock(level, pos)) {
			return -1;
		} else {
			cost = natural(below) ? 0 : BUILT_GROUND;
		}
		BlockState at = level.getBlockState(pos.set(x, y, z));
		if (!at.is(ModBlocks.RAIL_STAKE)) {
			double c = inTheWay(at);
			if (c < 0) return -1;
			cost += c;
		} else if (!work.stakes.contains(pos)) {
			return -1;
		}
		BlockState above = level.getBlockState(pos.set(x, y + 1, z));
		double c = inTheWay(above);
		if (c < 0) return -1;
		cost += c;
		for (BoundingBox site : sites) if (site.isInside(x, y, z)) return -1;
		return level.mayInteract(owner, pos.set(x, y, z)) ? cost : -1;
	}

	/** What it costs to clear the block at {@link #pos}, negative where it stays. */
	private double inTheWay(BlockState state) {
		if (clear(state)) return leaves(state) ? LEAVES : 0;
		if (clearing.canMove(state)) return TORCH;
		return clearing.canFell(pos, state) ? TREE : -1;
	}

	/** Nothing under the rail: what a bridge costs here, negative where it would be too high. */
	private double bridge(int x, int y, int z) {
		for (int depth = 1; depth <= OVER_GROUND; depth++) {
			BlockState s = level.getBlockState(pos.set(x, y - 1 - depth, z));
			if (s.getFluidState().is(FluidTags.WATER)) return depth <= OVER_WATER ? BRIDGE + BRIDGE_DEPTH * depth : -1;
			if (!clear(s)) return s.getFluidState().isEmpty() ? BRIDGE_DRY + BRIDGE_DEPTH * depth : -1;
		}
		return -1;
	}

	@Override
	public boolean headroom(int x, int y, int z) {
		return inTheWay(level.getBlockState(pos.set(x, y + 2, z))) >= 0;
	}

	/** Free, or something that gives way: grass, flowers, snow, the leaves of a tree. */
	static boolean clear(BlockState state) {
		if (state.isAir()) return true;
		if (!state.getFluidState().isEmpty() || state.getBlock() instanceof BaseFireBlock) return false;
		return state.canBeReplaced() || state.is(BlockTags.FLOWERS) || state.getBlock() instanceof SnowLayerBlock || leaves(state);
	}

	/** Leaves that grew, not placed by a player. */
	static boolean leaves(BlockState state) {
		return state.is(BlockTags.LEAVES) && state.hasProperty(BlockStateProperties.PERSISTENT) && !state.getValue(BlockStateProperties.PERSISTENT);
	}

	static boolean natural(BlockState s) {
		return s.is(BlockTags.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM) || s.is(BlockTags.SAND)
				|| s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.NYLIUM)
				|| s.is(BlockTags.MOSS_BLOCKS) || s.is(BlockTags.ICE) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)
				|| s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CALCITE) || s.is(Blocks.MUD) || s.is(Blocks.END_STONE)
				|| s.is(Blocks.SOUL_SAND) || s.is(Blocks.SOUL_SOIL);
	}
}
