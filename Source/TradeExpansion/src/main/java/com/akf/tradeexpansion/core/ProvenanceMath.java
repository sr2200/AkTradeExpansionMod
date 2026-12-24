package com.akf.tradeexpansion.core;

/**
 * AB-19 (v1.60): how much more a find sells for far from where it was found. Minecraft-independent.
 */
public final class ProvenanceMath {
	private ProvenanceMath() {
	}

	/**
	 * The price multiplier of a find sold {@code distance} blocks from where it was found: {@code 1 + perThousand ×
	 * distance / 1000}, at most {@code max}; {@code max} when it was found in another dimension ({@code distance} &lt; 0).
	 */
	public static double multiplier(double distance, double perThousand, double max) {
		double top = Math.max(1.0, max);
		if (distance < 0) return top;
		return Math.min(top, 1.0 + Math.max(0, perThousand) * distance / 1000.0);
	}

	/** The extra of selling {@code count} finds of the multiplier {@code multiplier} for {@code unitPrice} each (rounded down). */
	public static long extra(double unitPrice, double multiplier, int count) {
		if (unitPrice <= 0 || multiplier <= 1 || count <= 0) return 0;
		return (long) Math.floor(unitPrice * (multiplier - 1) * count + 1e-9);
	}
}
