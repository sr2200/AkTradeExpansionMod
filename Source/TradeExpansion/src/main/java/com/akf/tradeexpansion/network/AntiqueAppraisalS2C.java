package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * AB-21 (v1.65): what the appraiser would buy of the player's antiques: {@code items} antiques, {@code sets} whole sets
 * among them, for {@code price} copper (all 0: none to sell); {@code left}: how many the market still takes today.
 */
public record AntiqueAppraisalS2C(long marketId, int items, int sets, long price, int left) implements CustomPacketPayload {
	public static final Type<AntiqueAppraisalS2C> TYPE = new Type<>(TradeExpansion.id("antique_appraisal"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AntiqueAppraisalS2C> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, AntiqueAppraisalS2C::marketId,
			ByteBufCodecs.VAR_INT, AntiqueAppraisalS2C::items,
			ByteBufCodecs.VAR_INT, AntiqueAppraisalS2C::sets,
			ByteBufCodecs.VAR_LONG, AntiqueAppraisalS2C::price,
			ByteBufCodecs.VAR_INT, AntiqueAppraisalS2C::left,
			AntiqueAppraisalS2C::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
