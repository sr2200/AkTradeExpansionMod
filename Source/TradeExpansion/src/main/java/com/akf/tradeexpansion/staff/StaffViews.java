package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.stocks.StockData;
import com.akf.tradeexpansion.stocks.StockService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.event.EventService;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.market.SpecialtyPrices;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.rival.Campaign;
import com.akf.tradeexpansion.rival.RivalService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.akf.tradeexpansion.staff.CarrierWork.RoamOption;
import static com.akf.tradeexpansion.staff.CarrierWork.nearest;
import static com.akf.tradeexpansion.staff.CarrierWork.plan;
import static com.akf.tradeexpansion.staff.CarrierWork.returnPlan;
import static com.akf.tradeexpansion.staff.CarrierWork.roamOptions;
import static com.akf.tradeexpansion.staff.ClerkWork.CLERK_CHECK_TICKS;
import static com.akf.tradeexpansion.staff.StaffRequests.maxPerPlayer;
import static com.akf.tradeexpansion.staff.StaffService.clerkCommission;
import static com.akf.tradeexpansion.staff.StaffService.clerkImpact;
import static com.akf.tradeexpansion.staff.StaffService.clerkWage;
import static com.akf.tradeexpansion.staff.StaffService.commissionRate;
import static com.akf.tradeexpansion.staff.StaffService.config;
import static com.akf.tradeexpansion.staff.StaffService.shareCommission;
import static com.akf.tradeexpansion.staff.StaffService.wage;
import static com.akf.tradeexpansion.staff.StaffText.describe;
import static com.akf.tradeexpansion.staff.StaffText.itemName;
import static com.akf.tradeexpansion.staff.StaffText.marketName;
import static com.akf.tradeexpansion.staff.StaffText.titledName;
import static com.akf.tradeexpansion.staff.StaffTrading.AutoPlan;
import static com.akf.tradeexpansion.staff.StaffTrading.Forecast;
import static com.akf.tradeexpansion.staff.StaffTrading.accidentChance;
import static com.akf.tradeexpansion.staff.StaffTrading.autoPlan;
import static com.akf.tradeexpansion.staff.StaffTrading.cargoItems;
import static com.akf.tradeexpansion.staff.StaffTrading.carrierParams;
import static com.akf.tradeexpansion.staff.StaffTrading.harbor;
import static com.akf.tradeexpansion.staff.StaffTrading.lineItems;
import static com.akf.tradeexpansion.staff.StaffTrading.lostShare;
import static com.akf.tradeexpansion.staff.StaffTrading.regular;
import static com.akf.tradeexpansion.staff.StaffTrading.touch;
import static com.akf.tradeexpansion.staff.StaffTrading.travel;
import static com.akf.tradeexpansion.staff.StaffTrading.unit;
import static com.akf.tradeexpansion.staff.StaffTrading.watchtower;

/** What the staff tab shows: employees, destinations, hints and the goods to order. */
public final class StaffViews {
	private StaffViews() {
	}

	/** Destinations listed for one good. */
	private static final int MAX_DESTINATIONS = 30;

	/** Recommended lowest price of a new clerk: this share of the sell price now (v0.48.1). */
	public static final double CLERK_LIMIT_SHARE = 0.85;

	/**
	 * Markets a carrier hired at {@code here} could go to: linked with it (C-2), within {@code staff.carrierMaxDistance},
	 * nearest first, brought up to date (latest prices).
	 */
	static List<Market> candidates(MinecraftServer server, MarketRegistry registry, Market here) {
		List<Market> list = new ArrayList<>();
		for (Market m : registry.linkedTo(here.dimension())) {
			if (m.id() == here.id() || MarketRegistry.linkedDistance(here, m) > config().carrierMaxDistance) continue;
			if (touch(server, m)) list.add(m);
		}
		list.sort(Comparator.comparingDouble(m -> MarketRegistry.linkedDistance(here, m)));
		return list;
	}

	/** Expected profit of the trip {@code plan} to {@code destination} (commission and accident risk counted). */
	static long expectedProfit(Market here, Market destination, StaffMath.BuyPlan plan) {
		return StaffMath.expectedProfit(plan, accidentChance(here, destination), lostShare(), config().carrierCommission);
	}

	/** What a carrier would buy now for a trip to {@code destination}, with enough money and no price limit. */
	private static StaffMath.BuyPlan freePlan(Market here, Market destination, Identifier goodsId, Forecast when) {
		return plan(here, destination, goodsId, config().carrierCapacity, Long.MAX_VALUE, Long.MAX_VALUE, when);
	}

	/**
	 * Markets a carrier hired here could take {@code goodsId} to (dealing in it and buying it from players), with the
	 * wholesale prices now and what a round trip there would bring now. Nearest first; the client sorts by profit.
	 */
	static List<StaffS2C.Destination> destinations(Market here, List<Market> candidates, Identifier goodsId, Forecast when) {
		return withRoam(here, candidates, goodsId, listDestinations(here, candidates, goodsId, when), when);
	}

	/**
	 * v0.83: puts the row "choose every trip" first when there are two destinations or more: the figures of the
	 * destination it would choose now (the best profit per day of the {@code staff.carrierRoamChoices} nearest).
	 */
	private static List<StaffS2C.Destination> withRoam(Market here, List<Market> candidates, Identifier goodsId, List<StaffS2C.Destination> list,
			Forecast when) {
		if (list.size() < 2) return list;
		List<RoamOption> options = roamOptions(here, nearest(candidates), goodsId, config().carrierCapacity, Long.MAX_VALUE, Long.MAX_VALUE, when);
		long bestId = options.isEmpty() ? -1 : options.getFirst().market().id();
		StaffS2C.Destination best = list.stream().filter(d -> d.id() == bestId).findFirst().orElse(null);
		StaffS2C.Destination row;
		if (best != null) {
			row = best.withId(Employee.ROAM, Component.translatable("staff.ak_trade_expansion.roam.now", best.name()));
		} else { // nothing pays now: the nearest's prices, no profit
			StaffS2C.Destination near = list.stream().min(Comparator.comparingInt(StaffS2C.Destination::distance)).orElseThrow();
			row = near.withId(Employee.ROAM, Component.translatable("staff.ak_trade_expansion.roam")).withoutProfit();
		}
		List<StaffS2C.Destination> all = new ArrayList<>(list.size() + 1);
		all.add(row);
		all.addAll(list);
		return all;
	}

	/**
	 * v0.83: the first destination of a carrier hired (or changed) to choose it every trip: the best now, or the nearest
	 * when none pays now. -1 when there is none within reach.
	 */
	static long roamStart(MinecraftServer server, MarketRegistry registry, Market market, Identifier goodsId, StaffRequestC2S request,
			Forecast when) {
		List<Market> near = nearest(candidates(server, registry, market));
		if (near.isEmpty()) return -1;
		if (!Employee.AUTO.equals(goodsId) && near.stream().noneMatch(m -> regular(m, goodsId))) return -1;
		List<RoamOption> options = roamOptions(market, near, goodsId, Math.clamp(request.quantity(), 1, config().carrierCapacity),
				Math.max(1, request.buyLimit()), Long.MAX_VALUE, when);
		return options.isEmpty() ? near.getFirst().id() : options.getFirst().market().id();
	}

	private static List<StaffS2C.Destination> listDestinations(Market here, List<Market> candidates, Identifier goodsId, Forecast when) {
		if (Employee.AUTO.equals(goodsId)) return autoDestinations(here, candidates, when);
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (def == null || !def.sell()) return List.of();
		List<StaffS2C.Destination> list = new ArrayList<>();
		Map<Long, AutoPlan> returns = returnPlans(here, candidates, when);
		GoodParams home = regular(here, goodsId) ? carrierParams(here, goodsId) : null;
		long buyPrice = home == null ? -1 : PriceModel.buyPrice(home, here.good(goodsId).pressure());
		for (Market m : candidates) {
			if (list.size() >= MAX_DESTINATIONS) break;
			if (!regular(m, goodsId)) continue;
			GoodState state = m.good(goodsId);
			GoodParams p = carrierParams(m, goodsId);
			long price = PriceModel.sellCapacity(p, state) >= 1 ? PriceModel.sellPrice(p, state.pressure()) : -1;
			StaffMath.BuyPlan plan = freePlan(here, m, goodsId, when);
			int units = plan == null ? 0 : plan.units();
			long profit = units > 0 ? expectedProfit(here, m, plan) : 0;
			long sellLimit = units > 0 ? (long) Math.ceil(plan.total() / (double) units) : Math.max(1, buyPrice);
			double sh = here.dimension().equals(Level.NETHER) && !m.dimension().equals(here.dimension()) ? 8 : 1;
			double sm = m.dimension().equals(Level.NETHER) && !m.dimension().equals(here.dimension()) ? 8 : 1;
			int dx = (int) Math.round(m.center().getX() * sm - here.center().getX() * sh);
			int dz = (int) Math.round(m.center().getZ() * sm - here.center().getZ() * sh);
			AutoPlan back = returns.getOrDefault(m.id(), AutoPlan.NONE);
			list.add(new StaffS2C.Destination(m.id(), MarketNames.name(m), dx, dz, (int) Math.round(MarketRegistry.linkedDistance(here, m)), buyPrice,
					price, units, profit, units > 0 ? plan.highestPrice() : Math.max(1, buyPrice), sellLimit, 1, (int) back.items(), back.kinds(),
					back.profit(), harbor(here, m), watchtower(here, m), Optional.empty()));
		}
		return list;
	}

	/** v0.79 school: what moves the price of {@code goodsId} at {@code m} and for how long (empty: nothing); V-5: market events too. */
	static Optional<StaffS2C.Outlook> outlook(MarketRegistry registry, ServerLevel level, Market m, Identifier goodsId, long now) {
		double shortage = m.shortages().getOrDefault(goodsId, 1.0);
		double trend = m.trendMultiplier(goodsId);
		Campaign c = RivalService.strongest(registry, m, goodsId, now);
		StaffS2C.Outlook o = new StaffS2C.Outlook(shortage, MarketSnapshotS2C.OutlookView.shortageDays(m, now),
				trend, MarketSnapshotS2C.OutlookView.trendDays(level, m, now),
				c == null ? Optional.empty() : Optional.of(c.guild()), c != null && c.buying(),
				c == null ? 0 : c.daysLeft(RivalService.day(now)), event(registry, m, goodsId, now));
		return o.empty() ? Optional.empty() : Optional.of(o);
	}

	/** V-5: the market event felt most on {@code goodsId} at {@code m}, as on its goods row (empty: none moves the price there). */
	private static Optional<MarketSnapshotS2C.EventView> event(MarketRegistry registry, Market m, Identifier goodsId, long now) {
		MarketEvent e = EventService.strongest(registry, m, goodsId, now);
		double multiplier = m.eventMultiplierFor(goodsId);
		if (e == null || multiplier == 1.0) return Optional.empty();
		return Optional.of(new MarketSnapshotS2C.EventView(e.event(), multiplier,
				e.daysLeft(EventService.day(now))));
	}

	/** v0.48.1: what an automatic carrier would take to each destination now (all goods together). */
	private static List<StaffS2C.Destination> autoDestinations(Market here, List<Market> candidates, Forecast when) {
		List<StaffS2C.Destination> list = new ArrayList<>();
		Map<Long, AutoPlan> returns = returnPlans(here, candidates, when);
		for (Market m : candidates) {
			if (list.size() >= MAX_DESTINATIONS) break;
			AutoPlan plan = autoPlan(here, m, config().carrierCapacity, Long.MAX_VALUE, when);
			AutoPlan back = returns.getOrDefault(m.id(), AutoPlan.NONE);
			double sh = here.dimension().equals(Level.NETHER) && !m.dimension().equals(here.dimension()) ? 8 : 1;
			double sm = m.dimension().equals(Level.NETHER) && !m.dimension().equals(here.dimension()) ? 8 : 1;
			int dx = (int) Math.round(m.center().getX() * sm - here.center().getX() * sh);
			int dz = (int) Math.round(m.center().getZ() * sm - here.center().getZ() * sh);
			list.add(new StaffS2C.Destination(m.id(), MarketNames.name(m), dx, dz, (int) Math.round(MarketRegistry.linkedDistance(here, m)), -1, 0,
					(int) plan.items(), plan.profit(), 0, 0, plan.kinds(), (int) back.items(), back.kinds(), back.profit(), harbor(here, m),
					watchtower(here, m), Optional.empty()));
		}
		return list;
	}

	/**
	 * v0.54: the return cargo a carrier hired here would bring back from each candidate now (a full load: what it took
	 * there is sold). Empty with {@code staff.carrierBackhaul} off.
	 */
	static Map<Long, AutoPlan> returnPlans(Market here, List<Market> candidates, Forecast when) {
		Map<Long, AutoPlan> plans = new HashMap<>();
		if (!config().carrierBackhaul) return plans;
		for (Market m : candidates) plans.put(m.id(), returnPlan(m, here, config().carrierCapacity, Long.MAX_VALUE, when.after(travel(here, m, when.pace()))));
		return plans;
	}

	/** v0.48.1: the destination where an automatic carrier would make the most now (v0.54: return cargo included). */
	static StaffS2C.CarrierHint autoHint(Market here, List<Market> candidates, Map<Long, AutoPlan> returns, Forecast when) {
		StaffS2C.CarrierHint best = new StaffS2C.CarrierHint(Employee.AUTO, -1, Component.empty(), 0, 0);
		for (Market m : candidates) {
			AutoPlan plan = autoPlan(here, m, config().carrierCapacity, Long.MAX_VALUE, when);
			AutoPlan back = returns.getOrDefault(m.id(), AutoPlan.NONE);
			long profit = plan.profit() + back.profit();
			if (profit > best.profit()) {
				best = new StaffS2C.CarrierHint(Employee.AUTO, m.id(), MarketNames.name(m), (int) (plan.items() + back.items()), profit);
			}
		}
		return best;
	}

	/** v0.48.1: the destination where a carrier of {@code goodsId} would make the most now (v0.54: return cargo included). */
	static StaffS2C.CarrierHint carrierHint(Market here, List<Market> candidates, Map<Long, AutoPlan> returns, Identifier goodsId,
			Forecast when) {
		StaffS2C.CarrierHint best = new StaffS2C.CarrierHint(goodsId, -1, Component.empty(), 0, 0);
		for (Market m : candidates) {
			StaffMath.BuyPlan plan = freePlan(here, m, goodsId, when);
			if (plan == null || plan.units() <= 0) continue;
			long profit = expectedProfit(here, m, plan) + returns.getOrDefault(m.id(), AutoPlan.NONE).profit();
			if (profit > best.profit()) best = new StaffS2C.CarrierHint(goodsId, m.id(), MarketNames.name(m), plan.units(), profit);
		}
		return best;
	}

	/**
	 * v0.48.1: a clerk of {@code goodsId} at {@code here} with the recommended limit ({@link #CLERK_LIMIT_SHARE} of the sell
	 * price now): what it would sell in the next day with plenty of goods (checks every {@link ClerkWork#CLERK_CHECK_TICKS}, the
	 * market recovering in between, B-3).
	 */
	static StaffS2C.ClerkHint clerkHint(Market here, Identifier goodsId) {
		GoodParams p = here.params(goodsId);
		GoodState now = here.good(goodsId);
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (p == null || now == null || def == null) return new StaffS2C.ClerkHint(goodsId, 1, 0, 0);
		long limit = Math.max(1, (long) Math.floor(PriceModel.sellPrice(p, now.pressure()) * CLERK_LIMIT_SHARE));
		GoodState s = new GoodState(now.priceFactor(), now.pressure(), now.stock(), 0);
		int held = config().clerkCapacity;
		double impact = clerkImpact(here); // v0.79 guild hall
		int units = 0;
		long revenue = 0;
		double step = CLERK_CHECK_TICKS / (double) PriceModel.TICKS_PER_DAY;
		for (double t = 0; t < 1 - 1e-9 && held > 0; t += step) {
			StaffMath.SellPlan plan = StaffMath.planSell(p, s.pressure(), Math.min(held, PriceModel.sellCapacity(p, s)), limit, impact);
			if (plan.units() > 0) {
				s.setPressure(p.clampPressure(s.pressure() + plan.units() * impact));
				s.setStock(s.stock() + plan.units());
				held -= plan.units();
				units += plan.units();
				revenue += plan.total();
			}
			PriceModel.recover(p, s, step, TradeExpansionConfig.get().recovery.restockMultiplier);
		}
		revenue -= StaffMath.commission(revenue, clerkCommission(here)); // v0.83: what is left after the clerk's share
		return new StaffS2C.ClerkHint(goodsId, limit, units * Math.max(1, def.unit()), revenue);
	}

	/**
	 * v1.11: goods a clerk at {@code market} may be given orders for: those that may be today's specials here (D-5: plain
	 * goods players can buy, not on the market's own list, of a grade the market's level allows), by name of their id.
	 */
	static List<StaffS2C.OrderGood> orderGoods(Market market, UUID player, long now) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		Set<Identifier> shelved = new HashSet<>(market.shelvedGoods());
		List<StaffS2C.OrderGood> list = new ArrayList<>();
		for (Map.Entry<Identifier, GoodsDefinition> entry : GoodsCatalog.all().entrySet()) {
			Identifier id = entry.getKey();
			GoodsDefinition def = entry.getValue();
			if (!orderable(market, id, def) || shelved.contains(id)) continue;
			if (config.market.specialUseGrade && def.grade() > market.level()) continue;
			long estimate = PriceModel.buyPrice(def.params(1.0, market.specialPriceMultiplier(), config), 0);
			long price = -1;
			if (market.isSpecial(id) && Reputation.canSee(market, player, id, now) && market.params(id) != null) {
				price = PriceModel.buyPrice(market.params(id), market.good(id).pressure());
			}
			list.add(new StaffS2C.OrderGood(id, def.item(), estimate, price));
		}
		list.sort(Comparator.comparing(o -> o.goods().toString()));
		return list;
	}

	/** v1.11: a good a clerk may be given an order for at {@code market}: plain, buyable, and not one the market deals in openly. */
	static boolean orderable(Market market, Identifier goodsId, GoodsDefinition def) {
		if (def == null || !def.buy() || def.unit() != 1 || def.autoAdd().isPresent()) return false;
		if (market.good(goodsId) != null && !market.isSpecial(goodsId)) return false;
		return !SpecialtyPrices.buysOnly(market, goodsId); // W-3: never sold here
	}

	/** Goods a carrier (it buys them here) or a clerk (it sells them here) may be hired for at this market, in display order. */
	static List<Identifier> hireable(ServerPlayer player, Market market, boolean carrier, long now) {
		List<Identifier> list = new ArrayList<>();
		for (Identifier goodsId : market.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (def == null || !regular(market, goodsId) || !Reputation.canSee(market, player.getUUID(), goodsId, now)) continue;
			if (carrier ? def.buy() && def.sell() : def.sell()) list.add(goodsId);
		}
		return list;
	}

	static StaffS2C.Info info(ServerPlayer player, Market market, long now) {
		TradeExpansionConfig.Staff c = config();
		boolean reputation = TradeExpansionConfig.get().reputation.enabled;
		return new StaffS2C.Info(c.enabled, maxPerPlayer(player.level().getServer(), player.getUUID()), c.minReputationLevel, Reputation.level(market, player.getUUID(), now), reputation,
				c.carrierHireFee, c.clerkHireFee, c.carrierWagePerDay, clerkWage(market), c.carrierCapacity, c.clerkCapacity, c.carrierBlocksPerDay,
				c.accidentBase, c.accidentPerThousandBlocks, c.accidentMax, c.quitChance, c.carrierMaxWaitDays, c.carrierMaxDistance,
				c.carrierCommission, c.carrierBackhaul, clerkCommission(market), c.carrierRoamChoices, c.clerkOrders, c.explorerHireFee,
				c.explorerProvisionsPerDay, c.explorerRestDays, c.explorerMaxFinds, c.explorerMaxFood, c.explorerSkillPerSuccess, c.explorerSkillMax,
				BankService.hasBank(market) && StockService.available() ? c.clerkStockOrders : 0, shareCommission(market));
	}

	/**
	 * Every employee of {@code owner} (home market here first, then by id). {@code here} is {@code null} for the merchant's
	 * notebook (v0.83): nothing can be changed there.
	 */
	public static List<StaffS2C.View> views(MinecraftServer server, MarketRegistry registry, Market here, UUID owner) {
		List<Employee> mine = new ArrayList<>(registry.employees().stream().filter(e -> e.owner.equals(owner)).toList());
		mine.sort(Comparator.comparing((Employee e) -> here == null || e.home != here.id()).thenComparingInt(e -> e.id));
		List<StaffS2C.View> views = new ArrayList<>();
		for (Employee e : mine) {
			Market home = registry.get(e.home);
			Market destination = e.destination < 0 ? null : registry.get(e.destination);
			GoodsDefinition def = GoodsCatalog.get(e.goods);
			boolean explorer = e.role == Employee.Role.EXPLORER; // v1.61: goods is the site
			Identifier item = explorer ? Explorers.icon(Explorers.site(e.goods))
					: e.auto() ? BuiltInRegistries.ITEM.getKey(Items.CHEST) : def == null ? BuiltInRegistries.ITEM.getKey(Items.BARRIER) : def.item();
			int distance = home != null && destination != null ? (int) Math.round(MarketRegistry.linkedDistance(home, destination)) : 0;
			List<Component> log = new ArrayList<>();
			for (int i = e.log.size() - 1; i >= 0; i--) log.add(describe(registry, e, e.log.get(i)));
			views.add(new StaffS2C.View(e.id, e.role.ordinal(), e.home, home == null ? marketName(registry, e.home) : MarketNames.name(home),
					atHome(e, here, home), e.goods, item, def == null ? 1 : def.unit(), e.destination,
					explorer ? Explorers.name(e.goods)
							: destination == null ? (e.destination < 0 ? Component.empty() : marketName(registry, e.destination)) : MarketNames.name(destination),
					distance, e.quantity, e.buyLimit, e.sellLimit, e.purse, explorer ? e.findItems() : e.auto() ? (int) cargoItems(e) : e.stock, e.phase.ordinal(), e.paused,
					e.status.ordinal(), e.phaseStart, e.nextTime, wage(e, home), e.earned, e.spent, e.wages, e.lost, e.trips, e.sold, log, e.auto(),
					explorer ? e.finds.size() : e.cargo.size(),
					(int) lineItems(e.returnCargo), harbor(home, destination), watchtower(home, destination), e.roam, commissionRate(e, home),
					orderViews(home, e), (int) lineItems(e.bought), e.hidden, Optional.ofNullable(e.stand),
					e.foodItems(), Explorers.skill(e), shareOrderViews(server, e), e.name, e.skill()));
		}
		return views;
	}

	/** v1.11: a clerk's orders, with today's price where the good is today's special at its home market. */
	private static List<StaffS2C.OrderView> orderViews(Market home, Employee e) {
		List<StaffS2C.OrderView> list = new ArrayList<>();
		long now = home == null ? 0 : home.lastUpdateGameTime(); // brought up to date when the list is made
		for (Employee.Order o : e.orders) {
			GoodsDefinition def = GoodsCatalog.get(o.goods);
			Identifier item = def == null ? BuiltInRegistries.ITEM.getKey(Items.BARRIER) : def.item();
			long price = -1;
			int stock = 0;
			if (home != null && home.isSpecial(o.goods) && home.params(o.goods) != null && Reputation.canSee(home, e.owner, o.goods, now)) {
				GoodState state = home.good(o.goods);
				price = PriceModel.buyPrice(home.params(o.goods), state.pressure());
				stock = (int) Math.floor(state.stock());
			}
			list.add(new StaffS2C.OrderView(o.goods, item, o.maxPrice, o.remaining, price, stock));
		}
		return list;
	}

	/** Y-6 (v1.77): a clerk's share orders, with today's price and the shares its owner holds. */
	private static List<StaffS2C.ShareOrderView> shareOrderViews(MinecraftServer server, Employee e) {
		if (e.shareOrders.isEmpty()) return List.of();
		StockData data = StockData.get(server);
		return e.shareOrders.stream().map(o -> {
			StockData.Holding held = data.holding(e.owner, o.guild);
			return new StaffS2C.ShareOrderView(o.guild, o.sell, o.price, o.remaining, StockService.price(data, o.guild), held == null ? 0 : held.shares());
		}).toList();
	}

	/** Money, goods and settings are handled at the home market; anywhere once the home market is gone. */
	static boolean atHome(Employee e, Market here, Market home) {
		if (here == null) return false;
		return home == null || e.home == here.id();
	}

	// ---- commands ----

	/** {@code /aktradeex staff}: one line per employee of the world. */
	public static List<Component> list(MinecraftServer server) {
		MarketRegistry registry = MarketRegistry.get(server);
		List<Component> lines = new ArrayList<>();
		for (Employee e : registry.employees()) {
			lines.add(Component.translatable("command.ak_trade_expansion.staff.line", e.id, e.ownerName, titledName(e), itemName(e.goods),
					marketName(registry, e.home), e.destination < 0 ? Component.literal("-") : marketName(registry, e.destination),
					Component.translatable("staff.ak_trade_expansion.status." + e.status.name().toLowerCase(java.util.Locale.ROOT)),
					CoinItem.formatCopper(e.purse), e.stock * unit(e)));
		}
		return lines;
	}
}
