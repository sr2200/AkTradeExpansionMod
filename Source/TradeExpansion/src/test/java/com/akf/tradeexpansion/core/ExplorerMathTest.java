package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExplorerMathTest {
	@Test
	void parsesSites() {
		ExplorerMath.Site s = ExplorerMath.parse("minecraft:desert_pyramid | minecraft:chests/desert_pyramid | 2 | 2.0 | 0.85 | minecraft:sandstone");
		assertNotNull(s);
		assertEquals("minecraft:desert_pyramid", s.site());
		assertEquals("minecraft:chests/desert_pyramid", s.lootTable());
		assertEquals(2, s.rolls());
		assertEquals(2.0, s.days(), 1e-9);
		assertEquals(0.85, s.success(), 1e-9);
		assertEquals("minecraft:sandstone", s.icon());
	}

	@Test
	void rejectsBadSites() {
		assertNull(ExplorerMath.parse(null));
		assertNull(ExplorerMath.parse("minecraft:desert_pyramid|minecraft:chests/desert_pyramid|2|2.0|0.85")); // no icon
		assertNull(ExplorerMath.parse("desert_pyramid|minecraft:chests/desert_pyramid|2|2.0|0.85|minecraft:sandstone")); // no namespace
		assertNull(ExplorerMath.parse("minecraft:a|minecraft:b|0|2.0|0.85|minecraft:c")); // rolls
		assertNull(ExplorerMath.parse("minecraft:a|minecraft:b|2|0|0.85|minecraft:c")); // days
		assertNull(ExplorerMath.parse("minecraft:a|minecraft:b|2|2|1.5|minecraft:c")); // success
		assertNull(ExplorerMath.parse("minecraft:a|minecraft:b|x|2|0.5|minecraft:c"));
	}

	@Test
	void costs() {
		assertEquals(200, ExplorerMath.fee(100, 2.0));
		assertEquals(250, ExplorerMath.fee(100, 2.5));
		assertEquals(0, ExplorerMath.fee(-5, 2.0));
		assertEquals(16, ExplorerMath.provisions(8, 2.0));
		assertEquals(20, ExplorerMath.provisions(8, 2.5));
		assertEquals(4, ExplorerMath.provisions(8, 0.45)); // 3.6 rounded up
		assertEquals(0, ExplorerMath.provisions(0, 2.0));
	}

	@Test
	void skill() {
		assertEquals(0, ExplorerMath.skill(0, 0.03, 0.45), 1e-9);
		assertEquals(0.12, ExplorerMath.skill(4, 0.03, 0.45), 1e-9);
		assertEquals(0.45, ExplorerMath.skill(100, 0.03, 0.45), 1e-9); // the limit
		assertEquals(0, ExplorerMath.skill(-3, 0.03, 0.45), 1e-9);
		assertEquals(0, ExplorerMath.skill(10, 0.03, 0), 1e-9); // switched off
		assertEquals(0.5, ExplorerMath.skilledSuccess(0.5, 0), 1e-9);
		assertEquals(0.725, ExplorerMath.skilledSuccess(0.5, 0.45), 1e-9);
		assertEquals(1.0, ExplorerMath.skilledSuccess(1.0, 0.2), 1e-9);
	}

	@Test
	void trips() {
		assertEquals(48000, ExplorerMath.tripTicks(2.0, 24000));
		assertEquals(1200, ExplorerMath.tripTicks(0.01, 24000)); // at least a minute
		assertTrue(ExplorerMath.succeeds(0.8, 0.79));
		assertFalse(ExplorerMath.succeeds(0.8, 0.8));
		assertFalse(ExplorerMath.succeeds(0, 0));
		assertTrue(ExplorerMath.succeeds(1, 0.999));
		assertEquals(800, ExplorerMath.siteDistance(2.0, 800), 1e-9);
	}
}
