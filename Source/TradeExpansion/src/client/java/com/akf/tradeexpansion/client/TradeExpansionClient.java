package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.entity.HiredHandEntity;
import com.akf.tradeexpansion.entity.TraderEntity;
import com.akf.tradeexpansion.item.WalletItem;
import com.akf.tradeexpansion.menu.MarketLayout;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.menu.ShopBuyMenu;
import com.akf.tradeexpansion.menu.ShopMenu;
import com.akf.tradeexpansion.registry.ModEntities;
import com.akf.tradeexpansion.registry.ModMenus;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionResult;

public class TradeExpansionClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// 26.4: menu screens and entity renderers go into the client registries (Fabric API keeps them open until init).
		Registry.register(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(ModMenus.MARKET),
				(MenuScreens.ScreenConstructor<MarketMenu, MarketScreen>) MarketScreen::new);
		Registry.register(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(ModMenus.SHOP),
				(MenuScreens.ScreenConstructor<ShopMenu, ShopScreen>) ShopScreen::new); // AA
		Registry.register(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(ModMenus.SHOP_BUY),
				(MenuScreens.ScreenConstructor<ShopBuyMenu, ShopBuyScreen>) ShopBuyScreen::new); // AA-4
		// A-4 (v0.33): the trade screen grows with the window (decided when it opens).
		MarketMenu.clientLayout = () -> {
			com.mojang.blaze3d.platform.Window window = net.minecraft.client.Minecraft.getInstance().getWindow();
			return MarketLayout.fit(window.getGuiScaledWidth(), window.getGuiScaledHeight());
		};
		Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(ModEntities.TRADER),
				(EntityRendererProvider<TraderEntity>) TraderRenderer::new);
		Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(ModEntities.HIRED_HAND),
				(EntityRendererProvider<HiredHandEntity>) HiredHandRenderer::new); // Q-6
		ClientNetworkHandlers.init();
		ItemTooltips.init();

		// Using a wallet opens its screen on the client (E-6); the server side of the use does nothing.
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide() && player.getItemInHand(hand).getItem() instanceof WalletItem) {
				Minecraft.getInstance().gui.setScreen(new WalletScreen(hand));
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}
}
