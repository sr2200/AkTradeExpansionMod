package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MerchantMathTest {
	@Test
	void requirementsGrowWithTheRankAndScale() {
		MerchantMath.Progress first = MerchantMath.requirement(1, 1.0);
		assertEquals(new MerchantMath.Progress(2_000, 1, 2, 10), first);
		MerchantMath.Progress top = MerchantMath.requirement(MerchantMath.TOP, 1.0);
		assertTrue(top.volume() > first.volume() && top.requests() > first.requests() && top.markets() > first.markets() && top.goods() > first.goods());
		assertEquals(new MerchantMath.Progress(0, 0, 0, 0), MerchantMath.requirement(0, 5.0));
		assertEquals(new MerchantMath.Progress(1_000, 1, 1, 5), MerchantMath.requirement(1, 0.5)); // at least 1 each
		assertEquals(new MerchantMath.Progress(1, 1, 1, 1), MerchantMath.requirement(1, 0.0001));
		assertEquals(MerchantMath.requirement(MerchantMath.TOP, 1.0), MerchantMath.requirement(99, 1.0)); // clamped
	}

	@Test
	void everyRequirementMustBeMet() {
		assertTrue(MerchantMath.meets(new MerchantMath.Progress(2_000, 1, 2, 10), 1, 1.0));
		assertFalse(MerchantMath.meets(new MerchantMath.Progress(1_000_000, 100, 100, 9), 1, 1.0)); // the encyclopedia is short
		assertFalse(MerchantMath.meets(new MerchantMath.Progress(1_999, 1, 2, 10), 1, 1.0));
	}

	@Test
	void theRankRisesStepByStepAndNeverFalls() {
		assertEquals(0, MerchantMath.rank(new MerchantMath.Progress(0, 0, 0, 0), 0, 1.0));
		assertEquals(2, MerchantMath.rank(new MerchantMath.Progress(20_000, 5, 3, 30), 0, 1.0));
		assertEquals(MerchantMath.TOP, MerchantMath.rank(new MerchantMath.Progress(Long.MAX_VALUE, 1000, 1000, 1000), 0, 1.0));
		assertEquals(3, MerchantMath.rank(new MerchantMath.Progress(0, 0, 0, 0), 3, 1.0)); // never lower
		// Rank 2's requirements met but not rank 1's markets: stays at 0 (ranks are climbed in order).
		assertEquals(0, MerchantMath.rank(new MerchantMath.Progress(20_000, 5, 1, 30), 0, 1.0));
	}

	@Test
	void specialtyPriceRisesWithTheDistanceUpToTheCap() {
		assertEquals(1.0, MerchantMath.specialtyMultiplier(0, 0.3, 2.0), 1e-9);
		assertEquals(1.3, MerchantMath.specialtyMultiplier(1000, 0.3, 2.0), 1e-9);
		assertEquals(1.15, MerchantMath.specialtyMultiplier(500, 0.3, 2.0), 1e-9);
		assertEquals(2.0, MerchantMath.specialtyMultiplier(10_000, 0.3, 2.0), 1e-9);
		assertEquals(2.0, MerchantMath.specialtyMultiplier(-1, 0.3, 2.0), 1e-9); // no origin market: as far as it goes
		assertEquals(1.0, MerchantMath.specialtyMultiplier(5000, 0.3, 0.5), 1e-9); // the cap is at least 1
	}

	@Test
	void bonusIsAddedToTheReward() {
		assertEquals(110, MerchantMath.withBonus(100, 0.1));
		assertEquals(5, MerchantMath.withBonus(5, 0.1)); // 5.5 → 5
		assertEquals(100, MerchantMath.withBonus(100, 0));
		assertEquals(0, MerchantMath.withBonus(0, 0.5));
	}
}
