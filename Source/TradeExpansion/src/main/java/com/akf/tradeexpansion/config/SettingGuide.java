package com.akf.tradeexpansion.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How the settings are shown to a person (design G-3): the few most players change ({@link #BASIC}, marked with a star
 * in docs/config.md), which the settings screen opens with, and the section each setting is listed under when all of
 * them are shown. Keys are {@code <section of the file>.<name>}. Every setting stays in the config file either way.
 */
public final class SettingGuide {
	/** On / off switches of whole features, and the numbers that set the pace of the game. */
	public static final Set<String> BASIC = Set.of(
			"currency.startingMoney", "currency.exchangeFee", "currency.mobDropCoins", "currency.allowMinting", "currency.allowIronMinting",
			"price.globalMultiplier", "price.defaultSpread",
			"recovery.halfLifeDays", "recovery.restockMultiplier", "recovery.clock",
			"distance.farRadius", "distance.minNewMarketDistance", "distance.linkNetherToOverworld",
			"route.enabled", "freight.coach", "freight.coachBaseFare",
			"market.minGoods", "market.maxGoods", "market.newMarketRequires", "market.renamePermission", "market.shrinkOnLevelDown",
			"wallet.capacity", "wallet.autoCollect",
			"notebook.dailyReport", "merchant.ranks", "merchant.rankRequirementMultiplier",
			"bank.minMarketLevel", "bank.interestRatePerDay", "bank.interestMaxBalance", "lottery.enabled", "stocks.enabled", "stocks.dailyVolatility",
			"trade.maxDistance", "trade.maxPerTransaction", "trade.allowCreative", "trade.acceptDamaged", "shop.enabled", "shop.dailyBudget",
			"worldgen.spawnStallsInVillages", "worldgen.protectNaturalStalls", "vanilla.disableVillagerTrades", "command.permissionLevel",
			"board.radius", "quest.maxPerMarket", "quest.durationDays", "quest.transportPerMarket", "quest.transportAmbushes",
			"adventure.requests", "adventure.relief", "adventure.escort", "adventure.collector", "adventure.mapShop", "adventure.surveyMaps",
			"adventure.discovery", "adventure.expeditions", "adventure.recovery", "auction.enabled",
			"demand.maxShortages", "trend.popularCount", "rivals.enabled", "rivals.chancePerDay",
			"events.enabled", "events.chancePerDay", "events.strength", "events.notifyChat", "weather.enabled", "weather.notifyChat",
			"villager.coinTrades", "villager.acceptEmeralds", "villager.production", "villager.shopping", "villager.transport", "villager.goals",
			"reputation.enabled", "reputation.halfLifeDays", "reputation.attackPenalty",
			"development.enabled", "development.requireMaterials", "development.materialCountMultiplier", "development.buildDays",
			"development.protectFacilities", "residents.enabled", "settlement.enabled",
			"staff.enabled", "staff.maxPerPlayer", "staff.minReputationLevel", "staff.notifyChat", "staff.showEmployees",
			"company.enabled", "company.foundingCost", "company.maxBranches", "company.matchChancePerDay", "company.matchDifficulty",
			"client.showDebugTooltip", "client.balancePosition", "client.trendPosition");

	/** Section → what the keys of its settings start with; the longest match wins. A section of the file is one by default. */
	private static final Map<String, List<String>> SECTIONS = new LinkedHashMap<>();

	static {
		SECTIONS.put("market_level", List.of("market.level", "market.villagerThresholds", "market.shrink"));
		SECTIONS.put("market_new", List.of("market.newMarket"));
		SECTIONS.put("market_special", List.of("market.special"));
		SECTIONS.put("quest_transport", List.of("quest.transport"));
		SECTIONS.put("adventure_raid", List.of("adventure.raid", "adventure.discovery"));
		SECTIONS.put("adventure_relief", List.of("adventure.relief", "adventure.rumor"));
		SECTIONS.put("adventure_collector", List.of("adventure.collector"));
		SECTIONS.put("adventure_relic", List.of("adventure.relic", "adventure.provenance", "adventure.antique", "adventure.ancientCoins",
				"adventure.exploreBonusShare"));
		SECTIONS.put("adventure_map", List.of("adventure.map", "adventure.survey"));
		SECTIONS.put("adventure_market", List.of("adventure.frontier", "adventure.haul", "adventure.museum"));
		SECTIONS.put("adventure_escort", List.of("adventure.escort"));
		SECTIONS.put("adventure_expedition", List.of("adventure.expedition", "adventure.camp", "adventure.recovery"));
		SECTIONS.put("villager_work", List.of("villager.production", "villager.shopping"));
		SECTIONS.put("villager_cart", List.of("villager.transport"));
		SECTIONS.put("villager_goal", List.of("villager.goal"));
		SECTIONS.put("development_effect", List.of("development.warehouse", "development.questHall", "development.inn", "development.bank",
				"development.fountain", "development.park", "development.clockTower", "development.watchtower", "development.tavern",
				"development.marketHall", "development.harbor", "development.theater", "development.hotSpring", "development.festival",
				"development.mint", "development.station", "development.appraiser", "development.wholesaler", "development.guildHall",
				"development.chapel", "development.townHall", "development.workshop"));
		SECTIONS.put("development_upgrade", List.of("development.upgrade", "development.look"));
		SECTIONS.put("staff_carrier", List.of("staff.carrier", "staff.accident", "staff.quitChance", "staff.noMargin"));
		SECTIONS.put("staff_clerk", List.of("staff.clerk"));
		SECTIONS.put("staff_explorer", List.of("staff.explorer"));
		SECTIONS.put("company_match", List.of("company.match"));
		// Small sections of the file that belong together on the screen.
		SECTIONS.put("board", List.of("board.", "trader."));
		SECTIONS.put("other", List.of("log.", "command.", "vanilla."));
	}

	private SettingGuide() {
	}

	/** The section {@code key} is listed under: {@code "adventure.escortShare"} → {@code "adventure_escort"}. */
	public static String section(String key) {
		String best = key.substring(0, key.indexOf('.'));
		int length = 0;
		for (Map.Entry<String, List<String>> section : SECTIONS.entrySet()) {
			for (String prefix : section.getValue()) {
				if (prefix.length() > length && key.startsWith(prefix)) {
					best = section.getKey();
					length = prefix.length();
				}
			}
		}
		return best;
	}
}
