package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdventureMathTest {
	@Test
	void requestRewardGrowsWithTheDistanceUpToTheCap() {
		assertEquals(150, AdventureMath.requestReward(150, 0, 1.0, 3.0));
		assertEquals(225, AdventureMath.requestReward(150, 500, 1.0, 3.0));
		assertEquals(300, AdventureMath.requestReward(150, 1000, 1.0, 3.0));
		assertEquals(450, AdventureMath.requestReward(150, 5000, 1.0, 3.0)); // capped at ×3
		assertEquals(150, AdventureMath.requestReward(150, 5000, 1.0, 0.5)); // a cap below 1 counts as 1
		assertEquals(0, AdventureMath.requestReward(-10, 500, 1.0, 3.0));
	}

	@Test
	void difficultyNeverReachesThreeStars() {
		int[] thresholds = {200, 1000};
		assertEquals(1, AdventureMath.difficulty(150, thresholds));
		assertEquals(2, AdventureMath.difficulty(200, thresholds));
		assertEquals(2, AdventureMath.difficulty(5000, thresholds));
	}

	@Test
	void discoveryRewardGrowsWithTheDistanceToTheNearestMarket() {
		assertEquals(100, AdventureMath.discoveryReward(100, 100, 0, 600));
		assertEquals(150, AdventureMath.discoveryReward(100, 100, 500, 600));
		assertEquals(600, AdventureMath.discoveryReward(100, 100, 50_000, 600));
		assertEquals(600, AdventureMath.discoveryReward(100, 100, Double.POSITIVE_INFINITY, 600)); // the first market
		assertEquals(0, AdventureMath.discoveryReward(100, 100, 500, 0));
	}

	@Test
	void nearIsHorizontal() {
		assertTrue(AdventureMath.near(10, 10, 0, 0, 15));
		assertFalse(AdventureMath.near(20, 0, 0, 0, 15));
	}
}
