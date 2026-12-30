package com.akf.tradeexpansion.core;

import com.akf.tradeexpansion.core.TargetHistory.Place;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TargetHistoryTest {
	private static final long DAY = 24_000;
	private static final long NOW = 1_000 * DAY;

	/** A market at 0, 0 that sends players 150 to 3000 blocks away; targets are avoided for 30 days, open for 5. */
	private static Place pick(List<Place> history, Place... found) {
		Queue<Place> places = new ArrayDeque<>(List.of(found));
		return pick(history, places::poll);
	}

	private static Place pick(List<Place> history, Supplier<Place> search) {
		return TargetHistory.pick(history, 0, 0, 150, 3000, NOW, 30 * DAY, 5 * DAY, search);
	}

	private static Place at(int x, long daysAgo) {
		return new Place(x, 0, NOW - daysAgo * DAY);
	}

	@Test
	void takesTheNearestPlaceThatWasNoTargetLately() {
		assertEquals(500, pick(List.of(), at(500, 0), at(900, 0)).x());
		// The game found the outpost of ten days ago again: the next one is taken
		assertEquals(900, pick(List.of(at(500, 10)), at(500, 0), at(900, 0)).x());
		// Too near for a request: goes on
		assertEquals(500, pick(List.of(), at(100, 0), at(500, 0)).x());
	}

	@Test
	void aPlaceComesBackAfterThirtyDays() {
		assertEquals(500, pick(List.of(at(500, 30)), at(500, 0), at(900, 0)).x());
		// ... also when the game still knows its mark and skips it
		assertEquals(500, pick(List.of(at(500, 31)), at(900, 0)).x());
		assertEquals(900, pick(List.of(at(500, 29)), at(900, 0)).x());
	}

	@Test
	void withoutAnotherPlaceTheOneUsedLongestAgoIsTaken() {
		assertEquals(900, pick(List.of(at(500, 8), at(900, 20), at(4000, 25), at(100, 25))).x());
		// The request for it may still be open
		assertNull(pick(List.of(at(500, 4))));
		assertNull(pick(List.of()));
	}

	@Test
	void nothingFartherThanTheLimit() {
		assertNull(pick(List.of(), at(3001, 0)));
		assertNull(pick(List.of(at(3001, 50))));
	}

	@Test
	void stopsAfterEightSearches() {
		List<Place> lately = IntStream.range(0, 20).mapToObj(i -> at(200 + i, 10)).toList();
		int[] searches = {0};
		pick(lately, () -> at(200 + searches[0]++, 0));
		assertEquals(TargetHistory.MAX_SEARCHES, searches[0]);
	}
}
