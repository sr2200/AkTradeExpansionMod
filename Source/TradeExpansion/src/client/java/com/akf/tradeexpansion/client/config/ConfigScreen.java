package com.akf.tradeexpansion.client.config;

import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.ServerConfig;
import com.akf.tradeexpansion.config.SettingGuide;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import dev.isxander.yacl3.api.ButtonOption;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.OptionGroup;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.DoubleFieldControllerBuilder;
import dev.isxander.yacl3.api.controller.EnumControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerFieldControllerBuilder;
import dev.isxander.yacl3.api.controller.LongFieldControllerBuilder;
import dev.isxander.yacl3.api.controller.StringControllerBuilder;
import dev.isxander.yacl3.api.controller.TickBoxControllerBuilder;
import dev.isxander.yacl3.gui.YACLScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * YACL settings screen opened from Mod Menu (design G, Q35). It opens with the settings most
 * players change ({@link SettingGuide}); a button on each tab shows them all. Edits a copy of {@code config/ak_trade_expansion.json};
 * while connected to a remote server only the client settings can be changed.
 */
public final class ConfigScreen {
	private static final String KEY = "config.ak_trade_expansion.";

	private final TradeExpansionConfig edit;
	/** Connected to a server we do not host: server-side options are read-only. */
	private final boolean serverLocked;

	/** Every setting under headings, not only {@link SettingGuide#BASIC}. */
	private final boolean all;

	private ConfigScreen(boolean all) {
		this.all = all;
		this.edit = ConfigManager.read(ConfigManager.path());
		Minecraft mc = Minecraft.getInstance();
		this.serverLocked = mc.level != null && mc.getSingleplayerServer() == null;
	}

	public static Screen create(Screen parent) {
		return new ConfigScreen(false).build(parent).generateScreen(parent);
	}

	private YetAnotherConfigLib build(Screen parent) {
		TradeExpansionConfig d = TradeExpansionConfig.defaults();
		TradeExpansionConfig.Currency cur = edit.currency;
		TradeExpansionConfig.Price price = edit.price;
		TradeExpansionConfig.Recovery rec = edit.recovery;
		TradeExpansionConfig.Distance dist = edit.distance;
		TradeExpansionConfig.Market market = edit.market;
		TradeExpansionConfig.Trade trade = edit.trade;

		Tab currency = category("currency");
		currency.option(intField("currency.emeraldCoinsPerBlock", d.currency.emeraldCoinsPerBlock, () -> cur.emeraldCoinsPerBlock, v -> cur.emeraldCoinsPerBlock = v, 0, 64))
				.option(bool("currency.sneakUseExchange", d.currency.sneakUseExchange, () -> cur.sneakUseExchange, v -> cur.sneakUseExchange = v))
				.option(bool("currency.allowMinting", d.currency.allowMinting, () -> cur.allowMinting, v -> cur.allowMinting = v))
				.option(bool("currency.allowIronMinting", d.currency.allowIronMinting, () -> cur.allowIronMinting, v -> cur.allowIronMinting = v))
				.option(bool("currency.changeOwnerOnly", d.currency.changeOwnerOnly, () -> cur.changeOwnerOnly, v -> cur.changeOwnerOnly = v))
				.option(bool("currency.emeraldCoinFixedPrice", d.currency.emeraldCoinFixedPrice, () -> cur.emeraldCoinFixedPrice, v -> cur.emeraldCoinFixedPrice = v))
				.option(doubleField("currency.exchangeFee", d.currency.exchangeFee, () -> cur.exchangeFee, v -> cur.exchangeFee = v, 0, 0.5))
				.option(longField("currency.startingMoney", d.currency.startingMoney, () -> cur.startingMoney, v -> cur.startingMoney = v, 0, 1_000_000_000L))
				.option(bool("currency.mobDropCoins", d.currency.mobDropCoins, () -> cur.mobDropCoins, v -> cur.mobDropCoins = v));

		Tab priceCat = category("price")
				.option(doubleField("price.defaultSpread", d.price.defaultSpread, () -> price.defaultSpread, v -> price.defaultSpread = v, 0.05, 0.9))
				.option(doubleField("price.defaultElasticity", d.price.defaultElasticity, () -> price.defaultElasticity, v -> price.defaultElasticity = v, 3, 10000))
				.option(doubleField("price.minMultiplier", d.price.minMultiplier, () -> price.minMultiplier, v -> price.minMultiplier = v, 0.01, 1))
				.option(doubleField("price.maxMultiplier", d.price.maxMultiplier, () -> price.maxMultiplier, v -> price.maxMultiplier = v, 1, 100))
				.option(doubleField("price.jitter", d.price.jitter, () -> price.jitter, v -> price.jitter = v, 0, 0.5))
				.option(doubleField("price.defaultMaxStockMultiplier", d.price.defaultMaxStockMultiplier, () -> price.defaultMaxStockMultiplier, v -> price.defaultMaxStockMultiplier = v, 1, 10))
				.option(doubleField("price.globalMultiplier", d.price.globalMultiplier, () -> price.globalMultiplier, v -> price.globalMultiplier = v, 0.01, 100));

		Tab recovery = category("recovery")
				.option(doubleField("recovery.halfLifeDays", d.recovery.halfLifeDays, () -> rec.halfLifeDays, v -> rec.halfLifeDays = v, 0.05, 100))
				.option(doubleField("recovery.restockMultiplier", d.recovery.restockMultiplier, () -> rec.restockMultiplier, v -> rec.restockMultiplier = v, 0, 100))
				.option(doubleField("recovery.consumableMultiplier", d.recovery.consumableMultiplier, () -> rec.consumableMultiplier, v -> rec.consumableMultiplier = v, 0, 10))
				.option(doubleField("recovery.consumableHalfLifeDays", d.recovery.consumableHalfLifeDays, () -> rec.consumableHalfLifeDays, v -> rec.consumableHalfLifeDays = v, 0.05, 100))
				.option(server(Option.<TradeExpansionConfig.RecoveryClock>createBuilder()
						.name(Component.translatable(KEY + "recovery.clock"))
						.description(description("recovery.clock"))
						.binding(d.recovery.clock, () -> rec.clock, v -> rec.clock = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(TradeExpansionConfig.RecoveryClock.class))));

		// v0.27: goods added by the config file and the consumables lists (B-3) are picked from icons on their own screen.
		Tab goods = category("goods")
				.option(ButtonOption.createBuilder()
						.name(Component.translatable(KEY + "goods_manager.open"))
						.text(Component.translatable(KEY + "goods_manager.open.button"))
						.description(description("goods_manager.open"))
						.action((screen, option) -> Minecraft.getInstance().gui.setScreen(new GoodsManagerScreen(screen, edit, this::saveGoodsLists)))
						// The icons need the items' data, loaded only with a world: not on the title screen.
						.available(!serverLocked && Minecraft.getInstance().level != null)
						.build());

		Tab distance = category("distance")
				.option(doubleField("distance.mergeRadius", d.distance.mergeRadius, () -> dist.mergeRadius, v -> dist.mergeRadius = v, 8, 512))
				.option(doubleField("distance.nearRadius", d.distance.nearRadius, () -> dist.nearRadius, v -> dist.nearRadius = v, 8, 100000))
				.option(doubleField("distance.farRadius", d.distance.farRadius, () -> dist.farRadius, v -> dist.farRadius = v, 9, 100000))
				.option(doubleField("distance.falloffExponent", d.distance.falloffExponent, () -> dist.falloffExponent, v -> dist.falloffExponent = v, 0.5, 5))
				.option(doubleField("distance.minNewMarketDistance", d.distance.minNewMarketDistance, () -> dist.minNewMarketDistance, v -> dist.minNewMarketDistance = v, 0, 10000))
				.option(bool("distance.linkNetherToOverworld", d.distance.linkNetherToOverworld, () -> dist.linkNetherToOverworld, v -> dist.linkNetherToOverworld = v))
				// C-5: trade routes (signposts)
				.option(bool("route.enabled", d.route.enabled, () -> edit.route.enabled, v -> edit.route.enabled = v))
				.option(intField("route.signpostSpacing", d.route.signpostSpacing, () -> edit.route.signpostSpacing, v -> edit.route.signpostSpacing = v, 16, 256))
				.option(doubleField("route.roadWeight", d.route.roadWeight, () -> edit.route.roadWeight, v -> edit.route.roadWeight = v, 0, 1))
				.option(intField("route.maxRoutesPerMarket", d.route.maxRoutesPerMarket, () -> edit.route.maxRoutesPerMarket, v -> edit.route.maxRoutesPerMarket = v, 0, 16))
				.option(intField("route.signpostHintRange", d.route.signpostHintRange, () -> edit.route.signpostHintRange, v -> edit.route.signpostHintRange = v, 0, 1024))
				// C-6: railways
				.option(doubleField("route.railWeight", d.route.railWeight, () -> edit.route.railWeight, v -> edit.route.railWeight = v, 0, 1))
				.option(intField("route.railFadeDays", d.route.railFadeDays, () -> edit.route.railFadeDays, v -> edit.route.railFadeDays = v, 0, 365))
				.option(intField("route.railExpireDays", d.route.railExpireDays, () -> edit.route.railExpireDays, v -> edit.route.railExpireDays = v, 1, 365))
				.option(doubleField("route.railMinSpeed", d.route.railMinSpeed, () -> edit.route.railMinSpeed, v -> edit.route.railMinSpeed = v, 0, 8))
				// C-9: railways laid by a station
				.option(bool("route.railBuilder", d.route.railBuilder, () -> edit.route.railBuilder, v -> edit.route.railBuilder = v))
				.option(intField("route.railBuildSpeed", d.route.railBuildSpeed, () -> edit.route.railBuildSpeed, v -> edit.route.railBuildSpeed = v, 1, 20))
				.option(intField("route.railBuildMaxDistance", d.route.railBuildMaxDistance, () -> edit.route.railBuildMaxDistance, v -> edit.route.railBuildMaxDistance = v, 100, 20000))
				// C-7: waybills, C-8: the coach
				.option(bool("freight.waybill", d.freight.waybill, () -> edit.freight.waybill, v -> edit.freight.waybill = v))
				.option(doubleField("freight.sellFee", d.freight.sellFee, () -> edit.freight.sellFee, v -> edit.freight.sellFee = v, 0, 0.5))
				.option(bool("freight.coach", d.freight.coach, () -> edit.freight.coach, v -> edit.freight.coach = v))
				.option(longField("freight.coachBaseFare", d.freight.coachBaseFare, () -> edit.freight.coachBaseFare, v -> edit.freight.coachBaseFare = v, 0, 1_000_000L))
				.option(doubleField("freight.coachFarePer100Blocks", d.freight.coachFarePer100Blocks, () -> edit.freight.coachFarePer100Blocks, v -> edit.freight.coachFarePer100Blocks = v, 0, 10_000))
				.option(doubleField("freight.coachRailMultiplier", d.freight.coachRailMultiplier, () -> edit.freight.coachRailMultiplier, v -> edit.freight.coachRailMultiplier = v, 0, 1))
				.option(doubleField("freight.coachCargoRate", d.freight.coachCargoRate, () -> edit.freight.coachCargoRate, v -> edit.freight.coachCargoRate = v, 0, 1))
				.option(intField("freight.coachCooldownSeconds", d.freight.coachCooldownSeconds, () -> edit.freight.coachCooldownSeconds, v -> edit.freight.coachCooldownSeconds = v, 0, 3600));

		Tab marketCat = category("market")
				.option(intField("market.minGoods", d.market.minGoods, () -> market.minGoods, v -> market.minGoods = v, 1, 100))
				.option(intField("market.maxGoods", d.market.maxGoods, () -> market.maxGoods, v -> market.maxGoods = v, 1, 100));
		thresholds(marketCat, "market.levelThresholds.", d.market.levelThresholds, market.levelThresholds);
		thresholds(marketCat, "market.villagerThresholds.", d.market.villagerThresholds, market.villagerThresholds);
		marketCat.option(bool("market.levelUsesVillagers", d.market.levelUsesVillagers, () -> market.levelUsesVillagers, v -> market.levelUsesVillagers = v));
		marketCat.option(server(Option.<TradeExpansionConfig.RenamePermission>createBuilder()
				.name(Component.translatable(KEY + "market.renamePermission"))
				.description(description("market.renamePermission"))
				.binding(d.market.renamePermission, () -> market.renamePermission, v -> market.renamePermission = v)
				.controller(o -> EnumControllerBuilder.create(o).enumClass(TradeExpansionConfig.RenamePermission.class)
						.formatValue(v -> Component.translatable(KEY + "market.renamePermission." + v.getSerializedName().toLowerCase(Locale.ROOT))))));
		marketCat.option(server(Option.<TradeExpansionConfig.NewMarketRequires>createBuilder()
				.name(Component.translatable(KEY + "market.newMarketRequires"))
				.description(description("market.newMarketRequires"))
				.binding(d.market.newMarketRequires, () -> market.newMarketRequires, v -> market.newMarketRequires = v)
				.controller(o -> EnumControllerBuilder.create(o).enumClass(TradeExpansionConfig.NewMarketRequires.class)
						.formatValue(v -> Component.translatable(KEY + "market.newMarketRequires." + v.getSerializedName().toLowerCase(Locale.ROOT))))))
				.option(intField("market.newMarketMinBeds", d.market.newMarketMinBeds, () -> market.newMarketMinBeds, v -> market.newMarketMinBeds = v, 0, 1000))
				.option(intField("market.newMarketMinVillagers", d.market.newMarketMinVillagers, () -> market.newMarketMinVillagers, v -> market.newMarketMinVillagers = v, 0, 1000))
				.option(intField("market.newMarketEnoughBeds", d.market.newMarketEnoughBeds, () -> market.newMarketEnoughBeds, v -> market.newMarketEnoughBeds = v, 0, 1000));
		marketCat.option(intField("market.levelRadius", d.market.levelRadius, () -> market.levelRadius, v -> market.levelRadius = v, 16, 256))
				.option(doubleField("market.levelCheckIntervalDays", d.market.levelCheckIntervalDays, () -> market.levelCheckIntervalDays, v -> market.levelCheckIntervalDays = v, 0, 100))
				.option(bool("market.shrinkOnLevelDown", d.market.shrinkOnLevelDown, () -> market.shrinkOnLevelDown, v -> market.shrinkOnLevelDown = v));
		// D-5: today's specials per level, price and stock.
		for (int i = 0; i < 5; i++) {
			int index = i;
			marketCat.option(intField("market.specialGoods." + i, d.market.specialGoods.get(i), () -> market.specialGoods.get(index), v -> market.specialGoods.set(index, v), 0, 10));
		}
		marketCat.option(doubleField("market.specialPriceMultiplier", d.market.specialPriceMultiplier, () -> market.specialPriceMultiplier, v -> market.specialPriceMultiplier = v, 0.5, 5))
				.option(doubleField("market.specialStockRatio", d.market.specialStockRatio, () -> market.specialStockRatio, v -> market.specialStockRatio = v, 0.01, 1))
				.option(bool("market.specialUseGrade", d.market.specialUseGrade, () -> market.specialUseGrade, v -> market.specialUseGrade = v))
				.option(doubleField("market.specialPriceExponent", d.market.specialPriceExponent, () -> market.specialPriceExponent, v -> market.specialPriceExponent = v, 0, 2));

		Tab wallet = category("wallet")
				.option(longField("wallet.capacity", d.wallet.capacity, () -> edit.wallet.capacity, v -> edit.wallet.capacity = v, 1000, 1_000_000_000L))
				.option(bool("wallet.autoCollect", d.wallet.autoCollect, () -> edit.wallet.autoCollect, v -> edit.wallet.autoCollect = v));

		// T (v0.81): the merchant's notebook and the morning report
		Tab notebook = category("notebook")
				.option(bool("notebook.dailyReport", d.notebook.dailyReport, () -> edit.notebook.dailyReport, v -> edit.notebook.dailyReport = v))
				.option(intField("notebook.keepDays", d.notebook.keepDays, () -> edit.notebook.keepDays, v -> edit.notebook.keepDays = v, 1, 30))
				.option(intField("notebook.priceNotes", d.notebook.priceNotes, () -> edit.notebook.priceNotes, v -> edit.notebook.priceNotes = v, 0, 64))
				// W: the merchant's rank and the regional specialties
				.option(bool("merchant.ranks", d.merchant.ranks, () -> edit.merchant.ranks, v -> edit.merchant.ranks = v))
				.option(doubleField("merchant.rankRequirementMultiplier", d.merchant.rankRequirementMultiplier, () -> edit.merchant.rankRequirementMultiplier, v -> edit.merchant.rankRequirementMultiplier = v, 0.01, 100))
				.option(doubleField("merchant.cargoRewardBonus", d.merchant.cargoRewardBonus, () -> edit.merchant.cargoRewardBonus, v -> edit.merchant.cargoRewardBonus = v, 0, 10))
				.option(intField("merchant.extraStaff", d.merchant.extraStaff, () -> edit.merchant.extraStaff, v -> edit.merchant.extraStaff = v, 0, 50))
				.option(doubleField("merchant.requestRewardBonus", d.merchant.requestRewardBonus, () -> edit.merchant.requestRewardBonus, v -> edit.merchant.requestRewardBonus = v, 0, 10))
				.option(doubleField("merchant.interestCapMultiplier", d.merchant.interestCapMultiplier, () -> edit.merchant.interestCapMultiplier, v -> edit.merchant.interestCapMultiplier = v, 1, 100))
				.option(doubleField("merchant.specialtyBonusPer1000", d.merchant.specialtyBonusPer1000, () -> edit.merchant.specialtyBonusPer1000, v -> edit.merchant.specialtyBonusPer1000 = v, 0, 10))
				.option(doubleField("merchant.specialtyMaxMultiplier", d.merchant.specialtyMaxMultiplier, () -> edit.merchant.specialtyMaxMultiplier, v -> edit.merchant.specialtyMaxMultiplier = v, 1, 10))
				.option(doubleField("merchant.specialtyOtherDimensionMultiplier", d.merchant.specialtyOtherDimensionMultiplier, () -> edit.merchant.specialtyOtherDimensionMultiplier, v -> edit.merchant.specialtyOtherDimensionMultiplier = v, 1, 10));

		Tab bank = category("bank")
				.option(intField("bank.minMarketLevel", d.bank.minMarketLevel, () -> edit.bank.minMarketLevel, v -> edit.bank.minMarketLevel = v, 1, 5))
				.option(longField("bank.cardFee", d.bank.cardFee, () -> edit.bank.cardFee, v -> edit.bank.cardFee = v, 0, 1_000_000L))
				.option(doubleField("bank.cardTransactionFee", d.bank.cardTransactionFee, () -> edit.bank.cardTransactionFee, v -> edit.bank.cardTransactionFee = v, 0, 0.1))
				.option(doubleField("bank.interestRatePerDay", d.bank.interestRatePerDay, () -> edit.bank.interestRatePerDay, v -> edit.bank.interestRatePerDay = v, 0, 0.01))
				.option(longField("bank.interestMaxBalance", d.bank.interestMaxBalance, () -> edit.bank.interestMaxBalance, v -> edit.bank.interestMaxBalance = v, 0, 1_000_000_000_000L))
				.option(longField("bank.ancientCoinPrice", d.bank.ancientCoinPrice, () -> edit.bank.ancientCoinPrice, v -> edit.bank.ancientCoinPrice = v, 0, 1_000_000L))
				// X: the lottery
				.option(bool("lottery.enabled", d.lottery.enabled, () -> edit.lottery.enabled, v -> edit.lottery.enabled = v))
				.option(longField("lottery.ticketPrice", d.lottery.ticketPrice, () -> edit.lottery.ticketPrice, v -> edit.lottery.ticketPrice = v, 1, 1_000_000L))
				.option(longField("lottery.scratchPrice", d.lottery.scratchPrice, () -> edit.lottery.scratchPrice, v -> edit.lottery.scratchPrice = v, 1, 1_000_000L))
				.option(doubleField("lottery.payoutRate", d.lottery.payoutRate, () -> edit.lottery.payoutRate, v -> edit.lottery.payoutRate = v, 0.05, 1))
				.option(intField("lottery.drawIntervalDays", d.lottery.drawIntervalDays, () -> edit.lottery.drawIntervalDays, v -> edit.lottery.drawIntervalDays = v, 1, 100))
				.option(longField("lottery.jackpotSeed", d.lottery.jackpotSeed, () -> edit.lottery.jackpotSeed, v -> edit.lottery.jackpotSeed = v, 0, 100_000_000L))
				// Y: guild shares
				.option(bool("stocks.enabled", d.stocks.enabled, () -> edit.stocks.enabled, v -> edit.stocks.enabled = v))
				.option(longField("stocks.initialPrice", d.stocks.initialPrice, () -> edit.stocks.initialPrice, v -> edit.stocks.initialPrice = v, 1, 1_000_000L))
				.option(doubleField("stocks.tradeFee", d.stocks.tradeFee, () -> edit.stocks.tradeFee, v -> edit.stocks.tradeFee = v, 0, 0.5))
				.option(intField("stocks.maxSharesPerGuild", d.stocks.maxSharesPerGuild, () -> edit.stocks.maxSharesPerGuild, v -> edit.stocks.maxSharesPerGuild = v, 1, 100_000))
				.option(doubleField("stocks.campaignSensitivity", d.stocks.campaignSensitivity, () -> edit.stocks.campaignSensitivity, v -> edit.stocks.campaignSensitivity = v, 0, 10))
				.option(doubleField("stocks.maxCampaignMove", d.stocks.maxCampaignMove, () -> edit.stocks.maxCampaignMove, v -> edit.stocks.maxCampaignMove = v, 0, 2))
				.option(doubleField("stocks.dailyVolatility", d.stocks.dailyVolatility, () -> edit.stocks.dailyVolatility, v -> edit.stocks.dailyVolatility = v, 0, 0.5))
				.option(doubleField("stocks.eventSensitivity", d.stocks.eventSensitivity, () -> edit.stocks.eventSensitivity, v -> edit.stocks.eventSensitivity = v, 0, 10))
				.option(doubleField("stocks.volumeSensitivity", d.stocks.volumeSensitivity, () -> edit.stocks.volumeSensitivity, v -> edit.stocks.volumeSensitivity = v, 0, 1))
				.option(doubleField("stocks.dividendRate", d.stocks.dividendRate, () -> edit.stocks.dividendRate, v -> edit.stocks.dividendRate = v, 0, 0.5))
				.option(intField("stocks.dividendDays", d.stocks.dividendDays, () -> edit.stocks.dividendDays, v -> edit.stocks.dividendDays = v, 1, 100));

		Tab tradeCat = category("trade")
				.option(doubleField("trade.maxDistance", d.trade.maxDistance, () -> trade.maxDistance, v -> trade.maxDistance = v, 2, 32))
				.option(intField("trade.maxPerTransaction", d.trade.maxPerTransaction, () -> trade.maxPerTransaction, v -> trade.maxPerTransaction = v, 1, 2304))
				.option(doubleField("trade.priceTolerance", d.trade.priceTolerance, () -> trade.priceTolerance, v -> trade.priceTolerance = v, 0, 0.2))
				.option(bool("trade.allowCreative", d.trade.allowCreative, () -> trade.allowCreative, v -> trade.allowCreative = v))
				.option(bool("trade.showPlacementHint", d.trade.showPlacementHint, () -> trade.showPlacementHint, v -> trade.showPlacementHint = v))
				.option(bool("trade.allowShiftAll", d.trade.allowShiftAll, () -> trade.allowShiftAll, v -> trade.allowShiftAll = v))
				.option(bool("trade.acceptDamaged", d.trade.acceptDamaged, () -> trade.acceptDamaged, v -> trade.acceptDamaged = v))
				// AA: player shops
				.option(bool("shop.enabled", d.shop.enabled, () -> edit.shop.enabled, v -> edit.shop.enabled = v))
				.option(doubleField("shop.dailyBudget", d.shop.dailyBudget, () -> edit.shop.dailyBudget, v -> edit.shop.dailyBudget = v, 0, 1_000_000))
				.option(doubleField("shop.feeRate", d.shop.feeRate, () -> edit.shop.feeRate, v -> edit.shop.feeRate = v, 0, 0.9))
				.option(doubleField("shop.maxPriceRatio", d.shop.maxPriceRatio, () -> edit.shop.maxPriceRatio, v -> edit.shop.maxPriceRatio = v, 1.05, 10));
		// B-5: bulk discount steps (as many as the file has; add or remove steps in the file).
		for (int i = 0; i < trade.bulkDiscounts.size(); i++) {
			int index = i;
			TradeExpansionConfig.BulkTier def = index < d.trade.bulkDiscounts.size() ? d.trade.bulkDiscounts.get(index) : trade.bulkDiscounts.get(index);
			tradeCat.option(intField("trade.bulkDiscounts.minQuantity", def.minQuantity(), () -> trade.bulkDiscounts.get(index).minQuantity(),
							v -> trade.bulkDiscounts.set(index, new TradeExpansionConfig.BulkTier(v, trade.bulkDiscounts.get(index).rate())), 2, 2304))
					.option(doubleField("trade.bulkDiscounts.rate", def.rate(), () -> trade.bulkDiscounts.get(index).rate(),
							v -> trade.bulkDiscounts.set(index, new TradeExpansionConfig.BulkTier(trade.bulkDiscounts.get(index).minQuantity(), v)), 0, 0.5));
		}

		Tab other = category("other")
				.option(bool("log.trades", d.log.trades, () -> edit.log.trades, v -> edit.log.trades = v))
				.option(intField("command.permissionLevel", d.command.permissionLevel, () -> edit.command.permissionLevel, v -> edit.command.permissionLevel = v, 0, 4))
				.option(bool("worldgen.spawnStallsInVillages", d.worldgen.spawnStallsInVillages, () -> edit.worldgen.spawnStallsInVillages, v -> edit.worldgen.spawnStallsInVillages = v))
				.option(bool("worldgen.protectNaturalStalls", d.worldgen.protectNaturalStalls, () -> edit.worldgen.protectNaturalStalls, v -> edit.worldgen.protectNaturalStalls = v))
				.option(bool("worldgen.spawnTraderNpc", d.worldgen.spawnTraderNpc, () -> edit.worldgen.spawnTraderNpc, v -> edit.worldgen.spawnTraderNpc = v))
				.option(bool("vanilla.disableVillagerTrades", d.vanilla.disableVillagerTrades, () -> edit.vanilla.disableVillagerTrades, v -> edit.vanilla.disableVillagerTrades = v));

		TradeExpansionConfig.Quest quest = edit.quest;
		TradeExpansionConfig.Demand demand = edit.demand;
		Tab village = category("village")
				.option(intField("board.radius", d.board.radius, () -> edit.board.radius, v -> edit.board.radius = v, 64, 4096))
				.option(intField("board.maxMarkets", d.board.maxMarkets, () -> edit.board.maxMarkets, v -> edit.board.maxMarkets = v, 1, 100))
				.option(doubleField("board.dealThreshold", d.board.dealThreshold, () -> edit.board.dealThreshold, v -> edit.board.dealThreshold = v, 0.01, 1))
				.option(intField("quest.maxPerMarket", d.quest.maxPerMarket, () -> quest.maxPerMarket, v -> quest.maxPerMarket = v, 0, 10))
				.option(doubleField("quest.refreshDays", d.quest.refreshDays, () -> quest.refreshDays, v -> quest.refreshDays = v, 0.1, 30))
				.option(doubleField("quest.durationDays", d.quest.durationDays, () -> quest.durationDays, v -> quest.durationDays = v, 0.5, 30));
		for (int i = 0; i < 3; i++) {
			int index = i;
			village.option(doubleField("quest.rewardMultipliers." + i, d.quest.rewardMultipliers.get(i),
					() -> quest.rewardMultipliers.get(index), v -> quest.rewardMultipliers.set(index, v), 0.1, 10));
		}
		for (int i = 0; i < 2; i++) {
			int index = i;
			village.option(intField("quest.difficultyThresholds." + i, d.quest.difficultyThresholds.get(i),
					() -> quest.difficultyThresholds.get(index), v -> quest.difficultyThresholds.set(index, v), 0, 1_000_000_000));
		}
		// J-2 (v0.35): transport requests
		village.option(intField("quest.transportPerMarket", d.quest.transportPerMarket, () -> quest.transportPerMarket, v -> quest.transportPerMarket = v, 0, 5))
				.option(doubleField("quest.transportMinDistance", d.quest.transportMinDistance, () -> quest.transportMinDistance, v -> quest.transportMinDistance = v, 0, 100_000))
				.option(doubleField("quest.transportMaxDistance", d.quest.transportMaxDistance, () -> quest.transportMaxDistance, v -> quest.transportMaxDistance = v, 0, 100_000))
				.option(doubleField("quest.transportBaseMultiplier", d.quest.transportBaseMultiplier, () -> quest.transportBaseMultiplier, v -> quest.transportBaseMultiplier = v, 0, 10))
				.option(doubleField("quest.transportPerThousandBlocks", d.quest.transportPerThousandBlocks, () -> quest.transportPerThousandBlocks, v -> quest.transportPerThousandBlocks = v, 0, 10))
				.option(doubleField("quest.transportMaxMultiplier", d.quest.transportMaxMultiplier, () -> quest.transportMaxMultiplier, v -> quest.transportMaxMultiplier = v, 0, 10))
				// AB-18 (v1.58): raiders go for the crates
				.option(intField("quest.transportAmbushes", d.quest.transportAmbushes, () -> quest.transportAmbushes, v -> quest.transportAmbushes = v, 0, 10))
				.option(intField("quest.transportAmbushRaiders", d.quest.transportAmbushRaiders, () -> quest.transportAmbushRaiders, v -> quest.transportAmbushRaiders = v, 1, 10))
				.option(doubleField("quest.transportAmbushReward", d.quest.transportAmbushReward, () -> quest.transportAmbushReward, v -> quest.transportAmbushReward = v, 0, 5));
		// AB (v1.35): adventures (the structure lists are edited in the file)
		TradeExpansionConfig.Adventure ad = edit.adventure, add = d.adventure;
		village.option(bool("adventure.requests", add.requests, () -> ad.requests, v -> ad.requests = v))
				.option(intField("adventure.requestsPerMarket", add.requestsPerMarket, () -> ad.requestsPerMarket, v -> ad.requestsPerMarket = v, 0, 10))
				.option(doubleField("adventure.requestChance", add.requestChance, () -> ad.requestChance, v -> ad.requestChance = v, 0, 1))
				.option(doubleField("adventure.bountyShare", add.bountyShare, () -> ad.bountyShare, v -> ad.bountyShare = v, 0, 1))
				.option(doubleField("adventure.durationDays", add.durationDays, () -> ad.durationDays, v -> ad.durationDays = v, 0.25, 100))
				.option(intField("adventure.searchesPerDay", add.searchesPerDay, () -> ad.searchesPerDay, v -> ad.searchesPerDay = v, 0, 1000))
				.option(intField("adventure.searchRadiusChunks", add.searchRadiusChunks, () -> ad.searchRadiusChunks, v -> ad.searchRadiusChunks = v, 4, 200))
				.option(doubleField("adventure.minDistance", add.minDistance, () -> ad.minDistance, v -> ad.minDistance = v, 0, 3000))
				.option(intField("adventure.maxDistance", add.maxDistance, () -> ad.maxDistance, v -> ad.maxDistance = v, 500, 30_000))
				.option(intField("adventure.bountyKills", add.bountyKills, () -> ad.bountyKills, v -> ad.bountyKills = v, 1, 100))
				.option(doubleField("adventure.bountyRadius", add.bountyRadius, () -> ad.bountyRadius, v -> ad.bountyRadius = v, 16, 512))
				.option(doubleField("adventure.exploreReward", add.exploreReward, () -> ad.exploreReward, v -> ad.exploreReward = v, 0, 1_000_000))
				.option(doubleField("adventure.bountyReward", add.bountyReward, () -> ad.bountyReward, v -> ad.bountyReward = v, 0, 1_000_000))
				.option(doubleField("adventure.rewardPerThousandBlocks", add.rewardPerThousandBlocks, () -> ad.rewardPerThousandBlocks, v -> ad.rewardPerThousandBlocks = v, 0, 10))
				.option(doubleField("adventure.rewardMaxMultiplier", add.rewardMaxMultiplier, () -> ad.rewardMaxMultiplier, v -> ad.rewardMaxMultiplier = v, 1, 20))
				.option(longField("adventure.raidReward", add.raidReward, () -> ad.raidReward, v -> ad.raidReward = v, 0, 1_000_000L))
				.option(doubleField("adventure.raidReputation", add.raidReputation, () -> ad.raidReputation, v -> ad.raidReputation = v, 0, 100_000))
				.option(doubleField("adventure.raidDevelopment", add.raidDevelopment, () -> ad.raidDevelopment, v -> ad.raidDevelopment = v, 0, 1_000_000))
				.option(bool("adventure.discovery", add.discovery, () -> ad.discovery, v -> ad.discovery = v))
				.option(doubleField("adventure.discoveryReward", add.discoveryReward, () -> ad.discoveryReward, v -> ad.discoveryReward = v, 0, 1_000_000))
				.option(doubleField("adventure.discoveryPerThousandBlocks", add.discoveryPerThousandBlocks, () -> ad.discoveryPerThousandBlocks, v -> ad.discoveryPerThousandBlocks = v, 0, 1_000_000))
				.option(doubleField("adventure.discoveryMaxReward", add.discoveryMaxReward, () -> ad.discoveryMaxReward, v -> ad.discoveryMaxReward = v, 0, 1_000_000))
				.option(doubleField("adventure.discoveryReputation", add.discoveryReputation, () -> ad.discoveryReputation, v -> ad.discoveryReputation = v, 0, 100_000))
				// AB-7 / AB-8 (v1.36)
				.option(bool("adventure.relief", add.relief, () -> ad.relief, v -> ad.relief = v))
				.option(intField("adventure.reliefDeaths", add.reliefDeaths, () -> ad.reliefDeaths, v -> ad.reliefDeaths = v, 1, 100))
				.option(intField("adventure.reliefGoods", add.reliefGoods, () -> ad.reliefGoods, v -> ad.reliefGoods = v, 1, 5))
				.option(doubleField("adventure.reliefValue", add.reliefValue, () -> ad.reliefValue, v -> ad.reliefValue = v, 10, 1_000_000))
				.option(doubleField("adventure.reliefDays", add.reliefDays, () -> ad.reliefDays, v -> ad.reliefDays = v, 0.25, 100))
				.option(doubleField("adventure.reliefCooldownDays", add.reliefCooldownDays, () -> ad.reliefCooldownDays, v -> ad.reliefCooldownDays = v, 0, 1000))
				.option(doubleField("adventure.reliefRewardRatio", add.reliefRewardRatio, () -> ad.reliefRewardRatio, v -> ad.reliefRewardRatio = v, 0, 10))
				.option(doubleField("adventure.reliefReputationMultiplier", add.reliefReputationMultiplier, () -> ad.reliefReputationMultiplier, v -> ad.reliefReputationMultiplier = v, 0, 100))
				.option(doubleField("adventure.reliefDevelopmentRatio", add.reliefDevelopmentRatio, () -> ad.reliefDevelopmentRatio, v -> ad.reliefDevelopmentRatio = v, 0, 100))
				.option(doubleField("adventure.reliefVigor", add.reliefVigor, () -> ad.reliefVigor, v -> ad.reliefVigor = v, 0, 100))
				.option(bool("adventure.rumors", add.rumors, () -> ad.rumors, v -> ad.rumors = v))
				.option(doubleField("adventure.rumorRadius", add.rumorRadius, () -> ad.rumorRadius, v -> ad.rumorRadius = v, 100, 100_000))
				.option(intField("adventure.rumorCount", add.rumorCount, () -> ad.rumorCount, v -> ad.rumorCount = v, 0, 5))
				.option(bool("adventure.collector", add.collector, () -> ad.collector, v -> ad.collector = v))
				.option(doubleField("adventure.collectorChance", add.collectorChance, () -> ad.collectorChance, v -> ad.collectorChance = v, 0, 1))
				.option(doubleField("adventure.collectorValue", add.collectorValue, () -> ad.collectorValue, v -> ad.collectorValue = v, 0.01, 100))
				.option(intField("adventure.collectorWeeklyItems", add.collectorWeeklyItems, () -> ad.collectorWeeklyItems, v -> ad.collectorWeeklyItems = v, 0, 5))
				.option(doubleField("adventure.collectorWeeklyMultiplier", add.collectorWeeklyMultiplier, () -> ad.collectorWeeklyMultiplier, v -> ad.collectorWeeklyMultiplier = v, 1, 10))
				.option(doubleField("adventure.ancientCoins", add.ancientCoins, () -> ad.ancientCoins, v -> ad.ancientCoins = v, 0, 10))
				.option(doubleField("adventure.antiques", add.antiques, () -> ad.antiques, v -> ad.antiques = v, 0, 10))
				.option(doubleField("adventure.relicShare", add.relicShare, () -> ad.relicShare, v -> ad.relicShare = v, 0, 1))
				.option(doubleField("adventure.relicReward", add.relicReward, () -> ad.relicReward, v -> ad.relicReward = v, 0, 1_000_000))
				.option(doubleField("adventure.exploreBonusShare", add.exploreBonusShare, () -> ad.exploreBonusShare, v -> ad.exploreBonusShare = v, 0, 10))
				.option(bool("adventure.mapShop", add.mapShop, () -> ad.mapShop, v -> ad.mapShop = v))
				.option(intField("adventure.mapOffers", add.mapOffers, () -> ad.mapOffers, v -> ad.mapOffers = v, 0, 5))
				.option(doubleField("adventure.mapPrice", add.mapPrice, () -> ad.mapPrice, v -> ad.mapPrice = v, 1, 1_000_000))
				.option(intField("adventure.mapSearchesPerDay", add.mapSearchesPerDay, () -> ad.mapSearchesPerDay, v -> ad.mapSearchesPerDay = v, 0, 1000))
				.option(bool("adventure.frontier", add.frontier, () -> ad.frontier, v -> ad.frontier = v))
				.option(intField("adventure.frontierRadius", add.frontierRadius, () -> ad.frontierRadius, v -> ad.frontierRadius = v, 16, 1024))
				.option(doubleField("adventure.frontierMultiplier", add.frontierMultiplier, () -> ad.frontierMultiplier, v -> ad.frontierMultiplier = v, 1, 10))
				.option(intField("adventure.frontierExtraGoods", add.frontierExtraGoods, () -> ad.frontierExtraGoods, v -> ad.frontierExtraGoods = v, 0, 10))
				.option(doubleField("adventure.museumDevelopment", add.museumDevelopment, () -> ad.museumDevelopment, v -> ad.museumDevelopment = v, 0, 100_000))
				.option(doubleField("adventure.museumReputation", add.museumReputation, () -> ad.museumReputation, v -> ad.museumReputation = v, 0, 1000))
				.option(doubleField("adventure.museumCollectionMultiplier", add.museumCollectionMultiplier, () -> ad.museumCollectionMultiplier, v -> ad.museumCollectionMultiplier = v, 1, 100))
				.option(doubleField("adventure.museumFamePerExhibit", add.museumFamePerExhibit, () -> ad.museumFamePerExhibit, v -> ad.museumFamePerExhibit = v, 0, 1))
				.option(doubleField("adventure.museumFameMax", add.museumFameMax, () -> ad.museumFameMax, v -> ad.museumFameMax = v, 0, 10))
				.option(bool("adventure.haul", add.haul, () -> ad.haul, v -> ad.haul = v))
				.option(intField("adventure.haulPortalRadius", add.haulPortalRadius, () -> ad.haulPortalRadius, v -> ad.haulPortalRadius = v, 0, 512))
				.option(doubleField("adventure.haulNetherMultiplier", add.haulNetherMultiplier, () -> ad.haulNetherMultiplier, v -> ad.haulNetherMultiplier = v, 1, 10))
				.option(doubleField("adventure.haulRelicMultiplier", add.haulRelicMultiplier, () -> ad.haulRelicMultiplier, v -> ad.haulRelicMultiplier = v, 1, 10))
				.option(doubleField("adventure.haulMobMultiplier", add.haulMobMultiplier, () -> ad.haulMobMultiplier, v -> ad.haulMobMultiplier = v, 1, 10))
				// AB-17 (v1.58): the escorts
				.option(bool("adventure.escort", add.escort, () -> ad.escort, v -> ad.escort = v))
				.option(doubleField("adventure.escortShare", add.escortShare, () -> ad.escortShare, v -> ad.escortShare = v, 0, 1))
				.option(doubleField("adventure.escortMinDistance", add.escortMinDistance, () -> ad.escortMinDistance, v -> ad.escortMinDistance = v, 0, 10_000))
				.option(doubleField("adventure.escortMaxDistance", add.escortMaxDistance, () -> ad.escortMaxDistance, v -> ad.escortMaxDistance = v, 0, 10_000))
				.option(doubleField("adventure.escortReward", add.escortReward, () -> ad.escortReward, v -> ad.escortReward = v, 0, 100_000))
				.option(intField("adventure.escortAmbushes", add.escortAmbushes, () -> ad.escortAmbushes, v -> ad.escortAmbushes = v, 0, 10))
				.option(intField("adventure.escortRaiders", add.escortRaiders, () -> ad.escortRaiders, v -> ad.escortRaiders = v, 1, 10))
				.option(doubleField("adventure.escortDiscount", add.escortDiscount, () -> ad.escortDiscount, v -> ad.escortDiscount = v, 0, 0.9))
				.option(doubleField("adventure.escortStayDays", add.escortStayDays, () -> ad.escortStayDays, v -> ad.escortStayDays = v, 0, 30))
				// AB-19 (v1.60): the provenance of finds
				.option(bool("adventure.provenance", add.provenance, () -> ad.provenance, v -> ad.provenance = v))
				.option(doubleField("adventure.provenancePerThousand", add.provenancePerThousand, () -> ad.provenancePerThousand, v -> ad.provenancePerThousand = v, 0, 10))
				.option(doubleField("adventure.provenanceMax", add.provenanceMax, () -> ad.provenanceMax, v -> ad.provenanceMax = v, 1, 10))
				// v1.63: relics found at the request's ruin
				.option(bool("adventure.relicProvenance", add.relicProvenance, () -> ad.relicProvenance, v -> ad.relicProvenance = v))
				.option(doubleField("adventure.relicProvenanceRadius", add.relicProvenanceRadius, () -> ad.relicProvenanceRadius, v -> ad.relicProvenanceRadius = v, 16, 10_000))
				// AB-20 (v1.62): surveyed maps
				.option(bool("adventure.surveyMaps", add.surveyMaps, () -> ad.surveyMaps, v -> ad.surveyMaps = v))
				.option(doubleField("adventure.surveyPricePerChunk", add.surveyPricePerChunk, () -> ad.surveyPricePerChunk, v -> ad.surveyPricePerChunk = v, 0, 1000))
				.option(doubleField("adventure.surveyMaxPerMap", add.surveyMaxPerMap, () -> ad.surveyMaxPerMap, v -> ad.surveyMaxPerMap = v, 0, 1_000_000))
				.option(doubleField("adventure.surveyDistancePerThousand", add.surveyDistancePerThousand, () -> ad.surveyDistancePerThousand, v -> ad.surveyDistancePerThousand = v, 0, 10))
				.option(doubleField("adventure.surveyDistanceMax", add.surveyDistanceMax, () -> ad.surveyDistanceMax, v -> ad.surveyDistanceMax = v, 1, 10))
				.option(doubleField("adventure.surveyNetherMultiplier", add.surveyNetherMultiplier, () -> ad.surveyNetherMultiplier, v -> ad.surveyNetherMultiplier = v, 0, 100))
				.option(doubleField("adventure.surveyEndMultiplier", add.surveyEndMultiplier, () -> ad.surveyEndMultiplier, v -> ad.surveyEndMultiplier = v, 0, 100))
				// AB-22 (v1.71): expeditions with AK Spare Earth
				.option(bool("adventure.expeditions", add.expeditions, () -> ad.expeditions, v -> ad.expeditions = v))
				.option(doubleField("adventure.expeditionShare", add.expeditionShare, () -> ad.expeditionShare, v -> ad.expeditionShare = v, 0, 1))
				.option(doubleField("adventure.expeditionReward", add.expeditionReward, () -> ad.expeditionReward, v -> ad.expeditionReward = v, 0, 1_000_000))
				.option(doubleField("adventure.expeditionDiscoveryReward", add.expeditionDiscoveryReward, () -> ad.expeditionDiscoveryReward, v -> ad.expeditionDiscoveryReward = v, 0, 1_000_000))
				.option(intField("adventure.expeditionPermitMinutes", add.expeditionPermitMinutes, () -> ad.expeditionPermitMinutes, v -> ad.expeditionPermitMinutes = v, 0, 1440))
				.option(bool("adventure.expeditionThemeEvents", add.expeditionThemeEvents, () -> ad.expeditionThemeEvents, v -> ad.expeditionThemeEvents = v))
				.option(doubleField("adventure.expeditionRuinsMultiplier", add.expeditionRuinsMultiplier, () -> ad.expeditionRuinsMultiplier, v -> ad.expeditionRuinsMultiplier = v, 1, 10))
				// AB-24 (v1.74): the camp there
				.option(bool("adventure.expeditionCamp", add.expeditionCamp, () -> ad.expeditionCamp, v -> ad.expeditionCamp = v))
				.option(doubleField("adventure.campSupplyMultiplier", add.campSupplyMultiplier, () -> ad.campSupplyMultiplier, v -> ad.campSupplyMultiplier = v, 1, 10))
				.option(doubleField("adventure.campFindMultiplier", add.campFindMultiplier, () -> ad.campFindMultiplier, v -> ad.campFindMultiplier = v, 0.1, 1))
				// AB-25 (v1.75): things lost there
				.option(bool("adventure.recovery", add.recovery, () -> ad.recovery, v -> ad.recovery = v))
				.option(doubleField("adventure.recoveryBaseFee", add.recoveryBaseFee, () -> ad.recoveryBaseFee, v -> ad.recoveryBaseFee = v, 0, 1_000_000))
				.option(doubleField("adventure.recoveryFeeRate", add.recoveryFeeRate, () -> ad.recoveryFeeRate, v -> ad.recoveryFeeRate = v, 0, 10))
				.option(doubleField("adventure.recoveryMaxFee", add.recoveryMaxFee, () -> ad.recoveryMaxFee, v -> ad.recoveryMaxFee = v, 0, 1_000_000))
				// AB-21 (v1.65): the appraiser
				.option(bool("adventure.antiqueAppraisal", add.antiqueAppraisal, () -> ad.antiqueAppraisal, v -> ad.antiqueAppraisal = v))
				.option(doubleField("adventure.antiquePriceMultiplier", add.antiquePriceMultiplier, () -> ad.antiquePriceMultiplier, v -> ad.antiquePriceMultiplier = v, 0, 10))
				.option(doubleField("adventure.antiqueSetMultiplier", add.antiqueSetMultiplier, () -> ad.antiqueSetMultiplier, v -> ad.antiqueSetMultiplier = v, 1, 10))
				.option(intField("adventure.antiquesPerDay", add.antiquesPerDay, () -> ad.antiquesPerDay, v -> ad.antiquesPerDay = v, 0, 1000))
				// AE (v1.59): the auctions on the board
				.option(bool("auction.enabled", d.auction.enabled, () -> edit.auction.enabled, v -> edit.auction.enabled = v))
				.option(intField("auction.minLevel", d.auction.minLevel, () -> edit.auction.minLevel, v -> edit.auction.minLevel = v, 1, 5))
				.option(doubleField("auction.chancePerDay", d.auction.chancePerDay, () -> edit.auction.chancePerDay, v -> edit.auction.chancePerDay = v, 0, 1))
				.option(intField("auction.durationDays", d.auction.durationDays, () -> edit.auction.durationDays, v -> edit.auction.durationDays = v, 1, 30))
				.option(doubleField("auction.startRatio", d.auction.startRatio, () -> edit.auction.startRatio, v -> edit.auction.startRatio = v, 0.01, 10))
				.option(doubleField("auction.raise", d.auction.raise, () -> edit.auction.raise, v -> edit.auction.raise = v, 0.01, 1))
				.option(doubleField("auction.rivalMin", d.auction.rivalMin, () -> edit.auction.rivalMin, v -> edit.auction.rivalMin = v, 0, 10))
				.option(doubleField("auction.rivalMax", d.auction.rivalMax, () -> edit.auction.rivalMax, v -> edit.auction.rivalMax = v, 0, 10));
		village.option(intField("demand.maxShortages", d.demand.maxShortages, () -> demand.maxShortages, v -> demand.maxShortages = v, 0, 10))
				.option(doubleField("demand.durationDays", d.demand.durationDays, () -> demand.durationDays, v -> demand.durationDays = v, 0.5, 30))
				.option(doubleField("demand.minMultiplier", d.demand.minMultiplier, () -> demand.minMultiplier, v -> demand.minMultiplier = v, 1, 5))
				.option(doubleField("demand.maxMultiplier", d.demand.maxMultiplier, () -> demand.maxMultiplier, v -> demand.maxMultiplier = v, 1, 5))
				.option(intField("demand.fulfillCount", d.demand.fulfillCount, () -> demand.fulfillCount, v -> demand.fulfillCount = v, 0, 1000))
				.option(doubleField("demand.fulfillPointsRatio", d.demand.fulfillPointsRatio, () -> demand.fulfillPointsRatio, v -> demand.fulfillPointsRatio = v, 0, 100))
				.option(intField("demand.villagersEvery", d.demand.villagersEvery, () -> demand.villagersEvery, v -> demand.villagersEvery = v, 0, 100))
				.option(doubleField("demand.vigorGain", d.demand.vigorGain, () -> demand.vigorGain, v -> demand.vigorGain = v, 0, 100))
				.option(doubleField("demand.vigorLoss", d.demand.vigorLoss, () -> demand.vigorLoss, v -> demand.vigorLoss = v, 0, 100))
				.option(doubleField("demand.vigorPenalty", d.demand.vigorPenalty, () -> demand.vigorPenalty, v -> demand.vigorPenalty = v, 0, 1))
				.option(doubleField("demand.vigorPerPoint", d.demand.vigorPerPoint, () -> demand.vigorPerPoint, v -> demand.vigorPerPoint = v, 0, 10))
				.option(doubleField("demand.vigorRecoverPerDay", d.demand.vigorRecoverPerDay, () -> demand.vigorRecoverPerDay, v -> demand.vigorRecoverPerDay = v, 0, 100))
				// O (v0.46): rival guilds
				.option(bool("rivals.enabled", d.rivals.enabled, () -> edit.rivals.enabled, v -> edit.rivals.enabled = v))
				.option(doubleField("rivals.chancePerDay", d.rivals.chancePerDay, () -> edit.rivals.chancePerDay, v -> edit.rivals.chancePerDay = v, 0, 1))
				.option(intField("rivals.maxActive", d.rivals.maxActive, () -> edit.rivals.maxActive, v -> edit.rivals.maxActive = v, 0, 20))
				.option(intField("rivals.minDays", d.rivals.minDays, () -> edit.rivals.minDays, v -> edit.rivals.minDays = v, 1, 30))
				.option(intField("rivals.maxDays", d.rivals.maxDays, () -> edit.rivals.maxDays, v -> edit.rivals.maxDays = v, 1, 30))
				.option(doubleField("rivals.minImpact", d.rivals.minImpact, () -> edit.rivals.minImpact, v -> edit.rivals.minImpact = v, 0, 2))
				.option(doubleField("rivals.maxImpact", d.rivals.maxImpact, () -> edit.rivals.maxImpact, v -> edit.rivals.maxImpact = v, 0, 2))
				.option(doubleField("rivals.nearRadius", d.rivals.nearRadius, () -> edit.rivals.nearRadius, v -> edit.rivals.nearRadius = v, 0, 100_000))
				.option(doubleField("rivals.farRadius", d.rivals.farRadius, () -> edit.rivals.farRadius, v -> edit.rivals.farRadius = v, 0, 100_000))
				// V: market events
				.option(bool("events.enabled", d.events.enabled, () -> edit.events.enabled, v -> edit.events.enabled = v))
				.option(bool("events.priceUp", d.events.priceUp, () -> edit.events.priceUp, v -> edit.events.priceUp = v))
				.option(bool("events.priceDown", d.events.priceDown, () -> edit.events.priceDown, v -> edit.events.priceDown = v))
				.option(bool("events.forecast", d.events.forecast, () -> edit.events.forecast, v -> edit.events.forecast = v))
				.option(bool("events.notifyChat", d.events.notifyChat, () -> edit.events.notifyChat, v -> edit.events.notifyChat = v))
				.option(bool("events.otherDimensions", d.events.otherDimensions, () -> edit.events.otherDimensions, v -> edit.events.otherDimensions = v))
				.option(doubleField("events.chancePerDay", d.events.chancePerDay, () -> edit.events.chancePerDay, v -> edit.events.chancePerDay = v, 0, 1))
				.option(intField("events.maxActive", d.events.maxActive, () -> edit.events.maxActive, v -> edit.events.maxActive = v, 0, 20))
				.option(doubleField("events.nearRadius", d.events.nearRadius, () -> edit.events.nearRadius, v -> edit.events.nearRadius = v, 0, 100_000))
				.option(doubleField("events.farRadius", d.events.farRadius, () -> edit.events.farRadius, v -> edit.events.farRadius = v, 0, 100_000))
				.option(doubleField("events.strength", d.events.strength, () -> edit.events.strength, v -> edit.events.strength = v, 0, 2))
				.option(doubleField("events.requestChance", d.events.requestChance, () -> edit.events.requestChance, v -> edit.events.requestChance = v, 0, 1))
				// P (v0.46): village trends
				.option(doubleField("trend.durationDays", d.trend.durationDays, () -> edit.trend.durationDays, v -> edit.trend.durationDays = v, 0.5, 60))
				.option(intField("trend.popularCount", d.trend.popularCount, () -> edit.trend.popularCount, v -> edit.trend.popularCount = v, 0, 5))
				.option(intField("trend.unpopularCount", d.trend.unpopularCount, () -> edit.trend.unpopularCount, v -> edit.trend.unpopularCount = v, 0, 5))
				.option(doubleField("trend.popularMin", d.trend.popularMin, () -> edit.trend.popularMin, v -> edit.trend.popularMin = v, 1, 5))
				.option(doubleField("trend.popularMax", d.trend.popularMax, () -> edit.trend.popularMax, v -> edit.trend.popularMax = v, 1, 5))
				.option(doubleField("trend.unpopularMin", d.trend.unpopularMin, () -> edit.trend.unpopularMin, v -> edit.trend.unpopularMin = v, 0.1, 1))
				.option(doubleField("trend.unpopularMax", d.trend.unpopularMax, () -> edit.trend.unpopularMax, v -> edit.trend.unpopularMax = v, 0.1, 1))
				.option(intField("trend.minGoods", d.trend.minGoods, () -> edit.trend.minGoods, v -> edit.trend.minGoods = v, 1, 20))
				// U (v0.82): the weather moves the market
				.option(bool("weather.enabled", d.weather.enabled, () -> edit.weather.enabled, v -> edit.weather.enabled = v))
				.option(doubleField("weather.rainDays", d.weather.rainDays, () -> edit.weather.rainDays, v -> edit.weather.rainDays = v, 0.1, 3))
				.option(doubleField("weather.rainMultiplier", d.weather.rainMultiplier, () -> edit.weather.rainMultiplier, v -> edit.weather.rainMultiplier = v, 0.3, 1))
				.option(doubleField("weather.stormRewardMultiplier", d.weather.stormRewardMultiplier, () -> edit.weather.stormRewardMultiplier, v -> edit.weather.stormRewardMultiplier = v, 1, 5))
				.option(bool("weather.notifyChat", d.weather.notifyChat, () -> edit.weather.notifyChat, v -> edit.weather.notifyChat = v))
				.option(bool("trader.spawnOnOpen", d.trader.spawnOnOpen, () -> edit.trader.spawnOnOpen, v -> edit.trader.spawnOnOpen = v))
				.option(bool("villager.coinTrades", d.villager.coinTrades, () -> edit.villager.coinTrades, v -> edit.villager.coinTrades = v))
				.option(bool("villager.wanderingTraderCoins", d.villager.wanderingTraderCoins, () -> edit.villager.wanderingTraderCoins, v -> edit.villager.wanderingTraderCoins = v))
				.option(intField("villager.emeraldPrice", d.villager.emeraldPrice, () -> edit.villager.emeraldPrice, v -> edit.villager.emeraldPrice = v, 1, 10000))
				.option(doubleField("villager.minGoodsPriceMultiplier", d.villager.minGoodsPriceMultiplier, () -> edit.villager.minGoodsPriceMultiplier, v -> edit.villager.minGoodsPriceMultiplier = v, 0, 10))
				.option(bool("villager.acceptEmeralds", d.villager.acceptEmeralds, () -> edit.villager.acceptEmeralds, v -> edit.villager.acceptEmeralds = v))
				.option(intField("villager.emeraldMultiplier", d.villager.emeraldMultiplier, () -> edit.villager.emeraldMultiplier, v -> edit.villager.emeraldMultiplier = v, 1, 64))
				// AC-1 (v1.48): the villagers' work
				.option(bool("villager.production", d.villager.production, () -> edit.villager.production, v -> edit.villager.production = v))
				.option(doubleField("villager.productionPerLevel", d.villager.productionPerLevel, () -> edit.villager.productionPerLevel, v -> edit.villager.productionPerLevel = v, 0, 1))
				.option(doubleField("villager.productionMax", d.villager.productionMax, () -> edit.villager.productionMax, v -> edit.villager.productionMax = v, 0, 5))
				.option(doubleField("villager.productionPricePerLevel", d.villager.productionPricePerLevel, () -> edit.villager.productionPricePerLevel, v -> edit.villager.productionPricePerLevel = v, 0, 0.5))
				.option(doubleField("villager.productionPriceMax", d.villager.productionPriceMax, () -> edit.villager.productionPriceMax, v -> edit.villager.productionPriceMax = v, 0, 0.9))
				.option(intField("villager.productionExtraGoods", d.villager.productionExtraGoods, () -> edit.villager.productionExtraGoods, v -> edit.villager.productionExtraGoods = v, 0, 10))
				// AC-3 (v1.50): the villagers' shopping
				.option(bool("villager.shopping", d.villager.shopping, () -> edit.villager.shopping, v -> edit.villager.shopping = v))
				.option(doubleField("villager.shoppingPerVillager", d.villager.shoppingPerVillager, () -> edit.villager.shoppingPerVillager, v -> edit.villager.shoppingPerVillager = v, 0, 10))
				.option(doubleField("villager.shoppingPriceMax", d.villager.shoppingPriceMax, () -> edit.villager.shoppingPriceMax, v -> edit.villager.shoppingPriceMax = v, 0, 2))
				// AC-4 (v1.51): the villagers' carts
				.option(bool("villager.transport", d.villager.transport, () -> edit.villager.transport, v -> edit.villager.transport = v))
				.option(intField("villager.transportRange", d.villager.transportRange, () -> edit.villager.transportRange, v -> edit.villager.transportRange = v, 16, 4096))
				.option(doubleField("villager.transportPerVillager", d.villager.transportPerVillager, () -> edit.villager.transportPerVillager, v -> edit.villager.transportPerVillager = v, 0, 10))
				.option(intField("villager.transportMax", d.villager.transportMax, () -> edit.villager.transportMax, v -> edit.villager.transportMax = v, 0, 1024))
				.option(doubleField("villager.transportPressure", d.villager.transportPressure, () -> edit.villager.transportPressure, v -> edit.villager.transportPressure = v, 0, 2))
				// AC-5 (v1.52): the work goals
				.option(bool("villager.goals", d.villager.goals, () -> edit.villager.goals, v -> edit.villager.goals = v))
				.option(intField("villager.goalMinVillagers", d.villager.goalMinVillagers, () -> edit.villager.goalMinVillagers, v -> edit.villager.goalMinVillagers = v, 0, 100))
				.option(intField("villager.goalMaxLevel", d.villager.goalMaxLevel, () -> edit.villager.goalMaxLevel, v -> edit.villager.goalMaxLevel = v, 1, 10))
				.option(doubleField("villager.goalStockPerLevel", d.villager.goalStockPerLevel, () -> edit.villager.goalStockPerLevel, v -> edit.villager.goalStockPerLevel = v, 0, 2))
				.option(doubleField("villager.goalRestockPerLevel", d.villager.goalRestockPerLevel, () -> edit.villager.goalRestockPerLevel, v -> edit.villager.goalRestockPerLevel = v, 0, 2))
				.option(intField("villager.goalWorkPerLevel", d.villager.goalWorkPerLevel, () -> edit.villager.goalWorkPerLevel, v -> edit.villager.goalWorkPerLevel = v, 0, 50))
				.option(intField("villager.goalExtraGoods", d.villager.goalExtraGoods, () -> edit.villager.goalExtraGoods, v -> edit.villager.goalExtraGoods = v, 0, 10))
				.option(intField("villager.goalExpireDays", d.villager.goalExpireDays, () -> edit.villager.goalExpireDays, v -> edit.villager.goalExpireDays = v, 0, 365))
				.option(doubleField("villager.goalPoints", d.villager.goalPoints, () -> edit.villager.goalPoints, v -> edit.villager.goalPoints = v, 0, 100_000))
				.option(doubleField("villager.goalReputation", d.villager.goalReputation, () -> edit.villager.goalReputation, v -> edit.villager.goalReputation = v, 0, 10_000))
				.option(bool("villager.goalDecor", d.villager.goalDecor, () -> edit.villager.goalDecor, v -> edit.villager.goalDecor = v));

		// M (v0.29): reputation of each player with each market.
		TradeExpansionConfig.Reputation rep = edit.reputation;
		Tab reputation = category("reputation")
				.option(bool("reputation.enabled", d.reputation.enabled, () -> rep.enabled, v -> rep.enabled = v));
		for (int i = 0; i < 5; i++) {
			int index = i;
			reputation.option(intField("reputation.levelThresholds." + i, d.reputation.levelThresholds.get(i),
					() -> rep.levelThresholds.get(index), v -> rep.levelThresholds.set(index, v), 1, 1_000_000));
		}
		reputation.option(doubleField("reputation.halfLifeDays", d.reputation.halfLifeDays, () -> rep.halfLifeDays, v -> rep.halfLifeDays = v, 0, 1000))
				.option(doubleField("reputation.pointsPerCoin", d.reputation.pointsPerCoin, () -> rep.pointsPerCoin, v -> rep.pointsPerCoin = v, 0, 10))
				.option(doubleField("reputation.shortageMultiplier", d.reputation.shortageMultiplier, () -> rep.shortageMultiplier, v -> rep.shortageMultiplier = v, 1, 10));
		for (int i = 0; i < 3; i++) {
			int index = i;
			reputation.option(intField("reputation.questPoints." + i, d.reputation.questPoints.get(i),
					() -> rep.questPoints.get(index), v -> rep.questPoints.set(index, v), 0, 100_000));
		}
		reputation.option(doubleField("reputation.acceptedQuestMultiplier", d.reputation.acceptedQuestMultiplier, () -> rep.acceptedQuestMultiplier, v -> rep.acceptedQuestMultiplier = v, 1, 10))
				.option(doubleField("reputation.villagerTradePoints", d.reputation.villagerTradePoints, () -> rep.villagerTradePoints, v -> rep.villagerTradePoints = v, 0, 1000))
				.option(doubleField("reputation.attackPenalty", d.reputation.attackPenalty, () -> rep.attackPenalty, v -> rep.attackPenalty = v, 0, 100_000))
				.option(doubleField("reputation.killPenalty", d.reputation.killPenalty, () -> rep.killPenalty, v -> rep.killPenalty = v, 0, 100_000))
				.option(doubleField("reputation.questFailPenalty", d.reputation.questFailPenalty, () -> rep.questFailPenalty, v -> rep.questFailPenalty = v, 0, 100_000))
				.option(doubleField("reputation.priceBonusPerLevel", d.reputation.priceBonusPerLevel, () -> rep.priceBonusPerLevel, v -> rep.priceBonusPerLevel = v, 0, 0.05))
				.option(doubleField("reputation.rewardBonusPerLevel", d.reputation.rewardBonusPerLevel, () -> rep.rewardBonusPerLevel, v -> rep.rewardBonusPerLevel = v, 0, 1))
				.option(intField("reputation.hardQuestLevel", d.reputation.hardQuestLevel, () -> rep.hardQuestLevel, v -> rep.hardQuestLevel = v, 0, 5))
				.option(intField("reputation.specialBonusLevel", d.reputation.specialBonusLevel, () -> rep.specialBonusLevel, v -> rep.specialBonusLevel = v, 0, 5))
				.option(intField("reputation.specialBonusCount", d.reputation.specialBonusCount, () -> rep.specialBonusCount, v -> rep.specialBonusCount = v, 0, 5));

		// N (v0.36): village development.
		TradeExpansionConfig.Development dev = edit.development;
		TradeExpansionConfig.Development dd = d.development;
		Tab development = category("development")
				.option(bool("development.enabled", dd.enabled, () -> dev.enabled, v -> dev.enabled = v))
				.option(stringField("development.dimensions", String.join(", ", dd.dimensions), () -> String.join(", ", dev.dimensions),
						v -> dev.dimensions = splitList(v)))
				.option(doubleField("development.pointsPerCoin", dd.pointsPerCoin, () -> dev.pointsPerCoin, v -> dev.pointsPerCoin = v, 0, 100))
				.option(doubleField("development.materialMultiplier", dd.materialMultiplier, () -> dev.materialMultiplier, v -> dev.materialMultiplier = v, 0, 10))
				.option(bool("development.requireMaterials", dd.requireMaterials, () -> dev.requireMaterials, v -> dev.requireMaterials = v))
				.option(doubleField("development.materialCountMultiplier", dd.materialCountMultiplier, () -> dev.materialCountMultiplier, v -> dev.materialCountMultiplier = v, 0.1, 100))
				.option(doubleField("development.questRewardRatio", dd.questRewardRatio, () -> dev.questRewardRatio, v -> dev.questRewardRatio = v, 0, 10))
				.option(doubleField("development.tradePointsPerCoin", dd.tradePointsPerCoin, () -> dev.tradePointsPerCoin, v -> dev.tradePointsPerCoin = v, 0, 1))
				.option(doubleField("development.halfLifeDays", dd.halfLifeDays, () -> dev.halfLifeDays, v -> dev.halfLifeDays = v, 0, 1000))
				.option(doubleField("development.reputationPerPoint", dd.reputationPerPoint, () -> dev.reputationPerPoint, v -> dev.reputationPerPoint = v, 0, 10))
				.option(stringField("development.levelBonusThresholds", joinInts(dd.levelBonusThresholds), () -> joinInts(dev.levelBonusThresholds),
						v -> dev.levelBonusThresholds = splitInts(v)))
				.option(intField("development.buildReputationLevel", dd.buildReputationLevel, () -> dev.buildReputationLevel, v -> dev.buildReputationLevel = v, 0, 5))
				.option(intField("development.maxConcurrentBuilds", dd.maxConcurrentBuilds, () -> dev.maxConcurrentBuilds, v -> dev.maxConcurrentBuilds = v, 1, 4))
				.option(doubleField("development.buildDays", dd.buildDays, () -> dev.buildDays, v -> dev.buildDays = v, 0, 100))
				.option(intField("development.siteRadius", dd.siteRadius, () -> dev.siteRadius, v -> dev.siteRadius = v, 8, 64))
				.option(intField("development.siteRadiusPerLevel", dd.siteRadiusPerLevel, () -> dev.siteRadiusPerLevel, v -> dev.siteRadiusPerLevel = v, 0, 16))
				.option(intField("development.siteSearchLimit", dd.siteSearchLimit, () -> dev.siteSearchLimit, v -> dev.siteSearchLimit = v, 16, 4096))
				.option(doubleField("development.rebuildCostRatio", dd.rebuildCostRatio, () -> dev.rebuildCostRatio, v -> dev.rebuildCostRatio = v, 0, 1))
				.option(bool("development.protectFacilities", dd.protectFacilities, () -> dev.protectFacilities, v -> dev.protectFacilities = v))
				.option(bool("development.constructionEffects", dd.constructionEffects, () -> dev.constructionEffects, v -> dev.constructionEffects = v))
				.option(doubleField("development.warehouseStockMultiplier", dd.warehouseStockMultiplier, () -> dev.warehouseStockMultiplier, v -> dev.warehouseStockMultiplier = v, 1, 10))
				.option(doubleField("development.warehouseRestockMultiplier", dd.warehouseRestockMultiplier, () -> dev.warehouseRestockMultiplier, v -> dev.warehouseRestockMultiplier = v, 1, 10))
				.option(intField("development.questHallExtraQuests", dd.questHallExtraQuests, () -> dev.questHallExtraQuests, v -> dev.questHallExtraQuests = v, 0, 10))
				.option(intField("development.questHallExtraTransport", dd.questHallExtraTransport, () -> dev.questHallExtraTransport, v -> dev.questHallExtraTransport = v, 0, 5))
				.option(intField("development.innVillagers", dd.innVillagers, () -> dev.innVillagers, v -> dev.innVillagers = v, 0, 10))
				// Z: named residents
				.option(bool("residents.enabled", d.residents.enabled, () -> edit.residents.enabled, v -> edit.residents.enabled = v))
				.option(bool("residents.moving", d.residents.moving, () -> edit.residents.moving, v -> edit.residents.moving = v))
				.option(doubleField("residents.moveChancePerDay", d.residents.moveChancePerDay, () -> edit.residents.moveChancePerDay, v -> edit.residents.moveChancePerDay = v, 0, 1))
				.option(intField("residents.moveRadius", d.residents.moveRadius, () -> edit.residents.moveRadius, v -> edit.residents.moveRadius = v, 64, 10_000))
				.option(bool("residents.friendship", d.residents.friendship, () -> edit.residents.friendship, v -> edit.residents.friendship = v))
				.option(doubleField("residents.giftPoints", d.residents.giftPoints, () -> edit.residents.giftPoints, v -> edit.residents.giftPoints = v, 0, 100))
				.option(doubleField("residents.friendshipHalfLifeDays", d.residents.friendshipHalfLifeDays, () -> edit.residents.friendshipHalfLifeDays, v -> edit.residents.friendshipHalfLifeDays = v, 0, 1000))
				.option(doubleField("residents.tradeDiscountPerLevel", d.residents.tradeDiscountPerLevel, () -> edit.residents.tradeDiscountPerLevel, v -> edit.residents.tradeDiscountPerLevel = v, 0, 0.3))
				.option(doubleField("residents.stallBonusPerLevel", d.residents.stallBonusPerLevel, () -> edit.residents.stallBonusPerLevel, v -> edit.residents.stallBonusPerLevel = v, 0, 0.1))
				// AD (v1.54): settlements
				.option(bool("settlement.enabled", d.settlement.enabled, () -> edit.settlement.enabled, v -> edit.settlement.enabled = v))
				.option(intField("settlement.goods", d.settlement.goods, () -> edit.settlement.goods, v -> edit.settlement.goods = v, 1, 100))
				.option(doubleField("settlement.settlerChancePerDay", d.settlement.settlerChancePerDay, () -> edit.settlement.settlerChancePerDay, v -> edit.settlement.settlerChancePerDay = v, 0, 1))
				.option(doubleField("settlement.settlerChancePerFacility", d.settlement.settlerChancePerFacility, () -> edit.settlement.settlerChancePerFacility, v -> edit.settlement.settlerChancePerFacility = v, 0, 1))
				.option(intField("settlement.abandonDays", d.settlement.abandonDays, () -> edit.settlement.abandonDays, v -> edit.settlement.abandonDays = v, 0, 10_000))
				.option(doubleField("settlement.growReputation", d.settlement.growReputation, () -> edit.settlement.growReputation, v -> edit.settlement.growReputation = v, 0, 10_000))
				.option(doubleField("development.bankInterestMaxMultiplier", dd.bankInterestMaxMultiplier, () -> dev.bankInterestMaxMultiplier, v -> dev.bankInterestMaxMultiplier = v, 1, 100))
				.option(doubleField("development.fountainReputationMultiplier", dd.fountainReputationMultiplier, () -> dev.fountainReputationMultiplier, v -> dev.fountainReputationMultiplier = v, 1, 10))
				.option(doubleField("development.parkPointsMultiplier", dd.parkPointsMultiplier, () -> dev.parkPointsMultiplier, v -> dev.parkPointsMultiplier = v, 1, 10))
				.option(doubleField("development.clockTowerRecoveryMultiplier", dd.clockTowerRecoveryMultiplier, () -> dev.clockTowerRecoveryMultiplier, v -> dev.clockTowerRecoveryMultiplier = v, 0.1, 1))
				.option(doubleField("development.watchtowerAccidentMultiplier", dd.watchtowerAccidentMultiplier, () -> dev.watchtowerAccidentMultiplier, v -> dev.watchtowerAccidentMultiplier = v, 0, 1))
				.option(doubleField("development.watchtowerRivalMultiplier", dd.watchtowerRivalMultiplier, () -> dev.watchtowerRivalMultiplier, v -> dev.watchtowerRivalMultiplier = v, 0, 1))
				.option(doubleField("development.tavernBoardMultiplier", dd.tavernBoardMultiplier, () -> dev.tavernBoardMultiplier, v -> dev.tavernBoardMultiplier = v, 1, 10))
				.option(intField("development.marketHallExtraGoods", dd.marketHallExtraGoods, () -> dev.marketHallExtraGoods, v -> dev.marketHallExtraGoods = v, 0, 10))
				.option(doubleField("development.harborRewardMultiplier", dd.harborRewardMultiplier, () -> dev.harborRewardMultiplier, v -> dev.harborRewardMultiplier = v, 1, 10))
				.option(doubleField("development.harborTravelMultiplier", dd.harborTravelMultiplier, () -> dev.harborTravelMultiplier, v -> dev.harborTravelMultiplier = v, 0.1, 1))
				.option(doubleField("development.theaterTrendMultiplier", dd.theaterTrendMultiplier, () -> dev.theaterTrendMultiplier, v -> dev.theaterTrendMultiplier = v, 1, 5))
				.option(doubleField("development.hotSpringRestMultiplier", dd.hotSpringRestMultiplier, () -> dev.hotSpringRestMultiplier, v -> dev.hotSpringRestMultiplier = v, 0, 1))
				.option(doubleField("development.hotSpringQuitMultiplier", dd.hotSpringQuitMultiplier, () -> dev.hotSpringQuitMultiplier, v -> dev.hotSpringQuitMultiplier = v, 0, 1))
				.option(intField("development.festivalIntervalDays", dd.festivalIntervalDays, () -> dev.festivalIntervalDays, v -> dev.festivalIntervalDays = v, 2, 100))
				.option(doubleField("development.festivalMultiplier", dd.festivalMultiplier, () -> dev.festivalMultiplier, v -> dev.festivalMultiplier = v, 1, 10))
				.option(doubleField("development.mintValueMultiplier", dd.mintValueMultiplier, () -> dev.mintValueMultiplier, v -> dev.mintValueMultiplier = v, 1, 10))
				.option(intField("development.stationExtraRoutes", dd.stationExtraRoutes, () -> dev.stationExtraRoutes, v -> dev.stationExtraRoutes = v, 0, 8))
				.option(doubleField("development.stationRoadWeight", dd.stationRoadWeight, () -> dev.stationRoadWeight, v -> dev.stationRoadWeight = v, 0, 1))
				.option(intField("development.appraiserExtraSpecials", dd.appraiserExtraSpecials, () -> dev.appraiserExtraSpecials, v -> dev.appraiserExtraSpecials = v, 0, 5))
				.option(doubleField("development.appraiserSpecialPriceMultiplier", dd.appraiserSpecialPriceMultiplier, () -> dev.appraiserSpecialPriceMultiplier, v -> dev.appraiserSpecialPriceMultiplier = v, 0.5, 2))
				.option(intField("development.wholesalerExtraShortages", dd.wholesalerExtraShortages, () -> dev.wholesalerExtraShortages, v -> dev.wholesalerExtraShortages = v, 0, 5))
				.option(doubleField("development.wholesalerFulfillMultiplier", dd.wholesalerFulfillMultiplier, () -> dev.wholesalerFulfillMultiplier, v -> dev.wholesalerFulfillMultiplier = v, 1, 10))
				.option(doubleField("development.guildHallClerkSpeedMultiplier", dd.guildHallClerkSpeedMultiplier, () -> dev.guildHallClerkSpeedMultiplier, v -> dev.guildHallClerkSpeedMultiplier = v, 1, 5))
				.option(doubleField("development.guildHallClerkWageMultiplier", dd.guildHallClerkWageMultiplier, () -> dev.guildHallClerkWageMultiplier, v -> dev.guildHallClerkWageMultiplier = v, 0, 1))
				.option(doubleField("development.chapelReputationDecayMultiplier", dd.chapelReputationDecayMultiplier, () -> dev.chapelReputationDecayMultiplier, v -> dev.chapelReputationDecayMultiplier = v, 0, 1))
				.option(doubleField("development.townHallMaterialMultiplier", dd.townHallMaterialMultiplier, () -> dev.townHallMaterialMultiplier, v -> dev.townHallMaterialMultiplier = v, 0.1, 1))
				.option(doubleField("development.workshopVillagerPriceMultiplier", dd.workshopVillagerPriceMultiplier, () -> dev.workshopVillagerPriceMultiplier, v -> dev.workshopVillagerPriceMultiplier = v, 0.1, 1))
				// N-11 (v0.86): levels of the buildings
				.option(bool("development.upgradeEnabled", dd.upgradeEnabled, () -> dev.upgradeEnabled, v -> dev.upgradeEnabled = v))
				.option(stringField("development.upgradeCostMultipliers", joinDoubles(dd.upgradeCostMultipliers), () -> joinDoubles(dev.upgradeCostMultipliers),
						v -> dev.upgradeCostMultipliers = splitDoubles(v)))
				.option(stringField("development.upgradeEffectSteps", joinDoubles(dd.upgradeEffectSteps), () -> joinDoubles(dev.upgradeEffectSteps),
						v -> dev.upgradeEffectSteps = splitDoubles(v)))
				.option(doubleField("development.upgradePerkBonus", dd.upgradePerkBonus, () -> dev.upgradePerkBonus, v -> dev.upgradePerkBonus = v, 0, 1))
				// N-13 (v1.13): buildings with another mod's look (a blueprint)
				.option(intField("development.lookMaxSize", dd.lookMaxSize, () -> dev.lookMaxSize, v -> dev.lookMaxSize = v, 5, 96));

		// Q (v0.48): hired staff.
		TradeExpansionConfig.Staff st = edit.staff;
		TradeExpansionConfig.Staff sd = d.staff;
		Tab staff = category("staff")
				.option(bool("staff.enabled", sd.enabled, () -> st.enabled, v -> st.enabled = v))
				.option(intField("staff.maxPerPlayer", sd.maxPerPlayer, () -> st.maxPerPlayer, v -> st.maxPerPlayer = v, 0, 50))
				.option(intField("staff.minReputationLevel", sd.minReputationLevel, () -> st.minReputationLevel, v -> st.minReputationLevel = v, 0, 5))
				.option(longField("staff.carrierHireFee", sd.carrierHireFee, () -> st.carrierHireFee, v -> st.carrierHireFee = v, 0, 100_000_000L))
				.option(longField("staff.clerkHireFee", sd.clerkHireFee, () -> st.clerkHireFee, v -> st.clerkHireFee = v, 0, 100_000_000L))
				.option(longField("staff.carrierWagePerDay", sd.carrierWagePerDay, () -> st.carrierWagePerDay, v -> st.carrierWagePerDay = v, 0, 100_000_000L))
				.option(longField("staff.clerkWagePerDay", sd.clerkWagePerDay, () -> st.clerkWagePerDay, v -> st.clerkWagePerDay = v, 0, 100_000_000L))
				.option(intField("staff.carrierCapacity", sd.carrierCapacity, () -> st.carrierCapacity, v -> st.carrierCapacity = v, 1, 2304))
				.option(intField("staff.clerkCapacity", sd.clerkCapacity, () -> st.clerkCapacity, v -> st.clerkCapacity = v, 1, 100_000))
				.option(doubleField("staff.carrierBlocksPerDay", sd.carrierBlocksPerDay, () -> st.carrierBlocksPerDay, v -> st.carrierBlocksPerDay = v, 10, 1_000_000))
				.option(doubleField("staff.carrierMaxDistance", sd.carrierMaxDistance, () -> st.carrierMaxDistance, v -> st.carrierMaxDistance = v, 0, 1_000_000))
				.option(doubleField("staff.carrierCommission", sd.carrierCommission, () -> st.carrierCommission, v -> st.carrierCommission = v, 0, 1))
				.option(doubleField("staff.carrierSpreadMultiplier", sd.carrierSpreadMultiplier, () -> st.carrierSpreadMultiplier, v -> st.carrierSpreadMultiplier = v, 0, 1))
				.option(doubleField("staff.carrierPriceImpact", sd.carrierPriceImpact, () -> st.carrierPriceImpact, v -> st.carrierPriceImpact = v, 0.05, 1))
				.option(doubleField("staff.carrierMaxWaitDays", sd.carrierMaxWaitDays, () -> st.carrierMaxWaitDays, v -> st.carrierMaxWaitDays = v, 0, 30))
				.option(doubleField("staff.accidentBase", sd.accidentBase, () -> st.accidentBase, v -> st.accidentBase = v, 0, 1))
				.option(doubleField("staff.accidentPerThousandBlocks", sd.accidentPerThousandBlocks, () -> st.accidentPerThousandBlocks, v -> st.accidentPerThousandBlocks = v, 0, 1))
				.option(doubleField("staff.accidentMax", sd.accidentMax, () -> st.accidentMax, v -> st.accidentMax = v, 0, 1))
				.option(doubleField("staff.accidentLossMin", sd.accidentLossMin, () -> st.accidentLossMin, v -> st.accidentLossMin = v, 0, 1))
				.option(doubleField("staff.accidentLossMax", sd.accidentLossMax, () -> st.accidentLossMax, v -> st.accidentLossMax = v, 0, 1))
				.option(doubleField("staff.accidentRestDays", sd.accidentRestDays, () -> st.accidentRestDays, v -> st.accidentRestDays = v, 0, 30))
				.option(doubleField("staff.quitChance", sd.quitChance, () -> st.quitChance, v -> st.quitChance = v, 0, 1))
				.option(bool("staff.notifyChat", sd.notifyChat, () -> st.notifyChat, v -> st.notifyChat = v))
				.option(bool("staff.carrierBackhaul", sd.carrierBackhaul, () -> st.carrierBackhaul, v -> st.carrierBackhaul = v))
				// v0.83
				.option(doubleField("staff.clerkCommission", sd.clerkCommission, () -> st.clerkCommission, v -> st.clerkCommission = v, 0, 1))
				.option(doubleField("staff.clerkPriceImpact", sd.clerkPriceImpact, () -> st.clerkPriceImpact, v -> st.clerkPriceImpact = v, 0.05, 1))
				.option(intField("staff.carrierRoamChoices", sd.carrierRoamChoices, () -> st.carrierRoamChoices, v -> st.carrierRoamChoices = v, 1, 30))
				.option(intField("staff.marketDailyUnits", sd.marketDailyUnits, () -> st.marketDailyUnits, v -> st.marketDailyUnits = v, 0, 1_000_000))
				.option(doubleField("staff.noMarginNoticeDays", sd.noMarginNoticeDays, () -> st.noMarginNoticeDays, v -> st.noMarginNoticeDays = v, 0, 30))
				.option(bool("staff.showEmployees", sd.showEmployees, () -> st.showEmployees, v -> st.showEmployees = v))
				// v1.11
				.option(intField("staff.clerkOrders", sd.clerkOrders, () -> st.clerkOrders, v -> st.clerkOrders = v, 0, 10))
				// Y-6 (v1.77)
				.option(intField("staff.clerkStockOrders", sd.clerkStockOrders, () -> st.clerkStockOrders, v -> st.clerkStockOrders = v, 0, 20))
				.option(doubleField("staff.clerkStockCommission", sd.clerkStockCommission, () -> st.clerkStockCommission, v -> st.clerkStockCommission = v, 0, 1))
				// Q-7 (v1.61): the explorer (its sites are edited in the config file)
				.option(longField("staff.explorerHireFee", sd.explorerHireFee, () -> st.explorerHireFee, v -> st.explorerHireFee = v, 0, 100_000_000L))
				.option(longField("staff.explorerFeePerDay", sd.explorerFeePerDay, () -> st.explorerFeePerDay, v -> st.explorerFeePerDay = v, 0, 100_000_000L))
				.option(intField("staff.explorerProvisionsPerDay", sd.explorerProvisionsPerDay, () -> st.explorerProvisionsPerDay, v -> st.explorerProvisionsPerDay = v, 0, 640))
				.option(doubleField("staff.explorerRestDays", sd.explorerRestDays, () -> st.explorerRestDays, v -> st.explorerRestDays = v, 0, 30))
				.option(intField("staff.explorerMaxFinds", sd.explorerMaxFinds, () -> st.explorerMaxFinds, v -> st.explorerMaxFinds = v, 1, 270))
				// v1.68
				.option(intField("staff.explorerMaxFood", sd.explorerMaxFood, () -> st.explorerMaxFood, v -> st.explorerMaxFood = v, 0, 2304))
				.option(bool("staff.explorerNearby", sd.explorerNearby, () -> st.explorerNearby, v -> st.explorerNearby = v))
				.option(intField("staff.explorerSearchRadius", sd.explorerSearchRadius, () -> st.explorerSearchRadius, v -> st.explorerSearchRadius = v, 200, 10_000))
				.option(doubleField("staff.explorerSkillPerSuccess", sd.explorerSkillPerSuccess, () -> st.explorerSkillPerSuccess, v -> st.explorerSkillPerSuccess = v, 0, 1))
				.option(doubleField("staff.explorerSkillMax", sd.explorerSkillMax, () -> st.explorerSkillMax, v -> st.explorerSkillMax = v, 0, 1))
				// AB-26 (v1.76)
				.option(bool("staff.explorerExpeditions", sd.explorerExpeditions, () -> st.explorerExpeditions, v -> st.explorerExpeditions = v))
				.option(doubleField("staff.explorerExpeditionFee", sd.explorerExpeditionFee, () -> st.explorerExpeditionFee, v -> st.explorerExpeditionFee = v, 0, 10))
				// AF: companies
				.option(bool("company.enabled", d.company.enabled, () -> edit.company.enabled, v -> edit.company.enabled = v))
				.option(longField("company.foundingCost", d.company.foundingCost, () -> edit.company.foundingCost, v -> edit.company.foundingCost = v, 0, 1_000_000_000L))
				.option(intField("company.minReputationLevel", d.company.minReputationLevel, () -> edit.company.minReputationLevel, v -> edit.company.minReputationLevel = v, 0, 5))
				.option(longField("company.branchCost", d.company.branchCost, () -> edit.company.branchCost, v -> edit.company.branchCost = v, 0, 1_000_000_000L))
				.option(intField("company.maxBranches", d.company.maxBranches, () -> edit.company.maxBranches, v -> edit.company.maxBranches = v, 1, 8))
				.option(longField("company.branchUpkeep", d.company.branchUpkeep, () -> edit.company.branchUpkeep, v -> edit.company.branchUpkeep = v, 0, 1_000_000L))
				.option(longField("company.moveCost", d.company.moveCost, () -> edit.company.moveCost, v -> edit.company.moveCost = v, 0, 1_000_000_000L))
				.option(intField("company.branchesPerStaff", d.company.branchesPerStaff, () -> edit.company.branchesPerStaff, v -> edit.company.branchesPerStaff = v, 0, 8))
				.option(doubleField("company.halfLifeDays", d.company.halfLifeDays, () -> edit.company.halfLifeDays, v -> edit.company.halfLifeDays = v, 0, 1000))
				.option(doubleField("company.dailyPoints", d.company.dailyPoints, () -> edit.company.dailyPoints, v -> edit.company.dailyPoints = v, 0, 1_000_000))
				.option(doubleField("company.rivalStrength", d.company.rivalStrength, () -> edit.company.rivalStrength, v -> edit.company.rivalStrength = v, 0, 100))
				.option(doubleField("company.matchChancePerDay", d.company.matchChancePerDay, () -> edit.company.matchChancePerDay, v -> edit.company.matchChancePerDay = v, 0, 1))
				.option(intField("company.matchIntervalDays", d.company.matchIntervalDays, () -> edit.company.matchIntervalDays, v -> edit.company.matchIntervalDays = v, 0, 1000))
				.option(intField("company.matchDays", d.company.matchDays, () -> edit.company.matchDays, v -> edit.company.matchDays = v, 1, 100))
				.option(longField("company.matchFee", d.company.matchFee, () -> edit.company.matchFee, v -> edit.company.matchFee = v, 0, 1_000_000_000L))
				.option(doubleField("company.matchDifficulty", d.company.matchDifficulty, () -> edit.company.matchDifficulty, v -> edit.company.matchDifficulty = v, 0.01, 100))
				.option(longField("company.matchMinGoal", d.company.matchMinGoal, () -> edit.company.matchMinGoal, v -> edit.company.matchMinGoal = v, 0, 1_000_000_000L))
				.option(doubleField("company.hallDailyMultiplier", d.company.hallDailyMultiplier, () -> edit.company.hallDailyMultiplier, v -> edit.company.hallDailyMultiplier = v, 1, 10))
				.option(longField("company.statueCost", d.company.statueCost, () -> edit.company.statueCost, v -> edit.company.statueCost = v, 0, 1_000_000_000L));

		// Client settings are always editable.
		Tab client = category("client")
				.option(Option.<Boolean>createBuilder()
						.name(Component.translatable(KEY + "client.showDebugTooltip"))
						.description(OptionDescription.of(Component.translatable(KEY + "client.showDebugTooltip.desc")))
						.binding(d.client.showDebugTooltip, () -> edit.client.showDebugTooltip, v -> edit.client.showDebugTooltip = v)
						.controller(TickBoxControllerBuilder::create)
						.build())
				.option(Option.<TradeExpansionConfig.BalancePosition>createBuilder()
						.name(Component.translatable(KEY + "client.balancePosition"))
						.description(OptionDescription.of(Component.translatable(KEY + "client.balancePosition.desc")))
						.binding(d.client.balancePosition, () -> edit.client.balancePosition, v -> edit.client.balancePosition = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(TradeExpansionConfig.BalancePosition.class)
								.formatValue(v -> Component.translatable(KEY + "client.balancePosition." + v.getSerializedName().toLowerCase(Locale.ROOT))))
						.build())
				.option(Option.<TradeExpansionConfig.TrendPosition>createBuilder()
						.name(Component.translatable(KEY + "client.trendPosition"))
						.description(OptionDescription.of(Component.translatable(KEY + "client.trendPosition.desc")))
						.binding(d.client.trendPosition, () -> edit.client.trendPosition, v -> edit.client.trendPosition = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(TradeExpansionConfig.TrendPosition.class)
								.formatValue(v -> Component.translatable(KEY + "client.trendPosition." + v.getSerializedName().toLowerCase(Locale.ROOT))))
						.build())
				.option(Option.<Boolean>createBuilder() // v1.55
						.name(Component.translatable(KEY + "client.helpHint"))
						.description(OptionDescription.of(Component.translatable(KEY + "client.helpHint.desc")))
						.binding(d.client.helpHint, () -> edit.client.helpHint, v -> edit.client.helpHint = v)
						.controller(TickBoxControllerBuilder::create)
						.build());

		return YetAnotherConfigLib.createBuilder()
				.title(Component.translatable(KEY + "title"))
				.categories(Stream.of(currency, priceCat, goods, recovery, distance, marketCat, wallet, notebook, bank, tradeCat, village,
						reputation, development, staff, other, client).map(tab -> tab(tab, parent)).toList())
				.save(this::save)
				.build();
	}

	/** Singleplayer: the integrated server reloads the file (same as {@code /aktradeex reload}). Remote: only client settings. */
	private void save() {
		if (serverLocked) {
			TradeExpansionConfig file = ConfigManager.read(ConfigManager.path());
			file.client = edit.client;
			ConfigManager.write(ConfigManager.path(), file);
			TradeExpansionConfig live = ConfigManager.copy(TradeExpansionConfig.get());
			live.client = edit.client;
			TradeExpansionConfig.set(live);
			return;
		}
		ConfigManager.save(edit);
		IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server != null) server.execute(() -> ServerConfig.reload(server));
	}

	/** Goods manager "Done": writes only the goods and consumables lists to the file and reloads (like {@link #save}). */
	private void saveGoodsLists() {
		TradeExpansionConfig file = ConfigManager.read(ConfigManager.path());
		file.goods = new TreeMap<>(edit.goods);
		file.consumables = new TradeExpansionConfig.Consumables();
		file.consumables.add = new ArrayList<>(edit.consumables.add);
		file.consumables.remove = new ArrayList<>(edit.consumables.remove);
		ConfigManager.save(file);
		IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server != null) server.execute(() -> ServerConfig.reload(server));
	}

	// ---- option helpers ----

	private static Tab category(String name) {
		return new Tab(name, new ArrayList<>());
	}

	/** One tab: its options in order. Which of them are shown, and under which headings, is decided at the end ({@link #tab}). */
	private record Tab(String name, List<Option<?>> options) {
		Tab option(Option<?> option) {
			options.add(option);
			return this;
		}
	}

	/** The setting an option edits ({@code quest.durationDays}; the entries of a list of numbers share one), or "" for a button. */
	private static String keyOf(Option<?> option) {
		if (option instanceof ButtonOption || !(option.name().getContents() instanceof TranslatableContents name)) return "";
		String[] parts = name.getKey().substring(KEY.length()).split("\\.");
		return parts[0] + "." + parts[1];
	}

	/**
	 * The most used settings only, with a button to the rest; or every setting, under headings that start folded when
	 * there is more than one (YACL's search opens them and looks through all tabs).
	 */
	private ConfigCategory tab(Tab tab, Screen parent) {
		ConfigCategory.Builder builder = ConfigCategory.createBuilder().name(Component.translatable(KEY + "category." + tab.name()));
		if (!all) {
			int hidden = 0;
			for (Option<?> option : tab.options()) {
				String key = keyOf(option);
				if (key.isEmpty() || SettingGuide.BASIC.contains(key)) builder.option(option);
				else hidden++;
			}
			if (hidden > 0) builder.option(showAll(tab, hidden, parent));
			return builder.build();
		}
		Map<String, List<Option<?>>> sections = new LinkedHashMap<>();
		for (Option<?> option : tab.options()) {
			String key = keyOf(option);
			if (key.isEmpty()) builder.option(option);
			else sections.computeIfAbsent(SettingGuide.section(key), k -> new ArrayList<>()).add(option);
		}
		if (sections.size() == 1) {
			sections.values().iterator().next().forEach(builder::option);
			return builder.build();
		}
		sections.forEach((name, options) -> builder.group(OptionGroup.createBuilder()
				.name(Component.translatable(KEY + "section." + name))
				.collapsed(true)
				.options(options)
				.build()));
		return builder.build();
	}

	/** Opens the screen again with every setting, on the same tab. Unsaved changes stay: they have to be saved or undone first. */
	private ButtonOption showAll(Tab tab, int hidden, Screen parent) {
		return ButtonOption.createBuilder()
				.name(Component.translatable(KEY + "show_all", hidden))
				.text(Component.translatable(KEY + "show_all.button"))
				.description(OptionDescription.of(Component.translatable(KEY + "show_all.desc")))
				.action((screen, option) -> {
					if (screen.pendingChanges()) {
						screen.setSaveButtonMessage(Component.translatable("yacl.gui.save_before_exit").withStyle(ChatFormatting.RED),
								Component.translatable("yacl.gui.save_before_exit.tooltip"));
						return;
					}
					YACLScreen full = (YACLScreen) new ConfigScreen(true).build(parent).generateScreen(parent);
					Minecraft.getInstance().gui.setScreen(full);
					for (int i = 0; i < full.config.categories().size(); i++) {
						if (full.config.categories().get(i).name().equals(Component.translatable(KEY + "category." + tab.name()))) {
							full.tabNavigationBar.selectTab(i, false);
							// The bar scrolls to a tab only when its button gets the focus.
							full.tabNavigationBar.setFocused(full.tabNavigationBar.children().get(i));
							full.tabNavigationBar.setFocused(null);
						}
					}
				})
				.build();
	}

	private OptionDescription description(String key) {
		Component text = Component.translatable(KEY + key + ".desc");
		if (serverLocked) {
			text = Component.empty().append(text).append("\n\n")
					.append(Component.translatable(KEY + "server_locked").withStyle(ChatFormatting.RED));
		}
		return OptionDescription.of(text);
	}

	/** Server-side options are grayed out while connected to a remote server. */
	private <T> Option<T> server(Option.Builder<T> builder) {
		return builder.available(!serverLocked).build();
	}

	private void thresholds(Tab category, String prefix, List<Integer> defaults, List<Integer> values) {
		for (int i = 0; i < 4; i++) {
			int index = i;
			category.option(intField(prefix + i, defaults.get(i), () -> values.get(index), v -> values.set(index, v), 0, 100000));
		}
	}

	private Option<Boolean> bool(String key, boolean def, Supplier<Boolean> get, Consumer<Boolean> set) {
		return server(Option.<Boolean>createBuilder()
				.name(Component.translatable(KEY + key))
				.description(description(key))
				.binding(def, get, set)
				.controller(TickBoxControllerBuilder::create));
	}

	private Option<Integer> intField(String key, int def, Supplier<Integer> get, Consumer<Integer> set, int min, int max) {
		return server(Option.<Integer>createBuilder()
				.name(Component.translatable(KEY + key))
				.description(description(key))
				.binding(def, get, set)
				.controller(o -> IntegerFieldControllerBuilder.create(o).range(min, max)));
	}

	private Option<Long> longField(String key, long def, Supplier<Long> get, Consumer<Long> set, long min, long max) {
		return server(Option.<Long>createBuilder()
				.name(Component.translatable(KEY + key))
				.description(description(key))
				.binding(def, get, set)
				.controller(o -> LongFieldControllerBuilder.create(o).range(min, max)));
	}

	private Option<String> stringField(String key, String def, Supplier<String> get, Consumer<String> set) {
		return server(Option.<String>createBuilder()
				.name(Component.translatable(KEY + key))
				.description(description(key))
				.binding(def, get, set)
				.controller(StringControllerBuilder::create));
	}

	/** "a, b , c" → [a, b, c] (empty entries dropped). */
	private static List<String> splitList(String value) {
		List<String> list = new ArrayList<>();
		for (String part : value.split(",")) {
			if (!part.isBlank()) list.add(part.trim());
		}
		return list;
	}

	private static String joinDoubles(List<Double> values) {
		return String.join(", ", values.stream().map(String::valueOf).toList());
	}

	/** "1.5, 2" → [1.5, 2.0]; entries that are not numbers are dropped (the validator corrects the rest). */
	private static List<Double> splitDoubles(String value) {
		List<Double> list = new ArrayList<>();
		for (String part : splitList(value)) {
			try {
				list.add(Double.parseDouble(part));
			} catch (NumberFormatException ignored) {
				// not a number
			}
		}
		return list;
	}

	private static String joinInts(List<Integer> values) {
		return String.join(", ", values.stream().map(String::valueOf).toList());
	}

	/** "2, 4" → [2, 4]; entries that are not numbers are dropped (the validator corrects the rest). */
	private static List<Integer> splitInts(String value) {
		List<Integer> list = new ArrayList<>();
		for (String part : splitList(value)) {
			try {
				list.add(Integer.parseInt(part));
			} catch (NumberFormatException ignored) {
				// not a number
			}
		}
		return list;
	}

	private Option<Double> doubleField(String key, double def, Supplier<Double> get, Consumer<Double> set, double min, double max) {
		return server(Option.<Double>createBuilder()
				.name(Component.translatable(KEY + key))
				.description(description(key))
				.binding(def, get, set)
				.controller(o -> DoubleFieldControllerBuilder.create(o).range(min, max)));
	}
}
