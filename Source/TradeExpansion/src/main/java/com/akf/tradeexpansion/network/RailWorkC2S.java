package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C-9 (v2.27): the railway screen of the station block the player used last. The server answers with {@link RailWorkS2C}.
 *
 * @param destination the market to lay the railway to ({@code START})
 */
public record RailWorkC2S(Action action, long destination) implements CustomPacketPayload {
	public enum Action { OPEN, REFRESH, START, RESUME, STOP }

	public static final Type<RailWorkC2S> TYPE = new Type<>(TradeExpansion.id("rail_work_request"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RailWorkC2S> CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), RailWorkC2S::action,
			ByteBufCodecs.VAR_LONG, RailWorkC2S::destination,
			RailWorkC2S::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
