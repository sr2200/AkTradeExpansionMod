package com.akf.tradeexpansion.development;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.data.WorkGoals;
import com.akf.tradeexpansion.market.Market;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * AC-5 (v1.57): the decor of a finished work site. Each time a site's level rises, a small plot ({@link WorkGoals.Decor}:
 * a field, a pen, a log pile...) is put up on a free, flat place near the market, found like the buildings' places
 * ({@link SiteFinder#findPlot}). Nothing is built over: when there is no place, nothing is put up. The plots are not
 * remembered, protected or rebuilt; they are only for looks.
 */
public final class WorkSiteDecor {
	/** The plots keep this far from the market center, leaving the places next to the stalls to the buildings. */
	public static final int MIN_DISTANCE = 10;

	private WorkSiteDecor() {
	}

	/** What a placed plot changed: its box and each changed block's state before (to undo it in the tests). */
	public record Placed(BoundingBox box, Map<BlockPos, BlockState> before) {
	}

	/** Why {@code decor} cannot be used (unknown block, a key that is not one character...), {@code null} when it can. */
	public static String problem(WorkGoals.Decor decor) {
		if (decor.layers().isEmpty() && decor.ground().isEmpty()) return "no layers";
		if (decor.width() == 0 || decor.depth() == 0) return "empty rows";
		if (decor.width() > 16 || decor.depth() > 16 || decor.height() > 8) return "larger than 16 × 8 × 16";
		for (Map.Entry<String, String> e : decor.key().entrySet()) {
			if (e.getKey().length() != 1 || e.getKey().equals(" ")) return "key \"" + e.getKey() + "\" is not one character (other than a space)";
			try {
				parse(e.getValue());
			} catch (CommandSyntaxException ex) {
				return "block \"" + e.getValue() + "\": " + ex.getMessage();
			}
		}
		List<List<String>> all = new ArrayList<>(decor.layers());
		all.add(decor.ground());
		for (List<String> rows : all) {
			for (String row : rows) {
				for (char ch : row.toCharArray()) {
					if (ch != ' ' && !decor.key().containsKey(String.valueOf(ch))) return "\"" + ch + "\" is not in the key";
				}
			}
		}
		return null;
	}

	private static BlockState parse(String state) throws CommandSyntaxException {
		return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, state, false).blockState();
	}

	/**
	 * Puts up {@code decor} near {@code market}.
	 *
	 * @return what was changed, {@code null} when there was no place (or the decor's blocks are unknown)
	 */
	public static Placed place(ServerLevel level, Market market, WorkGoals.Decor decor) {
		Map<Character, BlockState> key = new LinkedHashMap<>();
		try {
			for (Map.Entry<String, String> e : decor.key().entrySet()) key.put(e.getKey().charAt(0), parse(e.getValue()));
		} catch (CommandSyntaxException | IndexOutOfBoundsException ex) {
			return null;
		}
		int w = decor.width();
		int d = decor.depth();
		SiteFinder.Site site = SiteFinder.findPlot(level, market, new Vec3i(w, decor.height(), d), MIN_DISTANCE);
		if (site == null) return null;

		Map<BlockPos, BlockState> before = new LinkedHashMap<>();
		List<BlockPos> changed = new ArrayList<>();
		int flags = Block.UPDATE_ALL;
		java.util.function.BiConsumer<BlockPos, BlockState> set = (pos, state) -> {
			before.putIfAbsent(pos.immutable(), level.getBlockState(pos));
			level.setBlock(pos, state, flags);
			changed.add(pos.immutable());
		};
		int floorY = site.floorY();
		for (int lx = 0; lx < w; lx++) {
			for (int lz = 0; lz < d; lz++) {
				BlockPos column = column(site, lx, lz);
				// The ground: a column lower than the floor gets dirt, then the decor's own ground (farmland, water).
				BlockPos under = column.atY(floorY - 1);
				char ground = WorkGoals.Decor.at(decor.ground(), lx, lz);
				if (ground != ' ') set.accept(under, key.get(ground).rotate(site.rotation()));
				else if (SiteFinder.replaceable(level.getBlockState(under), false)) set.accept(under, Blocks.DIRT.defaultBlockState());
				for (int layer = 0; layer < decor.layers().size(); layer++) {
					char ch = WorkGoals.Decor.at(decor.layers().get(layer), lx, lz);
					if (ch != ' ') set.accept(column.atY(floorY + layer), key.get(ch).rotate(site.rotation()));
				}
			}
		}
		// Shapes and neighbours as a placed template would have them (fences join, lanterns check their support).
		for (BlockPos pos : changed) {
			BlockState state = level.getBlockState(pos);
			BlockState shaped = Block.updateFromNeighbourShapes(state, level, pos);
			if (!shaped.equals(state)) level.setBlock(pos, shaped, flags);
		}
		for (BlockPos pos : changed) level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
		BoundingBox box = site.box();
		return new Placed(new BoundingBox(box.minX(), floorY - 1, box.minZ(), box.maxX(), box.maxY(), box.maxZ()), before);
	}

	/** The world position (at the site's floor) of the decor's cell ({@code lx}, {@code lz}). */
	private static BlockPos column(SiteFinder.Site site, int lx, int lz) {
		return site.origin().offset(StructureTemplate.transform(new BlockPos(lx, 0, lz), Mirror.NONE, site.rotation(), BlockPos.ZERO));
	}

	/**
	 * Puts up the decor of the site {@code id} (just raised) when it has one and {@code villager.goalDecor} is on.
	 *
	 * @return what was changed, {@code null} when nothing was put up
	 */
	public static Placed onSiteRaised(ServerLevel level, Market market, net.minecraft.resources.Identifier id) {
		if (!com.akf.tradeexpansion.config.TradeExpansionConfig.get().villager.goalDecor) return null;
		WorkGoals.Definition def = WorkGoals.get(id);
		if (def == null || def.decor().isEmpty()) return null;
		Placed placed = place(level, market, def.decor().get());
		if (com.akf.tradeexpansion.config.TradeExpansionConfig.get().log.trades) {
			if (placed == null) TradeExpansion.LOGGER.info("Market #{}: no place for the decor of the work site {}", market.id(), id);
			else TradeExpansion.LOGGER.info("Market #{}: put up the decor of the work site {} at {}", market.id(), id, placed.box());
		}
		return placed;
	}
}
