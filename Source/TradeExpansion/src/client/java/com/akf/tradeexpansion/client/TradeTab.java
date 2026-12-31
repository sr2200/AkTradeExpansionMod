package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.TradeRequestC2S;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeService;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static com.akf.tradeexpansion.client.MarketScreen.*;
import static com.akf.tradeexpansion.client.MarketTooltips.*;

/**
 * The buy and sell tabs of the trade screen (design A-4): the goods list with price, change since opening (▲▼), stock and
 * meter, the price graph, and the right panel with quantity, total and confirm. All prices are computed with the same
 * {@link PriceModel} the server uses. Split out of {@link MarketScreen} (as {@link StaffTab}).
 */
final class TradeTab {
	private final MarketScreen screen;
	private static final int COLOR_UNAVAILABLE_ROW = 0xFF7E6A6A;
	private static final int COLOR_SPECIAL = 0xFF8FE3FF;
	Identifier selected;
	int quantity = 1;
	/** Unit prices when the screen received its first snapshot, for the ▲▼ marks (Q17). */
	private final Map<Identifier, Long> baselineBuy = new HashMap<>();
	private final Map<Identifier, Long> baselineSell = new HashMap<>();
	Button confirmButton;
	final List<Button> tradeWidgets = new ArrayList<>();

	TradeTab(MarketScreen screen) {
		this.screen = screen;
	}

	/** Adds the buttons of the right panel (the screen's {@code init}). */
	void init(Function<Button, Button> add, int x, int y, int panelX) {
		tradeWidgets.clear();
		tradeWidgets.add(add.apply(Button.builder(Component.literal("-"), b -> setQuantity(quantity - 1)).bounds(x + panelX, y + 60, 14, 14).build()));
		tradeWidgets.add(add.apply(Button.builder(Component.literal("+"), b -> setQuantity(quantity + 1)).bounds(x + panelX + 64, y + 60, 14, 14).build()));
		tradeWidgets.add(add.apply(Button.builder(Component.literal("1"), b -> setQuantity(1)).bounds(x + panelX, y + 78, 16, 14).build()));
		tradeWidgets.add(add.apply(Button.builder(Component.literal("8"), b -> setQuantity(8)).bounds(x + panelX + 18, y + 78, 16, 14).build()));
		tradeWidgets.add(add.apply(Button.builder(Component.literal("64"), b -> setQuantity(64)).bounds(x + panelX + 36, y + 78, 20, 14).build()));
		tradeWidgets.add(add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.max"), b -> setQuantity(maxQuantity(false)))
				.bounds(x + panelX + 58, y + 78, 20, 14).build()));
		confirmButton = add.apply(Button.builder(Component.empty(), b -> confirm()).bounds(x + panelX, y + 122, PANEL_W, 16).build());
		tradeWidgets.add(confirmButton);
	}

	void updateButtons(boolean shown) {
		for (Button b : tradeWidgets) b.setVisible(shown);
		confirmButton.setMessage(Component.translatable(screen.tab == Tab.BUY ? "screen.ak_trade_expansion.confirm.buy" : "screen.ak_trade_expansion.confirm.sell"));
		confirmButton.active = !screen.pending && selectedView() != null && (shiftAll() ? maxQuantity(true) > 0 : quantity <= maxQuantity(false));
	}

	void hide() {
		for (Button b : tradeWidgets) b.setVisible(false);
	}

	/** Nothing chosen (another tab was opened). */
	void reset() {
		choose(null, 1);
	}

	/** Chooses {@code good} and a quantity in trading units. */
	void choose(Identifier good, int units) {
		selected = good;
		quantity = units;
	}

	void clickRow(int index) {
		List<GoodView> goods = visibleGoods();
		if (index < goods.size()) choose(goods.get(index).goods(), 1);
	}

	/** The player's items change: the rows are made again (every tick). */
	void tick() {
		visibleGoods = null;
	}

	/** The goods list and the right panel. */
	void extract(GuiGraphicsExtractor g, int lx, int ly, int px, int y, int mouseX, int mouseY) {
		List<GoodView> goods = visibleGoods();
		if (goods.isEmpty()) g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.empty"), lx + 4, ly + 4, COLOR_WHITE);
		for (int row = 0; row < screen.rows && screen.scroll + row < goods.size(); row++) {
			extractRow(g, goods.get(screen.scroll + row), lx, ly + row * ROW_H, mouseX, mouseY);
		}
		extractPanel(g, px, y);
	}

	/** At the start of a frame: no row has set a tooltip yet. */
	void startFrame() {
		rowTooltipLines = -1;
	}

	void recordBaseline(MarketSnapshotS2C s) {
		for (GoodView view : s.goods()) {
			baselineBuy.putIfAbsent(view.goods(), PriceModel.buyPrice(view.params(), view.pressure()));
			baselineSell.putIfAbsent(view.goods(), PriceModel.sellPrice(view.params(), view.pressure()));
		}
	}

	/**
	 * A-4: goods lists cheapest first by the base price B (ties by id). B does not move with trades,
	 * so a row stays in place while the player buys or sells it.
	 */
	static final Comparator<GoodView> BY_PRICE = Comparator.<GoodView>comparingDouble(v -> v.params().basePrice())
			.thenComparing(v -> v.goods().toString());

	/** The list of {@link #visibleGoods()} and what it was made for; made again every tick (the player's items change). */
	List<GoodView> visibleGoods;
	private MarketSnapshotS2C visibleGoodsOf;
	private Tab visibleGoodsTab;

	/** The rows of the buy / sell tab (read only); drawing a frame asks for them several times. */
	List<GoodView> visibleGoods() {
		if (visibleGoods == null || visibleGoodsOf != screen.snapshot || visibleGoodsTab != screen.tab) {
			visibleGoods = List.copyOf(listGoods());
			visibleGoodsOf = screen.snapshot;
			visibleGoodsTab = screen.tab;
		}
		return visibleGoods;
	}

	private List<GoodView> listGoods() {
		List<GoodView> list = new ArrayList<>();
		if (screen.snapshot == null) return list;
		Player player = screen.player();
		for (GoodView view : screen.snapshot.goods()) {
			if (!(screen.tab == Tab.BUY ? view.buy() : view.sell())) continue;
			// AB-13: a market takes many relics; the sell tab lists only those the player has
			if (screen.tab == Tab.SELL && isRelic(view) && (player == null || InventoryUtil.count(player, sellMatch(view), screen.sellSlot()) <= 0)) continue;
			list.add(view);
		}
		list.sort(BY_PRICE);
		return list;
	}

	private static boolean isRelic(GoodView view) {
		return BuiltInRegistries.ITEM.wrapAsHolder(BuiltInRegistries.ITEM.getValue(view.item())).is(GoodsGroups.RELIC_ITEMS);
	}

	GoodView selectedView() {
		if (selected == null || !screen.tradeTab()) return null;
		for (GoodView view : visibleGoods()) {
			if (view.goods().equals(selected)) return view;
		}
		return null;
	}

	boolean shiftAll() {
		return Minecraft.getInstance().hasShiftDown() && TradeExpansionConfig.get().trade.allowShiftAll;
	}

	/**
	 * Largest quantity (in trading units) the trade could succeed with right now (B-5).
	 *
	 * @param all Shift: beyond {@code trade.maxPerTransaction} (A-4, Q13)
	 */
	int maxQuantity(boolean all) {
		GoodView view = selectedView();
		Player player = screen.player();
		if (view == null || player == null) return 0;
		GoodParams params = view.params();
		GoodState state = screen.currentState(view);
		InventoryUtil.Match match = view.match();
		int limit = all ? TradeService.MAX_ALL : TradeExpansionConfig.get().trade.maxPerTransaction;
		if (screen.tab == Tab.BUY) {
			int max = (int) Math.min(limit, Math.max(0, Math.floor(state.stock())));
			max = Math.min(max, PriceModel.units(InventoryUtil.freeSpaceFor(player, match, !screen.payingByCard()), view.unit()));
			long funds = screen.payingByCard()
					? (long) Math.floor(screen.account.bankBalance() / (1 + (screen.snapshot.development().bank() ? 0 : TradeExpansionConfig.get().bank.cardTransactionFee)))
					: WalletService.balance(player);
			return PriceModel.maxAffordable(params, state.pressure(), funds, max, view.unit(), screen.snapshot.bulkDiscount());
		}
		int held = PriceModel.units(InventoryUtil.count(player, sellMatch(view), screen.sellSlot()), view.unit());
		return Math.min(limit, Math.min(held, PriceModel.sellCapacity(params, state)));
	}

	void setQuantity(int value) {
		quantity = Math.clamp(value, 1, TradeExpansionConfig.get().trade.maxPerTransaction);
		screen.refreshButtons();
	}

	/** Which stacks the market takes as {@code view} when selling (valuations S-7 included). */
	InventoryUtil.Match sellMatch(GoodView view) {
		return screen.snapshot == null ? view.match() : view.match(screen.snapshot.goods());
	}

	private long previewTotal(GoodView view, int qty) {
		GoodState state = screen.currentState(view);
		if (screen.tab == Tab.BUY) return PriceModel.sumBuy(view.params(), state.pressure(), qty, view.unit(), screen.snapshot.bulkDiscount());
		Player player = screen.player();
		double[] ratios = player != null && view.unit() == 1 ? InventoryUtil.sellRatios(player, sellMatch(view), screen.sellSlot(), qty) : null;
		return ratios != null ? PriceModel.sumSell(view.params(), state.pressure(), ratios) : PriceModel.sumSell(view.params(), state.pressure(), qty);
	}

	void confirm() {
		GoodView view = selectedView();
		if (view == null || screen.pending) return;
		boolean all = shiftAll();
		int qty = all ? maxQuantity(true) : quantity;
		if (qty <= 0) return;
		screen.pending = true;
		ClientPlayNetworking.send(new TradeRequestC2S(screen.marketId(), view.goods(), screen.tab == Tab.BUY, qty, previewTotal(view, qty), screen.payingByCard(), all));
		screen.refreshButtons();
	}

	void extractRow(GuiGraphicsExtractor g, GoodView view, int rx, int ry, int mouseX, int mouseY) {
		Font font = screen.screenFont();
		GoodParams params = view.params();
		GoodState state = screen.currentState(view);
		boolean buy = screen.tab == Tab.BUY;
		boolean available = buy ? PriceModel.canBuy(state) : PriceModel.sellCapacity(params, state) >= 1;
		boolean hovered = mouseX >= rx && mouseX < rx + screen.listW && mouseY >= ry && mouseY < ry + ROW_H;

		if (view.goods().equals(selected)) g.fill(rx, ry, rx + screen.listW, ry + ROW_H, 0xFF6F6F9F);
		else if (hovered) g.fill(rx, ry, rx + screen.listW, ry + ROW_H, 0xFF9B9B9B);
		else if (!available) g.fill(rx, ry, rx + screen.listW, ry + ROW_H, COLOR_UNAVAILABLE_ROW); // A-4: sold out / not buying at a glance

		ItemStack stack = view.displayStack();
		g.item(stack, rx + 2, ry + 1);
		int textY = ry + 5;
		// K: shortages in orange; D-5: today's specials in light blue with a star.
		int textColor = !available ? COLOR_GRAY : view.shortage() ? COLOR_ORANGE : view.special() ? COLOR_SPECIAL : COLOR_WHITE;
		String name = (view.special() ? "★" : "") + stack.getHoverName().getString();

		long unitPrice = buy ? PriceModel.buyPrice(params, state.pressure()) : PriceModel.sellPrice(params, state.pressure());
		String price = !available
				? Component.translatable(buy ? "screen.ak_trade_expansion.sold_out" : "screen.ak_trade_expansion.not_buying").getString()
				: CoinItem.formatCopper(unitPrice) + (view.unit() > 1 ? "/" + view.unit() : "");
		// Columns: name | price (right edge PRICE_RIGHT) | ▲▼ | stock (right edge STOCK_RIGHT) | meter
		g.text(font, price, rx + PRICE_RIGHT + screen.wide - font.width(price), textY, available ? COLOR_GOLD : COLOR_RED);
		// The name uses the space up to the price and shrinks when it does not fit.
		screen.fit(g, name, rx + 20, textY, PRICE_RIGHT + screen.wide - 20 - font.width(price) - 4, textColor, true);

		// Q17: change since the screen opened.
		Long base = (buy ? baselineBuy : baselineSell).get(view.goods());
		if (available && base != null && base != unitPrice) {
			// A little smaller, so it fits between the price and the stock without touching either.
			g.pose().pushMatrix();
			g.pose().translate(rx + PRICE_RIGHT + 2 + screen.wide, textY + 1);
			g.pose().scale(0.8f, 0.8f);
			g.text(font, unitPrice > base ? "▲" : "▼", 0, 0, unitPrice > base ? COLOR_RED : COLOR_GREEN);
			g.pose().popMatrix();
		}

		String stock = (int) Math.floor(state.stock()) + "/" + (int) params.targetStock();
		// "128/128" is wider than the column: it shrinks instead of running into the price (checklist 3-6).
		int stockW = STOCK_RIGHT - STOCK_LEFT;
		screen.fit(g, stock, rx + STOCK_RIGHT + screen.wide - Math.min(font.width(stock), stockW), textY, stockW, textColor, true);

		// Q17: market meter. Center = normal price; right = expensive (red), left = cheap (green); log scale, ends at ×3 / ÷3.
		double v = PriceModel.multiplier(params, state.pressure());
		int mx0 = rx + 170 + screen.wide;
		int mw = 22;
		g.fill(mx0, ry + 7, mx0 + mw, ry + 11, COLOR_DARK);
		double pos = Math.clamp(Math.log(v) / Math.log(3.0), -1, 1);
		int center = mx0 + mw / 2;
		int end = center + (int) Math.round(pos * (mw / 2.0));
		g.fill(Math.min(center, end), ry + 7, Math.max(center, end) + 1, ry + 11, v > 1.005 ? COLOR_RED : v < 0.995 ? COLOR_GREEN : COLOR_WHITE);
		g.fill(center, ry + 6, center + 1, ry + 12, COLOR_LIGHT);

		if (hovered && mouseX < rx + 18) g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
		else if (hovered && !available) {
			List<Component> lines = screen.wrap(screen.tooltips.unavailableReason(view, buy));
			rowTooltipLines = lines.size();
			g.setTooltipForNextFrame(font, lines, Optional.empty(), mouseX, tooltipY(mouseY));
		} else if (hovered) {
			List<Component> lines = screen.wrap(screen.tooltips.rowTooltip(view));
			rowTooltipLines = lines.size();
			if (!lines.isEmpty()) g.setTooltipForNextFrame(font, lines, Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** Goods rows: right edge of the price, left and right edge of the stock (after the ▲▼ mark), from the row's left. */
	private static final int PRICE_RIGHT = 124;
	private static final int STOCK_LEFT = PRICE_RIGHT + 10;
	private static final int STOCK_RIGHT = 168;

	void extractPanel(GuiGraphicsExtractor g, int px, int y) {
		Font font = screen.screenFont();
		GoodView view = selectedView();
		if (view == null) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.select"), px, y + 38, PANEL_W, COLOR_TEXT, false);
			return;
		}
		GoodParams params = view.params();
		GoodState state = screen.currentState(view);
		ItemStack stack = view.displayStack();
		g.item(stack, px, y + 36);
		// Long names wrap onto a second line (each line shrinks if it still does not fit).
		List<FormattedCharSequence> nameLines = font.split(stack.getHoverName(), PANEL_W - 18);
		if (nameLines.size() <= 1) {
			screen.fit(g, stack.getHoverName().getString(), px + 18, y + 40, PANEL_W - 18, COLOR_TEXT, false);
		} else {
			String full = stack.getHoverName().getString();
			String first = font.plainSubstrByWidth(full, PANEL_W - 18);
			g.text(font, first, px + 18, y + 35, COLOR_TEXT, false);
			screen.fit(g, full.substring(first.length()), px + 18, y + 45, PANEL_W - 18, COLOR_TEXT, false);
		}

		boolean all = shiftAll();
		int qty = all ? maxQuantity(true) : quantity;
		String qtyText = view.unit() > 1 ? qty + " (" + qty * view.unit() + ")" : String.valueOf(qty);
		g.text(font, qtyText, px + 39 - font.width(qtyText) / 2, y + 63, all ? 0xFF2050A0 : COLOR_TEXT, false);

		// Three lines between the quantity buttons (to y + 92) and the confirm button (from y + 122).
		int line1 = y + 95;
		int line2 = y + 104;
		int line3 = y + 113;
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.total", CoinItem.formatCopper(previewTotal(view, Math.max(1, qty)))).getString(),
				px, line1, PANEL_W, COLOR_TEXT, false);
		if (screen.tab == Tab.BUY) {
			// B-5: bulk discount reached by this quantity
			double rate = screen.snapshot.bulkDiscount().rate(params, Math.max(1, qty), view.unit());
			if (rate > 0) {
				screen.fit(g, Component.translatable("screen.ak_trade_expansion.bulk_discount", percent(rate)).getString(), px, line3, PANEL_W, 0xFF207020, false);
			}
		}
		double restock = TradeExpansionConfig.get().recovery.restockMultiplier;
		if (screen.tab == Tab.BUY && !PriceModel.canBuy(state)) {
			double days = PriceModel.daysUntilRestock(params, state, restock);
			Component text = Double.isFinite(days) ? Component.translatable("screen.ak_trade_expansion.restock_in", minutes(days)) : noRestockReason(view);
			screen.fit(g, text.getString(), px, line2, PANEL_W, COLOR_WARNING, false);
		} else if (screen.tab == Tab.SELL && PriceModel.sellCapacity(params, state) < 1) {
			// A-4: the market is full; say so instead of "max: 0".
			double days = PriceModel.daysUntilBuying(params, state, restock);
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.not_buying").getString(), px, line2, PANEL_W, COLOR_WARNING, false);
			if (Double.isFinite(days)) {
				screen.fit(g, Component.translatable("screen.ak_trade_expansion.buying_in", minutes(days)).getString(), px, line3, PANEL_W, COLOR_WARNING, false);
			}
		} else {
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.max_quantity", maxQuantity(false)).getString(), px, line2, PANEL_W, COLOR_DARK, false);
		}
		if (TradeExpansionConfig.get().trade.allowShiftAll && screen.tab == Tab.BUY) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.shift_all"), px, y + 141, COLOR_DARK, false);
		}
	}

	/** The graph of the hovered good, beside the tooltip its row set in this frame. */
	void extractHoverGraph(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		if (!screen.tradeTab() || screen.snapshot == null || screen.sellAllBox.sellAllOpen || screen.help.isOpen()) return;
		int rx = screen.left() + LIST_X;
		int ry = screen.top() + LIST_Y;
		if (mouseX < rx + 18 || mouseX >= rx + screen.listW - SCROLLBAR_W || mouseY < ry || mouseY >= ry + screen.rows * ROW_H) return;
		int index = screen.scroll + (mouseY - ry) / ROW_H;
		List<GoodView> goods = visibleGoods();
		if (index >= goods.size()) return;
		// The lines of the tooltip the row really set this frame: an unavailable good shows why instead of rowTooltip, so
		// counting rowTooltip put the graph a line too high on the tooltip now and then.
		int lines = rowTooltipLines >= 0 ? rowTooltipLines : screen.wrap(screen.tooltips.rowTooltip(goods.get(index))).size();
		if (lines == 0) {
			extractGraph(g, goods.get(index), mouseX + 10, mouseY + 6);
		} else if (mouseX - 10 - GRAPH_W >= 4) {
			// The tooltip is right of the cursor: the graph goes to the left.
			extractGraph(g, goods.get(index), mouseX - 10 - GRAPH_W, mouseY + 6);
		} else {
			// No room on the left (a small screen): below the tooltip, or above it when that does not fit (16-11).
			// Where vanilla puts it (DefaultTooltipPositioner): 12 above the mouse, moved up when it would run off the bottom.
			int tipH = lines * 10 + (lines > 1 ? 2 : 0);
			int tipY = tooltipY(mouseY) - 12;
			if (tipY + tipH + 3 > screen.height) tipY = screen.height - tipH - 3;
			int tipTop = tipY - 4;
			int tipBottom = tipY + tipH + 4;
			int gy = tipBottom + 2 + GRAPH_H + 4 <= screen.height ? tipBottom + 2 : Math.max(4, tipTop - 2 - GRAPH_H);
			extractGraph(g, goods.get(index), mouseX + 12, gy);
		}
	}

	/** Lines of the goods row tooltip set in this frame, or -1 when none was set (reset at the start of each frame). */
	int rowTooltipLines = -1;

	private static final int GRAPH_W = 120;
	private static final int GRAPH_H = 64;

	private void extractGraph(GuiGraphicsExtractor g, GoodView view, int gx, int gy) {
		Font font = screen.screenFont();
		boolean buy = screen.tab == Tab.BUY;
		List<Double> xs = new ArrayList<>(view.history());
		xs.add(screen.currentState(view).pressure());
		long[] prices = new long[xs.size()];
		long min = Long.MAX_VALUE;
		long max = Long.MIN_VALUE;
		for (int i = 0; i < prices.length; i++) {
			prices[i] = buy ? PriceModel.buyPrice(view.params(), xs.get(i)) : PriceModel.sellPrice(view.params(), xs.get(i));
			min = Math.min(min, prices[i]);
			max = Math.max(max, prices[i]);
		}
		int w = GRAPH_W;
		int h = GRAPH_H;
		gx = Math.max(4, Math.min(gx, screen.width - w - 4));
		gy = Math.min(gy, screen.height - h - 4);
		g.fill(gx, gy, gx + w, gy + h, 0xF0100010);
		g.outline(gx, gy, w, h, 0xFF5000FF);
		g.text(font, Component.translatable(buy ? "screen.ak_trade_expansion.graph.buy" : "screen.ak_trade_expansion.graph.sell"), gx + 4, gy + 3, COLOR_WHITE);
		double v = PriceModel.multiplier(view.params(), screen.currentState(view).pressure());
		String pct = Math.round(v * 100) + "%";
		g.text(font, pct, gx + w - 4 - font.width(pct), gy + 3, v > 1.005 ? COLOR_RED : v < 0.995 ? COLOR_GREEN : COLOR_WHITE);

		int px0 = gx + 6;
		int py0 = gy + 16;
		int pw = w - 12;
		int ph = h - 30;
		g.fill(px0, py0 + ph, px0 + pw, py0 + ph + 1, COLOR_GRAY);
		long span = Math.max(1, max - min);
		int prevX = -1;
		int prevY = -1;
		for (int i = 0; i < prices.length; i++) {
			int px = prices.length == 1 ? px0 + pw : px0 + i * pw / (prices.length - 1);
			int py = py0 + ph - (int) Math.round((prices[i] - min) * (double) ph / span);
			if (prevX >= 0) line(g, prevX, prevY, px, py, COLOR_GOLD);
			g.fill(px - 1, py - 1, px + 1, py + 1, COLOR_WHITE);
			prevX = px;
			prevY = py;
		}
		g.text(font, CoinItem.formatCopper(min) + " - " + CoinItem.formatCopper(max), gx + 4, gy + h - 11, COLOR_GRAY);
		String days = Component.translatable("screen.ak_trade_expansion.graph.days", Math.max(0, prices.length - 1)).getString();
		g.text(font, days, gx + w - 4 - font.width(days), gy + h - 11, COLOR_GRAY);
	}

	/** Draws a 1px line with small rectangles (the GUI has no line primitive). */
	private static void line(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
		int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
		for (int s = 0; s <= steps; s++) {
			int x = x0 + (steps == 0 ? 0 : (x1 - x0) * s / steps);
			int y = y0 + (steps == 0 ? 0 : (y1 - y0) * s / steps);
			g.fill(x, y, x + 1, y + 1, color);
		}
	}
}
