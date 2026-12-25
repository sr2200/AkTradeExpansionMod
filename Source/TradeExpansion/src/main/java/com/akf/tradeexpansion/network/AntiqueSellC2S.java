package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * AB-21 (v1.65): the appraiser of the request tab. {@code sell} false: appraise the player's antiques (answered with
 * {@link AntiqueAppraisalS2C}); true: sell them for the total the screen showed ({@code expectedPrice}), answered with
 * {@link QuestResultS2C} ({@code SELL_ANTIQUES}) and a new appraisal; {@code useCard}: paid into the account (E-8).
 */
public record AntiqueSellC2S(long marketId, boolean sell, long expectedPrice, boolean useCard) implements CustomPacketPayload {
	public static final Type<AntiqueSellC2S> TYPE = new Type<>(TradeExpansion.id("antique_sell"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AntiqueSellC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, AntiqueSellC2S::marketId,
			ByteBufCodecs.BOOL, AntiqueSellC2S::sell,
			ByteBufCodecs.VAR_LONG, AntiqueSellC2S::expectedPrice,
			ByteBufCodecs.BOOL, AntiqueSellC2S::useCard,
			AntiqueSellC2S::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
