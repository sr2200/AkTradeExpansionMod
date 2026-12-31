package com.akf.tradeexpansion.data;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.core.EventMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodsSelector;
import com.akf.tradeexpansion.core.MarketLevel;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.RivalMath;
import com.akf.tradeexpansion.core.TrendMath;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * How far the market events (design V) and the rival guilds (O) move the prices, alone and together, and what a carrier
 * or a player earns more by them. Not a regular test: it runs only with the environment variable AK_SIM set, and writes
 * build/event-rival.txt. Left out: shortages, rain, today's specials, buildings, villagers, the propagation and what
 * the trades themselves do to later prices; every market counts as visited lately.
 */
class EventRivalSimulation {
	private static final int WORLDS = 300, MARKETS = 7, DAYS = 60;
	/** Side of the square the markets lie in, and the least distance between two (blocks). */
	private static final double SIDE = 2000, APART = 200;
	private static final double PLAYER_ITEMS = 64 * 9;

	private record Scenario(String name, boolean events, boolean rivals, boolean trends) {
	}

	private static final class Good {
		Identifier id;
		GoodsDefinition def;
		double factor, profile, x;
		GoodParams normal, today;
		/** Products of the multipliers of B today. */
		double event, trend;
		/** Prices of the last days, for the "buy and wait" check. */
		final long[] buy = new long[DAYS], sell = new long[DAYS];
		double lastPrice = Double.NaN;
	}

	private static final class Place {
		double x, z;
		final Map<Identifier, Good> goods = new TreeMap<>();
		final Map<Identifier, Double> trends = new TreeMap<>();
		int offset;
	}

	private record Happening(Place center, Set<Identifier> goods, int start, int end, double strength, boolean buying) {
		boolean on(int day) {
			return day >= start && day < end;
		}
	}

	private static final class Totals {
		long cells, over10, over20, over30, over50, both, jumps;
		double max = 1, min = 1;
		long waits, waitCells;
		double waitGain;
		long trips, bestMoved;
		double carrier, player;
		final List<Double> carrierTrips = new ArrayList<>();
	}

	@Test
	void prices() throws IOException {
		Assumptions.assumeTrue(System.getenv("AK_SIM") != null, "set AK_SIM to work out the prices");
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		GoodsCatalog.replace(MatchGoalSimulation.decode("goods", GoodsDefinition.CODEC));
		GoodsGroups.replace(MatchGoalSimulation.decode("goods_group", GoodsGroups.Group.CODEC));
		RivalGuilds.replace(MatchGoalSimulation.decode("rival_guild", RivalGuilds.Guild.CODEC));
		Map<Identifier, MarketEvents.Definition> events = new TreeMap<>(MatchGoalSimulation.decode("market_event", MarketEvents.Definition.CODEC));
		events.values().removeIf(e -> e.weight() <= 0 || !e.dimensions().isEmpty());
		List<MarketProfile> profiles = new TreeMap<>(MatchGoalSimulation.decode("market_profile", MarketProfile.CODEC)).entrySet().stream()
				.filter(e -> e.getKey().getPath().endsWith("_village")).map(Map.Entry::getValue).toList();
		TradeExpansionConfig config = TradeExpansionConfig.defaults();
		MatchGoalSimulation.addConsumables(config);
		StringBuilder out = new StringBuilder("village profiles " + profiles.size() + ", events " + events.keySet() + "\n");
		out.append("scenario | >10% | >20% | >30% | >50% | min | max | both on a good % | day-to-day >15% % | wait pays % | gain per item | carrier trip mean | median | with a moved good % | player trip mean\n");
		for (Scenario s : List.of(new Scenario("nothing", false, false, false), new Scenario("events", true, false, false),
				new Scenario("rivals", false, true, false), new Scenario("events+rivals", true, true, false),
				new Scenario("trends", false, false, true), new Scenario("all", true, true, true))) {
			Totals t = new Totals();
			for (int w = 0; w < WORLDS; w++) world(s, w, profiles, events, config, t);
			t.carrierTrips.sort(Double::compare);
			double n = t.cells / 100.0;
			out.append(String.format("%s | %.1f | %.1f | %.1f | %.2f | %.2f | %.2f | %.2f | %.2f | %.2f | %.1f | %.0f | %.0f | %.0f | %.0f%n", s.name(), t.over10 / n, t.over20 / n,
					t.over30 / n, t.over50 / n, t.min, t.max, t.both / n, t.jumps / n, 100.0 * t.waits / t.waitCells, t.waitGain / Math.max(1, t.waits),
					t.carrier / t.trips, t.carrierTrips.get(t.carrierTrips.size() / 2), 100.0 * t.bestMoved / t.trips, t.player / t.trips));
		}
		Files.writeString(Path.of("build/event-rival.txt"), out.toString());
	}

	private static void world(Scenario s, int seed, List<MarketProfile> profiles, Map<Identifier, MarketEvents.Definition> events,
			TradeExpansionConfig config, Totals t) {
		Random layout = new Random(seed * 7919L + 1);
		List<Place> markets = new ArrayList<>();
		while (markets.size() < MARKETS) {
			Place p = new Place();
			p.x = layout.nextDouble() * SIDE;
			p.z = layout.nextDouble() * SIDE;
			if (markets.stream().anyMatch(o -> distance(o, p) < APART)) continue;
			p.offset = layout.nextInt(5);
			fill(p, profiles.get(layout.nextInt(profiles.size())), 1 + layout.nextInt(5), layout, config);
			markets.add(p);
		}
		// their own streams, so that the scenarios see the same days as far as they can
		Random eventRandom = new Random(seed * 31L + 2), rivalRandom = new Random(seed * 31L + 3), trendRandom = new Random(seed * 31L + 4);
		List<Happening> eventList = new ArrayList<>(), rivalList = new ArrayList<>();
		for (int day = -10; day < DAYS; day++) {
			if (s.events()) rollEvent(markets, events, config, eventList, rivalList, day + 1, eventRandom);
			if (s.rivals()) rollRival(markets, config, rivalList, eventList, day, rivalRandom);
			for (Place m : markets) {
				if (s.trends() && (Math.floorMod(day + m.offset, 5) == 0 || day == -10)) rollTrends(m, config, trendRandom);
				for (Good g : m.goods.values()) advance(m, g, eventList, rivalList, day, config, t);
			}
			if (day >= 0) for (int i = 0; i < markets.size(); i++) trip(markets, markets.get(i), config, t);
		}
		for (Place m : markets) for (Good g : m.goods.values()) {
			for (int d = 0; d + 5 < DAYS; d++) {
				long best = 0;
				for (int k = 1; k <= 5; k++) best = Math.max(best, g.sell[d + k] - g.buy[d]);
				t.waitCells++;
				if (best <= 0) continue;
				t.waits++;
				t.waitGain += best;
			}
		}
	}

	private static double distance(Place a, Place b) {
		return DistanceModel.horizontalDistance(a.x, a.z, b.x, b.z);
	}

	private static void fill(Place p, MarketProfile profile, int level, Random random, TradeExpansionConfig config) {
		List<String> staples = config.market.staples;
		int target = MarketLevel.goodsCount(level, config.market.minGoods, config.market.maxGoods);
		Set<String> names = new HashSet<>(GoodsSelector.select(profile.alwaysGoods(), profile.selectorPools(), level, target, random));
		names.addAll(staples);
		names.addAll(GoodsSelector.grow(names, profile.selectorPools(), level, target + staples.size(), random));
		for (String name : new TreeSet<>(names)) {
			Identifier id = Identifier.parse(name);
			GoodsDefinition def = GoodsCatalog.get(id);
			if (!def.buy() || !def.sell() || def.unit() != 1 || def.autoAdd().isPresent()) continue;
			Good g = new Good();
			g.id = id;
			g.def = def;
			g.factor = 1 + (random.nextDouble() * 2 - 1) * config.price.jitter;
			g.profile = MatchGoalSimulation.multiplier(profile, id, def.item());
			g.normal = def.params(g.factor, g.profile, config);
			p.goods.put(id, g);
		}
	}

	/** V-3: the event starting on {@code start}. */
	private static void rollEvent(List<Place> markets, Map<Identifier, MarketEvents.Definition> events, TradeExpansionConfig config,
			List<Happening> list, List<Happening> rivals, int start, Random random) {
		if (random.nextDouble() >= config.events.chancePerDay || list.stream().filter(e -> e.on(start)).count() >= config.events.maxActive) return;
		List<MarketEvents.Definition> defs = new ArrayList<>();
		List<List<Place>> centers = new ArrayList<>();
		for (MarketEvents.Definition def : events.values()) {
			List<Place> fit = markets.stream().filter(m -> !eventGoods(m, def, list, rivals, start, config).isEmpty()).toList();
			if (fit.isEmpty()) continue;
			defs.add(def);
			centers.add(fit);
		}
		if (defs.isEmpty()) return;
		int r = random.nextInt(defs.stream().mapToInt(MarketEvents.Definition::weight).sum()), pick = 0;
		while (r >= defs.get(pick).weight()) r -= defs.get(pick++).weight();
		MarketEvents.Definition def = defs.get(pick);
		Place center = centers.get(pick).get(random.nextInt(centers.get(pick).size()));
		double m = EventMath.between(random.nextDouble(), def.minMultiplier(), def.maxMultiplier());
		int days = def.minDays() + random.nextInt(def.maxDays() - def.minDays() + 1);
		list.add(new Happening(center, eventGoods(center, def, list, rivals, start, config), start, start + days, m, false));
	}

	private static Set<Identifier> eventGoods(Place m, MarketEvents.Definition def, List<Happening> events, List<Happening> rivals, int start,
			TradeExpansionConfig config) {
		Set<Identifier> goods = new TreeSet<>();
		for (Identifier id : def.allGoods()) {
			if (m.goods.containsKey(id) && !blocked(m, id, events, start, config.events.farRadius) && !blocked(m, id, rivals, start, config.events.farRadius)) goods.add(id);
		}
		return goods;
	}

	private static boolean blocked(Place m, Identifier id, List<Happening> list, int day, double radius) {
		return list.stream().anyMatch(h -> h.end() > day && h.goods().contains(id) && distance(m, h.center()) <= radius);
	}

	/** O-3: the campaign starting on {@code day}. */
	private static void rollRival(List<Place> markets, TradeExpansionConfig config, List<Happening> list, List<Happening> events, int day, Random random) {
		TradeExpansionConfig.Rivals c = config.rivals;
		if (random.nextDouble() >= c.chancePerDay || list.stream().filter(h -> h.on(day)).count() >= c.maxActive) return;
		List<Place> centers = new ArrayList<>();
		List<List<Identifier>> choices = new ArrayList<>();
		for (Place m : markets) {
			List<Identifier> goods = m.goods.keySet().stream().filter(id -> RivalGuilds.all().values().stream().anyMatch(g -> g.weight() > 0 && g.dealsIn(id))
					&& !blocked(m, id, list, day, c.farRadius) && !blocked(m, id, events, day, config.events.farRadius)).toList();
			if (goods.isEmpty()) continue;
			centers.add(m);
			choices.add(goods);
		}
		if (centers.isEmpty()) return;
		int i = random.nextInt(centers.size());
		Identifier good = choices.get(i).get(random.nextInt(choices.get(i).size()));
		boolean buying = random.nextBoolean();
		int days = c.minDays + random.nextInt(c.maxDays - c.minDays + 1);
		list.add(new Happening(centers.get(i), Set.of(good), day, day + days, c.minImpact + (c.maxImpact - c.minImpact) * random.nextDouble(), buying));
	}

	/** P: one group in fashion and one out of it. */
	private static void rollTrends(Place m, TradeExpansionConfig config, Random random) {
		Map<Identifier, Integer> counts = new TreeMap<>();
		for (Identifier id : m.goods.keySet()) for (Identifier group : GoodsGroups.groupsOf(id)) counts.merge(group, 1, Integer::sum);
		counts.values().removeIf(n -> n < config.trend.minGoods);
		List<Identifier> groups = new ArrayList<>(counts.keySet());
		m.trends.clear();
		for (int i = 0; i < 2 && !groups.isEmpty(); i++) {
			m.trends.put(groups.remove(random.nextInt(groups.size())), i == 0
					? TrendMath.multiplier(random.nextDouble(), config.trend.popularMin, config.trend.popularMax)
					: TrendMath.multiplier(random.nextDouble(), config.trend.unpopularMin, config.trend.unpopularMax));
		}
	}

	/** The good on {@code day}: X pushed at its start and half a day recovered, as seen at its middle. */
	private static void advance(Place m, Good g, List<Happening> events, List<Happening> rivals, int day, TradeExpansionConfig config, Totals t) {
		double link = g.def.link();
		g.event = 1;
		for (Happening e : events) {
			if (!e.on(day) || !e.goods().contains(g.id)) continue;
			double w = e.center() == m ? 1 : DistanceModel.weight(distance(m, e.center()), config.events.nearRadius, config.events.farRadius, config.distance.falloffExponent) * link;
			g.event *= EventMath.multiplier(e.strength(), config.events.strength, w, EventMath.ramp(day, e.start()));
		}
		g.x *= RivalMath.dailyRetention(g.normal.halfLifeDays());
		for (Happening c : rivals) {
			if (!c.on(day) || !c.goods().contains(g.id)) continue;
			double w = c.center() == m ? 1 : DistanceModel.weight(distance(m, c.center()), config.rivals.nearRadius, config.rivals.farRadius, config.distance.falloffExponent) * link;
			double push = RivalMath.dailyPush(g.normal.elasticity(), g.normal.halfLifeDays(), c.strength(), c.end() - c.start()) * w;
			g.x = g.normal.clampPressure(g.x + (c.buying() ? -push : push));
		}
		g.trend = 1;
		for (Identifier group : GoodsGroups.groupsOf(g.id)) g.trend *= m.trends.getOrDefault(group, 1.0);
		g.today = g.def.params(g.factor, g.profile * EventMath.clampCombined(g.event * g.trend), config);
		if (day < 0) return;
		double x = seen(g);
		g.buy[day] = PriceModel.buyPrice(g.today, x);
		g.sell[day] = PriceModel.sellPrice(g.today, x);
		double rival = PriceModel.multiplier(g.today, x);
		double price = rival * g.today.basePrice() / g.normal.basePrice();
		double off = Math.abs(Math.log(price));
		t.cells++;
		if (off > Math.log(1.1)) t.over10++;
		if (off > Math.log(1.2)) t.over20++;
		if (off > Math.log(1.3)) t.over30++;
		if (off > Math.log(1.5)) t.over50++;
		if (Math.abs(g.event - 1) > 0.02 && Math.abs(rival - 1) > 0.02) t.both++;
		if (!Double.isNaN(g.lastPrice) && Math.abs(Math.log(price / g.lastPrice)) > Math.log(1.15)) t.jumps++;
		g.lastPrice = price;
		t.max = Math.max(t.max, price);
		t.min = Math.min(t.min, price);
	}

	/** X at the middle of the day. */
	private static double seen(Good g) {
		return g.x * RivalMath.decay(0.5, g.normal.halfLifeDays());
	}

	/** The best trip from {@code from} to one of its nearest markets: a carrier's (wholesale, its commission taken) and a player's. */
	private static void trip(List<Place> markets, Place from, TradeExpansionConfig config, Totals t) {
		TradeExpansionConfig.Staff c = config.staff;
		double carrier = 0, player = 0;
		boolean moved = false;
		List<Place> near = markets.stream().filter(m -> m != from).sorted(java.util.Comparator.comparingDouble(m -> distance(from, m)))
				.limit(c.carrierRoamChoices).toList();
		for (Place to : near) {
			boolean[] with = new boolean[1];
			double a = load(from, to, c.carrierSpreadMultiplier, c.carrierPriceImpact, c.carrierCapacity, with) * (1 - c.carrierCommission);
			if (a > carrier) {
				carrier = a;
				moved = with[0];
			}
			player = Math.max(player, load(from, to, 1, 1, (int) PLAYER_ITEMS, new boolean[1]));
		}
		t.trips++;
		t.carrier += carrier;
		t.carrierTrips.add(carrier);
		t.player += player;
		if (moved) t.bestMoved++;
	}

	/** Profit of the best mixed load of at most {@code capacity} items, each good at most what is in stock (T). */
	private static double load(Place from, Place to, double spread, double impact, int capacity, boolean[] moved) {
		List<double[]> gains = new ArrayList<>();
		for (Good a : from.goods.values()) {
			Good b = to.goods.get(a.id);
			if (b == null) continue;
			GoodParams pa = spread(a.today, spread), pb = spread(b.today, spread);
			boolean off = Math.abs(a.event - 1) > 0.02 || Math.abs(b.event - 1) > 0.02 || Math.abs(seen(a) / pa.elasticity()) > 0.02 || Math.abs(seen(b) / pb.elasticity()) > 0.02;
			for (int k = 0; k < Math.min(capacity, (int) pa.targetStock()); k++) {
				double gain = PriceModel.sellPrice(pb, pb.clampPressure(seen(b) + k * impact)) - PriceModel.buyPrice(pa, pa.clampPressure(seen(a) - k * impact));
				if (gain <= 0) break;
				gains.add(new double[]{gain, off ? 1 : 0});
			}
		}
		gains.sort((x, y) -> Double.compare(y[0], x[0]));
		double sum = 0, by = 0;
		for (double[] g : gains.subList(0, Math.min(capacity, gains.size()))) {
			sum += g[0];
			if (g[1] > 0) by += g[0];
		}
		moved[0] = by > sum / 2;
		return sum;
	}

	private static GoodParams spread(GoodParams p, double factor) {
		return new GoodParams(p.basePrice(), p.elasticity(), p.spread() * factor, p.targetStock(), p.maxStock(), p.restockPerDay(), p.minMultiplier(),
				p.maxMultiplier(), p.consumePerDay(), p.halfLifeDays());
	}
}
