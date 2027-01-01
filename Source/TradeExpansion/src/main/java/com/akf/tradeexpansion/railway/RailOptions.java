package com.akf.tradeexpansion.railway;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * C-9 (v2.33, v2.34): what the player allows for one railway, all off at first.
 *
 * @param trees   cut trees that are in the way
 * @param torches move torches that are in the way
 * @param dig     dig through natural stone and earth
 * @param high    bridges up to about 10 blocks high, on pillars
 * @param lights  torches along the line
 */
public record RailOptions(boolean trees, boolean torches, boolean dig, boolean high, boolean lights) {
	public static final RailOptions NONE = new RailOptions(false, false, false, false, false);
	static final Codec<RailOptions> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("trees", false).forGetter(RailOptions::trees),
			Codec.BOOL.optionalFieldOf("torches", false).forGetter(RailOptions::torches),
			Codec.BOOL.optionalFieldOf("dig", false).forGetter(RailOptions::dig),
			Codec.BOOL.optionalFieldOf("high", false).forGetter(RailOptions::high),
			Codec.BOOL.optionalFieldOf("lights", false).forGetter(RailOptions::lights)
	).apply(i, RailOptions::new));

	/** The same, with or without light: it changes nothing about the way, so it may be chosen anew while the work waits. */
	public RailOptions withLights(boolean on) {
		return new RailOptions(trees, torches, dig, high, on);
	}

	public static final StreamCodec<ByteBuf, RailOptions> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, RailOptions::trees,
			ByteBufCodecs.BOOL, RailOptions::torches,
			ByteBufCodecs.BOOL, RailOptions::dig,
			ByteBufCodecs.BOOL, RailOptions::high,
			ByteBufCodecs.BOOL, RailOptions::lights,
			RailOptions::new);
}
