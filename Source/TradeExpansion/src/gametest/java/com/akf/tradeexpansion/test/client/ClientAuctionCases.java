package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.board.AuctionService;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.AuctionLot;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import com.akf.tradeexpansion.network.BoardS2C;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** AE (v1.59): an auction on the board (checklist 67-2, 67-3, 67-7). */
final class ClientAuctionCases {
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 2}, {1920, 1080, 4}};

	private ClientAuctionCases() {
	}

	private static String squeeze(String s) {
		return s.replaceAll("\\s", "");
	}

	/** v2.26: the guild outbids the player; the text above the hotbar shows and fits the screen, with the longest item name. */
	static void notice(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		try {
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				context.setScreen(() -> null);
				context.waitTicks(5);
				s.world.getServer().runOnServer(server -> {
					long today = AuctionService.today(server);
					Identifier guild = RivalGuilds.all().keySet().iterator().next();
					var player = player(server);
					player.closeContainer(); // setScreen(null) of the case before leaves it open on the server, and the notice waits
					market(server, stall).setAuction(AuctionLot.open("minecraft:enchanted_golden_apple", 2400, today - 1, today + 2, 1200, guild, 9000)
							.withPlayerBid(player.getUUID(), player.getPlainTextName(), 1200));
					AuctionService.update(server);
				});
				context.waitTicks(270); // the chat lines have faded out
				int[] widths = context.computeOnClient(c -> {
					Component text = (Component) get(c.gui.hud, "overlayMessageString");
					check(text != null && text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
							&& t.getKey().equals("message.ak_trade_expansion.auction.notice"), "above the hotbar: %s", text);
					return new int[] {c.font.width(text), c.getWindow().getGuiScaledWidth()};
				});
				check(widths[0] <= widths[1] - 8, "the notice (%s) is %d wide on a screen of %d", language, widths[0], widths[1]);
				screenshot(context, result, "67-12_auction_notice_" + language);
				context.waitTicks(200); // until it is gone
			}
		} finally {
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			s.world.getServer().runOnServer(server -> market(server, stall).setAuction(null));
		}
	}

	/** The label of the board's button of the auctions. */
	private static Component viewLabel(ClientGameTestContext context, Object boardTab) {
		return context.computeOnClient(c -> ((net.minecraft.client.gui.components.Button[]) get(boardTab, "viewButtons"))[1].getMessage());
	}

	/**
	 * The stall's market holds an auction (set on the server: elytra, the guild bid 3,300c): its row is in the board's
	 * auctions, a click chooses it, the right panel shows the highest bid and the bid buttons, at every size and in both
	 * languages; "Bid" makes the player the leader on the server.
	 */
	static void board(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		s.world.getServer().runOnServer(server -> WalletService.give(player(server), 10_000));
		List<String> problems = new ArrayList<>();
		try {
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				long marketId = s.world.getServer().computeOnServer(server -> {
					long today = AuctionService.today(server);
					Identifier guild = RivalGuilds.all().keySet().iterator().next();
					var market = market(server, stall);
					market.setAuction(AuctionLot.open("minecraft:elytra", 6000, today, today + 3, 3000, guild, 4000).withGuildBid(3300, today));
					return market.id();
				});
				MarketScreen screen = ClientDisplayCases.reopen(s);
				context.clickScreenButton("screen.ak_trade_expansion.tab.board");
				context.waitTicks(10);
				Object tab = get(screen, "boardTab");
				// v2.31: the markets first; the button of the auctions tells how many
				check(context.computeOnClient(c -> String.valueOf(get(tab, "view")).equals("MARKETS")), "the board did not open with the markets: %s", get(tab, "view"));
				String one = context.computeOnClient(c -> Component.translatable("screen.ak_trade_expansion.board.view.count",
						Component.translatable("screen.ak_trade_expansion.board.view.auctions"), 1).getString());
				check(viewLabel(context, tab).getString().equals(one), "the button does not say \"%s\": %s", one, viewLabel(context, tab).getString());
				check(viewLabel(context, tab).getStyle().getColor() == null, "the button is coloured with nothing to collect");
				ClientDisplayCases.boardView(context, screen, "AUCTIONS");
				int x = context.computeOnClient(c -> leftPos(screen)) + constant(MarketScreen.class, "LIST_X") + 20;
				int y = ClientDisplayCases.boardRowsY(context, screen) + 5;
				// the row's tooltip
				moveTo(context, x, y);
				context.waitTicks(2);
				List<TextRecorder.Text> hovered = TextRecorder.capture(context);
				String tip = squeeze(String.join("", strings(tooltip(hovered))));
				String rules = context.computeOnClient(c -> Component.translatable("screen.ak_trade_expansion.board.auction.tooltip.choose").getString());
				check(tip.contains(squeeze(rules)), "the lot's tooltip does not say \"%s\": %s", rules, tip);
				String worth = context.computeOnClient(c -> Component.translatable("screen.ak_trade_expansion.board.auction.tooltip.worth", CoinItem.formatCopper(6000),
						RivalGuilds.name(RivalGuilds.all().keySet().iterator().next()), CoinItem.formatCopper(5400), CoinItem.formatCopper(9000)).getString());
				check(tip.contains(squeeze(worth)), "the lot's tooltip does not say \"%s\": %s", worth, tip);
				problems.addAll(context.computeOnClient(client -> LayoutCheck.check(language + " lot tooltip", tooltip(hovered),
						client.getWindow().getGuiScaledWidth(), client.getWindow().getGuiScaledHeight(), null)));
				clickAt(context, x, y);
				context.waitTicks(2);
				check(Long.valueOf(marketId).equals(get(tab, "selectedLot")), "the click did not choose the lot: %s", get(tab, "selectedLot"));
				check(String.valueOf(get(screen, "tab")).equals("BOARD"), "the click on the lot left the board: %s", get(screen, "tab"));
				String bid = context.computeOnClient(c -> Component.translatable("screen.ak_trade_expansion.board.auction.bid", CoinItem.formatCopper(3630)).getString());
				String highest = context.computeOnClient(c -> Component.translatable("screen.ak_trade_expansion.board.auction.panel.bid", CoinItem.formatCopper(3300)).getString());
				String value = context.computeOnClient(c -> Component.translatable("screen.ak_trade_expansion.board.auction.panel.worth", CoinItem.formatCopper(6000)).getString());
				for (int[] size : SIZES) {
					context.getInput().resizeWindow(size[0], size[1]);
					context.runOnClient(client -> {
						client.options.guiScale().set(size[2]);
						client.resizeGui();
					});
					context.waitTicks(3);
					String where = String.format("%s %dx%d GUI %d auction", language, size[0], size[1], size[2]);
					ClientChecklistTests.checkLayout(context, result, where, size == SIZES[0], problems, null);
					String shown = ClientStaffCases.all(context);
					check(shown.contains(squeeze(highest)), "%s: the panel does not say \"%s\": %s", where, highest, shown);
					check(shown.contains(squeeze(value)), "%s: the panel does not say \"%s\": %s", where, value, shown);
					check(shown.contains(squeeze(bid)), "%s: no button \"%s\": %s", where, bid, shown);
				}
				context.getInput().resizeWindow(854, 480);
				context.runOnClient(client -> {
					client.options.guiScale().set(0);
					client.resizeGui();
				});
				context.waitTicks(3);
				if (language.equals(ClientChecklistTests.LANGUAGE)) {
					clickWidget(context, bid);
					context.waitTicks(10);
					UUID leader = s.world.getServer().computeOnServer(server -> market(server, stall).auction().bidder().orElse(null));
					UUID me = s.world.getServer().computeOnServer(server -> player(server).getUUID());
					check(me.equals(leader), "\"%s\" did not make the player the leader: %s", bid, leader);
					screenshot(context, result, "67-3_auction_bid");
					// leading now: the buttons cannot be pressed
					s.world.getServer().runOnServer(server -> {
						var lot = market(server, stall).auction();
						check(lot.bid() == 3630, "the bid on the server is %s", lot.bid());
					});
				}
				// 67-14: won at another market, waiting there
				context.setScreen(() -> null);
				BoardS2C.LotView waiting = s.world.getServer().computeOnServer(server -> new BoardS2C.LotView(marketId, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE),
						AuctionService.name(server, "minecraft:enchanted_golden_apple"), Component.literal("とても長い名前の港町の大きな市場"), 480, -320, 3993, 4393, BoardS2C.LotView.YOU, "Player0",
						RivalGuilds.all().keySet().iterator().next(), 0, true, 2400, 2160, 3600, true));
				MarketScreen again = ClientDisplayCases.reopen(s);
				context.clickScreenButton("screen.ak_trade_expansion.tab.board");
				context.waitTicks(10);
				Object boardTab = get(again, "boardTab");
				context.runOnClient(c -> {
					BoardS2C now = (BoardS2C) get(boardTab, "board");
					set(boardTab, "board", new BoardS2C(now.marketId(), now.radius(), now.markets(), now.news(), now.events(), now.moves(), now.feats(), List.of(waiting)));
					call(again, "updateButtons");
				});
				check(viewLabel(context, boardTab).getStyle().getColor() != null, "the button is not coloured with a lot to collect");
				screenshot(context, result, "9-10_board_views_" + language);
				ClientDisplayCases.boardView(context, again, "AUCTIONS");
				moveTo(context, x, y);
				context.waitTicks(2);
				String fetch = context.computeOnClient(c -> Component.translatable("screen.ak_trade_expansion.board.auction.tooltip.fetch", waiting.market()).getString());
				String told = squeeze(String.join("", strings(tooltip(TextRecorder.capture(context)))));
				check(told.contains(squeeze(fetch)), "the tooltip does not say \"%s\": %s", fetch, told);
				clickAt(context, x, y);
				for (int[] size : SIZES) {
					context.getInput().resizeWindow(size[0], size[1]);
					context.runOnClient(client -> {
						client.options.guiScale().set(size[2]);
						client.resizeGui();
					});
					context.waitTicks(3);
					ClientChecklistTests.checkLayout(context, result, String.format("%s %dx%d GUI %d auction waiting", language, size[0], size[1], size[2]), size == SIZES[0], problems, null);
				}
				context.getInput().resizeWindow(854, 480);
				context.runOnClient(client -> {
					client.options.guiScale().set(0);
					client.resizeGui();
				});
				context.waitTicks(3);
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
			s.world.getServer().runOnServer(server -> market(server, stall).setAuction(null));
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}
}
