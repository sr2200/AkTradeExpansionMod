package com.akf.tradeexpansion.core;

/**
 * Freight by chest minecart (design C-7) and the coach between markets (C-8): pure arithmetic, shared by the server and
 * the tests.
 */
public final class FreightMath {
	private FreightMath() {
	}

	/** C-7: the fee taken from {@code total} copper of goods a cart sold at a station (rounded up, never more than the total). */
	public static long sellFee(long total, double rate) {
		if (total <= 0 || rate <= 0) return 0;
		return Math.min(total, (long) Math.ceil(total * rate - 1e-9));
	}

	/**
	 * C-8: the fare of a ride over {@code distance} blocks (between the market centers): {@code base} plus
	 * {@code per100} for every 100 blocks, times {@code railMultiplier} on a railway, rounded up.
	 */
	public static long distanceFare(double distance, long base, double per100, boolean rail, double railMultiplier) {
		double fare = Math.max(0, base) + Math.max(0, per100) * Math.max(0, distance) / 100.0;
		if (rail) fare *= Math.clamp(railMultiplier, 0, 1);
		return (long) Math.ceil(fare - 1e-9);
	}

	/** C-8: the part of the fare for the goods carried: {@code rate} of their value, rounded up. */
	public static long cargoFare(long cargoValue, double rate) {
		if (cargoValue <= 0 || rate <= 0) return 0;
		return (long) Math.ceil(cargoValue * rate - 1e-9);
	}
}
