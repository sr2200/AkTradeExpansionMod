package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.adventure.AdventureNames;
import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.RequestView;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Client cases of the adventures (design AB, checklist 63): the bounty and exploration requests in the quest tab and
 * the adventure news on the board. The requests and feats are added on the server and removed at the end.
 */
final class ClientAdventureCases {
	private ClientAdventureCases() {
	}

	private static final String S = "screen.ak_trade_expansion.";
	private static final Identifier PYRAMID = Identifier.withDefaultNamespace("desert_pyramid");
	private static final Identifier OUTPOST = Identifier.withDefaultNamespace("pillager_outpost");
	/** QuestTab.COLOR_ADVENTURE. */
	private static final int RGB_ADVENTURE = 0xFFD27F;
	/** The player name of the feats of this case (other feats are left alone). */
	private static final String HERO = "AdventureTester";
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 1}, {1920, 1080, 2}, {1920, 1080, 3}, {1920, 1080, 4}};

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static String squeeze(String s) {
		return s.replaceAll("\\s", "").replace("…", "");
	}

	/**
	 * 63-1 / 63-8: an exploration request the player accepted and did, and a bounty nobody accepted, are listed in the
	 * quest tab with their titles in yellow and their rewards; selected, the panel says that the exploration is done, and
	 * for the bounty that accepting gives a map. Then both selected at every size, and the board with a feat of each
	 * kind, in Japanese and English.
	 */
	static void requests(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		List<String> problems = new ArrayList<>();
		try {
			int[] ids = s.world.getServer().computeOnServer(server -> {
				Market market = market(server, stall);
				long now = MarketClock.now(server.overworld());
				UUID me = player(server).getUUID();
				Request explore = Request.adventure(market.takeRequestId(), PYRAMID, 1, 450, now + 5 * PriceModel.TICKS_PER_DAY, 2,
						new Request.Adventure(Request.Adventure.Kind.EXPLORE, stall.offset(-700, 0, 300)).markDone(me)).accept(me);
				Request bounty = Request.adventure(market.takeRequestId(), OUTPOST, 5, 25_200, now + 5 * PriceModel.TICKS_PER_DAY, 2,
						new Request.Adventure(Request.Adventure.Kind.BOUNTY, stall.offset(900, 0, -1200)));
				market.requests().addFirst(bounty);
				market.requests().addFirst(explore);
				long today = AdventureService.day(now);
				market.feats().add(new Feat(Feat.Kind.DISCOVERY, HERO, today, Optional.empty()));
				market.feats().add(new Feat(Feat.Kind.RAID, HERO, today, Optional.empty()));
				market.feats().add(new Feat(Feat.Kind.BOUNTY, HERO, today - 1, Optional.of(OUTPOST)));
				market.feats().add(new Feat(Feat.Kind.EXPLORE, HERO, today - 2, Optional.of(PYRAMID)));
				MarketRegistry.get(server).setDirty();
				return new int[] {explore.id(), bounty.id()};
			});
			MarketScreen screen = openTab(s, "tab.quest");
			for (int id : ids) {
				RequestView r = ClientBankQuestCases.request(context, screen, id);
				check(r.request().isAdventure(), "the adventure request %d arrived without its adventure: %s", id, r.request());
				String title = AdventureNames.title(r.request()).getString();
				List<TextRecorder.Text> row = ClientBankQuestCases.requestRow(context, screen, id);
				TextRecorder.Text head = row.stream().filter(t -> t.text().length() >= 2 && title.startsWith(t.text().replace("…", ""))).findFirst()
						.orElseThrow(() -> new AssertionError("the row does not say \"" + title + "\": " + strings(row)));
				check((head.color() & 0xFFFFFF) == RGB_ADVENTURE, "the adventure row is %06X, not yellow", head.color() & 0xFFFFFF);
				check(strings(row).contains(CoinItem.formatCopper(r.request().reward())), "the row has no reward %s: %s",
						CoinItem.formatCopper(r.request().reward()), strings(row));
			}
			screenshot(context, result, "63-1_adventure_rows");
			ClientBankQuestCases.selectRequest(context, screen, ids[0]);
			String panel = squeeze(ClientBankQuestCases.panel(context, screen));
			String done = squeeze(text(S + "quest.adventure.done"));
			check(panel.contains(done.substring(0, Math.min(done.length(), 8))), "the panel of the done exploration does not say \"%s\": %s", done, panel);
			screenshot(context, result, "63-3_explore_done");
			ClientBankQuestCases.selectRequest(context, screen, ids[1]);
			panel = squeeze(ClientBankQuestCases.panel(context, screen));
			String hint = squeeze(text(S + "quest.adventure.hint.bounty", 5));
			check(panel.contains(hint.substring(0, Math.min(hint.length(), 8))), "the panel of the bounty does not say \"%s\": %s", hint, panel);
			screenshot(context, result, "63-1_bounty_selected");
			context.setScreen(() -> null);

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen sized = openTab(s, "tab.quest");
				ClientBankQuestCases.request(context, sized, ids[0]);
				for (int[] size : SIZES) {
					resize(context, size);
					for (int id : ids) {
						ClientBankQuestCases.showRequest(context, sized, id);
						context.runOnClient(c -> {
							set(sized, "selectedRequest", id);
							call(sized, "updateButtons");
						});
						String where = String.format("%s %dx%d GUI %s quests(adventure %d)", language, size[0], size[1], size[2] == 0 ? "auto" : size[2], id);
						ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					}
					if (language.equals("en_us") && size == SIZES[0]) screenshot(context, result, "63-8_adventure_en");
				}
				context.setScreen(() -> null);
				MarketScreen board = openTab(s, "tab.board");
				BoardS2C b = ClientDisplayCases.board(context, board);
				long mine = b.feats().stream().filter(f -> f.player().equals(HERO)).count();
				check(mine == 4, "the board has %d feats of the case, not 4: %s", mine, b.feats());
				int first = b.events().size() + b.moves().size();
				for (int[] size : SIZES) {
					resize(context, size);
					context.runOnClient(c -> set(board, "scroll", first));
					String where = String.format("%s %dx%d GUI %s board(feats)", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					if (size == SIZES[0]) screenshot(context, result, "63-7_board_feats_" + language);
				}
				context.setScreen(() -> null);
			}
		} finally {
			resetWindow(context);
			s.world.getServer().runOnServer(server -> {
				MarketRegistry registry = MarketRegistry.get(server);
				for (Market m : registry.all()) {
					m.requests().removeIf(Request::isAdventure);
					m.feats().removeIf(f -> f.player().equals(HERO));
				}
				registry.setDirty();
			});
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static MarketScreen openTab(Session s, String tab) {
		MarketScreen screen = ClientDisplayCases.reopen(s);
		s.context.clickScreenButton(S + tab);
		s.context.waitTicks(2);
		return screen;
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
}
