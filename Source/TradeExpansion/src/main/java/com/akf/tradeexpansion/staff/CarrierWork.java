package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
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
import com.akf.tradeexpansion.market.Propagation;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.quest.DemandService;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static com.akf.tradeexpansion.staff.StaffService.Changes;
import static com.akf.tradeexpansion.staff.StaffService.RETRY_TICKS;
import static com.akf.tradeexpansion.staff.StaffService.commissionRate;
import static com.akf.tradeexpansion.staff.StaffService.config;
import static com.akf.tradeexpansion.staff.StaffService.setStatus;
import static com.akf.tradeexpansion.staff.StaffText.describe;
import static com.akf.tradeexpansion.staff.StaffText.log;
import static com.akf.tradeexpansion.staff.StaffText.tellOwner;
import static com.akf.tradeexpansion.staff.StaffTrading.AutoPlan;
import static com.akf.tradeexpansion.staff.StaffTrading.Deal;
import static com.akf.tradeexpansion.staff.StaffTrading.Forecast;
import static com.akf.tradeexpansion.staff.StaffTrading.accidentChance;
import static com.akf.tradeexpansion.staff.StaffTrading.addLine;
import static com.akf.tradeexpansion.staff.StaffTrading.autoPlan;
import static com.akf.tradeexpansion.staff.StaffTrading.cargoItems;
import static com.akf.tradeexpansion.staff.StaffTrading.carrierParams;
import static com.akf.tradeexpansion.staff.StaffTrading.countDaily;
import static com.akf.tradeexpansion.staff.StaffTrading.dailyRoom;
import static com.akf.tradeexpansion.staff.StaffTrading.forecast;
import static com.akf.tradeexpansion.staff.StaffTrading.harbor;
import static com.akf.tradeexpansion.staff.StaffTrading.has;
import static com.akf.tradeexpansion.staff.StaffTrading.lineCosts;
import static com.akf.tradeexpansion.staff.StaffTrading.lineItems;
import static com.akf.tradeexpansion.staff.StaffTrading.linked;
import static com.akf.tradeexpansion.staff.StaffTrading.logTrade;
import static com.akf.tradeexpansion.staff.StaffTrading.lostShare;
import static com.akf.tradeexpansion.staff.StaffTrading.regular;
import static com.akf.tradeexpansion.staff.StaffTrading.sellLines;
import static com.akf.tradeexpansion.staff.StaffTrading.touch;
import static com.akf.tradeexpansion.staff.StaffTrading.traded;
import static com.akf.tradeexpansion.staff.StaffTrading.travel;
import static com.akf.tradeexpansion.staff.StaffTrading.unit;
import static com.akf.tradeexpansion.staff.StaffTrading.unitOf;
import static com.akf.tradeexpansion.staff.StaffTrading.watchtower;
import static com.akf.tradeexpansion.staff.StaffViews.candidates;
import static com.akf.tradeexpansion.staff.StaffViews.expectedProfit;

/** The trips of a carrier: buying, choosing a destination, accidents, selling and the cargo brought back (design Q). */
final class CarrierWork {
	private CarrierWork() {
	}

	static void carrierStep(MinecraftServer server, MarketRegistry registry, Employee e, Market home, long now, Changes changes) {
		Market destination = registry.get(e.destination);
		switch (e.phase) {
			case HOME -> {
				sellReturnCargo(server, registry, home, e, now, changes); // v0.54: what is left of the return cargo
				if (e.roam && e.stock <= 0) { // v0.83: the best destination for this trip
					Market best = chooseDestination(server, registry, home, e, now);
					if (best != null && best.id() != e.destination) {
						e.destination = best.id();
						destination = best;
						log(e, now, "roam_chose", null, best.id());
					}
				}
				if (destination == null || !linked(home, destination)) {
					setStatus(server, e, Employee.Status.NOT_DEALT, now, changes);
					e.nextTime = now + RETRY_TICKS;
					return;
				}
				// v0.48.1: no buying while goods left unsold last time are carried; they go first.
				int room = e.quantity - e.returnUnits(); // v0.54: unsold return cargo takes room too
				Deal deal = e.stock > 0 ? Deal.none(Employee.Status.WORKING) : room <= 0 ? Deal.none(Employee.Status.WAIT_SELL)
						: e.auto() ? autoBuy(server, registry, home, destination, e, room, now, changes)
						: carrierBuy(server, registry, home, destination, e, room, now, changes);
				if (deal.units() > 0) {
					e.marginWarned = false;
					e.stock += deal.units();
					e.purse -= deal.total();
					e.spent += deal.total();
					e.cargoCost += deal.total();
					if (e.auto()) log(e, now, "bought_mix", null, destination.id(), deal.kinds(), deal.items(), deal.total());
					else log(e, now, "bought", e.goods, destination.id(), deal.items(), deal.total());
				}
				// v0.54: with nothing to take there, it still goes when the return cargo should pay
				if (e.stock > 0 || returnTripPays(server, home, destination, e, now)) {
					if (e.stock <= 0) log(e, now, "departed_empty", null, destination.id()); // for the return cargo only
					depart(e, Employee.Phase.OUTBOUND, home, destination, now);
					setStatus(server, e, Employee.Status.WORKING, now, changes);
				} else {
					setStatus(server, e, deal.reason(), now, changes);
					e.nextTime = now + RETRY_TICKS;
					warnNoMargin(server, registry, e, deal.reason(), now);
				}
			}
			case OUTBOUND -> {
				double distance = destination == null ? 0 : MarketRegistry.linkedDistance(home, destination);
				if (accident(server, registry, e, distance, now, changes)) return;
				e.phase = Employee.Phase.AWAY;
				if (e.status == Employee.Status.RESTING) return; // rests first; selling starts at nextTime
				e.phaseStart = now;
				e.nextTime = now;
				setStatus(server, e, Employee.Status.WORKING, now, changes);
			}
			case AWAY -> {
				if (e.status == Employee.Status.RESTING) {
					e.phaseStart = now; // the waiting time at the destination starts after the rest
					setStatus(server, e, Employee.Status.WORKING, now, changes);
				}
				if (destination == null) {
					log(e, now, "destination_gone", e.goods, -1);
					depart(e, Employee.Phase.RETURNING, home, null, now);
					return;
				}
				// v1.81: what did not sell above its cost while it waited goes at any price, so the next trip can take new goods
				boolean clear = StaffMath.waitedOut(e.phaseStart, now, config().carrierMaxWaitDays);
				Deal deal = e.auto() ? sellLines(server, registry, destination, e, e.cargo, clear, now, changes)
						: carrierSell(server, registry, destination, e, clear, now, changes);
				if (deal.units() > 0) {
					long cost = e.auto() ? deal.cost() : StaffMath.shareOf(e.cargoCost, deal.units(), e.stock);
					e.cargoCost -= cost;
					e.stock -= deal.units();
					e.purse += deal.total();
					e.earned += deal.total();
					e.tripRevenue += deal.total();
					e.tripCost += cost; // what the goods sold on this trip cost (the commission is on the difference)
					LedgerService.onStaff(server, e.owner, deal.total() - cost); // T
					e.sold += deal.units();
					if (e.auto()) log(e, now, "sold_mix", null, destination.id(), deal.kinds(), deal.items(), deal.total(), cost);
					else log(e, now, "sold", e.goods, destination.id(), deal.items(), deal.total(), cost);
				}
				double distance = MarketRegistry.linkedDistance(home, destination);
				if (e.stock <= 0) {
					clearReturnCargo(server, registry, destination, e, now, changes);
					buyReturnCargo(server, registry, destination, home, e, now, changes);
					depart(e, Employee.Phase.RETURNING, home, destination, now);
					setStatus(server, e, Employee.Status.WORKING, now, changes);
				} else if (now - e.phaseStart >= Math.round(config().carrierMaxWaitDays * PriceModel.TICKS_PER_DAY)) {
					if (e.auto()) log(e, now, "leftover_mix", null, destination.id(), cargoItems(e));
					else log(e, now, "leftover", e.goods, destination.id(), (long) e.stock * unit(e));
					clearReturnCargo(server, registry, destination, e, now, changes);
					buyReturnCargo(server, registry, destination, home, e, now, changes);
					depart(e, Employee.Phase.RETURNING, home, destination, now);
					setStatus(server, e, Employee.Status.WORKING, now, changes);
				} else {
					setStatus(server, e, deal.units() > 0 ? Employee.Status.WAIT_SELL : deal.reason(), now, changes);
					e.nextTime = now + RETRY_TICKS;
				}
			}
			case RETURNING -> {
				double distance = destination == null ? 0 : MarketRegistry.linkedDistance(home, destination);
				if (e.loaded() && accident(server, registry, e, distance, now, changes)) return;
				sellReturnCargo(server, registry, home, e, now, changes); // v0.54: part of this round trip
				int skill = e.skill();
				e.trips++;
				// v0.48.1: the carrier's pay is a share of the round trip's profit (nothing without profit).
				long profit = e.tripRevenue - e.tripCost;
				long commission = Math.min(e.purse, StaffMath.commission(profit, config().carrierCommission));
				e.purse -= commission;
				e.wages += commission;
				LedgerService.onStaff(server, e.owner, -commission); // T
				log(e, now, "returned", null, -1, e.trips, profit - commission, commission);
				TradeExpansionConfig.logPlay("{} (carrier #{}) TRIP {} market#{} -> market#{} profit={} commission={} day={}", e.ownerName, e.id, e.trips, home.id(),
						destination == null ? -1 : destination.id(), profit - commission, commission,
						String.format(java.util.Locale.ROOT, "%.2f", now / (double) PriceModel.TICKS_PER_DAY));
				learned(server, registry, e, home, skill, now); // AF-9
				ServerPlayer owner = profit - commission > 0 ? server.getPlayerList().getPlayer(e.owner) : null;
				if (owner != null) TradeAdvancements.event(owner, TradeAdvancements.STAFF_PROFIT, profit - commission); // R
				e.tripRevenue = 0;
				e.tripCost = 0;
				e.phase = Employee.Phase.HOME;
				e.phaseStart = now;
				if (e.status != Employee.Status.RESTING) {
					e.nextTime = now;
					setStatus(server, e, Employee.Status.WORKING, now, changes);
				}
			}
			default -> {
			}
		}
	}

	/** AF-9: tells the owner of a carrier or clerk that it got better at its work (its skill was {@code before}). */
	static void learned(MinecraftServer server, MarketRegistry registry, Employee e, Market home, int before, long now) {
		int skill = e.skill();
		if (skill <= before) return;
		// the value that got better, in tenths of a percent: how much faster a carrier is, the share a clerk takes
		long value = Math.round((e.role == Employee.Role.CARRIER ? 1 - StaffMath.carrierPace(skill) : commissionRate(e, home)) * 1000);
		log(e, now, e.role == Employee.Role.CARRIER ? "skill_carrier" : "skill_clerk", null, -1, skill, value);
		tellOwner(server, e, describe(registry, e, e.log.getLast()));
		TradeExpansionConfig.logPlay("{} ({} #{}) SKILL {}", e.ownerName, e.role.name().toLowerCase(java.util.Locale.ROOT), e.id, skill);
	}

	private static void depart(Employee e, Employee.Phase phase, Market home, Market destination, long now) {
		double distance = home == null || destination == null ? 0 : MarketRegistry.linkedDistance(home, destination);
		e.phase = phase;
		e.phaseStart = now;
		e.nextTime = now + StaffMath.travelTicks(distance, config().carrierBlocksPerDay,
				harbor(home, destination) * StaffMath.carrierPace(e.skill())); // v0.51: by water; AF-9: a skilled one is faster
	}

	/**
	 * v0.83: a carrier of one good that has found no profit at home for {@code staff.noMarginNoticeDays} tells its owner
	 * once (the price gap it was hired for has closed), suggesting おまかせ. Again only after it has bought something.
	 */
	private static void warnNoMargin(MinecraftServer server, MarketRegistry registry, Employee e, Employee.Status reason, long now) {
		double days = config().noMarginNoticeDays;
		if (e.auto() || e.marginWarned || days <= 0) return;
		if (reason != Employee.Status.NO_MARGIN && reason != Employee.Status.WAIT_PRICE) return;
		if (now - e.phaseStart < Math.round(days * PriceModel.TICKS_PER_DAY)) return;
		e.marginWarned = true;
		log(e, now, "no_margin_long", e.goods, e.destination);
		tellOwner(server, e, describe(registry, e, e.log.getLast()));
	}

	/** v0.83: one destination of a carrier choosing it every trip, and what the trip there should bring per day. */
	record RoamOption(Market market, long profit, double perDay) {
	}

	/**
	 * v0.83: the destinations a carrier at {@code home} could choose from ({@code staff.carrierRoamChoices} nearest), each
	 * with the expected profit of a round trip now (the goods taken there and the return cargo) and that profit per day of
	 * travel, the best per day first. Only those with a profit.
	 */
	static List<RoamOption> roamOptions(MinecraftServer server, MarketRegistry registry, Market home, Identifier goodsId, int quantity,
			long buyLimit, long funds, Forecast when) {
		return roamOptions(home, nearest(candidates(server, registry, home)), goodsId, quantity, buyLimit, funds, when);
	}

	/** The {@code staff.carrierRoamChoices} nearest of {@code candidates} (nearest first). */
	static List<Market> nearest(List<Market> candidates) {
		int n = Math.max(1, config().carrierRoamChoices);
		return candidates.size() > n ? candidates.subList(0, n) : candidates;
	}

	static List<RoamOption> roamOptions(Market home, List<Market> near, Identifier goodsId, int quantity, long buyLimit, long funds,
			Forecast when) {
		List<RoamOption> options = new ArrayList<>();
		for (Market m : near) {
			long out;
			if (Employee.AUTO.equals(goodsId)) {
				out = autoPlan(home, m, quantity, funds, when).profit();
			} else {
				StaffMath.BuyPlan plan = plan(home, m, goodsId, quantity, buyLimit, funds, when);
				out = plan == null || plan.units() <= 0 ? 0 : Math.max(0, expectedProfit(home, m, plan));
			}
			long back = Math.max(0, returnPlan(m, home, quantity, funds, when.after(travel(home, m, when.pace()))).profit());
			long profit = out + back;
			if (profit <= 0) continue;
			double days = 2.0 * travel(home, m, when.pace()) / PriceModel.TICKS_PER_DAY;
			options.add(new RoamOption(m, profit, StaffMath.perDay(profit, days)));
		}
		options.sort(Comparator.comparingDouble((RoamOption o) -> -o.perDay()).thenComparingLong(o -> o.market().id()));
		return options;
	}

	/** v0.83: where a roaming carrier goes this trip, or {@code null} when no destination pays now. */
	private static Market chooseDestination(MinecraftServer server, MarketRegistry registry, Market home, Employee e, long now) {
		if (!touch(server, home)) return null;
		int room = e.quantity - e.returnUnits();
		if (room <= 0) return null;
		List<RoamOption> options = roamOptions(server, registry, home, e.goods, room, e.buyLimit, e.purse,
				forecast(registry, e.owner, e.id, now));
		return options.isEmpty() ? null : options.getFirst().market();
	}

	/**
	 * Rolls the accident of a loaded trip that just ended. On an accident part of the cargo is lost and the carrier rests
	 * ({@code staff.accidentRestDays}) or quits ({@code staff.quitChance}, the rest of the cargo is lost too).
	 *
	 * @return the carrier quit
	 */
	private static boolean accident(MinecraftServer server, MarketRegistry registry, Employee e, double distance, long now, Changes changes) {
		if (!e.loaded()) return false;
		TradeExpansionConfig.Staff c = config();
		Random random = new Random(e.id * 0x9E3779B97F4A7C15L ^ e.nextTime ^ e.trips);
		Market home = registry.get(e.home);
		Market destination = e.destination < 0 ? null : registry.get(e.destination);
		double chance = StaffMath.accidentChance(distance, c.accidentBase, c.accidentPerThousandBlocks, c.accidentMax) * watchtower(home, destination);
		if (random.nextDouble() >= chance) return false;
		double fraction = c.accidentLossMin + (c.accidentLossMax - c.accidentLossMin) * random.nextDouble();
		// every good carried (and the return cargo, v0.54) loses the same share
		long lostItems = 0;
		long cost = 0;
		if (e.auto()) {
			Loss loss = lose(e.cargo, fraction);
			e.stock -= loss.units();
			e.cargoCost -= loss.cost();
			lostItems += loss.items();
			cost += loss.cost();
		} else if (e.stock > 0) {
			int lost = StaffMath.lostUnits(e.stock, fraction);
			long lineCost = StaffMath.shareOf(e.cargoCost, lost, e.stock);
			e.stock -= lost;
			e.cargoCost -= lineCost;
			lostItems += (long) lost * unit(e);
			cost += lineCost;
		}
		boolean returnLoss = !e.returnCargo.isEmpty();
		Loss back = lose(e.returnCargo, fraction);
		lostItems += back.items();
		cost += back.cost();
		e.lost += cost;
		LedgerService.onStaff(server, e.owner, -cost); // T: what the lost goods cost
		if (e.auto() || returnLoss) log(e, now, "accident_mix", null, -1, lostItems, cost);
		else log(e, now, "accident", e.goods, -1, lostItems, cost);
		Component line = describe(registry, e, e.log.getLast());
		boolean spring = has(home, FacilityKind.HOT_SPRING); // v0.51: a hot spring at home
		TradeExpansionConfig.Development dev = TradeExpansionConfig.get().development;
		if (random.nextDouble() < c.quitChance * (spring ? FacilityEffects.raise(home, FacilityKind.HOT_SPRING, 1, Math.clamp(dev.hotSpringQuitMultiplier, 0.0, 1.0)) : 1.0)) {
			long left = e.cargoCost + lineCosts(e.returnCargo);
			e.lost += left; // what is left of the cargo goes with the carrier
			LedgerService.onStaff(server, e.owner, -left); // T
			e.stock = 0;
			e.cargoCost = 0;
			e.cargo.clear();
			e.returnCargo.clear();
			e.phase = Employee.Phase.QUIT;
			log(e, now, "quit", null, -1);
			tellOwner(server, e, line.copy().append(" ").append(describe(registry, e, e.log.getLast())));
			setStatus(server, e, Employee.Status.QUIT, now, changes);
			changes.dirty = true;
			return true;
		}
		tellOwner(server, e, line);
		e.nextTime = now + Math.round(c.accidentRestDays * (spring ? FacilityEffects.raise(home, FacilityKind.HOT_SPRING, 0, Math.clamp(dev.hotSpringRestMultiplier, 0.0, 1.0)) : 1.0)
				* PriceModel.TICKS_PER_DAY);
		setStatus(server, e, Employee.Status.RESTING, now, changes);
		return false;
	}

	/** What an accident took from some cargo lines. */
	private record Loss(int units, long items, long cost) {
	}

	/** Takes {@code fraction} of every line (rounded up, at least one unit, StaffMath.lostUnits) and drops empty lines. */
	private static Loss lose(List<Employee.CargoLine> lines, double fraction) {
		int units = 0;
		long items = 0;
		long cost = 0;
		for (Employee.CargoLine line : lines) {
			if (line.units <= 0) continue;
			int lost = StaffMath.lostUnits(line.units, fraction);
			long lineCost = StaffMath.shareOf(line.cost, lost, line.units);
			line.units -= lost;
			line.cost -= lineCost;
			units += lost;
			items += (long) lost * unitOf(line.goods);
			cost += lineCost;
		}
		lines.removeIf(l -> l.units <= 0);
		return new Loss(units, items, cost);
	}

	/**
	 * What a carrier would buy at {@code home} for {@code destination} now: one unit after another while the price is at
	 * most {@code maxPrice}, within {@code funds}, and the unit should sell for more at the destination (its state now,
	 * the units before it sold, the accident risk counted), no more than the destination has room for now (v1.81).
	 * {@code null} when the good cannot go this way. It buys at {@code time} and sells when it arrives: a shortage, trend or
	 * market event that ends before then does not count (v1.87), and what the owner's other carriers bring there counts as
	 * sold (v1.88).
	 */
	static StaffMath.BuyPlan plan(Market home, Market destination, Identifier goodsId, int maxUnits, long maxPrice, long funds,
			Forecast when) {
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (def == null || !def.buy() || !def.sell() || !regular(home, goodsId) || !regular(destination, goodsId)) return null;
		GoodState a = home.good(goodsId);
		GoodState b = destination.good(goodsId);
		int coming = when.units(destination, goodsId);
		int max = Math.min(Math.min(maxUnits, (int) Math.floor(a.stock())), PriceModel.sellCapacity(destination.params(goodsId), b) - coming);
		if (max <= 0) return StaffMath.BuyPlan.NONE;
		double keep = 1 - accidentChance(home, destination) * lostShare();
		double step = config().carrierPriceImpact;
		GoodParams there = carrierParams(destination, goodsId, when.time() + travel(home, destination, when.pace()), coming);
		return StaffMath.planBuy(carrierParams(home, goodsId, when.time(), 0), a.pressure(), there, there.clampPressure(b.pressure() + coming * step), max,
				maxPrice, funds, step, keep);
	}

	/** v0.48.1: the carrier buys only what should sell for more at its destination (and within its limit and purse). */
	private static Deal carrierBuy(MinecraftServer server, MarketRegistry registry, Market home, Market destination, Employee e, int capacity, long now,
			Changes changes) {
		GoodsDefinition def = GoodsCatalog.get(e.goods);
		if (def == null || !touch(server, home, destination)) return Deal.none(Employee.Status.NOT_DEALT);
		int room = dailyRoom(home, now); // v0.83
		if (room <= 0) return Deal.none(Employee.Status.MARKET_BUSY);
		StaffMath.BuyPlan plan = plan(home, destination, e.goods, Math.min(capacity, room), e.buyLimit, e.purse,
				forecast(registry, e.owner, e.id, now));
		if (plan == null) return Deal.none(Employee.Status.NOT_DEALT);
		GoodState state = home.good(e.goods);
		if (plan.units() <= 0) {
			if (Math.floor(state.stock()) < 1) return Deal.none(Employee.Status.WAIT_STOCK);
			if (PriceModel.sellCapacity(destination.params(e.goods), destination.good(e.goods)) <= 0) return Deal.none(Employee.Status.WAIT_SELL);
			long price = PriceModel.buyPrice(carrierParams(home, e.goods), state.pressure());
			return Deal.none(price > e.buyLimit ? Employee.Status.WAIT_PRICE : price > e.purse ? Employee.Status.WAIT_FUNDS : Employee.Status.NO_MARGIN);
		}
		GoodParams p = home.params(e.goods);
		double step = config().carrierPriceImpact;
		state.setPressure(p.clampPressure(state.pressure() - plan.units() * step));
		state.setStock(state.stock() - plan.units());
		state.setLastTradeGameTime(now);
		traded(registry, home, e.goods, -plan.units() * step, now, changes);
		countDaily(home, plan.units(), now);
		logTrade(server, e, e.goods, true, def, plan.units(), home, plan.total());
		return Deal.of(plan.units(), plan.total(), def.unit());
	}

	/**
	 * v0.48.1: the carrier sells at wholesale prices while the price is at least its limit and above what the goods cost
	 * ({@code clear}, v1.81: also below the cost).
	 */
	private static Deal carrierSell(MinecraftServer server, MarketRegistry registry, Market market, Employee e, boolean clear, long now, Changes changes) {
		GoodsDefinition def = GoodsCatalog.get(e.goods);
		if (def == null || e.stock <= 0 || !touch(server, market)) return Deal.none(Employee.Status.NOT_DEALT);
		if (!def.sell() || !regular(market, e.goods)) return Deal.none(Employee.Status.NOT_DEALT);
		GoodState state = market.good(e.goods);
		GoodParams p = market.params(e.goods);
		int room = dailyRoom(market, now); // v0.83
		if (room <= 0) return Deal.none(Employee.Status.MARKET_BUSY);
		int max = Math.min(Math.min(e.stock, room), PriceModel.sellCapacity(p, state));
		if (max <= 0) return Deal.none(Employee.Status.WAIT_SELL);
		long minPrice = StaffMath.leastPrice(e.sellLimit, e.cargoCost, e.stock, clear);
		double step = config().carrierPriceImpact;
		StaffMath.SellPlan plan = StaffMath.planSell(carrierParams(market, e.goods), state.pressure(), max, minPrice, step);
		if (plan.units() <= 0) return Deal.none(Employee.Status.WAIT_SELL);
		state.setPressure(p.clampPressure(state.pressure() + plan.units() * step));
		state.setStock(state.stock() + plan.units());
		state.setLastTradeGameTime(now);
		traded(registry, market, e.goods, plan.units() * step, now, changes);
		countDaily(market, plan.units(), now);
		logTrade(server, e, e.goods, false, def, plan.units(), market, plan.total());
		DemandService.onCarrierSold(server, market, e.owner, e.ownerName, e.goods, plan.units(), now); // K-2 v0.90
		return Deal.of(plan.units(), plan.total(), def.unit());
	}

	/** v0.48.1: an automatic carrier buys everything that should sell for more at its destination. */
	private static Deal autoBuy(MinecraftServer server, MarketRegistry registry, Market home, Market destination, Employee e, int capacity, long now,
			Changes changes) {
		if (!touch(server, home, destination)) return Deal.none(Employee.Status.NOT_DEALT);
		int room = dailyRoom(home, now); // v0.83
		if (room <= 0) return Deal.none(Employee.Status.MARKET_BUSY);
		capacity = Math.min(capacity, room);
		Forecast when = forecast(registry, e.owner, e.id, now);
		AutoPlan plan = autoPlan(home, destination, capacity, e.purse, when);
		if (plan.units() <= 0) {
			boolean someProfit = autoPlan(home, destination, capacity, Long.MAX_VALUE, when).units() > 0;
			return Deal.none(someProfit ? Employee.Status.WAIT_FUNDS : Employee.Status.NO_MARGIN);
		}
		take(server, registry, home, plan, e.cargo, e, now, changes);
		return new Deal(plan.units(), (int) plan.items(), plan.total(), 0, plan.kinds(), Employee.Status.WORKING);
	}

	/** Buys the goods of {@code plan} at {@code market} (wholesale, moving its prices) into {@code lines}. */
	private static void take(MinecraftServer server, MarketRegistry registry, Market market, AutoPlan plan, List<Employee.CargoLine> lines, Employee e, long now, Changes changes) {
		double step = config().carrierPriceImpact;
		for (int i = 0; i < plan.kinds(); i++) {
			Identifier goodsId = plan.goods().get(i);
			StaffMath.BuyPlan p = plan.plans().get(i);
			GoodState state = market.good(goodsId);
			state.setPressure(market.params(goodsId).clampPressure(state.pressure() - p.units() * step));
			state.setStock(state.stock() - p.units());
			state.setLastTradeGameTime(now);
			changes.markets.add(market.id());
			for (Market m : Propagation.apply(registry, market, goodsId, -p.units() * step, now)) changes.markets.add(m.id());
			lines.add(new Employee.CargoLine(goodsId, p.units(), p.total()));
			countDaily(market, p.units(), now);
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (def != null) logTrade(server, e, goodsId, true, def, p.units(), market, p.total());
		}
		changes.dirty = true;
	}

	/** v0.54: what a carrier at {@code market} at the time of {@code when} would bring back to {@code home} (chosen like an automatic carrier's goods). */
	static AutoPlan returnPlan(Market market, Market home, int capacity, long funds, Forecast when) {
		return config().carrierBackhaul && capacity > 0 ? autoPlan(market, home, capacity, funds, when) : AutoPlan.NONE;
	}

	/**
	 * v0.54: before leaving the destination, a carrier buys return cargo: goods that should sell for more at its home
	 * market, in the room its leftovers leave. None while return cargo from before is still carried.
	 */
	private static void buyReturnCargo(MinecraftServer server, MarketRegistry registry, Market market, Market home, Employee e, long now,
			Changes changes) {
		if (!config().carrierBackhaul || !e.returnCargo.isEmpty() || !touch(server, market, home)) return;
		AutoPlan plan = returnPlan(market, home, Math.min(e.quantity - e.stock, dailyRoom(market, now)), e.purse, // v0.83: daily limit
				forecast(registry, e.owner, e.id, now));
		if (plan.units() <= 0) return;
		take(server, registry, market, plan, e.returnCargo, e, now, changes);
		e.returnSince = 0;
		e.purse -= plan.total();
		e.spent += plan.total();
		log(e, now, "bought_return", null, market.id(), plan.kinds(), plan.items(), plan.total());
	}

	/**
	 * v0.54: the return cargo is sold at the home market while the price is above what it cost; the rest waits there, and
	 * goes at any price once it has been left for {@code staff.carrierMaxWaitDays} (v1.81). What the market has no room for
	 * even then is kept for its owner (v1.83).
	 */
	private static void sellReturnCargo(MinecraftServer server, MarketRegistry registry, Market home, Employee e, long now, Changes changes) {
		if (e.returnCargo.isEmpty()) return;
		boolean clear = returnWaitedOut(e, now);
		sellReturnCargo(server, registry, home, e, clear, now, changes);
		if (clear) keepReturnCargo(server, registry, home, e, now, changes);
		if (e.returnCargo.isEmpty()) e.returnSince = 0;
		else if (e.returnSince == 0) e.returnSince = now;
	}

	/**
	 * v1.83: return cargo left too long that {@code home} has no room for (or no longer deals in) goes to the goods waiting
	 * for the owner ({@link Employee#bought}), so that the carrier takes return cargo and makes trips for it again.
	 */
	private static void keepReturnCargo(MinecraftServer server, MarketRegistry registry, Market home, Employee e, long now, Changes changes) {
		List<Employee.CargoLine> kept = new ArrayList<>();
		for (Employee.CargoLine line : e.returnCargo) {
			if (!regular(home, line.goods) || PriceModel.sellCapacity(home.params(line.goods), home.good(line.goods)) <= 0) kept.add(line);
		}
		if (kept.isEmpty()) return;
		long items = lineItems(kept);
		long cost = 0;
		for (Employee.CargoLine line : kept) {
			addLine(e.bought, line.goods, line.units, line.cost);
			cost += line.cost;
		}
		e.returnCargo.removeAll(kept);
		changes.dirty = true;
		log(e, now, "kept_return", null, home.id(), kept.size(), items);
		tellOwner(server, e, describe(registry, e, e.log.getLast()));
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} (carrier #{}) KEEPS {} items of return cargo for its owner @market#{} cost={}", e.ownerName, e.id, items, home.id(),
					CoinItem.formatCopper(cost));
		}
	}

	private static boolean returnWaitedOut(Employee e, long now) {
		return e.returnSince > 0 && StaffMath.waitedOut(e.returnSince, now, config().carrierMaxWaitDays);
	}

	/** v1.81: return cargo left too long at home (which may have no room for it) is sold at the destination if it deals in it. */
	private static void clearReturnCargo(MinecraftServer server, MarketRegistry registry, Market market, Employee e, long now, Changes changes) {
		if (!e.returnCargo.isEmpty() && returnWaitedOut(e, now)) sellReturnCargo(server, registry, market, e, true, now, changes);
	}

	private static void sellReturnCargo(MinecraftServer server, MarketRegistry registry, Market market, Employee e, boolean clear, long now,
			Changes changes) {
		Deal deal = sellLines(server, registry, market, e, e.returnCargo, clear, now, changes);
		if (deal.units() <= 0) return;
		e.purse += deal.total();
		e.earned += deal.total();
		e.tripRevenue += deal.total();
		e.tripCost += deal.cost();
		e.sold += deal.units();
		LedgerService.onStaff(server, e.owner, deal.total() - deal.cost()); // T
		log(e, now, "sold_mix", null, market.id(), deal.kinds(), deal.items(), deal.total(), deal.cost());
	}

	/** v0.54: an empty trip is worth it when the return cargo should pay (and none is carried yet). */
	private static boolean returnTripPays(MinecraftServer server, Market home, Market destination, Employee e, long now) {
		if (!config().carrierBackhaul || !e.returnCargo.isEmpty() || !touch(server, home, destination)) return false;
		Forecast when = forecast(MarketRegistry.get(server), e.owner, e.id, now);
		return returnPlan(destination, home, e.quantity, e.purse, when.after(travel(home, destination, when.pace()))).profit() > 0;
	}
}
