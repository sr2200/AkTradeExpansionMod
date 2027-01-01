package com.akf.tradeexpansion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.akf.tradeexpansion.core.RailPlanner.Cell;
import com.akf.tradeexpansion.core.RailPlanner.End;
import com.akf.tradeexpansion.core.RailPlanner.Goal;
import com.akf.tradeexpansion.core.RailPlanner.Search;
import com.akf.tradeexpansion.core.RailPlanner.Shape;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntBinaryOperator;
import org.junit.jupiter.api.Test;

/** C-9: the way of a railway over the terrain. */
class RailPlannerTest {
	/** Terrain by the height of each column; -1000: no ground. */
	private record Heights(IntBinaryOperator height, int size) implements RailPlanner.Terrain {
		@Override
		public double cost(int x, int y, int z) {
			return Math.abs(x) <= size && Math.abs(z) <= size && height.applyAsInt(x, z) == y ? 0 : -1;
		}

		@Override
		public boolean headroom(int x, int y, int z) {
			return true;
		}

		@Override
		public boolean ready(int x, int z) {
			return true;
		}
	}

	private static RailPlanner plan(IntBinaryOperator height, int size, Cell start, Goal goal) {
		RailPlanner p = new RailPlanner(new Heights(height, size), List.of(start), goal, List.of(new Search(2, 100_000)));
		int slices = 0;
		while (!p.run(500)) assertTrue(++slices < 1000);
		check(p.path());
		return p;
	}

	/** Every step is one block, and slopes are entered and left straight. */
	private static void check(List<Cell> path) {
		Set<Cell> places = new HashSet<>();
		for (int i = 0; i < path.size(); i++) {
			Cell c = path.get(i);
			assertTrue(places.add(Cell.start(c.x(), c.y(), c.z())), "twice at " + c);
			if (i == 0) continue;
			Cell before = path.get(i - 1);
			assertEquals(1, Math.abs(c.x() - before.x()) + Math.abs(c.z() - before.z()));
			assertEquals(c.dy(), c.y() - before.y());
			assertTrue(RailPlanner.allowed(before, c.dir(), c.dy()));
			Shape shape = RailPlanner.shape(before, c);
			if (shape.up() >= 0) assertTrue(shape.straight(), "a curve on a slope at " + before);
		}
	}

	@Test
	void flatGroundIsTheShortestWayWithOneTurn() {
		RailPlanner p = plan((x, z) -> 0, 100, Cell.start(0, 0, 0), new Goal(30, 0, 12, 0));
		assertEquals(End.GOAL, p.end());
		assertEquals(43, p.path().size());
		int turns = 0;
		for (int i = 2; i < p.path().size(); i++) if (p.path().get(i).dir() != p.path().get(i - 1).dir()) turns++;
		assertEquals(1, turns);
	}

	@Test
	void besideAStation() {
		RailPlanner p = plan((x, z) -> x == 30 && z == 0 ? 1 : 0, 100, Cell.start(0, 0, 0), new Goal(30, 0, 0, 2));
		Cell last = p.path().getLast();
		assertTrue(last.x() >= 28 && !(last.x() == 30 && last.z() == 0));
	}

	@Test
	void hillsAreClimbedAndCliffsWalkedAround() {
		// a hill 5 high with slopes of 1:1
		RailPlanner hill = plan((x, z) -> Math.max(0, 5 - Math.abs(x - 20)), 100, Cell.start(0, 0, 0), new Goal(40, 0, 0, 0));
		assertEquals(41, hill.path().size());
		assertEquals(5, hill.path().stream().mapToInt(Cell::y).max().orElseThrow());
		// a cliff 10 high, 21 wide
		RailPlanner cliff = plan((x, z) -> x == 20 && Math.abs(z) <= 10 ? 10 : 0, 100, Cell.start(0, 0, 0), new Goal(40, 0, 0, 0));
		assertEquals(41 + 22, cliff.path().size());
	}

	@Test
	void waitsForTheTerrain() {
		int[] loaded = {10};
		RailPlanner p = new RailPlanner(new RailPlanner.Terrain() {
			@Override
			public double cost(int x, int y, int z) {
				return y == 0 ? 0 : -1;
			}

			@Override
			public boolean headroom(int x, int y, int z) {
				return true;
			}

			@Override
			public boolean ready(int x, int z) {
				return x < loaded[0];
			}
		}, List.of(Cell.start(0, 0, 0)), new Goal(30, 0, 0, 0), List.of(new Search(2, 100_000)));
		assertFalse(p.run(10_000));
		assertTrue(p.waiting());
		loaded[0] = 100;
		assertTrue(p.run(10_000));
		assertEquals(31, p.path().size());
	}

	@Test
	void noWay() {
		RailPlanner p = plan((x, z) -> Math.max(Math.abs(x), Math.abs(z)) == 10 ? -1000 : 0, 50, Cell.start(0, 0, 0), new Goal(30, 0, 0, 0));
		assertEquals(End.NONE, p.end());
		assertTrue(p.path().isEmpty());
	}

	/** Ground that costs more than a little greed makes up for (a forest), so that the careful search spreads out. */
	private static RailPlanner forest(List<Search> searches) {
		RailPlanner p = new RailPlanner(new RailPlanner.Terrain() {
			@Override
			public double cost(int x, int y, int z) {
				return y == 0 && Math.abs(z) <= 200 ? 2 : -1;
			}

			@Override
			public boolean headroom(int x, int y, int z) {
				return true;
			}

			@Override
			public boolean ready(int x, int z) {
				return true;
			}
		}, List.of(Cell.start(0, 0, 0)), new Goal(300, 0, 40, 0), searches);
		while (!p.run(500)) assertFalse(p.waiting());
		return p;
	}

	@Test
	void givingUpIsNotTheSameAsNoWay() {
		RailPlanner p = forest(List.of(new Search(2, 5_000)));
		assertEquals(End.LIMIT, p.end());
		assertTrue(p.path().isEmpty());
		assertTrue(p.nearest().x() > 0);
	}

	@Test
	void aStraighterSearchFollowsWhenTheCarefulOneGivesUp() {
		RailPlanner p = forest(List.of(new Search(2, 5_000), new Search(4, 5_000)));
		assertEquals(End.GOAL, p.end());
		check(p.path());
		assertEquals(341, p.path().size());
		assertTrue(p.expanded() > 5_000);
		// the first one is enough: the second is not used
		assertEquals(forest(List.of(new Search(2, 200_000))).expanded(), forest(List.of(new Search(2, 200_000), new Search(4, 1))).expanded());
	}

	@Test
	void goingOnFromASlopeStaysStraight() {
		assertFalse(RailPlanner.allowed(new Cell(0, 0, 0, 3, -1), 0, 0));
		assertFalse(RailPlanner.allowed(new Cell(0, 0, 0, 3, -1), 3, 1));
		assertTrue(RailPlanner.allowed(new Cell(0, 0, 0, 3, -1), 3, -1));
		assertTrue(RailPlanner.allowed(new Cell(0, 0, 0, 3, 1), 0, 0)); // a curve on top of a slope
		assertFalse(RailPlanner.allowed(new Cell(0, 0, 0, 3, 0), 0, 1));
		assertFalse(RailPlanner.allowed(new Cell(0, 0, 0, 3, 0), 1, 0)); // no turning back
	}

	@Test
	void shapes() {
		Cell east = new Cell(0, 0, 0, 3, 0);
		assertEquals(new Shape(1, 3, -1), RailPlanner.shape(east, new Cell(1, 0, 0, 3, 0)));
		assertEquals(new Shape(1, 3, 3), RailPlanner.shape(east, new Cell(1, 1, 0, 3, 1)));
		assertEquals(new Shape(1, 0, -1), RailPlanner.shape(east, new Cell(0, 0, 1, 0, 0)));
		assertEquals(new Shape(1, 3, 1), RailPlanner.shape(new Cell(0, 0, 0, 3, -1), new Cell(1, 0, 0, 3, 0)));
		assertEquals(new Shape(1, 3, -1), RailPlanner.shape(Cell.start(0, 0, 0), new Cell(1, 0, 0, 3, 0)));
		assertEquals(new Shape(1, 3, -1), RailPlanner.shape(east, null));
	}

	@Test
	void stakesInTheWay() {
		// new stakes go where they lengthen the way the least
		List<int[]> route = new ArrayList<>(List.of(new int[] {10, 0}, new int[] {30, 0}));
		RailMath.insertStake(route, new int[] {20, 5}, new int[] {0, 0}, new int[] {40, 0});
		assertEquals(20, route.get(1)[0]);
		RailMath.insertStake(route, new int[] {38, 0}, new int[] {0, 0}, new int[] {40, 0});
		assertEquals(38, route.get(3)[0]);
		assertEquals(40 + 10, RailMath.length(route, new int[] {0, 0}, new int[] {40, 0}));
	}

	/** Only the given places can have rails; each with its cost. */
	private static RailPlanner planIn(java.util.Map<Cell, Double> places, Goal goal) {
		RailPlanner p = new RailPlanner(new RailPlanner.Terrain() {
			@Override
			public double cost(int x, int y, int z) {
				return places.getOrDefault(Cell.start(x, y, z), -1.0);
			}

			@Override
			public boolean headroom(int x, int y, int z) {
				return true;
			}

			@Override
			public boolean ready(int x, int z) {
				return true;
			}
		}, List.of(Cell.start(0, 0, 0)), goal, List.of(new Search(1, 100_000)));
		int slices = 0;
		while (!p.run(500)) assertTrue(++slices < 1000);
		return p;
	}

	/** East, up to the south, and back to the north over the first rails: 3 blocks above them, and 4 a little dearer. */
	private static java.util.Map<Cell, Double> loop(boolean higher) {
		java.util.Map<Cell, Double> places = new java.util.HashMap<>();
		for (int x = 0; x <= 10; x++) places.put(Cell.start(x, 0, 0), 0.0);
		places.put(Cell.start(10, 0, 1), 0.0);
		places.put(Cell.start(10, 1, 2), 0.0);
		places.put(Cell.start(10, 2, 3), 0.0);
		places.put(Cell.start(10, 3, 4), 0.0);
		for (int x = 5; x <= 10; x++) places.put(Cell.start(x, 3, 5), 0.0);
		for (int z = -3; z <= 4; z++) places.put(Cell.start(5, 3, z), 0.0);
		places.put(Cell.start(5, 4, -4), 0.0);
		places.put(Cell.start(5, 4, -5), 0.0);
		if (higher) for (int z = -3; z <= 1; z++) places.put(Cell.start(5, 4, z), 1.0);
		return places;
	}

	/** v2.34: a way that comes back too low over its own rails is no way; a higher one is looked for. */
	@Test
	void aWayDoesNotCrossItselfTooLow() {
		Goal goal = new Goal(5, 4, -5, 0);
		RailPlanner none = planIn(loop(false), goal);
		assertEquals(End.NONE, none.end());
		assertTrue(none.path().isEmpty());
		RailPlanner higher = planIn(loop(true), goal);
		assertEquals(End.GOAL, higher.end());
		check(higher.path());
		assertTrue(higher.path().stream().anyMatch(c -> c.samePlace(Cell.start(5, 4, 0))));
		assertTrue(higher.path().stream().noneMatch(c -> c.samePlace(Cell.start(5, 3, 0))));
	}

	@Test
	void distanceFromTheSlopes() {
		List<Cell> path = new ArrayList<>();
		int[] dy = {0, 0, 0, 1, 0, 0};
		for (int i = 0, y = 0; i < dy.length; i++) path.add(new Cell(i, y += dy[i], 0, 3, dy[i]));
		org.junit.jupiter.api.Assertions.assertArrayEquals(new int[] {2, 1, 0, 0, 1, 2}, RailPlanner.fromSlopes(path));
		org.junit.jupiter.api.Assertions.assertArrayEquals(new int[0], RailPlanner.fromSlopes(List.of()));
		assertTrue(RailPlanner.low(path.get(2), path.get(3))); // the foot of the slope
		assertFalse(RailPlanner.low(path.get(3), path.get(4))); // its top
		assertTrue(RailPlanner.low(new Cell(0, 0, 0, 3, -1), null));
		assertFalse(RailPlanner.low(path.get(5), null));
	}
}
