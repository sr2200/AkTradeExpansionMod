package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import java.util.function.IntPredicate;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Design Y-5: what a player alone can earn by moving a share price with their own trading: buy, trade a lot of the guild's
 * goods, sell. Without the noise, campaigns and events (they pay out the same on average); default settings.
 */
class StockPumpTest {
	private static final long INITIAL = 100;
	private static final double FEE = 0.01, SENSITIVITY = 0.05;
	private static final int SHARES = 100, MAX_PERIOD = 12, WARM_UP = 10;

	/** The most copper a day from one guild, trading {@code volume} on the days of a pattern repeated over and over. */
	private static double best(double volume) {
		double floor = StockMath.VOLUME_FLOOR_PRICES * INITIAL;
		double best = 0;
		for (int period = 1; period <= MAX_PERIOD; period++) {
			for (int pattern = 0; pattern < 1 << period; pattern++) {
				int bits = pattern;
				IntPredicate trades = day -> (bits >> day & 1) != 0;
				StockMath.Price now = new StockMath.Price(0, 0);
				double usual = 0;
				long[] price = new long[period];
				for (int day = 0; day < period * WARM_UP; day++) {
					double level = StockMath.volumeLevel(trades.test(day % period) ? volume : 0, floor);
					double move = StockMath.volumeMove(level, usual, SENSITIVITY);
					usual = StockMath.nextUsualLevel(usual, level, 1);
					now = StockMath.next(now, 1, 0, move, 0, 0, 0);
					price[day % period] = StockMath.price(INITIAL, now.log());
				}
				// all shares bought at the cheapest day and sold at the dearest, once a round
				long low = Long.MAX_VALUE, high = 0;
				for (long p : price) {
					low = Math.min(low, p);
					high = Math.max(high, p);
				}
				long gain = SHARES * (high - low) - StockMath.fee(SHARES * high, FEE) - StockMath.fee(SHARES * low, FEE);
				best = Math.max(best, gain / (double) period);
			}
		}
		return best;
	}

	@Test
	void movingAPriceAloneHardlyPays() {
		// Little next to the trading itself (33c, 100c, 200c and 240c), and trading for nothing costs the spread (40%).
		for (double volume : new double[] {1_000, 3_500, 10_000, 100_000}) {
			double gain = best(volume);
			assertTrue(gain < volume * 0.04 && gain < 250, () -> String.format("%.0fc a day of trading earns %.0fc a day from one guild", volume, gain));
		}
	}
}
