package com.akf.tradeexpansion.config;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Reads and writes {@code config/ak_trade_expansion.json} (design chapter G) and applies it.
 */
public final class ConfigManager {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private ConfigManager() {
	}

	public static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve(TradeExpansion.MOD_ID + ".json");
	}

	/** Loads the file (writing the defaults if it does not exist yet) and applies it. */
	public static TradeExpansionConfig load() {
		TradeExpansionConfig config = read(path());
		apply(config);
		return config;
	}

	/** Reads and validates a config file; a missing or broken file yields the defaults. */
	public static TradeExpansionConfig read(Path file) {
		if (!Files.exists(file)) {
			TradeExpansionConfig defaults = TradeExpansionConfig.defaults();
			write(file, defaults);
			TradeExpansion.LOGGER.info("Created {}", file);
			return defaults;
		}
		try {
			JsonElement json = JsonParser.parseString(Files.readString(file));
			migrate(json, file);
			TradeExpansionConfig config = TradeExpansionConfig.CODEC.parse(JsonOps.INSTANCE, json)
					.resultOrPartial(error -> TradeExpansion.LOGGER.error("config: {} in {}", error, file))
					.orElseGet(TradeExpansionConfig::defaults);
			return ConfigValidator.validate(config);
		} catch (IOException | RuntimeException e) {
			TradeExpansion.LOGGER.error("Could not read {}, using defaults", file, e);
			return TradeExpansionConfig.defaults();
		}
	}

	/** Old default of {@code development.siteSearchLimit} (before v0.67): it only reached about 18 blocks from the center. */
	static final int OLD_SITE_SEARCH_LIMIT = 256;

	/**
	 * Changes old default values still written in a file from an older version (the file is only rewritten when saved).
	 * v0.67: a file without {@code development.siteRadiusPerLevel} was written before it; its {@code siteSearchLimit} of
	 * 256 was the old default and becomes the new one, so that the whole site radius is searched.
	 */
	static void migrate(JsonElement json, Path file) {
		migrateStaff(json, file);
		migrateCarrierImpact(json, file);
		migrateCartRange(json, file);
		migrateStockNoise(json, file);
		migrateStockFee(json, file);
		migrateStockCampaign(json, file);
		migrateRailDays(json, file);
		migrateCoachCargo(json, file);
		if (!json.isJsonObject() || !(json.getAsJsonObject().get("development") instanceof com.google.gson.JsonObject dev)) return;
		if (dev.has("siteRadiusPerLevel") || !(dev.get("siteSearchLimit") instanceof com.google.gson.JsonPrimitive limit)) return;
		if (!limit.isNumber() || limit.getAsDouble() != OLD_SITE_SEARCH_LIMIT) return;
		int now = new TradeExpansionConfig.Development().siteSearchLimit;
		dev.addProperty("siteSearchLimit", now);
		TradeExpansion.LOGGER.info("config: development.siteSearchLimit {} (the old default) is read as {} in {}", OLD_SITE_SEARCH_LIMIT, now, file);
	}

	/**
	 * v0.83: a file without {@code staff.clerkCommission} was written before it. Its old defaults of the staff are read as
	 * the new ones: a clerk's daily wage of 30c (now a share of its sales instead), and the carriers' wholesale prices
	 * (spread ×0.5 → ×0.6, X per unit 0.25 → 0.35, since v1.91 0.15). Values changed by hand stay.
	 */
	static void migrateStaff(JsonElement json, Path file) {
		if (!json.isJsonObject() || !(json.getAsJsonObject().get("staff") instanceof com.google.gson.JsonObject staff)) return;
		if (staff.has("clerkCommission")) return;
		TradeExpansionConfig.Staff now = new TradeExpansionConfig.Staff();
		replaceOld("staff", staff, "clerkWagePerDay", 30, now.clerkWagePerDay, file);
		replaceOld("staff", staff, "carrierSpreadMultiplier", 0.5, now.carrierSpreadMultiplier, file);
		replaceOld("staff", staff, "carrierPriceImpact", 0.25, now.carrierPriceImpact, file);
	}

	/**
	 * Written to the file next to the sections (not a setting): which defaults its values were written with. Files without
	 * it are older than v1.91 (1: v1.91, 2: v1.92, 3: v2.10, 4: v2.19, 5: v2.24, 6: v2.41, 7: v2.43). Raise it when a default changes again and old files should follow.
	 */
	static final String DEFAULTS_VERSION_KEY = "defaultsVersion";
	static final int DEFAULTS_VERSION = 7;

	/**
	 * v1.91: a file written between v0.83 and v1.91 has the old default of {@code staff.carrierPriceImpact} (0.35) in it; it
	 * is read as the new one. Other values, and 0.35 in a file written since, were chosen and stay. (In a file from before
	 * v0.83 the old default was 0.25, see {@link #migrateStaff}.)
	 */
	static void migrateCarrierImpact(JsonElement json, Path file) {
		if (!json.isJsonObject() || defaultsVersion(json) >= 1) return;
		if (!(json.getAsJsonObject().get("staff") instanceof com.google.gson.JsonObject staff) || !staff.has("clerkCommission")) return;
		replaceOld("staff", staff, "carrierPriceImpact", 0.35, new TradeExpansionConfig.Staff().carrierPriceImpact, file);
	}

	/** v1.92: {@code villager.transportRange} 384 (the default until then) in a file from before is read as the new one. */
	static void migrateCartRange(JsonElement json, Path file) {
		if (!json.isJsonObject() || defaultsVersion(json) >= 2) return;
		if (!(json.getAsJsonObject().get("villager") instanceof com.google.gson.JsonObject villager)) return;
		replaceOld("villager", villager, "transportRange", 384, new TradeExpansionConfig.Villager().transportRange, file);
	}

	/** v2.10: {@code stocks.dailyVolatility} 0.02 (the default until then) in a file from before is read as the new one. */
	static void migrateStockNoise(JsonElement json, Path file) {
		if (!json.isJsonObject() || defaultsVersion(json) >= 3) return;
		if (!(json.getAsJsonObject().get("stocks") instanceof com.google.gson.JsonObject stocks)) return;
		replaceOld("stocks", stocks, "dailyVolatility", 0.02, new TradeExpansionConfig.Stocks().dailyVolatility, file);
	}

	/** v2.19: {@code stocks.tradeFee} 0.02 (the default until then) in a file from before is read as the new one. */
	static void migrateStockFee(JsonElement json, Path file) {
		if (!json.isJsonObject() || defaultsVersion(json) >= 4) return;
		if (!(json.getAsJsonObject().get("stocks") instanceof com.google.gson.JsonObject stocks)) return;
		replaceOld("stocks", stocks, "tradeFee", 0.02, new TradeExpansionConfig.Stocks().tradeFee, file);
	}

	/** v2.24: {@code stocks.maxCampaignMove} 0.3 (the default until then) in a file from before is read as the new one. */
	static void migrateStockCampaign(JsonElement json, Path file) {
		if (!json.isJsonObject() || defaultsVersion(json) >= 5) return;
		if (!(json.getAsJsonObject().get("stocks") instanceof com.google.gson.JsonObject stocks)) return;
		replaceOld("stocks", stocks, "maxCampaignMove", 0.3, new TradeExpansionConfig.Stocks().maxCampaignMove, file);
	}

	/** v2.41: a railway weakening after 7 days and gone after 14 (the defaults until then, both unchanged) is read as the new days. */
	static void migrateRailDays(JsonElement json, Path file) {
		if (!json.isJsonObject() || defaultsVersion(json) >= 6) return;
		if (!(json.getAsJsonObject().get("route") instanceof com.google.gson.JsonObject route)) return;
		if (!isNumber(route, "railFadeDays", 7) || !isNumber(route, "railExpireDays", 14)) return;
		TradeExpansionConfig.Route now = new TradeExpansionConfig.Route();
		replaceOld("route", route, "railFadeDays", 7, now.railFadeDays, file);
		replaceOld("route", route, "railExpireDays", 14, now.railExpireDays, file);
	}

	/** v2.43: {@code freight.coachCargoRate} 0.1 (the default until then) in a file from before is read as the new one. */
	static void migrateCoachCargo(JsonElement json, Path file) {
		if (!json.isJsonObject() || defaultsVersion(json) >= 7) return;
		if (!(json.getAsJsonObject().get("freight") instanceof com.google.gson.JsonObject freight)) return;
		replaceOld("freight", freight, "coachCargoRate", 0.1, new TradeExpansionConfig.Freight().coachCargoRate, file);
	}

	private static boolean isNumber(com.google.gson.JsonObject object, String key, double value) {
		return object.get(key) instanceof com.google.gson.JsonPrimitive v && v.isNumber() && v.getAsDouble() == value;
	}

	/** {@link #DEFAULTS_VERSION_KEY} of a file, 0 without it. */
	private static int defaultsVersion(JsonElement json) {
		return json.getAsJsonObject().get(DEFAULTS_VERSION_KEY) instanceof com.google.gson.JsonPrimitive v && v.isNumber() ? v.getAsInt() : 0;
	}

	private static void replaceOld(String section, com.google.gson.JsonObject object, String key, double old, Number now, Path file) {
		if (!(object.get(key) instanceof com.google.gson.JsonPrimitive value) || !value.isNumber() || value.getAsDouble() != old) return;
		object.addProperty(key, now);
		TradeExpansion.LOGGER.info("config: {}.{} {} (the old default) is read as {} in {}", section, key, value, now, file);
	}

	public static void write(Path file, TradeExpansionConfig config) {
		try {
			JsonElement json = TradeExpansionConfig.CODEC.encodeStart(JsonOps.INSTANCE, config).getOrThrow();
			json.getAsJsonObject().addProperty(DEFAULTS_VERSION_KEY, DEFAULTS_VERSION);
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(json));
		} catch (IOException | RuntimeException e) {
			TradeExpansion.LOGGER.error("Could not write {}", file, e);
		}
	}

	/** Validates, saves and applies (config screen). */
	public static void save(TradeExpansionConfig config) {
		ConfigValidator.validate(config);
		write(path(), config);
		apply(config);
	}

	/** Makes {@code config} the live settings. Coin ratios go back to the defaults until a world's are known (E-4). */
	public static void apply(TradeExpansionConfig config) {
		TradeExpansionConfig.set(config);
		CoinType.setRatios(CoinType.DEFAULT_RATIOS);
		GoodsCatalog.applyOverrides(); // D-2 / G: goods values of the config file
	}

	/** Deep copy through the codec (the config screen edits a copy). */
	public static TradeExpansionConfig copy(TradeExpansionConfig config) {
		JsonElement json = TradeExpansionConfig.CODEC.encodeStart(JsonOps.INSTANCE, config).getOrThrow();
		return TradeExpansionConfig.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}
}
