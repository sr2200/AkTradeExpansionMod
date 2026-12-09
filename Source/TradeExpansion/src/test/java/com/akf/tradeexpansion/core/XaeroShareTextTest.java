package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class XaeroShareTextTest {
	/** What Xaero's Minimap 26.6.3 reads from a share line (WaypointSharingHandler, as far as this test needs it). */
	private record Read(String name, String initials, int x, int y, int z, int color, String dimension) {
	}

	private static Read read(String line) {
		String[] p = line.substring(line.indexOf("xaero-waypoint:")).split(":");
		assertTrue(p.length >= 10, line);
		String dest = p[9];
		assertTrue(dest.startsWith("Internal-") && !dest.equals("Internal-"), dest);
		int dash = dest.lastIndexOf('-');
		if (dash == "Internal".length()) dash = dest.length();
		String dim = unescape(dest.substring("Internal-".length(), dash));
		assertEquals(1, dim.split("/").length, dest);
		assertEquals(dim.replaceAll("[^a-zA-Z0-9_]+", ""), dim, "Xaero's error 18");
		return new Read(unescape(p[1]), unescape(p[2]), Integer.parseInt(p[3]), Integer.parseInt(p[4]), Integer.parseInt(p[5]),
				Integer.parseInt(p[6]), dim);
	}

	private static String unescape(String s) {
		return s.replace("^ast^", "*").replace("-", "_").replace("^min^", "-").replace("^col^", ":");
	}

	@Test
	void plainName() {
		String line = XaeroShareText.of("北の港町", 120, 64, -340, "overworld");
		assertEquals("xaero-waypoint:北の港町:北:120:64:-340:6:false:0:Internal-overworld-waypoints", line);
		assertEquals(new Read("北の港町", "北", 120, 64, -340, 6, "overworld"), read(line));
	}

	@Test
	void netherAndEndAreOneWord() {
		assertEquals("the_nether", read(XaeroShareText.of("a", 0, 0, 0, "the_nether")).dimension());
		assertEquals("the_end", read(XaeroShareText.of("a", 0, 0, 0, "the_end")).dimension());
		// A mod's dimension path: Xaero's compares it with the same characters removed.
		assertEquals("deepcaves", read(XaeroShareText.of("a", 0, 0, 0, "deep/caves")).dimension());
	}

	@Test
	void symbolsInTheNameSurvive() {
		String name = "Old-Town_Market*2: East";
		assertEquals(name, read(XaeroShareText.of(name, 1, 2, 3, "overworld")).name());
		assertEquals("-", read(XaeroShareText.of("-x", 1, 2, 3, "overworld")).initials());
		assertEquals("_", read(XaeroShareText.of("_x", 1, 2, 3, "overworld")).initials());
	}

	@Test
	void longNameIsCut() {
		String name = "あ".repeat(40);
		Read r = read(XaeroShareText.of(name, 0, 0, 0, "overworld"));
		assertEquals(XaeroShareText.MAX_NAME, r.name().length());
		// Not splitting a surrogate pair at the end.
		String emoji = "a".repeat(31) + "🍎" + "b";
		assertEquals("a".repeat(31), read(XaeroShareText.of(emoji, 0, 0, 0, "overworld")).name());
		assertEquals("🍎", read(XaeroShareText.of("🍎x", 0, 0, 0, "overworld")).initials());
	}

	@Test
	void emptyOrFormattedName() {
		assertEquals("Market", read(XaeroShareText.of("  ", 0, 0, 0, "overworld")).name());
		assertEquals("Market", read(XaeroShareText.of(null, 0, 0, 0, null)).name());
		// Xaero's drops "§x" from the whole line; done here first so the name length is right.
		assertEquals("ab", read(XaeroShareText.of("§6a§rb", 0, 0, 0, "overworld")).name());
	}
}
