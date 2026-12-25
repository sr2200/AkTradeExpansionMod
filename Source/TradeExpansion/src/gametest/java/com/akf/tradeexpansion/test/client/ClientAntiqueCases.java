package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.AntiqueAppraisalS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static com.akf.tradeexpansion.test.client.ClientSurveyCases.openQuest;
import static com.akf.tradeexpansion.test.client.ClientSurveyCases.resize;
import static com.akf.tradeexpansion.test.client.ClientSurveyCases.showRow;
import static com.akf.tradeexpansion.test.client.ClientSurveyCases.squeeze;
import static com.akf.tradeexpansion.test.client.ClientSurveyCases.text;
import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** AB-21 (v1.65): the appraiser's row of the request tab (checklist 63-57, 63-60). */
final class ClientAntiqueCases {
	private static final String A = "screen.ak_trade_expansion.quest.antiques";

	private ClientAntiqueCases() {
	}

	/**
	 * In a village of learning, "骨董品の鑑定" is the last row of the request tab; selected, the panel shows the appraisal
	 * of a whole set (3 antiques, 1 set, 1,912c) and "骨董品を売る" sells it. The row and the panel fit at every size in
	 * both languages.
	 */
	static void appraisal(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		List<String> problems = new ArrayList<>();
		AtomicReference<Map<String, Integer>> oldWork = new AtomicReference<>();
		AtomicReference<Map<String, Integer>> oldSkilled = new AtomicReference<>();
		try {
			long marketId = s.world.getServer().computeOnServer(server -> {
				Market market = market(server, s.stall);
				oldWork.set(Map.copyOf(market.villageWork()));
				oldSkilled.set(Map.copyOf(market.villageSkilled()));
				market.setVillageWork(Map.of("librarian", 6), Map.of());
				removeAntiques(server);
				var inventory = player(server).getInventory();
				inventory.setItem(20, new ItemStack(ModItems.ANTIQUE_GOBLET));
				inventory.setItem(21, new ItemStack(ModItems.ANTIQUE_SCARAB));
				inventory.setItem(22, new ItemStack(ModItems.ANTIQUE_TABLET));
				MarketRegistry.get(server).setDirty();
				return market.id();
			});
			MarketScreen screen = openQuest(s);
			check(snapshot(context, screen).antiques().isPresent(), "the snapshot has no appraiser");
			int y = showRow(context, screen, lastRow(context, screen));
			mouseAway(context);
			String label = text(A);
			List<String> row = strings(rowTexts(TextRecorder.capture(context), y));
			check(row.stream().anyMatch(t -> label.startsWith(t.replace("…", "")) && t.length() >= 3), "the last row does not say \"%s\": %s", label, row);
			clickAt(context, listX(context, screen) + 60, y + 8);
			mouseAway(context);
			check(waitClient(context, c -> get(screen, "antiqueAppraisal") != null, 100), "no appraisal arrived");
			AntiqueAppraisalS2C a = context.computeOnClient(c -> (AntiqueAppraisalS2C) get(screen, "antiqueAppraisal"));
			check(a.items() == 3 && a.sets() == 1 && a.price() == 1912, "the appraisal is %s", a);
			context.waitTicks(2);
			String panel = ClientBankQuestCases.panel(context, screen);
			for (String expected : List.of(text(A + ".set", "1.5"), text(A + ".left", a.left()), text(A + ".items", 3), text(A + ".sets", 1),
					text("screen.ak_trade_expansion.quest.survey.price", CoinItem.formatCopper(1912)))) {
				check(panel.contains(squeeze(expected)), "the panel does not say \"%s\": %s", expected, panel);
			}
			screenshot(context, result, "63-57_antiques_selected");
			clickWidget(context, text(A + ".sell"));
			check(waitClient(context, c -> {
				AntiqueAppraisalS2C after = (AntiqueAppraisalS2C) get(screen, "antiqueAppraisal");
				return after != null && after.items() == 0;
			}, 100), "the antiques were not sold");
			int held = s.world.getServer().computeOnServer(server -> {
				int n = 0;
				for (var item : ModItems.ANTIQUES) n += player(server).getInventory().countItem(item);
				return n;
			});
			check(held == 0, "%d antiques left after the sale", held);
			context.waitTicks(2);
			screenshot(context, result, "63-57_antiques_sold");
			context.setScreen(() -> null);

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : ClientSurveyCases.SIZES) {
					resize(context, size);
					for (AntiqueAppraisalS2C shown : List.of(new AntiqueAppraisalS2C(marketId, 12, 4, 12_345, 988), new AntiqueAppraisalS2C(marketId, 0, 0, 0, 6),
							new AntiqueAppraisalS2C(marketId, 0, 0, 0, 0))) {
						MarketScreen sized = openQuest(s);
						showRow(context, sized, lastRow(context, sized));
						context.runOnClient(c -> {
							set(sized, "selectedAntiques", true);
							set(sized, "antiqueAppraisal", shown);
							call(sized, "updateButtons");
						});
						context.waitTicks(2);
						String where = String.format("%s %dx%d GUI %s antiques %d of %d", language, size[0], size[1], size[2] == 0 ? "auto" : size[2],
								shown.items(), shown.left());
						ClientChecklistTests.checkLayout(context, result, where, size == ClientSurveyCases.SIZES[0], problems, null);
						context.setScreen(() -> null);
					}
				}
			}
		} finally {
			resize(context, new int[] {854, 480, 0});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				if (oldWork.get() != null) market(server, s.stall).setVillageWork(oldWork.get(), oldSkilled.get());
				removeAntiques(server);
				MarketRegistry.get(server).setDirty();
			});
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/** The appraiser's row is the last one of the list. */
	private static int lastRow(ClientGameTestContext context, MarketScreen screen) {
		MarketSnapshotS2C snapshot = snapshot(context, screen);
		return snapshot.requests().size() + snapshot.maps().size() + (snapshot.survey().isPresent() ? 1 : 0);
	}

	private static void removeAntiques(MinecraftServer server) {
		var inventory = player(server).getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (ModItems.ANTIQUES.contains(inventory.getItem(i).getItem())) inventory.setItem(i, ItemStack.EMPTY);
		}
	}
}
