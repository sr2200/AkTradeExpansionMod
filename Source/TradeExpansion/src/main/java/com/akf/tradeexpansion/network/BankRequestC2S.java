package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Bank tab button (design E-7 / E-8, F-2). {@code amount} is ignored for ISSUE_CARD; for BUY_TICKET / BUY_SCRATCH (X-1)
 * it is the number of tickets or cards; for SELL_ANCIENT_COINS (AB-9, v1.42) the number of coins (0 = all held).
 */
public record BankRequestC2S(long marketId, Action action, long amount, boolean useCard) implements CustomPacketPayload {
	public enum Action { DEPOSIT, WITHDRAW, ISSUE_CARD, BUY_TICKET, BUY_SCRATCH, SELL_ANCIENT_COINS }

	public static final Type<BankRequestC2S> TYPE = new Type<>(TradeExpansion.id("bank_request"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BankRequestC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, BankRequestC2S::marketId,
			ByteBufCodecs.VAR_INT.map(i -> Action.values()[Math.clamp(i, 0, Action.values().length - 1)], Action::ordinal), BankRequestC2S::action,
			ByteBufCodecs.VAR_LONG, BankRequestC2S::amount,
			ByteBufCodecs.BOOL, BankRequestC2S::useCard, // X: lottery tickets paid by card (the other actions ignore it)
			BankRequestC2S::new);

	/** A request paid in cash (or paying nothing). */
	public BankRequestC2S(long marketId, Action action, long amount) {
		this(marketId, action, amount, false);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
