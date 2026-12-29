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

	@Test
	void reliefQuantityIsTheValueAtTheBasePrice() {
		assertEquals(50, AdventureMath.reliefQuantity(1500, 30, 8, 128));
		assertEquals(8, AdventureMath.reliefQuantity(1500, 1000, 8, 128)); // at least min
		assertEquals(128, AdventureMath.reliefQuantity(1500, 1, 8, 128)); // at most max
		assertEquals(128, AdventureMath.reliefQuantity(1500, 0, 8, 128));
	}

	@Test
	void reliefSkipsGoodsTooCheapToReachHalfTheValue() {
		assertFalse(AdventureMath.reliefWorthwhile(1500, 2, 128, 0.5)); // cobblestone: 256
		assertFalse(AdventureMath.reliefWorthwhile(1500, 5.8, 128, 0.5)); // 742.4
		assertTrue(AdventureMath.reliefWorthwhile(1500, 7, 128, 0.5)); // wheat: 896
		assertTrue(AdventureMath.reliefWorthwhile(1500, 8, 128, 0.5)); // logs: 1024
		assertTrue(AdventureMath.reliefWorthwhile(256, 1, 128, 0.5)); // exactly half
	}

	@Test
	void reliefRewardIsRoundedUp() {
		assertEquals(36, AdventureMath.reliefReward(30, 1, 1.2));
		assertEquals(4, AdventureMath.reliefReward(3, 1, 1.2)); // 3.6
		assertEquals(0, AdventureMath.reliefReward(30, 0, 1.2));
	}

	@Test
	void reliefIsNotCalledForAgainBeforeTheCooldown() {
		long day = 24_000;
		assertTrue(AdventureMath.reliefRested(Long.MIN_VALUE, 0, day, 7)); // never helped
		assertFalse(AdventureMath.reliefRested(100_000, 100_000, day, 7));
		assertFalse(AdventureMath.reliefRested(100_000, 100_000 + 7 * day - 1, day, 7));
		assertTrue(AdventureMath.reliefRested(100_000, 100_000 + 7 * day, day, 7));
		assertTrue(AdventureMath.reliefRested(100_000, 100_000, day, 0)); // no cooldown
		assertTrue(AdventureMath.reliefRested(100_000, 50_000, day, 7)); // the clock was set back
	}

	@Test
	void reliefIsDueWhenEnoughVillagersDiedWithinADay() {
		long day = 24000;
		assertFalse(AdventureMath.reliefDue(new long[] {100_000}, 100_000, day, 2));
		assertTrue(AdventureMath.reliefDue(new long[] {90_000, 100_000}, 100_000, day, 2));
		assertFalse(AdventureMath.reliefDue(new long[] {70_000, 100_000}, 100_000, day, 2)); // the first is more than a day old
		assertFalse(AdventureMath.reliefDue(new long[] {}, 100_000, day, 0));
	}

	@Test
	void searchRingsReachTheRadius() {
		assertEquals(1, AdventureMath.searchRings(160, 24)); // 11 chunks, an ancient city's cell is 24
		assertEquals(1, AdventureMath.searchRings(0, 27));
		assertEquals(2, AdventureMath.searchRings(400, 24)); // 26 chunks
		assertEquals(65, AdventureMath.searchRings(1024, 1));
	}

	@Test
	void rumorDistanceIsRoughlyTold() {
		assertEquals(1200, AdventureMath.rumorDistance(1234));
		assertEquals(1300, AdventureMath.rumorDistance(1250));
		assertEquals(100, AdventureMath.rumorDistance(20));
	}

	@Test
	void recoveryFeeIsABaseAndAShareUpToTheMaximum() {
		assertEquals(50, AdventureMath.recoveryFee(0, 50, 0.2, 1000));
		assertEquals(71, AdventureMath.recoveryFee(101, 50, 0.2, 1000)); // 70.2
		assertEquals(70, AdventureMath.recoveryFee(100, 50, 0.2, 1000));
		assertEquals(1000, AdventureMath.recoveryFee(100_000, 50, 0.2, 1000));
		assertEquals(0, AdventureMath.recoveryFee(100, 50, 0.2, 0));
	}

	@Test
	void museumFameGrowsWithExhibitsUpToTheCap() {
		assertEquals(0.0, AdventureMath.museumFame(0, 0.01, 0.5), 1e-9);
		assertEquals(0.2, AdventureMath.museumFame(20, 0.01, 0.5), 1e-9);
		assertEquals(0.5, AdventureMath.museumFame(80, 0.01, 0.5), 1e-9);
		assertEquals(0.0, AdventureMath.museumFame(30, 0, 0.5), 1e-9);
		assertEquals(0.0, AdventureMath.museumFame(30, 0.01, 0), 1e-9);
	}
}
