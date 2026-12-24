package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * AB-10 (v1.38): what an exploration may ask to bring back from its structure (design AB-10's table). Items that are
 * goods are left out (a market sells them), and so are items no mod registered.
 */
public final class AdventureRelics {
	/** One thing to bring back: the item, how many, and the reward × this. */
	public record Relic(Identifier item, int quantity, double rewardFactor) {
		static Relic of(String item, int quantity, double rewardFactor) {
			return new Relic(Identifier.withDefaultNamespace(item), quantity, rewardFactor);
		}
	}

	private static final Relic ANCIENT_COINS_3 = new Relic(Identifier.fromNamespaceAndPath("ak_trade_expansion", "ancient_coin"), 3, 1.0);

	/** AB-15 (v1.45): one antique of the mod. */
	private static Relic antique(String name, double rewardFactor) {
		return new Relic(Identifier.fromNamespaceAndPath("ak_trade_expansion", name), 1, rewardFactor);
	}

	/** Structure id to the relics it may ask for (v1.45: the antiques of AB-15 too). */
	public static final Map<Identifier, List<Relic>> TABLE = Map.ofEntries(
			entry("desert_pyramid", Relic.of("dune_armor_trim_smithing_template", 1, 1.5), ANCIENT_COINS_3, antique("antique_goblet", 2.0)),
			entry("jungle_pyramid", Relic.of("wild_armor_trim_smithing_template", 1, 1.5), antique("antique_figurine", 2.0)),
			entry("shipwreck", Relic.of("coast_armor_trim_smithing_template", 1, 1.5), ANCIENT_COINS_3, antique("antique_necklace", 2.0)),
			entry("ocean_ruin_cold", new Relic(ANCIENT_COINS_3.item(), 2, 1.0), antique("antique_necklace", 2.0)),
			entry("ocean_ruin_warm", new Relic(ANCIENT_COINS_3.item(), 2, 1.0), antique("antique_necklace", 2.0)),
			entry("trail_ruins", Relic.of("wayfinder_armor_trim_smithing_template", 1, 1.5), Relic.of("host_armor_trim_smithing_template", 1, 1.5),
					Relic.of("raiser_armor_trim_smithing_template", 1, 1.5), Relic.of("shaper_armor_trim_smithing_template", 1, 1.5), antique("antique_figurine", 2.0)),
			entry("trial_chambers", Relic.of("trial_key", 3, 1.0), Relic.of("ominous_trial_key", 1, 1.5)),
			entry("ancient_city", Relic.of("echo_shard", 3, 1.5), Relic.of("ward_armor_trim_smithing_template", 1, 2.0), antique("antique_mask", 2.5)),
			entry("monument", Relic.of("tide_armor_trim_smithing_template", 1, 2.0)),
			entry("mansion", Relic.of("vex_armor_trim_smithing_template", 1, 2.0)),
			entry("fortress", Relic.of("rib_armor_trim_smithing_template", 1, 1.5)),
			entry("bastion_remnant", Relic.of("snout_armor_trim_smithing_template", 1, 1.5), Relic.of("netherite_upgrade_smithing_template", 1, 1.5)));

	private AdventureRelics() {
	}

	private static Map.Entry<Identifier, List<Relic>> entry(String structure, Relic... relics) {
		return Map.entry(Identifier.withDefaultNamespace(structure), List.of(relics));
	}

	/** A relic {@code structure} may ask for, or empty when it has none (then the exploration is to go inside). */
	public static Optional<Relic> pick(Identifier structure, Random random) {
		List<Relic> list = available(structure);
		return list.isEmpty() ? Optional.empty() : Optional.of(list.get(random.nextInt(list.size())));
	}

	/** The items that count for the relic request {@code request} (the item itself, without changed components). */
	public static com.akf.tradeexpansion.trade.InventoryUtil.Match match(com.akf.tradeexpansion.quest.Request request) {
		Identifier id = request.adventure().flatMap(a -> a.relic()).orElse(null);
		net.minecraft.world.item.Item item = id == null ? net.minecraft.world.item.Items.AIR : BuiltInRegistries.ITEM.getValue(id);
		return new com.akf.tradeexpansion.trade.InventoryUtil.Match(item, net.minecraft.core.component.DataComponentPatch.EMPTY, false);
	}

	/** The relics of {@code structure} that exist and are not goods. */
	public static List<Relic> available(Identifier structure) {
		List<Relic> list = new ArrayList<>();
		Set<Identifier> goodsItems = new HashSet<>();
		for (GoodsDefinition def : GoodsCatalog.all().values()) {
			if (def.autoAdd().isEmpty()) goodsItems.add(def.item());
		}
		for (Relic relic : TABLE.getOrDefault(structure, List.of())) {
			if (BuiltInRegistries.ITEM.containsKey(relic.item()) && !goodsItems.contains(relic.item())) list.add(relic);
		}
		return list;
	}
}
