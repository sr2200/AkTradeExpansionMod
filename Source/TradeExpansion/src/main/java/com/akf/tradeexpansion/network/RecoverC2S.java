package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * AB-25 (v1.75): the recovery man's row of the request tab. {@code kept} true: receive what he has for the fee the screen
 * showed ({@code expectedFee}; {@code useCard}: from the account, E-8); false: have him look for what lies in the resource
 * world. Answered with {@link QuestResultS2C} ({@code RECOVER}) and a new snapshot.
 */
public record RecoverC2S(long marketId, boolean kept, long expectedFee, boolean useCard) implements CustomPacketPayload {
	public static final Type<RecoverC2S> TYPE = new Type<>(TradeExpansion.id("recover"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RecoverC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, RecoverC2S::marketId,
			ByteBufCodecs.BOOL, RecoverC2S::kept,
			ByteBufCodecs.VAR_LONG, RecoverC2S::expectedFee,
			ByteBufCodecs.BOOL, RecoverC2S::useCard,
			RecoverC2S::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
