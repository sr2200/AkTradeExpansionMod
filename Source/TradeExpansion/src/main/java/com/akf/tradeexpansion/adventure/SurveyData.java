package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.SurveyMath;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.LongStream;

/**
 * AB-20 (v1.62): the land sold surveyed maps showed, per dimension ({@code ak_trade_expansion:surveys}). The same land
 * is bought only once on the whole server.
 */
public final class SurveyData extends SavedData {
	/** One saved region of 32 x 32 chunks. */
	private record Region(String dimension, int x, int z, long[] bits) {
		static final Codec<Region> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("dimension").forGetter(Region::dimension),
				Codec.INT.fieldOf("x").forGetter(Region::x),
				Codec.INT.fieldOf("z").forGetter(Region::z),
				Codec.LONG_STREAM.xmap(LongStream::toArray, LongStream::of).fieldOf("bits").forGetter(Region::bits)
		).apply(i, Region::new));
	}

	public static final Codec<SurveyData> CODEC = Region.CODEC.listOf().optionalFieldOf("regions", List.of()).codec()
			.xmap(SurveyData::new, SurveyData::save);

	public static final SavedDataType<SurveyData> TYPE = new SavedDataType<>(TradeExpansion.id("surveys"), SurveyData::new, CODEC, null);

	private final Map<String, SurveyMath.ChunkSet> sold = new TreeMap<>();

	private SurveyData() {
	}

	private SurveyData(List<Region> regions) {
		for (Region r : regions) sold.computeIfAbsent(r.dimension(), d -> new SurveyMath.ChunkSet()).putRegion(r.x(), r.z(), r.bits());
	}

	private List<Region> save() {
		List<Region> out = new ArrayList<>();
		sold.forEach((dimension, set) -> set.regions().forEach((k, bits) ->
				out.add(new Region(dimension, SurveyMath.keyX(k), SurveyMath.keyZ(k), bits.clone()))));
		return out;
	}

	public static SurveyData get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	/** The land sold maps of {@code dimension} showed (an empty set when none; changes to it are not saved by themselves). */
	public SurveyMath.ChunkSet sold(String dimension) {
		return sold.getOrDefault(dimension, new SurveyMath.ChunkSet());
	}

	/** Records the chunks of a sold map; returns how many were new. */
	public int add(String dimension, long[] chunks) {
		int n = sold.computeIfAbsent(dimension, d -> new SurveyMath.ChunkSet()).addAll(chunks);
		if (n > 0) setDirty();
		return n;
	}

	/** Forgets everything (the in-game tests). */
	public void clear() {
		sold.clear();
		setDirty();
	}
}
