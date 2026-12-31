package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.board.BoardService;
import com.akf.tradeexpansion.board.PriceLookupService;
import com.akf.tradeexpansion.currency.ExchangeService;
import com.akf.tradeexpansion.currency.MintService;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.development.DevelopmentService;
import com.akf.tradeexpansion.freight.CoachService;
import com.akf.tradeexpansion.shop.ShopService;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.quest.QuestService;
import com.akf.tradeexpansion.staff.StaffRequests;
import com.akf.tradeexpansion.stocks.StockService;
import com.akf.tradeexpansion.trade.SellAllService;
import com.akf.tradeexpansion.trade.TradeService;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/**
 * Registers payload types (common side) and the server-side receivers.
 * S2C receivers live in the client source set.
 */
public final class ModPayloads {
	private ModPayloads() {
	}

	public static void init() {
		VersionCheck.init(); // F-2 (1.0): protocol check while joining
		PayloadTypeRegistry.clientboundPlay().register(MarketSnapshotS2C.TYPE, MarketSnapshotS2C.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TradeResultS2C.TYPE, TradeResultS2C.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ConfigSyncS2C.TYPE, ConfigSyncS2C.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(AccountS2C.TYPE, AccountS2C.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LotteryS2C.TYPE, LotteryS2C.CODEC); // X
		PayloadTypeRegistry.clientboundPlay().register(StocksS2C.TYPE, StocksS2C.CODEC); // Y
		PayloadTypeRegistry.serverboundPlay().register(StockRequestC2S.TYPE, StockRequestC2S.CODEC); // Y
		PayloadTypeRegistry.clientboundPlay().register(CompanyS2C.TYPE, CompanyS2C.CODEC); // AF
		PayloadTypeRegistry.serverboundPlay().register(CompanyRequestC2S.TYPE, CompanyRequestC2S.CODEC); // AF
		PayloadTypeRegistry.clientboundPlay().register(BoardS2C.TYPE, BoardS2C.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(VillagerPricesS2C.TYPE, VillagerPricesS2C.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ExchangeResultS2C.TYPE, ExchangeResultS2C.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ExchangeRequestC2S.TYPE, ExchangeRequestC2S.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(QuestResultS2C.TYPE, QuestResultS2C.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(MapAppraisalS2C.TYPE, MapAppraisalS2C.CODEC); // AB-20 (v1.62)
		PayloadTypeRegistry.clientboundPlay().register(AntiqueAppraisalS2C.TYPE, AntiqueAppraisalS2C.CODEC); // AB-21 (v1.65)
		PayloadTypeRegistry.serverboundPlay().register(BoardRequestC2S.TYPE, BoardRequestC2S.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(QuestDeliverC2S.TYPE, QuestDeliverC2S.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(QuestAcceptC2S.TYPE, QuestAcceptC2S.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(VillagerPaymentC2S.TYPE, VillagerPaymentC2S.CODEC); // H-3 (v1.94)
		PayloadTypeRegistry.serverboundPlay().register(MapBuyC2S.TYPE, MapBuyC2S.CODEC); // AB-14 (v1.44)
		PayloadTypeRegistry.serverboundPlay().register(MapSellC2S.TYPE, MapSellC2S.CODEC); // AB-20 (v1.62)
		PayloadTypeRegistry.serverboundPlay().register(AntiqueSellC2S.TYPE, AntiqueSellC2S.CODEC); // AB-21 (v1.65)
		PayloadTypeRegistry.serverboundPlay().register(RecoverC2S.TYPE, RecoverC2S.CODEC); // AB-25 (v1.75)
		PayloadTypeRegistry.serverboundPlay().register(AuctionBidC2S.TYPE, AuctionBidC2S.CODEC); // AE (v1.59)
		PayloadTypeRegistry.serverboundPlay().register(CargoDeliverC2S.TYPE, CargoDeliverC2S.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SellAllC2S.TYPE, SellAllC2S.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(TradeRequestC2S.TYPE, TradeRequestC2S.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(BankRequestC2S.TYPE, BankRequestC2S.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(WalletWithdrawC2S.TYPE, WalletWithdrawC2S.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(DevelopmentRequestC2S.TYPE, DevelopmentRequestC2S.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(DevelopmentResultS2C.TYPE, DevelopmentResultS2C.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TradableItemsS2C.TYPE, TradableItemsS2C.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PriceLookupC2S.TYPE, PriceLookupC2S.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PriceLookupS2C.TYPE, PriceLookupS2C.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(StaffRequestC2S.TYPE, StaffRequestC2S.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(StaffS2C.TYPE, StaffS2C.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(MintRequestC2S.TYPE, MintRequestC2S.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(MintResultS2C.TYPE, MintResultS2C.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(NotebookS2C.TYPE, NotebookS2C.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(NotebookRequestC2S.TYPE, NotebookRequestC2S.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CoachS2C.TYPE, CoachS2C.CODEC); // C-8
		PayloadTypeRegistry.serverboundPlay().register(CoachRideC2S.TYPE, CoachRideC2S.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(RailWorkS2C.TYPE, RailWorkS2C.CODEC); // C-9
		PayloadTypeRegistry.serverboundPlay().register(RailWorkC2S.TYPE, RailWorkC2S.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ShopS2C.TYPE, ShopS2C.CODEC); // AA
		PayloadTypeRegistry.serverboundPlay().register(ShopRequestC2S.TYPE, ShopRequestC2S.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ShopBuyS2C.TYPE, ShopBuyS2C.CODEC); // AA-4
		PayloadTypeRegistry.serverboundPlay().register(ShopBuyC2S.TYPE, ShopBuyC2S.CODEC);

		// Handlers run on the server thread, so trades never race each other (F-2).
		ServerPlayNetworking.registerGlobalReceiver(TradeRequestC2S.TYPE,
				(payload, context) -> TradeService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(BankRequestC2S.TYPE,
				(payload, context) -> BankService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(StockRequestC2S.TYPE,
				(payload, context) -> StockService.handle(context.player(), payload)); // Y
		ServerPlayNetworking.registerGlobalReceiver(CompanyRequestC2S.TYPE,
				(payload, context) -> com.akf.tradeexpansion.company.CompanyService.handle(context.player(), payload)); // AF
		ServerPlayNetworking.registerGlobalReceiver(ExchangeRequestC2S.TYPE,
				(payload, context) -> ExchangeService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(BoardRequestC2S.TYPE,
				(payload, context) -> BoardService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(QuestDeliverC2S.TYPE,
				(payload, context) -> QuestService.deliver(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(SellAllC2S.TYPE,
				(payload, context) -> SellAllService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(VillagerPaymentC2S.TYPE,
				(payload, context) -> com.akf.tradeexpansion.villager.VillagerCoins.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(QuestAcceptC2S.TYPE,
				(payload, context) -> QuestService.accept(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(MapBuyC2S.TYPE,
				(payload, context) -> com.akf.tradeexpansion.adventure.MapShop.buy(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(MapSellC2S.TYPE,
				(payload, context) -> com.akf.tradeexpansion.adventure.SurveyShop.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(AntiqueSellC2S.TYPE,
				(payload, context) -> com.akf.tradeexpansion.adventure.AntiqueShop.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(RecoverC2S.TYPE,
				(payload, context) -> com.akf.tradeexpansion.adventure.RecoveryService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(AuctionBidC2S.TYPE,
				(payload, context) -> com.akf.tradeexpansion.board.AuctionService.bid(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(CargoDeliverC2S.TYPE,
				(payload, context) -> QuestService.deliverCargo(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(WalletWithdrawC2S.TYPE,
				(payload, context) -> WalletService.withdraw(context.player(), payload.offhand(), payload.coin(), payload.count()));
		ServerPlayNetworking.registerGlobalReceiver(DevelopmentRequestC2S.TYPE,
				(payload, context) -> DevelopmentService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(PriceLookupC2S.TYPE,
				(payload, context) -> PriceLookupService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(StaffRequestC2S.TYPE,
				(payload, context) -> StaffRequests.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(MintRequestC2S.TYPE,
				(payload, context) -> MintService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(NotebookRequestC2S.TYPE,
				(payload, context) -> LedgerService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(CoachRideC2S.TYPE,
				(payload, context) -> CoachService.ride(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(RailWorkC2S.TYPE,
				(payload, context) -> com.akf.tradeexpansion.railway.RailBuilder.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(ShopRequestC2S.TYPE,
				(payload, context) -> ShopService.handle(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(ShopBuyC2S.TYPE,
				(payload, context) -> ShopService.buy(context.player(), payload));
	}
}
