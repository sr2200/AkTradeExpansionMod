package com.akf.tradeexpansion.registry;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.menu.ShopBuyMenu;
import com.akf.tradeexpansion.menu.ShopMenu;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

public final class ModMenus {
	public static final ExtendedMenuType<MarketMenu, MarketMenu.OpenData> MARKET = Registry.register(
			BuiltInRegistries.MENU, TradeExpansion.id("market"),
			new ExtendedMenuType<>(MarketMenu::new, MarketMenu.OpenData.STREAM_CODEC));

	/** AA (v1.28): the shop shelf. */
	public static final ExtendedMenuType<ShopMenu, ShopMenu.OpenData> SHOP = Registry.register(
			BuiltInRegistries.MENU, TradeExpansion.id("shop"),
			new ExtendedMenuType<>(ShopMenu::new, ShopMenu.OpenData.STREAM_CODEC));

	/** AA-4 (v1.29): another player buying from a shop shelf. */
	public static final ExtendedMenuType<ShopBuyMenu, ShopMenu.OpenData> SHOP_BUY = Registry.register(
			BuiltInRegistries.MENU, TradeExpansion.id("shop_buy"),
			new ExtendedMenuType<>(ShopBuyMenu::new, ShopMenu.OpenData.STREAM_CODEC));

	private ModMenus() {
	}

	public static void init() {
	}
}
