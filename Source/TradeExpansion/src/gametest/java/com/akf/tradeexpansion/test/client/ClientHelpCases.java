package com.akf.tradeexpansion.test.client;

import static com.akf.tradeexpansion.test.client.ClientUtil.call;
import static com.akf.tradeexpansion.test.client.ClientUtil.check;
import static com.akf.tradeexpansion.test.client.ClientUtil.clickAt;
import static com.akf.tradeexpansion.test.client.ClientUtil.clickVisibleButton;
import static com.akf.tradeexpansion.test.client.ClientUtil.clickWidget;
import static com.akf.tradeexpansion.test.client.ClientUtil.get;
import static com.akf.tradeexpansion.test.client.ClientUtil.leftPos;
import static com.akf.tradeexpansion.test.client.ClientUtil.mouseAway;
import static com.akf.tradeexpansion.test.client.ClientUtil.moveTo;
import static com.akf.tradeexpansion.test.client.ClientUtil.pressEscape;
import static com.akf.tradeexpansion.test.client.ClientUtil.screen;
import static com.akf.tradeexpansion.test.client.ClientUtil.screenshot;
import static com.akf.tradeexpansion.test.client.ClientUtil.strings;
import static com.akf.tradeexpansion.test.client.ClientUtil.topPos;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Chapter 66: the "how to play" help of the trade screen (design A-4, v1.55): the "?" button and the first-time hint,
 * which chapter it opens on, the chapters and their text inside the panel, closing with Esc / E / ×.
 */
final class ClientHelpCases {
	private ClientHelpCases() {
	}

	private static final String KEY = "screen.ak_trade_expansion.help.";

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	/** Changes the client settings, in memory and in the file (as the screen does when the help opens). */
	private static void client(ClientGameTestContext context, boolean helpHint) {
		context.runOnClient(c -> {
			TradeExpansionConfig live = ConfigManager.copy(TradeExpansionConfig.get());
			live.client.helpHint = helpHint;
			TradeExpansionConfig.set(live);
			TradeExpansionConfig file = ConfigManager.read(ConfigManager.path());
			file.client = live.client;
			ConfigManager.write(ConfigManager.path(), file);
		});
		context.waitTicks(1);
	}

	private static Object help(ClientGameTestContext context, MarketScreen screen) {
		return context.computeOnClient(c -> call(screen, "help"));
	}

	private static boolean open(ClientGameTestContext context, MarketScreen screen) {
		return context.computeOnClient(c -> (Boolean) call(call(screen, "help"), "isOpen"));
	}

	private static String chapter(ClientGameTestContext context, MarketScreen screen) {
		return context.computeOnClient(c -> (String) accessor(call(call(screen, "help"), "chapter"), "id"));
	}

	private static Object accessor(Object record, String name) {
		try {
			Method m = record.getClass().getDeclaredMethod(name);
			m.setAccessible(true);
			return m.invoke(record);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot read " + record.getClass().getSimpleName() + "." + name, e);
		}
	}

	/** The visible widgets' labels. */
	private static List<String> visibleWidgets(ClientGameTestContext context) {
		return context.computeOnClient(c -> c.gui.screen().children().stream()
				.filter(w -> w instanceof AbstractWidget a && a.isVisible()).map(w -> ((AbstractWidget) w).getMessage().getString()).toList());
	}

	/** The panel: x, y, w, h (the "sell all" box: the list and the right panel). */
	private static int[] panel(ClientGameTestContext context, MarketScreen screen) {
		return context.computeOnClient(c -> new int[] {(Integer) get(call(screen, "help"), "x"), (Integer) get(call(screen, "help"), "y"),
				(Integer) get(call(screen, "help"), "w"), (Integer) get(call(screen, "help"), "h")});
	}

	// ---- 66-1 〜 66-5

	/**
	 * 66-1: the "?" button in the bottom right corner, right of the hotbar (v1.64), with its tooltip; with {@code client.helpHint} the
	 * status row points to it. 66-2: the first time it opens on "はじめに" and turns the hint off; later on the chapter
	 * of the tab (the quest tab: "依頼"). 66-3: every chapter's text stays inside the panel, right of the chapters, without
	 * overlaps, and the wheel reaches its end. 66-4 / 66-5: while open, only "×" shows of the widgets; Esc, E and "×"
	 * close only the help and give the tabs back.
	 */
	static void help(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		boolean before = TradeExpansionConfig.get().client.helpHint;
		try {
			client(context, true);
			context.setScreen(() -> null);
			context.waitTicks(2);
			MarketScreen screen = ClientChecklistTests.openStall(s);
			mouseAway(context);
			int[] box = context.computeOnClient(c -> new int[] {leftPos(screen), topPos(screen),
					(Integer) get(screen, AbstractContainerScreen.class, "imageWidth"), (Integer) get(screen, AbstractContainerScreen.class, "imageHeight")});

			// 66-1: the hint and the button
			List<TextRecorder.Text> texts = TextRecorder.capture(context);
			String hint = text(KEY + "hint");
			check(texts.stream().anyMatch(t -> t.text().equals(hint)), "66-1: no hint \"%s\" on the screen: %s", hint, strings(texts));
			int[] button = context.computeOnClient(c -> {
				for (var child : c.gui.screen().children()) {
					if (child instanceof AbstractWidget w && w.isVisible() && w.getMessage().getString().equals("?")) {
						return new int[] {w.getX(), w.getY(), w.getX() + w.getWidth(), w.getY() + w.getHeight()};
					}
				}
				return null;
			});
			check(button != null, "66-1: no \"?\" button");
			// In the bottom right corner, right of the hotbar (v1.64; not in the title row, where other mods add buttons, nor
			// next to the sell slot, where it looked like the sell slot's).
			var layout = context.computeOnClient(c -> screen.getMenu().layout());
			int inventoryRight = box[0] + layout.inventoryX() + 9 * 18;
			check(button[0] > inventoryRight && button[2] <= box[0] + box[2] - 2 && button[3] <= box[1] + box[3] - 2 && button[1] >= box[1] + box[3] - 30,
					"66-1: the \"?\" button is not in the bottom right corner: %d,%d-%d,%d (screen %d,%d %dx%d)", button[0], button[1], button[2], button[3],
					box[0], box[1], box[2], box[3]);
			check(button[1] >= box[1] + 18, "66-1: the \"?\" button is in the title row");
			int[] b = button;
			// Only the screen's own layer: the chat behind the screen (the starting money's message) is not under the button.
			int base = TextRecorder.baseStratum(texts);
			List<TextRecorder.Text> under = texts.stream().filter(t -> t.stratum() == base && t.y1() > b[1] && t.y0() < b[3] && t.x1() > b[0] && t.x0() < b[2] && !t.text().equals("?")).toList();
			check(under.isEmpty(), "66-1: texts under the \"?\" button: %s", strings(under));
			moveTo(context, (button[0] + button[2]) / 2.0, (button[1] + button[3]) / 2.0);
			context.waitTicks(2);
			String tooltip = text(KEY + "button");
			List<TextRecorder.Text> tip = ClientUtil.tooltip(TextRecorder.capture(context));
			check(tip.stream().anyMatch(t -> t.text().equals(tooltip)), "66-1: the \"?\" tooltip is not \"%s\": %s", tooltip, strings(tip));
			screenshot(context, result, "66-1_help_button");

			// 66-2: first time -> the first chapter, the hint is off (in the file too)
			clickWidget(context, "?");
			context.waitTicks(2);
			check(open(context, screen), "66-2: the help did not open");
			check(chapter(context, screen).equals("intro"), "66-2: the first help opened on \"%s\", not on \"intro\"", chapter(context, screen));
			check(!TradeExpansionConfig.get().client.helpHint, "66-2: client.helpHint is still on after opening the help");
			check(!context.computeOnClient(c -> ConfigManager.read(ConfigManager.path()).client.helpHint), "66-2: client.helpHint is still on in the file");
			// 66-5: only the panel's "×" of the screen's widgets
			List<String> widgets = visibleWidgets(context);
			check(widgets.equals(List.of("×")), "66-5: widgets other than \"×\" show while the help is open: %s", widgets);
			mouseAway(context);
			texts = TextRecorder.capture(context);
			check(texts.stream().noneMatch(t -> t.text().equals(hint)), "66-2: the hint still shows with the help open");
			screenshot(context, result, "66-2_help_intro");

			// 66-3: every chapter: its text inside the text column, no layout problems, the wheel reaches the end
			int[] p = panel(context, screen);
			@SuppressWarnings("unchecked")
			List<Object> chapters = context.computeOnClient(c -> (List<Object>) call(call(screen, "help"), "visible"));
			check(chapters.size() >= 10, "66-3: only %d chapters", chapters.size());
			int textX = context.computeOnClient(c -> (Integer) call(call(screen, "help"), "textX"));
			int textRight = p[0] + p[2] - 2 - ClientUtil.constant(MarketScreen.class, "SCROLLBAR_W");
			for (Object chapter : chapters) {
				String id = (String) accessor(chapter, "id");
				context.runOnClient(c -> call(call(screen, "help"), "select", chapter));
				context.waitTicks(1);
				for (int page = 0; page < 30; page++) {
					List<TextRecorder.Text> shown = TextRecorder.capture(context);
					List<TextRecorder.Text> body = shown.stream().filter(t -> t.x0() >= textX - 1 && t.y0() >= p[1] + 16 && t.y1() <= p[1] + p[3] + 1).toList();
					check(!body.isEmpty(), "66-3: no text in chapter \"%s\"", id);
					List<TextRecorder.Text> outside = body.stream().filter(t -> t.x1() > textRight).toList();
					check(outside.isEmpty(), "66-3: chapter \"%s\" runs into the scrollbar: %s", id, outside);
					List<TextRecorder.Text> below = shown.stream().filter(t -> t.x0() >= textX - 1 && t.x0() < p[0] + p[2] && t.y0() >= p[1] + 16 && t.y0() < p[1] + p[3] && t.y1() > p[1] + p[3] + 1).toList();
					check(below.isEmpty(), "66-3: chapter \"%s\" runs below the panel: %s", id, below);
					List<String> problems = context.computeOnClient(c -> ClientChecklistTests.layoutProblems(c, "66-3 " + id, shown, null));
					check(problems.isEmpty(), "66-3: chapter \"%s\": %s", id, problems);
					int scroll = context.computeOnClient(c -> (Integer) call(call(screen, "help"), "textScroll"));
					int max = context.computeOnClient(c -> (Integer) call(call(screen, "help"), "maxScroll"));
					if (scroll >= max) break;
					moveTo(context, textX + 20, p[1] + 40);
					context.getInput().scroll(-1);
					context.waitTicks(1);
					int after = context.computeOnClient(c -> (Integer) call(call(screen, "help"), "textScroll"));
					check(after > scroll, "66-3: the wheel does not scroll chapter \"%s\" (%d of %d)", id, scroll, max);
					mouseAway(context);
				}
				int scroll = context.computeOnClient(c -> (Integer) call(call(screen, "help"), "textScroll"));
				int max = context.computeOnClient(c -> (Integer) call(call(screen, "help"), "maxScroll"));
				check(scroll == max, "66-3: chapter \"%s\" was not read to the end (%d of %d)", id, scroll, max);
			}
			// A click on a chapter's name selects it.
			String quest = text(KEY + "chapter.quest");
			context.runOnClient(c -> call(call(screen, "help"), "select", chapters.getFirst()));
			context.waitTicks(1);
			mouseAway(context);
			TextRecorder.Text questName = TextRecorder.capture(context).stream().filter(t -> t.text().equals(quest)).findFirst()
					.orElseThrow(() -> new AssertionError("66-3: no chapter \"" + quest + "\" in the list"));
			clickAt(context, (questName.x0() + questName.x1()) / 2.0, (questName.y0() + questName.y1()) / 2.0);
			check(chapter(context, screen).equals("quest"), "66-3: clicking \"%s\" opened \"%s\"", quest, chapter(context, screen));
			mouseAway(context);
			screenshot(context, result, "66-3_help_quest");

			// 66-4: Esc closes only the help; the tabs are back
			pressEscape(context);
			check(screen(context) == screen, "66-4: Esc closed the trade screen, not only the help");
			check(!open(context, screen), "66-4: Esc did not close the help");
			String questTab = text("screen.ak_trade_expansion.tab.quest");
			check(visibleWidgets(context).contains(questTab), "66-4: the tabs did not come back: %s", visibleWidgets(context));

			// 66-2: later, the chapter of the tab; 66-4: E closes it
			clickVisibleButton(context, "screen.ak_trade_expansion.tab.quest");
			clickWidget(context, "?");
			context.waitTicks(2);
			check(open(context, screen) && chapter(context, screen).equals("quest"), "66-2: the help on the quest tab opened on \"%s\", not on \"quest\"",
					chapter(context, screen));
			context.getInput().pressKey(options -> options.keyInventory);
			context.waitTicks(2);
			check(screen(context) == screen, "66-4: E closed the trade screen, not only the help");
			check(!open(context, screen), "66-4: E did not close the help");
			// "×"
			clickWidget(context, "?");
			context.waitTicks(2);
			clickWidget(context, "×");
			context.waitTicks(2);
			check(!open(context, screen) && screen(context) == screen, "66-4: \"×\" did not close only the help");
			check(visibleWidgets(context).contains(questTab), "66-4: the tabs did not come back after \"×\": %s", visibleWidgets(context));
			mouseAway(context);
			texts = TextRecorder.capture(context);
			check(texts.stream().noneMatch(t -> t.text().equals(hint)), "66-2: the hint came back after the help was opened once");
		} finally {
			client(context, before);
			context.setScreen(() -> null);
		}
	}
}
