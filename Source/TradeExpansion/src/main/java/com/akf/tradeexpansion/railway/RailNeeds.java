package com.akf.tradeexpansion.railway;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * C-9 (v2.34): what the way found takes, told before anything is laid.
 *
 * @param rails    rails, the powered ones not counted
 * @param boosters powered rails, and as many redstone torches
 * @param blocks   blocks for bridges, their pillars and what torches stand on there
 * @param lights   torches along the line
 * @param trees    trees to cut
 * @param dug      blocks to dig away
 */
public record RailNeeds(int rails, int boosters, int blocks, int lights, int trees, int dug) {
	public static final RailNeeds NONE = new RailNeeds(0, 0, 0, 0, 0, 0);
	public static final StreamCodec<ByteBuf, RailNeeds> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, RailNeeds::rails,
			ByteBufCodecs.VAR_INT, RailNeeds::boosters,
			ByteBufCodecs.VAR_INT, RailNeeds::blocks,
			ByteBufCodecs.VAR_INT, RailNeeds::lights,
			ByteBufCodecs.VAR_INT, RailNeeds::trees,
			ByteBufCodecs.VAR_INT, RailNeeds::dug,
			RailNeeds::new);
}
