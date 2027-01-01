package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResidentMathTest {
	@Test
	void namesAreNotRepeatedInAMarketUntilAllAreTaken() {
		Random random = new Random(1);
		Set<Integer> used = new HashSet<>();
		for (int i = 0; i < ResidentMath.NAME_COUNT; i++) {
			int name = ResidentMath.pickName(random, used);
			assertFalse(used.contains(name), "name " + name + " given twice");
			assertTrue(name >= 0 && name < ResidentMath.NAME_COUNT);
			used.add(name);
		}
		int extra = ResidentMath.pickName(random, used); // all taken: any name
		assertTrue(extra >= 0 && extra < ResidentMath.NAME_COUNT);
	}

	@Test
	void appealCountsLevelBuildingsAndVigor() {
		assertEquals(3 + 2 + 2.0, ResidentMath.appeal(3, 4, 100), 1e-9);
		assertEquals(1 + 0 + 0.5, ResidentMath.appeal(1, 0, 25), 1e-9);
		assertEquals(1.0, ResidentMath.appeal(1, -1, -5), 1e-9);
	}

	@Test
	void movesOnlyToAClearlyBetterMarketWithAFreeBed() {
		assertEquals(0, ResidentMath.moveWeight(3, 3.5, 4), 1e-9); // too small a gap
		assertEquals(0, ResidentMath.moveWeight(3, 6, 0), 1e-9); // no free bed
		assertEquals(0, ResidentMath.moveWeight(6, 3, 4), 1e-9); // the other way
		assertEquals(3, ResidentMath.moveWeight(3, 6, 1), 1e-9);
	}

	@Test
	void picksByWeight() {
		java.util.List<Double> w = java.util.List.of(0.0, 1.0, 3.0);
		assertEquals(1, ResidentMath.pick(w, 0.0));
		assertEquals(1, ResidentMath.pick(w, 0.24));
		assertEquals(2, ResidentMath.pick(w, 0.26));
		assertEquals(2, ResidentMath.pick(w, 0.999));
		assertEquals(-1, ResidentMath.pick(java.util.List.of(0.0, 0.0), 0.5));
	}

	@Test
	void friendshipFadesAndHasLevels() {
		assertEquals(50, ResidentMath.fade(100, 30, 30), 1e-9);
		assertEquals(100, ResidentMath.fade(100, 30, 0), 1e-9);
		assertEquals(0, ResidentMath.friendshipLevel(9.9));
		assertEquals(1, ResidentMath.friendshipLevel(10));
		assertEquals(2, ResidentMath.friendshipLevel(30));
		assertEquals(3, ResidentMath.friendshipLevel(1000));
		assertEquals(20, ResidentMath.toNextLevel(10), 1e-9);
		assertEquals(0, ResidentMath.toNextLevel(60), 1e-9);
		assertEquals(0.85, ResidentMath.tradeMultiplier(3, 0.05), 1e-9);
		assertEquals(0.1, ResidentMath.tradeMultiplier(3, 0.5), 1e-9);
	}

	@Test
	void nameKeysWrapAround() {
		assertEquals("resident.ak_trade_expansion.name.0", ResidentMath.nameKey(0));
		assertEquals("resident.ak_trade_expansion.name.63", ResidentMath.nameKey(63));
		assertEquals("resident.ak_trade_expansion.name.0", ResidentMath.nameKey(ResidentMath.NAME_COUNT));
	}

	/** The roll at its very end: the last one with a weight, never one without. */
	@Test
	void picksTheLastOneAtTheEnd() {
		assertEquals(1, ResidentMath.pick(java.util.List.of(1.0, 2.0, 0.0), 1));
		assertEquals(0, ResidentMath.pick(java.util.List.of(3.0, -1.0), 1));
	}
}
