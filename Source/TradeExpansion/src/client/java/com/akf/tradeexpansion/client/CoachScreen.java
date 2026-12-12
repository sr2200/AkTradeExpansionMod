package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.CoachRideC2S;
import com.akf.tradeexpansion.network.CoachS2C;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The coach (design C-8): the markets the coach from this station goes to, with the distance, the kind of route and the
 * fare, and a button to ride. The server ({@link com.akf.tradeexpansion.freight.CoachService}) checks everything again
 * when the player rides; the screen closes when the player has arrived.
 */
public class CoachScreen extends Screen {
	private static final int COLOR_PAGE = 0xFF2B2B2B;
	private static final int COLOR_EDGE = 0xFF6B4423;
	private static final int COLOR_LINE = 0xFF505050;
	private static final int COLOR_TEXT = 0xFFFFFFFF;
	private static final int COLOR_MUTED = 0xFFA0A0A0;
	private static final int COLOR_TITLE = 0xFFFFD700;
	private static final int COLOR_RAIL = 0xFF80C8FF;
	private static final int COLOR_WARN = 0xFFFF7060;
	private static final int PANEL_W = 280;
	private static final int ROW_H = 24;
	private static final int MAX_ROWS = 6;
	private static final int HEADER_H = 40;
	private static final int FOOTER_H = 28;
	private static final int RIDE_W = 44;
	private static final float MIN_TEXT_SCALE = 0.6f;

	private CoachS2C data;
	private int scroll;
	private boolean payByCard = true;
	private Component status;
	private int left;
	private int top;
	private int panelH;
	private final List<Button> rideButtons = new ArrayList<>();

	public CoachScreen(CoachS2C data) {
		super(Component.translatable("screen.ak_trade_expansion.coach.title"));
		this.data = data;
	}

	/** A fresh view from the server (after a ride was refused, or prices changed). */
	public void update(CoachS2C fresh) {
		this.data = fresh;
		status = fresh.result() == TradeResult.SUCCESS ? null : Component.translatable(fresh.result().translationKey());
		scroll = Math.min(scroll, maxScroll());
		rebuildWidgets();
	}

	private int rows() {
		return Math.max(1, Math.min(MAX_ROWS, data.destinations().size()));
	}

	private int maxScroll() {
		return Math.max(0, data.destinations().size() - MAX_ROWS);
	}

	private boolean useCard() {
		return payByCard && data.card();
	}

	@Override
	protected void init() {
		panelH = HEADER_H + rows() * ROW_H + FOOTER_H;
		left = (width - PANEL_W) / 2;
		top = Math.max(4, (height - panelH) / 2);
		rideButtons.clear();
		List<CoachS2C.Destination> list = data.destinations();
		for (int i = 0; i < Math.min(MAX_ROWS, list.size() - scroll); i++) {
			CoachS2C.Destination d = list.get(scroll + i);
			Button b = addRenderableWidget(FittedButton.create(Component.translatable("screen.ak_trade_expansion.coach.ride"),
					btn -> ride(d), left + PANEL_W - RIDE_W - 6, rowY(i) + 3, RIDE_W, 18));
			b.active = !data.crate() && data.cooldown() <= 0;
			rideButtons.add(b);
		}
		int by = top + panelH - FOOTER_H + 6;
		if (data.card()) {
			addRenderableWidget(FittedButton.create(Component.translatable(payByCard ? "screen.ak_trade_expansion.pay.card" : "screen.ak_trade_expansion.pay.cash"),
					b -> {
						payByCard = !payByCard;
						rebuildWidgets();
					}, left + 6, by, 110, 16));
		}
		addRenderableWidget(FittedButton.create(Component.translatable("gui.done"), b -> onClose(), left + PANEL_W - 76, by, 70, 16));
	}

	private int rowY(int i) {
		return top + HEADER_H + i * ROW_H;
	}

	private void ride(CoachS2C.Destination d) {
		status = null;
		ClientPlayNetworking.send(new CoachRideC2S(d.id(), d.fare(), useCard()));
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int before = scroll;
		scroll = Math.clamp(scroll - (int) Math.signum(scrollY), 0, maxScroll());
		if (scroll != before) rebuildWidgets();
		return true;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		super.extractBackground(g);
		g.fill(left - 2, top - 2, left + PANEL_W + 2, top + panelH + 2, COLOR_EDGE);
		g.fill(left, top, left + PANEL_W, top + panelH, COLOR_PAGE);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		int x = left + 6;
		int w = PANEL_W - 12;
		fitText(g, Component.translatable("screen.ak_trade_expansion.coach.header", data.marketName()).getString(), x, top + 6, w, COLOR_TITLE);
		Component info;
		int infoColor = COLOR_MUTED;
		if (status != null) {
			info = status;
			infoColor = COLOR_WARN;
		} else if (data.crate()) {
			info = Component.translatable("screen.ak_trade_expansion.coach.crate");
			infoColor = COLOR_WARN;
		} else if (data.cooldown() > 0) {
			info = Component.translatable("screen.ak_trade_expansion.coach.cooldown", data.cooldown());
			infoColor = COLOR_WARN;
		} else if (data.cargoFare() > 0) {
			info = Component.translatable("screen.ak_trade_expansion.coach.cargo", CoinItem.formatCopper(data.cargoValue()),
					CoinItem.formatCopper(data.cargoFare()));
		} else {
			info = Component.translatable("screen.ak_trade_expansion.coach.hint");
		}
		fitText(g, info.getString(), x, top + 20, w, infoColor);
		g.fill(x, top + HEADER_H - 3, x + w, top + HEADER_H - 2, COLOR_LINE);

		List<CoachS2C.Destination> list = data.destinations();
		if (list.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.coach.none"), x, rowY(0) + 2, w, COLOR_MUTED, false);
			return;
		}
		int textW = w - RIDE_W - 6;
		for (int i = 0; i < Math.min(MAX_ROWS, list.size() - scroll); i++) {
			CoachS2C.Destination d = list.get(scroll + i);
			int y = rowY(i);
			String fare = CoinItem.formatCopper(d.fare());
			int fw = font.width(fare);
			g.text(font, fare, x + textW - fw, y + 3, COLOR_TITLE, false);
			fitText(g, d.name().getString(), x, y + 3, textW - fw - 6, COLOR_TEXT);
			String where = Component.translatable(d.rail() ? "screen.ak_trade_expansion.coach.where_rail" : "screen.ak_trade_expansion.coach.where_road",
					Directions.of(d.dx(), d.dz()), d.distance()).getString();
			fitText(g, where, x, y + 13, textW, d.rail() ? COLOR_RAIL : COLOR_MUTED);
		}
		if (maxScroll() > 0) {
			String more = (scroll + 1) + "-" + Math.min(list.size(), scroll + MAX_ROWS) + " / " + list.size();
			g.text(font, more, left + PANEL_W / 2 - font.width(more) / 2, top + panelH - FOOTER_H + 10, COLOR_MUTED, false);
		}
	}

	private void fitText(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color) {
		int width = font.width(text);
		if (width <= maxWidth) {
			g.text(font, text, x, y, color, false);
			return;
		}
		float scale = Math.max(MIN_TEXT_SCALE, maxWidth / (float) width);
		String shown = text;
		if (width * scale > maxWidth) {
			int room = (int) (maxWidth / scale) - font.width("…");
			shown = font.plainSubstrByWidth(text, Math.max(0, room)) + "…";
		}
		g.pose().pushMatrix();
		g.pose().translate(x, y + font.lineHeight * (1 - scale) / 2);
		g.pose().scale(scale, scale);
		g.text(font, shown, 0, 0, color, false);
		g.pose().popMatrix();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
