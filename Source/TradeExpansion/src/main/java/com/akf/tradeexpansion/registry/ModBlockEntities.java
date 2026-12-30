package com.akf.tradeexpansion.registry;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.block.CompanyStatueBlockEntity;
import com.akf.tradeexpansion.block.MarketStallBlockEntity;
import com.akf.tradeexpansion.block.ShopShelfBlockEntity;
import com.akf.tradeexpansion.block.StationBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
	public static final BlockEntityType<MarketStallBlockEntity> MARKET_STALL = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE, TradeExpansion.id("market_stall"),
			FabricBlockEntityTypeBuilder.create(MarketStallBlockEntity::new, ModBlocks.MARKET_STALL).build());

	/** C-6: the station block looks for minecarts. */
	public static final BlockEntityType<StationBlockEntity> STATION = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE, TradeExpansion.id("station"),
			FabricBlockEntityTypeBuilder.create(StationBlockEntity::new, ModBlocks.STATION).build());

	/** AA (v1.28): the shop shelf's goods, prices and takings. */
	public static final BlockEntityType<ShopShelfBlockEntity> SHOP_SHELF = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE, TradeExpansion.id("shop_shelf"),
			FabricBlockEntityTypeBuilder.create(ShopShelfBlockEntity::new, ModBlocks.SHOP_SHELF).build());

	/** AF-10 (v2.03): whose statue it is. */
	public static final BlockEntityType<CompanyStatueBlockEntity> COMPANY_STATUE = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE, TradeExpansion.id("company_statue"),
			FabricBlockEntityTypeBuilder.create(CompanyStatueBlockEntity::new, ModBlocks.COMPANY_STATUE).build());

	private ModBlockEntities() {
	}

	public static void init() {
	}
}
