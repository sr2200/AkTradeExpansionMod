package com.akf.tradeexpansion.core;

import java.util.HashMap;
import java.util.Map;

/**
 * AB-20 (v1.62): surveyed maps. Which chunks a walked map shows, the record of the land sold maps already showed and
 * what a map is worth. A map is 128 x 128 pixels; a pixel covers {@code 2^scale} blocks a side and is 0 while unexplored.
 */
public final class SurveyMath {
	public static final int MAP_SIZE = 128;

	private SurveyMath() {
	}

	/** Packs chunk coordinates into one key. */
	public static long key(int chunkX, int chunkZ) {
		return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
	}

	public static int keyX(long key) {
		return (int) (key >> 32);
	}

	public static int keyZ(long key) {
		return (int) key;
	}

	/** The first block (x or z) pixel {@code pixel} of a map centered on {@code center} at {@code scale} covers (as vanilla draws maps). */
	public static int pixelStart(int center, int scale, int pixel) {
		int size = 1 << scale;
		return (center / size + pixel - MAP_SIZE / 2) * size; // integer division like vanilla
	}

	/**
	 * The chunks a map shows: at scale 4 and more every explored pixel shows its whole chunks; at a smaller scale a chunk
	 * counts when at least half of its pixels are explored (so a few pixels at the edge of the walked land do not count).
	 *
	 * @param colors the map's 128 x 128 colors (index x + z * 128), 0 = unexplored
	 */
	public static long[] chunks(byte[] colors, int centerX, int centerZ, int scale) {
		if (colors == null || colors.length < MAP_SIZE * MAP_SIZE || scale < 0 || scale > 4) return new long[0];
		int size = 1 << scale;
		java.util.LinkedHashSet<Long> out = new java.util.LinkedHashSet<>();
		if (size >= 16) {
			int perPixel = size / 16;
			for (int z = 0; z < MAP_SIZE; z++) {
				for (int x = 0; x < MAP_SIZE; x++) {
					if (colors[x + z * MAP_SIZE] == 0) continue;
					int cx = pixelStart(centerX, scale, x) >> 4, cz = pixelStart(centerZ, scale, z) >> 4;
					for (int dz = 0; dz < perPixel; dz++) {
						for (int dx = 0; dx < perPixel; dx++) out.add(key(cx + dx, cz + dz));
					}
				}
			}
		} else {
			int pixelsPerChunk = (16 / size) * (16 / size);
			Map<Long, Integer> explored = new HashMap<>();
			for (int z = 0; z < MAP_SIZE; z++) {
				for (int x = 0; x < MAP_SIZE; x++) {
					if (colors[x + z * MAP_SIZE] == 0) continue;
					explored.merge(key(pixelStart(centerX, scale, x) >> 4, pixelStart(centerZ, scale, z) >> 4), 1, Integer::sum);
				}
			}
			explored.forEach((k, n) -> {
				if (n * 2 >= pixelsPerChunk) out.add(k);
			});
		}
		long[] result = new long[out.size()];
		int i = 0;
		for (long k : out) result[i++] = k;
		return result;
	}

	/**
	 * v1.69: how much more the land is worth for being far away: the mean over {@code chunks} of 1 + {@code perThousand}
	 * for each 1,000 blocks from ({@code originX}, {@code originZ}), each chunk at most {@code max}.
	 */
	public static double distanceMultiplier(long[] chunks, double originX, double originZ, double perThousand, double max) {
		if (chunks.length == 0 || perThousand <= 0 || max <= 1) return 1;
		double sum = 0;
		for (long c : chunks) {
			double dx = keyX(c) * 16.0 + 8 - originX, dz = keyZ(c) * 16.0 + 8 - originZ;
			sum += Math.min(max, 1 + perThousand * Math.sqrt(dx * dx + dz * dz) / 1000);
		}
		return sum / chunks.length;
	}

	/**
	 * What a map with {@code newChunks} chunks of new land is worth (copper, rounded down): {@code perChunk} each, at most
	 * {@code max}, times {@code multiplier} (v1.69: the distance and the dimension; the limit grows with it, so far land pays
	 * more on large maps too).
	 */
	public static long price(int newChunks, double perChunk, double max, double multiplier) {
		if (newChunks <= 0 || perChunk <= 0 || max <= 0 || multiplier <= 0) return 0;
		return (long) Math.floor(Math.min(newChunks * perChunk, max) * multiplier + 1e-9);
	}

	/**
	 * The chunks sold maps showed, in regions of 32 x 32 chunks (1024 bits each). Not thread safe.
	 */
	public static final class ChunkSet {
		public static final int REGION_BITS = 5;
		public static final int WORDS = (1 << REGION_BITS) * (1 << REGION_BITS) / 64;
		private final Map<Long, long[]> regions = new HashMap<>();

		public boolean contains(long chunk) {
			long[] bits = regions.get(region(chunk));
			int bit = bit(chunk);
			return bits != null && (bits[bit >> 6] & (1L << (bit & 63))) != 0;
		}

		/** Adds the chunk; true when it was not there yet. */
		public boolean add(long chunk) {
			long[] bits = regions.computeIfAbsent(region(chunk), r -> new long[WORDS]);
			int bit = bit(chunk);
			long mask = 1L << (bit & 63);
			if ((bits[bit >> 6] & mask) != 0) return false;
			bits[bit >> 6] |= mask;
			return true;
		}

		/** How many of {@code chunks} are not in the set (each counted once). */
		public int countNew(long[] chunks) {
			java.util.HashSet<Long> seen = new java.util.HashSet<>();
			int n = 0;
			for (long c : chunks) {
				if (!contains(c) && seen.add(c)) n++;
			}
			return n;
		}

		/** Adds every chunk; returns how many were new. */
		public int addAll(long[] chunks) {
			int n = 0;
			for (long c : chunks) {
				if (add(c)) n++;
			}
			return n;
		}

		public int size() {
			int n = 0;
			for (long[] bits : regions.values()) {
				for (long w : bits) n += Long.bitCount(w);
			}
			return n;
		}

		/** The regions (key: {@link #key} of the region coordinates) and their bits, for saving. */
		public Map<Long, long[]> regions() {
			return regions;
		}

		/** Restores a saved region (bits of a wrong length are ignored). */
		public void putRegion(int regionX, int regionZ, long[] bits) {
			if (bits.length != WORDS) return;
			regions.put(key(regionX, regionZ), bits.clone());
		}

		private static long region(long chunk) {
			return key(keyX(chunk) >> REGION_BITS, keyZ(chunk) >> REGION_BITS);
		}

		private static int bit(long chunk) {
			int mask = (1 << REGION_BITS) - 1;
			return (keyX(chunk) & mask) | (keyZ(chunk) & mask) << REGION_BITS;
		}
	}
}
