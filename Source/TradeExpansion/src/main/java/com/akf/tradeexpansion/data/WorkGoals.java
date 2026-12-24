package com.akf.tradeexpansion.data;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.resources.Identifier;

/**
 * AC-5 (v1.52): the villages' work goals, from {@code data/<ns>/ak_trade_expansion/work_goal/<id>.json}. Names come
 * from the language files ({@code work_goal.<ns>.<path>} and {@code .desc}).
 */
public final class WorkGoals {
	private static Map<Identifier, Definition> goals = Map.of();

	private WorkGoals() {
	}

	/**
	 * One work goal.
	 *
	 * @param order     position when listed (then the id)
	 * @param icon      item shown for it
	 * @param trait     the family of professions (AC-2 trait) whose work the finished site adds to, "" for none
	 * @param goods     goods the site makes: their target stock and restock grow, and one of them is listed per level
	 * @param materials what the goal at level 1 needs (× the level for the next ones)
	 * @param coins     copper the goal at level 1 needs (× the level)
	 * @param decor     what is put up near the market at each level of the finished site (v1.57), if anything
	 */
	public record Definition(int order, Identifier icon, String trait, List<Identifier> goods, List<FacilityDefinition.Wanted> materials, long coins,
			Optional<Decor> decor) {
		public static final Codec<Definition> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.optionalFieldOf("order", 0).forGetter(Definition::order),
				Identifier.CODEC.fieldOf("icon").forGetter(Definition::icon),
				Codec.STRING.optionalFieldOf("trait", "").forGetter(Definition::trait),
				Identifier.CODEC.listOf().optionalFieldOf("goods", List.of()).forGetter(Definition::goods),
				FacilityDefinition.Wanted.CODEC.listOf().optionalFieldOf("materials", List.of()).forGetter(Definition::materials),
				Codec.LONG.optionalFieldOf("coins", 0L).forGetter(Definition::coins),
				Decor.CODEC.optionalFieldOf("decor").forGetter(Definition::decor)
		).apply(i, Definition::new));
	}

	/**
	 * v1.57: a small plot put up near the market each time the site's level rises, drawn as rows of characters. Row
	 * {@code n} is {@code z = n} with the front ({@code z = 0}) toward the market center; character {@code m} of a row is
	 * {@code x = m}. A space leaves the block as it is.
	 *
	 * @param ground rows replacing the ground under the plot (farmland, water); may be empty
	 * @param layers rows of each layer from the ground up
	 * @param key    one character → a block state as in commands ({@code minecraft:wheat[age=7]})
	 */
	public record Decor(List<String> ground, List<List<String>> layers, Map<String, String> key) {
		public static final Codec<Decor> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.listOf().optionalFieldOf("ground", List.of()).forGetter(Decor::ground),
				Codec.STRING.listOf().listOf().fieldOf("layers").forGetter(Decor::layers),
				Codec.unboundedMap(Codec.STRING, Codec.STRING).fieldOf("key").forGetter(Decor::key)
		).apply(i, Decor::new));

		/** Width (x): the longest row. */
		public int width() {
			int w = 0;
			for (String row : ground) w = Math.max(w, row.length());
			for (List<String> layer : layers) for (String row : layer) w = Math.max(w, row.length());
			return w;
		}

		/** Depth (z): the most rows. */
		public int depth() {
			int d = ground.size();
			for (List<String> layer : layers) d = Math.max(d, layer.size());
			return d;
		}

		/** Height above the ground. */
		public int height() {
			return Math.max(1, layers.size());
		}

		/** The character at ({@code x}, {@code z}) of {@code rows}, a space when outside them. */
		public static char at(List<String> rows, int x, int z) {
			if (z < 0 || z >= rows.size()) return ' ';
			String row = rows.get(z);
			return x >= 0 && x < row.length() ? row.charAt(x) : ' ';
		}
	}

	public static Definition get(Identifier id) {
		return id == null ? null : goals.get(id);
	}

	/** By order, then id. */
	public static Map<Identifier, Definition> all() {
		return goals;
	}

	static void replace(Map<Identifier, Definition> loaded) {
		Map<Identifier, Definition> sorted = new LinkedHashMap<>();
		loaded.entrySet().stream()
				.sorted(Map.Entry.<Identifier, Definition>comparingByValue(java.util.Comparator.comparingInt(Definition::order))
						.thenComparing(Map.Entry.comparingByKey()))
				.forEach(e -> sorted.put(e.getKey(), e.getValue()));
		goals = Collections.unmodifiableMap(sorted);
	}
}
