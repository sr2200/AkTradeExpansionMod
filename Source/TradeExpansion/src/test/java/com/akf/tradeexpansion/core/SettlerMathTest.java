package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettlerMathTest {
	@Test
	void buildingsBringSettlersSooner() {
		assertEquals(0.5, SettlerMath.chance(0.5, 0.15, 0), 1e-9);
		assertEquals(0.8, SettlerMath.chance(0.5, 0.15, 2), 1e-9);
		assertEquals(1.0, SettlerMath.chance(0.5, 0.15, 10), 1e-9);
		assertEquals(0.0, SettlerMath.chance(0, 0, 5), 1e-9);
	}

	@Test
	void settlersNeedAFreeBed() {
		assertFalse(SettlerMath.room(false, 0, 0, 3));
		assertTrue(SettlerMath.room(false, 1, 0, 3));
		assertFalse(SettlerMath.room(false, 2, 2, 3));
		// No beds in the Nether and the End: until enough villagers live there
		assertTrue(SettlerMath.room(true, 0, 2, 3));
		assertFalse(SettlerMath.room(true, 0, 3, 3));
	}

	@Test
	void forgottenSettlementsAreGivenUp() {
		assertFalse(SettlerMath.abandoned(10, Long.MIN_VALUE, 39, 30));
		assertTrue(SettlerMath.abandoned(10, Long.MIN_VALUE, 40, 30));
		assertFalse(SettlerMath.abandoned(10, 20, 49, 30)); // counted from the last visit
		assertTrue(SettlerMath.abandoned(10, 20, 50, 30));
		assertFalse(SettlerMath.abandoned(10, 20, 100_000, 0)); // 0 = never
	}
}
