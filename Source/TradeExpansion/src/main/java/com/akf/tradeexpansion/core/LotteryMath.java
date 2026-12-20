package com.akf.tradeexpansion.core;

/**
 * Lottery (design X): tiers and prizes of the drawn lottery and the scratch card, the jackpot share and the draw days.
 * With payout rate {@code r} the expected prize of a ticket (without the jackpot seed) and of a scratch card is
 * {@code price × r}.
 */
public final class LotteryMath {
	/** Ticket numbers are 000–999. */
	public static final int NUMBERS = 1000;

	/** X-2: share of the payout rate that goes to the jackpot (the 2nd and 3rd prizes take the other 0.72). */
	public static final double JACKPOT_SHARE = 0.28;
	/** X-2: prizes of the 2nd and 3rd tier in tickets, per unit of the payout rate (9/1000 × 40 + 90/1000 × 4 = 0.72). */
	public static final double SECOND_PRIZE = 40;
	public static final double THIRD_PRIZE = 4;

	/** X-3: chance and prize (in cards, per unit of the payout rate) of the scratch card's tiers 1 to 4. */
	public static final double[] SCRATCH_CHANCE = {0.001, 0.01, 0.1, 0.1};
	public static final double[] SCRATCH_PRIZE = {200, 20, 4, 2};

	private LotteryMath() {
	}

	/** X-2: tier of {@code number} against the winning number: 1 (all 3 digits), 2 (last 2), 3 (last 1) or 0. */
	public static int tier(int number, int winning) {
		if (number == winning) return 1;
		if (number % 100 == winning % 100) return 2;
		if (number % 10 == winning % 10) return 3;
		return 0;
	}

	/** X-2: prize of the 2nd tier. */
	public static long secondPrize(long ticketPrice, double payoutRate) {
		return Math.round(ticketPrice * SECOND_PRIZE * payoutRate);
	}

	/** X-2: prize of the 3rd tier. */
	public static long thirdPrize(long ticketPrice, double payoutRate) {
		return Math.round(ticketPrice * THIRD_PRIZE * payoutRate);
	}

	/** X-2: what one ticket sold adds to the jackpot (fractions of a copper are kept by the caller). */
	public static double jackpotShare(long ticketPrice, double payoutRate) {
		return ticketPrice * JACKPOT_SHARE * payoutRate;
	}

	/** X-2: the jackpot each 1st-tier ticket gets ({@code winners} > 0); the remainder stays in the pool. */
	public static long jackpotEach(long jackpot, int winners) {
		return winners <= 0 ? 0 : jackpot / winners;
	}

	/** X-3: prizes of the scratch card's tiers 1 to 4. */
	public static long[] scratchPrizes(long cardPrice, double payoutRate) {
		long[] prizes = new long[SCRATCH_PRIZE.length];
		for (int i = 0; i < prizes.length; i++) prizes[i] = Math.round(cardPrice * SCRATCH_PRIZE[i] * payoutRate);
		return prizes;
	}

	/** X-3: tier (1–4, or 0 for a blank) of a scratch card for a uniform random {@code u} in [0, 1). */
	public static int scratchTier(double u) {
		double edge = 0;
		for (int i = 0; i < SCRATCH_CHANCE.length; i++) {
			edge += SCRATCH_CHANCE[i];
			if (u < edge) return i + 1;
		}
		return 0;
	}

	/** X-2: the first day after {@code today} that is a multiple of {@code interval} days. */
	public static long nextDrawDay(long today, int interval) {
		int i = Math.max(1, interval);
		return (Math.floorDiv(today, i) + 1) * i;
	}

	/**
	 * X-2: the draw day to keep: {@code nextDraw} unless the clock went back by a whole interval or more (then counted
	 * again from today), or {@code nextDraw} is unset ({@code Long.MIN_VALUE}).
	 */
	public static long keepDrawDay(long nextDraw, long today, int interval) {
		if (nextDraw == Long.MIN_VALUE || today < nextDraw - Math.max(1, interval)) return nextDrawDay(today, interval);
		return nextDraw;
	}

	/**
	 * T-2 (v1.33): a round drawn on {@code drawDay} is news in a morning report sent today after the last one of
	 * {@code lastReport}: drawn after that report and not after today ({@code Long.MIN_VALUE}: the day is not known).
	 */
	public static boolean drawnSince(long drawDay, long lastReport, long today) {
		return drawDay != Long.MIN_VALUE && drawDay > lastReport && drawDay <= today;
	}
}
