package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.core.TargetHistory;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** AB-2: the saved places the requests pointed to ({@code ak_trade_expansion:adventure_targets}). */
class TargetDataTest {
	private static final Identifier OVERWORLD = Identifier.parse("minecraft:overworld"), NETHER = Identifier.parse("minecraft:the_nether");
	private static final Identifier OUTPOST = Identifier.parse("minecraft:pillager_outpost");

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static TargetData parse(JsonElement json) {
		return TargetData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	private static TargetData parse(String json) {
		return parse(JsonParser.parseString(json));
	}

	private static TargetData again(TargetData data) {
		return parse(TargetData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow());
	}

	@Test
	void roundTrip() {
		TargetData data = parse("{}");
		data.add(OVERWORLD, OUTPOST, new BlockPos(-512, 70, -832), 100);
		data.add(OVERWORLD, OUTPOST, new BlockPos(1120, 64, -144), 200);
		data.add(NETHER, OUTPOST, new BlockPos(5, 64, 5), 300);
		data.add(OVERWORLD, OUTPOST, new BlockPos(-512, 0, -832), 400); // the same place again: only the last time counts

		TargetData again = again(data);
		assertEquals(List.of(new TargetHistory.Place(1120, -144, 200), new TargetHistory.Place(-512, -832, 400)), again.history(OVERWORLD, OUTPOST));
		assertEquals(1, again.history(NETHER, OUTPOST).size());
		assertTrue(again.history(OVERWORLD, Identifier.parse("minecraft:mansion")).isEmpty());
	}
}
