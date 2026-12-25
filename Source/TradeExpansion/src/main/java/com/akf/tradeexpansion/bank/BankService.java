package com.akf.tradeexpansion.bank;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.item.BankCardItem;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.lottery.LotteryService;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BankRequestC2S;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.trade.InventoryUtil;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Bank tab operations and card payments (design E-7 / E-8). Server side only.
 */
public final class BankService {
	private BankService() {
	}

	/** Result codes of the bank tab, shown as {@code bank.ak_trade_expansion.result.<name>}. */
	/** The bank tab's code for a refusal of the shared checks ({@link MarketMenu#access}); null when they passed. */
	public static Result refused(MarketMenu.Access access) {
		return switch (access) {
			case OK -> null;
			case MARKET_GONE, INVALID_REQUEST -> Result.INVALID_REQUEST; // the bank tab has no "market gone" message
			case TOO_FAR -> Result.TOO_FAR;
			case CREATIVE_NOT_ALLOWED -> Result.CREATIVE_NOT_ALLOWED;
		};
	}

	public enum Result {
		SUCCESS, INVALID_REQUEST, TOO_FAR, CREATIVE_NOT_ALLOWED, NO_BANK, INSUFFICIENT_FUNDS,
		/** X: the lottery. */
		LOTTERY_OFF, TICKET_BOUGHT, SCRATCH_BOUGHT,
		/** Y: guild shares. */
		SHARES_BOUGHT, SHARES_SOLD, SHARES_LIMIT, NO_SHARES, STOCKS_OFF,
		/** X / Y: paid by card without a valid card (E-8). */
		CARD_INVALID,
		/** AB-9 (v1.42): ancient coins taken into the account; none held; the bank does not take them. */
		ANCIENT_COINS_SOLD, NO_ANCIENT_COINS, ANCIENT_COINS_OFF;

		/** Whether the bank tab shows the result as a success. */
		public boolean success() {
			return this == SUCCESS || this == TICKET_BOUGHT || this == SCRATCH_BOUGHT || this == SHARES_BOUGHT || this == SHARES_SOLD
					|| this == ANCIENT_COINS_SOLD;
		}
	}

	/** E-8: a card in the main inventory that belongs to the player and carries the account's current number. */
	public static boolean hasValidCard(ServerPlayer player) {
		int number = BankAccounts.get(player.level().getServer()).cardNumber(player.getUUID());
		if (number == 0) return false;
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.getItem() instanceof BankCardItem) {
				ModDataComponents.CardOwner owner = stack.get(ModDataComponents.CARD_OWNER);
				if (owner != null && owner.uuid().equals(player.getUUID()) && owner.number() == number) return true;
			}
		}
		return false;
	}

	/** The bank with {@code player}'s interest paid up to now (E-7): use this before reading or changing the balance. */
	public static BankAccounts accounts(ServerPlayer player) {
		return accounts(player.level().getServer(), player.getUUID());
	}

	/** C-7: the bank with the interest of {@code player} (who may be offline) paid up to now. */
	public static BankAccounts accounts(net.minecraft.server.MinecraftServer server, java.util.UUID player) {
		BankAccounts bank = BankAccounts.get(server);
		TradeExpansionConfig.Bank config = TradeExpansionConfig.get().bank;
		bank.accrue(player, MarketClock.now(server.overworld()), config.interestRatePerDay, interestCap(server, player, bank));
		return bank;
	}

	/**
	 * E-7 / N-4: balance up to which interest is paid. An account registered with a bank building that still stands gets
	 * {@code development.bankInterestMaxMultiplier} times the cap; a registration whose building is gone is dropped.
	 */
	public static long interestCap(ServerPlayer player, BankAccounts bank) {
		return interestCap(player.level().getServer(), player.getUUID(), bank);
	}

	private static long interestCap(net.minecraft.server.MinecraftServer server, java.util.UUID player, BankAccounts bank) {
		long cap = TradeExpansionConfig.get().bank.interestMaxBalance;
		if (cap <= 0) return cap;
		double raised = cap * MerchantRanks.interestCapMultiplier(server, player); // W-1: great merchant
		Market market = registeredBank(server, player, bank);
		if (market != null) {
			raised *= FacilityEffects.raise(market, FacilityKind.BANK, 0, TradeExpansionConfig.get().development.bankInterestMaxMultiplier); // N-11
		}
		return raised >= Long.MAX_VALUE ? Long.MAX_VALUE : (long) raised;
	}

	/** The market whose standing bank building the account is registered with, or {@code null} (stale entries are cleared). */
	private static Market registeredBank(net.minecraft.server.MinecraftServer server, java.util.UUID player, BankAccounts bank) {
		long id = bank.bankFacility(player);
		if (id < 0) return null;
		Market market = MarketRegistry.get(server).get(id);
		if (market != null && market.hasFacility(FacilityKind.BANK)) return market;
		bank.setBankFacility(player, -1);
		return null;
	}

	/** Card payment: price plus {@code bank.cardTransactionFee}. */
	public static long cardCharge(long price) {
		return price + (long) Math.ceil(price * TradeExpansionConfig.get().bank.cardTransactionFee);
	}

	/** N-4: no card fee at a market with a bank building. */
	public static long cardCharge(Market market, long price) {
		return market != null && market.hasFacility(FacilityKind.BANK) ? price : cardCharge(price);
	}

	/** E-7 / N-4: the bank tab shows from {@code bank.minMarketLevel}, or at any level with a bank building. */
	public static boolean hasBank(Market market) {
		return market.level() >= TradeExpansionConfig.get().bank.minMarketLevel || market.hasFacility(FacilityKind.BANK);
	}

	public static void sendAccount(ServerPlayer player) {
		sendAccount(player, null);
	}

	/** @param result shown on the bank tab, or {@code null} */
	public static void sendAccount(ServerPlayer player, Result result) {
		BankAccounts bank = accounts(player);
		long balance = bank.balance(player.getUUID());
		Market registered = registeredBank(player.level().getServer(), player.getUUID(), bank);
		ServerPlayNetworking.send(player, new AccountS2C(balance, hasValidCard(player), result == null ? -1 : result.ordinal(),
				interestCap(player, bank), registered == null ? "" : MarketNames.name(registered).getString()));
	}

	public static void handle(ServerPlayer player, BankRequestC2S request) {
		sendAccount(player, process(player, request));
		LotteryService.send(player); // X
	}

	private static Result process(ServerPlayer player, BankRequestC2S request) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		Market market = MarketRegistry.get(player.level().getServer()).get(request.marketId());
		Result refused = refused(MarketMenu.access(player, request.marketId(), market,
				request.action() == BankRequestC2S.Action.ISSUE_CARD || request.action() == BankRequestC2S.Action.SELL_ANCIENT_COINS || request.amount() > 0));
		if (refused != null) return refused;
		if (!hasBank(market)) return Result.NO_BANK;

		if (request.action() == BankRequestC2S.Action.BUY_TICKET || request.action() == BankRequestC2S.Action.BUY_SCRATCH) { // X
			if (request.useCard() && !hasValidCard(player)) return Result.CARD_INVALID;
			return LotteryService.buy(player, market, request.action() == BankRequestC2S.Action.BUY_TICKET,
					(int) Math.min(Integer.MAX_VALUE, request.amount()), request.useCard());
		}
		if (request.action() == BankRequestC2S.Action.SELL_ANCIENT_COINS) return sellAncientCoins(player, market, request.amount());
		BankAccounts bank = accounts(player);
		long amount = request.amount();
		switch (request.action()) {
			case DEPOSIT -> {
				if (!WalletService.pay(player, amount)) return Result.INSUFFICIENT_FUNDS;
				bank.add(player.getUUID(), amount);
				log(player, "DEPOSIT", amount, market);
				TradeAdvancements.event(player, TradeAdvancements.BANK_DEPOSIT, amount); // R
			}
			case WITHDRAW -> {
				if (bank.balance(player.getUUID()) < amount) return Result.INSUFFICIENT_FUNDS;
				bank.add(player.getUUID(), -amount);
				WalletService.give(player, amount);
				log(player, "WITHDRAW", amount, market);
			}
			case ISSUE_CARD -> {
				// The fee is paid from the account (E-8, Q33).
				long fee = config.bank.cardFee;
				if (bank.balance(player.getUUID()) < fee) return Result.INSUFFICIENT_FUNDS;
				bank.add(player.getUUID(), -fee);
				int number = bank.nextCardNumber(player.getUUID());
				player.getInventory().placeItemBackInInventory(card(player, number), Prediction.SERVER_ONLY);
				log(player, "ISSUE_CARD#" + number, fee, market);
				TradeAdvancements.event(player, TradeAdvancements.CARD_ISSUED); // R
			}
			default -> {
				return Result.INVALID_REQUEST;
			}
		}
		// N-4: using the bank of a market with a bank building registers the account there (higher interest cap). After the
		// action, so that a player's first deposit (which opens the account) registers too.
		if (market.hasFacility(FacilityKind.BANK) && request.action() != BankRequestC2S.Action.ISSUE_CARD) {
			bank.setBankFacility(player.getUUID(), market.id());
		}
		TradeAdvancements.checkWealth(player); // R
		return Result.SUCCESS;
	}

	/**
	 * AB-9 (v1.42): the bank takes {@code count} ancient coins (0 or less: all in the main inventory) at
	 * {@code bank.ancientCoinPrice} each into the account. Any number, at a price that never moves (unlike a market's).
	 */
	private static Result sellAncientCoins(ServerPlayer player, Market market, long count) {
		long price = TradeExpansionConfig.get().bank.ancientCoinPrice;
		if (price <= 0) return Result.ANCIENT_COINS_OFF;
		int held = InventoryUtil.countPlain(player, ModItems.ANCIENT_COIN);
		int n = (int) (count <= 0 ? held : Math.min(count, held));
		if (n <= 0) return Result.NO_ANCIENT_COINS;
		InventoryUtil.removePlain(player, ModItems.ANCIENT_COIN, n);
		BankAccounts bank = accounts(player);
		bank.add(player.getUUID(), price * n);
		log(player, "ANCIENT_COINS x" + n, price * n, market);
		com.akf.tradeexpansion.notebook.LedgerService.recordSeen(player,
				java.util.List.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(ModItems.ANCIENT_COIN))); // W-2 (v1.67)
		if (market.hasFacility(FacilityKind.BANK)) bank.setBankFacility(player.getUUID(), market.id()); // N-4, as a deposit
		TradeAdvancements.checkWealth(player); // R
		return Result.ANCIENT_COINS_SOLD;
	}

	private static ItemStack card(Player player, int number) {
		ItemStack stack = new ItemStack(ModItems.BANK_CARD);
		stack.set(ModDataComponents.CARD_OWNER, new ModDataComponents.CardOwner(player.getUUID(), player.getPlainTextName(), number));
		return stack;
	}

	private static void log(ServerPlayer player, String action, long amount, Market market) {
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} {} {} @market#{}", player.getPlainTextName(), action, CoinItem.formatCopper(amount), market.id());
		}
	}
}
