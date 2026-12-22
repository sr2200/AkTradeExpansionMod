package com.akf.tradeexpansion.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * W-3: regional specialties, loaded from {@code data/<ns>/ak_trade_expansion/specialty/*.json}. A specialty is a goods
 * that only the markets of its origin profiles stock; every other market that deals in it (usually by the goods'
 * {@code auto_add}) only buys it, paying more the farther it is from the nearest market of the origin
 * ({@code com.akf.tradeexpansion.market.SpecialtyPrices}).
 *
 * @param goods     the goods id
 * @param origins   market profiles where it is stocked
 * @param dimension (v1.40) the dimension of its origin markets: sold in another dimension, it fetches
 *                  {@code merchant.specialtyOtherDimensionMultiplier} instead of a price by the distance (Nether and End
 *                  specialties). Optional, the Overworld when left out
 */
public record Specialties(Identifier goods, List<Identifier> origins, Identifier dimension) {
	public static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");

	public static final Codec<Specialties> CODEC = RecordCodecBuilder.create(i -> i.group(
			Identifier.CODEC.fieldOf("goods").forGetter(Specialties::goods),
			Identifier.CODEC.listOf().fieldOf("origins").forGetter(Specialties::origins),
			Identifier.CODEC.optionalFieldOf("dimension", OVERWORLD).forGetter(Specialties::dimension)
	).apply(i, Specialties::new));

	private static Map<Identifier, Specialties> byGoods = Map.of();
	/** Bumped on every reload, so cached distances are worked out again. */
	private static int generation;

	/** The specialty of a goods, or {@code null} when it is not one. */
	public static Specialties get(Identifier goodsId) {
		return goodsId == null ? null : byGoods.get(goodsId);
	}

	public static boolean isSpecialty(Identifier goodsId) {
		return get(goodsId) != null;
	}

	/** By goods id, in load order. */
	public static Map<Identifier, Specialties> all() {
		return byGoods;
	}

	public static int generation() {
		return generation;
	}

	/** Whether its origin is in another dimension than {@code dimension} (the id of a level's dimension). */
	public boolean fromOtherDimension(Identifier dimension) {
		return !this.dimension.equals(dimension);
	}

	/** Whether markets of {@code profile} stock it. */
	public boolean isOrigin(Identifier profile) {
		return profile != null && origins.contains(profile);
	}

	static void replace(Map<Identifier, Specialties> loaded) {
		byGoods = Collections.unmodifiableMap(new LinkedHashMap<>(loaded));
		generation++;
	}
}
