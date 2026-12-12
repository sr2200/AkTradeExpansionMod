package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C-8 (v1.08): the coach screen asks to ride to {@code destination} for the fare it showed ({@code expectedFare}); the
 * server answers with {@link CoachS2C} (the result, or the screen closes when the player arrived).
 */
public record CoachRideC2S(long destination, long expectedFare, boolean useCard) implements CustomPacketPayload {
	public static final Type<CoachRideC2S> TYPE = new Type<>(TradeExpansion.id("coach_ride"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CoachRideC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, CoachRideC2S::destination,
			ByteBufCodecs.VAR_LONG, CoachRideC2S::expectedFare,
			ByteBufCodecs.BOOL, CoachRideC2S::useCard,
			CoachRideC2S::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
