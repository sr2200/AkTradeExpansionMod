package com.akf.tradeexpansion.railway;

import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;

/**
 * C-9 (v2.34): tunnels. Only natural stone and earth is dug away, and only where all that touches it is natural too or
 * open to the sky: no water or lava comes in, no cave is opened, and neither a house (of stone or earth too: there is a
 * roof over the air inside) nor anything standing on the block is touched.
 */
final class RailDigging {
	private final ServerLevel level;
	private final ServerPlayer owner;
	private final RailWorks.Work work;
	private final Map<Long, Boolean> known = new HashMap<>();

	RailDigging(ServerLevel level, ServerPlayer owner, RailWorks.Work work) {
		this.level = level;
		this.owner = owner;
		this.work = work;
	}

	static boolean natural(BlockState s) {
		return RailTerrain.natural(s) || s.is(ConventionalBlockTags.ORES) || s.is(Blocks.DRIPSTONE_BLOCK);
	}

	boolean canDig(BlockPos pos, BlockState state) {
		if (!work.options.dig() || !natural(state) || state.hasBlockEntity()) return false;
		return known.computeIfAbsent(pos.asLong(), k -> look(BlockPos.of(k)));
	}

	private boolean look(BlockPos pos) {
		if (level.dimensionType().hasCeiling() || !level.mayInteract(owner, pos)) return false;
		for (Direction d : Direction.values()) {
			BlockPos n = pos.relative(d);
			if (!beside(n, level.getBlockState(n), d)) return false;
		}
		return true;
	}

	/** {@code s} at {@code n}, in the direction {@code d} from the block dug away, does not mind. */
	private boolean beside(BlockPos n, BlockState s, Direction d) {
		if (!s.getFluidState().isEmpty()) return false;
		if (RailTerrain.clear(s)) return open(n);
		if (d == Direction.UP) return natural(s) && !(s.getBlock() instanceof FallingBlock);
		if (natural(s) || s.is(Blocks.BEDROCK) || s.is(Blocks.DIRT_PATH) || RailClearing.log(s)) return true;
		if (s.getBlock() instanceof BaseRailBlock rail) return !leans(s.getValue(rail.getShapeProperty()), d.getOpposite());
		if (s.getBlock() instanceof BaseTorchBlock) { // one that hangs on the block would fall
			return !(s.getBlock() instanceof WallTorchBlock && s.getValue(WallTorchBlock.FACING) == d
					|| s.getBlock() instanceof RedstoneWallTorchBlock && s.getValue(RedstoneWallTorchBlock.FACING) == d);
		}
		BlockState above = level.getBlockState(n.above());
		return above.getBlock() instanceof BaseRailBlock || above.is(Blocks.REDSTONE_TORCH); // a bridge
	}

	/** A rail of this shape goes up towards {@code to}: it falls off without the block there. */
	private static boolean leans(RailShape shape, Direction to) {
		return switch (shape) {
			case ASCENDING_EAST -> to == Direction.EAST;
			case ASCENDING_WEST -> to == Direction.WEST;
			case ASCENDING_NORTH -> to == Direction.NORTH;
			case ASCENDING_SOUTH -> to == Direction.SOUTH;
			default -> false;
		};
	}

	/** Under the sky (leaves do not count), or in a tunnel of a railway. */
	private boolean open(BlockPos p) {
		if (p.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ())) return true;
		for (int down = 0; down <= 3; down++) if (level.getBlockState(p.below(down)).getBlock() instanceof BaseRailBlock) return true;
		return false;
	}

	/** Digs the block at {@code pos} away if it may be; what it gives goes into the container. */
	boolean dig(BlockPos pos, Container chest) {
		BlockState state = level.getBlockState(pos);
		if (!canDig(pos, state)) return false;
		for (ItemStack drop : Block.getDrops(state, level, pos, null, owner, new ItemStack(Items.DIAMOND_PICKAXE))) RailChest.store(level, chest, drop, pos);
		level.destroyBlock(pos, false);
		work.dug++;
		return true;
	}
}
