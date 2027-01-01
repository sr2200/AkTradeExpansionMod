package com.akf.tradeexpansion.currency;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** E-2: who has received the starting money ({@code ak_trade_expansion:starting_money}). */
class StartingMoneyTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static StartingMoney parse(JsonElement json) {
		return StartingMoney.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	private static StartingMoney parse(String json) {
		return parse(JsonParser.parseString(json));
	}

	/** Whoever is saved here must not get the money twice. */
	@Test
	void savedFormIsKept() {
		JsonElement saved = JsonParser.parseString("{\"received\": [[0, 0, 0, 10], [0, 0, 0, 11]]}");
		assertEquals(saved, StartingMoney.CODEC.encodeStart(JsonOps.INSTANCE, parse(saved)).getOrThrow());
		assertEquals(JsonParser.parseString("{\"received\": []}"),
				StartingMoney.CODEC.encodeStart(JsonOps.INSTANCE, parse("{\"received\": []}")).getOrThrow());
	}
}
