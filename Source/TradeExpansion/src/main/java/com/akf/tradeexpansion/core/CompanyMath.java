package com.akf.tradeexpansion.core;

import java.util.List;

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

	/** AF-4: points of all rival guilds together at a market of level 1..5 (v2.05: more at 1..4, so that one good day does not lead there). */
	private static final double[] RIVAL_POINTS = {2_500, 3_500, 5_000, 6_500, 8_000};
	/** AF-4: shares from which the company is known (1), influential (2) and leading (3) at a village. */
	private static final double[] TIERS = {0.10, 0.30, 0.50};
	/** AF-8: from this tier on (influential) a village orders goods of the branch's policy. */
	public static final int TIER_ORDERS = 2;
	/** AF-3: branches (the headquarters too) by the merchant's rank. */
	private static final int[] BRANCHES = {2, 2, 4, 6, 8};

	/** AF-10: from this rank a company may build its hall at its headquarters. */
	public static final int RANK_HALL = 3;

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

	/** AF-5: trade points for winning a match (on top of the day's cap). */
	public static final double MATCH_POINTS = 1_000;
	/** AF-5: a guild sells while the price is at least this share of the full one. */
	private static final double MATCH_FLOOR = 0.7;
	/** AF-5: kinds of goods a guild sells at once: this many and one more for each level of the market. */
	private static final int MATCH_KINDS = 3;
	/** AF-5 (v2.37): a goal is at most this share of what all the guild's goods easily sell for. */
	private static final double MATCH_SHARE = 0.65;
	/** AF-5 (v2.37): goods hard to get only add this share of what they easily sell for. */
	private static final double MATCH_HARD_SHARE = 0.1;

	/**
	 * AF-5: what a careful merchant takes for one good in {@code days} days, selling once a day until the price has fallen to
	 * {@link #MATCH_FLOOR} of the full one or the market is full.
	 */
	public static long easySales(GoodParams p, int days, double restockMultiplier) {
		GoodState s = new GoodState(1, 0, p.targetStock(), 0);
		double floor = PriceModel.sellPrice(p, 0) * MATCH_FLOOR;
		long total = 0;
		for (int day = 0; day < days; day++) {
			for (int n = 0; n < 1_000 && PriceModel.canSell(p, s) && PriceModel.sellPrice(p, s.pressure()) >= floor; n++) {
				total += PriceModel.sellPrice(p, s.pressure());
				PriceModel.applySell(p, s, 1);
			}
			PriceModel.recover(p, s, 1, restockMultiplier);
		}
		return total;
	}

	/**
	 * AF-5: what must be sold to win: the {@code sales} ({@link #easySales}) of the middle one of the guild's goods, for as
	 * many kinds as the market's {@code level} allows, times the guild's {@code strength}, but at most {@link #MATCH_SHARE} of all
	 * the {@code sales} (v2.37: with few kinds the middle one is often a dear one), and {@link #MATCH_HARD_SHARE}
	 * of {@code hard}, the sales of the goods hard to get; times {@code difficulty}, rounded to 10c. 0: no ordinary goods.
	 */
	public static long matchGoal(List<Long> sales, List<Long> hard, int level, double strength, double difficulty) {
		if (sales.isEmpty()) return 0;
		long middle = sales.stream().sorted().toList().get(sales.size() / 2);
		int kinds = Math.min(sales.size(), MATCH_KINDS + Math.clamp(level, 1, 5));
		double all = sales.stream().mapToLong(Long::longValue).sum();
		double goal = Math.min(middle * kinds * strength, all * MATCH_SHARE) + hard.stream().mapToLong(Long::longValue).sum() * MATCH_HARD_SHARE;
		return Math.max(10, Math.round(goal * difficulty / 10) * 10);
	}

	/** AF-5: the fee of a match: {@code base} for each level of the market, at most half the goal; rounded to 10c. */
	public static long matchFee(long base, int level, long goal) {
		return Math.min(base * Math.clamp(level, 1, 5), goal / 2) / 10 * 10;
	}

	/** AF-5: what the guild has sold {@code elapsed} ticks into a match of {@code length}: once a day, the goal at the end. */
	public static long guildSales(long goal, long elapsed, long length) {
		if (elapsed >= length) return goal;
		return (long) (goal * (double) (Math.max(0, elapsed) / PriceModel.TICKS_PER_DAY * PriceModel.TICKS_PER_DAY) / length);
	}

	/** AF-5: whole days left until {@code end}, the last one counted. */
	public static int daysLeft(long now, long end) {
		return (int) Math.max(0, Math.ceilDiv(end - now, PriceModel.TICKS_PER_DAY));
	}

	/** AF-8: sales of the goods of a branch's policy count this much more. */
	public static final double POLICY = 1.5;
	/** AF-8: an order pays this much more than an ordinary request for the same. */
	public static final double ORDER_REWARD = 1.25;
	/** AF-8 (v2.39): an order pays at most this (at a price multiplier of 1): of dear goods fewer are asked for. */
	public static final double ORDER_MAX_REWARD = 2_000;
	/** AF-8: days until a branch's policy can be changed again. */
	public static final int POLICY_DAYS = 5;
	/** AF-8: the rank of a new company, the one that brings policies, and the highest. */
	public static final int RANK_NEW = 1;
	public static final int RANK_POLICY = 2;
	public static final int RANK_MAX = 4;
	/** AF-8: needed for rank 1..4: branches (the headquarters too), influential and leading villages, different guilds beaten. */
	private static final int[][] RANKS = {{1, 0, 0, 0}, {2, 1, 0, 1}, {4, 0, 1, 3}, {5, 0, 3, 5}};

	/** AF-8: what {@code rank} needs: {branches, influential villages, leading villages, guilds beaten}. */
	public static int[] rankNeeds(int rank) {
		return RANKS[Math.clamp(rank, 1, RANKS.length) - 1].clone();
	}

	/** AF-8: the rank reached from {@code rank} (never lower). A leading village counts as an influential one too. */
	public static int rank(int rank, int branches, int influential, int leading, int beaten) {
		int now = Math.clamp(rank, RANK_NEW, RANK_MAX);
		while (now < RANK_MAX) {
			int[] need = RANKS[now];
			if (branches < need[0] || influential < need[1] || leading < need[2] || beaten < need[3]) break;
			now++;
		}
		return now;
	}

	/** AF-8: units of an order: the stock a market likes to have, and up to half as many more ({@code fraction} 0..1). */
	public static int orderQuantity(double targetStock, double fraction) {
		return Math.max(1, (int) Math.round(targetStock * (1 + fraction / 2)));
	}

	/**
	 * AF-8 (v2.39): of {@code quantity} units that pay {@code unitReward} each, how many an order asks for so that it pays at
	 * most {@code max}. What each pays stays the same. 0: a single one pays more already, so these goods are not ordered.
	 */
	public static int orderUnits(int quantity, double unitReward, double max) {
		return unitReward <= 0 ? quantity : (int) Math.min(quantity, Math.floor(max / unitReward + 1e-9));
	}

	/** AF-8: days until a policy chosen on {@code chosen} can be changed (0: now, also when the clock was set back). */
	public static int policyDays(long chosen, long today) {
		if (chosen == Long.MIN_VALUE || chosen > today) return 0;
		return (int) Math.max(0, POLICY_DAYS - (today - chosen));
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
