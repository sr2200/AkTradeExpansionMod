package com.akf.tradeexpansion.core;

import java.util.List;
import java.util.function.Supplier;

/**
 * Where the adventure requests and the map shop sent players (design AB-2, v2.06), so the next target is another place.
 * The game's own mark ("a map points to this structure") is lost when a finished chunk is unloaded, because it does not
 * make the chunk be saved again. Minecraft-independent.
 */
public final class TargetHistory {
	/** A place used as a target is avoided for this many days. */
	public static final int AVOID_DAYS = 30;
	/** Searches for one target at most (each finds the next nearest place). */
	public static final int MAX_SEARCHES = 8;

	/** A structure's place and when it was last a target (ticks of the market clock; not used for one just found). */
	public record Place(int x, int z, long time) {
		double distanceTo(double cx, double cz) {
			return Math.hypot(x - cx, z - cz);
		}

		boolean samePlace(Place other) {
			return x == other.x && z == other.z;
		}

		/** Also right after the clock was set back. */
		long age(long now) {
			return Math.abs(now - time);
		}
	}

	private TargetHistory() {
	}

	/**
	 * The target for a market at {@code cx}, {@code cz}, between {@code min} and {@code max} blocks away: the nearest place
	 * that was no target within {@code avoid} ticks, or else the one that was a target longest ago, if that is at least
	 * {@code hold} ticks; null when there is none.
	 *
	 * @param history the earlier targets of the same structure and dimension
	 * @param search finds the nearest place it did not return yet (null: no more); called at most {@link #MAX_SEARCHES} times
	 */
	public static Place pick(List<Place> history, double cx, double cz, double min, double max, long now, long avoid, long hold,
			Supplier<Place> search) {
		Place best = null;
		for (int i = 0; i < MAX_SEARCHES && best == null; i++) {
			Place found = search.get();
			if (found == null || found.distanceTo(cx, cz) > max) break;
			if (found.distanceTo(cx, cz) < min) continue;
			if (history.stream().noneMatch(p -> p.samePlace(found) && p.age(now) < avoid)) best = found;
		}
		Place oldest = null;
		for (Place p : history) {
			double distance = p.distanceTo(cx, cz);
			if (distance < min || distance > max) continue;
			// The search may skip a place used long ago (the game still knows its mark), so it is looked at here too
			if (p.age(now) >= avoid && (best == null || distance < best.distanceTo(cx, cz))) best = p;
			if (p.age(now) >= hold && (oldest == null || p.age(now) > oldest.age(now))) oldest = p;
		}
		return best != null ? best : oldest;
	}
}
