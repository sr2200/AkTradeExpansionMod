package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BankRequestC2S;
import com.akf.tradeexpansion.network.LotteryS2C;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Client cases of the lottery on the bank tab (design X) — checklist chapter 58. */
final class ClientLotteryCases {
	private ClientLotteryCases() {
	}

	private static final String S = "screen.ak_trade_expansion.";
	private static final int[][] SIZES = {{854, 480, 0}, {854, 480, 4}, {1920, 1080, 2}, {1920, 1080, 0}};

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static void resize(ClientGameTestContext context, int width, int height, int guiScale) {
		context.getInput().resizeWindow(width, height);
		context.runOnClient(client -> {
			client.options.guiScale().set(guiScale);
			client.resizeGui();
		});
		context.waitTicks(3);
	}

	private static int tickets(Session s) {
		return s.world.getServer().computeOnServer(server -> player(server).getInventory().countItem(ModItems.LOTTERY_TICKET));
	}

	@SuppressWarnings("unchecked")
	private static Button buyButton(ClientGameTestContext context, MarketScreen screen, int index) {
		return context.computeOnClient(c -> ((List<Button>) get(screen, "lotteryWidgets")).get(index));
	}

	/**
	 * 58-1: the bank tab's "宝くじ" shows the drawn lottery (round, days left, jackpot, prizes) and the scratch card with
	 * their buy buttons; "口座" goes back. No text overlaps or runs out at 854×480 (GUI auto and 4) and 1920×1080, in
	 * Japanese and English. 58-2 (part): "1枚" takes 100c and gives a ticket.
	 */
	/**
	 * Gives the player a valid card (a deposit and a card from the open trade screen's bank, on the server), so that the
	 * bank pages show the payment switch (X / Y: lottery and shares can be paid by card).
	 */
	static void giveCard(Session s, MarketScreen screen) {
		long id = s.context.computeOnClient(c -> screen.getMenu().marketId());
		s.world.getServer().runOnServer(server -> {
			var p = player(server);
			BankService.handle(p, new BankRequestC2S(id, BankRequestC2S.Action.DEPOSIT, 1_000));
			BankService.handle(p, new BankRequestC2S(id, BankRequestC2S.Action.ISSUE_CARD, 0));
		});
		check(waitClient(s.context, c -> get(screen, "account") instanceof AccountS2C a && a.validCard(), 40), "the screen does not know the new card");
	}

	/** The payment switch, shown with a card, set to cash ("カード" → "現金"), so that the cash checks below stay as they were. */
	static void payInCash(ClientGameTestContext context) {
		clickWidget(context, text(S + "pay.card"));
		context.waitTicks(2);
		check(ClientStaffCases.all(context).contains(ClientStaffCases.squeeze(text(S + "pay.cash"))), "the payment switch did not turn to cash");
	}

	/** Takes the cards {@link #giveCard} gave out of the inventory again (later cases expect none). */
	static void removeCards(Session s) {
		s.world.getServer().runOnServer(server -> {
			var inventory = player(server).getInventory();
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				if (inventory.getItem(i).is(ModItems.BANK_CARD)) inventory.setItem(i, ItemStack.EMPTY);
			}
		});
	}

	static void lotteryTab(Session s, CaseResult.Builder result, CaseResult.Builder also) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		s.world.getServer().runOnServer(server -> WalletService.give(player(server), 5_000));
		context.setScreen(() -> null);
		context.waitTicks(2);
		MarketScreen screen = ClientChecklistTests.openStall(s);
		List<String> problems = new ArrayList<>();
		try {
			context.clickScreenButton(S + "tab.bank");
			context.waitTicks(3);
			giveCard(s, screen);
			clickWidget(context, text(S + "bank.mode.lottery"));
			context.waitTicks(2);
			payInCash(context); // 58-10 (part): the payment switch shows on the lottery page; the layout checks below include it
			LotteryS2C lottery = context.computeOnClient(c -> (LotteryS2C) get(screen, "lottery"));
			check(lottery != null && lottery.enabled(), "the screen has no lottery: %s", lottery);
			String shown = ClientStaffCases.all(context);
			for (String line : List.of(text(S + "lottery.ticket.title", lottery.round(), lottery.daysLeft()),
					text(S + "lottery.ticket.jackpot", ClientStaffCases.coins(lottery.jackpot())),
					text(S + "lottery.scratch.title", ClientStaffCases.coins(lottery.scratchPrice())))) {
				check(shown.contains(ClientStaffCases.squeeze(line)), "the lottery page does not say \"%s\": %s", line, shown);
			}
			check(!shown.contains(ClientStaffCases.squeeze(text(S + "bank.deposit"))), "the lottery page still shows the account: %s", shown);
			screenshot(context, result, "58-1_lottery");

			// 58-2 (part): one ticket for 100c
			try {
				int before = tickets(s);
				long money = serverMoney(s);
				clickWidget(context, buyButton(context, screen, 0));
				for (int i = 0; i < 40 && tickets(s) == before; i++) context.waitTick();
				context.waitTicks(3);
				check(tickets(s) == before + 1 && money - serverMoney(s) == lottery.ticketPrice(), "\"1枚\": %d -> %d tickets, %dc taken",
						before, tickets(s), money - serverMoney(s));
			} catch (Throwable t) {
				throw new ClientChecklistTests.AlsoFailed(t);
			}

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size[0], size[1], size[2]);
					ClientChecklistTests.checkLayout(context, result, String.format("lottery %s %dx%d GUI %s", language, size[0], size[1],
							size[2] == 0 ? "auto" : size[2]), size[0] == 854, problems, null);
				}
			}
			resize(context, 854, 480, 0);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			clickWidget(context, text(S + "bank.mode.account"));
			context.waitTicks(2);
			check(ClientStaffCases.all(context).contains(ClientStaffCases.squeeze(text(S + "bank.deposit"))), "\"口座\" does not show the account again");
		} finally {
			resize(context, 854, 480, 0);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				var inventory = player(server).getInventory();
				for (int i = 0; i < inventory.getContainerSize(); i++) {
					if (inventory.getItem(i).is(ModItems.LOTTERY_TICKET)) inventory.setItem(i, ItemStack.EMPTY);
				}
			});
			removeCards(s);
			context.waitTicks(2);
		}
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}
}
