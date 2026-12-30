package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** AF: trade points, shares and costs of a player's company. */
class CompanyMathTest {
	private static final long DAY = PriceModel.TICKS_PER_DAY;

	@Test
	void pointsHalveInTenDays() {
		assertEquals(500, CompanyMath.decay(1000, 10 * DAY, 10), 1e-9);
		assertEquals(1000, CompanyMath.decay(1000, 10 * DAY, 0), 1e-9);
		assertEquals(1000, CompanyMath.decay(1000, -DAY, 10), 1e-9, "a clock set back takes nothing");
		assertEquals(CompanyMath.decay(1000, 7 * DAY, 10), CompanyMath.decay(CompanyMath.decay(1000, 3 * DAY, 10), 4 * DAY, 10), 1e-9);
	}

	@Test
	void atMostTheDaysCap() {
		assertEquals(300, CompanyMath.accepted(300, 0, 2000));
		assertEquals(100, CompanyMath.accepted(300, 1900, 2000));
		assertEquals(0, CompanyMath.accepted(300, 2500, 2000));
	}

	/** Design AF-4: at a level 5 village, leaving it to clerk and shop settles near 21%, selling 400c a day oneself near 50%. */
	@Test
	void sharesOfTheDesign() {
		double idle = 408 * CompanyMath.STAFF + 415 * CompanyMath.SHOP;
		assertEquals(0.21, settled(idle), 0.01);
		assertEquals(1, CompanyMath.tier(settled(idle)));
		double active = idle + 400 * CompanyMath.SELL;
		assertEquals(0.50, settled(active), 0.01);
		assertEquals(3, CompanyMath.tier(settled(active)));
	}

	private static double settled(double perDay) {
		double points = 0;
		for (int day = 0; day < 200; day++) points = CompanyMath.decay(points, DAY, 10) + perDay;
		return CompanyMath.share(points, CompanyMath.rivalPoints(5, 1));
	}

	@Test
	void tiersAndTheWayThere() {
		assertEquals(0, CompanyMath.tier(0.0999));
		assertEquals(1, CompanyMath.tier(0.10));
		assertEquals(2, CompanyMath.tier(0.30));
		assertEquals(3, CompanyMath.tier(1));
		for (double own : new double[] {0, 50, 900, 3000}) {
			long missing = CompanyMath.toNextTier(own, 8000);
			int tier = CompanyMath.tier(CompanyMath.share(own, 8000));
			assertEquals(tier + 1, CompanyMath.tier(CompanyMath.share(own + missing + 1e-6, 8000)), "from " + own);
			assertEquals(tier, CompanyMath.tier(CompanyMath.share(own + missing - 1.5, 8000)), "one less from " + own);
		}
		assertEquals(0, CompanyMath.toNextTier(9000, 8000));
		assertEquals(0, CompanyMath.share(0, 0));
		assertEquals(1, CompanyMath.share(5, 0));
	}

	@Test
	void splitKeepsTheTotal() {
		double[] parts = CompanyMath.split(8000, new int[] {3, 0, 1});
		assertArrayEquals(new double[] {6000, 0, 2000}, parts, 1e-9);
		assertArrayEquals(new double[] {0, 0}, CompanyMath.split(8000, new int[] {0, 0}));
	}

	@Test
	void branches() {
		assertEquals(2000, CompanyMath.branchCost(2000, 0));
		assertEquals(6000, CompanyMath.branchCost(2000, 2));
		assertEquals(2, CompanyMath.branchLimit(true, 1, 8));
		assertEquals(8, CompanyMath.branchLimit(true, 4, 8));
		assertEquals(8, CompanyMath.branchLimit(false, 0, 8));
		assertEquals(3, CompanyMath.branchLimit(true, 4, 3));
		assertEquals(0, CompanyMath.extraStaff(1, 2));
		assertEquals(3, CompanyMath.extraStaff(7, 2));
		assertEquals(0, CompanyMath.extraStaff(7, 0));
	}
}
