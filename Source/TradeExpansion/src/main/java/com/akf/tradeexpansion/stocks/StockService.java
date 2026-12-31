package com.akf.tradeexpansion.stocks;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.RivalMath;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.core.StockMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.StockRequestC2S;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.rival.Campaign;
import com.akf.tradeexpansion.rival.RivalService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Guild shares (design Y): buying and selling on the bank tab, moving the prices once a market-clock day by the scores
 * of the guilds' campaigns, the market events (Y-4) and the trading volume (Y-5), and sending the shares page. Server
 * side only.
 */
public final class StockService {
	private static int tickCounter;

	private StockService() {
	}

	private static TradeExpansionConfig.Stocks config() {
		return TradeExpansionConfig.get().stocks;
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++tickCounter % 20 == 0) update(server);
		});
		TradeExpansionEvents.TRADE.register(StockService::onTrade);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> tellDividends(handler.getPlayer()));
	}

	/**
	 * Y-5: a player's trade on the trade screen (or "sell all") adds its amount to the volume of every guild dealing in
	 * the goods; a sale of goods a market event is raising the price of here counts twice.
	 */
	static void onTrade(TradeExpansionEvents.Trade trade) {
		if (!available() || trade.total() <= 0) return;
		MinecraftServer server = trade.player().level().getServer();
		Market market = MarketRegistry.get(server).get(trade.marketId());
		boolean eventSale = !trade.buy() && market != null && market.eventMultipliers().getOrDefault(trade.goods(), 1.0) > 1.0;
		long amount = eventSale ? Math.multiplyExact(trade.total(), (long) StockMath.EVENT_SALE_WEIGHT) : trade.total();
		StockData data = StockData.get(server);
		boolean counted = false;
		for (Map.Entry<Identifier, RivalGuilds.Guild> e : RivalGuilds.all().entrySet()) {
			if (!e.getValue().dealsIn(trade.goods())) continue;
			StockData.Guild g = data.guild(e.getKey());
			g.volume = g.volume > Long.MAX_VALUE - amount ? Long.MAX_VALUE : g.volume + amount;
			counted = true;
		}
		if (counted) data.setDirty();
	}

	/** Y-1: shares can be bought (and prices move): {@code stocks.enabled} and the rival guilds are on. */
	public static boolean available() {
		return config().enabled && TradeExpansionConfig.get().rivals.enabled;
	}

	/** Y-2: the share price of {@code guild} now. */
	public static long price(StockData data, Identifier guild) {
		StockData.Guild g = data.find(guild);
		return StockMath.price(config().initialPrice, g == null ? 0 : g.log());
	}

	/** Y-2 (v2.19): what a share of {@code guild} is worth now: the price goes back to it, and the dividends are a part of it. */
	public static long value(StockData data, Identifier guild) {
		StockData.Guild g = data.find(guild);
		return StockMath.price(config().initialPrice, g == null ? 0 : g.value());
	}

	/** Y-2: moves the prices when a market-clock day has passed since the last move. */
	public static void update(MinecraftServer server) {
		if (!available()) return;
		ServerLevel overworld = server.overworld();
		long now = MarketClock.now(overworld);
		long today = RivalService.day(now);
		StockData data = StockData.get(server);
		MarketRegistry registry = MarketRegistry.get(server);
		boolean events = TradeExpansionConfig.get().events.enabled;
		// Y-4: wait until today's market events are rolled, so that a forecast told today gives its half today.
		if (events && today > data.day && (registry.eventDay() == Long.MIN_VALUE || registry.eventDay() < today)) return;
		if (data.day == Long.MIN_VALUE) {
			// First run: the campaigns already going are not scored (their first days were not seen), and the market
			// events count as given up to today.
			for (Campaign c : registry.campaigns()) data.done.add(c.id());
			boolean forecast = TradeExpansionConfig.get().events.forecast;
			for (MarketEvent e : registry.events()) data.events.put(e.id(), StockMath.eventFraction(today, e.startDay(), forecast));
			for (Identifier id : RivalGuilds.all().keySet()) data.guild(id).history.add(price(data, id));
			data.day = today;
			data.setDirty();
			return;
		}
		if (today <= data.day) return;
		// Wait until a market touch has rolled today's campaigns (O-4 step 1): rolling them here, or touching a campaign's
		// center below before that, would roll them before the game itself does.
		if (registry.rivalDay() == Long.MIN_VALUE || registry.rivalDay() < today) return;
		int days = (int) Math.min(StockMath.MAX_DAYS, today - data.day);
		Map<Identifier, Double> change = scoreCampaigns(server, registry, data, now, today);
		Map<Identifier, Double> extra = events ? eventMoves(registry, data, today) : new HashMap<>();
		TradeExpansionConfig.Stocks c = config();
		Set<Identifier> guilds = new LinkedHashSet<>(RivalGuilds.all().keySet());
		StringBuilder parts = new StringBuilder(); // for the log: what moved each price today
		for (Identifier id : guilds) {
			StockData.Guild g = data.guild(id);
			// Y-5: the volume level since the last move against the usual level
			double perDay = g.volume / (double) days;
			double floor = StockMath.VOLUME_FLOOR_PRICES * (double) c.initialPrice;
			if (!Double.isFinite(g.usualLevel)) g.usualLevel = StockMath.volumeLevel(g.usualVolume, floor); // saved before v1.26
			double level = StockMath.volumeLevel(perDay, floor);
			double volumeMove = StockMath.volumeMove(level, g.usualLevel, c.volumeSensitivity);
			g.usualLevel = StockMath.nextUsualLevel(g.usualLevel, level, days);
			g.usualVolume = StockMath.nextUsualVolume(g.usualVolume, perDay, days);
			g.volume = 0;
			double gaussian = overworld.getRandom().nextGaussian();
			double valueGaussian = overworld.getRandom().nextGaussian();
			double campaign = c.campaignSensitivity * change.getOrDefault(id, 0.0);
			parts.append(' ').append(id.getPath()).append('=').append(String.format(java.util.Locale.ROOT, "%.1f/%.1f/%.1f/%.1f",
					100 * campaign, 100 * extra.getOrDefault(id, 0.0), 100 * volumeMove,
					100 * c.dailyVolatility * Math.sqrt(days) * (StockMath.PRICE_NOISE * gaussian + StockMath.VALUE_NOISE * valueGaussian)));
			StockMath.Price next = StockMath.next(new StockMath.Price(g.value, g.log), days, campaign, extra.getOrDefault(id, 0.0) + volumeMove,
					c.dailyVolatility, gaussian, valueGaussian);
			g.value = next.value();
			g.log = next.log();
			g.history.add(price(data, id));
			while (g.history.size() > StockData.HISTORY) g.history.removeFirst();
		}
		data.day = today;
		data.moves++;
		data.setDirty();
		if (TradeExpansionConfig.get().log.trades) {
			StringBuilder sb = new StringBuilder();
			StringBuilder values = new StringBuilder();
			for (Identifier id : guilds) {
				sb.append(' ').append(id.getPath()).append('=').append(price(data, id));
				values.append(' ').append(id.getPath()).append('=').append(value(data, id));
			}
			TradeExpansion.LOGGER.info("STOCKS day {}:{}", today, sb);
			TradeExpansion.LOGGER.info("STOCKS value day {}:{}", today, values);
			TradeExpansion.LOGGER.info("STOCKS parts day {} (campaign/event/volume/drift, %):{}", today, parts);
		}
		if (c.dividendRate > 0) payDividends(server, data, today, StockMath.dividendDays(today, days, c.dividendDays));
	}

	/**
	 * Y-7 (v2.19): pays every holder (online or not) {@code times} dividends into the account: a part of what the shares are
	 * worth today, of the guilds still in the data pack.
	 */
	private static void payDividends(MinecraftServer server, StockData data, long today, int times) {
		if (times <= 0) return;
		for (UUID owner : List.copyOf(data.holders.keySet())) {
			long sum = 0;
			for (Map.Entry<Identifier, StockData.Holding> e : data.holdings(owner).entrySet()) {
				if (RivalGuilds.get(e.getKey()) != null) sum += times * StockMath.dividend(e.getValue().shares(), value(data, e.getKey()), config().dividendRate);
			}
			if (sum <= 0) continue;
			BankService.accounts(server, owner).add(owner, sum);
			data.untoldDividends.merge(owner, sum, Long::sum);
			ServerPlayer player = server.getPlayerList().getPlayer(owner);
			TradeExpansionConfig.logPlay("{} STOCK_DIVIDEND {} day {}", player == null ? owner : player.getPlainTextName(), CoinItem.formatCopper(sum), today);
			if (player == null) continue;
			tellDividends(player);
			TradeAdvancements.checkWealth(player);
			if (player.containerMenu instanceof MarketMenu) {
				BankService.sendAccount(player);
				send(player);
			}
		}
		data.setDirty();
	}

	/** Y-7: tells {@code player} the dividends paid since the last time (those paid while away: when joining). */
	static void tellDividends(ServerPlayer player) {
		StockData data = StockData.get(player.level().getServer());
		Long amount = data.untoldDividends.remove(player.getUUID());
		if (amount == null) return;
		data.setDirty();
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.stocks.dividend", CoinItem.formatCopper(amount)).withStyle(ChatFormatting.GREEN));
	}

	/**
	 * Y-2: scores every campaign not finished being scored and returns the change of the scores per guild. A campaign is
	 * scored for the last time on the day after its last push.
	 */
	public static Map<Identifier, Double> scoreCampaigns(MinecraftServer server, MarketRegistry registry, StockData data, long now, long today) {
		TradeExpansionConfig.Rivals rivals = TradeExpansionConfig.get().rivals;
		double expectedImpact = StockMath.expectedImpact(rivals.minImpact, rivals.maxImpact);
		double cap = config().maxCampaignMove;
		Map<Identifier, Double> change = new HashMap<>();
		Set<Integer> present = new java.util.HashSet<>();
		for (Campaign c : registry.campaigns()) {
			present.add(c.id());
			if (data.isDone(c.id()) || c.startDay() > today) continue;
			Market center = registry.get(c.market());
			ServerLevel level = center == null ? null : server.getLevel(center.dimension());
			if (level != null) MarketUpkeep.touch(level, center); // the lazy pushes and recovery up to now (O-4)
			GoodState state = center == null ? null : center.good(c.goods());
			GoodParams p = center == null ? null : center.params(c.goods());
			if (state != null && p != null) {
				// v1.26: what the center can feel: weakened by its watchtower, and no further than the pressure limit
				double weight = RivalService.weight(registry, center, c);
				double limit = c.buying() ? -p.minPressure() : p.maxPressure();
				if (!data.isTracked(c.id())) {
					// v2.07: the first look: what players and events had done to the price before is not the guild's doing
					double own = StockMath.reachablePressure(
							StockMath.expectedPressure(p.elasticity(), p.halfLifeDays(), c.impact(), c.startDay(), c.endDay(), now), weight, limit);
					data.bases.put(c.id(), new StockData.Base(StockMath.pressureBefore(c.buying(), state.pressure(), own), now));
				}
				StockData.Base first = data.bases.get(c.id());
				double base = first == null ? 0 : first.pressure() * RivalMath.decay((now - first.time()) / (double) PriceModel.TICKS_PER_DAY, p.halfLifeDays());
				double room = c.buying() ? limit + base : limit - base; // how far the guild can still push it
				double expected = StockMath.reachablePressure(
						StockMath.expectedPressure(p.elasticity(), p.halfLifeDays(), expectedImpact, c.startDay(), c.endDay(), now), weight, room);
				double s = StockMath.score(c.buying(), state.pressure() - base, p.elasticity(), expected, cap);
				change.merge(c.guild(), s - data.trackedScore(c.id()), Double::sum);
				data.tracked.put(c.id(), s);
			}
			if (today >= c.endDay() || state == null || p == null) {
				data.tracked.remove(c.id());
				data.bases.remove(c.id());
				data.done.add(c.id());
			}
		}
		data.done.retainAll(present);
		data.tracked.keySet().retainAll(present);
		data.bases.keySet().retainAll(present);
		return change;
	}

	/**
	 * Y-4: the log moves per guild from the market events: for each event, its {@code stocks} × {@code stocks.eventSensitivity}
	 * × (the share due by today − the share already given). Records of events gone are dropped.
	 */
	public static Map<Identifier, Double> eventMoves(MarketRegistry registry, StockData data, long today) {
		boolean forecast = TradeExpansionConfig.get().events.forecast;
		double sensitivity = config().eventSensitivity;
		Map<Identifier, Double> moves = new HashMap<>();
		Set<Integer> present = new java.util.HashSet<>();
		for (MarketEvent e : registry.events()) {
			present.add(e.id());
			double due = StockMath.eventFraction(today, e.startDay(), forecast);
			double given = data.appliedEvent(e.id());
			if (due <= given) continue;
			MarketEvents.Definition def = MarketEvents.get(e.event());
			if (def != null) {
				for (MarketEvents.StockEffect effect : def.stocks()) {
					if (RivalGuilds.get(effect.guild()) == null) continue;
					moves.merge(effect.guild(), sensitivity * effect.move() * (due - given), Double::sum);
				}
			}
			data.events.put(e.id(), due);
		}
		data.events.keySet().retainAll(present);
		return moves;
	}

	/** Y-4: the stock move of {@code e} for {@code guild} (the sum of its effects; 0 for none). */
	public static double eventMove(MarketEvent e, Identifier guild) {
		MarketEvents.Definition def = MarketEvents.get(e.event());
		if (def == null) return 0;
		double sum = 0;
		for (MarketEvents.StockEffect effect : def.stocks()) if (effect.guild().equals(guild)) sum += effect.move();
		return sum;
	}

	/** Y-1: a buy or sell button of the bank tab's shares page. */
	public static void handle(ServerPlayer player, StockRequestC2S request) {
		BankService.Result result = process(player, request);
		BankService.sendAccount(player, result);
		send(player);
	}

	private static BankService.Result process(ServerPlayer player, StockRequestC2S request) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		MinecraftServer server = player.level().getServer();
		Market market = MarketRegistry.get(server).get(request.marketId());
		BankService.Result refused = BankService.refused(MarketMenu.access(player, request.marketId(), market,
				request.count() >= 0 && !(request.buy() && request.count() == 0)));
		if (refused != null) return refused;
		if (!BankService.hasBank(market)) return BankService.Result.NO_BANK;
		boolean card = request.useCard();
		if (card && !BankService.hasValidCard(player)) return BankService.Result.CARD_INVALID;
		StockData data = StockData.get(server);
		Identifier guild = request.guild();
		TradeExpansionConfig.Stocks c = config.stocks;
		if (request.buy()) {
			if (!available()) return BankService.Result.STOCKS_OFF;
			if (RivalGuilds.get(guild) == null) return BankService.Result.INVALID_REQUEST;
			StockData.Holding held = data.holding(player.getUUID(), guild);
			int have = held == null ? 0 : held.shares();
			if (request.count() > c.maxSharesPerGuild || have + request.count() > c.maxSharesPerGuild) return BankService.Result.SHARES_LIMIT;
			long amount = Math.multiplyExact(price(data, guild), request.count());
			long total = amount + StockMath.fee(amount, c.tradeFee);
			if (!Payments.pay(player, market, total, card)) return BankService.Result.INSUFFICIENT_FUNDS; // the card fee on top (E-8)
			int now = add(data, player.getUUID(), guild, request.count(), total);
			log(player.getPlainTextName(), "BUY", guild, request.count(), total, market);
			TradeAdvancements.event(player, TradeAdvancements.SHARES_BOUGHT, now);
			return BankService.Result.SHARES_BOUGHT;
		}
		StockData.Holding held = data.holding(player.getUUID(), guild);
		int count = request.count() == 0 && held != null ? held.shares() : request.count();
		if (held == null || held.shares() <= 0 || count > held.shares()) return BankService.Result.NO_SHARES;
		long amount = Math.multiplyExact(price(data, guild), count);
		long paid = Math.max(0, amount - StockMath.fee(amount, c.tradeFee));
		long cost = take(data, player.getUUID(), guild, count);
		Payments.receive(player, paid, card); // into the account when paying by card (as selling goods, E-8)
		log(player.getPlainTextName(), "SELL", guild, count, paid, market);
		if (paid > cost) TradeAdvancements.event(player, TradeAdvancements.STOCK_PROFIT, paid - cost);
		TradeAdvancements.checkWealth(player);
		return BankService.Result.SHARES_SOLD;
	}

	/** Adds {@code count} shares that cost {@code total} (the fee included) to those of {@code owner}. @return shares held now */
	private static int add(StockData data, UUID owner, Identifier guild, int count, long total) {
		data.guild(guild);
		StockData.Holding holding = data.holdingForChange(owner, guild);
		holding.shares += count;
		holding.cost += total;
		data.setDirty();
		return holding.shares;
	}

	/** Takes {@code count} (at most those held) shares from {@code owner}. @return what they had cost */
	private static long take(StockData data, UUID owner, Identifier guild, int count) {
		StockData.Holding held = data.holding(owner, guild);
		long cost = StockMath.costOf(held.cost, held.shares, count);
		held.cost -= cost;
		held.shares -= count;
		data.dropEmpty(owner);
		data.setDirty();
		return cost;
	}

	// ---- Y-6 (v1.77): a clerk's orders ----

	/**
	 * What a clerk bought or sold for its owner.
	 *
	 * @param shares 0: nothing
	 * @param money  what its purse pays (buying: price, fee and pay) or takes in (selling: price without fee and pay)
	 * @param pay    the clerk's pay in it
	 * @param gain   selling: {@code money} above what the shares had cost (below 0: a loss)
	 * @param purseShort buying: only the purse kept it from buying one more
	 */
	public record ClerkTrade(int shares, long money, long pay, long gain, boolean purseShort) {
		static final ClerkTrade NONE = new ClerkTrade(0, 0, 0, 0, false);
	}

	/** Y-6: buys up to {@code count} shares of {@code guild} for {@code owner} (who may be offline) at today's price from {@code purse}. */
	public static ClerkTrade clerkBuy(MinecraftServer server, UUID owner, String ownerName, Market market, Identifier guild, int count, long purse, double payRate) {
		if (!available() || RivalGuilds.get(guild) == null) return ClerkTrade.NONE;
		TradeExpansionConfig.Stocks c = config();
		StockData data = StockData.get(server);
		StockData.Holding held = data.holding(owner, guild);
		int wanted = Math.min(count, c.maxSharesPerGuild - (held == null ? 0 : held.shares()));
		if (wanted <= 0) return ClerkTrade.NONE;
		long price = price(data, guild);
		int n = StockMath.sharesForClerk(purse, price, c.tradeFee, payRate, wanted);
		if (n <= 0) return new ClerkTrade(0, 0, 0, 0, true);
		long amount = Math.multiplyExact(price, n);
		long total = amount + StockMath.fee(amount, c.tradeFee);
		long pay = StaffMath.commission(amount, payRate);
		int now = add(data, owner, guild, n, total);
		log(ownerName, "CLERK_BUY", guild, n, total, market);
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		if (player != null) {
			TradeAdvancements.event(player, TradeAdvancements.SHARES_BOUGHT, now);
			refresh(player);
		}
		return new ClerkTrade(n, total + pay, pay, 0, n < wanted);
	}

	/** Y-6: sells up to {@code count} of the shares of {@code guild} that {@code owner} (who may be offline) holds, at today's price. */
	public static ClerkTrade clerkSell(MinecraftServer server, UUID owner, String ownerName, Market market, Identifier guild, int count, double payRate) {
		if (!available()) return ClerkTrade.NONE;
		StockData data = StockData.get(server);
		StockData.Holding held = data.holding(owner, guild);
		int n = Math.min(count, held == null ? 0 : held.shares());
		if (n <= 0) return ClerkTrade.NONE;
		long amount = Math.multiplyExact(price(data, guild), n);
		long paid = Math.max(0, amount - StockMath.fee(amount, config().tradeFee));
		long pay = Math.min(paid, StaffMath.commission(amount, payRate));
		long cost = take(data, owner, guild, n);
		log(ownerName, "CLERK_SELL", guild, n, paid, market);
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		if (player != null) {
			if (paid > cost) TradeAdvancements.event(player, TradeAdvancements.STOCK_PROFIT, paid - cost);
			refresh(player);
		}
		return new ClerkTrade(n, paid - pay, pay, paid - pay - cost, false);
	}

	/** Brings the shares page of a player looking at a trade screen up to date. */
	private static void refresh(ServerPlayer player) {
		if (player.containerMenu instanceof MarketMenu) send(player);
	}

	private static void log(String name, String action, Identifier guild, int count, long amount, Market market) {
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} STOCK_{} {}x{} {} @market#{}", name, action, guild, count,
					CoinItem.formatCopper(amount), market.id());
		}
	}

	/** Y-4: the market events moving the shares of {@code guild}: running ones, and tomorrow's when the forecast is told. */
	static List<StocksS2C.EventLine> eventLines(MarketRegistry registry, Identifier guild, long today) {
		TradeExpansionConfig.Events ev = TradeExpansionConfig.get().events;
		if (!ev.enabled || config().eventSensitivity <= 0) return List.of();
		List<StocksS2C.EventLine> lines = new ArrayList<>();
		for (MarketEvent e : registry.events()) {
			boolean forecast = e.startDay() == today + 1;
			if (!e.activeOn(today) && !(forecast && ev.forecast)) continue;
			double move = eventMove(e, guild);
			if (move != 0) lines.add(new StocksS2C.EventLine(e.event(), move > 0, forecast, e.daysLeft(today)));
		}
		return lines;
	}

	/** Y-3: the shares page of the bank tab. */
	public static void send(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		StockData data = StockData.get(server);
		MarketRegistry registry = MarketRegistry.get(server);
		long today = RivalService.day(MarketClock.now(server.overworld()));
		Map<Identifier, StockData.Holding> holdings = data.holdings(player.getUUID());
		Set<Identifier> guilds = new LinkedHashSet<>(RivalGuilds.all().keySet());
		guilds.addAll(holdings.keySet());
		List<StocksS2C.Row> rows = new ArrayList<>();
		for (Identifier id : guilds) {
			StockData.Guild g = data.find(id);
			long price = price(data, id);
			List<Long> history = g == null ? List.of() : List.copyOf(g.history());
			long previous = history.size() >= 2 ? history.get(history.size() - 2) : price;
			StockData.Holding h = holdings.get(id);
			Campaign campaign = TradeExpansionConfig.get().rivals.enabled ? RivalService.active(registry, today).stream()
					.filter(c -> c.guild().equals(id)).min(Comparator.comparingLong(Campaign::endDay)).orElse(null) : null;
			Market center = campaign == null ? null : registry.get(campaign.market());
			GoodsDefinition def = campaign == null ? null : GoodsCatalog.get(campaign.goods());
			rows.add(new StocksS2C.Row(id, RivalGuilds.get(id) != null, price, previous, history, h == null ? 0 : h.shares(),
					h == null ? 0 : h.cost(), def == null ? null : def.item(), campaign != null && campaign.buying(),
					center == null ? net.minecraft.network.chat.Component.empty() : MarketNames.name(center), campaign == null ? 0 : campaign.daysLeft(today),
					eventLines(registry, id, today), g == null ? 0 : g.volume(), g == null ? 0 : Math.round(g.usualVolume()),
					value(data, id)));
		}
		TradeExpansionConfig.Stocks c = config();
		ServerPlayNetworking.send(player, new StocksS2C(available(), available() || !holdings.isEmpty(), c.tradeFee, c.maxSharesPerGuild,
				c.dividendRate, c.dividendDays, StockMath.daysToDividend(data.day == Long.MIN_VALUE ? today : data.day, c.dividendDays), rows));
	}

	/**
	 * T-2 (v1.32): the morning report's line on the shares {@code player} holds: their value at today's prices and its
	 * change since the last report, with each guild on hover. {@code null} when no shares are held.
	 *
	 * @param days the days the report covers
	 * @param seenMoves {@link StockData#moves} at the player's last report (v2.16: the prices move on the market clock, so
	 *         a night slept through may bring a report without a move, which must not tell the last change again);
	 *         negative when unknown: then one move per day is taken
	 */
	public static Component reportLine(ServerPlayer player, int days, long seenMoves) {
		StockData data = StockData.get(player.level().getServer());
		int moves = seenMoves < 0 ? days : (int) Math.clamp(data.moves - seenMoves, 0, StockData.HISTORY);
		Map<Identifier, StockData.Holding> holdings = data.holdings(player.getUUID());
		long value = 0;
		long change = 0;
		List<Component> guilds = new ArrayList<>();
		for (Map.Entry<Identifier, StockData.Holding> e : holdings.entrySet()) {
			int shares = e.getValue().shares();
			if (shares <= 0) continue;
			StockData.Guild g = data.find(e.getKey());
			long price = price(data, e.getKey());
			long before = StockMath.priceAgo(g == null ? List.of() : g.history(), price, moves);
			value += price * shares;
			change += (price - before) * shares;
			Component name = RivalGuilds.get(e.getKey()) != null ? RivalGuilds.name(e.getKey()) : Component.literal(e.getKey().toString());
			guilds.add(Component.translatable("notebook.ak_trade_expansion.report.stocks.guild", name, shares, CoinItem.formatCopper(price),
					signed(price - before)).withStyle(ChatFormatting.WHITE));
		}
		if (guilds.isEmpty()) return null;
		MutableComponent hover = Component.translatable("notebook.ak_trade_expansion.report.stocks.tooltip").withStyle(ChatFormatting.GRAY);
		for (Component line : guilds) hover.append("\n").append(line);
		Component amount = Component.literal(CoinItem.formatCopper(value)).withStyle(ChatFormatting.WHITE);
		MutableComponent line = days <= 1
				? Component.translatable("notebook.ak_trade_expansion.report.stocks", amount, signed(change))
				: Component.translatable("notebook.ak_trade_expansion.report.stocks_days", amount, days, signed(change));
		return line.withStyle(style -> style.withColor(ChatFormatting.GRAY).withHoverEvent(new HoverEvent.ShowText(hover)));
	}

	/** "+1,234c" / "-56c" (green or red), "±0c" in grey. */
	private static MutableComponent signed(long amount) {
		if (amount == 0) return Component.literal("±0c").withStyle(ChatFormatting.GRAY);
		return Component.literal((amount > 0 ? "+" : "-") + CoinItem.formatCopper(Math.abs(amount)))
				.withStyle(amount > 0 ? ChatFormatting.GREEN : ChatFormatting.RED);
	}
}
