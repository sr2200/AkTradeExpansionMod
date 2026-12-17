package com.akf.tradeexpansion.stocks;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.StockMath;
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
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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

/**
 * Guild shares (design Y): buying and selling on the bank tab, moving the prices once a market-clock day by the scores
 * of the guilds' campaigns, and sending the shares page. Server side only.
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

	/** Y-2: moves the prices when a market-clock day has passed since the last move. */
	public static void update(MinecraftServer server) {
		if (!available()) return;
		ServerLevel overworld = server.overworld();
		long now = MarketClock.now(overworld);
		long today = RivalService.day(now);
		StockData data = StockData.get(server);
		MarketRegistry registry = MarketRegistry.get(server);
		if (data.day == Long.MIN_VALUE) {
			// First run: the campaigns already going are not scored (their first days were not seen).
			for (Campaign c : registry.campaigns()) data.done.add(c.id());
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
		TradeExpansionConfig.Stocks c = config();
		Set<Identifier> guilds = new LinkedHashSet<>(RivalGuilds.all().keySet());
		for (Identifier id : guilds) {
			StockData.Guild g = data.guild(id);
			g.log = StockMath.nextLog(g.log, days, change.getOrDefault(id, 0.0), c.campaignSensitivity, c.dailyVolatility,
					overworld.getRandom().nextGaussian());
			g.history.add(price(data, id));
			while (g.history.size() > StockData.HISTORY) g.history.removeFirst();
		}
		data.day = today;
		data.setDirty();
		if (TradeExpansionConfig.get().log.trades) {
			StringBuilder sb = new StringBuilder();
			for (Identifier id : guilds) sb.append(' ').append(id.getPath()).append('=').append(price(data, id));
			TradeExpansion.LOGGER.info("STOCKS day {}:{}", today, sb);
		}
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
				double expected = StockMath.expectedPressure(p.elasticity(), p.halfLifeDays(), expectedImpact, c.startDay(), c.endDay(), now);
				double s = StockMath.score(c.buying(), state.pressure(), p.elasticity(), expected, cap);
				change.merge(c.guild(), s - data.trackedScore(c.id()), Double::sum);
				data.tracked.put(c.id(), s);
			}
			if (today >= c.endDay() || state == null || p == null) {
				data.tracked.remove(c.id());
				data.done.add(c.id());
			}
		}
		data.done.retainAll(present);
		data.tracked.keySet().retainAll(present);
		return change;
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
		if (market == null || !(player.containerMenu instanceof MarketMenu menu) || menu.marketId() != market.id()
				|| request.count() < 0 || request.buy() && request.count() == 0) {
			return BankService.Result.INVALID_REQUEST;
		}
		if (!menu.stillValid(player)) return BankService.Result.TOO_FAR;
		if (player.isCreative() && !config.trade.allowCreative) return BankService.Result.CREATIVE_NOT_ALLOWED;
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
			data.guild(guild);
			StockData.Holding holding = data.holdingForChange(player.getUUID(), guild);
			holding.shares += request.count();
			holding.cost += total;
			data.setDirty();
			log(player, "BUY", guild, request.count(), total, market);
			return BankService.Result.SHARES_BOUGHT;
		}
		StockData.Holding held = data.holding(player.getUUID(), guild);
		int count = request.count() == 0 && held != null ? held.shares() : request.count();
		if (held == null || held.shares() <= 0 || count > held.shares()) return BankService.Result.NO_SHARES;
		long amount = Math.multiplyExact(price(data, guild), count);
		long paid = Math.max(0, amount - StockMath.fee(amount, c.tradeFee));
		held.cost -= StockMath.costOf(held.cost, held.shares, count);
		held.shares -= count;
		data.dropEmpty(player.getUUID());
		data.setDirty();
		Payments.receive(player, paid, card); // into the account when paying by card (as selling goods, E-8)
		log(player, "SELL", guild, count, paid, market);
		TradeAdvancements.checkWealth(player);
		return BankService.Result.SHARES_SOLD;
	}

	private static void log(ServerPlayer player, String action, Identifier guild, int count, long amount, Market market) {
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} STOCK_{} {}x{} {} @market#{}", player.getPlainTextName(), action, guild, count,
					CoinItem.formatCopper(amount), market.id());
		}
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
			com.akf.tradeexpansion.data.GoodsDefinition def = campaign == null ? null : com.akf.tradeexpansion.data.GoodsCatalog.get(campaign.goods());
			rows.add(new StocksS2C.Row(id, RivalGuilds.get(id) != null, price, previous, history, h == null ? 0 : h.shares(),
					h == null ? 0 : h.cost(), def == null ? null : def.item(), campaign != null && campaign.buying(),
					center == null ? net.minecraft.network.chat.Component.empty() : MarketNames.name(center), campaign == null ? 0 : campaign.daysLeft(today)));
		}
		TradeExpansionConfig.Stocks c = config();
		ServerPlayNetworking.send(player, new StocksS2C(available(), available() || !holdings.isEmpty(), c.tradeFee, c.maxSharesPerGuild, rows));
	}
}
