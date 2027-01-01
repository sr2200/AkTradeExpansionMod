package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.core.SurveyMath;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** AB-20: the saved land of the sold maps ({@code ak_trade_expansion:surveys}). */
class SurveyDataTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static SurveyData parse(JsonElement json) {
		return SurveyData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	private static SurveyData parse(String json) {
		return parse(JsonParser.parseString(json));
	}

	private static SurveyData again(SurveyData data) {
		return parse(SurveyData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow());
	}

	/** Also left and above of 0, and the corners of the saved regions of 32 x 32 chunks. */
	@Test
	void roundTrip() {
		long[] land = {SurveyMath.key(0, 0), SurveyMath.key(-1, -1), SurveyMath.key(-32, 31), SurveyMath.key(-33, 32), SurveyMath.key(1_000, -2_000)};
		SurveyData data = parse("{}");
		assertEquals(5, data.add("minecraft:overworld", land));
		assertEquals(0, data.add("minecraft:overworld", land)); // the same land is bought once
		assertEquals(1, data.add("minecraft:the_nether", new long[] {land[0]}));

		SurveyData again = again(data);
		assertEquals(5, again.sold("minecraft:overworld").size());
		for (long chunk : land) assertTrue(again.sold("minecraft:overworld").contains(chunk));
		assertFalse(again.sold("minecraft:overworld").contains(SurveyMath.key(1, 0)));
		assertEquals(1, again.sold("minecraft:the_nether").size());
		assertEquals(0, again.sold("minecraft:the_end").size());
		assertEquals(0, again.add("minecraft:overworld", land));
	}
}
