package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.network.RailWorkC2S;
import com.akf.tradeexpansion.network.RailWorkS2C;
import com.akf.tradeexpansion.railway.RailNeeds;
import com.akf.tradeexpansion.railway.RailOptions;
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
 * C-9 (v2.27): laying a railway from a station: the markets with a station and about what a railway there takes, what the
 * way found takes, how the player's railway is getting on, and the railways that can be taken up again. The server ({@link com.akf.tradeexpansion.railway.RailBuilder}) checks everything.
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
	private static final int FOOTER_H = 62;
	private static final int TOGGLE_H = 18;
	private static final int LAY_W = 46;
	private static final int REFRESH = 40;

	private RailWorkS2C data;
	private int scroll;
	private int left;
	private int top;
	private int panelW;
	private int panelH;
	private int shown = MAX_ROWS;
	private int ticks;
	/** As chosen here: for a new railway, or to go on with. */
	private RailOptions options;
	/** The railways to take up are shown instead of the markets. */
	private boolean taking;
	/** The railway whose "take up" was pressed once. */
	private int asked;

	public RailWorkScreen(RailWorkS2C data) {
		super(Component.translatable(KEY + "title"));
		this.data = data;
		options = data.work().map(RailWorkS2C.Progress::options).orElse(RailOptions.NONE);
	}

	public void update(RailWorkS2C fresh) {
		// a refresh has nothing to say: keep the last answer
		data = fresh.notice().getString().isEmpty() && fresh.work().isPresent() == data.work().isPresent()
				? new RailWorkS2C(false, fresh.marketName(), fresh.destinations(), fresh.lines(), fresh.chest(), fresh.stakes(), fresh.work(), data.notice())
				: fresh;
		// while the work goes on, what it was started with; where it waits for the player, the choice made here stays
		fresh.work().filter(w -> !waits(w.state()) && w.state() != RailWorks.State.REMOVING).ifPresent(w -> options = w.options());
		if (data.work().isPresent() || data.lines().isEmpty()) taking = false;
		rebuildWidgets();
	}

	/** The player may choose anew what the railway does. */
	private static boolean waits(RailWorks.State state) {
		return state.stuck() || state == RailWorks.State.READY;
	}

	/** For the tests: the railways that can be taken up. */
	public void showLines() {
		taking = true;
		scroll = 0;
		rebuildWidgets();
	}

	private int entries() {
		return taking ? data.lines().size() : data.destinations().size();
	}

	private int maxScroll() {
		return Math.max(0, entries() - shown);
	}

	private void send(RailWorkC2S.Action action, long destination) {
		ClientPlayNetworking.send(new RailWorkC2S(action, destination, options));
	}

	@Override
	protected void init() {
		panelW = Math.min(MAX_PANEL_W, width - 8);
		shown = Math.clamp((height - 8 - HEADER_H - FOOTER_H) / ROW_H, 1, MAX_ROWS);
		scroll = Math.min(scroll, maxScroll());
		int rows = data.work().isPresent() || entries() == 0 ? Math.min(shown, 3) : Math.min(shown, entries());
		panelH = HEADER_H + rows * ROW_H + FOOTER_H;
		left = (width - panelW) / 2;
		top = Math.max(4, (height - panelH) / 2);
		int by = top + panelH - 21;
		if (data.work().isPresent()) {
			RailWorks.State state = data.work().get().state();
			if (state != RailWorks.State.REMOVING) toggles(waits(state), waits(state) || state.material());
			int x = left + 6;
			if (state == RailWorks.State.READY) {
				// with another choice than the one the way was found with, it has to be looked for again
				button("start", RailWorkC2S.Action.LAY, x, by, 70).active = data.chest().rails() > 0 && options.equals(data.work().get().options());
				button("again", RailWorkC2S.Action.RESUME, x + 74, by, 60);
				x += 138;
			} else if (state.stuck()) {
				button("resume", RailWorkC2S.Action.RESUME, x, by, 60);
				x += 64;
			}
			button("stop", RailWorkC2S.Action.STOP, x, by, 50);
		} else {
			if (!taking && !data.destinations().isEmpty()) toggles(true, true);
			if (!data.lines().isEmpty()) {
				Component label = taking ? Component.translatable("gui.back") : Component.translatable(KEY + "lines", data.lines().size());
				addRenderableWidget(FittedButton.create(label, b -> {
					taking = !taking;
					asked = 0;
					scroll = 0;
					rebuildWidgets();
				}, left + 6, by, 110, 16));
			}
			for (int i = 0; i < Math.min(shown, entries() - scroll); i++) {
				if (taking) {
					RailWorkS2C.Line l = data.lines().get(scroll + i);
					boolean sure = asked == l.id();
					addRenderableWidget(FittedButton.create(Component.translatable(KEY + (sure ? "sure" : "take_up")), b -> {
						if (sure) send(RailWorkC2S.Action.REMOVE, l.id());
						asked = sure ? 0 : l.id();
						rebuildWidgets();
					}, left + panelW - LAY_W - 6, rowY(i) + 3, LAY_W, 18)).active = data.chest().rails() >= 0;
				} else {
					RailWorkS2C.Destination d = data.destinations().get(scroll + i);
					addRenderableWidget(FittedButton.create(Component.translatable(KEY + "lay"), b -> send(RailWorkC2S.Action.START, d.id()),
							left + panelW - LAY_W - 6, rowY(i) + 3, LAY_W, 18)).active = data.chest().rails() >= 0;
				}
			}
		}
		addRenderableWidget(FittedButton.create(Component.translatable("gui.done"), b -> onClose(), left + panelW - 60, by, 54, 16));
	}

	private Button button(String key, RailWorkC2S.Action action, int x, int y, int w) {
		return addRenderableWidget(FittedButton.create(Component.translatable(KEY + key), b -> send(action, 0), x, y, w, 16));
	}

	/** {@code light}: that one may be changed (also while the work waits for material: the way stays the same). */
	private void toggles(boolean active, boolean light) {
		RailOptions o = options;
		int w = (panelW - 20) / 3;
		int y = top + panelH - FOOTER_H + 5;
		toggle("trees", o.trees(), new RailOptions(!o.trees(), o.torches(), o.dig(), o.high(), o.lights()), left + 6, y, w, active);
		toggle("torches", o.torches(), new RailOptions(o.trees(), !o.torches(), o.dig(), o.high(), o.lights()), left + 10 + w, y, w, active);
		toggle("dig", o.dig(), new RailOptions(o.trees(), o.torches(), !o.dig(), o.high(), o.lights()), left + 14 + 2 * w, y, w, active);
		toggle("high", o.high(), new RailOptions(o.trees(), o.torches(), o.dig(), !o.high(), o.lights()), left + 6, y + TOGGLE_H, w, active);
		toggle("lights", o.lights(), new RailOptions(o.trees(), o.torches(), o.dig(), o.high(), !o.lights()), left + 10 + w, y + TOGGLE_H, w, light);
	}

	private void toggle(String key, boolean on, RailOptions changed, int x, int y, int w, boolean active) {
		Button b = addRenderableWidget(FittedButton.create(Component.translatable(KEY + key, CommonComponents.optionStatus(on)), btn -> {
			options = changed;
			if (data.work().filter(p -> p.state().material()).isPresent()) send(RailWorkC2S.Action.LIGHTS, 0);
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
			String more = (scroll + 1) + "-" + Math.min(entries(), scroll + shown) + " / " + entries();
			g.text(font, more, x + w - font.width(more), top + 6, COLOR_MUTED, false);
			titleW = w - font.width(more) - 6;
		}
		line(g, Component.translatable(KEY + "header", data.marketName()), x, top + 6, titleW, COLOR_TITLE);
		RailWorkS2C.Chest c = data.chest();
		Component chest = c.rails() >= 0 ? Component.translatable(KEY + "chest", c.rails(), c.powered(), c.torches(), c.blocks(), c.lights())
				: data.work().isPresent() ? Component.translatable(KEY + "no_chest_at", place(data.work().get().station())) : Component.translatable(KEY + "no_chest");
		line(g, chest, x, top + 19, w, c.rails() > 0 ? COLOR_TEXT : COLOR_WARN);
		boolean said = !data.notice().getString().isEmpty();
		line(g, said ? data.notice() : taking ? Component.translatable(KEY + "lines.hint") : Component.translatable(KEY + "stakes", data.stakes()), x, top + 32, w, said ? COLOR_NOTICE : COLOR_MUTED);
		g.fill(x, top + HEADER_H - 6, x + w, top + HEADER_H - 5, COLOR_LINE);
		if (data.work().isPresent()) {
			work(g, data.work().get(), x, w);
			return;
		}
		int textW = w - LAY_W - 6;
		if (taking) {
			for (int i = 0; i < Math.min(shown, entries() - scroll); i++) {
				RailWorkS2C.Line l = data.lines().get(scroll + i);
				line(g, l.name(), x, rowY(i) + 3, textW, COLOR_TEXT);
				line(g, Component.translatable(KEY + "line", Directions.of(l.dx(), l.dz()), (int) Math.hypot(l.dx(), l.dz()), l.rails()), x, rowY(i) + 13, textW, COLOR_RAIL);
			}
			return;
		}
		List<RailWorkS2C.Destination> list = data.destinations();
		if (list.isEmpty()) {
			wrap(g, Component.translatable(KEY + "none"), x, rowY(0), w, COLOR_MUTED);
			return;
		}
		for (int i = 0; i < Math.min(shown, list.size() - scroll); i++) {
			RailWorkS2C.Destination d = list.get(scroll + i);
			line(g, d.name(), x, rowY(i) + 3, textW, COLOR_TEXT);
			line(g, Component.translatable(KEY + "where", Directions.of(d.dx(), d.dz()), d.distance(), d.rails(), d.boosters()), x, rowY(i) + 13, textW, COLOR_RAIL);
		}
	}

	private void work(GuiGraphicsExtractor g, RailWorkS2C.Progress p, int x, int w) {
		int y = rowY(0);
		if (p.state() == RailWorks.State.READY) {
			needs(g, p, x, y, w);
			return;
		}
		line(g, Component.translatable(KEY + (p.state() == RailWorks.State.REMOVING ? "taken_up" : "to"), p.destination(), p.laid(), p.total()), x, y, w, COLOR_TEXT);
		g.fill(x, y + 11, x + w, y + 15, COLOR_LINE);
		g.fill(x, y + 11, x + (int) (w * Math.min(1.0, p.laid() / (double) Math.max(1, p.total()))), y + 15, COLOR_RAIL);
		String at = place(p.at());
		boolean working = p.state() == RailWorks.State.WORKING || p.state() == RailWorks.State.REMOVING || p.state() == RailWorks.State.SEARCHING;
		wrap(g, Component.translatable(KEY + "state." + p.state().name().toLowerCase(java.util.Locale.ROOT), at), x, y + 19, w, working ? COLOR_MUTED : COLOR_WARN);
	}

	/** What the way found takes, and how much of it the container lacks. */
	private void needs(GuiGraphicsExtractor g, RailWorkS2C.Progress p, int x, int y, int w) {
		RailNeeds n = p.needs();
		RailWorkS2C.Chest c = data.chest();
		line(g, Component.translatable(KEY + "found", p.destination()), x, y, w, COLOR_TEXT);
		line(g, Component.translatable(KEY + "changes", n.trees(), n.dug()), x, y + 11, w, COLOR_MUTED);
		int col = (w - 8) / 2;
		need(g, "rails", n.rails(), c.rails(), x, y + 24, col);
		need(g, "blocks", n.blocks(), c.blocks(), x + col + 8, y + 24, col);
		need(g, "powered", n.boosters(), c.powered(), x, y + 35, col);
		need(g, "redstone_torches", n.boosters(), c.torches(), x + col + 8, y + 35, col);
		need(g, "lights", n.lights(), c.lights(), x, y + 46, col);
		line(g, Component.translatable(KEY + (options.equals(p.options()) ? "found.hint" : "found.changed")), x, y + 58, w, COLOR_NOTICE);
	}

	private void need(GuiGraphicsExtractor g, String key, int needed, int there, int x, int y, int w) {
		int missing = needed - Math.max(0, there);
		Component text = Component.translatable(KEY + "need." + key, needed);
		line(g, missing > 0 ? Component.translatable(KEY + "need.missing", text, missing) : text, x, y, w, missing > 0 ? COLOR_WARN : COLOR_RAIL);
	}

	private static String place(net.minecraft.core.BlockPos p) {
		return p.getX() + ", " + p.getY() + ", " + p.getZ();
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
