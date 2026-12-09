package com.akf.tradeexpansion.core;

/**
 * Xaero's Minimap waypoint share text (I, v0.34): {@code xaero-waypoint:name:initials:x:y:z:color:rotation:yaw:destination}.
 * Xaero's Minimap turns such a system chat line into an "add waypoint" link. Not an official API: this follows what
 * Xaero's Minimap 26.6.3 (Minecraft 26.4) reads.
 * <ul>
 * <li>Name and initials are unescaped by Xaero's as {@code ^ast^ -> *}, {@code - -> _}, {@code ^min^ -> -}, and
 * {@code ^col^ -> :}; the name must be 1 to 32 characters long after that, the initials 1 to 3.</li>
 * <li>The destination {@code Internal-<dimension>-waypoints}: Xaero's takes the text between {@code Internal-} and the
 * last {@code -} as the dimension and matches it, with everything but letters, digits and {@code _} removed, against
 * the path of each dimension's id ({@code overworld}, {@code the_nether}, {@code the_end}, or a mod's).</li>
 * </ul>
 */
public final class XaeroShareText {
	/** Longest waypoint name Xaero's accepts. */
	public static final int MAX_NAME = 32;
	/** Gold in Xaero's waypoint colours (the chat colour order). */
	public static final int COLOR_GOLD = 6;

	private XaeroShareText() {
	}

	/**
	 * @param name          the waypoint name (a market's name)
	 * @param dimensionPath the path of the dimension's id, such as {@code the_nether}
	 */
	public static String of(String name, int x, int y, int z, String dimensionPath) {
		String plain = name == null ? "" : name.replaceAll("§.?", "").replaceAll("\\p{Cntrl}", "").strip();
		if (plain.isEmpty()) plain = "Market";
		plain = cut(plain, MAX_NAME);
		String initials = cut(plain, 1);
		String dimension = dimensionPath == null ? "" : dimensionPath.replaceAll("[^a-zA-Z0-9_]+", "");
		if (dimension.isEmpty()) dimension = "overworld";
		return "xaero-waypoint:" + escape(plain) + ":" + escape(initials) + ":" + x + ":" + y + ":" + z + ":" + COLOR_GOLD
				+ ":false:0:Internal-" + dimension + "-waypoints";
	}

	/** Escapes a name the way Xaero's unescapes it. */
	static String escape(String s) {
		return s.replace("-", "^min^").replace("_", "-").replace("*", "^ast^").replace(":", "^col^");
	}

	/** The first {@code max} characters, not splitting a surrogate pair. */
	static String cut(String s, int max) {
		if (s.length() <= max) return s;
		int end = max;
		if (Character.isHighSurrogate(s.charAt(end - 1))) end--;
		return end == 0 ? s.substring(0, Character.charCount(s.codePointAt(0))) : s.substring(0, end);
	}
}
