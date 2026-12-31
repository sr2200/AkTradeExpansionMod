package com.akf.tradeexpansion.core;

/**
 * Guild shares (design Y-2): the score of a guild's campaign against a campaign of middle strength, the daily move of the
 * (log) share price, the trading fee and the cost basis of shares sold. Minecraft-independent.
 */
public final class StockMath {
	/** Y-2: the log price is kept within ln(0.1)..ln(10) of the initial price. */
	public static final double MAX_LOG = Math.log(10);
	/** Y-2 (v2.19): each day the price keeps this share of its distance (log) from the guild's value. */
	public static final double DAILY_KEEP = 0.90;
	/** Y-2 (v2.19): each day the value keeps this share of its distance (log) from the initial price (half of it in 34 days). */
	public static final double VALUE_KEEP = 0.98;
	/** Y-2 (v2.19): the share of a campaign's move that stays in the value. */
	public static final double CAMPAIGN_SHARE = 0.3;
	/** Y-2 (v2.19): the parts of the daily noise in the price alone and in the value (0.8² + 0.6² = 1). */
	public static final double PRICE_NOISE = 0.8, VALUE_NOISE = 0.6;
	/** Y-2: most days of drift added in one update. */
	public static final int MAX_DAYS = 16;

	private StockMath() {
	}

	/** Y-2: m₀, the strength a campaign is expected to have. */
	public static double expectedImpact(double minImpact, double maxImpact) {
		return (minImpact + maxImpact) / 2;
	}

	/**
	 * Y-2: |X₀|, what the pushes of a campaign of strength {@code impact} add up to at the center market at {@code now}
	 * (market-clock ticks): the pushes of days {@code startDay}..min(today, {@code endDay} − 1), each recovered to now
	 * (as O-3 / O-4 push them).
	 */
	public static double expectedPressure(double elasticity, double halfLifeDays, double impact, long startDay, long endDay, long now) {
		long today = Math.floorDiv(now, PriceModel.TICKS_PER_DAY);
		int days = (int) Math.max(1, endDay - startDay);
		double push = RivalMath.dailyPush(elasticity, halfLifeDays, impact, days);
		double sum = 0;
		for (long k = startDay; k <= Math.min(today, endDay - 1); k++) {
			sum += push * RivalMath.decay((now - k * PriceModel.TICKS_PER_DAY) / (double) PriceModel.TICKS_PER_DAY, halfLifeDays);
		}
		return sum;
	}

	/**
	 * Y-2 (v1.26): |X₀| as the center market can feel it: × {@code weight} (a watchtower there weakens the push, N-11)
	 * and no more than the pressure limit the campaign pushes towards ({@code limit}, ≥ 0).
	 */
	public static double reachablePressure(double expectedPressure, double weight, double limit) {
		return Math.min(Math.abs(expectedPressure) * Math.max(0, weight), Math.max(0, limit));
	}

	/**
	 * Y-2 (v2.07): the part of {@code pressure} that was there before the campaign: without what its own pushes added,
	 * {@code ownPressure} (≥ 0; buying makes the pressure negative). Goods sold cheap before are not the guild's failure.
	 */
	public static double pressureBefore(boolean buying, double pressure, double ownPressure) {
		return buying ? pressure + ownPressure : pressure - ownPressure;
	}

	/**
	 * Y-2: the campaign's score s = direction × L − L₀ within ±{@code cap}, with L = −X / τ the log price shift at the center
	 * market and L₀ = |X₀| / τ the shift a campaign of middle strength would have made by now.
	 */
	public static double score(boolean buying, double pressure, double elasticity, double expectedPressure, double cap) {
		double shift = -pressure / elasticity;
		double s = (buying ? shift : -shift) - Math.abs(expectedPressure) / elasticity;
		return Math.clamp(s, -cap, cap);
	}

	/**
	 * Y-2 (v2.19): a guild's log value (what it is worth) and log share price; the difference is what moves the price for a while.
	 */
	public record Price(double value, double log) {
	}

	/**
	 * Y-2 (v2.19): the value and the price after {@code days} days (1..{@link #MAX_DAYS}). The value is pulled back very slowly
	 * towards the initial price ({@link #VALUE_KEEP}), and keeps {@link #CAMPAIGN_SHARE} of what the campaigns did. The price
	 * is pulled back towards the value ({@link #DAILY_KEEP}), and moves by the rest of it for a while.
	 *
	 * @param campaign      the change of the campaign scores, already × the sensitivity
	 * @param extra         the market events of Y-4 and the trading volume of Y-5, already scaled (they do not change the value)
	 * @param volatility    the daily noise of the price in all: {@link #PRICE_NOISE} of it for a while, {@link #VALUE_NOISE} in the value
	 * @param gaussian      one standard normal draw for the price
	 * @param valueGaussian another one for the value
	 */
	public static Price next(Price now, int days, double campaign, double extra, double volatility, double gaussian, double valueGaussian) {
		int n = Math.clamp(days, 1, MAX_DAYS);
		double noise = volatility * Math.sqrt(n);
		double value = now.value() * Math.pow(VALUE_KEEP, n) + CAMPAIGN_SHARE * campaign + VALUE_NOISE * noise * valueGaussian;
		value = Math.clamp(value, -MAX_LOG, MAX_LOG);
		double away = (now.log() - now.value()) * Math.pow(DAILY_KEEP, n) + (1 - CAMPAIGN_SHARE) * campaign + extra + PRICE_NOISE * noise * gaussian;
		return new Price(value, Math.clamp(value + away, -MAX_LOG, MAX_LOG));
	}

	/** Y-7 (v2.19): what {@code shares} shares of a guild worth {@code value} copper each pay at once, rounded down. */
	public static long dividend(int shares, long value, double rate) {
		return shares <= 0 || rate <= 0 ? 0 : (long) Math.floor(shares * (double) value * rate + 1e-9);
	}

	/** Y-7: how many dividend days (every {@code every} days of the market clock) the {@code days} days up to {@code today} hold. */
	public static int dividendDays(long today, int days, int every) {
		int n = Math.clamp(days, 0, MAX_DAYS);
		return (int) (Math.floorDiv(today, (long) every) - Math.floorDiv(today - n, (long) every));
	}

	/** Y-7: days from {@code today} to the next dividend day (1..{@code every}). */
	public static int daysToDividend(long today, int every) {
		return every - (int) Math.floorMod(today, (long) every);
	}

	/** Y-5: the usual daily volume adapts by this share a day. */
	public static final double USUAL_VOLUME_RATE = 0.25;
	/** Y-5: the floor F added to both volumes is this many initial share prices. */
	public static final int VOLUME_FLOOR_PRICES = 20;
	/** Y-5: a sale of goods an event is raising the price of counts this many times. */
	public static final int EVENT_SALE_WEIGHT = 2;

	/**
	 * Y-4: the share of an event's stock move given by {@code today}: all of it from its first day; half on the day before
	 * when the forecast is told ({@code forecast}); nothing earlier.
	 */
	public static double eventFraction(long today, long startDay, boolean forecast) {
		if (today >= startDay) return 1.0;
		return forecast && today == startDay - 1 ? 0.5 : 0.0;
	}

	/** Y-5 (v1.26): the volume level of a day whose volume was {@code perDay}: ln(1 + perDay / floor). */
	public static double volumeLevel(double perDay, double floor) {
		return Math.log1p(Math.max(0, perDay) / Math.max(1, floor));
	}

	/** Y-5 (v1.26): the level against the usual level, within ±1. */
	public static double volumeDeviation(double level, double usualLevel) {
		return Math.clamp(level - usualLevel, -1, 1);
	}

	/**
	 * Y-5 (v1.26): the log move for a day of volume level {@code level} against the usual level {@code usualLevel}:
	 * {@code sensitivity} × {@link #volumeDeviation}. The usual level follows the same clamped deviation
	 * ({@link #nextUsualLevel}), so the moves average out to 0 however unevenly a player trades.
	 */
	public static double volumeMove(double level, double usualLevel, double sensitivity) {
		return sensitivity == 0 ? 0 : sensitivity * volumeDeviation(level, usualLevel);
	}

	/**
	 * Y-5 (v1.26): the usual level after {@code days} days (1..{@link #MAX_DAYS}) of level {@code level}: moved by the
	 * clamped deviation × (1 − (1 − rate)^days). Where the usual level stays, the clamped deviations average 0.
	 */
	public static double nextUsualLevel(double usualLevel, double level, int days) {
		int n = Math.clamp(days, 1, MAX_DAYS);
		return usualLevel + volumeDeviation(level, usualLevel) * (1 - Math.pow(1 - USUAL_VOLUME_RATE, n));
	}

	/** Y-5: the usual daily volume (shown on the screen) after {@code days} days (1..{@link #MAX_DAYS}) of {@code perDay} each. */
	public static double nextUsualVolume(double usual, double perDay, int days) {
		int n = Math.clamp(days, 1, MAX_DAYS);
		return usual + (perDay - usual) * (1 - Math.pow(1 - USUAL_VOLUME_RATE, n));
	}

	/** Y-2: the share price in copper (at least 1). */
	public static long price(long initialPrice, double log) {
		return Math.max(1, Math.round(initialPrice * Math.exp(log)));
	}

	/** Y-1: the fee of a trade of {@code amount} copper (rounded up). */
	public static long fee(long amount, double rate) {
		return rate <= 0 ? 0 : (long) Math.ceil(amount * rate - 1e-9);
	}

	/**
	 * Y-3 (v1.22): how many shares at {@code price} a budget of {@code budget} copper buys, the fee included: the most
	 * {@code n} (at most {@code room}) whose {@code n × price + fee} is within the budget; 0 when not even one.
	 */
	public static int sharesFor(long budget, long price, double feeRate, int room) {
		if (budget <= 0 || price <= 0 || room <= 0) return 0;
		long n = Math.min(room, budget / price);
		while (n > 0 && n * price + fee(n * price, feeRate) > budget) n--;
		return (int) n;
	}

	/**
	 * Y-6 (v1.77): how many shares at {@code price} a clerk buys from a purse of {@code budget} copper, the fee and its pay
	 * ({@code payRate} of the price, rounded down) included: at most {@code room}; 0 when not even one.
	 */
	public static int sharesForClerk(long budget, long price, double feeRate, double payRate, int room) {
		int n = sharesFor(budget, price, feeRate, room);
		while (n > 0 && n * price + fee(n * price, feeRate) + StaffMath.commission(n * price, payRate) > budget) n--;
		return n;
	}

	/** Y-3: the part of the cost basis {@code cost} of {@code held} shares that goes with {@code sold} of them (all of it for all). */
	public static long costOf(long cost, int held, int sold) {
		if (held <= 0 || sold <= 0) return 0;
		if (sold >= held) return cost;
		return Math.round(cost * (double) sold / held);
	}

	/**
	 * T-2 (v1.32): the share price {@code moves} price moves ago, from the price record {@code history} (oldest first,
	 * ending with today's price); the oldest price kept when the record is shorter, {@code now} when it is empty.
	 */
	public static long priceAgo(java.util.List<Long> history, long now, int moves) {
		if (history.isEmpty() || moves <= 0) return now;
		return history.get(Math.max(0, history.size() - 1 - moves));
	}
}
