package com.akf.tradeexpansion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

class GoalMathTest {
	@Test
	void costsGrowWithTheLevel() {
		assertEquals(32, GoalMath.required(32, 1));
		assertEquals(96, GoalMath.required(32, 3));
		assertEquals(32, GoalMath.required(32, 0)); // at least level 1
		assertEquals(1000, GoalMath.coins(500, 2));
	}

	@Test
	void weights() {
		assertEquals(1.0, GoalMath.weight(false, 0, 0), 1e-9);
		assertEquals(5.0, GoalMath.weight(true, 1, 1), 1e-9);
	}

	@Test
	void pickFollowsTheWeights() {
		assertEquals(-1, GoalMath.pick(List.of(), new Random(1)));
		assertEquals(-1, GoalMath.pick(List.of(0.0, 0.0), new Random(1)));
		assertEquals(1, GoalMath.pick(List.of(0.0, 3.0, 0.0), new Random(1)));
		int[] count = new int[2];
		Random random = new Random(42);
		for (int i = 0; i < 4000; i++) count[GoalMath.pick(List.of(1.0, 3.0), random)]++;
		assertTrue(count[1] > count[0] * 2, "3:1 weights picked " + count[0] + " / " + count[1]);
	}

	@Test
	void effects() {
		assertEquals(1.0, GoalMath.siteMultiplier(0, 0.25), 1e-9);
		assertEquals(1.75, GoalMath.siteMultiplier(3, 0.25), 1e-9);
		assertEquals(3, GoalMath.extraGoods(5, 3));
		assertEquals(2, GoalMath.extraGoods(2, 3));
		assertEquals(25.0, GoalMath.share(50, 200, 100), 1e-9);
		assertEquals(0.0, GoalMath.share(0, 200, 100), 1e-9);
	}

	@Test
	void expiry() {
		assertFalse(GoalMath.expired(10, 23, 14, false));
		assertTrue(GoalMath.expired(10, 24, 14, false));
		assertFalse(GoalMath.expired(10, 40, 14, true)); // helped goals stay
		assertFalse(GoalMath.expired(10, 40, 0, false)); // 0 = never replaced
	}

	/** The dice at their very end: the last goal that can be picked, never one without weight. */
	@Test
	void pickAtTheEndOfTheDice() {
		java.util.Random end = new java.util.Random() {
			@Override
			public double nextDouble() {
				return 1;
			}
		};
		assertEquals(1, GoalMath.pick(java.util.List.of(1.0, 2.0, 0.0), end));
	}
}
