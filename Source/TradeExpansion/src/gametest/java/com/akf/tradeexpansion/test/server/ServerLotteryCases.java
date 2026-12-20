package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.LotteryMath;
import com.akf.tradeexpansion.lottery.LotteryData;
import com.akf.tradeexpansion.lottery.LotteryService;
import com.akf.tradeexpansion.lottery.LotteryTicket;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BankRequestC2S;
import com.akf.tradeexpansion.network.LotteryS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.registry.ModItems;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** Server cases of chapter 58 (the lottery, design X). */
final class ServerLotteryCases {
	private ServerLotteryCases() {
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("lottery_tickets", List.of("58-2", "58-3", "58-4", "58-5", "58-7", "58-9"),
				"銀行タブの要求で定期くじを1枚・10枚買うと現金が減って番号1つ・10個の券が入り、積み立てが1枚 14c ずつ増え、お金が足りない時と11枚の時は断られ、"
						+ "抽選の前に券を使うと「あと N 日」が出て券が残り、1枚目の番号で抽選すると全員に当選番号のチャットが出て1等の賞金が積み立ての等分になり、"
						+ "積み立てが最初の額から始め直し、券を使うと賞金が財布に入って券が消え、10枚の券は等級どおりの合計が入り、"
						+ "売れていない回は抽選されず回の番号もそのまま、1等が出ない回は積み立てが繰り越され、保存データを書き出して読み直しても回・積み立て・抽選の結果が残ること"
						+ "（抽選は日の時計を進めず、当選番号を決めて直接行った）",
				ctx -> {
					ctx.config(cfg -> cfg.bank.minMarketLevel = 1);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = c.server();
						c.openStall(player, stall);
						c.emptyInventory(player);
						LotteryData data = LotteryService.data(server);
						if (data.sold() > 0) LotteryService.draw(server, data, 0); // a round left by an earlier run
						int round = data.round();
						long jackpot = data.jackpot();

						// 58-2: buying
						c.giveMoney(player, 1_100);
						c.forget(player);
						buy(player, market, true, 1);
						that(result(c, player) == BankService.Result.TICKET_BOUGHT, "buying a ticket: %s", result(c, player));
						that(c.balance(player) == 1_000, "money after a ticket: %d", c.balance(player));
						List<ItemStack> tickets = tickets(player);
						that(tickets.size() == 1, "tickets after buying one: %d", tickets.size());
						LotteryTicket first = tickets.getFirst().get(ModDataComponents.LOTTERY_TICKET);
						that(first != null && first.round() == round && first.numbers().size() == 1, "the ticket: %s (round %d)", first, round);
						var shown = c.payloads(player, LotteryS2C.class);
						that(!shown.isEmpty() && shown.getLast().round() == round && shown.getLast().enabled(), "the bank tab's lottery: %s", shown);
						buy(player, market, true, 10);
						that(c.balance(player) == 0, "money after ten tickets: %d", c.balance(player));
						tickets = tickets(player);
						ItemStack firstStack = tickets.stream().filter(t -> numbers(t) == 1).findFirst().orElse(ItemStack.EMPTY);
						ItemStack tenStack = tickets.stream().filter(t -> numbers(t) == 10).findFirst().orElse(ItemStack.EMPTY);
						LotteryTicket ten = tenStack.get(ModDataComponents.LOTTERY_TICKET);
						that(tickets.size() == 2 && ten != null && ten.round() == round && first.equals(firstStack.get(ModDataComponents.LOTTERY_TICKET)),
								"the ticket of ten: %s (%d tickets)", ten, tickets.size());
						that(data.sold() == 11 && data.jackpot() == jackpot + 11 * 14, "sold %d, jackpot %d (expected %d)", data.sold(), data.jackpot(), jackpot + 154);
						buy(player, market, true, 1);
						that(result(c, player) == BankService.Result.INSUFFICIENT_FUNDS && tickets(player).size() == 2, "buying without money: %s", result(c, player));
						c.giveMoney(player, 2_000);
						buy(player, market, true, 11);
						that(result(c, player) == BankService.Result.INVALID_REQUEST && c.balance(player) == 2_000, "buying eleven: %s", result(c, player));

						// 58-3: before the draw
						c.forget(player);
						that(!LotteryService.cash(player, firstStack) && !firstStack.isEmpty(), "a ticket was cashed before the draw");
						that(c.gotMessage(player, "message.ak_trade_expansion.lottery.wait"), "no days-left message: %s", c.messages(player));

						// 58-4: the draw
						long pool = data.jackpot();
						int winning = first.numbers().getFirst();
						int winners = 1;
						for (int n : ten.numbers()) if (n == winning) winners++;
						c.forget(player);
						LotteryData.Result drawn = LotteryService.draw(server, data, winning);
						that(drawn != null && drawn.round() == round && drawn.winners() == winners && drawn.prize1() == pool / winners,
								"the draw: %s (pool %d, winners %d)", drawn, pool, winners);
						that(c.gotMessage(player, "message.ak_trade_expansion.lottery.draw.won"), "no draw message: %s", c.messages(player));
						that(data.round() == round + 1 && data.sold() == 0, "after the draw: round %d, sold %d", data.round(), data.sold());
						long seed = TradeExpansionConfig.get().lottery.jackpotSeed;
						that(data.jackpot() == seed + pool - drawn.prize1() * winners, "the jackpot after a win: %d", data.jackpot());

						// 58-5: cashing
						long before = c.balance(player);
						c.forget(player);
						that(LotteryService.cash(player, firstStack) && firstStack.isEmpty(), "the winning ticket was not used up");
						that(c.balance(player) == before + drawn.prize1(), "money after the 1st prize: %d -> %d (prize %d)", before, c.balance(player), drawn.prize1());
						that(c.gotMessage(player, "message.ak_trade_expansion.lottery.won"), "no prize message: %s", c.messages(player));
						long expected = 0;
						for (int n : ten.numbers()) {
							expected += switch (LotteryMath.tier(n, winning)) {
								case 1 -> drawn.prize1();
								case 2 -> drawn.prize2();
								case 3 -> drawn.prize3();
								default -> 0;
							};
						}
						before = c.balance(player);
						that(LotteryService.cash(player, tenStack) && tenStack.isEmpty(), "the ticket of ten was not used up");
						that(c.balance(player) == before + expected, "money after the ticket of ten: +%d (expected +%d)", c.balance(player) - before, expected);

						// 58-7: a round without tickets is not drawn
						int next = data.round();
						that(LotteryService.draw(server, data, 1) == null && data.round() == next, "a round without tickets was drawn");

						// 58-4: no 1st prize carries the jackpot over
						buy(player, market, true, 1);
						LotteryTicket lone = tickets(player).getLast().get(ModDataComponents.LOTTERY_TICKET);
						long carried = data.jackpot();
						c.forget(player);
						LotteryData.Result none = LotteryService.draw(server, data, (lone.numbers().getFirst() + 5) % LotteryMath.NUMBERS);
						that(none != null && none.winners() == 0 && none.prize1() == 0 && data.jackpot() == carried, "carried over: %s, jackpot %d -> %d",
								none, carried, data.jackpot());
						that(c.gotMessage(player, "message.ak_trade_expansion.lottery.draw.carried"), "no carried-over message: %s", c.messages(player));
						that(LotteryService.cash(player, tickets(player).getLast()), "the losing ticket was not used up");
						that(c.gotMessage(player, "message.ak_trade_expansion.lottery.lost"), "no losing message: %s", c.messages(player));

						// 58-9: saved and read again
						Tag saved = LotteryData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
						LotteryData read = LotteryData.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
						that(read.round() == data.round() && read.jackpot() == data.jackpot() && read.nextDrawDay() == data.nextDrawDay()
										&& drawn.equals(read.result(drawn.round())) && none.equals(read.result(none.round())),
								"read again: round %d/%d, jackpot %d/%d, results %s/%s", read.round(), data.round(), read.jackpot(), data.jackpot(),
								read.result(drawn.round()), drawn);
					});
				}));
		cases.add(partial("lottery_extras", List.of("58-11", "58-12"),
				"定期くじを買うと進捗「夢を買う」が付き、抽選の前は「当たり！」が付かず、1等の券を使うと「当たり！」と「大当たり」が付くこと。"
						+ "持っている券の回の抽選があると、朝の日報の行（「宝くじ 第N回の当選番号 ○○○」）ができ、前の日報の後の抽選だけが出て、券を使った後は出ないこと"
						+ "（スクラッチの当たり、本当の朝の日報のチャットとツールチップの見た目は見ていない）",
				ctx -> {
					ctx.config(cfg -> cfg.bank.minMarketLevel = 1);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = c.server();
						c.openStall(player, stall);
						c.emptyInventory(player);
						LotteryData data = LotteryService.data(server);
						if (data.sold() > 0) LotteryService.draw(server, data, 0); // a round left by an earlier run
						for (String name : List.of("lottery", "lottery_won", "lottery_jackpot")) {
							c.command(player, "advancement revoke @s only ak_trade_expansion:" + name);
						}

						// 58-11: buying
						ServerAdvancementCases.notYet(c, player, "lottery");
						c.giveMoney(player, 100);
						buy(player, market, true, 1);
						that(result(c, player) == BankService.Result.TICKET_BOUGHT, "buying a ticket: %s", result(c, player));
						ServerAdvancementCases.done(c, player, "lottery", "after buying a ticket");
						ItemStack stack = tickets(player).getFirst();
						LotteryTicket ticket = stack.get(ModDataComponents.LOTTERY_TICKET);

						// 58-12: the morning report
						long today = LedgerService.today(server);
						that(LotteryService.reportLines(player, today - 1, today).isEmpty(), "a report line before the draw");
						LotteryData.Result drawn = LotteryService.draw(server, data, ticket.numbers().getFirst());
						that(drawn != null && drawn.day() == today, "the draw's day: %s (today %d)", drawn, today);
						var lines = LotteryService.reportLines(player, today - 1, today);
						that(lines.size() == 1 && lines.getFirst().getContents() instanceof TranslatableContents t
										&& t.getKey().equals("notebook.ak_trade_expansion.report.lottery") && Integer.valueOf(ticket.round()).equals(t.getArgs()[0])
										&& String.valueOf(t.getArgs()[1]).contains(LotteryTicket.format(drawn.number())),
								"the report line of the draw: %s", lines);
						that(LotteryService.reportLines(player, today, today).isEmpty(), "the draw told again after the report of today");
						ServerAdvancementCases.notYet(c, player, "lottery_won");

						// 58-11: winning the 1st prize
						that(LotteryService.cash(player, stack), "the winning ticket was not used up");
						ServerAdvancementCases.done(c, player, "lottery_won", "after cashing a winning ticket");
						ServerAdvancementCases.done(c, player, "lottery_jackpot", "after cashing a 1st prize");
						that(LotteryService.reportLines(player, today - 1, today).isEmpty(), "a report line after the ticket was cashed");
					});
				}));
		cases.add(partial("lottery_scratch_and_off", List.of("58-6", "58-8"),
				"スクラッチを10枚買うと現金が減って10枚入り、1枚使うと1枚減って画面の下に結果が出て、しゃがんで使うと全部削ってチャットに合計が出て、賞金が財布に入り、"
						+ "値段を 1,000c にすると銀行タブの1等の賞金が 100,000c になり、宝くじを OFF にすると銀行タブに出ず（enabled が false）買えず、持っている券は使えること"
						+ "（当たりの確率は単体テストで見ている）",
				ctx -> {
					ctx.config(cfg -> cfg.bank.minMarketLevel = 1);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						c.openStall(player, stall);
						c.emptyInventory(player);
						c.giveMoney(player, 1_000);
						c.forget(player);
						buy(player, market, false, 10);
						that(result(c, player) == BankService.Result.SCRATCH_BOUGHT, "buying cards: %s", result(c, player));
						that(c.count(player, ModItems.SCRATCH_CARD) == 10 && c.balance(player) == 0, "after buying 10 cards: %d cards, %dc",
								c.count(player, ModItems.SCRATCH_CARD), c.balance(player));
						ItemStack cards = cardStack(player);
						c.forget(player);
						LotteryService.scratch(player, cards, false);
						that(cards.getCount() == 9, "cards after scratching one: %d", cards.getCount());
						List<String> one = c.messages(player);
						that(one.contains("message.ak_trade_expansion.scratch.won") || one.contains("message.ak_trade_expansion.scratch.lost"), "no scratch message: %s", one);
						c.forget(player);
						LotteryService.scratch(player, cards, true);
						that(cards.isEmpty(), "cards after scratching all: %d", cards.getCount());
						List<String> many = c.messages(player);
						that(many.contains("message.ak_trade_expansion.scratch.many") || many.contains("message.ak_trade_expansion.scratch.many.lost"), "no message: %s", many);
						long won = c.balance(player);
						that(won >= 0 && won % 100 == 0 && won <= 10 * 10_000, "prizes of 10 cards: %d", won);

						c.config(cfg -> cfg.lottery.scratchPrice = 1_000);
						c.forget(player);
						LotteryService.send(player);
						var shown = c.payloads(player, LotteryS2C.class);
						that(!shown.isEmpty() && shown.getLast().scratchPrizes()[0] == 100_000 && shown.getLast().scratchPrice() == 1_000,
								"prizes at 1,000c: %s", shown.isEmpty() ? null : java.util.Arrays.toString(shown.getLast().scratchPrizes()));

						// 58-8: off
						c.config(cfg -> cfg.lottery.enabled = false);
						c.giveMoney(player, 1_000);
						long money = c.balance(player);
						c.forget(player);
						buy(player, market, true, 1);
						that(result(c, player) == BankService.Result.LOTTERY_OFF && c.balance(player) == money && tickets(player).isEmpty(),
								"buying with the lottery off: %s", result(c, player));
						shown = c.payloads(player, LotteryS2C.class);
						that(!shown.isEmpty() && !shown.getLast().enabled(), "the bank tab still shows the lottery");
						player.getInventory().add(new ItemStack(ModItems.SCRATCH_CARD));
						LotteryService.scratch(player, cardStack(player), false);
						that(c.count(player, ModItems.SCRATCH_CARD) == 0, "a card could not be scratched with the lottery off");
					});
				}));
		return cases;
	}

	private static void buy(ServerPlayer player, Market market, boolean ticket, int count) {
		BankService.handle(player, new BankRequestC2S(market.id(), ticket ? BankRequestC2S.Action.BUY_TICKET : BankRequestC2S.Action.BUY_SCRATCH, count));
	}

	private static BankService.Result result(ServerCtx c, ServerPlayer player) {
		var list = c.payloads(player, AccountS2C.class);
		if (list.isEmpty() || list.getLast().result() < 0) return null;
		return BankService.Result.values()[list.getLast().result()];
	}

	private static List<ItemStack> tickets(ServerPlayer player) {
		List<ItemStack> out = new ArrayList<>();
		for (ItemStack stack : player.getInventory()) if (stack.is(ModItems.LOTTERY_TICKET)) out.add(stack);
		return out;
	}

	private static int numbers(ItemStack ticket) {
		LotteryTicket t = ticket.get(ModDataComponents.LOTTERY_TICKET);
		return t == null ? 0 : t.numbers().size();
	}

	private static ItemStack cardStack(ServerPlayer player) {
		for (ItemStack stack : player.getInventory()) if (stack.is(ModItems.SCRATCH_CARD)) return stack;
		return ItemStack.EMPTY;
	}
}
