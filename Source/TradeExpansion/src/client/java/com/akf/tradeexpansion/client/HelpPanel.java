package com.akf.tradeexpansion.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The "how to play" help of the trade screen (design A-4, v1.55; its "?" button in the bottom right corner since v1.64): drawn over the list and the right panel like the
 * "sell all" confirmation, with the chapters on the left and the scrolling text of the chosen chapter on the right. The
 * text is in the language files ({@code screen.ak_trade_expansion.help.chapter.<id>} / {@code .text.<id>}); a line
 * starting with "■" is a heading, one starting with "・" a bullet whose wrapped lines are indented.
 */
final class HelpPanel {
	/** A chapter and the trade screen tabs that open the help on it. */
	record Chapter(String id, Set<String> tabs) {
	}

	static final List<Chapter> CHAPTERS = List.of(
			new Chapter("intro", Set.of()),
			new Chapter("trade", Set.of("buy", "sell")),
			new Chapter("prices", Set.of()),
			new Chapter("markets", Set.of()),
			new Chapter("money", Set.of("exchange")),
			new Chapter("bank", Set.of("bank")),
			new Chapter("board", Set.of("board")),
			new Chapter("quest", Set.of("quest")),
			new Chapter("reputation", Set.of()),
			new Chapter("town", Set.of("town")),
			new Chapter("staff", Set.of("staff")),
			new Chapter("company", Set.of("company")),
			new Chapter("routes", Set.of()),
			new Chapter("more", Set.of()));

	private static final String KEY = "screen.ak_trade_expansion.help.";
	private static final int HEADER_H = 16;
	private static final int CHAPTER_H = 11;
	private static final int LINE_H = 10;
	private static final int SCROLLBAR_W = MarketScreen.SCROLLBAR_W;
	private static final int COLOR_BG = 0xFF3A3A3A;
	private static final int COLOR_LIST_BG = 0xFF2B2B2B;
	private static final int COLOR_SELECTED = 0xFF6F6F9F;
	private static final int COLOR_HOVER = 0xFF505050;
	private static final int COLOR_TEXT = 0xFFE8E8E8;
	private static final int COLOR_HEADING = MarketScreen.COLOR_GOLD;
	private static final int COLOR_TRACK = 0xFF202020;
	private static final int COLOR_THUMB = 0xFFA8A8A8;

	private final MarketScreen screen;
	/** Chapters hidden on this market (a tab turned off: development, staff). */
	private final Predicate<Chapter> shown;
	private boolean open;
	private Chapter chapter = CHAPTERS.getFirst();
	private int textScroll;
	private int chapterScroll;
	/** 0: none, 1: the text's scrollbar thumb, 2: the chapters' scrollbar thumb. */
	private int dragging;
	private double dragOffset;
	private Button closeButton;
	/** The text of {@link #chapter} wrapped to the panel: the line, its x offset and whether it is a heading. */
	private final List<Line> lines = new ArrayList<>();
	private int wrappedWidth = -1;
	private Chapter wrappedChapter;

	private record Line(FormattedCharSequence text, int indent, boolean heading) {
	}

	// The panel in screen coordinates, set by init().
	private int x;
	private int y;
	private int w;
	private int h;

	HelpPanel(MarketScreen screen, Predicate<Chapter> shown) {
		this.screen = screen;
		this.shown = shown;
	}

	void init(Consumer<Button> add, int x, int y, int w, int h) {
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		closeButton = Button.builder(Component.literal("×"), b -> screen.closeHelp()).bounds(x + w - 14, y + 2, 12, 12)
				.tooltip(Tooltip.create(Component.translatable(KEY + "close"))).build();
		add.accept(closeButton);
		wrappedWidth = -1;
		clampScroll();
	}

	boolean isOpen() {
		return open;
	}

	Chapter chapter() {
		return chapter;
	}

	List<Button> widgets() {
		return closeButton == null ? List.of() : List.of(closeButton);
	}

	/** Opens on the chapter of the tab {@code tabKey} (the first chapter when none is its, or when {@code first}). */
	void open(String tabKey, boolean first) {
		open = true;
		Chapter target = CHAPTERS.getFirst();
		if (!first) {
			for (Chapter c : visible()) {
				if (c.tabs().contains(tabKey)) target = c;
			}
		}
		select(target);
		scrollChapterIntoView();
	}

	void close() {
		open = false;
		dragging = 0;
	}

	void updateButtons() {
		if (closeButton != null) closeButton.setVisible(open);
	}

	List<Chapter> visible() {
		return CHAPTERS.stream().filter(shown).toList();
	}

	void select(Chapter c) {
		chapter = c;
		textScroll = 0;
	}

	// ---- layout ----

	private int listW() {
		// As wide as the longest chapter name, between a quarter and a third of the panel.
		Font font = screen.screenFont();
		int widest = 0;
		for (Chapter c : CHAPTERS) widest = Math.max(widest, font.width(Component.translatable(KEY + "chapter." + c.id())));
		return Math.clamp(widest + 8 + SCROLLBAR_W, w / 4, w / 3);
	}

	private int bodyTop() {
		return y + HEADER_H;
	}

	private int bodyH() {
		return h - HEADER_H - 2;
	}

	private int textX() {
		return x + 2 + listW() + 6;
	}

	private int textW() {
		return x + w - 2 - SCROLLBAR_W - 3 - textX();
	}

	private int visibleLines() {
		return bodyH() / LINE_H;
	}

	private int visibleChapters() {
		return bodyH() / CHAPTER_H;
	}

	private int maxTextScroll() {
		return Math.max(0, wrapped().size() - visibleLines());
	}

	private int maxChapterScroll() {
		return Math.max(0, visible().size() - visibleChapters());
	}

	private void clampScroll() {
		textScroll = Math.clamp(textScroll, 0, maxTextScroll());
		chapterScroll = Math.clamp(chapterScroll, 0, maxChapterScroll());
	}

	private void scrollChapterIntoView() {
		int index = visible().indexOf(chapter);
		if (index < 0) return;
		if (index < chapterScroll) chapterScroll = index;
		if (index >= chapterScroll + visibleChapters()) chapterScroll = index - visibleChapters() + 1;
		clampScroll();
	}

	/** The chapter's text wrapped to the text column (re-made when the chapter or the width changes). */
	private List<Line> wrapped() {
		int width = textW();
		if (width == wrappedWidth && chapter == wrappedChapter) return lines;
		lines.clear();
		wrappedWidth = width;
		wrappedChapter = chapter;
		Font font = screen.screenFont();
		String text = Component.translatable(KEY + "text." + chapter.id()).getString();
		for (String paragraph : text.split("\n", -1)) {
			if (paragraph.isEmpty()) {
				lines.add(new Line(FormattedCharSequence.EMPTY, 0, false));
				continue;
			}
			boolean heading = paragraph.startsWith("■");
			int indent = paragraph.startsWith("・") ? font.width("・") : 0;
			List<FormattedCharSequence> split = font.split(Component.literal(paragraph), Math.max(20, width - indent));
			for (int i = 0; i < split.size(); i++) lines.add(new Line(split.get(i), i == 0 ? 0 : indent, heading));
		}
		return lines;
	}

	// ---- drawing ----

	void extract(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Font font = screen.screenFont();
		clampScroll();
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, MarketScreen.COLOR_DARK);
		g.fill(x, y, x + w, y + h, COLOR_BG);
		String title = Component.translatable(KEY + "header", Component.translatable(KEY + "chapter." + chapter.id())).getString();
		screen.fit(g, title, x + 4, y + 4, w - 24, COLOR_HEADING, false);

		// Chapters
		int listX = x + 2;
		int listW = listW();
		int top = bodyTop();
		g.fill(listX, top, listX + listW, top + bodyH(), COLOR_LIST_BG);
		List<Chapter> chapters = visible();
		for (int row = 0; row < visibleChapters() && chapterScroll + row < chapters.size(); row++) {
			Chapter c = chapters.get(chapterScroll + row);
			int ry = top + row * CHAPTER_H;
			boolean over = mouseX >= listX && mouseX < listX + listW - SCROLLBAR_W && mouseY >= ry && mouseY < ry + CHAPTER_H;
			if (c == chapter) g.fill(listX, ry, listX + listW - SCROLLBAR_W, ry + CHAPTER_H, COLOR_SELECTED);
			else if (over) g.fill(listX, ry, listX + listW - SCROLLBAR_W, ry + CHAPTER_H, COLOR_HOVER);
			screen.fit(g, Component.translatable(KEY + "chapter." + c.id()).getString(), listX + 3, ry + 2,
					listW - SCROLLBAR_W - 5, MarketScreen.COLOR_WHITE, false);
		}
		scrollbar(g, listX + listW - SCROLLBAR_W, top, bodyH(), chapters.size(), visibleChapters(), chapterScroll);

		// Text
		List<Line> text = wrapped();
		int tx = textX();
		for (int row = 0; row < visibleLines() && textScroll + row < text.size(); row++) {
			Line line = text.get(textScroll + row);
			g.text(font, line.text(), tx + line.indent(), top + 1 + row * LINE_H, line.heading() ? COLOR_HEADING : COLOR_TEXT, false);
		}
		scrollbar(g, x + w - 2 - SCROLLBAR_W, top, bodyH(), text.size(), visibleLines(), textScroll);
	}

	private void scrollbar(GuiGraphicsExtractor g, int bx, int by, int bh, int total, int shownRows, int scroll) {
		g.fill(bx, by, bx + SCROLLBAR_W, by + bh, COLOR_TRACK);
		int max = Math.max(0, total - shownRows);
		if (max == 0) return;
		int thumbH = thumbH(bh, total, shownRows);
		int thumbY = by + (bh - thumbH) * scroll / max;
		g.fill(bx, thumbY, bx + SCROLLBAR_W, thumbY + thumbH, 0xFFC6C6C6);
		g.fill(bx + 1, thumbY + 1, bx + SCROLLBAR_W - 1, thumbY + thumbH - 1, COLOR_THUMB);
	}

	private static int thumbH(int bh, int total, int shownRows) {
		return Math.max(10, bh * shownRows / Math.max(1, total));
	}

	// ---- input ----

	/** A click inside the panel (its buttons excepted); {@code true} when it was the panel's. */
	boolean click(double mx, double my) {
		if (mx < x || mx >= x + w || my < y || my >= y + h) return false;
		int top = bodyTop();
		int listX = x + 2;
		int listW = listW();
		// Text scrollbar
		int textBar = x + w - 2 - SCROLLBAR_W;
		if (mx >= textBar && mx < textBar + SCROLLBAR_W && my >= top && my < top + bodyH()) {
			textScroll = pressBar(my, top, wrapped().size(), visibleLines(), textScroll, 1);
			return true;
		}
		// Chapters scrollbar
		int listBar = listX + listW - SCROLLBAR_W;
		if (mx >= listBar && mx < listBar + SCROLLBAR_W && my >= top && my < top + bodyH()) {
			chapterScroll = pressBar(my, top, visible().size(), visibleChapters(), chapterScroll, 2);
			return true;
		}
		// Chapters
		if (mx >= listX && mx < listBar && my >= top && my < top + visibleChapters() * CHAPTER_H) {
			int index = chapterScroll + (int) ((my - top) / CHAPTER_H);
			List<Chapter> chapters = visible();
			if (index < chapters.size()) select(chapters.get(index));
			return true;
		}
		return closeButton == null || !closeButton.isMouseOver(mx, my); // the rest of the panel takes the click
	}

	/** On the thumb: starts dragging; elsewhere on the track: one page towards the click. */
	private int pressBar(double my, int top, int total, int shownRows, int scroll, int which) {
		int max = Math.max(0, total - shownRows);
		if (max == 0) return 0;
		int thumbH = thumbH(bodyH(), total, shownRows);
		int thumbY = top + (bodyH() - thumbH) * scroll / max;
		if (my >= thumbY && my < thumbY + thumbH) {
			dragging = which;
			dragOffset = my - thumbY;
			return scroll;
		}
		return Math.clamp(scroll + (my < thumbY ? -shownRows : shownRows), 0, max);
	}

	boolean drag(double my) {
		if (dragging == 0) return false;
		boolean text = dragging == 1;
		int total = text ? wrapped().size() : visible().size();
		int shownRows = text ? visibleLines() : visibleChapters();
		int max = Math.max(0, total - shownRows);
		int range = bodyH() - thumbH(bodyH(), total, shownRows);
		int value = range <= 0 || max == 0 ? 0 : (int) Math.clamp(Math.round((my - dragOffset - bodyTop()) / range * max), 0, max);
		if (text) textScroll = value;
		else chapterScroll = value;
		return true;
	}

	boolean release() {
		if (dragging == 0) return false;
		dragging = 0;
		return true;
	}

	/** The wheel: over the chapters it scrolls them, elsewhere the text. */
	void scroll(double mx, double my, double amount) {
		int step = (int) Math.signum(amount);
		if (mx >= x + 2 && mx < x + 2 + listW() && my >= bodyTop()) {
			chapterScroll = Math.clamp(chapterScroll - step, 0, maxChapterScroll());
		} else {
			textScroll = Math.clamp(textScroll - step * 3, 0, maxTextScroll());
		}
	}

	/** For the tests: the text lines shown now, and how far the text is scrolled. */
	int textScroll() {
		return textScroll;
	}

	int maxScroll() {
		return maxTextScroll();
	}
}
