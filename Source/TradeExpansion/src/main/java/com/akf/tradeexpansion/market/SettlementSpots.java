package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.SpotMath;
import com.akf.tradeexpansion.notebook.LedgerService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AD-4: suggests where to found a settlement (using a settlement permit, {@code /aktradeex where suggest}, the map page of
 * the merchant's notebook). Overworld only. The ground is judged by what the generator would make, so no chunk is loaded
 * or generated; markets the player does not know rule spots out but are never named.
 */
public final class SettlementSpots {
	private static final int COUNT = 3;
	/** Spots whose ground is looked at for one suggestion. */
	private static final int SAMPLES = 24;
	/** The ground is also looked at this many blocks to each side. */
	private static final int SIDE = 24;
	private static final int CACHE = 1024;
	private static final String[] DIRECTIONS = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};

	/** Ground of the spots looked at (chunk to {@link SpotMath#ground}); it never changes in a world. */
	private static final Map<Long, Double> GROUND = new LinkedHashMap<>(16, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, Double> eldest) {
			return size() > CACHE;
		}
	};

	private SettlementSpots() {
	}

	/** A suggested spot and why ("between A and B"). */
	public record Suggestion(int x, int z, Component reason) {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> GROUND.clear());
	}

	/** Whether spots can be suggested where the player is. */
	public static boolean available(ServerPlayer player) {
		return SettlementService.available() && player.level().dimension() == Level.OVERWORLD;
	}

	/** The best spots around the player, best first (none where settlements cannot be founded). */
	public static List<Suggestion> suggest(ServerPlayer player) {
		if (!available(player)) return List.of();
		ServerLevel level = player.level();
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Set<Long> known = LedgerService.knownMarkets(player);
		TradeExpansionConfig.Distance distance = TradeExpansionConfig.get().distance;
		double min = Math.max(distance.minNewMarketDistance, distance.mergeRadius);
		List<SpotMath.Place> markets = registry.inDimension(level.dimension()).stream()
				.map(m -> new SpotMath.Place(m.id(), m.center().getX(), m.center().getZ(), known.contains(m.id()))).toList();
		List<SpotMath.Spot> candidates = SpotMath.candidates(markets, player.getX(), player.getZ(), min).stream()
				.filter(s -> level.getWorldBorder().isWithinBounds(new BlockPos(s.x(), 0, s.z()))).toList();
		List<Suggestion> out = new ArrayList<>();
		for (SpotMath.Spot s : SpotMath.pick(candidates, COUNT, min, SAMPLES, s -> ground(level, s.x(), s.z()))) {
			out.add(new Suggestion(s.x(), s.z(), reason(registry, s)));
		}
		return out;
	}

	private static double ground(ServerLevel level, int x, int z) {
		long key = ChunkPos.pack(x >> 4, z >> 4);
		Double cached = GROUND.get(key);
		if (cached != null) return cached;
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		RandomState random = level.getChunkSource().randomState();
		int[][] at = {{0, 0}, {SIDE, 0}, {-SIDE, 0}, {0, SIDE}, {0, -SIDE}};
		int[] heights = new int[at.length];
		for (int i = 0; i < at.length; i++) {
			heights[i] = generator.getFirstFreeHeight(x + at[i][0], z + at[i][1], Heightmap.Types.OCEAN_FLOOR_WG, level, random);
			if (heights[0] < generator.getSeaLevel()) break; // under water: no need for the rest (about 1 ms each)
		}
		double ground = SpotMath.ground(heights, generator.getSeaLevel());
		GROUND.put(key, ground);
		return ground;
	}

	private static Component reason(MarketRegistry registry, SpotMath.Spot spot) {
		List<Component> names = spot.near().stream().map(registry::get).map(MarketNames::name).toList();
		return switch (names.size()) {
			case 0 -> Component.translatable("message.ak_trade_expansion.spots.free");
			case 1 -> Component.translatable("message.ak_trade_expansion.spots.near", names.get(0));
			default -> Component.translatable("message.ak_trade_expansion.spots." + (spot.between() ? "between" : "near_both"), names.get(0), names.get(1));
		};
	}

	/** The chat lines: the spots with direction, distance and reason, or why there are none. */
	public static List<Component> describe(ServerPlayer player) {
		if (!SettlementService.available()) return List.of(message("unavailable").withStyle(ChatFormatting.RED));
		if (!available(player)) return List.of(message("overworld_only").withStyle(ChatFormatting.RED));
		List<Suggestion> spots = suggest(player);
		if (spots.isEmpty()) return List.of(message("none").withStyle(ChatFormatting.YELLOW));
		List<Component> lines = new ArrayList<>();
		lines.add(message("header").withStyle(ChatFormatting.GOLD));
		for (int i = 0; i < spots.size(); i++) {
			Suggestion s = spots.get(i);
			double dx = s.x() - player.getX(), dz = s.z() - player.getZ();
			lines.add(Component.translatable("message.ak_trade_expansion.spots.line", i + 1, direction(dx, dz),
					Math.round(Math.sqrt(dx * dx + dz * dz)), s.x(), s.z(), s.reason()));
		}
		lines.add(message("hint").withStyle(ChatFormatting.DARK_GRAY));
		return lines;
	}

	private static MutableComponent message(String key) {
		return Component.translatable("message.ak_trade_expansion.spots." + key);
	}

	private static Component direction(double dx, double dz) {
		double angle = Math.toDegrees(Math.atan2(dx, -dz)); // 0 = north, clockwise
		return Component.translatable("direction.ak_trade_expansion." + DIRECTIONS[Math.floorMod(Math.round(angle / 45.0), 8)]);
	}
}
