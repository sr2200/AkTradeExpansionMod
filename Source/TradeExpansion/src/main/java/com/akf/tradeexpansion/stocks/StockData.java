package com.akf.tradeexpansion.stocks;

import com.akf.tradeexpansion.TradeExpansion;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Guild shares of the server (design Y-3: {@code ak_trade_expansion:stocks}): the price of every guild, the campaigns
 * being scored, the market events already given to the prices (Y-4), the trading volume of every guild (Y-5) and the
 * shares of every player.
 */
public final class StockData extends SavedData {
	/** Y-1: daily prices kept for the screen's small chart. */
	public static final int HISTORY = 14;

	/** A guild's log share price, its last daily prices (oldest first) and its trading volume (Y-5). */
	public static final class Guild {
		double log;
		/** Y-2 (v2.19): the log of what the guild is worth, which the price goes back to. */
		double value;
		final List<Long> history = new ArrayList<>();
		/** Y-5: copper traded in the guild's goods since the last move. */
		long volume;
		/** Y-5: the usual daily volume (a moving average, shown on the screen). */
		double usualVolume;
		/** Y-5 (v1.26): the usual volume level that the daily level is measured against (NaN: not yet known, from {@link #usualVolume}). */
		double usualLevel = Double.NaN;

		public long volume() {
			return volume;
		}

		public double usualVolume() {
			return usualVolume;
		}

		/** Y-5 (v1.26): the usual volume level (NaN until the first move after it was saved without one). */
		public double usualLevel() {
			return usualLevel;
		}

		/** Sets the volumes (tests); the usual level is worked out again from {@code usualVolume}. */
		public void setVolume(long volume, double usualVolume) {
			this.volume = volume;
			this.usualVolume = usualVolume;
			this.usualLevel = Double.NaN;
		}

		public double log() {
			return log;
		}

		public List<Long> history() {
			return history;
		}

		/** Y-2 (v2.19): the log of what the guild is worth. */
		public double value() {
			return value;
		}

		/** Sets the log price of a guild worth just that (tests). */
		public void setLog(double log) {
			setLog(log, log);
		}

		/** Sets the log price and value (tests). */
		public void setLog(double log, double value) {
			this.log = log;
			this.value = value;
		}
	}

	/** A pressure and the time it was measured at (market-clock ticks); it recovers from then on. */
	record Base(double pressure, long time) {
	}

	/** A player's shares of one guild and what they cost in all. */
	public static final class Holding {
		int shares;
		long cost;

		public int shares() {
			return shares;
		}

		public long cost() {
			return cost;
		}
	}

	private record GuildEntry(Identifier id, double log, List<Long> history, long volume, double usualVolume, java.util.Optional<Double> usualLevel,
			java.util.Optional<Double> value) {
		static final Codec<GuildEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("id").forGetter(GuildEntry::id),
				Codec.DOUBLE.optionalFieldOf("log_price", 0.0).forGetter(GuildEntry::log),
				Codec.LONG.listOf().optionalFieldOf("history", List.of()).forGetter(GuildEntry::history),
				Codec.LONG.optionalFieldOf("volume", 0L).forGetter(GuildEntry::volume),
				Codec.DOUBLE.optionalFieldOf("volume_average", 0.0).forGetter(GuildEntry::usualVolume),
				Codec.DOUBLE.optionalFieldOf("volume_level_average").forGetter(GuildEntry::usualLevel),
				Codec.DOUBLE.optionalFieldOf("log_value").forGetter(GuildEntry::value)
		).apply(i, GuildEntry::new));
	}

	private record EventEntry(int event, double applied) {
		static final Codec<EventEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("event").forGetter(EventEntry::event),
				Codec.DOUBLE.optionalFieldOf("applied", 0.0).forGetter(EventEntry::applied)
		).apply(i, EventEntry::new));
	}

	private record Tracked(int campaign, double score, double base, long baseTime) {
		static final Codec<Tracked> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("campaign").forGetter(Tracked::campaign),
				Codec.DOUBLE.optionalFieldOf("score", 0.0).forGetter(Tracked::score),
				Codec.DOUBLE.optionalFieldOf("base", 0.0).forGetter(Tracked::base),
				Codec.LONG.optionalFieldOf("base_time", 0L).forGetter(Tracked::baseTime)
		).apply(i, Tracked::new));
	}

	private record HoldingEntry(Identifier guild, int shares, long cost) {
		static final Codec<HoldingEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("guild").forGetter(HoldingEntry::guild),
				Codec.INT.fieldOf("shares").forGetter(HoldingEntry::shares),
				Codec.LONG.optionalFieldOf("cost", 0L).forGetter(HoldingEntry::cost)
		).apply(i, HoldingEntry::new));
	}

	private record Holder(UUID uuid, List<HoldingEntry> holdings) {
		static final Codec<Holder> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("uuid").forGetter(Holder::uuid),
				HoldingEntry.CODEC.listOf().optionalFieldOf("holdings", List.of()).forGetter(Holder::holdings)
		).apply(i, Holder::new));
	}

	/** Y-7: dividends paid while the player was away, to be told when they join. */
	private record Untold(UUID uuid, long amount) {
		static final Codec<Untold> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("uuid").forGetter(Untold::uuid),
				Codec.LONG.fieldOf("amount").forGetter(Untold::amount)
		).apply(i, Untold::new));
	}

	private record Stored(long day, long moves, List<GuildEntry> guilds, List<Tracked> tracked, List<Integer> done, List<EventEntry> events, List<Holder> holders,
			List<Untold> untold) {
		static final Codec<Stored> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.optionalFieldOf("day", Long.MIN_VALUE).forGetter(Stored::day),
				Codec.LONG.optionalFieldOf("moves", 0L).forGetter(Stored::moves),
				GuildEntry.CODEC.listOf().optionalFieldOf("guilds", List.of()).forGetter(Stored::guilds),
				Tracked.CODEC.listOf().optionalFieldOf("tracked", List.of()).forGetter(Stored::tracked),
				Codec.INT.listOf().optionalFieldOf("done", List.of()).forGetter(Stored::done),
				EventEntry.CODEC.listOf().optionalFieldOf("events", List.of()).forGetter(Stored::events),
				Holder.CODEC.listOf().optionalFieldOf("holders", List.of()).forGetter(Stored::holders),
				Untold.CODEC.listOf().optionalFieldOf("untold_dividends", List.of()).forGetter(Stored::untold)
		).apply(i, Stored::new));
	}

	public static final Codec<StockData> CODEC = Stored.CODEC.xmap(StockData::new, StockData::stored);

	public static final SavedDataType<StockData> TYPE = new SavedDataType<>(TradeExpansion.id("stocks"), StockData::new, CODEC, null);

	/** The last market-clock day the prices were moved for ({@code Long.MIN_VALUE}: never). */
	long day = Long.MIN_VALUE;
	/** v2.16: how many times the prices have moved (one entry of the price record each), for the morning reports. */
	long moves;
	final Map<Identifier, Guild> guilds = new LinkedHashMap<>();
	/** Campaign id → its score of the last update. */
	final Map<Integer, Double> tracked = new HashMap<>();
	/** Y-2 (v2.07): campaign id → the pressure of its good before it began (a campaign tracked before v2.07 has none). */
	final Map<Integer, Base> bases = new HashMap<>();
	/** Campaigns scored for the last time (dropped when the campaign itself is dropped). */
	final java.util.Set<Integer> done = new java.util.TreeSet<>();
	/** Y-4: market event id → the share of its stock move already given. */
	final Map<Integer, Double> events = new java.util.TreeMap<>();
	final Map<UUID, Map<Identifier, Holding>> holders = new LinkedHashMap<>();
	/** Y-7: dividends paid while the player was away. */
	final Map<UUID, Long> untoldDividends = new LinkedHashMap<>();

	private StockData() {
	}

	private StockData(Stored s) {
		day = s.day();
		moves = s.moves();
		for (GuildEntry g : s.guilds()) {
			Guild guild = new Guild();
			guild.log = g.log();
			guild.value = g.value().orElse(g.log()); // saved before v2.19: worth what it costs, so the price does not jump
			guild.history.addAll(g.history());
			guild.volume = g.volume();
			guild.usualVolume = g.usualVolume();
			guild.usualLevel = g.usualLevel().orElse(Double.NaN);
			guilds.put(g.id(), guild);
		}
		s.tracked().forEach(t -> {
			tracked.put(t.campaign(), t.score());
			if (t.base() != 0) bases.put(t.campaign(), new Base(t.base(), t.baseTime()));
		});
		done.addAll(s.done());
		s.events().forEach(e -> events.put(e.event(), e.applied()));
		s.untold().forEach(u -> untoldDividends.put(u.uuid(), u.amount()));
		for (Holder h : s.holders()) {
			Map<Identifier, Holding> map = new LinkedHashMap<>();
			for (HoldingEntry e : h.holdings()) {
				if (e.shares() <= 0) continue;
				Holding holding = new Holding();
				holding.shares = e.shares();
				holding.cost = e.cost();
				map.put(e.guild(), holding);
			}
			if (!map.isEmpty()) holders.put(h.uuid(), map);
		}
	}

	private Stored stored() {
		List<GuildEntry> g = new ArrayList<>();
		guilds.forEach((id, guild) -> g.add(new GuildEntry(id, guild.log, List.copyOf(guild.history), guild.volume, guild.usualVolume,
				Double.isFinite(guild.usualLevel) ? java.util.Optional.of(guild.usualLevel) : java.util.Optional.empty(),
				java.util.Optional.of(guild.value))));
		List<Tracked> t = new ArrayList<>();
		tracked.forEach((id, score) -> {
			Base base = bases.getOrDefault(id, new Base(0, 0));
			t.add(new Tracked(id, score, base.pressure(), base.time()));
		});
		List<Holder> h = new ArrayList<>();
		holders.forEach((uuid, map) -> {
			List<HoldingEntry> list = new ArrayList<>();
			map.forEach((guild, holding) -> list.add(new HoldingEntry(guild, holding.shares, holding.cost)));
			h.add(new Holder(uuid, list));
		});
		List<EventEntry> e = new ArrayList<>();
		events.forEach((id, applied) -> e.add(new EventEntry(id, applied)));
		return new Stored(day, moves, g, t, new ArrayList<>(done), e, h,
				untoldDividends.entrySet().stream().map(u -> new Untold(u.getKey(), u.getValue())).toList());
	}

	public static StockData get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	public long day() {
		return day;
	}

	public long moves() {
		return moves;
	}

	/** Sets the day of the last move (tests: a day has passed). */
	public void setDay(long day) {
		this.day = day;
	}

	/** The guild's price record (made at the initial price when missing). */
	public Guild guild(Identifier id) {
		return guilds.computeIfAbsent(id, k -> new Guild());
	}

	/** The guild's price record, or {@code null}. */
	public Guild find(Identifier id) {
		return guilds.get(id);
	}

	/** The player's shares of {@code guild}, or {@code null} for none. */
	public Holding holding(UUID player, Identifier guild) {
		Map<Identifier, Holding> map = holders.get(player);
		return map == null ? null : map.get(guild);
	}

	/** Every guild the player holds shares of. */
	public Map<Identifier, Holding> holdings(UUID player) {
		return holders.getOrDefault(player, Map.of());
	}

	Holding holdingForChange(UUID player, Identifier guild) {
		return holders.computeIfAbsent(player, k -> new LinkedHashMap<>()).computeIfAbsent(guild, k -> new Holding());
	}

	void dropEmpty(UUID player) {
		Map<Identifier, Holding> map = holders.get(player);
		if (map == null) return;
		map.values().removeIf(h -> h.shares <= 0);
		if (map.isEmpty()) holders.remove(player);
	}

	/** The score a campaign had at the last update (0 for a new one). */
	public double trackedScore(int campaign) {
		return tracked.getOrDefault(campaign, 0.0);
	}

	public boolean isTracked(int campaign) {
		return tracked.containsKey(campaign);
	}

	public boolean isDone(int campaign) {
		return done.contains(campaign);
	}

	/** Y-4: the share of the market event's stock move already given to the prices (0 for one not seen yet). */
	public double appliedEvent(int event) {
		return events.getOrDefault(event, 0.0);
	}
}
