package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.core.StockMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.network.StocksS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.akf.tradeexpansion.client.StaffLabels.*;

/**
 * A clerk's orders on the staff tab: today's specials (v1.11) and guild shares (Y-6, v1.77): the list of its orders,
 * what may be ordered, and the text of the setup page. Split out of {@link StaffTab}, which keeps the values being set.
 */
final class StaffOrders {
	private final MarketScreen screen;
	private final StaffTab tab;
	/** v1.11: the clerk whose orders are shown, and the goods it could be given orders for ({@code null} while asked for). */
	int orderClerk = -1;
	List<StaffS2C.OrderGood> orderGoods;
	/** v1.11: the order being set up is one the clerk has (changed or cancelled), not a new one. */
	boolean orderExists;
	/** Y-6 (v1.77): the share order being set up sells ({@link StaffTab#goods} is the guild, {@link StaffTab#buyLimit} the price waited for). */
	boolean shareSell;

	/** Items a new order asks for at first. */
	static final int DEFAULT_ORDER = 16;

	/** Y-6: shares a new order buys at first. */
	static final int DEFAULT_SHARES = 10;

	StaffOrders(MarketScreen screen, StaffTab tab) {
		this.screen = screen;
		this.tab = tab;
	}

	boolean orderMode() {
		return tab.mode == StaffTab.Mode.ORDERS || tab.mode == StaffTab.Mode.PICK_ORDER || tab.mode == StaffTab.Mode.PICK_SHARE || setupOrder();
	}

	/** An order (of goods or of shares) is being set up. */
	boolean setupOrder() {
		return tab.mode == StaffTab.Mode.ORDER_SETUP || tab.mode == StaffTab.Mode.SHARE_SETUP;
	}

	static int orderCount(StaffS2C.View v) {
		return v.orders().size() + v.shareOrders().size();
	}

	void openOrders() {
		StaffS2C.View view = tab.selectedView();
		if (view == null) return;
		orderClerk = view.id();
		tab.mode = StaffTab.Mode.ORDERS;
		requestOrderGoods(); // Y-6: also today's share prices
		screen.resetScroll();
		screen.refreshButtons();
	}

	StaffS2C.View orderView() {
		if (orderClerk < 0 || tab.data == null) return null;
		for (StaffS2C.View v : tab.data.staff()) if (v.id() == orderClerk) return v;
		return null;
	}

	/** The clerk may take one more order. */
	private boolean canAddOrder(StaffS2C.View v) {
		return v != null && tab.data != null && v.orders().size() < tab.data.info().clerkOrders();
	}

	/** Y-6: the clerk may take one more share order. */
	private boolean canAddShareOrder(StaffS2C.View v) {
		return v != null && tab.data != null && v.shareOrders().size() < tab.data.info().shareOrders();
	}

	private enum OrderRow { GOODS, ADD_GOODS, SHARES, ADD_BUY, ADD_SELL }

	/** A row of the orders list; {@code index} is the order of a GOODS / SHARES row. */
	private record Row(OrderRow kind, int index) {
	}

	/** Rows of the orders list: the orders, then "add an order" while there is room; the same for the share orders (Y-6). */
	List<Row> orderRows() {
		StaffS2C.View v = orderView();
		List<Row> list = new ArrayList<>();
		if (v == null) return list;
		for (int i = 0; i < v.orders().size(); i++) list.add(new Row(OrderRow.GOODS, i));
		if (canAddOrder(v)) list.add(new Row(OrderRow.ADD_GOODS, 0));
		for (int i = 0; i < v.shareOrders().size(); i++) list.add(new Row(OrderRow.SHARES, i));
		if (canAddShareOrder(v)) {
			list.add(new Row(OrderRow.ADD_BUY, 0));
			list.add(new Row(OrderRow.ADD_SELL, 0));
		}
		return list;
	}

	void clickOrder(int index) {
		StaffS2C.View v = orderView();
		List<Row> list = orderRows();
		if (v == null || index >= list.size()) return;
		Row row = list.get(index);
		switch (row.kind()) {
			case GOODS -> {
				StaffS2C.OrderView o = v.orders().get(row.index());
				tab.goods = o.goods();
				orderExists = true;
				tab.quantity = o.remaining();
				tab.buyLimit = o.maxPrice();
				tab.mode = StaffTab.Mode.ORDER_SETUP;
			}
			case ADD_GOODS -> tab.mode = StaffTab.Mode.PICK_ORDER;
			case SHARES -> { // Y-6
				StaffS2C.ShareOrderView o = v.shareOrders().get(row.index());
				tab.goods = o.guild();
				shareSell = o.sell();
				orderExists = true;
				tab.quantity = o.remaining();
				tab.buyLimit = o.limit();
				tab.mode = StaffTab.Mode.SHARE_SETUP;
			}
			case ADD_BUY, ADD_SELL -> {
				shareSell = row.kind() == OrderRow.ADD_SELL;
				tab.mode = StaffTab.Mode.PICK_SHARE;
			}
		}
		requestOrderGoods(); // the guide price, today's share prices
		screen.resetScroll();
	}

	/** Y-6: a guild was clicked: sets up an order of its shares. */
	void pickShare(int index) {
		List<StocksS2C.Row> list = pickableShares();
		if (index >= list.size()) return;
		StocksS2C.Row row = list.get(index);
		tab.goods = row.guild();
		orderExists = false;
		tab.quantity = shareSell ? Math.max(1, row.shares()) : DEFAULT_SHARES;
		// a little better than today's price: cheaper to buy, dearer to sell
		tab.buyLimit = shareSell ? (row.price() * 11 + 9) / 10 : Math.max(1, row.price() * 9 / 10);
		tab.mode = StaffTab.Mode.SHARE_SETUP;
		screen.resetScroll();
	}

	/** A good was clicked: sets up an order of it. */
	void pickOrder(int index) {
		List<StaffS2C.OrderGood> list = pickableOrders();
		if (index >= list.size()) return;
		StaffS2C.OrderGood o = list.get(index);
		tab.goods = o.goods();
		orderExists = false;
		tab.quantity = DEFAULT_ORDER;
		tab.buyLimit = Math.max(1, Math.max(o.estimate(), o.price()));
		tab.mode = StaffTab.Mode.ORDER_SETUP;
		screen.resetScroll();
	}

	private void requestOrderGoods() {
		orderGoods = null;
		ClientPlayNetworking.send(StaffRequestC2S.simple(screen.marketId(), StaffRequestC2S.Action.ORDER_GOODS, -1));
	}

	/** Goods that may be ordered and are not yet: today's specials here first, then by name. */
	List<StaffS2C.OrderGood> pickableOrders() {
		StaffS2C.View v = orderView();
		if (orderGoods == null || v == null) return List.of();
		List<StaffS2C.OrderGood> list = new ArrayList<>();
		for (StaffS2C.OrderGood o : orderGoods) {
			if (v.orders().stream().noneMatch(x -> x.goods().equals(o.goods()))) list.add(o);
		}
		list.sort(java.util.Comparator.comparing((StaffS2C.OrderGood o) -> o.price() < 0).thenComparing(o -> stack(o.item()).getHoverName().getString()));
		return list;
	}

	private StaffS2C.OrderGood orderGood(Identifier goodsId) {
		if (orderGoods == null || goodsId == null) return null;
		for (StaffS2C.OrderGood o : orderGoods) if (o.goods().equals(goodsId)) return o;
		return null;
	}

	void extractOrders(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		StaffS2C.View v = orderView();
		if (v == null) return;
		List<Row> list = orderRows();
		int total = list.size();
		if (total == 0) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.orders.none"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		for (int row = 0; row < rows && scroll + row < total; row++) {
			int index = scroll + row;
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			Row kind = list.get(index);
			if (kind.kind() == OrderRow.SHARES) {
				extractShareOrder(g, font, v.shareOrders().get(kind.index()), lx, ry, listW, over, mouseX, mouseY);
				continue;
			}
			if (kind.kind() != OrderRow.GOODS) { // "add an order"
				g.fill(lx, ry, lx + listW, ry + ROW_H, over ? COLOR_HOVER : 0xFF7A8A6A);
				screen.fit(g, Component.translatable(switch (kind.kind()) {
					case ADD_BUY -> "screen.ak_trade_expansion.staff.shares.add_buy";
					case ADD_SELL -> "screen.ak_trade_expansion.staff.shares.add_sell";
					default -> tab.data.info().shareOrders() > 0 || !v.shareOrders().isEmpty() ? "screen.ak_trade_expansion.staff.orders.add.goods"
							: "screen.ak_trade_expansion.staff.orders.add";
				}).getString(), lx + 20, ry + 5, listW - 34, COLOR_GOLD, true);
				continue;
			}
			StaffS2C.OrderView o = v.orders().get(kind.index());
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			ItemStack stack = stack(o.item());
			g.item(stack, lx + 2, ry + 1);
			String right = Component.translatable("screen.ak_trade_expansion.staff.orders.row", o.remaining(), CoinItem.formatCopper(o.maxPrice())).getString();
			int color = COLOR_GOLD;
			if (o.price() >= 0) { // today's special here
				color = o.price() <= o.maxPrice() ? COLOR_GREEN : COLOR_ORANGE;
				right = Component.translatable("screen.ak_trade_expansion.staff.orders.today", CoinItem.formatCopper(o.price())).getString() + "  " + right;
			}
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, color);
			screen.fit(g, stack.getHoverName().getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_WHITE, true);
			if (over) {
				List<Component> tip = new ArrayList<>();
				tip.add(stack.getHoverName());
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.row.tooltip", o.remaining(), CoinItem.formatCopper(o.maxPrice()))
						.withStyle(ChatFormatting.GRAY));
				if (o.price() >= 0) {
					tip.add(Component.translatable(o.price() <= o.maxPrice() ? "screen.ak_trade_expansion.staff.orders.today.tooltip"
							: "screen.ak_trade_expansion.staff.orders.today.dear", CoinItem.formatCopper(o.price()), o.stock()).withColor(color));
				}
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.edit").withStyle(ChatFormatting.GRAY));
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	void extractOrderGoods(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		if (orderGoods == null) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), lx + 4, ly + 4, COLOR_WHITE);
			return;
		}
		List<StaffS2C.OrderGood> list = pickableOrders();
		if (list.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.orders.no_goods"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		for (int row = 0; row < rows && scroll + row < list.size(); row++) {
			StaffS2C.OrderGood o = list.get(scroll + row);
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			ItemStack stack = stack(o.item());
			g.item(stack, lx + 2, ry + 1);
			boolean today = o.price() >= 0;
			String right = today ? Component.translatable("screen.ak_trade_expansion.staff.orders.today", CoinItem.formatCopper(o.price())).getString()
					: Component.translatable("screen.ak_trade_expansion.staff.orders.estimate", CoinItem.formatCopper(o.estimate())).getString();
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, today ? COLOR_GREEN : COLOR_GRAY);
			screen.fit(g, stack.getHoverName().getString(), lx + 20, ry + 5, listW - 34 - rw, today ? 0xFF55FFFF : COLOR_WHITE, true);
			if (over && mouseX < lx + 18) g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
			else if (over) {
				List<Component> tip = new ArrayList<>();
				tip.add(stack.getHoverName());
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.estimate.tooltip", CoinItem.formatCopper(o.estimate()))
						.withStyle(ChatFormatting.GRAY));
				if (today) tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.today.now", CoinItem.formatCopper(o.price())).withColor(COLOR_GREEN));
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	/** Guilds that shares may be ordered of and that the clerk has no order of this side for: when selling, those held first. */
	List<StocksS2C.Row> pickableShares() {
		StaffS2C.View v = orderView();
		StocksS2C stocks = screen.stocks();
		if (v == null || stocks == null) return List.of();
		List<StocksS2C.Row> list = new ArrayList<>();
		for (StocksS2C.Row row : stocks.rows()) {
			if (row.known() && v.shareOrders().stream().noneMatch(o -> o.sell() == shareSell && o.guild().equals(row.guild()))) list.add(row);
		}
		if (shareSell) list.sort(java.util.Comparator.comparing((StocksS2C.Row r) -> r.shares() <= 0));
		return list;
	}

	private void extractShareOrder(GuiGraphicsExtractor g, Font font, StaffS2C.ShareOrderView o, int lx, int ry, int listW, boolean over, int mouseX, int mouseY) {
		if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
		g.item(new ItemStack(Items.PAPER), lx + 2, ry + 1);
		String limit = CoinItem.formatCopper(o.limit());
		String right = Component.translatable("screen.ak_trade_expansion.staff.shares.now", CoinItem.formatCopper(o.price())).getString() + "  "
				+ Component.translatable(o.sell() ? "screen.ak_trade_expansion.staff.shares.row.sell" : "screen.ak_trade_expansion.staff.shares.row.buy", o.remaining(), limit).getString();
		int rw = font.width(right);
		g.text(font, right, lx + listW - 9 - rw, ry + 5, o.met() ? COLOR_GREEN : COLOR_GOLD);
		Component name = guildName(o.guild());
		screen.fit(g, name.getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_WHITE, true);
		if (!over) return;
		List<Component> tip = new ArrayList<>();
		tip.add(name);
		tip.add(Component.translatable(o.sell() ? "screen.ak_trade_expansion.staff.shares.row.sell.tooltip" : "screen.ak_trade_expansion.staff.shares.row.buy.tooltip",
				o.remaining(), limit).withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable("screen.ak_trade_expansion.staff.shares.held", CoinItem.formatCopper(o.price()), o.held()).withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.edit").withStyle(ChatFormatting.GRAY));
		g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
	}

	void extractShareGuilds(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		if (screen.stocks() == null) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), lx + 4, ly + 4, COLOR_WHITE);
			return;
		}
		List<StocksS2C.Row> list = pickableShares();
		if (list.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.shares.no_guilds"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		for (int row = 0; row < rows && scroll + row < list.size(); row++) {
			StocksS2C.Row r = list.get(scroll + row);
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			g.item(new ItemStack(Items.PAPER), lx + 2, ry + 1);
			String right = Component.translatable("screen.ak_trade_expansion.staff.shares.pick.row", CoinItem.formatCopper(r.price()), r.shares()).getString();
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, r.shares() > 0 ? COLOR_GREEN : COLOR_GOLD);
			screen.fit(g, guildName(r.guild()).getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_WHITE, true);
			if (over) {
				List<Component> tip = new ArrayList<>();
				tip.add(guildName(r.guild()));
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.shares.held", CoinItem.formatCopper(r.price()), r.shares()).withStyle(ChatFormatting.GRAY));
				tip.add(averageCost(r));
				tip.removeIf(java.util.Objects::isNull);
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	/** What the shares held cost each (the fee included), or {@code null} without any. */
	private static Component averageCost(StocksS2C.Row r) {
		if (r == null || r.shares() <= 0) return null;
		return Component.translatable("screen.ak_trade_expansion.staff.shares.cost", CoinItem.formatCopper(Math.round(r.cost() / (double) r.shares())))
				.withStyle(ChatFormatting.GRAY);
	}

	/** The share order setup page: what the clerk will do, today's price, and the money at the price waited for. */
	List<Component> shareSummary() {
		List<Component> lines = new ArrayList<>();
		StocksS2C stocks = screen.stocks();
		StocksS2C.Row row = stocks == null ? null : stocks.rows().stream().filter(r -> r.guild().equals(tab.goods)).findFirst().orElse(null);
		String name = guildName(tab.goods).getString();
		if (tab.quantity <= 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.cancel", name).withColor(COLOR_GOLD));
			return lines;
		}
		String limit = CoinItem.formatCopper(tab.buyLimit);
		lines.add(Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.summary.sell" : "screen.ak_trade_expansion.staff.shares.summary.buy",
				name, limit, tab.quantity).withColor(COLOR_GOLD));
		if (row != null) {
			boolean met = shareSell ? row.price() >= tab.buyLimit : row.price() <= tab.buyLimit;
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.shares.held", CoinItem.formatCopper(row.price()), row.shares()));
			if (met && (!shareSell || row.shares() > 0)) {
				lines.add(Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.summary.sell_now" : "screen.ak_trade_expansion.staff.shares.summary.buy_now")
						.withColor(COLOR_GREEN));
			}
			if (shareSell && row.shares() < tab.quantity) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.shares.summary.few", row.shares()).withColor(COLOR_ORANGE));
			}
			if (!shareSell && row.shares() + tab.quantity > stocks.maxShares()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.shares.summary.limit", stocks.maxShares()).withColor(COLOR_ORANGE));
			}
			if (shareSell && row.shares() > 0) lines.add(averageCost(row));
		}
		if (stocks != null) {
			long amount = tab.buyLimit * tab.quantity;
			long fee = StockMath.fee(amount, stocks.fee());
			long pay = StaffMath.commission(amount, tab.data.info().shareCommission());
			lines.add(Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.summary.proceeds" : "screen.ak_trade_expansion.staff.shares.summary.price",
					tab.quantity, limit, CoinItem.formatCopper(fee), CoinItem.formatCopper(pay), CoinItem.formatCopper(shareSell ? Math.max(0, amount - fee - pay) : amount + fee + pay)));
		}
		lines.add(Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.summary.sell_note" : "screen.ak_trade_expansion.staff.shares.summary.buy_note")
				.withStyle(ChatFormatting.GRAY));
		return lines;
	}

	/** The right panel of the orders pages: its orders out of how many, its purse, and what orders do. */
	void extractOrderPanel(GuiGraphicsExtractor g, Font font, int px, int y) {
		StaffS2C.View v = orderView();
		if (v == null) return;
		boolean shares = tab.data.info().shareOrders() > 0; // Y-6
		screen.fit(g, (shares ? Component.translatable("screen.ak_trade_expansion.staff.orders.title.shares", v.orders().size(), tab.data.info().clerkOrders(),
				v.shareOrders().size(), tab.data.info().shareOrders())
				: Component.translatable("screen.ak_trade_expansion.staff.orders.title", v.orders().size(), tab.data.info().clerkOrders())).getString(),
				px, y + 36, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.staff.purse", CoinItem.formatCopper(v.purse())).getString(), px, y + 46, PANEL_W,
				COLOR_TEXT, false);
		Component text = tab.mode == StaffTab.Mode.PICK_SHARE
				? Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.pick.sell" : "screen.ak_trade_expansion.staff.shares.pick.buy")
				: tab.mode == StaffTab.Mode.PICK_ORDER ? Component.translatable("screen.ak_trade_expansion.staff.orders.pick")
				: shares ? Component.translatable("screen.ak_trade_expansion.staff.orders.hint.shares", percent(v.commission()), percent(tab.data.info().shareCommission()))
				: Component.translatable("screen.ak_trade_expansion.staff.orders.hint", percent(v.commission()));
		// Up to the back button (y + 137).
		wrapped(g, font, text, px, y + 58, PANEL_W, 77, COLOR_DARK);
	}

	/** The order setup page: what the clerk will do, today's price and the guide price. */
	List<Component> orderSummary() {
		List<Component> lines = new ArrayList<>();
		StaffS2C.OrderGood good = orderGood(tab.goods);
		ItemStack stack = good != null ? stack(good.item()) : orderItem();
		Component item = stack.getHoverName();
		if (tab.quantity <= 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.cancel", item).withColor(COLOR_GOLD));
			return lines;
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary", item, CoinItem.formatCopper(tab.buyLimit), tab.quantity).withColor(COLOR_GOLD));
		if (good != null && good.price() >= 0) {
			boolean cheap = good.price() <= tab.buyLimit;
			lines.add(Component.translatable(cheap ? "screen.ak_trade_expansion.staff.order.summary.today" : "screen.ak_trade_expansion.staff.order.summary.today_dear",
					CoinItem.formatCopper(good.price())).withColor(cheap ? COLOR_GREEN : COLOR_ORANGE));
		}
		if (good != null) lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.estimate", CoinItem.formatCopper(good.estimate())));
		StaffS2C.View clerk = orderView(); // AF-9: its own share (less for a skilled one)
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.pay", percent(clerk != null ? clerk.commission() : tab.data.info().clerkCommission())));
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.take").withStyle(ChatFormatting.GRAY));
		return lines;
	}

	/** The icon of the good of the order being changed (from the clerk's orders, before the goods list arrives). */
	private ItemStack orderItem() {
		StaffS2C.View v = orderView();
		if (v != null) for (StaffS2C.OrderView o : v.orders()) if (o.goods().equals(tab.goods)) return stack(o.item());
		return ItemStack.EMPTY;
	}
}
