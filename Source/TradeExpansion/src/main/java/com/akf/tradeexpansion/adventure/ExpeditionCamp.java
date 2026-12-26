package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.block.MarketStallBlockEntity;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Optional;

/**
 * AB-24 (v1.74): the camp of an expedition. Once in each generation of a resource world a small camp with a stall and a
 * trader is set up near the first player there: it sells supplies and buys what was found. Its market
 * ({@link com.akf.tradeexpansion.market.MarketOrigin#CAMP}) goes with the generation.
 */
public final class ExpeditionCamp {
	/** The camp reaches this far from its middle. */
	private static final int HALF = 2;
	/** Free blocks needed above the ground. */
	private static final int HEIGHT = 5;
	/** The ground may lie this much lower in places (filled up). */
	private static final int MAX_FILL = 2;
	/** Kept clear of portals (the way back). */
	private static final int PORTAL_GAP = 3;
	/** How far from the player's height the ground is looked for under a ceiling (the Nether). */
	private static final int CEILING_SEARCH = 12;
	/** Seconds until a place is looked for again after none was found. */
	private static final int RETRY_SECONDS = 10;

	private ExpeditionCamp() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	/** Called about once a second, before {@link Expeditions#available()} is looked at. */
	static void tick(MinecraftServer server) {
		MarketRegistry registry = MarketRegistry.get(server);
		for (Market market : List.copyOf(registry.all())) {
			if (market.isCamp() && gone(server, market)) {
				registry.remove(market.id());
				TradeExpansion.LOGGER.info("The camp #{} in {} is gone with its world", market.id(), market.dimension().identifier());
			}
		}
		Expeditions.Bridge bridge = Expeditions.bridge();
		if (bridge == null) return;
		for (Expeditions.Kind kind : Expeditions.Kind.values()) {
			bridge.world(server, kind).filter(Expeditions.World::open).ifPresent(world -> look(server, registry, world));
		}
	}

	/** Whether the world the camp stood in is no more. Unknown (kept) while the server starts or the expeditions are off. */
	private static boolean gone(MinecraftServer server, Market market) {
		if (!Expeditions.installed()) return true;
		Expeditions.Bridge bridge = Expeditions.bridge();
		if (bridge == null) return false;
		for (Expeditions.Kind kind : Expeditions.Kind.values()) {
			Expeditions.World world = bridge.world(server, kind).orElse(null);
			if (world == null || !world.dimension().equals(market.dimension())) continue;
			return !world.open() || ExpeditionData.get(server).camp(world.dimension().identifier().toString(), world.generation()) != market.id();
		}
		return false;
	}

	private static void look(MinecraftServer server, MarketRegistry registry, Expeditions.World world) {
		ServerLevel level = server.getLevel(world.dimension());
		if (level == null) return;
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator() && p.isAlive()).toList();
		if (players.isEmpty()) return;
		ExpeditionData data = ExpeditionData.get(server);
		String dimension = world.dimension().identifier().toString();
		long id = data.camp(dimension, world.generation());
		if (id == ExpeditionData.NO_CAMP) {
			if (!config().expeditionCamp) return;
			ServerPlayer player = players.getFirst();
			if (!data.lookForCamp(dimension, world.generation(), server.getTickCount(), RETRY_SECONDS * 20)) return;
			Site site = find(level, player).orElse(null);
			if (site == null) return;
			id = build(level, registry, site).id();
			data.setCamp(dimension, world.generation(), id);
			TradeExpansionConfig.logPlay("Camp market #{} put up at {} in {} generation {}", id, site.center().toShortString(), dimension, world.generation());
		}
		Market camp = registry.get(id);
		if (camp == null) return; // deleted by a command: not made again in this generation
		for (ServerPlayer player : players) {
			if (!data.addMap(dimension, world.generation(), "camp/" + player.getUUID())) continue;
			BlockPos at = camp.center();
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.expedition.camp", at.getX(), at.getY(), at.getZ())
					.withStyle(ChatFormatting.GREEN));
		}
	}

	// ---- the place ----

	/** @param center the block above the ground in the middle; @param front where the stall faces */
	private record Site(BlockPos center, Direction front) {
	}

	/** A flat place near {@code player}, the nearest first. */
	private static Optional<Site> find(ServerLevel level, ServerPlayer player) {
		BlockPos from = player.blockPosition();
		for (int radius = 8; radius <= 24; radius += 4) {
			int points = radius * 2;
			for (int i = 0; i < points; i++) {
				double angle = 2 * Math.PI * i / points;
				int x = from.getX() + (int) Math.round(Math.cos(angle) * radius);
				int z = from.getZ() + (int) Math.round(Math.sin(angle) * radius);
				BlockPos center = ground(level, x, z, from.getY());
				if (center == null) continue;
				return Optional.of(new Site(center, Direction.getApproximateNearest(from.getX() - x, 0, from.getZ() - z)));
			}
		}
		return Optional.empty();
	}

	/** The middle of a camp around ({@code x}, {@code z}), or {@code null} when it does not fit there. */
	private static BlockPos ground(ServerLevel level, int x, int z, int playerY) {
		int reach = HALF + PORTAL_GAP;
		for (int dx = -reach; dx <= reach; dx += reach) {
			for (int dz = -reach; dz <= reach; dz += reach) {
				BlockPos at = new BlockPos(x + dx, playerY, z + dz);
				if (!level.isLoaded(at) || !level.getWorldBorder().isWithinBounds(at)) return null;
			}
		}
		if (!level.dimensionType().hasCeiling()) {
			int y = Integer.MIN_VALUE;
			for (int dx = -HALF; dx <= HALF; dx++) {
				for (int dz = -HALF; dz <= HALF; dz++) y = Math.max(y, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz));
			}
			BlockPos center = new BlockPos(x, y, z);
			return fits(level, center) ? center : null;
		}
		for (int i = 0; i <= 2 * CEILING_SEARCH; i++) { // 0, -1, 1, -2, 2 ...
			BlockPos center = new BlockPos(x, playerY + (i % 2 == 0 ? i / 2 : -(i + 1) / 2), z);
			if (fits(level, center)) return center;
		}
		return null;
	}

	private static boolean fits(ServerLevel level, BlockPos center) {
		if (center.getY() - 1 - MAX_FILL < level.getMinY() || center.getY() + HEIGHT > level.getMaxY()) return false;
		for (BlockPos column : BlockPos.betweenClosed(center.offset(-HALF, 0, -HALF), center.offset(HALF, 0, HALF))) {
			int depth = 0;
			while (depth <= MAX_FILL && free(level.getBlockState(column.below(1 + depth)))) depth++;
			if (depth > MAX_FILL) return false;
			BlockPos ground = column.below(1 + depth);
			if (!level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)) return false;
			for (int h = 0; h < HEIGHT; h++) {
				if (!free(level.getBlockState(column.above(h)))) return false;
			}
		}
		int reach = HALF + PORTAL_GAP;
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-reach, -2, -reach), center.offset(reach, HEIGHT, reach))) {
			if (isPortal(level.getBlockState(pos))) return false;
		}
		return level.getEntitiesOfClass(Player.class, box(center)).isEmpty();
	}

	private static AABB box(BlockPos center) {
		return AABB.encapsulatingFullBlocks(center.offset(-HALF, 0, -HALF), center.offset(HALF, HEIGHT - 1, HALF));
	}

	/** Air, or something small that may go (grass, snow); no water or lava. */
	private static boolean free(BlockState state) {
		return state.getFluidState().isEmpty() && (state.isAir() || state.canBeReplaced());
	}

	private static boolean isPortal(BlockState state) {
		return state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.NETHERITE_BLOCK)
				|| BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("ak_spare_earth");
	}

	// ---- the camp ----

	private static Market build(ServerLevel level, MarketRegistry registry, Site site) {
		BlockPos center = site.center();
		Direction front = site.front();
		BlockState ground = (level.dimensionType().hasCeiling() ? Blocks.NETHERRACK : Blocks.COARSE_DIRT).defaultBlockState();
		int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
		for (BlockPos column : BlockPos.betweenClosed(center.offset(-HALF, 0, -HALF), center.offset(HALF, 0, HALF))) {
			for (int h = HEIGHT - 1; h >= 0; h--) {
				BlockPos pos = column.above(h);
				if (!level.getBlockState(pos).isAir()) level.setBlock(pos, Blocks.AIR.defaultBlockState(), quiet);
			}
			for (int depth = 1; depth <= MAX_FILL && free(level.getBlockState(column.below(depth))); depth++) {
				level.setBlock(column.below(depth), ground, Block.UPDATE_ALL);
			}
		}
		// the tent: four posts and a striped roof over the stall
		for (int side : new int[]{-HALF, HALF}) {
			for (int out : new int[]{-HALF, 0}) {
				for (int h = 0; h < 3; h++) level.setBlock(at(site, side, h, out), Blocks.SPRUCE_FENCE.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		for (int side = -HALF; side <= HALF; side++) {
			BlockState wool = Blocks.WOOL.pick(side % 2 == 0 ? DyeColor.RED : DyeColor.WHITE).defaultBlockState();
			for (int out = -HALF; out <= 0; out++) level.setBlock(at(site, side, 3, out), wool, Block.UPDATE_ALL);
		}
		BlockState lantern = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
		level.setBlock(at(site, -1, 2, 0), lantern, Block.UPDATE_ALL);
		level.setBlock(at(site, 1, 2, 0), lantern, Block.UPDATE_ALL);
		level.setBlock(at(site, -1, 0, -1), Blocks.CRAFTING_TABLE.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(at(site, 1, 0, -1), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(at(site, HALF, 0, HALF), Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);

		BlockPos stallPos = at(site, 0, 0, -1);
		level.setBlock(stallPos, ModBlocks.MARKET_STALL.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, front), Block.UPDATE_ALL);
		Market market = registry.foundCamp(level, stallPos);
		if (level.getBlockEntity(stallPos) instanceof MarketStallBlockEntity stall) {
			stall.setCamp(market);
			if (TradeExpansionConfig.get().trader.spawnOnOpen) stall.ensureTrader(level, market.id());
		}
		return market;
	}

	/** {@code side} blocks to the right, {@code up} above the ground and {@code out} to the front of the middle. */
	private static BlockPos at(Site site, int side, int up, int out) {
		return site.center().relative(site.front().getClockWise(), side).above(up).relative(site.front(), out);
	}
}
