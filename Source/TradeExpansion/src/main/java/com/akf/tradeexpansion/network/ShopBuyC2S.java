package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * AA-4 (v1.29): another player buys {@code qty} items from slot {@code slot} of a shop shelf. {@code item} and
 * {@code price} are what the screen showed: the server refuses with {@code PRICE_CHANGED} when the slot now holds
 * something else or costs more or less. The server answers with a {@link ShopBuyS2C}.
 *
 * @param card pay by card (the bank account), else in cash
 */
public record ShopBuyC2S(BlockPos pos, int slot, Identifier item, int qty, long price, boolean card) implements CustomPacketPayload {
	public static final Type<ShopBuyC2S> TYPE = new Type<>(TradeExpansion.id("shop_buy"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ShopBuyC2S> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, ShopBuyC2S::pos,
			ByteBufCodecs.VAR_INT, ShopBuyC2S::slot,
			Identifier.STREAM_CODEC, ShopBuyC2S::item,
			ByteBufCodecs.VAR_INT, ShopBuyC2S::qty,
			ByteBufCodecs.VAR_LONG, ShopBuyC2S::price,
			ByteBufCodecs.BOOL, ShopBuyC2S::card,
			ShopBuyC2S::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
