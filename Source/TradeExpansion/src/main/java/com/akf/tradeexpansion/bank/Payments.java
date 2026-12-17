package com.akf.tradeexpansion.bank;

import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.market.Market;
import net.minecraft.server.level.ServerPlayer;

/**
 * Paying and being paid in cash (wallets, then loose coins: E-3 / E-6) or by card (the bank account, E-8). A card payment
 * costs {@code bank.cardTransactionFee} on top, except at a market with a bank building (N-4). Server side only; the
 * caller has checked the card ({@link BankService#hasValidCard}).
 * <p>
 * Payments that hand out items keep their own order (coins taken, items given, then the change), so that the change does
 * not take the slots the items need; they still use {@link #canPay} and {@link #cardCharge}.
 */
public final class Payments {
	private Payments() {
	}

	/** What paying {@code amount} takes: {@code amount} in cash, or with the card fee from the account. */
	public static long cardCharge(Market market, long amount, boolean card) {
		return card ? BankService.cardCharge(market, amount) : amount;
	}

	/** Whether the player can pay {@code amount} the chosen way now. */
	public static boolean canPay(ServerPlayer player, Market market, long amount, boolean card) {
		if (amount <= 0) return true;
		return card ? BankService.accounts(player).balance(player.getUUID()) >= BankService.cardCharge(market, amount)
				: WalletService.canPay(player, amount);
	}

	/** Takes {@code amount} the chosen way (the change of a cash payment goes back at once). @return paid */
	public static boolean pay(ServerPlayer player, Market market, long amount, boolean card) {
		if (amount <= 0) return true;
		if (!card) return WalletService.pay(player, amount);
		BankAccounts bank = BankService.accounts(player);
		long charge = BankService.cardCharge(market, amount);
		if (bank.balance(player.getUUID()) < charge) return false;
		bank.add(player.getUUID(), -charge);
		return true;
	}

	/** Pays {@code amount} to the player: into the account with the card, else into the wallet / as coins. */
	public static void receive(ServerPlayer player, long amount, boolean card) {
		if (amount <= 0) return;
		if (card) BankService.accounts(player).add(player.getUUID(), amount);
		else WalletService.give(player, amount);
	}
}
