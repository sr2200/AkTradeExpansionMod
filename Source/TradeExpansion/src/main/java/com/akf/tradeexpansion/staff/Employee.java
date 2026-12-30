package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.core.StaffMath;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * One hired employee (design Q, v0.48): a carrier that buys a good at its home market, takes it to a destination market
 * and sells it there, or a clerk that sells goods left with it at its home market while the price is high enough.
 * Employees are data only (no entity); {@link StaffService} moves them on with the market clock. Stored in
 * {@code ak_trade_expansion:markets}. Mutable; callers mark the registry dirty.
 */
public final class Employee {
	/** v1.61 (Q-7): EXPLORER goes on expeditions to a kind of structure ({@link #goods} is the site's id) and brings finds back. */
	public enum Role { CARRIER, CLERK, EXPLORER }

	/**
	 * HOME: at the home market (a carrier buying, a clerk selling). OUTBOUND / RETURNING: a carrier on the way.
	 * AWAY: a carrier at the destination, selling. QUIT: left the job (purse and goods wait at the home market).
	 */
	public enum Phase { HOME, OUTBOUND, AWAY, RETURNING, QUIT }

	/** What the employee is doing or waiting for (screen and log). */
	public enum Status {
		WORKING, WAIT_PRICE, WAIT_STOCK, WAIT_FUNDS, WAIT_SELL, NOT_DEALT, UNPAID, PAUSED, SOLD_OUT, RESTING, QUIT, HOME_GONE,
		/** v0.48.1: a carrier sees no profit in buying now (the destination would not pay more). */
		NO_MARGIN,
		/** v0.83: the employees of all players have traded as much as {@code staff.marketDailyUnits} at the market today. */
		MARKET_BUSY,
		/** v1.11: a clerk with nothing to sell waits for the goods of its orders to be today's specials. */
		WAIT_SPECIAL,
		/** v1.61: an explorer holds {@code staff.explorerMaxFinds} stacks of finds and waits for its owner to take them. */
		FINDS_FULL,
		/** v1.68: an explorer whose site is not near its home market, or is no longer in {@code staff.explorerSites}. */
		NO_SITE,
		/** Y-6 (v1.77): a clerk with nothing to sell waits for the share prices of its share orders. */
		WAIT_SHARES
	}

	/** AF-9: an employee saved before v2.02 has no name yet (it gets one when the save is loaded). */
	static final int NO_NAME = -1;

	/** v0.83: the destination of a carrier choosing it again before every trip (in requests and on the screen). */
	public static final long ROAM = -2;

	/**
	 * A log line, made into text when shown (item and market names in the reader's language).
	 *
	 * @param values numbers of the line; which are coins depends on the key (see {@code StaffService.describe})
	 */
	public record LogEntry(long time, String key, Optional<Identifier> item, long market, List<Long> values) {
		static final Codec<LogEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("time").forGetter(LogEntry::time),
				Codec.STRING.fieldOf("key").forGetter(LogEntry::key),
				Identifier.CODEC.optionalFieldOf("item").forGetter(LogEntry::item),
				Codec.LONG.optionalFieldOf("market", -1L).forGetter(LogEntry::market),
				Codec.LONG.listOf().optionalFieldOf("values", List.of()).forGetter(LogEntry::values)
		).apply(i, LogEntry::new));
	}

	/**
	 * v0.48.1: the goods id of a carrier left to choose its goods ("おまかせ"): every trip it buys whatever should sell for more
	 * at the destination, several goods at once, kept in {@link #cargo}.
	 */
	public static final Identifier AUTO = Identifier.fromNamespaceAndPath("ak_trade_expansion", "staff_auto");

	/** v0.48.1: goods an automatic carrier carries: units and what they cost. Mutable. */
	public static final class CargoLine {
		static final Codec<CargoLine> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("goods").forGetter(c -> c.goods),
				Codec.INT.fieldOf("units").forGetter(c -> c.units),
				Codec.LONG.fieldOf("cost").forGetter(c -> c.cost)
		).apply(i, CargoLine::new));

		final Identifier goods;
		int units;
		long cost;

		CargoLine(Identifier goods, int units, long cost) {
			this.goods = goods;
			this.units = units;
			this.cost = cost;
		}
	}

	/**
	 * v1.11: a clerk's order (Q-2): when {@code goods} is today's special at its home market, it buys up to
	 * {@code remaining} items while the unit price is at most {@code maxPrice}. Mutable.
	 */
	public static final class Order {
		static final Codec<Order> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("goods").forGetter(o -> o.goods),
				Codec.LONG.optionalFieldOf("max_price", 1L).forGetter(o -> o.maxPrice),
				Codec.INT.optionalFieldOf("remaining", 0).forGetter(o -> o.remaining)
		).apply(i, Order::new));

		final Identifier goods;
		long maxPrice;
		int remaining;

		Order(Identifier goods, long maxPrice, int remaining) {
			this.goods = goods;
			this.maxPrice = maxPrice;
			this.remaining = remaining;
		}

		public Identifier goods() {
			return goods;
		}

		public long maxPrice() {
			return maxPrice;
		}

		public int remaining() {
			return remaining;
		}
	}

	/**
	 * Y-6 (v1.77): a clerk's order of guild shares: while a share of {@code guild} costs at most (selling: at least)
	 * {@code price}, it buys (sells) up to {@code remaining} shares for its owner. Mutable.
	 */
	public static final class ShareOrder {
		static final Codec<ShareOrder> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("guild").forGetter(o -> o.guild),
				Codec.BOOL.optionalFieldOf("sell", false).forGetter(o -> o.sell),
				Codec.LONG.optionalFieldOf("price", 1L).forGetter(o -> o.price),
				Codec.INT.optionalFieldOf("remaining", 0).forGetter(o -> o.remaining)
		).apply(i, ShareOrder::new));

		final Identifier guild;
		final boolean sell;
		long price;
		int remaining;

		ShareOrder(Identifier guild, boolean sell, long price, int remaining) {
			this.guild = guild;
			this.sell = sell;
			this.price = price;
			this.remaining = remaining;
		}

		/** The share price {@code now} is one the order waits for. */
		boolean met(long now) {
			return sell ? now >= price : now <= price;
		}
	}

	/** Lines kept in the log, newest last. */
	public static final int LOG_SIZE = 10;

	private static <E extends Enum<E>> Codec<E> enumCodec(Class<E> type, E fallback) {
		Function<String, E> parse = s -> {
			try {
				return Enum.valueOf(type, s.toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException e) {
				return fallback;
			}
		};
		return Codec.STRING.xmap(parse, e -> e.name().toLowerCase(Locale.ROOT));
	}

	private record Settings(Role role, long home, Identifier goods, long destination, int quantity, long buyLimit, long sellLimit, boolean roam,
			boolean hidden, Optional<BlockPos> stand) {
		static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
				enumCodec(Role.class, Role.CLERK).fieldOf("role").forGetter(Settings::role),
				Codec.LONG.fieldOf("home").forGetter(Settings::home),
				Identifier.CODEC.fieldOf("goods").forGetter(Settings::goods),
				Codec.LONG.optionalFieldOf("destination", -1L).forGetter(Settings::destination),
				Codec.INT.optionalFieldOf("quantity", 0).forGetter(Settings::quantity),
				Codec.LONG.optionalFieldOf("buy_limit", 0L).forGetter(Settings::buyLimit),
				Codec.LONG.optionalFieldOf("sell_limit", 1L).forGetter(Settings::sellLimit),
				Codec.BOOL.optionalFieldOf("roam", false).forGetter(Settings::roam),
				Codec.BOOL.optionalFieldOf("hidden", false).forGetter(Settings::hidden),
				BlockPos.CODEC.optionalFieldOf("stand_pos").forGetter(Settings::stand)
		).apply(i, Settings::new));
	}

	private record State(long purse, int stock, long cargoCost, long tripCost, long tripRevenue, Phase phase, boolean paused, Status status,
			long nextTime, long phaseStart, long wageDue, boolean marginWarned, long returnSince) {
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("purse", 0L).forGetter(State::purse),
				Codec.INT.optionalFieldOf("stock", 0).forGetter(State::stock),
				Codec.LONG.optionalFieldOf("cargo_cost", 0L).forGetter(State::cargoCost),
				Codec.LONG.optionalFieldOf("trip_cost", 0L).forGetter(State::tripCost),
				Codec.LONG.optionalFieldOf("trip_revenue", 0L).forGetter(State::tripRevenue),
				enumCodec(Phase.class, Phase.HOME).optionalFieldOf("phase", Phase.HOME).forGetter(State::phase),
				Codec.BOOL.optionalFieldOf("paused", false).forGetter(State::paused),
				enumCodec(Status.class, Status.WORKING).optionalFieldOf("status", Status.WORKING).forGetter(State::status),
				Codec.LONG.optionalFieldOf("next_time", 0L).forGetter(State::nextTime),
				Codec.LONG.optionalFieldOf("phase_start", 0L).forGetter(State::phaseStart),
				Codec.LONG.optionalFieldOf("wage_due", 0L).forGetter(State::wageDue),
				Codec.BOOL.optionalFieldOf("margin_warned", false).forGetter(State::marginWarned),
				Codec.LONG.optionalFieldOf("return_since", 0L).forGetter(State::returnSince)
		).apply(i, State::new));
	}

	private record Stats(long earned, long spent, long wages, long lost, int trips, int sold, long hired, int name) {
		static final Codec<Stats> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("earned", 0L).forGetter(Stats::earned),
				Codec.LONG.optionalFieldOf("spent", 0L).forGetter(Stats::spent),
				Codec.LONG.optionalFieldOf("wages", 0L).forGetter(Stats::wages),
				Codec.LONG.optionalFieldOf("lost", 0L).forGetter(Stats::lost),
				Codec.INT.optionalFieldOf("trips", 0).forGetter(Stats::trips),
				Codec.INT.optionalFieldOf("sold", 0).forGetter(Stats::sold),
				Codec.LONG.optionalFieldOf("hired", 0L).forGetter(Stats::hired),
				Codec.INT.optionalFieldOf("name", NO_NAME).forGetter(Stats::name)
		).apply(i, Stats::new));
	}

	public static final Codec<Employee> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("id").forGetter(e -> e.id),
			UUIDUtil.CODEC.fieldOf("owner").forGetter(e -> e.owner),
			Codec.STRING.optionalFieldOf("owner_name", "").forGetter(e -> e.ownerName),
			Settings.CODEC.fieldOf("settings").forGetter(e -> new Settings(e.role, e.home, e.goods, e.destination, e.quantity, e.buyLimit, e.sellLimit, e.roam,
					e.hidden, Optional.ofNullable(e.stand))),
			State.CODEC.fieldOf("state").forGetter(e -> new State(e.purse, e.stock, e.cargoCost, e.tripCost, e.tripRevenue, e.phase, e.paused,
					e.status, e.nextTime, e.phaseStart, e.wageDue, e.marginWarned, e.returnSince)),
			Stats.CODEC.optionalFieldOf("stats", new Stats(0, 0, 0, 0, 0, 0, 0, NO_NAME)).forGetter(e -> new Stats(e.earned, e.spent, e.wages, e.lost,
					e.trips, e.sold, e.hired, e.name)),
			LogEntry.CODEC.listOf().optionalFieldOf("log", List.of()).forGetter(e -> List.copyOf(e.log)),
			CargoLine.CODEC.listOf().optionalFieldOf("cargo", List.of()).forGetter(e -> List.copyOf(e.cargo)),
			CargoLine.CODEC.listOf().optionalFieldOf("return_cargo", List.of()).forGetter(e -> List.copyOf(e.returnCargo)),
			Order.CODEC.listOf().optionalFieldOf("orders", List.of()).forGetter(e -> List.copyOf(e.orders)),
			CargoLine.CODEC.listOf().optionalFieldOf("bought", List.of()).forGetter(e -> List.copyOf(e.bought)),
			net.minecraft.world.item.ItemStack.CODEC.listOf().optionalFieldOf("finds", List.of()).forGetter(e -> List.copyOf(e.finds)),
			net.minecraft.world.item.ItemStack.CODEC.listOf().optionalFieldOf("food", List.of()).forGetter(e -> List.copyOf(e.food)),
			Codec.LONG.optionalFieldOf("expedition", 0L).forGetter(e -> e.expedition),
			ShareOrder.CODEC.listOf().optionalFieldOf("share_orders", List.of()).forGetter(e -> List.copyOf(e.shareOrders))
	).apply(i, Employee::new));

	final int id;
	final UUID owner;
	String ownerName;
	final Role role;
	final long home;
	Identifier goods;
	/** Carrier: the market it sells at; clerk: -1. */
	long destination;
	/** v0.83: a carrier choosing its destination again before every trip ({@link #destination} is the present one). */
	boolean roam;
	/** v1.12: its owner hid its villager at the home market (Q-6). */
	boolean hidden;
	/** v1.12: where its villager stands at the home market (chosen by its owner), or {@code null} for the automatic place (Q-6). */
	BlockPos stand;
	/** v0.83: a carrier of one good has told its owner that it has seen no profit for a while (until it buys again). */
	boolean marginWarned;
	/** Carrier: trading units taken on one trip. */
	int quantity;
	/** Carrier: highest unit price it pays at home. */
	long buyLimit;
	/** Lowest unit price it sells at (carrier: at the destination; clerk: at home). */
	long sellLimit;
	/** Coins of the employee: buys goods, pays the wages, takes the proceeds. */
	long purse;
	/** Trading units carried (carrier) or left for sale (clerk). */
	int stock;
	/** What the units in {@link #stock} cost (carrier), for the profit shown in the log. */
	long cargoCost;
	/** Bought / sold during the current round trip (carrier). */
	long tripCost;
	long tripRevenue;
	Phase phase;
	boolean paused;
	Status status;
	/** Market-clock time of the next step (arrival, or the next try). */
	long nextTime;
	/** When the current phase began (travel progress; how long a carrier has waited at the destination). */
	long phaseStart;
	/** Market-clock time the next day's wage is due. */
	long wageDue;
	long earned;
	long spent;
	long wages;
	long lost;
	int trips;
	/** AF-9: index of its name ({@code ResidentMath.nameKey}), or {@link #NO_NAME} until it gets one. */
	int name;
	int sold;
	long hired;
	final List<LogEntry> log = new ArrayList<>();
	/** v0.48.1: an automatic carrier's cargo by good ({@link #stock} / {@link #cargoCost} are the totals). */
	final List<CargoLine> cargo = new ArrayList<>();
	/**
	 * v0.54: a carrier's return cargo, bought at the destination for its home market ({@code staff.carrierBackhaul}) and
	 * chosen like an automatic carrier's goods. Not counted in {@link #stock} / {@link #cargoCost}.
	 */
	final List<CargoLine> returnCargo = new ArrayList<>();
	/** v1.81: market-clock time the {@link #returnCargo} was first left unsold at home (0: not yet). */
	long returnSince;
	/** v1.11: a clerk's orders of today's specials, in the order they were given. */
	final List<Order> orders = new ArrayList<>();
	/** v1.11: what a clerk bought for its orders, waiting for its owner (not counted in {@link #stock}); v1.83: also return cargo a carrier could not sell. */
	final List<CargoLine> bought = new ArrayList<>();
	/** Y-6 (v1.77): a clerk's orders of guild shares, in the order they were given. */
	final List<ShareOrder> shareOrders = new ArrayList<>();
	/** v1.61: what an explorer brought back, waiting for its owner. */
	final List<net.minecraft.world.item.ItemStack> finds = new ArrayList<>();
	/** v1.68: food its owner left with an explorer, eaten before it buys any. */
	final List<net.minecraft.world.item.ItemStack> food = new ArrayList<>();

	/** AB-26 (v1.76): the generation of the resource world an explorer set out for (0: another site). */
	long expedition;

	private Employee(int id, UUID owner, String ownerName, Settings settings, State state, Stats stats, List<LogEntry> log, List<CargoLine> cargo,
			List<CargoLine> returnCargo, List<Order> orders, List<CargoLine> bought, List<net.minecraft.world.item.ItemStack> finds,
			List<net.minecraft.world.item.ItemStack> food, long expedition, List<ShareOrder> shareOrders) {
		shareOrders.forEach(o -> this.shareOrders.add(new ShareOrder(o.guild, o.sell, o.price, o.remaining)));
		this.expedition = expedition;
		food.forEach(s -> this.food.add(s.copy()));
		finds.forEach(s -> this.finds.add(s.copy()));
		this.cargo.addAll(cargo);
		this.returnCargo.addAll(returnCargo);
		orders.forEach(o -> this.orders.add(new Order(o.goods, o.maxPrice, o.remaining)));
		bought.forEach(l -> this.bought.add(new CargoLine(l.goods, l.units, l.cost)));
		this.id = id;
		this.owner = owner;
		this.ownerName = ownerName;
		this.role = settings.role();
		this.home = settings.home();
		this.goods = settings.goods();
		this.destination = settings.destination();
		this.quantity = settings.quantity();
		this.buyLimit = settings.buyLimit();
		this.sellLimit = settings.sellLimit();
		this.roam = settings.roam();
		this.hidden = settings.hidden();
		this.stand = settings.stand().orElse(null);
		this.purse = state.purse();
		this.stock = state.stock();
		this.cargoCost = state.cargoCost();
		this.tripCost = state.tripCost();
		this.tripRevenue = state.tripRevenue();
		this.phase = state.phase();
		this.paused = state.paused();
		this.status = state.status();
		this.nextTime = state.nextTime();
		this.phaseStart = state.phaseStart();
		this.wageDue = state.wageDue();
		this.marginWarned = state.marginWarned();
		this.returnSince = state.returnSince();
		this.earned = stats.earned();
		this.spent = stats.spent();
		this.wages = stats.wages();
		this.lost = stats.lost();
		this.trips = stats.trips();
		this.sold = stats.sold();
		this.hired = stats.hired();
		this.name = stats.name();
		this.log.addAll(log);
	}

	/** A new employee at {@code now}; the first day's wage is part of the hire fee. */
	static Employee hire(int id, UUID owner, String ownerName, Role role, long home, Identifier goods, long destination, int quantity,
			long buyLimit, long sellLimit, long now, long day) {
		Employee e = new Employee(id, owner, ownerName, new Settings(role, home, goods, destination, quantity, buyLimit, sellLimit, false, false, Optional.empty()),
				new State(0, 0, 0, 0, 0, Phase.HOME, false, Status.WORKING, now, now, now + day, false, 0), new Stats(0, 0, 0, 0, 0, 0, now, NO_NAME), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), 0, List.of());
		return e;
	}

	/**
	 * AF-9: gives employee {@code e} a name none of its owner's other employees among {@code all} has, nor any of
	 * {@code taken}. The same employee always draws the same name.
	 */
	static void giveName(Employee e, List<Employee> all, List<Integer> taken) {
		List<Integer> used = new ArrayList<>(taken);
		for (Employee o : all) if (o != e && o.owner.equals(e.owner)) used.add(o.name);
		e.name = ResidentMath.pickName(new java.util.Random(e.id * 0x9E3779B97F4A7C15L), used);
	}

	/** AF-9: names the employees of {@code all} saved before they had names. */
	public static void nameAll(List<Employee> all) {
		for (Employee e : all) if (e.name < 0) giveName(e, all, List.of());
	}

	/** AF-9: how skilled a carrier or clerk is, from what it has done (0 .. {@link StaffMath#SKILL_MAX}; an explorer: 0, see {@link Explorers#skill}). */
	public int skill() {
		return switch (role) {
			case CARRIER -> StaffMath.carrierSkill(trips);
			case CLERK -> StaffMath.clerkSkill(earned);
			case EXPLORER -> 0;
		};
	}

	/** AF-9: index of its name ({@code ResidentMath.nameKey}). */
	public int name() {
		return name;
	}

	public int id() {
		return id;
	}

	public UUID owner() {
		return owner;
	}

	public String ownerName() {
		return ownerName;
	}

	public Role role() {
		return role;
	}

	public long home() {
		return home;
	}

	public Identifier goods() {
		return goods;
	}

	public long destination() {
		return destination;
	}

	/** v0.83: choosing its destination again before every trip. */
	public boolean roam() {
		return roam;
	}

	public Phase phase() {
		return phase;
	}

	public Status status() {
		return status;
	}

	public long purse() {
		return purse;
	}

	public int stock() {
		return stock;
	}

	/** v0.48.1: a carrier choosing its goods itself. */
	public boolean auto() {
		return AUTO.equals(goods);
	}

	/** v0.54: trading units of the return cargo. */
	int returnUnits() {
		int units = 0;
		for (CargoLine line : returnCargo) units += line.units;
		return units;
	}

	/** v0.54: carrying anything (goods for the destination or return cargo; v1.11: a clerk's bought goods; v1.61: finds; v1.68: food). */
	boolean loaded() {
		return stock > 0 || returnUnits() > 0 || boughtUnits() > 0 || !finds.isEmpty() || !food.isEmpty();
	}

	/** v1.68: food items left with an explorer. */
	public int foodItems() {
		int items = 0;
		for (net.minecraft.world.item.ItemStack s : food) items += s.getCount();
		return items;
	}

	/** v1.61: items an explorer brought back and holds. */
	public int findItems() {
		int items = 0;
		for (net.minecraft.world.item.ItemStack s : finds) items += s.getCount();
		return items;
	}

	/** v1.61: what an explorer holds (read only). */
	public List<net.minecraft.world.item.ItemStack> finds() {
		return java.util.Collections.unmodifiableList(finds);
	}

	/** v1.11: trading units a clerk bought for its orders. */
	int boughtUnits() {
		int units = 0;
		for (CargoLine line : bought) units += line.units;
		return units;
	}

	/** v1.11: a clerk with an order still open. */
	boolean ordering() {
		for (Order o : orders) if (o.remaining > 0) return true;
		return false;
	}

	/** v1.12: where its villager stands (chosen by its owner), or empty for the automatic place. */
	public Optional<BlockPos> stand() {
		return Optional.ofNullable(stand);
	}

	/** v1.12: its owner hid its villager. */
	public boolean hidden() {
		return hidden;
	}

	/** v1.11: the clerk's orders (read only). */
	public List<Order> orders() {
		return java.util.Collections.unmodifiableList(orders);
	}

	public boolean quit() {
		return phase == Phase.QUIT;
	}

	/** Makes the next step happen now (test command). */
	public void hurry(long now) {
		if (nextTime > now) nextTime = now;
	}

	/** Adds a log line, dropping the oldest beyond {@link #LOG_SIZE}. */
	void addLog(LogEntry entry) {
		log.add(entry);
		while (log.size() > LOG_SIZE) log.removeFirst();
	}
}
