package com.akf.tradeexpansion.notebook;

import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.MerchantMath;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.UUID;

/**
 * W-1: the merchant's rank of each player (apprentice, peddler, merchant, wealthy merchant, great merchant), shared by
 * every market. It rises when every requirement of the next rank is met ({@link MerchantMath}) and never goes down. The
 * figures are kept in the {@link Ledger}. Each rank adds one perk to those below it:
 * <ol>
 * <li>peddler: the reward of a cargo crate +{@code merchant.cargoRewardBonus}</li>
 * <li>merchant: {@code merchant.extraStaff} more employees</li>
 * <li>wealthy merchant: the reward of a delivery request +{@code merchant.requestRewardBonus}</li>
 * <li>great merchant: the bank pays interest up to {@code merchant.interestCapMultiplier} times the balance</li>
 * </ol>
 */
public final class MerchantRanks {
	public static final int PEDDLER = 1;
	public static final int MERCHANT = 2;
	public static final int WEALTHY = 3;
	public static final int GREAT = 4;

	private MerchantRanks() {
	}

	private static TradeExpansionConfig.Merchant config() {
		return TradeExpansionConfig.get().merchant;
	}

	public static boolean enabled() {
		return config().ranks;
	}

	/** The player's rank (0 when ranks are off or they have no ledger yet). The player may be offline. */
	public static int rank(MinecraftServer server, UUID player) {
		if (!enabled() || server == null) return 0;
		Ledger.Book book = Ledger.get(server).find(player);
		return book == null ? 0 : book.rank;
	}

	/** What the player has done, as the ranks count it. */
	public static MerchantMath.Progress progress(Ledger.Book book) {
		if (book == null) return new MerchantMath.Progress(0, 0, 0, 0);
		return new MerchantMath.Progress(book.volume, book.requests, book.markets.size(), Encyclopedia.count(book));
	}

	public static MerchantMath.Progress requirement(int rank) {
		return MerchantMath.requirement(rank, config().rankRequirementMultiplier);
	}

	/**
	 * Raises the player's rank when the next rank's requirements are met. The player may be offline (a waybill cart's
	 * sale); they are told, and get the advancement, when online.
	 */
	static void check(MinecraftServer server, UUID uuid, Ledger ledger, Ledger.Book book) {
		if (!enabled()) return;
		int before = book.rank;
		int after = MerchantMath.rank(progress(book), before, config().rankRequirementMultiplier);
		if (after <= before) return;
		book.rank = after;
		ledger.setDirty();
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player == null) return;
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.rank.up", name(after)).withStyle(ChatFormatting.GOLD));
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.rank.perk", perk(after)).withStyle(ChatFormatting.YELLOW));
		player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
		TradeAdvancements.event(player, TradeAdvancements.RANK, after);
	}

	/** On joining: the rank reached before the advancements existed, and the ranks of changed settings. */
	static void onJoin(ServerPlayer player, Ledger ledger, Ledger.Book book) {
		check(player.level().getServer(), player.getUUID(), ledger, book);
		if (enabled() && book.rank > 0) TradeAdvancements.event(player, TradeAdvancements.RANK, book.rank);
	}

	public static Component name(int rank) {
		return Component.translatable("merchant.ak_trade_expansion.rank." + Math.clamp(rank, 0, MerchantMath.TOP));
	}

	/** The perk a rank adds, with the values of the settings. */
	public static Component perk(int rank) {
		TradeExpansionConfig.Merchant c = config();
		return switch (rank) {
			case PEDDLER -> Component.translatable("merchant.ak_trade_expansion.perk.1", percent(c.cargoRewardBonus));
			case MERCHANT -> Component.translatable("merchant.ak_trade_expansion.perk.2", c.extraStaff);
			case WEALTHY -> Component.translatable("merchant.ak_trade_expansion.perk.3", percent(c.requestRewardBonus));
			case GREAT -> Component.translatable("merchant.ak_trade_expansion.perk.4", String.format(java.util.Locale.ROOT, "%.2f", c.interestCapMultiplier)
					.replaceAll("0+$", "").replaceAll("\\.$", ""));
			default -> Component.translatable("merchant.ak_trade_expansion.perk.0");
		};
	}

	private static String percent(double share) {
		return Math.round(share * 100) + "%";
	}

	// ---- the perks ----

	/** Peddler: a cargo crate's reward with the bonus. */
	public static long cargoReward(MinecraftServer server, UUID player, long reward) {
		return rank(server, player) >= PEDDLER ? MerchantMath.withBonus(reward, config().cargoRewardBonus) : reward;
	}

	/** Merchant: employees allowed above {@code staff.maxPerPlayer}. */
	public static int extraStaff(MinecraftServer server, UUID player) {
		return rank(server, player) >= MERCHANT ? config().extraStaff : 0;
	}

	/** Wealthy merchant: a delivery request's reward with the bonus. */
	public static long requestReward(MinecraftServer server, UUID player, long reward) {
		return rank(server, player) >= WEALTHY ? MerchantMath.withBonus(reward, config().requestRewardBonus) : reward;
	}

	/** Great merchant: multiplier of the balance up to which the bank pays interest. */
	public static double interestCapMultiplier(MinecraftServer server, UUID player) {
		return rank(server, player) >= GREAT ? config().interestCapMultiplier : 1.0;
	}
}
