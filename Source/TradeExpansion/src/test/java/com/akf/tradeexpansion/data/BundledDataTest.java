package com.akf.tradeexpansion.data;

import com.akf.tradeexpansion.advancement.AdvancementEvents;
import com.akf.tradeexpansion.advancement.TradeEventTrigger;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.EventMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.development.FacilityKind;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Decodes every bundled goods / market_profile JSON with the real codecs (design D-2, goods-design.md). */
class BundledDataTest {
	private static final Path DATA = Path.of("src/main/resources/data/ak_trade_expansion/ak_trade_expansion");

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static <T> Map<String, T> decodeAll(String dir, Codec<T> codec) throws IOException {
		Map<String, T> result = new HashMap<>();
		try (Stream<Path> files = Files.list(DATA.resolve(dir))) {
			for (Path file : files.toList()) {
				JsonElement json = JsonParser.parseString(Files.readString(file));
				T value = codec.parse(JsonOps.INSTANCE, json).getOrThrow(msg -> new AssertionError(file + ": " + msg));
				result.put(file.getFileName().toString().replace(".json", ""), value);
			}
		}
		return result;
	}

	/**
	 * N-5 (v0.43): the ground tag, resolved through the vanilla tags of the game jar, takes grass and the usual natural
	 * ground but not dirt paths or ice. Every referenced vanilla tag must exist (a missing one would empty the whole tag).
	 */
	@Test
	void facilityGroundTag() throws IOException {
		java.util.Set<String> blocks = new java.util.HashSet<>();
		resolveTag(Files.readString(Path.of("src/main/resources/data/ak_trade_expansion/tags/block/facility_ground.json")), blocks);
		for (String id : List.of("grass_block", "podzol", "mycelium", "dirt", "coarse_dirt", "sand", "red_sand", "stone", "snow_block", "gravel", "netherrack", "end_stone")) {
			assertTrue(blocks.contains("minecraft:" + id), id);
		}
		for (String id : List.of("dirt_path", "ice", "packed_ice", "water", "farmland")) assertFalse(blocks.contains("minecraft:" + id), id);
	}

	private static void resolveTag(String json, java.util.Set<String> blocks) throws IOException {
		for (JsonElement value : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("values")) {
			String id = value.isJsonObject() ? value.getAsJsonObject().get("id").getAsString() : value.getAsString();
			if (!id.startsWith("#")) {
				blocks.add(id);
				continue;
			}
			net.minecraft.resources.Identifier tag = net.minecraft.resources.Identifier.parse(id.substring(1));
			String resource = "data/" + tag.getNamespace() + "/tags/block/" + tag.getPath() + ".json";
			try (java.io.InputStream in = BundledDataTest.class.getClassLoader().getResourceAsStream(resource)) {
				assertNotNull(in, "tag " + id + " does not exist");
				resolveTag(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8), blocks);
			}
		}
	}

	/**
	 * O-1 / O-2 (v0.46): every goods group lists existing goods, every good except the emerald coin (auto_add) is in a
	 * group, and every guild deals in existing groups; together the guilds cover every group.
	 */
	@Test
	void specialtiesDecode() throws IOException {
		// W-3: every specialty is a goods of the mod's own item, added to the overworld markets, stocked by known profiles.
		Map<String, GoodsDefinition> goods = decodeAll("goods", GoodsDefinition.CODEC);
		Map<String, Specialties> specialties = decodeAll("specialty", Specialties.CODEC);
		Map<String, MarketProfile> profiles = decodeAll("market_profile", MarketProfile.CODEC);
		Map<String, GoodsGroups.Group> groups = decodeAll("goods_group", GoodsGroups.Group.CODEC);
		assertEquals(12, specialties.size()); // v1.40: two of the Nether, two of the End
		java.util.Set<String> origins = new java.util.HashSet<>();
		java.util.Map<String, Integer> perDimension = new java.util.HashMap<>();
		for (Map.Entry<String, Specialties> e : specialties.entrySet()) {
			Specialties s = e.getValue();
			assertEquals(e.getKey(), s.goods().getPath());
			GoodsDefinition def = goods.get(s.goods().getPath());
			assertTrue(def != null, "unknown goods " + s.goods());
			assertEquals("ak_trade_expansion", def.item().getNamespace(), e.getKey());
			assertTrue(def.autoAdd().isPresent() && def.buy() && def.sell(), e.getKey());
			assertFalse(s.origins().isEmpty(), e.getKey());
			perDimension.merge(s.dimension().getPath(), 1, Integer::sum);
			for (net.minecraft.resources.Identifier p : s.origins()) {
				assertTrue(profiles.containsKey(p.getPath()), e.getKey() + ": unknown profile " + p);
				// v1.40: the Nether's and the End's two specialties share their dimension's profile
				if (s.dimension().getPath().equals("overworld")) assertTrue(origins.add(p.getPath()), "two specialties of one profile: " + p);
				else assertEquals("default_" + s.dimension().getPath(), p.getPath(), e.getKey());
			}
			assertTrue(groups.get("specialty").goods().contains(s.goods()), "not in the specialty group: " + e.getKey());
		}
		assertEquals(Map.of("overworld", 8, "the_nether", 2, "the_end", 2), perDimension);
	}

	@Test
	void goodsGroupsAndGuildsDecode() throws IOException {
		Map<String, GoodsDefinition> goods = decodeAll("goods", GoodsDefinition.CODEC);
		Map<String, GoodsGroups.Group> groups = decodeAll("goods_group", GoodsGroups.Group.CODEC);
		Map<String, RivalGuilds.Guild> guilds = decodeAll("rival_guild", RivalGuilds.Guild.CODEC);
		assertEquals(13, groups.size()); // W-3 (v1.09): the specialties, AB-13 (v1.41): the relics
		assertEquals(8, guilds.size()); // O-2 (v1.20): eight guilds
		java.util.Set<String> grouped = new java.util.HashSet<>();
		for (Map.Entry<String, GoodsGroups.Group> e : groups.entrySet()) {
			assertFalse(e.getValue().goods().isEmpty(), e.getKey());
			for (net.minecraft.resources.Identifier id : e.getValue().goods()) {
				assertEquals("ak_trade_expansion", id.getNamespace(), e.getKey() + ": " + id);
				assertTrue(goods.containsKey(id.getPath()), e.getKey() + ": unknown goods " + id);
				grouped.add(id.getPath());
			}
		}
		for (Map.Entry<String, GoodsDefinition> e : goods.entrySet()) {
			if (e.getValue().autoAdd().isEmpty()) assertTrue(grouped.contains(e.getKey()), "not in any group: " + e.getKey());
		}
		java.util.Set<String> covered = new java.util.HashSet<>();
		for (Map.Entry<String, RivalGuilds.Guild> e : guilds.entrySet()) {
			assertTrue(e.getValue().weight() > 0, e.getKey());
			for (net.minecraft.resources.Identifier id : e.getValue().groups()) {
				assertTrue(groups.containsKey(id.getPath()), e.getKey() + ": unknown group " + id);
				covered.add(id.getPath());
			}
		}
		// O-2 (v1.20): every group has a guild. The specialties (W-3) are auto_add goods, which no guild buys up, but the
		// flower guild lists them as its trade. AB-13 (v1.41): no guild deals in the relics, which only markets buy
		covered.add("relics");
		assertEquals(groups.keySet(), covered);
	}

	/**
	 * V-1: the bundled market events decode, their multipliers are on one side of 1, they move existing goods an
	 * event may move (single items, bought and sold, no auto_add), and each has its name, description and forecast in
	 * both language files. V-4: on the first day (1/3 strength) no event moves the price as far as the buy / sell gap.
	 * Y-4 (v1.24): each moves the shares of existing guilds, and the half left after the forecast is less than buying and
	 * selling the shares costs in fees (2% each way).
	 */
	@Test
	void marketEventsDecode() throws IOException {
		Map<String, GoodsDefinition> goods = decodeAll("goods", GoodsDefinition.CODEC);
		Map<String, GoodsGroups.Group> groups = decodeAll("goods_group", GoodsGroups.Group.CODEC);
		Map<String, MarketEvents.Definition> events = decodeAll("market_event", MarketEvents.Definition.CODEC);
		Map<String, RivalGuilds.Guild> guilds = decodeAll("rival_guild", RivalGuilds.Guild.CODEC);
		assertEquals(13, events.size()); // five of them only for the themes of AK Spare Earth (AB-23)
		Map<String, String> ja = lang("ja_jp"), en = lang("en_us");
		int up = 0;
		for (Map.Entry<String, MarketEvents.Definition> e : events.entrySet()) {
			MarketEvents.Definition def = e.getValue();
			assertTrue(def.valid(), e.getKey());
			// AB-23: the theme events never come up in the draw (weight 0) and leave the shares alone
			boolean theme = e.getKey().startsWith("theme_");
			assertEquals(theme, def.weight() == 0, e.getKey());
			if (def.raises()) up++;
			java.util.List<net.minecraft.resources.Identifier> moved = new java.util.ArrayList<>(def.goods());
			for (net.minecraft.resources.Identifier group : def.groups()) {
				assertTrue(groups.containsKey(group.getPath()), e.getKey() + ": unknown group " + group);
				moved.addAll(groups.get(group.getPath()).goods());
			}
			assertFalse(moved.isEmpty(), e.getKey());
			for (net.minecraft.resources.Identifier id : moved) {
				GoodsDefinition g = goods.get(id.getPath());
				assertNotNull(g, e.getKey() + ": unknown goods " + id);
				assertTrue(g.unit() == 1 && g.autoAdd().isEmpty() && g.buy() && g.sell(), e.getKey() + ": cannot move " + id);
			}
			double firstDay = EventMath.multiplier(def.maxMultiplier() > 1 ? def.maxMultiplier() : def.minMultiplier(), 1, 1,
					EventMath.ramp(0, 0));
			double gap = (1 + 0.4 / 2) / (1 - 0.4 / 2);
			assertTrue(firstDay < gap && 1 / firstDay < gap, e.getKey());
			assertEquals(theme, def.stocks().isEmpty(), e.getKey() + ": stocks");
			for (MarketEvents.StockEffect effect : def.stocks()) {
				assertTrue(guilds.containsKey(effect.guild().getPath()), e.getKey() + ": unknown guild " + effect.guild());
				assertTrue(effect.move() != 0 && Math.abs(effect.move()) / 2 < Math.log(1.02 / 0.98), e.getKey() + ": " + effect);
			}
			String key = "market_event.ak_trade_expansion." + e.getKey();
			for (String suffix : List.of("", ".desc", ".forecast")) {
				assertTrue(ja.containsKey(key + suffix), "ja_jp: " + key + suffix);
				assertTrue(en.containsKey(key + suffix), "en_us: " + key + suffix);
			}
		}
		assertTrue(up >= 3 && events.size() - up >= 3, "both directions");
		assertEquals(List.of(net.minecraft.resources.Identifier.parse("minecraft:the_nether")), events.get("fortress_collapse").dimensions());
	}

	private static Map<String, String> lang(String name) throws IOException {
		Map<String, String> map = new HashMap<>();
		JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/ak_trade_expansion/lang/" + name + ".json")))
				.getAsJsonObject().entrySet().forEach(e -> map.put(e.getKey(), e.getValue().getAsString()));
		return map;
	}

	/** N-11: every text the development tab shows for this mod's buildings is in the language files (a missing one shows its key). */
	@Test
	void facilityTextsExist() throws IOException {
		for (String name : List.of("ja_jp", "en_us")) {
			Map<String, String> lang = lang(name);
			for (FacilityKind kind : FacilityKind.builtIns()) {
				java.util.List<String> suffixes = new java.util.ArrayList<>(
						List.of("", ".effect", ".branch.a", ".branch.b", ".branch.a.desc", ".branch.b.desc"));
				for (int i = 0; i < kind.effects(); i++) suffixes.add(".effect." + i);
				for (String suffix : suffixes) {
					assertTrue(lang.containsKey(kind.translationKey() + suffix), name + ": " + kind.translationKey() + suffix);
				}
			}
		}
	}

	/** N-4 (v0.38, v0.50, v0.51, mint, v0.79): the twenty-five facilities, one per kind, each with its structure in every style it falls back to. */
	@Test
	void facilitiesDecode() throws IOException {
		Map<String, FacilityDefinition> facilities = decodeAll("facility", FacilityDefinition.CODEC);
		assertEquals(25, facilities.size());
		assertEquals(25, facilities.values().stream().map(FacilityDefinition::kind).distinct().count());
		assertEquals(25, FacilityKind.builtIns().size());
		assertEquals(6, facilities.get("harbor").landRows());
		assertEquals(-1, facilities.get("bank").landRows());
		for (Map.Entry<String, FacilityDefinition> e : facilities.entrySet()) {
			FacilityDefinition def = e.getValue();
			assertTrue(def.cost() > 0, e.getKey());
			assertFalse(def.wanted().isEmpty(), e.getKey());
			def.wanted().forEach(w -> assertTrue(w.item().isPresent() != w.tag().isPresent(), e.getKey() + ": item or tag"));
			assertTrue(Files.exists(Path.of("src/main/resources/data/ak_trade_expansion/structure/facility/plains/" + def.structure() + ".nbt")),
					e.getKey() + ": plains structure");
		}
		assertEquals(2500, facilities.get("warehouse").cost());
		// v1.15: the trading buildings want emeralds (a use for the emeralds villagers pay), as their fourth material.
		for (String kind : List.of("bank", "guild_hall", "market_hall", "mint", "appraiser", "wholesaler")) {
			List<FacilityDefinition.Wanted> wanted = facilities.get(kind).wanted();
			assertEquals(4, wanted.size(), kind);
			assertEquals(java.util.Optional.of(net.minecraft.resources.Identifier.parse("minecraft:emerald")), wanted.get(3).item(), kind);
		}
	}

	/** AC-5 (v1.52): the six work goals decode, want materials and coins, and list goods that exist. */
	@Test
	void workGoalsDecode() throws IOException {
		Map<String, WorkGoals.Definition> goals = decodeAll("work_goal", WorkGoals.Definition.CODEC);
		Map<String, GoodsDefinition> goods = decodeAll("goods", GoodsDefinition.CODEC);
		assertEquals(6, goals.size());
		for (Map.Entry<String, WorkGoals.Definition> e : goals.entrySet()) {
			WorkGoals.Definition def = e.getValue();
			assertTrue(def.coins() > 0, e.getKey());
			assertFalse(def.materials().isEmpty(), e.getKey());
			def.materials().forEach(w -> assertTrue(w.item().isPresent() != w.tag().isPresent(), e.getKey() + ": item or tag"));
			assertFalse(def.goods().isEmpty(), e.getKey());
			for (net.minecraft.resources.Identifier g : def.goods()) {
				assertEquals("ak_trade_expansion", g.getNamespace(), e.getKey() + ": " + g);
				assertTrue(goods.containsKey(g.getPath()), e.getKey() + ": unknown goods " + g);
			}
		}
	}

	/**
	 * N-5 (v0.39): every style has every building; each holds exactly one facility sign of its own kind, uses only blocks
	 * that exist, and the Nether / End inns have no beds (they explode there).
	 */
	@Test
	void facilityStructures() throws IOException {
		Map<String, FacilityDefinition> facilities = decodeAll("facility", FacilityDefinition.CODEC);
		Path root = Path.of("src/main/resources/data/ak_trade_expansion/structure/facility");
		List<String> styles = List.of("plains", "desert", "savanna", "snowy", "taiga", "nether", "end");
		for (String style : styles) {
			for (FacilityDefinition def : facilities.values()) {
				Path file = root.resolve(style).resolve(def.structure() + ".nbt");
				net.minecraft.nbt.CompoundTag tag = net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
				net.minecraft.nbt.ListTag palette = tag.getListOrEmpty("palette");
				int signs = 0;
				for (int i = 0; i < palette.size(); i++) {
					net.minecraft.nbt.CompoundTag entry = palette.getCompoundOrEmpty(i);
					String id = entry.getStringOr("id", ""); // 26.x block state keys (Name / Properties are the legacy ones)
					// The mod's own blocks are not registered by the bootstrap; the sign is the only one used.
					if (id.startsWith("ak_trade_expansion:")) assertEquals("ak_trade_expansion:facility_sign", id, file.toString());
					else {
						net.minecraft.resources.Identifier blockId = net.minecraft.resources.Identifier.parse(id);
						assertTrue(net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(blockId), file + ": " + id);
						// Unknown properties and values are dropped silently when the template is read: check them here.
						var definition = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(blockId).getStateDefinition();
						net.minecraft.nbt.CompoundTag properties = entry.getCompoundOrEmpty("properties");
						for (String key : properties.keySet()) {
							var property = definition.getProperty(key);
							assertNotNull(property, file + ": " + id + " has no property " + key);
							assertTrue(property.getValue(properties.getStringOr(key, "")).isPresent(), file + ": " + id + " " + key);
						}
					}
					if (id.equals("ak_trade_expansion:facility_sign")) {
						signs++;
						assertEquals(def.kind().getSerializedName(), entry.getCompoundOrEmpty("properties").getStringOr("kind", ""), file + ": sign kind");
					}
					if ((style.equals("nether") || style.equals("end")) && id.endsWith("_bed")) fail(file + ": bed in " + style);
				}
				assertEquals(1, signs, file + ": one facility sign");
			}
		}
	}

	/**
	 * N-5 (v1.66): the villagers around take the jobs of the blocks in the buildings. In every template (all looks, levels and
	 * directions) each job has at most one block, and the only barrel (fisherman) is the harbor's: barrels used as
	 * decoration once turned nearly every villager into a fisherman.
	 */
	@Test
	void facilityJobSites() throws IOException {
		Map<String, String> jobs = Map.ofEntries(Map.entry("barrel", "fisherman"), Map.entry("composter", "farmer"), Map.entry("blast_furnace", "armorer"),
				Map.entry("smoker", "butcher"), Map.entry("cartography_table", "cartographer"), Map.entry("brewing_stand", "cleric"),
				Map.entry("cauldron", "leatherworker"), Map.entry("water_cauldron", "leatherworker"), Map.entry("lava_cauldron", "leatherworker"),
				Map.entry("powder_snow_cauldron", "leatherworker"), Map.entry("fletching_table", "fletcher"), Map.entry("lectern", "librarian"),
				Map.entry("stonecutter", "mason"), Map.entry("loom", "shepherd"), Map.entry("smithing_table", "toolsmith"), Map.entry("grindstone", "weaponsmith"));
		List<Path> files;
		try (var walk = Files.walk(Path.of("src/main/resources/data/ak_trade_expansion/structure/facility"))) {
			files = walk.filter(p -> p.toString().endsWith(".nbt")).toList();
		}
		assertEquals(7 * 175, files.size());
		List<String> wrong = new java.util.ArrayList<>();
		for (Path file : files) {
			net.minecraft.nbt.CompoundTag tag = net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
			net.minecraft.nbt.ListTag palette = tag.getListOrEmpty("palette"), blocks = tag.getListOrEmpty("blocks");
			Map<String, Integer> count = new java.util.TreeMap<>();
			for (int i = 0; i < blocks.size(); i++) {
				String id = palette.getCompoundOrEmpty(blocks.getCompoundOrEmpty(i).getIntOr("state", -1)).getStringOr("id", "");
				String job = jobs.get(id.replace("minecraft:", ""));
				if (job != null) count.merge(job, 1, Integer::sum);
			}
			boolean harbor = file.getFileName().toString().startsWith("harbor");
			if (count.values().stream().anyMatch(n -> n > 1) || count.getOrDefault("fisherman", 0) != (harbor ? 1 : 0)) wrong.add(file + " " + count);
		}
		assertTrue(wrong.isEmpty(), "job site blocks: " + wrong);
	}

	/**
	 * N-5 (v1.98): players can walk through every door on the ground floor of the buildings: nothing solid stands in front
	 * of it or behind it (a stair in front of the door once kept everybody out of the stone buildings). The ladder of the
	 * watchtower begins right behind its door.
	 */
	@Test
	void facilityDoorsAreFree() throws IOException {
		List<Path> files;
		try (var walk = Files.walk(Path.of("src/main/resources/data/ak_trade_expansion/structure/facility"))) {
			files = walk.filter(p -> p.toString().endsWith(".nbt")).toList();
		}
		Map<String, int[]> steps = Map.of("north", new int[] {0, -1}, "south", new int[] {0, 1}, "east", new int[] {1, 0}, "west", new int[] {-1, 0});
		List<String> wrong = new java.util.ArrayList<>();
		int doors = 0;
		for (Path file : files) {
			net.minecraft.nbt.CompoundTag tag = net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
			net.minecraft.nbt.ListTag palette = tag.getListOrEmpty("palette"), blocks = tag.getListOrEmpty("blocks");
			Map<List<Integer>, net.minecraft.nbt.CompoundTag> grid = new java.util.HashMap<>();
			for (int i = 0; i < blocks.size(); i++) {
				net.minecraft.nbt.CompoundTag block = blocks.getCompoundOrEmpty(i);
				net.minecraft.nbt.ListTag pos = block.getListOrEmpty("pos");
				grid.put(List.of(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0)), palette.getCompoundOrEmpty(block.getIntOr("state", -1)));
			}
			for (var e : grid.entrySet()) {
				// the lower halves on the floor (y = 0 is the floor itself)
				net.minecraft.nbt.CompoundTag properties = e.getValue().getCompoundOrEmpty("properties");
				if (e.getKey().get(1) != 1 || !e.getValue().getStringOr("id", "").endsWith("_door") || !properties.getStringOr("half", "").equals("lower")) continue;
				doors++;
				int[] step = steps.get(properties.getStringOr("facing", ""));
				for (int side : new int[] {-1, 1}) for (int y = 1; y <= 2; y++) {
					net.minecraft.nbt.CompoundTag there = grid.get(List.of(e.getKey().get(0) + side * step[0], y, e.getKey().get(2) + side * step[1]));
					String id = there == null ? "minecraft:air" : there.getStringOr("id", "");
					if (!id.matches("minecraft:(air|ladder|\\w+_carpet|\\w+_wall_banner)")) wrong.add(file + " y=" + y + " " + id);
				}
			}
		}
		assertTrue(doors > 500, "doors found: " + doors);
		assertTrue(wrong.isEmpty(), "blocked doors: " + wrong);
	}

	/**
	 * B-6 / D-2: every bundled good gives valid params with the default settings at both ends of the price jitter; the
	 * round trip "sell, then buy straight back" never profits; a full market drains back to where it buys again.
	 */
	@Test
	void everyGoodHasSafeParams() throws IOException {
		TradeExpansionConfig config = TradeExpansionConfig.defaults();
		for (Map.Entry<String, GoodsDefinition> e : decodeAll("goods", GoodsDefinition.CODEC).entrySet()) {
			for (double factor : new double[] {0.85, 1.0, 1.15}) {
				GoodParams p = assertDoesNotThrow(() -> e.getValue().params(factor, 1.0, config), e.getKey());
				assertTrue(PriceModel.isExploitSafe(p), e.getKey());
				assertTrue(p.targetStock() <= p.maxStock() - 1, e.getKey() + ": T leaves no room below Scap");
				for (int n : new int[] {1, 8, 64}) {
					long earned = PriceModel.sumSell(p, 0, n);
					long spent = PriceModel.sumBuy(p, p.clampPressure(n), n);
					assertTrue(spent >= earned, e.getKey() + ": round trip of " + n + " profits");
				}
			}
		}
	}

	/** B-3: a consumable drains T × consumableMultiplier a day and recovers with its own half-life; others r / 2 and H. */
	@Test
	void consumablesUseTheirOwnRecovery() throws IOException {
		GoodsDefinition bread = decodeAll("goods", GoodsDefinition.CODEC).get("bread");
		TradeExpansionConfig config = TradeExpansionConfig.defaults();
		config.consumables.add.add(bread.item().toString()); // the item tag is not loaded in unit tests
		GoodParams food = bread.params(1.0, 1.0, config);
		assertEquals(food.targetStock() * config.recovery.consumableMultiplier, food.consumePerDay(), 1e-9);
		assertEquals(config.recovery.consumableHalfLifeDays, food.halfLifeDays(), 1e-9);

		config.consumables.add.clear();
		config.consumables.remove.add(bread.item().toString());
		GoodParams plain = bread.params(1.0, 1.0, config);
		assertEquals(plain.restockPerDay() / 2, plain.consumePerDay(), 1e-9);
		assertEquals(config.recovery.halfLifeDays, plain.halfLifeDays(), 1e-9);
	}

	/**
	 * B-3 (v0.63): the consumables tag lists existing items, and the goods it covers are cheap everyday goods (grade 1-2:
	 * food, fuel and light, basic blocks, crops and plants, flowers, arrows). Premium goods and mob materials stay out.
	 */
	@Test
	void consumablesTagFollowsTheRule() throws IOException {
		java.util.Set<String> items = new java.util.HashSet<>();
		resolveItemTag(Files.readString(Path.of("src/main/resources/data/ak_trade_expansion/tags/item/consumables.json")), items);
		for (String id : items) {
			assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.Identifier.parse(id)), id + " is not an item");
		}
		for (Map.Entry<String, GoodsDefinition> e : decodeAll("goods", GoodsDefinition.CODEC).entrySet()) {
			if (items.contains(e.getValue().item().toString())) {
				assertTrue(e.getValue().grade() <= 2, e.getKey() + " is a consumable of grade " + e.getValue().grade());
			}
		}
		for (String id : List.of("wheat", "bread", "oak_log", "poplar_log", "crimson_stem", "torch", "coal", "cobblestone", "gravel", "sandstone",
				"clay_ball", "ice", "basalt", "blackstone", "soul_sand", "end_stone", "cactus", "lily_pad", "nether_wart", "dandelion", "arrow")) {
			assertTrue(items.contains("minecraft:" + id), id + " should be a consumable");
		}
		for (String id : List.of("golden_carrot", "golden_apple", "rotten_flesh", "torchflower", "pitcher_plant", "wither_rose", "packed_ice",
				"string", "bone", "leather", "iron_ingot")) {
			assertFalse(items.contains("minecraft:" + id), id + " should not be a consumable");
		}
	}

	private static void resolveItemTag(String json, java.util.Set<String> items) throws IOException {
		for (JsonElement value : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("values")) {
			String id = value.isJsonObject() ? value.getAsJsonObject().get("id").getAsString() : value.getAsString();
			if (!id.startsWith("#")) {
				items.add(id);
				continue;
			}
			net.minecraft.resources.Identifier tag = net.minecraft.resources.Identifier.parse(id.substring(1));
			String resource = "data/" + tag.getNamespace() + "/tags/item/" + tag.getPath() + ".json";
			try (java.io.InputStream in = BundledDataTest.class.getClassLoader().getResourceAsStream(resource)) {
				assertNotNull(in, "tag " + id + " does not exist");
				resolveItemTag(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8), items);
			}
		}
	}

	/**
	 * Both language files have the same keys. A few descriptions are left empty on purpose (the later entries of a list
	 * setting share the first one's text); a text empty in only one of the files is a missing translation.
	 */
	@Test
	void languageFilesHaveTheSameKeys() throws IOException {
		Path lang = Path.of("src/main/resources/assets/ak_trade_expansion/lang");
		com.google.gson.JsonObject ja = JsonParser.parseString(Files.readString(lang.resolve("ja_jp.json"))).getAsJsonObject();
		com.google.gson.JsonObject en = JsonParser.parseString(Files.readString(lang.resolve("en_us.json"))).getAsJsonObject();
		Set<String> onlyJa = new java.util.TreeSet<>(ja.keySet());
		onlyJa.removeAll(en.keySet());
		Set<String> onlyEn = new java.util.TreeSet<>(en.keySet());
		onlyEn.removeAll(ja.keySet());
		assertEquals(Set.of(), onlyJa, "only in ja_jp.json");
		assertEquals(Set.of(), onlyEn, "only in en_us.json");
		for (String key : ja.keySet()) {
			assertEquals(ja.get(key).getAsString().isBlank(), en.get(key).getAsString().isBlank(), "empty in only one file: " + key);
		}
	}

	/**
	 * AB-13 (v1.41): every relic is a sell-only goods of a vanilla item (v1.45: or an antique, AB-15) with auto_add conditions (so the collector, the
	 * museum and the relic requests still want it), in no market profile, and the item tag lists the same items.
	 */
	@Test
	void relicsDecode() throws IOException {
		Map<String, GoodsDefinition> goods = decodeAll("goods", GoodsDefinition.CODEC);
		Map<String, GoodsGroups.Group> groups = decodeAll("goods_group", GoodsGroups.Group.CODEC);
		Map<String, MarketProfile> profiles = decodeAll("market_profile", MarketProfile.CODEC);
		java.util.List<net.minecraft.resources.Identifier> relics = groups.get("relics").goods();
		assertEquals(84, relics.size()); // v1.45: the 4 antiques of AB-15 too, v1.65: 8 more (AB-21)
		java.util.Set<String> items = new java.util.HashSet<>();
		for (net.minecraft.resources.Identifier id : relics) {
			GoodsDefinition def = goods.get(id.getPath());
			assertNotNull(def, id.toString());
			// vanilla items, and the antiques of this mod (AB-15)
			assertTrue(def.item().getNamespace().equals("minecraft") || def.item().getPath().startsWith("antique_"), id.toString());
			assertFalse(def.buy(), id.toString());
			assertTrue(def.sell(), id.toString());
			assertTrue(def.autoAdd().isPresent() && !def.autoAdd().get().isEmpty(), id.toString());
			assertEquals(1, def.unit(), id.toString());
			assertTrue(items.add(def.item().toString()), "two relics of " + def.item());
			for (Map.Entry<String, MarketProfile> p : profiles.entrySet()) {
				assertFalse(p.getValue().always().contains(id), p.getKey() + " always lists " + id);
				for (MarketProfile.Pool pool : p.getValue().pools()) {
					for (MarketProfile.Entry entry : pool.entries()) assertNotEquals(id, entry.goods(), p.getKey() + " lists " + id);
				}
			}
			assertEquals(java.util.List.of(GoodsGroups.RELICS), groupsOf(groups, id), id + " is in other groups");
		}
		com.google.gson.JsonObject tag;
		try (java.io.Reader r = Files.newBufferedReader(Path.of("src/main/resources/data/ak_trade_expansion/tags/item/relics.json"))) {
			tag = com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
		}
		java.util.Set<String> tagged = new java.util.HashSet<>();
		tag.getAsJsonArray("values").forEach(v -> tagged.add(v.getAsString()));
		assertEquals(items, tagged);
	}

	private static java.util.List<net.minecraft.resources.Identifier> groupsOf(Map<String, GoodsGroups.Group> groups, net.minecraft.resources.Identifier goods) {
		java.util.List<net.minecraft.resources.Identifier> out = new java.util.ArrayList<>();
		groups.forEach((name, g) -> {
			if (g.goods().contains(goods)) out.add(net.minecraft.resources.Identifier.fromNamespaceAndPath("ak_trade_expansion", name));
		});
		return out;
	}

	@Test
	void goodsDecode() throws IOException {
		Map<String, GoodsDefinition> goods = decodeAll("goods", GoodsDefinition.CODEC);
		assertEquals(249, goods.size()); // v1.79: the icicle, AB-22 (v1.71): the expedition permit, AD (v1.54): the settlement permit, W-3 (v1.09): 8 specialties, AB-9 (v1.37): the ancient coin, v1.40: 4 of the Nether / End, AB-13 (v1.41): 72 relics, AB-15 (v1.45): 4 antiques, AB-21 (v1.65): 8 more
		GoodsDefinition emerald = goods.get("emerald_coin");
		assertEquals(10, emerald.unit());
		assertFalse(emerald.buy());
		assertTrue(emerald.autoAdd().isPresent());
		assertTrue(emerald.autoAdd().orElseThrow().isEmpty()); // v0.30: every market
		assertEquals(24, goods.get("diamond_sword").maxStock().orElseThrow());
		assertFalse(goods.get("rotten_flesh").buy());
		// D-5 (v0.57): grade, 1 when omitted
		assertEquals(1, goods.get("bread").grade());
		assertEquals(5, goods.get("diamond_sword").grade());
		// K (v2.08): shortage_weight, 1 when omitted; both fields survive a round trip
		assertEquals(1.0, goods.get("bread").shortageWeight());
		GoodsDefinition rare = GoodsDefinition.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(
				"{\"item\": \"minecraft:poppy\", \"base_price\": 6, \"grade\": 3, \"shortage_weight\": 0.25, \"hard_to_get\": true}")).getOrThrow();
		assertEquals(0.25, rare.shortageWeight());
		assertTrue(rare.hardToGet()); // AF-5 (v2.37)
		assertEquals(java.util.Set.of("phantom_membrane", "nautilus_shell", "breeze_rod"), goods.entrySet().stream()
				.filter(e -> e.getValue().hardToGet()).map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet()));
		assertEquals(rare, GoodsDefinition.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
				GoodsDefinition.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, rare).getOrThrow()).getOrThrow());
		assertEquals(3, rare.grade());
		assertEquals(5, goods.get("elytra").grade());
		assertEquals(4, goods.get("diamond").grade());
		for (Map.Entry<String, GoodsDefinition> e : goods.entrySet()) {
			if (e.getValue().basePrice() >= 500) assertTrue(e.getValue().grade() >= 3, "grade of " + e.getKey());
		}
		// AC-1 (v1.48): every good the professions bring in exists
		com.akf.tradeexpansion.core.VillageWorkMath.GOODS.forEach((profession, list) -> list.forEach(id ->
				assertTrue(goods.containsKey(id), profession + " brings in an unknown good " + id)));
	}

	/** E-5 (v0.30): with the default settings the emerald coin always sells at 4c per 10 and the market never stops buying. */
	@Test
	void emeraldCoinFixedAndUnlimited() throws IOException {
		GoodsDefinition emerald = decodeAll("goods", GoodsDefinition.CODEC).get("emerald_coin");
		TradeExpansionConfig config = TradeExpansionConfig.defaults();
		GoodParams p = emerald.params(1.15, 1.0, config); // the price factor is ignored
		assertEquals(4, PriceModel.sellPrice(p, 0));
		assertEquals(4 * 1000, PriceModel.sumSell(p, 0, 1000));
		assertEquals(4, PriceModel.sellPrice(p, 100_000));
		assertTrue(PriceModel.sellCapacity(p, new GoodState(1, 0, 1_000_000, 0)) > 1_000_000);
		// Off: the old behaviour (moving price, stock cap 64).
		config.currency.emeraldCoinFixedPrice = false;
		GoodParams old = emerald.params(1.0, 1.0, config);
		assertEquals(64, old.maxStock());
		assertTrue(PriceModel.sellPrice(old, 200) < 4);
	}

	@Test
	void profilesDecodeAndReferenceKnownGoods() throws IOException {
		Map<String, GoodsDefinition> goods = decodeAll("goods", GoodsDefinition.CODEC);
		Map<String, MarketProfile> profiles = decodeAll("market_profile", MarketProfile.CODEC);
		assertEquals(14, profiles.size());
		profiles.forEach((name, p) -> {
			Stream.concat(p.always().stream(), p.pools().stream().flatMap(pool -> pool.entries().stream()).map(MarketProfile.Entry::goods))
					.forEach(id -> assertTrue(goods.containsKey(id.getPath()), name + ": unknown goods " + id));
			long distinct = p.pools().stream().flatMap(pool -> pool.entries().stream()).map(MarketProfile.Entry::goods).distinct().count()
					+ p.always().stream().filter(a -> p.pools().stream().flatMap(pool -> pool.entries().stream()).noneMatch(e -> e.goods().equals(a))).count();
			assertTrue(distinct >= 20, name + " has only " + distinct + " candidates");
		});
		assertEquals(List.of(), profiles.get("default_overworld").conditions());
		assertEquals(10, profiles.get("plains_village").priority());
		// AB-24: a camp always deals in the same goods, and no other market gets its profile
		MarketProfile camp = profiles.get("expedition_camp");
		assertEquals(List.of(), camp.pools());
		assertEquals(1, camp.conditions().size());
		assertTrue(profiles.entrySet().stream().allMatch(e -> e.getValue() == camp || e.getValue().priority() < camp.priority()));
	}

	/**
	 * R: the bundled advancements form one tree under "root"; criteria use existing vanilla triggers or trade_event with a
	 * known event name (decoded with the real codec); icons and the items in conditions exist; both language files have
	 * every title and description. (Mod items and the trigger cannot be registered here, so the whole Advancement codec
	 * is not run.)
	 */
	@Test
	void advancements() throws IOException {
		Path dir = Path.of("src/main/resources/data/ak_trade_expansion/advancement");
		Path assets = Path.of("src/main/resources/assets/ak_trade_expansion");
		Map<String, com.google.gson.JsonObject> all = new HashMap<>();
		try (Stream<Path> files = Files.list(dir)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".json")).toList()) {
				all.put(file.getFileName().toString().replace(".json", ""), JsonParser.parseString(Files.readString(file)).getAsJsonObject());
			}
		}
		assertTrue(all.size() >= 25, "advancements: " + all.size());
		List<com.google.gson.JsonObject> langs = List.of(
				JsonParser.parseString(Files.readString(assets.resolve("lang/ja_jp.json"))).getAsJsonObject(),
				JsonParser.parseString(Files.readString(assets.resolve("lang/en_us.json"))).getAsJsonObject());
		java.util.function.Consumer<String> itemExists = id -> {
			net.minecraft.resources.Identifier item = net.minecraft.resources.Identifier.parse(id);
			if (item.getNamespace().equals("ak_trade_expansion")) {
				assertTrue(Files.exists(assets.resolve("items/" + item.getPath() + ".json")), "unknown item " + id);
			} else {
				assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(item), "unknown item " + id);
			}
		};
		Set<String> events = new java.util.HashSet<>();
		all.forEach((name, json) -> {
			if (name.equals("root")) {
				assertFalse(json.has("parent"), "root has a parent");
			} else {
				String parent = json.get("parent").getAsString();
				assertTrue(parent.startsWith("ak_trade_expansion:") && all.containsKey(parent.substring("ak_trade_expansion:".length())),
						name + ": unknown parent " + parent);
			}
			com.google.gson.JsonObject display = json.getAsJsonObject("display");
			itemExists.accept(display.getAsJsonObject("icon").get("id").getAsString());
			for (String part : List.of("title", "description")) {
				String key = display.getAsJsonObject(part).get("translate").getAsString();
				assertEquals("advancements.ak_trade_expansion." + name + "." + part, key);
				langs.forEach(lang -> assertTrue(lang.has(key), "missing translation " + key));
			}
			for (Map.Entry<String, JsonElement> c : json.getAsJsonObject("criteria").entrySet()) {
				com.google.gson.JsonObject criterion = c.getValue().getAsJsonObject();
				String trigger = criterion.get("trigger").getAsString();
				if (trigger.equals("ak_trade_expansion:trade_event")) {
					TradeEventTrigger.Instance instance = TradeEventTrigger.Instance.CODEC
							.parse(JsonOps.INSTANCE, criterion.get("conditions")).getOrThrow(msg -> new AssertionError(name + ": " + msg));
					assertTrue(AdvancementEvents.ALL.contains(instance.event()), name + ": unknown event " + instance.event());
					events.add(instance.event());
				} else {
					assertTrue(net.minecraft.core.registries.BuiltInRegistries.TRIGGER_TYPES.containsKey(net.minecraft.resources.Identifier.parse(trigger)),
							name + ": unknown trigger " + trigger);
					if (trigger.equals("minecraft:inventory_changed")) {
						for (JsonElement predicate : criterion.getAsJsonObject("conditions").getAsJsonArray("items")) {
							JsonElement items = predicate.getAsJsonObject().get("items");
							(items.isJsonArray() ? items.getAsJsonArray().asList() : List.of(items)).forEach(i -> itemExists.accept(i.getAsString()));
						}
					}
				}
			}
		});
		// Every event the server reports is used by some advancement.
		assertEquals(AdvancementEvents.ALL, events);
	}

	/**
	 * Every bundled recipe has a recipe-book unlock advancement (advancement/recipes/misc/<recipe>.json) that rewards
	 * exactly that recipe, unlocks it by holding an existing item, and has the same load conditions as the recipe.
	 */
	@Test
	void recipeUnlockAdvancements() throws IOException {
		Path recipes = Path.of("src/main/resources/data/ak_trade_expansion/recipe");
		Path unlocks = Path.of("src/main/resources/data/ak_trade_expansion/advancement/recipes/misc");
		Path assets = Path.of("src/main/resources/assets/ak_trade_expansion");
		List<Path> recipeFiles;
		try (Stream<Path> files = Files.list(recipes)) {
			recipeFiles = files.filter(f -> f.toString().endsWith(".json")).toList();
		}
		try (Stream<Path> files = Files.list(unlocks)) {
			assertEquals(recipeFiles.size(), files.count(), "unlock advancements without a recipe");
		}
		for (Path recipeFile : recipeFiles) {
			String name = recipeFile.getFileName().toString().replace(".json", "");
			Path file = unlocks.resolve(name + ".json");
			assertTrue(Files.exists(file), "no unlock advancement for recipe " + name);
			com.google.gson.JsonObject recipe = JsonParser.parseString(Files.readString(recipeFile)).getAsJsonObject();
			com.google.gson.JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
			assertEquals(recipe.get("fabric:load_conditions"), json.get("fabric:load_conditions"), name + ": load conditions");
			assertEquals("minecraft:recipes/root", json.get("parent").getAsString());
			assertEquals("ak_trade_expansion:" + name, json.getAsJsonObject("rewards").getAsJsonArray("recipes").get(0).getAsString());
			com.google.gson.JsonObject criteria = json.getAsJsonObject("criteria");
			assertEquals("ak_trade_expansion:" + name, criteria.getAsJsonObject("has_the_recipe").getAsJsonObject("conditions").get("recipes").getAsString());
			List<String> requirement = json.getAsJsonArray("requirements").get(0).getAsJsonArray().asList().stream().map(JsonElement::getAsString).toList();
			assertEquals(new java.util.HashSet<>(criteria.keySet()), new java.util.HashSet<>(requirement), name + ": requirements");
			assertTrue(criteria.size() >= 2, name + ": no item condition");
			for (Map.Entry<String, JsonElement> c : criteria.entrySet()) {
				if (c.getKey().equals("has_the_recipe")) continue;
				com.google.gson.JsonObject criterion = c.getValue().getAsJsonObject();
				assertEquals("minecraft:inventory_changed", criterion.get("trigger").getAsString());
				for (JsonElement predicate : criterion.getAsJsonObject("conditions").getAsJsonArray("items")) {
					net.minecraft.resources.Identifier item = net.minecraft.resources.Identifier.parse(predicate.getAsJsonObject().get("items").getAsString());
					assertTrue(item.getNamespace().equals("ak_trade_expansion")
							? Files.exists(assets.resolve("items/" + item.getPath() + ".json"))
							: net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(item), name + ": unknown item " + item);
				}
			}
		}
	}

	/**
	 * goods-design 1-1 / appendix A (v0.12): crafting. A recipe from one kind of material (with sticks for tools) must not
	 * pay: product B &lt; materials × 1.109. A recipe combining several goods pays for the work: product B is at least
	 * materials × 1.15, but below materials × 1.5 in every profile, so that buying the materials and selling the product
	 * at the same market never pays without the jitter. Profiles are checked for recipes whose product and goods
	 * materials can all be in one of their markets.
	 */
	@Test
	void craftingPrices() throws IOException {
		Map<String, GoodsDefinition> goods = decodeAll("goods", GoodsDefinition.CODEC);
		Map<String, MarketProfile> profiles = decodeAll("market_profile", MarketProfile.CODEC);
		// product, items made, materials ("goods:count", or "=c" for a fixed value: stick 1c, planks 2c)
		List<List<String>> single = List.of(
				List.of("bread", "1", "wheat:3"), List.of("sandstone", "1", "sand:4"), List.of("glass", "1", "sand:1"),
				List.of("gold_ingot", "1", "gold_nugget:9"), List.of("gold_nugget", "9", "gold_ingot:1"), List.of("white_wool", "1", "string:4"),
				List.of("packed_ice", "1", "ice:9"), List.of("leather", "1", "rabbit_hide:4"), List.of("magma_block", "1", "magma_cream:4"),
				List.of("bucket", "1", "iron_ingot:3"), List.of("shears", "1", "iron_ingot:2"),
				List.of("iron_helmet", "1", "iron_ingot:5"), List.of("iron_chestplate", "1", "iron_ingot:8"),
				List.of("iron_leggings", "1", "iron_ingot:7"), List.of("iron_boots", "1", "iron_ingot:4"),
				List.of("iron_sword", "1", "iron_ingot:2", "=1"), List.of("iron_pickaxe", "1", "iron_ingot:3", "=2"),
				List.of("iron_axe", "1", "iron_ingot:3", "=2"), List.of("iron_shovel", "1", "iron_ingot:1", "=2"),
				List.of("diamond_helmet", "1", "diamond:5"), List.of("diamond_chestplate", "1", "diamond:8"),
				List.of("diamond_leggings", "1", "diamond:7"), List.of("diamond_boots", "1", "diamond:4"),
				List.of("diamond_sword", "1", "diamond:2", "=1"), List.of("diamond_pickaxe", "1", "diamond:3", "=2"),
				List.of("diamond_axe", "1", "diamond:3", "=2"), List.of("diamond_shovel", "1", "diamond:1", "=2"),
				List.of("diamond_hoe", "1", "diamond:2", "=2"));
		List<List<String>> combined = List.of(
				List.of("pumpkin_pie", "1", "pumpkin:1", "sugar_cane:1", "egg:1"), List.of("golden_carrot", "1", "carrot:1", "gold_nugget:8"),
				List.of("golden_apple", "1", "apple:1", "gold_ingot:8"), List.of("torch", "4", "coal:1", "=1"),
				List.of("arrow", "4", "flint:1", "feather:1", "=1"), List.of("bow", "1", "string:3", "=3"),
				List.of("shield", "1", "iron_ingot:1", "=12"), List.of("white_bed", "1", "white_wool:3", "=6"),
				List.of("ender_eye", "1", "ender_pearl:1", "blaze_rod:0.5"), List.of("magma_cream", "1", "slime_ball:1", "blaze_rod:0.5"),
				List.of("saddle", "1", "leather:3", "iron_ingot:1"), List.of("book", "1", "sugar_cane:3", "leather:1"),
				List.of("end_rod", "4", "blaze_rod:1", "chorus_fruit:1"));
		Map<String, MarketProfile> withBase = new java.util.TreeMap<>(profiles);
		withBase.put("(none)", null);
		for (Map.Entry<String, MarketProfile> profile : withBase.entrySet()) {
			for (List<String> recipe : single) {
				if (!dealsInAll(profile.getValue(), recipe)) continue;
				double[] r = craftRatio(goods, profile.getValue(), recipe);
				assertTrue(r[0] < r[1] * 1.109, profile.getKey() + ": " + recipe + " pays (" + r[0] + " vs materials " + r[1] + ")");
			}
			for (List<String> recipe : combined) {
				if (!dealsInAll(profile.getValue(), recipe)) continue;
				double[] r = craftRatio(goods, profile.getValue(), recipe);
				assertTrue(r[0] < r[1] * 1.5, profile.getKey() + ": " + recipe + " pays even without the jitter (" + r[0] + " vs " + r[1] + ")");
				if (profile.getValue() == null) {
					assertTrue(r[0] >= r[1] * 1.15, recipe + " does not pay for the work (" + r[0] + " vs materials " + r[1] + ")");
				}
			}
		}
	}

	/** The profile's markets may deal in the product and every goods material of the recipe ({@code null}: always). */
	private static boolean dealsInAll(MarketProfile profile, List<String> recipe) {
		if (profile == null) return true;
		Set<String> ids = new java.util.HashSet<>();
		profile.always().forEach(id -> ids.add(id.getPath()));
		profile.pools().forEach(pool -> pool.entries().forEach(e -> ids.add(e.goods().getPath())));
		if (!ids.contains(recipe.get(0))) return false;
		for (String m : recipe.subList(2, recipe.size())) {
			if (!m.startsWith("=") && !ids.contains(m.split(":")[0])) return false;
		}
		return true;
	}

	/** {product B × items made, materials B} of a recipe at a profile ({@code null} = base prices). */
	private static double[] craftRatio(Map<String, GoodsDefinition> goods, MarketProfile profile, List<String> recipe) {
		double product = price(goods, profile, recipe.get(0)) * Double.parseDouble(recipe.get(1));
		double materials = 0;
		for (String m : recipe.subList(2, recipe.size())) {
			if (m.startsWith("=")) {
				materials += Double.parseDouble(m.substring(1));
			} else {
				String[] parts = m.split(":");
				materials += price(goods, profile, parts[0]) * Double.parseDouble(parts[1]);
			}
		}
		return new double[] {product, materials};
	}

	private static double price(Map<String, GoodsDefinition> goods, MarketProfile profile, String id) {
		GoodsDefinition def = goods.get(id);
		assertNotNull(def, "unknown goods " + id);
		double m = profile == null ? 1.0 : profile.multiplier(net.minecraft.resources.Identifier.fromNamespaceAndPath("ak_trade_expansion", id), def.item());
		return def.basePrice() * m;
	}
}
