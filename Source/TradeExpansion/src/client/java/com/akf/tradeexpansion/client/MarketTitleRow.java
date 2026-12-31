package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.item.WalletItem;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static com.akf.tradeexpansion.client.MarketScreen.*;
import static com.akf.tradeexpansion.client.MarketTooltips.*;

/**
 * The texts around the lists of the trade screen: title, reputation and trends in the title row, the balance and its
 * breakdown, and the status row. Split out of {@link MarketScreen}.
 */
final class MarketTitleRow {
	private final MarketScreen screen;
	/** Width kept free at the right end of the title row (other mods may put buttons there, A-4). */
	private static final int TITLE_RIGHT_RESERVE = 24;

	MarketTitleRow(MarketScreen screen) {
		this.screen = screen;
	}

	/** Width of the title row left for the title, the reputation and the trends (the right end excluded). */
	private int titleRoom() {
		Font font = screen.screenFont();
		int room = screen.imageW() - 16 - TITLE_RIGHT_RESERVE;
		Player viewer = screen.player();
		if (viewer != null && TradeExpansionConfig.get().client.balancePosition == TradeExpansionConfig.BalancePosition.TOP_RIGHT) {
			// The balance takes the right end of the title row: the title and the reputation stop before it.
			room = screen.imageW() - 16 - font.width(topRightBalance(viewer)) - 8;
		}
		return room;
	}

	/** The title row, the balance and the status row, in the screen's own coordinates. */
	void extractTitleRow(GuiGraphicsExtractor g) {
		Font font = screen.screenFont();
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		// Title, then (M) the player's reputation right after it: "市場名（町）│ 評判：常連". The right end stays free for
		// buttons other mods add there; a long title shrinks so the reputation always shows.
		int room = titleRoom();
		String titleText = screen.getTitle().getString();
		// "市場名 │ 評判：常連 │ 流行" (M, P v0.46): the reputation and the trends follow the title, each with its details on
		// hover; a long title shrinks so both always show. client.trendPosition may move the trends to the right end of the
		// title row (as in 0.2.0) or to the right end of the status row below the list.
		String separator = " │ ";
		String repLabel = screen.snapshot != null && screen.snapshot.reputation().enabled()
				? Component.translatable("screen.ak_trade_expansion.reputation.label", reputationName(screen.snapshot.reputation().level())).getString() : null;
		String trendText = screen.snapshot != null && !screen.snapshot.trends().isEmpty()
				? Component.translatable("screen.ak_trade_expansion.trend.label").getString() : null;
		TradeExpansionConfig.TrendPosition trendPosition = TradeExpansionConfig.get().client.trendPosition;
		String trendLabel = trendPosition == TradeExpansionConfig.TrendPosition.AFTER_REPUTATION ? trendText : null;
		int trendRightWidth = trendText != null && trendPosition == TradeExpansionConfig.TrendPosition.TITLE_RIGHT
				? font.width(separator + trendText) : 0;
		int suffixWidth = (repLabel == null ? 0 : font.width(separator + repLabel)) + (trendLabel == null ? 0 : font.width(separator + trendLabel))
				+ trendRightWidth;
		int titleWidth = Math.min(font.width(titleText), room - suffixWidth);
		screen.fit(g, titleText, 8, 6, titleWidth, COLOR_TEXT, false);
		int x = 8 + titleWidth;
		int mx = mouseX - screen.left();
		int my = mouseY - screen.top();
		if (screen.snapshot != null && (screen.snapshot.settlement().isPresent() || !screen.snapshot.frontier().isEmpty() || !screen.snapshot.villageTrait().isEmpty() || screen.snapshot.cart().isPresent()) && mx >= 8 && mx < x && my >= 4 && my < 16) { // AB-11 (v1.40), AC-2
			g.setTooltipForNextFrame(font, screen.wrap(screen.tooltips.titleTooltip()), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		if (repLabel != null) {
			g.text(font, separator, x, 6, COLOR_GRAY, false);
			int rx = x + font.width(separator);
			g.text(font, repLabel, rx, 6, 0xFF6040A0, false);
			x = rx + font.width(repLabel);
			if (mx >= rx && mx < x && my >= 4 && my < 16) g.setTooltipForNextFrame(font, screen.wrap(screen.tooltips.reputationTooltip()), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		if (trendLabel != null) {
			g.text(font, separator, x, 6, COLOR_GRAY, false);
			extractTrendLabel(g, trendLabel, x + font.width(separator), 6, mx, my, mouseX, mouseY);
		} else if (trendRightWidth > 0) {
			int tx = 8 + room - font.width(trendText);
			g.text(font, separator, tx - font.width(separator), 6, COLOR_GRAY, false);
			extractTrendLabel(g, trendText, tx, 6, mx, my, mouseX, mouseY);
		}
		Player player = screen.player();
		if (player != null) extractBalance(g, player, mouseX - screen.left(), mouseY - screen.top(), mouseX, mouseY);
		int statusY = LIST_Y + screen.rows * ROW_H + 3;
		int statusRoom = screen.imageW() - 16;
		if (!screen.sellAllBox.sellAllOpen && !screen.help.isOpen() && trendText != null && trendPosition == TradeExpansionConfig.TrendPosition.STATUS_ROW) {
			int tx = screen.imageW() - 8 - font.width(trendText);
			extractTrendLabel(g, trendText, tx, statusY, mx, my, mouseX, mouseY);
			statusRoom = tx - 8 - 6;
		}
		if (!screen.sellAllBox.sellAllOpen && !screen.help.isOpen()) g.text(font, font.plainSubstrByWidth(screen.status.getString(), statusRoom), 8, statusY,
				screen.statusColor == COLOR_GREEN ? 0xFF207020 : screen.statusColor == COLOR_RED ? 0xFFA02020 : COLOR_TEXT, false);
		g.text(font, Component.translatable("screen.ak_trade_expansion.sell_slot"), screen.layout.sellSlotX() - 6, screen.layout.sellSlotY() - 11, COLOR_TEXT, false);
	}

	/** The "流行" label at (x, y) in screen-local coordinates; hovering lists this village's trends (P). */
	private void extractTrendLabel(GuiGraphicsExtractor g, String label, int x, int y, int mx, int my, int mouseX, int mouseY) {
		Font font = screen.screenFont();
		g.text(font, label, x, y, 0xFFB05010, false);
		if (mx >= x && mx < x + font.width(label) && my >= y - 2 && my < y + 10) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.translatable("screen.ak_trade_expansion.trend.title"));
			for (MarketSnapshotS2C.TrendView t : screen.snapshot.trends()) lines.add(trendLine(t, false));
			lines.add(Component.translatable("screen.ak_trade_expansion.trend.hint").withColor(COLOR_GRAY));
			if (screen.snapshot.outlook().school()) lines.add(outlookLine("trend", screen.snapshot.outlook().trendDays())); // v0.79 school
			g.setTooltipForNextFrame(font, screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** The one-line balance shown at the right end of the title row ({@code client.balancePosition = TOP_RIGHT}). */
	private Component topRightBalance(Player player) {
		long cash = WalletService.balance(player);
		return screen.account == null
				? Component.translatable("screen.ak_trade_expansion.balance", CoinItem.formatCopper(cash))
				: Component.translatable("screen.ak_trade_expansion.balance_bank", CoinItem.formatCopper(cash), CoinItem.formatCopper(screen.account.bankBalance()));
	}

	/**
	 * Cash = coins + wallets (E-6); the bank balance is shown once known (E-7). Position: {@code client.balancePosition}
	 * (A-4). Hovering shows the breakdown (Q17).
	 */
	private void extractBalance(GuiGraphicsExtractor g, Player player, int mx, int my, int mouseX, int mouseY) {
		Font font = screen.screenFont();
		long cash = WalletService.balance(player);
		int x0;
		int y0;
		int x1;
		int y1;
		TradeExpansionConfig.BalancePosition position = TradeExpansionConfig.get().client.balancePosition;
		if (position == TradeExpansionConfig.BalancePosition.TOP_RIGHT) {
			Component balance = topRightBalance(player);
			x0 = screen.imageW() - 8 - font.width(balance);
			x1 = screen.imageW() - 8;
			y0 = 5;
			y1 = 15;
			g.text(font, balance, x0, 6, COLOR_TEXT, false);
		} else {
			// Two-line column: right of the player inventory (A, default) or below the sell slot (B).
			boolean right = position == TradeExpansionConfig.BalancePosition.INVENTORY_RIGHT;
			x0 = right ? screen.layout.inventoryX() + 9 * 18 + 4 : 8;
			x1 = right ? screen.imageW() - 6 : screen.layout.inventoryX() - 4;
			y0 = right ? screen.layout.inventoryY() + 4 : screen.layout.sellSlotY() + 22;
			int width = x1 - x0;
			int y = y0;
			g.text(font, Component.translatable("screen.ak_trade_expansion.cash_label"), x0, y, COLOR_DARK, false);
			g.text(font, shortAmount(cash, width), x0, y + 10, COLOR_TEXT, false);
			y += 20;
			if (screen.account != null) {
				g.text(font, Component.translatable("screen.ak_trade_expansion.bank_label"), x0, y, COLOR_DARK, false);
				g.text(font, shortAmount(screen.account.bankBalance(), width), x0, y + 10, COLOR_TEXT, false);
				y += 20;
			}
			y1 = y;
		}
		if (mx >= x0 && mx < x1 && my >= y0 && my < y1) {
			g.setTooltipForNextFrame(font, screen.wrap(balanceBreakdown(player)), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** The amount as "12,345c", or shortened ("1.2Mc") when it does not fit {@code width}; the tooltip has the exact value. */
	private String shortAmount(long copper, int width) {
		Font font = screen.screenFont();
		String full = CoinItem.formatCopper(copper);
		if (font.width(full) <= width) return full;
		String[] suffixes = {"k", "M", "G", "T"};
		double value = copper;
		int i = -1;
		while (Math.abs(value) >= 1000 && i < suffixes.length - 1) {
			value /= 1000;
			i++;
		}
		return (i < 0 ? String.valueOf(copper) : String.format(Locale.ROOT, value < 100 ? "%.1f%s" : "%.0f%s", value, suffixes[i])) + "c";
	}

	/** Q17: what the cash is made of. */
	private List<Component> balanceBreakdown(Player player) {
		List<Component> lines = new ArrayList<>();
		long[] counts = WalletService.coinCounts(player);
		CoinType[] types = CoinType.values();
		for (int t = types.length - 1; t >= 0; t--) {
			if (counts[t] > 0) lines.add(Component.translatable("item.ak_trade_expansion." + types[t].path()).append(" ×" + counts[t]));
		}
		List<ItemStack> wallets = WalletService.wallets(player);
		if (!wallets.isEmpty()) {
			long total = wallets.stream().mapToLong(WalletItem::balance).sum();
			lines.add(Component.translatable("screen.ak_trade_expansion.balance.wallet", CoinItem.formatCopper(total)));
		}
		if (screen.account != null) lines.add(Component.translatable("screen.ak_trade_expansion.balance.bank", CoinItem.formatCopper(screen.account.bankBalance())));
		if (lines.isEmpty()) lines.add(Component.translatable("screen.ak_trade_expansion.balance.none"));
		return lines;
	}
}
