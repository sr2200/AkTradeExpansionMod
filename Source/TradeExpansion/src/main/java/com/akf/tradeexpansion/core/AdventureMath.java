package com.akf.tradeexpansion.core;

/**
 * Numbers of the adventures (design AB): rewards of the bounty and exploration requests, of finding a village and of
 * defending one from a raid. Minecraft-independent.
 */
public final class AdventureMath {
	/** AB-2: adventure requests never need the reputation of a 3-star request. */
	public static final int MAX_DIFFICULTY = 2;

	private AdventureMath() {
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

	/** AB-2: whether {@code (x, z)} is within {@code radius} blocks (horizontally) of {@code (tx, tz)}. */
	public static boolean near(double x, double z, double tx, double tz, double radius) {
		double dx = x - tx;
		double dz = z - tz;
		return dx * dx + dz * dz <= radius * radius;
	}
}
