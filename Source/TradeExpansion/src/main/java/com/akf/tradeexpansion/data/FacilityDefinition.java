package com.akf.tradeexpansion.data;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.development.FacilityKind;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * A facility of design N-4, from {@code data/<ns>/ak_trade_expansion/facility/<id>.json}.
 *
 * @param kind      which effect it has (one facility per kind and market)
 * @param order     position in the development tab
 * @param icon      item shown in the development tab
 * @param cost      development points it costs to build
 * @param structure template name: {@code <ns>:facility/<style>/<structure>} (style from the market's place, falling back
 *                  to {@code plains})
 * @param wanted    materials the village wants for it (N-2)
 * @param waterside v0.51 (harbor): rows from the front that stand on land; the rows behind stand over water
 * @param effects   N-12 (v0.98), kinds of other mods only: how many effects grow with the level (0..2, N-11)
 * @param perk      N-12, kinds of other mods only: the side bonus of direction b with one effect
 * @param tab       N-12, kinds of other mods only: the tab of the trade screen the building's sign opens
 * @param bonus     N-12: effects written in data (any kind; the only effects of other mods' kinds)
 */
public record FacilityDefinition(FacilityKind kind, int order, Identifier icon, long cost, String structure, List<Wanted> wanted,
		Optional<Integer> waterside, int effects, FacilityKind.Perk perk, String tab, Bonus bonus) {
	public FacilityDefinition(FacilityKind kind, int order, Identifier icon, long cost, String structure, List<Wanted> wanted,
			Optional<Integer> waterside) {
		this(kind, order, icon, cost, structure, wanted, waterside, 1, FacilityKind.Perk.NONE, "town", Bonus.NONE);
	}

	/** The structure's id: a bare name is in this mod's namespace, a namespaced one (another mod's) is used as it is. */
	public Identifier structureId() {
		return structure.indexOf(':') < 0 ? TradeExpansion.id(structure) : Identifier.parse(structure);
	}

	/**
	 * N-12 (v0.98): effects a facility has while it stands, written in data. Prices scale with the building's first effect
	 * (N-11), the goods and requests with its last.
	 *
	 * @param priceModifiers B of matching goods at the market × the multiplier (like a profile's {@code price_modifiers}, D-1)
	 * @param goods          goods the market adds while the building stands, up to {@code extraGoods} of them (over D-4's count)
	 * @param extraGoods     how many of {@code goods} the market deals in
	 * @param requests       request kinds of other mods (S-8) the market posts more of
	 */
	public record Bonus(List<MarketProfile.PriceModifier> priceModifiers, List<Identifier> goods, int extraGoods, List<RequestBonus> requests) {
		public static final Bonus NONE = new Bonus(List.of(), List.of(), 0, List.of());
		public static final Codec<Bonus> CODEC = RecordCodecBuilder.create(i -> i.group(
				MarketProfile.PriceModifier.CODEC.listOf().optionalFieldOf("price_modifiers", List.of()).forGetter(Bonus::priceModifiers),
				Identifier.CODEC.listOf().optionalFieldOf("goods", List.of()).forGetter(Bonus::goods),
				Codec.intRange(0, 32).optionalFieldOf("extra_goods", 0).forGetter(Bonus::extraGoods),
				RequestBonus.CODEC.listOf().optionalFieldOf("requests", List.of()).forGetter(Bonus::requests)
		).apply(i, Bonus::new));

		/** The product of the multipliers that match the goods (1 when none does). */
		public double priceMultiplier(Identifier goodsId, Identifier itemId) {
			double m = 1.0;
			for (MarketProfile.PriceModifier modifier : priceModifiers) {
				if (modifier.matches(goodsId, itemId)) m *= modifier.multiplier();
			}
			return m;
		}
	}

	/**
	 * N-12: more requests of a kind of another mod (S-8).
	 *
	 * @param chanceMultiplier the kind's chance per free slot × this (the chance stays at most 1)
	 * @param extraSlots       more request slots at the market
	 */
	public record RequestBonus(Identifier kind, double chanceMultiplier, int extraSlots) {
		public static final Codec<RequestBonus> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("kind").forGetter(RequestBonus::kind),
				Codec.doubleRange(0, 100).optionalFieldOf("chance_multiplier", 1.0).forGetter(RequestBonus::chanceMultiplier),
				Codec.intRange(0, 8).optionalFieldOf("extra_slots", 0).forGetter(RequestBonus::extraSlots)
		).apply(i, RequestBonus::new));
	}

	/** Rows on land of a waterside building, or -1 for a building on land. */
	public int landRows() {
		return waterside.orElse(-1);
	}

	/**
	 * One wanted material: an item or an item tag, how many, and its value per item for the development points when it is
	 * not a good the market prices (tags always use the value).
	 */
	public record Wanted(Optional<Identifier> item, Optional<Identifier> tag, int count, double value) {
		public static final Codec<Wanted> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.optionalFieldOf("item").forGetter(Wanted::item),
				Identifier.CODEC.optionalFieldOf("tag").forGetter(Wanted::tag),
				Codec.intRange(1, 100_000).fieldOf("count").forGetter(Wanted::count),
				Codec.doubleRange(0, 1e9).optionalFieldOf("value", 1.0).forGetter(Wanted::value)
		).apply(i, Wanted::new));

		/** Key of the donation counter: the item id, or {@code #} and the tag id. */
		public String key() {
			return item.map(Identifier::toString).orElseGet(() -> "#" + tag.map(Identifier::toString).orElse("?"));
		}

		public boolean matches(ItemStack stack) {
			if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) return false; // plain items only (N-2)
			if (item.isPresent()) return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(item.get());
			return tag.isPresent() && stack.is(TagKey.create(Registries.ITEM, tag.get()));
		}

		/** Item shown for it: the item, or the first item of the tag. */
		public Item displayItem() {
			if (item.isPresent()) return BuiltInRegistries.ITEM.getValue(item.get());
			if (tag.isPresent()) {
				return BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, tag.get()))
						.flatMap(set -> set.stream().findFirst()).map(h -> h.value()).orElse(net.minecraft.world.item.Items.BARRIER);
			}
			return net.minecraft.world.item.Items.BARRIER;
		}
	}

	public static final Codec<FacilityDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
			FacilityKind.CODEC.fieldOf("kind").forGetter(FacilityDefinition::kind),
			Codec.INT.optionalFieldOf("order", 0).forGetter(FacilityDefinition::order),
			Identifier.CODEC.fieldOf("icon").forGetter(FacilityDefinition::icon),
			Codec.LONG.fieldOf("cost").forGetter(FacilityDefinition::cost),
			Codec.STRING.fieldOf("structure").forGetter(FacilityDefinition::structure),
			Wanted.CODEC.listOf().optionalFieldOf("wanted", List.of()).forGetter(FacilityDefinition::wanted),
			Codec.intRange(1, 64).optionalFieldOf("waterside").forGetter(FacilityDefinition::waterside),
			Codec.intRange(0, 2).optionalFieldOf("effects", 1).forGetter(FacilityDefinition::effects),
			FacilityKind.Perk.CODEC.optionalFieldOf("perk", FacilityKind.Perk.NONE).forGetter(FacilityDefinition::perk),
			Codec.STRING.optionalFieldOf("tab", "town").forGetter(FacilityDefinition::tab),
			Bonus.CODEC.optionalFieldOf("bonus", Bonus.NONE).forGetter(FacilityDefinition::bonus)
	).apply(i, FacilityDefinition::new));
}
