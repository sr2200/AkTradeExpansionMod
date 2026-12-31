package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static com.akf.tradeexpansion.staff.StaffRequests.Outcome;
import static com.akf.tradeexpansion.staff.StaffService.Changes;
import static com.akf.tradeexpansion.staff.StaffService.RETRY_TICKS;
import static com.akf.tradeexpansion.staff.StaffService.config;
import static com.akf.tradeexpansion.staff.StaffService.setStatus;
import static com.akf.tradeexpansion.staff.StaffText.describe;
import static com.akf.tradeexpansion.staff.StaffText.itemName;
import static com.akf.tradeexpansion.staff.StaffText.log;
import static com.akf.tradeexpansion.staff.StaffText.tellOwner;
import static com.akf.tradeexpansion.staff.StaffTrading.countDaily;
import static com.akf.tradeexpansion.staff.StaffTrading.dailyRoom;
import static com.akf.tradeexpansion.staff.StaffTrading.logTrade;
import static com.akf.tradeexpansion.staff.StaffTrading.regular;
import static com.akf.tradeexpansion.staff.StaffTrading.traded;
import static com.akf.tradeexpansion.staff.StaffTrading.unitOf;

/** The work of an explorer: provisions, the search, the finds and hiring one (design Q). */
final class ExplorerWork {
	private ExplorerWork() {
	}

	// ---- v1.61 (Q-7): the explorer ----

	/** Blocks an explorer covers in a day: its finds come from half the expedition's days away (their provenance, AB-19). */
	static final double EXPLORER_BLOCKS_PER_DAY = 800;

	/** Food an explorer buys before an expedition: units by good, the items and what they cost. {@code reason}: why it cannot. */
	private record Provisions(List<Identifier> goods, List<Integer> units, int items, long total, Employee.Status reason) {
		static Provisions none(Employee.Status reason) {
			return new Provisions(List.of(), List.of(), 0, 0, reason);
		}
	}

	/**
	 * The food an explorer at {@code home} would buy for {@code need} items: unit by unit, the good cheapest per item now
	 * (a player's prices; each unit moves X by 1 as a player's purchase does). WAIT_FUNDS when it costs more than
	 * {@code funds}.
	 */
	private static Provisions provisions(Market home, int need, long funds, long now) {
		if (need <= 0) return new Provisions(List.of(), List.of(), 0, 0, Employee.Status.WORKING);
		List<Identifier> foods = new ArrayList<>();
		for (Identifier goodsId : home.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (def == null || !def.buy() || !regular(home, goodsId) || !Explorers.provision(BuiltInRegistries.ITEM.getValue(def.item()))) continue;
			foods.add(goodsId);
		}
		if (foods.isEmpty()) return Provisions.none(Employee.Status.NOT_DEALT);
		Map<Identifier, double[]> sim = new HashMap<>(); // pressure, stock, units bought
		for (Identifier g : foods) sim.put(g, new double[] {home.good(g).pressure(), home.good(g).stock(), 0});
		int items = 0;
		long total = 0;
		int room = dailyRoom(home, now);
		int units = 0;
		while (items < need) {
			if (units >= room) return Provisions.none(Employee.Status.MARKET_BUSY);
			Identifier best = null;
			double bestPerItem = Double.MAX_VALUE;
			long bestPrice = 0;
			for (Identifier g : foods) {
				double[] s = sim.get(g);
				if (s[1] < 1) continue;
				long price = PriceModel.buyPrice(home.params(g), s[0]);
				double perItem = price / (double) unitOf(g);
				if (perItem < bestPerItem) {
					bestPerItem = perItem;
					best = g;
					bestPrice = price;
				}
			}
			if (best == null) return Provisions.none(Employee.Status.WAIT_STOCK);
			double[] s = sim.get(best);
			s[0] = home.params(best).clampPressure(s[0] - 1);
			s[1] -= 1;
			s[2] += 1;
			items += unitOf(best);
			total += bestPrice;
			units++;
		}
		if (total > funds) return Provisions.none(Employee.Status.WAIT_FUNDS);
		List<Identifier> goods = new ArrayList<>();
		List<Integer> counts = new ArrayList<>();
		for (Identifier g : foods) {
			int n = (int) sim.get(g)[2];
			if (n <= 0) continue;
			goods.add(g);
			counts.add(n);
		}
		return new Provisions(goods, counts, items, total, Employee.Status.WORKING);
	}

	/** Buys the provisions at {@code home} (moving its prices like a player's purchase). */
	private static void buyProvisions(MinecraftServer server, MarketRegistry registry, Market home, Employee e, Provisions p, long now, Changes changes) {
		for (int i = 0; i < p.goods().size(); i++) {
			Identifier goodsId = p.goods().get(i);
			int units = p.units().get(i);
			GoodState state = home.good(goodsId);
			GoodParams params = home.params(goodsId);
			long total = 0;
			double pressure = state.pressure();
			for (int u = 0; u < units; u++) {
				total += PriceModel.buyPrice(params, pressure);
				pressure = params.clampPressure(pressure - 1);
			}
			state.setPressure(pressure);
			state.setStock(state.stock() - units);
			state.setLastTradeGameTime(now);
			traded(registry, home, goodsId, -units, now, changes);
			countDaily(home, units, now);
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (def != null) logTrade(server, e, goodsId, true, def, units, home, total);
		}
	}

	static void explorerStep(MinecraftServer server, MarketRegistry registry, Employee e, Market home, long now, Changes changes) {
		com.akf.tradeexpansion.core.ExplorerMath.Site site = Explorers.site(e.goods);
		TradeExpansionConfig.Staff c = config();
		if (e.phase == Employee.Phase.OUTBOUND) {
			explorerReturn(server, registry, e, home, site, now, changes);
			return;
		}
		if (e.phase != Employee.Phase.HOME) return;
		boolean expedition = Explorers.expeditionKind(e.goods) != null; // AB-26 (v1.76)
		if (expedition && ExplorerSites.generation(server, e.goods) < 0) { // the server starts: not known yet
			e.nextTime = now + RETRY_TICKS;
			return;
		}
		// The site was taken off staff.explorerSites, or (v1.68) there is none near this market (in this generation)
		if (site == null || !ExplorerSites.reachable(server, home, e.goods)) {
			setStatus(server, e, Employee.Status.NO_SITE, now, changes);
			e.nextTime = now + RETRY_TICKS;
			return;
		}
		if (e.finds.size() >= c.explorerMaxFinds) {
			if (e.status != Employee.Status.FINDS_FULL) tellOwner(server, e, Component.translatable("staff.ak_trade_expansion.log.explore_full", itemName(e.goods)));
			setStatus(server, e, Employee.Status.FINDS_FULL, now, changes);
			e.nextTime = now + RETRY_TICKS;
			return;
		}
		long fee = Explorers.fee(e.goods, site);
		int need = com.akf.tradeexpansion.core.ExplorerMath.provisions(c.explorerProvisionsPerDay, site.days());
		int own = Math.min(need, e.foodItems()); // v1.68: the food its owner left with it goes first
		Provisions p = e.purse < fee ? Provisions.none(Employee.Status.WAIT_FUNDS) : provisions(home, need - own, e.purse - fee, now);
		if (p.reason() != Employee.Status.WORKING) {
			setStatus(server, e, p.reason(), now, changes);
			e.nextTime = now + RETRY_TICKS;
			return;
		}
		Explorers.eat(e.food, own);
		buyProvisions(server, registry, home, e, p, now, changes);
		e.purse -= fee + p.total();
		e.spent += p.total();
		e.wages += fee;
		LedgerService.onStaff(server, e.owner, -(fee + p.total())); // T
		if (own > 0) log(e, now, "explore_departed_own", e.goods, -1, own, p.items(), p.total(), fee);
		else log(e, now, "explore_departed", e.goods, -1, p.items(), p.total(), fee);
		TradeExpansionConfig.logPlay("{} (explorer #{}) LEAVES for {} fee={} food={} own food={}", e.ownerName, e.id, e.goods, fee, p.total(), own);
		e.expedition = expedition ? ExplorerSites.generation(server, e.goods) : 0;
		e.phase = Employee.Phase.OUTBOUND;
		e.phaseStart = now;
		e.nextTime = now + com.akf.tradeexpansion.core.ExplorerMath.tripTicks(site.days(), PriceModel.TICKS_PER_DAY);
		setStatus(server, e, Employee.Status.WORKING, now, changes);
	}

	/**
	 * An explorer back from an expedition: it succeeds with the site's chance (v1.68: better with its experience) and brings what the site's loot table gives
	 * ({@code rolls} times), or comes back hurt and empty-handed (rests {@code staff.explorerRestDays}; may quit,
	 * {@code staff.quitChance}). AB-26 (v1.76): when the resource world it went to was made anew meanwhile it comes back
	 * empty-handed, unhurt.
	 */
	private static void explorerReturn(MinecraftServer server, MarketRegistry registry, Employee e, Market home,
			com.akf.tradeexpansion.core.ExplorerMath.Site site, long now, Changes changes) {
		Random random = new Random(e.id * 0x9E3779B97F4A7C15L ^ e.nextTime ^ (e.trips + 1) * 0x632BE59BD9B4E019L);
		long middle = e.phaseStart + (e.nextTime - e.phaseStart) / 2; // the finds are made halfway
		double skill = Explorers.skill(e); // before this expedition counts
		e.trips++;
		e.phase = Employee.Phase.HOME;
		e.phaseStart = now;
		e.nextTime = now;
		changes.dirty = true;
		if (Explorers.expeditionKind(e.goods) != null) {
			long generation = ExplorerSites.generation(server, e.goods);
			if (generation >= 0 && generation != e.expedition) {
				e.lost++;
				log(e, now, "explore_world_gone", e.goods, -1);
				TradeExpansionConfig.logPlay("{} (explorer #{}) BACK from {}: the world is gone", e.ownerName, e.id, e.goods);
				tellOwner(server, e, describe(registry, e, e.log.getLast()));
				setStatus(server, e, Employee.Status.WORKING, now, changes);
				return;
			}
		}
		ServerLevel level = server.getLevel(home.dimension());
		if (site == null || level == null || !com.akf.tradeexpansion.core.ExplorerMath.succeeds(
				com.akf.tradeexpansion.core.ExplorerMath.skilledSuccess(site.success(), skill), random.nextDouble())) {
			e.lost++; // failed expeditions
			log(e, now, "explore_failed", e.goods, -1);
			TradeExpansionConfig.logPlay("{} (explorer #{}) BACK from {}: failed", e.ownerName, e.id, e.goods);
			Component line = describe(registry, e, e.log.getLast());
			if (random.nextDouble() < config().quitChance) {
				e.phase = Employee.Phase.QUIT;
				log(e, now, "quit", null, -1);
				tellOwner(server, e, line.copy().append(" ").append(describe(registry, e, e.log.getLast())));
				setStatus(server, e, Employee.Status.QUIT, now, changes);
				return;
			}
			tellOwner(server, e, line);
			e.nextTime = now + Math.round(config().explorerRestDays * PriceModel.TICKS_PER_DAY);
			setStatus(server, e, Employee.Status.RESTING, now, changes);
			return;
		}
		List<ItemStack> found = Explorers.roll(level, home, site, Explorers.rolls(site, ExplorerSites.world(server, e.goods)), random, Explorers.day(middle),
				com.akf.tradeexpansion.core.ExplorerMath.siteDistance(site.days(), EXPLORER_BLOCKS_PER_DAY),
				ExplorerSites.place(server, home, e.goods));
		int kinds = (int) found.stream().map(ItemStack::getItem).distinct().count();
		String finds = String.join(", ", found.stream().map(s -> BuiltInRegistries.ITEM.getKey(s.getItem()) + " x" + s.getCount()).toList());
		int items = Explorers.merge(e.finds, found);
		TradeExpansionConfig.logPlay("{} (explorer #{}) BACK from {}: {} items [{}]", e.ownerName, e.id, e.goods, items, finds);
		e.sold += items; // items brought back
		if (items > 0) log(e, now, "explore_found", e.goods, -1, items, kinds);
		else log(e, now, "explore_empty", e.goods, -1);
		tellOwner(server, e, describe(registry, e, e.log.getLast()));
		setStatus(server, e, Employee.Status.WORKING, now, changes);
	}

	/** v1.61: gives an explorer's finds to the player (what does not fit is dropped). @return items given */
	static long giveFinds(ServerPlayer player, Employee e) {
		return giveStacks(player, e.finds);
	}

	/** Gives {@code stacks} to the player (what does not fit is dropped) and empties them. @return items given */
	static long giveStacks(ServerPlayer player, List<ItemStack> stacks) {
		long items = 0;
		for (ItemStack stack : stacks) {
			items += stack.getCount();
			player.getInventory().placeItemBackInInventory(stack.copy(), net.minecraft.util.Prediction.SERVER_ONLY);
		}
		stacks.clear();
		return items;
	}

	/** v1.68: leaves up to {@code max} food items with an explorer (at most {@code staff.explorerMaxFood} in all). */
	static Outcome leaveFood(ServerPlayer player, Employee e, int max, long now) {
		if (e.quit() || config().explorerMaxFood <= 0) return new Outcome(TradeResult.NOT_AVAILABLE);
		if (max <= 0) return new Outcome(TradeResult.INVALID_REQUEST);
		int room = config().explorerMaxFood - e.foodItems();
		if (room <= 0) return new Outcome(TradeResult.STOCK_FULL);
		int items = Explorers.takeFood(player, e.food, Math.min(room, max));
		if (items <= 0) return new Outcome(TradeResult.INSUFFICIENT_ITEMS);
		if (!e.paused && e.phase == Employee.Phase.HOME && e.status != Employee.Status.RESTING) e.nextTime = Math.min(e.nextTime, now);
		return new Outcome(TradeResult.SUCCESS, items, e.id);
	}

	/**
	 * v1.61: hires an explorer for site {@code request.goods()} (one of {@code staff.explorerSites}). It sets out at once
	 * when its purse pays for an expedition.
	 */
	static Outcome hireExplorer(ServerPlayer player, MarketRegistry registry, Market market, StaffRequestC2S request, long now) {
		if (Explorers.site(request.goods()) == null || !ExplorerSites.reachable(player.level().getServer(), market, request.goods())) {
			return new Outcome(TradeResult.NOT_AVAILABLE);
		}
		long fee = config().explorerHireFee;
		if (!Payments.pay(player, market, fee, request.useCard())) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
		Employee e = Employee.hire(registry.takeEmployeeId(), player.getUUID(), player.getPlainTextName(), Employee.Role.EXPLORER, market.id(),
				request.goods(), -1, 0, 1, 1, now, PriceModel.TICKS_PER_DAY);
		Employee.giveName(e, registry.employees(), market.residents().stream().map(r -> r.name()).toList()); // AF-9
		log(e, now, "hired", null, -1, fee);
		registry.employees().add(e);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} HIRE explorer #{} {} @market#{} fee={}", player.getPlainTextName(), e.id, request.goods(), market.id(),
					CoinItem.formatCopper(fee));
		}
		TradeAdvancements.event(player, TradeAdvancements.STAFF_HIRED); // R
		return new Outcome(TradeResult.SUCCESS, fee, e.id);
	}

	/**
	 * v1.61: the sites explorers hired at this market may go to (the tab's list).
	 *
	 * @param search v1.68: the list is looked at: sites not looked for yet are searched for
	 */
	static List<StaffS2C.Site> siteViews(MinecraftServer server, Market market, boolean search) {
		TradeExpansionConfig.Staff c = config();
		List<StaffS2C.Site> list = new ArrayList<>();
		for (com.akf.tradeexpansion.core.ExplorerMath.Site s : Explorers.sites()) {
			Identifier id = Identifier.tryParse(s.site());
			if (id == null) continue;
			list.add(new StaffS2C.Site(id, Explorers.icon(s), s.rolls(), s.days(), s.success(),
					Explorers.fee(id, s), com.akf.tradeexpansion.core.ExplorerMath.provisions(c.explorerProvisionsPerDay, s.days()),
					ExplorerSites.distance(server, market, id, search), 0));
		}
		// AB-26 (v1.76): then those of the present resource worlds of AK Spare Earth (what is not there is not listed)
		for (com.akf.tradeexpansion.compat.sparearth.Expeditions.Kind kind : com.akf.tradeexpansion.compat.sparearth.Expeditions.Kind.values()) {
			for (com.akf.tradeexpansion.core.ExplorerMath.Site s : Explorers.sites()) {
				Identifier structure = Identifier.tryParse(s.site());
				if (structure == null) continue;
				Identifier id = Explorers.expedition(kind, structure);
				com.akf.tradeexpansion.compat.sparearth.Expeditions.World world = ExplorerSites.world(server, id);
				if (world == null) break;
				int distance = ExplorerSites.distance(server, market, id, search);
				if (distance == StaffS2C.Site.NOT_NEAR || distance == StaffS2C.Site.SEARCHING && !ExplorerSites.generates(server, world, id)) continue;
				list.add(new StaffS2C.Site(id, Explorers.icon(s), Explorers.rolls(s, world), s.days(), s.success(), Explorers.fee(id, s),
						com.akf.tradeexpansion.core.ExplorerMath.provisions(c.explorerProvisionsPerDay, s.days()), distance,
						world.expiresAt() <= 0 ? 0 : (int) Math.clamp((world.expiresAt() - System.currentTimeMillis()) / 60_000, 1, Integer.MAX_VALUE)));
			}
		}
		return list;
	}
}
