package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.staff.Employee;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.akf.tradeexpansion.client.StaffLabels.*;

/**
 * The lists to choose from when hiring (or changing) an employee: goods with their recommendations, a carrier's
 * destinations and an explorer's sites. Split out of {@link StaffTab}, which handles the clicks.
 */
final class StaffPickLists {
	private final MarketScreen screen;
	private final StaffTab tab;

	StaffPickLists(MarketScreen screen, StaffTab tab) {
		this.screen = screen;
		this.tab = tab;
	}

	void extractGoodsHeader(GuiGraphicsExtractor g, Font font, int px, int y) {
		GoodView view = tab.goodView(tab.goods);
		if (view == null) return;
		ItemStack stack = view.displayStack();
		g.item(stack, px, y + 36);
		screen.fit(g, stack.getHoverName().getString(), px + 18, y + 40, PANEL_W - 18, COLOR_TEXT, false);
	}

	void extractGoodsList(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		List<GoodView> list = tab.pickableGoods();
		if (list.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.no_goods"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		int extra = tab.autoRows();
		for (int row = 0; row < rows && scroll + row < list.size() + extra; row++) {
			int ry = ly + row * ROW_H;
			if (scroll + row < extra) {
				extractAutoRow(g, font, lx, ry, listW, mouseX, mouseY);
				continue;
			}
			GoodView view = list.get(scroll + row - extra);
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			ItemStack stack = view.displayStack();
			g.item(stack, lx + 2, ry + 1);
			String right;
			int color = COLOR_GOLD;
			List<Component> tip = new ArrayList<>();
			if (tab.hiringCarrier) {
				StaffS2C.CarrierHint h = tab.carrierHint(view.goods());
				if (h == null) {
					right = tab.carrierHints == null ? "…" : Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
					color = COLOR_GRAY;
				} else if (h.units() > 0 && h.profit() > 0) {
					right = Component.translatable("screen.ak_trade_expansion.staff.hint.profit", CoinItem.formatCopper(h.profit())).getString();
					color = COLOR_GREEN;
					tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.carrier", h.destinationName(), h.units() * view.unit(),
							CoinItem.formatCopper(h.profit())));
				} else {
					right = Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
					color = COLOR_GRAY;
					tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.carrier.none"));
				}
			} else {
				StaffS2C.ClerkHint h = tab.clerkHint(view.goods());
				int held = tab.heldUnits(view.goods()) * view.unit();
				right = h == null ? Component.translatable("screen.ak_trade_expansion.staff.price.sell_held", CoinItem.formatCopper(tab.sellPriceHere(view)), held).getString()
						: Component.translatable("screen.ak_trade_expansion.staff.hint.clerk.row", CoinItem.formatCopper(h.revenue()), held).getString();
				color = held > 0 ? COLOR_GOLD : COLOR_GRAY;
				if (h != null) {
					tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.clerk", CoinItem.formatCopper(h.limit()), h.items(),
							CoinItem.formatCopper(h.revenue())));
				}
			}
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, color);
			screen.fit(g, stack.getHoverName().getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_WHITE, true);
			if (over && mouseX < lx + 18) g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
			else if (over && !tip.isEmpty()) {
				tip.addFirst(stack.getHoverName());
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	/** v0.48.1: the おまかせ row of a carrier's goods list (chest icon, the best expected profit of all goods together). */
	private void extractAutoRow(GuiGraphicsExtractor g, Font font, int lx, int ry, int listW, int mouseX, int mouseY) {
		boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
		g.fill(lx, ry, lx + listW, ry + ROW_H, over ? COLOR_HOVER : 0xFF7A8A6A);
		g.item(new ItemStack(net.minecraft.world.item.Items.CHEST), lx + 2, ry + 1);
		StaffS2C.CarrierHint h = tab.carrierHint(Employee.AUTO);
		String right;
		int color;
		if (h == null) {
			right = tab.carrierHints == null ? "…" : Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
			color = COLOR_GRAY;
		} else if (h.profit() > 0) {
			right = Component.translatable("screen.ak_trade_expansion.staff.hint.profit", CoinItem.formatCopper(h.profit())).getString();
			color = COLOR_GREEN;
		} else {
			right = Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
			color = COLOR_GRAY;
		}
		int rw = font.width(right);
		g.text(font, right, lx + listW - 9 - rw, ry + 5, color);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.staff.auto.row").getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_GOLD, true);
		if (over) {
			List<Component> tip = new ArrayList<>();
			tip.add(Component.translatable("screen.ak_trade_expansion.staff.auto.row"));
			tip.add(Component.translatable("screen.ak_trade_expansion.staff.auto.tooltip").withStyle(ChatFormatting.GRAY));
			if (h != null && h.profit() > 0) {
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.auto", h.destinationName(), h.units(), CoinItem.formatCopper(h.profit()))
						.withColor(COLOR_GREEN));
			} else if (h != null) {
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.carrier.none").withStyle(ChatFormatting.GRAY));
			}
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
		}
	}

	void extractDestinations(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		if (tab.destinations == null || !tab.goodsMatch()) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), lx + 4, ly + 4, COLOR_WHITE);
			return;
		}
		List<StaffS2C.Destination> sorted = tab.sortedDestinations();
		if (sorted.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.no_destinations", (long) tab.data.info().maxDistance()),
					lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		GoodView here = tab.goodView(tab.goods);
		int unit = unit(here);
		for (int row = 0; row < rows && scroll + row < sorted.size(); row++) {
			StaffS2C.Destination d = sorted.get(scroll + row);
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			String price;
			int color;
			if (d.sellPrice() < 0) {
				price = Component.translatable("screen.ak_trade_expansion.not_buying").getString();
				color = COLOR_RED;
			} else if (StaffTab.totalProfit(d) > 0) {
				price = Component.translatable("screen.ak_trade_expansion.staff.hint.profit", CoinItem.formatCopper(StaffTab.totalProfit(d))).getString();
				color = COLOR_GREEN;
			} else {
				price = Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
				color = COLOR_GRAY;
			}
			int pw = font.width(price);
			g.text(font, price, lx + listW - 9 - pw, ry + 5, color);
			String where = StaffTab.roam(d) ? "" : Directions.of(d.dx(), d.dz()) + " " + d.distance() + "m";
			int ww = font.width(where);
			g.text(font, where, lx + listW - 15 - pw - ww, ry + 5, COLOR_GRAY);
			screen.fit(g, d.name().getString(), lx + 4, ry + 5, listW - 24 - pw - ww, COLOR_WHITE, true);
			if (over) {
				List<Component> lines = new ArrayList<>();
				lines.add(d.name());
				if (StaffTab.roam(d)) lines.add(Component.translatable("screen.ak_trade_expansion.staff.roam.tooltip", tab.data.info().roamChoices()).withStyle(ChatFormatting.GRAY));
				if (tab.auto()) {
					lines.add(StaffSummary.autoLine(d));
				} else {
					lines.add(Component.translatable("screen.ak_trade_expansion.staff.destination.tooltip", CoinItem.formatCopper(Math.max(0, d.buyPrice())),
							d.sellPrice() < 0 ? Component.translatable("screen.ak_trade_expansion.not_buying").getString() : CoinItem.formatCopper(d.sellPrice()))
							.withStyle(ChatFormatting.GRAY));
					lines.add(StaffSummary.recommendLine(d, unit));
					d.outlook().ifPresent(o -> lines.addAll(StaffSummary.outlookLines(o))); // v0.79 school
				}
				Component back = StaffSummary.returnLine(d);
				if (back != null) lines.add(back);
				lines.add(tab.summary.travelLine(d.distance(), d.travelMultiplier(), d.accidentMultiplier()).withStyle(ChatFormatting.GRAY));
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, lines), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	/** The sites an explorer may go to: name, days and chance of success. */
	void extractSites(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		List<StaffS2C.Site> sites = tab.data.sites();
		if (sites.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.no_sites"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		StaffS2C.View old = tab.changedView();
		for (int row = 0; row < rows && scroll + row < sites.size(); row++) {
			StaffS2C.Site s = sites.get(scroll + row);
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			boolean current = old != null && s.site().equals(old.goods());
			if (current) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_SELECTED);
			else if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			g.item(stack(s.icon()), lx + 2, ry + 1);
			double success = StaffSummary.successOf(s, old);
			String right = (s.reachable() ? Component.translatable("screen.ak_trade_expansion.staff.site.row", days(s.days()), percent(success))
					: Component.translatable(s.distance() == StaffS2C.Site.SEARCHING ? "screen.ak_trade_expansion.staff.site.searching" : "screen.ak_trade_expansion.staff.site.not_near")).getString(); // v1.68
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, !s.reachable() ? COLOR_GRAY : success >= 0.75 ? COLOR_GREEN : success >= 0.6 ? COLOR_GOLD : COLOR_ORANGE);
			screen.fit(g, siteName(s.site()).getString(), lx + 20, ry + 5, listW - 34 - rw, s.reachable() ? COLOR_WHITE : COLOR_GRAY, true);
			if (over) {
				List<Component> tip = new ArrayList<>();
				tip.add(siteName(s.site()));
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.site.tooltip", days(s.days()), percent(success), s.rolls(),
						CoinItem.formatCopper(s.fee()), s.provisions()).withStyle(ChatFormatting.GRAY));
				if (s.distance() >= 0) tip.add(Component.translatable(StaffSummary.distanceKey(s), String.format("%,d", s.distance())).withStyle(ChatFormatting.GRAY)); // v1.68
				else if (!s.reachable()) {
					tip.add(Component.translatable(s.distance() == StaffS2C.Site.SEARCHING ? "screen.ak_trade_expansion.staff.site.searching.tooltip" : "screen.ak_trade_expansion.staff.site.not_near.tooltip")
							.withStyle(ChatFormatting.RED));
				}
				if (s.minutesLeft() > 0) tip.add(StaffSummary.worldEnds(s).withStyle(ChatFormatting.YELLOW)); // AB-26 (v1.76)
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}
}
