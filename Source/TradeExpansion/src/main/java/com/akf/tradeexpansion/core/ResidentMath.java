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
