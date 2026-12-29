package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * The "Pay: ..." button of a villager's trade screen (H-3, v1.94): pay with emeralds ({@code emeralds}) or in coins from
 * now on; {@code offer} is the trade chosen in the list, whose payment is moved into (or out of) the payment slots.
 */
public record VillagerPaymentC2S(int containerId, int offer, boolean emeralds) implements CustomPacketPayload {
	public static final Type<VillagerPaymentC2S> TYPE = new Type<>(TradeExpansion.id("villager_payment"));
	public static final StreamCodec<ByteBuf, VillagerPaymentC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, VillagerPaymentC2S::containerId,
			ByteBufCodecs.VAR_INT, VillagerPaymentC2S::offer,
			ByteBufCodecs.BOOL, VillagerPaymentC2S::emeralds,
			VillagerPaymentC2S::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
