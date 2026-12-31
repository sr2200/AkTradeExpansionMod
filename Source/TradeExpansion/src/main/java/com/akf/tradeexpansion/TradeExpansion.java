package com.akf.tradeexpansion;

import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.command.TradeExpansionCommand;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.ServerConfig;
import com.akf.tradeexpansion.crafting.EmeraldCoinRecipe;
import com.akf.tradeexpansion.crafting.MintingRecipe;
import com.akf.tradeexpansion.currency.StartingMoney;
import com.akf.tradeexpansion.data.DataReloadListener;
import com.akf.tradeexpansion.development.FacilityBuilder;
import com.akf.tradeexpansion.event.EventService;
import com.akf.tradeexpansion.freight.CoachService;
import com.akf.tradeexpansion.loot.CoinDrops;
import com.akf.tradeexpansion.lottery.LotteryService;
import com.akf.tradeexpansion.market.FriendshipService;
import com.akf.tradeexpansion.market.PlacementGuide;
import com.akf.tradeexpansion.market.RailService;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.market.ResidentService;
import com.akf.tradeexpansion.market.SignpostHint;
import com.akf.tradeexpansion.network.ModPayloads;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.registry.ModBlockEntities;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.registry.ModCreativeTab;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.registry.ModEntities;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.registry.ModMenus;
import com.akf.tradeexpansion.registry.ModSounds;
import com.akf.tradeexpansion.staff.StaffService;
import com.akf.tradeexpansion.stocks.StockService;
import com.akf.tradeexpansion.weather.WeatherService;
import com.akf.tradeexpansion.worldgen.VillageStalls;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TradeExpansion implements ModInitializer {
	public static final String MOD_ID = "ak_trade_expansion";

	/** Log lines are prefixed with [TradeExpansion]. */
	public static final Logger LOGGER = LoggerFactory.getLogger("TradeExpansion");

	@Override
	public void onInitialize() {
		ConfigManager.load();
		ModDataComponents.init();
		ModItems.init();
		ModEntities.init();
		ModBlocks.init();
		ModSounds.init();
		ModBlockEntities.init();
		ModMenus.init();
		ModCreativeTab.init();
		ModPayloads.init();
		StartingMoney.register(); // E-2: currency.startingMoney on the first join
		Reputation.register(); // M: hurting villagers / traders lowers the reputation
		FacilityBuilder.register(); // N-4 / N-5: constructions, signs, protection
		StaffService.register(); // Q: hired staff work with the market clock
		LedgerService.register(); // T: the merchant's ledger and the morning report
		WeatherService.register(); // U: the weather moves the market
		EventService.register(); // V: market events
		RailService.register(); // C-6: railways
		CoachService.register(); // C-8: the coach
		LotteryService.register(); // X: the lottery draws
		StockService.register(); // Y: guild share prices
		com.akf.tradeexpansion.company.CompanyService.register(); // AF: the players' companies
		ResidentService.register(); // Z: named residents
		com.akf.tradeexpansion.market.MarketFactory.register(); // D-4 (v1.86): staple goods for older worlds
		com.akf.tradeexpansion.market.SettlementService.register(); // AD (v1.54): settlements founded with a permit
		FriendshipService.register(); // Z-3: friends among the residents
		TradeAdvancements.init(); // R: advancement trigger and checks on join
		EmeraldCoinRecipe.init();
		MintingRecipe.init();
		CoinDrops.init();
		com.akf.tradeexpansion.loot.AncientCoins.init(); // AB-9 (v1.37): ancient coins in ruins
		com.akf.tradeexpansion.adventure.ProvenanceService.init(); // AB-19 (v1.82): clears old records while they are off
		com.akf.tradeexpansion.market.HaulDemand.init(); // AB-16 (v1.47)
		com.akf.tradeexpansion.market.VillageWork.init();
		com.akf.tradeexpansion.market.SpecialtyPrices.init(); // W-3: the markets are forgotten when the server stops
		AdventureService.init(); // AB (v1.35): bounty kills and explorers entering their structure
		com.akf.tradeexpansion.staff.ExplorerSites.init(); // Q-7 (v1.68): looks for the sites near the markets
		com.akf.tradeexpansion.adventure.ExpeditionService.init(); // AB-22 (v1.71): resource worlds of AK Spare Earth
		com.akf.tradeexpansion.adventure.RecoveryService.init(); // AB-25 (v1.75): things lost there
		com.akf.tradeexpansion.adventure.MapShop.init(); // AB-14 (v1.44): the day's map offers are forgotten when the server stops
		com.akf.tradeexpansion.railway.RailBuilder.init(); // C-9 (v2.27): railways laid by a station
		com.akf.tradeexpansion.board.AuctionService.init(); // AE (v1.59): auctions on the board
		com.akf.tradeexpansion.adventure.ReliefService.init(); // AB-7 (v1.36): villagers dying make a village call for relief
		com.akf.tradeexpansion.adventure.CollectorRequests.init(); // AB-9 (v1.37): the collector's requests
		VillagerTradeToggle.init();
		VillageStalls.init();
		PlacementGuide.init();
		SignpostHint.init(); // C-5 (v1.10)
		DataReloadListener.init();
		ServerConfig.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> TradeExpansionCommand.register(dispatcher));

		LOGGER.info("AK Trade Expansion initialized");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
