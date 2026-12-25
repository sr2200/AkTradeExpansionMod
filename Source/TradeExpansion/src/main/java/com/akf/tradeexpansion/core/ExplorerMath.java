package com.akf.tradeexpansion.core;

/**
 * Q-7 (v1.61): numbers of the explorer, an employee that goes on expeditions to a kind of structure and brings back what
 * its loot table gives. Minecraft-independent.
 */
public final class ExplorerMath {
	private ExplorerMath() {
	}

	/**
	 * One entry of {@code staff.explorerSites}.
	 *
	 * @param site      the structure id (its name on the screen)
	 * @param lootTable the loot table rolled at the site
	 * @param rolls     times the table is rolled on a successful expedition
	 * @param days      in-game days one expedition takes
	 * @param success   chance that an expedition succeeds (else the explorer comes back hurt and empty-handed)
	 * @param icon      the item shown for the site
	 */
	public record Site(String site, String lootTable, int rolls, double days, double success, String icon) {
	}

	/**
	 * Reads one entry: {@code site|loot_table|rolls|days|success|icon} (ids with a namespace). Returns {@code null} when it
	 * is not of that form or a number is out of range (rolls 1–64, days 0.05–30, success 0–1).
	 */
	public static Site parse(String entry) {
		if (entry == null) return null;
		String[] parts = entry.split("\\|", -1);
		if (parts.length != 6) return null;
		for (int i = 0; i < parts.length; i++) parts[i] = parts[i].trim();
		if (!id(parts[0]) || !id(parts[1]) || !id(parts[5])) return null;
		try {
			int rolls = Integer.parseInt(parts[2]);
			double days = Double.parseDouble(parts[3]);
			double success = Double.parseDouble(parts[4]);
			if (rolls < 1 || rolls > 64 || !(days >= 0.05 && days <= 30) || !(success >= 0 && success <= 1)) return null;
			return new Site(parts[0], parts[1], rolls, days, success, parts[5]);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static boolean id(String s) {
		int colon = s.indexOf(':');
		return colon > 0 && colon < s.length() - 1 && s.indexOf(':', colon + 1) < 0 && s.indexOf(' ') < 0;
	}

	/** The explorer's pay for one expedition: {@code feePerDay × days}, rounded. */
	public static long fee(long feePerDay, double days) {
		return Math.max(0, Math.round(Math.max(0, feePerDay) * days));
	}

	/** Food items one expedition needs: {@code perDay × days}, rounded up (0 when none are asked for). */
	public static int provisions(int perDay, double days) {
		if (perDay <= 0 || days <= 0) return 0;
		return (int) Math.ceil(perDay * days - 1e-9);
	}

	/** Market-clock ticks of one expedition (at least one minute, 1/20 day). */
	public static long tripTicks(double days, long ticksPerDay) {
		return Math.max(ticksPerDay / 20, Math.round(days * ticksPerDay));
	}

	/** The expedition succeeds when {@code roll} (in [0, 1)) is below the site's chance. */
	public static boolean succeeds(double success, double roll) {
		return roll < Math.clamp(success, 0.0, 1.0);
	}

	/**
	 * v1.68: how much less an experienced explorer fails (0 = as often as a new one): {@code perSuccess} for each successful
	 * expedition, at most {@code max}.
	 */
	public static double skill(long successes, double perSuccess, double max) {
		return Math.clamp(Math.max(0, successes) * Math.max(0, perSuccess), 0.0, Math.clamp(max, 0.0, 1.0));
	}

	/** v1.68: the site's chance of success for an explorer of {@code skill}: the chance of failing is × (1 − skill). */
	public static double skilledSuccess(double success, double skill) {
		return 1 - (1 - Math.clamp(success, 0.0, 1.0)) * (1 - Math.clamp(skill, 0.0, 1.0));
	}

	/**
	 * Blocks from the home market to where the finds were made (their provenance, AB-19): {@code blocksPerDay} for each
	 * day of the expedition, half of it out and half back.
	 */
	public static double siteDistance(double days, double blocksPerDay) {
		return Math.max(0, days) * Math.max(0, blocksPerDay) / 2;
	}
}
