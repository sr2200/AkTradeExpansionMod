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
	/** Widest the panel gets; a narrow screen (854x480 at GUI 4 is 213 wide) makes it narrower. */
	private static final int MAX_PANEL_W = 280;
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
	private int panelW = MAX_PANEL_W;
	/** Destination rows shown at once: MAX_ROWS, fewer when the screen is too low for them (51-6). */
	private int shown = MAX_ROWS;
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
		return Math.max(1, Math.min(shown, data.destinations().size()));
	}

	private int maxScroll() {
		return Math.max(0, data.destinations().size() - shown);
	}

	private boolean useCard() {
		return payByCard && data.card();
	}

	@Override
	protected void init() {
		panelW = Math.min(MAX_PANEL_W, width - 8);
		shown = Math.clamp((height - 8 - HEADER_H - FOOTER_H) / ROW_H, 1, MAX_ROWS);
		scroll = Math.min(scroll, maxScroll());
		panelH = HEADER_H + rows() * ROW_H + FOOTER_H;
		left = (width - panelW) / 2;
		top = Math.max(4, (height - panelH) / 2);
		rideButtons.clear();
		List<CoachS2C.Destination> list = data.destinations();
		for (int i = 0; i < Math.min(shown, list.size() - scroll); i++) {
			CoachS2C.Destination d = list.get(scroll + i);
			Button b = addRenderableWidget(FittedButton.create(Component.translatable("screen.ak_trade_expansion.coach.ride"),
					btn -> ride(d), left + panelW - RIDE_W - 6, rowY(i) + 3, RIDE_W, 18));
			b.active = !data.crate() && data.cooldown() <= 0;
			rideButtons.add(b);
		}
		int by = top + panelH - FOOTER_H + 6;
		if (data.card()) {
			addRenderableWidget(FittedButton.create(Component.translatable(payByCard ? "screen.ak_trade_expansion.pay.card" : "screen.ak_trade_expansion.pay.cash"),
					b -> {
						payByCard = !payByCard;
						rebuildWidgets();
					}, left + 6, by, Math.min(110, panelW - 134), 16));
		}
		// C-9 (v2.27): laying a railway from this station
		addRenderableWidget(FittedButton.create(Component.translatable("screen.ak_trade_expansion.railwork.button"),
				b -> ClientPlayNetworking.send(new com.akf.tradeexpansion.network.RailWorkC2S(com.akf.tradeexpansion.network.RailWorkC2S.Action.OPEN, 0, com.akf.tradeexpansion.railway.RailClearing.Allowed.NONE)),
				left + panelW - 124, by, 66, 16));
		addRenderableWidget(FittedButton.create(Component.translatable("gui.done"), b -> onClose(), left + panelW - 54, by, 48, 16));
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
		g.fill(left - 2, top - 2, left + panelW + 2, top + panelH + 2, COLOR_EDGE);
		g.fill(left, top, left + panelW, top + panelH, COLOR_PAGE);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		int x = left + 6;
		int w = panelW - 12;
		int titleW = w;
		if (maxScroll() > 0) { // which rows are shown, at the right of the title row (the footer has no room on a narrow screen)
			String more = (scroll + 1) + "-" + Math.min(data.destinations().size(), scroll + shown) + " / " + data.destinations().size();
			g.text(font, more, x + w - font.width(more), top + 6, COLOR_MUTED, false);
			titleW = w - font.width(more) - 6;
		}
		fitText(g, Component.translatable("screen.ak_trade_expansion.coach.header", data.marketName()).getString(), x, top + 6, titleW, COLOR_TITLE);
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
		for (int i = 0; i < Math.min(shown, list.size() - scroll); i++) {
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
	}

	private void fitText(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color) {
		fitText(font, g, text, x, y, maxWidth, color);
	}

	/** One line, shrunk (then cut) to {@code maxWidth}. */
	static void fitText(net.minecraft.client.gui.Font font, GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color) {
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
