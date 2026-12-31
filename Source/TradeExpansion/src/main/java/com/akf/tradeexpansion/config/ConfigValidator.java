package com.akf.tradeexpansion.config;

import java.util.ArrayList;
import java.util.List;

/**
 * Clamps every setting into the range of design chapter G. Out-of-range values are corrected with a warning
 * instead of rejecting the whole file.
 */
public final class ConfigValidator {
	private ConfigValidator() {
	}

	/** Corrects {@code c} in place and returns it. */
	public static TradeExpansionConfig validate(TradeExpansionConfig c) {
		TradeExpansionConfig.Currency cur = c.currency;
		cur.exchangeFee = clamp("currency.exchangeFee", cur.exchangeFee, 0, 0.5);
		cur.startingMoney = clamp("currency.startingMoney", cur.startingMoney, 0, 1_000_000_000L);
		cur.emeraldCoinsPerBlock = clamp("currency.emeraldCoinsPerBlock", cur.emeraldCoinsPerBlock, 0, 64);

		TradeExpansionConfig.Price p = c.price;
		p.defaultSpread = clamp("price.defaultSpread", p.defaultSpread, 0.05, 0.9);
		p.defaultElasticity = clamp("price.defaultElasticity", p.defaultElasticity, 3, 10000);
		p.minMultiplier = clamp("price.minMultiplier", p.minMultiplier, 0.01, 1);
		p.maxMultiplier = clamp("price.maxMultiplier", p.maxMultiplier, 1, 100);
		p.jitter = clamp("price.jitter", p.jitter, 0, 0.5);
		p.defaultMaxStockMultiplier = clamp("price.defaultMaxStockMultiplier", p.defaultMaxStockMultiplier, 1, 10);
		p.globalMultiplier = clamp("price.globalMultiplier", p.globalMultiplier, 0.01, 100);

		TradeExpansionConfig.Recovery r = c.recovery;
		r.halfLifeDays = clamp("recovery.halfLifeDays", r.halfLifeDays, 0.05, 100);
		r.restockMultiplier = clamp("recovery.restockMultiplier", r.restockMultiplier, 0, 100);
		r.consumableMultiplier = clamp("recovery.consumableMultiplier", r.consumableMultiplier, 0, 10);
		r.consumableHalfLifeDays = clamp("recovery.consumableHalfLifeDays", r.consumableHalfLifeDays, 0.05, 100);

		TradeExpansionConfig.Distance d = c.distance;
		d.mergeRadius = clamp("distance.mergeRadius", d.mergeRadius, 8, 512);
		d.nearRadius = clamp("distance.nearRadius", d.nearRadius, d.mergeRadius, 100000);
		d.farRadius = clamp("distance.farRadius", d.farRadius, d.nearRadius + 1, 100000);
		d.falloffExponent = clamp("distance.falloffExponent", d.falloffExponent, 0.5, 5);
		d.minNewMarketDistance = clamp("distance.minNewMarketDistance", d.minNewMarketDistance, 0, 10000);
		TradeExpansionConfig.Route rt = c.route;
		rt.signpostSpacing = clamp("route.signpostSpacing", rt.signpostSpacing, 16, 256);
		rt.roadWeight = clamp("route.roadWeight", rt.roadWeight, 0, 1);
		rt.maxRoutesPerMarket = clamp("route.maxRoutesPerMarket", rt.maxRoutesPerMarket, 0, 16);
		rt.railWeight = clamp("route.railWeight", rt.railWeight, 0, 1); // C-6
		rt.railFadeDays = clamp("route.railFadeDays", rt.railFadeDays, 0, 365);
		rt.railExpireDays = clamp("route.railExpireDays", rt.railExpireDays, 1, 365);
		rt.railMinSpeed = clamp("route.railMinSpeed", rt.railMinSpeed, 0, 8);
		rt.signpostHintRange = clamp("route.signpostHintRange", rt.signpostHintRange, 0, 1024); // C-5 (v1.10)
		rt.railBuildSpeed = clamp("route.railBuildSpeed", rt.railBuildSpeed, 1, 20); // C-9
		rt.railBuildMaxDistance = clamp("route.railBuildMaxDistance", rt.railBuildMaxDistance, 100, 20000);
		TradeExpansionConfig.Freight fr = c.freight; // C-7 / C-8
		fr.sellFee = clamp("freight.sellFee", fr.sellFee, 0, 0.5);
		fr.coachBaseFare = clamp("freight.coachBaseFare", fr.coachBaseFare, 0, 1_000_000L);
		fr.coachFarePer100Blocks = clamp("freight.coachFarePer100Blocks", fr.coachFarePer100Blocks, 0, 10_000);
		fr.coachRailMultiplier = clamp("freight.coachRailMultiplier", fr.coachRailMultiplier, 0, 1);
		fr.coachCargoRate = clamp("freight.coachCargoRate", fr.coachCargoRate, 0, 1);
		fr.coachCooldownSeconds = clamp("freight.coachCooldownSeconds", fr.coachCooldownSeconds, 0, 3600);
		TradeExpansionConfig.Merchant me = c.merchant; // W
		me.rankRequirementMultiplier = clamp("merchant.rankRequirementMultiplier", me.rankRequirementMultiplier, 0.01, 100);
		me.cargoRewardBonus = clamp("merchant.cargoRewardBonus", me.cargoRewardBonus, 0, 10);
		me.extraStaff = clamp("merchant.extraStaff", me.extraStaff, 0, 50);
		me.requestRewardBonus = clamp("merchant.requestRewardBonus", me.requestRewardBonus, 0, 10);
		me.interestCapMultiplier = clamp("merchant.interestCapMultiplier", me.interestCapMultiplier, 1, 100);
		me.specialtyBonusPer1000 = clamp("merchant.specialtyBonusPer1000", me.specialtyBonusPer1000, 0, 10);
		me.specialtyMaxMultiplier = clamp("merchant.specialtyMaxMultiplier", me.specialtyMaxMultiplier, 1, 10);
		me.specialtyOtherDimensionMultiplier = clamp("merchant.specialtyOtherDimensionMultiplier", me.specialtyOtherDimensionMultiplier, 1, 10);
		TradeExpansionConfig.Lottery lo = c.lottery; // X
		lo.ticketPrice = clamp("lottery.ticketPrice", lo.ticketPrice, 1, 1_000_000);
		lo.scratchPrice = clamp("lottery.scratchPrice", lo.scratchPrice, 1, 1_000_000);
		lo.payoutRate = clamp("lottery.payoutRate", lo.payoutRate, 0.05, 1);
		lo.drawIntervalDays = clamp("lottery.drawIntervalDays", lo.drawIntervalDays, 1, 100);
		lo.jackpotSeed = clamp("lottery.jackpotSeed", lo.jackpotSeed, 0, 100_000_000);
		TradeExpansionConfig.Shop sh = c.shop; // AA
		sh.dailyBudget = clamp("shop.dailyBudget", sh.dailyBudget, 0, 1_000_000);
		sh.feeRate = clamp("shop.feeRate", sh.feeRate, 0, 0.9);
		sh.maxPriceRatio = clamp("shop.maxPriceRatio", sh.maxPriceRatio, 1.05, 10);
		TradeExpansionConfig.Adventure ad = c.adventure; // AB
		ad.requestsPerMarket = clamp("adventure.requestsPerMarket", ad.requestsPerMarket, 0, 10);
		ad.requestChance = clamp("adventure.requestChance", ad.requestChance, 0, 1);
		ad.bountyShare = clamp("adventure.bountyShare", ad.bountyShare, 0, 1);
		ad.durationDays = clamp("adventure.durationDays", ad.durationDays, 0.25, 100);
		ad.searchesPerDay = clamp("adventure.searchesPerDay", ad.searchesPerDay, 0, 1000);
		ad.searchRadiusChunks = clamp("adventure.searchRadiusChunks", ad.searchRadiusChunks, 4, 200);
		ad.minDistance = clamp("adventure.minDistance", ad.minDistance, 0, 3000);
		ad.maxDistance = clamp("adventure.maxDistance", ad.maxDistance, (int) Math.max(500, Math.ceil(ad.minDistance)), 30_000);
		ad.bountyKills = clamp("adventure.bountyKills", ad.bountyKills, 1, 100);
		ad.bountyRadius = clamp("adventure.bountyRadius", ad.bountyRadius, 16, 512);
		ad.exploreReward = clamp("adventure.exploreReward", ad.exploreReward, 0, 1_000_000);
		ad.bountyReward = clamp("adventure.bountyReward", ad.bountyReward, 0, 1_000_000);
		ad.rewardPerThousandBlocks = clamp("adventure.rewardPerThousandBlocks", ad.rewardPerThousandBlocks, 0, 10);
		ad.rewardMaxMultiplier = clamp("adventure.rewardMaxMultiplier", ad.rewardMaxMultiplier, 1, 20);
		ad.raidReward = clamp("adventure.raidReward", ad.raidReward, 0, 1_000_000);
		ad.raidReputation = clamp("adventure.raidReputation", ad.raidReputation, 0, 100_000);
		ad.raidDevelopment = clamp("adventure.raidDevelopment", ad.raidDevelopment, 0, 1_000_000);
		ad.discoveryReward = clamp("adventure.discoveryReward", ad.discoveryReward, 0, 1_000_000);
		ad.discoveryPerThousandBlocks = clamp("adventure.discoveryPerThousandBlocks", ad.discoveryPerThousandBlocks, 0, 1_000_000);
		ad.discoveryMaxReward = clamp("adventure.discoveryMaxReward", ad.discoveryMaxReward, 0, 1_000_000);
		ad.discoveryReputation = clamp("adventure.discoveryReputation", ad.discoveryReputation, 0, 100_000);
		ad.reliefDeaths = clamp("adventure.reliefDeaths", ad.reliefDeaths, 1, 100);
		ad.reliefGoods = clamp("adventure.reliefGoods", ad.reliefGoods, 1, 5);
		ad.reliefValue = clamp("adventure.reliefValue", ad.reliefValue, 10, 1_000_000);
		ad.reliefDays = clamp("adventure.reliefDays", ad.reliefDays, 0.25, 100);
		ad.reliefCooldownDays = clamp("adventure.reliefCooldownDays", ad.reliefCooldownDays, 0, 1000);
		ad.reliefRewardRatio = clamp("adventure.reliefRewardRatio", ad.reliefRewardRatio, 0, 10);
		ad.reliefReputationMultiplier = clamp("adventure.reliefReputationMultiplier", ad.reliefReputationMultiplier, 0, 100);
		ad.reliefDevelopmentRatio = clamp("adventure.reliefDevelopmentRatio", ad.reliefDevelopmentRatio, 0, 100);
		ad.reliefVigor = clamp("adventure.reliefVigor", ad.reliefVigor, 0, 100);
		ad.rumorRadius = clamp("adventure.rumorRadius", ad.rumorRadius, 100, 100_000);
		ad.rumorCount = clamp("adventure.rumorCount", ad.rumorCount, 0, 5);
		ad.collectorChance = clamp("adventure.collectorChance", ad.collectorChance, 0, 1);
		ad.collectorValue = clamp("adventure.collectorValue", ad.collectorValue, 0.01, 100);
		ad.collectorWeeklyItems = clamp("adventure.collectorWeeklyItems", ad.collectorWeeklyItems, 0, 5);
		ad.collectorWeeklyMultiplier = clamp("adventure.collectorWeeklyMultiplier", ad.collectorWeeklyMultiplier, 1, 10);
		ad.ancientCoins = clamp("adventure.ancientCoins", ad.ancientCoins, 0, 10);
		ad.antiques = clamp("adventure.antiques", ad.antiques, 0, 10);
		ad.relicShare = clamp("adventure.relicShare", ad.relicShare, 0, 1);
		ad.relicReward = clamp("adventure.relicReward", ad.relicReward, 0, 1_000_000);
		ad.exploreBonusShare = clamp("adventure.exploreBonusShare", ad.exploreBonusShare, 0, 10);
		ad.mapOffers = clamp("adventure.mapOffers", ad.mapOffers, 0, 5);
		ad.mapPrice = clamp("adventure.mapPrice", ad.mapPrice, 1, 1_000_000);
		ad.mapSearchesPerDay = clamp("adventure.mapSearchesPerDay", ad.mapSearchesPerDay, 0, 1000);
		ad.frontierRadius = clamp("adventure.frontierRadius", ad.frontierRadius, 16, 1024);
		ad.frontierMultiplier = clamp("adventure.frontierMultiplier", ad.frontierMultiplier, 1, 10);
		ad.frontierExtraGoods = clamp("adventure.frontierExtraGoods", ad.frontierExtraGoods, 0, 10);
		ad.museumDevelopment = clamp("adventure.museumDevelopment", ad.museumDevelopment, 0, 100_000);
		ad.museumReputation = clamp("adventure.museumReputation", ad.museumReputation, 0, 1000);
		ad.museumCollectionMultiplier = clamp("adventure.museumCollectionMultiplier", ad.museumCollectionMultiplier, 1, 100);
		ad.museumFamePerExhibit = clamp("adventure.museumFamePerExhibit", ad.museumFamePerExhibit, 0, 1);
		ad.museumFameMax = clamp("adventure.museumFameMax", ad.museumFameMax, 0, 10);
		ad.haulPortalRadius = clamp("adventure.haulPortalRadius", ad.haulPortalRadius, 0, 512);
		ad.haulNetherMultiplier = clamp("adventure.haulNetherMultiplier", ad.haulNetherMultiplier, 1, 10);
		ad.haulRelicMultiplier = clamp("adventure.haulRelicMultiplier", ad.haulRelicMultiplier, 1, 10);
		ad.haulMobMultiplier = clamp("adventure.haulMobMultiplier", ad.haulMobMultiplier, 1, 10);
		ad.escortShare = clamp("adventure.escortShare", ad.escortShare, 0, 1);
		ad.escortMinDistance = clamp("adventure.escortMinDistance", ad.escortMinDistance, 0, 10_000);
		ad.escortMaxDistance = clamp("adventure.escortMaxDistance", ad.escortMaxDistance, ad.escortMinDistance, 10_000);
		ad.escortReward = clamp("adventure.escortReward", ad.escortReward, 0, 100_000);
		ad.escortAmbushes = clamp("adventure.escortAmbushes", ad.escortAmbushes, 0, 10);
		ad.escortRaiders = clamp("adventure.escortRaiders", ad.escortRaiders, 1, 10);
		ad.escortDiscount = clamp("adventure.escortDiscount", ad.escortDiscount, 0, 0.9);
		ad.escortStayDays = clamp("adventure.escortStayDays", ad.escortStayDays, 0, 30);
		ad.provenancePerThousand = clamp("adventure.provenancePerThousand", ad.provenancePerThousand, 0, 10);
		ad.provenanceMax = clamp("adventure.provenanceMax", ad.provenanceMax, 1, 10);
		ad.surveyPricePerChunk = clamp("adventure.surveyPricePerChunk", ad.surveyPricePerChunk, 0, 1000);
		ad.relicProvenanceRadius = clamp("adventure.relicProvenanceRadius", ad.relicProvenanceRadius, 16, 10_000);
		ad.surveyMaxPerMap = clamp("adventure.surveyMaxPerMap", ad.surveyMaxPerMap, 0, 1_000_000);
		ad.surveyDistancePerThousand = clamp("adventure.surveyDistancePerThousand", ad.surveyDistancePerThousand, 0, 10);
		ad.surveyDistanceMax = clamp("adventure.surveyDistanceMax", ad.surveyDistanceMax, 1, 10);
		ad.surveyNetherMultiplier = clamp("adventure.surveyNetherMultiplier", ad.surveyNetherMultiplier, 0, 100);
		ad.surveyEndMultiplier = clamp("adventure.surveyEndMultiplier", ad.surveyEndMultiplier, 0, 100);
		ad.antiquePriceMultiplier = clamp("adventure.antiquePriceMultiplier", ad.antiquePriceMultiplier, 0, 10);
		ad.antiqueSetMultiplier = clamp("adventure.antiqueSetMultiplier", ad.antiqueSetMultiplier, 1, 10);
		ad.antiquesPerDay = clamp("adventure.antiquesPerDay", ad.antiquesPerDay, 0, 1000);
		ad.expeditionShare = clamp("adventure.expeditionShare", ad.expeditionShare, 0, 1);
		ad.expeditionStructures = itemIds("adventure.expeditionStructures", ad.expeditionStructures);
		ad.expeditionReward = clamp("adventure.expeditionReward", ad.expeditionReward, 0, 1_000_000);
		ad.expeditionDiscoveryReward = clamp("adventure.expeditionDiscoveryReward", ad.expeditionDiscoveryReward, 0, 1_000_000);
		ad.expeditionPermitMinutes = clamp("adventure.expeditionPermitMinutes", ad.expeditionPermitMinutes, 0, 1440);
		ad.expeditionRuinsMultiplier = clamp("adventure.expeditionRuinsMultiplier", ad.expeditionRuinsMultiplier, 1, 10);
		ad.campSupplyMultiplier = clamp("adventure.campSupplyMultiplier", ad.campSupplyMultiplier, 1, 10);
		ad.campFindMultiplier = clamp("adventure.campFindMultiplier", ad.campFindMultiplier, 0.1, 1);
		ad.recoveryBaseFee = clamp("adventure.recoveryBaseFee", ad.recoveryBaseFee, 0, 1_000_000);
		ad.recoveryFeeRate = clamp("adventure.recoveryFeeRate", ad.recoveryFeeRate, 0, 10);
		ad.recoveryMaxFee = clamp("adventure.recoveryMaxFee", ad.recoveryMaxFee, 0, 1_000_000);
		TradeExpansionConfig.Auction au = c.auction; // AE (v1.59)
		au.minLevel = clamp("auction.minLevel", au.minLevel, 1, 5);
		au.chancePerDay = clamp("auction.chancePerDay", au.chancePerDay, 0, 1);
		au.durationDays = clamp("auction.durationDays", au.durationDays, 1, 30);
		au.startRatio = clamp("auction.startRatio", au.startRatio, 0.01, 10);
		au.raise = clamp("auction.raise", au.raise, 0.01, 1);
		au.rivalMin = clamp("auction.rivalMin", au.rivalMin, 0, 10);
		au.rivalMax = clamp("auction.rivalMax", au.rivalMax, au.rivalMin, 10);
		TradeExpansionConfig.Stocks sk = c.stocks; // Y
		sk.initialPrice = clamp("stocks.initialPrice", sk.initialPrice, 1, 1_000_000);
		sk.tradeFee = clamp("stocks.tradeFee", sk.tradeFee, 0, 0.5);
		sk.maxSharesPerGuild = clamp("stocks.maxSharesPerGuild", sk.maxSharesPerGuild, 1, 100_000);
		sk.campaignSensitivity = clamp("stocks.campaignSensitivity", sk.campaignSensitivity, 0, 10);
		sk.maxCampaignMove = clamp("stocks.maxCampaignMove", sk.maxCampaignMove, 0, 2);
		sk.dailyVolatility = clamp("stocks.dailyVolatility", sk.dailyVolatility, 0, 0.5);
		sk.eventSensitivity = clamp("stocks.eventSensitivity", sk.eventSensitivity, 0, 10);
		sk.volumeSensitivity = clamp("stocks.volumeSensitivity", sk.volumeSensitivity, 0, 1);
		sk.dividendRate = clamp("stocks.dividendRate", sk.dividendRate, 0, 0.5);
		sk.dividendDays = clamp("stocks.dividendDays", sk.dividendDays, 1, 100);
		TradeExpansionConfig.Company co = c.company; // AF
		co.foundingCost = clamp("company.foundingCost", co.foundingCost, 0, 1_000_000_000L);
		co.minReputationLevel = clamp("company.minReputationLevel", co.minReputationLevel, 0, 5);
		co.branchCost = clamp("company.branchCost", co.branchCost, 0, 1_000_000_000L);
		co.maxBranches = clamp("company.maxBranches", co.maxBranches, 1, 8);
		co.branchUpkeep = clamp("company.branchUpkeep", co.branchUpkeep, 0, 1_000_000L);
		co.moveCost = clamp("company.moveCost", co.moveCost, 0, 1_000_000_000L);
		co.branchesPerStaff = clamp("company.branchesPerStaff", co.branchesPerStaff, 0, 8);
		co.halfLifeDays = clamp("company.halfLifeDays", co.halfLifeDays, 0, 1000);
		co.dailyPoints = clamp("company.dailyPoints", co.dailyPoints, 0, 1_000_000);
		co.rivalStrength = clamp("company.rivalStrength", co.rivalStrength, 0, 100);
		co.matchChancePerDay = clamp("company.matchChancePerDay", co.matchChancePerDay, 0, 1);
		co.matchIntervalDays = clamp("company.matchIntervalDays", co.matchIntervalDays, 0, 1000);
		co.matchDays = clamp("company.matchDays", co.matchDays, 1, 100);
		co.matchFee = clamp("company.matchFee", co.matchFee, 0, 1_000_000_000L);
		co.matchDifficulty = clamp("company.matchDifficulty", co.matchDifficulty, 0.01, 100);
		co.matchMinGoal = clamp("company.matchMinGoal", co.matchMinGoal, 0, 1_000_000_000L);
		co.hallDailyMultiplier = clamp("company.hallDailyMultiplier", co.hallDailyMultiplier, 1, 10);
		co.statueCost = clamp("company.statueCost", co.statueCost, 0, 1_000_000_000L);
		TradeExpansionConfig.Residents rs = c.residents; // Z
		rs.moveChancePerDay = clamp("residents.moveChancePerDay", rs.moveChancePerDay, 0, 1);
		rs.moveRadius = clamp("residents.moveRadius", rs.moveRadius, 64, 10_000);
		rs.giftPoints = clamp("residents.giftPoints", rs.giftPoints, 0, 100);
		rs.friendshipHalfLifeDays = clamp("residents.friendshipHalfLifeDays", rs.friendshipHalfLifeDays, 0, 1000);
		rs.tradeDiscountPerLevel = clamp("residents.tradeDiscountPerLevel", rs.tradeDiscountPerLevel, 0, 0.3);
		rs.stallBonusPerLevel = clamp("residents.stallBonusPerLevel", rs.stallBonusPerLevel, 0, 0.1);
		TradeExpansionConfig.Settlement se = c.settlement; // AD
		se.goods = clamp("settlement.goods", se.goods, 1, 100);
		se.settlerChancePerDay = clamp("settlement.settlerChancePerDay", se.settlerChancePerDay, 0, 1);
		se.settlerChancePerFacility = clamp("settlement.settlerChancePerFacility", se.settlerChancePerFacility, 0, 1);
		se.abandonDays = clamp("settlement.abandonDays", se.abandonDays, 0, 10_000);
		se.growReputation = clamp("settlement.growReputation", se.growReputation, 0, 10_000);
		TradeExpansionConfig.Notebook nb = c.notebook; // T
		nb.keepDays = clamp("notebook.keepDays", nb.keepDays, 1, 30);
		nb.priceNotes = clamp("notebook.priceNotes", nb.priceNotes, 0, 64);
		TradeExpansionConfig.Events ev = c.events; // V
		ev.chancePerDay = clamp("events.chancePerDay", ev.chancePerDay, 0, 1);
		ev.maxActive = clamp("events.maxActive", ev.maxActive, 0, 20);
		ev.nearRadius = clamp("events.nearRadius", ev.nearRadius, 0, 100_000);
		ev.farRadius = clamp("events.farRadius", ev.farRadius, ev.nearRadius, 100_000);
		ev.strength = clamp("events.strength", ev.strength, 0, 2);
		ev.requestChance = clamp("events.requestChance", ev.requestChance, 0, 1);
		TradeExpansionConfig.Weather wt = c.weather; // U
		wt.rainDays = clamp("weather.rainDays", wt.rainDays, 0.1, 3);
		wt.rainMultiplier = clamp("weather.rainMultiplier", wt.rainMultiplier, 0.3, 1);
		wt.stormRewardMultiplier = clamp("weather.stormRewardMultiplier", wt.stormRewardMultiplier, 1, 5);

		TradeExpansionConfig.Market m = c.market;
		m.minGoods = clamp("market.minGoods", m.minGoods, 1, 100);
		m.maxGoods = clamp("market.maxGoods", m.maxGoods, m.minGoods, 100);
		m.levelThresholds = intList("market.levelThresholds", m.levelThresholds, 4, 0, 100000, true, List.of(5, 10, 20, 40));
		m.villagerThresholds = intList("market.villagerThresholds", m.villagerThresholds, 4, 0, 100000, true, List.of(3, 6, 12, 24));
		m.levelRadius = clamp("market.levelRadius", m.levelRadius, 16, 256);
		m.levelCheckIntervalDays = clamp("market.levelCheckIntervalDays", m.levelCheckIntervalDays, 0, 100);
		m.specialGoods = intList("market.specialGoods", m.specialGoods, 5, 0, 10, false, List.of(1, 1, 2, 2, 2));
		m.specialPriceMultiplier = clamp("market.specialPriceMultiplier", m.specialPriceMultiplier, 0.5, 5);
		m.specialStockRatio = clamp("market.specialStockRatio", m.specialStockRatio, 0.01, 1);
		m.specialPriceExponent = clamp("market.specialPriceExponent", m.specialPriceExponent, 0, 2);

		TradeExpansionConfig.Wallet w = c.wallet;
		w.capacity = clamp("wallet.capacity", w.capacity, 1000, 1_000_000_000L);

		TradeExpansionConfig.Bank b = c.bank;
		b.minMarketLevel = clamp("bank.minMarketLevel", b.minMarketLevel, 1, 5);
		b.interestRatePerDay = clamp("bank.interestRatePerDay", b.interestRatePerDay, 0, 0.01);
		b.cardFee = clamp("bank.cardFee", b.cardFee, 0, 1_000_000L);
		b.cardTransactionFee = clamp("bank.cardTransactionFee", b.cardTransactionFee, 0, 0.1);
		b.interestMaxBalance = clamp("bank.interestMaxBalance", b.interestMaxBalance, 0, 1_000_000_000_000L);
		b.ancientCoinPrice = clamp("bank.ancientCoinPrice", b.ancientCoinPrice, 0, 1_000_000L);

		TradeExpansionConfig.Trade t = c.trade;
		t.maxDistance = clamp("trade.maxDistance", t.maxDistance, 2, 32);
		t.priceTolerance = clamp("trade.priceTolerance", t.priceTolerance, 0, 0.2);
		t.maxPerTransaction = clamp("trade.maxPerTransaction", t.maxPerTransaction, 1, 2304);
		List<TradeExpansionConfig.BulkTier> tiers = new ArrayList<>();
		for (TradeExpansionConfig.BulkTier tier : t.bulkDiscounts) {
			tiers.add(new TradeExpansionConfig.BulkTier(clamp("trade.bulkDiscounts.minQuantity", tier.minQuantity(), 2, 2304),
					clamp("trade.bulkDiscounts.rate", tier.rate(), 0, 0.5)));
		}
		tiers.sort(java.util.Comparator.comparingInt(TradeExpansionConfig.BulkTier::minQuantity));
		t.bulkDiscounts = tiers;

		c.command.permissionLevel = clamp("command.permissionLevel", c.command.permissionLevel, 0, 4);

		c.board.radius = clamp("board.radius", c.board.radius, 64, 4096);
		c.board.maxMarkets = clamp("board.maxMarkets", c.board.maxMarkets, 1, 100);
		c.board.dealThreshold = clamp("board.dealThreshold", c.board.dealThreshold, 0.01, 1);

		TradeExpansionConfig.Quest q = c.quest;
		q.maxPerMarket = clamp("quest.maxPerMarket", q.maxPerMarket, 0, 10);
		q.refreshDays = clamp("quest.refreshDays", q.refreshDays, 0.1, 30);
		q.durationDays = clamp("quest.durationDays", q.durationDays, 0.5, 30);
		q.rewardMultipliers = doubleList("quest.rewardMultipliers", q.rewardMultipliers, 3, 0.1, 10, List.of(1.2, 1.5, 2.0));
		q.difficultyThresholds = intList("quest.difficultyThresholds", q.difficultyThresholds, 2, 0, 1_000_000_000, true, List.of(200, 1000));
		q.transportPerMarket = clamp("quest.transportPerMarket", q.transportPerMarket, 0, 5);
		q.transportMinDistance = clamp("quest.transportMinDistance", q.transportMinDistance, 0, 100_000);
		q.transportMaxDistance = clamp("quest.transportMaxDistance", q.transportMaxDistance, 0, 100_000);
		if (q.transportMaxDistance < q.transportMinDistance) {
			TradeExpansionConfig.warn("quest.transportMaxDistance = {} is below quest.transportMinDistance, using {}", q.transportMaxDistance, q.transportMinDistance);
			q.transportMaxDistance = q.transportMinDistance;
		}
		q.transportBaseMultiplier = clamp("quest.transportBaseMultiplier", q.transportBaseMultiplier, 0, 10);
		q.transportAmbushes = clamp("quest.transportAmbushes", q.transportAmbushes, 0, 10);
		q.transportAmbushRaiders = clamp("quest.transportAmbushRaiders", q.transportAmbushRaiders, 1, 10);
		q.transportAmbushReward = clamp("quest.transportAmbushReward", q.transportAmbushReward, 0, 5);
		q.transportPerThousandBlocks = clamp("quest.transportPerThousandBlocks", q.transportPerThousandBlocks, 0, 10);
		q.transportMaxMultiplier = clamp("quest.transportMaxMultiplier", q.transportMaxMultiplier, 0, 10);

		TradeExpansionConfig.Demand dm = c.demand;
		dm.maxShortages = clamp("demand.maxShortages", dm.maxShortages, 0, 10);
		dm.durationDays = clamp("demand.durationDays", dm.durationDays, 0.5, 30);
		dm.minMultiplier = clamp("demand.minMultiplier", dm.minMultiplier, 1, 5);
		dm.maxMultiplier = clamp("demand.maxMultiplier", dm.maxMultiplier, dm.minMultiplier, 5);
		dm.fulfillCount = clamp("demand.fulfillCount", dm.fulfillCount, 0, 1000);
		dm.fulfillPointsRatio = clamp("demand.fulfillPointsRatio", dm.fulfillPointsRatio, 0, 100);
		dm.villagersEvery = clamp("demand.villagersEvery", dm.villagersEvery, 0, 100);
		dm.vigorGain = clamp("demand.vigorGain", dm.vigorGain, 0, 100);
		dm.vigorLoss = clamp("demand.vigorLoss", dm.vigorLoss, 0, 100);
		dm.vigorPenalty = clamp("demand.vigorPenalty", dm.vigorPenalty, 0, 1);
		dm.vigorPerPoint = clamp("demand.vigorPerPoint", dm.vigorPerPoint, 0, 10);
		dm.vigorRecoverPerDay = clamp("demand.vigorRecoverPerDay", dm.vigorRecoverPerDay, 0, 100);

		TradeExpansionConfig.Rivals rv = c.rivals;
		rv.chancePerDay = clamp("rivals.chancePerDay", rv.chancePerDay, 0, 1);
		rv.maxActive = clamp("rivals.maxActive", rv.maxActive, 0, 20);
		rv.minDays = clamp("rivals.minDays", rv.minDays, 1, 30);
		rv.maxDays = clamp("rivals.maxDays", rv.maxDays, rv.minDays, 30);
		rv.minImpact = clamp("rivals.minImpact", rv.minImpact, 0, 2);
		rv.maxImpact = clamp("rivals.maxImpact", rv.maxImpact, rv.minImpact, 2);
		rv.nearRadius = clamp("rivals.nearRadius", rv.nearRadius, 0, 100_000);
		rv.farRadius = clamp("rivals.farRadius", rv.farRadius, rv.nearRadius, 100_000);

		TradeExpansionConfig.Staff st = c.staff;
		st.maxPerPlayer = clamp("staff.maxPerPlayer", st.maxPerPlayer, 0, 50);
		st.minReputationLevel = clamp("staff.minReputationLevel", st.minReputationLevel, 0, 5);
		st.carrierHireFee = clamp("staff.carrierHireFee", st.carrierHireFee, 0, 100_000_000L);
		st.clerkHireFee = clamp("staff.clerkHireFee", st.clerkHireFee, 0, 100_000_000L);
		st.carrierWagePerDay = clamp("staff.carrierWagePerDay", st.carrierWagePerDay, 0, 100_000_000L);
		st.clerkWagePerDay = clamp("staff.clerkWagePerDay", st.clerkWagePerDay, 0, 100_000_000L);
		st.carrierCapacity = clamp("staff.carrierCapacity", st.carrierCapacity, 1, 2304);
		st.clerkCapacity = clamp("staff.clerkCapacity", st.clerkCapacity, 1, 100_000);
		st.carrierBlocksPerDay = clamp("staff.carrierBlocksPerDay", st.carrierBlocksPerDay, 10, 1_000_000);
		st.carrierMaxDistance = clamp("staff.carrierMaxDistance", st.carrierMaxDistance, 0, 1_000_000);
		st.carrierMaxWaitDays = clamp("staff.carrierMaxWaitDays", st.carrierMaxWaitDays, 0, 30);
		st.carrierCommission = clamp("staff.carrierCommission", st.carrierCommission, 0, 1);
		st.carrierSpreadMultiplier = clamp("staff.carrierSpreadMultiplier", st.carrierSpreadMultiplier, 0, 1);
		st.carrierPriceImpact = clamp("staff.carrierPriceImpact", st.carrierPriceImpact, 0.05, 1);
		st.accidentBase = clamp("staff.accidentBase", st.accidentBase, 0, 1);
		st.accidentPerThousandBlocks = clamp("staff.accidentPerThousandBlocks", st.accidentPerThousandBlocks, 0, 1);
		st.accidentMax = clamp("staff.accidentMax", st.accidentMax, 0, 1);
		st.accidentLossMin = clamp("staff.accidentLossMin", st.accidentLossMin, 0, 1);
		st.accidentLossMax = clamp("staff.accidentLossMax", st.accidentLossMax, st.accidentLossMin, 1);
		st.accidentRestDays = clamp("staff.accidentRestDays", st.accidentRestDays, 0, 30);
		st.quitChance = clamp("staff.quitChance", st.quitChance, 0, 1);
		st.clerkCommission = clamp("staff.clerkCommission", st.clerkCommission, 0, 1);
		st.clerkPriceImpact = clamp("staff.clerkPriceImpact", st.clerkPriceImpact, 0.05, 1);
		st.carrierRoamChoices = clamp("staff.carrierRoamChoices", st.carrierRoamChoices, 1, 30);
		st.marketDailyUnits = clamp("staff.marketDailyUnits", st.marketDailyUnits, 0, 1_000_000);
		st.noMarginNoticeDays = clamp("staff.noMarginNoticeDays", st.noMarginNoticeDays, 0, 30);
		st.clerkOrders = clamp("staff.clerkOrders", st.clerkOrders, 0, 10);
		st.clerkStockOrders = clamp("staff.clerkStockOrders", st.clerkStockOrders, 0, 20); // Y-6 (v1.77)
		st.clerkStockCommission = clamp("staff.clerkStockCommission", st.clerkStockCommission, 0, 1);
		st.explorerHireFee = clamp("staff.explorerHireFee", st.explorerHireFee, 0, 100_000_000L); // Q-7 (v1.61)
		st.explorerFeePerDay = clamp("staff.explorerFeePerDay", st.explorerFeePerDay, 0, 100_000_000L);
		st.explorerProvisionsPerDay = clamp("staff.explorerProvisionsPerDay", st.explorerProvisionsPerDay, 0, 640);
		st.explorerRestDays = clamp("staff.explorerRestDays", st.explorerRestDays, 0, 30);
		st.explorerMaxFinds = clamp("staff.explorerMaxFinds", st.explorerMaxFinds, 1, 270);
		st.explorerMaxFood = clamp("staff.explorerMaxFood", st.explorerMaxFood, 0, 2304); // v1.68
		st.explorerSearchRadius = clamp("staff.explorerSearchRadius", st.explorerSearchRadius, 200, 10_000);
		st.explorerSkillPerSuccess = clamp("staff.explorerSkillPerSuccess", st.explorerSkillPerSuccess, 0, 1);
		st.explorerSkillMax = clamp("staff.explorerSkillMax", st.explorerSkillMax, 0, 1);
		st.explorerExpeditionFee = clamp("staff.explorerExpeditionFee", st.explorerExpeditionFee, 0, 10); // AB-26 (v1.76)
		java.util.List<String> sites = new java.util.ArrayList<>();
		for (String entry : st.explorerSites == null ? java.util.List.<String>of() : st.explorerSites) {
			if (com.akf.tradeexpansion.core.ExplorerMath.parse(entry) != null) sites.add(entry);
			else TradeExpansionConfig.warn("staff.explorerSites: \"{}\" is not site|loot_table|rolls|days|success|icon, ignored", entry);
		}
		st.explorerSites = sites;
		TradeExpansionConfig.Trend tr = c.trend;
		tr.durationDays = clamp("trend.durationDays", tr.durationDays, 0.5, 60);
		tr.popularCount = clamp("trend.popularCount", tr.popularCount, 0, 5);
		tr.unpopularCount = clamp("trend.unpopularCount", tr.unpopularCount, 0, 5);
		tr.popularMin = clamp("trend.popularMin", tr.popularMin, 1, 5);
		tr.popularMax = clamp("trend.popularMax", tr.popularMax, tr.popularMin, 5);
		tr.unpopularMin = clamp("trend.unpopularMin", tr.unpopularMin, 0.1, 1);
		tr.unpopularMax = clamp("trend.unpopularMax", tr.unpopularMax, tr.unpopularMin, 1);
		tr.minGoods = clamp("trend.minGoods", tr.minGoods, 1, 20);

		c.market.excludedDimensions = itemIds("market.excludedDimensions", c.market.excludedDimensions);
		c.market.staples = goodsIds("market.staples", c.market.staples);
		c.market.newMarketMinBeds = clamp("market.newMarketMinBeds", c.market.newMarketMinBeds, 0, 1000);
		c.market.newMarketMinVillagers = clamp("market.newMarketMinVillagers", c.market.newMarketMinVillagers, 0, 1000);
		c.market.newMarketEnoughBeds = clamp("market.newMarketEnoughBeds", c.market.newMarketEnoughBeds, 0, 1000);
		c.villager.minGoodsPriceMultiplier = clamp("villager.minGoodsPriceMultiplier", c.villager.minGoodsPriceMultiplier, 0, 10);
		c.villager.emeraldPrice = clamp("villager.emeraldPrice", c.villager.emeraldPrice, 1, 10000);
		c.villager.emeraldMultiplier = clamp("villager.emeraldMultiplier", c.villager.emeraldMultiplier, 1, 64);
		c.villager.productionPerLevel = clamp("villager.productionPerLevel", c.villager.productionPerLevel, 0, 1);
		c.villager.productionMax = clamp("villager.productionMax", c.villager.productionMax, 0, 5);
		c.villager.productionPricePerLevel = clamp("villager.productionPricePerLevel", c.villager.productionPricePerLevel, 0, 0.5);
		c.villager.productionPriceMax = clamp("villager.productionPriceMax", c.villager.productionPriceMax, 0, 0.9);
		c.villager.productionExtraGoods = clamp("villager.productionExtraGoods", c.villager.productionExtraGoods, 0, 10);
		c.villager.shoppingPerVillager = clamp("villager.shoppingPerVillager", c.villager.shoppingPerVillager, 0, 10);
		c.villager.shoppingPriceMax = clamp("villager.shoppingPriceMax", c.villager.shoppingPriceMax, 0, 2);
		c.villager.transportRange = clamp("villager.transportRange", c.villager.transportRange, 16, 4096);
		c.villager.transportPerVillager = clamp("villager.transportPerVillager", c.villager.transportPerVillager, 0, 10);
		c.villager.transportMax = clamp("villager.transportMax", c.villager.transportMax, 0, 1024);
		c.villager.transportPressure = clamp("villager.transportPressure", c.villager.transportPressure, 0, 2);
		c.villager.goalMinVillagers = clamp("villager.goalMinVillagers", c.villager.goalMinVillagers, 0, 100);
		c.villager.goalMaxLevel = clamp("villager.goalMaxLevel", c.villager.goalMaxLevel, 1, 10);
		c.villager.goalStockPerLevel = clamp("villager.goalStockPerLevel", c.villager.goalStockPerLevel, 0, 2);
		c.villager.goalRestockPerLevel = clamp("villager.goalRestockPerLevel", c.villager.goalRestockPerLevel, 0, 2);
		c.villager.goalWorkPerLevel = clamp("villager.goalWorkPerLevel", c.villager.goalWorkPerLevel, 0, 50);
		c.villager.goalExtraGoods = clamp("villager.goalExtraGoods", c.villager.goalExtraGoods, 0, 10);
		c.villager.goalExpireDays = clamp("villager.goalExpireDays", c.villager.goalExpireDays, 0, 365);
		c.villager.goalPoints = clamp("villager.goalPoints", c.villager.goalPoints, 0, 100_000);
		c.villager.goalReputation = clamp("villager.goalReputation", c.villager.goalReputation, 0, 10_000);

		TradeExpansionConfig.Reputation rp = c.reputation;
		rp.levelThresholds = intList("reputation.levelThresholds", rp.levelThresholds, 5, 1, 1_000_000, true, List.of(50, 150, 400, 1000, 2500));
		rp.halfLifeDays = clamp("reputation.halfLifeDays", rp.halfLifeDays, 0, 1000);
		rp.pointsPerCoin = clamp("reputation.pointsPerCoin", rp.pointsPerCoin, 0, 10);
		rp.shortageMultiplier = clamp("reputation.shortageMultiplier", rp.shortageMultiplier, 1, 10);
		rp.questPoints = intList("reputation.questPoints", rp.questPoints, 3, 0, 100_000, false, List.of(10, 25, 50));
		rp.acceptedQuestMultiplier = clamp("reputation.acceptedQuestMultiplier", rp.acceptedQuestMultiplier, 1, 10);
		rp.villagerTradePoints = clamp("reputation.villagerTradePoints", rp.villagerTradePoints, 0, 1000);
		rp.attackPenalty = clamp("reputation.attackPenalty", rp.attackPenalty, 0, 100_000);
		rp.killPenalty = clamp("reputation.killPenalty", rp.killPenalty, 0, 100_000);
		rp.questFailPenalty = clamp("reputation.questFailPenalty", rp.questFailPenalty, 0, 100_000);
		rp.priceBonusPerLevel = clamp("reputation.priceBonusPerLevel", rp.priceBonusPerLevel, 0, 0.05);
		rp.rewardBonusPerLevel = clamp("reputation.rewardBonusPerLevel", rp.rewardBonusPerLevel, 0, 1);
		rp.hardQuestLevel = clamp("reputation.hardQuestLevel", rp.hardQuestLevel, 0, 5);
		rp.specialBonusLevel = clamp("reputation.specialBonusLevel", rp.specialBonusLevel, 0, 5);
		rp.specialBonusCount = clamp("reputation.specialBonusCount", rp.specialBonusCount, 0, 5);

		TradeExpansionConfig.Development dv = c.development;
		dv.dimensions = itemIds("development.dimensions", dv.dimensions);
		dv.pointsPerCoin = clamp("development.pointsPerCoin", dv.pointsPerCoin, 0, 100);
		dv.materialMultiplier = clamp("development.materialMultiplier", dv.materialMultiplier, 0, 10);
		dv.questRewardRatio = clamp("development.questRewardRatio", dv.questRewardRatio, 0, 10);
		dv.tradePointsPerCoin = clamp("development.tradePointsPerCoin", dv.tradePointsPerCoin, 0, 1);
		dv.halfLifeDays = clamp("development.halfLifeDays", dv.halfLifeDays, 0, 1000);
		dv.levelBonusThresholds = bonusThresholds(dv.levelBonusThresholds);
		dv.buildReputationLevel = clamp("development.buildReputationLevel", dv.buildReputationLevel, 0, 5);
		dv.maxConcurrentBuilds = clamp("development.maxConcurrentBuilds", dv.maxConcurrentBuilds, 1, 4);
		dv.buildDays = clamp("development.buildDays", dv.buildDays, 0, 100);
		dv.siteRadius = clamp("development.siteRadius", dv.siteRadius, 8, 64);
		dv.siteRadiusPerLevel = clamp("development.siteRadiusPerLevel", dv.siteRadiusPerLevel, 0, 16);
		dv.siteSearchLimit = clamp("development.siteSearchLimit", dv.siteSearchLimit, 16, 4096);
		dv.rebuildCostRatio = clamp("development.rebuildCostRatio", dv.rebuildCostRatio, 0, 1);
		dv.warehouseStockMultiplier = clamp("development.warehouseStockMultiplier", dv.warehouseStockMultiplier, 1, 10);
		dv.warehouseRestockMultiplier = clamp("development.warehouseRestockMultiplier", dv.warehouseRestockMultiplier, 1, 10);
		dv.questHallExtraQuests = clamp("development.questHallExtraQuests", dv.questHallExtraQuests, 0, 10);
		dv.questHallExtraTransport = clamp("development.questHallExtraTransport", dv.questHallExtraTransport, 0, 5);
		dv.innVillagers = clamp("development.innVillagers", dv.innVillagers, 0, 10);
		dv.bankInterestMaxMultiplier = clamp("development.bankInterestMaxMultiplier", dv.bankInterestMaxMultiplier, 1, 100);
		dv.fountainReputationMultiplier = clamp("development.fountainReputationMultiplier", dv.fountainReputationMultiplier, 1, 10);
		dv.parkPointsMultiplier = clamp("development.parkPointsMultiplier", dv.parkPointsMultiplier, 1, 10);
		dv.clockTowerRecoveryMultiplier = clamp("development.clockTowerRecoveryMultiplier", dv.clockTowerRecoveryMultiplier, 0.1, 1);
		dv.watchtowerAccidentMultiplier = clamp("development.watchtowerAccidentMultiplier", dv.watchtowerAccidentMultiplier, 0, 1);
		dv.watchtowerRivalMultiplier = clamp("development.watchtowerRivalMultiplier", dv.watchtowerRivalMultiplier, 0, 1);
		dv.tavernBoardMultiplier = clamp("development.tavernBoardMultiplier", dv.tavernBoardMultiplier, 1, 10);
		dv.marketHallExtraGoods = clamp("development.marketHallExtraGoods", dv.marketHallExtraGoods, 0, 10);
		dv.harborRewardMultiplier = clamp("development.harborRewardMultiplier", dv.harborRewardMultiplier, 1, 10);
		dv.harborTravelMultiplier = clamp("development.harborTravelMultiplier", dv.harborTravelMultiplier, 0.1, 1);
		dv.theaterTrendMultiplier = clamp("development.theaterTrendMultiplier", dv.theaterTrendMultiplier, 1, 5);
		dv.hotSpringRestMultiplier = clamp("development.hotSpringRestMultiplier", dv.hotSpringRestMultiplier, 0, 1);
		dv.hotSpringQuitMultiplier = clamp("development.hotSpringQuitMultiplier", dv.hotSpringQuitMultiplier, 0, 1);
		dv.festivalIntervalDays = clamp("development.festivalIntervalDays", dv.festivalIntervalDays, 2, 100);
		dv.festivalMultiplier = clamp("development.festivalMultiplier", dv.festivalMultiplier, 1, 10);
		dv.mintValueMultiplier = clamp("development.mintValueMultiplier", dv.mintValueMultiplier, 1, 10);
		dv.stationExtraRoutes = clamp("development.stationExtraRoutes", dv.stationExtraRoutes, 0, 8);
		dv.stationRoadWeight = clamp("development.stationRoadWeight", dv.stationRoadWeight, 0, 1);
		dv.appraiserExtraSpecials = clamp("development.appraiserExtraSpecials", dv.appraiserExtraSpecials, 0, 5);
		dv.appraiserSpecialPriceMultiplier = clamp("development.appraiserSpecialPriceMultiplier", dv.appraiserSpecialPriceMultiplier, 0.5, 2);
		dv.wholesalerExtraShortages = clamp("development.wholesalerExtraShortages", dv.wholesalerExtraShortages, 0, 5);
		dv.wholesalerFulfillMultiplier = clamp("development.wholesalerFulfillMultiplier", dv.wholesalerFulfillMultiplier, 1, 10);
		dv.guildHallClerkSpeedMultiplier = clamp("development.guildHallClerkSpeedMultiplier", dv.guildHallClerkSpeedMultiplier, 1, 5);
		dv.guildHallClerkWageMultiplier = clamp("development.guildHallClerkWageMultiplier", dv.guildHallClerkWageMultiplier, 0, 1);
		dv.chapelReputationDecayMultiplier = clamp("development.chapelReputationDecayMultiplier", dv.chapelReputationDecayMultiplier, 0, 1);
		dv.townHallMaterialMultiplier = clamp("development.townHallMaterialMultiplier", dv.townHallMaterialMultiplier, 0.1, 1);
		dv.workshopVillagerPriceMultiplier = clamp("development.workshopVillagerPriceMultiplier", dv.workshopVillagerPriceMultiplier, 0.1, 1);
		// N-11 (v0.86): levels 2 and 3
		dv.upgradeCostMultipliers = doubleList("development.upgradeCostMultipliers", dv.upgradeCostMultipliers, 2, 0.1, 20, List.of(1.0, 1.5));
		dv.upgradeEffectSteps = doubleList("development.upgradeEffectSteps", dv.upgradeEffectSteps, 2, 1, 5, List.of(1.5, 2.0));
		dv.upgradePerkBonus = clamp("development.upgradePerkBonus", dv.upgradePerkBonus, 0, 1);
		dv.lookMaxSize = clamp("development.lookMaxSize", dv.lookMaxSize, 5, 96);
		dv.reputationPerPoint = clamp("development.reputationPerPoint", dv.reputationPerPoint, 0, 10);
		dv.materialCountMultiplier = clamp("development.materialCountMultiplier", dv.materialCountMultiplier, 0.1, 100);

		c.consumables.add = itemIds("consumables.add", c.consumables.add);
		c.consumables.remove = itemIds("consumables.remove", c.consumables.remove);
		c.goods = goodsOverrides(c.goods);
		return c;
	}

	private static double clamp(String key, double value, double min, double max) {
		if (Double.isNaN(value) || value < min || value > max) {
			double fixed = Double.isNaN(value) ? min : Math.clamp(value, min, max);
			TradeExpansionConfig.warn("{} = {} is out of range [{}, {}], using {}", key, value, min, max, fixed);
			return fixed;
		}
		return value;
	}

	private static long clamp(String key, long value, long min, long max) {
		if (value < min || value > max) {
			long fixed = Math.clamp(value, min, max);
			TradeExpansionConfig.warn("{} = {} is out of range [{}, {}], using {}", key, value, min, max, fixed);
			return fixed;
		}
		return value;
	}

	private static int clamp(String key, int value, int min, int max) {
		return (int) clamp(key, (long) value, min, max);
	}

	/** Fixed-size double list, each element clamped; wrong size → defaults. */
	/** D-2: goods ids normalized ("dandelion" → "ak_trade_expansion:dandelion"), values clamped to the goods JSON ranges, empty entries dropped. */
	private static java.util.Map<String, GoodsOverride> goodsOverrides(java.util.Map<String, GoodsOverride> values) {
		java.util.TreeMap<String, GoodsOverride> result = new java.util.TreeMap<>();
		values.forEach((key, value) -> {
			String raw = key == null ? "" : key.trim();
			net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(raw.contains(":") ? raw : "ak_trade_expansion:" + raw);
			if (id == null) {
				TradeExpansionConfig.warn("goods: '{}' is not a goods id, ignored", key);
				return;
			}
			// v0.27: "item" of a config-added good, normalized like the consumables lists.
			GoodsOverride clamped = value.clamped().withItem(value.item().map(String::trim).map(s -> s.contains(":") ? s : "minecraft:" + s)
					.filter(s -> net.minecraft.resources.Identifier.tryParse(s) != null));
			if (!value.clamped().equals(value)) TradeExpansionConfig.warn("goods.{}: values out of range were corrected", id);
			if (!clamped.isEmpty()) result.put(id.toString(), clamped);
		});
		return result;
	}

	/** Normalizes item ids ("carrot" → "minecraft:carrot"), dropping malformed and duplicate entries. Unknown items are kept (other mods may load later). */
	/** Goods ids normalized ("leather" → "ak_trade_expansion:leather"), each once. */
	private static List<String> goodsIds(String key, List<String> values) {
		return itemIds(key, values.stream().map(v -> v == null || v.contains(":") ? v : "ak_trade_expansion:" + v.trim()).toList());
	}

	private static List<String> itemIds(String key, List<String> values) {
		java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
		for (String value : values) {
			net.minecraft.resources.Identifier id = value == null ? null : net.minecraft.resources.Identifier.tryParse(value.trim());
			if (id == null) TradeExpansionConfig.warn("{}: '{}' is not an id, ignored", key, value);
			else ids.add(id.toString());
		}
		return new java.util.ArrayList<>(ids);
	}

	private static List<Double> doubleList(String key, List<Double> values, int size, double min, double max, List<Double> defaults) {
		if (values == null || values.size() != size) {
			TradeExpansionConfig.warn("{} needs {} values, using {}", key, size, defaults);
			return new ArrayList<>(defaults);
		}
		List<Double> fixed = new ArrayList<>(size);
		for (int i = 0; i < size; i++) fixed.add(clamp(key + "[" + i + "]", values.get(i), min, max));
		return fixed;
	}

	/** N-3: 0..4 ascending counts of completed facilities, each 1..4 (there are four facilities). */
	private static List<Integer> bonusThresholds(List<Integer> values) {
		String key = "development.levelBonusThresholds";
		if (values == null || values.size() > 4) {
			TradeExpansionConfig.warn("{} takes at most 4 values, using [2, 4]", key);
			return new ArrayList<>(List.of(2, 4));
		}
		List<Integer> fixed = new ArrayList<>(values.size());
		int previous = 1;
		for (int i = 0; i < values.size(); i++) {
			int v = clamp(key + "[" + i + "]", values.get(i), 1, 4);
			if (v < previous) {
				TradeExpansionConfig.warn("{} must be ascending, {} raised to {}", key, v, previous);
				v = previous;
			}
			fixed.add(v);
			previous = v;
		}
		return fixed;
	}

	/** Fixed-size int list; each element clamped; optionally forced ascending. Wrong size → defaults. */
	private static List<Integer> intList(String key, List<Integer> values, int size, int min, int max, boolean ascending, List<Integer> defaults) {
		if (values == null || values.size() != size) {
			TradeExpansionConfig.warn("{} needs {} values, using {}", key, size, defaults);
			return new ArrayList<>(defaults);
		}
		List<Integer> fixed = new ArrayList<>(size);
		int previous = Integer.MIN_VALUE;
		for (int i = 0; i < size; i++) {
			int v = clamp(key + "[" + i + "]", values.get(i), min, max);
			if (ascending && v < previous) {
				TradeExpansionConfig.warn("{} must be ascending, {} raised to {}", key, v, previous);
				v = previous;
			}
			fixed.add(v);
			previous = v;
		}
		return fixed;
	}
}
