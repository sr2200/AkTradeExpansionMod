package com.akf.tradeexpansion.lottery;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;

/** X-2: what a lottery ticket holds: its round and its numbers (000–999; ten of them when bought by ten). */
public record LotteryTicket(int round, List<Integer> numbers) {
	public static final Codec<LotteryTicket> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("round").forGetter(LotteryTicket::round),
			Codec.INT.listOf().fieldOf("numbers").forGetter(LotteryTicket::numbers)
	).apply(i, LotteryTicket::new));
	public static final StreamCodec<ByteBuf, LotteryTicket> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, LotteryTicket::round,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), LotteryTicket::numbers,
			LotteryTicket::new);

	public LotteryTicket {
		numbers = List.copyOf(numbers);
	}

	/** A number as printed on the ticket (3 digits). */
	public static String format(int number) {
		return String.format("%03d", number);
	}
}
