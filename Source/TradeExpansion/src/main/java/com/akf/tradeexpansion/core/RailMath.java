package com.akf.tradeexpansion.core;

/**
 * Railways (design C-6, v1.04): a minecart that runs from a station of one market to a station of another makes a
 * railway route between them. The tracks are never looked at; a route lives while carts keep running and fades away
 * when they stop. Minecraft-independent.
 */
public final class RailMath {
	/** Ticks a run may take on top of distance / speed (starting, stopping, waiting at a signal). */
	public static final long GRACE_TICKS = 200;

	private RailMath() {
	}

	/**
	 * The least share of price changes between the two markets of a railway last run {@code ageDays} ago: the full
	 * {@code railWeight} until {@code fadeDays}, then down in a straight line to {@code floor} (the road weight) at
	 * {@code expireDays}; 0 from then on (the route is gone). Never below {@code floor} while it lasts.
	 */
	public static double weight(double railWeight, double floor, double ageDays, double fadeDays, double expireDays) {
		double age = Math.max(0, ageDays);
		if (expired(age, expireDays)) return 0;
		double full = Math.clamp(railWeight, 0.0, 1.0);
		double low = Math.min(full, Math.clamp(floor, 0.0, 1.0));
		if (age <= fadeDays || expireDays <= fadeDays) return full;
		double t = (age - fadeDays) / (expireDays - fadeDays);
		return full + (low - full) * Math.clamp(t, 0.0, 1.0);
	}

	/** Whether a railway last run {@code ageDays} ago is gone. */
	public static boolean expired(double ageDays, double expireDays) {
		return Math.max(0, ageDays) >= expireDays;
	}

	/** Whole days left before a railway last run {@code ageDays} ago is gone (rounded up; 0 when gone). */
	public static int daysLeft(double ageDays, double expireDays) {
		return (int) Math.max(0, Math.ceil(expireDays - Math.max(0, ageDays)));
	}

	/** Whether the railway has begun to weaken. */
	public static boolean fading(double ageDays, double fadeDays) {
		return Math.max(0, ageDays) > fadeDays;
	}

	/**
	 * The longest a run of {@code distance} blocks may take and still count: an average of at least {@code minSpeed}
	 * blocks a second, plus {@link #GRACE_TICKS}. A slower run (the cart was pushed on foot, the rider got off on the
	 * way) does not count.
	 */
	public static long maxTicks(double distance, double minSpeed) {
		if (minSpeed <= 0) return Long.MAX_VALUE;
		return Math.round(Math.max(0, distance) / minSpeed * 20) + GRACE_TICKS;
	}

	public static boolean counts(double distance, long ticks, double minSpeed) {
		return ticks >= 0 && ticks <= maxTicks(distance, minSpeed);
	}
}
