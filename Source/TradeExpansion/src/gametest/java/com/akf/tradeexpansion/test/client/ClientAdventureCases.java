package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.adventure.CollectorRequests;
import com.akf.tradeexpansion.adventure.AdventureNames;
import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.market.MarketUpkeep;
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
	/** QuestTab.COLOR_RELIEF. */
	private static final int RGB_RELIEF = 0x9FE09F;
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
						// v1.42: with an extra (a long template name) on the panel and the "report with items" button
						Request.Adventure.explore(stall.offset(-700, 0, 300), Optional.of(new Request.Adventure.Bonus(
								Identifier.withDefaultNamespace("wayfinder_armor_trim_smithing_template"), 1, 225))).markDone(me)).accept(me);
				Request bounty = Request.adventure(market.takeRequestId(), OUTPOST, 5, 25_200, now + 5 * PriceModel.TICKS_PER_DAY, 2,
						new Request.Adventure(Request.Adventure.Kind.BOUNTY, stall.offset(900, 0, -1200)));
				// AB-7 (v1.36): a relief request the player brought part of
				Identifier good = market.goods().keySet().iterator().next();
				Request relief = Request.relief(market.takeRequestId(), good, 40, 1_440, now + 3 * PriceModel.TICKS_PER_DAY)
						.withRelief(Request.Relief.EMPTY.add(me, "me", 12));
				market.requests().addFirst(relief);
				// AB-9 (v1.37): a collector's request with a long title (a trim template gets its pattern's name)
				net.minecraft.world.item.Item template = net.minecraft.world.item.Items.COAST_ARMOR_TRIM_SMITHING_TEMPLATE;
				Identifier templateId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(template);
				Request collector = Request.custom(market.takeRequestId(), CollectorRequests.KIND,
						new Request.Custom(templateId.toString(), net.minecraft.network.chat.Component.translatable(
								"quest.ak_trade_expansion.collector.title", CollectorRequests.name(template)), templateId),
						1, 675, now + 5 * PriceModel.TICKS_PER_DAY, 2);
				market.requests().addFirst(collector);
				// AB-10 (v1.38): a relic request the player accepted (none of the relic in hand)
				Request relic = Request.adventure(market.takeRequestId(), Identifier.withDefaultNamespace("mansion"), 1, 1_260,
						now + 5 * PriceModel.TICKS_PER_DAY, 3, Request.Adventure.relic(stall.offset(-1500, 0, 800),
								Identifier.withDefaultNamespace("vex_armor_trim_smithing_template"))).accept(me);
				market.requests().addFirst(relic);
				// AB-22 (v1.71): an expedition the player accepted, and the news of a find
				Request expedition = Request.adventure(market.takeRequestId(), Identifier.withDefaultNamespace("bastion_remnant"), 1, 500,
						now + 5 * PriceModel.TICKS_PER_DAY, 2, Request.Adventure.expedition(market.center(),
								Identifier.parse("ak_spare_earth:resource_nether"))).accept(me);
				market.requests().addFirst(expedition);
				// v2.25: one nobody accepted, in the other resource world
				Request open = Request.adventure(market.takeRequestId(), Identifier.withDefaultNamespace("ancient_city"), 1, 500,
						now + 5 * PriceModel.TICKS_PER_DAY, 2, Request.Adventure.expedition(market.center(), Identifier.parse("ak_spare_earth:resource")));
				market.requests().addFirst(open);
				market.feats().add(new Feat(Feat.Kind.EXPEDITION, HERO, AdventureService.day(now), Optional.of(Identifier.withDefaultNamespace("trial_chambers")), 12));
				market.requests().addFirst(bounty);
				market.requests().addFirst(explore);
				// AB-8: a rumour of the other market (400 blocks east) when there is one (the case placement_hint founds it)
				TradeExpansionConfig config = ConfigManager.copy(TradeExpansionConfig.get());
				config.board.radius = 300;
				ConfigManager.apply(config);
				MarketRegistry.get(server).all().stream().filter(m -> m != market && m.dimension().equals(market.dimension())).findFirst()
						.ifPresent(far -> {
							MarketUpkeep.touch(server.overworld(), far);
							if (far.shortages().isEmpty()) far.shortages().put(far.goods().keySet().iterator().next(), 1.5);
						});
				long today = AdventureService.day(now);
				market.feats().add(new Feat(Feat.Kind.DISCOVERY, HERO, today, Optional.empty()));
				market.feats().add(new Feat(Feat.Kind.RAID, HERO, today, Optional.empty()));
				market.feats().add(new Feat(Feat.Kind.BOUNTY, HERO, today - 1, Optional.of(OUTPOST)));
				market.feats().add(new Feat(Feat.Kind.EXPLORE, HERO, today - 2, Optional.of(PYRAMID)));
				market.feats().add(new Feat(Feat.Kind.SURVEY, HERO, today, Optional.of(Identifier.withDefaultNamespace("the_nether")), 1_234));
				MarketRegistry.get(server).setDirty();
				return new int[] {explore.id(), bounty.id(), relief.id(), collector.id(), relic.id(), expedition.id(), open.id()};
			});
			MarketScreen screen = openTab(s, "tab.quest");
			for (int id : new int[] {ids[0], ids[1]}) {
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
			// AB-7: the relief request: "救援：○○ ×28" in green, and what was gathered in the panel
			RequestView relief = ClientBankQuestCases.request(context, screen, ids[2]);
			check(relief.request().isRelief() && relief.request().left() == 28, "the relief request arrived as %s", relief.request());
			List<TextRecorder.Text> reliefRow = ClientBankQuestCases.requestRow(context, screen, ids[2]);
			TextRecorder.Text reliefHead = reliefRow.stream().filter(t -> t.text().startsWith(text(S + "quest.relief", "").substring(0, 2)))
					.findFirst().orElseThrow(() -> new AssertionError("the relief row does not start with \"救援\": " + strings(reliefRow)));
			check((reliefHead.color() & 0xFFFFFF) == RGB_RELIEF, "the relief row is %06X, not green", reliefHead.color() & 0xFFFFFF);
			check(reliefHead.text().contains("28") || strings(reliefRow).contains("×28"), "the relief row does not say ×28: %s", strings(reliefRow));
			ClientBankQuestCases.selectRequest(context, screen, ids[2]);
			panel = squeeze(ClientBankQuestCases.panel(context, screen));
			check(panel.contains(squeeze(text(S + "quest.relief.gathered", 12, 40))), "the relief panel does not say 12 / 40: %s", panel);
			check(panel.contains(squeeze(text(S + "quest.relief.mine", 12))), "the relief panel does not say what I brought: %s", panel);
			screenshot(context, result, "63-10_relief_selected");
			// AB-9: the collector's request: "収集家：鍛冶型（海岸の装飾）" with its reward
			List<TextRecorder.Text> collectorRow = ClientBankQuestCases.requestRow(context, screen, ids[3]);
			String collectorHead = text("quest.ak_trade_expansion.collector.title", "").substring(0, 3);
			check(collectorRow.stream().anyMatch(t -> t.text().startsWith(collectorHead)), "the collector row does not start with \"%s\": %s",
					collectorHead, strings(collectorRow));
			check(strings(collectorRow).contains(CoinItem.formatCopper(675)), "the collector row has no reward: %s", strings(collectorRow));
			ClientBankQuestCases.selectRequest(context, screen, ids[3]);
			screenshot(context, result, "63-16_collector_selected");
			// AB-10: the relic request: its title, and how many relics are in hand
			RequestView relicView = ClientBankQuestCases.request(context, screen, ids[4]);
			check(relicView.request().adventure().flatMap(a -> a.relic()).isPresent(), "the relic request arrived as %s", relicView.request());
			ClientBankQuestCases.selectRequest(context, screen, ids[4]);
			panel = squeeze(ClientBankQuestCases.panel(context, screen));
			check(panel.contains(squeeze(text(S + "quest.adventure.relics", 0, 1))), "the relic panel does not say 0 / 1: %s", panel);
			screenshot(context, result, "63-17_relic_selected");
			// AB-22: the expedition tells the resource world instead of a direction
			ClientBankQuestCases.selectRequest(context, screen, ids[5]);
			panel = squeeze(ClientBankQuestCases.panel(context, screen));
			String where22 = squeeze(text(S + "quest.adventure.expedition.where", AdventureNames.dimension(Identifier.parse("ak_spare_earth:resource_nether")).getString()));
			check(panel.contains(where22), "the expedition panel does not say %s: %s", where22, panel);
			screenshot(context, result, "69-7_expedition_selected");
			context.setScreen(() -> null);
			for (String language : List.of("en_us", ClientChecklistTests.LANGUAGE)) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen shown = openTab(s, "tab.quest");
				howToEnter(context, result, shown, ids[5], "quest.adventure.expedition.go", "ak_spare_earth:resource_nether", "69-26_accepted_" + language);
				howToEnter(context, result, shown, ids[6], "quest.adventure.hint.expedition", "ak_spare_earth:resource", "69-26_open_" + language);
				context.setScreen(() -> null);
			}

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
				check(mine == 6, "the board has %d feats of the case, not 6: %s", mine, b.feats());
				check(b.feats().stream().anyMatch(f -> f.kind() == BoardS2C.FeatNews.APPEAL), "no call for relief on the board: %s", b.feats());
				ClientDisplayCases.boardView(context, board, "NEWS");
				List<Record> news = ClientDisplayCases.newsRows(context, board);
				check(news.getFirst() instanceof BoardS2C.FeatNews f && f.kind() == BoardS2C.FeatNews.APPEAL, "the call for relief is not the first news: %s", news);
				check(news.getLast() instanceof BoardS2C.FeatNews f && f.kind() < BoardS2C.FeatNews.APPEAL, "the feats are not the last news: %s", news);
				check(news.size() == b.feats().size() + b.events().size() + b.moves().size() + b.news().size(), "rows are missing: %s", news);
				for (int[] size : SIZES) {
					resize(context, size);
					context.runOnClient(c -> set(board, "scroll", 0));
					String where = String.format("%s %dx%d GUI %s board(feats)", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					if (size == SIZES[0]) screenshot(context, result, "63-7_board_feats_" + language);
					// the rows of the feats under the mouse: their tooltips fit
					int y = ClientDisplayCases.boardRowsY(context, board);
					int visible = context.computeOnClient(c -> (Integer) get(board, "rows")) - 1;
					int x = listX(context, board);
					int rowH = constant(MarketScreen.class, "ROW_H");
					for (int row = 0; row < news.size(); row++) {
						int scroll = Math.clamp(row, 0, Math.max(0, news.size() - visible));
						context.runOnClient(c -> set(board, "scroll", scroll));
						moveTo(context, x + 60, y + (row - scroll) * rowH + 8);
						context.waitTicks(2);
						try {
							ClientDisplayCases.tip(context);
						} catch (AssertionError e) {
							problems.add(where + " row " + row + ": " + e.getMessage());
						}
					}
					mouseAway(context);
				}
				context.setScreen(() -> null);
			}
		} finally {
			resetWindow(context);
			s.world.getServer().runOnServer(server -> {
				MarketRegistry registry = MarketRegistry.get(server);
				TradeExpansionConfig config = ConfigManager.copy(TradeExpansionConfig.get());
				config.board.radius = new TradeExpansionConfig.Board().radius;
				ConfigManager.apply(config);
				for (Market m : registry.all()) {
					m.requests().removeIf(r -> r.isAdventure() || r.isRelief());
					m.feats().removeIf(f -> f.player().equals(HERO));
				}
				registry.setDirty();
			});
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/** 69-26: the panel of an expedition says that a permit takes one there, and its tooltip how to use it. */
	private static void howToEnter(ClientGameTestContext context, CaseResult.Builder result, MarketScreen screen, int id, String key, String dimension, String picture) {
		ClientBankQuestCases.selectRequest(context, screen, id);
		String line = squeeze(text(S + key));
		TextRecorder.Text first = TextRecorder.capture(context).stream().filter(t -> t.x0() >= listX(context, screen) + 200)
				.filter(t -> squeeze(t.text()).length() >= 5 && line.startsWith(squeeze(t.text()))).findFirst()
				.orElseThrow(() -> new AssertionError("the panel does not say \"" + line + "\""));
		String tip = squeeze(String.join("", strings(ClientDisplayCases.hover(context, first))));
		String how = squeeze(AdventureNames.howToEnter(Identifier.parse(dimension)).getString());
		check(tip.contains(how), "the tooltip does not say how to enter (%s): %s", how, tip);
		screenshot(context, result, picture);
		mouseAway(context);
	}

	/** The longest name of what the collectors may want, in the language shown. */
	static String longestCollectorName() {
		return net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
				.filter(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).getPath().endsWith("_armor_trim_smithing_template"))
				.map(i -> CollectorRequests.name(i).getString()).max(java.util.Comparator.comparingInt(String::length)).orElseThrow();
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
