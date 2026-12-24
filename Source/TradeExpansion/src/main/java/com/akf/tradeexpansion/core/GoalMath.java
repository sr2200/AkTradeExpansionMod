package com.akf.tradeexpansion.core;

import java.util.List;
import java.util.Random;

/**
 * AC-5 (v1.52): the village's work goals. A village posts one goal at a time (a farm to widen, a smithy to mend...);
 * players bring materials and coins, and the finished goal raises the level of that work site.
 */
public final class GoalMath {
	private GoalMath() {
	}

	/** Items of a material the goal for {@code level} (1..) needs: the base count × level. */
	public static int required(int baseCount, int level) {
		return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, baseCount) * Math.max(1, level));
	}

	/** Coins the goal for {@code level} needs: the base × level. */
	public static long coins(long base, int level) {
		return Math.max(0, base) * Math.max(1, level);
	}

	/**
	 * How likely a goal is picked: 1, +2 when it works for the village's trait, +1 for each of its goods short at the
	 * market and +1 for each of its goods the villagers buy that is below its target stock.
	 */
	public static double weight(boolean traitMatch, int shortGoods, int lowNeeds) {
		return 1.0 + (traitMatch ? 2.0 : 0.0) + Math.max(0, shortGoods) + Math.max(0, lowNeeds);
	}

	/** Index of the picked goal by {@code weights} (0 or more each), or -1 when none can be picked. */
	public static int pick(List<Double> weights, Random random) {
		double total = 0;
		for (double w : weights) total += Math.max(0, w);
		if (total <= 0) return -1;
		double r = random.nextDouble() * total;
		for (int i = 0; i < weights.size(); i++) {
			r -= Math.max(0, weights.get(i));
			if (r < 0) return i;
		}
		for (int i = weights.size() - 1; i >= 0; i--) if (weights.get(i) > 0) return i;
		return -1;
	}

	/** Multiplier of the target stock T or the restock r of a site's goods: {@code 1 + level × perLevel}. */
	public static double siteMultiplier(int level, double perLevel) {
		if (level <= 0 || perLevel <= 0) return 1.0;
		return 1.0 + level * perLevel;
	}

	/** Goods the work sites add to the market: one per level, at most {@code max}. */
	public static int extraGoods(int levels, int max) {
		return Math.max(0, Math.min(levels, max));
	}

	/** A helper's share of what the finished goal gives: {@code total × given / all} (0 when nothing was given). */
	public static double share(double given, double all, double total) {
		if (given <= 0 || all <= 0 || total <= 0) return 0.0;
		return total * Math.min(1.0, given / all);
	}

	/** Whether a goal nobody has helped with since {@code postedDay} is replaced on {@code today}. */
	public static boolean expired(long postedDay, long today, int expireDays, boolean helped) {
		return !helped && expireDays > 0 && today - postedDay >= expireDays;
	}
}
