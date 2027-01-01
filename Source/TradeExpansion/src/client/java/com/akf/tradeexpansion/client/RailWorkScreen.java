package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.network.RailWorkC2S;
import com.akf.tradeexpansion.network.RailWorkS2C;
import com.akf.tradeexpansion.railway.RailClearing;
import com.akf.tradeexpansion.railway.RailWorks;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * C-9 (v2.27): laying a railway from a station: the markets with a station and about what a railway there takes, or how
 * the player's railway is getting on. The server ({@link com.akf.tradeexpansion.railway.RailBuilder}) checks everything.
 */
public class RailWorkScreen extends Screen {
	private static final String KEY = "screen.ak_trade_expansion.railwork.";
	private static final int COLOR_PAGE = 0xFF2B2B2B;
	private static final int COLOR_EDGE = 0xFF6B4423;
	private static final int COLOR_LINE = 0xFF505050;
	private static final int COLOR_TEXT = 0xFFFFFFFF;
	private static final int COLOR_MUTED = 0xFFA0A0A0;
	private static final int COLOR_TITLE = 0xFFFFD700;
	private static final int COLOR_RAIL = 0xFF80C8FF;
	private static final int COLOR_WARN = 0xFFFF7060;
	private static final int COLOR_NOTICE = 0xFFFFE080;
	private static final int MAX_PANEL_W = 300;
	private static final int ROW_H = 24;
	private static final int MAX_ROWS = 5;
	private static final int HEADER_H = 54;
	private static final int FOOTER_H = 44;
	private static final int TOGGLE_H = 18;
	private static final int LAY_W = 40;
	private static final int REFRESH = 40;

	private RailWorkS2C data;
	private int scroll;
	private int left;
	private int top;
	private int panelW;
	private int panelH;
	private int shown = MAX_ROWS;
	private int ticks;
	/** What the railway may clear, as chosen here: for a new one, or to go on with. */
	private RailClearing.Allowed allowed;

	public RailWorkScreen(RailWorkS2C data) {
		super(Component.translatable(KEY + "title"));
		this.data = data;
		allowed = data.work().map(RailWorkS2C.Progress::allowed).orElse(RailClearing.Allowed.NONE);
	}

	public void update(RailWorkS2C fresh) {
		// a refresh has nothing to say: keep the last answer
		data = fresh.notice().getString().isEmpty() && fresh.work().isPresent() == data.work().isPresent()
				? new RailWorkS2C(false, fresh.marketName(), fresh.destinations(), fresh.rails(), fresh.powered(), fresh.torches(), fresh.blocks(), fresh.stakes(), fresh.work(), data.notice())
				: fresh;
		// while the work goes on, what it was started with; where it is stuck, the choice made here stays
		fresh.work().filter(w -> !w.state().stuck()).ifPresent(w -> allowed = w.allowed());
		rebuildWidgets();
	}

	private int maxScroll() {
		return Math.max(0, data.destinations().size() - shown);
	}

	private void send(RailWorkC2S.Action action, long destination) {
		ClientPlayNetworking.send(new RailWorkC2S(action, destination, allowed));
	}

	@Override
	protected void init() {
		panelW = Math.min(MAX_PANEL_W, width - 8);
		shown = Math.clamp((height - 8 - HEADER_H - FOOTER_H) / ROW_H, 1, MAX_ROWS);
		scroll = Math.min(scroll, maxScroll());
		int rows = data.work().isPresent() || data.destinations().isEmpty() ? Math.min(shown, 3) : Math.min(shown, data.destinations().size());
		panelH = HEADER_H + rows * ROW_H + FOOTER_H;
		left = (width - panelW) / 2;
		top = Math.max(4, (height - panelH) / 2);
		int by = top + panelH - FOOTER_H + 5 + TOGGLE_H;
		boolean choose = data.work().isPresent() ? data.work().get().state().stuck() : !data.destinations().isEmpty();
		if (choose || data.work().isPresent()) {
			int w = (panelW - 16) / 2;
			toggle("trees", allowed.trees(), () -> allowed = new RailClearing.Allowed(!allowed.trees(), allowed.torches()), left + 6, by - TOGGLE_H, w, choose);
			toggle("torches", allowed.torches(), () -> allowed = new RailClearing.Allowed(allowed.trees(), !allowed.torches()), left + 10 + w, by - TOGGLE_H, w, choose);
		}
		if (data.work().isPresent()) {
			RailWorks.State state = data.work().get().state();
			if (state.stuck()) {
				addRenderableWidget(FittedButton.create(Component.translatable(KEY + "resume"), b -> send(RailWorkC2S.Action.RESUME, 0), left + 6, by, 60, 16));
			}
			addRenderableWidget(FittedButton.create(Component.translatable(KEY + "stop"), b -> send(RailWorkC2S.Action.STOP, 0), left + 70, by, 60, 16));
		} else {
			List<RailWorkS2C.Destination> list = data.destinations();
			for (int i = 0; i < Math.min(shown, list.size() - scroll); i++) {
				RailWorkS2C.Destination d = list.get(scroll + i);
				Button b = addRenderableWidget(FittedButton.create(Component.translatable(KEY + "lay"), btn -> send(RailWorkC2S.Action.START, d.id()),
						left + panelW - LAY_W - 6, rowY(i) + 3, LAY_W, 18));
				b.active = data.rails() > 0;
			}
		}
		addRenderableWidget(FittedButton.create(Component.translatable("gui.done"), b -> onClose(), left + panelW - 60, by, 54, 16));
	}

	private void toggle(String key, boolean on, Runnable change, int x, int y, int w, boolean active) {
		Button b = addRenderableWidget(FittedButton.create(Component.translatable(KEY + key, CommonComponents.optionStatus(on)), btn -> {
			change.run();
			rebuildWidgets();
		}, x, y, w, 16));
		b.setTooltip(Tooltip.create(Component.translatable(KEY + key + ".tooltip")));
		b.active = active;
	}

	private int rowY(int i) {
		return top + HEADER_H + i * ROW_H;
	}

	@Override
	public void tick() {
		if (++ticks % REFRESH == 0) send(RailWorkC2S.Action.REFRESH, 0);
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
		if (data.work().isEmpty() && maxScroll() > 0) {
			String more = (scroll + 1) + "-" + Math.min(data.destinations().size(), scroll + shown) + " / " + data.destinations().size();
			g.text(font, more, x + w - font.width(more), top + 6, COLOR_MUTED, false);
			titleW = w - font.width(more) - 6;
		}
		line(g, Component.translatable(KEY + "header", data.marketName()), x, top + 6, titleW, COLOR_TITLE);
		line(g, data.rails() < 0 ? Component.translatable(KEY + "no_chest") : Component.translatable(KEY + "chest", data.rails(), data.powered(), data.torches(), data.blocks()),
				x, top + 19, w, data.rails() > 0 ? COLOR_TEXT : COLOR_WARN);
		boolean said = !data.notice().getString().isEmpty();
		line(g, said ? data.notice() : Component.translatable(KEY + "stakes", data.stakes()), x, top + 32, w, said ? COLOR_NOTICE : COLOR_MUTED);
		g.fill(x, top + HEADER_H - 6, x + w, top + HEADER_H - 5, COLOR_LINE);
		if (data.work().isPresent()) {
			work(g, data.work().get(), x, w);
			return;
		}
		List<RailWorkS2C.Destination> list = data.destinations();
		if (list.isEmpty()) {
			wrap(g, Component.translatable(KEY + "none"), x, rowY(0), w, COLOR_MUTED);
			return;
		}
		int textW = w - LAY_W - 6;
		for (int i = 0; i < Math.min(shown, list.size() - scroll); i++) {
			RailWorkS2C.Destination d = list.get(scroll + i);
			line(g, d.name(), x, rowY(i) + 3, textW, COLOR_TEXT);
			line(g, Component.translatable(KEY + "where", Directions.of(d.dx(), d.dz()), d.distance(), d.rails(), d.boosters()), x, rowY(i) + 13, textW, COLOR_RAIL);
		}
	}

	private void work(GuiGraphicsExtractor g, RailWorkS2C.Progress p, int x, int w) {
		int y = rowY(0);
		line(g, Component.translatable(KEY + "to", p.destination(), p.laid(), p.total()), x, y, w, COLOR_TEXT);
		g.fill(x, y + 11, x + w, y + 15, COLOR_LINE);
		g.fill(x, y + 11, x + (int) (w * Math.min(1.0, p.laid() / (double) Math.max(1, p.total()))), y + 15, COLOR_RAIL);
		String at = p.at().getX() + ", " + p.at().getY() + ", " + p.at().getZ();
		boolean working = p.state() == RailWorks.State.WORKING || p.state() == RailWorks.State.SEARCHING;
		wrap(g, Component.translatable(KEY + "state." + p.state().name().toLowerCase(java.util.Locale.ROOT), at), x, y + 19, w, working ? COLOR_MUTED : COLOR_WARN);
	}

	private void line(GuiGraphicsExtractor g, Component text, int x, int y, int w, int color) {
		CoachScreen.fitText(font, g, text.getString(), x, y, w, color);
	}

	/** As many lines as fit above the buttons; smaller when there are more. */
	private void wrap(GuiGraphicsExtractor g, Component text, int x, int y, int w, int color) {
		int room = top + panelH - FOOTER_H - y;
		float scale = 1;
		List<FormattedCharSequence> lines = font.split(text, w);
		while (lines.size() * 10 * scale > room && scale > 0.5f) {
			scale -= 0.1f;
			lines = font.split(text, (int) (w / scale));
		}
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), 0, i * 10, color, false);
		g.pose().popMatrix();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
