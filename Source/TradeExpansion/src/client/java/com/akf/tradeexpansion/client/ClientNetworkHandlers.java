package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.ConfigSyncS2C;
import com.akf.tradeexpansion.network.ExchangeResultS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.network.TradeResultS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** S2C receivers (design 4-2: only the receiving side lives in the client source set). */
public final class ClientNetworkHandlers {
	private ClientNetworkHandlers() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(MarketSnapshotS2C.TYPE, (payload, context) -> {
			ClientMarketCache.put(payload);
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onSnapshot(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(TradeResultS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onResult(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(AccountS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onAccount(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.LotteryS2C.TYPE, (payload, context) -> { // X
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onLottery(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.StocksS2C.TYPE, (payload, context) -> { // Y
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onStocks(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BoardS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onBoard(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.StaffS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onStaff(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(QuestResultS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onQuestResult(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.DevelopmentResultS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onDevelopmentResult(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(ExchangeResultS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onExchangeResult(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.MintResultS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onMintResult(payload);
			}
		});
		// Server settings needed for previews (design G); local settings come back on disconnect.
		// Stage 14a (design H): coin prices of the villager trade screen; an empty array means coin trades are off.
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.VillagerPricesS2C.TYPE, (payload, context) -> {
			java.util.UUID id = context.player().getUUID();
			if (payload.prices().length == 0) com.akf.tradeexpansion.villager.VillagerCoins.clear(id);
			else com.akf.tradeexpansion.villager.VillagerCoins.put(id, new com.akf.tradeexpansion.villager.VillagerCoins.Prices(payload.containerId(), payload.prices(), payload.emeralds(),
					payload.cardBalance(), payload.cardFeeFree()));
			if (context.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu) menu.updateSellItem();
		});
		ClientPlayNetworking.registerGlobalReceiver(ConfigSyncS2C.TYPE, (payload, context) -> payload.applyOnClient());
		// T (v0.81): the merchant's notebook (opened by using it; refreshed after its switch is changed)
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.NotebookS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof NotebookScreen screen) screen.update(payload);
			else if (payload.open()) context.client().gui.setScreen(new NotebookScreen(payload));
		});
		// C-8 (v1.08): the coach (opened at a station block; refreshed when a ride was refused; closed on arrival)
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.CoachS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof CoachScreen screen) {
				if (payload.close()) screen.onClose();
				else screen.update(payload);
			} else if (payload.open()) {
				context.client().gui.setScreen(new CoachScreen(payload));
			}
		});
		// I (v0.47): recipe viewer pages
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.TradableItemsS2C.TYPE,
				(payload, context) -> PriceLookupCache.setTradable(payload));
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.PriceLookupS2C.TYPE,
				(payload, context) -> PriceLookupCache.put(payload));
		// The disconnect event may come on the network thread: the caches (and the recipe viewers PriceLookupCache tells,
		// JEI refuses calls from other threads) are changed on the client thread.
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			ClientMarketCache.clear();
			PriceLookupCache.clear();
			ConfigManager.load();
			com.akf.tradeexpansion.market.MarketClock.setClientOffset(0);
		}));
	}
}
