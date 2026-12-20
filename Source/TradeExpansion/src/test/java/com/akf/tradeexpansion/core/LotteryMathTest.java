package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LotteryMathTest {
	/** 1 number in 1000 wins the 1st tier, 9 the 2nd and 90 the 3rd. */
	@Test
	void tierCounts() {
		int[] counts = new int[4];
		for (int n = 0; n < LotteryMath.NUMBERS; n++) counts[LotteryMath.tier(n, 427)]++;
		assertEquals(1, counts[1]);
		assertEquals(9, counts[2]);
		assertEquals(90, counts[3]);
		assertEquals(900, counts[0]);
		assertEquals(1, LotteryMath.tier(427, 427));
		assertEquals(2, LotteryMath.tier(927, 427));
		assertEquals(3, LotteryMath.tier(17, 427));
		assertEquals(0, LotteryMath.tier(426, 427));
	}

	/** The fixed prizes and the jackpot share together pay back the payout rate of a ticket. */
	@Test
	void drawnLotteryPaysTheRate() {
		double r = 0.5;
		long price = 100;
		assertEquals(2_000, LotteryMath.secondPrize(price, r));
		assertEquals(200, LotteryMath.thirdPrize(price, r));
		assertEquals(14.0, LotteryMath.jackpotShare(price, r), 1e-9);
		double expected = 9 / 1000.0 * LotteryMath.secondPrize(price, r) + 90 / 1000.0 * LotteryMath.thirdPrize(price, r)
				+ LotteryMath.jackpotShare(price, r);
		assertEquals(price * r, expected, 1e-9);
	}

	/** The jackpot is shared by its winners; nothing is paid without one. */
	@Test
	void jackpotEach() {
		assertEquals(5_000, LotteryMath.jackpotEach(10_001, 2));
		assertEquals(0, LotteryMath.jackpotEach(10_000, 0));
	}

	/** Defaults 100c and 50%: 10,000c, 1,000c, 200c and 100c; the expected prize is the rate. */
	@Test
	void scratchPaysTheRate() {
		assertArrayEquals(new long[] {10_000, 1_000, 200, 100}, LotteryMath.scratchPrizes(100, 0.5));
		double expected = 0;
		for (int i = 0; i < 4; i++) expected += LotteryMath.SCRATCH_CHANCE[i] * LotteryMath.SCRATCH_PRIZE[i];
		assertEquals(1.0, expected, 1e-9);
		assertEquals(1, LotteryMath.scratchTier(0));
		assertEquals(2, LotteryMath.scratchTier(0.005));
		assertEquals(3, LotteryMath.scratchTier(0.05));
		assertEquals(4, LotteryMath.scratchTier(0.2));
		assertEquals(0, LotteryMath.scratchTier(0.25));
		assertEquals(0, LotteryMath.scratchTier(0.999));
	}

	/** Draws fall on the days that are multiples of the interval; going back a whole interval starts over. */
	@Test
	void drawDays() {
		assertEquals(7, LotteryMath.nextDrawDay(0, 7));
		assertEquals(14, LotteryMath.nextDrawDay(7, 7));
		assertEquals(14, LotteryMath.nextDrawDay(13, 7));
		assertEquals(7, LotteryMath.keepDrawDay(Long.MIN_VALUE, 3, 7));
		assertEquals(14, LotteryMath.keepDrawDay(14, 8, 7)); // within the round
		assertEquals(14, LotteryMath.keepDrawDay(14, 7, 7));
		assertEquals(7, LotteryMath.keepDrawDay(14, 2, 7)); // /time set back
	}

	@Test
	void drawnSince() {
		assertTrue(LotteryMath.drawnSince(7, 6, 7)); // drawn this morning
		assertTrue(LotteryMath.drawnSince(5, 3, 7)); // while away
		assertFalse(LotteryMath.drawnSince(6, 6, 7)); // told in the last report
		assertFalse(LotteryMath.drawnSince(8, 6, 7)); // the clock was set back
		assertFalse(LotteryMath.drawnSince(Long.MIN_VALUE, 6, 7)); // drawn before the day was kept
	}
}
