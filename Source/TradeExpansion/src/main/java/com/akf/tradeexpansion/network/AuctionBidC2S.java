package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * AE (v1.59): "Bid" on an auction of the board of {@code marketId}: {@code amount} on the lot of {@code lotMarket}, whose
 * highest bid the screen showed as {@code expectedBid}; {@code useCard}: paid from the account (E-8). Answered with
 * {@link QuestResultS2C} ({@code BID}) and a new {@link BoardS2C}.
 */
public record AuctionBidC2S(long marketId, long lotMarket, long expectedBid, long amount, boolean useCard) implements CustomPacketPayload {
	public static final Type<AuctionBidC2S> TYPE = new Type<>(TradeExpansion.id("auction_bid"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AuctionBidC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, AuctionBidC2S::marketId,
			ByteBufCodecs.VAR_LONG, AuctionBidC2S::lotMarket,
			ByteBufCodecs.VAR_LONG, AuctionBidC2S::expectedBid,
			ByteBufCodecs.VAR_LONG, AuctionBidC2S::amount,
			ByteBufCodecs.BOOL, AuctionBidC2S::useCard,
			AuctionBidC2S::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
