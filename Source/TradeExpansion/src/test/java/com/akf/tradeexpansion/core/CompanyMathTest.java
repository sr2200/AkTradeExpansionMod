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

	/** v2.05: the 2,000 points of one full day: influential at a small village, leading nowhere. */
	@Test
	void oneFullDayDoesNotLead() {
		double[] shares = {0.44, 0.36, 0.29, 0.24, 0.20};
		int[] tiers = {2, 2, 1, 1, 1};
		for (int level = 1; level <= 5; level++) {
			double share = CompanyMath.share(2_000, CompanyMath.rivalPoints(level, 1));
			assertEquals(shares[level - 1], share, 0.006, "level " + level);
			assertEquals(tiers[level - 1], CompanyMath.tier(share), "level " + level);
		}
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

	/** AF-5: the goal is the middle good's sales times the kinds the level allows, and the fee is at most half of it. */
	@Test
	void matchGoals() {
		assertEquals(0, CompanyMath.matchGoal(java.util.List.of(), java.util.List.of(900L), 5, 1, 1));
		assertEquals(1_500, CompanyMath.matchGoal(java.util.List.of(100L, 500L, 90_000L), java.util.List.of(), 5, 1, 1), "one dear good does not raise it");
		java.util.List<Long> many = java.util.Collections.nCopies(30, 300L);
		assertEquals(600, CompanyMath.matchGoal(many, java.util.List.of(), 1, 0.5, 1));
		assertEquals(1_200, CompanyMath.matchGoal(many, java.util.List.of(), 5, 0.5, 1));
		// v2.38: at most 65% of all the goods; the difficulty still counts on top
		assertEquals(1_300, CompanyMath.matchGoal(java.util.List.of(200L, 900L, 900L), java.util.List.of(), 5, 0.9, 1));
		assertEquals(2_600, CompanyMath.matchGoal(java.util.List.of(200L, 900L, 900L), java.util.List.of(), 5, 0.9, 2));
		// ... and a tenth of the goods hard to get: leather, gunpowder and rotten flesh with phantom membranes at a level 5 market
		assertEquals(1_160, CompanyMath.matchGoal(java.util.List.of(895L, 597L, 160L), java.util.List.of(873L), 5, 0.6, 1));
		assertEquals(500, CompanyMath.matchFee(500, 1, 6_000));
		assertEquals(2_500, CompanyMath.matchFee(500, 5, 6_000));
		assertEquals(370, CompanyMath.matchFee(500, 5, 750));
	}

	@Test
	void easySalesGrowWithTheDays() {
		GoodParams p = new GoodParams(16, 32, 0.2, 32, 64, 16, 0.2, 5);
		long day = CompanyMath.easySales(p, 1, 1), week = CompanyMath.easySales(p, 7, 1);
		assertTrue(day > 100 && day < 32 * 16, "a day: " + day);
		assertTrue(week > 2 * day && week < 7 * day, "a week: " + week);
		// a price that never moves and a market that is never full: still an end
		assertEquals(1_000 * 14, CompanyMath.easySales(new GoodParams(16, 32, 0.2, 32, 1e9, 16, 1, 1), 1, 1));
	}

	@Test
	void guildSellsOnceADay() {
		assertEquals(0, CompanyMath.guildSales(7_000, DAY - 1, 7 * DAY));
		assertEquals(1_000, CompanyMath.guildSales(7_000, DAY, 7 * DAY));
		assertEquals(6_000, CompanyMath.guildSales(7_000, 7 * DAY - 1, 7 * DAY));
		assertEquals(7_000, CompanyMath.guildSales(7_000, 8 * DAY, 7 * DAY));
		assertEquals(7, CompanyMath.daysLeft(0, 7 * DAY));
		assertEquals(1, CompanyMath.daysLeft(7 * DAY - 1, 7 * DAY));
		assertEquals(0, CompanyMath.daysLeft(8 * DAY, 7 * DAY));
	}

	/** AF-8: each rank needs everything of it, a rank is never lost, and several can be reached at once. */
	@Test
	void ranks() {
		assertEquals(1, CompanyMath.rank(1, 2, 1, 1, 0));
		assertEquals(1, CompanyMath.rank(1, 1, 1, 0, 1));
		assertEquals(2, CompanyMath.rank(1, 2, 1, 0, 1));
		assertEquals(2, CompanyMath.rank(2, 1, 0, 0, 0));
		assertEquals(2, CompanyMath.rank(2, 4, 4, 0, 3));
		assertEquals(3, CompanyMath.rank(2, 4, 1, 1, 3));
		assertEquals(4, CompanyMath.rank(1, 5, 3, 3, 5));
		assertEquals(4, CompanyMath.rank(4, 0, 0, 0, 0));
		assertEquals(1, CompanyMath.rank(0, 0, 0, 0, 0));
	}

	@Test
	void ordersAndPolicies() {
		assertEquals(32, CompanyMath.orderQuantity(32, 0));
		assertEquals(48, CompanyMath.orderQuantity(32, 1));
		assertEquals(1, CompanyMath.orderQuantity(0.4, 0));
		// v2.39: an order pays at most so much: golden carrots, golden apples, a diamond chestplate, leather
		assertEquals(8, CompanyMath.orderUnits(18, 237.5, CompanyMath.ORDER_MAX_REWARD));
		assertEquals(1, CompanyMath.orderUnits(5, 2_000, CompanyMath.ORDER_MAX_REWARD));
		assertEquals(0, CompanyMath.orderUnits(5, 9_000, CompanyMath.ORDER_MAX_REWARD));
		assertEquals(40, CompanyMath.orderUnits(40, 37.5, CompanyMath.ORDER_MAX_REWARD));
		assertEquals(0, CompanyMath.policyDays(Long.MIN_VALUE, 3));
		assertEquals(5, CompanyMath.policyDays(3, 3));
		assertEquals(1, CompanyMath.policyDays(3, 7));
		assertEquals(0, CompanyMath.policyDays(3, 8));
		assertEquals(0, CompanyMath.policyDays(9, 3)); // the clock was set back
	}

	/** AF-5: both ends of an offer and a match. */
	@Test
	void daysLeftCountTheLastOne() {
		assertEquals(3, CompanyMath.daysLeft(0, 72_000));
		assertEquals(3, CompanyMath.daysLeft(23_999, 72_000));
		assertEquals(2, CompanyMath.daysLeft(24_000, 72_000));
		assertEquals(1, CompanyMath.daysLeft(71_999, 72_000));
		assertEquals(0, CompanyMath.daysLeft(72_000, 72_000));
		assertEquals(0, CompanyMath.daysLeft(90_000, 72_000));
	}

	/** AF-8: several ranks at once, and none is left out when only a later one is reached. */
	@Test
	void ranksGoUpTogetherButInOrder() {
		assertEquals(4, CompanyMath.rank(1, 5, 3, 3, 5));
		assertEquals(1, CompanyMath.rank(1, 5, 3, 3, 0));
		assertEquals(3, CompanyMath.rank(1, 5, 3, 2, 5));
		assertEquals(4, CompanyMath.rank(4, 0, 0, 0, 0)); // never lower
		int[] needs = CompanyMath.rankNeeds(3);
		needs[0] = 0;
		assertEquals(4, CompanyMath.rankNeeds(3)[0]); // a copy
	}
}
