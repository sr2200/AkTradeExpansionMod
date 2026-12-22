package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.api.RequestProvider;
import com.akf.tradeexpansion.api.TradeExpansionApi;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.registry.ModItems;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The collector (design AB-9, v1.37): an ordinary request slot of a market may ask for a rare item that is not goods
 * (an ancient coin, a pottery sherd, an armor trim template, a music disc). Built on the request kinds of other mods
 * (S-8), so the reward, difficulty, deadline and reputation are those of an ordinary request, from the value below ×
 * {@code adventure.collectorValue}. At most one collector's request per market at a time.
 */
public final class CollectorRequests implements RequestProvider {
	public static final Identifier KIND = TradeExpansion.id("collector");

	/** What a collector may want: the items of a tag (or one item), its weight, the value of one item and how many. */
	public record Wish(Optional<TagKey<Item>> tag, Optional<Item> item, int weight, double value, int min, int max) {
		static Wish of(String tag, int weight, double value, int min, int max) {
			return new Wish(Optional.of(TagKey.create(Registries.ITEM, Identifier.parse(tag))), Optional.empty(), weight, value, min, max);
		}

		static Wish of(Item item, int weight, double value, int min, int max) {
			return new Wish(Optional.empty(), Optional.of(item), weight, value, min, max);
		}

		/** The items of this wish that are not goods (a datapack may make any of them goods: then markets trade it). */
		List<Item> items(Set<Identifier> goodsItems) {
			List<Item> out = new ArrayList<>();
			if (item.isPresent()) {
				out.add(item.get());
			} else {
				for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(tag.orElseThrow())) out.add(h.value());
			}
			out.removeIf(i -> goodsItems.contains(BuiltInRegistries.ITEM.getKey(i)));
			return out;
		}
	}

	/** Design AB-9's list. */
	public static final List<Wish> WISHES = List.of(
			Wish.of(ModItems.ANCIENT_COIN, 4, 100, 2, 6),
			Wish.of("minecraft:decorated_pot_sherds", 3, 180, 1, 2),
			Wish.of("ak_trade_expansion:trim_templates", 2, 450, 1, 1),
			Wish.of("c:music_discs", 2, 350, 1, 1));

	private CollectorRequests() {
	}

	public static void init() {
		RequestProvider.register(KIND, new CollectorRequests());
	}

	@Override
	public double chance(TradeExpansionApi.MarketInfo market) {
		TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
		return config.collector ? config.collectorChance : 0;
	}

	@Override
	public Optional<Offer> create(TradeExpansionApi.MarketInfo market, RandomSource random) {
		Set<Identifier> goodsItems = new HashSet<>();
		for (GoodsDefinition def : GoodsCatalog.all().values()) {
			if (def.autoAdd().isEmpty()) goodsItems.add(def.item()); // the ancient coin is goods everywhere, but still wanted
		}
		List<Wish> open = new ArrayList<>();
		List<List<Item>> items = new ArrayList<>();
		int total = 0;
		for (Wish w : WISHES) {
			List<Item> list = w.items(goodsItems);
			if (list.isEmpty() || w.weight() <= 0) continue;
			open.add(w);
			items.add(list);
			total += w.weight();
		}
		if (total <= 0) return Optional.empty();
		int roll = random.nextInt(total);
		int index = 0;
		while (roll >= open.get(index).weight()) {
			roll -= open.get(index).weight();
			index++;
		}
		Wish wish = open.get(index);
		List<Item> list = items.get(index);
		Item item = list.get(random.nextInt(list.size()));
		int quantity = wish.min() + (wish.max() > wish.min() ? random.nextInt(wish.max() - wish.min() + 1) : 0);
		double value = wish.value() * quantity * TradeExpansionConfig.get().adventure.collectorValue;
		Identifier id = BuiltInRegistries.ITEM.getKey(item);
		Component title = Component.translatable("quest.ak_trade_expansion.collector.title", name(item));
		return Optional.of(new Offer(id.toString(), title, id, quantity, value));
	}

	/**
	 * The name of a wanted item. Every armor trim template is called "Smithing Template" and every disc "Music Disc", so
	 * those get their pattern or song (vanilla's names) too.
	 */
	public static Component name(Item item) {
		Identifier id = BuiltInRegistries.ITEM.getKey(item);
		String path = id.getPath();
		if (id.getNamespace().equals("minecraft") && path.endsWith("_armor_trim_smithing_template")) {
			String pattern = path.substring(0, path.length() - "_armor_trim_smithing_template".length());
			return Component.translatable("quest.ak_trade_expansion.collector.template",
					Component.translatableWithFallback("trim_pattern.minecraft." + pattern, pattern));
		}
		if (id.getNamespace().equals("minecraft") && path.startsWith("music_disc_")) {
			String song = path.substring("music_disc_".length());
			return Component.translatable("quest.ak_trade_expansion.collector.disc",
					Component.translatableWithFallback("jukebox_song.minecraft." + song, song));
		}
		return new ItemStack(item).getHoverName();
	}

	@Override
	public boolean accepts(String data, ItemStack stack) {
		Identifier id = Identifier.tryParse(data);
		return id != null && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
	}
}
