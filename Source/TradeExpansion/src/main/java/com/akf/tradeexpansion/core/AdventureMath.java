package com.akf.tradeexpansion.core;

/**
 * Numbers of the adventures (design AB): rewards of the bounty and exploration requests, of finding a village, of
 * defending one from a raid and of relief (AB-7), and the rumours (AB-8). Minecraft-independent.
 */
public final class AdventureMath {
	/** AB-2: adventure requests never need the reputation of a 3-star request. */
	public static final int MAX_DIFFICULTY = 2;

	private AdventureMath() {
	}

	/**
	 * AB-12 (v1.46): the museum's fame, the share reputation gains at its market grow by: {@code perExhibit} × exhibits,
	 * at most {@code max} (never below 0).
	 */
	public static double museumFame(int exhibits, double perExhibit, double max) {
		return Math.clamp(Math.max(0, exhibits) * Math.max(0, perExhibit), 0.0, Math.max(0, max));
	}

	/** AB-25 (v1.75): fee for fetching things worth {@code value}: ceil(base + rate × value), at most {@code max}. */
	public static long recoveryFee(double value, double base, double rate, double max) {
		return (long) Math.ceil(Math.min(Math.max(0, max), Math.max(0, base) + Math.max(0, rate) * Math.max(0, value)) - 1e-9);
	}

	/**
	 * AB-2: reward of a bounty or exploration request whose target is {@code distance} blocks from the market:
	 * ceil(base × min(maxMultiplier, 1 + perThousandBlocks × distance / 1000)).
	 */
	public static long requestReward(double base, double distance, double perThousandBlocks, double maxMultiplier) {
		double multiplier = Math.min(Math.max(1, maxMultiplier), 1 + Math.max(0, perThousandBlocks) * Math.max(0, distance) / 1000);
		return (long) Math.ceil(Math.max(0, base) * multiplier - 1e-9);
	}

	/** AB-2: ★1..{@link #MAX_DIFFICULTY} from the reward, with the thresholds of the delivery requests (J). */
	public static int difficulty(long reward, int[] thresholds) {
		return Math.min(MAX_DIFFICULTY, QuestMath.difficulty(reward, thresholds));
	}

	/**
	 * AB-4: reward for finding a village: base + perThousandBlocks × distance to the nearest other market / 1000, at most
	 * {@code max}. With no other market in the dimension ({@code distance} infinite) it is {@code max}.
	 */
	public static long discoveryReward(double base, double perThousandBlocks, double distance, double max) {
		if (Double.isInfinite(distance) || Double.isNaN(distance)) return (long) Math.floor(Math.max(0, max));
		double reward = Math.max(0, base) + Math.max(0, perThousandBlocks) * Math.max(0, distance) / 1000;
		return (long) Math.floor(Math.min(Math.max(0, max), reward));
	}

	/** AB-7 (v1.36): units a relief request asks for: round(value ÷ base price), between {@code min} and {@code max}. */
	public static int reliefQuantity(double value, double basePrice, int min, int max) {
		if (basePrice <= 0) return max;
		long units = Math.round(Math.max(0, value) / basePrice);
		return (int) Math.clamp(units, min, max);
	}

	/**
	 * AB-7 (v1.93): whether a relief request for goods of this base price is worth making: {@code max} units reach at least
	 * {@code share} of {@code value} (cobblestone would be a stack-hauling job for next to nothing).
	 */
	public static boolean reliefWorthwhile(double value, double basePrice, int max, double share) {
		return basePrice * max >= Math.max(0, value) * share - 1e-9;
	}

	/** AB-7: coins for delivering {@code units} to a relief request: ceil(base price × units × ratio). */
	public static long reliefReward(double basePrice, int units, double ratio) {
		return (long) Math.ceil(Math.max(0, basePrice) * Math.max(0, units) * Math.max(0, ratio) - 1e-9);
	}

	/**
	 * AB-7: whether a market calls for relief: {@code deaths} holds the times (ticks, oldest first) villagers died near it;
	 * those older than a day before {@code now} no longer count. True when at least {@code needed} are left.
	 */
	public static boolean reliefDue(long[] deaths, long now, long day, int needed) {
		int count = 0;
		for (long t : deaths) {
			if (t > now - day && t <= now) count++;
		}
		return needed > 0 && count >= needed;
	}

	/**
	 * AB-7 (v1.89): whether a market may call for relief again: {@code cooldownDays} since somebody last brought it relief
	 * ({@code last}, {@link Long#MIN_VALUE} = never). A clock that was set back does not make it wait longer.
	 */
	public static boolean reliefRested(long last, long now, long day, double cooldownDays) {
		return last == Long.MIN_VALUE || last > now || now - last >= Math.round(Math.max(0, cooldownDays) * day);
	}

	/**
	 * AB-8 (v1.36): the distance a rumour tells, rounded to 100 blocks (a rumour is not exact): at least 100.
	 */
	public static int rumorDistance(double distance) {
		return (int) Math.max(100, Math.round(Math.max(0, distance) / 100.0) * 100);
	}

	/**
	 * AB-11: how many rings a structure search must look at to find everything within {@code radius} blocks. The radius of
	 * Minecraft's search counts cells of the structure's {@code spacing} (chunks), not chunks. One chunk is added because
	 * a structure's position is somewhere inside its chunk.
	 */
	public static int searchRings(int radius, int spacing) {
		int chunks = Math.ceilDiv(Math.max(0, radius), 16) + 1;
		return Math.max(1, Math.ceilDiv(chunks, Math.max(1, spacing)));
	}

	/** AB-2: whether {@code (x, z)} is within {@code radius} blocks (horizontally) of {@code (tx, tz)}. */
	public static boolean near(double x, double z, double tx, double tz, double radius) {
		double dx = x - tx;
		double dz = z - tz;
		return dx * dx + dz * dz <= radius * radius;
	}
}
