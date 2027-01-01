package com.akf.tradeexpansion.railway;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

/** C-9 (v2.34): what was placed for one railway, in order, so that it can be taken up again ({@link RailRemover}). */
public final class RailLine {
	/** What was placed. Saved by its ordinal. */
	public enum Kind { RAIL, BLOCK, REDSTONE_TORCH, TORCH }

	public record Part(BlockPos pos, Kind kind) {
	}

	public final int id;
	public final UUID owner;
	public final ResourceKey<Level> dimension;
	public final long toMarket;
	/** What is taken up goes into the container beside this station. */
	public BlockPos station;
	public final BlockPos target;
	/** It is being taken up. */
	public boolean removing;
	/** Rails when the taking up began. */
	public int total;
	final List<Part> parts = new ArrayList<>();

	RailLine(int id, UUID owner, ResourceKey<Level> dimension, long toMarket, BlockPos station, BlockPos target) {
		this.id = id;
		this.owner = owner;
		this.dimension = dimension;
		this.toMarket = toMarket;
		this.station = station.immutable();
		this.target = target.immutable();
	}

	private RailLine(int id, UUID owner, ResourceKey<Level> dimension, long toMarket, BlockPos station, BlockPos target, boolean removing, int total,
			long[] places, int[] kinds) {
		this(id, owner, dimension, toMarket, station, target);
		this.removing = removing;
		this.total = total;
		for (int i = 0; i < Math.min(places.length, kinds.length); i++) parts.add(new Part(BlockPos.of(places[i]), Kind.values()[Math.floorMod(kinds[i], Kind.values().length)]));
	}

	static final Codec<RailLine> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("id").forGetter(l -> l.id),
			UUIDUtil.CODEC.fieldOf("owner").forGetter(l -> l.owner),
			Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(l -> l.dimension),
			Codec.LONG.fieldOf("to_market").forGetter(l -> l.toMarket),
			BlockPos.CODEC.fieldOf("station").forGetter(l -> l.station),
			BlockPos.CODEC.fieldOf("target").forGetter(l -> l.target),
			Codec.BOOL.optionalFieldOf("removing", false).forGetter(l -> l.removing),
			Codec.INT.optionalFieldOf("total", 0).forGetter(l -> l.total),
			// arrays, as a stream kept for the default could only be read once
			Codec.LONG_STREAM.xmap(LongStream::toArray, LongStream::of).optionalFieldOf("places", new long[0])
					.forGetter(l -> l.parts.stream().mapToLong(p -> p.pos().asLong()).toArray()),
			Codec.INT_STREAM.xmap(IntStream::toArray, IntStream::of).optionalFieldOf("kinds", new int[0])
					.forGetter(l -> l.parts.stream().mapToInt(p -> p.kind().ordinal()).toArray())
	).apply(i, RailLine::new));

	void add(BlockPos pos, Kind kind) {
		parts.add(new Part(pos.immutable(), kind));
	}

	/** A block placed a moment ago (under the rail to come). */
	boolean placed(BlockPos pos) {
		for (int i = parts.size() - 1; i >= Math.max(0, parts.size() - 30); i--) if (parts.get(i).pos().equals(pos)) return true;
		return false;
	}

	public List<Part> parts() {
		return List.copyOf(parts);
	}

	public int count(Kind kind) {
		return (int) parts.stream().filter(p -> p.kind() == kind).count();
	}

	public int rails() {
		return count(Kind.RAIL);
	}
}
