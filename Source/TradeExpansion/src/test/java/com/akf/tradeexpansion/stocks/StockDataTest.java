package com.akf.tradeexpansion.stocks;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Y-3: the saved guild shares ({@code ak_trade_expansion:stocks}). */
class StockDataTest {
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	private static final Identifier FOOD = Identifier.parse("ak_trade_expansion:harvest");

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static StockData parse(JsonElement json) {
		return StockData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	private static StockData parse(String json) {
		return parse(JsonParser.parseString(json));
	}

	private static StockData again(StockData data) {
		return parse(StockData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow());
	}

	@Test
	void roundTrip() {
		StockData data = parse("{}");
		data.day = 441;
		data.moves = 12;
		StockData.Guild g = data.guild(FOOD);
		g.setLog(0.25, -0.1);
		g.history.addAll(List.of(100L, 104L));
		g.volume = 700;
		g.usualVolume = 350.5;
		g.usualLevel = 1.5;
		data.tracked.put(4, 0.5);
		data.bases.put(4, new StockData.Base(-0.2, 9_000));
		data.tracked.put(5, 0.1);
		data.done.add(3);
		data.events.put(8, 0.75);
		StockData.Holding h = data.holdingForChange(A, FOOD);
		h.shares = 10;
		h.cost = 1_040;
		data.untoldDividends.put(A, 422L);

		StockData again = again(data);
		assertEquals(441, again.day());
		assertEquals(12, again.moves());
		StockData.Guild g2 = again.find(FOOD);
		assertEquals(0.25, g2.log());
		assertEquals(-0.1, g2.value());
		assertEquals(List.of(100L, 104L), g2.history());
		assertEquals(700, g2.volume());
		assertEquals(350.5, g2.usualVolume());
		assertEquals(1.5, g2.usualLevel());
		assertEquals(0.5, again.trackedScore(4));
		assertEquals(new StockData.Base(-0.2, 9_000), again.bases.get(4));
		assertTrue(again.isTracked(5));
		assertNull(again.bases.get(5));
		assertTrue(again.isDone(3));
		assertEquals(0.75, again.appliedEvent(8));
		assertEquals(10, again.holding(A, FOOD).shares());
		assertEquals(1_040, again.holding(A, FOOD).cost());
		assertEquals(Map.of(A, 422L), again.untoldDividends);
	}

	/** Saved before v2.19 (no value) and v1.26 (no usual level): the price must not jump. */
	@Test
	void olderSavesTakeDefaults() {
		StockData empty = parse("{}");
		assertEquals(Long.MIN_VALUE, empty.day());
		assertNull(empty.find(FOOD));
		assertTrue(empty.holdings(A).isEmpty());
		StockData.Guild g = parse("{\"guilds\": [{\"id\": \"ak_trade_expansion:harvest\", \"log_price\": 0.3}]}").find(FOOD);
		assertEquals(0.3, g.log());
		assertEquals(0.3, g.value());
		assertTrue(Double.isNaN(g.usualLevel()));
		// the unknown level is left out again, and not saved as a number
		StockData data = parse("{}");
		data.guild(FOOD);
		assertTrue(Double.isNaN(again(data).find(FOOD).usualLevel()));
	}

	@Test
	void holdingsWithoutSharesAreDropped() {
		StockData data = parse("{}");
		data.holdingForChange(A, FOOD);
		assertNull(again(data).holding(A, FOOD));
		data.dropEmpty(A);
		assertNull(data.holding(A, FOOD));
		assertTrue(data.holders.isEmpty());
	}
}
