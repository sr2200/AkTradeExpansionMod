package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * C-8 (v1.08): the coach from a station: the markets it goes to and their fares.
 *
 * @param open         open the coach screen (false: refresh it when open)
 * @param close        the player rode: close the screen
 * @param result       what the last ride request did ({@code SUCCESS} when nothing was asked)
 * @param cargoValue   value of the goods the player carries (copper)
 * @param cargoFare    what they add to every fare
 * @param crate        the player carries a cargo crate (the coach does not take them)
 * @param cooldown     seconds before the player can ride again
 * @param card         the player has a valid bank card (the screen offers card payment)
 */
public record CoachS2C(boolean open, boolean close, TradeResult result, long marketId, Component marketName, List<Destination> destinations,
		long cargoValue, long cargoFare, boolean crate, int cooldown, boolean card) implements CustomPacketPayload {
	public static final Type<CoachS2C> TYPE = new Type<>(TradeExpansion.id("coach"));

	/**
	 * A market the coach goes to.
	 *
	 * @param dx / dz  offset of its center from this market's center
	 * @param distance blocks between the centers
	 * @param fare     the whole fare (distance part + cargo part)
	 */
	public record Destination(long id, Component name, int dx, int dz, int distance, boolean rail, long fare) {
		static final StreamCodec<RegistryFriendlyByteBuf, Destination> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, Destination::id,
				ComponentSerialization.STREAM_CODEC, Destination::name,
				ByteBufCodecs.VAR_INT, Destination::dx,
				ByteBufCodecs.VAR_INT, Destination::dz,
				ByteBufCodecs.VAR_INT, Destination::distance,
				ByteBufCodecs.BOOL, Destination::rail,
				ByteBufCodecs.VAR_LONG, Destination::fare,
				Destination::new);
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, CoachS2C> CODEC = StreamCodec.ofMember(CoachS2C::write, CoachS2C::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeBoolean(open);
		buf.writeBoolean(close);
		TradeResult.STREAM_CODEC.encode(buf, result);
		buf.writeVarLong(marketId);
		ComponentSerialization.STREAM_CODEC.encode(buf, marketName);
		Destination.CODEC.apply(ByteBufCodecs.list()).encode(buf, destinations);
		buf.writeVarLong(cargoValue);
		buf.writeVarLong(cargoFare);
		buf.writeBoolean(crate);
		buf.writeVarInt(cooldown);
		buf.writeBoolean(card);
	}

	private static CoachS2C read(RegistryFriendlyByteBuf buf) {
		return new CoachS2C(buf.readBoolean(), buf.readBoolean(), TradeResult.STREAM_CODEC.decode(buf), buf.readVarLong(),
				ComponentSerialization.STREAM_CODEC.decode(buf), Destination.CODEC.apply(ByteBufCodecs.list()).decode(buf), buf.readVarLong(),
				buf.readVarLong(), buf.readBoolean(), buf.readVarInt(), buf.readBoolean());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
