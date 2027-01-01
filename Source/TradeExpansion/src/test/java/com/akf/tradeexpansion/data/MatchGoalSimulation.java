package com.akf.tradeexpansion.data;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodsSelector;
import com.akf.tradeexpansion.core.MarketLevel;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * What the guilds ask for in a match (design AF-5): the goal for each kind of village, market level and guild, over many
 * draws of the goods. Not a regular test: it runs only with the environment variable AK_SIM set, and writes
 * build/match-goals.txt. Plain markets: no buildings, villagers' work or shopping, frontier, work sites or neighbors.
 */
class MatchGoalSimulation {
	static final Path DATA = Path.of("src/main/resources/data/ak_trade_expansion");
	private static final int RUNS = 400;
	/** As CompanyMatches.MIN_GOODS. */
	private static final int MIN_GOODS = 3;

	@Test
	void goals() throws IOException {
		Assumptions.assumeTrue(System.getenv("AK_SIM") != null, "set AK_SIM to work out the goals");
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		GoodsCatalog.replace(decode("goods", GoodsDefinition.CODEC));
		GoodsGroups.replace(decode("goods_group", GoodsGroups.Group.CODEC));
		RivalGuilds.replace(decode("rival_guild", RivalGuilds.Guild.CODEC));
		Map<Identifier, MarketProfile> profiles = new TreeMap<>(decode("market_profile", MarketProfile.CODEC));
		TradeExpansionConfig config = TradeExpansionConfig.defaults();
		addConsumables(config);
		StringBuilder out = new StringBuilder("profile | level | guild | possible % | goods | goal p5 | median | p95 | fee (median goal)\n");
		Map<String, List<Long>> all = new TreeMap<>();
		for (Map.Entry<Identifier, MarketProfile> e : profiles.entrySet()) {
			if (e.getKey().getPath().equals("expedition_camp")) continue; // no branch there
			for (int level = 1; level <= 5; level++) {
				Map<Identifier, List<Long>> goals = new TreeMap<>();
				Map<Identifier, Integer> kinds = new HashMap<>();
				for (int run = 0; run < RUNS; run++) one(e.getValue(), level, new Random(run * 7919L + level), config, goals, kinds);
				for (Map.Entry<Identifier, List<Long>> g : goals.entrySet()) {
					List<Long> list = g.getValue();
					list.sort(Long::compare);
					long median = at(list, 0.5);
					out.append(String.format("%s | %d | %s | %d | %.1f | %d | %d | %d | %d%n", e.getKey().getPath(), level, g.getKey().getPath(),
							100 * list.size() / RUNS, kinds.get(g.getKey()) / (double) list.size(), at(list, 0.05), median, at(list, 0.95),
							CompanyMath.matchFee(config.company.matchFee, level, median)));
					all.computeIfAbsent(level + " | " + g.getKey().getPath(), k -> new ArrayList<>()).addAll(list);
				}
			}
		}
		out.append("\nall profiles alike: level | guild | matches | p5 | median | p95 | under 500c % | under 1000c %\n");
		for (Map.Entry<String, List<Long>> a : all.entrySet()) {
			List<Long> list = a.getValue();
			list.sort(Long::compare);
			out.append(String.format("%s | %d | %d | %d | %d | %.1f | %.1f%n", a.getKey(), list.size(), at(list, 0.05), at(list, 0.5), at(list, 0.95),
					share(list, 500), share(list, 1_000)));
		}
		Files.writeString(Path.of("build/match-goals.txt"), out.toString());
	}

	/** Names the items of the consumables tag in {@code config}. */
	static void addConsumables(TradeExpansionConfig config) throws IOException {
		// The tag of the consumables is not loaded here: name its items in the config instead.
		for (JsonElement e : JsonParser.parseString(Files.readString(DATA.resolve("tags/item/consumables.json"))).getAsJsonObject().getAsJsonArray("values")) {
			String item = e.isJsonObject() ? e.getAsJsonObject().get("id").getAsString() : e.getAsString();
			if (item.startsWith("#")) addTag(item, config.consumables.add);
			else config.consumables.add.add(item);
		}
	}

	/** One market: its goods as MarketFactory.populate draws them, then the goal of every guild that would challenge there. */
	private static void one(MarketProfile profile, int level, Random random, TradeExpansionConfig config, Map<Identifier, List<Long>> goals,
			Map<Identifier, Integer> kinds) {
		List<String> staples = config.market.staples;
		int target = MarketLevel.goodsCount(level, config.market.minGoods, config.market.maxGoods);
		Set<String> goods = new HashSet<>(GoodsSelector.select(profile.alwaysGoods(), profile.selectorPools(), level, target, random));
		goods.addAll(staples);
		goods.addAll(GoodsSelector.grow(goods, profile.selectorPools(), level, target + staples.size(), random));
		Map<Identifier, Long> sales = new TreeMap<>();
		for (String name : new java.util.TreeSet<>(goods)) {
			Identifier id = Identifier.parse(name);
			GoodsDefinition def = GoodsCatalog.get(id);
			if (!def.sell() || def.autoAdd().isPresent()) continue;
			double factor = 1 + (random.nextDouble() * 2 - 1) * config.price.jitter;
			GoodParams p = def.params(factor, multiplier(profile, id, def.item()), config);
			sales.put(id, CompanyMath.easySales(p, config.company.matchDays, config.recovery.restockMultiplier));
		}
		for (Map.Entry<Identifier, RivalGuilds.Guild> g : RivalGuilds.all().entrySet()) {
			List<Long> own = sales.entrySet().stream().filter(s -> g.getValue().dealsIn(s.getKey()) && !GoodsCatalog.get(s.getKey()).hardToGet())
					.map(Map.Entry::getValue).toList();
			List<Long> hard = sales.entrySet().stream().filter(s -> g.getValue().dealsIn(s.getKey()) && GoodsCatalog.get(s.getKey()).hardToGet())
					.map(Map.Entry::getValue).toList();
			if (own.isEmpty() || own.size() + hard.size() < MIN_GOODS) continue;
			goals.computeIfAbsent(g.getKey(), k -> new ArrayList<>())
					.add(CompanyMath.matchGoal(own, hard, level, g.getValue().strength(), config.company.matchDifficulty));
			kinds.merge(g.getKey(), own.size() + hard.size(), Integer::sum);
		}
	}

	/** The profile's price factor; the one tag its modifiers use (logs) is told by name, as tags are not loaded. */
	static double multiplier(MarketProfile profile, Identifier goods, Identifier item) {
		double m = profile.entryMultipliers().getOrDefault(goods, 1.0);
		for (MarketProfile.PriceModifier modifier : profile.priceModifiers()) {
			boolean matches = modifier.itemTag().isPresent()
					? item.getPath().endsWith("_log") || item.getPath().endsWith("_stem") : modifier.matches(goods, item);
			if (matches) m *= modifier.multiplier();
		}
		return m;
	}

	private static long at(List<Long> sorted, double q) {
		return sorted.get((int) Math.min(sorted.size() - 1, q * sorted.size()));
	}

	private static double share(List<Long> list, long under) {
		return 100.0 * list.stream().filter(g -> g < under).count() / list.size();
	}

	/** Adds the items of a vanilla item tag (read from the game jar). */
	static void addTag(String tag, java.util.Collection<String> items) throws IOException {
		Identifier id = Identifier.parse(tag.substring(1));
		try (java.io.InputStream in = MatchGoalSimulation.class.getClassLoader()
				.getResourceAsStream("data/" + id.getNamespace() + "/tags/item/" + id.getPath() + ".json")) {
			if (in == null) throw new IOException("no tag " + tag);
			for (JsonElement e : JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject()
					.getAsJsonArray("values")) {
				String item = e.isJsonObject() ? e.getAsJsonObject().get("id").getAsString() : e.getAsString();
				if (item.startsWith("#")) addTag(item, items);
				else items.add(item);
			}
		}
	}

	static <T> Map<Identifier, T> decode(String dir, Codec<T> codec) throws IOException {
		Map<Identifier, T> result = new HashMap<>();
		try (Stream<Path> files = Files.list(DATA.resolve("ak_trade_expansion").resolve(dir))) {
			for (Path file : files.toList()) {
				T value = codec.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(file))).getOrThrow(m -> new AssertionError(file + ": " + m));
				result.put(Identifier.fromNamespaceAndPath("ak_trade_expansion", file.getFileName().toString().replace(".json", "")), value);
			}
		}
		return result;
	}
}
