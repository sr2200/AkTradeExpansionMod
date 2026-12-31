package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.CoachS2C;
import com.akf.tradeexpansion.network.ShopBuyS2C;
import com.akf.tradeexpansion.network.ShopS2C;
import com.akf.tradeexpansion.network.ConfigSyncS2C;
import com.akf.tradeexpansion.network.DevelopmentResultS2C;
import com.akf.tradeexpansion.network.ExchangeResultS2C;
import com.akf.tradeexpansion.network.LotteryS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.MintResultS2C;
import com.akf.tradeexpansion.network.NotebookS2C;
import com.akf.tradeexpansion.network.PriceLookupS2C;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.network.TradableItemsS2C;
import com.akf.tradeexpansion.network.TradeResultS2C;
import com.akf.tradeexpansion.network.VersionCheck;
import com.akf.tradeexpansion.network.VillagerPricesS2C;
import com.akf.tradeexpansion.villager.VillagerCoins;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/** S2C receivers (design 4-2: only the receiving side lives in the client source set). */
public final class ClientNetworkHandlers {
	private ClientNetworkHandlers() {
	}

	/** The settings and the market clock offset are a server's ({@link ConfigSyncS2C}), not this client's own file. */
	private static boolean serverSettings;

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
		ClientPlayNetworking.registerGlobalReceiver(LotteryS2C.TYPE, (payload, context) -> { // X
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onLottery(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(StocksS2C.TYPE, (payload, context) -> { // Y
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onStocks(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.CompanyS2C.TYPE, (payload, context) -> { // AF
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onCompany(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BoardS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onBoard(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(StaffS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onStaff(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.MapAppraisalS2C.TYPE, (payload, context) -> { // AB-20 (v1.62)
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onMapAppraisal(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.AntiqueAppraisalS2C.TYPE, (payload, context) -> { // AB-21 (v1.65)
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onAntiqueAppraisal(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(QuestResultS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onQuestResult(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(DevelopmentResultS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onDevelopmentResult(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(ExchangeResultS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onExchangeResult(payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(MintResultS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof MarketScreen screen) {
				screen.onMintResult(payload);
			}
		});
		// Server settings needed for previews (design G); local settings come back on disconnect.
		// Stage 14a (design H): coin prices of the villager trade screen; an empty array means coin trades are off.
		ClientPlayNetworking.registerGlobalReceiver(VillagerPricesS2C.TYPE, (payload, context) -> {
			java.util.UUID id = context.player().getUUID();
			VillagerCoins.setPaysEmeralds(context.player(), payload.payEmeralds());
			if (payload.prices().length == 0) VillagerCoins.clear(id);
			else VillagerCoins.put(id, new VillagerCoins.Prices(payload.containerId(), payload.prices(), payload.emeralds(),
					payload.cardBalance(), payload.cardFeeFree()));
			if (context.player().containerMenu instanceof net.minecraft.world.inventory.MerchantMenu menu) menu.updateSellItem();
		});
		// F-2 (1.0): answer the server's version check with this client's protocol (the server compares them).
		net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking.registerGlobalReceiver(VersionCheck.TYPE,
				(payload, context) -> context.responseSender().sendPacket(VersionCheck.ours()));
		ClientPlayNetworking.registerGlobalReceiver(ConfigSyncS2C.TYPE, (payload, context) -> {
			payload.applyOnClient();
			serverSettings = true;
		});
		// T (v0.81): the merchant's notebook (opened by using it; refreshed after its switch is changed)
		ClientPlayNetworking.registerGlobalReceiver(NotebookS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof NotebookScreen screen) screen.update(payload);
			else if (payload.open()) context.client().gui.setScreen(new NotebookScreen(payload));
		});
		// C-9 (v2.27): laying a railway (opened from the coach screen)
		ClientPlayNetworking.registerGlobalReceiver(com.akf.tradeexpansion.network.RailWorkS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof RailWorkScreen screen) screen.update(payload);
			else if (payload.open()) context.client().gui.setScreen(new RailWorkScreen(payload));
		});
		// C-8 (v1.08): the coach (opened at a station block; refreshed when a ride was refused; closed on arrival)
		ClientPlayNetworking.registerGlobalReceiver(CoachS2C.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof CoachScreen screen) {
				if (payload.close()) screen.onClose();
				else screen.update(payload);
			} else if (payload.open()) {
				context.client().gui.setScreen(new CoachScreen(payload));
			}
		});
		// AA (v1.28): the shop shelf's view
		ClientPlayNetworking.registerGlobalReceiver(ShopS2C.TYPE, (payload, context) -> ShopScreen.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(ShopBuyS2C.TYPE, (payload, context) -> ShopBuyScreen.receive(payload)); // AA-4
		// I (v0.47): recipe viewer pages
		ClientPlayNetworking.registerGlobalReceiver(TradableItemsS2C.TYPE,
				(payload, context) -> PriceLookupCache.setTradable(payload));
		ClientPlayNetworking.registerGlobalReceiver(PriceLookupS2C.TYPE,
				(payload, context) -> PriceLookupCache.put(payload));
		// The disconnect event may come on the network thread: the caches (and the recipe viewers PriceLookupCache tells,
		// JEI refuses calls from other threads) are changed on the client thread.
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(ClientNetworkHandlers::left));
		// Leaving a dedicated server by "Disconnect" drops the connection before it handles its own closing, and then the
		// disconnect event may never come (seen in the client game test 13-2): the server's settings would stay, and the
		// settings screen of the title screen would save them into this client's file. With no connection left, the own
		// settings come back.
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (serverSettings && client.getConnection() == null) left();
		});
	}

	/** The client left the server: caches emptied, this client's own settings and market clock again. */
	private static void left() {
		ClientMarketCache.clear();
		PriceLookupCache.clear();
		ConfigManager.load();
		MarketClock.setClientOffset(0);
		serverSettings = false;
	}
}
