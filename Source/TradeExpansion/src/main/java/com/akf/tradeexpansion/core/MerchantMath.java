package com.akf.tradeexpansion.core;

/**
 * W: the merchant's rank and the price of a regional specialty (design W). Pure functions.
 * <p>
 * A player rises to a rank when every requirement of it is met: the trade volume (copper bought and sold in total), the
 * requests delivered (cargo crates included), the markets traded at and the goods in the encyclopedia. The rank never
 * goes down.
 */
public final class MerchantMath {
	/** Apprentice, peddler, merchant, wealthy merchant, great merchant. */
	public static final int RANKS = 5;
	public static final int TOP = RANKS - 1;

	/** Requirements of each rank (index = rank; rank 0 has none): copper traded, requests, markets, encyclopedia goods. */
	private static final long[] VOLUME = {0, 2_000, 15_000, 80_000, 300_000};
	private static final long[] REQUESTS = {0, 1, 5, 15, 40};
	private static final long[] MARKETS = {0, 2, 3, 5, 8};
	private static final long[] GOODS = {0, 10, 30, 60, 100};

	private MerchantMath() {
	}

	/** What a player has done (lifetime). */
	public record Progress(long volume, long requests, long markets, long goods) {
	}

	/** The requirements of {@code rank}, multiplied by {@code multiplier} (at least 1 each above rank 0, rounded up). */
	public static Progress requirement(int rank, double multiplier) {
		int r = Math.clamp(rank, 0, TOP);
		return new Progress(scale(VOLUME[r], multiplier), scale(REQUESTS[r], multiplier), scale(MARKETS[r], multiplier), scale(GOODS[r], multiplier));
	}

	private static long scale(long value, double multiplier) {
		if (value <= 0) return 0;
		return Math.max(1, (long) Math.ceil(value * multiplier - 1e-9));
	}

	/** Whether {@code progress} meets every requirement of {@code rank}. */
	public static boolean meets(Progress progress, int rank, double multiplier) {
		Progress need = requirement(rank, multiplier);
		return progress.volume() >= need.volume() && progress.requests() >= need.requests() && progress.markets() >= need.markets()
				&& progress.goods() >= need.goods();
	}

	/**
	 * The rank after {@code progress}: the highest rank whose requirements (and those of every rank below) are met, never
	 * lower than {@code current}.
	 */
	public static int rank(Progress progress, int current, double multiplier) {
		int rank = Math.clamp(current, 0, TOP);
		while (rank < TOP && meets(progress, rank + 1, multiplier)) rank++;
		return rank;
	}

	/**
	 * W-3: multiplier of a specialty's price at a market {@code distance} blocks from the nearest market of its origin:
	 * 1 + {@code perThousand} × distance / 1000, at most {@code max}. A negative distance (no market of the origin known)
	 * gives {@code max}.
	 */
	public static double specialtyMultiplier(double distance, double perThousand, double max) {
		double cap = Math.max(1.0, max);
		if (distance < 0) return cap;
		return Math.min(cap, 1.0 + Math.max(0, perThousand) * distance / 1000.0);
	}

	/** W-1: a reward with the rank's bonus share added (rounded down, never less than the reward). */
	public static long withBonus(long reward, double bonus) {
		if (reward <= 0 || bonus <= 0) return reward;
		double raised = Math.floor(reward * (1 + bonus));
		return raised >= Long.MAX_VALUE ? Long.MAX_VALUE : Math.max(reward, (long) raised);
	}
}
