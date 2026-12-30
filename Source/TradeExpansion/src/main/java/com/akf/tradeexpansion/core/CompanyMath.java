package com.akf.tradeexpansion.core;

/**
 * A player's company (design AF): the trade points it has at a village, its share against the rival guilds, and what its
 * branches cost. No Minecraft types.
 */
public final class CompanyMath {
	/** AF-4: trade points for each copper of a trade, by who made it and how. */
	public static final double SELL = 1.0;
	public static final double SELL_SHORTAGE = 2.0;
	public static final double BUY = 0.5;
	public static final double REQUEST = 2.0;
	public static final double SHOP = 0.25;
	public static final double STAFF = 0.1;

	/** AF-4: points of all rival guilds together at a market of level 1..5. */
	private static final double[] RIVAL_POINTS = {1_000, 2_000, 3_500, 5_500, 8_000};
	/** AF-4: shares from which the company is known (1), influential (2) and leading (3) at a village. */
	private static final double[] TIERS = {0.10, 0.30, 0.50};
	/** AF-3: branches (the headquarters too) by the merchant's rank. */
	private static final int[] BRANCHES = {2, 2, 4, 6, 8};

	private CompanyMath() {
	}

	/** {@code points} after {@code ticks}, halving every {@code halfLifeDays} (0: never). A clock set back takes nothing. */
	public static double decay(double points, long ticks, double halfLifeDays) {
		if (ticks <= 0 || halfLifeDays <= 0) return points;
		return points * Math.pow(0.5, ticks / (halfLifeDays * PriceModel.TICKS_PER_DAY));
	}

	/** What of {@code points} still counts today, with {@code today} points already made and at most {@code cap} a day. */
	public static double accepted(double points, double today, double cap) {
		return Math.max(0, Math.min(points, cap - today));
	}

	/** The points of all rival guilds together at a market of {@code level}. */
	public static double rivalPoints(int level, double strength) {
		return RIVAL_POINTS[Math.clamp(level, 1, RIVAL_POINTS.length) - 1] * strength;
	}

	/** The share of {@code own} points against {@code rest} (everyone else's), 0..1. */
	public static double share(double own, double rest) {
		return own <= 0 ? 0 : own / (own + Math.max(0, rest));
	}

	/** 0 (newcomer), 1 (known), 2 (influential) or 3 (leading). */
	public static int tier(double share) {
		int tier = 0;
		while (tier < TIERS.length && share >= TIERS[tier]) tier++;
		return tier;
	}

	/** Points missing for the tier after the one of {@code own} against {@code rest}; 0 at the top. */
	public static long toNextTier(double own, double rest) {
		int tier = tier(share(own, rest));
		if (tier >= TIERS.length) return 0;
		double t = TIERS[tier];
		return Math.max(1, (long) Math.ceil(rest * t / (1 - t) - own));
	}

	/** Splits {@code total} by {@code weights} (all 0: nothing). */
	public static double[] split(double total, int[] weights) {
		long sum = 0;
		for (int w : weights) sum += Math.max(0, w);
		double[] parts = new double[weights.length];
		if (sum == 0) return parts;
		for (int i = 0; i < weights.length; i++) parts[i] = total * Math.max(0, weights[i]) / sum;
		return parts;
	}

	/** AF-3: the next branch costs {@code base} more than the one before it ({@code open}: branches besides the headquarters). */
	public static long branchCost(long base, int open) {
		return base * (open + 1L);
	}

	/** AF-3: branches allowed, the headquarters included. */
	public static int branchLimit(boolean ranks, int rank, int max) {
		return Math.min(max, ranks ? BRANCHES[Math.clamp(rank, 0, BRANCHES.length - 1)] : BRANCHES[BRANCHES.length - 1]);
	}

	/** AF-3: employees allowed more for {@code open} working branches besides the headquarters ({@code per} 0: none). */
	public static int extraStaff(int open, int per) {
		return per <= 0 ? 0 : Math.max(0, open) / per;
	}
}
