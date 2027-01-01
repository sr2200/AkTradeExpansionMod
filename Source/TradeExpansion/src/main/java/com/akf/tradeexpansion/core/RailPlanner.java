package com.akf.tradeexpansion.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * C-9 (v2.27): finds where a railway can run over the terrain (A*), one block up or down a step. The work is done in
 * slices ({@link #run}) so that a tick never takes long, and waits where the terrain is not loaded yet.
 * <p>
 * Directions are 0 south, 1 west, 2 north, 3 east (Minecraft's 2D data values).
 */
public final class RailPlanner {
	private static final int[] DX = {0, -1, 0, 1};
	private static final int[] DZ = {1, 0, -1, 0};
	private static final double TURN = 0.5;
	private static final double SLOPE = 0.8;
	/** Rails of one line in the same column are at least this far apart: a bridge over a cart with a rider. */
	public static final int APART = 4;
	/** Times to look again, when the way found runs into itself. */
	private static final int RETRIES = 30;
	/** How far back a path is checked for running into itself while looking. */
	private static final int LOOP_CHECK = 16;

	public interface Terrain {
		/** What a rail at this place costs on top of the distance (0: natural ground); negative: no rail can be here. */
		double cost(int x, int y, int z);

		/** The second block above the rail is free too (needed on slopes). */
		boolean headroom(int x, int y, int z);

		/** The column and those around it are loaded; false: they are asked for, and the search waits. */
		boolean ready(int x, int z);
	}

	/**
	 * A rail of the path.
	 *
	 * @param dir the direction it was entered in, -1 for the first one
	 * @param dy  the step up (1) or down (-1) with which it was entered
	 */
	public record Cell(int x, int y, int z, int dir, int dy) {
		public static Cell start(int x, int y, int z) {
			return new Cell(x, y, z, -1, 0);
		}

		public boolean samePlace(Cell o) {
			return x == o.x && y == o.y && z == o.z;
		}
	}

	/** Where to go: this very block ({@code reach} 0), or beside it (at most {@code reach} blocks away, one up or down). */
	public record Goal(int x, int y, int z, int reach) {
		public boolean reached(int px, int py, int pz) {
			if (reach == 0) return px == x && py == y && pz == z;
			int side = Math.max(Math.abs(px - x), Math.abs(pz - z));
			return side >= 1 && side <= reach && Math.abs(py - y) <= 1;
		}

		double distance(int px, int py, int pz) {
			return Math.max(Math.max(0, Math.abs(px - x) + Math.abs(pz - z) - 2 * reach), Math.abs(py - y) - 1);
		}
	}

	/** {@code NONE}: every place that can be reached was looked at; {@code LIMIT}: given up before that. */
	public enum End { GOAL, NONE, LIMIT }

	/**
	 * How to look. {@code greed} above 1: far fewer places are looked at, for a way that may be a little longer than the
	 * best; {@code maxNodes}: given up after this many places.
	 */
	public record Search(double greed, int maxNodes) {
	}

	private record Node(Cell cell, Node parent, double g, double h, double f) {
	}

	private final Terrain terrain;
	private final Goal goal;
	private final List<Cell> starts;
	private final Iterator<Search> searches;
	private Search search;
	private final PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(Node::f).thenComparingDouble(Node::h));
	private final Map<Cell, Double> best = new HashMap<>();
	/** Where a way found before ran into itself. */
	private final Set<Cell> banned = new HashSet<>();
	private int expanded;
	private int before;
	private End end;
	private List<Cell> path = List.of();
	private Node nearest;
	private boolean waiting;

	/** {@code searches} are tried one after the other, each when the one before reached its limit. */
	public RailPlanner(Terrain terrain, List<Cell> starts, Goal goal, List<Search> searches) {
		this.terrain = terrain;
		this.goal = goal;
		this.starts = List.copyOf(starts);
		this.searches = searches.iterator();
		begin();
	}

	private void begin() {
		search = searches.next();
		restart();
	}

	private void restart() {
		before = expanded;
		open.clear();
		best.clear();
		for (Cell c : starts) add(c, null, 0);
	}

	/** Looks at up to {@code budget} places more; true when finished ({@link #end}); false also while waiting for chunks. */
	public boolean run(int budget) {
		while (end == null && budget-- > 0) {
			Node n = open.peek();
			if (n == null) {
				end = End.NONE;
				break;
			}
			if (expanded - before > search.maxNodes) {
				if (searches.hasNext()) {
					begin();
					continue;
				}
				end = End.LIMIT;
				break;
			}
			Cell c = n.cell;
			if (!terrain.ready(c.x, c.z)) {
				waiting = true;
				return false;
			}
			waiting = false;
			open.poll();
			expanded++;
			if (best.get(c) < n.g) continue;
			if (nearest == null || n.h < nearest.h) nearest = n;
			if (goal.reached(c.x, c.y, c.z)) {
				finish(n);
				break;
			}
			for (int d = 0; d < 4; d++) {
				for (int dy = 1; dy >= -1; dy--) if (allowed(c, d, dy)) step(n, d, dy);
			}
		}
		return end != null;
	}

	/** Slopes are straight: into a slope, along it and out of its lower end the direction stays the same. */
	static boolean allowed(Cell c, int d, int dy) {
		if (c.dir < 0) return true;
		if (d == (c.dir ^ 2)) return false;
		if (c.dy < 0) return d == c.dir && dy <= 0;
		return dy <= 0 || d == c.dir;
	}

	private void step(Node n, int d, int dy) {
		Cell c = n.cell;
		int x = c.x + DX[d], y = c.y + dy, z = c.z + DZ[d];
		if (banned.contains(Cell.start(x, y, z))) return;
		double cost = terrain.cost(x, y, z);
		if (cost < 0) return;
		if (dy > 0 && !terrain.headroom(c.x, c.y, c.z) || dy < 0 && !terrain.headroom(x, y, z)) return;
		Node p = n;
		for (int i = 0; p != null && i < LOOP_CHECK; i++, p = p.parent) {
			if (p.cell.x == x && p.cell.z == z && Math.abs(p.cell.y - y) < APART) return;
		}
		double g = n.g + 1 + cost + (c.dir >= 0 && d != c.dir ? TURN : 0) + (dy != 0 ? SLOPE : 0);
		add(new Cell(x, y, z, d, dy), n, g);
	}

	private void add(Cell c, Node from, double g) {
		Double known = best.get(c);
		if (known != null && known <= g) return;
		best.put(c, g);
		double h = goal.distance(c.x, c.y, c.z);
		open.add(new Node(c, from, g, h, g + search.greed * h));
	}

	private void finish(Node n) {
		LinkedList<Cell> cells = new LinkedList<>();
		for (Node p = n; p != null; p = p.parent) cells.addFirst(p.cell);
		path = new ArrayList<>(cells);
		Cell clash = clash(path);
		end = clash == null ? End.GOAL : End.NONE;
		if (clash == null) return;
		path = List.of();
		if (banned.size() >= RETRIES) return;
		banned.add(Cell.start(clash.x, clash.y, clash.z));
		end = null;
		restart();
	}

	/** The first rail that comes too close over or under one laid before it (a longer loop than {@link #LOOP_CHECK}), or null. */
	private static Cell clash(List<Cell> path) {
		Map<Long, List<Cell>> columns = new HashMap<>();
		for (Cell c : path) {
			List<Cell> column = columns.computeIfAbsent((long) c.x << 32 | c.z & 0xFFFFFFFFL, k -> new ArrayList<>(1));
			for (Cell o : column) if (Math.abs(o.y - c.y) < APART) return c;
			column.add(c);
		}
		return null;
	}

	/** For each rail how many rails away the nearest slope is, 0 on it. */
	public static int[] fromSlopes(List<Cell> path) {
		int[] away = new int[path.size()];
		int since = path.size();
		for (int i = 0; i < away.length; i++) away[i] = since = path.get(i).dy != 0 || i + 1 < away.length && path.get(i + 1).dy != 0 ? 0 : since + 1;
		for (int i = away.length - 2; i >= 0; i--) away[i] = Math.min(away[i], away[i + 1] + 1);
		return away;
	}

	/** The lower end of a slope: a third block above the rail has to be free. */
	public static boolean low(Cell c, Cell next) {
		return c.dy < 0 || next != null && next.dy > 0;
	}

	public End end() {
		return end;
	}

	/** The rails from the start (it is the first one); empty without a way. */
	public List<Cell> path() {
		return path;
	}

	/** The last {@link #run} stopped because the terrain is not loaded. */
	public boolean waiting() {
		return waiting;
	}

	/** Places looked at so far. */
	public int expanded() {
		return expanded;
	}

	/** The place closest to the goal that can be reached (where it does not go on), or null. */
	public Cell nearest() {
		return nearest == null ? null : nearest.cell;
	}

	/** Which way a rail lies: straight along one axis, up towards a direction, or a curve joining two directions. */
	public record Shape(int a, int b, int up) {
		public boolean straight() {
			return a == (b ^ 2);
		}
	}

	/** The rail at {@code c} when the next one is {@code next} (null: the last one). */
	public static Shape shape(Cell c, Cell next) {
		if (next == null && c.dir < 0) return new Shape(0, 2, -1);
		int out = next == null ? c.dir : next.dir;
		int in = c.dir < 0 ? out ^ 2 : c.dir ^ 2;
		int up = next != null && next.dy > 0 ? out : c.dy < 0 ? in : -1;
		return new Shape(in, out, up);
	}
}
