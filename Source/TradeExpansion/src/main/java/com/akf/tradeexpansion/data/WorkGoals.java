package com.akf.tradeexpansion.data;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
	 */
	public record Definition(int order, Identifier icon, String trait, List<Identifier> goods, List<FacilityDefinition.Wanted> materials, long coins) {
		public static final Codec<Definition> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.optionalFieldOf("order", 0).forGetter(Definition::order),
				Identifier.CODEC.fieldOf("icon").forGetter(Definition::icon),
				Codec.STRING.optionalFieldOf("trait", "").forGetter(Definition::trait),
				Identifier.CODEC.listOf().optionalFieldOf("goods", List.of()).forGetter(Definition::goods),
				FacilityDefinition.Wanted.CODEC.listOf().optionalFieldOf("materials", List.of()).forGetter(Definition::materials),
				Codec.LONG.optionalFieldOf("coins", 0L).forGetter(Definition::coins)
		).apply(i, Definition::new));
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
