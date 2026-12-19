package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StockMathTest {
	private static final long T = PriceModel.TICKS_PER_DAY;

	/** A campaign of exactly the expected strength scores 0 on every day; a stronger one scores more. */
	@Test
	void scoreAgainstMiddleStrength() {
		double tau = 8, h = 2, m0 = 0.25;
		for (int k = 0; k < 3; k++) {
			long now = (10 + k) * T;
			double expected = StockMath.expectedPressure(tau, h, m0, 10, 13, now);
			double atExpected = -RivalMath.pressureAfter(tau, h, m0, 3, k); // buying makes X negative
			assertEquals(0, StockMath.score(true, atExpected, tau, expected, 0.3), 1e-9, "day " + k);
			double strong = -RivalMath.pressureAfter(tau, h, 0.35, 3, k);
			assertTrue(StockMath.score(true, strong, tau, expected, 0.3) > 0, "a strong campaign on day " + k);
			// selling off: X positive is the guild's way
			assertEquals(0, StockMath.score(false, -atExpected, tau, expected, 0.3), 1e-9);
		}
		// on the last day a campaign of m = 0.35 is ln(1.35 / 1.25) ahead
		double expected = StockMath.expectedPressure(tau, h, m0, 10, 13, 12 * T);
		double s = StockMath.score(true, -RivalMath.pressureAfter(tau, h, 0.35, 3, 2), tau, expected, 0.3);
		assertEquals(Math.log(1.35 / 1.25), s, 1e-9);
	}

	/** A player working against the guild drives the score down to the cap. */
	@Test
	void scoreIsCapped() {
		assertEquals(-0.3, StockMath.score(true, 50, 8, 1, 0.3), 1e-9);
		assertEquals(0.3, StockMath.score(true, -50, 8, 1, 0.3), 1e-9);
	}

	/** After the last push the expectation only recovers. */
	@Test
	void expectedAfterTheEnd() {
		double before = StockMath.expectedPressure(8, 2, 0.25, 10, 13, 12 * T);
		double after = StockMath.expectedPressure(8, 2, 0.25, 10, 13, 13 * T);
		assertEquals(before * RivalMath.dailyRetention(2), after, 1e-9);
		assertEquals(0, StockMath.expectedPressure(8, 2, 0.25, 10, 13, 9 * T), 1e-12);
	}

	@Test
	void logPriceMoves() {
		assertEquals(0.1, StockMath.nextLog(0, 1, 0.1, 1, 0.02, 0), 1e-9);
		assertEquals(0.95 * 0.5, StockMath.nextLog(0.5, 1, 0, 1, 0.02, 0), 1e-9);
		assertEquals(0.02 * 2, StockMath.nextLog(0, 4, 0, 1, 0.02, 1), 1e-9);
		assertEquals(StockMath.MAX_LOG, StockMath.nextLog(2, 1, 5, 1, 0, 0), 1e-9);
		assertEquals(100, StockMath.price(100, 0));
		assertEquals(1_000, StockMath.price(100, StockMath.MAX_LOG));
		assertEquals(1, StockMath.price(1, -StockMath.MAX_LOG));
	}

	@Test
	void feeAndCost() {
		assertEquals(2, StockMath.fee(100, 0.02));
		assertEquals(3, StockMath.fee(101, 0.02));
		assertEquals(0, StockMath.fee(100, 0));
		assertEquals(250, StockMath.costOf(1_000, 4, 1));
		assertEquals(1_000, StockMath.costOf(1_000, 4, 4));
		assertEquals(0, StockMath.costOf(1_000, 0, 1));
	}

	/** "1,000c分": the most shares whose price and fee fit the budget, within the room left under the limit. */
	@Test
	void sharesForBudget() {
		assertEquals(9, StockMath.sharesFor(1_000, 100, 0.02, 100)); // 10 would be 1,020c
		assertEquals(10, StockMath.sharesFor(1_020, 100, 0.02, 100));
		assertEquals(10, StockMath.sharesFor(1_000, 100, 0, 100));
		assertEquals(3, StockMath.sharesFor(1_000, 100, 0.02, 3)); // the limit
		assertEquals(0, StockMath.sharesFor(1_000, 1_000, 0.02, 100)); // 1 share costs 1,020c
		assertEquals(0, StockMath.sharesFor(1_000, 100, 0.02, 0));
		assertEquals(0, StockMath.sharesFor(0, 100, 0.02, 100));
		assertEquals(97, StockMath.sharesFor(10_000, 101, 0.02, 100)); // 97 × 101 = 9,797 + 196 = 9,993
	}
	/** Y-4: half on the forecast day (when told), the rest on the first day; nothing earlier. */
	@Test
	void eventFraction() {
		assertEquals(0, StockMath.eventFraction(8, 10, true));
		assertEquals(0.5, StockMath.eventFraction(9, 10, true));
		assertEquals(0, StockMath.eventFraction(9, 10, false));
		assertEquals(1, StockMath.eventFraction(10, 10, true));
		assertEquals(1, StockMath.eventFraction(14, 10, false));
	}

	/** Y-5: more than usual moves up, less down, within ±sensitivity; the floor keeps small volumes small. */
	@Test
	void volumeMove() {
		double floor = 2_000;
		assertEquals(0, StockMath.volumeMove(3_000, 3_000, floor, 0.05), 1e-12);
		assertEquals(0.05 * Math.log(7_000.0 / 4_000), StockMath.volumeMove(5_000, 2_000, floor, 0.05), 1e-12);
		assertEquals(0.05, StockMath.volumeMove(100_000, 0, floor, 0.05), 1e-12);
		assertEquals(-0.05, StockMath.volumeMove(0, 100_000, floor, 0.05), 1e-12);
		assertTrue(StockMath.volumeMove(200, 0, floor, 0.05) < 0.005, "a small trade of a quiet guild");
		assertEquals(0, StockMath.volumeMove(100_000, 0, floor, 0), 1e-12);
	}

	/** Y-5: the usual volume moves a quarter of the way a day, and further for several days. */
	@Test
	void nextUsualVolume() {
		assertEquals(250, StockMath.nextUsualVolume(0, 1_000, 1), 1e-9);
		assertEquals(1_000 - 750 * 0.75, StockMath.nextUsualVolume(250, 1_000, 1), 1e-9);
		assertEquals(1_000 * (1 - Math.pow(0.75, 3)), StockMath.nextUsualVolume(0, 1_000, 3), 1e-9);
		assertEquals(StockMath.nextUsualVolume(0, 1_000, StockMath.MAX_DAYS), StockMath.nextUsualVolume(0, 1_000, 100), 1e-9);
	}

	/** Y-2 (v1.24): the extra move is added as it is. */
	@Test
	void nextLogWithExtra() {
		assertEquals(0.1 * 0.95 + 0.2 + 0.04, StockMath.nextLog(0.1, 1, 0.2, 1, 0.04, 0, 0), 1e-12);
		assertEquals(StockMath.nextLog(0.1, 2, 0.2, 1, 0.02, 1), StockMath.nextLog(0.1, 2, 0.2, 1, 0, 0.02, 1), 1e-12);
	}
}
