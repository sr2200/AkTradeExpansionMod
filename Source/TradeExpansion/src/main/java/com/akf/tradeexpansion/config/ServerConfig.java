package com.akf.tradeexpansion.config;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.board.PriceLookupService;
import com.akf.tradeexpansion.shop.ShopService;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.ConfigSyncS2C;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;

/**
 * Server-side handling of the settings: coin ratio lock (E-4), client sync (G), {@code /aktradeex reload}.
 */
public final class ServerConfig {
	private ServerConfig() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(ServerConfig::applyWorldRatios);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			GoodsCatalog.setRegistries(server.registryAccess());
			ShopService.clearEstimates(); // AA: another world may have other recipes
		});
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			GoodsCatalog.setRegistries(server.registryAccess());
			PriceLookupService.broadcastTradableItems(server); // I (v0.47): recipe viewer pages
			ShopService.clearEstimates(); // AA: recipes and goods prices may have changed
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			sender.sendPacket(ConfigSyncS2C.fromServer(server));
			sender.sendPacket(PriceLookupService.tradableItems());
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PriceLookupService.forget(handler.getPlayer().getUUID()));
	}

	/** Re-reads the config file, applies it and pushes the synced values to every player. */
	public static void reload(MinecraftServer server) {
		ConfigManager.load();
		applyWorldRatios(server);
		sync(server);
		PriceLookupService.broadcastTradableItems(server); // goods overrides of the config file may have changed
		ShopService.clearEstimates();
		// command.permissionLevel may have changed: which commands a client completes comes with the command tree.
		for (ServerPlayer player : server.getPlayerList().getPlayers()) server.getCommands().sendCommands(player);
		TradeExpansion.LOGGER.info("Reloaded {}", ConfigManager.path());
	}

	/** Pushes the synced values (settings, clock offset) to every player. */
	public static void sync(MinecraftServer server) {
		ConfigSyncS2C sync = ConfigSyncS2C.fromServer(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, sync);
		}
	}

	/**
	 * E-4: coin ratios are fixed at 10 since 1.0 (the settings currency.ratios and ratioLocked were removed).
	 * A world saved with other ratios (from those settings) keeps them, so coins already held keep their value.
	 */
	private static void applyWorldRatios(MinecraftServer server) {
		int[] saved = MarketRegistry.get(server).currencyRatios();
		if (!Arrays.equals(saved, CoinType.DEFAULT_RATIOS)) {
			TradeExpansion.LOGGER.info("This world keeps its coin ratios {}", Arrays.toString(saved));
		}
		CoinType.setRatios(saved);
	}
}
