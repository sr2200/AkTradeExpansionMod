package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.ResidentService;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** AD (v1.54): the trade screen of a settlement (checklist 65-8). */
final class ClientSettlementCases {
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 2}, {1920, 1080, 4}};

	private ClientSettlementCases() {
	}

	private static String squeeze(String s) {
		return s.replaceAll("\\s", "");
	}

	/**
	 * The stall's market as a settlement (set on the server, with more villagers needed so that it stays one): the title
	 * says "Settlement", and its tooltip tells how many beds and villagers it has and needs, at every size and in both languages.
	 */
	static void title(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		List<String> problems = new ArrayList<>();
		int needed = s.world.getServer().computeOnServer(server -> {
			TradeExpansionConfig.Market config = TradeExpansionConfig.get().market;
			int before = config.newMarketMinVillagers;
			config.newMarketMinVillagers = 50;
			Market market = market(server, stall);
			long today = ResidentService.day(MarketClock.now(server.overworld()));
			market.setSettlement(new Market.Settlement(player(server).getUUID(), "test", today, today, Long.MIN_VALUE));
			return before;
		});
		try {
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen screen = ClientDisplayCases.reopen(s);
				check(snapshot(context, screen).settlement().isPresent(), "the snapshot has no settlement");
				String level = Component.translatable("market_level.ak_trade_expansion.settlement").getString();
				check(screen.getTitle().getString().contains(level), "the title \"%s\" does not say %s", screen.getTitle().getString(), level);
				for (int[] size : SIZES) {
					context.getInput().resizeWindow(size[0], size[1]);
					context.runOnClient(client -> {
						client.options.guiScale().set(size[2]);
						client.resizeGui();
					});
					context.waitTicks(3);
					moveTo(context, leftPos(screen) + 20, topPos(screen) + 9);
					context.waitTicks(2);
					var view = snapshot(context, screen).settlement().orElseThrow();
					List<TextRecorder.Text> texts = TextRecorder.capture(context);
					String shown = squeeze(String.join("", strings(tooltip(texts))));
					for (String line : List.of(Component.translatable("screen.ak_trade_expansion.settlement.villagers", view.villagers(), 50).getString(),
							Component.translatable("screen.ak_trade_expansion.settlement.beds", view.beds(), view.minBeds()).getString())) {
						check(shown.contains(squeeze(line)), "the title's tooltip does not say \"%s\": %s", line, shown);
					}
					String where = String.format("%s %dx%d GUI %d settlement title", language, size[0], size[1], size[2]);
					// with the tooltip (checkLayout moves the mouse away): it may cover the screen, but must stay in the window
					problems.addAll(context.computeOnClient(client -> LayoutCheck.check(where, tooltip(texts),
							client.getWindow().getGuiScaledWidth(), client.getWindow().getGuiScaledHeight(), null)));
					if (size == SIZES[0]) screenshot(context, result, "65-8_settlement_title_" + language);
				}
				context.setScreen(() -> null);
			}
		} finally {
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(client -> {
				client.options.guiScale().set(0);
				client.resizeGui();
			});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				TradeExpansionConfig.get().market.newMarketMinVillagers = needed;
				market(server, stall).setSettlement(null);
			});
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}
}
