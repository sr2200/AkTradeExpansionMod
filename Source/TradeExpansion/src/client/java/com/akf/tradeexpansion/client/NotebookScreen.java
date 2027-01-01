package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.core.SurveyMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.NotebookRequestC2S;
import com.akf.tradeexpansion.network.NotebookS2C.DayView;
import com.akf.tradeexpansion.network.NotebookS2C.GoodsView;
import com.akf.tradeexpansion.network.NotebookS2C.NoteView;
import com.akf.tradeexpansion.network.NotebookS2C.PriceView;
import com.akf.tradeexpansion.network.NotebookS2C;
import com.akf.tradeexpansion.network.StaffS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The merchant's notebook (design T, v0.81): three pages from the server's {@link NotebookS2C}.
 * <ul>
 * <li>Today: takings, purchases, profit, request rewards and the staff's earnings of today, the most profitable goods, and
 * the switch of the morning report</li>
 * <li>Yesterday (v0.95): the same figures and goods of yesterday</li>
 * <li>Days: one line per day of the last days (the most profitable goods in the tooltip) and their total</li>
 * <li>Prices: the goods on the price notes; for the chosen one, its prices at each market noted, how old the note is and
 * where the market is, the cheapest place to buy and the best place to sell marked</li>
 * <li>Staff (v0.83): the player's employees as on the staff tab (what they do, their purse and the totals in the
 * tooltip); nothing can be changed here</li>
 * <li>Rank (W-1): the merchant's rank, what it takes to rise to the next one, and the perk of every rank</li>
 * <li>Encyclopedia (W-2): the goods traded, by category; the others as "?" with where they are stocked</li>
 * <li>Survey (AB-20, v1.69): a map of the land sold maps showed around the player, with the markets of the price notes</li>
 * </ul>
 */
public class NotebookScreen extends Screen {
	private enum Tab { TODAY, YESTERDAY, DAYS, PRICES, STAFF, COMPANY, RANK, ENCYCLOPEDIA, SURVEY }

	private static final int COLOR_PAGE = 0xFFEDE3C8;
	private static final int COLOR_EDGE = 0xFF6B4423;
	private static final int COLOR_LINE = 0xFFC9BC98;
	private static final int COLOR_HOVER = 0xFFE0D2AC;
	private static final int COLOR_SELECTED = 0xFFD6C391;
	private static final int COLOR_TEXT = 0xFF3A2E1E;
	private static final int COLOR_MUTED = 0xFF7A6A50;
	private static final int COLOR_TITLE = 0xFF5A3A10;
	private static final int COLOR_PROFIT = 0xFF2E7D32;
	private static final int COLOR_LOSS = 0xFFB71C1C;
	private static final int COLOR_BEST = 0xFF1565C0;
	private static final int ROW_H = 18;
	/** A market's row on the price notes: its name, and how old the note is and where the market is below. */
	private static final int PRICE_ROW_H = 21;
	private static final int TOP = 26;
	private static final int BOTTOM = 26;
	private static final int GOODS_LIST_W = 112;
	/** W-2: a cell of the encyclopedia's grid. */
	private static final int CELL = 18;
	private static final int COLOR_UNKNOWN = 0xFFB8AC8C;
	private static final int COLOR_BAR = 0xFFD9CCA6;
	private static final float MIN_TEXT_SCALE = 0.6f;

	private NotebookS2C data;
	private Tab tab = Tab.TODAY;
	private int left;
	private int top;
	private int panelW;
	private int panelH;
	private int scroll;
	private int goodsScroll;
	private Identifier selectedGoods;
	private Button reportButton;
	/** W-2: the category shown on the encyclopedia page, and the scroll of the category list. */
	private int category;
	private int categoryScroll;
	/** AB-20 (v1.69), the map page: pixels per chunk, the land sold and its runs of pixels (x1, y, x2; {@code null}: to be made). */
	private int surveyZoom = 1;
	private SurveyMath.ChunkSet surveyed;
	private List<int[]> surveyRuns;
	/** Width of the "take" button in the bottom row (0: not shown). */
	private int takeWidth;

	public NotebookScreen(NotebookS2C data) {
		super(Component.translatable("item.ak_trade_expansion.merchant_notebook"));
		this.data = data;
	}

	/** A fresh notebook from the server (the report switch was changed). */
	public void update(NotebookS2C fresh) {
		this.data = fresh;
		this.surveyed = null;
		rebuildWidgets();
	}

	@Override
	protected void init() {
		panelW = Math.min(360, width - 16);
		panelH = Math.min(230, height - 16);
		left = (width - panelW) / 2;
		top = (height - panelH) / 2;
		if (tab == Tab.COMPANY && data.company().isEmpty()) tab = Tab.TODAY; // given up meanwhile
		List<Tab> tabs = java.util.Arrays.stream(Tab.values()).filter(t -> t != Tab.COMPANY || data.company().isPresent()).toList();
		int[] tabW = tabWidths(tabs);
		int tx = left + 6;
		for (int i = 0; i < tabs.size(); i++) {
			Tab t = tabs.get(i);
			Button b = FittedButton.create(tabName(t),
					btn -> {
						tab = t;
						scroll = 0;
						rebuildWidgets();
					}, tx, top + 4, tabW[i], 18);
			tx += tabW[i] + 2;
			b.active = tab != t;
			addRenderableWidget(b);
		}
		addRenderableWidget(FittedButton.create(Component.translatable("gui.done"), b -> onClose(), left + panelW - 66, top + panelH - 22, 60, 18));
		// v0.85: opened from a lectern: take it (as the lectern's "Take Book", only for players who may build)
		int takeW = 0;
		if (data.lectern() && minecraft != null && minecraft.player != null && minecraft.player.mayBuild()) {
			takeW = Math.min(100, Math.max(40, panelW / 4));
			addRenderableWidget(FittedButton.create(Component.translatable("screen.ak_trade_expansion.notebook.take"), b -> {
				ClientPlayNetworking.send(new NotebookRequestC2S(NotebookRequestC2S.TAKE));
				onClose();
			}, left + panelW - 70 - takeW, top + panelH - 22, takeW, 18));
		}
		takeWidth = takeW;
		surveyRuns = null;
		reportButton = null;
		if (tab == Tab.TODAY) {
			Component label = Component.translatable(data.reportOn() ? "screen.ak_trade_expansion.notebook.report_on" : "screen.ak_trade_expansion.notebook.report_off");
			reportButton = FittedButton.create(label, b -> ClientPlayNetworking.send(new NotebookRequestC2S(
					data.reportOn() ? NotebookRequestC2S.REPORT_OFF : NotebookRequestC2S.REPORT_ON)), left + 6, top + panelH - 22, Math.min(170, panelW - 80 - (takeW > 0 ? takeW + 4 : 0)), 18);
			reportButton.active = data.reportEnabled();
			reportButton.setTooltip(Tooltip.create(Component.translatable(data.reportEnabled()
					? "screen.ak_trade_expansion.notebook.report.tooltip" : "screen.ak_trade_expansion.notebook.report.disabled")));
			addRenderableWidget(reportButton);
		}
		if (selectedGoods == null) {
			List<GoodsRow> rows = goodsRows();
			if (!rows.isEmpty()) selectedGoods = rows.getFirst().goods();
		}
	}

	private static Component tabName(Tab t) {
		return Component.translatable("screen.ak_trade_expansion.notebook.tab." + t.name().toLowerCase(java.util.Locale.ROOT));
	}

	/** Tabs of one width, or, when a label does not fit that, as wide as their labels need. */
	private int[] tabWidths(List<Tab> tabs) {
		int room = panelW - 12 - 2 * (tabs.size() - 1);
		int same = Math.min(80, room / tabs.size());
		int[] widths = tabs.stream().mapToInt(t -> font.width(tabName(t)) + 4).toArray();
		int total = java.util.Arrays.stream(widths).sum();
		if (java.util.Arrays.stream(widths).allMatch(w -> w <= same)) {
			java.util.Arrays.fill(widths, same);
		} else if (total > room) {
			MarketScreen.shrinkTabs(widths, 4, room);
		} else {
			int extra = (room - total) / widths.length;
			for (int i = 0; i < widths.length; i++) widths[i] += extra;
		}
		return widths;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---- data helpers ----

	private Optional<DayView> day(long day) {
		return data.days().stream().filter(d -> d.day() == day).findFirst();
	}

	private Component dayLabel(long day) {
		long ago = data.today() - day;
		if (ago == 0) return Component.translatable("screen.ak_trade_expansion.notebook.today_label", day + 1);
		if (ago == 1) return Component.translatable("screen.ak_trade_expansion.notebook.yesterday_label", day + 1);
		return Component.translatable("screen.ak_trade_expansion.notebook.day_label", day + 1);
	}

	private Component age(long day) {
		long ago = Math.max(0, data.today() - day);
		if (ago == 0) return Component.translatable("screen.ak_trade_expansion.notebook.age.today");
		if (ago == 1) return Component.translatable("screen.ak_trade_expansion.notebook.age.yesterday");
		return Component.translatable("screen.ak_trade_expansion.notebook.age.days", ago);
	}

	private static String signed(long amount) {
		return (amount >= 0 ? "+" : "-") + CoinItem.formatCopper(Math.abs(amount));
	}

	private static int profitColor(long amount) {
		return amount > 0 ? COLOR_PROFIT : amount < 0 ? COLOR_LOSS : COLOR_TEXT;
	}

	/** A goods on the price notes: its item, and the best spread between the notes (lowest buy → highest sell). */
	private record GoodsRow(Identifier goods, NotebookS2C.GoodsItem item, int unit, long spread, int markets) {
	}

	/** A market's price of the chosen goods. */
	private record PriceRow(NoteView note, PriceView price) {
	}

	private List<GoodsRow> goodsRows() {
		Map<Identifier, List<PriceView>> byGoods = new LinkedHashMap<>();
		for (NoteView note : data.notes()) {
			for (PriceView p : note.prices()) byGoods.computeIfAbsent(p.goods(), k -> new ArrayList<>()).add(p);
		}
		List<GoodsRow> rows = new ArrayList<>();
		byGoods.forEach((goods, prices) -> {
			long minBuy = prices.stream().mapToLong(PriceView::buy).filter(v -> v >= 0).min().orElse(-1);
			long maxSell = prices.stream().mapToLong(PriceView::sell).filter(v -> v >= 0).max().orElse(-1);
			long spread = minBuy >= 0 && maxSell >= 0 ? maxSell - minBuy : Long.MIN_VALUE;
			rows.add(new GoodsRow(goods, prices.getFirst().item(), prices.getFirst().unit(), spread, prices.size()));
		});
		// Goods with the best spread first (worth carrying), then by name.
		rows.sort(Comparator.comparingLong(GoodsRow::spread).reversed()
				.thenComparing(r -> r.item().stack().getHoverName().getString()));
		return rows;
	}

	private List<PriceRow> priceRows(Identifier goods) {
		List<PriceRow> rows = new ArrayList<>();
		for (NoteView note : data.notes()) {
			for (PriceView p : note.prices()) {
				if (p.goods().equals(goods)) rows.add(new PriceRow(note, p));
			}
		}
		rows.sort(Comparator.comparingLong((PriceRow r) -> r.price().sell()).reversed());
		return rows;
	}

	// ---- input ----

	private int listTop() {
		return top + TOP;
	}

	private int listBottom() {
		return top + panelH - BOTTOM;
	}

	private int visibleRows(int headerLines) {
		return Math.max(1, (listBottom() - listTop() - headerLines * 12) / ROW_H);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int step = (int) -Math.signum(scrollY);
		if (tab == Tab.PRICES && mouseX < left + GOODS_LIST_W) {
			int max = Math.max(0, goodsRows().size() - visibleRows(0));
			goodsScroll = Math.clamp(goodsScroll + step, 0, max);
			return true;
		}
		if (tab == Tab.ENCYCLOPEDIA) {
			if (mouseX < left + GOODS_LIST_W) {
				categoryScroll = Math.clamp(categoryScroll + step, 0, Math.max(0, data.encyclopedia().size() - categoryRows()));
			} else {
				scroll = Math.clamp(scroll + step, 0, Math.max(0, gridRows(currentEntries().size()) - visibleGridRows()));
			}
			return true;
		}
		if (tab == Tab.SURVEY) {
			int zoom = Math.clamp(step < 0 ? surveyZoom * 2 : step > 0 ? surveyZoom / 2 : surveyZoom, 1, SURVEY_MAX_ZOOM);
			if (zoom != surveyZoom) surveyRuns = null;
			surveyZoom = zoom;
			return true;
		}
		int total = switch (tab) {
			case TODAY, YESTERDAY -> pageGoods().size();
			case DAYS -> data.days().size();
			case PRICES -> selectedGoods == null ? 0 : priceRows(selectedGoods).size();
			case STAFF -> data.staff().size();
			case COMPANY -> data.company().map(c -> c.branches().size() + (c.match().isPresent() ? 1 : 0)).orElse(0);
			case RANK, ENCYCLOPEDIA, SURVEY -> 0;
		};
		int max = Math.max(0, total - visibleRows(tab == Tab.DAYS ? 1 : tab == Tab.STAFF ? 0 : tab == Tab.COMPANY ? 2 : 3));
		scroll = Math.clamp(scroll + step, 0, max);
		return true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (tab == Tab.ENCYCLOPEDIA && event.x() >= left + 4 && event.x() < left + GOODS_LIST_W && event.y() >= categoryTop() && event.y() < listBottom()) {
			int index = categoryScroll + (int) ((event.y() - categoryTop()) / ROW_H);
			if (index < data.encyclopedia().size() && index - categoryScroll < categoryRows()) {
				category = index;
				scroll = 0;
				return true;
			}
		}
		if (tab == Tab.PRICES && event.x() >= left + 4 && event.x() < left + GOODS_LIST_W && event.y() >= listTop() && event.y() < listBottom()) {
			int index = goodsScroll + (int) ((event.y() - listTop()) / ROW_H);
			List<GoodsRow> rows = goodsRows();
			if (index < rows.size() && index - goodsScroll < visibleRows(0)) {
				selectedGoods = rows.get(index).goods();
				scroll = 0;
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	// ---- rendering ----

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		super.extractBackground(g);
		g.fill(left - 2, top - 2, left + panelW + 2, top + panelH + 2, COLOR_EDGE);
		g.fill(left, top, left + panelW, top + panelH, COLOR_PAGE);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		super.extractRenderState(g);
		switch (tab) {
			case TODAY -> extractDay(g, mouseX, mouseY, data.today());
			case YESTERDAY -> extractDay(g, mouseX, mouseY, data.today() - 1);
			case DAYS -> extractDays(g, mouseX, mouseY);
			case PRICES -> extractPrices(g, mouseX, mouseY);
			case STAFF -> extractStaff(g, mouseX, mouseY);
			case COMPANY -> {
				if (data.company().isPresent()) extractCompany(g, mouseX, mouseY);
			}
			case RANK -> extractRank(g, mouseX, mouseY);
			case ENCYCLOPEDIA -> extractEncyclopedia(g, mouseX, mouseY);
			case SURVEY -> extractSurvey(g, mouseX, mouseY);
		}
	}

	// ---- AB-20 (v1.69): the land sold maps showed ----

	private static final int SURVEY_MAX_ZOOM = 8;
	private static final int COLOR_LAND = 0xFF8FAE6B;
	private static final int COLOR_LAND_EMPTY = 0xFFE3D7B6;

	private int surveyX() {
		return left + 6;
	}

	private int surveyY() {
		return listTop() + 12;
	}

	private int surveyW() {
		return panelW - 12;
	}

	private int surveyH() {
		return listBottom() - surveyY() - 2;
	}

	/** The chunk at pixel {@code pixel} from the left (top) of the map {@code size} wide (high) centered on block {@code center}. */
	private int surveyChunk(int pixel, int size, int center) {
		return (center >> 4) + Math.floorDiv(pixel - size / 2, surveyZoom);
	}

	/** The pixel of a block on the map (may be outside). */
	private int surveyPixel(int block, int size, int center) {
		return size / 2 + (int) Math.floor((block / 16.0 - (center >> 4)) * surveyZoom);
	}

	private boolean surveySold(int chunkX, int chunkZ) {
		if (surveyed == null) {
			surveyed = new SurveyMath.ChunkSet();
			for (NotebookS2C.RegionView r : data.survey().regions()) surveyed.putRegion(r.x(), r.z(), r.bits());
			surveyRuns = null;
		}
		return surveyed.contains(SurveyMath.key(chunkX, chunkZ));
	}

	/** The sold land as horizontal runs of pixels, made once per notebook, size and zoom. */
	private List<int[]> surveyRuns() {
		if (surveyRuns != null && surveyed != null) return surveyRuns;
		List<int[]> runs = new ArrayList<>();
		int w = surveyW(), h = surveyH();
		NotebookS2C.SurveyView view = data.survey();
		for (int py = 0; py < h; ) {
			int cz = surveyChunk(py, h, view.z());
			int next = py + 1;
			while (next < h && surveyChunk(next, h, view.z()) == cz) next++;
			int start = -1;
			for (int px = 0; px <= w; px++) {
				boolean sold = px < w && surveySold(surveyChunk(px, w, view.x()), cz);
				if (sold && start < 0) start = px;
				if (!sold && start >= 0) {
					runs.add(new int[] {start, py, px, next});
					start = -1;
				}
			}
			py = next;
		}
		surveyRuns = runs;
		return runs;
	}

	private void extractSurvey(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		NotebookS2C.SurveyView view = data.survey();
		int y = listTop();
		boolean spots = !view.spots().isEmpty(); // AD-4: shown even when maps are not bought
		if (!view.enabled() && !spots) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.notebook.survey.disabled"), left + 8, y + 4, panelW - 16, COLOR_MUTED, false);
			return;
		}
		Component dimension = com.akf.tradeexpansion.adventure.AdventureNames.dimension(view.dimension());
		fitText(g, (view.enabled() ? Component.translatable("screen.ak_trade_expansion.notebook.survey.title", dimension, view.total())
				: Component.translatable("screen.ak_trade_expansion.notebook.survey.title.spots", dimension)).getString(), left + 8, y, panelW - 16, COLOR_TITLE);
		int x0 = surveyX(), y0 = surveyY(), w = surveyW(), h = surveyH();
		g.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, COLOR_LINE);
		g.fill(x0, y0, x0 + w, y0 + h, COLOR_LAND_EMPTY);
		for (int[] r : surveyRuns()) g.fill(x0 + r[0], y0 + r[1], x0 + r[2], y0 + r[3], COLOR_LAND);
		// A line every 512 blocks.
		int grid = 32 * surveyZoom;
		for (int px = Math.floorMod(surveyPixel(0, w, view.x()), grid); px < w; px += grid) g.fill(x0 + px, y0, x0 + px + 1, y0 + h, COLOR_LINE);
		for (int py = Math.floorMod(surveyPixel(0, h, view.z()), grid); py < h; py += grid) g.fill(x0, y0 + py, x0 + w, y0 + py + 1, COLOR_LINE);
		boolean over = mouseX >= x0 && mouseX < x0 + w && mouseY >= y0 && mouseY < y0 + h;
		List<Component> lines = new ArrayList<>();
		for (NoteView note : data.notes()) {
			if (!note.dimension().equals(view.dimension())) continue;
			int px = surveyPixel(note.x(), w, view.x()), py = surveyPixel(note.z(), h, view.z());
			if (!surveyMark(g, px, py, COLOR_BEST)) continue;
			if (over && Math.abs(mouseX - x0 - px) <= 3 && Math.abs(mouseY - y0 - py) <= 3) lines.add(note.title());
		}
		for (NotebookS2C.SpotView spot : view.spots()) {
			int px = surveyPixel(spot.x(), w, view.x()), py = surveyPixel(spot.z(), h, view.z());
			if (!surveyMark(g, px, py, COLOR_PROFIT)) continue;
			if (over && Math.abs(mouseX - x0 - px) <= 3 && Math.abs(mouseY - y0 - py) <= 3) {
				lines.add(Component.translatable("screen.ak_trade_expansion.notebook.survey.spot", spot.x(), spot.z()).withStyle(net.minecraft.ChatFormatting.GREEN));
				lines.add(spot.reason());
			}
		}
		surveyMark(g, surveyPixel(view.x(), w, view.x()), surveyPixel(view.z(), h, view.z()), COLOR_LOSS);
		fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.survey.legend" + (spots ? ".spots" : "")).getString(), left + 8, top + panelH - 17,
				panelW - 82 - (takeWidth > 0 ? takeWidth + 4 : 0), COLOR_MUTED);
		if (over) {
			int cx = surveyChunk(mouseX - x0, w, view.x()), cz = surveyChunk(mouseY - y0, h, view.z());
			if (view.enabled()) lines.add(Component.translatable("screen.ak_trade_expansion.notebook.survey." + (surveySold(cx, cz) ? "sold" : "unsold")));
			lines.add(Component.translatable("screen.ak_trade_expansion.notebook.survey.at", cx * 16 + 8, cz * 16 + 8).withStyle(net.minecraft.ChatFormatting.GRAY));
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, lines), Optional.empty(), mouseX, mouseY);
		}
	}

	/** A square mark at a pixel of the map; false when it is outside. */
	private boolean surveyMark(GuiGraphicsExtractor g, int px, int py, int color) {
		if (px < 2 || py < 2 || px >= surveyW() - 2 || py >= surveyH() - 2) return false;
		int x = surveyX() + px, y = surveyY() + py;
		g.fill(x - 2, y - 2, x + 3, y + 3, COLOR_PAGE);
		g.fill(x - 1, y - 1, x + 2, y + 2, color);
		return true;
	}

	// ---- W-1: the merchant's rank ----

	private void extractRank(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int x = left + 8;
		int w = panelW - 16;
		int y = listTop();
		NotebookS2C.RankView rank = data.rank();
		if (!rank.enabled()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.notebook.rank.disabled"), x, y + 4, w, COLOR_MUTED, false);
			return;
		}
		int top = rank.requirements().size() - 1;
		fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.rank.title", rankName(rank.rank())).getString(), x, y, w, COLOR_TITLE);
		y += 13;
		if (rank.rank() >= top) {
			fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.rank.top").getString(), x, y, w, COLOR_PROFIT);
			y += 13;
		} else {
			int next = rank.rank() + 1;
			fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.rank.next", rankName(next)).getString(), x, y, w, COLOR_MUTED);
			y += 12;
			NotebookS2C.Figures need = rank.requirements().get(next);
			NotebookS2C.Figures done = rank.done();
			String[] values = {
					CoinItem.formatCopper(done.volume()) + " / " + CoinItem.formatCopper(need.volume()),
					done.requests() + " / " + need.requests(), done.markets() + " / " + need.markets(), done.goods() + " / " + need.goods()};
			int valueW = 0;
			for (String v : values) valueW = Math.max(valueW, font.width(v));
			y = requirement(g, x, y, w, valueW, "volume", values[0], done.volume() >= need.volume(), share(done.volume(), need.volume()));
			y = requirement(g, x, y, w, valueW, "requests", values[1], done.requests() >= need.requests(), share(done.requests(), need.requests()));
			y = requirement(g, x, y, w, valueW, "markets", values[2], done.markets() >= need.markets(), share(done.markets(), need.markets()));
			y = requirement(g, x, y, w, valueW, "goods", values[3], done.goods() >= need.goods(), share(done.goods(), need.goods()));
		}
		y += 2;
		g.fill(x, y, x + w, y + 1, COLOR_LINE);
		y += 4;
		fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.rank.perks").getString(), x, y, w, COLOR_TITLE);
		y += 12;
		int nameW = Math.min(100, w / 3);
		Component hovered = null;
		for (int r = 0; r <= top && y + 10 <= listBottom(); r++) {
			boolean reached = r <= rank.rank();
			if (r == rank.rank()) g.fill(x, y - 1, x + w, y + 10, COLOR_SELECTED);
			int color = reached ? COLOR_TEXT : COLOR_MUTED;
			if (reached) g.text(font, "✔", x + 2, y, COLOR_PROFIT, false);
			fitText(g, rankName(r).getString(), x + 12, y, nameW - 18, color);
			Component perk = rank.perks().get(r);
			fitText(g, perk.getString(), x + nameW, y, w - nameW - 2, color);
			if (mouseX >= x && mouseX < x + w && mouseY >= y - 1 && mouseY < y + 10 && r > 0) {
				NotebookS2C.Figures need = rank.requirements().get(r);
				hovered = Component.translatable("screen.ak_trade_expansion.notebook.rank.tooltip", rankName(r),
						CoinItem.formatCopper(need.volume()), need.requests(), need.markets(), need.goods());
			}
			y += 12;
		}
		if (hovered != null) {
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, List.of(hovered)), Optional.empty(), mouseX, mouseY);
		}
	}

	private static Component rankName(int rank) {
		return Component.translatable("merchant.ak_trade_expansion.rank." + rank);
	}

	private static double share(long done, long need) {
		return need <= 0 ? 1 : Math.min(1.0, done / (double) need);
	}

	/** One requirement of the next rank: label, a bar and "done / need" (right-aligned in {@code valueW}); met ones in green. */
	private int requirement(GuiGraphicsExtractor g, int x, int y, int w, int valueW, String key, String value, boolean met, double share) {
		int labelW = Math.min(110, w / 3);
		valueW = Math.min(valueW, w - labelW - 18);
		fitText(g, (met ? "✔ " : "") + Component.translatable("screen.ak_trade_expansion.notebook.rank." + key).getString(), x, y, labelW - 4,
				met ? COLOR_PROFIT : COLOR_TEXT);
		rightText(g, value, x + w, y, valueW, met ? COLOR_PROFIT : COLOR_TEXT);
		int barX = x + labelW;
		int barW = Math.max(10, w - labelW - valueW - 8);
		g.fill(barX, y + 2, barX + barW, y + 7, COLOR_BAR);
		g.fill(barX, y + 2, barX + (int) Math.round(barW * share), y + 7, met ? COLOR_PROFIT : COLOR_BEST);
		return y + 12;
	}

	// ---- W-2: the encyclopedia ----

	private int categoryTop() {
		return listTop() + 12;
	}

	private int categoryRows() {
		return Math.max(1, (listBottom() - categoryTop()) / ROW_H);
	}

	private List<NotebookS2C.EntryView> currentEntries() {
		List<NotebookS2C.CategoryView> categories = data.encyclopedia();
		if (categories.isEmpty()) return List.of();
		category = Math.clamp(category, 0, categories.size() - 1);
		return categories.get(category).entries();
	}

	private int gridX() {
		return left + GOODS_LIST_W + 6;
	}

	private int gridColumns() {
		return Math.max(1, (left + panelW - 6 - gridX()) / CELL);
	}

	private int gridRows(int entries) {
		return (entries + gridColumns() - 1) / gridColumns();
	}

	private int visibleGridRows() {
		return Math.max(1, (listBottom() - listTop() - 12) / CELL);
	}

	private void extractEncyclopedia(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		List<NotebookS2C.CategoryView> categories = data.encyclopedia();
		int x = left + 4;
		int y = listTop();
		if (categories.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.notebook.encyclopedia.none"), left + 8, y + 4, panelW - 16, COLOR_MUTED, false);
			return;
		}
		long known = categories.stream().flatMap(c -> c.entries().stream()).filter(NotebookS2C.EntryView::known).map(NotebookS2C.EntryView::goods).distinct().count();
		long total = categories.stream().flatMap(c -> c.entries().stream()).map(NotebookS2C.EntryView::goods).distinct().count();
		fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.encyclopedia.total", known, total).getString(), x + 2, y, GOODS_LIST_W - 8,
				known >= total ? COLOR_PROFIT : COLOR_TITLE);
		// Left: the categories.
		int listW = GOODS_LIST_W - 6;
		int rows = categoryRows();
		categoryScroll = Math.clamp(categoryScroll, 0, Math.max(0, categories.size() - rows));
		List<NotebookS2C.EntryView> entries = currentEntries();
		for (int i = 0; i < rows && categoryScroll + i < categories.size(); i++) {
			int index = categoryScroll + i;
			NotebookS2C.CategoryView c = categories.get(index);
			int ry = categoryTop() + i * ROW_H;
			boolean hover = mouseX >= x && mouseX < x + listW && mouseY >= ry && mouseY < ry + ROW_H;
			if (index == category) g.fill(x, ry, x + listW, ry + ROW_H, COLOR_SELECTED);
			else if (hover) g.fill(x, ry, x + listW, ry + ROW_H, COLOR_HOVER);
			boolean complete = c.known() >= c.entries().size();
			String count = c.known() + "/" + c.entries().size();
			int cw = font.width(count);
			g.text(font, count, x + listW - cw - 2, ry + 5, complete ? COLOR_PROFIT : COLOR_MUTED, false);
			fitText(g, (complete ? "✔ " : "") + c.name().getString(), x + 3, ry + 5, listW - cw - 8, complete ? COLOR_PROFIT : COLOR_TEXT);
		}
		g.fill(left + GOODS_LIST_W, y, left + GOODS_LIST_W + 1, listBottom(), COLOR_LINE);

		// Right: the goods of the category; unknown ones as "?".
		int gx = gridX();
		NotebookS2C.CategoryView chosen = categories.get(category);
		fitText(g, chosen.name().getString(), gx, y, left + panelW - 6 - gx, COLOR_TITLE);
		int gy = y + 12;
		int columns = gridColumns();
		int visible = visibleGridRows();
		scroll = Math.clamp(scroll, 0, Math.max(0, gridRows(entries.size()) - visible));
		NotebookS2C.EntryView hovered = null;
		for (int i = scroll * columns; i < entries.size() && i < (scroll + visible) * columns; i++) {
			NotebookS2C.EntryView e = entries.get(i);
			int cx = gx + (i % columns) * CELL;
			int cy = gy + (i / columns - scroll) * CELL;
			boolean hover = mouseX >= cx && mouseX < cx + CELL && mouseY >= cy && mouseY < cy + CELL;
			if (hover) {
				g.fill(cx, cy, cx + CELL, cy + CELL, COLOR_HOVER);
				hovered = e;
			}
			if (e.known()) {
				g.item(e.item().stack(), cx + 1, cy + 1);
			} else {
				g.fill(cx + 2, cy + 2, cx + CELL - 2, cy + CELL - 2, COLOR_UNKNOWN);
				g.text(font, "?", cx + (CELL - font.width("?")) / 2, cy + 5, COLOR_MUTED, false);
			}
		}
		if (hovered != null) {
			// v1.67: the antiques are found in ruins, not at markets
			boolean antiques = com.akf.tradeexpansion.notebook.Encyclopedia.ANTIQUES.equals(chosen.id());
			List<Component> lines = new ArrayList<>();
			if (hovered.known()) {
				lines.add(hovered.item().stack().getHoverName());
			} else {
				lines.add(Component.translatable("screen.ak_trade_expansion.notebook.encyclopedia.unknown"));
			}
			if (!hovered.where().isEmpty()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.notebook.encyclopedia." + (antiques ? "found" : "where"),
						net.minecraft.network.chat.ComponentUtils.formatList(hovered.where(), Component.literal("、"))));
			} else {
				lines.add(Component.translatable("screen.ak_trade_expansion.notebook.encyclopedia.nowhere"));
			}
			if (!hovered.known()) lines.add(Component.translatable("screen.ak_trade_expansion.notebook.encyclopedia.hint" + (antiques ? ".antiques" : "")).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, lines), Optional.empty(), mouseX, mouseY);
		}
	}

	/** v0.83: one row per employee: role, goods and route, the purse and what it is doing (details in the tooltip). */
	private void extractStaff(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int x = left + 8;
		int w = panelW - 16;
		int y = listTop();
		List<StaffS2C.View> staff = data.staff();
		if (staff.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.notebook.staff.none"), x, y + 4, w, COLOR_MUTED, false);
			return;
		}
		int rows = visibleRows(0);
		scroll = Math.clamp(scroll, 0, Math.max(0, staff.size() - rows));
		StaffS2C.View hovered = null;
		for (int i = 0; i < rows && scroll + i < staff.size(); i++) {
			StaffS2C.View v = staff.get(scroll + i);
			int ry = y + i * ROW_H;
			if (mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + ROW_H) {
				g.fill(x, ry, x + w, ry + ROW_H, COLOR_HOVER);
				hovered = v;
			}
			ItemStack stack = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(v.item()));
			g.item(stack, x + 1, ry + 1);
			// Two lines, cut with "…" rather than shrunk (long names were squeezed unreadably on one line):
			// role, goods and route | status / home | purse.
			int tx = x + 20;
			int room = x + w - 2 - tx;
			StaffLabels.StatusText status = StaffLabels.statusText(v);
			int sw = Math.min(font.width(status.text()), room / 3);
			cutText(g, status.text(), x + w - 2 - sw, ry + 1, sw, statusColor(status.color()));
			String purse = CoinItem.formatCopper(v.purse());
			int pw = Math.min(font.width(purse), room / 3);
			cutText(g, purse, x + w - 2 - pw, ry + 10, pw, COLOR_MUTED);
			boolean carrier = v.role() == 0;
			String goods = StaffLabels.goodsName(v, stack).getString(); // v1.61: an explorer's site
			String label = StaffLabels.titledName(v).getString() + "：" + goods
					+ (carrier ? " → " + StaffLabels.destinationLabel(v).getString() : "");
			cutText(g, label, tx, ry + 1, room - sw - 6, v.phase() == 4 ? COLOR_MUTED : COLOR_TEXT);
			cutText(g, "＠" + v.homeName().getString(), tx, ry + 10, room - pw - 6, COLOR_MUTED);
		}
		if (hovered != null) {
			List<Component> lines = new ArrayList<>(StaffLabels.tooltip(hovered));
			lines.add(2, Component.translatable("screen.ak_trade_expansion.staff.purse", CoinItem.formatCopper(hovered.purse())));
			lines.add(Component.translatable("screen.ak_trade_expansion.notebook.staff.hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, lines), Optional.empty(), mouseX, mouseY);
		}
	}

	/** AF (v1.99): the player's company: its name, funds and upkeep, and one row per branch (details in the tooltip). */
	private void extractCompany(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		com.akf.tradeexpansion.network.CompanyS2C.View c = data.company().get();
		int x = left + 8;
		int w = panelW - 16;
		int y = listTop();
		if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 22) { // AF-8
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, CompanyTab.rankTooltip(c.standing())), Optional.empty(), mouseX, mouseY);
		}
		int nx = x;
		if (!c.crest().isEmpty()) {
			g.item(c.crest(), x, y + 2);
			nx += 20;
		}
		String count = CompanyTab.rank(c.standing().rank()).getString() + "　" + Component.translatable("screen.ak_trade_expansion.company.title.branches", c.branches().size(), c.limit()).getString();
		int cw = Math.min(font.width(count), w / 2);
		fitText(g, count, x + w - cw, y + 2, cw, COLOR_MUTED);
		cutText(g, c.name(), nx, y + 2, x + w - cw - 6 - nx, COLOR_TEXT);
		fitText(g, Component.translatable("screen.ak_trade_expansion.company.funds", CoinItem.formatCopper(c.funds())).getString() + "　"
				+ Component.translatable("screen.ak_trade_expansion.company.upkeep", CoinItem.formatCopper(c.upkeep())).getString() + "　"
				+ Component.translatable("screen.ak_trade_expansion.company.extra_staff", c.extraStaff()).getString(), nx, y + 13, x + w - nx, COLOR_MUTED);
		int listY = y + 24;
		int rows = visibleRows(2);
		int first = c.match().isPresent() ? 1 : 0; // AF-5: the challenge or the match comes first
		scroll = Math.clamp(scroll, 0, Math.max(0, first + c.branches().size() - rows));
		for (int i = 0; i < rows && scroll + i < first + c.branches().size(); i++) {
			int ry = listY + i * ROW_H;
			boolean over = mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(x, ry, x + w, ry + ROW_H, COLOR_HOVER);
			if (scroll + i < first) {
				g.item(new ItemStack(net.minecraft.world.item.Items.GOAT_HORN), x + 1, ry + 1);
				fitText(g, CompanyTab.matchText(c.match().get()).getString(), x + 20, ry + 5, w - 24, COLOR_TEXT);
				if (over) g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, CompanyTab.matchTooltip(c.match().get())), Optional.empty(), mouseX, mouseY);
				continue;
			}
			com.akf.tradeexpansion.network.CompanyS2C.BranchView b = c.branches().get(scroll + i - first);
			g.item(CompanyTab.icon(b), x + 1, ry + 1);
			String text = CompanyTab.state(b).getString() + " " + CompanyTab.percent(b.permille());
			int tw = font.width(text);
			g.text(font, text, x + w - 2 - tw, ry + 5, b.closed() ? COLOR_LOSS : COLOR_TEXT, false);
			cutText(g, b.name().getString(), x + 20, ry + 5, w - 28 - tw, COLOR_TEXT);
			if (over) g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, CompanyTab.tooltip(b)), Optional.empty(), mouseX, mouseY);
		}
	}

	/** The staff tab's status colours are for a dark background: darker ones for the page. */
	private static int statusColor(int color) {
		return switch (color) {
			case 0xFFFF5555 -> COLOR_LOSS;
			case 0xFF55FF55 -> COLOR_PROFIT;
			case 0xFFA0A0A0 -> COLOR_MUTED;
			default -> 0xFF906010;
		};
	}

	/** The day shown on the page of today or yesterday. */
	private long pageDay() {
		return tab == Tab.YESTERDAY ? data.today() - 1 : data.today();
	}

	private List<GoodsView> pageGoods() {
		return day(pageDay()).map(DayView::top).orElse(List.of());
	}

	/** The page of one day (today or yesterday): its figures and the most profitable goods. */
	private void extractDay(GuiGraphicsExtractor g, int mouseX, int mouseY, long dayNumber) {
		int x = left + 8;
		int y = listTop();
		int w = panelW - 16;
		if (dayNumber < 0) { // yesterday on the first day: there is none
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.notebook.yesterday.none"), x, y + 4, w, COLOR_MUTED, false);
			return;
		}
		DayView today = day(dayNumber).orElse(new DayView(dayNumber, 0, 0, 0, 0, 0, 0, List.of()));
		fitText(g, dayLabel(dayNumber).getString(), x, y, w, COLOR_TITLE);
		y += 12;
		// Two columns of figures.
		int col = w / 2;
		figure(g, x, y, col - 4, Component.translatable("screen.ak_trade_expansion.notebook.sales"), CoinItem.formatCopper(today.sales()), COLOR_TEXT);
		figure(g, x + col, y, col - 4, Component.translatable("screen.ak_trade_expansion.notebook.purchases"), CoinItem.formatCopper(today.purchases()), COLOR_TEXT);
		y += 11;
		figure(g, x, y, col - 4, Component.translatable("screen.ak_trade_expansion.notebook.quests"), CoinItem.formatCopper(today.quests()), COLOR_TEXT);
		figure(g, x + col, y, col - 4, Component.translatable("screen.ak_trade_expansion.notebook.staff"), signed(today.staff()), profitColor(today.staff()));
		y += 11;
		figure(g, x, y, col - 4, Component.translatable("screen.ak_trade_expansion.notebook.profit"), signed(today.totalProfit()), profitColor(today.totalProfit()));
		boolean hoverProfit = mouseX >= x && mouseX < x + col - 4 && mouseY >= y && mouseY < y + 10;
		y += 14;
		g.fill(x, y - 3, x + w, y - 2, COLOR_LINE);
		fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.best").getString(), x, y, w, COLOR_TITLE);
		y += 11;
		List<GoodsView> goods = pageGoods();
		if (goods.isEmpty()) {
			String none = dayNumber == data.today() ? "screen.ak_trade_expansion.notebook.best.none" : "screen.ak_trade_expansion.notebook.best.none_yesterday";
			fitText(g, Component.translatable(none).getString(), x, y + 4, w, COLOR_MUTED);
		}
		int rows = Math.max(1, (listBottom() - y) / ROW_H);
		scroll = Math.clamp(scroll, 0, Math.max(0, goods.size() - rows));
		ItemStack hovered = null;
		for (int i = 0; i < rows && scroll + i < goods.size(); i++) {
			GoodsView gv = goods.get(scroll + i);
			int ry = y + i * ROW_H;
			ItemStack stack = gv.item().stack();
			g.item(stack, x, ry);
			if (mouseX >= x && mouseX < x + 16 && mouseY >= ry && mouseY < ry + 16) hovered = stack;
			String right = Component.translatable("screen.ak_trade_expansion.notebook.best.line", signed(gv.profit()), gv.items()).getString();
			int rw = font.width(right);
			g.text(font, right, x + w - rw, ry + 4, profitColor(gv.profit()), false);
			fitText(g, stack.getHoverName().getString(), x + 20, ry + 4, w - rw - 26, COLOR_TEXT);
		}
		if (hovered != null) g.setTooltipForNextFrame(font, hovered, mouseX, mouseY);
		else if (hoverProfit) {
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, List.of(
					Component.translatable("screen.ak_trade_expansion.notebook.profit.tooltip"))), Optional.empty(), mouseX, mouseY);
		}
	}

	/** "label  value" with the value on the right of {@code w}. */
	private void figure(GuiGraphicsExtractor g, int x, int y, int w, Component label, String value, int valueColor) {
		int vw = font.width(value);
		g.text(font, value, x + w - vw, y, valueColor, false);
		fitText(g, label.getString(), x, y, w - vw - 4, COLOR_MUTED);
	}

	private void extractDays(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int x = left + 8;
		int w = panelW - 16;
		int y = listTop();
		// Columns: day | sales | purchases | staff | profit (right-aligned numbers)
		int dayW = Math.max(60, w / 4);
		int numW = (w - dayW) / 4;
		String[] heads = {"sales", "purchases", "col.staff", "profit"};
		fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.col.day").getString(), x, y, dayW - 4, COLOR_TITLE);
		for (int c = 0; c < heads.length; c++) {
			String h = Component.translatable("screen.ak_trade_expansion.notebook." + heads[c]).getString();
			rightText(g, h, x + dayW + (c + 1) * numW, y, numW - 4, COLOR_TITLE);
		}
		y += 12;
		g.fill(x, y - 2, x + w, y - 1, COLOR_LINE);
		List<DayView> days = new ArrayList<>(data.days());
		days.sort(Comparator.comparingLong(DayView::day).reversed()); // today first
		if (days.isEmpty()) {
			fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.days.none").getString(), x, y + 4, w, COLOR_MUTED);
			return;
		}
		int rows = Math.max(1, (listBottom() - 14 - y) / ROW_H);
		scroll = Math.clamp(scroll, 0, Math.max(0, days.size() - rows));
		DayView hovered = null;
		for (int i = 0; i < rows && scroll + i < days.size(); i++) {
			DayView d = days.get(scroll + i);
			int ry = y + i * ROW_H;
			if (mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + ROW_H) {
				g.fill(x, ry, x + w, ry + ROW_H, COLOR_HOVER);
				hovered = d;
			}
			fitText(g, dayLabel(d.day()).getString(), x + 2, ry + 5, dayW - 6, COLOR_TEXT);
			rightText(g, CoinItem.formatCopper(d.sales()), x + dayW + numW, ry + 5, numW - 4, COLOR_TEXT);
			rightText(g, CoinItem.formatCopper(d.purchases()), x + dayW + 2 * numW, ry + 5, numW - 4, COLOR_TEXT);
			rightText(g, d.staff() == 0 ? "-" : signed(d.staff()), x + dayW + 3 * numW, ry + 5, numW - 4, profitColor(d.staff()));
			rightText(g, signed(d.totalProfit()), x + dayW + 4 * numW, ry + 5, numW - 4, profitColor(d.totalProfit()));
		}
		// Total of the days kept.
		long sales = days.stream().mapToLong(DayView::sales).sum();
		long purchases = days.stream().mapToLong(DayView::purchases).sum();
		long staff = days.stream().mapToLong(DayView::staff).sum();
		long profit = days.stream().mapToLong(DayView::totalProfit).sum();
		int ty = listBottom() - 10;
		g.fill(x, ty - 3, x + w, ty - 2, COLOR_LINE);
		fitText(g, Component.translatable("screen.ak_trade_expansion.notebook.total", days.size()).getString(), x + 2, ty, dayW - 6, COLOR_TITLE);
		rightText(g, CoinItem.formatCopper(sales), x + dayW + numW, ty, numW - 4, COLOR_TEXT);
		rightText(g, CoinItem.formatCopper(purchases), x + dayW + 2 * numW, ty, numW - 4, COLOR_TEXT);
		rightText(g, staff == 0 ? "-" : signed(staff), x + dayW + 3 * numW, ty, numW - 4, profitColor(staff));
		rightText(g, signed(profit), x + dayW + 4 * numW, ty, numW - 4, profitColor(profit));
		if (hovered != null) {
			List<Component> lines = new ArrayList<>();
			lines.add(dayLabel(hovered.day()));
			lines.add(Component.translatable("screen.ak_trade_expansion.notebook.days.tooltip.trades", hovered.trades()));
			if (hovered.quests() != 0) {
				lines.add(Component.translatable("screen.ak_trade_expansion.notebook.days.tooltip.quests", CoinItem.formatCopper(hovered.quests())));
			}
			if (!hovered.top().isEmpty()) lines.add(Component.translatable("screen.ak_trade_expansion.notebook.best"));
			for (GoodsView gv : hovered.top()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.notebook.days.tooltip.goods", gv.item().stack().getHoverName(),
						signed(gv.profit()), gv.items()));
			}
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, lines), Optional.empty(), mouseX, mouseY);
		}
	}

	private void extractPrices(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int x = left + 4;
		int y = listTop();
		List<GoodsRow> goods = goodsRows();
		if (goods.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.notebook.prices.none"), left + 8, y + 4, panelW - 16, COLOR_MUTED, false);
			return;
		}
		if (selectedGoods == null || goods.stream().noneMatch(r -> r.goods().equals(selectedGoods))) selectedGoods = goods.getFirst().goods();
		// Left: the goods noted.
		int listW = GOODS_LIST_W - 6;
		int rows = visibleRows(0);
		goodsScroll = Math.clamp(goodsScroll, 0, Math.max(0, goods.size() - rows));
		ItemStack hoveredStack = null;
		for (int i = 0; i < rows && goodsScroll + i < goods.size(); i++) {
			GoodsRow r = goods.get(goodsScroll + i);
			int ry = y + i * ROW_H;
			boolean hover = mouseX >= x && mouseX < x + listW && mouseY >= ry && mouseY < ry + ROW_H;
			if (r.goods().equals(selectedGoods)) g.fill(x, ry, x + listW, ry + ROW_H, COLOR_SELECTED);
			else if (hover) g.fill(x, ry, x + listW, ry + ROW_H, COLOR_HOVER);
			ItemStack stack = r.item().stack();
			g.item(stack, x + 1, ry + 1);
			if (hover && mouseX < x + 17) hoveredStack = stack;
			String spread = r.spread() > 0 ? "+" + CoinItem.formatCopper(r.spread()) : "";
			int sw = font.width(spread);
			if (!spread.isEmpty()) g.text(font, spread, x + listW - sw - 1, ry + 5, COLOR_PROFIT, false);
			fitText(g, stack.getHoverName().getString(), x + 19, ry + 5, listW - 22 - (sw > 0 ? sw + 2 : 0), COLOR_TEXT);
		}
		g.fill(left + GOODS_LIST_W, y, left + GOODS_LIST_W + 1, listBottom(), COLOR_LINE);

		// Right: the chosen goods at each market.
		int px = left + GOODS_LIST_W + 6;
		int pw = left + panelW - 6 - px;
		GoodsRow chosen = goods.stream().filter(r -> r.goods().equals(selectedGoods)).findFirst().orElseThrow();
		List<PriceRow> prices = priceRows(selectedGoods);
		long minBuy = prices.stream().mapToLong(r -> r.price().buy()).filter(v -> v >= 0).min().orElse(-1);
		long maxSell = prices.stream().mapToLong(r -> r.price().sell()).filter(v -> v >= 0).max().orElse(-1);
		String unit = chosen.unit() > 1 ? Component.translatable("screen.ak_trade_expansion.notebook.prices.unit", chosen.unit()).getString() : "";
		fitText(g, chosen.item().stack().getHoverName().getString() + unit, px, y, pw, COLOR_TITLE);
		int hy = y + 12;
		// Summary: where to buy, where to sell.
		Component summary = chosen.spread() > 0
				? Component.translatable("screen.ak_trade_expansion.notebook.prices.spread", signed(chosen.spread()))
				: Component.translatable(chosen.markets() < 2 ? "screen.ak_trade_expansion.notebook.prices.one" : "screen.ak_trade_expansion.notebook.prices.no_spread");
		fitText(g, summary.getString(), px, hy, pw, chosen.spread() > 0 ? COLOR_PROFIT : COLOR_MUTED);
		hy += 12;
		int buyX = px + pw - 52;
		int sellX = px + pw;
		rightText(g, Component.translatable("screen.ak_trade_expansion.notebook.prices.buy").getString(), buyX, hy, 48, COLOR_MUTED);
		rightText(g, Component.translatable("screen.ak_trade_expansion.notebook.prices.sell").getString(), sellX, hy, 48, COLOR_MUTED);
		hy += 11;
		g.fill(px, hy - 2, px + pw, hy - 1, COLOR_LINE);
		int priceRows = Math.max(1, (listBottom() - hy) / PRICE_ROW_H);
		boolean compare = prices.size() > 1; // the cheapest / dearest are marked only among several markets
		scroll = Math.clamp(scroll, 0, Math.max(0, prices.size() - priceRows));
		PriceRow hovered = null;
		for (int i = 0; i < priceRows && scroll + i < prices.size(); i++) {
			PriceRow r = prices.get(scroll + i);
			int ry = hy + i * PRICE_ROW_H;
			if (mouseX >= px && mouseX < px + pw && mouseY >= ry && mouseY < ry + PRICE_ROW_H) {
				g.fill(px, ry, px + pw, ry + PRICE_ROW_H, COLOR_HOVER);
				hovered = r;
			}
			long buy = r.price().buy();
			long sell = r.price().sell();
			rightText(g, buy < 0 ? "-" : CoinItem.formatCopper(buy), buyX, ry + 1, 48, compare && buy >= 0 && buy == minBuy ? COLOR_BEST : COLOR_TEXT);
			rightText(g, sell < 0 ? "-" : CoinItem.formatCopper(sell), sellX, ry + 1, 48, compare && sell >= 0 && sell == maxSell ? COLOR_PROFIT : COLOR_TEXT);
			int nameW = buyX - 52 - px;
			fitText(g, r.note().title().getString(), px + 1, ry + 1, nameW, COLOR_TEXT);
			fitText(g, age(r.note().day()).getString() + "  " + where(r.note()), px + 1, ry + 11, nameW, COLOR_MUTED);
		}
		if (hoveredStack != null) {
			g.setTooltipForNextFrame(font, hoveredStack, mouseX, mouseY);
		} else if (hovered != null) {
			List<Component> lines = new ArrayList<>();
			lines.add(hovered.note().title());
			lines.add(Component.translatable("screen.ak_trade_expansion.notebook.prices.tooltip.age", age(hovered.note().day())));
			lines.add(Component.literal(where(hovered.note())));
			if (hovered.price().buy() >= 0 && hovered.price().buy() == minBuy && prices.size() > 1) {
				lines.add(Component.translatable("screen.ak_trade_expansion.notebook.prices.tooltip.cheapest"));
			}
			if (hovered.price().sell() >= 0 && hovered.price().sell() == maxSell && prices.size() > 1) {
				lines.add(Component.translatable("screen.ak_trade_expansion.notebook.prices.tooltip.dearest"));
			}
			lines.add(Component.translatable("screen.ak_trade_expansion.notebook.prices.tooltip.old"));
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, width, lines), Optional.empty(), mouseX, mouseY);
		}
	}

	/** "north-east 340m", or the dimension of a market elsewhere. */
	private String where(NoteView note) {
		if (minecraft == null || minecraft.player == null || minecraft.level == null) return "";
		if (!minecraft.level.dimension().identifier().equals(note.dimension())) {
			return Component.translatable("screen.ak_trade_expansion.notebook.prices.other_dimension").getString();
		}
		int dx = note.x() - minecraft.player.getBlockX();
		int dz = note.z() - minecraft.player.getBlockZ();
		int distance = (int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz));
		return Component.translatable("screen.ak_trade_expansion.notebook.prices.where", Directions.of(dx, dz), distance).getString();
	}

	// ---- text ----

	private void rightText(GuiGraphicsExtractor g, String text, int right, int y, int maxWidth, int color) {
		int w = Math.min(font.width(text), maxWidth);
		fitText(g, text, right - w, y, maxWidth, color);
	}

	/** Draws {@code text} within {@code maxWidth} at full size, cut with "…" when too wide (the whole text is in the tooltip). */
	private void cutText(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color) {
		if (maxWidth <= 0) return;
		String shown = font.width(text) <= maxWidth ? text
				: font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("…"))) + "…";
		g.text(font, shown, x, y, color, false);
	}

	/** Draws {@code text} within {@code maxWidth}: shrunk (down to {@link #MIN_TEXT_SCALE}) or cut with "…" when too wide. */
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
}
