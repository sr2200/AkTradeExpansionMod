package com.akf.tradeexpansion.railway;

import com.akf.tradeexpansion.core.RailMath;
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
import net.minecraft.world.level.block.BaseRailBlock;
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
 * trees give way (and, where the player allows it, whole trees and torches: {@link RailClearing}, and natural stone and earth: {@link RailDigging}), and a dirt path under a rail becomes dirt. Water and dips are crossed on bridges of the blocks in the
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
	/** Each block dug away: over a hill rather than through it, unless that is a long way. */
	private static final double DIG = 2;
	private static final double BRIDGE = 0.6;
	private static final double BRIDGE_DEPTH = 0.4;
	/** Over the ground a bridge is for dips: going around a torch or a fence is better than climbing over it. */
	private static final double BRIDGE_DRY = 2.5;
	/** How high a bridge may be over water, and over the ground. */
	private static final int OVER_WATER = 4;
	/** In the middle of water: a boat with its rider passes below. Near the bank the bridge may be lower. */
	private static final int OVER_BOAT = 3;
	private static final int OVER_GROUND = 3;
	/** "High bridges": over both. */
	private static final int HIGH = 10;
	/** Another railway under a bridge: three blocks free for a cart with a rider, also on a slope. */
	private static final int OVER_RAIL = 3;
	/** Chunks loaded around one that is needed. */
	private static final int AHEAD = 2;
	/** Blocks around a place that have to be loaded: with trees to cut, the whole tree. */
	private static final int AROUND = 1;
	private static final int AROUND_TREE = 8;

	private final ServerLevel level;
	private final ServerPlayer owner;
	private final RailWorks.Work work;
	private final TicketType ticket;
	/** A bridge was refused because of boats. */
	private boolean boats;
	private final List<BoundingBox> sites = new ArrayList<>();
	final RailClearing clearing;
	final RailDigging digging;
	/** Looks again with low bridges: with high ones there were too many ways to look at. */
	private boolean low;
	/** Looks again with bridges no boat passes under: there is no other way. Also while laying, as the way is known. */
	private boolean noBoats;
	private final Map<Long, Double> known = new HashMap<>();
	private final Set<Long> taken = new HashSet<>();
	/** Places looked at that have no ground (kept, as the chunks may be gone by the time the way is known). */
	private final Map<Long, Integer> bridges = new HashMap<>();
	/** Blocks looked at that can be dug away. */
	private final Set<Long> digs = new HashSet<>();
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
		digging = new RailDigging(level, owner, work);
	}

	/** Loaded, or asked for with the chunks around (some of them are needed next). */
	@Override
	public boolean ready(int x, int z) {
		var chunks = level.getChunkSource();
		int r = work.options.trees() ? AROUND_TREE : AROUND;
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

	/**
	 * Nothing was found: asks less of the bridges from now on, first that they are not high (only where there was too much
	 * to look at, {@code limit}), then that boats pass below. False when there is nothing left to give up.
	 */
	boolean lower(boolean limit) {
		if (limit && !low && work.options.high()) low = true;
		else if (!noBoats && work.bridges && boats) noBoats = true;
		else return false;
		known.clear();
		bridges.clear();
		return true;
	}

	boolean boatsPass() {
		return !noBoats;
	}

	/** For laying: the way was found before, maybe with bridges no boat passes under. */
	RailTerrain laying() {
		noBoats = true;
		return this;
	}

	/** Water a boat comes along: water all around, open above. */
	private boolean boats(int x, int y, int z) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (!level.getFluidState(pos.set(x + dx, y, z + dz)).is(FluidTags.WATER) || !clear(level.getBlockState(pos.set(x + dx, y + 1, z + dz)))) return false;
			}
		}
		return true;
	}

	/** How deep the ground (also that of water, with high bridges) lies under the bridge at this rail (1: right below it). */
	int depth(RailPlanner.Cell c) {
		return bridges.getOrDefault(BlockPos.asLong(c.x(), c.y(), c.z()), 0);
	}

	/** What the way found takes. */
	RailNeeds needs(List<RailPlanner.Cell> way, int sinceBooster, int sinceLight, int sincePillar) {
		int boosters = 0, blocks = 0, lights = 0, dug = 0;
		Set<RailClearing.Tree> trees = new HashSet<>();
		int[] away = RailPlanner.fromSlopes(way);
		for (int i = 0; i < way.size(); i++) {
			RailPlanner.Cell c = way.get(i), next = i + 1 < way.size() ? way.get(i + 1) : null;
			boolean bridge = bridged(c);
			if (bridge) {
				blocks++;
				if (work.options.high() && ++sincePillar >= RailTrackside.PILLAR_EVERY && depth(c) >= RailTrackside.PILLAR_FROM && depth(c) <= RailTrackside.PILLAR_MAX) {
					blocks += depth(c) - 1;
					sincePillar = 0;
				}
			}
			for (int up = 0; up <= (RailPlanner.low(c, next) ? 2 : 1); up++) {
				pos.set(c.x(), c.y() + up, c.z());
				RailClearing.Tree tree = clearing.known(pos);
				if (tree != null) trees.add(tree);
				if (digs.contains(pos.asLong())) dug++;
			}
			boolean tunnel = digs.contains(BlockPos.asLong(c.x(), c.y() + 1, c.z()));
			sinceLight++;
			if (RailPlanner.shape(c, next).straight() && sinceBooster >= RailMath.boostEvery(away[i])) {
				boosters++;
				if (bridge) blocks++;
				if (tunnel) dug++; // the niche for the torch
				sinceBooster = 0;
			} else {
				sinceBooster++;
				if (!bridge && (work.options.lights() || tunnel) && sinceLight >= RailTrackside.LIGHT_EVERY) {
					lights++;
					if (tunnel) dug++;
					sinceLight = 0;
				}
			}
		}
		return new RailNeeds(way.size() - boosters, boosters, blocks, lights, trees.size(), dug);
	}

	/** There is no ground under this rail. */
	boolean bridged(RailPlanner.Cell c) {
		return depth(c) > 0;
	}

	/** The way found so far: the next part keeps clear of it. */
	void take(RailPlanner.Cell c) {
		for (int dy = 1 - RailPlanner.APART; dy < RailPlanner.APART; dy++) taken.add(BlockPos.asLong(c.x(), c.y() + dy, c.z()));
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
		if (clearing.canFell(pos, state)) return TREE;
		if (!digging.canDig(pos, state)) return -1;
		digs.add(pos.asLong());
		return DIG;
	}

	/** Nothing under the rail: what a bridge costs here, negative where it would be too high. */
	private double bridge(int x, int y, int z) {
		boolean high = work.options.high() && !low;
		for (int depth = 1; depth <= (high ? HIGH : OVER_GROUND); depth++) {
			BlockState s = level.getBlockState(pos.set(x, y - 1 - depth, z));
			if (clear(s)) continue;
			boolean water = s.getFluidState().is(FluidTags.WATER);
			if (water ? depth > (high ? HIGH : OVER_WATER) : !s.getFluidState().isEmpty()) return -1;
			if (water && depth < OVER_BOAT && !noBoats && boats(x, y - 1 - depth, z)) {
				boats = true;
				return -1;
			}
			if (s.getBlock() instanceof BaseRailBlock && depth < OVER_RAIL) return -1;
			int bottom = depth;
			if (water && high) while (bottom <= RailTrackside.PILLAR_MAX && level.getFluidState(pos.set(x, y - 1 - bottom, z)).is(FluidTags.WATER)) bottom++;
			bridges.put(BlockPos.asLong(x, y, z), bottom);
			return (water ? BRIDGE : BRIDGE_DRY) + BRIDGE_DEPTH * Math.min(depth, OVER_GROUND);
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
