package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientStaffCases.K;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.all;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.button;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.cleanUp;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.clickRow;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.data;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.mode;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.openTab;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.rowStrings;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.select;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.shownWithText;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.squeeze;
import static com.akf.tradeexpansion.test.client.ClientSurveyCases.resize;
import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Pages of the staff tab: a clerk's orders of today's specials (Q-2, 55-1, 55-5) and the employee's villager (Q-6, 56-1). */
final class ClientStaffPageCases {
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 2}, {1920, 1080, 4}};

	private ClientStaffPageCases() {
	}

	/** Hires a clerk with money, opens the staff tab and selects it. @return the tab */
	private static Object clerk(Session s) {
		ClientGameTestContext context = s.context;
		resize(context, SIZES[0]);
		Object staff = openTab(s);
		Identifier good = data(context, staff).clerkGoods().getFirst();
		ClientStaffMoreCases.request(s, StaffRequestC2S.Action.HIRE_CLERK, -1, good, -1, 0, 0, 1, 0);
		int id = ClientStaffMoreCases.hired(context, staff, Employee.Role.CLERK.ordinal());
		ClientStaffMoreCases.request(s, StaffRequestC2S.Action.DEPOSIT_MONEY, id, good, -1, 0, 0, 0, 2_000);
		select(context, staff, id);
		mouseAway(context);
		return staff;
	}

	private static void end(Session s, List<String> problems) {
		resize(s.context, SIZES[0]);
		ClientChecklistTests.setLanguage(s.context, ClientChecklistTests.LANGUAGE);
		mouseAway(s.context);
		s.context.setScreen(() -> null);
		cleanUp(s);
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
	}

	private static void none(List<String> problems) {
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/** 55-1, 55-5: an order is given through the buttons; the pages fit at every size in both languages; no button with staff.clerkOrders 0. */
	static void orders(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		List<String> problems = new ArrayList<>();
		ClientStaffMoreCases.fresh(s, st -> {
			st.clerkOrders = 3;
			st.clerkStockOrders = 0;
		});
		try {
			Object staff = clerk(s);
			int id = data(context, staff).staff().getFirst().id();
			MarketScreen screen = screen(context);
			clickWidget(context, text(context, "orders"));
			mouseAway(context);
			check(mode(context, staff).equals("ORDERS"), "\"%s\" opened %s", text(context, "orders"), mode(context, staff));
			check(all(context).contains(squeeze(text(context, "orders.title", 0, 3))), "no \"%s\": %s", text(context, "orders.title", 0, 3), all(context));
			check(row(context, screen, staff, 0).contains(squeeze(text(context, "orders.add"))), "the first row is %s", row(context, screen, staff, 0));
			clickRow(context, screen, staff, 0);
			check(mode(context, staff).equals("PICK_ORDER"), "\"%s\" opened %s", text(context, "orders.add"), mode(context, staff));
			check(waitClient(context, c -> !((List<?>) call(staff, "pickableOrders")).isEmpty(), 60), "nothing may be ordered");
			context.waitTicks(4);
			clickRow(context, screen, staff, 0);
			check(mode(context, staff).equals("ORDER_SETUP"), "the good opened %s", mode(context, staff));
			mouseAway(context);
			screenshot(context, result, "55-1_order_setup");
			clickWidget(context, text(context, "order.confirm"));
			mouseAway(context);
			check(waitClient(context, c -> ((StaffS2C) get(staff, "data")).staff().getFirst().orders().size() == 1, 60), "no order was given");
			context.waitTicks(3);
			StaffS2C.OrderView o = data(context, staff).staff().getFirst().orders().getFirst();
			check(row(context, screen, staff, 0).contains(squeeze(text(context, "orders.row", o.remaining(), CoinItem.formatCopper(o.maxPrice())))),
					"the order's row is %s", row(context, screen, staff, 0));

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size);
					boolean shoot = size == SIZES[0];
					String where = String.format("%s %dx%d GUI %d special orders", language, size[0], size[1], size[2]);
					Object tab = openTab(s);
					MarketScreen shown = screen(context);
					select(context, tab, id);
					check(all(context).contains(squeeze(text(context, "orders.count", 1))), "%s: no \"%s\"", where, text(context, "orders.count", 1));
					ClientChecklistTests.checkLayout(context, result, where + " panel", shoot, problems, null);
					context.runOnClient(c -> call(tab, "openOrders"));
					context.waitTicks(4);
					ClientChecklistTests.checkLayout(context, result, where + " list", shoot, problems, null);
					clickRow(context, shown, tab, 0);
					check(mode(context, tab).equals("ORDER_SETUP"), "%s: the order opened %s", where, mode(context, tab));
					mouseAway(context);
					context.waitTicks(4);
					ClientChecklistTests.checkLayout(context, result, where + " setup", shoot, problems, null);
					context.runOnClient(c -> call(tab, "back"));
					context.waitTicks(2);
					clickRow(context, shown, tab, 1);
					check(mode(context, tab).equals("PICK_ORDER"), "%s: the add row opened %s", where, mode(context, tab));
					check(waitClient(context, c -> !((List<?>) call(tab, "pickableOrders")).isEmpty(), 60), "%s: nothing may be ordered", where);
					mouseAway(context);
					context.waitTicks(4);
					ClientChecklistTests.checkLayout(context, result, where + " goods", shoot, problems, null);
					context.setScreen(() -> null);
				}
			}

			// 55-5: without orders in the settings a clerk without one has no button
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			resize(context, SIZES[0]);
			ClientStaffMoreCases.fresh(s, st -> {
				st.clerkOrders = 0;
				st.clerkStockOrders = 0;
			});
			clerk(s);
			check(!shownWithText(context, text(context, "orders")), "the orders button shows with staff.clerkOrders 0");
		} finally {
			end(s, problems);
		}
		none(problems);
	}

	/** 56-1: the small button beside the name opens the villager's page; hiding changes the page; it fits at every size in both languages. */
	static void figure(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		List<String> problems = new ArrayList<>();
		ClientStaffMoreCases.fresh(s, st -> st.showEmployees = true);
		try {
			Object staff = clerk(s);
			int id = data(context, staff).staff().getFirst().id();
			screenshot(context, result, "56-1_button");
			clickWidget(context, button(staff, "figureButton"));
			mouseAway(context);
			check(mode(context, staff).equals("FIGURE"), "the button opened %s", mode(context, staff));
			for (String key : List.of("figure.hide", "figure.stand", "figure.auto", "back")) {
				check(all(context).contains(squeeze(text(context, key))), "no \"%s\": %s", text(context, key), all(context));
			}
			check(!context.computeOnClient(c -> button(staff, "standAutoButton").active), "\"%s\" works without a chosen place", text(context, "figure.auto"));
			for (boolean hidden : new boolean[] {false, true}) {
				for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
					ClientChecklistTests.setLanguage(context, language);
					for (int[] size : SIZES) {
						resize(context, size);
						Object tab = openTab(s);
						select(context, tab, id);
						mouseAway(context);
						String where = String.format("%s %dx%d GUI %d figure %s", language, size[0], size[1], size[2], hidden ? "hidden" : "shown");
						ClientChecklistTests.checkLayout(context, result, where + " panel", false, problems, null);
						context.runOnClient(c -> call(tab, "openFigure"));
						context.waitTicks(4);
						ClientChecklistTests.checkLayout(context, result, where + " page", size == SIZES[0], problems, null);
						context.setScreen(() -> null);
					}
				}
				if (!hidden) {
					ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
					resize(context, SIZES[0]);
					Object tab = openTab(s);
					select(context, tab, id);
					context.runOnClient(c -> call(tab, "openFigure"));
					context.waitTicks(4);
					clickWidget(context, button(tab, "hideButton"));
					mouseAway(context);
					check(waitClient(context, c -> ((StaffS2C) get(tab, "data")).staff().getFirst().hidden(), 60), "the villager was not hidden");
					context.waitTicks(3);
					check(all(context).contains(squeeze(text(context, "figure.show"))), "no \"%s\": %s", text(context, "figure.show"), all(context));
				}
			}
		} finally {
			end(s, problems);
		}
		none(problems);
	}

	private static String row(ClientGameTestContext context, MarketScreen screen, Object staff, int row) {
		return squeeze(String.join("", rowStrings(context, screen, staff, row)));
	}

	private static String text(ClientGameTestContext context, String key, Object... args) {
		return context.computeOnClient(c -> Component.translatable(K + key, args).getString());
	}
}
