package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.Directions;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Resident;
import com.akf.tradeexpansion.market.ResidentService;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.RequestView;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import com.akf.tradeexpansion.villager.VillagerCoins;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Client cases of named residents outside the residents list (design Z-2 / Z-3): a resident's favour in the quest tab
 * (checklist 60-12), the board's news rows of residents who moved (60-8) and a friend's lower coin prices on a
 * villager's trade screen (60-11). The residents, the favour and the moves are added on the server and removed at the end.
 */
final class ClientResidentMoreCases {
	private ClientResidentMoreCases() {
	}

	private static final String NS = "ak_trade_expansion";
	private static final String S = "screen." + NS + ".";
	/** Name indices not used by other cases (ClientResidentCases uses 60 to 62). */
	private static final int ASKER = 63;
	private static final int MOVED_HERE = 64;
	private static final int MOVED_AWAY = 65;
	private static final int FRIEND = 66;
	private static final Set<Integer> NAMES = Set.of(ASKER, MOVED_HERE, MOVED_AWAY, FRIEND);
	/** Colors of QuestTab.COLOR_RESIDENT (a favour's row) and of BoardTab.extractMoveNews's headline. */
	private static final int RGB_FAVOUR = 0xFF9FE0;
	private static final int RGB_MOVE = 0x80C0FF;
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 1}, {1920, 1080, 2}, {1920, 1080, 3}, {1920, 1080, 4}};

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static String squeeze(String s) {
		return s.replaceAll("\\s", "").replace("…", "");
	}

	private static String name(int index) {
		return text(ResidentMath.nameKey(index));
	}

	private static void resize(ClientGameTestContext context, int[] size) {
		context.getInput().resizeWindow(size[0], size[1]);
		context.runOnClient(client -> {
			client.options.guiScale().set(size[2]);
			client.resizeGui();
		});
		context.waitTicks(3);
	}

	private static void resetWindow(ClientGameTestContext context) {
		context.getInput().resizeWindow(854, 480);
		context.runOnClient(client -> {
			client.options.guiScale().set(0);
			client.resizeGui();
		});
		ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
		mouseAway(context);
		context.setScreen(() -> null);
	}

	/** Removes this class's residents, moves and favours from every market. */
	private static void cleanUp(Session s) {
		s.world.getServer().runOnServer(server -> {
			MarketRegistry registry = MarketRegistry.get(server);
			for (Market m : registry.all()) {
				m.residents().removeIf(r -> NAMES.contains(r.name()));
				m.moves().removeIf(mv -> NAMES.contains(mv.name()));
				m.requests().removeIf(r -> r.resident().isPresent() && NAMES.contains(r.resident().get().name()));
			}
			registry.setDirty();
		});
	}

	private static void checkProblems(List<String> problems) {
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	// ---- 60-12 a resident's favour in the quest tab

	private static MarketScreen openQuests(Session s) {
		MarketScreen screen = ClientDisplayCases.reopen(s);
		s.context.clickScreenButton(S + "tab.quest");
		s.context.waitTicks(2);
		return screen;
	}

	/**
	 * 60-12: a favour a friend asked (a request with the resident) is listed in the quest tab as "○○の頼み：△△ ×N" in
	 * pink, and selected, the panel says "○○の頼みごと". Then the tab with the favour selected at
	 * every size, in Japanese and English.
	 */
	static void favour(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		List<String> problems = new ArrayList<>();
		try {
			int id = s.world.getServer().computeOnServer(server -> {
				Market market = market(server, stall);
				long now = MarketClock.now(server.overworld());
				Identifier good = market.regularGoods().stream().filter(g -> {
					GoodsDefinition def = GoodsCatalog.get(g);
					return def != null && def.unit() == 1 && def.components().isEmpty();
				}).findFirst().orElseThrow(() -> new AssertionError("no good for a favour"));
				Resident asker = Resident.newcomer(UUID.randomUUID(), ASKER, -1, now, Resident.Cause.INN, Optional.of(good))
						.withBond(new Resident.Bond(player(server).getUUID(), 35, now, ResidentService.day(now), 2));
				market.residents().add(asker);
				Request r = new Request(market.takeRequestId(), good, 3, 750, now + 3 * PriceModel.TICKS_PER_DAY, 1, List.of(),
						Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(new Request.Asker(asker.id(), ASKER)));
				market.requests().addFirst(r);
				MarketRegistry.get(server).setDirty();
				return r.id();
			});
			MarketScreen screen = openQuests(s);
			RequestView r = ClientBankQuestCases.request(context, screen, id);
			check(r.request().resident().isPresent() && r.request().resident().get().name() == ASKER, "the favour arrived without its resident: %s", r.request());
			String item = new ItemStack(BuiltInRegistries.ITEM.getValue(r.item())).getHoverName().getString();
			String label = text(S + "quest.resident", name(ASKER), item + " ×" + r.request().quantity());
			List<TextRecorder.Text> row = ClientBankQuestCases.requestRow(context, screen, id);
			TextRecorder.Text head = row.stream().filter(t -> t.text().length() >= 2 && label.startsWith(t.text().replace("…", ""))).findFirst()
					.orElseThrow(() -> new AssertionError("the favour's row does not say \"" + label + "\": " + strings(row)));
			check((head.color() & 0xFFFFFF) == RGB_FAVOUR, "the favour's row is %06X, not pink", head.color() & 0xFFFFFF);
			check(strings(row).contains(CoinItem.formatCopper(r.request().reward())), "the favour's row has no reward %s: %s",
					CoinItem.formatCopper(r.request().reward()), strings(row));
			screenshot(context, result, "60-12_favour_row");
			ClientBankQuestCases.selectRequest(context, screen, id);
			String panel = ClientBankQuestCases.panel(context, screen);
			String line = text(S + "quest.resident.panel", name(ASKER));
			// The line may be cut to the panel's width: its first part is there.
			String want = squeeze(line);
			check(panel.contains(want.substring(0, Math.min(want.length(), 8))), "the panel does not say \"%s\": %s", line, panel);
			screenshot(context, result, "60-12_favour_selected");
			context.setScreen(() -> null);

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen sized = openQuests(s);
				ClientBankQuestCases.request(context, sized, id);
				for (int[] size : SIZES) {
					resize(context, size);
					ClientBankQuestCases.showRequest(context, sized, id);
					context.runOnClient(c -> {
						set(sized, "selectedRequest", id);
						call(sized, "updateButtons");
					});
					String where = String.format("%s %dx%d GUI %s quests(favour)", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					if (language.equals("en_us") && size == SIZES[0]) screenshot(context, result, "60-12_favour_en");
				}
				context.setScreen(() -> null);
			}
		} finally {
			resetWindow(context);
			cleanUp(s);
		}
		checkProblems(problems);
	}

	// ---- 60-8 the board's news of residents who moved

	private static MarketScreen openBoard(Session s) {
		MarketScreen screen = ClientDisplayCases.reopen(s);
		s.context.clickScreenButton(S + "tab.board");
		s.context.waitTicks(2);
		return screen;
	}

	private static BoardS2C.MoveNews move(BoardS2C board, String who) {
		return board.moves().stream().filter(m -> m.name().getString().equals(who)).findFirst()
				.orElseThrow(() -> new AssertionError("the board has no move of " + who + ": " + board.moves()));
	}

	private static String when(BoardS2C.MoveNews n) {
		return n.daysAgo() <= 0 ? text(S + "board.move.today") : text(S + "board.move.days_ago", n.daysAgo());
	}

	private static String right(BoardS2C.MoveNews n) {
		String where = n.dx() == 0 && n.dz() == 0 ? text(S + "board.news.here")
				: text(S + "board.where", Directions.of(n.dx(), n.dz()), (int) Math.round(Math.sqrt((double) n.dx() * n.dx() + (double) n.dz() * n.dz())));
		return where + " " + when(n);
	}

	/** A move's row: "○○がBへ引っ越し" in light blue, where B is and when at the right, the two not on top of each other. */
	private static void checkRow(List<TextRecorder.Text> texts, int rowY, BoardS2C.MoveNews n, String what) {
		List<TextRecorder.Text> row = rowTexts(texts, rowY);
		String full = text(S + "board.move", n.name(), n.to());
		TextRecorder.Text head = row.stream().filter(t -> t.text().length() >= 2 && full.startsWith(t.text().replace("…", ""))).findFirst()
				.orElseThrow(() -> new AssertionError(what + ": the row does not say \"" + full + "\": " + strings(row)));
		check((head.color() & 0xFFFFFF) == RGB_MOVE, "%s: the headline is %06X, not light blue", what, head.color() & 0xFFFFFF);
		String r = right(n);
		TextRecorder.Text at = row.stream().filter(t -> t.text().equals(r)).findFirst()
				.orElseThrow(() -> new AssertionError(what + ": the row has no \"" + r + "\": " + strings(row)));
		check(head.x1() <= at.x0(), "%s: the headline (to x %d) runs into \"%s\" (from x %d)", what, head.x1(), r, at.x0());
	}

	private static void checkTooltip(List<TextRecorder.Text> tip, BoardS2C.MoveNews n, boolean listed, String what) {
		List<String> lines = new ArrayList<>(List.of(text(S + "board.move.tooltip", n.name(), n.from(), n.to(), when(n)), text(S + "board.move.reason")));
		if (listed) lines.add(text(S + "board.news.open"));
		String all = String.join("", strings(tip)), spaced = String.join(" ", strings(tip));
		for (String line : lines) check(all.contains(line) || spaced.contains(line), "%s: the tooltip has no \"%s\": %s", what, line, strings(tip));
	}

	/**
	 * 60-8: a resident who moved here from the market 400 blocks east today, and one who moved from here to that market
	 * two days ago. The board lists both (after the market events, newest first) with a bed: "○○がBへ引っ越し" in light
	 * blue, where B is and "今日" / "2日前" at the right; the tooltip says who moved from where to where and why, and a
	 * click on the move to the other market opens it. Then the board with both rows and their tooltips at every size,
	 * in Japanese and English.
	 */
	static void moves(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		List<String> problems = new ArrayList<>();
		try {
			s.world.getServer().runOnServer(server -> {
				Market home = market(server, stall);
				Market east = ClientDisplayCases.other(server, home);
				long today = ResidentService.day(MarketClock.now(server.overworld()));
				home.moves().add(new Resident.Move(MOVED_HERE, east.id(), today));
				east.moves().add(new Resident.Move(MOVED_AWAY, home.id(), today - 2));
				MarketRegistry.get(server).setDirty();
			});
			MarketScreen screen = openBoard(s);
			BoardS2C board = ClientDisplayCases.board(context, screen);
			BoardS2C.MoveNews here = move(board, name(MOVED_HERE)), away = move(board, name(MOVED_AWAY));
			ClientDisplayCases.boardView(context, screen, "NEWS");
			List<Record> rows = ClientDisplayCases.newsRows(context, screen);
			int first = rows.indexOf(here), second = rows.indexOf(away);
			check(first + 1 == second, "the moves are listed as %s: the newest is not first", board.moves().stream().map(m -> m.name().getString()).toList());
			check(here.dx() == 0 && here.dz() == 0 && here.daysAgo() == 0, "the move here is %d / %d away, %d days ago", here.dx(), here.dz(), here.daysAgo());
			check(away.daysAgo() == 2 && (away.dx() != 0 || away.dz() != 0), "the move away is %d / %d away, %d days ago", away.dx(), away.dz(), away.daysAgo());
			boolean awayListed = board.markets().stream().anyMatch(e -> e.id() == away.toId());
			check(awayListed, "the market 400 blocks east is not on the board");

			int listY = ClientDisplayCases.boardRowsY(context, screen);
			int rowH = constant(MarketScreen.class, "ROW_H");
			int x0 = listX(context, screen);
			context.runOnClient(c -> set(screen, "scroll", first));
			mouseAway(context);
			List<TextRecorder.Text> texts = TextRecorder.capture(context);
			checkRow(texts, listY, here, "moved here");
			checkRow(texts, listY + rowH, away, "moved away");
			moveTo(context, x0 + 60, listY + 8);
			context.waitTicks(2);
			checkTooltip(ClientDisplayCases.tip(context), here, board.markets().stream().anyMatch(e -> e.id() == here.toId()), "moved here");
			screenshot(context, result, "60-8_board_move_here");
			moveTo(context, x0 + 60, listY + rowH + 8);
			context.waitTicks(2);
			checkTooltip(ClientDisplayCases.tip(context), away, true, "moved away");
			screenshot(context, result, "60-8_board_move_away");
			clickAt(context, x0 + 60, listY + rowH + 8);
			mouseAway(context);
			long opened = context.computeOnClient(c -> (Long) get(screen, "boardMarket"));
			check(opened == away.toId(), "a click on the move opened market %d, not where the resident went (%d)", opened, away.toId());
			// v2.31: back to the news, not to the markets
			context.clickScreenButton(S + "board.back.news");
			context.waitTicks(2);
			check(context.computeOnClient(c -> (Long) get(screen, "boardMarket") == -1 && String.valueOf(get(get(screen, "boardTab"), "view")).equals("NEWS")),
					"the back button did not go back to the news");
			context.setScreen(() -> null);

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen sized = openBoard(s);
				ClientDisplayCases.boardView(context, sized, "NEWS");
				for (int[] size : SIZES) {
					resize(context, size);
					context.runOnClient(c -> set(sized, "scroll", first));
					String where = String.format("%s %dx%d GUI %s board(moves)", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					int y = ClientDisplayCases.boardRowsY(context, sized);
					int x = listX(context, sized);
					for (int row = 0; row < 2; row++) {
						moveTo(context, x + 60, y + row * rowH + 8);
						context.waitTicks(2);
						try {
							ClientDisplayCases.tip(context);
						} catch (AssertionError e) {
							problems.add(where + " row " + row + ": " + e.getMessage());
						}
					}
					if (language.equals("en_us") && size == SIZES[0]) screenshot(context, result, "60-8_board_moves_en");
					mouseAway(context);
				}
				context.setScreen(() -> null);
			}
		} finally {
			resetWindow(context);
			cleanUp(s);
		}
		checkProblems(problems);
	}

	// ---- 60-11 a friend's coin prices on the villager's trade screen

	static MerchantScreen openTrades(ClientGameTestContext context, BlockPos at) {
		// Closed as the player does (the server is told): a villager still trading with the player ignores the next click.
		context.runOnClient(c -> {
			if (c.player != null && c.gui.screen() instanceof MerchantScreen) c.player.closeContainer();
		});
		context.waitTicks(5);
		context.getInput().lookAt(at);
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitForScreen(MerchantScreen.class);
		context.waitTicks(10);
		mouseAway(context);
		return (MerchantScreen) context.computeOnClient(c -> c.gui.screen());
	}

	private static long[] prices(ClientGameTestContext context) {
		return context.computeOnClient(c -> new long[] {VillagerCoins.price(c.player, 0), VillagerCoins.price(c.player, 1),
				VillagerCoins.price(c.player, 2), VillagerCoins.price(c.player, 3)});
	}

	/**
	 * 60-11: the farmer of 12-1 (bread, an emerald trade and two bells) made a resident of the stall's market and an
	 * acquaintance (friendship level 1) of the player. Its trade screen then shows the bells' coin prices 5% lower
	 * (rounded up), in gold in their rows; the bread, a market good, keeps its price; the trade that pays emeralds still
	 * shows none.
	 */
	static void discount(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		context.setScreen(() -> null);
		BlockPos stall = s.stall;
		BlockPos feet = s.world.getServer().computeOnServer(server -> player(server).blockPosition());
		BlockPos at = feet.east(2);
		UUID id = ClientScreenCases.farmer(s, at);
		try {
			context.waitTicks(5);
			openTrades(context, at);
			long[] before = prices(context);
			check(before[0] > 0 && before[1] < 0 && before[2] > 0 && before[3] > 0, "the coin prices of the 4 trades are %s", java.util.Arrays.toString(before));
			double perLevel = s.world.getServer().computeOnServer(server -> {
				Market market = market(server, stall);
				long now = MarketClock.now(server.overworld());
				Resident friend = Resident.newcomer(id, FRIEND, -1, now, Resident.Cause.INN, Optional.empty())
						.withBond(new Resident.Bond(player(server).getUUID(), 15, now, Long.MIN_VALUE, 1));
				market.residents().add(friend);
				MarketRegistry.get(server).setDirty();
				return com.akf.tradeexpansion.config.TradeExpansionConfig.get().residents.tradeDiscountPerLevel;
			});
			MerchantScreen screen = openTrades(context, at);
			long[] after = prices(context);
			double multiplier = ResidentMath.tradeMultiplier(1, perLevel);
			check(multiplier < 1, "friendship level 1 gives no discount (residents.tradeDiscountPerLevel %s)", perLevel);
			check(after[0] == before[0], "the bread (a market good) costs %d with the friend, %d without", after[0], before[0]);
			check(after[1] < 0, "the emerald trade has a coin price %d with the friend", after[1]);
			for (int row : new int[] {2, 3}) {
				long expected = Math.max(1, (long) Math.ceil(before[row] * multiplier - 1e-9));
				check(after[row] == expected, "row %d costs %d with the friend, not %d (%d × %.2f)", row + 1, after[row], expected, before[row], multiplier);
			}
			// The lower prices are what the rows show.
			int left = context.computeOnClient(c -> leftPos(screen));
			int top = context.computeOnClient(c -> topPos(screen));
			List<TextRecorder.Text> texts = TextRecorder.capture(context);
			for (int row : new int[] {0, 2, 3}) {
				int y0 = top + 16 + row * 20;
				String price = CoinItem.formatCopper(after[row]);
				List<TextRecorder.Text> inRow = texts.stream().filter(t -> t.x1() > left + 5 && t.x0() < left + 93 && t.y0() >= y0 && t.y0() < y0 + 20).toList();
				check(inRow.stream().anyMatch(t -> t.text().equals(price) && (t.color() & 0xFFFFFF) == 0xFFD700), "row %d does not show %s in gold: %s",
						row + 1, price, strings(inRow));
			}
			screenshot(context, result, "60-11_friend_prices");
		} finally {
			context.runOnClient(c -> {
				if (c.player != null && c.gui.screen() instanceof MerchantScreen) c.player.closeContainer();
			});
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				var v = server.overworld().getEntity(id);
				if (v != null) v.discard();
			});
			cleanUp(s);
			context.waitTicks(2);
		}
	}
}
