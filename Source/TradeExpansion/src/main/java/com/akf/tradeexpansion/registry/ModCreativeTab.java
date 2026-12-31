package com.akf.tradeexpansion.registry;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.item.SpecialtyItem;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

public final class ModCreativeTab {
	public static final ResourceKey<CreativeModeTab> KEY = ResourceKey.create(Registries.CREATIVE_MODE_TAB, TradeExpansion.id("main"));

	private ModCreativeTab() {
	}

	public static void init() {
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, KEY, FabricCreativeModeTab.builder()
				.title(Component.translatable("itemGroup.ak_trade_expansion"))
				.icon(() -> new ItemStack(ModItems.GOLD_COIN))
				.displayItems((parameters, output) -> {
					output.accept(ModBlocks.MARKET_STALL);
					output.accept(ModBlocks.SIGNPOST);
					output.accept(ModBlocks.RAIL_STAKE);
					output.accept(ModBlocks.STATION);
					output.accept(ModBlocks.SHOP_SHELF);
					output.accept(ModBlocks.COMPANY_STATUE); // AF-10
					for (CoinType type : CoinType.values()) {
						output.accept(ModItems.coin(type));
					}
					output.accept(ModItems.EMERALD_COIN);
					output.accept(ModItems.ANCIENT_COIN);
					ModItems.ANTIQUES.forEach(output::accept); // AB-15
					output.accept(ModItems.WALLET);
					output.accept(ModItems.MERCHANT_NOTEBOOK);
					output.accept(ModItems.WAYBILL);
					output.accept(ModItems.SETTLEMENT_PERMIT); // AD (v1.54)
					if (Expeditions.installed()) output.accept(ModItems.EXPEDITION_PERMIT); // AB-22 (v1.71)
					if (Expeditions.installed()) output.accept(ModItems.EXPEDITION_INSURANCE); // AB-25 (v1.75)
					output.accept(ModItems.SCRATCH_CARD);
					SpecialtyItem.ALL.forEach(output::accept); // W-3
					output.accept(ModEntities.TRADER_SPAWN_EGG);
				})
				.build());
	}
}
