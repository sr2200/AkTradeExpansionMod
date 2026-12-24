package com.akf.tradeexpansion.core;

/**
 * AE (v1.59): numbers of the auctions on the bulletin board. Minecraft-independent.
 */
public final class AuctionMath {
	private AuctionMath() {
	}

	/** One entry of {@code auction.items}: the item (with an optional {@code #enchantment}) and its value in copper. */
	public record Spec(String item, String enchantment, long value) {
		/** The key saved in a lot: {@code item} or {@code item#enchantment}. */
		public String key() {
			return enchantment.isEmpty() ? item : item + "#" + enchantment;
		}
	}

	/**
	 * Reads one entry of {@code auction.items}: {@code namespace:item=value} or {@code namespace:item#namespace:enchantment=value}.
	 * Returns {@code null} when it is not of that form or the value is not positive.
	 */
	public static Spec parse(String entry) {
		if (entry == null) return null;
		int eq = entry.lastIndexOf('=');
		if (eq <= 0 || eq == entry.length() - 1) return null;
		long value;
		try {
			value = Long.parseLong(entry.substring(eq + 1).trim());
		} catch (NumberFormatException e) {
			return null;
		}
		if (value <= 0) return null;
		String key = entry.substring(0, eq).trim();
		int hash = key.indexOf('#');
		String item = hash < 0 ? key : key.substring(0, hash).trim();
		String enchantment = hash < 0 ? "" : key.substring(hash + 1).trim();
		if (item.isEmpty() || hash >= 0 && enchantment.isEmpty()) return null;
		return new Spec(item, enchantment, value);
	}

	/** The opening bid: {@code value × ratio}, at least 1. */
	public static long startBid(long value, double ratio) {
		return Math.max(1, Math.round(value * ratio));
	}

	/**
	 * The least next bid: the opening bid when nobody bid yet, else the bid raised by {@code raise} (at least 1 copper
	 * more).
	 */
	public static long nextBid(long bid, boolean anyBid, double raise) {
		if (!anyBid) return Math.max(1, bid);
		return Math.max(bid + 1, (long) Math.ceil(bid * (1 + Math.max(0, raise)) - 1e-9));
	}

	/** The most a rival guild pays: {@code value ×} a multiplier between {@code min} and {@code max} ({@code fraction} in [0, 1)). */
	public static long rivalLimit(long value, double min, double max, double fraction) {
		double lo = Math.min(min, max);
		double hi = Math.max(min, max);
		return Math.max(1, Math.round(value * (lo + (hi - lo) * fraction)));
	}

	/**
	 * The guild's answer to a player's bid: the least next bid when the guild's limit reaches it, else -1 (the guild
	 * gives up).
	 */
	public static long rivalAnswer(long limit, long bid, double raise) {
		long next = nextBid(bid, true, raise);
		return next <= limit ? next : -1;
	}

	/** Days left of a lot ending on {@code endDay} (0 = it ends at the next morning). */
	public static int daysLeft(long endDay, long today) {
		return (int) Math.max(0, endDay - today - 1);
	}
}
