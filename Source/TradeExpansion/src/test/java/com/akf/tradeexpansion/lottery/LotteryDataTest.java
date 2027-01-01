package com.akf.tradeexpansion.lottery;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** X-4: the saved lottery ({@code ak_trade_expansion:lottery}). */
class LotteryDataTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static LotteryData parse(JsonElement json) {
		return LotteryData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	private static LotteryData parse(String json) {
		return parse(JsonParser.parseString(json));
	}

	private static LotteryData again(LotteryData data) {
		return parse(LotteryData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow());
	}

	@Test
	void roundTrip() {
		LotteryData data = parse("{}");
		data.round = 4;
		data.nextDrawDay = 448;
		data.jackpot = 12_345;
		data.jackpotFraction = 0.5;
		data.sold = 11;
		data.counts.put(211, 10);
		data.counts.put(7, 1);
		LotteryData.Result result = new LotteryData.Result(3, 211, 6_000, 300, 20, 2, 441);
		data.addResult(result);

		LotteryData again = again(data);
		assertEquals(4, again.round());
		assertEquals(448, again.nextDrawDay());
		assertEquals(12_345, again.jackpot());
		assertEquals(0.5, again.jackpotFraction);
		assertEquals(11, again.sold());
		assertEquals(Map.of(211, 10, 7, 1), again.counts);
		assertEquals(result, again.result(3));
		assertEquals(result, again.lastResult());
		assertNull(again.result(2));
	}

	@Test
	void missingFieldsHaveDefaults() {
		LotteryData data = parse("{\"round\": 0, \"counts\": {\"12\": 2, \"broken\": 3}, \"history\": "
				+ "[{\"round\": 1, \"number\": 5, \"prize1\": 1, \"prize2\": 2, \"prize3\": 3}]}");
		assertEquals(1, data.round());
		assertEquals(Long.MIN_VALUE, data.nextDrawDay());
		assertEquals(-1, data.jackpot); // not set yet
		assertEquals(0, data.jackpot());
		assertEquals(Map.of(12, 2), data.counts);
		assertEquals(0, data.lastResult().winners());
		assertEquals(Long.MIN_VALUE, data.lastResult().day());
		assertNull(parse("{}").lastResult());
	}

	@Test
	void onlyTheNewestResultsAreKept() {
		LotteryData data = parse("{}");
		for (int i = 1; i <= LotteryData.HISTORY + 2; i++) data.addResult(new LotteryData.Result(i, 0, 0, 0, 0, 0, i));
		assertEquals(LotteryData.HISTORY, data.history.size());
		assertNull(data.result(2));
		assertNotNull(data.result(3));
		assertEquals(LotteryData.HISTORY + 2, data.lastResult().round());
	}
}
