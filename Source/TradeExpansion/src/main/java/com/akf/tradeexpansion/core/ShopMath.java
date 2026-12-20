package com.akf.tradeexpansion.core;

/**
 * Player shops (design AA, v1.28): how many items villager customers buy at a price, and the suggested prices. The
 * market price ("相場") of an item is the middle of the market's buy and sell prices: B × V per item.
 * Minecraft-independent; the server simulates the sales and the client shows the same numbers.
 */
public final class ShopMath {
	/** How fast sales fall when the price goes above the market price (a ratio of 1 + SOFTNESS sells 1 / e as much). */
	public static final double SOFTNESS = 0.15;
	/** Selling far below the market price sells at most this many times as much. */
	public static final double MAX_DEMAND = 2.0;
	/** Items a day at the market price are budget / price, at least / at most this (cheap items sell more, dear ones less). */
	public static final double MIN_ITEMS = 0.25;
	public static final double MAX_ITEMS = 32;
	/** Items the market does not deal in sell this much slower (the villagers are not used to them). */
	public static final double UNLISTED_FACTOR = 0.5;

	/** The three suggested prices, as a ratio to the market price. */
	public enum Tier {
		FAST(0.95), NORMAL(1.05), HIGH(1.2);

		private final double ratio;

		Tier(double ratio) {
			this.ratio = ratio;
		}

		public double ratio() {
			return ratio;
		}
	}

	private ShopMath() {
	}

	/** The market price of one item of a good: B × V / unit (the middle of buying and selling). */
	public static double reference(double basePrice, double multiplier, int unit) {
		return basePrice * multiplier / Math.max(1, unit);
	}

	/** Customers of a market of {@code level} (1-5): 0.75, 1.0, 1.25, 1.5, 1.75. */
	public static double levelFactor(int level) {
		return 0.5 + 0.25 * Math.clamp(level, MarketLevel.MIN_LEVEL, MarketLevel.MAX_LEVEL);
	}

	/** Demand at {@code ratio} = price / market price: 1 at the market price, none from {@code maxRatio} on. */
	public static double demand(double ratio, double maxRatio) {
		if (ratio <= 0 || ratio >= maxRatio) return 0;
		return Math.min(MAX_DEMAND, Math.exp(-(ratio - 1) / SOFTNESS));
	}

	/**
	 * Items a day customers buy of one listing.
	 *
	 * @param price     per item (copper); 0 = not for sale
	 * @param reference market price per item; 0 or less = unknown (nobody buys)
	 * @param budget    {@code shop.dailyBudget}: copper a day the customers spend on one listing at the market price
	 * @param factor    {@link #levelFactor} times {@link #UNLISTED_FACTOR} for goods the market does not deal in
	 * @param maxRatio  {@code shop.maxPriceRatio}
	 */
	public static double itemsPerDay(long price, double reference, double budget, double factor, double maxRatio) {
		if (price <= 0 || reference <= 0 || budget <= 0 || factor <= 0) return 0;
		double base = Math.clamp(budget / reference, MIN_ITEMS, MAX_ITEMS);
		return base * factor * demand(price / reference, maxRatio);
	}

	/**
	 * A suggested price: the market price times the tier's ratio, at least 1c. For cheap goods, where rounding would make
	 * them equal, "fast" is at least 1c below "normal" and "high" at least 1c above it (while "fast" stays 1c or more).
	 */
	public static long tierPrice(double reference, Tier tier) {
		long normal = ratioPrice(reference, Tier.NORMAL.ratio());
		return switch (tier) {
			case FAST -> Math.min(ratioPrice(reference, Tier.FAST.ratio()), Math.max(1L, normal - 1));
			case NORMAL -> normal;
			case HIGH -> Math.max(ratioPrice(reference, Tier.HIGH.ratio()), normal + 1);
		};
	}

	/** The price that follows the market (AA-3): the market price times the listing's ratio, at least 1c. */
	public static long ratioPrice(double reference, double ratio) {
		return Math.max(1L, Math.round(reference * ratio));
	}

	/** Result of {@link #sell}: items sold and the fraction of an item carried to the next time. */
	public record Sale(int items, double carry) {
	}

	/**
	 * Sales over {@code days} at {@code perDay} items a day: the fraction is carried over so that slow items still sell
	 * once in a while. Never more than {@code stock}; when the stock runs out the carry is dropped (no saved-up demand).
	 */
	public static Sale sell(double perDay, double days, double carry, int stock) {
		if (stock <= 0) return new Sale(0, 0);
		if (perDay <= 0 || days <= 0) return new Sale(0, Math.max(0, carry));
		double total = Math.max(0, carry) + perDay * days;
		if (total >= stock) return new Sale(stock, 0);
		int items = (int) Math.floor(total);
		return new Sale(items, total - items);
	}

	/** The shop fee ({@code shop.feeRate}) of a sale, rounded. */
	public static long fee(long gross, double rate) {
		return Math.round(gross * Math.clamp(rate, 0, 1));
	}

	/** What the owner gets of a sale after the fee. */
	public static long net(long gross, double rate) {
		return gross - fee(gross, rate);
	}
}
