package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.menu.MarketLayout;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.SellAllC2S;
import com.akf.tradeexpansion.network.TradeResultS2C;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static com.akf.tradeexpansion.client.MarketScreen.*;

/**
 * The "sell all" confirmation (design A-4, v0.32), drawn over the list and the right panel: what the market takes from
 * the main inventory and the sell slot; a click leaves an item out. Split out of {@link MarketScreen}.
 */
final class SellAllBox {
	private final MarketScreen screen;
	Button sellAllButton;
	Button sellAllConfirmButton;
	Button sellAllCancelButton;
	/** A-4 (v0.32): the "sell all" confirmation is open (drawn over the list and the right panel). */
	boolean sellAllOpen;
	boolean sellAllPending;
	/** The total the last "売る" of the box sent (the box is repriced every tick, so it may differ from an earlier read). */
	private long sellAllSentTotal;
	final List<SellAllLine> sellAllLines = new ArrayList<>();
	int sellAllScroll;
	int sellAllW;
	int sellAllH;
	int sellAllRows;

	SellAllBox(MarketScreen screen) {
		this.screen = screen;
	}

	/** One good of the "sell all" confirmation. */
	private record SellAllLine(GoodView view, ItemStack stack, String itemId, int heldUnits, int units, long total, boolean excluded) {
	}

	/** Adds the "sell all" button and the box's own buttons (the screen's {@code init}). */
	void init(Function<Button, Button> add, int x, int y, int panelX) {
		// A-4 (v0.32): sell everything the market takes from the main inventory (not the hotbar) and the sell slot.
		sellAllButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.sell_all"), b -> openSellAll())
				.bounds(x + panelX, y + 139, PANEL_W, 14).build());
		sellAllConfirmButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.sell_all.confirm"), b -> confirmSellAll())
				.bounds(x + SELL_ALL_X + sellAllW - 108, y + SELL_ALL_Y + sellAllH - 18, 52, 14).build());
		sellAllCancelButton = add.apply(Button.builder(Component.translatable("gui.cancel"), b -> closeSellAll())
				.bounds(x + SELL_ALL_X + sellAllW - 54, y + SELL_ALL_Y + sellAllH - 18, 50, 14).build());
	}

	/** A-4: the box is as wide as the list and the right panel together. */
	void applyLayout(MarketLayout l) {
		sellAllW = l.width() - 16;
		sellAllH = 134 + l.extraRows() * ROW_H;
		sellAllRows = 5 + l.extraRows();
	}

	/** The box is open: it covers the list and the right panel. */
	boolean isOpen() {
		return sellAllOpen;
	}

	void updateButtons(boolean sellTab) {
		sellAllButton.setVisible(sellTab && !sellAllOpen);
		sellAllButton.active = !screen.pending && screen.snapshot != null;
		sellAllConfirmButton.setVisible(sellAllOpen);
		sellAllCancelButton.setVisible(sellAllOpen);
		sellAllConfirmButton.active = sellAllOpen && !sellAllPending && sellAllTotal() > 0;
	}

	/** Prices the lines again while the box waits for a click (new prices, or time went by). */
	void reprice() {
		if (sellAllOpen) rebuildSellAll();
	}

	/**
	 * The box's prices recover over time like the single-sale preview: the server prices the sale when it arrives, so a
	 * box priced only when the snapshot came would be refused after a wait at a price on a rounding edge.
	 */
	void tick() {
		if (!sellAllPending) reprice();
	}

	/** A-4: takes the result of "sell all"; false when the result is that of a single trade. */
	boolean onResult(TradeResultS2C result) {
		if (!sellAllPending) return false;
		sellAllPending = false;
		if (result.result() == TradeResult.SUCCESS) {
			sellAllOpen = false;
			screen.status(Component.translatable("screen.ak_trade_expansion.sell_all.done", result.quantity(), CoinItem.formatCopper(result.total())), true);
		} else {
			rebuildSellAll(); // latest prices (a new snapshot follows)
			screen.status(Component.translatable(result.result().translationKey()), false);
		}
		return true;
	}

	/** A click while the box is open; true when it was on the lines (its buttons and the inventory still work). */
	boolean click(double mouseX, double mouseY) {
		int x = screen.left() + SELL_ALL_X;
		int listY = screen.top() + SELL_ALL_Y + 16;
		if (mouseX < x || mouseX >= x + sellAllW || mouseY < listY || mouseY >= listY + sellAllRows * ROW_H) return false;
		int index = sellAllScroll + (int) ((mouseY - listY) / ROW_H);
		if (index < sellAllLines.size() && !sellAllPending) toggleSellAll(sellAllLines.get(index));
		return true;
	}

	void scroll(double scrollY) {
		int maxScroll = Math.max(0, sellAllLines.size() - sellAllRows);
		sellAllScroll = Math.clamp(sellAllScroll - (int) Math.signum(scrollY), 0, maxScroll);
	}

	void openSellAll() {
		sellAllOpen = true;
		sellAllScroll = 0;
		rebuildSellAll();
		screen.refreshButtons();
	}

	void closeSellAll() {
		sellAllOpen = false;
		sellAllPending = false;
		screen.refreshButtons();
	}

	/** Goods the market takes that the player holds outside the hotbar, priced like single sales. */
	void rebuildSellAll() {
		sellAllLines.clear();
		Player player = screen.player();
		if (player == null || screen.snapshot == null) return;
		TradeExpansionConfig.Client client = TradeExpansionConfig.get().client;
		List<GoodView> goods = new ArrayList<>(screen.snapshot.goods());
		goods.sort(TradeTab.BY_PRICE);
		for (GoodView view : goods) {
			if (!view.sell()) continue;
			InventoryUtil.Match match = screen.tradeTab.sellMatch(view);
			int heldUnits = PriceModel.units(InventoryUtil.count(player, match, screen.sellSlot(), true), view.unit());
			if (heldUnits <= 0) continue;
			GoodState state = screen.currentState(view);
			int units = Math.min(heldUnits, PriceModel.sellCapacity(view.params(), state));
			double[] ratios = view.unit() == 1 && units > 0 ? InventoryUtil.sellRatios(player, match, screen.sellSlot(), units, true) : null;
			long total = units <= 0 ? 0 : ratios != null ? PriceModel.sumSell(view.params(), state.pressure(), ratios) : PriceModel.sumSell(view.params(), state.pressure(), units);
			ItemStack stack = view.displayStack();
			String itemId = view.item().toString();
			// Tools and armour (items with durability) are left out unless the player included them.
			boolean excluded = client.sellAllExclude.contains(itemId) || stack.isDamageableItem() && !client.sellAllInclude.contains(itemId);
			sellAllLines.add(new SellAllLine(view, stack, itemId, heldUnits, units, total, excluded));
		}
	}

	long sellAllTotal() {
		long total = 0;
		for (SellAllLine line : sellAllLines) if (!line.excluded()) total += line.total();
		return total;
	}

	void confirmSellAll() {
		List<SellAllC2S.Line> lines = new ArrayList<>();
		for (SellAllLine line : sellAllLines) {
			if (!line.excluded() && line.units() > 0) lines.add(new SellAllC2S.Line(line.view().goods(), line.units()));
		}
		if (lines.isEmpty() || sellAllPending) return;
		sellAllPending = true;
		screen.pending = true;
		sellAllSentTotal = sellAllTotal();
		ClientPlayNetworking.send(new SellAllC2S(screen.marketId(), lines, sellAllSentTotal, screen.payingByCard()));
		screen.refreshButtons();
	}

	/** Clicking a line includes / excludes its item; the choice is kept in the client settings (all worlds). */
	void toggleSellAll(SellAllLine line) {
		saveClientSettings(client -> {
			client.sellAllExclude.remove(line.itemId());
			client.sellAllInclude.remove(line.itemId());
			boolean byDefault = line.stack().isDamageableItem();
			if (line.excluded()) {
				if (byDefault) client.sellAllInclude.add(line.itemId());
			} else {
				client.sellAllExclude.add(line.itemId());
			}
		});
		rebuildSellAll();
		screen.refreshButtons();
	}

	void extractSellAll(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Font font = screen.screenFont();
		int x = screen.left() + SELL_ALL_X;
		int y = screen.top() + SELL_ALL_Y;
		g.fill(x - 1, y - 1, x + sellAllW + 1, y + sellAllH + 1, COLOR_DARK);
		g.fill(x, y, x + sellAllW, y + sellAllH, 0xFF3A3A3A);
		g.text(font, Component.translatable("screen.ak_trade_expansion.sell_all.title"), x + 4, y + 4, COLOR_GOLD);
		int listY = y + 16;
		if (sellAllLines.isEmpty()) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.sell_all.none"), x + 4, listY + 4, COLOR_GRAY);
		}
		SellAllLine hovered = null;
		for (int row = 0; row < sellAllRows && sellAllScroll + row < sellAllLines.size(); row++) {
			SellAllLine line = sellAllLines.get(sellAllScroll + row);
			int ry = listY + row * ROW_H;
			boolean over = mouseX >= x && mouseX < x + sellAllW && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) {
				g.fill(x + 1, ry, x + sellAllW - 1, ry + ROW_H, 0xFF505050);
				hovered = line;
			}
			g.item(line.stack(), x + 3, ry + 1);
			int color = line.excluded() ? COLOR_GRAY : COLOR_WHITE;
			int items = line.units() * line.view().unit();
			String count = line.units() < line.heldUnits()
					? Component.translatable("screen.ak_trade_expansion.sell_all.partial", items, line.heldUnits() * line.view().unit()).getString()
					: "×" + items;
			String right = line.excluded() ? Component.translatable("screen.ak_trade_expansion.sell_all.excluded").getString()
					: line.units() <= 0 ? Component.translatable("screen.ak_trade_expansion.not_buying").getString() : CoinItem.formatCopper(line.total());
			int rightWidth = font.width(right);
			g.text(font, right, x + sellAllW - 11 - rightWidth, ry + 5, line.excluded() ? COLOR_GRAY : line.units() <= 0 ? COLOR_RED : COLOR_GOLD);
			int countX = x + sellAllW - 19 - rightWidth - font.width(count);
			g.text(font, count, countX, ry + 5, color);
			screen.fit(g, line.stack().getHoverName().getString(), x + 22, ry + 5, countX - x - 26, color, true);
		}
		extractScrollbar(g, sellAllScrollbar(), sellAllScroll, screen.dragging == Drag.SELL_ALL);
		int count = (int) sellAllLines.stream().filter(l -> !l.excluded() && l.units() > 0).count();
		g.text(font, Component.translatable("screen.ak_trade_expansion.sell_all.total", CoinItem.formatCopper(sellAllTotal()), count),
				x + 4, y + sellAllH - 14, COLOR_GOLD);
		g.text(font, Component.translatable("screen.ak_trade_expansion.sell_all.hint"), x + 4, y + sellAllH - 25, COLOR_GRAY);
		if (hovered != null) g.setTooltipForNextFrame(font, hovered.stack(), mouseX, mouseY);
	}

	Scrollbar sellAllScrollbar() {
		if (!sellAllOpen) return null;
		return new Scrollbar(screen.left() + SELL_ALL_X + sellAllW - SCROLLBAR_W - 1, screen.top() + SELL_ALL_Y + 16, sellAllRows * ROW_H,
				sellAllLines.size(), sellAllRows);
	}
}
