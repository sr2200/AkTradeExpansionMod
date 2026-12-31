package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.StockMath;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.lottery.LotteryTicket;
import com.akf.tradeexpansion.network.BankRequestC2S;
import com.akf.tradeexpansion.network.LotteryS2C;
import com.akf.tradeexpansion.network.StockRequestC2S;
import com.akf.tradeexpansion.network.StocksS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

import static com.akf.tradeexpansion.client.MarketScreen.*;

/**
 * The bank tab of the trade screen: the account (design E-7), the lottery (X) and the guild shares (Y), switched by the
 * buttons of the right panel. Split out of {@link MarketScreen} (as {@link StaffTab}).
 */
final class BankTab {
	/** Deposit / withdraw amounts; -1 = everything. */
	private static final long[] BANK_AMOUNTS = {100, 1_000, 10_000, -1};

	private final MarketScreen screen;
	/** X: the lottery from the server ({@code null} until received). */
	private LotteryS2C lottery;
	/** X / Y: what the tab shows: 0 the account, 1 the lottery, 2 the guild shares. */
	private int bankMode;
	/** Y: the guild shares from the server ({@code null} until received) and the guild chosen in the list. */
	private StocksS2C stocks;
	private Identifier selectedGuild;
	/** The screen's top edge (the shares switch moves up when the lottery is off). */
	private int top;
	private final List<Button> bankWidgets = new ArrayList<>();
	/** X: the "account" / "lottery" switch (right panel) and the lottery's buy buttons (ticket ×1, ×10, scratch ×1, ×10). */
	private Button bankAccountButton;
	/** AB-9 (v1.42): the bank takes the ancient coins held (beside the card button). */
	private Button ancientCoinButton;
	private Button bankLotteryButton;
	private final List<Button> lotteryWidgets = new ArrayList<>();
	/** Y: the "株" switch and the share buttons (buy 1, buy 10, sell 1, sell all). */
	private Button bankStocksButton;
	private final List<Button> stockWidgets = new ArrayList<>();
	/** Y-3 (v1.22): budgets of the "buy for an amount" buttons, in copper, and the buttons (the row above the share buttons). */
	private static final long[] STOCK_BUDGETS = {1_000, 5_000, 10_000};
	private final List<Button> stockAmountWidgets = new ArrayList<>();

	BankTab(MarketScreen screen) {
		this.screen = screen;
	}

	/** What the tab shows: 0 the account, 1 the lottery, 2 the guild shares. */
	int mode() {
		return bankMode;
	}

	/** Adds the tab's buttons (the screen's {@code init}). */
	void init(Function<Button, Button> add, int x, int y, int panelX) {
		top = y;
		bankWidgets.clear();
		lotteryWidgets.clear();
		stockWidgets.clear();
		stockAmountWidgets.clear();
		for (int i = 0; i < BANK_AMOUNTS.length; i++) {
			long amount = BANK_AMOUNTS[i];
			Component label = amount < 0 ? Component.translatable("screen.ak_trade_expansion.bank.all") : Component.literal(CoinItem.formatCopper(amount));
			bankWidgets.add(add.apply(Button.builder(label, b -> bank(BankRequestC2S.Action.DEPOSIT, amount))
					.bounds(x + LIST_X + 4 + i * 49, y + LIST_Y + 44, 47, 14).build()));
			bankWidgets.add(add.apply(Button.builder(label, b -> bank(BankRequestC2S.Action.WITHDRAW, amount))
					.bounds(x + LIST_X + 4 + i * 49, y + LIST_Y + 74, 47, 14).build()));
		}
		// Side by side over the whole list: a quarter-width button cut "古い金貨を換金（1枚 40c）"
		int halfW = halfWidth();
		bankWidgets.add(add.apply(FittedButton.create(Component.empty(), b -> bank(BankRequestC2S.Action.ISSUE_CARD, 0),
				x + LIST_X + 4, y + LIST_Y + 92, 192, 14)));
		ancientCoinButton = add.apply(FittedButton.create(Component.empty(), b -> bank(BankRequestC2S.Action.SELL_ANCIENT_COINS, 0),
				x + LIST_X + 4 + halfW + 2, y + LIST_Y + 92, halfW, 14));
		bankAccountButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.bank.mode.account"), b -> mode(0))
				.bounds(x + panelX, y + LIST_Y, PANEL_W, 14).build());
		bankLotteryButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.bank.mode.lottery"), b -> mode(1))
				.bounds(x + panelX, y + LIST_Y + 16, PANEL_W, 14).build());
		bankStocksButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.bank.mode.stocks"), b -> mode(2))
				.bounds(x + panelX, y + LIST_Y + 32, PANEL_W, 14).build());
		int stockW = (screen.listW - 8 - 6) / 4;
		String[] stockLabels = {"buy1", "buy10", "sell1", "sell_all"};
		for (int i = 0; i < 4; i++) {
			boolean buy = i < 2;
			int count = i == 0 || i == 2 ? 1 : i == 1 ? 10 : 0;
			stockWidgets.add(add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.stocks." + stockLabels[i]), b -> trade(buy, count))
					.bounds(x + LIST_X + 4 + i * (stockW + 2), y + LIST_Y + screen.rows * ROW_H - 16, stockW, 14).build()));
		}
		int amountW = (screen.listW - 8 - 4) / STOCK_BUDGETS.length;
		for (int i = 0; i < STOCK_BUDGETS.length; i++) {
			long budget = STOCK_BUDGETS[i];
			stockAmountWidgets.add(add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.stocks.buy_amount", CoinItem.formatCopper(budget)),
					b -> buyFor(budget), x + LIST_X + 4 + i * (amountW + 2), y + LIST_Y + screen.rows * ROW_H - 32, amountW, 14)));
		}
		for (int i = 0; i < 4; i++) {
			BankRequestC2S.Action action = i < 2 ? BankRequestC2S.Action.BUY_TICKET : BankRequestC2S.Action.BUY_SCRATCH;
			int count = i % 2 == 0 ? 1 : 10;
			lotteryWidgets.add(add.apply(Button.builder(Component.empty(), b -> bank(action, count))
					.bounds(x + LIST_X + 4 + (i % 2) * 98, y + LIST_Y + (i < 2 ? 33 : 71), 96, 14).build()));
		}
	}

	/** Width of the card and the ancient coin button side by side. */
	private int halfWidth() {
		return (screen.listW - 8 - 2) / 2;
	}

	private void mode(int mode) {
		bankMode = mode;
		screen.refreshButtons();
	}

	/** Shows and enables the buttons; {@code visible}: the tab is open. */
	void updateButtons(boolean visible) {
	boolean lotteryOn = lottery != null && lottery.enabled(); // X
	boolean stocksOn = stocks != null && stocks.shown(); // Y
	if (bankMode == 1 && !lotteryOn || bankMode == 2 && !stocksOn) bankMode = 0;
	for (Button b : bankWidgets) b.setVisible(visible && bankMode == 0);
	bankAccountButton.setVisible(visible && (lotteryOn || stocksOn));
	bankLotteryButton.setVisible(visible && lotteryOn);
	bankStocksButton.setVisible(visible && stocksOn);
	bankStocksButton.setY(top + LIST_Y + (lotteryOn ? 32 : 16));
	bankAccountButton.active = bankMode != 0;
	bankLotteryButton.active = bankMode != 1;
	bankStocksButton.active = bankMode != 2;
	updateStockButtons(visible);
	for (int i = 0; i < lotteryWidgets.size(); i++) {
		Button b = lotteryWidgets.get(i);
		b.setVisible(visible && bankMode == 1);
		if (lottery == null) continue;
		int count = i % 2 == 0 ? 1 : 10;
		long price = (i < 2 ? lottery.ticketPrice() : lottery.scratchPrice()) * count;
		b.setMessage(Component.translatable("screen.ak_trade_expansion.lottery.buy", count, CoinItem.formatCopper(price)));
		b.active = !screen.pending && screen.canAfford(price);
		b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(i < 2
				? "screen.ak_trade_expansion.lottery.ticket.usage" : "screen.ak_trade_expansion.lottery.scratch.usage")));
	}
		// AB-9 (v1.42): with the ancient coin button the card button takes the left half (the details in its tooltip)
		long coinPrice = TradeExpansionConfig.get().bank.ancientCoinPrice;
		boolean coins = coinPrice > 0;
		Button card = bankWidgets.getLast();
		String fee = CoinItem.formatCopper(TradeExpansionConfig.get().bank.cardFee);
		card.setWidth(coins ? halfWidth() : 192);
		card.setMessage(Component.translatable(coins ? "screen.ak_trade_expansion.bank.issue_card.short" : "screen.ak_trade_expansion.bank.issue_card", fee));
		card.setTooltip(coins ? net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.bank.issue_card", fee)) : null);
		ancientCoinButton.setVisible(visible && bankMode == 0 && coins);
		ancientCoinButton.active = !screen.pending;
		ancientCoinButton.setMessage(Component.translatable("screen.ak_trade_expansion.bank.ancient_coins", CoinItem.formatCopper(coinPrice)));
		ancientCoinButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
				Component.translatable("screen.ak_trade_expansion.bank.ancient_coins.tooltip", CoinItem.formatCopper(coinPrice))));
	}

	/** Y: a click on the guild list (relative to the screen's corner) chooses or unchooses a guild. */
	boolean click(double mx, double my) {
		if (bankMode != 2 || stocks == null || mx < LIST_X || mx >= LIST_X + screen.listW) return false;
		int index = stockRowAt(my);
		if (index < 0) return false;
		Identifier guild = stocks.rows().get(index).guild();
		selectedGuild = guild.equals(selectedGuild) ? null : guild;
		screen.refreshButtons();
		return true;
	}

	/** Draws the list and, on the shares page, the right panel. */
	void extract(GuiGraphicsExtractor g, int lx, int ly, int px, int y, int mouseX, int mouseY) {
		if (bankMode == 1 && lottery != null) extractLottery(g, lx, ly);
		else if (bankMode == 2 && stocks != null) {
			extractStocks(g, lx, ly, mouseX, mouseY);
			extractStockPanel(g, px, y);
		} else extractBank(g, lx, ly);
	}

	/** Y: the shares page can be shown (the server sent it and shares are on, or some are held). */
	boolean stocksShown() {
		return stocks != null && stocks.shown();
	}

	/** Y (v1.32): turns to the shares page with {@code guild} chosen (when it has a row). */
	void showStocks(Identifier guild) {
		bankMode = 2;
		if (stocks != null && stocks.rows().stream().anyMatch(r -> r.guild().equals(guild))) selectedGuild = guild;
	}

	/** Y: the guild shares shown on the bank tab. */
	void onStocks(StocksS2C newStocks) {
		stocks = newStocks;
		screen.refreshButtons();
	}

	/** Y-6: the share prices last sent, or {@code null}. */
	StocksS2C stocks() {
		return stocks;
	}

	/** Y-1: buys or sells shares of the chosen guild ({@code count} 0 when selling = all). */
	private void trade(boolean buy, int count) {
		if (selectedGuild == null) return;
		ClientPlayNetworking.send(new StockRequestC2S(screen.marketId(), selectedGuild, buy, count, screen.payingByCard()));
	}

	/** Y-3 (v1.22): buys as many shares of the chosen guild as {@code budget} copper pays for, the fee included. */
	private void buyFor(long budget) {
		int count = sharesFor(selectedStock(), budget);
		if (count > 0) trade(true, count);
	}

	/** Y-3 (v1.22): the shares of {@code row} that {@code budget} copper buys, within the limit (0 when none). */
	private int sharesFor(StocksS2C.Row row, long budget) {
		if (stocks == null || row == null) return 0;
		return StockMath.sharesFor(budget, row.price(), stocks.fee(), stocks.maxShares() - row.shares());
	}

	/** Y: the chosen guild's row, or {@code null}. */
	private StocksS2C.Row selectedStock() {
		if (stocks == null || selectedGuild == null) return null;
		for (var row : stocks.rows()) if (row.guild().equals(selectedGuild)) return row;
		return null;
	}

	/** X: the lottery shown on the bank tab. */
	void onLottery(LotteryS2C newLottery) {
		lottery = newLottery;
		screen.refreshButtons();
	}

	private void bank(BankRequestC2S.Action action, long amount) {
		Player player = screen.player();
		if (player == null) return;
		long value = amount;
		if (amount < 0) value = action == BankRequestC2S.Action.DEPOSIT ? WalletService.balance(player) : screen.account == null ? 0 : screen.account.bankBalance();
		boolean lottery = action == BankRequestC2S.Action.BUY_TICKET || action == BankRequestC2S.Action.BUY_SCRATCH;
		ClientPlayNetworking.send(new BankRequestC2S(screen.marketId(), action, value, lottery && screen.payingByCard())); // X: tickets by card
	}

	/** E-7: balances, deposit / withdraw buttons, card issue. */
	private void extractBank(GuiGraphicsExtractor g, int bx, int by) {
		Player player = screen.player();
		long bank = screen.account == null ? 0 : screen.account.bankBalance();
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.bank.balance", CoinItem.formatCopper(bank)), bx + 4, by + 4, COLOR_GOLD);
		if (player != null) {
			g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.bank.cash", CoinItem.formatCopper(WalletService.balance(player))), bx + 4, by + 16, COLOR_WHITE);
		}
		TradeExpansionConfig.Bank bankConfig = TradeExpansionConfig.get().bank;
		if (bankConfig.interestRatePerDay > 0) {
			// E-7: interest rate (and the balance it is paid on)
			String rate = String.valueOf(Math.round(bankConfig.interestRatePerDay * 100_000) / 1000.0).replaceAll("\\.?0+$", "");
			long cap = screen.account == null ? bankConfig.interestMaxBalance : screen.account.interestCap(); // N-4: higher with a bank building
			Component text = cap > 0
					? (screen.account != null && !screen.account.bankName().isEmpty()
							? Component.translatable("screen.ak_trade_expansion.bank.interest.registered", rate, CoinItem.formatCopper(cap), screen.account.bankName())
							: Component.translatable("screen.ak_trade_expansion.bank.interest", rate, CoinItem.formatCopper(cap)))
					: Component.translatable("screen.ak_trade_expansion.bank.interest.no_cap", rate);
			screen.fit(g, text.getString(), bx + 4, by + 25, screen.listW - 8, COLOR_GRAY, true);
		}
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.bank.deposit"), bx + 4, by + 34, COLOR_WHITE);
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.bank.withdraw"), bx + 4, by + 64, COLOR_WHITE);
	}

	/**
	 * Y: top of the first guild row. The fee and limit line is in the right panel and the row tooltip (v1.22), so that the
	 * eight guilds still fit above the two rows of buttons on the smallest screen.
	 */
	private static final int STOCK_HEADER_H = 2;
	/** Y: height of the two rows of buttons under the guild rows. */
	private static final int STOCK_BUTTONS_H = 34;
	/** Y: dark green of a gain on the light right panel. */
	private static final int COLOR_PANEL_GAIN = 0xFF207020;

	/** Y: height of a guild row: lower when more guilds than fit (the buttons stay at the bottom). */
	private int stockRowH(int count) {
		int room = screen.rows * ROW_H - STOCK_HEADER_H - STOCK_BUTTONS_H;
		return count <= 0 ? ROW_H : Math.clamp(room / count, 9, ROW_H); // 9: the eight guilds fit the smallest screen (O-2, v1.20)
	}

	/** Y: index of the guild row at {@code my} (relative to the screen's top), or -1. */
	private int stockRowAt(double my) {
		if (stocks == null) return -1;
		int n = Math.min(stocks.rows().size(), (screen.rows * ROW_H - STOCK_HEADER_H - STOCK_BUTTONS_H) / stockRowH(stocks.rows().size()));
		double rel = my - LIST_Y - STOCK_HEADER_H;
		if (rel < 0) return -1;
		int index = (int) (rel / stockRowH(stocks.rows().size()));
		return index < n ? index : -1;
	}

	/** Y: the share buttons: shown on the shares page, active when the chosen guild can be bought or sold. */
	private void updateStockButtons(boolean visible) {
		var row = selectedStock();
		for (int i = 0; i < stockWidgets.size(); i++) {
			Button b = stockWidgets.get(i);
			b.setVisible(visible && bankMode == 2);
			if (stocks == null || row == null) {
				b.active = false;
				b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.stocks.select")));
				continue;
			}
			boolean buy = i < 2;
			int count = i == 0 || i == 2 ? 1 : i == 1 ? 10 : row.shares();
			long amount = row.price() * Math.max(1, count);
			long fee = StockMath.fee(amount, stocks.fee());
			Component tip;
			if (buy) {
				boolean limit = row.shares() + count > stocks.maxShares();
				b.active = !screen.pending && stocks.buying() && row.known() && !limit && screen.canAfford(amount + fee);
				tip = !stocks.buying() || !row.known() ? Component.translatable("screen.ak_trade_expansion.stocks.off")
						: limit ? Component.translatable("screen.ak_trade_expansion.stocks.limit", stocks.maxShares())
						: Component.translatable("screen.ak_trade_expansion.stocks.buy.tip", CoinItem.formatCopper(amount), CoinItem.formatCopper(fee),
								CoinItem.formatCopper(amount + fee));
			} else {
				b.active = !screen.pending && row.shares() >= Math.max(1, count);
				tip = Component.translatable("screen.ak_trade_expansion.stocks.sell.tip", CoinItem.formatCopper(amount), CoinItem.formatCopper(fee),
						CoinItem.formatCopper(Math.max(0, amount - fee)));
			}
			b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tip));
		}
		for (int i = 0; i < stockAmountWidgets.size(); i++) {
			Button b = stockAmountWidgets.get(i);
			b.setVisible(visible && bankMode == 2);
			if (stocks == null || row == null) {
				b.active = false;
				b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.stocks.select")));
				continue;
			}
			int count = sharesFor(row, STOCK_BUDGETS[i]);
			long amount = row.price() * count;
			long fee = StockMath.fee(amount, stocks.fee());
			Component tip;
			if (!stocks.buying() || !row.known()) tip = Component.translatable("screen.ak_trade_expansion.stocks.off");
			else if (row.shares() >= stocks.maxShares()) tip = Component.translatable("screen.ak_trade_expansion.stocks.limit", stocks.maxShares());
			else if (count <= 0) {
				long one = row.price() + StockMath.fee(row.price(), stocks.fee());
				tip = Component.translatable("screen.ak_trade_expansion.stocks.buy_amount.short", CoinItem.formatCopper(one));
			} else tip = Component.translatable("screen.ak_trade_expansion.stocks.buy_amount.tip", count, CoinItem.formatCopper(amount),
					CoinItem.formatCopper(fee), CoinItem.formatCopper(amount + fee));
			b.active = !screen.pending && stocks.buying() && row.known() && count > 0 && screen.canAfford(amount + fee);
			b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tip));
		}
	}

	/** Y: "▲1.2%" / "▼0.8%" / "±0%" from the previous day's price. */
	private static String stockChange(long price, long previous) {
		if (previous <= 0 || price == previous) return "±0%";
		double pct = (price - previous) * 100.0 / previous;
		return (pct > 0 ? "▲" : "▼") + String.format(Locale.ROOT, "%.1f%%", Math.abs(pct));
	}

	/** Y: the guild rows (name, price, change, shares held, chart of the last days). */
	private void extractStocks(GuiGraphicsExtractor g, int bx, int by, int mouseX, int mouseY) {
		var s = stocks;
		int n = s.rows().size();
		int rowH = stockRowH(n);
		int shown = Math.min(n, (screen.rows * ROW_H - STOCK_HEADER_H - STOCK_BUTTONS_H) / rowH);
		int extra = screen.listW - 200;
		var hovered = (StocksS2C.Row) null;
		for (int i = 0; i < shown; i++) {
			var row = s.rows().get(i);
			int ry = by + STOCK_HEADER_H + i * rowH;
			boolean selected = row.guild().equals(selectedGuild);
			boolean over = mouseX >= bx && mouseX < bx + screen.listW && mouseY >= ry && mouseY < ry + rowH;
			if (selected) g.fill(bx + 1, ry, bx + screen.listW - 1, ry + rowH, 0x60FFFFFF);
			else if (over) g.fill(bx + 1, ry, bx + screen.listW - 1, ry + rowH, 0x30FFFFFF);
			if (over) hovered = row;
			int ty = ry + (rowH - screen.screenFont().lineHeight) / 2 + 1;
			Component name = row.known() ? RivalGuilds.name(row.guild())
					: Component.translatable("screen.ak_trade_expansion.stocks.unknown", row.guild().toString());
			screen.fit(g, name.getString(), bx + 4, ty, 52 + extra, row.item() != null ? COLOR_GOLD : COLOR_WHITE, true);
			String price = CoinItem.formatCopper(row.price());
			int priceRight = bx + 100 + extra;
			g.text(screen.screenFont(), price, priceRight - screen.screenFont().width(price), ty, COLOR_WHITE);
			String change = stockChange(row.price(), row.previous());
			g.text(screen.screenFont(), change, priceRight + 4, ty, row.price() > row.previous() ? COLOR_GREEN : row.price() < row.previous() ? COLOR_RED : COLOR_LIGHT_GRAY);
			int chartX = bx + screen.listW - 38;
			if (row.shares() > 0) {
				String held = Component.translatable("screen.ak_trade_expansion.stocks.shares", row.shares()).getString();
				int room = chartX - 4 - (priceRight + 4 + screen.screenFont().width(change) + 3);
				if (screen.screenFont().width(held) * 0.6f > room) held = String.valueOf(row.shares()); // "100 sh." beside "▼16.7%": the number alone
				int w = Math.min(screen.screenFont().width(held), Math.max(8, room));
				screen.fit(g, held, chartX - 4 - w, ty, w, COLOR_ORANGE, true);
			}
			extractStockChart(g, row.history(), chartX, ry + 2, 34, rowH - 4);
		}
		if (hovered != null) g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(stockTooltip(hovered)), Optional.empty(), mouseX, tooltipY(mouseY));
	}

	/** Y: "手数料 2%・1つの商会に 100 株まで" (the right panel and the row tooltip). */
	private Component stockHeader() {
		return Component.translatable("screen.ak_trade_expansion.stocks.header",
				percent(stocks.fee()), stocks.maxShares());
	}

	private static String percent(double rate) {
		return String.valueOf(Math.round(rate * 1000) / 10.0).replaceAll("\\.0$", "");
	}

	/** Y: a small line chart of the daily prices (green when up over the days shown, red when down). */
	private void extractStockChart(GuiGraphicsExtractor g, List<Long> history, int x, int y, int w, int h) {
		if (history.size() < 2 || h < 3) return;
		long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
		for (long p : history) {
			min = Math.min(min, p);
			max = Math.max(max, p);
		}
		int color = history.getLast() >= history.getFirst() ? COLOR_GREEN : COLOR_RED;
		int count = history.size();
		int prevY = -1;
		for (int i = 0; i < count; i++) {
			int px = x + (int) Math.round(i * (w - 1) / (double) (count - 1));
			int py = max == min ? y + h / 2 : y + (int) Math.round((max - history.get(i)) * (h - 1) / (double) (max - min));
			if (prevY < 0) g.fill(px, py, px + 1, py + 1, color);
			else {
				int prevX = x + (int) Math.round((i - 1) * (w - 1) / (double) (count - 1));
				g.fill(prevX + 1, Math.min(prevY, py), px + 1, Math.max(prevY, py) + 1, color);
			}
			prevY = py;
		}
	}

	/** Y: the tooltip of a guild row: its running campaign, the shares held, and how the price moves. */
	private List<Component> stockTooltip(StocksS2C.Row row) {
		List<Component> lines = new ArrayList<>();
		lines.add(row.known() ? RivalGuilds.name(row.guild()).copy().withStyle(net.minecraft.ChatFormatting.GOLD)
				: Component.translatable("screen.ak_trade_expansion.stocks.unknown", row.guild().toString()));
		lines.add(Component.translatable("screen.ak_trade_expansion.stocks.tooltip.worth", CoinItem.formatCopper(row.value()))); // Y-2
		if (row.item() != null) {
			Component item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(row.item()).getDefaultInstance().getHoverName();
			lines.add(Component.translatable(row.campaignBuying() ? "screen.ak_trade_expansion.stocks.campaign.buying" : "screen.ak_trade_expansion.stocks.campaign.selling",
					item, row.center(), row.daysLeft()).withStyle(row.campaignBuying() ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.GREEN));
		} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.stocks.campaign.none").withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		for (StocksS2C.EventLine e : row.events()) { // Y-4
			Component name = MarketEvents.name(e.event());
			String key = "screen.ak_trade_expansion.stocks.event." + (e.forecast() ? "forecast." : "") + (e.up() ? "up" : "down");
			lines.add((e.forecast() ? Component.translatable(key, name) : Component.translatable(key, name, e.daysLeft()))
					.withStyle(e.up() ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
		}
		if (row.volume() > 0 || row.usualVolume() > 0) { // Y-5
			lines.add(Component.translatable("screen.ak_trade_expansion.stocks.volume", CoinItem.formatCopper(row.volume()),
					CoinItem.formatCopper(row.usualVolume())).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		if (row.shares() > 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.stocks.tooltip.value", row.shares(), CoinItem.formatCopper(row.price() * row.shares()),
					CoinItem.formatCopper(row.cost())));
		}
		if (stocks.dividendRate() > 0 && row.known()) { // Y-7
			lines.add(Component.translatable("screen.ak_trade_expansion.stocks.tooltip.dividend", stocks.dividendDays(), percent(stocks.dividendRate()),
					stocks.dividendIn()).withStyle(net.minecraft.ChatFormatting.AQUA));
			long next = StockMath.dividend(row.shares(), row.value(), stocks.dividendRate());
			if (next > 0) lines.add(Component.translatable("screen.ak_trade_expansion.stocks.tooltip.dividend.next", CoinItem.formatCopper(next))
					.withStyle(net.minecraft.ChatFormatting.AQUA));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.stocks.tooltip.how").withStyle(net.minecraft.ChatFormatting.GRAY));
		lines.add(stockHeader().copy().withStyle(net.minecraft.ChatFormatting.GRAY));
		return lines;
	}

	/** Y: the chosen guild in the right panel: price, value, shares held, average cost and the gain or loss. */
	private void extractStockPanel(GuiGraphicsExtractor g, int px, int y) {
		var row = selectedStock();
		int top = y + LIST_Y + 50;
		if (row == null) {
			Component select = Component.translatable("screen.ak_trade_expansion.stocks.select");
			g.textWithWordWrap(screen.screenFont(), select, px, top, PANEL_W, COLOR_PANEL_NOTE, false);
			// the fee and limit under it, when it fits above the panel's bottom (it is also in the row tooltip)
			int lineH = screen.screenFont().lineHeight;
			int headerY = top + screen.screenFont().split(select, PANEL_W).size() * lineH + 4;
			Component header = stockHeader();
			if (headerY + screen.screenFont().split(header, PANEL_W).size() * lineH <= y + LIST_Y + screen.rows * ROW_H) {
				g.textWithWordWrap(screen.screenFont(), header, px, headerY, PANEL_W, COLOR_TEXT, false);
			}
			return;
		}
		Component name = row.known() ? RivalGuilds.name(row.guild())
				: Component.translatable("screen.ak_trade_expansion.stocks.unknown", row.guild().toString());
		screen.fit(g, name.getString(), px, top, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.stocks.price", CoinItem.formatCopper(row.price())).getString(), px, top + 10, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.stocks.worth", CoinItem.formatCopper(row.value())).getString(), px, top + 19, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.stocks.held", row.shares()).getString(), px, top + 28, PANEL_W, COLOR_TEXT, false);
		if (row.shares() > 0) {
			long average = Math.round(row.cost() / (double) row.shares());
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.stocks.average", CoinItem.formatCopper(average)).getString(), px, top + 37, PANEL_W, COLOR_TEXT, false);
			long gain = row.price() * row.shares() - row.cost();
			String sign = gain > 0 ? "+" : gain < 0 ? "-" : "";
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.stocks.profit", sign + CoinItem.formatCopper(Math.abs(gain))).getString(), px, top + 46, PANEL_W,
					gain > 0 ? COLOR_PANEL_GAIN : gain < 0 ? COLOR_PANEL_WARN : COLOR_TEXT, false);
		}
	}

	/** X: the drawn lottery and the scratch card (the buy buttons are widgets). */
	private void extractLottery(GuiGraphicsExtractor g, int bx, int by) {
		LotteryS2C l = lottery;
		int w = screen.listW - 8;
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.lottery.ticket.title", l.round(), l.daysLeft()).getString(), bx + 4, by + 3, w, COLOR_GOLD, true);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.lottery.ticket.jackpot", CoinItem.formatCopper(l.jackpot())).getString(), bx + 4, by + 13, w, COLOR_WHITE, true);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.lottery.ticket.prizes", CoinItem.formatCopper(l.prize2()), CoinItem.formatCopper(l.prize3()),
				CoinItem.formatCopper(l.ticketPrice())).getString(), bx + 4, by + 23, w, COLOR_LIGHT_GRAY, true);
		long[] p = l.scratchPrizes();
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.lottery.scratch.title", CoinItem.formatCopper(l.scratchPrice())).getString(), bx + 4, by + 51, w, COLOR_GOLD, true);
		if (p.length >= 4) {
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.lottery.scratch.prizes", CoinItem.formatCopper(p[0]), CoinItem.formatCopper(p[1]),
					CoinItem.formatCopper(p[2]), CoinItem.formatCopper(p[3])).getString(), bx + 4, by + 61, w, COLOR_LIGHT_GRAY, true);
		}
		if (l.lastRound() > 0) {
			String number = LotteryTicket.format(l.lastNumber());
			Component last = l.lastWinners() > 0
					? Component.translatable("screen.ak_trade_expansion.lottery.last", l.lastRound(), number, CoinItem.formatCopper(l.lastPrize1()), l.lastWinners())
					: Component.translatable("screen.ak_trade_expansion.lottery.last.carried", l.lastRound(), number);
			screen.fit(g, last.getString(), bx + 4, by + 91, w, COLOR_LIGHT_GRAY, true);
		}
	}
}
