package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.core.StockMath;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.stocks.StockData;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Client cases of the guild shares on the bank tab (design Y) — checklist chapter 59. */
final class ClientStockCases {
	private ClientStockCases() {
	}

	private static final String S = "screen.ak_trade_expansion.";
	private static final int[][] SIZES = {{854, 480, 0}, {854, 480, 4}, {1920, 1080, 2}, {1920, 1080, 0}};

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static void resize(ClientGameTestContext context, int width, int height, int guiScale) {
		context.getInput().resizeWindow(width, height);
		context.runOnClient(client -> {
			client.options.guiScale().set(guiScale);
			client.resizeGui();
		});
		context.waitTicks(3);
	}

	private static int held(Session s, Identifier guild) {
		return s.world.getServer().computeOnServer(server -> {
			StockData.Holding h = StockData.get(server).holding(player(server).getUUID(), guild);
			return h == null ? 0 : h.shares();
		});
	}

	@SuppressWarnings("unchecked")
	private static Button stockButton(ClientGameTestContext context, MarketScreen screen, int index) {
		return context.computeOnClient(c -> ((List<Button>) get(screen, "stockWidgets")).get(index));
	}

	@SuppressWarnings("unchecked")
	private static Button amountButton(ClientGameTestContext context, MarketScreen screen, int index) {
		return context.computeOnClient(c -> ((List<Button>) get(screen, "stockAmountWidgets")).get(index));
	}

	/**
	 * 59-1: the bank tab's "株" lists the rival guilds (price, change, shares held, chart) under the fee and limit line;
	 * 59-8: clicking a row chooses the guild and the right panel shows its price and shares. No text overlaps or runs
	 * out at 854×480 (GUI auto and 4) and 1920×1080, in Japanese and English. 59-2 / 59-3 (part): "1株買う" takes the
	 * price and the fee and "全部売る" sells it again. 59-10 (part): "1,000c分買う" buys as many shares as 1,000c pays for,
	 * the fee included.
	 */
	static void stocksTab(Session s, CaseResult.Builder result, CaseResult.Builder also) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		s.world.getServer().runOnServer(server -> WalletService.give(player(server), 5_000));
		context.setScreen(() -> null);
		context.waitTicks(2);
		MarketScreen screen = ClientChecklistTests.openStall(s);
		List<String> problems = new ArrayList<>();
		Identifier guild = null;
		try {
			context.clickScreenButton(S + "tab.bank");
			context.waitTicks(3);
			ClientLotteryCases.giveCard(s, screen);
			clickWidget(context, text(S + "bank.mode.stocks"));
			context.waitTicks(2);
			ClientLotteryCases.payInCash(context); // 59-9 (part): the payment switch shows on the shares page; the layout checks below include it
			StocksS2C stocks = context.computeOnClient(c -> (StocksS2C) get(screen, "stocks"));
			check(stocks != null && stocks.shown() && stocks.buying() && !stocks.rows().isEmpty(), "the screen has no shares: %s", stocks);
			check(stocks.rows().size() == RivalGuilds.all().size(), "rows %d, guilds %d", stocks.rows().size(), RivalGuilds.all().size());
			String shown = ClientStaffCases.all(context);
			String fee = String.valueOf(Math.round(stocks.fee() * 1000) / 10.0).replaceAll("\\.0$", "");
			StocksS2C.Row first = stocks.rows().getFirst();
			guild = first.guild();
			for (String line : List.of(text(S + "stocks.header", fee, stocks.maxShares()), RivalGuilds.name(first.guild()).getString(),
					CoinItem.formatCopper(first.price()))) {
				check(shown.contains(ClientStaffCases.squeeze(line)), "the shares page does not say \"%s\": %s", line, shown);
			}
			for (StocksS2C.Row row : stocks.rows()) { // O-2 (v1.20): all eight guilds fit
				check(shown.contains(ClientStaffCases.squeeze(RivalGuilds.name(row.guild()).getString())), "the shares page does not show %s: %s", row.guild(), shown);
			}
			check(!shown.contains(ClientStaffCases.squeeze(text(S + "bank.deposit"))), "the shares page still shows the account: %s", shown);
			check(!context.computeOnClient(c -> stockButton(context, screen, 0).active), "\"1株買う\" is active before a guild is chosen");

			// 59-8: choose the first guild
			int x = context.computeOnClient(c -> leftPos(screen)) + constant(MarketScreen.class, "LIST_X") + 20;
			int y = context.computeOnClient(c -> topPos(screen)) + constant(MarketScreen.class, "LIST_Y") + constant(MarketScreen.class, "STOCK_HEADER_H") + 5;
			clickAt(context, x, y);
			context.waitTicks(2);
			Identifier chosen = context.computeOnClient(c -> (Identifier) get(screen, "selectedGuild"));
			check(guild.equals(chosen), "clicking the first row chose %s, not %s", chosen, guild);
			shown = ClientStaffCases.all(context);
			check(shown.contains(ClientStaffCases.squeeze(text(S + "stocks.price", CoinItem.formatCopper(first.price())))), "the panel has no price: %s", shown);
			mouseAway(context);

			// 59-2 / 59-3 (part): buy one, then sell all
			try {
				long money = serverMoney(s);
				clickWidget(context, stockButton(context, screen, 0));
				Identifier g = guild;
				for (int i = 0; i < 40 && held(s, g) == 0; i++) context.waitTick();
				context.waitTicks(3);
				long paid = money - serverMoney(s);
				check(held(s, g) == 1 && paid == first.price() + StockMath.fee(first.price(), stocks.fee()), "\"1株買う\": %d shares, %dc taken (price %d)",
						held(s, g), paid, first.price());
				mouseAway(context);

				// 59-10 (part): "1,000c分買う"
				int want = StockMath.sharesFor(1_000, first.price(), stocks.fee(), stocks.maxShares() - 1);
				check(want > 0, "1,000c buys no share at %dc", first.price());
				check(context.computeOnClient(c -> amountButton(context, screen, 0).getMessage().getString())
						.equals(text(S + "stocks.buy_amount", CoinItem.formatCopper(1_000))), "the first amount button is not \"1,000c分買う\"");
				money = serverMoney(s);
				clickWidget(context, amountButton(context, screen, 0));
				for (int i = 0; i < 40 && held(s, g) == 1; i++) context.waitTick();
				context.waitTicks(3);
				paid = money - serverMoney(s);
				long cost = want * first.price();
				check(held(s, g) == 1 + want && paid == cost + StockMath.fee(cost, stocks.fee()) && paid <= 1_000,
						"\"1,000c分買う\": %d shares (want %d), %dc taken (price %d)", held(s, g), 1 + want, paid, first.price());
				mouseAway(context);
				screenshot(context, result, "59-1_stocks");
			} catch (Throwable t) {
				throw new ClientChecklistTests.AlsoFailed(t);
			}

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size[0], size[1], size[2]);
					ClientChecklistTests.checkLayout(context, result, String.format("stocks %s %dx%d GUI %s", language, size[0], size[1],
							size[2] == 0 ? "auto" : size[2]), size[0] == 854, problems, null);
				}
			}
			resize(context, 854, 480, 0);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			clickWidget(context, stockButton(context, screen, 3));
			Identifier g = guild;
			for (int i = 0; i < 40 && held(s, g) > 0; i++) context.waitTick();
			check(held(s, g) == 0, "\"全部売る\" left %d shares", held(s, g));
			clickWidget(context, text(S + "bank.mode.account"));
			context.waitTicks(2);
			check(ClientStaffCases.all(context).contains(ClientStaffCases.squeeze(text(S + "bank.deposit"))), "\"口座\" does not show the account again");
		} finally {
			resize(context, 854, 480, 0);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			context.setScreen(() -> null);
			ClientLotteryCases.removeCards(s);
			context.waitTicks(2);
		}
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/**
	 * 59-15 (v1.32): on the board, a shift-click on a guild's news opens the bank tab's shares page with that guild
	 * chosen; a plain click does not (the news of a market not listed stays on the board). The board is replaced by one
	 * with a single made-up news row after the server's board arrived.
	 */
	static void boardNewsStocks(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		context.setScreen(() -> null);
		context.waitTicks(2);
		MarketScreen screen = ClientChecklistTests.openStall(s);
		try {
			context.clickScreenButton(S + "tab.board");
			context.waitTicks(10);
			Identifier guild = RivalGuilds.all().keySet().stream().skip(1).findFirst().orElseThrow();
			context.runOnClient(c -> {
				Object tab = get(screen, "boardTab");
				BoardS2C board = (BoardS2C) get(tab, "board");
				BoardS2C.News news = new BoardS2C.News(guild, true, Identifier.withDefaultNamespace("iron_ingot"), Component.literal("Faraway"), -1, 500, 0, 2,
						false);
				set(tab, "board", new BoardS2C(board == null ? -1 : board.marketId(), board == null ? 128 : board.radius(), List.of(), List.of(news), List.of(), List.of()));
				call(screen, "updateButtons");
			});
			ClientDisplayCases.boardView(context, screen, "NEWS");
			int x = context.computeOnClient(c -> leftPos(screen)) + constant(MarketScreen.class, "LIST_X") + 20;
			int y = ClientDisplayCases.boardRowsY(context, screen) + 5;
			clickAt(context, x, y);
			context.waitTicks(2);
			check(String.valueOf(get(screen, "tab")).equals("BOARD"), "a plain click on the news left the board: %s", get(screen, "tab"));
			context.getInput().holdShift();
			try {
				context.waitTicks(2);
				clickAt(context, x, y);
				context.waitTicks(3);
			} finally {
				context.getInput().releaseShift();
			}
			check(String.valueOf(get(screen, "tab")).equals("BANK"), "a shift-click on the guild news did not open the bank tab: %s", get(screen, "tab"));
			Object bank = get(screen, "bankTab");
			check(Integer.valueOf(2).equals(get(bank, "bankMode")), "the bank tab is not on the shares page: %s", get(bank, "bankMode"));
			check(guild.equals(get(bank, "selectedGuild")), "the shares page chose %s, not %s", get(bank, "selectedGuild"), guild);
			screenshot(context, result, "59-15_board_to_stocks");
		} finally {
			context.setScreen(() -> null);
			context.waitTicks(2);
		}
	}
}
