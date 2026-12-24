package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientStaffCases.K;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.all;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.cleanUp;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.data;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.mode;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.openTab;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.rowStrings;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.rowTooltip;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.select;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.squeeze;
import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Q-7 (v1.61): hiring an explorer on the staff tab (checklist 68-1). */
final class ClientExplorerCases {
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 2}, {1920, 1080, 4}};

	private ClientExplorerCases() {
	}

	/**
	 * "探検家を雇う" (the third hire button) lists the sites with their days and chance of success (the tooltip says the
	 * costs), a site opens the explanation with "雇う（500c）", which hires the explorer; the hire panel, the sites, the
	 * explanation and the explorer's panel fit at every size in both languages.
	 */
	static void hire(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientStaffMoreCases.fresh(s, st -> st.explorerSites = new ArrayList<>(new TradeExpansionConfig.Staff().explorerSites));
		List<String> problems = new ArrayList<>();
		try {
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size);
					String where = String.format("%s %dx%d GUI %d explorer", language, size[0], size[1], size[2]);
					Object staff = openTab(s);
					MarketScreen screen = screen(context);
					select(context, staff, -1);
					String hireLabel = context.computeOnClient(c -> Component.translatable(K + "hire.explorer").getString());
					Button hire = (Button) get(staff, "hireExplorerButton");
					check(hire.isVisible() && hire.active, "%s: \"%s\" cannot be pressed", where, hireLabel);
					ClientChecklistTests.checkLayout(context, result, where + " hire", size == SIZES[0], problems, null);
					clickWidget(context, hireLabel);
					mouseAway(context);
					check(mode(context, staff).equals("PICK_GOODS"), "%s: \"%s\" opened %s", where, hireLabel, mode(context, staff));
					StaffS2C.Site first = data(context, staff).sites().getFirst();
					String pyramid = context.computeOnClient(c -> Component.translatable("adventure.ak_trade_expansion.structure.minecraft.desert_pyramid").getString());
					String row = String.join("", rowStrings(context, screen, staff, 0));
					String days = context.computeOnClient(c -> Component.translatable(K + "site.row", "2", "85").getString());
					check(squeeze(row).contains(squeeze(pyramid)) && squeeze(row).contains(squeeze(days)), "%s: the first site row is %s", where, row);
					String tip = rowTooltip(context, screen, staff, 0);
					check(tip.contains(squeeze(CoinItem.formatCopper(first.fee()))), "%s: the site's tooltip does not say its pay: %s", where, tip);
					ClientChecklistTests.checkLayout(context, result, where + " sites", size == SIZES[0], problems, null);
					ClientStaffCases.clickRow(context, screen, staff, 0);
					check(mode(context, staff).equals("SETUP"), "%s: the site opened %s", where, mode(context, staff));
					String summary = context.computeOnClient(c -> Component.translatable(K + "summary.explorer", pyramid).getString());
					String shown = all(context);
					check(shown.contains(squeeze(summary)), "%s: the explanation does not say \"%s\": %s", where, summary, shown);
					String confirm = context.computeOnClient(c -> Component.translatable(K + "confirm", CoinItem.formatCopper(500)).getString());
					check(ClientStaffCases.shownWithText(context, confirm), "%s: no button \"%s\"", where, confirm);
					ClientChecklistTests.checkLayout(context, result, where + " explanation", size == SIZES[0], problems, null);
					if (language.equals(ClientChecklistTests.LANGUAGE) && size == SIZES[0]) {
						clickWidget(context, confirm);
						mouseAway(context);
						check(waitClient(context, c -> ((StaffS2C) get(staff, "data")).staff().stream().anyMatch(v -> v.role() == Employee.Role.EXPLORER.ordinal()), 60),
								"\"%s\" hired no explorer", confirm);
						context.waitTicks(3);
						screenshot(context, result, "68-1_explorer_hired");
					}
					// the explorer's own panel
					int id = data(context, staff).staff().stream().filter(v -> v.role() == Employee.Role.EXPLORER.ordinal()).findFirst().orElseThrow().id();
					context.runOnClient(c -> { // back to the list (from the explanation; already there after hiring)
						call(staff, "back");
						call(staff, "back");
					});
					select(context, staff, id);
					String panel = ClientStaffCases.panel(context, screen);
					String role = context.computeOnClient(c -> Component.translatable("staff.ak_trade_expansion.role.explorer").getString());
					// the site's name may be cut with "…" next to the villager's button
					check(panel.contains(squeeze(role)) && panel.contains(squeeze(pyramid).substring(0, 3)), "%s: the explorer's panel is %s", where, panel);
					ClientChecklistTests.checkLayout(context, result, where + " panel", size == SIZES[0], problems, null);
					context.setScreen(() -> null);
				}
			}
		} finally {
			resize(context, new int[] {854, 480, 0});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> MarketRegistry.get(server).setDirty());
			cleanUp(s);
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static void resize(ClientGameTestContext context, int[] size) {
		context.getInput().resizeWindow(size[0], size[1]);
		context.runOnClient(client -> {
			client.options.guiScale().set(size[2]);
			client.resizeGui();
		});
		context.waitTicks(3);
	}
}
