package com.akf.tradeexpansion.registry;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.item.BankCardItem;
import com.akf.tradeexpansion.item.CargoCrateItem;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.item.EmeraldCoinItem;
import com.akf.tradeexpansion.item.LotteryTicketItem;
import com.akf.tradeexpansion.item.MerchantNotebookItem;
import com.akf.tradeexpansion.item.ScratchCardItem;
import com.akf.tradeexpansion.item.SpecialtyItem;
import com.akf.tradeexpansion.item.WalletItem;
import com.akf.tradeexpansion.item.WaybillItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;

public final class ModItems {
	private static final Map<CoinType, CoinItem> COINS = new EnumMap<>(CoinType.class);

	public static final CoinItem COPPER_COIN = registerCoin(CoinType.COPPER);
	public static final CoinItem IRON_COIN = registerCoin(CoinType.IRON);
	public static final CoinItem GOLD_COIN = registerCoin(CoinType.GOLD);
	public static final CoinItem DIAMOND_COIN = registerCoin(CoinType.DIAMOND);
	public static final CoinItem NETHERITE_COIN = registerCoin(CoinType.NETHERITE);

	/** Token coin of design E-5 (not part of the wallet). */
	public static final EmeraldCoinItem EMERALD_COIN = register("emerald_coin", EmeraldCoinItem::new, 64);

	/** AB-9 (v1.37): ancient coin, found in ruins. Not money: markets buy it as goods, collectors pay more for it. */
	public static final Item ANCIENT_COIN = register("ancient_coin", p -> new Item(p.rarity(Rarity.UNCOMMON)), 64);

	/**
	 * AB-15 (v1.45): antiques of the old peoples, found in the ruins of their land. Not money: markets near their
	 * land buy them as relics (AB-13), collectors pay more for them.
	 */
	public static final Item ANTIQUE_GOBLET = antique("antique_goblet");
	public static final Item ANTIQUE_NECKLACE = antique("antique_necklace");
	public static final Item ANTIQUE_FIGURINE = antique("antique_figurine");
	public static final Item ANTIQUE_MASK = antique("antique_mask");
	/** AB-21 (v1.65): two rarer antiques of each people, so that each age makes a set of three. */
	public static final Item ANTIQUE_SCARAB = antique("antique_scarab");
	public static final Item ANTIQUE_TABLET = antique("antique_tablet");
	public static final Item ANTIQUE_CONCH = antique("antique_conch");
	public static final Item ANTIQUE_COMPASS = antique("antique_compass");
	public static final Item ANTIQUE_BELL = antique("antique_bell");
	public static final Item ANTIQUE_LAMP = antique("antique_lamp");
	public static final Item ANTIQUE_KEY = antique("antique_key");
	public static final Item ANTIQUE_ORB = antique("antique_orb");
	/** AB-21: how many antiques make a set. */
	public static final int ANTIQUE_KINDS = 3;
	/** AB-21: the antiques by age (Sand Kingdom, Sea Folk, Trail Folk, Deep City), {@link #ANTIQUE_KINDS} each. */
	public static final java.util.List<java.util.List<Item>> ANTIQUE_AGES = java.util.List.of(
			java.util.List.of(ANTIQUE_GOBLET, ANTIQUE_SCARAB, ANTIQUE_TABLET),
			java.util.List.of(ANTIQUE_NECKLACE, ANTIQUE_CONCH, ANTIQUE_COMPASS),
			java.util.List.of(ANTIQUE_FIGURINE, ANTIQUE_BELL, ANTIQUE_LAMP),
			java.util.List.of(ANTIQUE_MASK, ANTIQUE_KEY, ANTIQUE_ORB));
	/** AB-15: every antique, age by age. */
	public static final java.util.List<Item> ANTIQUES = ANTIQUE_AGES.stream().flatMap(java.util.List::stream).toList();

	/** Wallet (E-6) and bank card (E-8). */
	public static final WalletItem WALLET = register("wallet", WalletItem::new, 1);
	public static final BankCardItem BANK_CARD = register("bank_card", BankCardItem::new, 1);

	/** J-2 (v0.35): a transport request's goods, carried from one market to another. Not craftable, cannot be opened. */
	public static final CargoCrateItem CARGO_CRATE = register("cargo_crate", CargoCrateItem::new, 1);

	/** T (v0.81): the merchant's notebook (the player's ledger and price notes). */
	public static final MerchantNotebookItem MERCHANT_NOTEBOOK = register("merchant_notebook", MerchantNotebookItem::new, 1);

	/** AD (v1.54): settlement permit, bought at markets; a stall placed where nobody lives founds a settlement with it. */
	public static final Item SETTLEMENT_PERMIT = register("settlement_permit", p -> new com.akf.tradeexpansion.item.SettlementPermitItem(p.rarity(Rarity.UNCOMMON)), 16);

	/** AB-22 (v1.71): expedition permit, sold where AK Spare Earth is installed; takes its holder to the resource world. */
	public static final Item EXPEDITION_PERMIT = register("expedition_permit", p -> new com.akf.tradeexpansion.item.ExpeditionPermitItem(p.rarity(Rarity.UNCOMMON)), 16);
	/** AB-25 (v1.75): kept in the inventory: things lost by dying in a resource world are kept safe (uses one). */
	public static final Item EXPEDITION_INSURANCE = register("expedition_insurance", p -> new Item(p.rarity(Rarity.UNCOMMON)), 16);

	/** C-7: waybill (put in a chest minecart: delivers cargo crates and sells goods at stations). */
	public static final WaybillItem WAYBILL = register("waybill", WaybillItem::new, 16);

	/** X: lottery tickets (one per purchase, with its numbers) and scratch cards. */
	public static final LotteryTicketItem LOTTERY_TICKET = register("lottery_ticket", LotteryTicketItem::new, 1);
	public static final ScratchCardItem SCRATCH_CARD = register("scratch_card", ScratchCardItem::new, 64);

	/** W-3: regional specialties (stocked only at markets of their origin, see the data pack's specialty files). */
	public static final SpecialtyItem SPICE = specialty("spice", "desert");
	public static final SpecialtyItem CHEESE = specialty("cheese", "plains");
	public static final SpecialtyItem DYED_CLOTH = specialty("dyed_cloth", "savanna");
	public static final SpecialtyItem FUR = specialty("fur", "snowy");
	public static final SpecialtyItem BERRY_JAM = specialty("berry_jam", "taiga");
	public static final SpecialtyItem COFFEE_BEANS = specialty("coffee_beans", "jungle");
	public static final SpecialtyItem HERBS = specialty("herbs", "swamp");
	public static final SpecialtyItem PEARL = specialty("pearl", "coast");
	/** v1.40: specialties of the Nether and the End, bought high in the Overworld (merchant.specialtyOtherDimensionMultiplier). */
	public static final SpecialtyItem BLAZE_PEPPER = specialty("blaze_pepper", "nether");
	public static final SpecialtyItem CRIMSON_TRUFFLE = specialty("crimson_truffle", "nether");
	public static final SpecialtyItem CHORUS_CANDY = specialty("chorus_candy", "end");
	public static final SpecialtyItem ENDER_GLASS = specialty("ender_glass", "end");

	private ModItems() {
	}

	public static CoinItem coin(CoinType type) {
		return COINS.get(type);
	}

	private static CoinItem registerCoin(CoinType type) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, TradeExpansion.id(type.path()));
		Item.Properties properties = new Item.Properties().setId(key).stacksTo(64);
		if (type == CoinType.NETHERITE) {
			properties.fireResistant();
		}
		CoinItem item = Registry.register(BuiltInRegistries.ITEM, key, new CoinItem(type, properties));
		COINS.put(type, item);
		return item;
	}

	private static Item antique(String name) {
		return register(name, p -> new Item(p.rarity(Rarity.RARE)), 16);
	}

	private static SpecialtyItem specialty(String name, String origin) {
		return register(name, p -> new SpecialtyItem(p, origin), 64);
	}

	private static <T extends Item> T register(String name, Function<Item.Properties, T> factory, int maxStack) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, TradeExpansion.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key).stacksTo(maxStack)));
	}

	/** Forces class loading so the static fields above get registered. */
	public static void init() {
	}
}
