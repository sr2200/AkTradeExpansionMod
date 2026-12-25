package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpotMathTest {
	private static final double MIN = 256;

	private static SpotMath.Place known(long id, double x, double z) {
		return new SpotMath.Place(id, x, z, true);
	}

	private static double distance(SpotMath.Spot s, SpotMath.Place m) {
		return DistanceModel.horizontalDistance(s.x(), s.z(), m.x(), m.z());
	}

	@Test
	void theMiddleOfTwoFarMarketsIsBest() {
		SpotMath.Spot best = SpotMath.candidates(List.of(known(1, -400, 0), known(2, 400, 0)), 0, 500, MIN).getFirst();
		assertEquals(8, best.x());
		assertEquals(8, best.z());
		assertTrue(best.between());
		assertEquals(List.of(2L, 1L), best.near());
	}

	@Test
	void theMiddleIsBestSeenFromOneOfTheMarketsToo() {
		SpotMath.Spot best = SpotMath.candidates(List.of(known(1, 0, 0), known(2, 800, 0)), 0, 10, MIN).getFirst();
		assertEquals(408, best.x());
		assertEquals(8, best.z());
	}

	@Test
	void closeMarketsMoveTheSpotAside() {
		List<SpotMath.Place> markets = List.of(known(1, -150, 0), known(2, 150, 0));
		SpotMath.Spot best = SpotMath.candidates(markets, 0, 100, MIN).getFirst();
		assertEquals(2, best.near().size());
		assertFalse(best.between());
		assertTrue(best.z() > 200, "on the player's side: " + best);
	}

	@Test
	void everySpotKeepsTheDistanceToAllMarkets() {
		List<SpotMath.Place> markets = List.of(known(1, -300, 40), known(2, 310, -20), known(3, 90, 505), new SpotMath.Place(4, 0, 0, false));
		List<SpotMath.Spot> spots = SpotMath.candidates(markets, 30, 30, MIN);
		assertFalse(spots.isEmpty());
		for (SpotMath.Spot s : spots) {
			for (SpotMath.Place m : markets) assertTrue(distance(s, m) >= MIN, s + " is too close to " + m);
			assertTrue(s.distance() <= SpotMath.reach(MIN));
		}
	}

	@Test
	void unknownMarketsAreNeverNamed() {
		List<SpotMath.Spot> spots = SpotMath.candidates(List.of(new SpotMath.Place(7, 100, 0, false)), 0, 0, MIN);
		assertFalse(spots.isEmpty());
		assertTrue(spots.stream().allMatch(s -> s.near().isEmpty()));
	}

	@Test
	void withoutMarketsThePlayersPlaceIsFine() {
		SpotMath.Spot best = SpotMath.candidates(List.of(), 1000, -1000, MIN).getFirst();
		assertTrue(best.distance() < 16);
	}

	@Test
	void picksAreApartAndOnLand() {
		List<SpotMath.Place> markets = List.of(known(1, -400, 0), known(2, 400, 0));
		List<SpotMath.Spot> all = SpotMath.candidates(markets, 0, 0, MIN);
		SpotMath.Spot sunk = all.getFirst();
		List<SpotMath.Spot> picked = SpotMath.pick(all, 3, MIN, 24, s -> s.x() == sunk.x() && s.z() == sunk.z() ? -1 : 0.2);
		assertEquals(3, picked.size());
		for (SpotMath.Spot a : picked) {
			assertFalse(a.x() == sunk.x() && a.z() == sunk.z());
			for (SpotMath.Spot b : picked) {
				assertTrue(a == b || DistanceModel.horizontalDistance(a.x(), a.z(), b.x(), b.z()) >= MIN);
			}
		}
	}

	@Test
	void onlySoManySpotsAreSampled() {
		int[] asked = {0};
		SpotMath.pick(SpotMath.candidates(List.of(known(1, 0, 0)), 0, 0, MIN), 3, MIN, 4, s -> {
			asked[0]++;
			return 0;
		});
		assertEquals(4, asked[0]);
	}

	@Test
	void groundIsJudgedByWaterAndSlope() {
		assertEquals(0.5, SpotMath.ground(new int[] {70, 70, 70, 70, 70}, 63), 1e-9);
		assertEquals(0.25, SpotMath.ground(new int[] {70, 82, 70, 75, 70}, 63), 1e-9);
		assertEquals(0, SpotMath.ground(new int[] {70, 120, 70, 70, 70}, 63), 1e-9);
		assertEquals(-1, SpotMath.ground(new int[] {50, 70, 70, 70, 70}, 63), 1e-9);
		assertTrue(SpotMath.ground(new int[] {66, 60, 66, 66, 66}, 63) >= 0);
		assertEquals(-1, SpotMath.ground(new int[] {66, 60, 60, 66, 66}, 63), 1e-9);
	}
}
