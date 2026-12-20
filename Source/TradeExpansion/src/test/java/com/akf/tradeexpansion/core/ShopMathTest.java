package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Player shops (design AA). */
class ShopMathTest {
	@Test
	void referenceIsTheMiddlePricePerItem() {
		assertEquals(20.0, ShopMath.reference(20, 1.0, 1), 1e-9);
		assertEquals(6.0, ShopMath.reference(24, 1.0, 4), 1e-9);
		assertEquals(15.0, ShopMath.reference(20, 0.75, 1), 1e-9);
	}

	@Test
	void demandFallsAboveTheMarketPrice() {
		assertEquals(1.0, ShopMath.demand(1.0, 1.5), 1e-9);
		assertEquals(Math.exp(-1), ShopMath.demand(1.15, 1.5), 1e-9);
		assertTrue(ShopMath.demand(0.95, 1.5) > ShopMath.demand(1.05, 1.5));
		assertTrue(ShopMath.demand(1.05, 1.5) > ShopMath.demand(1.2, 1.5));
		assertEquals(ShopMath.MAX_DEMAND, ShopMath.demand(0.3, 1.5), 1e-9);
		assertEquals(0, ShopMath.demand(1.5, 1.5));
		assertEquals(0, ShopMath.demand(3.0, 1.5));
		assertEquals(0, ShopMath.demand(0, 1.5));
	}

	@Test
	void itemsPerDayDependOnTheBudget() {
		// 100c a day at the market price: 5 items of 20c, 32 (the cap) of 1c, 0.25 (the floor) of 1,000c.
		assertEquals(5.0, ShopMath.itemsPerDay(20, 20, 100, 1.0, 1.5), 1e-9);
		assertEquals(32.0, ShopMath.itemsPerDay(1, 1, 100, 1.0, 1.5), 1e-9);
		assertEquals(0.25, ShopMath.itemsPerDay(1000, 1000, 100, 1.0, 1.5), 1e-9);
		// The market level and goods the market does not deal in.
		assertEquals(5.0 * 1.75 * 0.5, ShopMath.itemsPerDay(20, 20, 100, ShopMath.levelFactor(5) * ShopMath.UNLISTED_FACTOR, 1.5), 1e-9);
		// Not for sale, unknown price, too dear.
		assertEquals(0, ShopMath.itemsPerDay(0, 20, 100, 1.0, 1.5));
		assertEquals(0, ShopMath.itemsPerDay(20, 0, 100, 1.0, 1.5));
		assertEquals(0, ShopMath.itemsPerDay(30, 20, 100, 1.0, 1.5));
	}

	@Test
	void levelFactor() {
		assertEquals(0.75, ShopMath.levelFactor(1), 1e-9);
		assertEquals(1.25, ShopMath.levelFactor(3), 1e-9);
		assertEquals(1.75, ShopMath.levelFactor(5), 1e-9);
		assertEquals(1.75, ShopMath.levelFactor(9), 1e-9);
	}

	@Test
	void tierPrices() {
		assertEquals(19, ShopMath.tierPrice(20, ShopMath.Tier.FAST));
		assertEquals(21, ShopMath.tierPrice(20, ShopMath.Tier.NORMAL));
		assertEquals(24, ShopMath.tierPrice(20, ShopMath.Tier.HIGH));
		assertEquals(1, ShopMath.tierPrice(0.2, ShopMath.Tier.FAST));
		assertEquals(33, ShopMath.ratioPrice(30, 1.1));
		// Cheap goods: the three prices still differ.
		assertEquals(2, ShopMath.tierPrice(2.86, ShopMath.Tier.FAST));
		assertEquals(3, ShopMath.tierPrice(2.86, ShopMath.Tier.NORMAL));
		assertEquals(4, ShopMath.tierPrice(2.86, ShopMath.Tier.HIGH));
		assertEquals(1, ShopMath.tierPrice(1, ShopMath.Tier.FAST));
		assertEquals(1, ShopMath.tierPrice(1, ShopMath.Tier.NORMAL));
		assertEquals(2, ShopMath.tierPrice(1, ShopMath.Tier.HIGH));
	}

	@Test
	void salesCarryTheFraction() {
		ShopMath.Sale s = ShopMath.sell(2.5, 1.0, 0, 64);
		assertEquals(2, s.items());
		assertEquals(0.5, s.carry(), 1e-9);
		s = ShopMath.sell(2.5, 1.0, s.carry(), 64);
		assertEquals(3, s.items());
		assertEquals(0.0, s.carry(), 1e-9);
		// A slow item sells once in a while.
		s = ShopMath.sell(0.25, 1.0, 0.8, 10);
		assertEquals(1, s.items());
		assertEquals(0.05, s.carry(), 1e-9);
	}

	@Test
	void salesStopAtTheStock() {
		ShopMath.Sale s = ShopMath.sell(10, 3, 0, 12);
		assertEquals(12, s.items());
		assertEquals(0, s.carry());
		s = ShopMath.sell(10, 1, 0.5, 0);
		assertEquals(0, s.items());
		assertEquals(0, s.carry());
		// Nothing for sale keeps the carry; time going back sells nothing.
		assertEquals(0.4, ShopMath.sell(0, 1, 0.4, 5).carry(), 1e-9);
		assertEquals(0, ShopMath.sell(3, -1, 0.4, 5).items());
	}

	@Test
	void fee() {
		assertEquals(5, ShopMath.fee(100, 0.05));
		assertEquals(95, ShopMath.net(100, 0.05));
		assertEquals(0, ShopMath.fee(100, 0));
		assertEquals(1, ShopMath.fee(10, 0.05)); // 0.5 rounds up
	}
}
