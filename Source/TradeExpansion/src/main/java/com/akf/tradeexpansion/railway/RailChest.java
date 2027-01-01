package com.akf.tradeexpansion.railway;

import com.akf.tradeexpansion.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.Set;

/** C-9: the container beside a station, and the material for railways in it. */
final class RailChest {
	/** What bridges are built of besides planks and wooden slabs: cheap stone, nothing anybody keeps for decoration. */
	private static final Set<Item> BRIDGE_BLOCKS = Set.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.STONE_BRICKS, Items.STONE, Items.ANDESITE,
			Items.DIORITE, Items.GRANITE, Items.DEEPSLATE, Items.COBBLESTONE_SLAB, Items.COBBLED_DEEPSLATE_SLAB, Items.STONE_BRICK_SLAB);

	private RailChest() {
	}

	static boolean loaded(ServerLevel level, ChunkPos center, int radius) {
		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) if (level.getChunkSource().getChunkNow(center.x() + x, center.z() + z) == null) return false;
		}
		return true;
	}

	/** The container beside the station (or on or under it), one with rails first; null without one. */
	static Container find(ServerLevel level, BlockPos station, boolean onlyLoaded) {
		if (onlyLoaded && !loaded(level, ChunkPos.containing(station), 0)) return null;
		Container first = null;
		for (Direction d : Direction.values()) {
			BlockPos p = station.relative(d);
			if (!level.getBlockState(p).hasBlockEntity() || level.getBlockState(p).is(ModBlocks.SHOP_SHELF)) continue;
			Container c = HopperBlockEntity.getContainerAt(level, p);
			if (c == null) continue;
			if (c.countItem(Items.RAIL) > 0) return c;
			if (first == null) first = c;
		}
		return first;
	}

	static boolean boosters(Container chest) {
		return chest.countItem(Items.POWERED_RAIL) > 0 && chest.countItem(Items.REDSTONE_TORCH) > 0;
	}

	static boolean isBlock(ItemStack stack) {
		return stack.is(ItemTags.PLANKS) || stack.is(ItemTags.WOODEN_SLABS) || BRIDGE_BLOCKS.contains(stack.getItem());
	}

	private static boolean isFull(ItemStack stack) {
		return isBlock(stack) && stack.getItem() instanceof BlockItem item && !(item.getBlock() instanceof SlabBlock);
	}

	static int blocks(Container chest) {
		int n = 0;
		for (int slot = 0; slot < chest.getContainerSize(); slot++) if (isBlock(chest.getItem(slot))) n += chest.getItem(slot).getCount();
		return n;
	}

	/** Blocks for pillars: no slabs. */
	static int fullBlocks(Container chest) {
		int n = 0;
		for (int slot = 0; slot < chest.getContainerSize(); slot++) if (isFull(chest.getItem(slot))) n += chest.getItem(slot).getCount();
		return n;
	}

	static BlockState takeBlock(Container chest, boolean full) {
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			ItemStack stack = chest.getItem(slot);
			if (!(full ? isFull(stack) : isBlock(stack)) || !(stack.getItem() instanceof BlockItem item)) continue;
			BlockState state = item.getBlock().defaultBlockState();
			if (state.hasProperty(SlabBlock.TYPE)) state = state.setValue(SlabBlock.TYPE, SlabType.TOP); // a rail does not lie on a lower slab
			chest.removeItem(slot, 1);
			chest.setChanged();
			return state;
		}
		throw new IllegalStateException("no blocks for the bridge"); // the callers looked
	}

	static void take(Container chest, Item item) {
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			if (chest.getItem(slot).is(item)) {
				chest.removeItem(slot, 1);
				chest.setChanged();
				return;
			}
		}
	}

	/** Into the container; what does not fit drops at {@code at}. */
	static void store(ServerLevel level, Container chest, ItemStack stack, BlockPos at) {
		ItemStack left = chest == null ? stack : HopperBlockEntity.addItem(null, chest, stack, null);
		if (!left.isEmpty()) Block.popResource(level, at, left);
	}
}
