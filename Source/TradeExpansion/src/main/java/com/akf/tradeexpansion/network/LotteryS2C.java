package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * The lottery as the bank tab shows it (design X-4, F-2). Sent when a market screen opens and after bank tab actions.
 * The lottery settings are not synced otherwise.
 *
 * @param daysLeft      days until the draw of {@code round}
 * @param scratchPrizes prizes of the scratch card's tiers 1 to 4
 * @param lastRound     the newest drawn round, 0 for none
 * @param lastWinners   1st-tier tickets of that round (0: the jackpot was carried over)
 */
public record LotteryS2C(boolean enabled, long ticketPrice, long scratchPrice, int round, long daysLeft, long jackpot,
		long prize2, long prize3, long[] scratchPrizes, int lastRound, int lastNumber, long lastPrize1, int lastWinners)
		implements CustomPacketPayload {
	public static final Type<LotteryS2C> TYPE = new Type<>(TradeExpansion.id("lottery"));
	public static final StreamCodec<RegistryFriendlyByteBuf, LotteryS2C> CODEC = StreamCodec.ofMember(LotteryS2C::write, LotteryS2C::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeBoolean(enabled);
		buf.writeVarLong(ticketPrice);
		buf.writeVarLong(scratchPrice);
		buf.writeVarInt(round);
		buf.writeVarLong(daysLeft);
		buf.writeVarLong(jackpot);
		buf.writeVarLong(prize2);
		buf.writeVarLong(prize3);
		buf.writeLongArray(scratchPrizes);
		buf.writeVarInt(lastRound);
		buf.writeVarInt(lastNumber);
		buf.writeVarLong(lastPrize1);
		buf.writeVarInt(lastWinners);
	}

	private static LotteryS2C read(RegistryFriendlyByteBuf buf) {
		return new LotteryS2C(buf.readBoolean(), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readVarLong(),
				buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readLongArray(), buf.readVarInt(), buf.readVarInt(),
				buf.readVarLong(), buf.readVarInt());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
