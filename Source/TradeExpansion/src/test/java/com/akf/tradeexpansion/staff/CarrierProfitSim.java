package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.StaffMath;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

/**
 * Profit estimate of an automatic carrier (design Q-5), with and without return cargo (v0.54), and (v0.83) with several
 * destinations: always the first, or the best per day before every trip ({@code roam}). Run by
 * {@link CarrierProfitSimulation}.
 * <p>
 * The home market and its destinations have 15 goods each, 12 of them shared, built from the bundled goods data with the
 * default settings: price jitter ±15%, trends (1 popular ×1.15–1.30 and 1 unpopular ×0.80–0.90 every 5 days), shortages
 * (2 goods ×1.5–2.0 every 3 days), lazy recovery and propagation between all markets (C-2). Destination i lies at
 * distance × (1 + 0.5 i), the destinations spread around the home market. The carrier follows StaffService: wholesale
 * prices ({@link Params}), the automatic plan (no more than the destination has room for, v1.81; a shortage or trend that
 * ends before it arrives does not count, v1.87), selling above cost,
 * waiting up to 1 day and then selling at any price (v1.81, the return cargo at home too), accidents, the commission.
 * v1.88: more carriers of the same owner may work at once ({@link #hire}); what each of them counts when it plans is
 * {@link Sees}. Nobody else trades. Consumables use the default recovery (the item tags are not loaded here).
 */
final class CarrierProfitSim {
	private static final Path GOODS = Path.of("src/main/resources/data/ak_trade_expansion/ak_trade_expansion/goods");
	static final int RUNS = 300;
	static final double DAYS = 30;
	private static final double STEP = 0.1; // StaffService.RETRY_TICKS

	// defaults of TradeExpansionConfig
	private static final double SPREAD = 0.4, TAU = 32, VMIN = 0.25, VMAX = 3.0, JITTER = 0.15, MAX_STOCK = 2.0, HALF_LIFE = 2.0;
	private static final double NEAR = 128, FAR = 1536, FALLOFF = 2.0;
	private static final int CAPACITY = 64;
	private static final double COMMISSION = 0.2, BLOCKS_PER_DAY = 2000, MAX_WAIT = 1.0;
	private static final double ACCIDENT = 0.01, LOSS_MIN = 0.1, LOSS_MAX = 0.3, REST = 0.5;

	/** The carrier's wholesale prices: spread × {@code spreadFactor}, X per unit {@code impact} (staff.carrier*). */
	record Params(double spreadFactor, double impact) {
		/** Before v0.83. */
		static final Params OLD = new Params(0.5, 0.25);
		/** v0.83. */
		static final Params NEW = new Params(0.6, 0.35);
	}

	/** What a carrier counts when it plans, to compare the versions. */
	enum Sees {
		/** Up to v1.86: the prices of now. */
		NOW,
		/** v1.87: not the shortages and trends that end before it arrives. */
		ENDS,
		/** v1.88: also what the owner's other carriers are taking there. */
		OTHERS
	}

	record Def(String id, double base, double tau, double spread, double target, double maxStock, double restock, double consume,
			double halfLife, double link) {
	}

	static List<Def> loadGoods() throws IOException {
		List<Def> defs = new ArrayList<>();
		try (Stream<Path> files = Files.list(GOODS)) {
			for (Path file : files.sorted().toList()) {
				JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				if (o.has("auto_add") || o.has("buy") && !o.get("buy").getAsBoolean() || o.has("sell") && !o.get("sell").getAsBoolean()) continue;
				double t = o.get("target_stock").getAsDouble();
				double restock = o.has("restock_per_day") ? o.get("restock_per_day").getAsDouble() : t / 2;
				defs.add(new Def(file.getFileName().toString(), o.get("base_price").getAsDouble(),
						o.has("elasticity") ? o.get("elasticity").getAsDouble() : TAU, o.has("spread") ? o.get("spread").getAsDouble() : SPREAD, t,
						o.has("max_stock") ? o.get("max_stock").getAsDouble() : t * MAX_STOCK, restock,
						o.has("consume_per_day") ? o.get("consume_per_day").getAsDouble() : restock / 2,
						o.has("half_life_days") ? o.get("half_life_days").getAsDouble() : HALF_LIFE, o.has("link") ? o.get("link").getAsDouble() : 1));
			}
		}
		return defs;
	}

	/** One market: its goods (the first {@link #SHARED} shared by all markets) and their states. */
	static final class Mkt {
		final Def[] defs;
		final double[] factor;
		final GoodState[] states;
		final double[] trend;
		final double[] shortage;
		/** K-2: units sold to each shortage of this period. */
		final int[] sold;
		/** The goods dealt in here ({@code defs} may be those of all markets). */
		final boolean[] has;
		/** With {@code defs} of all markets: how many goods this one has (its shortages and trends are as rare as there); else 0. */
		int size;
		double last;

		Mkt(Def[] defs, Random r) {
			this.defs = defs;
			int n = defs.length;
			factor = new double[n];
			states = new GoodState[n];
			trend = new double[n];
			shortage = new double[n];
			sold = new int[n];
			has = new boolean[n];
			java.util.Arrays.fill(has, true);
			for (int i = 0; i < n; i++) {
				factor[i] = 1 + (r.nextDouble() * 2 - 1) * JITTER;
				states[i] = new GoodState(factor[i], 0, defs[i].target(), 0);
			}
		}

		GoodParams params(int i) {
			Def d = defs[i];
			GoodParams p = new GoodParams(d.base() * factor[i] * trend[i] * shortage[i], d.tau(), d.spread(), d.target(), d.maxStock(), d.restock(),
					VMIN, VMAX, d.consume(), d.halfLife());
			return PriceModel.ensureExploitSafe(p);
		}

		void touch(double now) {
			double dt = now - last;
			if (dt <= 0) return;
			for (int i = 0; i < defs.length; i++) PriceModel.recover(params(i), states[i], dt, 1.0);
			last = now;
		}

		void roll(Random r, boolean newTrend, boolean newShortage) {
			int n = defs.length;
			if (newShortage) java.util.Arrays.fill(sold, 0);
			if (size > 0) {
				for (int i = 0; newTrend && i < n; i++) {
					double u = r.nextDouble();
					trend[i] = u < 0.1 ? 1.15 + r.nextDouble() * 0.15 : u < 0.2 ? 0.80 + r.nextDouble() * 0.10 : 1;
				}
				for (int i = 0; newShortage && i < n; i++) shortage[i] = r.nextDouble() < 2.0 / size ? 1.5 + r.nextDouble() * 0.5 : 1;
				return;
			}
			if (newTrend) {
				java.util.Arrays.fill(trend, 1.0);
				int up = r.nextInt(n);
				int down = (up + 1 + r.nextInt(n - 1)) % n;
				trend[up] = 1.15 + r.nextDouble() * 0.15;
				trend[down] = 0.80 + r.nextDouble() * 0.10;
			}
			if (newShortage) {
				java.util.Arrays.fill(shortage, 1.0);
				int a = r.nextInt(n);
				int b = (a + 1 + r.nextInt(n - 1)) % n;
				shortage[a] = 1.5 + r.nextDouble() * 0.5;
				shortage[b] = 1.5 + r.nextDouble() * 0.5;
			}
		}
	}

	static final class Line {
		final int good; // shared index
		int units;
		long cost;

		Line(int good, int units, long cost) {
			this.good = good;
			this.units = units;
			this.cost = cost;
		}
	}

	record Plan(List<Integer> goods, List<StaffMath.BuyPlan> plans, int units, long profit) {
	}

	/**
	 * Result of one carrier in one run. {@code switches}: trips to another destination than the one before (roam);
	 * {@code losses}: lost by selling below cost; {@code units}: taken out and brought back; {@code plain*}: the trips
	 * that sold nothing to a shortage.
	 */
	record Result(long net, int trips, int emptyTrips, long backhaulProfit, long firstHalf, long secondHalf, int switches, long losses, int units,
			int plainTrips, long plainNet) {
	}

	/** Shared goods are the first 12 entries of every market (same definitions, own jitter). */
	static final int SHARED = 12;

	/** The first carrier's home is markets[0], and all the others are its destinations. */
	final Mkt[] markets;
	/** Distances and propagation weights between all markets. */
	final double[][] distance;
	final double[][] w;
	final boolean backhaul;
	final boolean roam;
	final Params params;
	final Random r;
	/** How many of the goods (from the first) the carriers may take. */
	int shared = SHARED;
	/** K-2: units sold that end a shortage ({@code demand.fulfillCount}); 0: they do not end it. */
	int fulfill;
	Sees sees = Sees.OTHERS;
	final List<Carrier> carriers = new ArrayList<>();
	/** The time now (days). */
	double clock;
	/** Units the carriers bought and sold at each market (index) in one day; the day is the first index. */
	final int[][] daily = new int[(int) DAYS + 1][];

	CarrierProfitSim(Mkt[] markets, double distance, boolean backhaul, boolean roam, Params params, Random r) {
		this.markets = markets;
		this.backhaul = backhaul;
		this.roam = roam;
		this.params = params;
		this.r = r;
		int n = markets.length;
		this.distance = new double[n][n];
		w = new double[n][n];
		double[][] at = new double[n][2];
		int[] choices = new int[n - 1];
		for (int i = 1; i < n; i++) {
			double d = distance * (1 + 0.5 * (i - 1));
			double angle = Math.PI * 2 * (i - 1) / Math.max(1, n - 1);
			at[i][0] = Math.cos(angle) * d;
			at[i][1] = Math.sin(angle) * d;
			choices[i - 1] = i;
		}
		place(at);
		hire(0, choices);
	}

	/** Puts the markets at {x, z}. */
	void place(double[][] at) {
		for (int i = 0; i < at.length; i++) {
			for (int j = 0; j < at.length; j++) {
				if (i == j) continue;
				distance[i][j] = DistanceModel.horizontalDistance(at[i][0], at[i][1], at[j][0], at[j][1]);
				w[i][j] = DistanceModel.weight(distance[i][j], NEAR, FAR, FALLOFF);
			}
		}
	}

	/** One more carrier of the same owner, from {@code home} to {@code choices} (nearest first). */
	Carrier hire(int home, int... choices) {
		Carrier c = new Carrier(home, choices);
		carriers.add(c);
		return c;
	}

	double chance(int from, int to) {
		return StaffMath.accidentChance(distance[from][to], ACCIDENT, 0, 0.2);
	}

	/** One way (days). */
	double travel(int from, int to) {
		return StaffMath.travelTicks(distance[from][to], BLOCKS_PER_DAY) / (double) PriceModel.TICKS_PER_DAY;
	}

	GoodParams wholesale(Mkt m, int g) {
		return StaffMath.withSpread(m.params(g), params.spreadFactor());
	}

	/**
	 * v1.87: the wholesale prices at the later time {@code time}, without the shortage and the trend that end before then,
	 * and (v1.88) without a shortage that {@code coming} units end.
	 */
	GoodParams wholesaleAt(Mkt m, int g, double time, int coming) {
		if (sees == Sees.NOW) return wholesale(m, g);
		double trend = m.trend[g];
		double shortage = m.shortage[g];
		if (Math.floor(time / 5) != Math.floor(clock / 5)) m.trend[g] = 1;
		if (Math.floor(time / 3) != Math.floor(clock / 3)) m.shortage[g] = 1;
		if (coming > 0 && fulfill > 0 && m.sold[g] + coming >= fulfill) m.shortage[g] = 1;
		GoodParams p = wholesale(m, g);
		m.trend[g] = trend;
		m.shortage[g] = shortage;
		return p;
	}

	/** v1.88 (StaffService.forecast): what the other carriers are taking to market {@code mi}. */
	int coming(Carrier self, int mi, int g) {
		if (sees != Sees.OTHERS) return 0;
		int n = 0;
		for (Carrier o : carriers) {
			if (o == self) continue;
			if (o.dest == mi) for (Line l : o.cargo) if (l.good == g) n += l.units;
			if (o.home == mi) for (Line l : o.back) if (l.good == g) n += l.units;
		}
		return n;
	}

	StaffMath.BuyPlan plan(Carrier self, int from, int to, int g, int max, double time) {
		Mkt a = markets[from];
		Mkt b = markets[to];
		if (!a.has[g] || !b.has[g]) return StaffMath.BuyPlan.NONE;
		int coming = coming(self, to, g);
		int units = Math.min(Math.min(max, (int) Math.floor(a.states[g].stock())), PriceModel.sellCapacity(b.params(g), b.states[g]) - coming);
		if (units <= 0) return StaffMath.BuyPlan.NONE;
		GoodParams there = wholesaleAt(b, g, time + travel(from, to), coming);
		return StaffMath.planBuy(wholesaleAt(a, g, time, 0), a.states[g].pressure(), there,
				coming > 0 ? there.clampPressure(b.states[g].pressure() + coming * params.impact()) : b.states[g].pressure(), units, Long.MAX_VALUE,
				Long.MAX_VALUE, params.impact(), 1 - chance(from, to) * (LOSS_MIN + LOSS_MAX) / 2);
	}

	long expected(StaffMath.BuyPlan p, int from, int to) {
		return StaffMath.expectedProfit(p, chance(from, to), (LOSS_MIN + LOSS_MAX) / 2, COMMISSION);
	}

	/** What {@code self} would buy at {@code time} at {@code from} for {@code to}. */
	Plan autoPlan(Carrier self, int from, int to, int capacity, double time) {
		List<long[]> options = new ArrayList<>();
		for (int g = 0; g < shared; g++) {
			StaffMath.BuyPlan p = plan(self, from, to, g, capacity, time);
			if (p.units() <= 0) continue;
			long profit = expected(p, from, to);
			if (profit > 0) options.add(new long[] {g, profit});
		}
		options.sort(Comparator.comparingLong((long[] o) -> -o[1]));
		List<Integer> goods = new ArrayList<>();
		List<StaffMath.BuyPlan> plans = new ArrayList<>();
		int room = capacity;
		int units = 0;
		long profit = 0;
		for (long[] o : options) {
			if (room <= 0) break;
			StaffMath.BuyPlan p = plan(self, from, to, (int) o[0], room, time);
			if (p.units() <= 0) continue;
			goods.add((int) o[0]);
			plans.add(p);
			room -= p.units();
			units += p.units();
			profit += expected(p, from, to);
		}
		return new Plan(goods, plans, units, profit);
	}

	/** A trade at market {@code mi}: X moves by {@code dx} there and by dx × w at the others (C-2). */
	void move(int mi, int g, double dx, double dStock, double now) {
		for (Mkt m : markets) m.touch(now);
		if (daily[(int) now] == null) daily[(int) now] = new int[markets.length];
		daily[(int) now][mi] += (int) Math.abs(dStock);
		Mkt m = markets[mi];
		GoodState s = m.states[g];
		s.setPressure(m.params(g).clampPressure(s.pressure() + dx));
		s.setStock(s.stock() + dStock);
		for (int j = 0; j < markets.length; j++) {
			if (j == mi || w[mi][j] <= 0) continue;
			Mkt o = markets[j];
			GoodState os = o.states[g];
			os.setPressure(o.params(g).clampPressure(os.pressure() + dx * w[mi][j] * o.defs[g].link()));
		}
	}

	static int units(List<Line> lines) {
		int n = 0;
		for (Line l : lines) n += l.units;
		return n;
	}

	/** Runs all carriers for {@link #DAYS} days. @return the result of the first one */
	Result run() {
		long trendPeriod = -1;
		long shortagePeriod = -1;
		while (true) {
			Carrier next = carriers.getFirst();
			for (Carrier c : carriers) if (c.next < next.next) next = c;
			double now = next.next;
			if (now >= DAYS) break;
			long tp = (long) Math.floor(now / 5);
			long sp = (long) Math.floor(now / 3);
			if (tp != trendPeriod || sp != shortagePeriod) {
				for (Mkt m : markets) {
					m.touch(now);
					m.roll(r, tp != trendPeriod, sp != shortagePeriod);
				}
				trendPeriod = tp;
				shortagePeriod = sp;
			}
			for (Mkt m : markets) m.touch(now);
			clock = now;
			next.next = next.step(now);
		}
		return carriers.getFirst().result();
	}

	/** One carrier: where it is and what it has earned. */
	final class Carrier {
		final int home;
		final int[] choices;
		/** The destination of the present trip (index into {@link #markets}). */
		int dest;
		final List<Line> cargo = new ArrayList<>();
		final List<Line> back = new ArrayList<>();
		/** When it acts next (days). */
		double next;
		private int phase; // 0 home, 1 outbound, 2 away, 3 returning
		private double awaySince;
		private double backSince = -1; // the return cargo was first left unsold at home
		private long net; // revenue − cost − commission − lost cargo
		private long half;
		private boolean halfSeen;
		private long backhaulProfit;
		private int trips, empty, switches, units, plainTrips;
		private long tripRevenue, tripCost, tripStart, losses, plainNet;
		private boolean tripShortage;

		Carrier(int home, int... choices) {
			this.home = home;
			this.choices = choices;
			dest = choices[0];
		}

		/** What is still carried is valued at its cost (neither profit nor loss). */
		Result result() {
			return new Result(net, trips, empty, backhaulProfit, half, net - half, switches, losses, units, plainTrips, plainNet);
		}

		/** v0.83 (StaffService.roamOptions): the destination with the best expected profit per day of travel, or -1. */
		private int bestDestination(int room) {
			int best = -1;
			double bestPerDay = 0;
			for (int i : choices) {
				long profit = Math.max(0, autoPlan(this, home, i, room, clock).profit());
				if (backhaul) profit += Math.max(0, autoPlan(this, i, home, CAPACITY, clock + travel(home, i)).profit());
				double days = 2.0 * StaffMath.travelTicks(distance[home][i], BLOCKS_PER_DAY) / PriceModel.TICKS_PER_DAY;
				double perDay = StaffMath.perDay(profit, days);
				if (profit > 0 && perDay > bestPerDay) {
					bestPerDay = perDay;
					best = i;
				}
			}
			return best;
		}

		private void take(int mi, Plan plan, List<Line> lines, double now) {
			for (int i = 0; i < plan.goods().size(); i++) {
				int g = plan.goods().get(i);
				StaffMath.BuyPlan p = plan.plans().get(i);
				move(mi, g, -p.units() * params.impact(), -p.units(), now);
				lines.add(new Line(g, p.units(), p.total()));
				units += p.units();
			}
		}

		/** @return the profit (revenue − cost) */
		private long sell(int mi, List<Line> lines, boolean clear, double now) {
			Mkt m = markets[mi];
			m.touch(now);
			long revenue = 0;
			long cost = 0;
			for (Line line : lines) {
				if (!m.has[line.good]) continue;
				GoodParams p = m.params(line.good);
				GoodState s = m.states[line.good];
				int max = Math.min(line.units, PriceModel.sellCapacity(p, s));
				if (max <= 0) continue;
				long min = StaffMath.leastPrice(1, line.cost, line.units, clear);
				StaffMath.SellPlan plan = StaffMath.planSell(wholesale(m, line.good), s.pressure(), max, min, params.impact());
				if (plan.units() <= 0) continue;
				move(mi, line.good, plan.units() * params.impact(), plan.units(), now);
				if (m.shortage[line.good] > 1) {
					tripShortage = true;
					m.sold[line.good] += plan.units();
					if (fulfill > 0 && m.sold[line.good] >= fulfill) m.shortage[line.good] = 1;
				}
				long c = StaffMath.shareOf(line.cost, plan.units(), line.units);
				line.units -= plan.units();
				line.cost -= c;
				revenue += plan.total();
				cost += c;
				losses += Math.max(0, c - plan.total());
			}
			lines.removeIf(l -> l.units <= 0);
			net += revenue - cost;
			tripRevenue += revenue;
			tripCost += cost;
			return revenue - cost;
		}

		private void sellBack(double now) {
			if (back.isEmpty()) return;
			backhaulProfit += sell(home, back, backSince >= 0 && now - backSince >= MAX_WAIT, now);
			if (back.isEmpty()) backSince = -1;
			else if (backSince < 0) backSince = now;
		}

		/** Accident on a loaded leg: loses a share of every line. @return the cost lost, or -1 without accident */
		private long accident() {
			if (CarrierProfitSim.units(cargo) + CarrierProfitSim.units(back) <= 0 || r.nextDouble() >= chance(home, dest)) return -1;
			double f = LOSS_MIN + (LOSS_MAX - LOSS_MIN) * r.nextDouble();
			long lost = 0;
			for (List<Line> lines : List.of(cargo, back)) {
				for (Line l : lines) {
					int n = StaffMath.lostUnits(l.units, f);
					long c = StaffMath.shareOf(l.cost, n, l.units);
					l.units -= n;
					l.cost -= c;
					lost += c;
				}
				lines.removeIf(l -> l.units <= 0);
			}
			return lost;
		}

		/** Does what is due at {@code now}. @return when it acts next */
		private double step(double now) {
			if (now >= DAYS / 2 && !halfSeen) {
				half = net;
				halfSeen = true;
			}
			switch (phase) {
				case 0 -> {
					sellBack(now);
					int room = CAPACITY - CarrierProfitSim.units(back);
					if (roam && cargo.isEmpty() && room > 0) {
						int best = bestDestination(room);
						if (best >= 0 && best != dest) {
							dest = best;
							switches++;
						}
					}
					if (cargo.isEmpty() && room > 0) take(home, autoPlan(this, home, dest, room, now), cargo, now);
					double travel = travel(home, dest);
					boolean go = !cargo.isEmpty() || backhaul && back.isEmpty() && autoPlan(this, dest, home, CAPACITY, now + travel).profit() > 0;
					if (!go) return now + STEP;
					if (cargo.isEmpty()) empty++;
					phase = 1;
					return now + travel;
				}
				case 1 -> {
					long lost = accident();
					phase = 2;
					awaySince = now;
					if (lost >= 0) {
						net -= lost;
						awaySince = now + REST;
					}
					return awaySince;
				}
				case 2 -> {
					if (!cargo.isEmpty()) sell(dest, cargo, now - awaySince >= MAX_WAIT, now);
					if (!cargo.isEmpty() && now - awaySince < MAX_WAIT) return now + STEP;
					if (!back.isEmpty() && backSince >= 0 && now - backSince >= MAX_WAIT) backhaulProfit += sell(dest, back, true, now);
					if (backhaul && back.isEmpty()) {
						backSince = -1;
						take(dest, autoPlan(this, dest, home, CAPACITY - CarrierProfitSim.units(cargo), now), back, now);
					}
					phase = 3;
					return now + travel(home, dest);
				}
				default -> {
					long lost = accident();
					if (lost >= 0) {
						net -= lost;
						backhaulProfit -= lost; // counted against the return trip
					}
					sellBack(now);
					trips++;
					net -= StaffMath.commission(tripRevenue - tripCost, COMMISSION);
					if (!tripShortage) {
						plainTrips++;
						plainNet += net - tripStart;
					}
					tripRevenue = 0;
					tripCost = 0;
					tripStart = net;
					tripShortage = false;
					phase = 0;
					return lost >= 0 ? now + REST : now;
				}
			}
		}
	}

	/** A home market and its destination. */
	static Mkt[] markets(List<Def> defs, Random r) {
		return markets(defs, r, 1);
	}

	/** A home market and {@code destinations} destinations: the same 12 shared goods, 3 goods of their own each. */
	static Mkt[] markets(List<Def> defs, Random r, int destinations) {
		List<Def> pool = new ArrayList<>(defs);
		java.util.Collections.shuffle(pool, r);
		Mkt[] markets = new Mkt[destinations + 1];
		for (int m = 0; m <= destinations; m++) {
			Def[] d = new Def[SHARED + 3];
			for (int i = 0; i < SHARED; i++) d[i] = pool.get(i);
			for (int i = 0; i < 3; i++) d[SHARED + i] = pool.get((SHARED + m * 3 + i) % pool.size());
			markets[m] = new Mkt(d, r);
		}
		return markets;
	}
}
