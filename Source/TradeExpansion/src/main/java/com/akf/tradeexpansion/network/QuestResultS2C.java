package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Outcome of a request action (design J / J-2). Result codes are shared with trades.
 *
 * @param amount DELIVER: the reward; TAKE_CARGO: the deposit paid; DELIVER_CARGO: reward + deposit paid out
 * @param count  DELIVER_CARGO: crates delivered
 */
public record QuestResultS2C(TradeResult result, Kind kind, long amount, int count) implements CustomPacketPayload {
	public enum Kind {
		DELIVER, TAKE_CARGO, DELIVER_CARGO,
		/** AB-2 (v1.35): an adventure request reported. */
		REPORT,
		/** AB-7 (v1.36): goods delivered to a relief request ({@code count}: units). */
		RELIEF,
		/** AB-14 (v1.44): a map bought from the map shop ({@code amount}: the price). */
		BUY_MAP,
		/** AE (v1.59): a bid on an auction of the board ({@code amount}: the bid). */
		BID,
		/** AB-20 (v1.62): surveyed maps sold ({@code amount}: the price, {@code count}: maps). */
		SELL_MAP,
		/** AB-21 (v1.65): antiques sold to the appraiser ({@code amount}: the price, {@code count}: antiques). */
		SELL_ANTIQUES,
		/** AB-25 (v1.75): lost things received ({@code amount}: the fee, {@code count}: items; 0 items: they are searched for). */
		RECOVER
	}

	public static final Type<QuestResultS2C> TYPE = new Type<>(TradeExpansion.id("quest_result"));
	public static final StreamCodec<RegistryFriendlyByteBuf, QuestResultS2C> CODEC = StreamCodec.composite(
			TradeResult.STREAM_CODEC, QuestResultS2C::result,
			ByteBufCodecs.VAR_INT.map(i -> Kind.values()[i], Kind::ordinal), QuestResultS2C::kind,
			ByteBufCodecs.VAR_LONG, QuestResultS2C::amount,
			ByteBufCodecs.VAR_INT, QuestResultS2C::count,
			QuestResultS2C::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
