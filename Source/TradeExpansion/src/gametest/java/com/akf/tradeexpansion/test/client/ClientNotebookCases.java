package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.adventure.SurveyData;
import com.akf.tradeexpansion.client.NotebookScreen;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.LedgerMath;
import com.akf.tradeexpansion.core.SurveyMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.network.NotebookS2C;
import com.akf.tradeexpansion.notebook.Encyclopedia;
import com.akf.tradeexpansion.notebook.Ledger;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Client cases of the merchant's notebook (checklist 40, design T v0.81). */
final class ClientNotebookCases {
	private ClientNotebookCases() {
	}

	private static final String S = "screen.ak_trade_expansion.notebook.";
	private static final String[] TABS = {"today", "yesterday", "days", "prices"};
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 2}, {1920, 1080, 4}, {1920, 1080, 0}};

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static void resize(ClientGameTestContext context, int width, int height, int guiScale) {
		context.getInput().resizeWindow(width, height);
		context.runOnClient(client -> {
			client.options.guiScale().set(guiScale);
			client.resizeGui();
		});
		context.waitTicks(3);
	}

	/**
	 * 40-2 / 40-12: a notebook filled with a week of takings (the longest goods names) and the price notes of the session's
	 * market opens with the use key; on each page the figures are shown and no text overlaps another, covers a button or
	 * leaves the page (Japanese and English, every size).
	 */
	static void screen(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		long[] sales = new long[3]; // today's sales, yesterday's, today
		s.world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			Market market = market(server, s.stall);
			LedgerService.notePrices(player, market, MarketUpkeep.touch(player.level(), market));
			Ledger ledger = Ledger.get(server);
			Ledger.Book book = ledger.book(player.getUUID());
			long today = LedgerService.today(server);
			int keep = TradeExpansionConfig.get().notebook.keepDays;
			// The goods with the longest names, so that cutting and shrinking are seen.
			List<Identifier> goods = new ArrayList<>(GoodsCatalog.all().keySet());
			goods.sort((a, b) -> Integer.compare(name(b).length(), name(a).length()));
			for (long d = today - keep; d <= today; d++) { // oldest first: a page drops the days after it
				LedgerMath.Day day = book.day(d, keep);
				day.bought(123_456);
				for (int i = 0; i < 6; i++) day.sold(goods.get(i).toString(), 64 + i, 98_765 + i * 1000L, 12_345);
				day.quest(4_321, 0);
				day.staff(d % 2 == 0 ? 7_654 : -321);
				if (d == today - 1) {
					day.sold(goods.get(6).toString(), 1, 5_555, 0); // yesterday differs from today
					sales[1] = day.sales(); // not book.day(today - 1, …) later: it drops the days after it
				}
			}
			sales[0] = book.day(today, keep).sales();
			sales[2] = today;
			ledger.setDirty();
			player.getInventory().setItem(8, new ItemStack(ModItems.MERCHANT_NOTEBOOK));
		});
		float[] rot = context.computeOnClient(c -> new float[] {c.player.getYRot(), c.player.getXRot()});
		List<String> problems = new ArrayList<>();
		try {
			context.setScreen(() -> null);
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyHotbarSlots[8]);
			context.getInput().lookAt(rot[0], -90); // the sky: no block in reach
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitForScreen(NotebookScreen.class);
			context.waitTicks(3);
			mouseAway(context);
			List<String> shown = strings(TextRecorder.capture(context));
			String salesText = CoinItem.formatCopper(sales[0]);
			check(shown.contains(salesText), "the page of today does not show the sales %s: %s", salesText, shown);
			screenshot(context, result, "40-2_notebook_today");
			// 40-15: the page of yesterday shows yesterday's figures (on the first day: that there is no yesterday yet),
			// without the morning report switch.
			clickWidget(context, text(S + "tab.yesterday"));
			context.waitTicks(2);
			mouseAway(context);
			List<String> yesterday = strings(TextRecorder.capture(context));
			if (sales[2] >= 1) {
				String yesterdaySales = CoinItem.formatCopper(sales[1]);
				check(yesterday.contains(yesterdaySales), "the page of yesterday does not show the sales %s: %s", yesterdaySales, yesterday);
			} else {
				String none = text(S + "yesterday.none");
				check(String.join("", yesterday).contains(none.substring(0, 6)), "the page of yesterday on the first day does not say there is none: %s", yesterday);
			}
			check(!yesterday.contains(text(S + "report_on")) && !yesterday.contains(text(S + "report_off")),
					"the page of yesterday shows the morning report switch: %s", yesterday);
			// The same page one day later (the world's clock is shared by the cases, so the notebook is shifted instead):
			// today's figures are yesterday's.
			NotebookS2C original = context.computeOnClient(c -> (NotebookS2C) get(c.gui.screen(), "data"));
			NotebookS2C nextDay = new NotebookS2C(false, original.reportOn(), original.reportEnabled(),
					original.today() + 1, original.days(), original.notes(), original.staff(), original.lectern(), original.rank(), original.encyclopedia(), original.survey(), original.company());
			context.runOnClient(c -> ((NotebookScreen) c.gui.screen()).update(nextDay));
			context.waitTicks(2);
			List<String> shifted = strings(TextRecorder.capture(context));
			check(shifted.contains(salesText), "the page of yesterday (one day later) does not show the sales %s: %s", salesText, shifted);
			screenshot(context, result, "40-15_notebook_yesterday_next_day");
			context.runOnClient(c -> ((NotebookScreen) c.gui.screen()).update(original));
			context.waitTicks(2);
			screenshot(context, result, "40-15_notebook_yesterday");

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size[0], size[1], size[2]);
					for (String tab : TABS) {
						String label = text(S + "tab." + tab);
						boolean current = context.computeOnClient(c -> String.valueOf(get(c.gui.screen(), "tab")).equalsIgnoreCase(tab));
						if (!current) clickWidget(context, label);
						// The page of yesterday is looked at one day later, full of figures and long names (on the first day it
						// is one line only).
						if (tab.equals("yesterday")) context.runOnClient(c -> ((NotebookScreen) c.gui.screen()).update(nextDay));
						context.waitTicks(2);
						mouseAway(context);
						String where = String.format("notebook %s %s %dx%d GUI %s", tab, language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
						List<TextRecorder.Text> now = TextRecorder.capture(context);
						List<String> found = context.computeOnClient(c -> ClientChecklistTests.layoutProblems(c, where, now, panel(c.gui.screen())));
						if (!found.isEmpty() || size[0] == 854) screenshot(context, result, "layout_" + where);
						problems.addAll(found);
						if (tab.equals("yesterday")) context.runOnClient(c -> ((NotebookScreen) c.gui.screen()).update(original));
					}
				}
			}
			check(context.computeOnClient(c -> c.gui.screen()) instanceof NotebookScreen, "the notebook closed while resizing");
		} finally {
			resize(context, 854, 480, 0);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			context.setScreen(() -> null);
			context.getInput().lookAt(rot[0], rot[1]);
			s.world.getServer().runOnServer(server -> player(server).getInventory().setItem(8, ItemStack.EMPTY));
			context.waitTicks(2);
		}
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/**
	 * 53-3 / 54-4 (W): the rank page (a peddler on the way to merchant) and the encyclopedia page (some goods recorded,
	 * the longest names among them) show their figures, and no text overlaps another, covers a button or leaves the page
	 * (Japanese and English, every size).
	 */
	static void rankAndEncyclopedia(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		long[] figures = new long[2]; // goods recorded, goods of the encyclopedia
		s.world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			Ledger ledger = Ledger.get(server);
			Ledger.Book book = ledger.book(player.getUUID());
			List<Identifier> goods = new ArrayList<>(Encyclopedia.goods());
			goods.sort((a, b) -> Integer.compare(name(b).length(), name(a).length()));
			java.util.Set<Identifier> seen = ledgerField(book, "seen");
			seen.addAll(goods.subList(0, 12));
			seen.addAll(GoodsGroups.get(TradeExpansion.id("building")).goods());
			for (String known : List.of("ancient_coin", "antique_goblet", "antique_scarab", "antique_conch")) seen.add(TradeExpansion.id(known));
			seen.remove(TradeExpansion.id("antique_orb"));
			ledgerSet(book, "volume", 12_345L);
			ledgerSet(book, "requests", 3L);
			ledgerSet(book, "rank", 1);
			java.util.Set<Long> markets = ledgerField(book, "markets");
			markets.add(-1L);
			markets.add(-2L);
			ledger.setDirty();
			figures[0] = Encyclopedia.count(book);
			figures[1] = Encyclopedia.goods().size();
			player.getInventory().setItem(8, new ItemStack(ModItems.MERCHANT_NOTEBOOK));
		});
		float[] rot = context.computeOnClient(c -> new float[] {c.player.getYRot(), c.player.getXRot()});
		List<String> problems = new ArrayList<>();
		try {
			context.setScreen(() -> null);
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyHotbarSlots[8]);
			context.getInput().lookAt(rot[0], -90);
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitForScreen(NotebookScreen.class);
			context.waitTicks(3);
			clickWidget(context, text(S + "tab.rank"));
			context.waitTicks(2);
			mouseAway(context);
			String joined = String.join("", strings(TextRecorder.capture(context)));
			String title = text(S + "rank.title", text("merchant.ak_trade_expansion.rank.1"));
			check(joined.contains(title) && joined.contains(CoinItem.formatCopper(12_345)), "the rank page does not show %s and the volume: %s", title, joined);
			screenshot(context, result, "54-4_notebook_rank");
			clickWidget(context, text(S + "tab.encyclopedia"));
			context.waitTicks(2);
			mouseAway(context);
			joined = String.join("", strings(TextRecorder.capture(context)));
			String total = text(S + "encyclopedia.total", figures[0], figures[1]);
			check(joined.contains(total), "the encyclopedia page does not show %s: %s", total, joined);
			screenshot(context, result, "53-3_notebook_encyclopedia");
			// 53-5: the antiques' category; the last one (the orb, not recorded) names the ruins it is found in
			context.runOnClient(c -> selectCategory((NotebookScreen) c.gui.screen(), Encyclopedia.ANTIQUES));
			context.waitTicks(2);
			List<TextRecorder.Text> page = TextRecorder.capture(context);
			String heading = text(S + "encyclopedia.antiques");
			check(String.join("", strings(page)).contains(heading), "no category %s: %s", heading, strings(page));
			TextRecorder.Text unknown = page.stream().filter(t -> t.text().equals("?")).reduce((a, b) -> b).orElseThrow();
			String tooltip = String.join("", strings(ClientDisplayCases.hover(context, unknown))).replace(" ", "");
			String ruins = text(S + "encyclopedia.found", text("adventure.ak_trade_expansion.structure.minecraft.ancient_city")).replace(" ", "");
			check(tooltip.contains(ruins), "the tooltip of an unknown antique does not say %s: %s", ruins, tooltip);
			screenshot(context, result, "53-5_notebook_antiques");
			mouseAway(context);
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size[0], size[1], size[2]);
					for (String tab : new String[] {"rank", "encyclopedia"}) {
						boolean current = context.computeOnClient(c -> String.valueOf(get(c.gui.screen(), "tab")).equalsIgnoreCase(tab));
						if (!current) clickWidget(context, text(S + "tab." + tab));
						context.waitTicks(2);
						mouseAway(context);
						String where = String.format("notebook %s %s %dx%d GUI %s", tab, language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
						List<TextRecorder.Text> now = TextRecorder.capture(context);
						List<String> found = context.computeOnClient(c -> ClientChecklistTests.layoutProblems(c, where, now, panel(c.gui.screen())));
						if (!found.isEmpty() || size[0] == 854) screenshot(context, result, "layout_" + where);
						problems.addAll(found);
					}
				}
			}
		} finally {
			resize(context, 854, 480, 0);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			context.setScreen(() -> null);
			context.getInput().lookAt(rot[0], rot[1]);
			s.world.getServer().runOnServer(server -> player(server).getInventory().setItem(8, ItemStack.EMPTY));
			context.waitTicks(2);
		}
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/**
	 * 63-64 (AB-20, v1.69): the map page shows how much land was sold, the sold land around the player and the marks of the
	 * player and the noted markets; the tooltip tells sold land from land still to sell, the wheel zooms, and no text
	 * overlaps another, covers a button or leaves the page (Japanese and English, every size).
	 */
	static void surveyMap(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		int[] level = new int[1];
		List<String> problems = new ArrayList<>();
		try {
			s.world.getServer().runOnServer(server -> {
				ServerPlayer player = player(server);
				Market market = market(server, s.stall);
				LedgerService.notePrices(player, market, MarketUpkeep.touch(player.level(), market));
				player.getInventory().setItem(8, new ItemStack(net.minecraft.world.item.Items.TORCH, 64)); // a count behind the page
				level[0] = player.experienceLevel;
				player.setExperienceLevels(20);
				SurveyData data = SurveyData.get(server);
				data.clear();
				// Sold: a square of 40 x 40 chunks around the player and a band to the east, not the land west of it.
				int cx = player.getBlockX() >> 4, cz = player.getBlockZ() >> 4;
				List<Long> chunks = new ArrayList<>();
				for (int z = -20; z < 20; z++) for (int x = -20; x < 20; x++) chunks.add(SurveyMath.key(cx + x, cz + z));
				for (int z = 5; z < 15; z++) for (int x = 20; x < 100; x++) chunks.add(SurveyMath.key(cx + x, cz + z));
				data.add("minecraft:overworld", chunks.stream().mapToLong(Long::longValue).toArray());
				LedgerService.send(player, true);
			});
			context.waitForScreen(NotebookScreen.class);
			context.waitTicks(2);
			clickWidget(context, text(S + "tab.survey"));
			context.waitTicks(2);
			mouseAway(context);
			String shown = String.join("", strings(TextRecorder.capture(context)));
			String title = text(S + "survey.title", text("dimension.ak_trade_expansion.minecraft.overworld"), 2400);
			check(shown.contains(title), "the map page does not say \"%s\": %s", title, shown);
			screenshot(context, result, "63-64_notebook_map");
			int[] middle = context.computeOnClient(c -> {
				NotebookScreen n = (NotebookScreen) c.gui.screen();
				return new int[] {(int) call(n, "surveyX") + (int) call(n, "surveyW") / 2, (int) call(n, "surveyY") + (int) call(n, "surveyH") / 2};
			});
			for (int zoom : new int[] {1, 2}) {
				moveTo(context, middle[0] + 10 * zoom, middle[1] + 10 * zoom);
				context.waitTicks(2);
				String tip = String.join("", strings(ClientDisplayCases.tip(context)));
				check(tip.contains(text(S + "survey.sold")), "the tooltip of sold land at zoom %d is %s", zoom, tip);
				moveTo(context, middle[0] - 30 * zoom, middle[1] + 10 * zoom);
				context.waitTicks(2);
				tip = String.join("", strings(ClientDisplayCases.tip(context)));
				check(tip.contains(text(S + "survey.unsold")), "the tooltip of unsold land at zoom %d is %s", zoom, tip);
				if (zoom == 1) {
					context.getInput().scroll(1);
					context.waitTicks(2);
					check(context.computeOnClient(c -> (int) get(c.gui.screen(), "surveyZoom")) == 2, "the wheel does not zoom");
				}
			}
			mouseAway(context);
			context.waitTicks(1);
			screenshot(context, result, "63-64_notebook_map_zoom");
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size[0], size[1], size[2]);
					context.waitTicks(2);
					mouseAway(context);
					String where = String.format("notebook survey %s %dx%d GUI %s", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					// The hotbar's counts and the experience level behind the notebook (the bottom 40 pixels, below the page) are not the page's texts.
					int hotbar = context.computeOnClient(c -> c.getWindow().getGuiScaledHeight()) - 40;
					int bottom = context.computeOnClient(c -> panel(c.gui.screen()).y1());
					List<TextRecorder.Text> now = TextRecorder.capture(context).stream().filter(t -> t.y0() < hotbar || t.y1() <= bottom || !t.text().matches("\\d+")).toList();
					List<String> found = context.computeOnClient(c -> ClientChecklistTests.layoutProblems(c, where, now, panel(c.gui.screen())));
					if (!found.isEmpty() || size[0] == 854) screenshot(context, result, "layout_" + where);
					problems.addAll(found);
				}
			}
		} finally {
			resize(context, 854, 480, 0);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				SurveyData.get(server).clear();
				player(server).getInventory().setItem(8, ItemStack.EMPTY);
				player(server).setExperienceLevels(level[0]);
			});
			context.waitTicks(2);
		}
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/**
	 * AD-4: with a settlement permit the map page marks the suggested places; pointing at one tells where it is and why.
	 * With adventure.surveyMaps off the map is still shown for them, without a permit only the explanation.
	 */
	static void spots(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		List<String> problems = new ArrayList<>();
		try {
			openSpots(s, true, true);
			List<NotebookS2C.SpotView> spots = context.computeOnClient(c -> ((NotebookS2C) get(c.gui.screen(), "data")).survey().spots());
			check(!spots.isEmpty(), "no places are suggested");
			String legend = text(S + "survey.legend.spots");
			check(strings(TextRecorder.capture(context)).contains(legend), "the legend is not \"%s\": %s", legend, strings(TextRecorder.capture(context)));
			screenshot(context, result, "65-15_notebook_spots");
			for (NotebookS2C.SpotView spot : spots) {
				String tip = pointAt(context, spot);
				check(tip.contains(text(S + "survey.spot", spot.x(), spot.z())), "the tooltip of the place %s is %s", spot, tip);
				check(tip.contains(spot.reason().getString()), "the tooltip does not give the reason %s: %s", spot.reason().getString(), tip);
			}
			screenshot(context, result, "65-15_notebook_spot_tooltip");
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size[0], size[1], size[2]);
					context.waitTicks(2);
					mouseAway(context);
					String where = String.format("notebook spots %s %dx%d GUI %s", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					int hotbar = context.computeOnClient(c -> c.getWindow().getGuiScaledHeight()) - 40;
					int bottom = context.computeOnClient(c -> panel(c.gui.screen()).y1());
					List<TextRecorder.Text> now = TextRecorder.capture(context).stream().filter(t -> t.y0() < hotbar || t.y1() <= bottom || !t.text().matches("\\d+")).toList();
					List<String> found = new ArrayList<>(context.computeOnClient(c -> ClientChecklistTests.layoutProblems(c, where, now, panel(c.gui.screen()))));
					String full = text(S + "survey.legend.spots");
					if (!strings(now).contains(full)) found.add(where + ": the legend is cut off");
					if (!found.isEmpty() || size[0] == 854) screenshot(context, result, "layout_" + where);
					problems.addAll(found);
				}
			}
			resize(context, 854, 480, 0);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);

			openSpots(s, true, false);
			String title = text(S + "survey.title.spots", text("dimension.ak_trade_expansion.minecraft.overworld"));
			check(String.join("", strings(TextRecorder.capture(context))).contains(title), "surveyMaps off: the page does not say \"%s\"", title);
			String tip = pointAt(context, spots.getFirst());
			check(tip.contains(spots.getFirst().reason().getString()) && !tip.contains(text(S + "survey.unsold")), "surveyMaps off: the tooltip is %s", tip);
			screenshot(context, result, "65-16_notebook_spots_no_maps");
			openSpots(s, false, false);
			String disabled = text(S + "survey.disabled");
			check(String.join("", strings(TextRecorder.capture(context))).contains(disabled.substring(0, 8)), "without a permit the page does not say \"%s\"", disabled);
		} finally {
			resize(context, 854, 480, 0);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				TradeExpansionConfig.get().adventure.surveyMaps = true;
				player(server).getInventory().setItem(20, ItemStack.EMPTY);
			});
			context.waitTicks(2);
		}
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/** Opens the notebook's map page, with or without a permit in the inventory and with adventure.surveyMaps on or off. */
	private static void openSpots(Session s, boolean permit, boolean surveyMaps) {
		ClientGameTestContext context = s.context;
		context.setScreen(() -> null);
		s.world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			Market market = market(server, s.stall);
			TradeExpansionConfig.get().adventure.surveyMaps = surveyMaps;
			LedgerService.notePrices(player, market, MarketUpkeep.touch(player.level(), market));
			player.getInventory().setItem(20, permit ? new ItemStack(ModItems.SETTLEMENT_PERMIT) : ItemStack.EMPTY);
			LedgerService.send(player, true);
		});
		context.waitForScreen(NotebookScreen.class);
		context.waitTicks(2);
		clickWidget(context, text(S + "tab.survey"));
		context.waitTicks(2);
		mouseAway(context);
	}

	/** Points at the mark of {@code spot}; returns the tooltip. */
	private static String pointAt(ClientGameTestContext context, NotebookS2C.SpotView spot) {
		int[] at = context.computeOnClient(c -> {
			NotebookScreen n = (NotebookScreen) c.gui.screen();
			NotebookS2C.SurveyView view = ((NotebookS2C) get(n, "data")).survey();
			return new int[] {(int) call(n, "surveyX") + (int) call(n, "surveyPixel", spot.x(), call(n, "surveyW"), view.x()),
					(int) call(n, "surveyY") + (int) call(n, "surveyPixel", spot.z(), call(n, "surveyH"), view.z())};
		});
		moveTo(context, at[0], at[1]);
		context.waitTicks(2);
		return String.join("", strings(ClientDisplayCases.tip(context)));
	}

	/** Selects a category of the encyclopedia and scrolls the list to its end (where the antiques are). */
	private static void selectCategory(NotebookScreen screen, Identifier id) {
		var data = (com.akf.tradeexpansion.network.NotebookS2C) get(screen, "data");
		int index = data.encyclopedia().stream().map(com.akf.tradeexpansion.network.NotebookS2C.CategoryView::id).toList().indexOf(id);
		check(index >= 0, "no category %s", id);
		ClientUtil.set(screen, "category", index);
		ClientUtil.set(screen, "categoryScroll", 100); // clamped when drawn
	}

	@SuppressWarnings("unchecked")
	private static <T> java.util.Set<T> ledgerField(Ledger.Book book, String name) {
		try {
			java.lang.reflect.Field f = Ledger.Book.class.getDeclaredField(name);
			f.setAccessible(true);
			return (java.util.Set<T>) f.get(book);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void ledgerSet(Ledger.Book book, String name, Object value) {
		try {
			java.lang.reflect.Field f = Ledger.Book.class.getDeclaredField(name);
			f.setAccessible(true);
			f.set(book, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String name(Identifier goods) {
		var def = GoodsCatalog.get(goods);
		return def == null ? "" : new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(def.item())).getHoverName().getString();
	}

	private static LayoutCheck.Panel panel(Object screen) {
		int left = (int) get(screen, "left");
		int top = (int) get(screen, "top");
		return new LayoutCheck.Panel(left, top, left + (int) get(screen, "panelW"), top + (int) get(screen, "panelH"));
	}
}
