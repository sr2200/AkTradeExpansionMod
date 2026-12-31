package com.akf.tradeexpansion.adventure;

import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** AB-25 (v1.75): claims to things lost in the resource worlds, and how they are saved (with items: the in-game tests). */
class RecoveryDataTest {
	private static final UUID A = new UUID(1, 2);
	private static final UUID B = new UUID(3, 4);

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static RecoveryData roundTrip(RecoveryData data) {
		return RecoveryData.CODEC.parse(JsonOps.INSTANCE, RecoveryData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow()).getOrThrow();
	}

	private static long add(RecoveryData data, UUID player, boolean kept) {
		return data.add(player, Level.NETHER, 3, new BlockPos(1, 64, -5), kept, List.of(new UUID(5, 6)), List.of(), 70).id();
	}

	@Test
	void claimsAreSaved() {
		RecoveryData data = new RecoveryData();
		long lost = add(data, A, false), kept = add(data, A, true);
		List<RecoveryData.Claim> before = data.all();
		data = roundTrip(data);
		assertEquals(before, data.all());
		data.remove(lost);
		assertEquals(List.of(), data.of(A, false));
		assertEquals(kept, data.of(A, true).getFirst().id());
		assertEquals(kept + 1, add(data, B, false)); // ids are never used again
	}

	/** An item of a mod that is gone now: only that item is lost. */
	@Test
	void itemOfAMissingModLosesNothingElse() {
		RecoveryData data = new RecoveryData();
		add(data, A, true);
		add(data, B, true);
		com.google.gson.JsonObject json = RecoveryData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
		json.getAsJsonArray("claims").get(0).getAsJsonObject().add("items",
				com.google.gson.JsonParser.parseString("[{\"id\": \"gone_mod:thing\", \"count\": 1}]"));
		RecoveryData back = RecoveryData.CODEC.parse(JsonOps.INSTANCE, json).resultOrPartial(e -> { }).orElseThrow();
		assertEquals(2, back.all().size());
	}

	@Test
	void onlyTheLastDeathsAreRemembered() {
		RecoveryData data = new RecoveryData();
		long first = add(data, A, false);
		add(data, A, true);
		add(data, B, false);
		for (int i = 0; i < 3; i++) add(data, A, false);
		assertEquals(3, data.of(A, false).size());
		assertEquals(0, data.all().stream().filter(c -> c.id() == first).count());
		assertEquals(1, data.of(A, true).size()); // what is kept is never forgotten
		assertEquals(1, data.of(B, false).size());
	}
}
