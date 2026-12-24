package com.akf.tradeexpansion.adventure;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * AB-19 (v1.60): where a find came from (an item component): the structure whose chest, vault or suspicious block gave
 * it, the day of the market clock and the place.
 *
 * @param site      the structure
 * @param day       the day it was found
 * @param dimension the dimension it was found in
 * @param x / z     where it was found
 */
public record Provenance(Identifier site, long day, ResourceKey<Level> dimension, int x, int z) {
	public static final Codec<Provenance> CODEC = RecordCodecBuilder.create(i -> i.group(
			Identifier.CODEC.fieldOf("site").forGetter(Provenance::site),
			Codec.LONG.fieldOf("day").forGetter(Provenance::day),
			ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Provenance::dimension),
			Codec.INT.fieldOf("x").forGetter(Provenance::x),
			Codec.INT.fieldOf("z").forGetter(Provenance::z)
	).apply(i, Provenance::new));

	public static final StreamCodec<ByteBuf, Provenance> STREAM_CODEC = StreamCodec.composite(
			Identifier.STREAM_CODEC, Provenance::site,
			ByteBufCodecs.VAR_LONG, Provenance::day,
			ResourceKey.streamCodec(Registries.DIMENSION), Provenance::dimension,
			ByteBufCodecs.VAR_INT, Provenance::x,
			ByteBufCodecs.VAR_INT, Provenance::z,
			Provenance::new);

	/** Horizontal distance from {@code (x, z)} in {@code dimension}, or -1 in another dimension. */
	public double distanceTo(ResourceKey<Level> where, double px, double pz) {
		if (!dimension.equals(where)) return -1;
		double dx = px - x, dz = pz - z;
		return Math.sqrt(dx * dx + dz * dz);
	}
}
