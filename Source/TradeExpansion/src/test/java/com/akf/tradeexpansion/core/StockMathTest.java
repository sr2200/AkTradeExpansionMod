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

	/** Y-2 (v2.07): goods already cheap (or dear) when the campaign begins do not change its score. */
	@Test
	void thePriceBeforeTheCampaignDoesNotCount() {
		double tau = 8;
		double expected = StockMath.expectedPressure(tau, 2, 0.25, 10, 13, 10 * T);
		for (double before : new double[] {-5, 0, 5}) {
			for (boolean buying : new boolean[] {true, false}) {
				double pressure = before + (buying ? -expected : expected);
				assertEquals(before, StockMath.pressureBefore(buying, pressure, expected), 1e-9);
				assertEquals(0, StockMath.score(buying, pressure - StockMath.pressureBefore(buying, pressure, expected), tau, expected, 0.3), 1e-9);
			}
		}
	}

	/** After the last push the expectation only recovers. */
	@Test
	void expectedAfterTheEnd() {
		double before = StockMath.expectedPressure(8, 2, 0.25, 10, 13, 12 * T);
		double after = StockMath.expectedPressure(8, 2, 0.25, 10, 13, 13 * T);
		assertEquals(before * RivalMath.dailyRetention(2), after, 1e-9);
		assertEquals(0, StockMath.expectedPressure(8, 2, 0.25, 10, 13, 9 * T), 1e-12);
	}

	private static StockMath.Price price(double value, double log) {
		return new StockMath.Price(value, log);
	}

	/** Y-2 (v2.19): the price goes back to the value (10% a day), the value to the initial price (2% a day). */
	@Test
	void thePriceGoesBackToTheValue() {
		StockMath.Price next = StockMath.next(price(0.5, 0.7), 1, 0, 0, 0, 0, 0);
		assertEquals(0.98 * 0.5, next.value(), 1e-12);
		assertEquals(0.98 * 0.5 + 0.9 * 0.2, next.log(), 1e-12);
		assertEquals(0.5, Math.pow(StockMath.VALUE_KEEP, 34), 0.01); // half of it in 34 days
		StockMath.Price once = StockMath.next(price(0.5, 0.7), 3, 0, 0, 0, 0, 0);
		StockMath.Price day = price(0.5, 0.7);
		for (int i = 0; i < 3; i++) day = StockMath.next(day, 1, 0, 0, 0, 0, 0);
		assertEquals(day.value(), once.value(), 1e-12);
		assertEquals(day.log(), once.log(), 1e-12);
	}

	/** Y-2 (v2.19): 30% of a campaign's move stays in the value; events and the trading volume do not. */
	@Test
	void whatStaysInTheValue() {
		StockMath.Price campaign = StockMath.next(price(0, 0), 1, 0.1, 0, 0, 0, 0);
		assertEquals(0.03, campaign.value(), 1e-12);
		assertEquals(0.1, campaign.log(), 1e-12);
		StockMath.Price event = StockMath.next(price(0, 0), 1, 0, 0.06, 0, 0, 0);
		assertEquals(0, event.value(), 1e-12);
		assertEquals(0.06, event.log(), 1e-12);
	}

	/** Y-2: the noise grows with √days, is {@code volatility} in all, and the price stays within 0.1 to 10 times. */
	@Test
	void noiseAndLimits() {
		assertEquals(1, Math.hypot(StockMath.PRICE_NOISE, StockMath.VALUE_NOISE), 1e-12);
		StockMath.Price noise = StockMath.next(price(0, 0), 4, 0, 0, 0.03, 1, 0.5);
		assertEquals(0.03 * 2 * 0.6 * 0.5, noise.value(), 1e-12);
		assertEquals(0.03 * 2 * (0.8 + 0.6 * 0.5), noise.log(), 1e-12);
		assertEquals(StockMath.MAX_LOG, StockMath.next(price(2, 2), 1, 5, 0, 0, 0, 0).log(), 1e-9);
		assertEquals(100, StockMath.price(100, 0));
		assertEquals(1_000, StockMath.price(100, StockMath.MAX_LOG));
		assertEquals(1, StockMath.price(1, -StockMath.MAX_LOG));
	}

	/** Y-7: the dividend is rounded down; days are counted whole, also over several days or below 0. */
	@Test
	void dividends() {
		assertEquals(100, StockMath.dividend(100, 100, 0.01));
		assertEquals(9, StockMath.dividend(9, 109, 0.01)); // 9.81
		assertEquals(0, StockMath.dividend(1, 99, 0.01));
		assertEquals(0, StockMath.dividend(100, 100, 0));
		assertEquals(0, StockMath.dividend(0, 100, 0.01));
		assertEquals(1, StockMath.dividendDays(14, 1, 7));
		assertEquals(0, StockMath.dividendDays(15, 1, 7));
		assertEquals(1, StockMath.dividendDays(15, 2, 7));
		assertEquals(2, StockMath.dividendDays(21, 14, 7));
		assertEquals(StockMath.MAX_DAYS, StockMath.dividendDays(100, 1_000, 1)); // no more days than the prices moved for
		assertEquals(1, StockMath.dividendDays(-7, 1, 7));
		assertEquals(7, StockMath.daysToDividend(14, 7));
		assertEquals(1, StockMath.daysToDividend(20, 7));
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

	/** Y-6: the purse of a clerk also pays the clerk (rounded down). */
	@Test
	void sharesForClerk() {
		assertEquals(10, StockMath.sharesForClerk(1_040, 100, 0.02, 0.02, 100)); // 1,000 + 20 + 20
		assertEquals(9, StockMath.sharesForClerk(1_039, 100, 0.02, 0.02, 100));
		assertEquals(4, StockMath.sharesForClerk(1_040, 100, 0.02, 0.02, 4));
		assertEquals(1, StockMath.sharesForClerk(12, 11, 0.02, 0.02, 100)); // fee 1 (up), pay 0 (down)
		assertEquals(0, StockMath.sharesForClerk(11, 11, 0.02, 0.02, 100));
		assertEquals(0, StockMath.sharesForClerk(1_040, 100, 0.02, 0.02, 0));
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
		double usual = StockMath.volumeLevel(3_000, floor);
		assertEquals(Math.log(2.5), usual, 1e-12);
		assertEquals(0, StockMath.volumeMove(StockMath.volumeLevel(3_000, floor), usual, 0.05), 1e-12);
		assertEquals(0.05 * Math.log(7_000.0 / 4_000),
				StockMath.volumeMove(StockMath.volumeLevel(5_000, floor), StockMath.volumeLevel(2_000, floor), 0.05), 1e-12);
		assertEquals(0.05, StockMath.volumeMove(StockMath.volumeLevel(100_000, floor), 0, 0.05), 1e-12);
		assertEquals(-0.05, StockMath.volumeMove(0, StockMath.volumeLevel(100_000, floor), 0.05), 1e-12);
		assertTrue(StockMath.volumeMove(StockMath.volumeLevel(200, floor), 0, 0.05) < 0.005, "a small trade of a quiet guild");
		assertEquals(0, StockMath.volumeMove(StockMath.volumeLevel(100_000, floor), 0, 0), 1e-12);
	}

	/** Y-5 (v1.26): the usual level moves a quarter of the clamped deviation a day, further for several days. */
	@Test
	void nextUsualLevel() {
		assertEquals(0.25 * 0.5, StockMath.nextUsualLevel(0, 0.5, 1), 1e-12);
		assertEquals(0.25, StockMath.nextUsualLevel(0, 3, 1), 1e-12); // clamped to 1
		assertEquals(1 - 0.25, StockMath.nextUsualLevel(1, 0, 1), 1e-12);
		assertEquals(0.5 * (1 - Math.pow(0.75, 3)), StockMath.nextUsualLevel(0, 0.5, 3), 1e-12);
		assertEquals(StockMath.nextUsualLevel(0, 0.5, StockMath.MAX_DAYS), StockMath.nextUsualLevel(0, 0.5, 100), 1e-12);
	}

	/**
	 * Y-5 (v1.26): however unevenly a player trades (now and then a lot, or every day a little), the volume moves average
	 * out to nothing: the long-run mean log price stays at 0.
	 */
	@Test
	void volumeMovesAverageOut() {
		double floor = 2_000;
		double[][] patterns = {{1, 2_000}, {0.5, 2_000}, {0.3, 5_000}, {0.2, 20_000}, {0.1, 50_000}, {0.05, 200_000}};
		java.util.Random random = new java.util.Random(42);
		for (double[] pattern : patterns) {
			StockMath.Price price = price(0, 0);
			double usual = 0, sum = 0;
			int days = 200_000, counted = 0;
			for (int d = 0; d < days; d++) {
				double volume = random.nextDouble() < pattern[0] ? pattern[1] * (0.5 + random.nextDouble()) : 0;
				double level = StockMath.volumeLevel(volume, floor);
				price = StockMath.next(price, 1, 0, StockMath.volumeMove(level, usual, 0.05), 0, 0, 0);
				usual = StockMath.nextUsualLevel(usual, level, 1);
				if (d >= 1_000) {
					sum += price.log();
					counted++;
				}
			}
			assertEquals(0, sum / counted, 0.005, "mean log price for trades on " + pattern[0] + " of days of " + pattern[1]);
		}
	}

	/** Y-2 (v1.26): the expected pressure is weakened by the center's weight and capped at the limit pushed towards. */
	@Test
	void reachablePressure() {
		assertEquals(2, StockMath.reachablePressure(2, 1, 10), 1e-12);
		assertEquals(2, StockMath.reachablePressure(-2, 1, 10), 1e-12);
		assertEquals(1.2, StockMath.reachablePressure(2, 0.6, 10), 1e-12); // a watchtower at the center
		assertEquals(1.5, StockMath.reachablePressure(2, 1, 1.5), 1e-12); // the pressure limit
		assertEquals(0, StockMath.reachablePressure(2, 0, 10), 1e-12);
		// a campaign held back by a watchtower as the center feels it scores 0, not below
		double expected = StockMath.reachablePressure(2, 0.6, 10);
		assertEquals(0, StockMath.score(true, -1.2, 8, expected, 0.3), 1e-12);
		assertEquals(0, StockMath.score(false, 1.5, 8, StockMath.reachablePressure(2, 1, 1.5), 0.3), 1e-12);
	}

	/** Y-5: the usual volume moves a quarter of the way a day, and further for several days. */
	@Test
	void nextUsualVolume() {
		assertEquals(250, StockMath.nextUsualVolume(0, 1_000, 1), 1e-9);
		assertEquals(1_000 - 750 * 0.75, StockMath.nextUsualVolume(250, 1_000, 1), 1e-9);
		assertEquals(1_000 * (1 - Math.pow(0.75, 3)), StockMath.nextUsualVolume(0, 1_000, 3), 1e-9);
		assertEquals(StockMath.nextUsualVolume(0, 1_000, StockMath.MAX_DAYS), StockMath.nextUsualVolume(0, 1_000, 100), 1e-9);
	}

	@Test
	void priceAgo() {
		java.util.List<Long> history = java.util.List.of(90L, 100L, 110L);
		assertEquals(100, StockMath.priceAgo(history, 110, 1));
		assertEquals(90, StockMath.priceAgo(history, 110, 2));
		assertEquals(90, StockMath.priceAgo(history, 110, 5)); // older than the record: the oldest kept
		assertEquals(110, StockMath.priceAgo(history, 110, 0));
		assertEquals(120, StockMath.priceAgo(java.util.List.of(), 120, 1));
	}

	@Test
	void expectedImpactIsTheMiddle() {
		assertEquals(0.3, StockMath.expectedImpact(0.2, 0.4), 1e-12);
	}
}
