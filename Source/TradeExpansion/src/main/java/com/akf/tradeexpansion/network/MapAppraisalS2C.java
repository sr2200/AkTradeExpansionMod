package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * AB-20 (v1.62): what the player's surveyed maps are worth at the market: {@code maps} maps with {@code chunks} chunks
 * of new land for {@code price} copper (all 0: none to sell). v1.69: {@code multiplier}: how much more it pays for the
 * distance and the dimension of the land (already in the price).
 */
public record MapAppraisalS2C(long marketId, int maps, int chunks, long price, double multiplier) implements CustomPacketPayload {
	public static final Type<MapAppraisalS2C> TYPE = new Type<>(TradeExpansion.id("map_appraisal"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MapAppraisalS2C> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, MapAppraisalS2C::marketId,
			ByteBufCodecs.VAR_INT, MapAppraisalS2C::maps,
			ByteBufCodecs.VAR_INT, MapAppraisalS2C::chunks,
			ByteBufCodecs.VAR_LONG, MapAppraisalS2C::price,
			ByteBufCodecs.DOUBLE, MapAppraisalS2C::multiplier,
			MapAppraisalS2C::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
