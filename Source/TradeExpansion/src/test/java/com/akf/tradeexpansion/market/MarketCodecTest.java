package com.akf.tradeexpansion.market;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.quest.Request;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Saved form of the markets (design F-1, {@code ak_trade_expansion:markets}): round trip, snake_case names, and saves of
 * older versions that lack the fields added later.
 */
class MarketCodecTest {
	private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000002");
	private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000003");
	private static final Identifier BREAD = Identifier.parse("ak_trade_expansion:bread");
	private static final Identifier IRON = Identifier.parse("ak_trade_expansion:iron_ingot");

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static Market roundTrip(Market market) {
		JsonElement json = Market.CODEC.encodeStart(JsonOps.INSTANCE, market).getOrThrow();
		return Market.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	@Test
	void roundTripKeepsEveryField() {
		Market m = new Market(5, Level.NETHER, new BlockPos(10, 64, -20), MarketOrigin.CRAFTED, 1000);
		m.setProfileId(Identifier.parse("ak_trade_expansion:plains_village"));
		m.setLevel(3);
		m.setMeasuredLevel(2);
		m.stalls().add(new BlockPos(11, 64, -20));
		m.addGood(BREAD, new GoodState(1.1, -3.5, 12.25, 900, List.of(1.0, 2.0), 7));
		m.addGood(IRON, new GoodState(0.9, 4, 3, 950));
		m.requests().add(new Request(3, BREAD, 16, 400, 50_000, 2).accept(PLAYER));
		m.requests().add(new Request(4, IRON, 8, 300, 60_000, 1, List.of(), Optional.of(new Request.Transport(9, 120))));
		m.requests().add(new Request(5, IRON, 20, 900, 70_000, 2, List.of(), Optional.empty(), Optional.empty(),
				Optional.of(Identifier.parse("ak_trade_expansion:mine_accident")))); // V-6
		m.shortages().put(IRON, 1.6);
		m.setShortagePeriod(4);
		m.setName("麦の里");
		m.setNamer(PLAYER);
		m.specials().add(IRON);
		m.bonusSpecials().add(IRON);
		m.setSpecialDay(12);
		m.setStanding(new Market.Standing(PLAYER, 123.5, 800));
		m.setDevelopment(456, 700);
		m.contributors().put(PLAYER, new Market.Contributor(PLAYER, "Alex", 456));
		m.markers().add(new BlockPos(20, 64, -20));
		m.setRivalDay(6);
		m.trends().put(Identifier.parse("ak_trade_expansion:food"), 1.2);
		m.setTrendPeriod(2);
		m.addReroll();
		m.addReroll();
		m.eventMultipliers().put(BREAD, 0.75);
		// AB (v1.35): an adventure request, the finder of the village and a feat
		Identifier outpost = Identifier.parse("minecraft:pillager_outpost");
		m.requests().add(Request.adventure(6, outpost, 5, 500, 80_000, 2,
				new Request.Adventure(Request.Adventure.Kind.BOUNTY, new BlockPos(300, 70, -40)).addKill(PLAYER).addKill(PLAYER).markDone(PLAYER))
				.accept(PLAYER));
		m.setDiscovery(new Market.Discovery(PLAYER, "Alex", 3));
		m.feats().add(new Feat(Feat.Kind.BOUNTY, "Alex", 4, Optional.of(outpost)));
		m.setLastRelief(88_000); // AB-7 (v1.89)
		// AB-7 (v1.36): a relief request two players delivered to
		m.requests().add(Request.relief(7, BREAD, 50, 1800, 90_000).withRelief(Request.Relief.EMPTY.add(PLAYER, "Alex", 10)
				.add(OTHER, "Steve", 4).add(PLAYER, "Alex", 2)));
		// AB-10 (v1.38): a relic request
		Identifier mansion = Identifier.parse("minecraft:mansion");
		Identifier vex = Identifier.parse("minecraft:vex_armor_trim_smithing_template");
		m.requests().add(Request.adventure(8, mansion, 1, 900, 95_000, 2, Request.Adventure.relic(new BlockPos(-900, 70, 40), vex)).accept(PLAYER));
		// AB-17 (v1.58): an escort accepted, its trader out and one ambush done; and the news of an escort
		Request.Adventure escort = Request.Adventure.escort(new BlockPos(400, 64, 10), 12);
		escort = escort.withEscort(new Request.Adventure.Escort(12, Optional.of(OTHER), 1));
		m.requests().add(Request.adventure(9, Identifier.parse("minecraft:wandering_trader"), 1, 350, 96_000, 1, escort).accept(PLAYER));
		m.feats().add(new Feat(Feat.Kind.ESCORT, "Alex", 5, Optional.empty()));
		m.feats().add(new Feat(Feat.Kind.SURVEY, "Alex", 6, Optional.of(Identifier.parse("minecraft:the_nether")), 120)); // AB-20 (v1.69)
		// AB-22 (v1.71): an expedition to a resource world and the news of a find there
		Identifier resource = Identifier.parse("ak_spare_earth:resource");
		m.requests().add(Request.adventure(10, outpost, 1, 500, 97_000, 2, Request.Adventure.expedition(new BlockPos(10, 64, -20), resource)
				.markDone(PLAYER)).accept(PLAYER));
		m.feats().add(new Feat(Feat.Kind.EXPEDITION, "Alex", 6, Optional.of(outpost), 3));
		// AE (v1.59): a lot up for auction with a player's bid
		m.setAuction(AuctionLot.open("minecraft:elytra", 6000, 10, 13, 3000, Identifier.parse("ak_trade_expansion:north_wind"), 4000)
				.withPlayerBid(PLAYER, "Steve", 3300));

		Market back = roundTrip(m);
		assertEquals(5, back.id());
		assertEquals(Level.NETHER, back.dimension());
		assertEquals(new BlockPos(10, 64, -20), back.center());
		assertEquals(MarketOrigin.CRAFTED, back.origin());
		assertEquals(Identifier.parse("ak_trade_expansion:plains_village"), back.profileId());
		assertEquals(3, back.level());
		assertEquals(2, back.measuredLevel());
		assertEquals(1000, back.lastUpdateGameTime());
		assertTrue(back.stalls().contains(new BlockPos(11, 64, -20)));
		// goods keep their display order and every value of the state
		assertEquals(List.of(BREAD, IRON), List.copyOf(back.goods().keySet()));
		GoodState bread = back.good(BREAD);
		assertEquals(1.1, bread.priceFactor());
		assertEquals(-3.5, bread.pressure());
		assertEquals(12.25, bread.stock());
		assertEquals(900, bread.lastTradeGameTime());
		assertEquals(List.of(1.0, 2.0), bread.history());
		assertEquals(7, bread.lastSampleDay());
		assertEquals(8, back.requests().size());
		Request.Adventure expedition = back.requests().getLast().adventure().orElseThrow();
		assertEquals(Request.Adventure.Kind.EXPEDITION, expedition.kind());
		assertEquals(Optional.of(resource), expedition.dimension());
		assertEquals(List.of(PLAYER), expedition.done());
		assertEquals(m.auction(), back.auction());
		assertEquals(List.of(PLAYER), back.auction().bidders());
		Request escortBack = back.requests().stream().filter(r -> r.id() == 9).findFirst().orElseThrow();
		assertTrue(escortBack.isEscort() && escortBack.escortTaken());
		assertEquals(new Request.Adventure.Escort(12, Optional.of(OTHER), 1), escortBack.adventure().orElseThrow().escort().orElseThrow());
		assertEquals(new BlockPos(400, 64, 10), escortBack.adventure().orElseThrow().target());
		assertTrue(back.requests().stream().filter(r -> r.id() == 6).findFirst().orElseThrow().adventure().orElseThrow().escort().isEmpty());
		Request relief = back.requests().get(4);
		assertEquals(BREAD, relief.goods());
		assertEquals(50, relief.quantity());
		assertEquals(1800, relief.reward());
		assertEquals(12, relief.relief().orElseThrow().of(PLAYER));
		assertEquals(4, relief.relief().orElseThrow().of(OTHER));
		assertEquals("Steve", relief.relief().orElseThrow().given().get(1).name());
		assertEquals(34, relief.left());
		assertTrue(back.requests().getFirst().relief().isEmpty());
		assertEquals(88_000, back.lastRelief());
		Request relic = back.requests().stream().filter(r -> r.id() == 8).findFirst().orElseThrow();
		assertEquals(Request.Adventure.Kind.RELIC, relic.adventure().orElseThrow().kind());
		assertEquals(Optional.of(vex), relic.adventure().orElseThrow().relic());
		assertTrue(back.requests().stream().filter(r -> r.id() == 6).findFirst().orElseThrow().adventure().orElseThrow().relic().isEmpty());
		Request adventure = back.requests().get(3);
		assertEquals(outpost, adventure.goods());
		assertEquals(List.of(PLAYER), adventure.accepted());
		Request.Adventure a = adventure.adventure().orElseThrow();
		assertEquals(Request.Adventure.Kind.BOUNTY, a.kind());
		assertEquals(new BlockPos(300, 70, -40), a.target());
		assertEquals(2, a.killsOf(PLAYER));
		assertEquals(List.of(PLAYER), a.done());
		assertTrue(back.requests().getFirst().adventure().isEmpty());
		assertEquals(new Market.Discovery(PLAYER, "Alex", 3), back.discovery());
		assertEquals(List.of(new Feat(Feat.Kind.BOUNTY, "Alex", 4, Optional.of(outpost)), new Feat(Feat.Kind.ESCORT, "Alex", 5, Optional.empty()),
				new Feat(Feat.Kind.SURVEY, "Alex", 6, Optional.of(Identifier.parse("minecraft:the_nether")), 120),
				new Feat(Feat.Kind.EXPEDITION, "Alex", 6, Optional.of(outpost), 3)), back.feats());
		assertEquals(List.of(PLAYER), back.requests().getFirst().accepted());
		assertEquals(new Request.Transport(9, 120), back.requests().get(1).transport().orElseThrow());
		assertTrue(back.requests().getFirst().event().isEmpty());
		assertEquals(Identifier.parse("ak_trade_expansion:mine_accident"), back.requests().get(2).event().orElseThrow());
		assertEquals(1.6, back.shortages().get(IRON));
		assertEquals(4, back.shortagePeriod());
		assertEquals("麦の里", back.name());
		assertEquals(PLAYER, back.namer());
		assertTrue(back.specials().contains(IRON));
		assertTrue(back.bonusSpecials().contains(IRON));
		assertEquals(12, back.specialDay());
		assertEquals(new Market.Standing(PLAYER, 123.5, 800), back.standing(PLAYER));
		assertEquals(456, back.development());
		assertEquals(700, back.developmentSince());
		assertEquals("Alex", back.contributors().get(PLAYER).name());
		assertEquals(List.of(new BlockPos(20, 64, -20)), back.markers());
		assertEquals(6, back.rivalDay());
		assertEquals(1.2, back.trends().get(Identifier.parse("ak_trade_expansion:food")));
		assertEquals(2, back.trendPeriod());
		assertEquals(2, back.rerolls());
		assertEquals(0.75, back.eventMultiplierFor(BREAD)); // V
		assertEquals(1.0, back.eventMultiplierFor(IRON));
	}

	/** A shelved good keeps its state through a save (D-4). */
	@Test
	void shelvedGoodsSurviveASave() {
		Market m = new Market(1, Level.OVERWORLD, BlockPos.ZERO, MarketOrigin.NATURAL, 0);
		m.addGood(BREAD, new GoodState(1, 2, 3, 0));
		m.shelve(BREAD);
		Market back = roundTrip(m);
		assertEquals(List.of(BREAD), back.shelvedGoods());
		assertNull(back.good(BREAD));
	}

	/**
	 * F-1: saved names are snake_case; the goods entry keeps its schema 1 name "item". (Optional fields equal to their
	 * default are left out of the save, so every value here differs from the default.)
	 */
	@Test
	void savedNamesAreSnakeCase() {
		Market m = new Market(1, Level.OVERWORLD, BlockPos.ZERO, MarketOrigin.NATURAL, 100);
		m.addGood(BREAD, new GoodState(1, 0, 0, 0));
		m.takeRequestId();
		m.setSpecialDay(3);
		m.setMeasuredLevel(2);
		m.setTrendPeriod(4);
		m.addReroll();
		JsonObject json = Market.CODEC.encodeStart(JsonOps.INSTANCE, m).getOrThrow().getAsJsonObject();
		for (String key : List.of("last_level_check", "last_update", "next_request_id", "special_day", "measured_level", "trend_period", "rerolls")) {
			assertTrue(json.has(key), key);
		}
		JsonObject good = json.getAsJsonArray("goods").get(0).getAsJsonObject();
		assertTrue(good.has("item"));
		assertTrue(good.getAsJsonObject("state").has("price_factor"));
		assertTrue(good.getAsJsonObject("state").has("last_trade"));
	}

	/** A market saved by the first versions: only the required fields; everything added later takes its default. */
	@Test
	void oldSaveTakesDefaults() {
		JsonElement json = JsonParser.parseString("""
				{"id": 2, "dimension": "minecraft:overworld", "center": [0, 64, 0], "origin": "natural", "level": 4,
				 "stalls": [[0, 64, 0]], "last_update": 500,
				 "goods": [{"item": "ak_trade_expansion:bread", "state": {"price_factor": 1.0, "pressure": 2.0, "stock": 5.0, "last_trade": 400}}]}
				""");
		Market m = Market.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertEquals(4, m.level());
		assertEquals(4, m.measuredLevel()); // saved before v0.38: measured = level (no facility bonus)
		assertNull(m.profileId());
		assertNull(m.name());
		assertEquals(0, m.lastLevelCheckGameTime());
		assertTrue(m.requests().isEmpty());
		assertNull(m.discovery()); // AB (v1.35)
		assertTrue(m.feats().isEmpty());
		assertTrue(m.shortages().isEmpty());
		assertEquals(Long.MIN_VALUE, m.shortagePeriod());
		assertEquals(1, m.takeRequestId());
		assertTrue(m.specials().isEmpty());
		assertEquals(0, m.development());
		assertTrue(m.facilities().isEmpty());
		assertTrue(m.trends().isEmpty());
		assertEquals(Long.MIN_VALUE, m.rivalDay());
		assertEquals(0, m.rerolls()); // v0.77: no reroll yet, so the goods draw is the one at creation
		assertTrue(m.eventMultipliers().isEmpty()); // V
		GoodState bread = m.good(BREAD);
		assertTrue(bread.history().isEmpty());
		assertEquals(Long.MIN_VALUE, bread.lastSampleDay());
	}

	@Test
	void levelOutOfRangeFailsToDecode() {
		JsonElement json = JsonParser.parseString("""
				{"id": 2, "dimension": "minecraft:overworld", "center": [0, 64, 0], "origin": "natural", "level": 9,
				 "stalls": [], "last_update": 0, "goods": []}
				""");
		assertTrue(Market.CODEC.parse(JsonOps.INSTANCE, json).isError());
	}

	@Test
	void registryRoundTrip() {
		JsonElement json = JsonParser.parseString("""
				{"schema_version": 2, "currency_ratios": [10, 20, 10, 10], "next_id": 3,
				 "markets": [{"id": 1, "dimension": "minecraft:overworld", "center": [0, 64, 0], "origin": "natural",
				              "stalls": [], "last_update": 0, "goods": []}],
				 "rival_day": 8, "next_campaign_id": 4, "next_employee_id": 6,
				 "event_day": 9, "next_event_id": 3,
				 "events": [{"id": 2, "event": "ak_trade_expansion:bumper_harvest", "market": 1, "goods": ["ak_trade_expansion:bread"],
				             "start_day": 9, "end_day": 12, "multiplier": 0.7}]}
				""");
		MarketRegistry registry = MarketRegistry.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		MarketRegistry back = MarketRegistry.CODEC.parse(JsonOps.INSTANCE,
				MarketRegistry.CODEC.encodeStart(JsonOps.INSTANCE, registry).getOrThrow()).getOrThrow();
		assertEquals(1, back.all().size());
		assertEquals(1, back.get(1).id());
		assertEquals(List.of(10, 20, 10, 10), java.util.Arrays.stream(back.currencyRatios()).boxed().toList());
		assertEquals(8, back.rivalDay());
		assertEquals(4, back.takeCampaignId());
		assertEquals(6, back.takeEmployeeId());
		assertTrue(back.campaigns().isEmpty());
		assertTrue(back.employees().isEmpty());
		assertEquals(9, back.eventDay()); // V
		assertEquals(3, back.takeEventId());
		assertEquals(List.of(new MarketEvent(2, Identifier.parse("ak_trade_expansion:bumper_harvest"), 1, List.of(BREAD), 9, 12, 0.7)),
				back.events());
	}

	/** A registry saved before v0.46 / v0.48: no rival guilds, no staff. */
	@Test
	void oldRegistryTakesDefaults() {
		JsonElement json = JsonParser.parseString("""
				{"schema_version": 2, "currency_ratios": [10, 10, 10, 10], "next_id": 1, "markets": []}
				""");
		MarketRegistry registry = MarketRegistry.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertEquals(Long.MIN_VALUE, registry.rivalDay());
		assertEquals(1, registry.takeCampaignId());
		assertEquals(1, registry.takeEmployeeId());
		assertEquals(Long.MIN_VALUE, registry.eventDay()); // V: no market events yet
		assertTrue(registry.events().isEmpty());
		assertFalse(registry.isDirty());
	}

	/** Schema 1 → 2: goods keyed by item id (minecraft:bread) are moved to the goods id (ak_trade_expansion:bread). */
	@Test
	void schemaOneGoodsAreRemapped() {
		JsonElement json = JsonParser.parseString("""
				{"schema_version": 1, "currency_ratios": [10, 10, 10, 10], "next_id": 2,
				 "markets": [{"id": 1, "dimension": "minecraft:overworld", "center": [0, 64, 0], "origin": "natural",
				              "stalls": [], "last_update": 0,
				              "goods": [{"item": "minecraft:bread", "state": {"price_factor": 1.0, "pressure": 1.5, "stock": 4.0, "last_trade": 0}}]}]}
				""");
		MarketRegistry registry = MarketRegistry.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		Market m = registry.get(1);
		assertNull(m.good(Identifier.parse("minecraft:bread")));
		assertEquals(Long.MIN_VALUE, m.lastRelief()); // saved before v1.89: never helped
		assertEquals(1.5, m.good(BREAD).pressure());
		assertTrue(registry.isDirty()); // saved again with schema 2
		JsonObject saved = MarketRegistry.CODEC.encodeStart(JsonOps.INSTANCE, registry).getOrThrow().getAsJsonObject();
		assertEquals(MarketRegistry.SCHEMA_VERSION, saved.get("schema_version").getAsInt());
	}
}
