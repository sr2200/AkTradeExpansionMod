package com.akf.tradeexpansion.core;

/**
 * Numbers of delivery requests and shortages (design J / K). Minecraft-independent.
 */
public final class QuestMath {
	private QuestMath() {
	}

	/** J: ★1..3 from the request value B × quantity; thresholds are the values needed for ★2 and ★3. */
	public static int difficulty(double value, int[] thresholds) {
		int stars = 1;
		for (int t : thresholds) {
			if (value >= t) stars++;
		}
		return Math.min(stars, 3);
	}

	/** J: reward = ceil(value × multiplier of the difficulty). */
	public static long reward(double value, int difficulty, double[] multipliers) {
		double m = multipliers[Math.clamp(difficulty, 1, multipliers.length) - 1];
		return (long) Math.ceil(value * m - 1e-9);
	}

	/** J (v2.40): a request pays at most this (at a price multiplier of 1), but asks for one at least, however dear. */
	public static final double MAX_REWARD = 3_000;

	/**
	 * J / AF-8 (v2.39): of {@code quantity} units that pay {@code unitReward} each, how many to ask for so that they pay at
	 * most {@code max} together. What each pays stays the same. 0: a single one pays more already.
	 */
	public static int unitsWithin(int quantity, double unitReward, double max) {
		return unitReward <= 0 ? quantity : (int) Math.min(quantity, Math.floor(max / unitReward + 1e-9));
	}

	/** K: index of the shortage period that {@code gameTime} falls into. */
	public static long period(long gameTime, double durationDays) {
		long length = Math.max(1, Math.round(durationDays * PriceModel.TICKS_PER_DAY));
		return Math.floorDiv(gameTime, length);
	}

	/** v0.90: first game time of {@code period} (as numbered by {@link #period}). */
	public static long periodStart(long period, double durationDays) {
		long length = Math.max(1, Math.round(durationDays * PriceModel.TICKS_PER_DAY));
		return period * length;
	}

	/** K: multiplier in [min, max] from a random fraction in [0, 1). */
	public static double shortageMultiplier(double fraction, double min, double max) {
		return min + (max - min) * fraction;
	}

	/**
	 * J-2 (v0.35): reward multiplier of a transport request: {@code base + perThousand × distance / 1000}, at most {@code max}
	 * (never below 0). The reward is the goods' value × this; the deposit (the goods' value) is paid back on top.
	 */
	public static double transportMultiplier(double distance, double base, double perThousand, double max) {
		return Math.max(0, Math.min(max, base + perThousand * Math.max(0, distance) / 1000.0));
	}

	/**
	 * AB-18 (v1.58): the transport reward grows by {@code perAmbush} for each ambush on the way (never below × 1).
	 */
	public static double ambushMultiplier(int ambushes, double perAmbush) {
		return 1 + Math.max(0, ambushes) * Math.max(0, perAmbush);
	}

	/**
	 * AB-17 / AB-18 (v1.58): whether the next ambush is due: the {@code done + 1}-th of {@code planned} comes once
	 * {@code left} of {@code total} blocks remain at most {@code 1 - (done + 1) / (planned + 1)} of the way.
	 */
	public static boolean ambushDue(int done, int planned, double left, double total) {
		if (done >= planned || total <= 0) return false;
		double progress = 1 - left / total;
		return progress >= (done + 1) / (double) (planned + 1);
	}

	/**
	 * AB-18 (v2.22): whether an attack that brought out {@code spawned} raiders counts. One that found no place for them
	 * (on water, high up) is tried again further on, but once the next attack is due too it is given up: the attacks
	 * that were missed must not come all at once.
	 */
	public static boolean ambushCounts(int spawned, int done, int planned, double left, double total) {
		return spawned > 0 || ambushDue(done + 1, planned, left, total);
	}
}
