package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.core.RouteMath;
import com.akf.tradeexpansion.development.FacilityKind;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Trade routes (design C-5): roads of signposts connect markets, whose prices then move together more strongly
 * ({@code route.roadWeight}, {@link Propagation}). The signposts are saved in {@link MarketRegistry}; the roads are
 * worked out from those positions only (no blocks are looked at, so unloaded chunks do not matter).
 */
public final class TradeRoutes {
	private TradeRoutes() {
	}

	/** The settings the routes depend on; a change of any works the routes out again. */
	record Key(boolean enabled, int spacing, double reach, int max, int stationExtra) {
		static Key now() {
			TradeExpansionConfig c = TradeExpansionConfig.get();
			return new Key(c.route.enabled, c.route.signpostSpacing, c.distance.mergeRadius, c.route.maxRoutesPerMarket,
					Math.max(0, c.development.stationExtraRoutes));
		}
	}

	/** Routes of one dimension and the signposts they were worked out from (same order as {@link RouteMath.Result#road()}). */
	public record Cached(RouteMath.Result result, List<BlockPos> posts, Map<BlockPos, Integer> index, Key key) {
		boolean current() {
			return key.equals(Key.now());
		}

		/** Road number of the signpost at {@code pos}, or -1. */
		public int road(BlockPos pos) {
			Integer i = index.get(pos);
			return i == null ? -1 : result.road()[i];
		}

		/** Signposts on the road {@code road}. */
		public int size(int road) {
			int n = 0;
			for (int r : result.road()) if (r == road) n++;
			return n;
		}
	}

	static Cached compute(ResourceKey<Level> dimension, Set<BlockPos> signposts, List<Market> markets,
			java.util.Collection<RouteMath.Route> railways) {
		Key key = Key.now();
		List<BlockPos> posts = new ArrayList<>(signposts);
		Map<BlockPos, Integer> index = new HashMap<>();
		List<RouteMath.Point> points = new ArrayList<>(posts.size());
		for (int i = 0; i < posts.size(); i++) {
			index.put(posts.get(i), i);
			points.add(new RouteMath.Point(0, posts.get(i).getX(), posts.get(i).getZ()));
		}
		List<RouteMath.Point> centers = new ArrayList<>(markets.size());
		Map<Long, Integer> stations = new HashMap<>();
		for (Market m : markets) {
			centers.add(new RouteMath.Point(m.id(), m.center().getX(), m.center().getZ()));
			// v0.79: a station allows more routes; N-11: more with its level
			if (m.hasFacility(FacilityKind.STATION)) stations.put(m.id(), com.akf.tradeexpansion.development.FacilityEffects.count(m, FacilityKind.STATION, 0, key.stationExtra()));
		}
		RouteMath.Result result = RouteMath.routes(points, centers, key.spacing(), key.reach(),
				id -> !key.enabled() ? 0 : key.max() + stations.getOrDefault(id, 0), key.enabled() ? railways : List.of());
		return new Cached(result, List.copyOf(posts), Map.copyOf(index), key);
	}

	/** Markets connected with {@code market} by a trade route (none when routes are off). */
	public static List<Market> partners(MarketRegistry registry, Market market) {
		if (!TradeExpansionConfig.get().route.enabled) return List.of();
		List<Market> list = new ArrayList<>();
		for (long id : registry.routes(market.dimension()).result().partners(market.id())) {
			Market other = registry.get(id);
			if (other != null) list.add(other);
		}
		return list;
	}

	/** C-5: the weight at least given to price changes between markets on a route ({@code route.roadWeight}). */
	public static double roadWeight() {
		return TradeExpansionConfig.get().route.roadWeight;
	}

	/** v0.79: the road weight between two markets on a route; a station at either end raises it (development.stationRoadWeight). */
	public static double roadWeight(Market a, Market b) {
		boolean station = a != null && a.hasFacility(FacilityKind.STATION) || b != null && b.hasFacility(FacilityKind.STATION);
		double base = Math.clamp(TradeExpansionConfig.get().development.stationRoadWeight, 0.0, 1.0);
		// N-11: a station of a higher level brings the weight closer to 1 (the gap to 1 shrinks with the strength)
		double weight = Math.max(stationWeight(a, base), stationWeight(b, base));
		return RouteMath.roadWeight(roadWeight(), station, weight);
	}

	private static double stationWeight(Market m, double base) {
		if (m == null || !m.hasFacility(FacilityKind.STATION)) return 0;
		return 1 - com.akf.tradeexpansion.core.FacilityLevelMath.raise(1 - base, com.akf.tradeexpansion.development.FacilityEffects.strength(m, FacilityKind.STATION, 1));
	}

	/** v0.79: routes {@code market} can have: route.maxRoutesPerMarket, more with a station. */
	public static int maxRoutes(Market market) {
		TradeExpansionConfig c = TradeExpansionConfig.get();
		return c.route.maxRoutesPerMarket + (market != null && market.hasFacility(FacilityKind.STATION)
				? com.akf.tradeexpansion.development.FacilityEffects.count(market, FacilityKind.STATION, 0, Math.max(0, c.development.stationExtraRoutes)) : 0);
	}

	private static double roadWeight(MarketRegistry registry, RouteMath.Route r) {
		return roadWeight(registry.get(r.a()), registry.get(r.b()));
	}

	/**
	 * C-6 (v1.04): the least share of price changes between two markets on a route at {@code now} (market clock): the
	 * road weight ({@link #roadWeight(Market, Market)}), or more on a railway ({@code route.railWeight}, fading after
	 * {@code route.railFadeDays} without a run).
	 */
	public static double routeWeight(MarketRegistry registry, Market a, Market b, long now) {
		double road = roadWeight(a, b);
		if (a == null || b == null || a.dimension() != b.dimension()) return road;
		Long lastRun = registry.railways(a.dimension()).get(new RouteMath.Route(a.id(), b.id()));
		if (lastRun == null || !registry.routes(a.dimension()).result().rail(a.id(), b.id())) return road;
		return Math.max(road, railWeight(road, lastRun, now));
	}

	/**
	 * Board (v1.06): the route between {@code here} and {@code other} as the board shows it, or empty when they are not
	 * connected (or routes are off).
	 */
	public static java.util.Optional<com.akf.tradeexpansion.network.BoardS2C.RouteView> view(MarketRegistry registry, Market here, Market other, long now) {
		if (!TradeExpansionConfig.get().route.enabled || here == null || other == null || here.dimension() != other.dimension()) {
			return java.util.Optional.empty();
		}
		RouteMath.Result result = registry.routes(here.dimension()).result();
		if (!result.routes().contains(new RouteMath.Route(here.id(), other.id()))) return java.util.Optional.empty();
		int percent = (int) Math.round(routeWeight(registry, here, other, now) * 100);
		if (!result.rail(here.id(), other.id())) {
			return java.util.Optional.of(new com.akf.tradeexpansion.network.BoardS2C.RouteView(false, percent, -1, false));
		}
		TradeExpansionConfig.Route c = TradeExpansionConfig.get().route;
		Long lastRun = registry.railways(here.dimension()).get(new RouteMath.Route(here.id(), other.id()));
		double age = lastRun == null ? 0 : ageDays(lastRun, now);
		return java.util.Optional.of(new com.akf.tradeexpansion.network.BoardS2C.RouteView(true, percent,
				com.akf.tradeexpansion.core.RailMath.daysLeft(age, c.railExpireDays), com.akf.tradeexpansion.core.RailMath.fading(age, c.railFadeDays)));
	}

	/** C-6: weight of a railway last run at {@code lastRun}, with {@code road} as the floor it fades to. */
	public static double railWeight(double road, long lastRun, long now) {
		TradeExpansionConfig.Route c = TradeExpansionConfig.get().route;
		return com.akf.tradeexpansion.core.RailMath.weight(c.railWeight, road, ageDays(lastRun, now), c.railFadeDays, c.railExpireDays);
	}

	/** C-6: game days since {@code lastRun} (market clock). */
	public static double ageDays(long lastRun, long now) {
		return (now - lastRun) / (double) com.akf.tradeexpansion.core.PriceModel.TICKS_PER_DAY;
	}

	// ---- signpost blocks

	/** A signpost was placed: record it and tell the player what it connects. */
	public static void onPlaced(ServerLevel level, BlockPos pos, ServerPlayer player) {
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Set<RouteMath.Route> before = new HashSet<>(registry.routes(level.dimension()).result().routes());
		registry.addSignpost(level.dimension(), pos);
		if (player == null) return;
		Cached after = registry.routes(level.dimension());
		boolean opened = false;
		for (RouteMath.Route r : after.result().routes()) {
			if (before.contains(r)) continue;
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.route.opened", pair(registry, r),
					percent(roadWeight(registry, r))).withStyle(ChatFormatting.GREEN));
			com.akf.tradeexpansion.advancement.TradeAdvancements.onRoute(player, registry, registry.get(r.a()), registry.get(r.b()), false); // R (v1.06)
			opened = true;
		}
		if (!opened) describe(player, level, pos);
	}

	/** A signpost was removed (broken, exploded, replaced): forget it. */
	public static void onRemoved(ServerLevel level, BlockPos pos) {
		MarketRegistry.get(level.getServer()).removeSignpost(level.dimension(), pos);
	}

	/** Right-click on a signpost: its road, the markets it reaches, its routes and how to go on. */
	public static void describe(ServerPlayer player, ServerLevel level, BlockPos pos) {
		for (Component line : lines(MarketRegistry.get(level.getServer()), level.dimension(), pos)) player.sendSystemMessage(line);
	}

	/** The lines {@link #describe} sends (also used by the tests). */
	public static List<Component> lines(MarketRegistry registry, ResourceKey<Level> dimension, BlockPos pos) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		List<Component> lines = new ArrayList<>();
		if (!config.route.enabled) {
			lines.add(Component.translatable("message.ak_trade_expansion.route.disabled").withStyle(ChatFormatting.GRAY));
			return lines;
		}
		Cached cached = registry.routes(dimension);
		int road = cached.road(pos);
		if (road < 0) {
			registry.addSignpost(dimension, pos); // placed before it was recorded (e.g. by a structure): record it now
			cached = registry.routes(dimension);
			road = cached.road(pos);
			if (road < 0) return lines;
		}
		lines.add(Component.translatable("message.ak_trade_expansion.route.header", cached.size(road)).withStyle(ChatFormatting.GOLD));
		List<Long> markets = cached.result().markets().get(road);
		if (markets.isEmpty()) {
			lines.add(Component.translatable("message.ak_trade_expansion.route.no_market", (int) config.distance.mergeRadius));
		} else {
			MutableComponent names = Component.empty();
			for (int i = 0; i < markets.size(); i++) {
				if (i > 0) names.append(Component.translatable("message.ak_trade_expansion.route.separator"));
				names.append(name(registry, markets.get(i)));
			}
			lines.add(Component.translatable("message.ak_trade_expansion.route.markets", names));
		}
		boolean any = false;
		for (RouteMath.Route r : cached.result().routes()) {
			if (!markets.contains(r.a()) || !markets.contains(r.b())) continue;
			lines.add(Component.translatable("message.ak_trade_expansion.route.route", pair(registry, r), percent(roadWeight(registry, r)))
					.withStyle(ChatFormatting.GREEN));
			any = true;
		}
		for (RouteMath.Route r : cached.result().blocked()) {
			if (!markets.contains(r.a()) || !markets.contains(r.b())) continue;
			lines.add(Component.translatable("message.ak_trade_expansion.route.blocked", pair(registry, r),
					Math.min(maxRoutes(registry.get(r.a())), maxRoutes(registry.get(r.b()))))
					.withStyle(ChatFormatting.RED));
		}
		if (!any) {
			double nearest = nearestOther(cached, pos);
			lines.add(Component.translatable("message.ak_trade_expansion.route.hint", config.route.signpostSpacing,
					(int) config.distance.mergeRadius).withStyle(ChatFormatting.GRAY));
			if (Double.isFinite(nearest) && nearest > config.route.signpostSpacing) {
				lines.add(Component.translatable("message.ak_trade_expansion.route.nearest", (int) Math.round(nearest)).withStyle(ChatFormatting.GRAY));
			}
		}
		return lines;
	}

	/** {@code /aktradeex market info}: the market's routes. */
	public static List<Component> marketLines(MarketRegistry registry, Market market, long now) {
		List<Component> lines = new ArrayList<>();
		if (!TradeExpansionConfig.get().route.enabled) return lines;
		RouteMath.Result result = registry.routes(market.dimension()).result();
		for (RouteMath.Route r : result.routes()) {
			if (!r.has(market.id())) continue;
			Market other = registry.get(r.other(market.id()));
			lines.add(Component.literal(result.rail(r.a(), r.b()) ? " railway ↔ " : " route ↔ ").append(name(registry, r.other(market.id())))
					.append(" " + percent(routeWeight(registry, market, other, now)) + "%"));
		}
		for (RouteMath.Route r : result.blocked()) {
			if (r.has(market.id())) lines.add(Component.literal(" route (over the limit) ↔ ").append(name(registry, r.other(market.id()))));
		}
		return lines;
	}

	private static double nearestOther(Cached cached, BlockPos pos) {
		double best = Double.POSITIVE_INFINITY;
		for (BlockPos p : cached.posts()) {
			if (p.equals(pos)) continue;
			best = Math.min(best, DistanceModel.horizontalDistance(p.getX(), p.getZ(), pos.getX(), pos.getZ()));
		}
		return best;
	}

	private static Component pair(MarketRegistry registry, RouteMath.Route r) {
		return Component.translatable("message.ak_trade_expansion.route.pair", name(registry, r.a()), name(registry, r.b()));
	}

	private static Component name(MarketRegistry registry, long id) {
		Market m = registry.get(id);
		return m == null ? Component.literal("#" + id) : MarketNames.name(m);
	}

	// ---- stations (C-6)

	/** Right-click on a station: the market it belongs to and the market's railways. */
	public static List<Component> stationLines(MarketRegistry registry, ResourceKey<Level> dimension, BlockPos pos, long now) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		List<Component> lines = new ArrayList<>();
		if (!config.route.enabled) {
			lines.add(Component.translatable("message.ak_trade_expansion.route.disabled").withStyle(ChatFormatting.GRAY));
			return lines;
		}
		Market market = registry.nearestWithin(dimension, pos, config.distance.mergeRadius);
		if (market == null) {
			lines.add(Component.translatable("message.ak_trade_expansion.station.no_market", (int) config.distance.mergeRadius)
					.withStyle(ChatFormatting.RED));
			return lines;
		}
		lines.add(Component.translatable("message.ak_trade_expansion.station.header", MarketNames.name(market)).withStyle(ChatFormatting.GOLD));
		RouteMath.Result result = registry.routes(dimension).result();
		boolean any = false;
		for (var e : registry.railways(dimension).entrySet()) {
			RouteMath.Route r = e.getKey();
			if (!r.has(market.id())) continue;
			any = true;
			double age = ageDays(e.getValue(), now);
			int left = com.akf.tradeexpansion.core.RailMath.daysLeft(age, config.route.railExpireDays);
			if (!result.rail(r.a(), r.b())) {
				lines.add(Component.translatable("message.ak_trade_expansion.station.blocked", pair(registry, r), maxRoutes(market))
						.withStyle(ChatFormatting.RED));
				continue;
			}
			Market other = registry.get(r.other(market.id()));
			boolean fading = com.akf.tradeexpansion.core.RailMath.fading(age, config.route.railFadeDays);
			lines.add(Component.translatable(fading ? "message.ak_trade_expansion.station.railway_fading" : "message.ak_trade_expansion.station.railway",
					pair(registry, r), percent(routeWeight(registry, market, other, now)), left)
					.withStyle(fading ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
		}
		if (!any) {
			lines.add(Component.translatable("message.ak_trade_expansion.station.hint").withStyle(ChatFormatting.GRAY));
		}
		if (com.akf.tradeexpansion.freight.CoachService.enabled() || config.freight.waybill) { // C-7 / C-8 (v1.08)
			lines.add(Component.translatable("message.ak_trade_expansion.station.usage").withStyle(ChatFormatting.DARK_GRAY));
		}
		return lines;
	}

	private static String percent(double weight) {
		return String.valueOf(Math.round(weight * 100));
	}
}
