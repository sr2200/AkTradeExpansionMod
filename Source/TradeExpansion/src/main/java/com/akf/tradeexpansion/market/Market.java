package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DemandMath;
import com.akf.tradeexpansion.core.EventMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.MarketLevel;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.TrendMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.data.MarketProfiles;
import com.akf.tradeexpansion.data.RainGoods;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.development.FacilityBonuses;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.quest.Request;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * One market: a group of stalls sharing stock and prices (design C-1 / D-4 / F-1).
 * Goods are keyed by goods id ({@code ak_trade_expansion:bread}), not by item id.
 */
public final class Market {
	private static final Codec<GoodState> GOOD_STATE_CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.DOUBLE.fieldOf("price_factor").forGetter(GoodState::priceFactor),
			Codec.DOUBLE.fieldOf("pressure").forGetter(GoodState::pressure),
			Codec.DOUBLE.fieldOf("stock").forGetter(GoodState::stock),
			Codec.LONG.fieldOf("last_trade").forGetter(GoodState::lastTradeGameTime),
			Codec.DOUBLE.listOf().optionalFieldOf("history", List.of()).forGetter(GoodState::history),
			Codec.LONG.optionalFieldOf("last_sample_day", Long.MIN_VALUE).forGetter(GoodState::lastSampleDay)
	).apply(i, GoodState::new));

	/** Days of price history kept for the graph (A-4). */
	public static final int HISTORY_SIZE = 14;

	/** The NBT field stays "item" (schema 1 name) although it holds the goods id since schema 2. */
	private record GoodEntry(Identifier item, GoodState state) {
		static final Codec<GoodEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("item").forGetter(GoodEntry::item),
				GOOD_STATE_CODEC.fieldOf("state").forGetter(GoodEntry::state)
		).apply(i, GoodEntry::new));
	}

	/** K: one shortage; {@code sold} (v0.78, K-2) = units sold to it in its period. */
	private record Shortage(Identifier goods, double multiplier, int sold) {
		static final Codec<Shortage> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("goods").forGetter(Shortage::goods),
				Codec.DOUBLE.fieldOf("multiplier").forGetter(Shortage::multiplier),
				Codec.INT.optionalFieldOf("sold", 0).forGetter(Shortage::sold)
		).apply(i, Shortage::new));
	}

	/**
	 * Fields after the two full records: K-2 (v0.78) the village's vigor and how many shortages were fulfilled; v0.82 the
	 * last player visit (O-3) and the rain multiplier of the crops (U); v0.90 when the vigor last recovered (K-2); V the
	 * multipliers of B of the market events felt here; C-8 the station blocks (where the coach arrives); Z (v1.25) the
	 * named residents, the villagers that moved away while unloaded, residents on their way here, recent moves here and
	 * the free beds of the last level check; AB (v1.35) the finder and the adventure news; AB-11 (v1.40) the frontier; AB-12 the museum's exhibits.
	 */
	private record Growth(double vigor, int fulfilled, long lastVisit, double rainMultiplier, long vigorTime, List<EventEffect> events,
			List<BlockPos> stations, List<Resident> residents, List<UUID> departed, List<Resident> arrivals, List<Resident.Move> moves,
			int freeBeds, Optional<Discovery> discovery, List<Feat> feats, Optional<String> frontier, List<String> museum) {
		static final MapCodec<Growth> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
				Codec.DOUBLE.optionalFieldOf("vigor", DemandMath.VIGOR_MAX).forGetter(Growth::vigor),
				Codec.INT.optionalFieldOf("shortages_fulfilled", 0).forGetter(Growth::fulfilled),
				Codec.LONG.optionalFieldOf("last_visit", Long.MIN_VALUE).forGetter(Growth::lastVisit),
				Codec.DOUBLE.optionalFieldOf("rain_multiplier", 1.0).forGetter(Growth::rainMultiplier),
				Codec.LONG.optionalFieldOf("vigor_time", Long.MIN_VALUE).forGetter(Growth::vigorTime),
				EventEffect.CODEC.listOf().optionalFieldOf("event_multipliers", List.of()).forGetter(Growth::events),
				BlockPos.CODEC.listOf().optionalFieldOf("station_blocks", List.of()).forGetter(Growth::stations),
				Resident.CODEC.listOf().optionalFieldOf("residents", List.of()).forGetter(Growth::residents),
				UUIDUtil.CODEC.listOf().optionalFieldOf("departed", List.of()).forGetter(Growth::departed),
				Resident.CODEC.listOf().optionalFieldOf("arrivals", List.of()).forGetter(Growth::arrivals),
				Resident.Move.CODEC.listOf().optionalFieldOf("moves", List.of()).forGetter(Growth::moves),
				Codec.INT.optionalFieldOf("free_beds", -1).forGetter(Growth::freeBeds),
				Discovery.CODEC.optionalFieldOf("discovery").forGetter(Growth::discovery),
				Feat.CODEC.listOf().optionalFieldOf("feats", List.of()).forGetter(Growth::feats),
				Codec.STRING.optionalFieldOf("frontier").forGetter(Growth::frontier),
				Codec.STRING.listOf().optionalFieldOf("museum", List.of()).forGetter(Growth::museum)
		).apply(i, Growth::new));
	}

	/** AC-1 (v1.48): the sum of the villagers' levels per profession, counted at the last level check. */
	/**
	 * AC-4 (v1.51): the last cart trip of (or to) this market: the day, the other market, items sent there and brought back.
	 */
	public record Cart(long day, long partner, int sent, int received) {
		static final Codec<Cart> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("day").forGetter(Cart::day),
				Codec.LONG.fieldOf("partner").forGetter(Cart::partner),
				Codec.INT.optionalFieldOf("sent", 0).forGetter(Cart::sent),
				Codec.INT.optionalFieldOf("received", 0).forGetter(Cart::received)
		).apply(i, Cart::new));
	}

	/**
	 * AC-5 (v1.52): the village's current work goal: which, the site level it builds to, the day it was posted, the
	 * materials (by {@code Wanted.key()}) and copper given so far, and who helped (value of what they gave).
	 */
	public record Goal(Identifier id, int level, long posted, Map<String, Integer> given, long coins, List<Help> helpers) {
		static final Codec<Goal> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("id").forGetter(Goal::id),
				Codec.INT.optionalFieldOf("level", 1).forGetter(Goal::level),
				Codec.LONG.optionalFieldOf("posted", 0L).forGetter(Goal::posted),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("given", Map.of()).forGetter(Goal::given),
				Codec.LONG.optionalFieldOf("coins", 0L).forGetter(Goal::coins),
				Help.CODEC.listOf().optionalFieldOf("helpers", List.of()).forGetter(Goal::helpers)
		).apply(i, Goal::new));

		/** Whether anybody gave anything yet. */
		public boolean helped() {
			return coins > 0 || given.values().stream().anyMatch(n -> n > 0);
		}
	}

	/** AC-5: one helper of a work goal and the value (copper) of what they gave. */
	public record Help(UUID player, String name, double value) {
		static final Codec<Help> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("player").forGetter(Help::player),
				Codec.STRING.optionalFieldOf("name", "").forGetter(Help::name),
				Codec.DOUBLE.optionalFieldOf("value", 0.0).forGetter(Help::value)
		).apply(i, Help::new));
	}

	/**
	 * AD (v1.54): the market was founded with a settlement permit.
	 *
	 * @param founder who founded it
	 * @param name    their name then
	 * @param founded the day of the market clock
	 * @param rolled  the last day a settler could have come ({@link Long#MIN_VALUE} = none yet)
	 * @param grown   the day it became an ordinary market ({@link Long#MIN_VALUE} = still a settlement)
	 */
	public record Settlement(UUID founder, String name, long founded, long rolled, long grown) {
		static final Codec<Settlement> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("founder").forGetter(Settlement::founder),
				Codec.STRING.optionalFieldOf("name", "").forGetter(Settlement::name),
				Codec.LONG.optionalFieldOf("founded", 0L).forGetter(Settlement::founded),
				Codec.LONG.optionalFieldOf("rolled", Long.MIN_VALUE).forGetter(Settlement::rolled),
				Codec.LONG.optionalFieldOf("grown", Long.MIN_VALUE).forGetter(Settlement::grown)
		).apply(i, Settlement::new));

		public Settlement rolledOn(long day) {
			return new Settlement(founder, name, founded, day, grown);
		}

		public Settlement grownOn(long day) {
			return new Settlement(founder, name, founded, rolled, day);
		}

		public boolean hasGrown() {
			return grown != Long.MIN_VALUE;
		}
	}

	private record Village(Map<String, Integer> work, Map<String, Integer> skilled, int people, long cartDay, Optional<Cart> cart,
			Map<String, Integer> sites, Optional<Goal> goal, Optional<Settlement> settlement, Optional<AuctionLot> auction,
			long antiqueDay, int antiquesSold, long lastRelief) {
		static final MapCodec<Village> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("village_work", Map.of()).forGetter(Village::work),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("village_skilled", Map.of()).forGetter(Village::skilled),
				Codec.INT.optionalFieldOf("village_people", 0).forGetter(Village::people),
				Codec.LONG.optionalFieldOf("cart_day", Long.MIN_VALUE).forGetter(Village::cartDay),
				Cart.CODEC.optionalFieldOf("cart").forGetter(Village::cart),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("work_sites", Map.of()).forGetter(Village::sites),
				Goal.CODEC.optionalFieldOf("work_goal").forGetter(Village::goal),
				Settlement.CODEC.optionalFieldOf("settlement").forGetter(Village::settlement),
				AuctionLot.CODEC.optionalFieldOf("auction").forGetter(Village::auction),
				Codec.LONG.optionalFieldOf("antique_day", Long.MIN_VALUE).forGetter(Village::antiqueDay),
				Codec.INT.optionalFieldOf("antiques_sold", 0).forGetter(Village::antiquesSold),
				Codec.LONG.optionalFieldOf("last_relief", Long.MIN_VALUE).forGetter(Village::lastRelief)
		).apply(i, Village::new));
	}

	/**
	 * AB-4 (v1.35): the player who found the village (opened its stall first, founding the market).
	 *
	 * @param player the player
	 * @param name   their name then
	 * @param day    the day of the market clock
	 */
	public record Discovery(UUID player, String name, long day) {
		static final Codec<Discovery> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("player").forGetter(Discovery::player),
				Codec.STRING.fieldOf("name").forGetter(Discovery::name),
				Codec.LONG.fieldOf("day").forGetter(Discovery::day)
		).apply(i, Discovery::new));
	}

	/** V: the multiplier of B of one good from the market events, copied when the market is touched. */
	private record EventEffect(Identifier goods, double multiplier) {
		static final Codec<EventEffect> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("goods").forGetter(EventEffect::goods),
				Codec.DOUBLE.fieldOf("multiplier").forGetter(EventEffect::multiplier)
		).apply(i, EventEffect::new));
	}

	/** C-4: name and namer (founder of a crafted market, or whoever named it first). */
	private record Naming(Optional<String> name, Optional<UUID> namer) {
		static final Codec<Naming> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.optionalFieldOf("name").forGetter(Naming::name),
				UUIDUtil.CODEC.optionalFieldOf("namer").forGetter(Naming::namer)
		).apply(i, Naming::new));
	}

	/** D-4 (v0.27): a good taken off the shelves when the market shrank, kept with its state until the market grows again. */
	private record Shelved(Identifier goods, GoodState state, long since) {
		static final Codec<Shelved> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("goods").forGetter(Shelved::goods),
				GOOD_STATE_CODEC.fieldOf("state").forGetter(Shelved::state),
				Codec.LONG.fieldOf("since").forGetter(Shelved::since)
		).apply(i, Shelved::new));
	}

	/** M (Q39): one player's reputation points and the market-clock time they were last brought up to date. */
	public record Standing(UUID player, double points, long since) {
		static final Codec<Standing> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("player").forGetter(Standing::player),
				Codec.DOUBLE.fieldOf("points").forGetter(Standing::points),
				Codec.LONG.fieldOf("since").forGetter(Standing::since)
		).apply(i, Standing::new));
	}

	/** N (v0.36): development points one player brought to the market (donations, requests, trades), never decayed. */
	public record Contributor(UUID player, String name, double points) {
		static final Codec<Contributor> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("player").forGetter(Contributor::player),
				Codec.STRING.optionalFieldOf("name", "").forGetter(Contributor::name),
				Codec.DOUBLE.fieldOf("points").forGetter(Contributor::points)
		).apply(i, Contributor::new));
	}

	/** P (v0.46): a goods group in fashion (multiplier &gt; 1) or out of fashion (&lt; 1) at this market. */
	private record TrendEntry(Identifier group, double multiplier) {
		static final Codec<TrendEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("group").forGetter(TrendEntry::group),
				Codec.DOUBLE.fieldOf("multiplier").forGetter(TrendEntry::multiplier)
		).apply(i, TrendEntry::new));
	}

	/**
	 * Fields added after the 16-field limit of RecordCodecBuilder: shelved goods and today's specials (v0.27), reputation
	 * and the specials shown only to players with a good reputation (v0.29), development (v0.36), rival guilds and
	 * trends (v0.46), the number of rerolls (v0.77). This record is full (16 fields): add the next fields elsewhere.
	 */
	private record Assortment(List<Shelved> shelved, List<Identifier> specials, long specialDay, List<Standing> reputation,
			List<Identifier> bonusSpecials, double development, long developmentSince, List<Contributor> contributors,
			List<Facility> facilities, Map<Identifier, Map<String, Integer>> donations, List<BlockPos> markers, int measuredLevel,
			long rivalDay, List<TrendEntry> trends, long trendPeriod, int rerolls) {
		static final MapCodec<Assortment> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
				Shelved.CODEC.listOf().optionalFieldOf("shelved", List.of()).forGetter(Assortment::shelved),
				Identifier.CODEC.listOf().optionalFieldOf("specials", List.of()).forGetter(Assortment::specials),
				Codec.LONG.optionalFieldOf("special_day", Long.MIN_VALUE).forGetter(Assortment::specialDay),
				Standing.CODEC.listOf().optionalFieldOf("reputation", List.of()).forGetter(Assortment::reputation),
				Identifier.CODEC.listOf().optionalFieldOf("bonus_specials", List.of()).forGetter(Assortment::bonusSpecials),
				Codec.DOUBLE.optionalFieldOf("development", 0.0).forGetter(Assortment::development),
				Codec.LONG.optionalFieldOf("development_since", Long.MIN_VALUE).forGetter(Assortment::developmentSince),
				Contributor.CODEC.listOf().optionalFieldOf("contributors", List.of()).forGetter(Assortment::contributors),
				Facility.CODEC.listOf().optionalFieldOf("facilities", List.of()).forGetter(Assortment::facilities),
				Codec.unboundedMap(Identifier.CODEC, Codec.unboundedMap(Codec.STRING, Codec.INT))
						.optionalFieldOf("facility_donations", Map.of()).forGetter(Assortment::donations),
				BlockPos.CODEC.listOf().optionalFieldOf("markers", List.of()).forGetter(Assortment::markers),
				Codec.INT.optionalFieldOf("measured_level", 0).forGetter(Assortment::measuredLevel),
				Codec.LONG.optionalFieldOf("rival_day", Long.MIN_VALUE).forGetter(Assortment::rivalDay),
				TrendEntry.CODEC.listOf().optionalFieldOf("trends", List.of()).forGetter(Assortment::trends),
				Codec.LONG.optionalFieldOf("trend_period", Long.MIN_VALUE).forGetter(Assortment::trendPeriod),
				Codec.INT.optionalFieldOf("rerolls", 0).forGetter(Assortment::rerolls)
		).apply(i, Assortment::new));
	}

	private static final MapCodec<Market> MAIN_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Codec.LONG.fieldOf("id").forGetter(Market::id),
			Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Market::dimension),
			BlockPos.CODEC.fieldOf("center").forGetter(Market::center),
			MarketOrigin.CODEC.fieldOf("origin").forGetter(Market::origin),
			Identifier.CODEC.optionalFieldOf("profile").forGetter(m -> Optional.ofNullable(m.profileId)),
			Codec.intRange(MarketLevel.MIN_LEVEL, MarketLevel.MAX_LEVEL).optionalFieldOf("level", MarketLevel.MIN_LEVEL).forGetter(Market::level),
			Codec.LONG.optionalFieldOf("last_level_check", 0L).forGetter(Market::lastLevelCheckGameTime),
			BlockPos.CODEC.listOf().fieldOf("stalls").forGetter(m -> List.copyOf(m.stalls)),
			Codec.LONG.fieldOf("last_update").forGetter(Market::lastUpdateGameTime),
			GoodEntry.CODEC.listOf().fieldOf("goods").forGetter(Market::goodEntries),
			Request.CODEC.listOf().optionalFieldOf("requests", List.of()).forGetter(m -> List.copyOf(m.requests)),
			Codec.LONG.optionalFieldOf("last_request_refresh", Long.MIN_VALUE).forGetter(m -> m.lastRequestRefresh),
			Codec.INT.optionalFieldOf("next_request_id", 1).forGetter(m -> m.nextRequestId),
			Shortage.CODEC.listOf().optionalFieldOf("shortages", List.of()).forGetter(Market::shortageEntries),
			Codec.LONG.optionalFieldOf("shortage_period", Long.MIN_VALUE).forGetter(m -> m.shortagePeriod),
			Naming.CODEC.optionalFieldOf("naming", new Naming(Optional.empty(), Optional.empty()))
					.forGetter(m -> new Naming(Optional.ofNullable(m.name), Optional.ofNullable(m.namer)))
	).apply(i, Market::new));

	public static final Codec<Market> CODEC = Codec.mapPair(MAIN_CODEC, Codec.mapPair(Assortment.CODEC, Codec.mapPair(Growth.CODEC, Village.CODEC))).xmap(pair -> {
		Market m = pair.getFirst();
		Assortment a = pair.getSecond().getFirst();
		Growth growth = pair.getSecond().getSecond().getFirst();
		m.setVillageWork(pair.getSecond().getSecond().getSecond().work(), pair.getSecond().getSecond().getSecond().skilled());
		m.villagePeople = Math.max(0, pair.getSecond().getSecond().getSecond().people());
		m.cartDay = pair.getSecond().getSecond().getSecond().cartDay();
		m.cart = pair.getSecond().getSecond().getSecond().cart().orElse(null);
		pair.getSecond().getSecond().getSecond().sites().forEach((k, v) -> {
			Identifier site = Identifier.tryParse(k);
			if (site != null && v > 0) m.workSites.put(site, v);
		});
		m.goal = pair.getSecond().getSecond().getSecond().goal().orElse(null);
		m.settlement = pair.getSecond().getSecond().getSecond().settlement().orElse(null);
		m.auction = pair.getSecond().getSecond().getSecond().auction().orElse(null);
		m.antiqueDay = pair.getSecond().getSecond().getSecond().antiqueDay();
		m.antiquesSold = Math.max(0, pair.getSecond().getSecond().getSecond().antiquesSold());
		m.lastRelief = pair.getSecond().getSecond().getSecond().lastRelief();
		m.vigor = Math.clamp(growth.vigor(), 0, DemandMath.VIGOR_MAX);
		m.shortagesFulfilled = Math.max(0, growth.fulfilled());
		m.lastVisit = growth.lastVisit();
		m.vigorTime = growth.vigorTime();
		m.rainMultiplier = growth.rainMultiplier() > 0 ? growth.rainMultiplier() : 1.0;
		growth.events().forEach(e -> {
			if (e.multiplier() > 0) m.eventMultipliers.put(e.goods(), e.multiplier());
		});
		growth.stations().forEach(p -> m.stationBlocks.add(p.immutable()));
		m.residents.addAll(growth.residents());
		m.departed.addAll(growth.departed());
		m.arrivals.addAll(growth.arrivals());
		m.moves.addAll(growth.moves());
		m.freeBeds = growth.freeBeds();
		m.discovery = growth.discovery().orElse(null);
		m.feats.addAll(growth.feats());
		m.frontier = growth.frontier().orElse(null);
		m.museum.addAll(growth.museum());
		a.shelved().forEach(sh -> m.shelved.put(sh.goods(), sh));
		m.specials.addAll(a.specials());
		m.specialDay = a.specialDay();
		a.reputation().forEach(st -> m.reputation.put(st.player(), st));
		m.bonusSpecials.addAll(a.bonusSpecials());
		m.development = a.development();
		m.developmentSince = a.developmentSince();
		a.contributors().forEach(c -> m.contributors.put(c.player(), c));
		a.facilities().forEach(f -> m.facilities.put(f.id(), f));
		a.donations().forEach((id, counts) -> m.donations.put(id, new LinkedHashMap<>(counts)));
		a.markers().forEach(p -> m.markers.add(p.immutable()));
		m.measuredLevel = a.measuredLevel() > 0 ? a.measuredLevel() : m.level; // markets saved before v0.38: no bonus yet
		m.rivalDay = a.rivalDay();
		a.trends().forEach(t -> m.trends.put(t.group(), t.multiplier()));
		m.trendPeriod = a.trendPeriod();
		m.rerolls = Math.max(0, a.rerolls());
		return m;
	}, m -> Pair.of(m, Pair.of(new Assortment(List.copyOf(m.shelved.values()), List.copyOf(m.specials), m.specialDay,
			List.copyOf(m.reputation.values()), List.copyOf(m.bonusSpecials), m.development, m.developmentSince,
			List.copyOf(m.contributors.values()), List.copyOf(m.facilities.values()), Map.copyOf(m.donations), List.copyOf(m.markers),
			m.measuredLevel, m.rivalDay, m.trendEntries(), m.trendPeriod, m.rerolls), Pair.of(new Growth(m.vigor, m.shortagesFulfilled, m.lastVisit, m.rainMultiplier, m.vigorTime, m.eventEntries(), List.copyOf(m.stationBlocks), List.copyOf(m.residents), List.copyOf(m.departed), List.copyOf(m.arrivals), List.copyOf(m.moves), m.freeBeds, Optional.ofNullable(m.discovery), List.copyOf(m.feats), Optional.ofNullable(m.frontier), List.copyOf(m.museum)),
			new Village(Map.copyOf(m.villageWork), Map.copyOf(m.villageSkilled), m.villagePeople, m.cartDay, Optional.ofNullable(m.cart),
			m.siteEntries(), Optional.ofNullable(m.goal), Optional.ofNullable(m.settlement), Optional.ofNullable(m.auction), m.antiqueDay, m.antiquesSold, m.lastRelief))))).codec();

	private final long id;
	private final ResourceKey<Level> dimension;
	private final BlockPos center;
	private final MarketOrigin origin;
	private Identifier profileId;
	private int level;
	private long lastLevelCheckGameTime;
	private final Set<BlockPos> stalls;
	private long lastUpdateGameTime;
	/** Insertion order = display order. */
	private final Map<Identifier, GoodState> goods;
	/** J: open delivery requests. */
	private final List<Request> requests = new ArrayList<>();
	private long lastRequestRefresh;
	private int nextRequestId;
	/** K: current shortages (goods id → base price multiplier) and the period they belong to. */
	private final Map<Identifier, Double> shortages = new LinkedHashMap<>();
	private long shortagePeriod;
	/** K-2 (v0.78): units sold to each current shortage in its period, the village's vigor and the shortages fulfilled. */
	private final Map<Identifier, Integer> shortageSold = new LinkedHashMap<>();
	private double vigor = DemandMath.VIGOR_MAX;
	private int shortagesFulfilled;
	/** K-2 (v0.90): market-clock time the vigor's recovery was last applied; {@link Long#MIN_VALUE} = not yet. */
	private long vigorTime = Long.MIN_VALUE;
	/** O-3 (v0.82): market-clock time a player last opened the screen of / traded with this market. */
	private long lastVisit = Long.MIN_VALUE;
	/** U (v0.82): multiplier of B of the rain goods, copied from the world's weather when the market is touched (1 = none). */
	private double rainMultiplier = 1.0;
	/** V: multipliers of B from the market events (goods id → multiplier), copied from the registry when touched. */
	private final Map<Identifier, Double> eventMultipliers = new LinkedHashMap<>();
	/** C-8: station blocks of this market (where the coach arrives), in the order they were placed. */
	private final java.util.LinkedHashSet<BlockPos> stationBlocks = new java.util.LinkedHashSet<>();
	/** Z-1 (v1.25): named villagers living here, oldest first. */
	private final List<Resident> residents = new ArrayList<>();
	/** Z-2: villagers that moved away while not loaded (removed when they are loaded), residents on their way here, recent moves here. */
	private final List<UUID> departed = new ArrayList<>();
	private final List<Resident> arrivals = new ArrayList<>();
	private final List<Resident.Move> moves = new ArrayList<>();
	/** Z-2: beds minus villagers at the last level check, -1 = not measured yet. */
	private int freeBeds = -1;
	/** AB-4 (v1.35): who found the village ({@code null} = nobody: crafted, or founded before v1.35). */
	private Discovery discovery;
	/** AB-11 (v1.40): the dangerous structure near the market ("" when none, null when not looked for yet). */
	private String frontier;
	/** AC-1: profession → sum of levels of its villagers (last level check). */
	private final Map<String, Integer> villageWork = new java.util.TreeMap<>();
	/** AC-2: profession → its villagers of level 4 or 5 (last level check). */
	private final Map<String, Integer> villageSkilled = new java.util.TreeMap<>();
	/** AC-3: all villagers around the market, jobless ones too (last level check). */
	private int villagePeople;
	/** AD (v1.54): founded with a permit, or {@code null}. */
	private Settlement settlement;
	/** AE (v1.59): the lot up for auction (or its result, for a few days), or {@code null}. */
	private AuctionLot auction;
	/** AC-4: the last day the carts ran (or were made up for). */
	private long cartDay = Long.MIN_VALUE;
	/** AC-4: the last cart trip, or null. */
	private Cart cart;
	/** AB-21 (v1.65): the last day the appraiser bought antiques, and how many that day. */
	private long antiqueDay = Long.MIN_VALUE;
	private int antiquesSold;
	/** AB-7 (v1.89): market-clock time somebody last delivered relief here; {@link Long#MIN_VALUE} = never. */
	private long lastRelief = Long.MIN_VALUE;
	/** AC-5: work site → its level. */
	private final Map<Identifier, Integer> workSites = new LinkedHashMap<>();
	/** AC-5: the current work goal, or null. */
	private Goal goal;
	/** AB-12 (v1.40): the item ids shown in the market's museum, in the order they were donated. */
	private final List<String> museum = new ArrayList<>();
	/** AB-5: recent feats of players for this market, oldest first. */
	private final List<Feat> feats = new ArrayList<>();
	/** C-4: custom name ({@code null} = automatic) and the player allowed to change it. */
	private String name;
	private UUID namer;
	/** D-4: goods taken off when the level went down, in the order they were taken off. */
	private final Map<Identifier, Shelved> shelved = new LinkedHashMap<>();
	/** D-5: today's specials (goods outside the profile, kept for one in-game day) and the day they belong to. */
	private final Set<Identifier> specials = new LinkedHashSet<>();
	private long specialDay = Long.MIN_VALUE;
	/** D-5 / M: the part of {@link #specials} shown only to players with a good reputation. */
	private final Set<Identifier> bonusSpecials = new LinkedHashSet<>();
	/** M (Q39): reputation of each player with this market (decay applied lazily, see {@code Reputation}). */
	private final Map<UUID, Standing> reputation = new LinkedHashMap<>();
	/** N (v0.36): development points (decay applied lazily when development.halfLifeDays > 0) and who brought them. */
	private double development;
	private long developmentSince = Long.MIN_VALUE;
	private final Map<UUID, Contributor> contributors = new LinkedHashMap<>();
	/** N-4 (v0.38): facilities under construction, completed or destroyed, by facility id. */
	private final Map<Identifier, Facility> facilities = new LinkedHashMap<>();
	/** N-2: materials donated per facility id and wanted key (item id or #tag), reset when the facility is completed. */
	private final Map<Identifier, Map<String, Integer>> donations = new LinkedHashMap<>();
	/** N-5: building site stakes placed near the market, oldest first. */
	private final List<BlockPos> markers = new ArrayList<>();
	/** D-4 / N-3: the level measured from beds and villagers, before the facility bonus. */
	private int measuredLevel = MarketLevel.MIN_LEVEL;
	/** O-4 (v0.46): the last market-clock day whose rival pushes this market has received. */
	private long rivalDay = Long.MIN_VALUE;
	/** P (v0.46): goods groups in / out of fashion (group id → multiplier of B) and the period they belong to. */
	private final Map<Identifier, Double> trends = new LinkedHashMap<>();
	private long trendPeriod = Long.MIN_VALUE;
	/** D-1 (v0.77): how many times {@code market reroll} drew the goods again; mixed into the draw so each reroll differs. */
	private int rerolls;

	private Market(long id, ResourceKey<Level> dimension, BlockPos center, MarketOrigin origin, Optional<Identifier> profileId,
			int level, long lastLevelCheckGameTime, List<BlockPos> stalls, long lastUpdateGameTime, List<GoodEntry> goods,
			List<Request> requests, long lastRequestRefresh, int nextRequestId, List<Shortage> shortages, long shortagePeriod,
			Naming naming) {
		this.id = id;
		this.dimension = dimension;
		this.center = center;
		this.origin = origin;
		this.profileId = profileId.orElse(null);
		this.level = level;
		this.lastLevelCheckGameTime = lastLevelCheckGameTime;
		this.stalls = new HashSet<>(stalls);
		this.lastUpdateGameTime = lastUpdateGameTime;
		this.goods = new LinkedHashMap<>();
		goods.forEach(e -> this.goods.put(e.item(), e.state()));
		this.requests.addAll(requests);
		this.lastRequestRefresh = lastRequestRefresh;
		this.nextRequestId = nextRequestId;
		shortages.forEach(sh -> {
			this.shortages.put(sh.goods(), sh.multiplier());
			if (sh.sold() > 0) this.shortageSold.put(sh.goods(), sh.sold());
		});
		this.shortagePeriod = shortagePeriod;
		this.name = naming.name().orElse(null);
		this.namer = naming.namer().orElse(null);
	}

	public Market(long id, ResourceKey<Level> dimension, BlockPos center, MarketOrigin origin, long gameTime) {
		this(id, dimension, center, origin, Optional.empty(), MarketLevel.MIN_LEVEL, gameTime, List.of(), gameTime, List.of(),
				List.of(), Long.MIN_VALUE, 1, List.of(), Long.MIN_VALUE, new Naming(Optional.empty(), Optional.empty()));
	}

	private List<Shortage> shortageEntries() {
		List<Shortage> list = new ArrayList<>();
		shortages.forEach((goodsId, m) -> list.add(new Shortage(goodsId, m, shortageSold.getOrDefault(goodsId, 0))));
		return list;
	}

	/** Z-1: named residents, oldest first (mutable; callers mark the registry dirty). */
	public List<Resident> residents() {
		return residents;
	}

	/** Z-2: entities of residents that moved away while not loaded (mutable). */
	public List<UUID> departed() {
		return departed;
	}

	/** Z-2: residents on their way here, shown when the market is loaded (mutable). */
	public List<Resident> arrivals() {
		return arrivals;
	}

	/** AB-4: who found the village, or {@code null}. */
	public Discovery discovery() {
		return discovery;
	}

	/** AB-11 (v1.40): the id of the dangerous structure near the market, "" when none, {@code null} when not looked for yet. */
	/** AC-1 (v1.48): profession → the sum of its villagers' levels, as of the last level check. */
	public Map<String, Integer> villageWork() {
		return villageWork;
	}

	/** AC-2 (v1.48): profession → its expert and master villagers, as of the last level check. */
	public Map<String, Integer> villageSkilled() {
		return villageSkilled;
	}

	/** AC-3 (v1.50): all villagers around the market (jobless and nitwits too), as of the last level check. */
	/** AD (v1.54): how it was founded with a permit (kept after it became an ordinary market), or {@code null}. */
	public Settlement settlement() {
		return settlement;
	}

	public void setSettlement(Settlement settlement) {
		this.settlement = settlement;
	}

	/** AE (v1.59): the lot up for auction (or its result, for a few days), or {@code null}. */
	public AuctionLot auction() {
		return auction;
	}

	public void setAuction(AuctionLot auction) {
		this.auction = auction;
	}

	/** AD: still a settlement (few goods, level 1) and not an ordinary market yet. */
	public boolean isSettlement() {
		return settlement != null && !settlement.hasGrown();
	}

	/** AB-24 (v1.74): the camp of an expedition: trade only, none of what a village does. */
	public boolean isCamp() {
		return origin == MarketOrigin.CAMP;
	}

	public int villagePeople() {
		return villagePeople;
	}

	public void setVillagePeople(int people) {
		villagePeople = Math.max(0, people);
	}

	/** AB-21 (v1.65): antiques the appraiser bought on {@code day}. */
	public int antiquesSold(long day) {
		return antiqueDay == day ? antiquesSold : 0;
	}

	public void addAntiquesSold(long day, int count) {
		antiquesSold = antiquesSold(day) + count;
		antiqueDay = day;
	}

	/** AC-4 (v1.51): the last day the carts ran. */
	public long cartDay() {
		return cartDay;
	}

	public void setCartDay(long day) {
		cartDay = day;
	}

	/** AC-4: the last cart trip of (or to) this market, or null. */
	public Cart cart() {
		return cart;
	}

	public void setCart(Cart cart) {
		this.cart = cart;
	}

	/** AC-5 (v1.52): work site (work goal id) → its level. */
	public Map<Identifier, Integer> workSites() {
		return workSites;
	}

	private Map<String, Integer> siteEntries() {
		Map<String, Integer> map = new LinkedHashMap<>();
		workSites.forEach((k, v) -> map.put(k.toString(), v));
		return map;
	}

	/** AC-5: the current work goal, or null. */
	public Goal goal() {
		return goal;
	}

	public void setGoal(Goal goal) {
		this.goal = goal;
	}

	public void setVillageWork(Map<String, Integer> work, Map<String, Integer> skilled) {
		villageWork.clear();
		work.forEach((k, v) -> {
			if (v > 0) villageWork.put(k, v);
		});
		villageSkilled.clear();
		skilled.forEach((k, v) -> {
			if (v > 0) villageSkilled.put(k, v);
		});
	}

	public String frontier() {
		return frontier;
	}

	/** AB-11: whether this is a frontier market (a dangerous structure near it). */
	public boolean isFrontier() {
		return frontier != null && !frontier.isEmpty();
	}

	public void setFrontier(String frontier) {
		this.frontier = frontier;
	}

	/** AB-12 (v1.40): the item ids shown in the museum (mutable). */
	public List<String> museum() {
		return museum;
	}

	public void setDiscovery(Discovery discovery) {
		this.discovery = discovery;
	}

	/** AB-5: recent feats of players for this market, oldest first (mutable). */
	public List<Feat> feats() {
		return feats;
	}

	/** Z-2: recent moves to this market, oldest first (mutable). */
	public List<Resident.Move> moves() {
		return moves;
	}

	/** Z-2: beds minus villagers at the last level check, -1 = not measured yet. */
	public int freeBeds() {
		return freeBeds;
	}

	public void setFreeBeds(int freeBeds) {
		this.freeBeds = freeBeds;
	}

	/** J: open requests (mutable; callers mark the registry dirty). */
	public List<Request> requests() {
		return requests;
	}

	public long lastRequestRefresh() {
		return lastRequestRefresh;
	}

	public void setLastRequestRefresh(long gameTime) {
		this.lastRequestRefresh = gameTime;
	}

	public int takeRequestId() {
		return nextRequestId++;
	}

	/** K: shortages (goods id → multiplier of B). */
	public Map<Identifier, Double> shortages() {
		return shortages;
	}

	public long shortagePeriod() {
		return shortagePeriod;
	}

	public void setShortagePeriod(long period) {
		this.shortagePeriod = period;
	}

	/** K-2: units sold to each current shortage (mutable; cleared with the shortages). */
	public Map<Identifier, Integer> shortageSold() {
		return shortageSold;
	}

	/** Removes every shortage and what was sold to them. */
	public void clearShortages() {
		shortages.clear();
		shortageSold.clear();
	}

	/** K-2: the village's vigor (0〜100). */
	public double vigor() {
		return vigor;
	}

	public void setVigor(double vigor) {
		this.vigor = vigor;
	}

	/** K-2 (v0.90): when the vigor's recovery was last applied ({@link Long#MIN_VALUE} = not yet). */
	public long vigorTime() {
		return vigorTime;
	}

	public void setVigorTime(long time) {
		this.vigorTime = time;
	}

	/** AB-7 (v1.89): when somebody last delivered relief here ({@link Long#MIN_VALUE} = never). */
	public long lastRelief() {
		return lastRelief;
	}

	public void setLastRelief(long time) {
		this.lastRelief = time;
	}

	/** K-2: shortages fulfilled at this market so far. */
	public int shortagesFulfilled() {
		return shortagesFulfilled;
	}

	public void setShortagesFulfilled(int count) {
		this.shortagesFulfilled = count;
	}

	private List<TrendEntry> trendEntries() {
		List<TrendEntry> list = new ArrayList<>();
		trends.forEach((group, m) -> list.add(new TrendEntry(group, m)));
		return list;
	}

	/** O-4: last day of rival pushes received. */
	/** O-3 (v0.82): when a player last visited (opened the screen, traded); {@link Long#MIN_VALUE} = never. */
	public long lastVisit() {
		return lastVisit;
	}

	public void setLastVisit(long time) {
		this.lastVisit = time;
	}

	/** U (v0.82): multiplier of B of the rain goods (1 = no effect). */
	public double rainMultiplier() {
		return rainMultiplier;
	}

	public void setRainMultiplier(double multiplier) {
		this.rainMultiplier = multiplier;
	}

	/** U: the rain multiplier that applies to one good (1 for goods that are not rain goods, specials and auto_add goods). */
	public double rainMultiplierFor(Identifier goodsId) {
		if (rainMultiplier == 1.0 || specials.contains(goodsId) || !RainGoods.contains(goodsId)) return 1.0;
		return rainMultiplier;
	}

	/** V: multipliers of B from the market events (goods id → multiplier; missing = 1). */
	/** C-8: station blocks of this market, oldest first (change through the registry's station methods). */
	public java.util.Set<BlockPos> stationBlocks() {
		return stationBlocks;
	}

	public Map<Identifier, Double> eventMultipliers() {
		return eventMultipliers;
	}

	/** V: the event multiplier of one good (1 for none). */
	public double eventMultiplierFor(Identifier goodsId) {
		return eventMultipliers.getOrDefault(goodsId, 1.0);
	}

	/** v1.87: one running event's multiplier of one good and the market-clock time it ends. */
	public record EventSpan(Identifier goods, double multiplier, long end) {
	}

	// v1.87: when what moves the prices today ends (market clock). Not saved: every MarketUpkeep.touch sets them.
	private long shortageEnd = Long.MAX_VALUE;
	private long trendEnd = Long.MAX_VALUE;
	private List<EventSpan> eventSpans = List.of();

	public void setShortageEnd(long time) {
		shortageEnd = time;
	}

	/** The game time the running trends end at. */
	public long trendEnd() {
		return trendEnd;
	}

	public void setTrendEnd(long time) {
		trendEnd = time;
	}

	public void setEventSpans(List<EventSpan> spans) {
		eventSpans = List.copyOf(spans);
	}

	private List<EventEffect> eventEntries() {
		List<EventEffect> list = new ArrayList<>();
		eventMultipliers.forEach((goodsId, m) -> list.add(new EventEffect(goodsId, m)));
		return list;
	}

	public long rivalDay() {
		return rivalDay;
	}

	public void setRivalDay(long day) {
		this.rivalDay = day;
	}

	/** P: trends (goods group id → multiplier of B), in fashion first (mutable). */
	public Map<Identifier, Double> trends() {
		return trends;
	}

	public long trendPeriod() {
		return trendPeriod;
	}

	public void setTrendPeriod(long period) {
		this.trendPeriod = period;
	}

	/** D-1 (v0.77): the number of {@code market reroll}s (0 = the goods drawn when the market was created). */
	public int rerolls() {
		return rerolls;
	}

	public void addReroll() {
		rerolls++;
	}

	/** P: product of the trend multipliers of every group the good is in; 1 for specials and auto_add goods. */
	/**
	 * v0.51 theater: a trend in fashion raises B by {@code theaterTrendMultiplier} times its bonus, one out of fashion
	 * lowers it by only 1 / that of its loss.
	 */
	public static double theater(double m, Market market) {
		if (market == null || !market.hasFacility(FacilityKind.THEATER)) return m;
		return TrendMath.theater(m, FacilityEffects.raise(market, FacilityKind.THEATER, 0,
				TradeExpansionConfig.get().development.theaterTrendMultiplier)); // N-11: stronger with its level
	}

	public double trendMultiplier(Identifier goodsId) {
		if (trends.isEmpty() || specials.contains(goodsId)) return 1.0;
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (def == null || def.autoAdd().isPresent()) return 1.0;
		double m = 1.0;
		for (Identifier group : GoodsGroups.groupsOf(goodsId)) m *= theater(trends.getOrDefault(group, 1.0), this);
		return m;
	}

	private List<GoodEntry> goodEntries() {
		List<GoodEntry> list = new ArrayList<>(goods.size());
		goods.forEach((goodsId, state) -> list.add(new GoodEntry(goodsId, state)));
		return list;
	}

	/** C-4: custom name, or {@code null} for the automatic one (see {@link MarketNames}). */
	public String name() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public UUID namer() {
		return namer;
	}

	public void setNamer(UUID namer) {
		this.namer = namer;
	}

	public long id() {
		return id;
	}

	public ResourceKey<Level> dimension() {
		return dimension;
	}

	public BlockPos center() {
		return center;
	}

	public MarketOrigin origin() {
		return origin;
	}

	/** The market profile (D-1 step 2), or {@code null} for markets created before stage 7. */
	public Identifier profileId() {
		return profileId;
	}

	public void setProfileId(Identifier profileId) {
		this.profileId = profileId;
	}

	/** Market level 1..5 (D-4): the measured size; it goes down too since v0.27 (Q21). */
	public int level() {
		return level;
	}

	public void setLevel(int level) {
		this.level = level;
	}

	public long lastLevelCheckGameTime() {
		return lastLevelCheckGameTime;
	}

	public void setLastLevelCheckGameTime(long gameTime) {
		this.lastLevelCheckGameTime = gameTime;
	}

	public Set<BlockPos> stalls() {
		return stalls;
	}

	public long lastUpdateGameTime() {
		return lastUpdateGameTime;
	}

	/** Every good this market deals in, including ones whose definition was removed (F-1: callers hide those via {@link #params} == null). */
	public Map<Identifier, GoodState> goods() {
		return goods;
	}

	public GoodState good(Identifier goodsId) {
		return goods.get(goodsId);
	}

	public void addGood(Identifier goodsId, GoodState state) {
		goods.put(goodsId, state);
	}

	/** Goods counted in N (D-4): not auto_add (e.g. the emerald coin) and not today's specials, in display order. */
	public List<Identifier> regularGoods() {
		List<Identifier> list = new ArrayList<>();
		for (Identifier goodsId : goods.keySet()) {
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (specials.contains(goodsId) || def != null && def.autoAdd().isPresent()) continue;
			list.add(goodsId);
		}
		return list;
	}

	/** D-4: takes a good off the shelves, keeping its state (the market must be refreshed to now). */
	public void shelve(Identifier goodsId) {
		GoodState state = goods.remove(goodsId);
		if (state == null) return;
		shortages.remove(goodsId);
		shortageSold.remove(goodsId);
		shelved.put(goodsId, new Shelved(goodsId, state, lastUpdateGameTime));
	}

	/** Shelved goods, most recently shelved last. */
	public List<Identifier> shelvedGoods() {
		return List.copyOf(shelved.keySet());
	}

	/** D-4: puts a shelved good back; its stock and pressure recover for the time it was away (B-3). */
	public void unshelve(Identifier goodsId) {
		Shelved entry = shelved.remove(goodsId);
		if (entry == null || goods.containsKey(goodsId)) return;
		goods.put(goodsId, entry.state());
		GoodParams p = params(goodsId);
		double days = (lastUpdateGameTime - entry.since()) / (double) PriceModel.TICKS_PER_DAY;
		if (p != null) PriceModel.recover(p, entry.state(), days, TradeExpansionConfig.get().recovery.restockMultiplier);
	}

	/** Drops every shelved good ({@code market reroll}). */
	public void clearShelved() {
		shelved.clear();
	}

	/** D-5: today's specials (mutable). */
	public Set<Identifier> specials() {
		return specials;
	}

	public boolean isSpecial(Identifier goodsId) {
		return specials.contains(goodsId);
	}

	public long specialDay() {
		return specialDay;
	}

	public void setSpecialDay(long day) {
		this.specialDay = day;
	}

	/** Removes a good (today's special at the end of its day). */
	public void removeGood(Identifier goodsId) {
		goods.remove(goodsId);
		shortages.remove(goodsId);
		shortageSold.remove(goodsId);
		specials.remove(goodsId);
		bonusSpecials.remove(goodsId);
	}

	/** D-5 / M: specials shown only to players with a good reputation (a subset of {@link #specials()}, mutable). */
	public Set<Identifier> bonusSpecials() {
		return bonusSpecials;
	}

	/** M: stored standing of a player, or {@code null}. */
	public Standing standing(UUID player) {
		return reputation.get(player);
	}

	public void setStanding(Standing standing) {
		reputation.put(standing.player(), standing);
	}

	/** N: stored development points (use {@code Development.points} for the value with decay applied). */
	public double development() {
		return development;
	}

	public long developmentSince() {
		return developmentSince;
	}

	public void setDevelopment(double points, long since) {
		this.development = Math.max(0, points);
		this.developmentSince = since;
	}

	/** N-4: facilities by id (mutable; callers mark the registry dirty). */
	public Map<Identifier, Facility> facilities() {
		return facilities;
	}

	/** N-4: a completed facility of this kind (its effect is on). */
	public boolean hasFacility(FacilityKind kind) {
		for (Facility f : facilities.values()) {
			if (f.kind() == kind && f.complete()) return true;
		}
		return false;
	}

	public int completedFacilities() {
		return (int) facilities.values().stream().filter(Facility::complete).count();
	}

	/** N-2: donated counts of one facility (mutable). */
	public Map<String, Integer> donations(Identifier facility) {
		return donations.computeIfAbsent(facility, k -> new LinkedHashMap<>());
	}

	public void clearDonations(Identifier facility) {
		donations.remove(facility);
	}

	/** N-5: building site stakes (mutable). */
	public List<BlockPos> markers() {
		return markers;
	}

	/** D-4: the level from beds and villagers alone; {@link #level()} adds the facility bonus (N-3). */
	public int measuredLevel() {
		return measuredLevel;
	}

	public void setMeasuredLevel(int measuredLevel) {
		this.measuredLevel = measuredLevel;
	}

	/** N: contributors in the order they first contributed. */
	public Map<UUID, Contributor> contributors() {
		return contributors;
	}

	/** Schema 1 → 2: goods were keyed by item id; the built-in goods ids share the item's path. */
	void remapGoods(UnaryOperator<Identifier> mapping) {
		Map<Identifier, GoodState> old = new LinkedHashMap<>(goods);
		goods.clear();
		old.forEach((key, state) -> goods.put(mapping.apply(key), state));
	}

	/** Effective params of one good, or {@code null} if it has no definition any more. */
	public GoodParams params(Identifier goodsId) {
		return params(goodsId, shortages.getOrDefault(goodsId, 1.0) // K: shortage raises B
				* trendMultiplier(goodsId) // P: trends
				* rainMultiplierFor(goodsId) // U (v0.82): a rainy spell makes the crops cheaper
				* eventMultiplierFor(goodsId)); // V: market events
	}

	/**
	 * v1.87: {@link #params(Identifier)} at the later market-clock time {@code time}, as far as it is known now: the shortage,
	 * the trends and the market events that end before then no longer count (what comes after them is not known). The rain has
	 * no known end and counts as now.
	 */
	public GoodParams paramsAt(Identifier goodsId, long time) {
		return paramsAt(goodsId, time, 0);
	}

	/** v1.88: also with {@code coming} units sold here before then: a shortage they fulfill (K-2) no longer counts. */
	public GoodParams paramsAt(Identifier goodsId, long time, int coming) {
		int fulfill = TradeExpansionConfig.get().demand.fulfillCount;
		boolean fulfilled = coming > 0 && fulfill > 0 && shortageSold.getOrDefault(goodsId, 0) + coming >= fulfill;
		double events = rainMultiplierFor(goodsId);
		if (time < shortageEnd && !fulfilled) events *= shortages.getOrDefault(goodsId, 1.0);
		if (time < trendEnd) events *= trendMultiplier(goodsId);
		for (EventSpan e : eventSpans) if (e.goods().equals(goodsId) && time < e.end()) events *= e.multiplier();
		return params(goodsId, events);
	}

	/** {@code events}: what happens at the market now (shortage, trends, rain, market events), multiplied. */
	private GoodParams params(Identifier goodsId, double events) {
		GoodState state = goods.get(goodsId);
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (state == null || def == null) return null;
		if (specials.contains(goodsId)) events *= specialPriceMultiplier(); // D-5
		// V-4: what happens at the market moves B by ×0.4..×2.5 at most, on top of the profile's multiplier
		double multiplier = profileMultiplier(goodsId, def) * EventMath.clampCombined(events)
				* SpecialtyPrices.multiplier(this, goodsId) // W-3: a specialty far from its origin
				* Frontier.multiplier(this, def) // AB-11 (v1.40): supplies at a frontier market
				* HaulDemand.multiplier(this, goodsId) // AB-16 (v1.47): what adventurers bring back
				* VillageWork.priceMultiplier(this, goodsId); // AC-2 (v1.48): what the villagers make is cheaper
		GoodParams params = SpecialtyPrices.apply(this, goodsId, def.params(state.priceFactor(), multiplier, TradeExpansionConfig.get()));
		double shopping = VillageWork.shoppingPerDay(this, goodsId); // AC-3 (v1.50): what the villagers buy every day
		if (shopping > 0) {
			double rise = VillageWork.shoppingPriceMultiplier(shopping, params.halfLifeDays(), params.elasticity());
			if (rise != 1.0) params = SpecialtyPrices.apply(this, goodsId, def.params(state.priceFactor(), multiplier * rise, TradeExpansionConfig.get()));
		}
		if (hasFacility(FacilityKind.WAREHOUSE)) params = warehouse(params);
		if (hasFacility(FacilityKind.CLOCK_TOWER)) params = clockTower(params);
		double work = VillageWork.restockMultiplier(this, goodsId); // AC-1 (v1.48): what the villagers make
		if (work != 1.0) params = new GoodParams(params.basePrice(), params.elasticity(), params.spread(), params.targetStock(), params.maxStock(),
				params.restockPerDay() * work, params.minMultiplier(), params.maxMultiplier(), params.consumePerDay(), params.halfLifeDays());
		double siteStock = com.akf.tradeexpansion.development.WorkGoalService.stockMultiplier(this, goodsId); // AC-5 (v1.52): the work sites
		double siteRestock = com.akf.tradeexpansion.development.WorkGoalService.restockMultiplier(this, goodsId);
		if (siteStock != 1.0 || siteRestock != 1.0) {
			double target = params.targetStock() * siteStock;
			double cap = params.maxStock() >= 1e9 ? params.maxStock() : Math.max(params.maxStock(), Math.ceil(target));
			params = new GoodParams(params.basePrice(), params.elasticity(), params.spread(), target, cap, params.restockPerDay() * siteRestock,
					params.minMultiplier(), params.maxMultiplier(), params.consumePerDay(), params.halfLifeDays());
		}
		if (shopping > 0) { // AC-3: the stock refills slower and excess stock goes faster
			params = new GoodParams(params.basePrice(), params.elasticity(), params.spread(), params.targetStock(), params.maxStock(),
					com.akf.tradeexpansion.core.VillageWorkMath.shoppingRestock(params.restockPerDay(), shopping), params.minMultiplier(),
					params.maxMultiplier(), params.consumePerDay() + shopping, params.halfLifeDays());
		}
		return params;
	}

	/** Whether players can buy {@code goodsId} here: the goods allows it and it is no specialty this market only buys (W-3), nor a find at a camp (AB-24). */
	public boolean sells(Identifier goodsId, GoodsDefinition def) {
		return def.buy() && !SpecialtyPrices.buysOnly(this, goodsId) && !Frontier.isCampFind(this, def);
	}

	/** D-5: multiplier of B for today's specials; v0.79: the appraiser's own (no surcharge by default). */
	public double specialPriceMultiplier() {
		TradeExpansionConfig c = TradeExpansionConfig.get();
		return hasFacility(FacilityKind.APPRAISER) ? c.development.appraiserSpecialPriceMultiplier : c.market.specialPriceMultiplier;
	}

	/** v0.51: a clock tower shortens the recovery half-life H of every good. */
	private GoodParams clockTower(GoodParams p) {
		double k = FacilityEffects.raise(this, FacilityKind.CLOCK_TOWER, 0,
				TradeExpansionConfig.get().development.clockTowerRecoveryMultiplier); // N-11: stronger with its level
		return new GoodParams(p.basePrice(), p.elasticity(), p.spread(), p.targetStock(), p.maxStock(), p.restockPerDay(),
				p.minMultiplier(), p.maxMultiplier(), p.consumePerDay(), p.halfLifeDays() * k);
	}

	/** N-4: a warehouse raises the stock cap Scap and the restock speed r (unlimited stock stays unlimited). */
	private GoodParams warehouse(GoodParams p) {
		TradeExpansionConfig.Development c = TradeExpansionConfig.get().development;
		// N-11 (v0.86): both grow with the level; the direction chosen at level 2 favours one
		double stock = FacilityEffects.raise(this, FacilityKind.WAREHOUSE, 0, c.warehouseStockMultiplier);
		double restock = FacilityEffects.raise(this, FacilityKind.WAREHOUSE, 1, c.warehouseRestockMultiplier);
		double cap = p.maxStock() >= 1e9 ? p.maxStock() : Math.max(p.targetStock(), Math.floor(p.maxStock() * stock));
		return new GoodParams(p.basePrice(), p.elasticity(), p.spread(), p.targetStock(), cap, p.restockPerDay() * restock,
				p.minMultiplier(), p.maxMultiplier(), p.consumePerDay(), p.halfLifeDays());
	}

	/** The profile's price factor (D-1) × the buildings' data bonus (N-12, v0.98). */
	private double profileMultiplier(Identifier goodsId, GoodsDefinition def) {
		return MarketProfiles.multiplier(profileId, goodsId, def.item()) * FacilityBonuses.priceMultiplier(this, goodsId, def.item());
	}

	/**
	 * J: base price B of any good as seen by this market. Goods it does not deal in have no price factor, so 1 is used
	 * (design J, v0.12.1).
	 */
	public double basePriceFor(Identifier goodsId) {
		GoodParams p = params(goodsId);
		if (p != null) return p.basePrice();
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (def == null) return 0;
		return def.basePrice() * profileMultiplier(goodsId, def) * SpecialtyPrices.multiplier(this, goodsId) * Frontier.multiplier(this, def)
				* HaulDemand.multiplier(this, goodsId) * VillageWork.priceMultiplier(this, goodsId) * TradeExpansionConfig.get().price.globalMultiplier;
	}

	/** Lazy recovery of every good up to {@code gameTime} (B-3). */
	public void refresh(long gameTime) {
		double days = (gameTime - lastUpdateGameTime) / (double) PriceModel.TICKS_PER_DAY;
		TradeExpansionConfig config = TradeExpansionConfig.get();
		if (days > 0) {
			goods.forEach((goodsId, state) -> {
				GoodParams p = params(goodsId);
				if (p != null) PriceModel.recover(p, state, days, config.recovery.restockMultiplier);
			});
		}
		lastUpdateGameTime = gameTime;
		long day = Math.floorDiv(gameTime, PriceModel.TICKS_PER_DAY);
		goods.values().forEach(state -> state.sample(day, HISTORY_SIZE));
	}

	/** Applies {@code days} of recovery without waiting (test command, design 5-2). */
	public void elapse(double days) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		goods.forEach((goodsId, state) -> {
			GoodParams p = params(goodsId);
			if (p != null) PriceModel.recover(p, state, days, config.recovery.restockMultiplier);
		});
	}

	public double horizontalDistanceTo(BlockPos pos) {
		double dx = center.getX() - pos.getX();
		double dz = center.getZ() - pos.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}
}
