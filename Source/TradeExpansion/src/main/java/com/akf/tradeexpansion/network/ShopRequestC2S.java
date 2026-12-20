package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * AA-3 (v1.28): the shop shelf's screen sets the price of a slot ({@code SET_PRICE}: {@code price} per item, and whether
 * it follows the market) or collects the takings ({@code COLLECT}). The server answers with a fresh {@link ShopS2C}.
 */
public record ShopRequestC2S(BlockPos pos, Action action, int slot, long price, boolean follow) implements CustomPacketPayload {
	public static final Type<ShopRequestC2S> TYPE = new Type<>(TradeExpansion.id("shop_request"));

	public enum Action {
		SET_PRICE, COLLECT;

		static final StreamCodec<io.netty.buffer.ByteBuf, Action> STREAM_CODEC =
				ByteBufCodecs.VAR_INT.map(i -> values()[Math.clamp(i, 0, values().length - 1)], Action::ordinal);
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, ShopRequestC2S> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, ShopRequestC2S::pos,
			Action.STREAM_CODEC, ShopRequestC2S::action,
			ByteBufCodecs.VAR_INT, ShopRequestC2S::slot,
			ByteBufCodecs.VAR_LONG, ShopRequestC2S::price,
			ByteBufCodecs.BOOL, ShopRequestC2S::follow,
			ShopRequestC2S::new);

	public static ShopRequestC2S setPrice(BlockPos pos, int slot, long price, boolean follow) {
		return new ShopRequestC2S(pos, Action.SET_PRICE, slot, price, follow);
	}

	public static ShopRequestC2S collect(BlockPos pos) {
		return new ShopRequestC2S(pos, Action.COLLECT, 0, 0, false);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
