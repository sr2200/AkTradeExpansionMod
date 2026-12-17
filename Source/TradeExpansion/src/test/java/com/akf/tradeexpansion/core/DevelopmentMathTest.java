package com.akf.tradeexpansion.core;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DevelopmentMathTest {
	@Test
	void noDecayByDefault() {
		assertEquals(1000, DevelopmentMath.decay(1000, 30, 0), 1e-9);
		assertEquals(500, DevelopmentMath.decay(1000, 60, 60), 1e-9);
		assertEquals(1000, DevelopmentMath.decay(1000, 0, 60), 1e-9);
	}

	@Test
	void bonusFromCompletedFacilities() {
		int[] thresholds = {2, 4};
		assertEquals(0, DevelopmentMath.levelBonus(0, thresholds));
		assertEquals(0, DevelopmentMath.levelBonus(1, thresholds));
		assertEquals(1, DevelopmentMath.levelBonus(2, thresholds));
		assertEquals(1, DevelopmentMath.levelBonus(3, thresholds));
		assertEquals(2, DevelopmentMath.levelBonus(4, thresholds));
		assertEquals(0, DevelopmentMath.levelBonus(4, new int[0]));
	}

	@Test
	void levelWithBonusStopsAtFive() {
		assertEquals(4, DevelopmentMath.effectiveLevel(2, 2));
		assertEquals(5, DevelopmentMath.effectiveLevel(4, 2));
		assertEquals(1, DevelopmentMath.effectiveLevel(1, 0));
	}

	@Test
	void materialsUpToTheRequiredCount() {
		assertEquals(64, DevelopmentMath.acceptable(64, 0, 100));
		assertEquals(14, DevelopmentMath.acceptable(64, 50, 20));
		assertEquals(0, DevelopmentMath.acceptable(64, 64, 5));
		assertEquals(150, DevelopmentMath.materialPoints(10, 10, 1.5), 1e-9);
	}

	@Test
	void siteRadiusGrowsWithTheMarketLevelUpTo64() {
		assertEquals(32, DevelopmentMath.siteRadius(32, 8, 1));
		assertEquals(48, DevelopmentMath.siteRadius(32, 8, 3));
		assertEquals(64, DevelopmentMath.siteRadius(32, 8, 5));
		assertEquals(64, DevelopmentMath.siteRadius(48, 16, 5));
		assertEquals(32, DevelopmentMath.siteRadius(32, 0, 5));
	}

	@Test
	void defaultSearchLimitCoversTheLargestRadius() {
		assertEquals(DevelopmentMath.siteOffsets(64, 2, Integer.MAX_VALUE).size(),
				DevelopmentMath.siteOffsets(64, 2, new TradeExpansionConfig.Development().siteSearchLimit).size());
	}

	@Test
	void siteOffsetsNearestFirstWithinTheRadius() {
		List<int[]> offsets = DevelopmentMath.siteOffsets(4, 2, 1000);
		assertEquals(12, offsets.size()); // (±2,0) (0,±2) (±2,±2) (±4,0) (0,±4); (±4,±2) is outside
		assertEquals(2, Math.abs(offsets.get(0)[0]) + Math.abs(offsets.get(0)[1]));
		for (int i = 1; i < offsets.size(); i++) {
			int[] a = offsets.get(i - 1), b = offsets.get(i);
			assertTrue(a[0] * a[0] + a[1] * a[1] <= b[0] * b[0] + b[1] * b[1]);
		}
		assertEquals(3, DevelopmentMath.siteOffsets(32, 2, 3).size());
		assertTrue(offsets.stream().noneMatch(o -> o[0] == 0 && o[1] == 0));
	}

	@Test
	void materialCountsScaleWithTheSetting() {
		assertEquals(512, DevelopmentMath.materialCount(128, 4.0));
		assertEquals(13, DevelopmentMath.materialCount(25, 0.5)); // 12.5 rounds up
		assertEquals(1, DevelopmentMath.materialCount(1, 0.1));
	}

	@Test
	void rebuildCostsAShare() {
		assertEquals(2500, DevelopmentMath.cost(2500, false, 0.5));
		assertEquals(1250, DevelopmentMath.cost(2500, true, 0.5));
		assertEquals(751, DevelopmentMath.cost(1501, true, 0.5)); // 750.5 rounds up
	}

	/** v0.51 festival: one day in every interval, counting down to it, shifted per market. */
	@Test
	void festivalIn() {
		int interval = 5;
		for (long id : new long[] {0, 1, 7, 123}) {
			int festivals = 0;
			for (long day = 0; day < 50; day++) {
				int left = DevelopmentMath.festivalIn(id, day, interval);
				assertTrue(left >= 0 && left < interval);
				if (left == 0) festivals++;
				else assertEquals(left - 1, DevelopmentMath.festivalIn(id, day + 1, interval));
			}
			assertEquals(10, festivals);
		}
		assertNotEquals(DevelopmentMath.festivalIn(1, 0, interval), DevelopmentMath.festivalIn(2, 0, interval));
		assertTrue(DevelopmentMath.festivalIn(5, -3, 1) < 2); // interval at least 2
	}
	/** N-4 mint: the recipe's value of 9 blocks × the multiplier, per minting. */
	@Test
	void mintValue() {
		assertEquals(96, DevelopmentMath.mintValue(64, 1.5, 1));
		assertEquals(960 * 3, DevelopmentMath.mintValue(640, 1.5, 3));
		assertEquals(80, DevelopmentMath.mintValue(64, 1.25, 1));
		assertEquals(0, DevelopmentMath.mintValue(64, 1.5, 0));
		assertEquals(0, DevelopmentMath.mintValue(0, 1.5, 2));
		assertEquals(2, DevelopmentMath.mintBatches(26, 64));
		assertEquals(64, DevelopmentMath.mintBatches(9 * 100, 64));
		assertEquals(0, DevelopmentMath.mintBatches(8, 64));
	}
}
