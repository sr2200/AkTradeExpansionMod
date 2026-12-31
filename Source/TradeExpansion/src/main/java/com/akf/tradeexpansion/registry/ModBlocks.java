package com.akf.tradeexpansion.registry;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.block.CompanyStatueBlock;
import com.akf.tradeexpansion.block.ConstructionMarkerBlock;
import com.akf.tradeexpansion.block.FacilitySignBlock;
import com.akf.tradeexpansion.block.MarketStallBlock;
import com.akf.tradeexpansion.block.ShopShelfBlock;
import com.akf.tradeexpansion.block.SignpostBlock;
import com.akf.tradeexpansion.block.StationBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

public final class ModBlocks {
	public static final MarketStallBlock MARKET_STALL = register("market_stall",
			new MarketStallBlock(BlockBehaviour.Properties.of()
					.setId(blockKey("market_stall"))
					.mapColor(MapColor.WOOD)
					.strength(2.5f)
					.sound(BlockSoundSets.WOOD)
					.noOcclusion()));

	/** N-4: core of a facility building / construction sign. Not obtainable as an item; cannot be pushed; drops nothing. */
	public static final FacilitySignBlock FACILITY_SIGN = registerBlock("facility_sign",
			new FacilitySignBlock(BlockBehaviour.Properties.of()
					.setId(blockKey("facility_sign"))
					.mapColor(MapColor.WOOD)
					.strength(2.0f, 6.0f)
					.sound(BlockSoundSets.WOOD)
					.pushReaction(PushReaction.IMMOVEABLE)
					.noOcclusion()
					.forceSolidOn() // no collision (v1.66), but water and lava must not wash it away
					.noLootTable()));

	/** N-5: building site stake, given on the development tab. */
	public static final ConstructionMarkerBlock CONSTRUCTION_MARKER = register("construction_marker",
			new ConstructionMarkerBlock(BlockBehaviour.Properties.of()
					.setId(blockKey("construction_marker"))
					.mapColor(MapColor.WOOD)
					.instabreak()
					.sound(BlockSoundSets.WOOD)
					.noOcclusion()
					.pushReaction(PushReaction.POPPED)));

	/** C-5: signpost of a trade route; cannot be pushed (its position is saved). Gives light like its lantern. */
	public static final SignpostBlock SIGNPOST = register("signpost",
			new SignpostBlock(BlockBehaviour.Properties.of()
					.setId(blockKey("signpost"))
					.mapColor(MapColor.WOOD)
					.strength(1.5f)
					.lightLevel(state -> 15)
					.sound(BlockSoundSets.WOOD)
					.noOcclusion()
					.pushReaction(PushReaction.IMMOVEABLE)));

	/** C-6 (v1.04): station of a railway, beside the rails within a market. */
	public static final StationBlock STATION = register("station",
			new StationBlock(BlockBehaviour.Properties.of()
					.setId(blockKey("station"))
					.mapColor(MapColor.METAL)
					.strength(1.5f, 6.0f)
					.sound(BlockSoundSets.METAL)
					.noOcclusion()));

	/** C-9 (v2.27): a railway laid by a station goes through these stakes; cannot be pushed (their positions are saved). */
	public static final com.akf.tradeexpansion.block.RailStakeBlock RAIL_STAKE = register("rail_stake",
			new com.akf.tradeexpansion.block.RailStakeBlock(BlockBehaviour.Properties.of()
					.setId(blockKey("rail_stake"))
					.mapColor(MapColor.WOOD)
					.strength(0.3f)
					.sound(BlockSoundSets.WOOD)
					.noOcclusion()
					.noCollision()
					.pushReaction(PushReaction.IMMOVEABLE)));

	/** AA (v1.28): the player's shop. Tough against explosions so that the goods are not scattered by a creeper. */
	public static final ShopShelfBlock SHOP_SHELF = register("shop_shelf",
			new ShopShelfBlock(BlockBehaviour.Properties.of()
					.setId(blockKey("shop_shelf"))
					.mapColor(MapColor.WOOD)
					.strength(2.5f, 1200.0f)
					.sound(BlockSoundSets.WOOD)
					.pushReaction(PushReaction.IMMOVEABLE)
					.noOcclusion()));

	/** AF-10 (v2.03): the statue of a company of the top rank, bought on the company page. Tough: it was expensive. */
	public static final CompanyStatueBlock COMPANY_STATUE = register("company_statue",
			new CompanyStatueBlock(BlockBehaviour.Properties.of()
					.setId(blockKey("company_statue"))
					.mapColor(MapColor.GOLD)
					.strength(2.0f, 1200.0f)
					.sound(BlockSoundSets.METAL)
					.pushReaction(PushReaction.IMMOVEABLE)
					.noOcclusion()));

	private ModBlocks() {
	}

	private static <T extends Block> T registerBlock(String name, T block) {
		return Registry.register(BuiltInRegistries.BLOCK, blockKey(name), block);
	}

	private static ResourceKey<Block> blockKey(String name) {
		return ResourceKey.create(Registries.BLOCK, TradeExpansion.id(name));
	}

	private static <T extends Block> T register(String name, T block) {
		Registry.register(BuiltInRegistries.BLOCK, blockKey(name), block);
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, TradeExpansion.id(name));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		return block;
	}

	public static void init() {
	}
}
