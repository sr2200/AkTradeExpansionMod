package com.akf.tradeexpansion.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;

/** Z (v1.25): names of the villagers who come to live in a market (design Z-1). */
public final class ResidentMath {
	/** Names in the language files ({@code resident.ak_trade_expansion.name.0} ..). Only ever add names at the end. */
	public static final int NAME_COUNT = 64;

	private ResidentMath() {
	}

	/** Z-2: a resident moves only to a market at least this much more appealing ({@link #appeal}). */
	public static final double MOVE_GAP = 1.0;
	/** Z-2: moves shown on the bulletin board for this many days (today included). */
	public static final int NEWS_DAYS = 7;

	/**
	 * Z-2: how much villagers want to live in a market: its level, half a point per completed building and up to 2 points
	 * for its vigor (K-2, 0..100).
	 */
	public static double appeal(int level, int completedFacilities, double vigor) {
		return level + 0.5 * Math.max(0, completedFacilities) + Math.clamp(vigor, 0, DemandMath.VIGOR_MAX) / 50.0;
	}

	/** Z-2: the weight of a move from a market of appeal {@code from} to one of {@code to}; 0 = no move. */
	public static double moveWeight(double from, double to, int freeBedsThere) {
		double gap = to - from;
		return freeBedsThere > 0 && gap >= MOVE_GAP ? gap : 0;
	}

	/** Z-2: picks an index by weight ({@code roll} in [0, 1)), or -1 when every weight is 0. */
	public static int pick(List<Double> weights, double roll) {
		double total = 0;
		for (double w : weights) total += Math.max(0, w);
		if (total <= 0) return -1;
		double at = roll * total;
		for (int i = 0; i < weights.size(); i++) {
			double w = Math.max(0, weights.get(i));
			if (at < w) return i;
			at -= w;
		}
		for (int i = weights.size() - 1; i >= 0; i--) {
			if (weights.get(i) > 0) return i;
		}
		return -1;
	}

	/** Z-3: friendship points needed for levels 1 (顔なじみ), 2 (友だち) and 3 (親友). */
	public static final double[] FRIENDSHIP_THRESHOLDS = {10, 30, 60};
	/** Z-3: the highest friendship level. */
	public static final int FRIENDSHIP_MAX = FRIENDSHIP_THRESHOLDS.length;
	/** Z-3: coins (copper) given as thanks when a player first reaches each level (index = level). */
	public static final long[] THANKS = {0, 100, 500, 2_000};
	/** Z-3: a resident asks a favour (posts a request) at most once in this many days. */
	public static final int REQUEST_INTERVAL_DAYS = 3;
	/** Z-3: the reward of a resident's own request is this many times an ordinary one. */
	public static final double REQUEST_REWARD_MULTIPLIER = 1.5;
	/** Z-3: favourites are goods with a base price in this range (cheap enough to give often). */
	public static final double FAVORITE_MIN_PRICE = 4, FAVORITE_MAX_PRICE = 150;

	/** Z-3: friendship points after {@code days} have passed (halved every {@code halfLifeDays}; 0 = they never fade). */
	public static double fade(double points, double days, double halfLifeDays) {
		if (points <= 0) return 0;
		if (halfLifeDays <= 0 || days <= 0) return points;
		return points * Math.pow(0.5, days / halfLifeDays);
	}

	/** Z-3: the friendship level (0..{@link #FRIENDSHIP_MAX}) of {@code points}. */
	public static int friendshipLevel(double points) {
		int level = 0;
		for (double t : FRIENDSHIP_THRESHOLDS) {
			if (points + 1e-9 >= t) level++;
		}
		return level;
	}

	/** Z-3: points still needed for the next level, or 0 at the highest one. */
	public static double toNextLevel(double points) {
		int level = friendshipLevel(points);
		return level >= FRIENDSHIP_MAX ? 0 : FRIENDSHIP_THRESHOLDS[level] - points;
	}

	/** Z-3: the multiplier of a resident's own coin prices for a friend of {@code level} (never below 0.1). */
	public static double tradeMultiplier(int level, double discountPerLevel) {
		return Math.max(0.1, 1 - Math.max(0, level) * discountPerLevel);
	}

	/** The language key of name {@code index}. */
	public static String nameKey(int index) {
		return "resident.ak_trade_expansion.name." + Math.floorMod(index, NAME_COUNT);
	}

	/**
	 * A name for a newcomer: one no resident of the market has yet, or any name when every name is taken.
	 *
	 * @param used names of the market's residents
	 */
	public static int pickName(Random random, Collection<Integer> used) {
		List<Integer> free = new ArrayList<>();
		for (int i = 0; i < NAME_COUNT; i++) {
			if (!used.contains(i)) free.add(i);
		}
		return free.isEmpty() ? random.nextInt(NAME_COUNT) : free.get(random.nextInt(free.size()));
	}
}
