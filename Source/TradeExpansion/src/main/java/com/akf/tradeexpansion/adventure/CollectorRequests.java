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
import net.minecraft.world.item.Items;
import net.minecraft.server.MinecraftServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import com.akf.tradeexpansion.market.MarketClock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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

	/** Design AB-9's list (v1.42: the rare banner patterns and the goat horn too; v1.45: the antiques of AB-15). */
	public static final List<Wish> WISHES = List.of(
			Wish.of(ModItems.ANCIENT_COIN, 4, 100, 2, 6),
			Wish.of("minecraft:decorated_pot_sherds", 3, 180, 1, 2),
			Wish.of("ak_trade_expansion:trim_templates", 2, 450, 1, 1),
			Wish.of("c:music_discs", 2, 350, 1, 1),
			Wish.of("ak_trade_expansion:collector_banner_patterns", 2, 250, 1, 1),
			Wish.of(Items.GOAT_HORN, 1, 300, 1, 1),
			Wish.of("ak_trade_expansion:antiques", 2, 600, 1, 1)); // AB-15 (v1.45)

	/** AB-9 (v1.42): days of a collector's week (the items wanted most change every this many days). */
	public static final int WEEK_DAYS = 7;
	/** AB-9 (v1.42): chance that a collector's request asks for one of the week's items. */
	public static final double WEEKLY_SHARE = 0.5;

	/** The running server (for the week of a new request); {@code null} when none. */
	private static volatile MinecraftServer server;

	private CollectorRequests() {
	}

	public static void init() {
		RequestProvider.register(KIND, new CollectorRequests());
		ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> server = null);
	}

	/** The items not goods that a collector may want, with the wish of each, in a stable order. */
	private static List<Map.Entry<Wish, Item>> candidates() {
		Set<Identifier> goodsItems = new HashSet<>();
		for (GoodsDefinition def : GoodsCatalog.all().values()) {
			if (def.autoAdd().isEmpty()) goodsItems.add(def.item()); // the ancient coin and the relics are goods, but still wanted
		}
		List<Map.Entry<Wish, Item>> out = new ArrayList<>();
		for (Wish w : WISHES) {
			if (w.weight() <= 0) continue;
			for (Item item : w.items(goodsItems)) out.add(Map.entry(w, item));
		}
		return out;
	}

	/** The day number of the market clock {@code now} (AB-9's week counts these). */
	public static long week(long now) {
		return Math.floorDiv(AdventureService.day(now), WEEK_DAYS);
	}

	/** Days left of the week of {@code now} (1 to {@link #WEEK_DAYS}). */
	public static int daysLeft(long now) {
		return WEEK_DAYS - (int) Math.floorMod(AdventureService.day(now), WEEK_DAYS);
	}

	/**
	 * AB-9 (v1.42): the items the collectors want most this week, the same at every market of the server. Chosen from
	 * the week and the world seed (nothing is saved), by the weights of the wishes; empty when
	 * {@code adventure.collectorWeeklyItems} is 0 or the collector is off.
	 */
	public static List<Item> weekly(MinecraftServer server, long now) {
		TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
		if (!config.collector || config.collectorWeeklyItems <= 0 || server == null) return List.of();
		List<Map.Entry<Wish, Item>> pool = new ArrayList<>(candidates());
		java.util.Random random = new java.util.Random(week(now) * 0x9E3779B97F4A7C15L ^ server.overworld().getSeed() ^ 0xC011EC7L);
		List<Item> out = new ArrayList<>();
		while (out.size() < config.collectorWeeklyItems && !pool.isEmpty()) {
			// a wish by its weight, then one of its items (so that the many discs do not crowd out the coins)
			Map<Wish, List<Map.Entry<Wish, Item>>> byWish = new java.util.LinkedHashMap<>();
			for (Map.Entry<Wish, Item> e : pool) byWish.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e);
			int total = byWish.keySet().stream().mapToInt(Wish::weight).sum();
			int roll = random.nextInt(total);
			Wish wish = null;
			for (Wish w : byWish.keySet()) {
				if (roll < w.weight()) {
					wish = w;
					break;
				}
				roll -= w.weight();
			}
			List<Map.Entry<Wish, Item>> items = byWish.get(wish);
			Map.Entry<Wish, Item> pick = items.get(random.nextInt(items.size()));
			out.add(pick.getValue());
			pool.removeIf(e -> e.getValue() == pick.getValue());
		}
		return out;
	}

	@Override
	public double chance(TradeExpansionApi.MarketInfo market) {
		TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
		return config.collector ? config.collectorChance : 0;
	}

	@Override
	public Optional<Offer> create(TradeExpansionApi.MarketInfo market, RandomSource random) {
		List<Map.Entry<Wish, Item>> candidates = candidates();
		MinecraftServer s = server;
		List<Item> weekly = s == null ? List.of() : weekly(s, MarketClock.now(s.overworld()));
		Wish wish;
		Item item;
		if (!weekly.isEmpty() && random.nextDouble() < WEEKLY_SHARE) {
			// v1.42: one of the items wanted most this week
			item = weekly.get(random.nextInt(weekly.size()));
			Item chosen = item;
			wish = candidates.stream().filter(e -> e.getValue() == chosen).map(Map.Entry::getKey).findFirst().orElse(null);
			if (wish == null) return Optional.empty();
		} else {
			List<Wish> open = new ArrayList<>();
			int total = 0;
			for (Wish w : WISHES) {
				if (w.weight() <= 0 || candidates.stream().noneMatch(e -> e.getKey() == w)) continue;
				open.add(w);
				total += w.weight();
			}
			if (total <= 0) return Optional.empty();
			int roll = random.nextInt(total);
			int index = 0;
			while (roll >= open.get(index).weight()) {
				roll -= open.get(index).weight();
				index++;
			}
			Wish w = open.get(index);
			List<Item> list = candidates.stream().filter(e -> e.getKey() == w).map(Map.Entry::getValue).toList();
			wish = w;
			item = list.get(random.nextInt(list.size()));
		}
		int quantity = wish.min() + (wish.max() > wish.min() ? random.nextInt(wish.max() - wish.min() + 1) : 0);
		TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
		double value = wish.value() * quantity * config.collectorValue * (weekly.contains(item) ? config.collectorWeeklyMultiplier : 1.0);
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
		if (id.getNamespace().equals("minecraft") && path.endsWith("_banner_pattern")) {
			// v1.42: every banner pattern is called "Banner Pattern"; vanilla's description names the pattern
			return Component.translatable("quest.ak_trade_expansion.collector.banner_pattern",
					Component.translatableWithFallback("item.minecraft." + path + ".desc", path));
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
