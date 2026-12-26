package com.akf.tradeexpansion.adventure;

import com.mojang.serialization.JsonOps;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** AB-22 (v1.71): what was found in the resource worlds, by generation, and how it is saved. */
class ExpeditionDataTest {
	private static final String WORLD = "ak_spare_earth:resource";
	private static final Identifier CITY = Identifier.parse("minecraft:ancient_city");
	private static final UUID A = new UUID(1, 2);
	private static final UUID B = new UUID(3, 4);

	private static ExpeditionData roundTrip(ExpeditionData data) {
		return ExpeditionData.CODEC.parse(JsonOps.INSTANCE, ExpeditionData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow()).getOrThrow();
	}

	@Test
	void firstFinderAndGenerations() {
		ExpeditionData data = new ExpeditionData();
		assertTrue(data.addFound(WORLD, 3, CITY, A));
		assertFalse(data.addFound(WORLD, 3, CITY, B));
		assertTrue(data.addMap(WORLD, 3, "a/1/2"));
		assertFalse(data.addMap(WORLD, 3, "a/1/2"));
		data = roundTrip(data);
		assertTrue(data.found(WORLD, 3, CITY, A));
		assertTrue(data.found(WORLD, 3, CITY, B));
		assertTrue(data.hasMap(WORLD, 3, "a/1/2"));
		assertFalse(data.found("ak_spare_earth:resource_nether", 3, CITY, A));
		// the world made anew: everything is to be found again
		assertFalse(data.found(WORLD, 4, CITY, A));
		assertFalse(data.hasMap(WORLD, 4, "a/1/2"));
		assertTrue(data.addFound(WORLD, 4, CITY, B));
	}

	@Test
	void campOfAGeneration() {
		ExpeditionData data = new ExpeditionData();
		assertEquals(ExpeditionData.NO_CAMP, data.camp(WORLD, 3));
		data.setCamp(WORLD, 3, 12);
		data = roundTrip(data);
		assertEquals(12, data.camp(WORLD, 3));
		assertEquals(ExpeditionData.NO_CAMP, data.camp("ak_spare_earth:resource_nether", 3));
		assertEquals(ExpeditionData.NO_CAMP, data.camp(WORLD, 4));
		// after a search the next one waits
		assertTrue(data.lookForCamp(WORLD, 4, 100, 200));
		assertFalse(data.lookForCamp(WORLD, 4, 299, 200));
		assertTrue(data.lookForCamp(WORLD, 4, 300, 200));
	}

	@Test
	void newsWaitForTheirFinder() {
		ExpeditionData data = new ExpeditionData();
		data.addNews(new ExpeditionData.News(A, CITY, 3));
		data.addNews(new ExpeditionData.News(B, CITY, 4));
		data = roundTrip(data);
		assertTrue(data.hasNews(A));
		assertEquals(List.of(new ExpeditionData.News(A, CITY, 3)), data.takeNews(A));
		assertFalse(data.hasNews(A));
		assertTrue(data.hasNews(B));
		assertTrue(data.takeNews(A).isEmpty());
	}
}
