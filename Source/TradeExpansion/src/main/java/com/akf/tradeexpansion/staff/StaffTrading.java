package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Propagation;
import com.akf.tradeexpansion.quest.DemandService;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.akf.tradeexpansion.staff.CarrierWork.plan;
import static com.akf.tradeexpansion.staff.StaffService.Changes;
import static com.akf.tradeexpansion.staff.StaffService.clerkImpact;
import static com.akf.tradeexpansion.staff.StaffService.config;
import static com.akf.tradeexpansion.staff.StaffViews.expectedProfit;

/** What all staff trades share: the daily limits, prices, forecasts, plans and the effect on the market (design Q). */
public final class StaffTrading {
	private StaffTrading() {
	}

	/** Adds {@code units} of {@code goodsId} that cost {@code cost} to {@code lines} (one line per good). */
	static void addLine(List<Employee.CargoLine> lines, Identifier goodsId, int units, long cost) {
		for (Employee.CargoLine line : lines) {
			if (line.goods.equals(goodsId)) {
				line.units += units;
				line.cost += cost;
				return;
			}
		}
		lines.add(new Employee.CargoLine(goodsId, units, cost));
	}

	// ---- v0.83: the trading of all employees at one market in one day (staff.marketDailyUnits) ----

	/** Market id → {day, units traded by employees that day}. Not saved: a restart starts the day again. */
	private static final Map<Long, long[]> DAILY_UNITS = new HashMap<>();

	/** Trading units employees may still trade at {@code market} today. */
	static int dailyRoom(Market market, long now) {
		int limit = config().marketDailyUnits;
		if (limit <= 0) return Integer.MAX_VALUE;
		long day = Math.floorDiv(now, PriceModel.TICKS_PER_DAY);
		long[] used = DAILY_UNITS.get(market.id());
		long traded = used == null || used[0] != day ? 0 : used[1];
		return (int) Math.max(0, limit - traded);
	}

	static void countDaily(Market market, int units, long now) {
		if (config().marketDailyUnits <= 0 || units <= 0) return;
		long day = Math.floorDiv(now, PriceModel.TICKS_PER_DAY);
		long[] used = DAILY_UNITS.computeIfAbsent(market.id(), k -> new long[] {day, 0});
		if (used[0] != day) {
			used[0] = day;
			used[1] = 0;
		}
		used[1] += units;
	}

	/** Tests: forgets today's trading of the employees. */
	public static void resetDaily() {
		DAILY_UNITS.clear();
	}

	static boolean has(Market market, FacilityKind kind) {
		return market != null && market.hasFacility(kind);
	}

	static long lineCosts(List<Employee.CargoLine> lines) {
		long cost = 0;
		for (Employee.CargoLine line : lines) cost += line.cost;
		return cost;
	}

	/** One buy or sale of an employee. {@code reason}: why nothing (more) was traded. */
	record Deal(int units, int items, long total, long cost, int kinds, Employee.Status reason) {
		static Deal of(int units, long total, int unit) {
			return new Deal(units, units * unit, total, 0, 1, Employee.Status.WORKING);
		}

		static Deal none(Employee.Status reason) {
			return new Deal(0, 0, 0, 0, 0, reason);
		}
	}

	static int unitOf(Identifier goodsId) {
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		return def == null ? 1 : Math.max(1, def.unit());
	}

	/** Items an automatic carrier carries (all goods). */
	static long cargoItems(Employee e) {
		long items = 0;
		for (Employee.CargoLine line : e.cargo) items += (long) line.units * unitOf(line.goods);
		return items;
	}

	static int unit(Employee e) {
		GoodsDefinition def = GoodsCatalog.get(e.goods);
		return def == null ? 1 : Math.max(1, def.unit());
	}

	/** A good the market deals in openly: not a token (auto_add) and not today's special (D-5), whose shelf changes daily. */
	static boolean regular(Market market, Identifier goodsId) {
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		return def != null && def.autoAdd().isEmpty() && market.good(goodsId) != null && market.params(goodsId) != null && !market.isSpecial(goodsId);
	}

	/** v0.48.1: a carrier's prices at a market: the spread × {@code staff.carrierSpreadMultiplier} (wholesale). */
	static GoodParams carrierParams(Market market, Identifier goodsId) {
		GoodParams p = market.params(goodsId);
		return p == null ? null : StaffMath.withSpread(p, config().carrierSpreadMultiplier);
	}

	/**
	 * v1.88: when a carrier buys, and what its owner's other carriers are taking to each market (market id → goods → units):
	 * those goods are sold there too, so what they do to the price counts as done.
	 *
	 * @param pace AF-9: the multiplier of the carrier's travel time (its skill)
	 */
	record Forecast(long time, double pace, Map<Long, Map<Identifier, Integer>> coming) {
		/** The same, {@code ticks} later. */
		Forecast after(long ticks) {
			return new Forecast(time + ticks, pace, coming);
		}

		int units(Market market, Identifier goodsId) {
			return coming.getOrDefault(market.id(), Map.of()).getOrDefault(goodsId, 0);
		}
	}

	/** The forecast for a carrier of {@code owner}; {@code self}: its id, whose own cargo does not count (-1: a new one). */
	static Forecast forecast(MarketRegistry registry, UUID owner, int self, long now) {
		Map<Long, Map<Identifier, Integer>> coming = new HashMap<>();
		double pace = 1;
		for (Employee o : registry.employees()) {
			if (o.id == self) pace = StaffMath.carrierPace(o.skill());
			if (o.id == self || o.role != Employee.Role.CARRIER || o.quit() || !o.owner.equals(owner)) continue;
			if (o.paused && o.phase == Employee.Phase.HOME) continue; // its cargo goes nowhere
			if (o.auto()) for (Employee.CargoLine line : o.cargo) coming(coming, o.destination, line.goods, line.units);
			else coming(coming, o.destination, o.goods, o.stock);
			for (Employee.CargoLine line : o.returnCargo) coming(coming, o.home, line.goods, line.units);
		}
		return new Forecast(now, pace, coming);
	}

	private static void coming(Map<Long, Map<Identifier, Integer>> coming, long market, Identifier goodsId, int units) {
		if (units > 0) coming.computeIfAbsent(market, k -> new HashMap<>()).merge(goodsId, units, Integer::sum);
	}

	/** v1.87: {@link #carrierParams(Market, Identifier)} at the later time {@code time}, without what ends before then ({@code coming}: v1.88). */
	static GoodParams carrierParams(Market market, Identifier goodsId, long time, int coming) {
		GoodParams p = market.paramsAt(goodsId, time, coming);
		return p == null ? null : StaffMath.withSpread(p, config().carrierSpreadMultiplier);
	}

	/** Travel time of one way between the two markets (ticks), for a carrier of {@code pace} ({@link StaffMath#carrierPace}). */
	static long travel(Market home, Market destination, double pace) {
		return StaffMath.travelTicks(MarketRegistry.linkedDistance(home, destination), config().carrierBlocksPerDay, harbor(home, destination) * pace);
	}

	static double accidentChance(Market home, Market destination) {
		TradeExpansionConfig.Staff c = config();
		double distance = MarketRegistry.linkedDistance(home, destination);
		return StaffMath.accidentChance(distance, c.accidentBase, c.accidentPerThousandBlocks, c.accidentMax) * watchtower(home, destination);
	}

	/** v0.51: a harbor at either end makes trips faster (by water): the multiplier of the travel time. */
	static double harbor(Market home, Market destination) {
		return atEitherEnd(home, destination, FacilityKind.HARBOR, 1, TradeExpansionConfig.get().development.harborTravelMultiplier);
	}

	/** v0.51: a watchtower at either end makes accidents rarer. */
	static double watchtower(Market home, Market destination) {
		return atEitherEnd(home, destination, FacilityKind.WATCHTOWER, 0, TradeExpansionConfig.get().development.watchtowerAccidentMultiplier);
	}

	/** A lowering multiplier {@code base} of a building at either end of a trip: the stronger one (N-11: by its level), else 1. */
	private static double atEitherEnd(Market home, Market destination, FacilityKind kind, int effect, double base) {
		double m = 1.0;
		if (has(home, kind)) m = Math.min(m, FacilityEffects.raise(home, kind, effect, base));
		if (has(destination, kind)) m = Math.min(m, FacilityEffects.raise(destination, kind, effect, base));
		return m;
	}

	/** Mean share of the cargo lost in an accident. */
	static double lostShare() {
		return (config().accidentLossMin + config().accidentLossMax) / 2;
	}

	/** Brings both markets up to date; {@code false} when one cannot be reached (its dimension is not loaded). */
	static boolean touch(MinecraftServer server, Market... markets) {
		for (Market m : markets) {
			ServerLevel level = server.getLevel(m.dimension());
			if (level == null) return false;
			MarketUpkeep.touch(level, m);
		}
		return true;
	}

	/** Sells up to {@code maxUnits} at the market while the unit price is at least the sell limit and it takes them. */
	static Deal sell(MinecraftServer server, MarketRegistry registry, Market market, Employee e, int maxUnits, long now, Changes changes) {
		ServerLevel level = server.getLevel(market.dimension());
		GoodsDefinition def = GoodsCatalog.get(e.goods);
		if (level == null || def == null) return Deal.none(Employee.Status.NOT_DEALT);
		MarketUpkeep.touch(level, market);
		if (!def.sell() || !regular(market, e.goods)) return Deal.none(Employee.Status.NOT_DEALT);
		GoodState state = market.good(e.goods);
		GoodParams p = market.params(e.goods);
		int room = dailyRoom(market, now); // v0.83
		if (room <= 0) return Deal.none(Employee.Status.MARKET_BUSY);
		int max = Math.min(Math.min(maxUnits, room), PriceModel.sellCapacity(p, state));
		if (max <= 0) return Deal.none(Employee.Status.WAIT_SELL);
		double impact = e.role == Employee.Role.CLERK ? clerkImpact(market) : 1.0;
		int n;
		long total;
		if (impact < 1.0) { // v0.79 guild hall: each unit moves the price less, so more sell before the lowest price
			StaffMath.SellPlan plan = StaffMath.planSell(p, state.pressure(), max, e.sellLimit, impact);
			n = plan.units();
			total = plan.total();
			if (n <= 0) return Deal.none(Employee.Status.WAIT_SELL);
			state.setPressure(p.clampPressure(state.pressure() + n * impact));
			state.setStock(state.stock() + n);
		} else {
			n = StaffMath.sellableWithin(p, state.pressure(), max, e.sellLimit);
			if (n <= 0) return Deal.none(Employee.Status.WAIT_SELL);
			total = PriceModel.sumSell(p, state.pressure(), n);
			PriceModel.applySell(p, state, n);
		}
		state.setLastTradeGameTime(now);
		traded(registry, market, e.goods, n * impact, now, changes);
		countDaily(market, n, now);
		logTrade(server, e, e.goods, false, def, n, market, total);
		return Deal.of(n, total, def.unit());
	}

	/** v0.48.1: what an automatic carrier would take on one trip: several goods, the most profitable first. */
	record AutoPlan(List<Identifier> goods, List<StaffMath.BuyPlan> plans, int units, long items, long total, long profit) {
		int kinds() {
			return goods.size();
		}

		static final AutoPlan NONE = new AutoPlan(List.of(), List.of(), 0, 0, 0, 0);
	}

	/**
	 * Plans an automatic carrier's purchase at {@code home} for {@code destination}: every good that should sell for more
	 * there (expected profit &gt; 0), the best first, sharing {@code capacity} units and {@code funds}. Goods are
	 * independent, so planning one after another on the states now is the same as buying them one after another.
	 */
	static AutoPlan autoPlan(Market home, Market destination, int capacity, long funds, Forecast when) {
		record Option(Identifier goods, long profit) {
		}
		List<Option> options = new ArrayList<>();
		for (Identifier goodsId : home.goods().keySet()) {
			if (home.bonusSpecials().contains(goodsId)) continue; // shown only to some players
			StaffMath.BuyPlan plan = plan(home, destination, goodsId, capacity, Long.MAX_VALUE, Long.MAX_VALUE, when);
			if (plan == null || plan.units() <= 0) continue;
			long profit = expectedProfit(home, destination, plan);
			if (profit > 0) options.add(new Option(goodsId, profit));
		}
		options.sort(Comparator.comparingLong((Option o) -> -o.profit()).thenComparing(Option::goods));
		List<Identifier> goods = new ArrayList<>();
		List<StaffMath.BuyPlan> plans = new ArrayList<>();
		int room = capacity;
		long left = funds;
		int units = 0;
		long items = 0;
		long total = 0;
		long profit = 0;
		for (Option o : options) {
			if (room <= 0) break;
			StaffMath.BuyPlan plan = plan(home, destination, o.goods(), room, Long.MAX_VALUE, left, when);
			if (plan == null || plan.units() <= 0) continue;
			goods.add(o.goods());
			plans.add(plan);
			room -= plan.units();
			left -= plan.total();
			units += plan.units();
			items += (long) plan.units() * unitOf(o.goods());
			total += plan.total();
			profit += expectedProfit(home, destination, plan);
		}
		return new AutoPlan(goods, plans, units, items, total, profit);
	}

	/**
	 * Sells every good of {@code lines} at {@code market} while the price is above what it cost ({@code clear}, v1.81: at any
	 * price) and the market takes it; drops sold-out lines.
	 */
	static Deal sellLines(MinecraftServer server, MarketRegistry registry, Market market, Employee e, List<Employee.CargoLine> lines,
			boolean clear, long now, Changes changes) {
		if (!touch(server, market)) return Deal.none(Employee.Status.NOT_DEALT);
		int room = dailyRoom(market, now); // v0.83
		if (room <= 0) return Deal.none(Employee.Status.MARKET_BUSY);
		double step = config().carrierPriceImpact;
		int units = 0;
		long items = 0;
		long total = 0;
		long cost = 0;
		int kinds = 0;
		for (Employee.CargoLine line : lines) {
			GoodsDefinition def = GoodsCatalog.get(line.goods);
			if (line.units <= 0 || def == null || !def.sell() || !regular(market, line.goods)) continue;
			if (units >= room) break;
			GoodState state = market.good(line.goods);
			GoodParams p = market.params(line.goods);
			int max = Math.min(Math.min(line.units, room - units), PriceModel.sellCapacity(p, state));
			if (max <= 0) continue;
			long minPrice = StaffMath.leastPrice(1, line.cost, line.units, clear);
			StaffMath.SellPlan plan = StaffMath.planSell(carrierParams(market, line.goods), state.pressure(), max, minPrice, step);
			if (plan.units() <= 0) continue;
			state.setPressure(p.clampPressure(state.pressure() + plan.units() * step));
			state.setStock(state.stock() + plan.units());
			state.setLastTradeGameTime(now);
			traded(registry, market, line.goods, plan.units() * step, now, changes);
			countDaily(market, plan.units(), now);
			long lineCost = StaffMath.shareOf(line.cost, plan.units(), line.units);
			line.units -= plan.units();
			line.cost -= lineCost;
			units += plan.units();
			items += (long) plan.units() * Math.max(1, def.unit());
			total += plan.total();
			cost += lineCost;
			kinds++;
			logTrade(server, e, line.goods, false, def, plan.units(), market, plan.total());
			DemandService.onCarrierSold(server, market, e.owner, e.ownerName, line.goods, plan.units(), now); // K-2 v0.90
		}
		lines.removeIf(l -> l.units <= 0);
		if (units <= 0) return Deal.none(Employee.Status.WAIT_SELL);
		return new Deal(units, (int) items, total, cost, kinds, Employee.Status.WORKING);
	}

	/** After a trade: the X change spreads to nearby markets (C-2) and everyone looking at them gets new prices. */
	static void traded(MarketRegistry registry, Market market, Identifier goodsId, double deltaX, long now, Changes changes) {
		changes.markets.add(market.id());
		for (Market m : Propagation.apply(registry, market, goodsId, deltaX, now)) changes.markets.add(m.id());
		changes.dirty = true;
	}

	/** Every trade of a hired hand: the trade log and the API event (S-1). */
	static void logTrade(MinecraftServer server, Employee e, Identifier goodsId, boolean buy, GoodsDefinition def, int units, Market market,
			long total) {
		int items = units * Math.max(1, def.unit());
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} ({} #{}) {} {} x{} @market#{} total={}{}", e.ownerName, e.role.name().toLowerCase(java.util.Locale.ROOT), e.id,
					buy ? "STAFF BUY" : "STAFF SELL", def.item(), items, market.id(), CoinItem.formatCopper(total),
					!buy && market.shortages().containsKey(goodsId) ? " (shortage)" : ""); // before the sale counts toward it (K-2)
		}
		TradeExpansionEvents.STAFF_TRADE.invoker().onStaffTrade(new TradeExpansionEvents.StaffTrade(
				server, e.owner, e.ownerName, e.id, switch (e.role) {
					case CARRIER -> TradeExpansionEvents.StaffRole.CARRIER;
					case CLERK -> TradeExpansionEvents.StaffRole.CLERK;
					case EXPLORER -> TradeExpansionEvents.StaffRole.EXPLORER;
				},
				market.id(), goodsId, def.item(), buy, units, items, total));
	}

	static boolean linked(Market a, Market b) {
		if (a.dimension().equals(b.dimension())) return true;
		return b.dimension().equals(MarketRegistry.linkedDimension(a.dimension()));
	}

	/** Items in {@code lines}. */
	static long lineItems(List<Employee.CargoLine> lines) {
		long items = 0;
		for (Employee.CargoLine line : lines) items += (long) line.units * unitOf(line.goods);
		return items;
	}
}
