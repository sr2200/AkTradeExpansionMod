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
	void nameKeysWrapAround() {
		assertEquals("resident.ak_trade_expansion.name.0", ResidentMath.nameKey(0));
		assertEquals("resident.ak_trade_expansion.name.63", ResidentMath.nameKey(63));
		assertEquals("resident.ak_trade_expansion.name.0", ResidentMath.nameKey(ResidentMath.NAME_COUNT));
	}
}
