package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.staff.StaffRequests;
import com.akf.tradeexpansion.staff.StaffService;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.AlsoFailed;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.resources.Identifier;

import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientStaffCases.*;
import static com.akf.tradeexpansion.test.client.ClientStaffMoreCases.*;
import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Client cases of return cargo (v0.54) and of the carriers' trades in the trade screen: the destinations' tooltip and
 * expected profit with return cargo (26-26), the same with {@code staff.carrierBackhaul} off (26-30), a carrier that sets
 * out with nothing for its return cargo (26-29), and the price a carrier's purchase moves in the open screen (26-22).
 * They hire their own carriers on the server and let them go again.
 */
final class ClientBackhaulCases {
	private ClientBackhaulCases() {
	}

	/**
	 * 26-26: with return cargo worth buying at the other market, its destination row says "見込み +○c" with the return
	 * cargo added, its tooltip "帰り荷：今なら 約○個（○種類）・見込み +○c", and the setup page explains return cargo.
	 * 26-30 (also): with {@code staff.carrierBackhaul} off neither shows, and the row has the goods' profit only.
	 */
	static void hint(Session s, CaseResult.Builder result, CaseResult.Builder also) {
		ClientGameTestContext context = s.context;
		fresh(s, c -> c.carrierBackhaul = true);
		Identifier good = carrierGood;
		Identifier back = sharedGood(s, good);
		long otherId = otherId(s);
		prices(s, good, true, true);
		prices(s, back, false, false); // dear here, cheap there: return cargo
		Object staff = openTab(s);
		MarketScreen screen = screen(context);
		StaffS2C.Destination d = destinationOf(context, screen, staff, good, otherId);
		check(d.units() > 0 && d.profit() > 0, "no profit carrying %s to the other market: %s", good, d);
		check(d.returnItems() > 0 && d.returnProfit() > 0, "no return cargo from the other market (%s cheap there, dear here): %s", back, d);
		int row = destinationRow(context, staff, otherId);
		String total = text(K + "hint.profit", coins(d.profit() + d.returnProfit()));
		List<String> texts = rowStrings(context, screen, staff, row);
		check(texts.contains(total), "the destination row does not say \"%s\" (goods %dc + return cargo %dc): %s", total, d.profit(), d.returnProfit(), texts);
		String returnLine = squeeze(text(K + "hint.return", d.returnItems(), d.returnKinds(), coins(d.returnProfit())));
		String tip = rowTooltip(context, screen, staff, row);
		check(tip.contains(returnLine), "the destination's tooltip does not say \"%s\": %s", returnLine, tip);
		int y = showRow(context, screen, staff, row);
		moveTo(context, listX(context, screen) + 60, y + 8);
		context.waitTicks(2);
		screenshot(context, result, "26-26_return_cargo_tooltip");
		mouseAway(context);
		clickRow(context, screen, staff, row);
		check(mode(context, staff).equals("SETUP"), "the destination opened %s, not the setup", mode(context, staff));
		String page = all(context);
		// The explanation is long: on small screens the page scrolls by line (v0.77), and it may start below the first lines.
		String explain = squeeze(text(K + "summary.return")).substring(0, 20);
		check(page.contains(returnLine), "the setup page does not show the return cargo \"%s\": %s", returnLine, page);
		screenshot(context, result, "26-26_return_cargo_setup");
		// v0.77: scrolled to the end (the wheel over the list), the fee, the commission and the purse are seen.
		String fee = squeeze(prefix(K + "summary.cost.carrier"));
		String purse = squeeze(text(K + "summary.purse.carrier"));
		purse = purse.substring(Math.max(0, purse.length() - 12));
		boolean explained = page.contains(explain);
		Object setup = staff;
		MarketScreen setupScreen = screen;
		boolean overflows = context.computeOnClient(c -> (Boolean) call(setup, "summaryOverflows"));
		int lines = context.computeOnClient(c -> (Integer) call(setup, "summaryTotal"));
		moveTo(context, listX(context, screen) + 40, context.computeOnClient(c -> topPos(setupScreen)) + constant(MarketScreen.class, "LIST_Y") + 20);
		for (int i = 0; i < lines; i++) {
			context.getInput().scroll(-1);
			context.waitTicks(1);
			explained = explained || all(context).contains(explain);
		}
		check(explained, "the setup page does not explain the return cargo (\"%s…\") at any line: %s", explain, page);
		int scrolled = context.computeOnClient(c -> (Integer) get(setupScreen, "scroll"));
		if (overflows) {
			int max = context.computeOnClient(c -> (Integer) call(setup, "summaryTotal") - (Integer) call(setup, "summaryVisible"));
			check(scrolled == max, "the wheel scrolled the setup page to line %d, not to its end (%d)", scrolled, max);
		} else {
			check(scrolled == 0, "the wheel scrolled the setup page that fits (to %d)", scrolled);
		}
		page = all(context);
		check(page.contains(fee), "the setup page scrolled to its end does not show the fee (\"%s\"): %s", fee, page);
		check(page.contains(purse), "the setup page scrolled to its end does not show its last line (\"…%s\"): %s", purse, page);
		screenshot(context, result, "26-26_setup_scrolled");

		// 26-30: return cargo off.
		try {
			fresh(s, c -> c.carrierBackhaul = false);
			prices(s, good, true, true);
			prices(s, back, false, false);
			staff = openTab(s);
			screen = screen(context);
			StaffS2C.Destination off = destinationOf(context, screen, staff, good, otherId);
			check(off.returnItems() <= 0 || off.returnProfit() <= 0, "the server still offers return cargo with carrierBackhaul off: %s", off);
			row = destinationRow(context, staff, otherId);
			String goodsOnly = text(K + "hint.profit", coins(off.profit()));
			texts = rowStrings(context, screen, staff, row);
			check(texts.contains(goodsOnly), "with carrierBackhaul off the destination row does not say \"%s\": %s", goodsOnly, texts);
			String returnPrefix = squeeze(prefix(K + "hint.return"));
			tip = rowTooltip(context, screen, staff, row);
			check(!tip.contains(returnPrefix), "with carrierBackhaul off the tooltip still has \"%s\": %s", returnPrefix, tip);
			clickRow(context, screen, staff, row);
			page = all(context);
			check(!page.contains(explain), "with carrierBackhaul off the setup page still explains the return cargo");
		} catch (Throwable t) {
			throw new AlsoFailed(t);
		} finally {
			fresh(s, c -> {
			});
		}
	}

	/**
	 * 26-29: a carrier whose own good does not pay at the other market sets out with nothing when the return cargo pays;
	 * on the way back its right panel says "荷 ×0個・帰り荷 ×○個" and its log has setting out with nothing and the return
	 * cargo bought; at home it sells it here.
	 */
	static void emptyTrip(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		fresh(s, c -> {
			c.carrierBackhaul = true;
			c.carrierMaxWaitDays = 0;
		});
		Identifier good = carrierGood;
		Identifier back = sharedGood(s, good);
		long otherId = otherId(s);
		// Money for the fee and the purse (earlier cases left theirs with the employees they let go).
		s.world.getServer().runOnServer(server -> WalletService.give(player(server), 100_000));
		prices(s, good, false, false); // dear here, cheap there: nothing to gain going
		prices(s, back, false, false); // but return cargo pays
		try {
			Object staff = openTab(s);
			MarketScreen screen = screen(context);
			request(s, StaffRequestC2S.Action.HIRE_CARRIER, -1, good, otherId, 8, 1_000_000, 1, 0);
			int id = hired(context, staff, 0);
			request(s, StaffRequestC2S.Action.DEPOSIT_MONEY, id, good, otherId, 0, 0, 0, 20_000);
			StaffS2C.View v = hurryUntil(s, staff, id, x -> x.phase() == Employee.Phase.OUTBOUND.ordinal(), 3, "on the way with nothing");
			check(v.stock() == 0, "the carrier took %d of %s that does not pay there", v.stock(), good);
			v = hurryUntil(s, staff, id, x -> x.phase() == Employee.Phase.RETURNING.ordinal(), 3, "on the way back");
			check(v.returnItems() > 0, "the carrier bought no return cargo (status %d)", v.status());
			select(context, staff, id);
			String cargo = cargoLine("cargo.return", 0, v.returnItems());
			String p = panel(context, screen);
			check(p.contains(cargo), "the panel does not say \"%s\": %s", cargo, p);
			String phase = squeeze(prefix(K + "phase.returning"));
			check(String.join("", rowStrings(context, screen, staff, rowIndex(context, staff, id))).replaceAll("\\s", "").contains(phase),
					"the carrier's row does not say \"%s\"", phase);
			String boughtBack = squeeze(middle(LOG + "bought_return"));
			String tip = rowTooltip(context, screen, staff, rowIndex(context, staff, id));
			check(tip.contains(boughtBack), "the tooltip's log has no return cargo (\"%s\"): %s", boughtBack, tip);
			String setOut = squeeze(middle(LOG + "departed_empty"));
			check(tip.contains(setOut), "the tooltip's log has no setting out with nothing (\"%s\"): %s", setOut, tip);
			screenshot(context, result, "26-29_empty_trip_return_cargo");
			// Home, it sells the return cargo and (waiting no longer) sets out again.
			v = hurryUntil(s, staff, id, x -> x.trips() >= 1, 3, "back from its first round trip");
			check(v.earned() > 0, "the return cargo was not sold at home (earned %d)", v.earned());
			String returned = squeeze(middle(LOG + "returned"));
			tip = rowTooltip(context, screen, staff, rowIndex(context, staff, id));
			check(tip.contains(returned), "the tooltip's log has no round trip (\"%s\"): %s", returned, tip);
		} finally {
			fresh(s, c -> {
			});
		}
	}

	/**
	 * 26-34: a carrier keeping return cargo it could not sell (v1.83; put on it on the server): the right panel says "預かり
	 * ×○個" not shrunk, its tooltip "荷 ×0個・預かり ×○個", and the row's tooltip tells it, and the hiring setup page tells how long leftovers wait
	 * (v1.81). In Japanese and English on every size: no texts on top of each other or outside.
	 */
	static void kept(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		fresh(s, c -> c.carrierBackhaul = true);
		Identifier good = carrierGood;
		long otherId = otherId(s);
		s.world.getServer().runOnServer(server -> WalletService.give(player(server), 100_000));
		prices(s, good, true, true);
		List<String> problems = new java.util.ArrayList<>();
		try {
			Object first = openTab(s);
			request(s, StaffRequestC2S.Action.HIRE_CARRIER, -1, good, otherId, 8, 1_000_000, 1, 0);
			int id = hired(context, first, 0);
			s.world.getServer().runOnServer(server -> {
				Employee e = MarketRegistry.get(server).employees().stream().filter(x -> x.id() == id).findFirst().orElseThrow();
				set(e, "paused", true);
				@SuppressWarnings("unchecked")
				List<Object> lines = (List<Object>) get(e, Employee.class, "bought");
				try {
					var make = Employee.CargoLine.class.getDeclaredConstructor(Identifier.class, int.class, long.class);
					make.setAccessible(true);
					lines.add(make.newInstance(good, 1234, 0L));
				} catch (ReflectiveOperationException ex) {
					throw new AssertionError("cannot make a cargo line", ex);
				}
				MarketRegistry.get(server).setDirty();
			});
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					context.getInput().resizeWindow(size[0], size[1]);
					context.runOnClient(c -> {
						c.options.guiScale().set(size[2]);
						c.resizeGui();
					});
					context.waitTicks(3);
					Object staff = openTab(s);
					MarketScreen screen = screen(context);
					select(context, staff, id);
					context.waitTicks(2);
					StaffS2C.View v = view(context, staff, id);
					check(v.boughtItems() >= 1234, "the client was told of %d items kept", v.boughtItems());
					String where = String.format("%s %dx%d GUI %d kept", language, size[0], size[1], size[2]);
					ClientChecklistTests.checkLayout(context, result, where, size == SIZES[0], problems, null);
					String cargo = cargoLine("cargo.kept", 0, v.boughtItems());
					String p = panel(context, screen);
					check(p.contains(cargo), "%s: the panel does not say \"%s\": %s", where, cargo, p);
					// The line is not shrunk (it was hard to read), whichever kinds of goods the employee holds.
					for (String line : List.of(text(K + "cargo.kept.only", 1234), text(K + "cargo.kept.short", 64, 64), text(K + "cargo.return.only", 64),
							text(K + "cargo.return.short", 64, 64), text(K + "stock.bought.only", 64), text(K + "stock.bought.short", 64, 64),
							text(K + "finds.food.only", 64), text(K + "finds.food.short", 64, 64), text(K + "finds", 64))) {
						int width = context.computeOnClient(c -> c.font.width(line));
						check(width <= constant(MarketScreen.class, "PANEL_W"), "%s: \"%s\" is %d wide: it is shrunk", where, line, width);
					}
					int px = context.computeOnClient(c -> leftPos(screen) + (Integer) get(screen, "panelX"));
					moveTo(context, px + 10, context.computeOnClient(c -> topPos(screen)) + 75);
					context.waitTicks(2);
					String full = squeeze(text(K + "cargo.kept", 0, v.boughtItems()));
					String lineTip = squeeze(String.join("", strings(tooltip(TextRecorder.capture(context)))));
					check(lineTip.contains(full), "%s: the line's tooltip does not say \"%s\": %s", where, full, lineTip);
					mouseAway(context);
					boolean[] take = context.computeOnClient(c -> new boolean[] {button(staff, "withdrawItemsButton").isVisible(), button(staff, "withdrawItemsButton").active});
					check(take[0] && take[1], "%s: \"%s\" is not there for the goods kept (visible %s, active %s)", where, text(K + "withdraw_items"), take[0], take[1]);
					String kept = squeeze(text(K + "tooltip.kept", v.boughtItems()));
					String tip = rowTooltip(context, screen, staff, rowIndex(context, staff, id)); // also checks that it is on the screen
					check(tip.contains(kept), "%s: the tooltip does not say \"%s\": %s", where, kept, tip);

					destinationOf(context, screen, staff, good, otherId);
					clickRow(context, screen, staff, destinationRow(context, staff, otherId));
					where = String.format("%s %dx%d GUI %d setup", language, size[0], size[1], size[2]);
					ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					int scrolls = context.computeOnClient(c -> (Integer) call(staff, "summaryTotal"));
					StringBuilder pages = new StringBuilder(all(context));
					moveTo(context, listX(context, screen) + 40, context.computeOnClient(c -> topPos(screen)) + constant(MarketScreen.class, "LIST_Y") + 20);
					for (int i = 0; i < scrolls; i++) {
						context.getInput().scroll(-1);
						context.waitTicks(1);
						pages.append(squeeze(String.join("", strings(TextRecorder.capture(context)))));
					}
					String wait = squeeze(prefix(K + "summary.carrier.wait.clear"));
					check(pages.indexOf(wait) >= 0, "%s: the setup page does not say \"%s…\": %s", where, wait, pages);
					ClientChecklistTests.checkLayout(context, result, String.format("%s %dx%d GUI %d setup-end", language, size[0], size[1], size[2]),
							size == SIZES[0], problems, null);
					context.setScreen(() -> null);
				}
			}
			check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
		} finally {
			context.setScreen(() -> null);
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(c -> {
				c.options.guiScale().set(0);
				c.resizeGui();
			});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			fresh(s, c -> {
			});
		}
	}

	/**
	 * 26-22: a carrier buying here moves the price in the open trade screen (the row shows the new price), by
	 * {@code staff.carrierPriceImpact} (0.15) of what the player buying as many would (a cheap good may not move by a whole coin).
	 */
	static void carrierMovesPrice(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		fresh(s, c -> c.carrierMaxWaitDays = 0);
		Identifier good = dearGood(s);
		long otherId = otherId(s);
		// Money for the fee and the purse (earlier cases left theirs with the employees they let go).
		s.world.getServer().runOnServer(server -> WalletService.give(player(server), 100_000));
		prices(s, good, true, true);
		try {
			// Hired from the staff tab, so the server's answer shows; then the buy tab.
			Object staff = openTab(s);
			MarketScreen screen = screen(context);
			// v0.83: half the stock at most, so that the good is not sold out here (the row would show "売り切れ", and the next cases need some)
			int quantity = s.world.getServer().computeOnServer(server -> Math.clamp((int) Math.floor(market(server, s.stall).good(good).stock()) / 2, 1, 64));
			request(s, StaffRequestC2S.Action.HIRE_CARRIER, -1, good, otherId, quantity, 1_000_000, 1, 0);
			StaffS2C answer = data(context, staff);
			String hireResult = String.valueOf(answer == null ? null : answer.result().orElse(null));
			context.clickScreenButton("screen.ak_trade_expansion.tab.buy");
			context.waitTicks(2);
			MarketSnapshotS2C before = snapshot(context, screen);
			GoodView was = before.goods().stream().filter(v -> v.goods().equals(good)).findFirst().orElseThrow();
			long oldPrice;
			int id = s.world.getServer().computeOnServer(server -> MarketRegistry.get(server).employees().stream()
					.filter(e -> e.owner().equals(player(server).getUUID())).findFirst()
					.orElseThrow(() -> new AssertionError("the carrier for " + good + " was not hired: " + hireResult)).id());
			double impact = s.world.getServer().computeOnServer(server -> TradeExpansionConfig.get().staff.carrierPriceImpact);
			long marketId = s.world.getServer().computeOnServer(server -> market(server, s.stall).id());
			// X just before and after the carrier buys, in one server tick (the purse makes it buy at once, v0.70; a
			// hurry if it waited).
			double[] x = s.world.getServer().computeOnServer(server -> {
				var home = market(server, s.stall);
				MarketUpkeep.touch(server.overworld(), home);
				double x0 = home.good(good).pressure();
				StaffRequests.handle(player(server),
						new StaffRequestC2S(marketId, StaffRequestC2S.Action.DEPOSIT_MONEY, id, good, otherId, 0, 0, 0, 50_000, false));
				if (stock(server, id) == 0) StaffService.hurry(server);
				return new double[] {x0, home.good(good).pressure(), stock(server, id)};
			});
			int bought = (int) x[2];
			check(bought > 0, "the carrier bought no %s here", good);
			check(Math.abs((x[0] - x[1]) - bought * impact) < 0.05, "buying %d moved X by %.2f on the server (expected %.2f, a player %d)", bought, x[0] - x[1],
					bought * impact, bought);
			MarketSnapshotS2C after = newSnapshot(context, screen, before);
			GoodView now = after.goods().stream().filter(v -> v.goods().equals(good)).findFirst().orElseThrow();
			// The open screen got the new X (the snapshot's own value, before the client's recovery since).
			check(Math.abs(now.pressure() - x[1]) < 0.3, "the open screen got X %.2f, the server has %.2f after the carrier bought", now.pressure(), x[1]);
			long newPrice = PriceModel.buyPrice(now.params(), now.state().pressure());
			long asPlayer = PriceModel.buyPrice(now.params(), x[0] - bought);
			oldPrice = PriceModel.buyPrice(now.params(), x[0]);
			// A cheap good may not move by a whole coin; the move of X above is the check then.
			check(newPrice >= oldPrice, "the buy price went down after the carrier bought %d (%dc -> %dc)", bought, oldPrice, newPrice);
			if (asPlayer - oldPrice >= 4) {
				check(newPrice > oldPrice, "the buy price did not go up after the carrier bought %d (%dc -> %dc, a player %dc)", bought, oldPrice, newPrice, asPlayer);
				check(newPrice - oldPrice < asPlayer - oldPrice, "the carrier moved the price as much as a player would (%dc -> %dc, a player %dc)", oldPrice, newPrice,
						asPlayer);
			}
			int rowY = showRow(context, screen, good);
			mouseAway(context);
			List<TextRecorder.Text> row = rowTexts(TextRecorder.capture(context), rowY);
			check(strings(row).contains(coins(newPrice)), "the row of %s does not show the new price %s: %s", good, coins(newPrice), strings(row));
			screenshot(context, result, "26-22_carrier_moved_price");
		} finally {
			fresh(s, c -> {
			});
		}
	}

	private static int stock(net.minecraft.server.MinecraftServer server, int id) {
		return MarketRegistry.get(server).employees().stream().filter(e -> e.id() == id).findFirst().orElseThrow().stock();
	}

	/**
	 * The dearest plain good of the stall's market with stock to buy that a carrier may be hired for (the player can see
	 * it; the other market deals in it, and gets it if no such good is shared).
	 */
	private static Identifier dearGood(Session s) {
		return s.world.getServer().computeOnServer(server -> {
			var home = market(server, s.stall);
			var other = other(server, home);
			long now = MarketUpkeep.touch(server.overworld(), other);
			java.util.UUID owner = player(server).getUUID();
			java.util.function.Predicate<Identifier> usable = g -> {
				var def = GoodsCatalog.get(g);
				return def != null && def.buy() && def.sell() && def.unit() == 1 && def.components().isEmpty() && !home.isSpecial(g) && !other.isSpecial(g)
						&& home.good(g).stock() >= 32 && Reputation.canSee(home, owner, g, now);
			};
			java.util.Comparator<Identifier> byPrice = java.util.Comparator.comparingDouble(g -> GoodsCatalog.get(g).basePrice());
			Identifier good = home.regularGoods().stream().filter(usable).filter(other.regularGoods()::contains).max(byPrice).orElse(null);
			if (good == null) {
				good = home.regularGoods().stream().filter(usable).max(byPrice).orElseThrow(() -> new AssertionError("no good with stock to buy"));
				other.addGood(good, new GoodState(1.0, 0, GoodsCatalog.get(good).targetStock(), now));
			}
			MarketRegistry.get(server).setDirty();
			return good;
		});
	}
}
