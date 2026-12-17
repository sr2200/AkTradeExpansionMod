package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Bank tab: buy or sell shares of a guild (design Y-1, F-2). {@code count} 0 when selling = every share held. {@code useCard}: paid from the account, and a sale paid into it. */
public record StockRequestC2S(long marketId, Identifier guild, boolean buy, int count, boolean useCard) implements CustomPacketPayload {
	public static final Type<StockRequestC2S> TYPE = new Type<>(TradeExpansion.id("stock_request"));
	public static final StreamCodec<RegistryFriendlyByteBuf, StockRequestC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, StockRequestC2S::marketId,
			Identifier.STREAM_CODEC, StockRequestC2S::guild,
			ByteBufCodecs.BOOL, StockRequestC2S::buy,
			ByteBufCodecs.VAR_INT, StockRequestC2S::count,
			ByteBufCodecs.BOOL, StockRequestC2S::useCard, // paid from / into the account (E-8)
			StockRequestC2S::new);

	/** A request paid in cash. */
	public StockRequestC2S(long marketId, Identifier guild, boolean buy, int count) {
		this(marketId, guild, buy, count, false);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
