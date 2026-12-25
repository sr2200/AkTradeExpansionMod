package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurveyMathTest {
	private static byte[] filled() {
		byte[] colors = new byte[128 * 128];
		java.util.Arrays.fill(colors, (byte) 5);
		return colors;
	}

	@Test
	void keys() {
		long k = SurveyMath.key(-3, 7);
		assertEquals(-3, SurveyMath.keyX(k));
		assertEquals(7, SurveyMath.keyZ(k));
		assertEquals(Integer.MIN_VALUE, SurveyMath.keyZ(SurveyMath.key(5, Integer.MIN_VALUE)));
	}

	@Test
	void pixelsLikeVanilla() {
		// A scale 0 map centered at (0, 0) covers -64..63.
		assertEquals(-64, SurveyMath.pixelStart(0, 0, 0));
		assertEquals(63, SurveyMath.pixelStart(0, 0, 127));
		// Scale 4: 16 blocks a pixel, a map of 2048 blocks.
		assertEquals(-1024, SurveyMath.pixelStart(0, 4, 0));
		assertEquals(1008, SurveyMath.pixelStart(0, 4, 127));
	}

	@Test
	void fullMapChunks() {
		assertEquals(64, SurveyMath.chunks(filled(), 0, 0, 0).length); // 128 x 128 blocks
		assertEquals(256, SurveyMath.chunks(filled(), 0, 0, 1).length);
		assertEquals(16384, SurveyMath.chunks(filled(), 0, 0, 4).length);
		assertEquals(0, SurveyMath.chunks(new byte[128 * 128], 0, 0, 0).length);
		assertEquals(0, SurveyMath.chunks(new byte[10], 0, 0, 0).length);
	}

	@Test
	void halfExploredChunks() {
		byte[] colors = new byte[128 * 128];
		// Scale 0: chunk (-4, -4) is pixels 0..15; explore half of it (rows 0..7), and a quarter of the next one.
		for (int z = 0; z < 8; z++) {
			for (int x = 0; x < 16; x++) colors[x + z * 128] = 1;
			for (int x = 16; x < 20; x++) colors[x + z * 128] = 1;
		}
		long[] chunks = SurveyMath.chunks(colors, 0, 0, 0);
		assertEquals(1, chunks.length);
		assertEquals(SurveyMath.key(-4, -4), chunks[0]);
	}

	@Test
	void prices() {
		assertEquals(32, SurveyMath.price(64, 0.5, 1000, 1));
		assertEquals(1000, SurveyMath.price(16384, 0.5, 1000, 1));
		assertEquals(0, SurveyMath.price(1, 0.5, 1000, 1)); // rounded down
		assertEquals(0, SurveyMath.price(0, 0.5, 1000, 1));
		assertEquals(0, SurveyMath.price(10, 0, 1000, 1));
		assertEquals(48, SurveyMath.price(64, 0.5, 1000, 1.5));
		assertEquals(3000, SurveyMath.price(16384, 0.5, 1000, 3)); // the limit grows too
		assertEquals(0, SurveyMath.price(64, 0.5, 1000, 0));
	}

	@Test
	void farLandIsWorthMore() {
		long[] here = {SurveyMath.key(0, 0)};
		assertEquals(1, SurveyMath.distanceMultiplier(here, 8, 8, 0.5, 2), 1e-9);
		assertEquals(1.5, SurveyMath.distanceMultiplier(here, 1008, 8, 0.5, 2), 1e-9);
		assertEquals(1.25, SurveyMath.distanceMultiplier(here, 8, -492, 0.5, 2), 1e-9);
		assertEquals(2, SurveyMath.distanceMultiplier(here, 50_000, 8, 0.5, 2), 1e-9); // at most the maximum
		// Two chunks, 0 and 2,000 blocks away: the mean of 1 and 2.
		assertEquals(1.5, SurveyMath.distanceMultiplier(new long[] {SurveyMath.key(0, 0), SurveyMath.key(125, 0)}, 8, 8, 0.5, 5), 1e-9);
		assertEquals(1, SurveyMath.distanceMultiplier(here, 50_000, 8, 0, 2), 1e-9); // off
		assertEquals(1, SurveyMath.distanceMultiplier(new long[0], 0, 0, 0.5, 2), 1e-9);
	}

	@Test
	void chunkSet() {
		SurveyMath.ChunkSet set = new SurveyMath.ChunkSet();
		long[] map = SurveyMath.chunks(filled(), 0, 0, 0);
		assertEquals(64, set.countNew(map));
		assertEquals(64, set.addAll(map));
		assertEquals(0, set.countNew(map));
		assertEquals(64, set.size());
		// An overlapping map half to the east: only its other half is new.
		long[] east = SurveyMath.chunks(filled(), 64, 0, 0);
		assertEquals(32, set.countNew(east));
		assertTrue(set.contains(SurveyMath.key(-1, -1)));
		assertFalse(set.contains(SurveyMath.key(100, -1)));
		assertTrue(set.add(SurveyMath.key(-100000, 99999)));
		assertFalse(set.add(SurveyMath.key(-100000, 99999)));
		// Save and restore.
		SurveyMath.ChunkSet copy = new SurveyMath.ChunkSet();
		set.regions().forEach((k, bits) -> copy.putRegion(SurveyMath.keyX(k), SurveyMath.keyZ(k), bits));
		assertEquals(65, copy.size());
		assertTrue(copy.contains(SurveyMath.key(-100000, 99999)));
		assertEquals(1, copy.countNew(new long[] {SurveyMath.key(5, 5), SurveyMath.key(5, 5)}));
	}
}
