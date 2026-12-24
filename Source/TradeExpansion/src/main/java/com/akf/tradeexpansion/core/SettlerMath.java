package com.akf.tradeexpansion.core;

/**
 * AD (v1.54): settlements founded with a permit. Settlers come one a day at most, sooner with finished buildings, as
 * long as there is a free bed; a settlement nobody lives in and nobody visits is given up. Minecraft-independent.
 */
public final class SettlerMath {
	private SettlerMath() {
	}

	/** Chance per day that a settler comes: {@code base} plus {@code perFacility} for each finished building, 0..1. */
	public static double chance(double base, double perFacility, int facilities) {
		return Math.clamp(base + perFacility * Math.max(0, facilities), 0, 1);
	}

	/**
	 * Whether there is room for one more settler.
	 *
	 * @param noBeds       beds cannot be used here (Nether, End): settlers come until {@code minVillagers} live there
	 * @param minVillagers villagers a market needs ({@code market.newMarketMinVillagers})
	 */
	public static boolean room(boolean noBeds, long beds, long villagers, int minVillagers) {
		return noBeds ? villagers < minVillagers : beds > villagers;
	}

	/**
	 * Whether a settlement without residents and buildings is given up.
	 *
	 * @param founded   market-clock day it was founded
	 * @param lastVisit market-clock day somebody last used its stall ({@link Long#MIN_VALUE} = never)
	 * @param days      {@code settlement.abandonDays} (0 = never given up)
	 */
	public static boolean abandoned(long founded, long lastVisit, long today, int days) {
		return days > 0 && today - Math.max(founded, lastVisit) >= days;
	}
}
