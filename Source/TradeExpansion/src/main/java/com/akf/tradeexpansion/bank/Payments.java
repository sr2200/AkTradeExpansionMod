package com.akf.tradeexpansion.bank;

import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.market.Market;
import net.minecraft.server.level.ServerPlayer;

/**
 * Paying and being paid in cash (wallets, then loose coins: E-3 / E-6) or by card (the bank account, E-8). A card payment
 * costs {@code bank.cardTransactionFee} on top, except at a market with a bank building (N-4). Server side only; the
 * caller has checked the card ({@link BankService#hasValidCard}).
 * <p>
 * Payments that hand out items use {@link #payWhile}: the coins are taken, the items given, then the change returned, so
 * that the change does not take the slots the items need.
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

	/**
	 * Takes {@code amount} the chosen way around handing something over ({@code give}): with cash the coins are taken
	 * first and the change comes back after {@code give}, so it does not take the slots the items need (E-3). The
	 * caller has checked {@link #canPay} (and the free slots).
	 */
	public static void payWhile(ServerPlayer player, Market market, long amount, boolean card, Runnable give) {
		if (card) {
			if (amount > 0) BankService.accounts(player).add(player.getUUID(), -BankService.cardCharge(market, amount));
			give.run();
		} else {
			long change = amount > 0 ? WalletService.take(player, amount) : 0;
			give.run();
			if (change > 0) WalletService.give(player, change); // into the wallet; coins that do not fit are dropped (E-3)
		}
	}

	/** Pays {@code amount} to the player: into the account with the card, else into the wallet / as coins. */
	public static void receive(ServerPlayer player, long amount, boolean card) {
		if (amount <= 0) return;
		if (card) BankService.accounts(player).add(player.getUUID(), amount);
		else WalletService.give(player, amount);
	}
}
