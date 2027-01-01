package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.StockMath;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.event.EventService;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BankRequestC2S;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.network.StockRequestC2S;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.rival.Campaign;
import com.akf.tradeexpansion.rival.RivalService;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.stocks.StockData;
import com.akf.tradeexpansion.stocks.StockService;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.only;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.staff;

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
						data.guild(guild).setLog(0.5, 0.2);
						Tag saved = StockData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
						StockData read = StockData.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
						StockData.Holding readHeld = read.holding(player.getUUID(), guild);
						that(Math.abs(read.find(guild).log() - 0.5) < 1e-9 && Math.abs(read.find(guild).value() - 0.2) < 1e-9 && read.day() == data.day() && readHeld != null && readHeld.shares() == 10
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
		cases.add(partial("stocks_extras", List.of("59-13", "59-14"),
				"株を買うと進捗「株主」が付き、買った値段より安く売っても「売り抜け」は付かず、手数料を引いても高く売ると付くこと。"
						+ "株を持っていると朝の日報の行（持ち株の値打ちと前の日からの動き、何日分かの時は「この N 日で」、前の日報から株価が動いていなければ ±0c）ができ、取引の無い日でも見出しと株の行だけの日報になり、"
						+ "持っていなければ行ができないこと（本当の朝の日報のチャットとツールチップの見た目は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.bank.minMarketLevel = 1;
						cfg.stocks.initialPrice = 100;
						cfg.stocks.tradeFee = 0.02;
						cfg.stocks.maxSharesPerGuild = 100;
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = c.server();
						c.openStall(player, stall);
						StockData data = StockData.get(server);
						Identifier guild = RivalGuilds.all().keySet().iterator().next();
						for (Identifier g : RivalGuilds.all().keySet()) {
							if (data.holding(player.getUUID(), g) != null) trade(player, market, g, false, 0); // shares left by an earlier run
						}
						c.command(player, "advancement revoke @s only ak_trade_expansion:shareholder");
						c.command(player, "advancement revoke @s only ak_trade_expansion:stock_profit");
						that(StockService.reportLine(player, 1, -1) == null, "a report line without shares");

						// 59-13: the advancements
						data.guild(guild).setLog(0);
						c.emptyInventory(player);
						c.giveMoney(player, 10_000);
						ServerAdvancementCases.notYet(c, player, "shareholder");
						trade(player, market, guild, true, 10);
						that(result(c, player) == BankService.Result.SHARES_BOUGHT, "buying: %s", result(c, player));
						ServerAdvancementCases.done(c, player, "shareholder", "after buying shares");
						trade(player, market, guild, false, 1); // at the same price: the fees make it a loss
						that(result(c, player) == BankService.Result.SHARES_SOLD, "selling at a loss: %s", result(c, player));
						ServerAdvancementCases.notYet(c, player, "stock_profit");

						// 59-14: the morning report's line (the history ends with today's price)
						var history = data.guild(guild).history();
						List<Long> kept = new ArrayList<>(history);
						history.clear();
						history.add(90L);
						history.add(100L);
						history.add(120L);
						data.guild(guild).setLog(Math.log(1.2)); // 120c now
						var line = StockService.reportLine(player, 1, data.moves() - 1);
						that(line != null && line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
										&& t.getKey().equals("notebook.ak_trade_expansion.report.stocks") && t.getArgs().length == 2
										&& String.valueOf(t.getArgs()[0]).contains("1,080c") && String.valueOf(t.getArgs()[1]).contains("+180c"),
								"the report line (9 shares, 100c -> 120c): %s", line);
						var days = StockService.reportLine(player, 2, -1);
						that(days != null && days.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t2
										&& t2.getKey().equals("notebook.ak_trade_expansion.report.stocks_days") && String.valueOf(t2.getArgs()[2]).contains("+270c"),
								"the report line of two days (90c -> 120c): %s", days);
						// v2.16: a night slept through before the prices moved again must not tell the last change once more
						var same = StockService.reportLine(player, 1, data.moves());
						that(same != null && same.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t3
										&& String.valueOf(t3.getArgs()[0]).contains("1,080c") && String.valueOf(t3.getArgs()[1]).contains("±0c"),
								"the report line without a price move since the last report: %s", same);
						var two = StockService.reportLine(player, 1, data.moves() - 2);
						that(two != null && two.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t4
								&& String.valueOf(t4.getArgs()[1]).contains("+270c"), "the report line after two moves: %s", two);
						var lines = com.akf.tradeexpansion.notebook.LedgerService.report(player, new com.akf.tradeexpansion.core.LedgerMath.Day(0), 0, 0, List.of(line));
						that(lines.size() == 2 && lines.get(1) == line, "a report of a day without trading: %s", lines);

						trade(player, market, guild, false, 0); // 9 x 120c - 2%: more than the cost
						that(result(c, player) == BankService.Result.SHARES_SOLD && data.holding(player.getUUID(), guild) == null, "selling all: %s", result(c, player));
						ServerAdvancementCases.done(c, player, "stock_profit", "after selling shares for more than they cost");
						data.guild(guild).setLog(0);
						history.clear();
						history.addAll(kept);
					});
				}));
		cases.add(partial("stocks_price", List.of("59-4", "59-5", "59-20"),
				"日が変わると株価が1回動いて記録（グラフ）が1つ増え、同じ日にもう一度動かしても動かず、買い集めが始まる前から品が大きく値下がりしていても始まった日に株価がほとんど動かず（その分は保存し直しても残る）、買い集め中の商品が思ったより値上がりしていると上がり"
						+ "（1つの動きで上限の 0.3 まで）、プレイヤーに押し返されると下がり、動きが終わった日の次からは点数を付けず、株価は最初の値段の 10 倍で止まること"
						+ "（ゆらぎは 0 にして見た。ゆらぎ・日数の計算は単体テストで見ている）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.stocks.initialPrice = 100;
						cfg.stocks.dailyVolatility = 0;
						cfg.stocks.campaignSensitivity = 1;
						cfg.stocks.maxCampaignMove = 0.3;
						cfg.stocks.eventSensitivity = 0; // Y-4 / Y-5 have their own case
						cfg.stocks.volumeSensitivity = 0;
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

						// 59-20: the good was already cheap when the campaign began: no failure of the guild
						double own = StockMath.expectedPressure(p.elasticity(), p.halfLifeDays(), camp.impact(), camp.startDay(), camp.endDay(), now);
						state.setPressure(p.elasticity() - own);
						data.setDay(today - 1);
						StockService.update(server);
						double first = data.find(guild).log();
						that(Math.abs(first) < 0.1, "log after a campaign began for cheap goods: %s", first);
						var saved = StockData.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, data).getOrThrow();
						that(saved.toString().contains("\"base\""), "the pressure before the campaign is not saved: %s", saved);
						that(saved.equals(StockData.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE,
								StockData.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, saved).getOrThrow()).getOrThrow()), "the stocks changed when saved again");

						// 59-4: a day passes, the campaign pushed the price up far more than expected
						state.setPressure(-5 * p.elasticity());
						data.setDay(today - 1);
						int before = data.find(guild).history().size();
						StockService.update(server);
						double up = data.find(guild).log();
						// v2.19: 30% of the score of the first day is in the value; the score is the price from 0
						StockMath.Price strong = StockMath.next(new StockMath.Price(StockMath.CAMPAIGN_SHARE * first, first), 1, 0.3 - first, 0, 0, 0, 0);
						that(Math.abs(up - strong.log()) < 1e-6 && Math.abs(data.find(guild).value() - strong.value()) < 1e-6,
								"after a strong campaign: %s (value %s), not %s", up, data.find(guild).value(), strong);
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
						StockMath.Price weak = StockMath.next(strong, 1, -0.6, 0, 0, 0, 0);
						that(Math.abs(down - weak.log()) < 1e-6 && data.find(guild).value() < 0, "after pushing back: %s (from %s), not %s", down, up, weak);

						// the day after the last push the campaign is scored for the last time
						registry.campaigns().remove(camp);
						camp = new Campaign(camp.id(), camp.guild(), camp.goods(), camp.market(), true, camp.startDay(), today, camp.impact());
						registry.campaigns().add(camp);
						data.setDay(today - 1);
						StockService.update(server);
						that(data.isDone(camp.id()) && !data.isTracked(camp.id()), "the finished campaign is still scored");
						StockMath.Price after = new StockMath.Price(data.find(guild).value(), data.find(guild).log());
						state.setPressure(-5 * p.elasticity());
						data.setDay(today - 1);
						StockService.update(server);
						that(Math.abs(data.find(guild).log() - StockMath.next(after, 1, 0, 0, 0, 0, 0).log()) < 1e-6, "a done campaign moved the price: %s",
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
		cases.add(partial("stocks_drivers", List.of("59-11", "59-12"),
				"豊作（豊穣 +0.06）の予報が出た日の株価の動きで豊穣商会の株価が半分（+0.03）動いて行に「予報」が出て、始まった日に残りの半分が動いて"
						+ "行に「あと ○ 日」が出て、次の日からは動かず、イベントが消えると記録も消え、予報を OFF にした鉱山の事故（鉄槌 −0.06）は"
						+ "始まった日に全部動き、予報の日は行に出ないこと。商会の品を買うと代金がその品の商会の取引高に入り、値上がりのイベントの品を"
						+ "売ると代金の2倍が入り、行に今日の取引高が出て、次の日にふだん（0）より多い分だけ株価が上がり（上限 +0.05）、"
						+ "ふだんの取引高が 1/4 だけ近づいて今日の取引高が 0 に戻り、取引の無かった商会は動かず、保存し直しても取引高と"
						+ "イベントの記録が残ること（ゆらぎ・商会の動きは 0 にして見た。式は単体テストで見ている。画面のツールチップは見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.stocks.initialPrice = 100;
						cfg.stocks.dailyVolatility = 0;
						cfg.stocks.campaignSensitivity = 0;
						cfg.stocks.eventSensitivity = 1;
						cfg.stocks.volumeSensitivity = 0;
						cfg.events.enabled = true;
						cfg.events.forecast = true;
						cfg.events.chancePerDay = 0;
						cfg.rivals.chancePerDay = 0;
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = c.server();
						MarketRegistry registry = MarketRegistry.get(server);
						StockData data = StockData.get(server);
						List<MarketEvent> savedEvents = new ArrayList<>(registry.events());
						try {
							long now = MarketClock.now(server.overworld());
							long today = RivalService.day(now);
							MarketUpkeep.touch(c.level(), market);
							EventService.advance(c.level(), registry, now);
							StockService.update(server); // the first run sets the day
							registry.events().clear();
							for (Identifier id : RivalGuilds.all().keySet()) {
								data.guild(id).setLog(0);
								data.guild(id).setVolume(0, 0);
							}
							Identifier harvest = TradeExpansion.id("harvest");
							Identifier ironHammer = TradeExpansion.id("iron_hammer");
							that(RivalGuilds.get(harvest) != null && RivalGuilds.get(ironHammer) != null, "the bundled guilds are missing");

							// 59-11: the forecast gives half
							MarketEvent bumper = new MarketEvent(registry.takeEventId(), TradeExpansion.id("bumper_harvest"), market.id(), List.of(),
									today + 1, today + 4, 0.7);
							registry.events().add(bumper);
							data.setDay(today - 1);
							StockService.update(server);
							double half = data.find(harvest).log();
							that(Math.abs(half - 0.03) < 1e-9, "log after the forecast: %s", half);
							that(data.appliedEvent(bumper.id()) == 0.5, "applied after the forecast: %s", data.appliedEvent(bumper.id()));
							that(Math.abs(data.find(ironHammer).log()) < 1e-9, "another guild moved: %s", data.find(ironHammer).log());
							StocksS2C.Row row = row(c, player, harvest);
							that(row != null && row.events().size() == 1 && row.events().getFirst().forecast() && row.events().getFirst().up(),
									"the forecast line: %s", row == null ? null : row.events());
							// it starts: the other half
							registry.events().set(registry.events().indexOf(bumper),
									bumper = new MarketEvent(bumper.id(), bumper.event(), bumper.market(), bumper.goods(), today, today + 3, bumper.multiplier()));
							data.setDay(today - 1);
							StockService.update(server);
							double full = data.find(harvest).log();
							that(Math.abs(full - (half * StockMath.DAILY_KEEP + 0.03)) < 1e-9, "log on the first day: %s", full);
							row = row(c, player, harvest);
							that(row != null && row.events().size() == 1 && !row.events().getFirst().forecast() && row.events().getFirst().daysLeft() == 2,
									"the running line: %s", row == null ? null : row.events());
							// no more after that
							data.setDay(today - 1);
							StockService.update(server);
							that(Math.abs(data.find(harvest).log() - full * StockMath.DAILY_KEEP) < 1e-9, "moved again: %s", data.find(harvest).log());
							registry.events().remove(bumper);
							data.setDay(today - 1);
							StockService.update(server);
							that(data.appliedEvent(bumper.id()) == 0, "the record of a gone event is kept");

							// without the forecast: all on the first day, nothing shown the day before
							c.config(x -> x.events.forecast = false);
							MarketEvent accident = new MarketEvent(registry.takeEventId(), TradeExpansion.id("mine_accident"), market.id(), List.of(),
									today + 1, today + 3, 1.4);
							registry.events().add(accident);
							data.guild(ironHammer).setLog(0);
							data.setDay(today - 1);
							StockService.update(server);
							that(Math.abs(data.find(ironHammer).log()) < 1e-9, "moved before the start without a forecast: %s", data.find(ironHammer).log());
							row = row(c, player, ironHammer);
							that(row != null && row.events().isEmpty(), "a line without a forecast: %s", row == null ? null : row.events());
							registry.events().set(registry.events().indexOf(accident),
									accident = new MarketEvent(accident.id(), accident.event(), accident.market(), accident.goods(), today, today + 2, accident.multiplier()));
							data.setDay(today - 1);
							StockService.update(server);
							that(Math.abs(data.find(ironHammer).log() + 0.06) < 1e-9, "log on the first day without a forecast: %s", data.find(ironHammer).log());
							row = row(c, player, ironHammer);
							that(row != null && row.events().size() == 1 && !row.events().getFirst().up(), "the down line: %s", row == null ? null : row.events());
							registry.events().clear();

							// 59-12: the trading volume
							c.config(x -> {
								x.stocks.eventSensitivity = 0;
								x.stocks.volumeSensitivity = 0.05;
							});
							MarketUpkeep.touch(c.level(), market);
							Identifier good = null;
							for (Identifier id : market.goods().keySet()) {
								if (market.isSpecial(id) || market.params(id) == null) continue;
								var gd = com.akf.tradeexpansion.data.GoodsCatalog.get(id);
								if (gd == null || !gd.buy() || !gd.sell() || gd.unit() != 1 || gd.autoAdd().isPresent()) continue;
								if (market.good(id).stock() < 8) continue;
								Identifier gid = id;
								if (RivalGuilds.all().values().stream().anyMatch(g -> g.dealsIn(gid))) {
									good = id;
									break;
								}
							}
							that(good != null, "no goods of a guild to trade at the market");
							Identifier goodsId = good;
							List<Identifier> dealers = RivalGuilds.all().entrySet().stream().filter(e -> e.getValue().dealsIn(goodsId)).map(java.util.Map.Entry::getKey).toList();
							for (Identifier id : RivalGuilds.all().keySet()) {
								data.guild(id).setLog(0);
								data.guild(id).setVolume(0, 0);
							}
							c.openStall(player, stall);
							c.emptyInventory(player);
							c.giveMoney(player, 1_000_000);
							c.forget(player);
							long bought = c.trade(player, market, goodsId, true, 4);
							that(bought > 0 && c.lastTradeResult(player) == com.akf.tradeexpansion.trade.TradeResult.SUCCESS, "the purchase failed: %s",
									c.lastTradeResult(player));
							for (Identifier id : dealers) that(data.find(id).volume() == bought, "volume of %s after buying: %d (paid %d)", id, data.find(id).volume(), bought);
							// a sale of goods an event is raising the price of counts twice
							registry.events().add(new MarketEvent(registry.takeEventId(), TradeExpansion.id("poor_harvest"), market.id(), List.of(goodsId),
									today - 3, today + 2, 1.4));
							MarketUpkeep.touch(c.level(), market);
							that(market.eventMultipliers().getOrDefault(goodsId, 1.0) > 1, "the event does not raise %s here", goodsId);
							c.forget(player);
							long sold = c.trade(player, market, goodsId, false, 2);
							that(sold > 0 && c.lastTradeResult(player) == com.akf.tradeexpansion.trade.TradeResult.SUCCESS, "the sale failed: %s",
									c.lastTradeResult(player));
							long volume = bought + 2 * sold;
							for (Identifier id : dealers) that(data.find(id).volume() == volume, "volume of %s after selling: %d (expected %d)", id, data.find(id).volume(), volume);
							row = row(c, player, dealers.getFirst());
							that(row != null && row.volume() == volume && row.usualVolume() == 0, "the volume in the row: %s", row == null ? null : row.volume());
							// saved and read again
							Tag saved = StockData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
							StockData read = StockData.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
							that(read.find(dealers.getFirst()).volume() == volume, "volume read again: %d", read.find(dealers.getFirst()).volume());
							MarketEvent raising = registry.events().getLast();
							data.setDay(today - 1);
							StockService.update(server); // the event (start long ago) is given in full; its sensitivity is 0
							that(read.appliedEvent(raising.id()) == 0 && data.appliedEvent(raising.id()) == 1, "event record: %s", data.appliedEvent(raising.id()));
							double level = StockMath.volumeLevel(volume, 2_000);
							double expected = StockMath.volumeMove(level, 0, 0.05);
							for (Identifier id : dealers) {
								StockData.Guild g = data.find(id);
								that(Math.abs(g.log() - expected) < 1e-9, "log of %s after a busy day: %s (expected %s)", id, g.log(), expected);
								that(g.volume() == 0 && Math.abs(g.usualVolume() - volume * StockMath.USUAL_VOLUME_RATE) < 1e-6, "volumes of %s after the day: %d, %s", id,
										g.volume(), g.usualVolume());
								that(Math.abs(g.usualLevel() - Math.min(1, level) * StockMath.USUAL_VOLUME_RATE) < 1e-9, "usual level of %s after the day: %s", id, g.usualLevel());
							}
							that(expected > 0 && expected <= 0.05, "the move of a busy day: %s", expected);
							for (Identifier id : RivalGuilds.all().keySet()) {
								if (!dealers.contains(id)) that(Math.abs(data.find(id).log()) < 1e-9, "%s moved without trades: %s", id, data.find(id).log());
							}
							Tag savedAgain = StockData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
							StockData readAgain = StockData.CODEC.parse(NbtOps.INSTANCE, savedAgain).getOrThrow();
							that(readAgain.appliedEvent(raising.id()) == 1 && Math.abs(readAgain.find(dealers.getFirst()).usualVolume() - data.find(dealers.getFirst()).usualVolume()) < 1e-9,
									"event record / usual volume read again");
							for (Identifier id : RivalGuilds.all().keySet()) {
								data.guild(id).setLog(0);
								data.guild(id).setVolume(0, 0);
							}
						} finally {
							registry.events().clear();
							registry.events().addAll(savedEvents);
							for (Market x : registry.all()) x.eventMultipliers().clear();
							registry.setDirty();
						}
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
		cases.add(partial("stocks_dividend", List.of("59-21", "59-22"),
				"配当の日に、株価ではなく実力の 1%（10株・実力 1,000c で 100c）が口座に入ってチャットで知らせ、サーバーにいない持ち主の口座にも入って知らせる分を保存し、"
						+ "同じ日に2回は払わず、割合を 0 にすると払わず、画面のデータに実力・割合・次までの日数が入ること（毎日が配当の日になる設定で見た。画面の見た目は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.bank.minMarketLevel = 1;
						cfg.bank.interestRatePerDay = 0;
						cfg.stocks.initialPrice = 1_000;
						cfg.stocks.dailyVolatility = 0;
						cfg.stocks.eventSensitivity = 0;
						cfg.stocks.volumeSensitivity = 0;
						cfg.stocks.maxSharesPerGuild = 20;
						cfg.stocks.dividendRate = 0.01;
						cfg.stocks.dividendDays = 1;
						cfg.rivals.chancePerDay = 0;
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = c.server();
						MarketRegistry registry = MarketRegistry.get(server);
						StockData data = StockData.get(server);
						long today = RivalService.day(MarketClock.now(server.overworld()));
						c.openStall(player, stall);
						MarketUpkeep.touch(c.level(), market);
						StockService.update(server);
						registry.campaigns().clear();
						Identifier guild = RivalGuilds.all().keySet().iterator().next();
						if (data.holding(player.getUUID(), guild) != null) trade(player, market, guild, false, 0); // shares left by an earlier run
						data.guild(guild).setLog(0);
						c.giveMoney(player, 11_000);
						trade(player, market, guild, true, 10);
						java.util.UUID away = java.util.UUID.randomUUID();
						StockService.clerkBuy(server, away, "Away", market, guild, 5, 6_000, 0);
						that(shares(data, player, guild) == 10 && data.holding(away, guild) != null, "the shares were not bought");

						// The price is well above the value: the dividend is of the value.
						data.guild(guild).setLog(0.5, 0);
						StocksS2C.Row row = row(c, player, guild);
						StocksS2C page = last(c, player);
						that(row != null && row.value() == 1_000 && row.price() == 1_649, "value and price on the screen: %s", row);
						that(page.dividendRate() == 0.01 && page.dividendDays() == 1 && page.dividendIn() == 1, "the dividend on the screen: %s", page);
						long before = account(player);
						c.forget(player);
						data.setDay(today - 1);
						StockService.update(server);
						that(account(player) == before + 100, "the account after a dividend: %d (before %d)", account(player), before);
						that(c.messages(player).contains("message.ak_trade_expansion.stocks.dividend"), "no message: %s", c.messages(player));
						that(BankService.accounts(server, away).balance(away) == 50, "the account of an absent holder: %d", BankService.accounts(server, away).balance(away));
						var saved = StockData.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject().getAsJsonArray("untold_dividends");
						java.util.Map<java.util.UUID, Long> untold = new java.util.HashMap<>();
						saved.forEach(e -> untold.put(net.minecraft.core.UUIDUtil.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, e.getAsJsonObject().get("uuid")).getOrThrow(),
								e.getAsJsonObject().get("amount").getAsLong()));
						that(untold.getOrDefault(away, 0L) == 50 && !untold.containsKey(player.getUUID()), "dividends still to be told: %s", saved);
						double log = data.find(guild).log();
						that(Math.abs(log - 0.5 * StockMath.DAILY_KEEP) < 1e-9 && data.find(guild).value() == 0, "the price did not go back towards the value: %s", log);
						StockService.update(server);
						that(account(player) == before + 100, "paid twice on one day: %d", account(player));

						c.config(x -> x.stocks.dividendRate = 0);
						data.setDay(today - 1);
						StockService.update(server);
						that(account(player) == before + 100, "paid with a rate of 0: %d", account(player));
						StockService.clerkSell(server, away, "Away", market, guild, 5, 0);
						trade(player, market, guild, false, 0);
						data.guild(guild).setLog(0);
					});
				}));
		cases.add(partial("clerk_share_orders", List.of("59-17", "59-18", "59-19"),
				"番頭に「株価 80c 以下で5株買う」と頼むと、100c の間は「株価待ち」で買わず、80c になると所持金から代金・手数料・給金（各2%）を払って5株買い、持ち主の持ち株に入って注文が消え、ログに出ること。"
						+ "所持金が足りないと買える分だけ買って残りを待ち「資金不足」、「120c 以上で売る」は 119c では売らず 120c で売って手数料と給金を引いた額が所持金に入り、持っている分だけ売って残りを待つこと。"
						+ "上限の株数を超えて買わず、同じ商会・同じ向きの注文は置きかわり、数0で取り消せ、件数の上限・知らない商会・銀行の無い市場・株が OFF・件数の設定が 0 の時は断られ、"
						+ "株が OFF の間は注文が残っていても売り買いせず、持ち主がサーバーにいなくても売り買いできること（チャットは見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.bank.minMarketLevel = 1;
						cfg.stocks.initialPrice = 100;
						cfg.stocks.tradeFee = 0.02;
						cfg.stocks.maxSharesPerGuild = 20;
						cfg.staff.clerkStockOrders = 2;
						cfg.staff.clerkStockCommission = 0.02;
						cfg.staff.clerkWagePerDay = 0;
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						c.openStall(player, stall);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 20_000);
						StockData data = StockData.get(c.server());
						Identifier guild = RivalGuilds.all().keySet().iterator().next();
						Identifier other = RivalGuilds.all().keySet().stream().skip(1).findFirst().orElseThrow();
						Identifier third = RivalGuilds.all().keySet().stream().skip(2).findFirst().orElseThrow();
						price(data, guild, 100);
						price(data, other, 100);
						for (Identifier g : List.of(guild, other)) if (data.holding(player.getUUID(), g) != null) trade(player, market, g, false, 0);
						Identifier good = c.tradableGood(market, 0, 20);
						that(staff(c, player, market, StaffRequestC2S.Action.HIRE_CLERK, 0, good, 0, 0, 0, 1, 0, false) == TradeResult.SUCCESS, "hiring failed");
						int id = only(c, player, market).id();
						staff(c, player, market, StaffRequestC2S.Action.DEPOSIT_MONEY, id, good, 0, 0, 0, 0, 1_000, false);

						// 59-17: buying
						gave(TradeResult.SUCCESS, order(c, player, market, id, guild, false, 5, 80), "ordering");
						c.command(player, "aktradeex staff hurry");
						StaffS2C.View v = only(c, player, market);
						that(v.shareOrders().size() == 1 && v.purse() == 1_000 && v.status() == Employee.Status.WAIT_SHARES.ordinal() && shares(data, player, guild) == 0,
								"at 100c: %s, purse %d, status %d", v.shareOrders(), v.purse(), v.status());
						price(data, guild, 80);
						c.command(player, "aktradeex staff hurry");
						v = only(c, player, market);
						that(v.shareOrders().isEmpty() && shares(data, player, guild) == 5 && v.purse() == 1_000 - 400 - 8 - 8 && v.wages() == 8,
								"at 80c: %d shares, purse %d, pay %d, orders %s", shares(data, player, guild), v.purse(), v.wages(), v.shareOrders());
						that(data.holding(player.getUUID(), guild).cost() == 408, "the shares cost %d", data.holding(player.getUUID(), guild).cost());
						that(v.log().getFirst().getString().contains("×5"), "the log line: %s", v.log().getFirst().getString());
						// 584c pays for 7 shares (560 + 12 + 11)
						order(c, player, market, id, guild, false, 10, 80);
						c.command(player, "aktradeex staff hurry");
						v = only(c, player, market);
						that(shares(data, player, guild) == 12 && v.purse() == 1 && v.shareOrders().getFirst().remaining() == 3, "with 584c: %d shares, purse %d, orders %s",
								shares(data, player, guild), v.purse(), v.shareOrders());
						c.command(player, "aktradeex staff hurry");
						that(only(c, player, market).status() == Employee.Status.WAIT_FUNDS.ordinal(), "without money: status %d", only(c, player, market).status());
						staff(c, player, market, StaffRequestC2S.Action.DEPOSIT_MONEY, id, good, 0, 0, 0, 0, 5_000, false);
						order(c, player, market, id, guild, false, 20, 80); // replaces; room for 8 only
						c.command(player, "aktradeex staff hurry");
						v = only(c, player, market);
						that(shares(data, player, guild) == 20 && v.shareOrders().size() == 1 && v.shareOrders().getFirst().remaining() == 12, "at the limit: %d shares, orders %s",
								shares(data, player, guild), v.shareOrders());
						gave(TradeResult.SUCCESS, order(c, player, market, id, guild, false, 0, 80), "cancelling");
						that(only(c, player, market).shareOrders().isEmpty(), "an order is left after cancelling");
						gave(TradeResult.INVALID_REQUEST, order(c, player, market, id, guild, false, 0, 80), "cancelling none");

						// 59-18: selling
						long purse = only(c, player, market).purse();
						order(c, player, market, id, guild, true, 15, 120);
						price(data, guild, 119);
						c.command(player, "aktradeex staff hurry");
						that(shares(data, player, guild) == 20, "sold at 119c: %d shares left", shares(data, player, guild));
						price(data, guild, 120);
						c.command(player, "aktradeex staff hurry");
						v = only(c, player, market);
						that(shares(data, player, guild) == 5 && v.purse() == purse + 1_800 - 36 - 36 && v.shareOrders().isEmpty(), "at 120c: %d shares, purse %d (was %d)",
								shares(data, player, guild), v.purse(), purse);
						order(c, player, market, id, guild, true, 9, 120);
						c.command(player, "aktradeex staff hurry");
						v = only(c, player, market);
						that(data.holding(player.getUUID(), guild) == null && v.shareOrders().getFirst().remaining() == 4, "selling more than held: orders %s", v.shareOrders());

						// 59-19: refused
						gave(TradeResult.SUCCESS, order(c, player, market, id, other, false, 1, 1), "a second order");
						gave(TradeResult.STAFF_LIMIT, order(c, player, market, id, third, false, 1, 1), "a third order");
						gave(TradeResult.NOT_AVAILABLE, order(c, player, market, id, Identifier.fromNamespaceAndPath("ak_trade_expansion", "no_such_guild"), false, 1, 1), "an unknown guild");
						c.config(x -> x.bank.minMarketLevel = 99);
						gave(TradeResult.NOT_AVAILABLE, order(c, player, market, id, other, false, 1, 100), "without a bank");
						c.config(x -> {
							x.bank.minMarketLevel = 1;
							x.staff.clerkStockOrders = 0;
						});
						gave(TradeResult.NOT_AVAILABLE, order(c, player, market, id, other, false, 1, 100), "with staff.clerkStockOrders 0");
						c.config(x -> x.staff.clerkStockOrders = 2);
						gave(TradeResult.SUCCESS, order(c, player, market, id, other, false, 1, 100), "changing the second order");
						c.config(x -> x.stocks.enabled = false);
						c.command(player, "aktradeex staff hurry");
						that(shares(data, player, other) == 0, "bought while shares are off");
						gave(TradeResult.NOT_AVAILABLE, order(c, player, market, id, other, false, 2, 100), "while shares are off");
						c.config(x -> x.stocks.enabled = true);
						c.command(player, "aktradeex staff hurry");
						that(shares(data, player, other) == 1, "not bought when shares are on again");
						trade(player, market, other, false, 0);

						// the owner is not on the server
						java.util.UUID away = java.util.UUID.randomUUID();
						var bought = StockService.clerkBuy(c.server(), away, "Away", market, other, 3, 1_000, 0.02);
						that(bought.shares() == 3 && bought.money() == 300 + 6 + 6 && data.holding(away, other).shares() == 3, "buying for an absent owner: %s", bought);
						var sold = StockService.clerkSell(c.server(), away, "Away", market, other, 3, 0.02);
						that(sold.shares() == 3 && sold.money() == 300 - 6 - 6 && sold.gain() == 288 - 306 && data.holding(away, other) == null, "selling for an absent owner: %s", sold);
						price(data, guild, 100);
						staff(c, player, market, StaffRequestC2S.Action.DISMISS, id, good, 0, 0, 0, 0, 0, false);
					});
				}));
		return cases;
	}

	private static TradeResult order(ServerCtx c, ServerPlayer player, Market market, int id, Identifier guild, boolean sell, int count, long limit) {
		return staff(c, player, market, StaffRequestC2S.Action.ORDER_SHARES, id, guild, -1, count, limit, 0, sell ? 1 : 0, false);
	}

	private static void gave(TradeResult expected, TradeResult result, String what) {
		that(result == expected, "%s gave %s, not %s", what, result, expected);
	}

	/** Sets the share price of {@code guild} (the initial price is 100c). */
	private static void price(StockData data, Identifier guild, long price) {
		data.guild(guild).setLog(Math.log(price / 100.0));
	}

	private static int shares(StockData data, ServerPlayer player, Identifier guild) {
		StockData.Holding held = data.holding(player.getUUID(), guild);
		return held == null ? 0 : held.shares();
	}

	private static StocksS2C.Row row(ServerCtx c, ServerPlayer player, Identifier guild) {
		StockService.send(player);
		StocksS2C page = last(c, player);
		return page == null ? null : page.rows().stream().filter(r -> r.guild().equals(guild)).findFirst().orElse(null);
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
