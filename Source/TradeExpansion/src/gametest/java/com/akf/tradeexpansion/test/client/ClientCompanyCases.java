package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.client.NotebookScreen;
import com.akf.tradeexpansion.company.CompanyData;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Client cases of a player's own company (design AF) — checklist chapter 71. */
final class ClientCompanyCases {
	private ClientCompanyCases() {
	}

	private static final String K = "screen.ak_trade_expansion.company.";
	private static final int[][] SIZES = {{854, 480, 0}, {854, 480, 4}, {1920, 1080, 0}};

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static void resize(ClientGameTestContext context, int[] size) {
		context.getInput().resizeWindow(size[0], size[1]);
		context.runOnClient(client -> {
			client.options.guiScale().set(size[2]);
			client.resizeGui();
		});
		context.waitTicks(3);
	}

	private static void layouts(ClientGameTestContext context, CaseResult.Builder result, String what, List<String> problems) {
		for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
			ClientChecklistTests.setLanguage(context, language);
			for (int[] size : SIZES) {
				resize(context, size);
				ClientChecklistTests.checkLayout(context, result, String.format("%s %s %dx%d GUI %s", what, language, size[0], size[1],
						size[2] == 0 ? "auto" : size[2]), size[1] == 480 && size[2] == 0, problems, null);
			}
		}
		resize(context, SIZES[0]);
		ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
	}

	private static void press(ClientGameTestContext context, Object tab, String field) {
		AbstractWidget w = context.computeOnClient(c -> (AbstractWidget) get(tab, field));
		check(context.computeOnClient(c -> w.isVisible() && w.active), "%s cannot be pressed", field);
		clickWidget(context, w);
		context.waitTicks(2);
	}

	private static CompanyData.Company company(Session s) {
		return s.world.getServer().computeOnServer(server -> CompanyData.get(server).find(player(server).getUUID()));
	}

	private static void shows(ClientGameTestContext context, String... expected) {
		String shown = ClientStaffCases.all(context);
		for (String e : expected) check(shown.contains(ClientStaffCases.squeeze(e)), "the screen does not say \"%s\": %s", e, shown);
	}

	/**
	 * 71-1: the staff tab's "商会" shows the founding page with what is needed; typing a name ("e" too) and "創業" founds a
	 * company, the page then has its name, crest, funds and the ranking of the village; money goes in and out, the list
	 * turns to the branches, renaming and giving up ask first. 71-9 (part): the board's first line and the notebook's page.
	 * No text overlaps in Japanese and English at three sizes.
	 */
	/** Puts {@code stack} into the main hand; what was there (the coins given before, in an empty inventory) moves aside. */
	private static void hold(ServerPlayer player, ItemStack stack) {
		ItemStack was = player.getMainHandItem().copy();
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
		if (!was.isEmpty()) player.getInventory().add(was);
	}

	/** Opens the company tab. @return its {@code CompanyTab} */
	private static Object companyTabOf(ClientGameTestContext context, MarketScreen screen) {
		Object tab = context.computeOnClient(c -> get(screen, "companyTab"));
		check(waitClient(context, c -> get(tab, "data") != null, 60), "no company data");
		context.waitTicks(2);
		context.clickScreenButton("screen.ak_trade_expansion.tab.company");
		context.waitTicks(3);
		check(context.computeOnClient(c -> String.valueOf(get(screen, "tab")).equals("COMPANY")), "the company tab did not open");
		return tab;
	}

	static void companyPage(Session s, CaseResult.Builder result, CaseResult.Builder also) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		List<String> problems = new ArrayList<>();
		TradeExpansionConfig[] old = new TradeExpansionConfig[1];
		Market.Standing[] standing = new Market.Standing[1];
		ItemStack[] held = new ItemStack[1];
		s.world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			old[0] = ConfigManager.copy(TradeExpansionConfig.get());
			TradeExpansionConfig config = ConfigManager.copy(old[0]);
			config.merchant.ranks = false; // the rank is looked at on the server's side
			ConfigManager.apply(config);
			Market market = market(server, stall);
			standing[0] = market.standing(player.getUUID());
			market.setStanding(new Market.Standing(player.getUUID(), 300, MarketClock.now(server.overworld())));
			held[0] = player.getMainHandItem().copy();
			WalletService.give(player, 20_000);
		});
		try {
			context.setScreen(() -> null);
			context.waitTicks(2);
			MarketScreen screen = ClientChecklistTests.openStall(s);
			Object tab = companyTabOf(context, screen);
			screenshot(context, result, "71-1_company_tab");
			shows(context, text(K + "need.rank"), text(K + "found", "5,000c"), text(K + "name"));
			check(!context.computeOnClient(c -> ((AbstractWidget) get(tab, "confirmButton")).active), "\"創業\" can be pressed without a name");
			layouts(context, result, "company_found", problems);

			AbstractWidget nameBox = context.computeOnClient(c -> (AbstractWidget) get(tab, "nameBox"));
			clickWidget(context, nameBox);
			context.getInput().typeChars("Reed");
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyInventory); // "e" is typed, not "close"
			context.waitTicks(2);
			check(context.computeOnClient(c -> c.gui.screen()) == screen, "the inventory key closed the screen while typing");
			s.world.getServer().runOnServer(server -> hold(player(server), new ItemStack(Items.BANNER.red())));
			context.waitTicks(2);
			context.runOnClient(c -> set(screen, "payByCard", false)); // an earlier case may have left a card of an empty account
			long money = serverMoney(s);
			press(context, tab, "confirmButton");
			for (int i = 0; i < 60 && company(s) == null; i++) context.waitTick();
			CompanyData.Company c1 = company(s);
			check(c1 != null && c1.name().startsWith("Reed"), "no company was founded: %s", c1 == null ? null : c1.name());
			check(money - serverMoney(s) == 5_000, "founding took %dc", money - serverMoney(s));
			context.waitTicks(3);
			shows(context, c1.name(), text(K + "title.shares"), text(K + "funds", "0c"), text(K + "here.headquarters"));

			press(context, tab, "depositLargeButton");
			for (int i = 0; i < 60 && company(s).funds() == 0; i++) context.waitTick();
			check(company(s).funds() == 1_000, "+1,000c: funds %d", company(s).funds());
			context.waitTicks(3);
			// A long name, a made-up second branch and a share, for the layouts
			s.world.getServer().runOnServer(server -> {
				CompanyData.Company c = CompanyData.get(server).find(player(server).getUUID());
				c.branch(c.headquarters()).setPoints(1_234, MarketClock.now(server.overworld()));
				set(c, "name", "とても長い名前の暁の貿易商会本家二十字");
				com.akf.tradeexpansion.company.CompanyService.send(player(server), market(server, stall));
			});
			context.waitTicks(4);
			layouts(context, result, "company_shares", problems);
			press(context, tab, "listButton");
			shows(context, text(K + "title.branches", 1, 8));
			layouts(context, result, "company_branches", problems);
			press(context, tab, "renameButton");
			layouts(context, result, "company_rename", problems);
			press(context, tab, "cancelButton");

			// AF-5: a guild's challenge: its row opens its page, accepting takes the fee, the page shows both sides
			s.world.getServer().runOnServer(server -> {
				check(com.akf.tradeexpansion.company.CompanyMatches.challenge(player(server), market(server, stall), null) == null, "no guild challenges the company");
				CompanyData.Company c = CompanyData.get(server).find(player(server).getUUID());
				set(c, "funds", 10_000L);
				com.akf.tradeexpansion.company.CompanyService.send(player(server), market(server, stall));
			});
			context.waitTicks(4);
			layouts(context, result, "company_offer_row", problems);
			int rowX = context.computeOnClient(c -> leftPos(screen)) + constant(MarketScreen.class, "LIST_X") + 40;
			int rowY = context.computeOnClient(c -> topPos(screen)) + constant(MarketScreen.class, "LIST_Y") + constant(MarketScreen.class, "ROW_H") + 6;
			clickAt(context, rowX, rowY);
			context.waitTicks(3);
			CompanyData.Match match = company(s).matches().current();
			shows(context, text(K + "match.accept", CoinItem.formatCopper(match.fee())), text(K + "match.goal", 7, CoinItem.formatCopper(match.goal())));
			layouts(context, result, "company_offer", problems);
			press(context, tab, "confirmButton");
			for (int i = 0; i < 60 && !company(s).matches().current().accepted(); i++) context.waitTick();
			check(company(s).funds() == 10_000 - match.fee(), "the fee: funds %d", company(s).funds());
			s.world.getServer().runOnServer(server -> {
				set(CompanyData.get(server).find(player(server).getUUID()).matches().current(), "score", match.goal() / 3);
				com.akf.tradeexpansion.company.CompanyService.send(player(server), market(server, stall));
			});
			context.waitTicks(4);
			shows(context, text(K + "match.own", CoinItem.formatCopper(match.goal() / 3), CoinItem.formatCopper(match.goal())));
			layouts(context, result, "company_match", problems);
			press(context, tab, "backButton");

			// AF-8: the second rank and half of the trade bring two more rows: the next trend and the policy
			s.world.getServer().runOnServer(server -> {
				Market market = market(server, stall);
				com.akf.tradeexpansion.company.CompanyRanks.set(player(server), 2);
				com.akf.tradeexpansion.company.CompanyRanks.setPoints(player(server), market, 0);
				com.akf.tradeexpansion.company.CompanyService.send(player(server), market);
			});
			context.waitTicks(4);
			shows(context, text(K + "policy.row.none"));
			s.world.getServer().runOnServer(server -> {
				Market market = market(server, stall);
				com.akf.tradeexpansion.company.CompanyRanks.setPoints(player(server), market, 20_000);
				com.akf.tradeexpansion.company.CompanyService.send(player(server), market);
			});
			context.waitTicks(4);
			// v2.20: an influential branch without a policy says that one brings orders
			shows(context, text(K + "rank", text("company.ak_trade_expansion.rank.2")), text(K + "policy.row.orders"));
			layouts(context, result, "company_rank", problems);
			int rowH = constant(MarketScreen.class, "ROW_H");
			CompanyData.Company own = company(s);
			boolean trend = context.computeOnClient(c -> !((com.akf.tradeexpansion.network.CompanyS2C) get(tab, "data")).choices().orElseThrow().trends().isEmpty());
			if (trend) {
				clickAt(context, rowX, rowY + rowH);
				context.waitTicks(3);
				check(!context.computeOnClient(c -> ((AbstractWidget) get(tab, "confirmButton")).active), "a trend can be chosen without picking one");
				clickAt(context, rowX, rowY);
				context.waitTicks(3);
				shows(context, text(K + "trend.title"), text(K + "trend.confirm"));
				layouts(context, result, "company_trend", problems);
				press(context, tab, "confirmButton");
				context.waitTicks(6);
				shows(context, text(K + "done.trend"));
			}
			clickAt(context, rowX, rowY + rowH);
			context.waitTicks(3);
			clickAt(context, rowX, rowY);
			context.waitTicks(3);
			shows(context, text(K + "policy.title"), text(K + "policy.confirm"));
			layouts(context, result, "company_policy", problems);
			press(context, tab, "confirmButton");
			for (int i = 0; i < 60 && own.branches().getFirst().policy() == null; i++) context.waitTick();
			check(own.branches().getFirst().policy() != null, "no policy was chosen");
			context.waitTicks(3);
			layouts(context, result, "company_policy_chosen", problems);

			// AF-10: the top rank brings the row of the statue, which asks first
			s.world.getServer().runOnServer(server -> {
				com.akf.tradeexpansion.company.CompanyRanks.set(player(server), 4);
				WalletService.give(player(server), 60_000);
				com.akf.tradeexpansion.company.CompanyService.send(player(server), market(server, stall));
			});
			context.waitTicks(30); // the advancements of the rank: their toasts slide in over the screen's edge
			context.runOnClient(c -> c.gui.toastManager().clear());
			context.waitTicks(2);
			shows(context, text(K + "statue.row", "50,000c"));
			layouts(context, result, "company_top_rank", problems);
			clickAt(context, rowX, rowY + 2 * rowH);
			context.waitTicks(3);
			shows(context, text(K + "statue.confirm"));
			layouts(context, result, "company_statue", problems);
			long before = serverMoney(s);
			press(context, tab, "confirmButton");
			for (int i = 0; i < 60 && serverMoney(s) == before; i++) context.waitTick();
			check(before - serverMoney(s) == 50_000, "the statue took %dc", before - serverMoney(s));
			check(s.world.getServer().computeOnServer(server -> player(server).getInventory().getNonEquipmentItems().stream().anyMatch(i -> i.is(com.akf.tradeexpansion.registry.ModBlocks.COMPANY_STATUE.asItem()))),
					"no statue in the inventory");
			context.waitTicks(3);
			shows(context, text(K + "done.statue", "50,000c"));

			// The order of the village on the request tab
			s.world.getServer().runOnServer(server -> {
				Market market = market(server, stall);
				com.akf.tradeexpansion.quest.QuestService.reroll(server.overworld(), market, MarketClock.now(server.overworld()));
				check(market.requests().stream().anyMatch(com.akf.tradeexpansion.quest.Request::isOrder), "the village orders nothing");
				com.akf.tradeexpansion.trade.TradeService.broadcast(server, com.akf.tradeexpansion.market.MarketRegistry.get(server), java.util.Set.of(market.id()),
						MarketClock.now(server.overworld()));
			});
			context.clickScreenButton("screen.ak_trade_expansion.tab.quest");
			context.waitTicks(4);
			int order = context.computeOnClient(c -> {
				var requests = ((com.akf.tradeexpansion.network.MarketSnapshotS2C) get(screen, "snapshot")).requests();
				for (int i = 0; i < requests.size(); i++) if (requests.get(i).request().isOrder()) return i;
				return -1;
			});
			check(order >= 0, "the order is not on the request tab");
			context.runOnClient(c -> set(screen, "scroll", Math.max(0, order - 2)));
			int scrolled = context.computeOnClient(c -> (Integer) get(screen, "scroll"));
			clickAt(context, rowX, rowY + (order - scrolled - 1) * rowH);
			context.waitTicks(3);
			shows(context, text("screen.ak_trade_expansion.quest.order.panel"));
			layouts(context, result, "company_order", problems);
			companyTabOf(context, screen);
			s.world.getServer().runOnServer(server -> set(CompanyData.get(server).find(player(server).getUUID()), "funds", 1_000L));

			try {
				// The board's first line opens this page
				context.clickScreenButton("screen.ak_trade_expansion.tab.board");
				context.waitTicks(10);
				shows(context, "村の勢力：1位");
				layouts(context, also, "board_with_company", problems);
				int x = context.computeOnClient(c -> leftPos(screen)) + constant(MarketScreen.class, "LIST_X") + 40;
				int y = context.computeOnClient(c -> topPos(screen)) + constant(MarketScreen.class, "LIST_Y") + 6;
				clickAt(context, x, y); // the match comes first
				context.waitTicks(4);
				check(context.computeOnClient(c -> String.valueOf(get(tab, "mode")).equals("MATCH")), "the board's first line did not open the match");
				context.clickScreenButton("screen.ak_trade_expansion.tab.board");
				context.waitTicks(4);
				clickAt(context, x, y + constant(MarketScreen.class, "ROW_H"));
				context.waitTicks(4);
				check(context.computeOnClient(c -> String.valueOf(get(screen, "tab")).equals("COMPANY")),
						"the board's line did not open the company page");

				// The notebook's company page
				context.setScreen(() -> null);
				context.waitTicks(2);
				s.world.getServer().runOnServer(server -> LedgerService.send(player(server), true));
				context.waitForScreen(NotebookScreen.class);
				context.waitTicks(3);
				clickWidget(context, text("screen.ak_trade_expansion.notebook.tab.company"));
				context.waitTicks(2);
				shows(context, text(K + "title.branches", 1, 8), text(K + "extra_staff", 0));
				layouts(context, also, "notebook_company", problems);
			} catch (Throwable t) {
				throw new ClientChecklistTests.AlsoFailed(t);
			}

			// Giving it up asks first
			context.setScreen(() -> null);
			context.waitTicks(2);
			MarketScreen again = ClientChecklistTests.openStall(s);
			Object tab2 = companyTabOf(context, again);
			context.runOnClient(c -> set(again, "payByCard", false));
			press(context, tab2, "dissolveButton");
			check(company(s) != null, "given up without asking");
			layouts(context, result, "company_dissolve", problems);
			money = serverMoney(s);
			press(context, tab2, "confirmButton");
			for (int i = 0; i < 60 && company(s) != null; i++) context.waitTick();
			check(company(s) == null && serverMoney(s) - money == 1_000, "giving up paid %dc", serverMoney(s) - money);
			context.waitTicks(3);
			shows(context, text(K + "need.rank"));
		} finally {
			resize(context, SIZES[0]);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				ServerPlayer player = player(server);
				CompanyData.get(server).all().removeIf(c -> c.owner().equals(player.getUUID()));
				for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
					if (player.getInventory().getItem(i).is(com.akf.tradeexpansion.registry.ModBlocks.COMPANY_STATUE.asItem())) player.getInventory().setItem(i, ItemStack.EMPTY);
				}
				player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held[0]);
				market(server, stall).setStanding(standing[0] != null ? standing[0]
						: new Market.Standing(player.getUUID(), 0, MarketClock.now(server.overworld())));
				ConfigManager.apply(old[0]);
			});
			context.waitTicks(2);
		}
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/**
	 * 71-34 (pictures): the hall of a company built at the stall's market, from the front and inside with the frames of its
	 * records, a statue beside it; the hall's sign opens the company page.
	 */
	static void companyHall(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		TradeExpansionConfig[] old = new TradeExpansionConfig[1];
		ClientTownCases.Saved saved = ClientTownCases.save(s);
		net.minecraft.resources.Identifier id = com.akf.tradeexpansion.TradeExpansion.id("company_hall");
		ItemStack[] held = new ItemStack[1];
		BlockPos[] statue = new BlockPos[1];
		com.akf.tradeexpansion.development.Facility[] hall = new com.akf.tradeexpansion.development.Facility[1];
		s.world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			old[0] = ConfigManager.copy(TradeExpansionConfig.get());
			TradeExpansionConfig config = ConfigManager.copy(old[0]);
			config.merchant.ranks = false;
			config.development.requireMaterials = false;
			ConfigManager.apply(config);
			held[0] = player.getMainHandItem().copy();
			WalletService.give(player, 5_000);
		});
		try {
			context.setScreen(() -> null);
			context.waitTicks(2);
			s.world.getServer().runOnServer(server -> {
				ServerPlayer player = player(server);
				Market market = market(server, stall);
				long now = MarketClock.now(server.overworld());
				market.setStanding(new Market.Standing(player.getUUID(), 400, now));
				market.setDevelopment(100_000, now);
			});
			MarketScreen screen = ClientChecklistTests.openStall(s);
			s.world.getServer().runOnServer(server -> {
				ServerPlayer player = player(server);
				Market market = market(server, stall);
				hold(player, new ItemStack(Items.BANNER.blue()));
				com.akf.tradeexpansion.company.CompanyService.handle(player, new com.akf.tradeexpansion.network.CompanyRequestC2S(market.id(),
						com.akf.tradeexpansion.network.CompanyRequestC2S.Action.FOUND, 0, "暁商会", false));
				CompanyData.Company c = CompanyData.get(server).find(player.getUUID());
				check(c != null, "no company was founded");
				com.akf.tradeexpansion.company.CompanyRanks.set(player, 4);
				c.matches().beaten().addAll(com.akf.tradeexpansion.data.RivalGuilds.all().keySet());
				var outcome = com.akf.tradeexpansion.development.FacilityBuilder.build(player, server.overworld(), market, id, MarketClock.now(server.overworld()));
				check(outcome.result() == com.akf.tradeexpansion.trade.TradeResult.SUCCESS, "building the hall gave %s", outcome.result());
				com.akf.tradeexpansion.development.FacilityBuilder.completeNow(server.overworld(), market);
				hall[0] = market.facilities().get(id);
				check(com.akf.tradeexpansion.company.CompanyHall.frames(server.overworld(), hall[0].box()).size() == c.matches().beaten().size() + 1, "%d frames",
						com.akf.tradeexpansion.company.CompanyHall.frames(server.overworld(), hall[0].box()).size());
				var facing = com.akf.tradeexpansion.development.SiteFinder.facing(hall[0].rotation());
				BlockPos front = hall[0].front();
				statue[0] = new BlockPos(front.getX(), hall[0].box().minY() + 1, front.getZ()).relative(facing, 2).relative(facing.getClockWise(), 3);
				server.overworld().setBlockAndUpdate(statue[0], com.akf.tradeexpansion.registry.ModBlocks.COMPANY_STATUE.defaultBlockState()
						.setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, facing));
			});
			context.setScreen(() -> null);
			s.world.getServer().runCommand("time set 6000");
			s.world.getServer().runCommand("weather clear");
			s.world.getServer().runCommand("gamemode spectator @a");
			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(client -> {
				client.resizeGui();
				if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			var box = hall[0].box();
			var facing = com.akf.tradeexpansion.development.SiteFinder.facing(hall[0].rotation());
			var side = facing.getClockWise();
			var center = new net.minecraft.world.phys.Vec3((box.minX() + box.maxX() + 1) / 2.0, box.minY() + 4, (box.minZ() + box.maxZ() + 1) / 2.0);
			java.util.function.BiFunction<double[], net.minecraft.world.phys.Vec3, net.minecraft.world.phys.Vec3> at = (d, from) -> from.add(
					facing.getStepX() * d[0] + side.getStepX() * d[1], d[2], facing.getStepZ() * d[0] + side.getStepZ() * d[1]);
			ClientLookCases.view(s, at.apply(new double[] {15, 6, 4}, center), center);
			screenshot(context, result, "71-34_hall_front");
			var inside = new net.minecraft.world.phys.Vec3(center.x, box.minY() + 2.6, center.z);
			ClientLookCases.view(s, at.apply(new double[] {2, 0, 0}, inside), at.apply(new double[] {-3, 0, -0.3}, inside));
			screenshot(context, result, "71-34_hall_back_wall");
			ClientLookCases.view(s, at.apply(new double[] {-1, 3, 0}, inside), at.apply(new double[] {0, -4, -0.3}, inside));
			screenshot(context, result, "71-34_hall_side_wall");
			var figure = net.minecraft.world.phys.Vec3.atCenterOf(statue[0]).add(0, 0.4, 0);
			ClientLookCases.view(s, at.apply(new double[] {3, 1, 0.6}, figure), figure);
			screenshot(context, result, "71-34_statue");

			// The sign opens the company page
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(client -> {
				client.resizeGui();
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			s.world.getServer().runCommand("gamemode survival @a");
			BlockPos sign = hall[0].core().relative(facing, 2);
			teleport(s, sign.getX() + 0.5, sign.getY(), sign.getZ() + 0.5);
			s.world.getServer().runOnServer(server -> {
				ServerPlayer player = player(server);
				com.akf.tradeexpansion.development.FacilityBuilder.useSign(player, server.overworld(), hall[0].core(),
						server.overworld().getBlockState(hall[0].core()));
			});
			context.waitForScreen(MarketScreen.class);
			context.waitTicks(10);
			MarketScreen page = (MarketScreen) context.computeOnClient(client -> client.gui.screen());
			check(context.computeOnClient(c -> String.valueOf(get(page, "tab")).equals("COMPANY")),
					"the sign did not open the company page");
			screenshot(context, result, "71-34_sign_page");
		} finally {
			context.setScreen(() -> null);
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(client -> {
				client.resizeGui();
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			s.world.getServer().runCommand("gamemode survival @a");
			s.world.getServer().runOnServer(server -> {
				ServerPlayer player = player(server);
				CompanyData.get(server).all().removeIf(c -> c.owner().equals(player.getUUID()));
				if (hall[0] != null) {
					com.akf.tradeexpansion.company.CompanyHall.removeFrames(server.overworld(), hall[0]);
					var b = hall[0].box();
					for (BlockPos q : BlockPos.betweenClosed(b.minX(), b.minY() + 1, b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
						server.overworld().setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
					}
				}
				if (statue[0] != null) server.overworld().setBlock(statue[0], net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
				player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held[0]);
				ConfigManager.apply(old[0]);
			});
			ClientTownCases.restore(s, saved, List.of("company_hall"), List.of());
			teleport(s, stall.getX() + 0.5, stall.getY(), stall.getZ() + 2.5);
		}
	}
}
