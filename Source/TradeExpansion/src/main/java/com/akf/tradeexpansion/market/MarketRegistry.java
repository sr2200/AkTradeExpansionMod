package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.core.RouteMath;
import com.akf.tradeexpansion.core.SpatialHash;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.rival.Campaign;
import com.akf.tradeexpansion.staff.Employee;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every market of every dimension, stored once per world (design F-1).
 */
public final class MarketRegistry extends SavedData {
	/** 2: goods keyed by goods id, markets have profile / level (stage 7). */
	public static final int SCHEMA_VERSION = 2;

	public static final Codec<MarketRegistry> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("schema_version").forGetter(r -> SCHEMA_VERSION),
			Codec.INT.listOf().fieldOf("currency_ratios").forGetter(r -> r.currencyRatios),
			Codec.LONG.fieldOf("next_id").forGetter(r -> r.nextId),
			Market.CODEC.listOf().fieldOf("markets").forGetter(r -> List.copyOf(r.markets.values())),
			// O-6 (v0.46): rival guild campaigns
			Codec.LONG.optionalFieldOf("rival_day", Long.MIN_VALUE).forGetter(r -> r.rivalDay),
			Codec.INT.optionalFieldOf("next_campaign_id", 1).forGetter(r -> r.nextCampaignId),
			Campaign.CODEC.listOf().optionalFieldOf("campaigns", List.of()).forGetter(r -> List.copyOf(r.campaigns)),
			// Q (v0.48): hired staff
			Codec.INT.optionalFieldOf("next_employee_id", 1).forGetter(r -> r.nextEmployeeId),
			Employee.CODEC.listOf().optionalFieldOf("employees", List.of()).forGetter(r -> List.copyOf(r.employees)),
			// G: market clock offset of /aktradeex clock advance (ticks)
			Codec.LONG.optionalFieldOf("clock_offset", 0L).forGetter(r -> r.clockOffset),
			// C-5: signposts of the trade routes
			Signpost.CODEC.listOf().optionalFieldOf("signposts", List.of()).forGetter(MarketRegistry::signpostList),
			// U (v0.82): rain of the last game days
			RainDay.CODEC.listOf().optionalFieldOf("rain", List.of()).forGetter(MarketRegistry::rainList),
			// V: market events
			Codec.LONG.optionalFieldOf("event_day", Long.MIN_VALUE).forGetter(r -> r.eventDay),
			Codec.INT.optionalFieldOf("next_event_id", 1).forGetter(r -> r.nextEventId),
			MarketEvent.CODEC.listOf().optionalFieldOf("events", List.of()).forGetter(r -> List.copyOf(r.events)),
			// C-6 (v1.04): railways
			Railway.CODEC.listOf().optionalFieldOf("railways", List.of()).forGetter(MarketRegistry::railwayList)
	).apply(i, MarketRegistry::new));

	/**
	 * C-6 (v1.04): a railway between two markets of a dimension, and the market-clock time a cart last ran it. The rest is
	 * v2.41 ({@link RailState}); a version before it reads a railway that is gone as an old one and forgets it again.
	 */
	public record Railway(ResourceKey<Level> dimension, long a, long b, long lastRun, java.util.Optional<java.util.UUID> rider,
			boolean told, boolean gone) {
		static final Codec<Railway> CODEC = RecordCodecBuilder.create(i -> i.group(
				Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Railway::dimension),
				Codec.LONG.fieldOf("market_a").forGetter(Railway::a),
				Codec.LONG.fieldOf("market_b").forGetter(Railway::b),
				Codec.LONG.fieldOf("last_run").forGetter(Railway::lastRun),
				net.minecraft.core.UUIDUtil.CODEC.optionalFieldOf("rider").forGetter(Railway::rider),
				Codec.BOOL.optionalFieldOf("told", false).forGetter(Railway::told),
				Codec.BOOL.optionalFieldOf("gone", false).forGetter(Railway::gone)
		).apply(i, Railway::new));
	}

	/**
	 * C-6: the last run of a railway. v2.41: {@code rider} is the player who last rode it (empty: only chest minecarts, or
	 * before v2.41), {@code told} that they know it weakens, {@code gone} that it is no railway any more and only waits
	 * for the rider to be told.
	 */
	public record RailState(long lastRun, java.util.Optional<java.util.UUID> rider, boolean told, boolean gone) {
	}

	/** U (v0.82): ticks it rained in the overworld on one game day. */
	public record RainDay(long day, int ticks) {
		static final Codec<RainDay> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("day").forGetter(RainDay::day),
				Codec.INT.fieldOf("ticks").forGetter(RainDay::ticks)
		).apply(i, RainDay::new));
	}

	/** C-5: a saved signpost. */
	public record Signpost(ResourceKey<Level> dimension, BlockPos pos) {
		static final Codec<Signpost> CODEC = RecordCodecBuilder.create(i -> i.group(
				Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Signpost::dimension),
				BlockPos.CODEC.fieldOf("pos").forGetter(Signpost::pos)
		).apply(i, Signpost::new));
	}

	/** No vanilla data fixer applies to mod data; Fabric API skips fixing when the type is null. */
	public static final SavedDataType<MarketRegistry> TYPE = new SavedDataType<>(
			TradeExpansion.id("markets"), MarketRegistry::new, CODEC, null);

	/** Why a stall could not get a market. */
	public enum Rejection {
		/** C-1: a crafted stall may only found a new market far enough from existing ones. */
		TOO_CLOSE_TO_MARKET,
		/** C-1: the place does not meet {@code market.newMarketRequires} (village / beds / villagers). */
		NOT_A_SETTLEMENT,
		/** C-1 (v1.71): the dimension has no markets ({@code market.excludedDimensions}). */
		EXCLUDED_DIMENSION
	}

	/** @param created a new market was founded for the stall */
	public record Assignment(Market market, Rejection rejection, double nearestDistance, boolean created, Component reason) {
		public Assignment(Market market, Rejection rejection, double nearestDistance, boolean created) {
			this(market, rejection, nearestDistance, created, null);
		}

	}

	private final List<Integer> currencyRatios;
	private long nextId;
	private final Map<Long, Market> markets = new LinkedHashMap<>();
	/** C-2 MarketIndex: markets of each dimension by position (centers never move). Not saved; rebuilt on load. */
	private final Map<ResourceKey<Level>, SpatialHash<Market>> index = new HashMap<>();
	/** Cell size of {@link #index} (design C-2: 512 blocks). */
	static final double INDEX_CELL = 512;
	/** O-4: the last market-clock day campaigns were rolled for, and the campaigns (oldest first). */
	private long rivalDay = Long.MIN_VALUE;
	private int nextCampaignId = 1;
	private final List<Campaign> campaigns = new ArrayList<>();
	/** Q: hired staff of every player, oldest first. */
	private int nextEmployeeId = 1;
	private final List<Employee> employees = new ArrayList<>();
	/** G: ticks the market clock is ahead of the game clock ({@link MarketClock}). */
	private long clockOffset;
	/** C-5: signposts of each dimension, in the order they were placed. */
	private final Map<ResourceKey<Level>, java.util.LinkedHashSet<BlockPos>> signposts = new HashMap<>();
	/** C-6: railways of each dimension, those gone but not yet told included. */
	private final Map<ResourceKey<Level>, Map<RouteMath.Route, RailState>> railways = new HashMap<>();
	/** C-5: trade routes of each dimension, worked out from the signposts and markets when needed. Not saved. */
	private final Map<ResourceKey<Level>, TradeRoutes.Cached> routes = new HashMap<>();

	/** U (v0.82): ticks it rained on each of the last game days (game day → ticks), oldest first. */
	private final Map<Long, Integer> rain = new java.util.TreeMap<>();

	/** V: the last market-clock day events were rolled for, and the events (oldest first). */
	private long eventDay = Long.MIN_VALUE;
	private int nextEventId = 1;
	private final List<MarketEvent> events = new ArrayList<>();

	private MarketRegistry() {
		this(SCHEMA_VERSION, toList(CoinType.ratios()), 1, List.of(), Long.MIN_VALUE, 1, List.of(), 1, List.of(), 0L, List.of(), List.of(),
				Long.MIN_VALUE, 1, List.of(), List.of());
	}

	private MarketRegistry(int schemaVersion, List<Integer> currencyRatios, long nextId, List<Market> markets, long rivalDay,
			int nextCampaignId, List<Campaign> campaigns, int nextEmployeeId, List<Employee> employees, long clockOffset,
			List<Signpost> signposts, List<RainDay> rain, long eventDay, int nextEventId, List<MarketEvent> events,
			List<Railway> railways) {
		for (Railway r : railways) {
			if (r.a() != r.b()) this.railways.computeIfAbsent(r.dimension(), k -> new LinkedHashMap<>())
					.merge(new RouteMath.Route(r.a(), r.b()), new RailState(r.lastRun(), r.rider(), r.told(), r.gone()),
							(x, y) -> y.lastRun() > x.lastRun() ? y : x);
		}
		this.eventDay = eventDay;
		this.nextEventId = nextEventId;
		this.events.addAll(events);
		rain.forEach(r -> this.rain.put(r.day(), r.ticks()));
		for (Signpost s : signposts) this.signposts.computeIfAbsent(s.dimension(), k -> new java.util.LinkedHashSet<>()).add(s.pos().immutable());
		this.clockOffset = Math.max(0, clockOffset);
		this.nextEmployeeId = nextEmployeeId;
		this.employees.addAll(employees);
		Employee.nameAll(this.employees); // AF-9: those hired before v2.02
		this.rivalDay = rivalDay;
		this.nextCampaignId = nextCampaignId;
		this.campaigns.addAll(campaigns);
		this.currencyRatios = new ArrayList<>(currencyRatios);
		this.nextId = nextId;
		markets.forEach(m -> this.markets.put(m.id(), m));
		this.markets.values().forEach(this::indexAdd);
		if (schemaVersion < 2) {
			// Built-in goods of schema 1 were keyed by item id (minecraft:bread → ak_trade_expansion:bread).
			this.markets.values().forEach(m -> m.remapGoods(id -> TradeExpansion.id(id.getPath())));
			setDirty();
		}
	}

	private static List<Integer> toList(int[] values) {
		List<Integer> list = new ArrayList<>(values.length);
		for (int v : values) list.add(v);
		return list;
	}

	/** U (v0.82): ticks it rained on each of the last game days (mutable; callers mark the registry dirty). */
	public Map<Long, Integer> rain() {
		return rain;
	}

	private List<RainDay> rainList() {
		List<RainDay> list = new ArrayList<>();
		rain.forEach((day, ticks) -> list.add(new RainDay(day, ticks)));
		return list;
	}

	/** V: last day market events were rolled for. */
	public long eventDay() {
		return eventDay;
	}

	public void setEventDay(long day) {
		this.eventDay = day;
	}

	/** V: market events, oldest first (mutable; callers mark the registry dirty). */
	public List<MarketEvent> events() {
		return events;
	}

	public int takeEventId() {
		return nextEventId++;
	}

	/** O-4: last day campaigns were rolled for. */
	public long rivalDay() {
		return rivalDay;
	}

	public void setRivalDay(long day) {
		this.rivalDay = day;
	}

	/** O-3: campaigns, oldest first (mutable; callers mark the registry dirty). */
	public List<Campaign> campaigns() {
		return campaigns;
	}

	public int takeCampaignId() {
		return nextCampaignId++;
	}

	/** Q: hired staff, oldest first (mutable; callers mark the registry dirty). */
	public List<Employee> employees() {
		return employees;
	}

	public int takeEmployeeId() {
		return nextEmployeeId++;
	}

	/** G: ticks the market clock is ahead of the game clock (never negative, so time never runs backwards). */
	public long clockOffset() {
		return clockOffset;
	}

	public void addClockOffset(long ticks) {
		if (ticks <= 0) return;
		clockOffset += ticks;
		setDirty();
	}

	private List<Signpost> signpostList() {
		List<Signpost> list = new ArrayList<>();
		signposts.forEach((dimension, set) -> set.forEach(pos -> list.add(new Signpost(dimension, pos))));
		list.sort(Comparator.comparing((Signpost s) -> s.dimension().identifier().toString()));
		return list;
	}

	/** C-5: signposts of the dimension, oldest first (read only). */
	public java.util.Set<BlockPos> signposts(ResourceKey<Level> dimension) {
		java.util.Set<BlockPos> set = signposts.get(dimension);
		return set == null ? java.util.Set.of() : java.util.Collections.unmodifiableSet(set);
	}

	/** C-5: records a signpost; false when it was already recorded. */
	public boolean addSignpost(ResourceKey<Level> dimension, BlockPos pos) {
		boolean added = signposts.computeIfAbsent(dimension, k -> new java.util.LinkedHashSet<>()).add(pos.immutable());
		if (added) {
			routes.remove(dimension);
			setDirty();
		}
		return added;
	}

	/** C-5: forgets a signpost; false when it was not recorded. */
	public boolean removeSignpost(ResourceKey<Level> dimension, BlockPos pos) {
		java.util.Set<BlockPos> set = signposts.get(dimension);
		if (set == null || !set.remove(pos)) return false;
		if (set.isEmpty()) signposts.remove(dimension);
		routes.remove(dimension);
		setDirty();
		return true;
	}

	private List<Railway> railwayList() {
		List<Railway> list = new ArrayList<>();
		railways.forEach((dimension, map) -> map.forEach((r, t) -> list.add(new Railway(dimension, r.a(), r.b(), t.lastRun(), t.rider(), t.told(), t.gone()))));
		list.sort(Comparator.comparing((Railway r) -> r.dimension().identifier().toString()));
		return list;
	}

	/** C-6: railways of the dimension (pair → market-clock time of the last run; read only). */
	public Map<RouteMath.Route, Long> railways(ResourceKey<Level> dimension) {
		Map<RouteMath.Route, RailState> map = railways.get(dimension);
		if (map == null) return Map.of();
		Map<RouteMath.Route, Long> live = new LinkedHashMap<>();
		map.forEach((r, s) -> {
			if (!s.gone()) live.put(r, s.lastRun());
		});
		return java.util.Collections.unmodifiableMap(live);
	}

	/** C-6: market-clock time of the last run of the railway between two markets, null without one. */
	public @Nullable Long lastRailRun(ResourceKey<Level> dimension, long a, long b) {
		Map<RouteMath.Route, RailState> map = railways.get(dimension);
		RailState s = map == null ? null : map.get(new RouteMath.Route(a, b));
		return s == null || s.gone() ? null : s.lastRun();
	}

	public boolean recordRailway(ResourceKey<Level> dimension, long a, long b, long now) {
		return recordRailway(dimension, a, b, now, null);
	}

	/**
	 * C-6: a cart ran between two markets at {@code now} (market clock); true when the railway is new. {@code rider}: who
	 * rode it, null for a chest minecart alone (the last rider stays).
	 */
	public boolean recordRailway(ResourceKey<Level> dimension, long a, long b, long now, java.util.@Nullable UUID rider) {
		if (a == b) return false;
		var route = new RouteMath.Route(a, b);
		Map<RouteMath.Route, RailState> map = railways.computeIfAbsent(dimension, k -> new LinkedHashMap<>());
		RailState before = map.get(route);
		java.util.Optional<java.util.UUID> last = rider != null ? java.util.Optional.of(rider)
				: before == null ? java.util.Optional.empty() : before.rider();
		map.put(route, new RailState(now, last, false, false));
		boolean opened = before == null || before.gone();
		if (opened) routes.remove(dimension);
		setDirty();
		return opened;
	}

	/**
	 * C-6: ends the railways last run {@code expireTicks} or more before {@code now}; the number ended. v2.41: one that was
	 * in effect is kept as gone until its rider is told ({@link #tellRailways}), but not for longer than it lasted.
	 */
	public int pruneRailways(long now, long expireTicks) {
		int ended = 0;
		boolean changed = false;
		for (var e : railways.entrySet()) {
			if (e.getValue().values().stream().noneMatch(s -> now - s.lastRun() >= expireTicks)) continue;
			RouteMath.Result inEffect = routes(e.getKey()).result();
			int before = ended;
			for (var it = e.getValue().entrySet().iterator(); it.hasNext(); ) {
				var r = it.next();
				RailState s = r.getValue();
				long age = now - s.lastRun();
				if (age < expireTicks) continue;
				if (s.gone()) {
					if (age < expireTicks * 2) continue;
					it.remove();
					changed = true;
					continue;
				}
				ended++;
				TradeExpansionConfig.logPlay("RAILWAY GONE market#{} - market#{}", r.getKey().a(), r.getKey().b());
				if (inEffect.rail(r.getKey().a(), r.getKey().b())) r.setValue(new RailState(s.lastRun(), s.rider(), true, true));
				else it.remove(); // over the limit of routes: it did nothing
			}
			if (ended != before) routes.remove(e.getKey());
		}
		railways.values().removeIf(Map::isEmpty);
		if (ended > 0 || changed) setDirty();
		return ended;
	}

	/** v2.41: tells the rider of a railway; false when nobody could be told (then it is tried again later). */
	public interface RailTeller {
		boolean tell(RouteMath.Route route, RailState state);
	}

	/** C-6 (v2.41): has {@code teller} tell of railways that are gone, or weaken (no run for {@code fadeTicks}); each once. */
	public void tellRailways(long now, long fadeTicks, RailTeller teller) {
		boolean changed = false;
		for (var e : railways.entrySet()) {
			RouteMath.Result inEffect = routes(e.getKey()).result();
			for (var it = e.getValue().entrySet().iterator(); it.hasNext(); ) {
				var r = it.next();
				RailState s = r.getValue();
				if (!s.gone() && (s.told() || now - s.lastRun() <= fadeTicks || !inEffect.rail(r.getKey().a(), r.getKey().b()))) continue;
				if (!teller.tell(r.getKey(), s)) continue;
				if (s.gone()) it.remove();
				else r.setValue(new RailState(s.lastRun(), s.rider(), true, false));
				changed = true;
			}
		}
		railways.values().removeIf(Map::isEmpty);
		if (changed) setDirty();
	}

	/** v0.79: the routes of the dimension are worked out again on next use (a station was completed or destroyed). */
	public void invalidateRoutes(ResourceKey<Level> dimension) {
		routes.remove(dimension);
	}

	/** C-5: the trade routes of the dimension (worked out again after signposts, markets or the settings change). */
	public TradeRoutes.Cached routes(ResourceKey<Level> dimension) {
		TradeRoutes.Cached cached = routes.get(dimension);
		if (cached == null || !cached.current()) {
			cached = TradeRoutes.compute(dimension, signposts(dimension), inDimension(dimension), railways(dimension).keySet());
			routes.put(dimension, cached);
		}
		return cached;
	}

	/** Coin ratios this world was created with (E-4). */
	public int[] currencyRatios() {
		return currencyRatios.stream().mapToInt(Integer::intValue).toArray();
	}

	public static MarketRegistry get(MinecraftServer server) {
		MarketRegistry registry = server.getDataStorage().computeIfAbsent(TYPE);
		SpecialtyPrices.bind(registry); // W-3: the server's own registry (not a decoded copy)
		return registry;
	}

	public Market get(long id) {
		return markets.get(id);
	}

	public Collection<Market> all() {
		return markets.values();
	}

	private void indexAdd(Market market) {
		index.computeIfAbsent(market.dimension(), k -> new SpatialHash<>(INDEX_CELL)).add(market, market.center().getX(), market.center().getZ());
	}

	/**
	 * Markets of the dimension whose center is within {@code radius} (horizontal, inclusive) of {@code pos}, by id
	 * (C-2 MarketIndex: only nearby cells are looked at).
	 */
	public List<Market> within(ResourceKey<Level> dimension, BlockPos pos, double radius) {
		return within(dimension, pos.getX(), pos.getZ(), radius);
	}

	private List<Market> within(ResourceKey<Level> dimension, double x, double z, double radius) {
		SpatialHash<Market> hash = index.get(dimension);
		if (hash == null) return List.of();
		List<Market> list = new ArrayList<>(hash.within(x, z, radius));
		list.sort(Comparator.comparingLong(Market::id));
		return list;
	}

	/**
	 * Markets linked with {@code source} ({@link #linkedTo}) within {@code radius} by {@link #linkedDistance}, by id;
	 * includes {@code source} itself.
	 */
	public List<Market> linkedWithin(Market source, double radius) {
		List<Market> list = new ArrayList<>(within(source.dimension(), source.center(), radius));
		ResourceKey<Level> other = linkedDimension(source.dimension());
		if (other != null) {
			// Nether coordinates count ×8; look a little wider and filter with the exact distance.
			double scale = source.dimension().equals(Level.NETHER) ? 8 : 1.0 / 8;
			for (Market m : within(other, source.center().getX() * scale, source.center().getZ() * scale, radius * Math.min(scale, 1) + 8)) {
				if (linkedDistance(source, m) <= radius) list.add(m);
			}
			list.sort(Comparator.comparingLong(Market::id));
		}
		return list;
	}

	public List<Market> inDimension(ResourceKey<Level> dimension) {
		return markets.values().stream().filter(m -> m.dimension().equals(dimension)).toList();
	}

	/**
	 * Markets whose prices are linked with {@code dimension} (C-2): the same dimension, plus the Overworld for the Nether
	 * and the other way round when {@code distance.linkNetherToOverworld} is on. Distances between them: {@link #linkedDistance}.
	 */
	public List<Market> linkedTo(ResourceKey<Level> dimension) {
		ResourceKey<Level> other = linkedDimension(dimension);
		if (other == null) return inDimension(dimension);
		return markets.values().stream().filter(m -> m.dimension().equals(dimension) || m.dimension().equals(other)).toList();
	}

	/** The dimension linked with {@code dimension} (Nether ↔ Overworld), or {@code null}. */
	public static ResourceKey<Level> linkedDimension(ResourceKey<Level> dimension) {
		if (!TradeExpansionConfig.get().distance.linkNetherToOverworld) return null;
		if (dimension.equals(Level.OVERWORLD)) return Level.NETHER;
		if (dimension.equals(Level.NETHER)) return Level.OVERWORLD;
		return null;
	}

	/** Horizontal distance in Overworld blocks: Nether coordinates count ×8 (C-2, distance.linkNetherToOverworld). */
	public static double linkedDistance(Market a, Market b) {
		double sa = a.dimension().equals(Level.NETHER) ? 8 : 1;
		double sb = b.dimension().equals(Level.NETHER) ? 8 : 1;
		if (a.dimension().equals(b.dimension())) sa = sb = 1; // same dimension: plain distance (as before)
		return DistanceModel.horizontalDistance(a.center().getX() * sa, a.center().getZ() * sa, b.center().getX() * sb, b.center().getZ() * sb);
	}

	/**
	 * Finds or creates the market a stall at {@code pos} belongs to (C-1):
	 * the market with the nearest center within {@code mergeRadius} (ties: smaller id), otherwise a new one.
	 * Crafted stalls may found a new market only {@code minNewMarketDistance} away from every other market.
	 */
	public Assignment assignStall(ServerLevel level, BlockPos pos, MarketOrigin origin) {
		Preview preview = preview(level, pos, origin);
		if (preview.kind() == Preview.Kind.JOIN) {
			preview.market().stalls().add(pos.immutable());
			setDirty();
			return new Assignment(preview.market(), null, preview.nearestDistance(), false);
		}
		if (preview.kind() == Preview.Kind.REFUSED) {
			return new Assignment(null, preview.rejection(), preview.nearestDistance(), false, preview.reason());
		}
		Market market = createMarket(level, pos, origin, linkedTo(level.dimension()), null);
		double nearestDistance = preview.nearestDistance();
		market.stalls().add(pos.immutable());
		setDirty();
		return new Assignment(market, null, nearestDistance, true);
	}

	/** AD (v1.54): founds a settlement for the crafted stall at {@code pos}; the caller checked {@link #preview}. */
	public Market foundSettlement(ServerLevel level, BlockPos pos, Market.Settlement settlement) {
		Market market = createMarket(level, pos, MarketOrigin.CRAFTED, linkedTo(level.dimension()), settlement);
		market.stalls().add(pos.immutable());
		setDirty();
		return market;
	}

	/** AB-24 (v1.74): the market of an expedition's camp, whose stall is at {@code pos}; also where there are no other markets. */
	public Market foundCamp(ServerLevel level, BlockPos pos) {
		Market market = createMarket(level, pos, MarketOrigin.CAMP, List.of(), null);
		market.stalls().add(pos.immutable());
		setDirty();
		return market;
	}

	/**
	 * What placing a stall at {@code pos} would do, without changing anything (C-1): join the nearest market within
	 * {@code mergeRadius}, found a new one, or be refused (too close to a market, or {@code market.newMarketRequires}).
	 */
	public record Preview(Kind kind, Market market, double nearestDistance, Rejection rejection, Component reason) {
		public enum Kind { JOIN, NEW, REFUSED }
	}

	/** C-1 (v1.71): whether {@code dimension} has no markets ({@code market.excludedDimensions}). */
	public static boolean excluded(ResourceKey<Level> dimension) {
		return TradeExpansionConfig.get().market.excludedDimensions.contains(dimension.identifier().toString());
	}

	/** C-1 (v1.71): the refusal of a stall in a dimension without markets. */
	public static Component excludedReason() {
		return Component.translatable("message.ak_trade_expansion.stall_excluded_dimension");
	}

	public Preview preview(ServerLevel level, BlockPos pos, MarketOrigin origin) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		if (excluded(level.dimension()) || origin == MarketOrigin.CAMP) { // AB-24: a camp is not founded again by its stall
			return new Preview(Preview.Kind.REFUSED, null, Double.POSITIVE_INFINITY, Rejection.EXCLUDED_DIMENSION, excludedReason());
		}
		Market nearest = nearestWithin(level.dimension(), pos, Double.MAX_VALUE);
		double nearestDistance = nearest == null ? Double.POSITIVE_INFINITY : nearest.horizontalDistanceTo(pos);
		if (nearest != null && nearestDistance <= config.distance.mergeRadius) return new Preview(Preview.Kind.JOIN, nearest, nearestDistance, null, null);
		if (origin == MarketOrigin.CRAFTED && nearestDistance < config.distance.minNewMarketDistance) {
			Component reason = Component.translatable("message.ak_trade_expansion.stall_too_close",
					(int) nearestDistance, (int) config.distance.mergeRadius, (int) config.distance.minNewMarketDistance);
			return new Preview(Preview.Kind.REFUSED, null, nearestDistance, Rejection.TOO_CLOSE_TO_MARKET, reason);
		}
		if (origin == MarketOrigin.CRAFTED) {
			Component reason = SettlementRule.check(level, pos);
			if (reason != null) return new Preview(Preview.Kind.REFUSED, null, nearestDistance, Rejection.NOT_A_SETTLEMENT, reason);
		}
		return new Preview(Preview.Kind.NEW, null, nearestDistance, null, null);
	}

	/** Nearest market of the dimension within {@code radius} (horizontal), or {@code null}; never creates one (A-5). */
	public Market nearestWithin(ResourceKey<Level> dimension, BlockPos pos, double radius) {
		SpatialHash<Market> hash = index.get(dimension);
		return hash == null ? null : hash.nearest(pos.getX(), pos.getZ(), radius, Comparator.comparingLong(Market::id));
	}

	public void removeStall(ResourceKey<Level> dimension, BlockPos pos, long marketId) {
		Market market = markets.get(marketId);
		// The market itself is kept even without stalls (C-1).
		if (market != null && market.dimension().equals(dimension) && market.stalls().remove(pos)) {
			setDirty();
		}
	}

	private Market createMarket(ServerLevel level, BlockPos center, MarketOrigin origin, List<Market> sameDimension, Market.Settlement settlement) {
		Market market = new Market(nextId++, level.dimension(), center.immutable(), origin, MarketClock.now(level));
		market.setSettlement(settlement); // AD: before the goods are chosen (it lists fewer)
		MarketFactory.populate(level, market, sameDimension);
		markets.put(market.id(), market);
		indexAdd(market);
		routes.remove(market.dimension()); // C-5: a new market may sit at the end of a road
		SpecialtyPrices.invalidate(); // W-3: it may be nearer the origin of a specialty
		TradeExpansion.LOGGER.info("Created market #{} ({}, {}, level {}, {} goods) at {} in {}", market.id(), origin.getSerializedName(),
				market.profileId(), market.level(), market.goods().size(), center.toShortString(), level.dimension().identifier());
		return market;
	}

	/** Deletes a market (admin command). Stalls pointing at it get a new market on next use. */
	public boolean remove(long id) {
		Market market = markets.remove(id);
		if (market == null) return false;
		SpatialHash<Market> hash = index.get(market.dimension());
		if (hash != null) hash.remove(market);
		Map<RouteMath.Route, RailState> rails = railways.get(market.dimension());
		if (rails != null) rails.keySet().removeIf(r -> r.has(id)); // C-6
		routes.remove(market.dimension());
		SpecialtyPrices.invalidate(); // W-3
		setDirty();
		return true;
	}
}
