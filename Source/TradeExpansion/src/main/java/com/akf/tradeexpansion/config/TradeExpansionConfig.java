package com.akf.tradeexpansion.config;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.BulkDiscount;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.StringRepresentable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Settings of design chapter G, stored in {@code config/ak_trade_expansion.json} as one JSON object per category
 * ({@code {"currency": {"startingMoney": 240, ...}, ...}}). Missing keys take the defaults below.
 * <p>
 * Instances are mutable so that the config screen can edit a copy; the live instance is replaced as a whole
 * ({@link #set}), never modified in place.
 */
public final class TradeExpansionConfig {
	public Currency currency;
	public Price price;
	public Recovery recovery;
	public Distance distance;
	public Market market;
	public Wallet wallet;
	public Bank bank;
	public Trade trade;
	public Worldgen worldgen;
	public Log log;
	public Command command;
	public Vanilla vanilla;
	public Client client;
	public Board board = new Board();
	public Quest quest = new Quest();
	public Demand demand = new Demand();
	public Trader trader = new Trader();
	public Villager villager = new Villager();
	public Consumables consumables = new Consumables();
	public Reputation reputation = new Reputation();
	/** N (v0.36): village development. */
	public Development development = new Development();
	/** O (v0.46): rival guilds. */
	public Rivals rivals = new Rivals();
	/** P (v0.46): village trends. */
	public Trend trend = new Trend();
	/** Q (v0.48): hired staff (carriers and clerks). */
	public Staff staff = new Staff();
	/** C-5: trade routes between markets (signposts). */
	public Route route = new Route();
	/** T (v0.81): the merchant's notebook and the morning report. */
	public Notebook notebook = new Notebook();
	/** U (v0.82): the weather moves the market (rainy spells, thunderstorms). */
	public Weather weather = new Weather();
	/** V: market events (a good harvest, a mine accident...) moving the prices of a region for a few days. */
	public Events events = new Events();
	/** D-2: per-goods values replacing the goods definition (goods id → values). */
	public Map<String, GoodsOverride> goods = new TreeMap<>();
	/** C-7 / C-8: freight by chest minecart (waybills) and the coach between markets on a route. */
	public Freight freight = new Freight();
	/** W: the merchant's rank, the goods encyclopedia and the regional specialties. */
	public Merchant merchant = new Merchant();
	/** X: the lottery (drawn tickets and scratch cards). */
	public Lottery lottery = new Lottery();
	/** Y: guild shares. */
	public Stocks stocks = new Stocks();
	public Company company = new Company();
	/** Z (v1.25): named residents who come to and move between markets. */
	public Residents residents = new Residents();
	public Settlement settlement = new Settlement();
	/** AA (v1.28): player shops (the shop shelf). */
	public Shop shop = new Shop();
	/** AB (v1.35): adventures (bounty and exploration requests, raids, finding villages). */
	public Adventure adventure = new Adventure();
	public Auction auction = new Auction();

	public TradeExpansionConfig(Currency currency, Price price, Recovery recovery, Distance distance, Market market, Wallet wallet,
			Bank bank, Trade trade, Worldgen worldgen, Log log, Command command, Vanilla vanilla, Client client, Freight freight,
			Merchant merchant, Lottery lottery) {
		this.currency = currency;
		this.price = price;
		this.recovery = recovery;
		this.distance = distance;
		this.market = market;
		this.wallet = wallet;
		this.bank = bank;
		this.trade = trade;
		this.worldgen = worldgen;
		this.log = log;
		this.command = command;
		this.vanilla = vanilla;
		this.client = client;
		this.freight = freight;
		this.merchant = merchant;
		this.lottery = lottery;
	}

	public static TradeExpansionConfig defaults() {
		return new TradeExpansionConfig(new Currency(), new Price(), new Recovery(), new Distance(), new Market(), new Wallet(),
				new Bank(), new Trade(), new Worldgen(), new Log(), new Command(), new Vanilla(), new Client(), new Freight(),
				new Merchant(), new Lottery());
	}

	private static <T> MapCodec<T> section(String name, Codec<T> codec, T defaults) {
		// fieldOf + orElse (not optionalFieldOf): missing keys take the default, but every value is always written,
		// so the generated file lists all settings.
		return codec.fieldOf(name).orElse(defaults);
	}

	/**
	 * One category of the file: its key, codec and default, and how it is read from and put into the config. A missing
	 * or broken category takes its default ({@link #section}).
	 */
	private record Section<T>(String name, Codec<T> codec, Supplier<T> defaults, Function<TradeExpansionConfig, T> get,
			BiConsumer<TradeExpansionConfig, T> set) {
		MapCodec<T> mapCodec() {
			return section(name, codec, defaults.get());
		}

		<O> void decode(DynamicOps<O> ops, MapLike<O> input, TradeExpansionConfig into) {
			set.accept(into, mapCodec().decode(ops, input).result().orElseGet(defaults));
		}

		<O> RecordBuilder<O> encode(TradeExpansionConfig from, DynamicOps<O> ops, RecordBuilder<O> prefix) {
			return mapCodec().encode(get.apply(from), ops, prefix);
		}
	}

	private static <T> Section<T> of(String name, Codec<T> codec, Supplier<T> defaults, Function<TradeExpansionConfig, T> get,
			BiConsumer<TradeExpansionConfig, T> set) {
		return new Section<>(name, codec, defaults, get, set);
	}

	/**
	 * The categories in the order they are written. A new category is one line here (and its field above); this
	 * replaced record codecs nested with mapPair to get past their 16-field limit (the file did not change).
	 */
	private static final List<Section<?>> SECTIONS = List.of(
			of("currency", Currency.CODEC, Currency::new, c -> c.currency, (c, v) -> c.currency = v),
			of("price", Price.CODEC, Price::new, c -> c.price, (c, v) -> c.price = v),
			of("recovery", Recovery.CODEC, Recovery::new, c -> c.recovery, (c, v) -> c.recovery = v),
			of("distance", Distance.CODEC, Distance::new, c -> c.distance, (c, v) -> c.distance = v),
			of("market", Market.CODEC, Market::new, c -> c.market, (c, v) -> c.market = v),
			of("wallet", Wallet.CODEC, Wallet::new, c -> c.wallet, (c, v) -> c.wallet = v),
			of("bank", Bank.CODEC, Bank::new, c -> c.bank, (c, v) -> c.bank = v),
			of("trade", Trade.CODEC, Trade::new, c -> c.trade, (c, v) -> c.trade = v),
			of("worldgen", Worldgen.CODEC, Worldgen::new, c -> c.worldgen, (c, v) -> c.worldgen = v),
			of("log", Log.CODEC, Log::new, c -> c.log, (c, v) -> c.log = v),
			of("command", Command.CODEC, Command::new, c -> c.command, (c, v) -> c.command = v),
			of("vanilla", Vanilla.CODEC, Vanilla::new, c -> c.vanilla, (c, v) -> c.vanilla = v),
			of("client", Client.CODEC, Client::new, c -> c.client, (c, v) -> c.client = v),
			of("freight", Freight.CODEC, Freight::new, c -> c.freight, (c, v) -> c.freight = v),
			of("merchant", Merchant.CODEC, Merchant::new, c -> c.merchant, (c, v) -> c.merchant = v),
			of("lottery", Lottery.CODEC, Lottery::new, c -> c.lottery, (c, v) -> c.lottery = v),
			of("board", Board.CODEC, Board::new, c -> c.board, (c, v) -> c.board = v),
			of("quest", Quest.CODEC, Quest::new, c -> c.quest, (c, v) -> c.quest = v),
			of("demand", Demand.CODEC, Demand::new, c -> c.demand, (c, v) -> c.demand = v),
			of("trader", Trader.CODEC, Trader::new, c -> c.trader, (c, v) -> c.trader = v),
			of("villager", Villager.CODEC, Villager::new, c -> c.villager, (c, v) -> c.villager = v),
			of("consumables", Consumables.CODEC, Consumables::new, c -> c.consumables, (c, v) -> c.consumables = v),
			of("goods", Codec.unboundedMap(Codec.STRING, GoodsOverride.CODEC), Map::<String, GoodsOverride>of, c -> c.goods,
					(c, v) -> c.goods = new TreeMap<>(v)),
			of("reputation", Reputation.CODEC, Reputation::new, c -> c.reputation, (c, v) -> c.reputation = v),
			of("development", Development.CODEC, Development::new, c -> c.development, (c, v) -> c.development = v),
			of("rivals", Rivals.CODEC, Rivals::new, c -> c.rivals, (c, v) -> c.rivals = v),
			of("trend", Trend.CODEC, Trend::new, c -> c.trend, (c, v) -> c.trend = v),
			of("staff", Staff.CODEC, Staff::new, c -> c.staff, (c, v) -> c.staff = v),
			of("route", Route.CODEC, Route::new, c -> c.route, (c, v) -> c.route = v),
			of("notebook", Notebook.CODEC, Notebook::new, c -> c.notebook, (c, v) -> c.notebook = v),
			of("weather", Weather.CODEC, Weather::new, c -> c.weather, (c, v) -> c.weather = v),
			of("events", Events.CODEC, Events::new, c -> c.events, (c, v) -> c.events = v),
			of("stocks", Stocks.CODEC, Stocks::new, c -> c.stocks, (c, v) -> c.stocks = v),
			of("company", Company.CODEC, Company::new, c -> c.company, (c, v) -> c.company = v),
			of("residents", Residents.CODEC, Residents::new, c -> c.residents, (c, v) -> c.residents = v),
			of("settlement", Settlement.CODEC, Settlement::new, c -> c.settlement, (c, v) -> c.settlement = v),
			of("shop", Shop.CODEC, Shop::new, c -> c.shop, (c, v) -> c.shop = v),
			of("adventure", Adventure.CODEC, Adventure::new, c -> c.adventure, (c, v) -> c.adventure = v),
			of("auction", Auction.CODEC, Auction::new, c -> c.auction, (c, v) -> c.auction = v));

	public static final Codec<TradeExpansionConfig> CODEC = new MapCodec<TradeExpansionConfig>() {
		@Override
		public <O> Stream<O> keys(DynamicOps<O> ops) {
			return SECTIONS.stream().map(section -> ops.createString(section.name()));
		}

		@Override
		public <O> DataResult<TradeExpansionConfig> decode(DynamicOps<O> ops, MapLike<O> input) {
			TradeExpansionConfig config = defaults();
			for (Section<?> section : SECTIONS) section.decode(ops, input, config);
			return DataResult.success(config);
		}

		@Override
		public <O> RecordBuilder<O> encode(TradeExpansionConfig input, DynamicOps<O> ops, RecordBuilder<O> prefix) {
			RecordBuilder<O> builder = prefix;
			for (Section<?> section : SECTIONS) builder = section.encode(input, ops, builder);
			return builder;
		}
	}.codec();

	private static volatile TradeExpansionConfig current = defaults();

	public static TradeExpansionConfig get() {
		return current;
	}

	public static void set(TradeExpansionConfig config) {
		current = config;
	}

	// ---- categories ----

	public static final class Currency {
		public boolean allowMinting = true;
		public double exchangeFee = 0.0;
		/** E-2 (v0.31): given on a player's first join; default = 10 loaves of bread at the normal buy price (24c). */
		public long startingMoney = 240;
		public boolean mobDropCoins = true;
		public boolean sneakUseExchange = true;
		public int emeraldCoinsPerBlock = 1;
		/** E-2 (v0.27.3): iron block → iron coins; off by default because iron golem farms give unlimited iron. */
		public boolean allowIronMinting = false;
		/** E-3 / Q16: change dropped at the player's feet can only be picked up by that player. */
		public boolean changeOwnerOnly = false;
		/**
		 * E-5 (v0.30): the emerald coin sells at a fixed price (selling does not lower it; same in every market)
		 * and markets take any number of them (no stock cap, never "not buying"). Before 1.0 this was two settings.
		 */
		public boolean emeraldCoinFixedPrice = true;

		public Currency() {
		}

		Currency(boolean allowMinting, double exchangeFee, long startingMoney,
				boolean mobDropCoins, boolean sneakUseExchange, int emeraldCoinsPerBlock, boolean allowIronMinting, boolean changeOwnerOnly,
				boolean emeraldCoinFixedPrice) {
			this.allowMinting = allowMinting;
			this.exchangeFee = exchangeFee;
			this.startingMoney = startingMoney;
			this.mobDropCoins = mobDropCoins;
			this.sneakUseExchange = sneakUseExchange;
			this.emeraldCoinsPerBlock = emeraldCoinsPerBlock;
			this.allowIronMinting = allowIronMinting;
			this.changeOwnerOnly = changeOwnerOnly;
			this.emeraldCoinFixedPrice = emeraldCoinFixedPrice;
		}

		static final Codec<Currency> CODEC = RecordCodecBuilder.create(i -> {
			Currency d = new Currency();
			return i.group(
					Codec.BOOL.fieldOf("allowMinting").orElse(d.allowMinting).forGetter(c -> c.allowMinting),
					Codec.DOUBLE.fieldOf("exchangeFee").orElse(d.exchangeFee).forGetter(c -> c.exchangeFee),
					Codec.LONG.fieldOf("startingMoney").orElse(d.startingMoney).forGetter(c -> c.startingMoney),
					Codec.BOOL.fieldOf("mobDropCoins").orElse(d.mobDropCoins).forGetter(c -> c.mobDropCoins),
					Codec.BOOL.fieldOf("sneakUseExchange").orElse(d.sneakUseExchange).forGetter(c -> c.sneakUseExchange),
					Codec.INT.fieldOf("emeraldCoinsPerBlock").orElse(d.emeraldCoinsPerBlock).forGetter(c -> c.emeraldCoinsPerBlock),
					Codec.BOOL.fieldOf("allowIronMinting").orElse(d.allowIronMinting).forGetter(c -> c.allowIronMinting),
					Codec.BOOL.fieldOf("changeOwnerOnly").orElse(d.changeOwnerOnly).forGetter(c -> c.changeOwnerOnly),
					Codec.BOOL.fieldOf("emeraldCoinFixedPrice").orElse(d.emeraldCoinFixedPrice).forGetter(c -> c.emeraldCoinFixedPrice)
			).apply(i, Currency::new);
		});
	}

	public static final class Price {
		public double defaultSpread = 0.4;
		public double defaultElasticity = 32;
		public double minMultiplier = 0.25;
		public double maxMultiplier = 3.0;
		public double jitter = 0.15;
		public double defaultMaxStockMultiplier = 2.0;
		public double globalMultiplier = 1.0;

		public Price() {
		}

		Price(double defaultSpread, double defaultElasticity, double minMultiplier, double maxMultiplier, double jitter,
				double defaultMaxStockMultiplier, double globalMultiplier) {
			this.defaultSpread = defaultSpread;
			this.defaultElasticity = defaultElasticity;
			this.minMultiplier = minMultiplier;
			this.maxMultiplier = maxMultiplier;
			this.jitter = jitter;
			this.defaultMaxStockMultiplier = defaultMaxStockMultiplier;
			this.globalMultiplier = globalMultiplier;
		}

		static final Codec<Price> CODEC = RecordCodecBuilder.create(i -> {
			Price d = new Price();
			return i.group(
					Codec.DOUBLE.fieldOf("defaultSpread").orElse(d.defaultSpread).forGetter(c -> c.defaultSpread),
					Codec.DOUBLE.fieldOf("defaultElasticity").orElse(d.defaultElasticity).forGetter(c -> c.defaultElasticity),
					Codec.DOUBLE.fieldOf("minMultiplier").orElse(d.minMultiplier).forGetter(c -> c.minMultiplier),
					Codec.DOUBLE.fieldOf("maxMultiplier").orElse(d.maxMultiplier).forGetter(c -> c.maxMultiplier),
					Codec.DOUBLE.fieldOf("jitter").orElse(d.jitter).forGetter(c -> c.jitter),
					Codec.DOUBLE.fieldOf("defaultMaxStockMultiplier").orElse(d.defaultMaxStockMultiplier).forGetter(c -> c.defaultMaxStockMultiplier),
					Codec.DOUBLE.fieldOf("globalMultiplier").orElse(d.globalMultiplier).forGetter(c -> c.globalMultiplier)
			).apply(i, Price::new);
		});
	}

	/** B-3: which clock drives lazy recovery. */
	public enum RecoveryClock implements StringRepresentable {
		GAME_TIME, DAY_TIME;

		public static final Codec<RecoveryClock> CODEC = StringRepresentable.fromEnum(RecoveryClock::values);

		@Override
		public String getSerializedName() {
			return name();
		}
	}

	public static final class Recovery {
		public double halfLifeDays = 2.0;
		public double restockMultiplier = 1.0;
		public RecoveryClock clock = RecoveryClock.GAME_TIME;
		/** B-3: consumables (#ak_trade_expansion:consumables) consume T × this per day above the target stock. */
		public double consumableMultiplier = 1.0;
		/** B-3: half-life of X for consumables. */
		public double consumableHalfLifeDays = 1.0;

		public Recovery() {
		}

		Recovery(double halfLifeDays, double restockMultiplier, RecoveryClock clock, double consumableMultiplier, double consumableHalfLifeDays) {
			this.halfLifeDays = halfLifeDays;
			this.restockMultiplier = restockMultiplier;
			this.clock = clock;
			this.consumableMultiplier = consumableMultiplier;
			this.consumableHalfLifeDays = consumableHalfLifeDays;
		}

		static final Codec<Recovery> CODEC = RecordCodecBuilder.create(i -> {
			Recovery d = new Recovery();
			return i.group(
					Codec.DOUBLE.fieldOf("halfLifeDays").orElse(d.halfLifeDays).forGetter(c -> c.halfLifeDays),
					Codec.DOUBLE.fieldOf("restockMultiplier").orElse(d.restockMultiplier).forGetter(c -> c.restockMultiplier),
					RecoveryClock.CODEC.fieldOf("clock").orElse(d.clock).forGetter(c -> c.clock),
					Codec.DOUBLE.fieldOf("consumableMultiplier").orElse(d.consumableMultiplier).forGetter(c -> c.consumableMultiplier),
					Codec.DOUBLE.fieldOf("consumableHalfLifeDays").orElse(d.consumableHalfLifeDays).forGetter(c -> c.consumableHalfLifeDays)
			).apply(i, Recovery::new);
		});
	}

	/** C-5: trade routes. Roads are chains of signposts; the ends must be within distance.mergeRadius of a market center. C-6: railways. */
	public static final class Route {
		/** Trade routes on / off (off: signposts can still be placed, but connect nothing). */
		public boolean enabled = true;
		/** Two signposts this close (horizontal blocks) belong to the same road. */
		public int signpostSpacing = 64;
		/** Markets on a route share at least this share of each other's price changes (C-2 weight). */
		public double roadWeight = 0.5;
		/** Routes one market can have (the shortest are kept; railways first). */
		public int maxRoutesPerMarket = 4;
		/** C-6 (v1.04): railways share at least this share of price changes while they are in use. */
		public double railWeight = 0.85;
		/** C-6: days after the last run before a railway begins to weaken (down to roadWeight). */
		public int railFadeDays = 14;
		/** C-6: days after the last run before a railway is gone. */
		public int railExpireDays = 30;
		/** C-6: a run counts only when the cart averaged at least this many blocks a second (0: any speed). */
		public double railMinSpeed = 2.0;
		/** C-5 (v1.10): holding a signpost shows the distance to the nearest signpost within this many blocks (0: never). */
		public int signpostHintRange = 128;
		/** C-9 (v2.27): a station block lays the railway to another market's with the rails in the chest beside it. */
		public boolean railBuilder = true;
		/** C-9: rails laid a second (20 / this many ticks each, whole ticks). */
		public int railBuildSpeed = 4;
		/** C-9: the farthest station (blocks) a railway can be laid to. */
		public int railBuildMaxDistance = 3000;

		public Route() {
		}

		Route(boolean enabled, int signpostSpacing, double roadWeight, int maxRoutesPerMarket, double railWeight,
				int railFadeDays, int railExpireDays, double railMinSpeed, int signpostHintRange, boolean railBuilder, int railBuildSpeed,
				int railBuildMaxDistance) {
			this.enabled = enabled;
			this.signpostSpacing = signpostSpacing;
			this.roadWeight = roadWeight;
			this.maxRoutesPerMarket = maxRoutesPerMarket;
			this.railWeight = railWeight;
			this.railFadeDays = railFadeDays;
			this.railExpireDays = railExpireDays;
			this.railMinSpeed = railMinSpeed;
			this.signpostHintRange = signpostHintRange;
			this.railBuilder = railBuilder;
			this.railBuildSpeed = railBuildSpeed;
			this.railBuildMaxDistance = railBuildMaxDistance;
		}

		static final Codec<Route> CODEC = RecordCodecBuilder.create(i -> {
			Route d = new Route();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.INT.fieldOf("signpostSpacing").orElse(d.signpostSpacing).forGetter(c -> c.signpostSpacing),
					Codec.DOUBLE.fieldOf("roadWeight").orElse(d.roadWeight).forGetter(c -> c.roadWeight),
					Codec.INT.fieldOf("maxRoutesPerMarket").orElse(d.maxRoutesPerMarket).forGetter(c -> c.maxRoutesPerMarket),
					Codec.DOUBLE.fieldOf("railWeight").orElse(d.railWeight).forGetter(c -> c.railWeight),
					Codec.INT.fieldOf("railFadeDays").orElse(d.railFadeDays).forGetter(c -> c.railFadeDays),
					Codec.INT.fieldOf("railExpireDays").orElse(d.railExpireDays).forGetter(c -> c.railExpireDays),
					Codec.DOUBLE.fieldOf("railMinSpeed").orElse(d.railMinSpeed).forGetter(c -> c.railMinSpeed),
					Codec.INT.fieldOf("signpostHintRange").orElse(d.signpostHintRange).forGetter(c -> c.signpostHintRange),
					Codec.BOOL.fieldOf("railBuilder").orElse(d.railBuilder).forGetter(c -> c.railBuilder),
					Codec.INT.fieldOf("railBuildSpeed").orElse(d.railBuildSpeed).forGetter(c -> c.railBuildSpeed),
					Codec.INT.fieldOf("railBuildMaxDistance").orElse(d.railBuildMaxDistance).forGetter(c -> c.railBuildMaxDistance)
			).apply(i, Route::new);
		});
	}

	public static final class Distance {
		public double mergeRadius = 64;
		public double nearRadius = 128;
		public double farRadius = 1536;
		public double falloffExponent = 2.0;
		/** C-2 (v0.31): Nether markets share prices with Overworld markets at ×8 coordinates. */
		public boolean linkNetherToOverworld = true;
		public double minNewMarketDistance = 256;

		public Distance() {
		}

		Distance(double mergeRadius, double nearRadius, double farRadius, double falloffExponent, boolean linkNetherToOverworld,
				double minNewMarketDistance) {
			this.mergeRadius = mergeRadius;
			this.nearRadius = nearRadius;
			this.farRadius = farRadius;
			this.falloffExponent = falloffExponent;
			this.linkNetherToOverworld = linkNetherToOverworld;
			this.minNewMarketDistance = minNewMarketDistance;
		}

		static final Codec<Distance> CODEC = RecordCodecBuilder.create(i -> {
			Distance d = new Distance();
			return i.group(
					Codec.DOUBLE.fieldOf("mergeRadius").orElse(d.mergeRadius).forGetter(c -> c.mergeRadius),
					Codec.DOUBLE.fieldOf("nearRadius").orElse(d.nearRadius).forGetter(c -> c.nearRadius),
					Codec.DOUBLE.fieldOf("farRadius").orElse(d.farRadius).forGetter(c -> c.farRadius),
					Codec.DOUBLE.fieldOf("falloffExponent").orElse(d.falloffExponent).forGetter(c -> c.falloffExponent),
					Codec.BOOL.fieldOf("linkNetherToOverworld").orElse(d.linkNetherToOverworld).forGetter(c -> c.linkNetherToOverworld),
					Codec.DOUBLE.fieldOf("minNewMarketDistance").orElse(d.minNewMarketDistance).forGetter(c -> c.minNewMarketDistance)
			).apply(i, Distance::new);
		});
	}

	public static final class Market {
		public int minGoods = 10;
		public int maxGoods = 20;
		public List<Integer> levelThresholds = new ArrayList<>(List.of(5, 10, 20, 40));
		public List<Integer> villagerThresholds = new ArrayList<>(List.of(3, 6, 12, 24));
		public int levelRadius = 64;
		public double levelCheckIntervalDays = 1.0;
		/** C-4: who may rename a market. */
		public RenamePermission renamePermission = RenamePermission.NAMER_OR_OP;
		/** C-1: where a crafted stall may found a new market. */
		public NewMarketRequires newMarketRequires = NewMarketRequires.BEDS_AND_VILLAGERS;
		public int newMarketMinBeds = 3;
		public int newMarketMinVillagers = 3;
		/** C-1 (v0.27.1): with BEDS_AND_VILLAGERS, this many beds allow more villagers than beds (0 = beds must always be at least the villagers). */
		public int newMarketEnoughBeds = 5;
		/** D-4 (v0.27.5): in the Overworld the level also needs villagers (villagerThresholds); the lower of the two levels wins. */
		public boolean levelUsesVillagers = true;
		/** D-4 (v0.27, Q21): the market loses goods when its level goes down. */
		public boolean shrinkOnLevelDown = true;
		/** D-5: number of today's specials for levels 1..5 (0 = none). */
		public List<Integer> specialGoods = new ArrayList<>(List.of(1, 1, 2, 2, 2));
		public double specialPriceMultiplier = 1.2;
		/** D-5: a special starts with this share of its target stock (at least 1). */
		public double specialStockRatio = 0.5;
		/** D-5 (v0.57): a special's grade must be at most the market level. */
		public boolean specialUseGrade = true;
		/** D-5 (v0.57): a special's chance is proportional to (B / 20)^-specialPriceExponent (0 = equal chance). */
		public double specialPriceExponent = 0.3;
		/** C-1 (v1.71): dimensions without markets. By default the throwaway worlds of AK Spare Earth, which are made anew again and again. */
		public List<String> excludedDimensions = new ArrayList<>(List.of("ak_spare_earth:resource", "ak_spare_earth:resource_nether",
				"ak_spare_earth:resource_end"));
		/** D-4 (v1.86): goods every market deals in, besides the drawn ones (none = off). They give carriers something to carry between any two markets. */
		public List<String> staples = new ArrayList<>(List.of("ak_trade_expansion:iron_ingot", "ak_trade_expansion:gold_ingot", "ak_trade_expansion:leather"));

		public Market() {
		}

		Market(int minGoods, int maxGoods, List<Integer> levelThresholds, List<Integer> villagerThresholds, int levelRadius,
				double levelCheckIntervalDays, RenamePermission renamePermission, NewMarketRequires newMarketRequires,
				int newMarketMinBeds, int newMarketMinVillagers, int newMarketEnoughBeds, boolean levelUsesVillagers, boolean shrinkOnLevelDown, List<Integer> specialGoods,
				double specialPriceMultiplier, double specialStockRatio) {
			this.minGoods = minGoods;
			this.maxGoods = maxGoods;
			this.levelThresholds = new ArrayList<>(levelThresholds);
			this.villagerThresholds = new ArrayList<>(villagerThresholds);
			this.levelRadius = levelRadius;
			this.levelCheckIntervalDays = levelCheckIntervalDays;
			this.renamePermission = renamePermission;
			this.newMarketRequires = newMarketRequires;
			this.newMarketMinBeds = newMarketMinBeds;
			this.newMarketMinVillagers = newMarketMinVillagers;
			this.newMarketEnoughBeds = newMarketEnoughBeds;
			this.levelUsesVillagers = levelUsesVillagers;
			this.shrinkOnLevelDown = shrinkOnLevelDown;
			this.specialGoods = new ArrayList<>(specialGoods);
			this.specialPriceMultiplier = specialPriceMultiplier;
			this.specialStockRatio = specialStockRatio;
		}

		private static final MapCodec<Market> FIRST_CODEC = RecordCodecBuilder.mapCodec(i -> {
			Market d = new Market();
			return i.group(
					Codec.INT.fieldOf("minGoods").orElse(d.minGoods).forGetter(c -> c.minGoods),
					Codec.INT.fieldOf("maxGoods").orElse(d.maxGoods).forGetter(c -> c.maxGoods),
					Codec.INT.listOf().fieldOf("levelThresholds").orElse(d.levelThresholds).forGetter(c -> c.levelThresholds),
					Codec.INT.listOf().fieldOf("villagerThresholds").orElse(d.villagerThresholds).forGetter(c -> c.villagerThresholds),
					Codec.INT.fieldOf("levelRadius").orElse(d.levelRadius).forGetter(c -> c.levelRadius),
					Codec.DOUBLE.fieldOf("levelCheckIntervalDays").orElse(d.levelCheckIntervalDays).forGetter(c -> c.levelCheckIntervalDays),
					RenamePermission.CODEC.fieldOf("renamePermission").orElse(d.renamePermission).forGetter(c -> c.renamePermission),
					NewMarketRequires.CODEC.fieldOf("newMarketRequires").orElse(d.newMarketRequires).forGetter(c -> c.newMarketRequires),
					Codec.INT.fieldOf("newMarketMinBeds").orElse(d.newMarketMinBeds).forGetter(c -> c.newMarketMinBeds),
					Codec.INT.fieldOf("newMarketMinVillagers").orElse(d.newMarketMinVillagers).forGetter(c -> c.newMarketMinVillagers),
					Codec.INT.fieldOf("newMarketEnoughBeds").orElse(d.newMarketEnoughBeds).forGetter(c -> c.newMarketEnoughBeds),
					Codec.BOOL.fieldOf("levelUsesVillagers").orElse(d.levelUsesVillagers).forGetter(c -> c.levelUsesVillagers),
					Codec.BOOL.fieldOf("shrinkOnLevelDown").orElse(d.shrinkOnLevelDown).forGetter(c -> c.shrinkOnLevelDown),
					Codec.INT.listOf().fieldOf("specialGoods").orElse(d.specialGoods).forGetter(c -> c.specialGoods),
					Codec.DOUBLE.fieldOf("specialPriceMultiplier").orElse(d.specialPriceMultiplier).forGetter(c -> c.specialPriceMultiplier),
					Codec.DOUBLE.fieldOf("specialStockRatio").orElse(d.specialStockRatio).forGetter(c -> c.specialStockRatio)
			).apply(i, Market::new);
		});

		/** Fields after the 16-field limit of RecordCodecBuilder (v0.57). */
		private record Specials(boolean specialUseGrade, double specialPriceExponent, List<String> excludedDimensions, List<String> staples) {
			static final MapCodec<Specials> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Market d = new Market();
				return i.group(
						Codec.BOOL.fieldOf("specialUseGrade").orElse(d.specialUseGrade).forGetter(Specials::specialUseGrade),
						Codec.DOUBLE.fieldOf("specialPriceExponent").orElse(d.specialPriceExponent).forGetter(Specials::specialPriceExponent),
						Codec.STRING.listOf().fieldOf("excludedDimensions").orElse(d.excludedDimensions).forGetter(Specials::excludedDimensions),
						Codec.STRING.listOf().fieldOf("staples").orElse(d.staples).forGetter(Specials::staples)
				).apply(i, Specials::new);
			});
		}

		static final Codec<Market> CODEC = Codec.mapPair(FIRST_CODEC, Specials.CODEC).xmap(pair -> {
			Market c = pair.getFirst();
			c.specialUseGrade = pair.getSecond().specialUseGrade();
			c.specialPriceExponent = pair.getSecond().specialPriceExponent();
			c.excludedDimensions = new ArrayList<>(pair.getSecond().excludedDimensions());
			c.staples = new ArrayList<>(pair.getSecond().staples());
			return c;
		}, c -> Pair.of(c, new Specials(c.specialUseGrade, c.specialPriceExponent, List.copyOf(c.excludedDimensions), List.copyOf(c.staples)))).codec();

		public int[] levelThresholdArray() {
			return levelThresholds.stream().mapToInt(Integer::intValue).toArray();
		}

		public int[] villagerThresholdArray() {
			return villagerThresholds.stream().mapToInt(Integer::intValue).toArray();
		}

		/** D-5: number of specials at {@code level} (the last entry repeats for higher levels). */
		public int specialGoodsAt(int level) {
			if (specialGoods.isEmpty()) return 0;
			return Math.max(0, specialGoods.get(Math.clamp(level - 1, 0, specialGoods.size() - 1)));
		}
	}

	/** E-6 (stage 12). */
	public static final class Wallet {
		public long capacity = 20_000;
		public boolean autoCollect = true;

		public Wallet() {
		}

		Wallet(long capacity, boolean autoCollect) {
			this.capacity = capacity;
			this.autoCollect = autoCollect;
		}

		static final Codec<Wallet> CODEC = RecordCodecBuilder.create(i -> {
			Wallet d = new Wallet();
			return i.group(
					Codec.LONG.fieldOf("capacity").orElse(d.capacity).forGetter(c -> c.capacity),
					Codec.BOOL.fieldOf("autoCollect").orElse(d.autoCollect).forGetter(c -> c.autoCollect)
			).apply(i, Wallet::new);
		});
	}

	/** E-7 / E-8 (stage 12). */
	public static final class Bank {
		public int minMarketLevel = 3;
		/** E-7 (v0.29.1, C案): interest per in-game day, compounded (0.0003 = 0.03 %, about 0.3 % in 10 days). */
		public double interestRatePerDay = 0.0003;
		public long cardFee = 100;
		public double cardTransactionFee = 0.0;
		/** E-7 (v0.29.1): interest is paid on the balance up to this (0 = no cap). */
		public long interestMaxBalance = 100_000;
		/** AB-9 (v1.42): the bank takes ancient coins at this price each into the account, any number (0 = it does not). */
		public long ancientCoinPrice = 40;

		public Bank() {
		}

		Bank(int minMarketLevel, double interestRatePerDay, long cardFee, double cardTransactionFee, long interestMaxBalance, long ancientCoinPrice) {
			this.minMarketLevel = minMarketLevel;
			this.interestRatePerDay = interestRatePerDay;
			this.cardFee = cardFee;
			this.cardTransactionFee = cardTransactionFee;
			this.interestMaxBalance = interestMaxBalance;
			this.ancientCoinPrice = ancientCoinPrice;
		}

		static final Codec<Bank> CODEC = RecordCodecBuilder.create(i -> {
			Bank d = new Bank();
			return i.group(
					Codec.INT.fieldOf("minMarketLevel").orElse(d.minMarketLevel).forGetter(c -> c.minMarketLevel),
					Codec.DOUBLE.fieldOf("interestRatePerDay").orElse(d.interestRatePerDay).forGetter(c -> c.interestRatePerDay),
					Codec.LONG.fieldOf("cardFee").orElse(d.cardFee).forGetter(c -> c.cardFee),
					Codec.DOUBLE.fieldOf("cardTransactionFee").orElse(d.cardTransactionFee).forGetter(c -> c.cardTransactionFee),
					Codec.LONG.fieldOf("interestMaxBalance").orElse(d.interestMaxBalance).forGetter(c -> c.interestMaxBalance),
					Codec.LONG.fieldOf("ancientCoinPrice").orElse(d.ancientCoinPrice).forGetter(c -> c.ancientCoinPrice)
			).apply(i, Bank::new);
		});
	}

	public static final class Trade {
		public double maxDistance = 8;
		public boolean acceptDamaged = false;
		public double priceTolerance = 0.0;
		public int maxPerTransaction = 64;
		public boolean allowShiftAll = true;
		public boolean allowCreative = false;
		/** C-1: action bar hint while holding a stall. */
		public boolean showPlacementHint = true;
		/** B-5 (v0.27): discount on buying at least minQuantity items in one trade. */
		public List<BulkTier> bulkDiscounts = new ArrayList<>(List.of(new BulkTier(16, 0.05), new BulkTier(64, 0.10)));

		public Trade() {
		}

		Trade(double maxDistance, boolean acceptDamaged, double priceTolerance, int maxPerTransaction, boolean allowShiftAll,
				boolean allowCreative, boolean showPlacementHint, List<BulkTier> bulkDiscounts) {
			this.maxDistance = maxDistance;
			this.acceptDamaged = acceptDamaged;
			this.priceTolerance = priceTolerance;
			this.maxPerTransaction = maxPerTransaction;
			this.allowShiftAll = allowShiftAll;
			this.allowCreative = allowCreative;
			this.showPlacementHint = showPlacementHint;
			this.bulkDiscounts = new ArrayList<>(bulkDiscounts);
		}

		static final Codec<Trade> CODEC = RecordCodecBuilder.create(i -> {
			Trade d = new Trade();
			return i.group(
					Codec.DOUBLE.fieldOf("maxDistance").orElse(d.maxDistance).forGetter(c -> c.maxDistance),
					Codec.BOOL.fieldOf("acceptDamaged").orElse(d.acceptDamaged).forGetter(c -> c.acceptDamaged),
					Codec.DOUBLE.fieldOf("priceTolerance").orElse(d.priceTolerance).forGetter(c -> c.priceTolerance),
					Codec.INT.fieldOf("maxPerTransaction").orElse(d.maxPerTransaction).forGetter(c -> c.maxPerTransaction),
					Codec.BOOL.fieldOf("allowShiftAll").orElse(d.allowShiftAll).forGetter(c -> c.allowShiftAll),
					Codec.BOOL.fieldOf("allowCreative").orElse(d.allowCreative).forGetter(c -> c.allowCreative),
					Codec.BOOL.fieldOf("showPlacementHint").orElse(d.showPlacementHint).forGetter(c -> c.showPlacementHint),
					BulkTier.CODEC.listOf().fieldOf("bulkDiscounts").orElse(d.bulkDiscounts).forGetter(c -> c.bulkDiscounts)
			).apply(i, Trade::new);
		});

		public BulkDiscount bulkDiscount() {
			return new BulkDiscount(bulkDiscounts.stream().map(t -> new BulkDiscount.Tier(t.minQuantity(), t.rate())).toList());
		}
	}

	/** One step of {@code trade.bulkDiscounts}: {@code {"minQuantity": 64, "rate": 0.1}}. */
	public record BulkTier(int minQuantity, double rate) {
		static final Codec<BulkTier> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("minQuantity").forGetter(BulkTier::minQuantity),
				Codec.DOUBLE.fieldOf("rate").forGetter(BulkTier::rate)
		).apply(i, BulkTier::new));
	}

	public static final class Worldgen {
		public boolean spawnStallsInVillages = true;
		public boolean protectNaturalStalls = false;
		public boolean spawnTraderNpc = true;

		public Worldgen() {
		}

		Worldgen(boolean spawnStallsInVillages, boolean protectNaturalStalls, boolean spawnTraderNpc) {
			this.spawnStallsInVillages = spawnStallsInVillages;
			this.protectNaturalStalls = protectNaturalStalls;
			this.spawnTraderNpc = spawnTraderNpc;
		}

		static final Codec<Worldgen> CODEC = RecordCodecBuilder.create(i -> {
			Worldgen d = new Worldgen();
			return i.group(
					Codec.BOOL.fieldOf("spawnStallsInVillages").orElse(d.spawnStallsInVillages).forGetter(c -> c.spawnStallsInVillages),
					Codec.BOOL.fieldOf("protectNaturalStalls").orElse(d.protectNaturalStalls).forGetter(c -> c.protectNaturalStalls),
					Codec.BOOL.fieldOf("spawnTraderNpc").orElse(d.spawnTraderNpc).forGetter(c -> c.spawnTraderNpc)
			).apply(i, Worldgen::new);
		});
	}

	public static final class Log {
		public boolean trades = true;

		public Log() {
		}

		Log(boolean trades) {
			this.trades = trades;
		}

		static final Codec<Log> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.fieldOf("trades").orElse(true).forGetter(c -> c.trades)
		).apply(i, Log::new));
	}

	/** Writes a line about what happened in the game to the log ({@code log.trades}); tools/playlog reads these lines. */
	public static void logPlay(String message, Object... args) {
		if (get().log.trades) TradeExpansion.LOGGER.info(message, args);
	}

	public static final class Command {
		public int permissionLevel = 2;

		public Command() {
		}

		Command(int permissionLevel) {
			this.permissionLevel = permissionLevel;
		}

		static final Codec<Command> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("permissionLevel").orElse(2).forGetter(c -> c.permissionLevel)
		).apply(i, Command::new));
	}

	public static final class Vanilla {
		public boolean disableVillagerTrades = false;

		public Vanilla() {
		}

		Vanilla(boolean disableVillagerTrades) {
			this.disableVillagerTrades = disableVillagerTrades;
		}

		static final Codec<Vanilla> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.fieldOf("disableVillagerTrades").orElse(false).forGetter(c -> c.disableVillagerTrades)
		).apply(i, Vanilla::new));
	}

	/**
	 * C-1: where a crafted stall may found a new market. 1 VILLAGE = inside a village structure, 2 BEDS = enough beds,
	 * 3 VILLAGERS = enough villagers, 4 BEDS_AND_VILLAGERS = enough villagers and at least as many beds as villagers
	 * (or at least {@code newMarketEnoughBeds} beds).
	 */
	public enum NewMarketRequires implements StringRepresentable {
		VILLAGE, BEDS, VILLAGERS, BEDS_AND_VILLAGERS;

		public static final Codec<NewMarketRequires> CODEC = StringRepresentable.fromEnum(NewMarketRequires::values);

		@Override
		public String getSerializedName() {
			return name();
		}
	}

	/** C-4: who may rename a market. */
	public enum RenamePermission implements StringRepresentable {
		ANYONE, NAMER_OR_OP, OP_ONLY;

		public static final Codec<RenamePermission> CODEC = StringRepresentable.fromEnum(RenamePermission::values);

		@Override
		public String getSerializedName() {
			return name();
		}
	}

	/** A-4: where the trade screen shows the cash / bank balance (the top-right corner is often used by other mods' buttons). */
	public enum BalancePosition implements StringRepresentable {
		INVENTORY_RIGHT, BELOW_SELL_SLOT, TOP_RIGHT;

		public static final Codec<BalancePosition> CODEC = StringRepresentable.fromEnum(BalancePosition::values);

		@Override
		public String getSerializedName() {
			return name();
		}
	}

	/** P (v0.46): where the trade screen shows the trends label: after the reputation, the right end of the title row, or the status row. */
	public enum TrendPosition implements StringRepresentable {
		AFTER_REPUTATION, TITLE_RIGHT, STATUS_ROW;

		public static final Codec<TrendPosition> CODEC = StringRepresentable.fromEnum(TrendPosition::values);

		@Override
		public String getSerializedName() {
			return name();
		}
	}

	/** Client-only settings: read from each client's own file, never synced. */
	public static final class Client {
		public boolean showDebugTooltip = false;
		public BalancePosition balancePosition = BalancePosition.INVENTORY_RIGHT;
		public TrendPosition trendPosition = TrendPosition.AFTER_REPUTATION;
		/** A-4 "sell all" (v0.32): item ids never sold by it. */
		public List<String> sellAllExclude = new ArrayList<>();
		/** A-4 "sell all": tools / armour (excluded by default) that it may sell anyway. */
		public List<String> sellAllInclude = new ArrayList<>();
		/** A-4 (v1.55): the trade screen's status row points to the "?" (help) button; turned off when the help is opened. */
		public boolean helpHint = true;

		public Client() {
		}

		Client(boolean showDebugTooltip, BalancePosition balancePosition, TrendPosition trendPosition, List<String> sellAllExclude,
				List<String> sellAllInclude, boolean helpHint) {
			this.showDebugTooltip = showDebugTooltip;
			this.balancePosition = balancePosition;
			this.trendPosition = trendPosition;
			this.sellAllExclude = new ArrayList<>(sellAllExclude);
			this.sellAllInclude = new ArrayList<>(sellAllInclude);
			this.helpHint = helpHint;
		}

		static final Codec<Client> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.fieldOf("showDebugTooltip").orElse(false).forGetter(c -> c.showDebugTooltip),
				BalancePosition.CODEC.fieldOf("balancePosition").orElse(BalancePosition.INVENTORY_RIGHT).forGetter(c -> c.balancePosition),
				TrendPosition.CODEC.fieldOf("trendPosition").orElse(TrendPosition.AFTER_REPUTATION).forGetter(c -> c.trendPosition),
				Codec.STRING.listOf().fieldOf("sellAllExclude").orElse(List.of()).forGetter(c -> c.sellAllExclude),
				Codec.STRING.listOf().fieldOf("sellAllInclude").orElse(List.of()).forGetter(c -> c.sellAllInclude),
				Codec.BOOL.fieldOf("helpHint").orElse(true).forGetter(c -> c.helpHint)
		).apply(i, Client::new));
	}

	/** I: bulletin board. */
	/** T (v0.81): the merchant's notebook (ledger and price notes) and the morning report. */
	public static final class Notebook {
		/** Tell each player yesterday's takings in the chat in the morning (players can turn it off in the notebook). */
		public boolean dailyReport = true;
		/** Days of takings kept for each player (and the most days one report covers). */
		public int keepDays = 7;
		/** Markets whose prices a player's notebook remembers (the latest visits; 0 = no price notes). */
		public int priceNotes = 16;

		public Notebook() {
		}

		Notebook(boolean dailyReport, int keepDays, int priceNotes) {
			this.dailyReport = dailyReport;
			this.keepDays = keepDays;
			this.priceNotes = priceNotes;
		}

		static final Codec<Notebook> CODEC = RecordCodecBuilder.create(i -> {
			Notebook d = new Notebook();
			return i.group(
					Codec.BOOL.fieldOf("dailyReport").orElse(d.dailyReport).forGetter(c -> c.dailyReport),
					Codec.INT.fieldOf("keepDays").orElse(d.keepDays).forGetter(c -> c.keepDays),
					Codec.INT.fieldOf("priceNotes").orElse(d.priceNotes).forGetter(c -> c.priceNotes)
			).apply(i, Notebook::new);
		});
	}

	/** C-7 / C-8: freight by chest minecart (waybills) and the coach between markets on a route. */
	public static final class Freight {
		/** C-7: a chest minecart with a waybill delivers cargo crates and sells goods at stations. */
		public boolean waybill = true;
		/** C-7: share of the proceeds taken when a cart sells goods at a station. */
		public double sellFee = 0.05;
		/** C-8: the coach between markets on a trade route. */
		public boolean coach = true;
		/** C-8: fare of every ride (copper). */
		public long coachBaseFare = 20;
		/** C-8: fare added for every 100 blocks between the market centers (copper). */
		public double coachFarePer100Blocks = 10;
		/** C-8: fare multiplier on a railway. */
		public double coachRailMultiplier = 0.5;
		/** C-8: share of the value of the goods carried added to the fare. */
		public double coachCargoRate = 0.05;
		/** C-8: seconds before the same player can ride again. */
		public int coachCooldownSeconds = 10;

		public Freight() {
		}

		Freight(boolean waybill, double sellFee, boolean coach, long coachBaseFare, double coachFarePer100Blocks, double coachRailMultiplier,
				double coachCargoRate, int coachCooldownSeconds) {
			this.waybill = waybill;
			this.sellFee = sellFee;
			this.coach = coach;
			this.coachBaseFare = coachBaseFare;
			this.coachFarePer100Blocks = coachFarePer100Blocks;
			this.coachRailMultiplier = coachRailMultiplier;
			this.coachCargoRate = coachCargoRate;
			this.coachCooldownSeconds = coachCooldownSeconds;
		}

		static final Codec<Freight> CODEC = RecordCodecBuilder.create(i -> {
			Freight d = new Freight();
			return i.group(
					Codec.BOOL.fieldOf("waybill").orElse(d.waybill).forGetter(c -> c.waybill),
					Codec.DOUBLE.fieldOf("sellFee").orElse(d.sellFee).forGetter(c -> c.sellFee),
					Codec.BOOL.fieldOf("coach").orElse(d.coach).forGetter(c -> c.coach),
					Codec.LONG.fieldOf("coachBaseFare").orElse(d.coachBaseFare).forGetter(c -> c.coachBaseFare),
					Codec.DOUBLE.fieldOf("coachFarePer100Blocks").orElse(d.coachFarePer100Blocks).forGetter(c -> c.coachFarePer100Blocks),
					Codec.DOUBLE.fieldOf("coachRailMultiplier").orElse(d.coachRailMultiplier).forGetter(c -> c.coachRailMultiplier),
					Codec.DOUBLE.fieldOf("coachCargoRate").orElse(d.coachCargoRate).forGetter(c -> c.coachCargoRate),
					Codec.INT.fieldOf("coachCooldownSeconds").orElse(d.coachCooldownSeconds).forGetter(c -> c.coachCooldownSeconds)
			).apply(i, Freight::new);
		});
	}

	/** W: the merchant's rank, the goods encyclopedia and the regional specialties. */
	public static final class Merchant {
		/** W-1: players rise in rank (and get its perks). */
		public boolean ranks = true;
		/** W-1: multiplier of every rank requirement (trade volume, requests, markets, encyclopedia). */
		public double rankRequirementMultiplier = 1.0;
		/** W-1 (peddler): share added to the reward of a cargo crate. */
		public double cargoRewardBonus = 0.1;
		/** W-1 (merchant): employees allowed above staff.maxPerPlayer. */
		public int extraStaff = 1;
		/** W-1 (wealthy merchant): share added to the reward of a delivery request. */
		public double requestRewardBonus = 0.1;
		/** W-1 (great merchant): multiplier of the balance up to which the bank pays interest. */
		public double interestCapMultiplier = 1.5;
		/** W-3: share added to a specialty's price for every 1,000 blocks from the nearest market of its origin. */
		public double specialtyBonusPer1000 = 0.3;
		/** W-3: highest multiplier of a specialty's price far from its origin. */
		public double specialtyMaxMultiplier = 2.0;
		/** W-3 (v1.40): multiplier of a specialty sold in another dimension than its origin's (Nether and End specialties). */
		public double specialtyOtherDimensionMultiplier = 2.5;

		public Merchant() {
		}

		Merchant(boolean ranks, double rankRequirementMultiplier, double cargoRewardBonus, int extraStaff, double requestRewardBonus,
				double interestCapMultiplier, double specialtyBonusPer1000, double specialtyMaxMultiplier, double specialtyOtherDimensionMultiplier) {
			this.ranks = ranks;
			this.rankRequirementMultiplier = rankRequirementMultiplier;
			this.cargoRewardBonus = cargoRewardBonus;
			this.extraStaff = extraStaff;
			this.requestRewardBonus = requestRewardBonus;
			this.interestCapMultiplier = interestCapMultiplier;
			this.specialtyBonusPer1000 = specialtyBonusPer1000;
			this.specialtyMaxMultiplier = specialtyMaxMultiplier;
			this.specialtyOtherDimensionMultiplier = specialtyOtherDimensionMultiplier;
		}

		static final Codec<Merchant> CODEC = RecordCodecBuilder.create(i -> {
			Merchant d = new Merchant();
			return i.group(
					Codec.BOOL.fieldOf("ranks").orElse(d.ranks).forGetter(c -> c.ranks),
					Codec.DOUBLE.fieldOf("rankRequirementMultiplier").orElse(d.rankRequirementMultiplier).forGetter(c -> c.rankRequirementMultiplier),
					Codec.DOUBLE.fieldOf("cargoRewardBonus").orElse(d.cargoRewardBonus).forGetter(c -> c.cargoRewardBonus),
					Codec.INT.fieldOf("extraStaff").orElse(d.extraStaff).forGetter(c -> c.extraStaff),
					Codec.DOUBLE.fieldOf("requestRewardBonus").orElse(d.requestRewardBonus).forGetter(c -> c.requestRewardBonus),
					Codec.DOUBLE.fieldOf("interestCapMultiplier").orElse(d.interestCapMultiplier).forGetter(c -> c.interestCapMultiplier),
					Codec.DOUBLE.fieldOf("specialtyBonusPer1000").orElse(d.specialtyBonusPer1000).forGetter(c -> c.specialtyBonusPer1000),
					Codec.DOUBLE.fieldOf("specialtyMaxMultiplier").orElse(d.specialtyMaxMultiplier).forGetter(c -> c.specialtyMaxMultiplier),
					Codec.DOUBLE.fieldOf("specialtyOtherDimensionMultiplier").orElse(d.specialtyOtherDimensionMultiplier).forGetter(c -> c.specialtyOtherDimensionMultiplier)
			).apply(i, Merchant::new);
		});
	}

	/** Y: guild shares. */
	public static final class Stocks {
		/** The bank tab sells guild shares (shares held can be sold anyway). */
		public boolean enabled = true;
		/** Y-2: the share price every guild starts from (copper). */
		public long initialPrice = 100;
		/** Y-1: fee of every trade, as a share of its amount. */
		public double tradeFee = 0.01;
		/** Y-1: most shares of one guild a player may hold. */
		public int maxSharesPerGuild = 100;
		/** Y-2: how strongly the campaign scores move the price. */
		public double campaignSensitivity = 1.0;
		/** Y-2: the score of one campaign is kept within ± this (log units). */
		public double maxCampaignMove = 0.15;
		/** Y-2: standard deviation of the daily drift of the log price. */
		public double dailyVolatility = 0.03;
		/** Y-4 (v1.24): how strongly the {@code stocks} of the market event definitions move the price. */
		public double eventSensitivity = 1.0;
		/** Y-5 (v1.24): the largest daily log move from trading more or less than usual. */
		public double volumeSensitivity = 0.05;
		/** Y-7 (v2.19): the dividend, as a share of the guild's value (0: none). */
		public double dividendRate = 0.01;
		/** Y-7 (v2.19): days between two dividends. */
		public int dividendDays = 7;

		public Stocks() {
		}

		Stocks(boolean enabled, long initialPrice, double tradeFee, int maxSharesPerGuild, double campaignSensitivity,
				double maxCampaignMove, double dailyVolatility, double eventSensitivity, double volumeSensitivity,
				double dividendRate, int dividendDays) {
			this.enabled = enabled;
			this.initialPrice = initialPrice;
			this.tradeFee = tradeFee;
			this.maxSharesPerGuild = maxSharesPerGuild;
			this.campaignSensitivity = campaignSensitivity;
			this.maxCampaignMove = maxCampaignMove;
			this.dailyVolatility = dailyVolatility;
			this.eventSensitivity = eventSensitivity;
			this.volumeSensitivity = volumeSensitivity;
			this.dividendRate = dividendRate;
			this.dividendDays = dividendDays;
		}

		static final Codec<Stocks> CODEC = RecordCodecBuilder.create(i -> {
			Stocks d = new Stocks();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.LONG.fieldOf("initialPrice").orElse(d.initialPrice).forGetter(c -> c.initialPrice),
					Codec.DOUBLE.fieldOf("tradeFee").orElse(d.tradeFee).forGetter(c -> c.tradeFee),
					Codec.INT.fieldOf("maxSharesPerGuild").orElse(d.maxSharesPerGuild).forGetter(c -> c.maxSharesPerGuild),
					Codec.DOUBLE.fieldOf("campaignSensitivity").orElse(d.campaignSensitivity).forGetter(c -> c.campaignSensitivity),
					Codec.DOUBLE.fieldOf("maxCampaignMove").orElse(d.maxCampaignMove).forGetter(c -> c.maxCampaignMove),
					Codec.DOUBLE.fieldOf("dailyVolatility").orElse(d.dailyVolatility).forGetter(c -> c.dailyVolatility),
					Codec.DOUBLE.fieldOf("eventSensitivity").orElse(d.eventSensitivity).forGetter(c -> c.eventSensitivity),
					Codec.DOUBLE.fieldOf("volumeSensitivity").orElse(d.volumeSensitivity).forGetter(c -> c.volumeSensitivity),
					Codec.DOUBLE.fieldOf("dividendRate").orElse(d.dividendRate).forGetter(c -> c.dividendRate),
					Codec.INT.fieldOf("dividendDays").orElse(d.dividendDays).forGetter(c -> c.dividendDays)
			).apply(i, Stocks::new);
		});
	}

	/** AF (v1.99): the players' companies. */
	public static final class Company {
		/** AF: players can found a company (off: only its funds can be taken back). */
		public boolean enabled = true;
		/** AF: copper for founding one. */
		public long foundingCost = 5_000;
		/** AF: reputation level at the market for founding and for opening a branch. */
		public int minReputationLevel = 2;
		/** AF: the first branch besides the headquarters costs this, each further one this much more. */
		public long branchCost = 2_000;
		/** AF: most branches, the headquarters included (the merchant's rank allows fewer at first). */
		public int maxBranches = 8;
		/** AF: copper a day for each branch besides the headquarters, on days its owner plays. */
		public long branchUpkeep = 80;
		/** AF: copper for moving the headquarters to another branch. */
		public long moveCost = 2_000;
		/** AF: one more employee for this many branches besides the headquarters (0: none). */
		public int branchesPerStaff = 2;
		/** AF: trade points halve in this many days (0: never). */
		public double halfLifeDays = 10;
		/** AF: most trade points a branch makes in a day. */
		public double dailyPoints = 2_000;
		/** AF: multiplier of the trade points of the rival guilds. */
		public double rivalStrength = 1.0;
		/** AF-5: chance a day that a guild challenges a company (0: never). */
		public double matchChancePerDay = 0.3;
		/** AF-5: days between the end of a match (or an offer turned down) and the next offer. */
		public int matchIntervalDays = 7;
		/** AF-5: days a match lasts. */
		public int matchDays = 7;
		/** AF-5: fee in copper for each level of the market (at most half the goal). */
		public long matchFee = 500;
		/** AF-5: multiplier of what must be sold to win. */
		public double matchDifficulty = 1.0;
		/** AF-5 (v2.10): a guild does not challenge where the goal would be lower than this (copper, 0 = any goal). */
		public long matchMinGoal = 500;
		/** AF-10: the day's trade points of the branch at a headquarters with the company's hall × this (more at its higher levels). */
		public double hallDailyMultiplier = 1.5;
		/** AF-10: copper for a statue of the company (0 = free). */
		public long statueCost = 50_000;

		public Company() {
		}

		Company(boolean enabled, long foundingCost, int minReputationLevel, long branchCost, int maxBranches, long branchUpkeep, long moveCost, int branchesPerStaff, double halfLifeDays, double dailyPoints, double rivalStrength,
				double matchChancePerDay, int matchIntervalDays, int matchDays, long matchFee, Later later) {
			this.enabled = enabled;
			this.foundingCost = foundingCost;
			this.minReputationLevel = minReputationLevel;
			this.branchCost = branchCost;
			this.maxBranches = maxBranches;
			this.branchUpkeep = branchUpkeep;
			this.moveCost = moveCost;
			this.branchesPerStaff = branchesPerStaff;
			this.halfLifeDays = halfLifeDays;
			this.dailyPoints = dailyPoints;
			this.rivalStrength = rivalStrength;
			this.matchChancePerDay = matchChancePerDay;
			this.matchIntervalDays = matchIntervalDays;
			this.matchDays = matchDays;
			this.matchFee = matchFee;
			this.matchDifficulty = later.matchDifficulty();
			this.hallDailyMultiplier = later.hallDailyMultiplier();
			this.statueCost = later.statueCost();
			this.matchMinGoal = later.matchMinGoal();
		}

		/** A codec group holds 16 fields at most: the rest, in the same JSON object. */
		private record Later(double matchDifficulty, double hallDailyMultiplier, long statueCost, long matchMinGoal) {
			static MapCodec<Later> codec(Company d) {
				return RecordCodecBuilder.mapCodec(i -> i.group(
						Codec.DOUBLE.fieldOf("matchDifficulty").orElse(d.matchDifficulty).forGetter(Later::matchDifficulty),
						Codec.DOUBLE.fieldOf("hallDailyMultiplier").orElse(d.hallDailyMultiplier).forGetter(Later::hallDailyMultiplier),
						Codec.LONG.fieldOf("statueCost").orElse(d.statueCost).forGetter(Later::statueCost),
						Codec.LONG.fieldOf("matchMinGoal").orElse(d.matchMinGoal).forGetter(Later::matchMinGoal)
				).apply(i, Later::new));
			}
		}

		static final Codec<Company> CODEC = RecordCodecBuilder.create(i -> {
			Company d = new Company();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.LONG.fieldOf("foundingCost").orElse(d.foundingCost).forGetter(c -> c.foundingCost),
					Codec.INT.fieldOf("minReputationLevel").orElse(d.minReputationLevel).forGetter(c -> c.minReputationLevel),
					Codec.LONG.fieldOf("branchCost").orElse(d.branchCost).forGetter(c -> c.branchCost),
					Codec.INT.fieldOf("maxBranches").orElse(d.maxBranches).forGetter(c -> c.maxBranches),
					Codec.LONG.fieldOf("branchUpkeep").orElse(d.branchUpkeep).forGetter(c -> c.branchUpkeep),
					Codec.LONG.fieldOf("moveCost").orElse(d.moveCost).forGetter(c -> c.moveCost),
					Codec.INT.fieldOf("branchesPerStaff").orElse(d.branchesPerStaff).forGetter(c -> c.branchesPerStaff),
					Codec.DOUBLE.fieldOf("halfLifeDays").orElse(d.halfLifeDays).forGetter(c -> c.halfLifeDays),
					Codec.DOUBLE.fieldOf("dailyPoints").orElse(d.dailyPoints).forGetter(c -> c.dailyPoints),
					Codec.DOUBLE.fieldOf("rivalStrength").orElse(d.rivalStrength).forGetter(c -> c.rivalStrength),
					Codec.DOUBLE.fieldOf("matchChancePerDay").orElse(d.matchChancePerDay).forGetter(c -> c.matchChancePerDay),
					Codec.INT.fieldOf("matchIntervalDays").orElse(d.matchIntervalDays).forGetter(c -> c.matchIntervalDays),
					Codec.INT.fieldOf("matchDays").orElse(d.matchDays).forGetter(c -> c.matchDays),
					Codec.LONG.fieldOf("matchFee").orElse(d.matchFee).forGetter(c -> c.matchFee),
					Later.codec(d).forGetter(c -> new Later(c.matchDifficulty, c.hallDailyMultiplier, c.statueCost, c.matchMinGoal))
			).apply(i, Company::new);
		});
	}

	/** Z (v1.25): named residents. */
	public static final class Residents {
		/** Z-1: villagers who come to a market (the inn, fulfilled shortages) get a name and are remembered. */
		public boolean enabled = true;
		/** Z-2: named residents move to more appealing markets nearby. */
		public boolean moving = true;
		/** Z-2: chance per day that one resident of the world moves. */
		public double moveChancePerDay = 0.25;
		/** Z-2: farthest a resident moves (horizontal blocks between the market centers). */
		public int moveRadius = 512;
		/** Z-3: residents can be given their favourite goods and become friends. */
		public boolean friendship = true;
		/** Z-3: friendship points of one gift of the favourite goods (one a day counts). */
		public double giftPoints = 10;
		/** Z-3: friendship points halve in this many days without gifts (0 = never). */
		public double friendshipHalfLifeDays = 30;
		/** Z-3: a resident's own coin prices are this much lower for each friendship level. */
		public double tradeDiscountPerLevel = 0.05;
		/** Z-3: the price bonus at the resident's market for each friendship level (added to the reputation's). */
		public double stallBonusPerLevel = 0.01;

		public Residents() {
		}

		Residents(boolean enabled, boolean moving, double moveChancePerDay, int moveRadius, boolean friendship, double giftPoints,
				double friendshipHalfLifeDays, double tradeDiscountPerLevel, double stallBonusPerLevel) {
			this.enabled = enabled;
			this.moving = moving;
			this.moveChancePerDay = moveChancePerDay;
			this.moveRadius = moveRadius;
			this.friendship = friendship;
			this.giftPoints = giftPoints;
			this.friendshipHalfLifeDays = friendshipHalfLifeDays;
			this.tradeDiscountPerLevel = tradeDiscountPerLevel;
			this.stallBonusPerLevel = stallBonusPerLevel;
		}

		static final Codec<Residents> CODEC = RecordCodecBuilder.create(i -> {
			Residents d = new Residents();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.BOOL.fieldOf("moving").orElse(d.moving).forGetter(c -> c.moving),
					Codec.DOUBLE.fieldOf("moveChancePerDay").orElse(d.moveChancePerDay).forGetter(c -> c.moveChancePerDay),
					Codec.INT.fieldOf("moveRadius").orElse(d.moveRadius).forGetter(c -> c.moveRadius),
					Codec.BOOL.fieldOf("friendship").orElse(d.friendship).forGetter(c -> c.friendship),
					Codec.DOUBLE.fieldOf("giftPoints").orElse(d.giftPoints).forGetter(c -> c.giftPoints),
					Codec.DOUBLE.fieldOf("friendshipHalfLifeDays").orElse(d.friendshipHalfLifeDays).forGetter(c -> c.friendshipHalfLifeDays),
					Codec.DOUBLE.fieldOf("tradeDiscountPerLevel").orElse(d.tradeDiscountPerLevel).forGetter(c -> c.tradeDiscountPerLevel),
					Codec.DOUBLE.fieldOf("stallBonusPerLevel").orElse(d.stallBonusPerLevel).forGetter(c -> c.stallBonusPerLevel)
			).apply(i, Residents::new);
		});
	}

	/** AD (v1.54): settlements founded with a permit. */
	public static final class Settlement {
		/** Settlement permits found settlements (never with market.newMarketRequires = VILLAGE). */
		public boolean enabled = true;
		/** Regular goods a settlement lists. */
		public int goods = 5;
		/** Chance per day that a settler comes while there is a free bed. */
		public double settlerChancePerDay = 0.5;
		/** Added to the chance for each finished building. */
		public double settlerChancePerFacility = 0.15;
		/** Days without a visit, residents or buildings after which a settlement is given up (0 = never). */
		public int abandonDays = 30;
		/** The founder's reputation points when it becomes an ordinary market. */
		public double growReputation = 100;

		public Settlement() {
		}

		Settlement(boolean enabled, int goods, double settlerChancePerDay, double settlerChancePerFacility, int abandonDays, double growReputation) {
			this.enabled = enabled;
			this.goods = goods;
			this.settlerChancePerDay = settlerChancePerDay;
			this.settlerChancePerFacility = settlerChancePerFacility;
			this.abandonDays = abandonDays;
			this.growReputation = growReputation;
		}

		static final Codec<Settlement> CODEC = RecordCodecBuilder.create(i -> {
			Settlement d = new Settlement();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.INT.fieldOf("goods").orElse(d.goods).forGetter(c -> c.goods),
					Codec.DOUBLE.fieldOf("settlerChancePerDay").orElse(d.settlerChancePerDay).forGetter(c -> c.settlerChancePerDay),
					Codec.DOUBLE.fieldOf("settlerChancePerFacility").orElse(d.settlerChancePerFacility).forGetter(c -> c.settlerChancePerFacility),
					Codec.INT.fieldOf("abandonDays").orElse(d.abandonDays).forGetter(c -> c.abandonDays),
					Codec.DOUBLE.fieldOf("growReputation").orElse(d.growReputation).forGetter(c -> c.growReputation)
			).apply(i, Settlement::new);
		});
	}

	/** AA (v1.28): player shops. */
	public static final class Shop {
		/** The shop shelf can be used and villager customers come (shelves keep their goods and takings when OFF). */
		public boolean enabled = true;
		/** AA-2: copper a day the customers spend on one listing priced at the market price (in a level 2 market). */
		public double dailyBudget = 100;
		/** AA-2: share of each sale the owner pays as a fee (it disappears). */
		public double feeRate = 0.05;
		/** AA-2: nobody buys at this many times the market price or more. */
		public double maxPriceRatio = 1.5;

		public Shop() {
		}

		Shop(boolean enabled, double dailyBudget, double feeRate, double maxPriceRatio) {
			this.enabled = enabled;
			this.dailyBudget = dailyBudget;
			this.feeRate = feeRate;
			this.maxPriceRatio = maxPriceRatio;
		}

		static final Codec<Shop> CODEC = RecordCodecBuilder.create(i -> {
			Shop d = new Shop();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.DOUBLE.fieldOf("dailyBudget").orElse(d.dailyBudget).forGetter(c -> c.dailyBudget),
					Codec.DOUBLE.fieldOf("feeRate").orElse(d.feeRate).forGetter(c -> c.feeRate),
					Codec.DOUBLE.fieldOf("maxPriceRatio").orElse(d.maxPriceRatio).forGetter(c -> c.maxPriceRatio)
			).apply(i, Shop::new);
		});
	}

	/** AE (v1.59): auctions on the bulletin board. */
	public static final class Auction {
		/** Markets put rare items up for auction. */
		public boolean enabled = true;
		/** Only markets of this level or higher put lots up. */
		public int minLevel = 2;
		/** Chance a day that a market without a lot puts one up. */
		public double chancePerDay = 0.15;
		/** Mornings until a lot ends (the result comes in the morning report of the last one). */
		public int durationDays = 3;
		/** The opening bid: the item's value times this. */
		public double startRatio = 0.5;
		/** Each bid raises the highest one by at least this share. */
		public double raise = 0.1;
		/** The rival guild pays up to the value times a multiplier between these. */
		public double rivalMin = 0.9;
		public double rivalMax = 1.5;
		/** The items and their values (copper): {@code namespace:item=value}, an enchanted book {@code minecraft:enchanted_book#namespace:enchantment=value}. */
		public List<String> items = new ArrayList<>(List.of("minecraft:elytra=6000", "minecraft:totem_of_undying=1800",
				"minecraft:enchanted_golden_apple=2400", "minecraft:heart_of_the_sea=1500", "minecraft:trident=2400",
				"minecraft:nether_star=3000", "minecraft:enchanted_book#minecraft:mending=1500"));

		public Auction() {
		}

		Auction(boolean enabled, int minLevel, double chancePerDay, int durationDays, double startRatio, double raise, double rivalMin,
				double rivalMax, List<String> items) {
			this.enabled = enabled;
			this.minLevel = minLevel;
			this.chancePerDay = chancePerDay;
			this.durationDays = durationDays;
			this.startRatio = startRatio;
			this.raise = raise;
			this.rivalMin = rivalMin;
			this.rivalMax = rivalMax;
			this.items = new ArrayList<>(items);
		}

		static final Codec<Auction> CODEC = RecordCodecBuilder.create(i -> {
			Auction d = new Auction();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.INT.fieldOf("minLevel").orElse(d.minLevel).forGetter(c -> c.minLevel),
					Codec.DOUBLE.fieldOf("chancePerDay").orElse(d.chancePerDay).forGetter(c -> c.chancePerDay),
					Codec.INT.fieldOf("durationDays").orElse(d.durationDays).forGetter(c -> c.durationDays),
					Codec.DOUBLE.fieldOf("startRatio").orElse(d.startRatio).forGetter(c -> c.startRatio),
					Codec.DOUBLE.fieldOf("raise").orElse(d.raise).forGetter(c -> c.raise),
					Codec.DOUBLE.fieldOf("rivalMin").orElse(d.rivalMin).forGetter(c -> c.rivalMin),
					Codec.DOUBLE.fieldOf("rivalMax").orElse(d.rivalMax).forGetter(c -> c.rivalMax),
					Codec.STRING.listOf().fieldOf("items").orElse(d.items).forGetter(c -> c.items)
			).apply(i, Auction::new);
		});
	}

	/** AB (v1.35): adventures. */
	public static final class Adventure {
		/** AB-2: markets post bounty and exploration requests. */
		public boolean requests = true;
		/** AB-2: adventure requests per market, on top of quest.maxPerMarket and the transport requests (0 = none). */
		public int requestsPerMarket = 1;
		/** AB-2: chance that a free adventure slot gets a request at each refresh. */
		public double requestChance = 0.6;
		/** AB-2: share of the adventure requests that are bounties (the rest explore), when both can be made. */
		public double bountyShare = 0.4;
		/** AB-2: in-game days an adventure request stays. */
		public double durationDays = 5.0;
		/** AB-2: structure searches a day on the whole server (they are slow), 0 = no adventure requests. */
		public int searchesPerDay = 8;
		/** AB-2: how far a structure is searched for (cells of the structure's spacing, like the explorer maps; not chunks). */
		public int searchRadiusChunks = 50;
		/** AB-2: the target lies at least this far from the market (blocks). */
		public double minDistance = 150;
		/** AB-2 (v1.85): the targets of the requests and the maps of the map shop lie at most this far from the market (blocks). */
		public int maxDistance = 3000;
		/** AB-2: structures an exploration request may send players to (those of the market's dimension are used). */
		public List<String> exploreStructures = new ArrayList<>(List.of("minecraft:desert_pyramid", "minecraft:jungle_pyramid",
				"minecraft:igloo", "minecraft:swamp_hut", "minecraft:shipwreck", "minecraft:ocean_ruin_cold", "minecraft:ocean_ruin_warm",
				"minecraft:trail_ruins", "minecraft:trial_chambers", "minecraft:ancient_city", "minecraft:monument", "minecraft:mansion",
				"minecraft:fortress", "minecraft:bastion_remnant"));
		/** AB-2: structures a bounty request asks to clear. */
		public List<String> bountyStructures = new ArrayList<>(List.of("minecraft:pillager_outpost"));
		/** AB-2: raiders to defeat near the target for a bounty. */
		public int bountyKills = 5;
		/** AB-2: kills count within this many blocks (horizontally) of the bounty's target. */
		public double bountyRadius = 80;
		/** AB-2: reward of an exploration / bounty request at the market, grown by perThousandBlocks of the distance. */
		public double exploreReward = 150;
		public double bountyReward = 250;
		public double rewardPerThousandBlocks = 1.0;
		public double rewardMaxMultiplier = 3.0;
		/** AB-3: a player who wins a raid near a market (a hero of the village) gets these. */
		public long raidReward = 300;
		public double raidReputation = 100;
		public double raidDevelopment = 300;
		/** AB-4: the player who founds a market by opening a village stall first gets these. */
		public boolean discovery = true;
		public double discoveryReward = 100;
		public double discoveryPerThousandBlocks = 100;
		public double discoveryMaxReward = 600;
		public double discoveryReputation = 50;
		/** AB-7 (v1.36): villagers dying near a market (not killed by players) make it call for relief. */
		public boolean relief = true;
		/** AB-7: villagers that die within a day near a market before it calls for relief. */
		public int reliefDeaths = 2;
		/** AB-7: goods a call for relief asks for (one relief request each). */
		public int reliefGoods = 2;
		/** AB-7: value of one relief request at its base price (copper); the quantity is this ÷ the base price. */
		public double reliefValue = 1500;
		/** AB-7: in-game days a call for relief lasts. */
		public double reliefDays = 3.0;
		/** AB-7 (v1.89): in-game days after the last delivery of relief before the market calls for it again (0 = at once). */
		public double reliefCooldownDays = 7.0;
		/** AB-7: coins paid per delivered unit, × its base price. */
		public double reliefRewardRatio = 1.2;
		/** AB-7: reputation of a delivery, × the reputation of selling as much (reputation.pointsPerCoin). */
		public double reliefReputationMultiplier = 3.0;
		/** AB-7: development points when a relief request is filled, × its value, shared by who delivered. */
		public double reliefDevelopmentRatio = 1.0;
		/** AB-7: vigor (K-2) the village gets back when a relief request is filled. */
		public double reliefVigor = 20;
		/** AB-8 (v1.36): the boards tell rumours of far markets short of goods. */
		public boolean rumors = true;
		/** AB-8: rumours come from markets up to this far (blocks), beyond the board's radius. */
		public double rumorRadius = 2000;
		/** AB-8: rumours on a board at most. */
		public int rumorCount = 2;
		/** AB-9 (v1.37): a collector at the markets posts requests for rare items that are not goods. */
		public boolean collector = true;
		/** AB-9: chance that a free request slot of a market gets a collector's request (one at a time per market). */
		public double collectorChance = 0.2;
		/** AB-9: the value of what a collector wants, × the list of design AB-9 (the reward comes from it). */
		public double collectorValue = 1.0;
		/** AB-9 (v1.42): items the collectors want most each week (shown on the board; 0 = none). */
		public int collectorWeeklyItems = 3;
		/** AB-9 (v1.42): the value of a request for one of the week's items × this. */
		public double collectorWeeklyMultiplier = 1.5;
		/**
		 * AB-2 (v1.42): an exploration asks for one relic of its structure as an extra (AB-10's table); bringing it back
		 * pays the reward × this × the relic's factor more (0 = no extras).
		 */
		public double exploreBonusShare = 0.5;
		/** AB-14 (v1.44): the request tab sells explorer maps to structures of exploreStructures (the map shop). */
		public boolean mapShop = true;
		/** AB-14: maps a market offers a day (each to a different kind of structure). */
		public int mapOffers = 2;
		/** AB-14: price of a map (copper), grown with the distance like exploreReward (rewardPerThousandBlocks, rewardMaxMultiplier). */
		public double mapPrice = 80;
		/** AB-14: structure searches for the map offers a day of the market clock on the whole server (apart from searchesPerDay). */
		public int mapSearchesPerDay = 16;
		/** AB-9: chance of ancient coins in ruins' chests and suspicious sand and gravel, × the rates of design AB-9 (0 = none). */
		public double ancientCoins = 1.0;
		/** AB-15 (v1.45): chance of antiques in ruins' chests and suspicious sand and gravel, × the rates of design AB-15 (0 = none). */
		public double antiques = 1.0;
		/** AB-10 (v1.38): share of the exploration requests that ask to bring back a relic of the structure (when it has one). */
		public double relicShare = 0.5;
		/** AB-10: reward of a relic request at the market (× the relic's factor), grown with the distance like exploreReward. */
		public double relicReward = 300;
		/** AB-11 (v1.40): markets near a dangerous structure are frontier markets (supplies fetch more). */
		public boolean frontier = true;
		/** AB-11: the structures that make a market near them a frontier market. */
		public List<String> frontierStructures = new ArrayList<>(List.of("minecraft:fortress", "minecraft:bastion_remnant",
				"minecraft:ancient_city", "minecraft:mansion"));
		/** AB-11: blocks from the market's center to the structure. */
		public int frontierRadius = 160;
		/** AB-11: multiplier of B of the supplies (item tag ak_trade_expansion:frontier_supplies) at a frontier market. */
		public double frontierMultiplier = 1.5;
		/** AB-11: supplies a frontier market deals in over D-4's count (chosen before the profile's goods). */
		public int frontierExtraGoods = 2;
		/** AB-12 (v1.40): development points the donor puts into the market for each new exhibit of its museum. */
		public double museumDevelopment = 40;
		/** AB-12: reputation points with the market for each new exhibit. */
		public double museumReputation = 10;
		/** AB-12: the development points and reputation of a new exhibit × this when it completes a section of the museum. */
		public double museumCollectionMultiplier = 10;
		/** AB-12 (v1.46): the museum's fame: reputation gains at its market grow by this × exhibits. */
		public double museumFamePerExhibit = 0.01;
		/** AB-12 (v1.46): the most the museum's fame adds to reputation gains (0.5 = +50%). */
		public double museumFameMax = 0.5;
		/** AB-16 (v1.47): some markets pay more for what adventurers bring back (Nether goods near a portal, relics at a museum, mob drops at a frontier). */
		public boolean haul = true;
		/** AB-16: blocks from an Overworld market's center to a lit Nether portal for its Nether goods to fetch more. */
		public int haulPortalRadius = 128;
		/** AB-16: multiplier of B of the Nether's goods at an Overworld market near a Nether portal. */
		public double haulNetherMultiplier = 1.3;
		/** AB-16: multiplier of B of the relics at a market with a museum. */
		public double haulRelicMultiplier = 1.25;
		/** AB-16: multiplier of B of the mob drops at a frontier market (less: mobs can be hunted again). */
		public double haulMobMultiplier = 1.15;
		/** AB-17 (v1.58): some adventure requests ask to escort a wandering trader to another market. */
		public boolean escort = true;
		/** AB-17: share of the adventure requests that are escorts (when another market is in reach). */
		public double escortShare = 0.3;
		/** AB-17: the destination is at least this far (blocks). */
		public double escortMinDistance = 160;
		/** AB-17: the destination is at most this far (blocks). */
		public double escortMaxDistance = 800;
		/** AB-17: reward of an escort (copper), grown with the distance like exploreReward. */
		public double escortReward = 200;
		/** AB-17: raiders attack the trader this many times on the way (spread over the distance). */
		public int escortAmbushes = 2;
		/** AB-17: raiders of one attack. */
		public int escortRaiders = 3;
		/** AB-17: the trader sells this much cheaper at the destination (0.5 = half price). */
		public double escortDiscount = 0.5;
		/** AB-17: days the trader stays at the destination. */
		public double escortStayDays = 1.0;
		/**
		 * AB-19 (v1.60): finds from ruins carry where they were found and sell for more far from there. Off by default since
		 * v1.82: items with different records do not stack.
		 */
		public boolean provenance = false;
		/** AB-19: the price of a find rises by this share for each 1,000 blocks from where it was found. */
		public double provenancePerThousand = 0.25;
		/** AB-19: at most this multiple of the price (also for a find from another dimension). */
		public double provenanceMax = 1.5;
		/** AB-20 (v1.62): a market with a cartographer buys walked maps for the land no sold map showed yet. */
		public boolean surveyMaps = true;
		/** AB-20: copper for each chunk of new land on a sold map. */
		public double surveyPricePerChunk = 0.5;
		/** AB-20: at most this much copper for one map. */
		public double surveyMaxPerMap = 1000;
		/** AB-20 (v1.69): land pays this share more for each 1,000 blocks from the market. */
		public double surveyDistancePerThousand = 0.5;
		/** AB-20 (v1.69): at most this multiple for the distance. */
		public double surveyDistanceMax = 2.0;
		/** AB-20 (v1.69): maps of the Nether pay this many times. */
		public double surveyNetherMultiplier = 3.0;
		/** AB-20 (v1.69): maps of the End pay this many times. */
		public double surveyEndMultiplier = 1.5;
		/** v1.63 (AB-10): a relic request (and an exploration's extra items) counts only finds of its ruin (their provenance, AB-19). Only while {@link #provenance} is on. */
		public boolean relicProvenance = true;
		/** v1.82: {@link #relicProvenance} as it works: without records nothing could count. */
		public boolean relicsFromTheirRuin() {
			return provenance && relicProvenance;
		}

		/** v1.63: a find counts when it was found within this many blocks of the request's target. */
		public double relicProvenanceRadius = 160;
		/** AB-21 (v1.65): villages with a museum or the trait of learning have an appraiser who buys antiques. */
		public boolean antiqueAppraisal = true;
		/** AB-21: the appraiser pays the base price times this. */
		public double antiquePriceMultiplier = 1.5;
		/** AB-21: one of each antique of an age sold together brings this many times more. */
		public double antiqueSetMultiplier = 1.5;
		/** AB-21: antiques the appraiser of one market buys a day. */
		public int antiquesPerDay = 6;
		/** AB-22 (v1.71): expeditions to the resource worlds of AK Spare Earth (nothing without that mod). */
		public boolean expeditions = true;
		/** AB-22: share of the adventure requests that ask for an expedition. */
		public double expeditionShare = 0.25;
		/** AB-22: structures the expeditions look for (those the resource world or resource Nether has). */
		public List<String> expeditionStructures = new ArrayList<>(List.of("minecraft:desert_pyramid", "minecraft:jungle_pyramid",
				"minecraft:igloo", "minecraft:swamp_hut", "minecraft:pillager_outpost", "minecraft:trial_chambers", "minecraft:ancient_city",
				"minecraft:monument", "minecraft:mansion", "minecraft:fortress", "minecraft:bastion_remnant"));
		/** AB-22: copper for an expedition request. */
		public double expeditionReward = 500;
		/** AB-22: copper for finding a kind of structure for the first time in a generation (0: only the news). */
		public double expeditionDiscoveryReward = 100;
		/** AB-22: minutes an expedition permit lets its holder stay longer. */
		public int expeditionPermitMinutes = 30;
		/** AB-23 (v1.72): a resource world made with a theme moves prices around the markets for some days. */
		public boolean expeditionThemeEvents = true;
		/** AB-23: multiplies {@link #expeditionDiscoveryReward} in a generation with the theme "ruins". */
		public double expeditionRuinsMultiplier = 2;
		/** AB-24 (v1.74): a camp with a stall is set up near the first player in each generation of a resource world. */
		public boolean expeditionCamp = true;
		/** AB-24: multiplier of the price of the supplies at a camp. */
		public double campSupplyMultiplier = 1.4;
		/** AB-24: multiplier of the price of everything else (the finds it buys) at a camp. */
		public double campFindMultiplier = 0.7;
		/** AB-25 (v1.75): things lost by dying in a resource world: the insurance keeps them, or they are fetched for a fee. */
		public boolean recovery = true;
		/** AB-25: the fee for fetching: this much, and a share of what the things are worth, at most the maximum (copper). */
		public double recoveryBaseFee = 50;
		public double recoveryFeeRate = 0.2;
		public double recoveryMaxFee = 1000;

		public Adventure() {
		}

		static final Codec<Adventure> CODEC = Codec.mapPair(Part1.CODEC, Codec.mapPair(Part2.CODEC, Codec.mapPair(Part3.CODEC,
				Codec.mapPair(Part4.CODEC, Codec.mapPair(Part5.CODEC, Codec.mapPair(Part6.CODEC,
				Codec.mapPair(Part7.CODEC, Part8.CODEC))))))).xmap(pair -> {
			Adventure a = new Adventure();
			pair.getFirst().apply(a);
			pair.getSecond().getFirst().apply(a);
			pair.getSecond().getSecond().getFirst().apply(a);
			pair.getSecond().getSecond().getSecond().getFirst().apply(a);
			pair.getSecond().getSecond().getSecond().getSecond().getFirst().apply(a);
			pair.getSecond().getSecond().getSecond().getSecond().getSecond().getFirst().apply(a);
			pair.getSecond().getSecond().getSecond().getSecond().getSecond().getSecond().getFirst().apply(a);
			pair.getSecond().getSecond().getSecond().getSecond().getSecond().getSecond().getSecond().apply(a);
			return a;
		}, a -> Pair.of(Part1.of(a), Pair.of(Part2.of(a), Pair.of(Part3.of(a), Pair.of(Part4.of(a), Pair.of(Part5.of(a),
				Pair.of(Part6.of(a), Pair.of(Part7.of(a), Part8.of(a))))))))).codec();

		/** The fields after Part7: the themes of the resource worlds (AB-23, v1.72), the camp there (AB-24, v1.74), things lost there (AB-25, v1.75). */
		private record Part8(boolean expeditionThemeEvents, double expeditionRuinsMultiplier, boolean expeditionCamp, double campSupplyMultiplier,
				double campFindMultiplier, boolean recovery, double recoveryBaseFee, double recoveryFeeRate, double recoveryMaxFee) {
			static final MapCodec<Part8> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Adventure d = new Adventure();
				return i.group(
						Codec.BOOL.fieldOf("expeditionThemeEvents").orElse(d.expeditionThemeEvents).forGetter(Part8::expeditionThemeEvents),
						Codec.DOUBLE.fieldOf("expeditionRuinsMultiplier").orElse(d.expeditionRuinsMultiplier).forGetter(Part8::expeditionRuinsMultiplier),
						Codec.BOOL.fieldOf("expeditionCamp").orElse(d.expeditionCamp).forGetter(Part8::expeditionCamp),
						Codec.DOUBLE.fieldOf("campSupplyMultiplier").orElse(d.campSupplyMultiplier).forGetter(Part8::campSupplyMultiplier),
						Codec.DOUBLE.fieldOf("campFindMultiplier").orElse(d.campFindMultiplier).forGetter(Part8::campFindMultiplier),
						Codec.BOOL.fieldOf("recovery").orElse(d.recovery).forGetter(Part8::recovery),
						Codec.DOUBLE.fieldOf("recoveryBaseFee").orElse(d.recoveryBaseFee).forGetter(Part8::recoveryBaseFee),
						Codec.DOUBLE.fieldOf("recoveryFeeRate").orElse(d.recoveryFeeRate).forGetter(Part8::recoveryFeeRate),
						Codec.DOUBLE.fieldOf("recoveryMaxFee").orElse(d.recoveryMaxFee).forGetter(Part8::recoveryMaxFee)
				).apply(i, Part8::new);
			});

			static Part8 of(Adventure a) {
				return new Part8(a.expeditionThemeEvents, a.expeditionRuinsMultiplier, a.expeditionCamp, a.campSupplyMultiplier, a.campFindMultiplier,
						a.recovery, a.recoveryBaseFee, a.recoveryFeeRate, a.recoveryMaxFee);
			}

			void apply(Adventure a) {
				a.expeditionThemeEvents = expeditionThemeEvents;
				a.expeditionRuinsMultiplier = expeditionRuinsMultiplier;
				a.expeditionCamp = expeditionCamp;
				a.campSupplyMultiplier = campSupplyMultiplier;
				a.campFindMultiplier = campFindMultiplier;
				a.recovery = recovery;
				a.recoveryBaseFee = recoveryBaseFee;
				a.recoveryFeeRate = recoveryFeeRate;
				a.recoveryMaxFee = recoveryMaxFee;
			}
		}

		/** The fields after Part6: the relics found at the request's ruin (v1.63), the appraiser (AB-21, v1.65), the expeditions (AB-22, v1.71). */
		private record Part7(boolean relicProvenance, double relicProvenanceRadius, boolean antiqueAppraisal, double antiquePriceMultiplier,
				double antiqueSetMultiplier, int antiquesPerDay, double surveyDistancePerThousand, double surveyDistanceMax,
				double surveyNetherMultiplier, double surveyEndMultiplier, boolean expeditions, double expeditionShare,
				List<String> expeditionStructures, double expeditionReward, double expeditionDiscoveryReward, int expeditionPermitMinutes) {
			static final MapCodec<Part7> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Adventure d = new Adventure();
				return i.group(
						Codec.BOOL.fieldOf("relicProvenance").orElse(d.relicProvenance).forGetter(Part7::relicProvenance),
						Codec.DOUBLE.fieldOf("relicProvenanceRadius").orElse(d.relicProvenanceRadius).forGetter(Part7::relicProvenanceRadius),
						Codec.BOOL.fieldOf("antiqueAppraisal").orElse(d.antiqueAppraisal).forGetter(Part7::antiqueAppraisal),
						Codec.DOUBLE.fieldOf("antiquePriceMultiplier").orElse(d.antiquePriceMultiplier).forGetter(Part7::antiquePriceMultiplier),
						Codec.DOUBLE.fieldOf("antiqueSetMultiplier").orElse(d.antiqueSetMultiplier).forGetter(Part7::antiqueSetMultiplier),
						Codec.INT.fieldOf("antiquesPerDay").orElse(d.antiquesPerDay).forGetter(Part7::antiquesPerDay),
						Codec.DOUBLE.fieldOf("surveyDistancePerThousand").orElse(d.surveyDistancePerThousand).forGetter(Part7::surveyDistancePerThousand),
						Codec.DOUBLE.fieldOf("surveyDistanceMax").orElse(d.surveyDistanceMax).forGetter(Part7::surveyDistanceMax),
						Codec.DOUBLE.fieldOf("surveyNetherMultiplier").orElse(d.surveyNetherMultiplier).forGetter(Part7::surveyNetherMultiplier),
						Codec.DOUBLE.fieldOf("surveyEndMultiplier").orElse(d.surveyEndMultiplier).forGetter(Part7::surveyEndMultiplier),
						Codec.BOOL.fieldOf("expeditions").orElse(d.expeditions).forGetter(Part7::expeditions),
						Codec.DOUBLE.fieldOf("expeditionShare").orElse(d.expeditionShare).forGetter(Part7::expeditionShare),
						Codec.STRING.listOf().fieldOf("expeditionStructures").orElse(d.expeditionStructures).forGetter(Part7::expeditionStructures),
						Codec.DOUBLE.fieldOf("expeditionReward").orElse(d.expeditionReward).forGetter(Part7::expeditionReward),
						Codec.DOUBLE.fieldOf("expeditionDiscoveryReward").orElse(d.expeditionDiscoveryReward).forGetter(Part7::expeditionDiscoveryReward),
						Codec.INT.fieldOf("expeditionPermitMinutes").orElse(d.expeditionPermitMinutes).forGetter(Part7::expeditionPermitMinutes)
				).apply(i, Part7::new);
			});

			static Part7 of(Adventure a) {
				return new Part7(a.relicProvenance, a.relicProvenanceRadius, a.antiqueAppraisal, a.antiquePriceMultiplier, a.antiqueSetMultiplier,
						a.antiquesPerDay, a.surveyDistancePerThousand, a.surveyDistanceMax, a.surveyNetherMultiplier, a.surveyEndMultiplier,
						a.expeditions, a.expeditionShare, List.copyOf(a.expeditionStructures), a.expeditionReward, a.expeditionDiscoveryReward,
						a.expeditionPermitMinutes);
			}

			void apply(Adventure a) {
				a.relicProvenance = relicProvenance;
				a.relicProvenanceRadius = relicProvenanceRadius;
				a.antiqueAppraisal = antiqueAppraisal;
				a.antiquePriceMultiplier = antiquePriceMultiplier;
				a.antiqueSetMultiplier = antiqueSetMultiplier;
				a.antiquesPerDay = antiquesPerDay;
				a.surveyDistancePerThousand = surveyDistancePerThousand;
				a.surveyDistanceMax = surveyDistanceMax;
				a.surveyNetherMultiplier = surveyNetherMultiplier;
				a.surveyEndMultiplier = surveyEndMultiplier;
				a.expeditions = expeditions;
				a.expeditionShare = expeditionShare;
				a.expeditionStructures = new ArrayList<>(expeditionStructures);
				a.expeditionReward = expeditionReward;
				a.expeditionDiscoveryReward = expeditionDiscoveryReward;
				a.expeditionPermitMinutes = expeditionPermitMinutes;
			}
		}

		/** The fields after Part5: the escorts (AB-17, v1.58), the provenance of finds (AB-19, v1.60), the surveyed maps (AB-20, v1.62). */
		private record Part6(boolean escort, double escortShare, double escortMinDistance, double escortMaxDistance, double escortReward,
				int escortAmbushes, int escortRaiders, double escortDiscount, double escortStayDays, boolean provenance, double provenancePerThousand,
				double provenanceMax, boolean surveyMaps, double surveyPricePerChunk, double surveyMaxPerMap) {
			static final MapCodec<Part6> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Adventure d = new Adventure();
				return i.group(
						Codec.BOOL.fieldOf("escort").orElse(d.escort).forGetter(Part6::escort),
						Codec.DOUBLE.fieldOf("escortShare").orElse(d.escortShare).forGetter(Part6::escortShare),
						Codec.DOUBLE.fieldOf("escortMinDistance").orElse(d.escortMinDistance).forGetter(Part6::escortMinDistance),
						Codec.DOUBLE.fieldOf("escortMaxDistance").orElse(d.escortMaxDistance).forGetter(Part6::escortMaxDistance),
						Codec.DOUBLE.fieldOf("escortReward").orElse(d.escortReward).forGetter(Part6::escortReward),
						Codec.INT.fieldOf("escortAmbushes").orElse(d.escortAmbushes).forGetter(Part6::escortAmbushes),
						Codec.INT.fieldOf("escortRaiders").orElse(d.escortRaiders).forGetter(Part6::escortRaiders),
						Codec.DOUBLE.fieldOf("escortDiscount").orElse(d.escortDiscount).forGetter(Part6::escortDiscount),
						Codec.DOUBLE.fieldOf("escortStayDays").orElse(d.escortStayDays).forGetter(Part6::escortStayDays),
						Codec.BOOL.fieldOf("provenance").orElse(d.provenance).forGetter(Part6::provenance),
						Codec.DOUBLE.fieldOf("provenancePerThousand").orElse(d.provenancePerThousand).forGetter(Part6::provenancePerThousand),
						Codec.DOUBLE.fieldOf("provenanceMax").orElse(d.provenanceMax).forGetter(Part6::provenanceMax),
						Codec.BOOL.fieldOf("surveyMaps").orElse(d.surveyMaps).forGetter(Part6::surveyMaps),
						Codec.DOUBLE.fieldOf("surveyPricePerChunk").orElse(d.surveyPricePerChunk).forGetter(Part6::surveyPricePerChunk),
						Codec.DOUBLE.fieldOf("surveyMaxPerMap").orElse(d.surveyMaxPerMap).forGetter(Part6::surveyMaxPerMap)
				).apply(i, Part6::new);
			});

			static Part6 of(Adventure a) {
				return new Part6(a.escort, a.escortShare, a.escortMinDistance, a.escortMaxDistance, a.escortReward, a.escortAmbushes, a.escortRaiders,
						a.escortDiscount, a.escortStayDays, a.provenance, a.provenancePerThousand, a.provenanceMax, a.surveyMaps,
						a.surveyPricePerChunk, a.surveyMaxPerMap);
			}

			void apply(Adventure a) {
				a.escort = escort;
				a.escortShare = escortShare;
				a.escortMinDistance = escortMinDistance;
				a.escortMaxDistance = escortMaxDistance;
				a.escortReward = escortReward;
				a.escortAmbushes = escortAmbushes;
				a.escortRaiders = escortRaiders;
				a.escortDiscount = escortDiscount;
				a.escortStayDays = escortStayDays;
				a.provenance = provenance;
				a.provenancePerThousand = provenancePerThousand;
				a.provenanceMax = provenanceMax;
				a.surveyMaps = surveyMaps;
				a.surveyPricePerChunk = surveyPricePerChunk;
				a.surveyMaxPerMap = surveyMaxPerMap;
			}
		}

		/** The fields after Part4's 16: the extras of the explorations (AB-2, v1.42), the map shop (AB-14, v1.44), the antiques (AB-15, v1.45), the museum's fame (AB-12, v1.46), the hauls (AB-16, v1.47), the farthest target (AB-2, v1.85). */
		private record Part5(double exploreBonusShare, boolean mapShop, int mapOffers, double mapPrice, int mapSearchesPerDay, double antiques,
				double museumFamePerExhibit, double museumFameMax, boolean haul, int haulPortalRadius, double haulNetherMultiplier,
				double haulRelicMultiplier, double haulMobMultiplier, int maxDistance) {
			static final MapCodec<Part5> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Adventure d = new Adventure();
				return i.group(
						Codec.DOUBLE.fieldOf("exploreBonusShare").orElse(d.exploreBonusShare).forGetter(Part5::exploreBonusShare),
						Codec.BOOL.fieldOf("mapShop").orElse(d.mapShop).forGetter(Part5::mapShop),
						Codec.INT.fieldOf("mapOffers").orElse(d.mapOffers).forGetter(Part5::mapOffers),
						Codec.DOUBLE.fieldOf("mapPrice").orElse(d.mapPrice).forGetter(Part5::mapPrice),
						Codec.INT.fieldOf("mapSearchesPerDay").orElse(d.mapSearchesPerDay).forGetter(Part5::mapSearchesPerDay),
						Codec.DOUBLE.fieldOf("antiques").orElse(d.antiques).forGetter(Part5::antiques),
						Codec.DOUBLE.fieldOf("museumFamePerExhibit").orElse(d.museumFamePerExhibit).forGetter(Part5::museumFamePerExhibit),
						Codec.DOUBLE.fieldOf("museumFameMax").orElse(d.museumFameMax).forGetter(Part5::museumFameMax),
						Codec.BOOL.fieldOf("haul").orElse(d.haul).forGetter(Part5::haul),
						Codec.INT.fieldOf("haulPortalRadius").orElse(d.haulPortalRadius).forGetter(Part5::haulPortalRadius),
						Codec.DOUBLE.fieldOf("haulNetherMultiplier").orElse(d.haulNetherMultiplier).forGetter(Part5::haulNetherMultiplier),
						Codec.DOUBLE.fieldOf("haulRelicMultiplier").orElse(d.haulRelicMultiplier).forGetter(Part5::haulRelicMultiplier),
						Codec.DOUBLE.fieldOf("haulMobMultiplier").orElse(d.haulMobMultiplier).forGetter(Part5::haulMobMultiplier),
						Codec.INT.fieldOf("maxDistance").orElse(d.maxDistance).forGetter(Part5::maxDistance)
				).apply(i, Part5::new);
			});

			static Part5 of(Adventure a) {
				return new Part5(a.exploreBonusShare, a.mapShop, a.mapOffers, a.mapPrice, a.mapSearchesPerDay, a.antiques, a.museumFamePerExhibit, a.museumFameMax,
					a.haul, a.haulPortalRadius, a.haulNetherMultiplier, a.haulRelicMultiplier, a.haulMobMultiplier, a.maxDistance);
			}

			void apply(Adventure a) {
				a.exploreBonusShare = exploreBonusShare;
				a.mapShop = mapShop;
				a.mapOffers = mapOffers;
				a.mapPrice = mapPrice;
				a.mapSearchesPerDay = mapSearchesPerDay;
				a.antiques = antiques;
				a.museumFamePerExhibit = museumFamePerExhibit;
				a.museumFameMax = museumFameMax;
				a.haul = haul;
				a.haulPortalRadius = haulPortalRadius;
				a.haulNetherMultiplier = haulNetherMultiplier;
				a.haulRelicMultiplier = haulRelicMultiplier;
				a.haulMobMultiplier = haulMobMultiplier;
				a.maxDistance = maxDistance;
			}
		}

		/** The fields of the requests (the record codec takes 16 at most). */
		private record Part1(boolean requests, int requestsPerMarket, double requestChance, double bountyShare, double durationDays,
				int searchesPerDay, int searchRadiusChunks, double minDistance, List<String> exploreStructures, List<String> bountyStructures,
				int bountyKills, double bountyRadius, double exploreReward, double bountyReward, double rewardPerThousandBlocks,
				double rewardMaxMultiplier) {
			static final MapCodec<Part1> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Adventure d = new Adventure();
				return i.group(
						Codec.BOOL.fieldOf("requests").orElse(d.requests).forGetter(Part1::requests),
						Codec.INT.fieldOf("requestsPerMarket").orElse(d.requestsPerMarket).forGetter(Part1::requestsPerMarket),
						Codec.DOUBLE.fieldOf("requestChance").orElse(d.requestChance).forGetter(Part1::requestChance),
						Codec.DOUBLE.fieldOf("bountyShare").orElse(d.bountyShare).forGetter(Part1::bountyShare),
						Codec.DOUBLE.fieldOf("durationDays").orElse(d.durationDays).forGetter(Part1::durationDays),
						Codec.INT.fieldOf("searchesPerDay").orElse(d.searchesPerDay).forGetter(Part1::searchesPerDay),
						Codec.INT.fieldOf("searchRadiusChunks").orElse(d.searchRadiusChunks).forGetter(Part1::searchRadiusChunks),
						Codec.DOUBLE.fieldOf("minDistance").orElse(d.minDistance).forGetter(Part1::minDistance),
						Codec.STRING.listOf().fieldOf("exploreStructures").orElse(d.exploreStructures).forGetter(Part1::exploreStructures),
						Codec.STRING.listOf().fieldOf("bountyStructures").orElse(d.bountyStructures).forGetter(Part1::bountyStructures),
						Codec.INT.fieldOf("bountyKills").orElse(d.bountyKills).forGetter(Part1::bountyKills),
						Codec.DOUBLE.fieldOf("bountyRadius").orElse(d.bountyRadius).forGetter(Part1::bountyRadius),
						Codec.DOUBLE.fieldOf("exploreReward").orElse(d.exploreReward).forGetter(Part1::exploreReward),
						Codec.DOUBLE.fieldOf("bountyReward").orElse(d.bountyReward).forGetter(Part1::bountyReward),
						Codec.DOUBLE.fieldOf("rewardPerThousandBlocks").orElse(d.rewardPerThousandBlocks).forGetter(Part1::rewardPerThousandBlocks),
						Codec.DOUBLE.fieldOf("rewardMaxMultiplier").orElse(d.rewardMaxMultiplier).forGetter(Part1::rewardMaxMultiplier)
				).apply(i, Part1::new);
			});

			static Part1 of(Adventure a) {
				return new Part1(a.requests, a.requestsPerMarket, a.requestChance, a.bountyShare, a.durationDays, a.searchesPerDay,
						a.searchRadiusChunks, a.minDistance, List.copyOf(a.exploreStructures), List.copyOf(a.bountyStructures), a.bountyKills,
						a.bountyRadius, a.exploreReward, a.bountyReward, a.rewardPerThousandBlocks, a.rewardMaxMultiplier);
			}

			void apply(Adventure a) {
				a.requests = requests;
				a.requestsPerMarket = requestsPerMarket;
				a.requestChance = requestChance;
				a.bountyShare = bountyShare;
				a.durationDays = durationDays;
				a.searchesPerDay = searchesPerDay;
				a.searchRadiusChunks = searchRadiusChunks;
				a.minDistance = minDistance;
				a.exploreStructures = new ArrayList<>(exploreStructures);
				a.bountyStructures = new ArrayList<>(bountyStructures);
				a.bountyKills = bountyKills;
				a.bountyRadius = bountyRadius;
				a.exploreReward = exploreReward;
				a.bountyReward = bountyReward;
				a.rewardPerThousandBlocks = rewardPerThousandBlocks;
				a.rewardMaxMultiplier = rewardMaxMultiplier;
			}
		}

		/** The fields of raids and finding villages. */
		private record Part2(long raidReward, double raidReputation, double raidDevelopment, boolean discovery, double discoveryReward,
				double discoveryPerThousandBlocks, double discoveryMaxReward, double discoveryReputation) {
			static final MapCodec<Part2> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Adventure d = new Adventure();
				return i.group(
						Codec.LONG.fieldOf("raidReward").orElse(d.raidReward).forGetter(Part2::raidReward),
						Codec.DOUBLE.fieldOf("raidReputation").orElse(d.raidReputation).forGetter(Part2::raidReputation),
						Codec.DOUBLE.fieldOf("raidDevelopment").orElse(d.raidDevelopment).forGetter(Part2::raidDevelopment),
						Codec.BOOL.fieldOf("discovery").orElse(d.discovery).forGetter(Part2::discovery),
						Codec.DOUBLE.fieldOf("discoveryReward").orElse(d.discoveryReward).forGetter(Part2::discoveryReward),
						Codec.DOUBLE.fieldOf("discoveryPerThousandBlocks").orElse(d.discoveryPerThousandBlocks).forGetter(Part2::discoveryPerThousandBlocks),
						Codec.DOUBLE.fieldOf("discoveryMaxReward").orElse(d.discoveryMaxReward).forGetter(Part2::discoveryMaxReward),
						Codec.DOUBLE.fieldOf("discoveryReputation").orElse(d.discoveryReputation).forGetter(Part2::discoveryReputation)
				).apply(i, Part2::new);
			});

			static Part2 of(Adventure a) {
				return new Part2(a.raidReward, a.raidReputation, a.raidDevelopment, a.discovery, a.discoveryReward, a.discoveryPerThousandBlocks,
						a.discoveryMaxReward, a.discoveryReputation);
			}

			void apply(Adventure a) {
				a.raidReward = raidReward;
				a.raidReputation = raidReputation;
				a.raidDevelopment = raidDevelopment;
				a.discovery = discovery;
				a.discoveryReward = discoveryReward;
				a.discoveryPerThousandBlocks = discoveryPerThousandBlocks;
				a.discoveryMaxReward = discoveryMaxReward;
				a.discoveryReputation = discoveryReputation;
			}
		}

		/** The fields of relief and rumours (v1.36). */
		private record Part3(boolean relief, int reliefDeaths, int reliefGoods, double reliefValue, double reliefDays, double reliefRewardRatio,
				double reliefReputationMultiplier, double reliefDevelopmentRatio, double reliefVigor, boolean rumors, double rumorRadius, int rumorCount,
				double reliefCooldownDays) {
			static final MapCodec<Part3> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Adventure d = new Adventure();
				return i.group(
						Codec.BOOL.fieldOf("relief").orElse(d.relief).forGetter(Part3::relief),
						Codec.INT.fieldOf("reliefDeaths").orElse(d.reliefDeaths).forGetter(Part3::reliefDeaths),
						Codec.INT.fieldOf("reliefGoods").orElse(d.reliefGoods).forGetter(Part3::reliefGoods),
						Codec.DOUBLE.fieldOf("reliefValue").orElse(d.reliefValue).forGetter(Part3::reliefValue),
						Codec.DOUBLE.fieldOf("reliefDays").orElse(d.reliefDays).forGetter(Part3::reliefDays),
						Codec.DOUBLE.fieldOf("reliefRewardRatio").orElse(d.reliefRewardRatio).forGetter(Part3::reliefRewardRatio),
						Codec.DOUBLE.fieldOf("reliefReputationMultiplier").orElse(d.reliefReputationMultiplier).forGetter(Part3::reliefReputationMultiplier),
						Codec.DOUBLE.fieldOf("reliefDevelopmentRatio").orElse(d.reliefDevelopmentRatio).forGetter(Part3::reliefDevelopmentRatio),
						Codec.DOUBLE.fieldOf("reliefVigor").orElse(d.reliefVigor).forGetter(Part3::reliefVigor),
						Codec.BOOL.fieldOf("rumors").orElse(d.rumors).forGetter(Part3::rumors),
						Codec.DOUBLE.fieldOf("rumorRadius").orElse(d.rumorRadius).forGetter(Part3::rumorRadius),
						Codec.INT.fieldOf("rumorCount").orElse(d.rumorCount).forGetter(Part3::rumorCount),
						Codec.DOUBLE.fieldOf("reliefCooldownDays").orElse(d.reliefCooldownDays).forGetter(Part3::reliefCooldownDays)
				).apply(i, Part3::new);
			});

			static Part3 of(Adventure a) {
				return new Part3(a.relief, a.reliefDeaths, a.reliefGoods, a.reliefValue, a.reliefDays, a.reliefRewardRatio, a.reliefReputationMultiplier,
						a.reliefDevelopmentRatio, a.reliefVigor, a.rumors, a.rumorRadius, a.rumorCount, a.reliefCooldownDays);
			}

			void apply(Adventure a) {
				a.relief = relief;
				a.reliefDeaths = reliefDeaths;
				a.reliefGoods = reliefGoods;
				a.reliefValue = reliefValue;
				a.reliefDays = reliefDays;
				a.reliefRewardRatio = reliefRewardRatio;
				a.reliefReputationMultiplier = reliefReputationMultiplier;
				a.reliefDevelopmentRatio = reliefDevelopmentRatio;
				a.reliefVigor = reliefVigor;
				a.rumors = rumors;
				a.rumorRadius = rumorRadius;
				a.rumorCount = rumorCount;
				a.reliefCooldownDays = reliefCooldownDays;
			}
		}

		/** The fields of the collector and the ancient coins (AB-9), the relic requests (AB-10), the frontier markets (AB-11) and the museum (AB-12). */
		private record Part4(boolean collector, double collectorChance, double collectorValue, double ancientCoins, double relicShare, double relicReward,
				boolean frontier, List<String> frontierStructures, int frontierRadius, double frontierMultiplier, int frontierExtraGoods,
				double museumDevelopment, double museumReputation, double museumCollectionMultiplier, int collectorWeeklyItems,
				double collectorWeeklyMultiplier) {
			static final MapCodec<Part4> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Adventure d = new Adventure();
				return i.group(
						Codec.BOOL.fieldOf("collector").orElse(d.collector).forGetter(Part4::collector),
						Codec.DOUBLE.fieldOf("collectorChance").orElse(d.collectorChance).forGetter(Part4::collectorChance),
						Codec.DOUBLE.fieldOf("collectorValue").orElse(d.collectorValue).forGetter(Part4::collectorValue),
						Codec.DOUBLE.fieldOf("ancientCoins").orElse(d.ancientCoins).forGetter(Part4::ancientCoins),
						Codec.DOUBLE.fieldOf("relicShare").orElse(d.relicShare).forGetter(Part4::relicShare),
						Codec.DOUBLE.fieldOf("relicReward").orElse(d.relicReward).forGetter(Part4::relicReward),
						Codec.BOOL.fieldOf("frontier").orElse(d.frontier).forGetter(Part4::frontier),
						Codec.STRING.listOf().fieldOf("frontierStructures").orElse(d.frontierStructures).forGetter(Part4::frontierStructures),
						Codec.INT.fieldOf("frontierRadius").orElse(d.frontierRadius).forGetter(Part4::frontierRadius),
						Codec.DOUBLE.fieldOf("frontierMultiplier").orElse(d.frontierMultiplier).forGetter(Part4::frontierMultiplier),
						Codec.INT.fieldOf("frontierExtraGoods").orElse(d.frontierExtraGoods).forGetter(Part4::frontierExtraGoods),
						Codec.DOUBLE.fieldOf("museumDevelopment").orElse(d.museumDevelopment).forGetter(Part4::museumDevelopment),
						Codec.DOUBLE.fieldOf("museumReputation").orElse(d.museumReputation).forGetter(Part4::museumReputation),
						Codec.DOUBLE.fieldOf("museumCollectionMultiplier").orElse(d.museumCollectionMultiplier).forGetter(Part4::museumCollectionMultiplier),
						Codec.INT.fieldOf("collectorWeeklyItems").orElse(d.collectorWeeklyItems).forGetter(Part4::collectorWeeklyItems),
						Codec.DOUBLE.fieldOf("collectorWeeklyMultiplier").orElse(d.collectorWeeklyMultiplier).forGetter(Part4::collectorWeeklyMultiplier)
				).apply(i, Part4::new);
			});

			static Part4 of(Adventure a) {
				return new Part4(a.collector, a.collectorChance, a.collectorValue, a.ancientCoins, a.relicShare, a.relicReward,
						a.frontier, List.copyOf(a.frontierStructures), a.frontierRadius, a.frontierMultiplier, a.frontierExtraGoods,
						a.museumDevelopment, a.museumReputation, a.museumCollectionMultiplier, a.collectorWeeklyItems, a.collectorWeeklyMultiplier);
			}

			void apply(Adventure a) {
				a.collector = collector;
				a.collectorChance = collectorChance;
				a.collectorValue = collectorValue;
				a.ancientCoins = ancientCoins;
				a.relicShare = relicShare;
				a.relicReward = relicReward;
				a.frontier = frontier;
				a.frontierStructures = new ArrayList<>(frontierStructures);
				a.frontierRadius = frontierRadius;
				a.frontierMultiplier = frontierMultiplier;
				a.frontierExtraGoods = frontierExtraGoods;
				a.museumDevelopment = museumDevelopment;
				a.museumReputation = museumReputation;
				a.museumCollectionMultiplier = museumCollectionMultiplier;
				a.collectorWeeklyItems = collectorWeeklyItems;
				a.collectorWeeklyMultiplier = collectorWeeklyMultiplier;
			}
		}
	}

	/** X: the lottery. */
	public static final class Lottery {
		/** The bank tab sells tickets and scratch cards (tickets held can be cashed and cards scratched anyway). */
		public boolean enabled = true;
		/** X-2: price of a drawn lottery ticket (copper). */
		public long ticketPrice = 100;
		/** X-3: price of a scratch card (copper). */
		public long scratchPrice = 100;
		/** X: share of the takings paid back as prizes. */
		public double payoutRate = 0.5;
		/** X-2: days between draws. */
		public int drawIntervalDays = 7;
		/** X-2: the jackpot a round starts from after a win (and in the first round). */
		public long jackpotSeed = 10_000;

		public Lottery() {
		}

		Lottery(boolean enabled, long ticketPrice, long scratchPrice, double payoutRate, int drawIntervalDays, long jackpotSeed) {
			this.enabled = enabled;
			this.ticketPrice = ticketPrice;
			this.scratchPrice = scratchPrice;
			this.payoutRate = payoutRate;
			this.drawIntervalDays = drawIntervalDays;
			this.jackpotSeed = jackpotSeed;
		}

		static final Codec<Lottery> CODEC = RecordCodecBuilder.create(i -> {
			Lottery d = new Lottery();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.LONG.fieldOf("ticketPrice").orElse(d.ticketPrice).forGetter(c -> c.ticketPrice),
					Codec.LONG.fieldOf("scratchPrice").orElse(d.scratchPrice).forGetter(c -> c.scratchPrice),
					Codec.DOUBLE.fieldOf("payoutRate").orElse(d.payoutRate).forGetter(c -> c.payoutRate),
					Codec.INT.fieldOf("drawIntervalDays").orElse(d.drawIntervalDays).forGetter(c -> c.drawIntervalDays),
					Codec.LONG.fieldOf("jackpotSeed").orElse(d.jackpotSeed).forGetter(c -> c.jackpotSeed)
			).apply(i, Lottery::new);
		});
	}

	/** U (v0.82): the weather moves the market. */
	public static final class Weather {
		public boolean enabled = true;
		/** Hours of rain (in days: 1 = 24,000 ticks) today and the 2 days before that make the rain goods cheaper. */
		public double rainDays = 1.0;
		/** Multiplier of B of the rain goods during a rainy spell. */
		public double rainMultiplier = 0.85;
		/** Multiplier of the reward of a cargo crate delivered while it thunders (1 = no bonus). */
		public double stormRewardMultiplier = 1.5;
		/** Tell the players in the chat when a rainy spell / a thunderstorm begins. */
		public boolean notifyChat = true;

		public Weather() {
		}

		Weather(boolean enabled, double rainDays, double rainMultiplier, double stormRewardMultiplier, boolean notifyChat) {
			this.enabled = enabled;
			this.rainDays = rainDays;
			this.rainMultiplier = rainMultiplier;
			this.stormRewardMultiplier = stormRewardMultiplier;
			this.notifyChat = notifyChat;
		}

		static final Codec<Weather> CODEC = RecordCodecBuilder.create(i -> {
			Weather d = new Weather();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.DOUBLE.fieldOf("rainDays").orElse(d.rainDays).forGetter(c -> c.rainDays),
					Codec.DOUBLE.fieldOf("rainMultiplier").orElse(d.rainMultiplier).forGetter(c -> c.rainMultiplier),
					Codec.DOUBLE.fieldOf("stormRewardMultiplier").orElse(d.stormRewardMultiplier).forGetter(c -> c.stormRewardMultiplier),
					Codec.BOOL.fieldOf("notifyChat").orElse(d.notifyChat).forGetter(c -> c.notifyChat)
			).apply(i, Weather::new);
		});
	}

	/** V: market events. */
	public static final class Events {
		public boolean enabled = true;
		/** Events that raise prices (a mine accident, a poor harvest...) may happen. */
		public boolean priceUp = true;
		/** Events that lower prices (a good harvest, a big catch...) may happen. */
		public boolean priceDown = true;
		/** Tell about an event the day before it starts (board news, chat). */
		public boolean forecast = true;
		/** Tell the players near the center in the chat when an event is forecast / starts. */
		public boolean notifyChat = true;
		/** Events may happen at markets in the Nether and the End too. */
		public boolean otherDimensions = true;
		public double chancePerDay = 0.4;
		public int maxActive = 2;
		public double nearRadius = 128;
		public double farRadius = 640;
		/** Multiplies the deviation (m − 1) of every event's multiplier: 0.5 = half the effect. */
		public double strength = 1.0;
		/** V-6 (v1.06): chance that a market feeling an event that raises prices posts a request for one of its goods. */
		public double requestChance = 0.5;

		public Events() {
		}

		Events(boolean enabled, boolean priceUp, boolean priceDown, boolean forecast, boolean notifyChat, boolean otherDimensions,
				double chancePerDay, int maxActive, double nearRadius, double farRadius, double strength, double requestChance) {
			this.enabled = enabled;
			this.priceUp = priceUp;
			this.priceDown = priceDown;
			this.forecast = forecast;
			this.notifyChat = notifyChat;
			this.otherDimensions = otherDimensions;
			this.chancePerDay = chancePerDay;
			this.maxActive = maxActive;
			this.nearRadius = nearRadius;
			this.farRadius = farRadius;
			this.strength = strength;
			this.requestChance = requestChance;
		}

		static final Codec<Events> CODEC = RecordCodecBuilder.create(i -> {
			Events d = new Events();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.BOOL.fieldOf("priceUp").orElse(d.priceUp).forGetter(c -> c.priceUp),
					Codec.BOOL.fieldOf("priceDown").orElse(d.priceDown).forGetter(c -> c.priceDown),
					Codec.BOOL.fieldOf("forecast").orElse(d.forecast).forGetter(c -> c.forecast),
					Codec.BOOL.fieldOf("notifyChat").orElse(d.notifyChat).forGetter(c -> c.notifyChat),
					Codec.BOOL.fieldOf("otherDimensions").orElse(d.otherDimensions).forGetter(c -> c.otherDimensions),
					Codec.DOUBLE.fieldOf("chancePerDay").orElse(d.chancePerDay).forGetter(c -> c.chancePerDay),
					Codec.INT.fieldOf("maxActive").orElse(d.maxActive).forGetter(c -> c.maxActive),
					Codec.DOUBLE.fieldOf("nearRadius").orElse(d.nearRadius).forGetter(c -> c.nearRadius),
					Codec.DOUBLE.fieldOf("farRadius").orElse(d.farRadius).forGetter(c -> c.farRadius),
					Codec.DOUBLE.fieldOf("strength").orElse(d.strength).forGetter(c -> c.strength),
					Codec.DOUBLE.fieldOf("requestChance").orElse(d.requestChance).forGetter(c -> c.requestChance)
			).apply(i, Events::new);
		});
	}

	public static final class Board {
		public int radius = 512;
		public int maxMarkets = 20;
		/** I (v0.24): a price this much better than at the current market counts as a deal. */
		public double dealThreshold = 0.1;

		public Board() {
		}

		Board(int radius, int maxMarkets, double dealThreshold) {
			this.radius = radius;
			this.maxMarkets = maxMarkets;
			this.dealThreshold = dealThreshold;
		}

		static final Codec<Board> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("radius").orElse(512).forGetter(c -> c.radius),
				Codec.INT.fieldOf("maxMarkets").orElse(20).forGetter(c -> c.maxMarkets),
				Codec.DOUBLE.fieldOf("dealThreshold").orElse(0.1).forGetter(c -> c.dealThreshold)
		).apply(i, Board::new));
	}

	/** J: delivery requests. */
	public static final class Quest {
		public int maxPerMarket = 3;
		public double refreshDays = 1.0;
		public double durationDays = 3.0;
		public List<Double> rewardMultipliers = new ArrayList<>(List.of(1.2, 1.5, 2.0));
		public List<Integer> difficultyThresholds = new ArrayList<>(List.of(200, 1000));
		/** J-2 (v0.35): transport requests per market, on top of maxPerMarket (0 = none). */
		public int transportPerMarket = 1;
		/** J-2: the destination is another market this far away (blocks, Nether ×8 when linked). */
		public double transportMinDistance = 300;
		public double transportMaxDistance = 2000;
		/** J-2: reward = goods' value × min(max, base + perThousandBlocks × distance / 1000); the deposit comes back too. */
		public double transportBaseMultiplier = 0.2;
		public double transportPerThousandBlocks = 0.8;
		public double transportMaxMultiplier = 2.0;
		/** AB-18 (v1.58): raiders attack a player carrying a cargo crate this many times on the way (0 = never). */
		public int transportAmbushes = 1;
		/** AB-18: raiders of one attack on a cargo crate. */
		public int transportAmbushRaiders = 3;
		/** AB-18: the transport reward grows by this for each ambush (0.25 = +25%). */
		public double transportAmbushReward = 0.25;

		public Quest() {
		}

		Quest(int maxPerMarket, double refreshDays, double durationDays, List<Double> rewardMultipliers, List<Integer> difficultyThresholds,
				int transportPerMarket, double transportMinDistance, double transportMaxDistance, double transportBaseMultiplier,
				double transportPerThousandBlocks, double transportMaxMultiplier, int transportAmbushes, int transportAmbushRaiders,
				double transportAmbushReward) {
			this.transportAmbushes = transportAmbushes;
			this.transportAmbushRaiders = transportAmbushRaiders;
			this.transportAmbushReward = transportAmbushReward;
			this.maxPerMarket = maxPerMarket;
			this.refreshDays = refreshDays;
			this.durationDays = durationDays;
			this.rewardMultipliers = new ArrayList<>(rewardMultipliers);
			this.difficultyThresholds = new ArrayList<>(difficultyThresholds);
			this.transportPerMarket = transportPerMarket;
			this.transportMinDistance = transportMinDistance;
			this.transportMaxDistance = transportMaxDistance;
			this.transportBaseMultiplier = transportBaseMultiplier;
			this.transportPerThousandBlocks = transportPerThousandBlocks;
			this.transportMaxMultiplier = transportMaxMultiplier;
		}

		static final Codec<Quest> CODEC = RecordCodecBuilder.create(i -> {
			Quest d = new Quest();
			return i.group(
					Codec.INT.fieldOf("maxPerMarket").orElse(d.maxPerMarket).forGetter(c -> c.maxPerMarket),
					Codec.DOUBLE.fieldOf("refreshDays").orElse(d.refreshDays).forGetter(c -> c.refreshDays),
					Codec.DOUBLE.fieldOf("durationDays").orElse(d.durationDays).forGetter(c -> c.durationDays),
					Codec.DOUBLE.listOf().fieldOf("rewardMultipliers").orElse(d.rewardMultipliers).forGetter(c -> c.rewardMultipliers),
					Codec.INT.listOf().fieldOf("difficultyThresholds").orElse(d.difficultyThresholds).forGetter(c -> c.difficultyThresholds),
					Codec.INT.fieldOf("transportPerMarket").orElse(d.transportPerMarket).forGetter(c -> c.transportPerMarket),
					Codec.DOUBLE.fieldOf("transportMinDistance").orElse(d.transportMinDistance).forGetter(c -> c.transportMinDistance),
					Codec.DOUBLE.fieldOf("transportMaxDistance").orElse(d.transportMaxDistance).forGetter(c -> c.transportMaxDistance),
					Codec.DOUBLE.fieldOf("transportBaseMultiplier").orElse(d.transportBaseMultiplier).forGetter(c -> c.transportBaseMultiplier),
					Codec.DOUBLE.fieldOf("transportPerThousandBlocks").orElse(d.transportPerThousandBlocks).forGetter(c -> c.transportPerThousandBlocks),
					Codec.DOUBLE.fieldOf("transportMaxMultiplier").orElse(d.transportMaxMultiplier).forGetter(c -> c.transportMaxMultiplier),
					Codec.INT.fieldOf("transportAmbushes").orElse(d.transportAmbushes).forGetter(c -> c.transportAmbushes),
					Codec.INT.fieldOf("transportAmbushRaiders").orElse(d.transportAmbushRaiders).forGetter(c -> c.transportAmbushRaiders),
					Codec.DOUBLE.fieldOf("transportAmbushReward").orElse(d.transportAmbushReward).forGetter(c -> c.transportAmbushReward)
			).apply(i, Quest::new);
		});
	}

	/** K: shortages. */
	public static final class Demand {
		public int maxShortages = 2;
		public double durationDays = 3.0;
		public double minMultiplier = 1.5;
		public double maxMultiplier = 2.0;
		/** K-2 (v0.78): units of a shortage good to sell in its period to fulfill it (0 = never fulfilled). */
		public int fulfillCount = 16;
		/** K-2: development points for fulfilling = B (without the shortage) × fulfillCount × this. */
		public double fulfillPointsRatio = 1.0;
		/** K-2: a villager comes with every this many fulfilled shortages, if a bed is free (0 = none). */
		public int villagersEvery = 3;
		/** K-2: vigor gained by fulfilling a shortage. */
		public double vigorGain = 10;
		/** K-2: vigor lost for each shortage left unfulfilled at the end of its period. */
		public double vigorLoss = 5;
		/** K-2: at vigor 0 the development points are lowered by this much (× (1 - this)); 0 = no penalty. */
		public double vigorPenalty = 0.1;
		/** K-2 (v0.90): vigor gained per development point brought by trades and requests at the market. */
		public double vigorPerPoint = 0.05;
		/** K-2 (v0.90): a vigor below 50 comes back to 50 by this much a day (0 = never). */
		public double vigorRecoverPerDay = 2;

		public Demand() {
		}

		Demand(int maxShortages, double durationDays, double minMultiplier, double maxMultiplier, int fulfillCount,
				double fulfillPointsRatio, int villagersEvery, double vigorGain, double vigorLoss, double vigorPenalty, double vigorPerPoint,
				double vigorRecoverPerDay) {
			this.maxShortages = maxShortages;
			this.durationDays = durationDays;
			this.minMultiplier = minMultiplier;
			this.maxMultiplier = maxMultiplier;
			this.fulfillCount = fulfillCount;
			this.fulfillPointsRatio = fulfillPointsRatio;
			this.villagersEvery = villagersEvery;
			this.vigorGain = vigorGain;
			this.vigorLoss = vigorLoss;
			this.vigorPenalty = vigorPenalty;
			this.vigorPerPoint = vigorPerPoint;
			this.vigorRecoverPerDay = vigorRecoverPerDay;
		}

		static final Codec<Demand> CODEC = RecordCodecBuilder.create(i -> {
			Demand d = new Demand();
			return i.group(
					Codec.INT.fieldOf("maxShortages").orElse(d.maxShortages).forGetter(c -> c.maxShortages),
					Codec.DOUBLE.fieldOf("durationDays").orElse(d.durationDays).forGetter(c -> c.durationDays),
					Codec.DOUBLE.fieldOf("minMultiplier").orElse(d.minMultiplier).forGetter(c -> c.minMultiplier),
					Codec.DOUBLE.fieldOf("maxMultiplier").orElse(d.maxMultiplier).forGetter(c -> c.maxMultiplier),
					Codec.INT.fieldOf("fulfillCount").orElse(d.fulfillCount).forGetter(c -> c.fulfillCount),
					Codec.DOUBLE.fieldOf("fulfillPointsRatio").orElse(d.fulfillPointsRatio).forGetter(c -> c.fulfillPointsRatio),
					Codec.INT.fieldOf("villagersEvery").orElse(d.villagersEvery).forGetter(c -> c.villagersEvery),
					Codec.DOUBLE.fieldOf("vigorGain").orElse(d.vigorGain).forGetter(c -> c.vigorGain),
					Codec.DOUBLE.fieldOf("vigorLoss").orElse(d.vigorLoss).forGetter(c -> c.vigorLoss),
					Codec.DOUBLE.fieldOf("vigorPenalty").orElse(d.vigorPenalty).forGetter(c -> c.vigorPenalty),
					Codec.DOUBLE.fieldOf("vigorPerPoint").orElse(d.vigorPerPoint).forGetter(c -> c.vigorPerPoint),
					Codec.DOUBLE.fieldOf("vigorRecoverPerDay").orElse(d.vigorRecoverPerDay).forGetter(c -> c.vigorRecoverPerDay)
			).apply(i, Demand::new);
		});
	}

	/** O (v0.46): rival guilds moving the prices of a region for a few days. */
	public static final class Rivals {
		public boolean enabled = true;
		public double chancePerDay = 0.5;
		public int maxActive = 3;
		public int minDays = 2;
		public int maxDays = 4;
		public double minImpact = 0.15;
		public double maxImpact = 0.35;
		public double nearRadius = 128;
		public double farRadius = 640;

		public Rivals() {
		}

		Rivals(boolean enabled, double chancePerDay, int maxActive, int minDays, int maxDays, double minImpact, double maxImpact,
				double nearRadius, double farRadius) {
			this.enabled = enabled;
			this.chancePerDay = chancePerDay;
			this.maxActive = maxActive;
			this.minDays = minDays;
			this.maxDays = maxDays;
			this.minImpact = minImpact;
			this.maxImpact = maxImpact;
			this.nearRadius = nearRadius;
			this.farRadius = farRadius;
		}

		static final Codec<Rivals> CODEC = RecordCodecBuilder.create(i -> {
			Rivals d = new Rivals();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.DOUBLE.fieldOf("chancePerDay").orElse(d.chancePerDay).forGetter(c -> c.chancePerDay),
					Codec.INT.fieldOf("maxActive").orElse(d.maxActive).forGetter(c -> c.maxActive),
					Codec.INT.fieldOf("minDays").orElse(d.minDays).forGetter(c -> c.minDays),
					Codec.INT.fieldOf("maxDays").orElse(d.maxDays).forGetter(c -> c.maxDays),
					Codec.DOUBLE.fieldOf("minImpact").orElse(d.minImpact).forGetter(c -> c.minImpact),
					Codec.DOUBLE.fieldOf("maxImpact").orElse(d.maxImpact).forGetter(c -> c.maxImpact),
					Codec.DOUBLE.fieldOf("nearRadius").orElse(d.nearRadius).forGetter(c -> c.nearRadius),
					Codec.DOUBLE.fieldOf("farRadius").orElse(d.farRadius).forGetter(c -> c.farRadius)
			).apply(i, Rivals::new);
		});
	}

	/** Q (v0.48): carriers and clerks hired at a market, working while the player is away. */
	public static final class Staff {
		public boolean enabled = true;
		/** Staff one player may hire at once. */
		public int maxPerPlayer = 3;
		/** Reputation level with the market needed to hire there (M; ignored while reputation is off). */
		public int minReputationLevel = 2;
		public long carrierHireFee = 300;
		public long clerkHireFee = 300;
		/** Paid from the employee's purse once a day while working (the first day is part of the hire fee). */
		public long carrierWagePerDay = 0;
		/** v0.48.1: a carrier also takes this share of the profit of every round trip (nothing when there is none). */
		public double carrierCommission = 0.2;
		/** v0.48.1: carriers trade at wholesale prices: the spread s of the good × this. */
		public double carrierSpreadMultiplier = 0.6;
		/** v0.48.1: X moves by this much per unit a carrier trades (players: 1), so one trip can carry more. v1.91: 0.35 → 0.15. */
		public double carrierPriceImpact = 0.15;
		/** v0.83: fixed daily wage of a clerk (0 = none; the clerk takes {@link #clerkCommission} of its sales instead). */
		public long clerkWagePerDay = 0;
		/** Trading units a carrier takes on one trip. */
		public int carrierCapacity = 64;
		/** Trading units a clerk keeps for sale. */
		public int clerkCapacity = 640;
		/** Travel speed of a carrier in blocks per in-game day. */
		public double carrierBlocksPerDay = 2000;
		/** Farthest destination of a carrier (Overworld blocks; Nether coordinates ×8, C-2). */
		public double carrierMaxDistance = 2000;
		/** Days a carrier waits at the destination for a good price before going back with what is left. */
		public double carrierMaxWaitDays = 1.0;
		/** Accident chance of one loaded trip: min(accidentMax, accidentBase + accidentPerThousandBlocks × distance ÷ 1000). */
		public double accidentBase = 0.01;
		public double accidentPerThousandBlocks = 0.0;
		public double accidentMax = 0.20;
		/** Part of the cargo lost in an accident (drawn between the two). */
		public double accidentLossMin = 0.1;
		public double accidentLossMax = 0.3;
		/** Days a carrier rests after an accident. */
		public double accidentRestDays = 0.5;
		/** Chance that a carrier quits after an accident (the hire fee is not paid back). */
		public double quitChance = 0.0;
		/** Accidents, quitting, unpaid wages and sold-out clerks are told in the owner's chat. */
		public boolean notifyChat = true;
		/**
		 * v0.54: a carrier also brings goods back: at the destination it buys what should sell for more at its home market
		 * (chosen like an automatic carrier's goods) and sells them on its return.
		 */
		public boolean carrierBackhaul = true;
		/** v0.83: a clerk takes this share of every sale (its pay; the rest goes into its purse). */
		public double clerkCommission = 0.10;
		/** v0.83: X moves by this much per unit a clerk sells (players: 1), so it sells faster. */
		public double clerkPriceImpact = 0.5;
		/** v0.83: a carrier choosing its destination every trip looks at this many nearest markets. */
		public int carrierRoamChoices = 4;
		/**
		 * v0.83: trading units all employees together may buy and sell at one market in one day (0 = no limit), so that
		 * many carriers on a server do not move the prices too much.
		 */
		public int marketDailyUnits = 2048;
		/** v0.83: employees at their home market stand there as villagers (talk to them to open the staff tab). */
		public boolean showEmployees = true;
		/** v0.83: a carrier of one good tells its owner once when it has seen no profit for this many days (0 = never). */
		public double noMarginNoticeDays = 1.0;
		/** v1.11: orders of today's specials one clerk takes (Q-2; 0 = clerks take none). */
		public int clerkOrders = 3;
		/** Y-6 (v1.77): orders of guild shares one clerk takes (0 = clerks take none). */
		public int clerkStockOrders = 3;
		/** Y-6: a clerk's pay for buying and selling shares, as a share of their price. */
		public double clerkStockCommission = 0.02;
		/** v1.61 (Q-7): hire fee of an explorer. */
		public long explorerHireFee = 500;
		/** v1.61: an explorer's pay for each day of an expedition (from its purse when it sets out). */
		public long explorerFeePerDay = 100;
		/** v1.61: food items an explorer buys at its home market for each day of an expedition (0 = none). */
		public int explorerProvisionsPerDay = 8;
		/** v1.61: days an explorer rests after a failed expedition. */
		public double explorerRestDays = 1.0;
		/** v1.61: stacks of finds an explorer holds; it waits at home while it holds this many. */
		public int explorerMaxFinds = 27;
		/** v1.68: food items an explorer keeps for its owner and eats before buying any (0 = none). */
		public int explorerMaxFood = 128;
		/** v1.68: explorers go only to sites that exist near their home market. */
		public boolean explorerNearby = true;
		/** v1.68: how far from the home market a site is looked for (blocks). */
		public int explorerSearchRadius = 3000;
		/** v1.68: how much less an explorer fails for each successful expedition (0.03 = 3% less). */
		public double explorerSkillPerSuccess = 0.03;
		/** v1.68: the most that can add up to (0 = explorers do not improve). */
		public double explorerSkillMax = 0.45;
		/** AB-26 (v1.76): explorers may also go to the sites in the present resource worlds of AK Spare Earth. */
		public boolean explorerExpeditions = true;
		/** AB-26: an explorer's pay there, as a multiple of the usual one. */
		public double explorerExpeditionFee = 1.5;
		/** v1.61: where explorers go: {@code site|loot_table|rolls|days|success|icon} (core/ExplorerMath.parse). */
		public List<String> explorerSites = new ArrayList<>(List.of(
				"minecraft:desert_pyramid|minecraft:chests/desert_pyramid|2|2.0|0.85|minecraft:sandstone",
				"minecraft:jungle_pyramid|minecraft:chests/jungle_temple|2|2.0|0.8|minecraft:mossy_cobblestone",
				"minecraft:shipwreck|minecraft:chests/shipwreck_treasure|2|2.0|0.85|minecraft:oak_boat",
				"minecraft:ocean_ruin_cold|minecraft:archaeology/ocean_ruin_cold|4|2.5|0.8|minecraft:suspicious_gravel",
				"minecraft:trail_ruins|minecraft:archaeology/trail_ruins_rare|3|3.0|0.8|minecraft:suspicious_sand",
				"minecraft:trial_chambers|minecraft:chests/trial_chambers/reward|2|3.0|0.7|minecraft:trial_key",
				"minecraft:mansion|minecraft:chests/woodland_mansion|2|4.0|0.6|minecraft:dark_oak_log",
				"minecraft:ancient_city|minecraft:chests/ancient_city|2|4.0|0.5|minecraft:sculk"));

		public Staff() {
		}

		private Staff(boolean enabled, int maxPerPlayer, int minReputationLevel, long carrierHireFee, long clerkHireFee, long carrierWagePerDay,
				long clerkWagePerDay, int carrierCapacity, int clerkCapacity, double carrierBlocksPerDay, double carrierMaxDistance,
				double carrierMaxWaitDays, double carrierCommission, double carrierSpreadMultiplier, double carrierPriceImpact, Accident accident) {
			this.enabled = enabled;
			this.maxPerPlayer = maxPerPlayer;
			this.minReputationLevel = minReputationLevel;
			this.carrierHireFee = carrierHireFee;
			this.clerkHireFee = clerkHireFee;
			this.carrierWagePerDay = carrierWagePerDay;
			this.clerkWagePerDay = clerkWagePerDay;
			this.carrierCapacity = carrierCapacity;
			this.clerkCapacity = clerkCapacity;
			this.carrierBlocksPerDay = carrierBlocksPerDay;
			this.carrierMaxDistance = carrierMaxDistance;
			this.carrierMaxWaitDays = carrierMaxWaitDays;
			this.carrierCommission = carrierCommission;
			this.carrierSpreadMultiplier = carrierSpreadMultiplier;
			this.carrierPriceImpact = carrierPriceImpact;
			this.accidentBase = accident.base();
			this.accidentPerThousandBlocks = accident.perThousandBlocks();
			this.accidentMax = accident.max();
			this.accidentLossMin = accident.lossMin();
			this.accidentLossMax = accident.lossMax();
			this.accidentRestDays = accident.restDays();
			this.quitChance = accident.quitChance();
			this.notifyChat = accident.notifyChat();
			this.carrierBackhaul = accident.backhaul();
			this.clerkCommission = accident.clerkCommission();
			this.clerkPriceImpact = accident.clerkPriceImpact();
			this.carrierRoamChoices = accident.roamChoices();
			this.marketDailyUnits = accident.marketDailyUnits();
			this.showEmployees = accident.showEmployees();
			this.noMarginNoticeDays = accident.noMarginNoticeDays();
			this.clerkOrders = accident.later().clerkOrders();
			this.explorerHireFee = accident.later().explorerHireFee();
			this.explorerFeePerDay = accident.later().explorerFeePerDay();
			this.explorerProvisionsPerDay = accident.later().explorerProvisionsPerDay();
			this.explorerRestDays = accident.later().explorerRestDays();
			this.explorerMaxFinds = accident.later().explorerMaxFinds();
			this.explorerSites = new ArrayList<>(accident.later().explorerSites());
			this.explorerMaxFood = accident.later().explorerMaxFood();
			this.explorerNearby = accident.later().explorerNearby();
			this.explorerSearchRadius = accident.later().explorerSearchRadius();
			this.explorerSkillPerSuccess = accident.later().explorerSkillPerSuccess();
			this.explorerSkillMax = accident.later().explorerSkillMax();
			this.explorerExpeditions = accident.later().explorerExpeditions();
			this.explorerExpeditionFee = accident.later().explorerExpeditionFee();
			this.clerkStockOrders = accident.later().clerkStockOrders();
			this.clerkStockCommission = accident.later().clerkStockCommission();
		}

		/** v1.61: fields added after the accident part was full (flat in the same JSON object). */
		private record Later(int clerkOrders, long explorerHireFee, long explorerFeePerDay, int explorerProvisionsPerDay, double explorerRestDays,
				int explorerMaxFinds, List<String> explorerSites, int explorerMaxFood, boolean explorerNearby, int explorerSearchRadius,
				double explorerSkillPerSuccess, double explorerSkillMax, boolean explorerExpeditions, double explorerExpeditionFee,
				int clerkStockOrders, double clerkStockCommission) {
			static MapCodec<Later> codec(Staff d) {
				return RecordCodecBuilder.mapCodec(i -> i.group(
						Codec.INT.fieldOf("clerkOrders").orElse(d.clerkOrders).forGetter(Later::clerkOrders),
						Codec.LONG.fieldOf("explorerHireFee").orElse(d.explorerHireFee).forGetter(Later::explorerHireFee),
						Codec.LONG.fieldOf("explorerFeePerDay").orElse(d.explorerFeePerDay).forGetter(Later::explorerFeePerDay),
						Codec.INT.fieldOf("explorerProvisionsPerDay").orElse(d.explorerProvisionsPerDay).forGetter(Later::explorerProvisionsPerDay),
						Codec.DOUBLE.fieldOf("explorerRestDays").orElse(d.explorerRestDays).forGetter(Later::explorerRestDays),
						Codec.INT.fieldOf("explorerMaxFinds").orElse(d.explorerMaxFinds).forGetter(Later::explorerMaxFinds),
						Codec.STRING.listOf().fieldOf("explorerSites").orElse(d.explorerSites).forGetter(Later::explorerSites),
						Codec.INT.fieldOf("explorerMaxFood").orElse(d.explorerMaxFood).forGetter(Later::explorerMaxFood),
						Codec.BOOL.fieldOf("explorerNearby").orElse(d.explorerNearby).forGetter(Later::explorerNearby),
						Codec.INT.fieldOf("explorerSearchRadius").orElse(d.explorerSearchRadius).forGetter(Later::explorerSearchRadius),
						Codec.DOUBLE.fieldOf("explorerSkillPerSuccess").orElse(d.explorerSkillPerSuccess).forGetter(Later::explorerSkillPerSuccess),
						Codec.DOUBLE.fieldOf("explorerSkillMax").orElse(d.explorerSkillMax).forGetter(Later::explorerSkillMax),
						Codec.BOOL.fieldOf("explorerExpeditions").orElse(d.explorerExpeditions).forGetter(Later::explorerExpeditions),
						Codec.DOUBLE.fieldOf("explorerExpeditionFee").orElse(d.explorerExpeditionFee).forGetter(Later::explorerExpeditionFee),
						Codec.INT.fieldOf("clerkStockOrders").orElse(d.clerkStockOrders).forGetter(Later::clerkStockOrders),
						Codec.DOUBLE.fieldOf("clerkStockCommission").orElse(d.clerkStockCommission).forGetter(Later::clerkStockCommission)
				).apply(i, Later::new));
			}
		}

		/**
		 * The accident fields and those added later (RecordCodecBuilder takes at most 16 fields), stored flat in the same
		 * JSON object.
		 */
		private record Accident(double base, double perThousandBlocks, double max, double lossMin, double lossMax, double restDays,
				double quitChance, boolean notifyChat, boolean backhaul, double clerkCommission, double clerkPriceImpact, int roamChoices,
				int marketDailyUnits, boolean showEmployees, double noMarginNoticeDays, Later later) {
			static MapCodec<Accident> codec(Staff d) {
				return RecordCodecBuilder.mapCodec(i -> i.group(
						Codec.DOUBLE.fieldOf("accidentBase").orElse(d.accidentBase).forGetter(Accident::base),
						Codec.DOUBLE.fieldOf("accidentPerThousandBlocks").orElse(d.accidentPerThousandBlocks).forGetter(Accident::perThousandBlocks),
						Codec.DOUBLE.fieldOf("accidentMax").orElse(d.accidentMax).forGetter(Accident::max),
						Codec.DOUBLE.fieldOf("accidentLossMin").orElse(d.accidentLossMin).forGetter(Accident::lossMin),
						Codec.DOUBLE.fieldOf("accidentLossMax").orElse(d.accidentLossMax).forGetter(Accident::lossMax),
						Codec.DOUBLE.fieldOf("accidentRestDays").orElse(d.accidentRestDays).forGetter(Accident::restDays),
						Codec.DOUBLE.fieldOf("quitChance").orElse(d.quitChance).forGetter(Accident::quitChance),
						Codec.BOOL.fieldOf("notifyChat").orElse(d.notifyChat).forGetter(Accident::notifyChat),
						Codec.BOOL.fieldOf("carrierBackhaul").orElse(d.carrierBackhaul).forGetter(Accident::backhaul),
						Codec.DOUBLE.fieldOf("clerkCommission").orElse(d.clerkCommission).forGetter(Accident::clerkCommission),
						Codec.DOUBLE.fieldOf("clerkPriceImpact").orElse(d.clerkPriceImpact).forGetter(Accident::clerkPriceImpact),
						Codec.INT.fieldOf("carrierRoamChoices").orElse(d.carrierRoamChoices).forGetter(Accident::roamChoices),
						Codec.INT.fieldOf("marketDailyUnits").orElse(d.marketDailyUnits).forGetter(Accident::marketDailyUnits),
						Codec.BOOL.fieldOf("showEmployees").orElse(d.showEmployees).forGetter(Accident::showEmployees),
						Codec.DOUBLE.fieldOf("noMarginNoticeDays").orElse(d.noMarginNoticeDays).forGetter(Accident::noMarginNoticeDays),
						Later.codec(d).forGetter(Accident::later)
				).apply(i, Accident::new));
			}
		}

		static final Codec<Staff> CODEC = RecordCodecBuilder.create(i -> {
			Staff d = new Staff();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.INT.fieldOf("maxPerPlayer").orElse(d.maxPerPlayer).forGetter(c -> c.maxPerPlayer),
					Codec.INT.fieldOf("minReputationLevel").orElse(d.minReputationLevel).forGetter(c -> c.minReputationLevel),
					Codec.LONG.fieldOf("carrierHireFee").orElse(d.carrierHireFee).forGetter(c -> c.carrierHireFee),
					Codec.LONG.fieldOf("clerkHireFee").orElse(d.clerkHireFee).forGetter(c -> c.clerkHireFee),
					Codec.LONG.fieldOf("carrierWagePerDay").orElse(d.carrierWagePerDay).forGetter(c -> c.carrierWagePerDay),
					Codec.LONG.fieldOf("clerkWagePerDay").orElse(d.clerkWagePerDay).forGetter(c -> c.clerkWagePerDay),
					Codec.INT.fieldOf("carrierCapacity").orElse(d.carrierCapacity).forGetter(c -> c.carrierCapacity),
					Codec.INT.fieldOf("clerkCapacity").orElse(d.clerkCapacity).forGetter(c -> c.clerkCapacity),
					Codec.DOUBLE.fieldOf("carrierBlocksPerDay").orElse(d.carrierBlocksPerDay).forGetter(c -> c.carrierBlocksPerDay),
					Codec.DOUBLE.fieldOf("carrierMaxDistance").orElse(d.carrierMaxDistance).forGetter(c -> c.carrierMaxDistance),
					Codec.DOUBLE.fieldOf("carrierMaxWaitDays").orElse(d.carrierMaxWaitDays).forGetter(c -> c.carrierMaxWaitDays),
					Codec.DOUBLE.fieldOf("carrierCommission").orElse(d.carrierCommission).forGetter(c -> c.carrierCommission),
					Codec.DOUBLE.fieldOf("carrierSpreadMultiplier").orElse(d.carrierSpreadMultiplier).forGetter(c -> c.carrierSpreadMultiplier),
					Codec.DOUBLE.fieldOf("carrierPriceImpact").orElse(d.carrierPriceImpact).forGetter(c -> c.carrierPriceImpact),
					Accident.codec(d).forGetter(c -> new Accident(c.accidentBase, c.accidentPerThousandBlocks, c.accidentMax, c.accidentLossMin,
							c.accidentLossMax, c.accidentRestDays, c.quitChance, c.notifyChat, c.carrierBackhaul, c.clerkCommission, c.clerkPriceImpact,
							c.carrierRoamChoices, c.marketDailyUnits, c.showEmployees, c.noMarginNoticeDays,
							new Later(c.clerkOrders, c.explorerHireFee, c.explorerFeePerDay, c.explorerProvisionsPerDay, c.explorerRestDays,
									c.explorerMaxFinds, List.copyOf(c.explorerSites), c.explorerMaxFood, c.explorerNearby, c.explorerSearchRadius,
									c.explorerSkillPerSuccess, c.explorerSkillMax, c.explorerExpeditions, c.explorerExpeditionFee,
									c.clerkStockOrders, c.clerkStockCommission)))
			).apply(i, Staff::new);
		});
	}
	/** P (v0.46): popular / unpopular goods groups of each market. */
	public static final class Trend {
		public double durationDays = 5.0;
		public int popularCount = 1;
		public int unpopularCount = 1;
		public double popularMin = 1.15;
		public double popularMax = 1.30;
		public double unpopularMin = 0.80;
		public double unpopularMax = 0.90;
		public int minGoods = 2;

		public Trend() {
		}

		Trend(double durationDays, int popularCount, int unpopularCount, double popularMin, double popularMax, double unpopularMin,
				double unpopularMax, int minGoods) {
			this.durationDays = durationDays;
			this.popularCount = popularCount;
			this.unpopularCount = unpopularCount;
			this.popularMin = popularMin;
			this.popularMax = popularMax;
			this.unpopularMin = unpopularMin;
			this.unpopularMax = unpopularMax;
			this.minGoods = minGoods;
		}

		static final Codec<Trend> CODEC = RecordCodecBuilder.create(i -> {
			Trend d = new Trend();
			return i.group(
					Codec.DOUBLE.fieldOf("durationDays").orElse(d.durationDays).forGetter(c -> c.durationDays),
					Codec.INT.fieldOf("popularCount").orElse(d.popularCount).forGetter(c -> c.popularCount),
					Codec.INT.fieldOf("unpopularCount").orElse(d.unpopularCount).forGetter(c -> c.unpopularCount),
					Codec.DOUBLE.fieldOf("popularMin").orElse(d.popularMin).forGetter(c -> c.popularMin),
					Codec.DOUBLE.fieldOf("popularMax").orElse(d.popularMax).forGetter(c -> c.popularMax),
					Codec.DOUBLE.fieldOf("unpopularMin").orElse(d.unpopularMin).forGetter(c -> c.unpopularMin),
					Codec.DOUBLE.fieldOf("unpopularMax").orElse(d.unpopularMax).forGetter(c -> c.unpopularMax),
					Codec.INT.fieldOf("minGoods").orElse(d.minGoods).forGetter(c -> c.minGoods)
			).apply(i, Trend::new);
		});
	}

	/** A-5 (stage 10). */
	public static final class Trader {
		public boolean spawnOnOpen = true;

		public Trader() {
		}

		Trader(boolean spawnOnOpen) {
			this.spawnOnOpen = spawnOnOpen;
		}

		static final Codec<Trader> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.fieldOf("spawnOnOpen").orElse(true).forGetter(c -> c.spawnOnOpen)
		).apply(i, Trader::new));
	}

	/** H (stage 14). */
	public static final class Villager {
		public boolean coinTrades = true;
		public int emeraldPrice = 30;
		/** H-4 14b: the wandering trader also takes coins (only while coinTrades is on). */
		public boolean wanderingTraderCoins = true;
		/** H-2 14c: villagers never sell goods below base_price × this (0 = off). */
		public double minGoodsPriceMultiplier = 1.4;
		/** H-3 (v1.15): a coin trade can also be paid with its emeralds, unless the result is a market good. */
		public boolean acceptEmeralds = true;
		/** H-3 (v1.16): emeralds asked for an emerald payment = vanilla's count × this. */
		public int emeraldMultiplier = 10;
		/** AC-1 (v1.48): the village's villagers bring in the goods of their professions (restock r grows). */
		public boolean production = true;
		/** AC-1: restock r grows by this per level (novice 1 .. master 5) of the matching villagers. */
		public double productionPerLevel = 0.1;
		/** AC-1: at most this much (r × (1 + this)). */
		public double productionMax = 1.0;
		/** AC-2: B of the matching goods falls by this per level of the matching villagers. */
		public double productionPricePerLevel = 0.01;
		/** AC-2: at most this much (B × (1 − this)). */
		public double productionPriceMax = 0.15;
		/** AC-2: goods added by the skilled villagers (expert and master, one each), at most this many (0 = off). */
		public int productionExtraGoods = 3;
		/** AC-3 (v1.50): the village's villagers buy daily needs from the market's stock. */
		public boolean shopping = true;
		/** AC-3: scale of what each villager buys per day (1 = the table's amounts). */
		public double shoppingPerVillager = 1.0;
		/** AC-3: B of a needed good rises by at most this much (B × (1 + this)). */
		public double shoppingPriceMax = 0.2;
		/** AC-4 (v1.51): the villagers' carts carry surplus stock to a nearby market and bring back what is short. */
		public boolean transport = true;
		/** AC-4: markets within this many blocks (same dimension) are reached by the carts. */
		public int transportRange = 512;
		/** AC-4: items the carts carry per villager per day. */
		public double transportPerVillager = 1.0;
		/** AC-4: at most this many items a day. */
		public int transportMax = 64;
		/** AC-4: share of each carried item that also moves the pressure X (prices even out a little). */
		public double transportPressure = 0.5;
		/** AC-5 (v1.52): villages post work goals players finish with materials and coins. */
		public boolean goals = true;
		/** AC-5: villagers a market needs to post a goal. */
		public int goalMinVillagers = 3;
		/** AC-5: the highest level of a work site. */
		public int goalMaxLevel = 3;
		/** AC-5: target stock T of a site's goods grows by this per level. */
		public double goalStockPerLevel = 0.25;
		/** AC-5: restock r of a site's goods grows by this per level. */
		public double goalRestockPerLevel = 0.25;
		/** AC-5: a site counts as this many villager levels of its trait per level (AC-1 / AC-2). */
		public int goalWorkPerLevel = 5;
		/** AC-5: goods the sites add to the market (one per level), at most this many. */
		public int goalExtraGoods = 3;
		/** AC-5: a goal nobody helped with is replaced after this many days (0 = never). */
		public int goalExpireDays = 14;
		/** AC-5: development points a finished goal gives, × the level. */
		public double goalPoints = 300;
		/** AC-5: reputation a finished goal gives, × the level, shared by what each helper gave. */
		public double goalReputation = 60;
		/** AC-5 (v1.57): each level of a finished site puts up a small plot near the market (a field, a pen...). */
		public boolean goalDecor = true;

		public Villager() {
		}

		Villager(boolean coinTrades, int emeraldPrice, boolean wanderingTraderCoins, double minGoodsPriceMultiplier, boolean acceptEmeralds,
				int emeraldMultiplier, boolean production, double productionPerLevel, double productionMax, double productionPricePerLevel,
				double productionPriceMax, int productionExtraGoods, boolean shopping, double shoppingPerVillager, double shoppingPriceMax,
				Extra extra) {
			this.transport = extra.transport();
			this.transportRange = extra.range();
			this.transportPerVillager = extra.perVillager();
			this.transportMax = extra.max();
			this.transportPressure = extra.pressure();
			this.goals = extra.goals();
			this.goalMinVillagers = extra.goalMinVillagers();
			this.goalMaxLevel = extra.goalMaxLevel();
			this.goalStockPerLevel = extra.goalStockPerLevel();
			this.goalRestockPerLevel = extra.goalRestockPerLevel();
			this.goalWorkPerLevel = extra.goalWorkPerLevel();
			this.goalExtraGoods = extra.goalExtraGoods();
			this.goalExpireDays = extra.goalExpireDays();
			this.goalPoints = extra.goalPoints();
			this.goalReputation = extra.goalReputation();
			this.goalDecor = extra.goalDecor();
			this.shopping = shopping;
			this.shoppingPerVillager = shoppingPerVillager;
			this.shoppingPriceMax = shoppingPriceMax;
			this.productionPricePerLevel = productionPricePerLevel;
			this.productionPriceMax = productionPriceMax;
			this.productionExtraGoods = productionExtraGoods;
			this.production = production;
			this.productionPerLevel = productionPerLevel;
			this.productionMax = productionMax;
			this.coinTrades = coinTrades;
			this.emeraldPrice = emeraldPrice;
			this.wanderingTraderCoins = wanderingTraderCoins;
			this.minGoodsPriceMultiplier = minGoodsPriceMultiplier;
			this.acceptEmeralds = acceptEmeralds;
			this.emeraldMultiplier = emeraldMultiplier;
		}

		static final Codec<Villager> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.BOOL.fieldOf("coinTrades").orElse(true).forGetter(c -> c.coinTrades),
				Codec.INT.fieldOf("emeraldPrice").orElse(30).forGetter(c -> c.emeraldPrice),
				Codec.BOOL.fieldOf("wanderingTraderCoins").orElse(true).forGetter(c -> c.wanderingTraderCoins),
				Codec.DOUBLE.fieldOf("minGoodsPriceMultiplier").orElse(1.4).forGetter(c -> c.minGoodsPriceMultiplier),
				Codec.BOOL.fieldOf("acceptEmeralds").orElse(true).forGetter(c -> c.acceptEmeralds),
				Codec.INT.fieldOf("emeraldMultiplier").orElse(10).forGetter(c -> c.emeraldMultiplier),
				Codec.BOOL.fieldOf("production").orElse(true).forGetter(c -> c.production),
				Codec.DOUBLE.fieldOf("productionPerLevel").orElse(0.1).forGetter(c -> c.productionPerLevel),
				Codec.DOUBLE.fieldOf("productionMax").orElse(1.0).forGetter(c -> c.productionMax),
				Codec.DOUBLE.fieldOf("productionPricePerLevel").orElse(0.01).forGetter(c -> c.productionPricePerLevel),
				Codec.DOUBLE.fieldOf("productionPriceMax").orElse(0.15).forGetter(c -> c.productionPriceMax),
				Codec.INT.fieldOf("productionExtraGoods").orElse(3).forGetter(c -> c.productionExtraGoods),
				Codec.BOOL.fieldOf("shopping").orElse(true).forGetter(c -> c.shopping),
				Codec.DOUBLE.fieldOf("shoppingPerVillager").orElse(1.0).forGetter(c -> c.shoppingPerVillager),
				Codec.DOUBLE.fieldOf("shoppingPriceMax").orElse(0.2).forGetter(c -> c.shoppingPriceMax),
				Extra.CODEC.forGetter(c -> new Extra(c.transport, c.transportRange, c.transportPerVillager, c.transportMax, c.transportPressure,
						c.goals, c.goalMinVillagers, c.goalMaxLevel, c.goalStockPerLevel, c.goalRestockPerLevel, c.goalWorkPerLevel, c.goalExtraGoods,
						c.goalExpireDays, c.goalPoints, c.goalReputation, c.goalDecor))
		).apply(i, Villager::new));

		/** AC-4 / AC-5: the carts' and work goals' fields, in the same JSON object (the codec holds 16 fields at most). */
		record Extra(boolean transport, int range, double perVillager, int max, double pressure, boolean goals, int goalMinVillagers,
				int goalMaxLevel, double goalStockPerLevel, double goalRestockPerLevel, int goalWorkPerLevel, int goalExtraGoods, int goalExpireDays,
				double goalPoints, double goalReputation, boolean goalDecor) {
			static final com.mojang.serialization.MapCodec<Extra> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
					Codec.BOOL.fieldOf("transport").orElse(true).forGetter(Extra::transport),
					Codec.INT.fieldOf("transportRange").orElse(512).forGetter(Extra::range),
					Codec.DOUBLE.fieldOf("transportPerVillager").orElse(1.0).forGetter(Extra::perVillager),
					Codec.INT.fieldOf("transportMax").orElse(64).forGetter(Extra::max),
					Codec.DOUBLE.fieldOf("transportPressure").orElse(0.5).forGetter(Extra::pressure),
					Codec.BOOL.fieldOf("goals").orElse(true).forGetter(Extra::goals),
					Codec.INT.fieldOf("goalMinVillagers").orElse(3).forGetter(Extra::goalMinVillagers),
					Codec.INT.fieldOf("goalMaxLevel").orElse(3).forGetter(Extra::goalMaxLevel),
					Codec.DOUBLE.fieldOf("goalStockPerLevel").orElse(0.25).forGetter(Extra::goalStockPerLevel),
					Codec.DOUBLE.fieldOf("goalRestockPerLevel").orElse(0.25).forGetter(Extra::goalRestockPerLevel),
					Codec.INT.fieldOf("goalWorkPerLevel").orElse(5).forGetter(Extra::goalWorkPerLevel),
					Codec.INT.fieldOf("goalExtraGoods").orElse(3).forGetter(Extra::goalExtraGoods),
					Codec.INT.fieldOf("goalExpireDays").orElse(14).forGetter(Extra::goalExpireDays),
					Codec.DOUBLE.fieldOf("goalPoints").orElse(300.0).forGetter(Extra::goalPoints),
					Codec.DOUBLE.fieldOf("goalReputation").orElse(60.0).forGetter(Extra::goalReputation),
					Codec.BOOL.fieldOf("goalDecor").orElse(true).forGetter(Extra::goalDecor)
			).apply(i, Extra::new));
		}
	}

	/**
	 * B-3: changes to the consumables tag ({@code #ak_trade_expansion:consumables}) without a datapack, as item ids.
	 * {@code remove} wins over {@code add} and the tag. Edited by {@code /aktradeex consumable} and the config screen.
	 */
	public static final class Consumables {
		public List<String> add = new ArrayList<>();
		public List<String> remove = new ArrayList<>();

		public Consumables() {
		}

		Consumables(List<String> add, List<String> remove) {
			this.add = new ArrayList<>(add);
			this.remove = new ArrayList<>(remove);
		}

		static final Codec<Consumables> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.listOf().fieldOf("add").orElse(List.of()).forGetter(c -> c.add),
				Codec.STRING.listOf().fieldOf("remove").orElse(List.of()).forGetter(c -> c.remove)
		).apply(i, Consumables::new));
	}

/** L-2 / M (Q39): reputation of each player with each market. */
	public static final class Reputation {
		/** Reputation on / off (off: everyone is at level 0, nothing changes it). */
		public boolean enabled = true;
		/** Points for levels 1..5. */
		public List<Integer> levelThresholds = new ArrayList<>(List.of(50, 150, 400, 1000, 2500));
		/** Points halve over this many in-game days (0 = no decay). */
		public double halfLifeDays = 30.0;
		/** Points per copper of a trade at the market (100c = 1 point). */
		public double pointsPerCoin = 0.01;
		/** Trade points for selling a good that is short (K) are multiplied by this. */
		public double shortageMultiplier = 2.0;
		/** Points for delivering a request of difficulty 1..3. */
		public List<Integer> questPoints = new ArrayList<>(List.of(10, 25, 50));
		/** Delivering a request you accepted multiplies its points by this. */
		public double acceptedQuestMultiplier = 1.5;
		/** Points per trade with a villager near the market. */
		public double villagerTradePoints = 1.0;
		/** Points lost per hit on a villager or trader near the market. */
		public double attackPenalty = 20.0;
		/** Points lost for killing a villager or trader near the market. */
		public double killPenalty = 100.0;
		/** Points lost per star when an accepted request expires undelivered. */
		public double questFailPenalty = 10.0;
		/** Buy prices cheaper / sell prices higher by this per level (capped per good, B-6). */
		public double priceBonusPerLevel = 0.01;
		/** Request rewards higher by this per level. */
		public double rewardBonusPerLevel = 0.04;
		/** Level needed to deliver 3-star requests (0 = anyone). */
		public int hardQuestLevel = 3;
		/** Level from which the extra specials of the market are shown. */
		public int specialBonusLevel = 4;
		/** Extra specials (D-5) shown only to players at specialBonusLevel or above. */
		public int specialBonusCount = 1;

		public Reputation() {
		}

		Reputation(boolean enabled, List<Integer> levelThresholds, double halfLifeDays, double pointsPerCoin, double shortageMultiplier, List<Integer> questPoints, double acceptedQuestMultiplier, double villagerTradePoints, double attackPenalty, double killPenalty, double questFailPenalty, double priceBonusPerLevel, double rewardBonusPerLevel, int hardQuestLevel, int specialBonusLevel, int specialBonusCount) {
			this.enabled = enabled;
			this.levelThresholds = new ArrayList<>(levelThresholds);
			this.halfLifeDays = halfLifeDays;
			this.pointsPerCoin = pointsPerCoin;
			this.shortageMultiplier = shortageMultiplier;
			this.questPoints = new ArrayList<>(questPoints);
			this.acceptedQuestMultiplier = acceptedQuestMultiplier;
			this.villagerTradePoints = villagerTradePoints;
			this.attackPenalty = attackPenalty;
			this.killPenalty = killPenalty;
			this.questFailPenalty = questFailPenalty;
			this.priceBonusPerLevel = priceBonusPerLevel;
			this.rewardBonusPerLevel = rewardBonusPerLevel;
			this.hardQuestLevel = hardQuestLevel;
			this.specialBonusLevel = specialBonusLevel;
			this.specialBonusCount = specialBonusCount;
		}

		static final Codec<Reputation> CODEC = RecordCodecBuilder.create(i -> {
			Reputation d = new Reputation();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.INT.listOf().fieldOf("levelThresholds").orElse(d.levelThresholds).forGetter(c -> c.levelThresholds),
					Codec.DOUBLE.fieldOf("halfLifeDays").orElse(d.halfLifeDays).forGetter(c -> c.halfLifeDays),
					Codec.DOUBLE.fieldOf("pointsPerCoin").orElse(d.pointsPerCoin).forGetter(c -> c.pointsPerCoin),
					Codec.DOUBLE.fieldOf("shortageMultiplier").orElse(d.shortageMultiplier).forGetter(c -> c.shortageMultiplier),
					Codec.INT.listOf().fieldOf("questPoints").orElse(d.questPoints).forGetter(c -> c.questPoints),
					Codec.DOUBLE.fieldOf("acceptedQuestMultiplier").orElse(d.acceptedQuestMultiplier).forGetter(c -> c.acceptedQuestMultiplier),
					Codec.DOUBLE.fieldOf("villagerTradePoints").orElse(d.villagerTradePoints).forGetter(c -> c.villagerTradePoints),
					Codec.DOUBLE.fieldOf("attackPenalty").orElse(d.attackPenalty).forGetter(c -> c.attackPenalty),
					Codec.DOUBLE.fieldOf("killPenalty").orElse(d.killPenalty).forGetter(c -> c.killPenalty),
					Codec.DOUBLE.fieldOf("questFailPenalty").orElse(d.questFailPenalty).forGetter(c -> c.questFailPenalty),
					Codec.DOUBLE.fieldOf("priceBonusPerLevel").orElse(d.priceBonusPerLevel).forGetter(c -> c.priceBonusPerLevel),
					Codec.DOUBLE.fieldOf("rewardBonusPerLevel").orElse(d.rewardBonusPerLevel).forGetter(c -> c.rewardBonusPerLevel),
					Codec.INT.fieldOf("hardQuestLevel").orElse(d.hardQuestLevel).forGetter(c -> c.hardQuestLevel),
					Codec.INT.fieldOf("specialBonusLevel").orElse(d.specialBonusLevel).forGetter(c -> c.specialBonusLevel),
					Codec.INT.fieldOf("specialBonusCount").orElse(d.specialBonusCount).forGetter(c -> c.specialBonusCount)
			).apply(i, Reputation::new);
		});

		public int[] levelThresholdArray() {
			return levelThresholds.stream().mapToInt(Integer::intValue).toArray();
		}
	}

	/** N (Q56 / Q57): village development points, facilities and their effects. */
	public static final class Development {
		/** Development on / off (off: no tab, nothing is counted; facilities already built keep their effects). */
		public boolean enabled = true;
		/** Dimensions whose markets can develop. */
		public List<String> dimensions = new ArrayList<>(List.of("minecraft:overworld"));
		/** Development points per copper donated. */
		public double pointsPerCoin = 1.0;
		/** Donated materials give base price B × count × this. */
		public double materialMultiplier = 1.5;
		/** Share of a request's reward added as development points (transport: to both markets). */
		public double questRewardRatio = 0.5;
		/** Development points per copper traded at the market. */
		public double tradePointsPerCoin = 0.02;
		/** Points halve over this many in-game days (0 = no decay). */
		public double halfLifeDays = 0.0;
		/** Completed facilities needed for level bonus +1, +2, ... (ascending). */
		public List<Integer> levelBonusThresholds = new ArrayList<>(List.of(2, 4));
		/** Reputation level needed to choose a facility to build. */
		public int buildReputationLevel = 2;
		/** Facilities that may be under construction at the same time per market. */
		public int maxConcurrentBuilds = 1;
		/** In-game days a facility takes to build. */
		public double buildDays = 2.0;
		/** Horizontal radius around the market center searched for a site (and for markers) at market level 1. */
		public int siteRadius = 32;
		/** v0.67: blocks the site radius grows per market level above 1 (at most DevelopmentMath.MAX_SITE_RADIUS). */
		public int siteRadiusPerLevel = 8;
		/** Positions tried by one site search (4096 covers the whole of the largest radius). */
		public int siteSearchLimit = 4096;
		/** Share of the development cost paid to rebuild a destroyed facility. */
		public double rebuildCostRatio = 0.5;
		/** Completed facilities cannot be broken in survival or by explosions. */
		public boolean protectFacilities = false;
		/** Warehouse: multiplier of the stock cap Scap. */
		public double warehouseStockMultiplier = 1.5;
		/** Warehouse: multiplier of the restock speed r. */
		public double warehouseRestockMultiplier = 1.5;
		/** Request hall: extra request slots. */
		public int questHallExtraQuests = 2;
		/** Request hall: extra transport request slots. */
		public int questHallExtraTransport = 1;
		/** Inn: villagers arriving when it is completed for the first time. */
		public int innVillagers = 2;
		/** Bank: interest cap multiplier for accounts registered with the bank building. */
		public double bankInterestMaxMultiplier = 2.0;
		/** Reputation points per development point donated (M). */
		public double reputationPerPoint = 0.03;
		/** v0.42: a facility can only be built once all its wanted materials are donated. */
		public boolean requireMaterials = true;
		/** v0.42: wanted counts of the facility data are multiplied by this. */
		public double materialCountMultiplier = 4.0;
		/** v0.44: sites under construction show an outline, wood chips and a quiet hammering sound. */
		public boolean constructionEffects = true;
		/** Fountain: multiplier of the reputation gained at the market. */
		public double fountainReputationMultiplier = 1.25;
		/** Park: multiplier of the development points the market gains. */
		public double parkPointsMultiplier = 1.25;
		/** v0.51 clock tower: multiplier of the recovery half-life H of every good (smaller = faster). */
		public double clockTowerRecoveryMultiplier = 0.75;
		/** v0.51 watchtower: multiplier of the carrier accident chance on trips from / to the market. */
		public double watchtowerAccidentMultiplier = 0.5;
		/** v0.51 watchtower: multiplier of the rival guild pushes the market gets. */
		public double watchtowerRivalMultiplier = 0.5;
		/** v0.51 tavern: multiplier of the board radius and of the number of markets it lists. */
		public double tavernBoardMultiplier = 2.0;
		/** v0.51 market hall: goods added to the market's count. */
		public int marketHallExtraGoods = 2;
		/** v0.51 harbor: multiplier of the reward of new transport requests from / to the market. */
		public double harborRewardMultiplier = 1.25;
		/** v0.51 harbor: multiplier of carrier travel times from / to the market. */
		public double harborTravelMultiplier = 0.75;
		/** v0.51 theater: trends in fashion raise B by this many times their bonus; out of fashion lower it by 1 / this. */
		public double theaterTrendMultiplier = 1.5;
		/** v0.51 hot spring: multiplier of the rest after an accident of carriers hired at the market. */
		public double hotSpringRestMultiplier = 0.5;
		/** v0.51 hot spring: multiplier of the chance that such a carrier quits after an accident. */
		public double hotSpringQuitMultiplier = 0.5;
		/** v0.51 festival plaza: a festival day every this many days. */
		public int festivalIntervalDays = 5;
		/** v0.51 festival plaza: multiplier of reputation and development points on a festival day. */
		public double festivalMultiplier = 2.0;
		/** Mint: coins minted there are worth this many times the minting recipe (E-2). */
		public double mintValueMultiplier = 1.5;
		/** v0.79 station: more trade routes the market can have (C-5, added to route.maxRoutesPerMarket). */
		public int stationExtraRoutes = 2;
		/** v0.79 station: the least share of price changes on routes from / to the market (instead of route.roadWeight if higher). */
		public double stationRoadWeight = 0.75;
		/** v0.79 appraiser: more of today's specials (D-5). */
		public int appraiserExtraSpecials = 1;
		/** v0.79 appraiser: multiplier of B for today's specials there (instead of market.specialPriceMultiplier). */
		public double appraiserSpecialPriceMultiplier = 1.0;
		/** v0.79 wholesaler: more shortage slots (K, added to demand.maxShortages). */
		public int wholesalerExtraShortages = 1;
		/** v0.79 wholesaler: multiplier of the development points for fulfilling a shortage (K-2). */
		public double wholesalerFulfillMultiplier = 1.5;
		/** v0.79 guild hall: clerks hired there sell this many times as much (their sales move X by 1 / this per unit). */
		public double guildHallClerkSpeedMultiplier = 1.5;
		/** v0.79 guild hall: multiplier of the wage of clerks hired there. */
		public double guildHallClerkWageMultiplier = 0.75;
		/** v0.79 chapel: multiplier of the speed reputation fades at the market (0 = it does not fade). */
		public double chapelReputationDecayMultiplier = 0.5;
		/** v0.79 town hall: multiplier of the materials the market's other facilities need. */
		public double townHallMaterialMultiplier = 0.75;
		/** v0.79 workshop: multiplier of the coin prices of villager trades near the market (H). */
		public double workshopVillagerPriceMultiplier = 0.9;
		/** N-11 (v0.86): completed buildings can be raised to level 2 and 3. */
		public boolean upgradeEnabled = true;
		/** N-11: development points and materials of raising a building to level 2 / 3, as a multiple of building it. */
		public List<Double> upgradeCostMultipliers = new ArrayList<>(List.of(1.0, 1.5));
		/** N-11: strength of the effects at level 2 / 3 (1 = as at level 1; the growth is the part above 1). */
		public List<Double> upgradeEffectSteps = new ArrayList<>(List.of(1.5, 2.0));
		/** N-11: the side bonus of a direction (more reputation / development points) per level above 1. */
		public double upgradePerkBonus = 0.15;
		/** N-13 (v1.13): the largest width / depth of a building built with another mod's look (a blueprint, FacilityLook). */
		public int lookMaxSize = 32;

		public Development() {
		}

		/** Second half of the fields (RecordCodecBuilder takes 16 at most). */
		private record Facilities(int siteSearchLimit, double rebuildCostRatio, boolean protectFacilities, double warehouseStockMultiplier,
				double warehouseRestockMultiplier, int questHallExtraQuests, int questHallExtraTransport, int innVillagers,
				double bankInterestMaxMultiplier, double reputationPerPoint, boolean requireMaterials, double materialCountMultiplier,
				boolean constructionEffects, double fountainReputationMultiplier, double parkPointsMultiplier, int siteRadiusPerLevel) {
			static final MapCodec<Facilities> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Development d = new Development();
				return i.group(
						Codec.INT.fieldOf("siteSearchLimit").orElse(d.siteSearchLimit).forGetter(Facilities::siteSearchLimit),
						Codec.DOUBLE.fieldOf("rebuildCostRatio").orElse(d.rebuildCostRatio).forGetter(Facilities::rebuildCostRatio),
						Codec.BOOL.fieldOf("protectFacilities").orElse(d.protectFacilities).forGetter(Facilities::protectFacilities),
						Codec.DOUBLE.fieldOf("warehouseStockMultiplier").orElse(d.warehouseStockMultiplier).forGetter(Facilities::warehouseStockMultiplier),
						Codec.DOUBLE.fieldOf("warehouseRestockMultiplier").orElse(d.warehouseRestockMultiplier).forGetter(Facilities::warehouseRestockMultiplier),
						Codec.INT.fieldOf("questHallExtraQuests").orElse(d.questHallExtraQuests).forGetter(Facilities::questHallExtraQuests),
						Codec.INT.fieldOf("questHallExtraTransport").orElse(d.questHallExtraTransport).forGetter(Facilities::questHallExtraTransport),
						Codec.INT.fieldOf("innVillagers").orElse(d.innVillagers).forGetter(Facilities::innVillagers),
						Codec.DOUBLE.fieldOf("bankInterestMaxMultiplier").orElse(d.bankInterestMaxMultiplier).forGetter(Facilities::bankInterestMaxMultiplier),
						Codec.DOUBLE.fieldOf("reputationPerPoint").orElse(d.reputationPerPoint).forGetter(Facilities::reputationPerPoint),
						Codec.BOOL.fieldOf("requireMaterials").orElse(d.requireMaterials).forGetter(Facilities::requireMaterials),
						Codec.DOUBLE.fieldOf("materialCountMultiplier").orElse(d.materialCountMultiplier).forGetter(Facilities::materialCountMultiplier),
						Codec.BOOL.fieldOf("constructionEffects").orElse(d.constructionEffects).forGetter(Facilities::constructionEffects),
						Codec.DOUBLE.fieldOf("fountainReputationMultiplier").orElse(d.fountainReputationMultiplier).forGetter(Facilities::fountainReputationMultiplier),
						Codec.DOUBLE.fieldOf("parkPointsMultiplier").orElse(d.parkPointsMultiplier).forGetter(Facilities::parkPointsMultiplier),
						Codec.INT.fieldOf("siteRadiusPerLevel").orElse(d.siteRadiusPerLevel).forGetter(Facilities::siteRadiusPerLevel)
				).apply(i, Facilities::new);
			});
		}

		private static final MapCodec<Development> POINTS_CODEC = RecordCodecBuilder.mapCodec(i -> {
			Development d = new Development();
			return i.group(
					Codec.BOOL.fieldOf("enabled").orElse(d.enabled).forGetter(c -> c.enabled),
					Codec.STRING.listOf().fieldOf("dimensions").orElse(d.dimensions).forGetter(c -> c.dimensions),
					Codec.DOUBLE.fieldOf("pointsPerCoin").orElse(d.pointsPerCoin).forGetter(c -> c.pointsPerCoin),
					Codec.DOUBLE.fieldOf("materialMultiplier").orElse(d.materialMultiplier).forGetter(c -> c.materialMultiplier),
					Codec.DOUBLE.fieldOf("questRewardRatio").orElse(d.questRewardRatio).forGetter(c -> c.questRewardRatio),
					Codec.DOUBLE.fieldOf("tradePointsPerCoin").orElse(d.tradePointsPerCoin).forGetter(c -> c.tradePointsPerCoin),
					Codec.DOUBLE.fieldOf("halfLifeDays").orElse(d.halfLifeDays).forGetter(c -> c.halfLifeDays),
					Codec.INT.listOf().fieldOf("levelBonusThresholds").orElse(d.levelBonusThresholds).forGetter(c -> c.levelBonusThresholds),
					Codec.INT.fieldOf("buildReputationLevel").orElse(d.buildReputationLevel).forGetter(c -> c.buildReputationLevel),
					Codec.INT.fieldOf("maxConcurrentBuilds").orElse(d.maxConcurrentBuilds).forGetter(c -> c.maxConcurrentBuilds),
					Codec.DOUBLE.fieldOf("buildDays").orElse(d.buildDays).forGetter(c -> c.buildDays),
					Codec.INT.fieldOf("siteRadius").orElse(d.siteRadius).forGetter(c -> c.siteRadius)
			).apply(i, (enabled, dimensions, pointsPerCoin, materialMultiplier, questRewardRatio, tradePointsPerCoin, halfLifeDays,
					levelBonusThresholds, buildReputationLevel, maxConcurrentBuilds, buildDays, siteRadius) -> {
				Development c = new Development();
				c.enabled = enabled;
				c.dimensions = new ArrayList<>(dimensions);
				c.pointsPerCoin = pointsPerCoin;
				c.materialMultiplier = materialMultiplier;
				c.questRewardRatio = questRewardRatio;
				c.tradePointsPerCoin = tradePointsPerCoin;
				c.halfLifeDays = halfLifeDays;
				c.levelBonusThresholds = new ArrayList<>(levelBonusThresholds);
				c.buildReputationLevel = buildReputationLevel;
				c.maxConcurrentBuilds = maxConcurrentBuilds;
				c.buildDays = buildDays;
				c.siteRadius = siteRadius;
				return c;
			});
		});

		/** Third part of the fields (v0.51 buildings). */
		private record Buildings(double clockTowerRecoveryMultiplier, double watchtowerAccidentMultiplier, double watchtowerRivalMultiplier,
				double tavernBoardMultiplier, int marketHallExtraGoods, double harborRewardMultiplier, double harborTravelMultiplier,
				double theaterTrendMultiplier, double hotSpringRestMultiplier, double hotSpringQuitMultiplier, int festivalIntervalDays,
				double festivalMultiplier, double mintValueMultiplier) {
			static final MapCodec<Buildings> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Development d = new Development();
				return i.group(
						Codec.DOUBLE.fieldOf("clockTowerRecoveryMultiplier").orElse(d.clockTowerRecoveryMultiplier).forGetter(Buildings::clockTowerRecoveryMultiplier),
						Codec.DOUBLE.fieldOf("watchtowerAccidentMultiplier").orElse(d.watchtowerAccidentMultiplier).forGetter(Buildings::watchtowerAccidentMultiplier),
						Codec.DOUBLE.fieldOf("watchtowerRivalMultiplier").orElse(d.watchtowerRivalMultiplier).forGetter(Buildings::watchtowerRivalMultiplier),
						Codec.DOUBLE.fieldOf("tavernBoardMultiplier").orElse(d.tavernBoardMultiplier).forGetter(Buildings::tavernBoardMultiplier),
						Codec.INT.fieldOf("marketHallExtraGoods").orElse(d.marketHallExtraGoods).forGetter(Buildings::marketHallExtraGoods),
						Codec.DOUBLE.fieldOf("harborRewardMultiplier").orElse(d.harborRewardMultiplier).forGetter(Buildings::harborRewardMultiplier),
						Codec.DOUBLE.fieldOf("harborTravelMultiplier").orElse(d.harborTravelMultiplier).forGetter(Buildings::harborTravelMultiplier),
						Codec.DOUBLE.fieldOf("theaterTrendMultiplier").orElse(d.theaterTrendMultiplier).forGetter(Buildings::theaterTrendMultiplier),
						Codec.DOUBLE.fieldOf("hotSpringRestMultiplier").orElse(d.hotSpringRestMultiplier).forGetter(Buildings::hotSpringRestMultiplier),
						Codec.DOUBLE.fieldOf("hotSpringQuitMultiplier").orElse(d.hotSpringQuitMultiplier).forGetter(Buildings::hotSpringQuitMultiplier),
						Codec.INT.fieldOf("festivalIntervalDays").orElse(d.festivalIntervalDays).forGetter(Buildings::festivalIntervalDays),
						Codec.DOUBLE.fieldOf("festivalMultiplier").orElse(d.festivalMultiplier).forGetter(Buildings::festivalMultiplier),
						Codec.DOUBLE.fieldOf("mintValueMultiplier").orElse(d.mintValueMultiplier).forGetter(Buildings::mintValueMultiplier)
				).apply(i, Buildings::new);
			});
		}

		private static final MapCodec<Development> FIRST_CODEC = Codec.mapPair(POINTS_CODEC, Facilities.CODEC).xmap(pair -> {
			Development c = pair.getFirst();
			Facilities f = pair.getSecond();
			c.siteSearchLimit = f.siteSearchLimit();
			c.rebuildCostRatio = f.rebuildCostRatio();
			c.protectFacilities = f.protectFacilities();
			c.warehouseStockMultiplier = f.warehouseStockMultiplier();
			c.warehouseRestockMultiplier = f.warehouseRestockMultiplier();
			c.questHallExtraQuests = f.questHallExtraQuests();
			c.questHallExtraTransport = f.questHallExtraTransport();
			c.innVillagers = f.innVillagers();
			c.bankInterestMaxMultiplier = f.bankInterestMaxMultiplier();
			c.reputationPerPoint = f.reputationPerPoint();
			c.requireMaterials = f.requireMaterials();
			c.materialCountMultiplier = f.materialCountMultiplier();
			c.constructionEffects = f.constructionEffects();
			c.fountainReputationMultiplier = f.fountainReputationMultiplier();
			c.parkPointsMultiplier = f.parkPointsMultiplier();
			c.siteRadiusPerLevel = f.siteRadiusPerLevel();
			return c;
		}, c -> Pair.of(c, new Facilities(c.siteSearchLimit, c.rebuildCostRatio, c.protectFacilities, c.warehouseStockMultiplier,
				c.warehouseRestockMultiplier, c.questHallExtraQuests, c.questHallExtraTransport, c.innVillagers, c.bankInterestMaxMultiplier,
				c.reputationPerPoint, c.requireMaterials, c.materialCountMultiplier, c.constructionEffects, c.fountainReputationMultiplier,
				c.parkPointsMultiplier, c.siteRadiusPerLevel)));

		/** Fourth part of the fields (v0.79 buildings). */
		private record MoreBuildings(int stationExtraRoutes, double stationRoadWeight, int appraiserExtraSpecials,
				double appraiserSpecialPriceMultiplier, int wholesalerExtraShortages, double wholesalerFulfillMultiplier,
				double guildHallClerkSpeedMultiplier, double guildHallClerkWageMultiplier, double chapelReputationDecayMultiplier,
				double townHallMaterialMultiplier, double workshopVillagerPriceMultiplier, boolean upgradeEnabled, List<Double> upgradeCostMultipliers,
				List<Double> upgradeEffectSteps, double upgradePerkBonus, int lookMaxSize) {
			static final MapCodec<MoreBuildings> CODEC = RecordCodecBuilder.mapCodec(i -> {
				Development d = new Development();
				return i.group(
						Codec.INT.fieldOf("stationExtraRoutes").orElse(d.stationExtraRoutes).forGetter(MoreBuildings::stationExtraRoutes),
						Codec.DOUBLE.fieldOf("stationRoadWeight").orElse(d.stationRoadWeight).forGetter(MoreBuildings::stationRoadWeight),
						Codec.INT.fieldOf("appraiserExtraSpecials").orElse(d.appraiserExtraSpecials).forGetter(MoreBuildings::appraiserExtraSpecials),
						Codec.DOUBLE.fieldOf("appraiserSpecialPriceMultiplier").orElse(d.appraiserSpecialPriceMultiplier).forGetter(MoreBuildings::appraiserSpecialPriceMultiplier),
						Codec.INT.fieldOf("wholesalerExtraShortages").orElse(d.wholesalerExtraShortages).forGetter(MoreBuildings::wholesalerExtraShortages),
						Codec.DOUBLE.fieldOf("wholesalerFulfillMultiplier").orElse(d.wholesalerFulfillMultiplier).forGetter(MoreBuildings::wholesalerFulfillMultiplier),
						Codec.DOUBLE.fieldOf("guildHallClerkSpeedMultiplier").orElse(d.guildHallClerkSpeedMultiplier).forGetter(MoreBuildings::guildHallClerkSpeedMultiplier),
						Codec.DOUBLE.fieldOf("guildHallClerkWageMultiplier").orElse(d.guildHallClerkWageMultiplier).forGetter(MoreBuildings::guildHallClerkWageMultiplier),
						Codec.DOUBLE.fieldOf("chapelReputationDecayMultiplier").orElse(d.chapelReputationDecayMultiplier).forGetter(MoreBuildings::chapelReputationDecayMultiplier),
						Codec.DOUBLE.fieldOf("townHallMaterialMultiplier").orElse(d.townHallMaterialMultiplier).forGetter(MoreBuildings::townHallMaterialMultiplier),
						Codec.DOUBLE.fieldOf("workshopVillagerPriceMultiplier").orElse(d.workshopVillagerPriceMultiplier).forGetter(MoreBuildings::workshopVillagerPriceMultiplier),
						Codec.BOOL.fieldOf("upgradeEnabled").orElse(d.upgradeEnabled).forGetter(MoreBuildings::upgradeEnabled),
						Codec.DOUBLE.listOf().fieldOf("upgradeCostMultipliers").orElse(d.upgradeCostMultipliers).forGetter(MoreBuildings::upgradeCostMultipliers),
						Codec.DOUBLE.listOf().fieldOf("upgradeEffectSteps").orElse(d.upgradeEffectSteps).forGetter(MoreBuildings::upgradeEffectSteps),
						Codec.DOUBLE.fieldOf("upgradePerkBonus").orElse(d.upgradePerkBonus).forGetter(MoreBuildings::upgradePerkBonus),
						Codec.INT.fieldOf("lookMaxSize").orElse(d.lookMaxSize).forGetter(MoreBuildings::lookMaxSize)
				).apply(i, MoreBuildings::new);
			});
		}

		static final Codec<Development> CODEC = Codec.mapPair(Codec.mapPair(FIRST_CODEC, Buildings.CODEC).xmap(pair -> {
			Development c = pair.getFirst();
			Buildings b = pair.getSecond();
			c.clockTowerRecoveryMultiplier = b.clockTowerRecoveryMultiplier();
			c.watchtowerAccidentMultiplier = b.watchtowerAccidentMultiplier();
			c.watchtowerRivalMultiplier = b.watchtowerRivalMultiplier();
			c.tavernBoardMultiplier = b.tavernBoardMultiplier();
			c.marketHallExtraGoods = b.marketHallExtraGoods();
			c.harborRewardMultiplier = b.harborRewardMultiplier();
			c.harborTravelMultiplier = b.harborTravelMultiplier();
			c.theaterTrendMultiplier = b.theaterTrendMultiplier();
			c.hotSpringRestMultiplier = b.hotSpringRestMultiplier();
			c.hotSpringQuitMultiplier = b.hotSpringQuitMultiplier();
			c.festivalIntervalDays = b.festivalIntervalDays();
			c.festivalMultiplier = b.festivalMultiplier();
			c.mintValueMultiplier = b.mintValueMultiplier();
			return c;
		}, c -> Pair.of(c, new Buildings(c.clockTowerRecoveryMultiplier, c.watchtowerAccidentMultiplier, c.watchtowerRivalMultiplier,
				c.tavernBoardMultiplier, c.marketHallExtraGoods, c.harborRewardMultiplier, c.harborTravelMultiplier, c.theaterTrendMultiplier,
				c.hotSpringRestMultiplier, c.hotSpringQuitMultiplier, c.festivalIntervalDays, c.festivalMultiplier,
				c.mintValueMultiplier))), MoreBuildings.CODEC).xmap(pair -> {
			Development c = pair.getFirst();
			MoreBuildings b = pair.getSecond();
			c.stationExtraRoutes = b.stationExtraRoutes();
			c.stationRoadWeight = b.stationRoadWeight();
			c.appraiserExtraSpecials = b.appraiserExtraSpecials();
			c.appraiserSpecialPriceMultiplier = b.appraiserSpecialPriceMultiplier();
			c.wholesalerExtraShortages = b.wholesalerExtraShortages();
			c.wholesalerFulfillMultiplier = b.wholesalerFulfillMultiplier();
			c.guildHallClerkSpeedMultiplier = b.guildHallClerkSpeedMultiplier();
			c.guildHallClerkWageMultiplier = b.guildHallClerkWageMultiplier();
			c.chapelReputationDecayMultiplier = b.chapelReputationDecayMultiplier();
			c.townHallMaterialMultiplier = b.townHallMaterialMultiplier();
			c.workshopVillagerPriceMultiplier = b.workshopVillagerPriceMultiplier();
			c.upgradeEnabled = b.upgradeEnabled();
			c.upgradeCostMultipliers = new ArrayList<>(b.upgradeCostMultipliers());
			c.upgradeEffectSteps = new ArrayList<>(b.upgradeEffectSteps());
			c.upgradePerkBonus = b.upgradePerkBonus();
			c.lookMaxSize = b.lookMaxSize();
			return c;
		}, c -> Pair.of(c, new MoreBuildings(c.stationExtraRoutes, c.stationRoadWeight, c.appraiserExtraSpecials,
				c.appraiserSpecialPriceMultiplier, c.wholesalerExtraShortages, c.wholesalerFulfillMultiplier, c.guildHallClerkSpeedMultiplier,
				c.guildHallClerkWageMultiplier, c.chapelReputationDecayMultiplier, c.townHallMaterialMultiplier,
				c.workshopVillagerPriceMultiplier, c.upgradeEnabled, c.upgradeCostMultipliers, c.upgradeEffectSteps, c.upgradePerkBonus, c.lookMaxSize))).codec();

		public int[] levelBonusThresholdArray() {
			return levelBonusThresholds.stream().mapToInt(Integer::intValue).toArray();
		}
	}

	/** Logs under the mod prefix; used by {@link ConfigValidator}. */
	static void warn(String message, Object... args) {
		TradeExpansion.LOGGER.warn("config: " + message, args);
	}
}
