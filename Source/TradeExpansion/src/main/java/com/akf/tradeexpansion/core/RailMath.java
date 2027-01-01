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

	/**
	 * C-9 (v2.27): rails between two powered rails on flat ground (a full chest minecart still moves well), on a slope,
	 * and on flat ground at most {@link #BOOST_REACH} rails from a slope (v2.34). Each block a cart climbs takes 0.05 of its
	 * speed, and what it has left after 12 flat rails is not enough to start with.
	 */
	public static final int BOOST_FLAT = 12;
	public static final int BOOST_SLOPE = 1;
	public static final int BOOST_NEAR = 3;
	public static final int BOOST_REACH = 5;

	/** C-9: rails to lay after a powered one before the next, {@code away} rails from the nearest slope (0: on it). */
	public static int boostEvery(int away) {
		return away == 0 ? BOOST_SLOPE : away <= BOOST_REACH ? BOOST_NEAR : BOOST_FLAT;
	}

	/** C-9: blocks along the axes from {@code start} over the stakes to {@code end} ({x, z} each). */
	public static int length(java.util.List<int[]> stakes, int[] start, int[] end) {
		int sum = 0;
		int[] at = start;
		for (int[] s : stakes) {
			sum += apart(at, s);
			at = s;
		}
		return sum + apart(at, end);
	}

	/** C-9: puts {@code stake} where it lengthens the way from {@code start} over the stakes to {@code end} the least. */
	public static int insertStake(java.util.List<int[]> stakes, int[] stake, int[] start, int[] end) {
		int best = 0;
		int bestExtra = Integer.MAX_VALUE;
		for (int i = 0; i <= stakes.size(); i++) {
			int[] a = i == 0 ? start : stakes.get(i - 1);
			int[] b = i == stakes.size() ? end : stakes.get(i);
			int extra = apart(a, stake) + apart(stake, b) - apart(a, b);
			if (extra < bestExtra) {
				bestExtra = extra;
				best = i;
			}
		}
		stakes.add(best, stake);
		return best;
	}

	private static int apart(int[] a, int[] b) {
		return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]);
	}

	/** C-9: about how many rails (powered ones too) a way of this length takes: slopes and detours add some. */
	public static int railsNeeded(int length) {
		return (int) Math.ceil(length * 1.1);
	}

	/** C-9: about how many powered rails (and redstone torches) of them. */
	public static int boostersNeeded(int length) {
		return (int) Math.ceil(length / 5.0);
	}
}
