package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.core.GoodsSelector;
import com.akf.tradeexpansion.core.MarketLevel;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Compares values of {@code staff.carrierPriceImpact} and {@code staff.carrierSpreadMultiplier} (design Q-5). Not a regular
 * test: it runs only with the environment variable AK_SIM_IMPACT set (the number of worlds, e.g. 300), and writes
 * build/carrier-impact.txt.
 * <p>
 * Three kinds of worlds. "far" and "near": seven villages at random places whose goods are drawn from the bundled market
 * profiles as in the game, plus the staples (D-4); far ones are small (level 1-2) and 900 blocks or more apart, near ones
 * of level 1-4 and 200 or more. "shared": five markets with 12 goods in common, the case where carriers earn most.
 * Every variant sees the same worlds.
 */
class CarrierImpactSimulation {
	private static final Path PROFILES = Path.of("src/main/resources/data/ak_trade_expansion/ak_trade_expansion/market_profile");
	private static final String[] VILLAGES = {"plains_village", "desert_village", "savanna_village", "snowy_village", "taiga_village",
			"crafted_stall", "coast"};
	private static final List<String> STAPLES = List.of("iron_ingot", "gold_ingot", "leather");
	private static final int MARKETS = 7, CHOICES = 4, MIN_GOODS = 10, MAX_GOODS = 20;
	private static final double MAX_DISTANCE = 2000;

	private record Profile(List<String> always, List<GoodsSelector.Pool> pools, Map<String, Double> prices) {
	}

	/** One line of the table: the mean and its standard error, and what the carriers did. */
	private record Cell(double mean, double error, double unitsPerTrip, double tripsPerDay, double plain) {
	}

	private List<CarrierProfitSim.Def> defs;
	private final Map<String, Integer> index = new HashMap<>();
	private final List<Profile> profiles = new ArrayList<>();

	@Test
	void compare() throws IOException {
		String worlds = System.getenv("AK_SIM_IMPACT");
		Assumptions.assumeTrue(worlds != null, "set AK_SIM_IMPACT to the number of worlds to compare the carrier's prices");
		int runs = Integer.parseInt(worlds);
		defs = CarrierProfitSim.loadGoods();
		for (int i = 0; i < defs.size(); i++) index.put(defs.get(i).id().replace(".json", ""), i);
		for (String v : VILLAGES) profiles.add(profile(v));

		StringBuilder out = new StringBuilder(String.format("%d worlds, %.0f days, net profit per day%n", runs, CarrierProfitSim.DAYS));
		String[] names = {"far: 1 carrier", "far: 2, same village", "far: 2, villages apart", "near: 1 carrier", "near: 2, same village",
				"near: 2, villages apart", "shared: 1 carrier", "shared: 2, same village"};
		for (int kind = 0; kind < names.length; kind++) {
			out.append(String.format("== %s ==%nimpact | spread x | net/day | +- | units/trip | trips/day | trip without a shortage%n", names[kind]));
			for (double impact : new double[] {0.35, 0.25, 0.15}) {
				for (double spread : new double[] {0.6, 0.4, 0.2}) {
					Cell c = cell(kind, runs, new CarrierProfitSim.Params(spread, impact));
					out.append(String.format("%.2f | %.1f | %6.1f | %4.1f | %4.1f | %4.2f | %5.1f%n", impact, spread, c.mean(), c.error(), c.unitsPerTrip(),
							c.tripsPerDay(), c.plain()));
				}
			}
		}
		System.out.println(out);
		Files.writeString(Path.of("build/carrier-impact.txt"), out.toString());
	}

	/**
	 * Many players' carriers at one village (staff.marketDailyUnits 2048): how much they trade there on a day, and what one
	 * carrier still earns. Runs with AK_SIM_CROWD set (the number of worlds) and writes build/carrier-crowd.txt. The other
	 * owners' cargo is not counted when planning, and the limit itself is not in the simulation.
	 */
	@Test
	void crowd() throws IOException {
		String worlds = System.getenv("AK_SIM_CROWD");
		Assumptions.assumeTrue(worlds != null, "set AK_SIM_CROWD to the number of worlds to see many carriers at one village");
		int runs = Integer.parseInt(worlds);
		defs = CarrierProfitSim.loadGoods();
		for (int i = 0; i < defs.size(); i++) index.put(defs.get(i).id().replace(".json", ""), i);
		for (String v : VILLAGES) profiles.add(profile(v));
		StringBuilder out = new StringBuilder(String.format("%d worlds, %.0f days%nworld | carriers | net/day of one | units/day, busiest market: mean | 99%% of days | most%n",
				runs, CarrierProfitSim.DAYS));
		for (boolean shared : new boolean[] {false, true}) {
			for (int carriers : new int[] {1, 3, 10, 30, 100}) {
				List<double[]> results = IntStream.range(0, runs).parallel().mapToObj(run -> {
					Random r = new Random(run * 7919L + 17);
					CarrierProfitSim.Params now = new CarrierProfitSim.Params(0.6, 0.15);
					CarrierProfitSim sim = shared ? shared(r, false, now) : drawn(r, false, 0, now);
					sim.fulfill = 16;
					sim.sees = CarrierProfitSim.Sees.ENDS;
					for (int i = 1; i < carriers; i++) sim.hire(0, sim.carriers.getFirst().choices);
					// they do not all start in the same moment
					for (int i = 1; i < carriers; i++) sim.carriers.get(i).next = r.nextDouble();
					sim.run();
					double[] v = new double[(int) CarrierProfitSim.DAYS + 1];
					for (CarrierProfitSim.Carrier c : sim.carriers) v[0] += c.result().net() / CarrierProfitSim.DAYS / carriers;
					for (int day = 0; day < CarrierProfitSim.DAYS; day++) {
						if (sim.daily[day] != null) v[day + 1] = java.util.Arrays.stream(sim.daily[day]).max().orElse(0);
					}
					return v;
				}).toList();
				double[] days = results.stream().flatMapToDouble(v -> java.util.Arrays.stream(v).skip(1)).sorted().toArray();
				out.append(String.format("%s | %d | %.0f | %.0f | %.0f | %.0f%n", shared ? "shared" : "near", carriers,
						results.stream().mapToDouble(v -> v[0]).average().orElse(0), java.util.Arrays.stream(days).average().orElse(0),
						days[(int) (days.length * 0.99)], days[days.length - 1]));
			}
		}
		System.out.println(out);
		Files.writeString(Path.of("build/carrier-crowd.txt"), out.toString());
	}

	private Cell cell(int kind, int runs, CarrierProfitSim.Params params) {
		// net, units, trips, plain trips, plain net of each world
		double[][] worlds = IntStream.range(0, runs).parallel().mapToObj(run -> {
			Random r = new Random(run * 7919L + 17);
			CarrierProfitSim sim = kind < 6 ? drawn(r, kind < 3, kind % 3, params) : shared(r, kind == 7, params);
			sim.fulfill = 16;
			sim.run();
			double[] v = new double[5];
			for (CarrierProfitSim.Carrier c : sim.carriers) {
				CarrierProfitSim.Result res = c.result();
				v[0] += res.net() / CarrierProfitSim.DAYS;
				v[1] += res.units();
				v[2] += res.trips();
				v[3] += res.plainTrips();
				v[4] += res.plainNet();
			}
			return v;
		}).toArray(double[][]::new);
		double[] sum = new double[5];
		double squares = 0;
		for (double[] v : worlds) {
			for (int i = 0; i < 5; i++) sum[i] += v[i];
			squares += v[0] * v[0];
		}
		double mean = sum[0] / runs;
		return new Cell(mean, Math.sqrt(Math.max(0, squares / runs - mean * mean) / runs), sum[1] / Math.max(1, sum[2]),
				sum[2] / runs / CarrierProfitSim.DAYS, sum[4] / Math.max(1, sum[3]));
	}

	private static CarrierProfitSim withSecond(CarrierProfitSim sim, boolean second, int home, int... choices) {
		if (second) sim.hire(home, choices);
		return sim;
	}

	private CarrierProfitSim shared(Random r, boolean second, CarrierProfitSim.Params params) {
		CarrierProfitSim.Mkt[] m = CarrierProfitSim.markets(defs, r, CHOICES);
		return withSecond(new CarrierProfitSim(m, 500, true, true, params, r), second, 0, 1, 2, 3, 4);
	}

	private CarrierProfitSim drawn(Random r, boolean far, int kind, CarrierProfitSim.Params params) {
		CarrierProfitSim.Def[] all = defs.toArray(CarrierProfitSim.Def[]::new);
		CarrierProfitSim.Mkt[] m = new CarrierProfitSim.Mkt[MARKETS];
		double[][] at = new double[MARKETS][];
		for (int i = 0; i < MARKETS; i++) {
			at[i] = place(at, i, far ? 900 : 200, r);
			m[i] = new CarrierProfitSim.Mkt(all, r);
			Profile p = profiles.get(r.nextInt(profiles.size()));
			int level = 1 + r.nextInt(far ? 2 : 4);
			List<String> goods = new ArrayList<>(GoodsSelector.select(p.always(), p.pools(), level,
					MarketLevel.goodsCount(level, MIN_GOODS, MAX_GOODS), r));
			for (String s : STAPLES) if (!goods.contains(s)) goods.add(s);
			java.util.Arrays.fill(m[i].has, false);
			for (String g : goods) {
				Integer k = index.get(g);
				if (k == null) continue; // only bought or only sold: a carrier cannot take it
				m[i].has[k] = true;
				m[i].factor[k] *= p.prices().getOrDefault(g, 1.0);
			}
			m[i].size = goods.size();
		}
		CarrierProfitSim sim = new CarrierProfitSim(m, 1000, true, true, params, r);
		sim.place(at);
		sim.shared = all.length;
		sim.carriers.clear();
		int[] near = nearest(sim, 0);
		sim.hire(0, near);
		int other = kind == 2 ? near[near.length - 1] : 0; // the farthest of the first one's destinations
		return withSecond(sim, kind > 0, other, nearest(sim, other));
	}

	/** A place at least {@code gap} from the others and in reach of the first. */
	private static double[] place(double[][] at, int count, double gap, Random r) {
		double side = MAX_DISTANCE * (gap > 500 ? 1 : 0.7);
		while (true) {
			double[] p = {(r.nextDouble() * 2 - 1) * side, (r.nextDouble() * 2 - 1) * side};
			if (count == 0) return new double[] {p[0] / 2, p[1] / 2};
			boolean ok = Math.hypot(p[0] - at[0][0], p[1] - at[0][1]) <= MAX_DISTANCE;
			for (int i = 0; i < count; i++) ok &= Math.hypot(p[0] - at[i][0], p[1] - at[i][1]) >= gap;
			if (ok) return p;
		}
	}

	private static int[] nearest(CarrierProfitSim sim, int home) {
		return IntStream.range(0, MARKETS).filter(i -> i != home).boxed().sorted(Comparator.comparingDouble(i -> sim.distance[home][i])).limit(CHOICES)
				.mapToInt(Integer::intValue).toArray();
	}

	private static Profile profile(String name) throws IOException {
		JsonObject o = JsonParser.parseString(Files.readString(PROFILES.resolve(name + ".json"))).getAsJsonObject();
		List<String> always = new ArrayList<>();
		for (JsonElement e : o.getAsJsonArray("always")) always.add(path(e.getAsString()));
		List<GoodsSelector.Pool> pools = new ArrayList<>();
		for (JsonElement e : o.getAsJsonArray("pools")) {
			JsonObject p = e.getAsJsonObject();
			List<GoodsSelector.Candidate> candidates = new ArrayList<>();
			for (JsonElement x : p.getAsJsonArray("entries")) {
				JsonObject c = x.getAsJsonObject();
				candidates.add(new GoodsSelector.Candidate(path(c.get("goods").getAsString()), c.get("weight").getAsInt(),
						c.has("min_level") ? c.get("min_level").getAsInt() : 1));
			}
			JsonObject rolls = p.getAsJsonObject("rolls");
			pools.add(new GoodsSelector.Pool(rolls.get("min").getAsInt(), rolls.get("max").getAsInt(), candidates));
		}
		Map<String, Double> prices = new HashMap<>();
		for (JsonElement e : o.getAsJsonArray("price_modifiers")) {
			JsonObject p = e.getAsJsonObject(); // modifiers of item tags are left out
			if (p.has("item")) prices.put(path(p.get("item").getAsString()), p.get("multiplier").getAsDouble());
		}
		return new Profile(always, pools, prices);
	}

	private static String path(String id) {
		return id.substring(id.indexOf(':') + 1);
	}
}
