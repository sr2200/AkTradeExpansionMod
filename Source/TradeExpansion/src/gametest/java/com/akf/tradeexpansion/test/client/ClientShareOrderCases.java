package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.stocks.StockData;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientStaffCases.K;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.all;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.cleanUp;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.data;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.mode;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.openTab;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.panel;
import static com.akf.tradeexpansion.test.client.ClientSurveyCases.resize;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.rowStrings;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.rowTooltip;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.select;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.squeeze;
import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Y-6 (v1.77): the share orders of a clerk on the staff tab (checklist 59-16). */
final class ClientShareOrderCases {
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 2}, {1920, 1080, 4}};

	private ClientShareOrderCases() {
	}

	/**
	 * "注文" of a clerk also lists its share orders and "＋ 株を買う注文を足す" / "＋ 株を売る注文を足す"; a guild opens the
	 * setup (shares, price, the money), which gives the order; the pages fit at every size in both languages.
	 */
	static void orders(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientStaffMoreCases.fresh(s, st -> st.clerkStockOrders = 3);
		Identifier guild = s.world.getServer().computeOnServer(server -> {
			TradeExpansionConfig config = ConfigManager.copy(TradeExpansionConfig.get());
			config.bank.minMarketLevel = 1;
			config.stocks.enabled = true;
			config.stocks.initialPrice = 100;
			config.rivals.enabled = true;
			ConfigManager.apply(config);
			Identifier first = RivalGuilds.all().keySet().iterator().next();
			StockData.get(server).guild(first).setLog(0);
			return first;
		});
		List<String> problems = new ArrayList<>();
		try {
			resize(context, SIZES[0]);
			Object staff = openTab(s);
			MarketScreen screen = screen(context);
			Identifier good = data(context, staff).clerkGoods().getFirst();
			ClientStaffMoreCases.request(s, StaffRequestC2S.Action.HIRE_CLERK, -1, good, -1, 0, 0, 1, 0);
			int id = ClientStaffMoreCases.hired(context, staff, Employee.Role.CLERK.ordinal());
			ClientStaffMoreCases.request(s, StaffRequestC2S.Action.DEPOSIT_MONEY, id, good, -1, 0, 0, 0, 2_000);

			// a buy order through the buttons
			select(context, staff, id);
			clickWidget(context, text(context, "orders"));
			mouseAway(context);
			check(mode(context, staff).equals("ORDERS"), "\"%s\" opened %s", text(context, "orders"), mode(context, staff));
			check(row(context, screen, staff, 1).contains(squeeze(text(context, "shares.add_buy"))), "the second row is %s", row(context, screen, staff, 1));
			ClientStaffCases.clickRow(context, screen, staff, 1);
			check(mode(context, staff).equals("PICK_SHARE"), "\"%s\" opened %s", text(context, "shares.add_buy"), mode(context, staff));
			context.waitTicks(4);
			ClientStaffCases.clickRow(context, screen, staff, 0);
			check(mode(context, staff).equals("SHARE_SETUP"), "the guild opened %s", mode(context, staff));
			String name = context.computeOnClient(c -> RivalGuilds.name(guild).getString());
			String summary = text(context, "shares.summary.buy", name, CoinItem.formatCopper(90), 10);
			check(all(context).contains(squeeze(summary)), "the page does not say \"%s\": %s", summary, all(context));
			Button[][] spinners = context.computeOnClient(c -> (Button[][]) get(staff, "spinners"));
			clickWidget(context, spinners[0][1]);
			mouseAway(context);
			// 11 × 90c = 990c, fee 20c, pay 19c
			String price = text(context, "shares.summary.price", 11, "90c", "20c", "19c", CoinItem.formatCopper(1_029));
			check(all(context).contains(squeeze(price)), "the page does not say \"%s\": %s", price, all(context));
			screenshot(context, result, "59-16_share_setup");
			clickWidget(context, text(context, "order.confirm"));
			mouseAway(context);
			check(waitClient(context, c -> ((StaffS2C) get(staff, "data")).staff().getFirst().shareOrders().size() == 1, 60), "\"%s\" gave no order", text(context, "order.confirm"));
			context.waitTicks(3);
			check(mode(context, staff).equals("ORDERS"), "after ordering the tab shows %s", mode(context, staff));
			StaffS2C.ShareOrderView o = data(context, staff).staff().getFirst().shareOrders().getFirst();
			check(o.guild().equals(guild) && !o.sell() && o.limit() == 90 && o.remaining() == 11, "the order is %s", o);
			// a sell order: the last row
			ClientStaffCases.clickRow(context, screen, staff, 3);
			check(mode(context, staff).equals("PICK_SHARE"), "the last row opened %s", mode(context, staff));
			context.waitTicks(4);
			ClientStaffCases.clickRow(context, screen, staff, 0);
			clickWidget(context, text(context, "order.confirm"));
			mouseAway(context);
			check(waitClient(context, c -> ((StaffS2C) get(staff, "data")).staff().getFirst().shareOrders().size() == 2, 60), "no sell order was given");

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size);
					boolean shoot = size == SIZES[0];
					String where = String.format("%s %dx%d GUI %d share orders", language, size[0], size[1], size[2]);
					Object tab = openTab(s);
					MarketScreen shown = screen(context);
					String tip = rowTooltip(context, shown, tab, 0);
					String line = text(context, "tooltip.shares.buy", context.computeOnClient(c -> RivalGuilds.name(guild).getString()), 11, "90c", "100c");
					check(tip.contains(squeeze(line)), "%s: the clerk's tooltip is %s", where, tip);
					select(context, tab, id);
					ClientChecklistTests.checkLayout(context, result, where + " panel", shoot, problems, null);
					context.runOnClient(c -> call(tab, "openOrders"));
					context.waitTicks(4);
					check(panel(context, shown).contains(squeeze(text(context, "orders.title.shares", 0, 3, 2, 3)).substring(0, 3)), "%s: the panel is %s", where, panel(context, shown));
					check(row(context, shown, tab, 1).contains(squeeze(text(context, "shares.row.buy", 11, "90c"))), "%s: the buy order's row is %s", where, row(context, shown, tab, 1));
					check(row(context, shown, tab, 2).contains(squeeze(text(context, "shares.row.sell", 1, "110c"))), "%s: the sell order's row is %s", where, row(context, shown, tab, 2));
					ClientChecklistTests.checkLayout(context, result, where + " list", shoot, problems, null);
					tip = rowTooltip(context, shown, tab, 1);
					check(tip.contains(squeeze(text(context, "shares.row.buy.tooltip", 11, "90c"))), "%s: the order's tooltip is %s", where, tip);
					mouseAway(context);
					ClientStaffCases.clickRow(context, shown, tab, 2);
					check(mode(context, tab).equals("SHARE_SETUP"), "%s: the sell order opened %s", where, mode(context, tab));
					context.waitTicks(4);
					ClientChecklistTests.checkLayout(context, result, where + " setup", shoot, problems, null);
					for (boolean sell : new boolean[] {false, true}) {
						context.runOnClient(c -> call(tab, "back"));
						context.waitTicks(2);
						if (!mode(context, tab).equals("ORDERS")) context.runOnClient(c -> call(tab, "back"));
						ClientStaffCases.clickRow(context, shown, tab, sell ? 4 : 3);
						context.waitTicks(4);
						check(mode(context, tab).equals("PICK_SHARE"), "%s: the add row opened %s", where, mode(context, tab));
						ClientChecklistTests.checkLayout(context, result, where + (sell ? " guilds to sell" : " guilds to buy"), shoot, problems, null);
						mouseAway(context);
					}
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

	private static String row(ClientGameTestContext context, MarketScreen screen, Object staff, int row) {
		return squeeze(String.join("", rowStrings(context, screen, staff, row)));
	}

	private static String text(ClientGameTestContext context, String key, Object... args) {
		return context.computeOnClient(c -> Component.translatable(K + key, args).getString());
	}
}
