package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.StockMath;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BankRequestC2S;
import com.akf.tradeexpansion.network.StockRequestC2S;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.rival.Campaign;
import com.akf.tradeexpansion.rival.RivalService;
import com.akf.tradeexpansion.stocks.StockData;
import com.akf.tradeexpansion.stocks.StockService;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** Server cases of chapter 59 (guild shares, design Y). */
final class ServerStockCases {
	private ServerStockCases() {
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("stocks_trade", List.of("59-2", "59-3", "59-6", "59-7"),
				"株価 100c・手数料 2% で銀行タブの要求で1株買うと 102c・10株で 1,020c が財布から減って持ち株が 11 株になり、上限を超える数・お金が足りない時は断られ、"
						+ "1株売ると 98c が入って買った額が 1 株分減り、全部売ると持ち株が無くなり、持っていない株を売ろうとすると断られ、"
						+ "株を OFF にすると一覧が出ず（持ち株があれば出る）買えないが持っている株は売れ、ライバル商会を OFF にしても買えず、"
						+ "保存データを書き出して読み直しても株価・持ち株・買った額が残ること",
				ctx -> {
					ctx.config(cfg -> {
						cfg.bank.minMarketLevel = 1;
						cfg.stocks.initialPrice = 100;
						cfg.stocks.tradeFee = 0.02;
						cfg.stocks.maxSharesPerGuild = 20;
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = c.server();
						c.openStall(player, stall);
						StockData data = StockData.get(server);
						Identifier guild = RivalGuilds.all().keySet().iterator().next();
						data.guild(guild).setLog(0);
						var held0 = data.holding(player.getUUID(), guild);
						if (held0 != null) trade(player, market, guild, false, 0); // shares left by an earlier run
						c.emptyInventory(player);

						// 59-2: buying
						c.giveMoney(player, 1_122);
						c.forget(player);
						trade(player, market, guild, true, 1);
						that(result(c, player) == BankService.Result.SHARES_BOUGHT, "buying a share: %s", result(c, player));
						that(c.balance(player) == 1_020, "money after a share: %d", c.balance(player));
						trade(player, market, guild, true, 10);
						that(c.balance(player) == 0, "money after ten shares: %d", c.balance(player));
						StockData.Holding held = data.holding(player.getUUID(), guild);
						that(held != null && held.shares() == 11 && held.cost() == 1_122, "held: %s shares, cost %s", held == null ? null : held.shares(),
								held == null ? null : held.cost());
						StocksS2C page = last(c, player);
						StocksS2C.Row row = page == null ? null : page.rows().stream().filter(r -> r.guild().equals(guild)).findFirst().orElse(null);
						that(page != null && page.buying() && page.shown() && row != null && row.shares() == 11 && row.price() == 100 && row.cost() == 1_122,
								"the shares page: %s", row);
						that(page.rows().size() == RivalGuilds.all().size(), "rows %d, guilds %d", page.rows().size(), RivalGuilds.all().size());
						c.giveMoney(player, 10_000);
						trade(player, market, guild, true, 10);
						that(result(c, player) == BankService.Result.SHARES_LIMIT && data.holding(player.getUUID(), guild).shares() == 11,
								"over the limit: %s", result(c, player));
						c.emptyInventory(player);
						c.giveMoney(player, 101);
						trade(player, market, guild, true, 1);
						that(result(c, player) == BankService.Result.INSUFFICIENT_FUNDS && c.balance(player) == 101, "without money: %s", result(c, player));
						trade(player, market, Identifier.fromNamespaceAndPath("ak_trade_expansion", "no_such_guild"), true, 1);
						that(result(c, player) == BankService.Result.INVALID_REQUEST, "an unknown guild: %s", result(c, player));

						// 59-3: selling
						c.emptyInventory(player);
						trade(player, market, guild, false, 1);
						that(result(c, player) == BankService.Result.SHARES_SOLD && c.balance(player) == 98, "selling a share: %s, money %d", result(c, player),
								c.balance(player));
						held = data.holding(player.getUUID(), guild);
						that(held.shares() == 10 && held.cost() == 1_122 - StockMath.costOf(1_122, 11, 1), "after selling one: %d shares, cost %d", held.shares(),
								held.cost());
						Identifier other = RivalGuilds.all().keySet().stream().skip(1).findFirst().orElse(guild);
						if (!other.equals(guild)) {
							trade(player, market, other, false, 1);
							that(result(c, player) == BankService.Result.NO_SHARES, "selling shares not held: %s", result(c, player));
						}
						trade(player, market, guild, false, 11);
						that(result(c, player) == BankService.Result.NO_SHARES, "selling more than held: %s", result(c, player));

						// 59-7: saved and read again
						data.guild(guild).setLog(0.5);
						Tag saved = StockData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
						StockData read = StockData.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
						StockData.Holding readHeld = read.holding(player.getUUID(), guild);
						that(Math.abs(read.find(guild).log() - 0.5) < 1e-9 && read.day() == data.day() && readHeld != null && readHeld.shares() == 10
										&& readHeld.cost() == held.cost() && read.find(guild).history().equals(data.find(guild).history()),
								"read again: log %s, held %s", read.find(guild).log(), readHeld == null ? null : readHeld.shares());
						data.guild(guild).setLog(0);

						// 59-6: switched off
						c.config(x -> x.stocks.enabled = false);
						c.giveMoney(player, 1_000);
						long money = c.balance(player);
						trade(player, market, guild, true, 1);
						that(result(c, player) == BankService.Result.STOCKS_OFF && c.balance(player) == money, "buying while off: %s", result(c, player));
						page = last(c, player);
						that(page != null && !page.buying() && page.shown(), "the page while off with shares: buying %s, shown %s", page == null ? null : page.buying(),
								page == null ? null : page.shown());
						trade(player, market, guild, false, 0);
						that(result(c, player) == BankService.Result.SHARES_SOLD && data.holding(player.getUUID(), guild) == null
										&& c.balance(player) == money + 10 * 100 - StockMath.fee(1_000, 0.02),
								"selling all while off: %s, money %d", result(c, player), c.balance(player));
						page = last(c, player);
						that(page != null && !page.shown(), "the page is still shown while off without shares");
						c.config(x -> {
							x.stocks.enabled = true;
							x.rivals.enabled = false;
						});
						trade(player, market, guild, true, 1);
						that(result(c, player) == BankService.Result.STOCKS_OFF, "buying while the rival guilds are off: %s", result(c, player));
						c.config(x -> x.rivals.enabled = true);
					});
				}));
		cases.add(partial("stocks_price", List.of("59-4", "59-5"),
				"日が変わると株価が1回動いて記録（グラフ）が1つ増え、同じ日にもう一度動かしても動かず、買い集め中の商品が思ったより値上がりしていると上がり"
						+ "（1つの動きで上限の 0.3 まで）、プレイヤーに押し返されると下がり、動きが終わった日の次からは点数を付けず、株価は最初の値段の 10 倍で止まること"
						+ "（ゆらぎは 0 にして見た。ゆらぎ・日数の計算は単体テストで見ている）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.stocks.initialPrice = 100;
						cfg.stocks.dailyVolatility = 0;
						cfg.stocks.campaignSensitivity = 1;
						cfg.stocks.maxCampaignMove = 0.3;
						cfg.rivals.chancePerDay = 0;
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = c.server();
						MarketRegistry registry = MarketRegistry.get(server);
						StockData data = StockData.get(server);
						long now = MarketClock.now(server.overworld());
						long today = RivalService.day(now);
						MarketUpkeep.touch(c.level(), market); // today's campaigns are rolled (the stocks wait for it)
						StockService.update(server); // the first run sets the day
						registry.campaigns().clear();
						Campaign camp = null;
						for (int i = 0; camp == null && i < 20; i++) camp = RivalService.startNow(c.level(), registry, market, now + i);
						that(camp != null, "no campaign could start at the market");
						// a buying campaign is easier to read: X < 0 is the price going up
						if (!camp.buying()) {
							registry.campaigns().remove(camp);
							camp = new Campaign(camp.id(), camp.guild(), camp.goods(), camp.market(), true, camp.startDay(), camp.endDay(), camp.impact());
							registry.campaigns().add(camp);
						}
						Identifier guild = camp.guild();
						for (Identifier id : RivalGuilds.all().keySet()) data.guild(id).setLog(0);
						GoodState state = market.good(camp.goods());
						GoodParams p = market.params(camp.goods());
						that(state != null && p != null, "the campaign's good is not at the market: %s", camp.goods());

						// 59-4: a day passes, the campaign pushed the price up far more than expected
						state.setPressure(-5 * p.elasticity());
						data.setDay(today - 1);
						int before = data.find(guild).history().size();
						StockService.update(server);
						double up = data.find(guild).log();
						that(Math.abs(up - StockMath.nextLog(0, 1, 0.3, 1, 0, 0)) < 1e-6, "log after a strong campaign: %s", up);
						that(data.day() == today && data.find(guild).history().size() == Math.min(StockData.HISTORY, before + 1)
										&& data.find(guild).history().getLast() == StockService.price(data, guild),
								"history after a day: %s", data.find(guild).history());
						Identifier other = RivalGuilds.all().keySet().stream().filter(id -> !id.equals(guild)).findFirst().orElse(null);
						if (other != null) that(Math.abs(data.find(other).log()) < 1e-9, "a guild without a campaign moved: %s", data.find(other).log());
						StockService.update(server);
						that(data.find(guild).log() == up, "moved twice on one day");

						// players pushed back: the score falls to the lowest, the price goes down
						state.setPressure(5 * p.elasticity());
						data.setDay(today - 1);
						StockService.update(server);
						double down = data.find(guild).log();
						that(Math.abs(down - StockMath.nextLog(up, 1, -0.6, 1, 0, 0)) < 1e-6, "log after pushing back: %s (from %s)", down, up);

						// the day after the last push the campaign is scored for the last time
						registry.campaigns().remove(camp);
						camp = new Campaign(camp.id(), camp.guild(), camp.goods(), camp.market(), true, camp.startDay(), today, camp.impact());
						registry.campaigns().add(camp);
						data.setDay(today - 1);
						StockService.update(server);
						that(data.isDone(camp.id()) && !data.isTracked(camp.id()), "the finished campaign is still scored");
						double after = data.find(guild).log();
						state.setPressure(-5 * p.elasticity());
						data.setDay(today - 1);
						StockService.update(server);
						that(Math.abs(data.find(guild).log() - StockMath.nextLog(after, 1, 0, 1, 0, 0)) < 1e-6, "a done campaign moved the price: %s",
								data.find(guild).log());

						// 59-5: at most 10 times the starting price
						data.guild(guild).setLog(50);
						data.setDay(today - 1);
						StockService.update(server);
						that(StockService.price(data, guild) <= 1_000 && StockService.price(data, guild) >= 900, "price above the cap: %d",
								StockService.price(data, guild));
						data.guild(guild).setLog(0);
						registry.campaigns().remove(camp);
					});
				}));
		cases.add(partial("bank_tab_by_card", List.of("58-10", "59-9"),
				"カードを持って銀行タブで、定期くじ1枚と株1株をカードで買うと代金（株は手数料込み）にカードの手数料を足した額が口座から減って現金は減らず、"
						+ "株をカードで売ると代金が口座に入り、カードを持たずにカードで買おうとすると断られて何も動かないこと（支払いの切り替えボタン・「買う」が押せるかは見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.bank.minMarketLevel = 1;
						cfg.bank.cardTransactionFee = 0.1;
						cfg.stocks.initialPrice = 100;
						cfg.stocks.tradeFee = 0.02;
						cfg.stocks.maxSharesPerGuild = 20;
						cfg.lottery.enabled = true;
						cfg.lottery.ticketPrice = 100;
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = c.server();
						c.openStall(player, stall);
						StockData data = StockData.get(server);
						Identifier guild = RivalGuilds.all().keySet().iterator().next();
						data.guild(guild).setLog(0);
						if (data.holding(player.getUUID(), guild) != null) trade(player, market, guild, false, 0); // shares left by an earlier run
						c.emptyInventory(player);
						c.giveMoney(player, 20_000);
						BankService.handle(player, new BankRequestC2S(market.id(), BankRequestC2S.Action.DEPOSIT, 10_000));
						BankService.handle(player, new BankRequestC2S(market.id(), BankRequestC2S.Action.ISSUE_CARD, 0));
						that(BankService.hasValidCard(player), "no valid card");
						long cash = c.balance(player);
						long bank = account(player);

						// 58-10: a ticket by card
						c.forget(player);
						BankService.handle(player, new BankRequestC2S(market.id(),
								BankRequestC2S.Action.BUY_TICKET, 1, true));
						that(result(c, player) == BankService.Result.TICKET_BOUGHT, "a ticket by card: %s", result(c, player));
						long ticket = BankService.cardCharge(market, 100);
						that(account(player) == bank - ticket && c.balance(player) == cash, "after a ticket by card: account %d (expected %d), cash %d (expected %d)",
								account(player), bank - ticket, c.balance(player), cash);
						bank = account(player);

						// 59-9: a share by card, and sold into the account
						c.forget(player);
						StockService.handle(player, new StockRequestC2S(market.id(), guild, true, 1, true));
						that(result(c, player) == BankService.Result.SHARES_BOUGHT, "a share by card: %s", result(c, player));
						long share = BankService.cardCharge(market, 102);
						that(account(player) == bank - share && c.balance(player) == cash, "after a share by card: account %d (expected %d), cash %d (expected %d)",
								account(player), bank - share, c.balance(player), cash);
						bank = account(player);
						c.forget(player);
						StockService.handle(player, new StockRequestC2S(market.id(), guild, false, 1, true));
						that(result(c, player) == BankService.Result.SHARES_SOLD, "selling a share by card: %s", result(c, player));
						that(account(player) == bank + 98 && c.balance(player) == cash, "after selling by card: account %d (expected %d), cash %d (expected %d)",
								account(player), bank + 98, c.balance(player), cash);
						bank = account(player);

						// Without a card: refused, nothing moves
						player.getInventory().clearContent();
						c.giveMoney(player, 1_000);
						cash = c.balance(player);
						c.forget(player);
						StockService.handle(player, new StockRequestC2S(market.id(), guild, true, 1, true));
						that(result(c, player) == BankService.Result.CARD_INVALID, "a share by card without a card: %s", result(c, player));
						c.forget(player);
						BankService.handle(player, new BankRequestC2S(market.id(),
								BankRequestC2S.Action.BUY_SCRATCH, 1, true));
						that(result(c, player) == BankService.Result.CARD_INVALID, "a scratch card by card without a card: %s", result(c, player));
						that(account(player) == bank && c.balance(player) == cash && data.holding(player.getUUID(), guild) == null,
								"something moved without a card: account %d (expected %d), cash %d (expected %d)", account(player), bank, c.balance(player), cash);
					});
				}));
		return cases;
	}

	private static long account(ServerPlayer player) {
		return BankService.accounts(player).balance(player.getUUID());
	}

	private static void trade(ServerPlayer player, Market market, Identifier guild, boolean buy, int count) {
		StockService.handle(player, new StockRequestC2S(market.id(), guild, buy, count));
	}

	private static StocksS2C last(ServerCtx c, ServerPlayer player) {
		var list = c.payloads(player, StocksS2C.class);
		return list.isEmpty() ? null : list.getLast();
	}

	private static BankService.Result result(ServerCtx c, ServerPlayer player) {
		var list = c.payloads(player, AccountS2C.class);
		if (list.isEmpty() || list.getLast().result() < 0) return null;
		return BankService.Result.values()[list.getLast().result()];
	}
}
