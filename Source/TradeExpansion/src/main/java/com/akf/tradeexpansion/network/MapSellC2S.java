package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * AB-20 (v1.62): the surveyed maps of the request tab. {@code sell} false: appraise the player's maps (answered with
 * {@link MapAppraisalS2C}); true: sell them for the total the screen showed ({@code expectedPrice}), answered with
 * {@link QuestResultS2C} ({@code SELL_MAP}) and a new appraisal; {@code useCard}: paid into the account (E-8).
 */
public record MapSellC2S(long marketId, boolean sell, long expectedPrice, boolean useCard) implements CustomPacketPayload {
	public static final Type<MapSellC2S> TYPE = new Type<>(TradeExpansion.id("map_sell"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MapSellC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, MapSellC2S::marketId,
			ByteBufCodecs.BOOL, MapSellC2S::sell,
			ByteBufCodecs.VAR_LONG, MapSellC2S::expectedPrice,
			ByteBufCodecs.BOOL, MapSellC2S::useCard,
			MapSellC2S::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
