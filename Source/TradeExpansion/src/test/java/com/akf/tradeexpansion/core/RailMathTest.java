package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RailMathTest {
	@Test
	void fullWeightUntilItFadesThenDownToTheRoadAndGone() {
		assertEquals(0.85, RailMath.weight(0.85, 0.5, 0, 7, 14), 1e-9);
		assertEquals(0.85, RailMath.weight(0.85, 0.5, 7, 7, 14), 1e-9);
		assertEquals(0.675, RailMath.weight(0.85, 0.5, 10.5, 7, 14), 1e-9);
		assertEquals(0.5, RailMath.weight(0.85, 0.5, 13.999, 7, 14), 1e-3);
		assertEquals(0, RailMath.weight(0.85, 0.5, 14, 7, 14));
		assertEquals(0, RailMath.weight(0.85, 0.5, 30, 7, 14));
	}

	@Test
	void aClockMovedBackCountsAsJustRun() {
		assertEquals(0.85, RailMath.weight(0.85, 0.5, -3, 7, 14), 1e-9);
		assertFalse(RailMath.expired(-3, 14));
	}

	@Test
	void noFadeWhenItWouldEndBeforeItStarts() {
		assertEquals(0.85, RailMath.weight(0.85, 0.5, 6.9, 10, 7), 1e-9);
		assertEquals(0, RailMath.weight(0.85, 0.5, 7, 10, 7));
	}

	@Test
	void aRoadStrongerThanTheRailKeepsTheRailWeight() {
		// The floor never lifts the rail above its own weight while it fades.
		assertEquals(0.4, RailMath.weight(0.4, 0.5, 10, 7, 14), 1e-9);
	}

	@Test
	void daysLeftAndFading() {
		assertEquals(14, RailMath.daysLeft(0, 14));
		assertEquals(4, RailMath.daysLeft(10.5, 14));
		assertEquals(0, RailMath.daysLeft(20, 14));
		assertFalse(RailMath.fading(7, 7));
		assertTrue(RailMath.fading(7.1, 7));
	}

	@Test
	void aRunCountsWhenFastEnough() {
		// 1000 blocks at 2 blocks a second: 500 s = 10000 ticks, plus the grace.
		assertEquals(10000 + RailMath.GRACE_TICKS, RailMath.maxTicks(1000, 2));
		assertTrue(RailMath.counts(1000, 10000, 2));
		assertTrue(RailMath.counts(1000, 10000 + RailMath.GRACE_TICKS, 2));
		assertFalse(RailMath.counts(1000, 10001 + RailMath.GRACE_TICKS, 2));
		assertFalse(RailMath.counts(1000, -1, 2));
		assertTrue(RailMath.counts(1000, 1_000_000, 0)); // 0: no limit
	}

	@Test
	void railwaysAreKeptBeforeRoadsAndMarked() {
		var a = new RouteMath.Point(1, 0, 0);
		var b = new RouteMath.Point(2, 3000, 0);
		var c = new RouteMath.Point(3, 100, 0);
		// No signposts: the railway alone connects 1 and 2.
		var r = RouteMath.routes(List.of(), List.of(a, b, c), 64, 64, id -> 4, List.of(new RouteMath.Route(2, 1)));
		assertEquals(List.of(new RouteMath.Route(1, 2)), r.routes());
		assertTrue(r.rail(1, 2));
		assertTrue(r.rail(2, 1));
		assertFalse(r.rail(1, 3));
		// Limit 1 per market: the far railway is kept, the near road (1-3) is dropped.
		List<RouteMath.Point> posts = List.of(new RouteMath.Point(0, 30, 0), new RouteMath.Point(0, 70, 0));
		r = RouteMath.routes(posts, List.of(a, b, c), 64, 64, id -> 1, List.of(new RouteMath.Route(1, 2)));
		assertEquals(List.of(new RouteMath.Route(1, 2)), r.routes());
		assertEquals(List.of(new RouteMath.Route(1, 3)), r.blocked());
	}

	@Test
	void aRailwayToAMarketThatIsGoneIsLeftOut() {
		var a = new RouteMath.Point(1, 0, 0);
		var r = RouteMath.routes(List.of(), List.of(a), 64, 64, id -> 4, List.of(new RouteMath.Route(1, 9)));
		assertTrue(r.routes().isEmpty());
		assertTrue(r.rails().isEmpty());
	}

	/** C-9: what the screen says before the way is known. */
	@Test
	void whatARailwayTakes() {
		assertEquals(0, RailMath.railsNeeded(0));
		assertEquals(508, RailMath.railsNeeded(461));
		assertEquals(0, RailMath.boostersNeeded(0));
		assertEquals(1, RailMath.boostersNeeded(1));
		assertEquals(280, RailMath.boostersNeeded(1_399));
	}

	@Test
	void boostersAreCloserNearSlopes() {
		assertEquals(RailMath.BOOST_SLOPE, RailMath.boostEvery(0));
		assertEquals(RailMath.BOOST_NEAR, RailMath.boostEvery(1));
		assertEquals(RailMath.BOOST_NEAR, RailMath.boostEvery(RailMath.BOOST_REACH));
		assertEquals(RailMath.BOOST_FLAT, RailMath.boostEvery(RailMath.BOOST_REACH + 1));
	}
}
