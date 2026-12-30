package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.stocks.StockData;
import com.akf.tradeexpansion.stocks.StockService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.event.EventService;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Propagation;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.market.SpecialtyPrices;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.quest.DemandService;
import com.akf.tradeexpansion.rival.Campaign;
import com.akf.tradeexpansion.rival.RivalService;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeResult;
import com.akf.tradeexpansion.trade.TradeService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Hired staff (design Q, v0.48). Carriers buy a good at their home market while its price is at most their limit,
 * travel to the destination (time from the distance), sell there while the price is at least their limit and come
 * back; a loaded trip may end in an accident (part of the cargo lost, a rest, sometimes the carrier quits). Clerks sell
 * the goods left with them at their home market while the price is at least their limit. Trades use the same price
 * model as players (and move the prices, C-2) but give no reputation or development points.
 * <p>
 * Employees are moved on every second on the server with the market clock, so they also work while their owner is
 * away or offline (the server must be running). Wages are paid from the employee's purse once a day while it works.
 */
public final class StaffService {
	/** A carrier that could not buy or sell tries again after this long (0.1 days = 2 minutes). */
	static final long RETRY_TICKS = 2400;
	/** A clerk looks at the price this often (0.05 days = 1 minute). */
	static final long CLERK_CHECK_TICKS = 1200;
	/** Destinations listed for one good. */
	private static final int MAX_DESTINATIONS = 30;
	/** Steps one employee may take in one update (catching up after the clock jumped). */
	private static final int MAX_STEPS = 16;

	private static int tickCounter;

	private StaffService() {
	}

	private static TradeExpansionConfig.Staff config() {
		return TradeExpansionConfig.get().staff;
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++tickCounter % 20 == 0) tick(server);
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HiredHands.clear();
			resetDaily();
			PICKS.clear();
		});
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> pickPlace(player, level, hit));
	}

	// ---- v1.12 (Q-6): choosing where an employee's villager stands ----

	/** A player choosing the place of employee {@code employee}: the next block they right-click before {@code until} (game time). */
	private record Pick(int employee, long until) {
	}

	/** Seconds a player has to right-click the floor after "choose the place". */
	static final int PICK_SECONDS = 30;
	private static final Map<UUID, Pick> PICKS = new HashMap<>();

	/**
	 * v1.12: right-clicking a block while choosing a place: the employee stands on it (on top of the block clicked) when
	 * one can stand there inside its home market; sneaking stops choosing. Other clicks are left alone.
	 */
	public static net.minecraft.world.InteractionResult pickPlace(net.minecraft.world.entity.player.Player player, Level level,
			net.minecraft.world.phys.BlockHitResult hit) {
		if (level.isClientSide() || !(player instanceof ServerPlayer sp)) return net.minecraft.world.InteractionResult.PASS;
		Pick pick = PICKS.get(sp.getUUID());
		if (pick == null) return net.minecraft.world.InteractionResult.PASS;
		if (level.getGameTime() > pick.until()) {
			PICKS.remove(sp.getUUID());
			return net.minecraft.world.InteractionResult.PASS;
		}
		if (sp.isShiftKeyDown()) {
			PICKS.remove(sp.getUUID());
			sp.sendSystemMessage(Component.translatable("staff.ak_trade_expansion.pick.cancelled").withStyle(ChatFormatting.GRAY));
			return net.minecraft.world.InteractionResult.SUCCESS;
		}
		MarketRegistry registry = MarketRegistry.get(sp.level().getServer());
		Employee e = find(registry, sp.getUUID(), pick.employee());
		Market home = e == null ? null : registry.get(e.home);
		if (e == null || home == null || e.quit()) {
			PICKS.remove(sp.getUUID());
			return net.minecraft.world.InteractionResult.PASS;
		}
		net.minecraft.core.BlockPos pos = hit.getBlockPos().above();
		if (!HiredHands.canStand(level, home, pos)) {
			sp.sendSystemMessage(Component.translatable("trade.ak_trade_expansion.result.staff_no_place").withStyle(ChatFormatting.RED));
			return net.minecraft.world.InteractionResult.SUCCESS; // still choosing
		}
		PICKS.remove(sp.getUUID());
		e.stand = pos.immutable();
		registry.setDirty();
		HiredHands.update(sp.level().getServer(), registry);
		sp.sendSystemMessage(Component.translatable("staff.ak_trade_expansion.pick.done", titledName(e), pos.getX(), pos.getY(), pos.getZ())
				.withStyle(ChatFormatting.GOLD));
		return net.minecraft.world.InteractionResult.SUCCESS;
	}

	/** What one update changed: markets traded with (for the snapshots) and whether anything is to be saved. */
	private static final class Changes {
		final Set<Long> markets = new HashSet<>();
		boolean dirty;
	}

	private static void tick(MinecraftServer server) {
		MarketRegistry registry = MarketRegistry.get(server);
		if (tickCounter % 100 == 0) HiredHands.update(server, registry); // v0.83: the villagers at home, every 5 seconds
		if (!config().enabled) return;
		if (registry.employees().isEmpty()) return;
		long now = MarketClock.now(server.overworld());
		Changes changes = new Changes();
		for (Employee e : List.copyOf(registry.employees())) update(server, registry, e, now, changes);
		if (changes.dirty || !changes.markets.isEmpty()) registry.setDirty();
		if (!changes.markets.isEmpty()) TradeService.broadcast(server, registry, changes.markets, now);
	}

	// ---- the work ----

	private static long wage(Employee e, Market home) {
		return switch (e.role) {
			case CARRIER -> config().carrierWagePerDay;
			case CLERK -> clerkWage(home);
			case EXPLORER -> 0; // v1.61: paid for each expedition when it sets out
		};
	}

	/** Daily wage of a clerk at {@code home}; v0.79: lower at a market with a guild hall. */
	public static long clerkWage(Market home) {
		long wage = config().clerkWagePerDay;
		if (!has(home, FacilityKind.GUILD_HALL)) return wage;
		return Math.round(wage * guildWage(home));
	}

	/**
	 * How much a clerk's sale of one unit moves X at {@code home}: {@code staff.clerkPriceImpact} (v0.83), less with a
	 * guild hall (v0.79), so it sells more before its lowest price.
	 */
	public static double clerkImpact(Market home) {
		double impact = Math.clamp(config().clerkPriceImpact, 0.05, 1.0);
		if (!has(home, FacilityKind.GUILD_HALL)) return impact;
		return impact / FacilityEffects.raise(home, FacilityKind.GUILD_HALL, 0, TradeExpansionConfig.get().development.guildHallClerkSpeedMultiplier); // N-11
	}

	/** v0.83: the share of every sale a clerk at {@code home} takes as its pay; lower at a market with a guild hall (v0.79). */
	public static double clerkCommission(Market home) {
		double rate = Math.clamp(config().clerkCommission, 0.0, 1.0);
		if (!has(home, FacilityKind.GUILD_HALL)) return rate;
		return rate * guildWage(home);
	}

	/** Y-6 (v1.77): a clerk's pay for buying and selling shares, as a share of their price (less with a guild hall at {@code home}). */
	public static double shareCommission(Market home) {
		double rate = Math.clamp(config().clerkStockCommission, 0.0, 1.0);
		return has(home, FacilityKind.GUILD_HALL) ? rate * guildWage(home) : rate;
	}

	/** v0.79 guild hall at {@code home}: the multiplier of its clerks' wage and pay share (N-11: lower with its level). */
	private static double guildWage(Market home) {
		return FacilityEffects.raise(home, FacilityKind.GUILD_HALL, 1, TradeExpansionConfig.get().development.guildHallClerkWageMultiplier);
	}

	/** The pay share of an employee: a carrier's of the profit of a round trip, a clerk's of its sales. */
	private static double commissionRate(Employee e, Market home) {
		return switch (e.role) {
			case CARRIER -> Math.clamp(config().carrierCommission, 0.0, 1.0);
			case CLERK -> clerkCommission(home) * StaffMath.clerkShare(e.skill()); // AF-9
			case EXPLORER -> 0;
		};
	}

	/** Working (and paid): not quit, a carrier not resting at home on purpose, a clerk with goods and not paused. */
	private static boolean active(Employee e) {
		if (e.phase == Employee.Phase.QUIT) return false;
		if (e.role != Employee.Role.CLERK) return !(e.paused && e.phase == Employee.Phase.HOME); // carrier, explorer (v1.61)
		return !e.paused && (e.stock > 0 || takesOrders(e) || takesShares(e)); // v1.11: also while an order is open
	}

	/** Y-6 (v1.77): a clerk with an open share order, while those are allowed ({@code staff.clerkStockOrders}) and shares are on. */
	private static boolean takesShares(Employee e) {
		return e.role == Employee.Role.CLERK && config().clerkStockOrders > 0 && !e.shareOrders.isEmpty() && StockService.available();
	}

	/** v1.11: a clerk with an open order, and orders allowed ({@code staff.clerkOrders}). */
	private static boolean takesOrders(Employee e) {
		return e.role == Employee.Role.CLERK && config().clerkOrders > 0 && e.ordering();
	}

	private static void update(MinecraftServer server, MarketRegistry registry, Employee e, long now, Changes changes) {
		if (e.phase == Employee.Phase.QUIT) return;
		Market home = registry.get(e.home);
		if (home == null) {
			// The home market was removed: the employee stops; its purse and goods can be taken at any market.
			e.phase = Employee.Phase.QUIT;
			setStatus(server, e, Employee.Status.HOME_GONE, now, changes);
			log(e, now, "home_gone", null, -1);
			notify(server, e, describe(registry, e, e.log.getLast()));
			changes.dirty = true;
			return;
		}
		if (!active(e)) {
			if (e.wageDue < now) e.wageDue = now; // no wage while idle; the next working day is paid when it starts
			setStatus(server, e, e.role == Employee.Role.CLERK && e.stock <= 0 && !e.paused ? Employee.Status.SOLD_OUT : Employee.Status.PAUSED, now, changes);
			return;
		}
		if (!payWages(server, e, home, now, changes)) {
			if (e.status != Employee.Status.UNPAID) {
				log(e, now, "unpaid", null, -1, wage(e, home));
				notify(server, e, describe(registry, e, e.log.getLast()));
			}
			setStatus(server, e, Employee.Status.UNPAID, now, changes);
			return;
		}
		if (e.status == Employee.Status.UNPAID || e.status == Employee.Status.PAUSED || e.status == Employee.Status.SOLD_OUT) {
			setStatus(server, e, Employee.Status.WORKING, now, changes);
		}
		for (int steps = 0; steps < MAX_STEPS && e.nextTime <= now && active(e); steps++) {
			switch (e.role) {
				case CLERK -> clerkStep(server, registry, e, home, now, changes);
				case CARRIER -> carrierStep(server, registry, e, home, now, changes);
				case EXPLORER -> explorerStep(server, registry, e, home, now, changes); // v1.61
			}
			changes.dirty = true;
		}
	}

	/**
	 * Pays every wage due by {@code now} from the purse. When the purse is short the employee stops and the wage stays due
	 * "now" (days without work are not paid). @return all wages paid
	 */
	private static boolean payWages(MinecraftServer server, Employee e, Market home, long now, Changes changes) {
		long wage = wage(e, home);
		if (wage <= 0) {
			if (e.wageDue <= now) e.wageDue = now + PriceModel.TICKS_PER_DAY;
			return true;
		}
		for (int days = 0; e.wageDue <= now && days < 60; days++) {
			if (e.purse < wage) {
				e.wageDue = now;
				return false;
			}
			e.purse -= wage;
			e.wages += wage;
			LedgerService.onStaff(server, e.owner, -wage); // T
			e.wageDue += PriceModel.TICKS_PER_DAY;
			changes.dirty = true;
		}
		if (e.wageDue <= now) e.wageDue = now + PriceModel.TICKS_PER_DAY; // more than 60 days behind: start over
		return true;
	}

	private static void clerkStep(MinecraftServer server, MarketRegistry registry, Employee e, Market home, long now, Changes changes) {
		Employee.Status ordered = takesOrders(e) ? buyOrders(server, registry, home, e, now, changes) : null; // v1.11
		if (takesShares(e)) ordered = both(ordered, tradeShares(server, registry, home, e, now)); // Y-6
		if (e.stock <= 0) { // only orders to look after (it told its owner when its goods sold out)
			setStatus(server, e, ordered == null ? Employee.Status.SOLD_OUT : ordered, now, changes);
			e.nextTime = now + CLERK_CHECK_TICKS;
			return;
		}
		Deal deal = sell(server, registry, home, e, e.stock, now, changes);
		if (deal.units() > 0) {
			// v0.83: the clerk's pay is a share of what it sold (StaffMath.commission rounds down)
			long commission = StaffMath.commission(deal.total(), commissionRate(e, home));
			int skill = e.skill();
			e.stock -= deal.units();
			e.purse += deal.total() - commission;
			e.earned += deal.total();
			e.wages += commission;
			e.sold += deal.units();
			LedgerService.onStaff(server, e.owner, deal.total() - commission); // T: the goods were left with it
			logSale(e, now, deal);
			learned(server, registry, e, home, skill, now); // AF-9
		}
		if (e.stock <= 0) {
			log(e, now, "clerk_sold_out", e.goods, -1);
			notify(server, e, describe(registry, e, e.log.getLast()));
			setStatus(server, e, takesOrders(e) ? Employee.Status.WAIT_SPECIAL
					: takesShares(e) ? Employee.Status.WAIT_SHARES : Employee.Status.SOLD_OUT, now, changes);
		} else {
			setStatus(server, e, deal.units() > 0 || ordered == Employee.Status.WORKING ? Employee.Status.WORKING : deal.reason(), now, changes);
		}
		e.nextTime = now + CLERK_CHECK_TICKS;
	}

	/**
	 * v1.11: a clerk buys the goods of its orders that are today's specials at its home market (and that its owner may
	 * see, M): one unit after another while the price is at most the order's limit, paying the price and its share
	 * ({@link #clerkCommission}) from its purse. The goods wait with it for its owner. Finished orders are removed.
	 *
	 * @return WORKING when it bought something, otherwise what it waits for (WAIT_SPECIAL, WAIT_PRICE, WAIT_FUNDS, MARKET_BUSY)
	 */
	private static Employee.Status buyOrders(MinecraftServer server, MarketRegistry registry, Market home, Employee e, long now, Changes changes) {
		ServerLevel level = server.getLevel(home.dimension());
		if (level == null) return Employee.Status.NOT_DEALT;
		MarketUpkeep.touch(level, home); // today's specials are chosen when the day changes
		Employee.Status result = Employee.Status.WAIT_SPECIAL;
		double rate = commissionRate(e, home);
		for (Employee.Order o : e.orders) {
			if (o.remaining <= 0) continue;
			GoodsDefinition def = GoodsCatalog.get(o.goods);
			if (def == null || !home.isSpecial(o.goods) || home.good(o.goods) == null || !home.sells(o.goods, def)
					|| !Reputation.canSee(home, e.owner, o.goods, now)) {
				continue;
			}
			int room = dailyRoom(home, now);
			if (room <= 0) {
				if (result != Employee.Status.WORKING) result = Employee.Status.MARKET_BUSY;
				break;
			}
			GoodState state = home.good(o.goods);
			GoodParams p = home.params(o.goods);
			int unit = Math.max(1, def.unit());
			int max = Math.min(Math.min(PriceModel.units(o.remaining, unit), room), (int) Math.floor(state.stock()));
			if (max <= 0) continue; // sold out today
			StaffMath.SellPlan plan = StaffMath.planOrder(p, state.pressure(), max, o.maxPrice, e.purse, rate);
			if (plan.units() <= 0) {
				if (result == Employee.Status.WAIT_SPECIAL) {
					result = PriceModel.buyPrice(p, state.pressure()) > o.maxPrice ? Employee.Status.WAIT_PRICE : Employee.Status.WAIT_FUNDS;
				}
				continue;
			}
			int n = plan.units();
			long commission = StaffMath.commission(plan.total(), rate);
			PriceModel.applyBuy(p, state, n);
			state.setLastTradeGameTime(now);
			traded(registry, home, o.goods, -n, now, changes);
			countDaily(home, n, now);
			e.purse -= plan.total() + commission;
			e.spent += plan.total();
			e.wages += commission;
			LedgerService.onStaff(server, e.owner, -commission); // T: the goods are its owner's
			addLine(e.bought, o.goods, n, plan.total());
			o.remaining = Math.max(0, o.remaining - n * unit);
			logTrade(server, e, o.goods, true, def, n, home, plan.total());
			if (o.remaining > 0) log(e, now, "clerk_bought", o.goods, -1, (long) n * unit, plan.total() + commission, o.remaining);
			else log(e, now, "clerk_order_done", o.goods, -1, (long) n * unit, plan.total() + commission);
			notify(server, e, describe(registry, e, e.log.getLast()));
			result = Employee.Status.WORKING;
		}
		e.orders.removeIf(o -> o.remaining <= 0);
		return result;
	}

	/** What a clerk with both kinds of orders shows: it did something, or what keeps one of them from being filled. */
	private static Employee.Status both(Employee.Status goods, Employee.Status shares) {
		if (goods == null || shares == Employee.Status.WORKING) return shares;
		return goods == Employee.Status.WAIT_SPECIAL && shares != Employee.Status.WAIT_SHARES ? shares : goods;
	}

	/**
	 * Y-6 (v1.77): a clerk buys and sells guild shares for its owner as its share orders say, at today's price. Its purse
	 * pays and takes the money (with the fee, and its pay {@link #shareCommission}). Its home market needs a bank. Filled
	 * orders are removed.
	 *
	 * @return WORKING when it traded, WAIT_FUNDS when only its purse kept it from buying, otherwise WAIT_SHARES
	 */
	private static Employee.Status tradeShares(MinecraftServer server, MarketRegistry registry, Market home, Employee e, long now) {
		Employee.Status result = Employee.Status.WAIT_SHARES;
		if (!BankService.hasBank(home)) return result;
		StockData data = StockData.get(server);
		double rate = shareCommission(home);
		for (Employee.ShareOrder o : e.shareOrders) {
			if (!o.met(StockService.price(data, o.guild))) continue;
			StockService.ClerkTrade t = o.sell ? StockService.clerkSell(server, e.owner, e.ownerName, home, o.guild, o.remaining, rate)
					: StockService.clerkBuy(server, e.owner, e.ownerName, home, o.guild, o.remaining, e.purse, rate);
			if (t.shares() <= 0) {
				if (t.purseShort() && result == Employee.Status.WAIT_SHARES) result = Employee.Status.WAIT_FUNDS;
				continue;
			}
			e.purse += o.sell ? t.money() : -t.money();
			e.wages += t.pay();
			LedgerService.onStaff(server, e.owner, -t.pay()); // T: the shares themselves are not in the ledger (Y-3)
			o.remaining -= t.shares();
			if (o.sell) log(e, now, "clerk_shares_sold", o.guild, -1, t.shares(), t.money(), t.gain(), o.remaining);
			else log(e, now, "clerk_shares_bought", o.guild, -1, t.shares(), t.money(), o.remaining);
			notify(server, e, describe(registry, e, e.log.getLast()));
			result = Employee.Status.WORKING;
		}
		e.shareOrders.removeIf(o -> o.remaining <= 0);
		return result;
	}

	/** Adds {@code units} of {@code goodsId} that cost {@code cost} to {@code lines} (one line per good). */
	private static void addLine(List<Employee.CargoLine> lines, Identifier goodsId, int units, long cost) {
		for (Employee.CargoLine line : lines) {
			if (line.goods.equals(goodsId)) {
				line.units += units;
				line.cost += cost;
				return;
			}
		}
		lines.add(new Employee.CargoLine(goodsId, units, cost));
	}

	/** A clerk sells a little at a time: sales of one day are kept on one log line. */
	private static void logSale(Employee e, long now, Deal deal) {
		long day = Math.floorDiv(now, PriceModel.TICKS_PER_DAY);
		Employee.LogEntry last = e.log.isEmpty() ? null : e.log.getLast();
		if (last != null && last.key().equals("clerk_sold") && Math.floorDiv(last.time(), PriceModel.TICKS_PER_DAY) == day) {
			e.log.removeLast();
			log(e, now, "clerk_sold", e.goods, -1, last.values().get(0) + deal.items(), last.values().get(1) + deal.total());
		} else {
			log(e, now, "clerk_sold", e.goods, -1, deal.items(), deal.total());
		}
	}

	private static void carrierStep(MinecraftServer server, MarketRegistry registry, Employee e, Market home, long now, Changes changes) {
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
	private static void learned(MinecraftServer server, MarketRegistry registry, Employee e, Market home, int before, long now) {
		int skill = e.skill();
		if (skill <= before) return;
		// the value that got better, in tenths of a percent: how much faster a carrier is, the share a clerk takes
		long value = Math.round((e.role == Employee.Role.CARRIER ? 1 - StaffMath.carrierPace(skill) : commissionRate(e, home)) * 1000);
		log(e, now, e.role == Employee.Role.CARRIER ? "skill_carrier" : "skill_clerk", null, -1, skill, value);
		notify(server, e, describe(registry, e, e.log.getLast()));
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
		notify(server, e, describe(registry, e, e.log.getLast()));
	}

	/** v0.83: one destination of a carrier choosing it every trip, and what the trip there should bring per day. */
	record RoamOption(Market market, long profit, double perDay) {
	}

	/**
	 * v0.83: the destinations a carrier at {@code home} could choose from ({@code staff.carrierRoamChoices} nearest), each
	 * with the expected profit of a round trip now (the goods taken there and the return cargo) and that profit per day of
	 * travel, the best per day first. Only those with a profit.
	 */
	private static List<RoamOption> roamOptions(MinecraftServer server, MarketRegistry registry, Market home, Identifier goodsId, int quantity,
			long buyLimit, long funds, Forecast when) {
		return roamOptions(home, nearest(candidates(server, registry, home)), goodsId, quantity, buyLimit, funds, when);
	}

	/** The {@code staff.carrierRoamChoices} nearest of {@code candidates} (nearest first). */
	private static List<Market> nearest(List<Market> candidates) {
		int n = Math.max(1, config().carrierRoamChoices);
		return candidates.size() > n ? candidates.subList(0, n) : candidates;
	}

	private static List<RoamOption> roamOptions(Market home, List<Market> near, Identifier goodsId, int quantity, long buyLimit, long funds,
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

	private static void countDaily(Market market, int units, long now) {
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

	private static boolean has(Market market, FacilityKind kind) {
		return market != null && market.hasFacility(kind);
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
			notify(server, e, line.copy().append(" ").append(describe(registry, e, e.log.getLast())));
			setStatus(server, e, Employee.Status.QUIT, now, changes);
			changes.dirty = true;
			return true;
		}
		notify(server, e, line);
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

	private static long lineCosts(List<Employee.CargoLine> lines) {
		long cost = 0;
		for (Employee.CargoLine line : lines) cost += line.cost;
		return cost;
	}

	/** One buy or sale of an employee. {@code reason}: why nothing (more) was traded. */
	private record Deal(int units, int items, long total, long cost, int kinds, Employee.Status reason) {
		static Deal of(int units, long total, int unit) {
			return new Deal(units, units * unit, total, 0, 1, Employee.Status.WORKING);
		}

		static Deal none(Employee.Status reason) {
			return new Deal(0, 0, 0, 0, 0, reason);
		}
	}

	private static int unitOf(Identifier goodsId) {
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		return def == null ? 1 : Math.max(1, def.unit());
	}

	/** Items an automatic carrier carries (all goods). */
	static long cargoItems(Employee e) {
		long items = 0;
		for (Employee.CargoLine line : e.cargo) items += (long) line.units * unitOf(line.goods);
		return items;
	}

	private static int unit(Employee e) {
		GoodsDefinition def = GoodsCatalog.get(e.goods);
		return def == null ? 1 : Math.max(1, def.unit());
	}

	/** A good the market deals in openly: not a token (auto_add) and not today's special (D-5), whose shelf changes daily. */
	private static boolean regular(Market market, Identifier goodsId) {
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		return def != null && def.autoAdd().isEmpty() && market.good(goodsId) != null && market.params(goodsId) != null && !market.isSpecial(goodsId);
	}

	/** v0.48.1: a carrier's prices at a market: the spread × {@code staff.carrierSpreadMultiplier} (wholesale). */
	private static GoodParams carrierParams(Market market, Identifier goodsId) {
		GoodParams p = market.params(goodsId);
		return p == null ? null : StaffMath.withSpread(p, config().carrierSpreadMultiplier);
	}

	/**
	 * v1.88: when a carrier buys, and what its owner's other carriers are taking to each market (market id → goods → units):
	 * those goods are sold there too, so what they do to the price counts as done.
	 *
	 * @param pace AF-9: the multiplier of the carrier's travel time (its skill)
	 */
	private record Forecast(long time, double pace, Map<Long, Map<Identifier, Integer>> coming) {
		/** The same, {@code ticks} later. */
		Forecast after(long ticks) {
			return new Forecast(time + ticks, pace, coming);
		}

		int units(Market market, Identifier goodsId) {
			return coming.getOrDefault(market.id(), Map.of()).getOrDefault(goodsId, 0);
		}
	}

	/** The forecast for a carrier of {@code owner}; {@code self}: its id, whose own cargo does not count (-1: a new one). */
	private static Forecast forecast(MarketRegistry registry, UUID owner, int self, long now) {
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
	private static GoodParams carrierParams(Market market, Identifier goodsId, long time, int coming) {
		GoodParams p = market.paramsAt(goodsId, time, coming);
		return p == null ? null : StaffMath.withSpread(p, config().carrierSpreadMultiplier);
	}

	/** Travel time of one way between the two markets (ticks), for a carrier of {@code pace} ({@link StaffMath#carrierPace}). */
	private static long travel(Market home, Market destination, double pace) {
		return StaffMath.travelTicks(MarketRegistry.linkedDistance(home, destination), config().carrierBlocksPerDay, harbor(home, destination) * pace);
	}

	private static double accidentChance(Market home, Market destination) {
		TradeExpansionConfig.Staff c = config();
		double distance = MarketRegistry.linkedDistance(home, destination);
		return StaffMath.accidentChance(distance, c.accidentBase, c.accidentPerThousandBlocks, c.accidentMax) * watchtower(home, destination);
	}

	/** v0.51: a harbor at either end makes trips faster (by water): the multiplier of the travel time. */
	private static double harbor(Market home, Market destination) {
		return atEitherEnd(home, destination, FacilityKind.HARBOR, 1, TradeExpansionConfig.get().development.harborTravelMultiplier);
	}

	/** v0.51: a watchtower at either end makes accidents rarer. */
	private static double watchtower(Market home, Market destination) {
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
	private static double lostShare() {
		return (config().accidentLossMin + config().accidentLossMax) / 2;
	}

	/** Brings both markets up to date; {@code false} when one cannot be reached (its dimension is not loaded). */
	private static boolean touch(MinecraftServer server, Market... markets) {
		for (Market m : markets) {
			ServerLevel level = server.getLevel(m.dimension());
			if (level == null) return false;
			MarketUpkeep.touch(level, m);
		}
		return true;
	}

	/**
	 * What a carrier would buy at {@code home} for {@code destination} now: one unit after another while the price is at
	 * most {@code maxPrice}, within {@code funds}, and the unit should sell for more at the destination (its state now,
	 * the units before it sold, the accident risk counted), no more than the destination has room for now (v1.81).
	 * {@code null} when the good cannot go this way. It buys at {@code time} and sells when it arrives: a shortage, trend or
	 * market event that ends before then does not count (v1.87), and what the owner's other carriers bring there counts as
	 * sold (v1.88).
	 */
	private static StaffMath.BuyPlan plan(Market home, Market destination, Identifier goodsId, int maxUnits, long maxPrice, long funds,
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

	/** Sells up to {@code maxUnits} at the market while the unit price is at least the sell limit and it takes them. */
	private static Deal sell(MinecraftServer server, MarketRegistry registry, Market market, Employee e, int maxUnits, long now, Changes changes) {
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
	private record AutoPlan(List<Identifier> goods, List<StaffMath.BuyPlan> plans, int units, long items, long total, long profit) {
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
	private static AutoPlan autoPlan(Market home, Market destination, int capacity, long funds, Forecast when) {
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
	private static AutoPlan returnPlan(Market market, Market home, int capacity, long funds, Forecast when) {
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
		notify(server, e, describe(registry, e, e.log.getLast()));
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

	/**
	 * Sells every good of {@code lines} at {@code market} while the price is above what it cost ({@code clear}, v1.81: at any
	 * price) and the market takes it; drops sold-out lines.
	 */
	private static Deal sellLines(MinecraftServer server, MarketRegistry registry, Market market, Employee e, List<Employee.CargoLine> lines,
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
	private static void traded(MarketRegistry registry, Market market, Identifier goodsId, double deltaX, long now, Changes changes) {
		changes.markets.add(market.id());
		for (Market m : Propagation.apply(registry, market, goodsId, deltaX, now)) changes.markets.add(m.id());
		changes.dirty = true;
	}

	/** Every trade of a hired hand: the trade log and the API event (S-1). */
	private static void logTrade(MinecraftServer server, Employee e, Identifier goodsId, boolean buy, GoodsDefinition def, int units, Market market,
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

	private static boolean linked(Market a, Market b) {
		if (a.dimension().equals(b.dimension())) return true;
		return b.dimension().equals(MarketRegistry.linkedDimension(a.dimension()));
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

	private static void explorerStep(MinecraftServer server, MarketRegistry registry, Employee e, Market home, long now, Changes changes) {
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
			if (e.status != Employee.Status.FINDS_FULL) notify(server, e, Component.translatable("staff.ak_trade_expansion.log.explore_full", itemName(e.goods)));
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
				notify(server, e, describe(registry, e, e.log.getLast()));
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
				notify(server, e, line.copy().append(" ").append(describe(registry, e, e.log.getLast())));
				setStatus(server, e, Employee.Status.QUIT, now, changes);
				return;
			}
			notify(server, e, line);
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
		notify(server, e, describe(registry, e, e.log.getLast()));
		setStatus(server, e, Employee.Status.WORKING, now, changes);
	}

	/** v1.61: gives an explorer's finds to the player (what does not fit is dropped). @return items given */
	private static long giveFinds(ServerPlayer player, Employee e) {
		return giveStacks(player, e.finds);
	}

	/** Gives {@code stacks} to the player (what does not fit is dropped) and empties them. @return items given */
	private static long giveStacks(ServerPlayer player, List<ItemStack> stacks) {
		long items = 0;
		for (ItemStack stack : stacks) {
			items += stack.getCount();
			player.getInventory().placeItemBackInInventory(stack.copy(), net.minecraft.util.Prediction.SERVER_ONLY);
		}
		stacks.clear();
		return items;
	}

	/** v1.68: leaves up to {@code max} food items with an explorer (at most {@code staff.explorerMaxFood} in all). */
	private static Outcome leaveFood(ServerPlayer player, Employee e, int max, long now) {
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
	private static Outcome hireExplorer(ServerPlayer player, MarketRegistry registry, Market market, StaffRequestC2S request, long now) {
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
	private static List<StaffS2C.Site> siteViews(MinecraftServer server, Market market, boolean search) {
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

	// ---- status, log, chat ----

	private static void setStatus(MinecraftServer server, Employee e, Employee.Status status, long now, Changes changes) {
		if (e.status == status) return;
		e.status = status;
		changes.dirty = true;
	}

	private static void log(Employee e, long now, String key, Identifier item, long market, long... values) {
		List<Long> list = new ArrayList<>(values.length);
		for (long v : values) list.add(v);
		e.addLog(new Employee.LogEntry(now, key, Optional.ofNullable(item), market, list));
	}

	/** Tells the owner in the chat when online ({@code staff.notifyChat}). */
	private static void notify(MinecraftServer server, Employee e, Component line) {
		if (!config().notifyChat) return;
		ServerPlayer owner = server.getPlayerList().getPlayer(e.owner);
		if (owner == null) return;
		owner.sendSystemMessage(Component.translatable("staff.ak_trade_expansion.chat", titledName(e), line).withStyle(ChatFormatting.GOLD));
	}

	/** AF-9: its name. */
	static Component personName(Employee e) {
		return Component.translatable(com.akf.tradeexpansion.core.ResidentMath.nameKey(e.name));
	}

	/** AF-9: "carrier Hanna". */
	static Component titledName(Employee e) {
		return Component.translatable("staff.ak_trade_expansion.named", roleName(e.role), personName(e));
	}

	static Component roleName(Employee.Role role) {
		return Component.translatable("staff.ak_trade_expansion.role." + role.name().toLowerCase(java.util.Locale.ROOT));
	}

	static Component itemName(Identifier goodsId) {
		if (Employee.AUTO.equals(goodsId)) return Component.translatable("staff.ak_trade_expansion.auto");
		GoodsDefinition def = goodsId == null ? null : GoodsCatalog.get(goodsId);
		if (def == null && goodsId != null && !goodsId.getNamespace().equals(TradeExpansion.MOD_ID)) return Explorers.name(goodsId); // v1.61: a site
		if (def == null) return Component.literal(goodsId == null ? "?" : goodsId.toString());
		return new ItemStack(BuiltInRegistries.ITEM.getValue(def.item())).getHoverName();
	}

	private static Component marketName(MarketRegistry registry, long id) {
		Market m = registry.get(id);
		return m == null ? Component.translatable("staff.ak_trade_expansion.market_gone") : MarketNames.name(m);
	}

	/** The text of a log line: {@code staff.ak_trade_expansion.log.<key>} with the item, the market and the values. */
	static Component describe(MarketRegistry registry, Employee e, Employee.LogEntry entry) {
		List<Long> v = entry.values();
		String key = "staff.ak_trade_expansion.log." + entry.key();
		Component item = itemName(entry.item().orElse(e.goods));
		Component market = marketName(registry, entry.market());
		return switch (entry.key()) {
			case "bought" -> Component.translatable(key, item, v.get(0), coins(v.get(1)), market);
			case "sold" -> Component.translatable(key, market, item, v.get(0), coins(v.get(1)), coins(v.get(1) - v.get(2)));
			case "clerk_sold" -> Component.translatable(key, item, v.get(0), coins(v.get(1)));
			case "clerk_bought" -> Component.translatable(key, item, v.get(0), coins(v.get(1)), v.get(2));
			case "clerk_order_done" -> Component.translatable(key, item, v.get(0), coins(v.get(1)));
			case "clerk_shares_bought" -> Component.translatable(v.get(2) > 0 ? key : key + ".done", guildName(entry.item()), v.get(0), coins(v.get(1)), v.get(2)); // Y-6
			case "clerk_shares_sold" -> Component.translatable(v.get(3) > 0 ? key : key + ".done", guildName(entry.item()), v.get(0), coins(v.get(1)),
					(v.get(2) >= 0 ? "+" : "") + coins(v.get(2)), v.get(3));
			case "accident" -> Component.translatable(key, item, v.get(0), coins(v.get(1)));
			case "leftover" -> Component.translatable(key, market, item, v.get(0));
			case "returned" -> Component.translatable(key, v.get(0), coins(v.get(1)), coins(v.get(2)));
			case "unpaid" -> Component.translatable(key, coins(v.get(0)));
			case "hired" -> Component.translatable(key, coins(v.get(0)));
			case "skill_carrier", "skill_clerk" -> Component.translatable(key, v.get(0), tenths(v.get(1))); // AF-9
			case "changed" -> entry.market() >= 0 ? Component.translatable(key, item, market) : Component.translatable(key + ".clerk", item);
			case "bought_mix" -> Component.translatable(key, v.get(0), v.get(1), coins(v.get(2)), market);
			case "bought_return" -> Component.translatable(key, market, v.get(0), v.get(1), coins(v.get(2)));
			case "sold_mix" -> Component.translatable(key, market, v.get(0), v.get(1), coins(v.get(2)), coins(v.get(2) - v.get(3)));
			case "accident_mix" -> Component.translatable(key, v.get(0), coins(v.get(1)));
			case "kept_return" -> Component.translatable(key, market, v.get(0), v.get(1));
			case "leftover_mix" -> Component.translatable(key, market, v.get(0));
			case "clerk_sold_out", "destination_gone" -> Component.translatable(key, item);
			case "departed_empty", "roam_chose" -> Component.translatable(key, market);
			case "no_margin_long" -> Component.translatable(key, item, market);
			case "explore_departed" -> Component.translatable(key, item, v.get(0), coins(v.get(1)), coins(v.get(2))); // v1.61
			case "explore_departed_own" -> Component.translatable(key, item, v.get(0), v.get(1), coins(v.get(2)), coins(v.get(3))); // v1.68
			case "explore_found" -> Component.translatable(key, item, v.get(0), v.get(1));
			case "explore_failed", "explore_empty", "explore_changed", "explore_world_gone" -> Component.translatable(key, item);
			default -> Component.translatable(key);
		};
	}

	private static Component guildName(Optional<Identifier> guild) {
		if (guild.isEmpty()) return Component.literal("?");
		return RivalGuilds.get(guild.get()) == null ? Component.literal(guild.get().toString()) : RivalGuilds.name(guild.get());
	}

	/** A percentage given in tenths: 96 → "9.6", 100 → "10". */
	private static String tenths(long value) {
		return value % 10 == 0 ? String.valueOf(value / 10) : value / 10 + "." + value % 10;
	}

	private static String coins(long amount) {
		return amount < 0 ? "-" + CoinItem.formatCopper(-amount) : CoinItem.formatCopper(amount);
	}

	// ---- the staff tab ----

	public static void handle(ServerPlayer player, StaffRequestC2S request) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market market = registry.get(request.marketId());
		MarketMenu menu = MarketMenu.open(player, market);
		if (menu == null) return;
		long now = MarketUpkeep.touch(player.level(), market);
		StaffRequestC2S.Action action = request.action();
		boolean plain = action == StaffRequestC2S.Action.LIST || action == StaffRequestC2S.Action.DESTINATIONS || action == StaffRequestC2S.Action.GOODS
				|| action == StaffRequestC2S.Action.ORDER_GOODS;
		Outcome outcome = new Outcome(null, 0, -1);
		if (!plain) {
			outcome = act(player, registry, market, menu, request, now);
			if (outcome.result() == TradeResult.SUCCESS) registry.setDirty();
		}
		MinecraftServer server = player.level().getServer();
		List<StaffS2C.Destination> destinations = List.of();
		Optional<Identifier> destinationGoods = Optional.empty();
		if (action == StaffRequestC2S.Action.DESTINATIONS) {
			destinations = destinations(market, candidates(server, registry, market), request.goods(),
					forecast(registry, player.getUUID(), -1, now));
			destinationGoods = Optional.of(request.goods());
			if (market.hasFacility(FacilityKind.SCHOOL) && !Employee.AUTO.equals(request.goods())) { // v0.79: the school's outlook
				ServerLevel level = server.getLevel(market.dimension());
				Identifier goods = request.goods();
				destinations = destinations.stream().map(d -> {
					Market m = registry.get(d.id());
					return m == null || level == null ? d : d.withOutlook(outlook(registry, level, m, goods, now));
				}).toList();
			}
		}
		List<Identifier> carrierGoods = hireable(player, market, true, now);
		List<Identifier> clerkGoods = hireable(player, market, false, now);
		List<StaffS2C.CarrierHint> carrierHints = List.of();
		List<StaffS2C.ClerkHint> clerkHints = List.of();
		boolean hints = action == StaffRequestC2S.Action.GOODS;
		if (hints) {
			List<Market> candidates = candidates(server, registry, market);
			Forecast when = forecast(registry, player.getUUID(), -1, now);
			Map<Long, AutoPlan> returns = returnPlans(market, candidates, when);
			List<StaffS2C.CarrierHint> list = new ArrayList<>();
			list.add(autoHint(market, candidates, returns, when)); // the automatic carrier first
			carrierGoods.forEach(g -> list.add(carrierHint(market, candidates, returns, g, when)));
			carrierHints = list;
			clerkHints = clerkGoods.stream().map(g -> clerkHint(market, g)).toList();
		}
		boolean orders = action == StaffRequestC2S.Action.ORDER_GOODS;
		List<StaffS2C.OrderGood> orderGoods = orders ? orderGoods(market, player.getUUID(), now) : List.of();
		ServerPlayNetworking.send(player, new StaffS2C(market.id(), plain ? -1 : action.ordinal(), Optional.ofNullable(outcome.result()),
				outcome.amount(), outcome.subject(), info(player, market, now), views(server, registry, market, player.getUUID()), carrierGoods, clerkGoods,
				destinationGoods, destinations, hints, carrierHints, clerkHints, orders, orderGoods, siteViews(player.level().getServer(), market, action == StaffRequestC2S.Action.LIST && request.quantity() > 0)));
		if (!plain) BankService.sendAccount(player);
		if (orders) StockService.send(player); // Y-6: today's share prices for the orders pages
	}

	/** Recommended lowest price of a new clerk: this share of the sell price now (v0.48.1). */
	public static final double CLERK_LIMIT_SHARE = 0.85;

	/**
	 * Markets a carrier hired at {@code here} could go to: linked with it (C-2), within {@code staff.carrierMaxDistance},
	 * nearest first, brought up to date (latest prices).
	 */
	private static List<Market> candidates(MinecraftServer server, MarketRegistry registry, Market here) {
		List<Market> list = new ArrayList<>();
		for (Market m : registry.linkedTo(here.dimension())) {
			if (m.id() == here.id() || MarketRegistry.linkedDistance(here, m) > config().carrierMaxDistance) continue;
			if (touch(server, m)) list.add(m);
		}
		list.sort(Comparator.comparingDouble(m -> MarketRegistry.linkedDistance(here, m)));
		return list;
	}

	/** Expected profit of the trip {@code plan} to {@code destination} (commission and accident risk counted). */
	private static long expectedProfit(Market here, Market destination, StaffMath.BuyPlan plan) {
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
	private static List<StaffS2C.Destination> destinations(Market here, List<Market> candidates, Identifier goodsId, Forecast when) {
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
	private static long roamStart(MinecraftServer server, MarketRegistry registry, Market market, Identifier goodsId, StaffRequestC2S request,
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
	private static Optional<StaffS2C.Outlook> outlook(MarketRegistry registry, ServerLevel level, Market m, Identifier goodsId, long now) {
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
	private static Map<Long, AutoPlan> returnPlans(Market here, List<Market> candidates, Forecast when) {
		Map<Long, AutoPlan> plans = new HashMap<>();
		if (!config().carrierBackhaul) return plans;
		for (Market m : candidates) plans.put(m.id(), returnPlan(m, here, config().carrierCapacity, Long.MAX_VALUE, when.after(travel(here, m, when.pace()))));
		return plans;
	}

	/** v0.48.1: the destination where an automatic carrier would make the most now (v0.54: return cargo included). */
	private static StaffS2C.CarrierHint autoHint(Market here, List<Market> candidates, Map<Long, AutoPlan> returns, Forecast when) {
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
	private static StaffS2C.CarrierHint carrierHint(Market here, List<Market> candidates, Map<Long, AutoPlan> returns, Identifier goodsId,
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
	 * price now): what it would sell in the next day with plenty of goods (checks every {@link #CLERK_CHECK_TICKS}, the
	 * market recovering in between, B-3).
	 */
	private static StaffS2C.ClerkHint clerkHint(Market here, Identifier goodsId) {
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
	private static List<StaffS2C.OrderGood> orderGoods(Market market, UUID player, long now) {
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
	private static boolean orderable(Market market, Identifier goodsId, GoodsDefinition def) {
		if (def == null || !def.buy() || def.unit() != 1 || def.autoAdd().isPresent()) return false;
		if (market.good(goodsId) != null && !market.isSpecial(goodsId)) return false;
		return !SpecialtyPrices.buysOnly(market, goodsId); // W-3: never sold here
	}

	/** Goods a carrier (it buys them here) or a clerk (it sells them here) may be hired for at this market, in display order. */
	private static List<Identifier> hireable(ServerPlayer player, Market market, boolean carrier, long now) {
		List<Identifier> list = new ArrayList<>();
		for (Identifier goodsId : market.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (def == null || !regular(market, goodsId) || !Reputation.canSee(market, player.getUUID(), goodsId, now)) continue;
			if (carrier ? def.buy() && def.sell() : def.sell()) list.add(goodsId);
		}
		return list;
	}

	private record Outcome(TradeResult result, long amount, int subject) {
		Outcome(TradeResult result) {
			this(result, 0, -1);
		}
	}

	/** Q: employees a player may have: {@code staff.maxPerPlayer}, more for a merchant (W-1) and for the branches of a company (AF-3). */
	public static int maxPerPlayer(net.minecraft.server.MinecraftServer server, java.util.UUID player) {
		return config().maxPerPlayer + MerchantRanks.extraStaff(server, player) + com.akf.tradeexpansion.company.CompanyService.extraStaff(server, player); // AF
	}

	private static StaffS2C.Info info(ServerPlayer player, Market market, long now) {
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
	private static boolean atHome(Employee e, Market here, Market home) {
		if (here == null) return false;
		return home == null || e.home == here.id();
	}

	private static Employee find(MarketRegistry registry, UUID owner, int id) {
		for (Employee e : registry.employees()) {
			if (e.id == id && e.owner.equals(owner)) return e;
		}
		return null;
	}

	private static Outcome act(ServerPlayer player, MarketRegistry registry, Market market, MarketMenu menu, StaffRequestC2S request, long now) {
		if (!menu.stillValid(player)) return new Outcome(TradeResult.TOO_FAR);
		// With staff off, employees stand still; their purse and goods can still be taken (and they can be let go).
		boolean takingBack = request.action() == StaffRequestC2S.Action.WITHDRAW_MONEY || request.action() == StaffRequestC2S.Action.WITHDRAW_ITEMS
				|| request.action() == StaffRequestC2S.Action.DISMISS;
		if (!config().enabled && !takingBack) return new Outcome(TradeResult.NOT_AVAILABLE);
		if (MarketMenu.creativeBlocked(player)) return new Outcome(TradeResult.CREATIVE_NOT_ALLOWED);
		if (request.useCard() && !BankService.hasValidCard(player)) return new Outcome(TradeResult.CARD_INVALID);
		return switch (request.action()) {
			case HIRE_CARRIER, HIRE_CLERK, HIRE_EXPLORER -> hire(player, registry, market, menu, request, now);
			default -> {
				Employee e = find(registry, player.getUUID(), request.employee());
				if (e == null) yield new Outcome(TradeResult.NOT_AVAILABLE);
				yield manage(player, registry, market, menu, e, request, now);
			}
		};
	}

	private static Outcome hire(ServerPlayer player, MarketRegistry registry, Market market, MarketMenu menu, StaffRequestC2S request, long now) {
		if (market.isCamp()) return new Outcome(TradeResult.NOT_AVAILABLE); // AB-24
		TradeExpansionConfig.Staff c = config();
		boolean carrier = request.action() == StaffRequestC2S.Action.HIRE_CARRIER;
		if (TradeExpansionConfig.get().reputation.enabled && Reputation.level(market, player.getUUID(), now) < c.minReputationLevel) {
			return new Outcome(TradeResult.REPUTATION_TOO_LOW);
		}
		long hired = registry.employees().stream().filter(e -> e.owner.equals(player.getUUID()) && !e.quit()).count();
		if (hired >= maxPerPlayer(player.level().getServer(), player.getUUID())) return new Outcome(TradeResult.STAFF_LIMIT);
		if (request.action() == StaffRequestC2S.Action.HIRE_EXPLORER) return hireExplorer(player, registry, market, request, now); // v1.61
		Identifier goodsId = request.goods();
		boolean auto = carrier && Employee.AUTO.equals(goodsId); // v0.48.1: the carrier chooses its goods
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (!auto && (def == null || !regular(market, goodsId) || !Reputation.canSee(market, player.getUUID(), goodsId, now)
				|| (carrier ? !def.buy() : !def.sell()))) {
			return new Outcome(TradeResult.NOT_AVAILABLE);
		}
		long sellLimit = Math.max(1, request.sellLimit());
		InventoryUtil.Match match = auto ? null : new InventoryUtil.Match(BuiltInRegistries.ITEM.getValue(def.item()), GoodsCatalog.patch(goodsId), false);
		int units = 0;
		long destinationId = -1;
		boolean roam = carrier && request.destination() == Employee.ROAM; // v0.83: a new destination every trip
		if (roam) {
			destinationId = roamStart(player.level().getServer(), registry, market, goodsId, request,
					forecast(registry, player.getUUID(), -1, now));
			if (destinationId < 0) return new Outcome(TradeResult.NOT_AVAILABLE);
		} else if (carrier) {
			Market destination = registry.get(request.destination());
			if (destination == null || destination.id() == market.id() || !linked(market, destination)
					|| MarketRegistry.linkedDistance(market, destination) > c.carrierMaxDistance
					|| !auto && (!def.sell() || !regular(destination, goodsId))) {
				return new Outcome(TradeResult.NOT_AVAILABLE);
			}
			destinationId = destination.id();
		} else {
			units = Math.clamp(request.quantity(), 0, c.clerkCapacity); // v1.11: 0 = only orders for now
			if (InventoryUtil.count(player, match, menu.sellSlot()) < units * def.unit()) return new Outcome(TradeResult.INSUFFICIENT_ITEMS);
		}
		long fee = carrier ? c.carrierHireFee : c.clerkHireFee;
		if (!Payments.pay(player, market, fee, request.useCard())) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
		int quantity = carrier ? Math.clamp(request.quantity(), 1, c.carrierCapacity) : 0;
		Employee e = Employee.hire(registry.takeEmployeeId(), player.getUUID(), player.getPlainTextName(),
				carrier ? Employee.Role.CARRIER : Employee.Role.CLERK, market.id(), goodsId, destinationId, quantity,
				Math.max(1, request.buyLimit()), sellLimit, now, PriceModel.TICKS_PER_DAY);
		e.roam = roam;
		if (!carrier && units > 0) {
			InventoryUtil.remove(player, match, menu.sellSlot(), units * def.unit());
			e.stock = units;
		}
		Employee.giveName(e, registry.employees(), market.residents().stream().map(r -> r.name()).toList()); // AF-9
		log(e, now, "hired", null, -1, fee);
		registry.employees().add(e);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} HIRE {} #{} {} @market#{}{} fee={}", player.getPlainTextName(), e.role.name().toLowerCase(java.util.Locale.ROOT),
					e.id, auto ? goodsId : def.item(), market.id(), carrier ? " -> market#" + destinationId + (roam ? " (roam)" : "") : " x" + units * def.unit(),
					CoinItem.formatCopper(fee));
		}
		TradeAdvancements.event(player, TradeAdvancements.STAFF_HIRED); // R
		return new Outcome(TradeResult.SUCCESS, fee, e.id);
	}

	private static Outcome manage(ServerPlayer player, MarketRegistry registry, Market market, MarketMenu menu, Employee e, StaffRequestC2S request,
			long now) {
		Market home = registry.get(e.home);
		boolean atHome = atHome(e, market, home);
		StaffRequestC2S.Action action = request.action();
		if (action == StaffRequestC2S.Action.PAUSE) {
			if (e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
			e.paused = !e.paused;
			if (!e.paused && e.nextTime > now + RETRY_TICKS && e.phase == Employee.Phase.HOME) e.nextTime = now;
			return new Outcome(TradeResult.SUCCESS, 0, e.id);
		}
		if (!atHome) return new Outcome(TradeResult.STAFF_NOT_HOME);
		GoodsDefinition def = GoodsCatalog.get(e.goods);
		Item item = def == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(def.item());
		InventoryUtil.Match match = new InventoryUtil.Match(item, GoodsCatalog.patch(e.goods), false);
		int unit = def == null ? 1 : Math.max(1, def.unit());
		switch (action) {
			case CHANGE -> {
				return change(player, registry, market, menu, e, request, match, unit, now);
			}
			case ORDER -> {
				return order(market, e, request, now);
			}
			case ORDER_SHARES -> { // Y-6 (v1.77)
				return orderShares(market, e, request, now);
			}
			case HIDE -> { // v1.12 (Q-6)
				if (e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
				e.hidden = request.amount() > 0;
				HiredHands.update(player.level().getServer(), registry);
				return new Outcome(TradeResult.SUCCESS, request.amount() > 0 ? 1 : 0, e.id);
			}
			case STAND -> { // v1.12 (Q-6)
				if (e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
				if (request.amount() > 0) {
					// The player right-clicks the floor next (the screen closes): pickPlace
					PICKS.put(player.getUUID(), new Pick(e.id, player.level().getGameTime() + PICK_SECONDS * 20L));
					player.sendSystemMessage(Component.translatable("staff.ak_trade_expansion.pick.start", titledName(e), PICK_SECONDS)
							.withStyle(ChatFormatting.GOLD));
					player.closeContainer();
					return new Outcome(TradeResult.SUCCESS, 1, e.id);
				}
				e.stand = null;
				HiredHands.update(player.level().getServer(), registry);
				return new Outcome(TradeResult.SUCCESS, 0, e.id);
			}
			case CONFIGURE -> {
				if (e.quit() || e.role == Employee.Role.EXPLORER) return new Outcome(TradeResult.NOT_AVAILABLE);
				if (e.role == Employee.Role.CARRIER) {
					e.quantity = Math.clamp(request.quantity(), 1, config().carrierCapacity);
					e.buyLimit = Math.max(1, request.buyLimit());
				}
				e.sellLimit = Math.max(1, request.sellLimit());
				if (e.phase != Employee.Phase.OUTBOUND && e.phase != Employee.Phase.RETURNING && e.status != Employee.Status.RESTING) e.nextTime = now;
				return new Outcome(TradeResult.SUCCESS, 0, e.id);
			}
			case DEPOSIT_MONEY -> {
				if (e.quit() || request.amount() <= 0) return new Outcome(TradeResult.INVALID_REQUEST);
				if (!Payments.pay(player, market, request.amount(), request.useCard())) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
				e.purse += request.amount();
				// One waiting for money tries again now (not after RETRY_TICKS); a carrier on the road or resting keeps its time.
				if (!e.paused && e.status != Employee.Status.RESTING && (e.role == Employee.Role.CLERK || e.phase == Employee.Phase.HOME)) {
					e.nextTime = Math.min(e.nextTime, now);
				}
				return new Outcome(TradeResult.SUCCESS, request.amount(), e.id);
			}
			case WITHDRAW_MONEY -> {
				long amount = request.amount() <= 0 ? e.purse : Math.min(e.purse, request.amount());
				if (amount <= 0) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
				e.purse -= amount;
				Payments.receive(player, amount, request.useCard());
				return new Outcome(TradeResult.SUCCESS, amount, e.id);
			}
			case DEPOSIT_ITEMS -> {
				if (e.role == Employee.Role.EXPLORER) return leaveFood(player, e, request.quantity(), now); // v1.68
				if (e.role != Employee.Role.CLERK || e.quit() || def == null) return new Outcome(TradeResult.NOT_AVAILABLE);
				int room = config().clerkCapacity - e.stock;
				int units = Math.min(room, PriceModel.units(InventoryUtil.count(player, match, menu.sellSlot()), unit));
				if (units <= 0) return new Outcome(room <= 0 ? TradeResult.STOCK_FULL : TradeResult.INSUFFICIENT_ITEMS);
				InventoryUtil.remove(player, match, menu.sellSlot(), units * unit);
				e.stock += units;
				if (!e.paused) e.nextTime = now;
				return new Outcome(TradeResult.SUCCESS, (long) units * unit, e.id);
			}
			case WITHDRAW_ITEMS -> {
				if (e.role != Employee.Role.CLERK && e.phase != Employee.Phase.HOME && !e.quit() && config().enabled) return new Outcome(TradeResult.STAFF_AWAY);
				if (e.role == Employee.Role.EXPLORER) { // v1.61: its finds; v1.68: without any, the food left with it
					if (e.finds.isEmpty() && e.food.isEmpty()) return new Outcome(TradeResult.INSUFFICIENT_ITEMS);
					long items = e.finds.isEmpty() ? giveStacks(player, e.food) : giveFinds(player, e);
					if (!e.paused && e.status == Employee.Status.FINDS_FULL) e.nextTime = Math.min(e.nextTime, now);
					return new Outcome(TradeResult.SUCCESS, items, e.id);
				}
				if (e.returnCargo.isEmpty() && e.bought.isEmpty() && (e.stock <= 0 || def == null && !e.auto())) return new Outcome(TradeResult.INSUFFICIENT_ITEMS);
				long items = giveCargo(player, e, match, unit); // what does not fit is dropped
				return new Outcome(TradeResult.SUCCESS, items, e.id);
			}
			case DISMISS -> {
				if (e.role != Employee.Role.CLERK && e.phase != Employee.Phase.HOME && !e.quit() && config().enabled) return new Outcome(TradeResult.STAFF_AWAY);
				long amount = e.purse;
				Payments.receive(player, amount, request.useCard());
				if (e.loaded()) giveCargo(player, e, match, unit);
				registry.employees().remove(e);
				if (TradeExpansionConfig.get().log.trades) {
					TradeExpansion.LOGGER.info("{} DISMISS {} #{} paid back={}", player.getPlainTextName(), e.role.name().toLowerCase(java.util.Locale.ROOT),
							e.id, CoinItem.formatCopper(amount));
				}
				return new Outcome(TradeResult.SUCCESS, amount, e.id);
			}
			default -> {
				return new Outcome(TradeResult.INVALID_REQUEST);
			}
		}
	}

	/**
	 * v0.48.3: another good (a carrier: also another destination, or おまかせ) for an employee, at its home market. A carrier
	 * must be at home. The goods it holds come back to the player first; a clerk takes {@code request.quantity()} units of
	 * the new good (0: none yet). No fee.
	 *
	 * @param match the employee's present good (to give it back)
	 */
	private static Outcome change(ServerPlayer player, MarketRegistry registry, Market market, MarketMenu menu, Employee e, StaffRequestC2S request,
			InventoryUtil.Match match, int unit, long now) {
		if (e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
		if (e.role == Employee.Role.EXPLORER) { // v1.61: another site (its finds stay with it)
			if (e.phase != Employee.Phase.HOME) return new Outcome(TradeResult.STAFF_AWAY);
			if (Explorers.site(request.goods()) == null || !ExplorerSites.reachable(player.level().getServer(), market, request.goods())) {
				return new Outcome(TradeResult.NOT_AVAILABLE);
			}
			e.goods = request.goods();
			if (e.status != Employee.Status.RESTING) {
				e.nextTime = now;
				e.status = Employee.Status.WORKING;
			}
			log(e, now, "explore_changed", e.goods, -1);
			return new Outcome(TradeResult.SUCCESS, 0, e.id);
		}
		boolean carrier = e.role == Employee.Role.CARRIER;
		if (carrier && e.phase != Employee.Phase.HOME) return new Outcome(TradeResult.STAFF_AWAY);
		TradeExpansionConfig.Staff c = config();
		Identifier goodsId = request.goods();
		boolean auto = carrier && Employee.AUTO.equals(goodsId);
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (!auto && (def == null || !regular(market, goodsId) || !Reputation.canSee(market, player.getUUID(), goodsId, now)
				|| (carrier ? !def.buy() || !def.sell() : !def.sell()))) {
			return new Outcome(TradeResult.NOT_AVAILABLE);
		}
		long destinationId = -1;
		boolean roam = carrier && request.destination() == Employee.ROAM; // v0.83
		if (roam) {
			destinationId = roamStart(player.level().getServer(), registry, market, goodsId, request,
					forecast(registry, player.getUUID(), e.id, now));
			if (destinationId < 0) return new Outcome(TradeResult.NOT_AVAILABLE);
		} else if (carrier) {
			Market destination = registry.get(request.destination());
			if (destination == null || destination.id() == market.id() || !linked(market, destination)
					|| MarketRegistry.linkedDistance(market, destination) > c.carrierMaxDistance || !auto && !regular(destination, goodsId)) {
				return new Outcome(TradeResult.NOT_AVAILABLE);
			}
			destinationId = destination.id();
		}
		InventoryUtil.Match newMatch = auto ? null : new InventoryUtil.Match(BuiltInRegistries.ITEM.getValue(def.item()), GoodsCatalog.patch(goodsId), false);
		int newUnit = auto ? 1 : Math.max(1, def.unit());
		int units = 0;
		if (!carrier) {
			units = Math.clamp(request.quantity(), 0, c.clerkCapacity);
			int held = InventoryUtil.count(player, newMatch, menu.sellSlot());
			if (goodsId.equals(e.goods)) held += e.stock * unit; // the old goods come back first
			if (held < units * newUnit) return new Outcome(TradeResult.INSUFFICIENT_ITEMS);
		}
		long returned = e.loaded() ? giveCargo(player, e, match, unit) : 0; // what does not fit is dropped
		e.stock = 0; // goods of a good no longer defined cannot be given back; they do not become the new good
		e.cargoCost = 0;
		e.goods = goodsId;
		e.destination = destinationId;
		e.roam = roam;
		e.marginWarned = false;
		if (carrier) {
			e.quantity = Math.clamp(request.quantity(), 1, c.carrierCapacity);
			e.buyLimit = Math.max(1, request.buyLimit());
		}
		e.sellLimit = Math.max(1, request.sellLimit());
		if (units > 0) {
			InventoryUtil.remove(player, newMatch, menu.sellSlot(), units * newUnit);
			e.stock = units;
		}
		e.tripCost = 0;
		e.tripRevenue = 0;
		e.phaseStart = now;
		e.nextTime = now;
		e.status = Employee.Status.WORKING;
		log(e, now, "changed", null, destinationId);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} CHANGE {} #{} -> {}{}", player.getPlainTextName(), e.role.name().toLowerCase(java.util.Locale.ROOT), e.id, goodsId,
					carrier ? " -> market#" + destinationId : " x" + units * newUnit);
		}
		return new Outcome(TradeResult.SUCCESS, returned, e.id);
	}

	/**
	 * v1.11: gives a clerk an order of today's special {@code request.goods()} at its home market ({@code quantity} items
	 * at most {@code buyLimit} each), replacing its order of the same good; quantity 0 cancels that order. At most
	 * {@code staff.clerkOrders} orders. It looks at the market at once (the good may be a special today).
	 */
	private static Outcome order(Market market, Employee e, StaffRequestC2S request, long now) {
		if (e.role != Employee.Role.CLERK || e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
		Identifier goodsId = request.goods();
		Employee.Order existing = null;
		for (Employee.Order o : e.orders) if (o.goods.equals(goodsId)) existing = o;
		if (request.quantity() <= 0) {
			if (existing == null) return new Outcome(TradeResult.INVALID_REQUEST);
			e.orders.remove(existing);
			return new Outcome(TradeResult.SUCCESS, 0, e.id);
		}
		if (!orderable(market, goodsId, GoodsCatalog.get(goodsId))) return new Outcome(TradeResult.NOT_AVAILABLE);
		if (existing == null && e.orders.size() >= config().clerkOrders) return new Outcome(TradeResult.STAFF_LIMIT);
		int count = Math.clamp(request.quantity(), 1, config().clerkCapacity);
		long maxPrice = Math.max(1, request.buyLimit());
		if (existing != null) {
			existing.maxPrice = maxPrice;
			existing.remaining = count;
		} else {
			e.orders.add(new Employee.Order(goodsId, maxPrice, count));
		}
		if (!e.paused) e.nextTime = Math.min(e.nextTime, now);
		return new Outcome(TradeResult.SUCCESS, count, e.id);
	}

	/**
	 * Y-6 (v1.77): gives a clerk an order of shares of guild {@code request.goods()}: buys ({@code amount} 0) or sells (1)
	 * {@code quantity} shares while one costs at most / at least {@code buyLimit}. It replaces its order of the same guild
	 * and side; quantity 0 cancels that order. At most {@code staff.clerkStockOrders} orders, at a market with a bank.
	 */
	private static Outcome orderShares(Market market, Employee e, StaffRequestC2S request, long now) {
		if (e.role != Employee.Role.CLERK || e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
		Identifier guild = request.goods();
		boolean sell = request.amount() == 1;
		Employee.ShareOrder existing = null;
		for (Employee.ShareOrder o : e.shareOrders) if (o.guild.equals(guild) && o.sell == sell) existing = o;
		if (request.quantity() <= 0) {
			if (existing == null) return new Outcome(TradeResult.INVALID_REQUEST);
			e.shareOrders.remove(existing);
			return new Outcome(TradeResult.SUCCESS, 0, e.id);
		}
		if (!StockService.available() || !BankService.hasBank(market) || RivalGuilds.get(guild) == null || config().clerkStockOrders <= 0) {
			return new Outcome(TradeResult.NOT_AVAILABLE);
		}
		if (existing == null && e.shareOrders.size() >= config().clerkStockOrders) return new Outcome(TradeResult.STAFF_LIMIT);
		int count = Math.clamp(request.quantity(), 1, Math.max(1, TradeExpansionConfig.get().stocks.maxSharesPerGuild));
		long price = Math.max(1, request.buyLimit());
		if (existing != null) {
			existing.price = price;
			existing.remaining = count;
		} else {
			e.shareOrders.add(new Employee.ShareOrder(guild, sell, price, count));
		}
		if (!e.paused) e.nextTime = Math.min(e.nextTime, now);
		return new Outcome(TradeResult.SUCCESS, count, e.id);
	}

	/**
	 * Gives the employee's goods to the player (an automatic carrier's goods by kind, then the return cargo, v0.54) and
	 * empties them. Goods of a good no longer defined stay with the employee. @return items given
	 */
	private static long giveCargo(ServerPlayer player, Employee e, InventoryUtil.Match match, int unit) {
		long items = 0;
		if (e.auto()) {
			items += giveLines(player, e.cargo);
			e.stock = 0;
			e.cargoCost = 0;
		} else if (e.stock > 0 && match != null && match.item() != Items.AIR) {
			items = (long) e.stock * unit;
			InventoryUtil.give(player, match, (int) items);
			e.stock = 0;
			e.cargoCost = 0;
		}
		items += giveLines(player, e.returnCargo);
		items += giveLines(player, e.bought); // v1.11: a clerk's bought goods, v1.83: a carrier's unsold return cargo
		items += giveFinds(player, e); // v1.61: an explorer's finds
		items += giveStacks(player, e.food); // v1.68: and its food
		return items;
	}

	/** Gives the goods of {@code lines} to the player and empties them. @return items given */
	private static long giveLines(ServerPlayer player, List<Employee.CargoLine> lines) {
		long items = 0;
		for (Employee.CargoLine line : lines) {
			GoodsDefinition d = GoodsCatalog.get(line.goods);
			if (d == null || line.units <= 0) continue;
			int n = line.units * Math.max(1, d.unit());
			InventoryUtil.give(player, new InventoryUtil.Match(BuiltInRegistries.ITEM.getValue(d.item()), GoodsCatalog.patch(line.goods), false), n);
			items += n;
		}
		lines.clear();
		return items;
	}

	/** Items in {@code lines}. */
	private static long lineItems(List<Employee.CargoLine> lines) {
		long items = 0;
		for (Employee.CargoLine line : lines) items += (long) line.units * unitOf(line.goods);
		return items;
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

	/** {@code /aktradeex staff hurry}: every employee takes its next step now (test command). @return employees moved on */
	public static int hurry(MinecraftServer server) {
		MarketRegistry registry = MarketRegistry.get(server);
		long now = MarketClock.now(server.overworld());
		int n = 0;
		for (Employee e : registry.employees()) {
			if (e.quit()) continue;
			e.hurry(now);
			n++;
		}
		tick(server);
		registry.setDirty();
		return n;
	}
}
