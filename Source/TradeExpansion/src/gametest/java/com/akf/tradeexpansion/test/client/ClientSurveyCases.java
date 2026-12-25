package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.adventure.SurveyData;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.MapAppraisalS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** AB-20 (v1.62): the surveyed maps row of the request tab (checklist 63-49, 63-50). */
final class ClientSurveyCases {
	private static final String S = "screen.ak_trade_expansion.";
	static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 2}, {1920, 1080, 4}};

	private ClientSurveyCases() {
	}

	static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	static String squeeze(String s) {
		return s.replaceAll("\\s", "").replace("…", "");
	}

	/**
	 * With a cartographer in the village, "測量した地図の買い取り" is the last row of the request tab; selected, the panel
	 * shows the prices and the appraisal of the walked map the player holds (1 map, 64 chunks, about 1.75 times 32c: it is of land 1,500 blocks away, v1.69) and "地図を売る"
	 * sells it. The row and the panel fit at every size in both languages.
	 */
	static void survey(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		List<String> problems = new ArrayList<>();
		Map<String, Integer>[] oldWork = new Map[1];
		Map<String, Integer>[] oldSkilled = new Map[1];
		try {
			long marketId = s.world.getServer().computeOnServer(server -> {
				Market market = market(server, s.stall);
				oldWork[0] = Map.copyOf(market.villageWork());
				oldSkilled[0] = Map.copyOf(market.villageSkilled());
				market.setVillageWork(Map.of("cartographer", 1), Map.of());
				SurveyData.get(server).clear();
				ServerPlayer player = player(server);
				removeMaps(player);
				ItemStack map = MapItem.create(player.level(), market.center().getX() + 1500, s.stall.getZ(), (byte) 0, false, false);
				java.util.Arrays.fill(MapItem.getSavedData(map, player.level()).colors, (byte) 5);
				player.getInventory().setItem(20, map);
				MarketRegistry.get(server).setDirty();
				return market.id();
			});
			MarketScreen screen = openQuest(s);
			MarketSnapshotS2C snapshot = snapshot(context, screen);
			check(snapshot.survey().isPresent(), "the snapshot does not say that the market buys maps");
			int index = snapshot.requests().size() + snapshot.maps().size();
			int y = showRow(context, screen, index);
			mouseAway(context);
			List<String> row = strings(rowTexts(TextRecorder.capture(context), y));
			String label = text(S + "quest.survey");
			check(row.stream().anyMatch(t -> label.startsWith(t.replace("…", "")) && t.length() >= 3), "the last row does not say \"%s\": %s", label, row);
			clickAt(context, listX(context, screen) + 60, y + 8);
			mouseAway(context);
			check(waitClient(context, c -> get(screen, "appraisal") != null, 100), "no appraisal arrived");
			MapAppraisalS2C appraisal = context.computeOnClient(c -> (MapAppraisalS2C) get(screen, "appraisal"));
			check(appraisal.maps() == 1 && appraisal.chunks() == 64 && appraisal.price() >= 53 && appraisal.price() <= 58
					&& appraisal.multiplier() > 1.68 && appraisal.multiplier() < 1.82, "the appraisal is %s", appraisal);
			context.waitTicks(2);
			String panel = ClientBankQuestCases.panel(context, screen);
			String price = squeeze(text(S + "quest.survey.price", CoinItem.formatCopper(appraisal.price())));
			check(panel.contains(price), "the panel does not say \"%s\": %s", price, panel);
			String far = squeeze(text(S + "quest.survey.far", java.math.BigDecimal.valueOf(appraisal.multiplier())
					.setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()));
			check(panel.contains(far), "the panel does not say \"%s\": %s", far, panel);
			String rate = squeeze(text(S + "quest.survey.rate", CoinItem.formatCopper(50)));
			check(panel.contains(rate), "the panel does not say \"%s\": %s", rate, panel);
			String chunks = squeeze(text(S + "quest.survey.chunks", 64));
			check(panel.contains(chunks), "the panel does not say \"%s\": %s", chunks, panel);
			screenshot(context, result, "63-49_survey_selected");
			String sellLabel = text(S + "quest.survey.sell");
			Button sell = context.computeOnClient(c -> (Button) get(screen, "sellMapsButton"));
			check(sell.isVisible() && sell.active, "\"%s\" cannot be pressed", sellLabel);
			clickWidget(context, sellLabel);
			check(waitClient(context, c -> {
				MapAppraisalS2C a = (MapAppraisalS2C) get(screen, "appraisal");
				return a != null && a.maps() == 0;
			}, 100), "the appraisal after the sale is %s", context.<String, RuntimeException>computeOnClient(c -> String.valueOf(get(screen, "appraisal"))));
			int maps = s.world.getServer().computeOnServer(server -> player(server).getInventory().countItem(Items.FILLED_MAP));
			check(maps == 0, "%d maps left after the sale", maps);
			context.waitTicks(2);
			panel = ClientBankQuestCases.panel(context, screen);
			String none = squeeze(text(S + "quest.survey.none")).substring(0, 6);
			check(panel.contains(none), "the panel after the sale does not say \"%s\": %s", none, panel);
			screenshot(context, result, "63-50_survey_sold");
			context.setScreen(() -> null);

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size);
					MarketScreen sized = openQuest(s);
					MarketSnapshotS2C snap = snapshot(context, sized);
					showRow(context, sized, snap.requests().size() + snap.maps().size());
					context.runOnClient(c -> {
						set(sized, "selectedSurvey", true);
						set(sized, "appraisal", new MapAppraisalS2C(marketId, 12, 12_345, 21_604, 3.55));
						call(sized, "updateButtons");
					});
					context.waitTicks(2);
					String where = String.format("%s %dx%d GUI %s survey", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					ClientChecklistTests.checkLayout(context, result, where, size == SIZES[0], problems, null);
					context.setScreen(() -> null);
				}
			}
		} finally {
			resize(context, new int[] {854, 480, 0});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				Market market = market(server, s.stall);
				if (oldWork[0] != null) market.setVillageWork(oldWork[0], oldSkilled[0]);
				SurveyData.get(server).clear();
				removeMaps(player(server));
				MarketRegistry.get(server).setDirty();
			});
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static void removeMaps(ServerPlayer player) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i).is(Items.FILLED_MAP)) inventory.setItem(i, ItemStack.EMPTY);
		}
	}

	static MarketScreen openQuest(Session s) {
		MarketScreen screen = ClientDisplayCases.reopen(s);
		s.context.clickScreenButton(S + "tab.quest");
		s.context.waitTicks(2);
		return screen;
	}

	/** Scrolls row {@code index} of the request tab into view; returns its top in GUI pixels. */
	static int showRow(ClientGameTestContext context, MarketScreen screen, int index) {
		int total = context.computeOnClient(c -> (Integer) call(screen, "rowCount"));
		int rows = context.computeOnClient(c -> (Integer) get(screen, "rows"));
		int scroll = Math.max(0, Math.min(index, total - rows));
		context.runOnClient(c -> set(screen, "scroll", scroll));
		context.waitTicks(2);
		return context.computeOnClient(c -> topPos(screen)) + constant(MarketScreen.class, "LIST_Y") + (index - scroll) * constant(MarketScreen.class, "ROW_H");
	}

	static void resize(ClientGameTestContext context, int[] size) {
		context.getInput().resizeWindow(size[0], size[1]);
		context.runOnClient(client -> {
			client.options.guiScale().set(size[2]);
			client.resizeGui();
		});
		context.waitTicks(3);
	}
}
