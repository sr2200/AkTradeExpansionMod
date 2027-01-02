package com.akf.tradeexpansion.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** config/ak_trade_expansion.json (design G): defaults, partial files, range correction, round trip. */
class ConfigTest {
	@TempDir
	Path dir;

	@Test
	void missingFileWritesDefaults() {
		Path file = dir.resolve("ak_trade_expansion.json");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertTrue(Files.exists(file));
		assertDoesNotThrow(() -> assertTrue(Files.readString(file).contains("\"halfLifeDays\": 2.0"), "every value is written"));
		assertEquals(2.0, config.recovery.halfLifeDays);
		assertEquals(240, config.currency.startingMoney);
		assertEquals(20_000, config.wallet.capacity);
	}

	@Test
	void partialFileKeepsOtherDefaults() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"recovery\": {\"halfLifeDays\": 3.5}, \"trade\": {\"allowCreative\": true}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(3.5, config.recovery.halfLifeDays);
		assertTrue(config.trade.allowCreative);
		assertEquals(64, config.trade.maxPerTransaction);
		assertEquals(0.4, config.price.defaultSpread);
	}

	/** B-3: consumable overrides are normalized item ids; malformed and duplicate entries are dropped, lists stay editable. */
	/** AB-2 (v1.85) */
	@Test
	void farthestTargetIsNotNearerThanTheNearest() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		assertEquals(3000, ConfigManager.read(dir.resolve("missing.json")).adventure.maxDistance);
		Files.writeString(file, "{\"adventure\": {\"minDistance\": 1200, \"maxDistance\": 700}}");
		assertEquals(1200, ConfigManager.read(file).adventure.maxDistance);
		Files.writeString(file, "{\"adventure\": {\"maxDistance\": 5000}}");
		assertEquals(5000, ConfigManager.read(file).adventure.maxDistance);
	}

	/** D-4 (v1.86) */
	@Test
	void staplesAreGoodsIds() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		assertEquals(3, ConfigManager.read(dir.resolve("missing.json")).market.staples.size());
		Files.writeString(file, "{\"market\": {\"staples\": [\"coal\", \"ak_trade_expansion:coal\", \"Bad Id\"]}}");
		assertEquals(List.of("ak_trade_expansion:coal"), ConfigManager.read(file).market.staples);
		Files.writeString(file, "{\"market\": {\"staples\": []}}");
		assertEquals(List.of(), ConfigManager.read(file).market.staples);
	}

	@Test
	void consumableListsAreNormalized() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"consumables\": {\"add\": [\"cobblestone\", \"minecraft:cobblestone\", \"Bad Id\"], \"remove\": [\"minecraft:coal\"]}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(List.of("minecraft:cobblestone"), config.consumables.add);
		assertEquals(List.of("minecraft:coal"), config.consumables.remove);
		config.consumables.add.add("minecraft:sand");
		assertEquals(List.of(), ConfigManager.read(dir.resolve("missing.json")).consumables.add);
	}

	/** D-2 / G: per-goods values; ids get the mod namespace, values are clamped, empty entries dropped. */
	@Test
	void goodsOverridesAreNormalized() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, """
				{"goods": {"dandelion": {"base_price": 5, "sell": false},
				           "ak_trade_expansion:poppy": {"spread": 5.0},
				           "ak_trade_expansion:empty": {}}}
				""");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(5.0, config.goods.get("ak_trade_expansion:dandelion").basePrice().orElseThrow());
		assertFalse(config.goods.get("ak_trade_expansion:dandelion").sell().orElseThrow());
		assertEquals(1.9, config.goods.get("ak_trade_expansion:poppy").spread().orElseThrow());
		assertFalse(config.goods.containsKey("ak_trade_expansion:empty"));
	}

	/** C-1: where new markets may be founded; default 4 (beds and villagers). */
	@Test
	void newMarketRequirement() throws IOException {
		assertEquals(TradeExpansionConfig.NewMarketRequires.BEDS_AND_VILLAGERS, TradeExpansionConfig.defaults().market.newMarketRequires);
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"market\": {\"newMarketRequires\": \"VILLAGE\", \"newMarketMinBeds\": -5}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(TradeExpansionConfig.NewMarketRequires.VILLAGE, config.market.newMarketRequires);
		assertEquals(0, config.market.newMarketMinBeds);
		assertEquals(3, config.market.newMarketMinVillagers);
	}

	/** C-1 (v1.71): dimensions without markets; ids are normalized, broken ones dropped, and an empty list is kept. */
	@Test
	void excludedDimensions() throws IOException {
		assertTrue(TradeExpansionConfig.defaults().market.excludedDimensions.contains("ak_spare_earth:resource"));
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"market\": {\"excludedDimensions\": [\"the_end\", \"Not An Id\"]}}");
		assertEquals(List.of("minecraft:the_end"), ConfigManager.read(file).market.excludedDimensions);
		Files.writeString(file, "{\"market\": {\"excludedDimensions\": []}}");
		assertEquals(List.of(), ConfigManager.read(file).market.excludedDimensions);
	}

	/** AB-22 (v1.71): the expeditions' settings. */
	@Test
	void expeditions() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"adventure\": {\"expeditions\": false, \"expeditionShare\": 3, \"expeditionStructures\": [\"igloo\", \"No Id\"], "
				+ "\"expeditionPermitMinutes\": -5, \"expeditionThemeEvents\": false, \"expeditionRuinsMultiplier\": 0, "
				+ "\"expeditionCamp\": false, \"campSupplyMultiplier\": 0.5, \"campFindMultiplier\": 2, "
				+ "\"recovery\": false, \"recoveryBaseFee\": -1, \"recoveryFeeRate\": 0.5, \"recoveryMaxFee\": 300}}");
		TradeExpansionConfig.Adventure a = ConfigManager.read(file).adventure;
		assertEquals(false, a.expeditions);
		assertEquals(1, a.expeditionShare);
		assertEquals(List.of("minecraft:igloo"), a.expeditionStructures);
		assertEquals(0, a.expeditionPermitMinutes);
		assertEquals(false, a.expeditionThemeEvents);
		assertEquals(1, a.expeditionRuinsMultiplier);
		assertEquals(false, a.expeditionCamp);
		assertEquals(1, a.campSupplyMultiplier);
		assertEquals(1, a.campFindMultiplier);
		assertEquals(false, a.recovery);
		assertEquals(0, a.recoveryBaseFee);
		assertEquals(0.5, a.recoveryFeeRate);
		assertEquals(300, a.recoveryMaxFee);
		assertEquals(500, a.expeditionReward);
	}

	/** AB-26 (v1.76): explorers in the resource worlds. */
	@Test
	void explorerExpeditions() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"staff\": {\"explorerExpeditions\": false, \"explorerExpeditionFee\": 99}}");
		TradeExpansionConfig.Staff staff = ConfigManager.read(file).staff;
		assertEquals(false, staff.explorerExpeditions);
		assertEquals(10, staff.explorerExpeditionFee);
		Files.writeString(file, "{}");
		staff = ConfigManager.read(file).staff;
		assertEquals(true, staff.explorerExpeditions);
		assertEquals(1.5, staff.explorerExpeditionFee);
	}

	@Test
	void outOfRangeValuesAreCorrected() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, """
				{"currency": {"exchangeFee": 0.9, "emeraldCoinsPerBlock": 99},
				 "distance": {"mergeRadius": 64, "nearRadius": 10, "farRadius": 5},
				 "market": {"minGoods": 30, "maxGoods": 20, "levelThresholds": [5, 3, 20, 40]},
				 "command": {"permissionLevel": 9}}
				""");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(0.5, config.currency.exchangeFee);
		assertEquals(64, config.currency.emeraldCoinsPerBlock);
		assertEquals(64, config.distance.nearRadius);
		assertEquals(65, config.distance.farRadius);
		assertEquals(30, config.market.maxGoods);
		assertEquals(List.of(5, 5, 20, 40), config.market.levelThresholds);
		assertEquals(4, config.command.permissionLevel);
	}

	@Test
	void brokenFileFallsBackToDefaults() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{ this is not json");
		assertEquals(2.0, ConfigManager.read(file).recovery.halfLifeDays);
	}

	@Test
	void writeThenReadRoundTrips() {
		Path file = dir.resolve("ak_trade_expansion.json");
		TradeExpansionConfig config = TradeExpansionConfig.defaults();
		config.recovery.clock = TradeExpansionConfig.RecoveryClock.DAY_TIME;
		config.bank.cardFee = 250;
		config.company.matchDifficulty = 2.5; // the last four of the section are saved by a codec of their own
		config.company.hallDailyMultiplier = 3;
		config.company.statueCost = 123;
		config.company.matchMinGoal = 456;
		config.market.villagerThresholds = List.of(1, 2, 3, 4);
		ConfigManager.write(file, config);
		TradeExpansionConfig read = ConfigManager.read(file);
		assertEquals(TradeExpansionConfig.RecoveryClock.DAY_TIME, read.recovery.clock);
		assertEquals(250, read.bank.cardFee);
		assertEquals(2.5, read.company.matchDifficulty);
		assertEquals(3, read.company.hallDailyMultiplier);
		assertEquals(123, read.company.statueCost);
		assertEquals(456, read.company.matchMinGoal);
		assertEquals(List.of(1, 2, 3, 4), read.market.villagerThresholds);
	}

	@Test
	void copyIsIndependent() {
		TradeExpansionConfig original = TradeExpansionConfig.defaults();
		TradeExpansionConfig copy = ConfigManager.copy(original);
		copy.market.levelThresholds.set(0, 99);
		copy.trade.maxDistance = 16;
		assertEquals(TradeExpansionConfig.defaults().market.levelThresholds.get(0), original.market.levelThresholds.get(0));
		assertEquals(8, original.trade.maxDistance);
	}

	/** N (v0.36): both halves of the development section round-trip; bonus thresholds are corrected to 1..4, ascending. */
	@Test
	void developmentSection() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"development\": {\"halfLifeDays\": 30, \"innVillagers\": 3, \"levelBonusThresholds\": [3, 1, 9],"
				+ " \"dimensions\": [\"minecraft:overworld\", \"minecraft:the_nether\"]}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(30, config.development.halfLifeDays);
		assertEquals(3, config.development.innVillagers);
		assertEquals(List.of(3, 3, 4), config.development.levelBonusThresholds);
		assertEquals(List.of("minecraft:overworld", "minecraft:the_nether"), config.development.dimensions);
		assertEquals(1.5, config.development.warehouseStockMultiplier);
		assertEquals(0.03, config.development.reputationPerPoint);
		assertEquals(List.of(2, 4), TradeExpansionConfig.defaults().development.levelBonusThresholds);
	}

	/** v0.67: an older file's siteSearchLimit of 256 (the old default) is read as the new default; other values are kept. */
	@Test
	void oldSiteSearchLimitIsMigrated() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"development\": {\"siteSearchLimit\": 256, \"siteRadius\": 32}}");
		assertEquals(4096, ConfigManager.read(file).development.siteSearchLimit);
		Files.writeString(file, "{\"development\": {\"siteSearchLimit\": 512}}");
		assertEquals(512, ConfigManager.read(file).development.siteSearchLimit);
		// Written by this version (it has siteRadiusPerLevel): 256 was chosen.
		Files.writeString(file, "{\"development\": {\"siteSearchLimit\": 256, \"siteRadiusPerLevel\": 8}}");
		assertEquals(256, ConfigManager.read(file).development.siteSearchLimit);
		assertEquals(4096, TradeExpansionConfig.defaults().development.siteSearchLimit);
	}

	/**
	 * v0.83: an older file's staff defaults (clerk wage 30c, wholesale spread ×0.5, X per unit 0.25) are read as the new
	 * ones; values changed by hand, and files written since (with clerkCommission), are kept.
	 */
	@Test
	void oldStaffDefaultsAreMigrated() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"staff\": {\"clerkWagePerDay\": 30, \"carrierSpreadMultiplier\": 0.5, \"carrierPriceImpact\": 0.25}}");
		TradeExpansionConfig.Staff staff = ConfigManager.read(file).staff;
		assertEquals(0, staff.clerkWagePerDay);
		assertEquals(0.6, staff.carrierSpreadMultiplier);
		assertEquals(0.15, staff.carrierPriceImpact);
		assertEquals(0.10, staff.clerkCommission);
		Files.writeString(file, "{\"staff\": {\"clerkWagePerDay\": 50, \"carrierSpreadMultiplier\": 0.7}}");
		staff = ConfigManager.read(file).staff;
		assertEquals(50, staff.clerkWagePerDay);
		assertEquals(0.7, staff.carrierSpreadMultiplier);
		Files.writeString(file, "{\"staff\": {\"clerkWagePerDay\": 30, \"clerkCommission\": 0.1}}");
		assertEquals(30, ConfigManager.read(file).staff.clerkWagePerDay);
	}

	/**
	 * v1.91: the carriers' X per unit of 0.35 (the default since v0.83) in a file written before v1.91 is read as 0.15; other
	 * values, and 0.35 in a file written since (it has the version of the defaults), are kept.
	 */
	@Test
	void oldCarrierImpactIsMigrated() throws IOException {
		assertEquals(0.15, TradeExpansionConfig.defaults().staff.carrierPriceImpact);
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"staff\": {\"clerkCommission\": 0.1, \"carrierSpreadMultiplier\": 0.6, \"carrierPriceImpact\": 0.35}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(0.15, config.staff.carrierPriceImpact);
		assertEquals(0.6, config.staff.carrierSpreadMultiplier);
		Files.writeString(file, "{\"staff\": {\"clerkCommission\": 0.1, \"carrierPriceImpact\": 0.5}}");
		assertEquals(0.5, ConfigManager.read(file).staff.carrierPriceImpact);
		// 0.35 was not a default before v0.83.
		Files.writeString(file, "{\"staff\": {\"carrierPriceImpact\": 0.35}}");
		assertEquals(0.35, ConfigManager.read(file).staff.carrierPriceImpact);
		// Chosen in this version: written and read back.
		config.staff.carrierPriceImpact = 0.35;
		ConfigManager.write(file, config);
		assertEquals(0.35, ConfigManager.read(file).staff.carrierPriceImpact);
	}

	/**
	 * v1.92: the carts' range of 384 (the default until then) in an older file is read as 512, also in one from v1.91 (version
	 * 1 of the defaults, whose 0.35 of the carriers stays); other values, and 384 written since, are kept.
	 */
	@Test
	void oldCartRangeIsMigrated() throws IOException {
		assertEquals(512, TradeExpansionConfig.defaults().villager.transportRange);
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"villager\": {\"transportRange\": 384}}");
		assertEquals(512, ConfigManager.read(file).villager.transportRange);
		Files.writeString(file, "{\"villager\": {\"transportRange\": 300}}");
		assertEquals(300, ConfigManager.read(file).villager.transportRange);
		Files.writeString(file, "{\"defaultsVersion\": 1, \"villager\": {\"transportRange\": 384}, \"staff\": {\"clerkCommission\": 0.1, \"carrierPriceImpact\": 0.35}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(512, config.villager.transportRange);
		assertEquals(0.35, config.staff.carrierPriceImpact);
		config.villager.transportRange = 384;
		ConfigManager.write(file, config);
		assertEquals(384, ConfigManager.read(file).villager.transportRange);
	}

	/** v2.10: the stocks' daily noise of 0.02 (the default until then) in an older file is read as 0.03; other values, and 0.02 written since, are kept. */
	@Test
	void oldStockNoiseIsMigrated() throws IOException {
		assertEquals(0.03, TradeExpansionConfig.defaults().stocks.dailyVolatility);
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"defaultsVersion\": 2, \"stocks\": {\"dailyVolatility\": 0.02}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(0.03, config.stocks.dailyVolatility);
		Files.writeString(file, "{\"defaultsVersion\": 2, \"stocks\": {\"dailyVolatility\": 0.01}}");
		assertEquals(0.01, ConfigManager.read(file).stocks.dailyVolatility);
		config.stocks.dailyVolatility = 0.02;
		ConfigManager.write(file, config);
		assertEquals(0.02, ConfigManager.read(file).stocks.dailyVolatility);
	}

	/** v2.24: the cap of a campaign's move of 0.3 (the default until then) in an older file is read as 0.15; other values, and 0.3 written since, are kept. */
	@Test
	void oldStockCampaignCapIsMigrated() throws IOException {
		Path file = dir.resolve("config.json");
		Files.writeString(file, "{\"defaultsVersion\": 4, \"stocks\": {\"maxCampaignMove\": 0.3}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(0.15, config.stocks.maxCampaignMove);
		config.stocks.maxCampaignMove = 0.3;
		ConfigManager.write(file, config);
		assertEquals(0.3, ConfigManager.read(file).stocks.maxCampaignMove);
		Files.writeString(file, "{\"defaultsVersion\": 4, \"stocks\": {\"maxCampaignMove\": 0.5}}");
		assertEquals(0.5, ConfigManager.read(file).stocks.maxCampaignMove);
	}

	/** v2.43: the coach's cargo fare of 0.1 (the default until then) in an older file is read as 0.05; other values, and 0.1 written since, are kept. */
	@Test
	void oldCoachCargoRateIsMigrated() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"defaultsVersion\": 6, \"freight\": {\"coachCargoRate\": 0.1}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(0.05, config.freight.coachCargoRate);
		config.freight.coachCargoRate = 0.1;
		ConfigManager.write(file, config);
		assertEquals(0.1, ConfigManager.read(file).freight.coachCargoRate);
		Files.writeString(file, "{\"defaultsVersion\": 6, \"freight\": {\"coachCargoRate\": 0.2}}");
		assertEquals(0.2, ConfigManager.read(file).freight.coachCargoRate);
	}

	/** v2.41: railways of 7 / 14 days (the defaults until then) in an older file last longer; days changed by hand are kept. */
	@Test
	void oldRailDaysAreMigrated() throws IOException {
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"defaultsVersion\": 5, \"route\": {\"railFadeDays\": 7, \"railExpireDays\": 14}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(14, config.route.railFadeDays);
		assertEquals(30, config.route.railExpireDays);
		Files.writeString(file, "{\"defaultsVersion\": 5, \"route\": {\"railFadeDays\": 7, \"railExpireDays\": 10}}");
		config = ConfigManager.read(file);
		assertEquals(7, config.route.railFadeDays);
		assertEquals(10, config.route.railExpireDays);
		config.route.railExpireDays = 14;
		ConfigManager.write(file, config);
		config = ConfigManager.read(file);
		assertEquals(7, config.route.railFadeDays);
		assertEquals(14, config.route.railExpireDays);
	}

	/** v2.19: the share fee of 0.02 (the default until then) in an older file is read as 0.01; other values, and 0.02 written since, are kept. */
	@Test
	void oldStockFeeIsMigrated() throws IOException {
		assertEquals(0.01, TradeExpansionConfig.defaults().stocks.tradeFee);
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"defaultsVersion\": 3, \"stocks\": {\"tradeFee\": 0.02, \"dailyVolatility\": 0.02}}");
		TradeExpansionConfig config = ConfigManager.read(file);
		assertEquals(0.01, config.stocks.tradeFee);
		assertEquals(0.02, config.stocks.dailyVolatility);
		Files.writeString(file, "{\"defaultsVersion\": 3, \"stocks\": {\"tradeFee\": 0.05}}");
		assertEquals(0.05, ConfigManager.read(file).stocks.tradeFee);
		config.stocks.tradeFee = 0.02;
		ConfigManager.write(file, config);
		assertEquals(0.02, ConfigManager.read(file).stocks.tradeFee);
	}

	/** D-5: specials per level; a short list repeats its last entry, a wrong size falls back to the defaults. */
	@Test
	void specialGoodsPerLevel() throws IOException {
		TradeExpansionConfig.Market market = TradeExpansionConfig.defaults().market;
		assertEquals(1, market.specialGoodsAt(1));
		assertEquals(2, market.specialGoodsAt(3));
		assertEquals(2, market.specialGoodsAt(9));
		Path file = dir.resolve("ak_trade_expansion.json");
		Files.writeString(file, "{\"market\": {\"specialGoods\": [3, 3]}}");
		assertEquals(java.util.List.of(1, 1, 2, 2, 2), ConfigManager.read(file).market.specialGoods);
	}
}
