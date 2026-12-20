package com.akf.tradeexpansion.lottery;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.LotteryMath;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.network.LotteryS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.registry.ModItems;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The lottery (design X): selling tickets and scratch cards on the bank tab, the draws, cashing tickets and scratching
 * cards. Server side only.
 */
public final class LotteryService {
	/** X-1: most tickets or cards bought at once. */
	public static final int MAX_PER_PURCHASE = 10;

	private static int tickCounter;

	private LotteryService() {
	}

	private static TradeExpansionConfig.Lottery config() {
		return TradeExpansionConfig.get().lottery;
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++tickCounter % 20 == 0) checkDraw(server);
		});
	}

	/** The lottery with its jackpot and next draw day set (call before reading or changing it). */
	public static LotteryData data(MinecraftServer server) {
		LotteryData data = LotteryData.get(server);
		TradeExpansionConfig.Lottery c = config();
		if (data.jackpot < 0) {
			data.jackpot = c.jackpotSeed;
			data.setDirty();
		}
		long next = LotteryMath.keepDrawDay(data.nextDrawDay, LedgerService.today(server), c.drawIntervalDays);
		if (next != data.nextDrawDay) {
			data.nextDrawDay = next;
			data.setDirty();
		}
		return data;
	}

	/** X-2: draws the round on sale when its day has come. */
	public static void checkDraw(MinecraftServer server) {
		LotteryData data = data(server);
		long today = LedgerService.today(server);
		if (today < data.nextDrawDay) return;
		draw(server, data, server.overworld().getRandom().nextInt(LotteryMath.NUMBERS));
		data.nextDrawDay = LotteryMath.nextDrawDay(today, config().drawIntervalDays);
		data.setDirty();
	}

	/**
	 * X-2: draws the round on sale with {@code number} as the winning number and opens the next round. A round without
	 * tickets is not drawn (and keeps its number). Returns the result, or {@code null} for no tickets.
	 */
	public static LotteryData.Result draw(MinecraftServer server, LotteryData data, int number) {
		if (data.sold <= 0) return null;
		TradeExpansionConfig.Lottery c = config();
		int winners = data.counts.getOrDefault(number, 0);
		long jackpot = data.jackpot();
		long prize1 = LotteryMath.jackpotEach(jackpot, winners);
		LotteryData.Result result = new LotteryData.Result(data.round, number, prize1,
				LotteryMath.secondPrize(c.ticketPrice, c.payoutRate), LotteryMath.thirdPrize(c.ticketPrice, c.payoutRate), winners,
				LedgerService.today(server));
		data.addResult(result);
		if (winners > 0) data.jackpot = c.jackpotSeed + (jackpot - prize1 * winners);
		data.round++;
		data.sold = 0;
		data.counts.clear();
		data.setDirty();

		Component message = (winners > 0
				? Component.translatable("message.ak_trade_expansion.lottery.draw.won", result.round(), LotteryTicket.format(number),
						CoinItem.formatCopper(prize1), winners)
				: Component.translatable("message.ak_trade_expansion.lottery.draw.carried", result.round(), LotteryTicket.format(number),
						CoinItem.formatCopper(jackpot))).withStyle(ChatFormatting.GOLD);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) player.sendSystemMessage(message);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("LOTTERY round {} number {} jackpot {} x{}", result.round(), LotteryTicket.format(number),
					CoinItem.formatCopper(prize1), winners);
		}
		return result;
	}

	/**
	 * X-1: buys {@code count} tickets ({@code ticket}) or scratch cards from the bank tab (the bank checks are done), in cash
	 * or by card ({@code card}: from the account, with the card fee).
	 */
	public static BankService.Result buy(ServerPlayer player, Market market, boolean ticket, int count, boolean card) {
		TradeExpansionConfig.Lottery c = config();
		if (!c.enabled) return BankService.Result.LOTTERY_OFF;
		if (count < 1 || count > MAX_PER_PURCHASE) return BankService.Result.INVALID_REQUEST;
		long price = Math.multiplyExact(ticket ? c.ticketPrice : c.scratchPrice, count);
		if (!Payments.pay(player, market, price, card)) return BankService.Result.INSUFFICIENT_FUNDS;
		ItemStack stack;
		if (ticket) {
			LotteryData data = data(player.level().getServer());
			RandomSource random = player.getRandom();
			List<Integer> numbers = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				int n = random.nextInt(LotteryMath.NUMBERS);
				numbers.add(n);
				data.counts.merge(n, 1, Integer::sum);
			}
			data.sold += count;
			double share = LotteryMath.jackpotShare(c.ticketPrice, c.payoutRate) * count + data.jackpotFraction;
			long whole = (long) Math.floor(share);
			data.jackpot = data.jackpot() + whole;
			data.jackpotFraction = share - whole;
			data.setDirty();
			stack = new ItemStack(ModItems.LOTTERY_TICKET);
			stack.set(ModDataComponents.LOTTERY_TICKET, new LotteryTicket(data.round, numbers));
		} else {
			stack = new ItemStack(ModItems.SCRATCH_CARD, count);
		}
		player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} {}x{} {} @market#{}", player.getPlainTextName(), ticket ? "LOTTERY_TICKET" : "SCRATCH_CARD",
					count, CoinItem.formatCopper(price), market.id());
		}
		TradeAdvancements.event(player, TradeAdvancements.LOTTERY_BOUGHT, count);
		return ticket ? BankService.Result.TICKET_BOUGHT : BankService.Result.SCRATCH_BOUGHT;
	}

	/** X-2: cashes the ticket in {@code stack} (used by the player). Returns whether the ticket was used up. */
	public static boolean cash(ServerPlayer player, ItemStack stack) {
		LotteryTicket ticket = stack.get(ModDataComponents.LOTTERY_TICKET);
		if (ticket == null) {
			player.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.lottery.blank").withStyle(ChatFormatting.GRAY));
			return false;
		}
		MinecraftServer server = player.level().getServer();
		LotteryData data = data(server);
		LotteryData.Result result = data.result(ticket.round());
		if (result == null) {
			if (ticket.round() >= data.round) {
				long days = Math.max(1, data.nextDrawDay - LedgerService.today(server));
				player.sendOverlayMessage(ticket.round() == data.round
						? Component.translatable("message.ak_trade_expansion.lottery.wait", ticket.round(), days)
						: Component.translatable("message.ak_trade_expansion.lottery.not_yet", ticket.round()));
			} else {
				player.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.lottery.gone", ticket.round())
						.withStyle(ChatFormatting.GRAY));
			}
			return false;
		}
		int[] tiers = new int[4];
		for (int n : ticket.numbers()) tiers[LotteryMath.tier(n, result.number())]++;
		long total = tiers[1] * result.prize1() + tiers[2] * result.prize2() + tiers[3] * result.prize3();
		stack.shrink(1);
		if (total <= 0) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.lottery.lost", ticket.round(),
					LotteryTicket.format(result.number())).withStyle(ChatFormatting.GRAY));
			return true;
		}
		WalletService.give(player, total);
		won(player, total, tiers[1] > 0);
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.lottery.won", ticket.round(), tierList(tiers),
				CoinItem.formatCopper(total)).withStyle(ChatFormatting.GOLD));
		sound(player, tiers[1] + tiers[2] > 0);
		log(player, "LOTTERY_CASH#" + ticket.round(), total);
		TradeAdvancements.checkWealth(player);
		return true;
	}

	/** X-3: scratches one card of {@code stack}, or all of it with {@code all}. */
	public static void scratch(ServerPlayer player, ItemStack stack, boolean all) {
		int count = all ? stack.getCount() : 1;
		if (count <= 0) return;
		TradeExpansionConfig.Lottery c = config();
		long[] prizes = LotteryMath.scratchPrizes(c.scratchPrice, c.payoutRate);
		int[] tiers = new int[5];
		RandomSource random = player.getRandom();
		for (int i = 0; i < count; i++) tiers[LotteryMath.scratchTier(random.nextDouble())]++;
		stack.shrink(count);
		long total = 0;
		for (int t = 1; t <= 4; t++) total += tiers[t] * prizes[t - 1];
		WalletService.give(player, total);
		if (count == 1) {
			int tier = 0;
			for (int t = 1; t <= 4; t++) if (tiers[t] > 0) tier = t;
			player.sendOverlayMessage(tier == 0
					? Component.translatable("message.ak_trade_expansion.scratch.lost").withStyle(ChatFormatting.GRAY)
					: Component.translatable("message.ak_trade_expansion.scratch.won", tier, CoinItem.formatCopper(total)).withStyle(ChatFormatting.GOLD));
		} else {
			player.sendSystemMessage(total <= 0
					? Component.translatable("message.ak_trade_expansion.scratch.many.lost", count).withStyle(ChatFormatting.GRAY)
					: Component.translatable("message.ak_trade_expansion.scratch.many", count, tierList(tiers), CoinItem.formatCopper(total))
							.withStyle(ChatFormatting.GOLD));
		}
		if (total > 0) {
			won(player, total, tiers[1] > 0);
			sound(player, tiers[1] + tiers[2] > 0);
			log(player, "SCRATCH x" + count, total);
			TradeAdvancements.checkWealth(player);
		}
	}

	/** R (v1.33): the advancements of a prize won ({@code first}: a 1st prize of either lottery). */
	private static void won(ServerPlayer player, long total, boolean first) {
		TradeAdvancements.event(player, TradeAdvancements.LOTTERY_WON, total);
		if (first) TradeAdvancements.event(player, TradeAdvancements.LOTTERY_FIRST_PRIZE);
	}

	/**
	 * T-2 (v1.33): the morning report's lines on the rounds drawn since the last report ({@code lastReport}) that
	 * {@code player} carries tickets of: "宝くじ 第3回の当選番号 427", with how to cash them on hover. Whether they won is
	 * left to cashing the ticket. Draws due today are made first, so that a report sent before the draw's own check still
	 * tells it.
	 */
	public static List<Component> reportLines(ServerPlayer player, long lastReport, long today) {
		MinecraftServer server = player.level().getServer();
		checkDraw(server);
		LotteryData data = data(server);
		java.util.TreeSet<Integer> rounds = new java.util.TreeSet<>();
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			LotteryTicket ticket = inventory.getItem(i).get(ModDataComponents.LOTTERY_TICKET);
			if (ticket != null) rounds.add(ticket.round());
		}
		List<Component> lines = new ArrayList<>();
		for (int round : rounds) {
			LotteryData.Result result = data.result(round);
			if (result == null || !LotteryMath.drawnSince(result.day(), lastReport, today)) continue;
			Component number = Component.literal(LotteryTicket.format(result.number())).withStyle(ChatFormatting.WHITE);
			lines.add(Component.translatable("notebook.ak_trade_expansion.report.lottery", round, number).withStyle(style -> style
					.withColor(ChatFormatting.GRAY)
					.withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(Component.translatable("notebook.ak_trade_expansion.report.lottery.tooltip")))));
		}
		return lines;
	}

	/** "1等 1本・3等 2本" for the tiers won ({@code tiers[t]} = cards or numbers of tier t, index 0 unused). */
	private static Component tierList(int[] tiers) {
		MutableComponent list = Component.empty();
		boolean first = true;
		for (int t = 1; t < tiers.length; t++) {
			if (tiers[t] == 0) continue;
			if (!first) list.append(Component.translatable("message.ak_trade_expansion.lottery.separator"));
			list.append(Component.translatable("message.ak_trade_expansion.lottery.tier", t, tiers[t]));
			first = false;
		}
		return list;
	}

	private static void sound(ServerPlayer player, boolean big) {
		player.level().playSound(null, player.blockPosition(), big ? SoundEvents.PLAYER_LEVELUP : SoundEvents.EXPERIENCE_ORB_PICKUP,
				SoundSource.PLAYERS, 0.8f, big ? 1.0f : 1.2f);
	}

	private static void log(ServerPlayer player, String action, long amount) {
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} {} {}", player.getPlainTextName(), action, CoinItem.formatCopper(amount));
		}
	}

	/** X-4: the lottery as the bank tab shows it. */
	public static void send(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		LotteryData data = data(server);
		TradeExpansionConfig.Lottery c = config();
		LotteryData.Result last = data.lastResult();
		ServerPlayNetworking.send(player, new LotteryS2C(c.enabled, c.ticketPrice, c.scratchPrice, data.round,
				Math.max(1, data.nextDrawDay - LedgerService.today(server)), data.jackpot(),
				LotteryMath.secondPrize(c.ticketPrice, c.payoutRate), LotteryMath.thirdPrize(c.ticketPrice, c.payoutRate),
				LotteryMath.scratchPrizes(c.scratchPrice, c.payoutRate),
				last == null ? 0 : last.round(), last == null ? 0 : last.number(), last == null ? 0 : last.prize1(),
				last == null ? 0 : last.winners()));
	}
}
