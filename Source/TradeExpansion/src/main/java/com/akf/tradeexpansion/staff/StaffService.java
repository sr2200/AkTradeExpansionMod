package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.stocks.StockService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.trade.TradeService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.akf.tradeexpansion.staff.CarrierWork.carrierStep;
import static com.akf.tradeexpansion.staff.ClerkWork.clerkStep;
import static com.akf.tradeexpansion.staff.ExplorerWork.explorerStep;
import static com.akf.tradeexpansion.staff.StaffRequests.PICKS;
import static com.akf.tradeexpansion.staff.StaffRequests.pickPlace;
import static com.akf.tradeexpansion.staff.StaffText.describe;
import static com.akf.tradeexpansion.staff.StaffText.log;
import static com.akf.tradeexpansion.staff.StaffText.tellOwner;
import static com.akf.tradeexpansion.staff.StaffTrading.has;
import static com.akf.tradeexpansion.staff.StaffTrading.resetDaily;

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
	/** Steps one employee may take in one update (catching up after the clock jumped). */
	private static final int MAX_STEPS = 16;

	private static int tickCounter;

	private StaffService() {
	}

	static TradeExpansionConfig.Staff config() {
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

	/** What one update changed: markets traded with (for the snapshots) and whether anything is to be saved. */
	static final class Changes {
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

	static long wage(Employee e, Market home) {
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
	static double commissionRate(Employee e, Market home) {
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
	static boolean takesShares(Employee e) {
		return e.role == Employee.Role.CLERK && config().clerkStockOrders > 0 && !e.shareOrders.isEmpty() && StockService.available();
	}

	/** v1.11: a clerk with an open order, and orders allowed ({@code staff.clerkOrders}). */
	static boolean takesOrders(Employee e) {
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
			tellOwner(server, e, describe(registry, e, e.log.getLast()));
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
				tellOwner(server, e, describe(registry, e, e.log.getLast()));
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

	// ---- status, log, chat ----

	static void setStatus(MinecraftServer server, Employee e, Employee.Status status, long now, Changes changes) {
		if (e.status == status) return;
		e.status = status;
		changes.dirty = true;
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
