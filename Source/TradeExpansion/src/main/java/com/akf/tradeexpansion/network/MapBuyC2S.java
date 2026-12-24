package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * AB-14 (v1.44): "Buy" on a map of the request tab's map shop: the map to {@code structure} for the price the screen
 * showed ({@code expectedPrice}); {@code useCard}: paid from the account (E-8). Answered with {@link QuestResultS2C}
 * ({@code BUY_MAP}).
 */
public record MapBuyC2S(long marketId, Identifier structure, long expectedPrice, boolean useCard) implements CustomPacketPayload {
	public static final Type<MapBuyC2S> TYPE = new Type<>(TradeExpansion.id("map_buy"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MapBuyC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, MapBuyC2S::marketId,
			Identifier.STREAM_CODEC, MapBuyC2S::structure,
			ByteBufCodecs.VAR_LONG, MapBuyC2S::expectedPrice,
			ByteBufCodecs.BOOL, MapBuyC2S::useCard,
			MapBuyC2S::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
