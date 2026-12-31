package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Design Y-2 / Y-7: what holding shares brings over a long time with the default settings, fees and dividends included (the
 * noise and campaigns of random strength; market events and the volume average out).
 */
class StockHoldTest {
	private static final double FEE = 0.01, RATE = 0.01, NOISE = 0.03;
	private static final int EVERY = 7, SHARES = 100, DAYS = 400_000;

	@Test
	void holdingPaysALittleAndTheDividendTrickDoesNot() {
		Random random = new Random(7);
		long[] price = new long[DAYS], value = new long[DAYS];
		StockMath.Price now = new StockMath.Price(0, 0);
		for (int d = 0; d < DAYS; d++) {
			double campaign = random.nextInt(16) == 0 ? Math.log((1.15 + 0.2 * random.nextDouble()) / 1.25) : 0;
			now = StockMath.next(now, 1, campaign, 0, NOISE, random.nextGaussian(), random.nextGaussian());
			price[d] = StockMath.price(100, now.log());
			value[d] = StockMath.price(100, now.value());
		}
		long[] sorted = price.clone();
		java.util.Arrays.sort(sorted);
		assertTrue(sorted[DAYS / 10] >= 80 && sorted[DAYS / 2] >= 97 && sorted[DAYS / 2] <= 103 && sorted[DAYS * 9 / 10] <= 125,
				() -> "prices " + sorted[DAYS / 10] + " / " + sorted[DAYS / 2] + " / " + sorted[DAYS * 9 / 10]);
		assertTrue(sorted[0] > 30 && sorted[DAYS - 1] < 330, () -> "prices from " + sorted[0] + " to " + sorted[DAYS - 1]);
		double month = hold(price, value, 30, 1);
		assertTrue(month > 0.015 && month < 0.05, () -> String.format("holding for 30 days brings %.2f%%", 100 * month));
		double week = hold(price, value, 7, 1);
		assertTrue(week < 0.005, () -> String.format("holding for 7 days brings %.2f%%", 100 * week));
		// Bought the day before a dividend, sold on the day itself: the two fees cost more.
		double trick = hold(price, value, 1, EVERY);
		assertTrue(trick < -0.005, () -> String.format("buying for the dividend day brings %.2f%%", 100 * trick));
	}

	/** The mean gain, as a share of what was paid, of holding for {@code days} days; bought every {@code step} days, the day before a dividend first. */
	private static double hold(long[] price, long[] value, int days, int step) {
		double sum = 0;
		int count = 0;
		for (int d = EVERY - 1; d + days < DAYS; d += step) {
			long paid = SHARES * price[d] + StockMath.fee(SHARES * price[d], FEE);
			long got = SHARES * price[d + days] - StockMath.fee(SHARES * price[d + days], FEE);
			for (int t = d + 1; t <= d + days; t++) if (StockMath.dividendDays(t, 1, EVERY) > 0) got += StockMath.dividend(SHARES, value[t], RATE);
			sum += (got - paid) / (double) paid;
			count++;
		}
		return sum / count;
	}
}
