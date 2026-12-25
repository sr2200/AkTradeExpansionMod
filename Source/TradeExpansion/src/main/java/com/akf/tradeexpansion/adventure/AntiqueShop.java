package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AntiqueMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.VillageWork;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.AntiqueAppraisalS2C;
import com.akf.tradeexpansion.network.AntiqueSellC2S;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * AB-21 (v1.65): the appraiser of a village fond of antiques (it has a museum, or its trait is learning) buys antiques
 * of every age: base price × {@code antiquePriceMultiplier} × the provenance's multiplier (AB-19), and one of each kind
 * of an age together × {@code antiqueSetMultiplier}. The price does not fall, so a market takes only
 * {@code antiquesPerDay} a day. The hotbar is left alone, like selling everything (B-5).
 */
public final class AntiqueShop {
	private AntiqueShop() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	/** The village is fond of antiques: an appraiser buys them at its market. */
	public static boolean buys(Market market) {
		return config().antiqueAppraisal && market != null
				&& (market.hasFacility(FacilityKind.MUSEUM) || VillageWork.trait(market).equals("learning"));
	}

	/** How many antiques the market still takes on the day of {@code now}. */
	public static int left(Market market, long now) {
		return Math.max(0, config().antiquesPerDay - market.antiquesSold(AdventureService.day(now)));
	}

	/** What the appraiser would buy of the player's antiques (the hotbar left out). */
	public static AntiqueMath.Deal plan(ServerPlayer player, Market market, long now) {
		List<AntiqueMath.Piece> pieces = new ArrayList<>();
		Inventory inventory = player.getInventory();
		for (int slot = Inventory.getSelectionSize(); slot < Inventory.INVENTORY_SIZE; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.isEmpty()) continue;
			for (int age = 0; age < ModItems.ANTIQUE_AGES.size(); age++) {
				int kind = ModItems.ANTIQUE_AGES.get(age).indexOf(stack.getItem());
				if (kind < 0) continue;
				double value = basePrice(stack.getItem()) * config().antiquePriceMultiplier
						* ProvenanceService.multiplier(stack.get(ModDataComponents.PROVENANCE), market);
				for (int i = 0; i < stack.getCount(); i++) pieces.add(new AntiqueMath.Piece(slot, age, kind, value));
			}
		}
		return AntiqueMath.deal(pieces, ModItems.ANTIQUE_KINDS, config().antiqueSetMultiplier, left(market, now));
	}

	/** The base price of the antique's goods (its id is the item's); 0 when a data pack took it out. */
	private static double basePrice(Item antique) {
		GoodsDefinition def = GoodsCatalog.get(BuiltInRegistries.ITEM.getKey(antique));
		return def == null ? 0 : def.basePrice();
	}

	/** "Appraise" (the row is selected) or "Sell" on the request tab. */
	public static void handle(ServerPlayer player, AntiqueSellC2S request) {
		Market market = MarketRegistry.get(player.level().getServer()).get(request.marketId());
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), market, request.expectedPrice() >= 0);
		if (access != MarketMenu.Access.OK) {
			if (request.sell()) refuse(player, access.result());
			return;
		}
		if (!buys(market)) {
			if (request.sell()) refuse(player, TradeResult.NOT_AVAILABLE);
			return;
		}
		long now = MarketClock.now(player.level());
		AntiqueMath.Deal deal = plan(player, market, now);
		if (!request.sell()) {
			send(player, market, deal, now);
			return;
		}
		if (deal.pieces().isEmpty() || deal.price() != request.expectedPrice()) {
			refuse(player, deal.pieces().isEmpty() ? TradeResult.NOT_AVAILABLE : TradeResult.PRICE_CHANGED);
			send(player, market, deal, now);
			return;
		}
		java.util.Set<net.minecraft.resources.Identifier> sold = new java.util.LinkedHashSet<>();
		for (AntiqueMath.Piece piece : deal.pieces()) {
			sold.add(BuiltInRegistries.ITEM.getKey(ModItems.ANTIQUE_AGES.get(piece.age()).get(piece.kind())));
			player.getInventory().getItem(piece.source()).shrink(1);
		}
		market.addAntiquesSold(AdventureService.day(now), deal.pieces().size());
		MarketRegistry.get(player.level().getServer()).setDirty();
		boolean card = request.useCard() && BankService.hasValidCard(player);
		Payments.receive(player, deal.price(), card);
		com.akf.tradeexpansion.notebook.LedgerService.recordSeen(player, sold); // W-2 (v1.67)
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} SELL ANTIQUES {} sets={} @market#{} price={}{}", player.getPlainTextName(), deal.pieces().size(),
					deal.sets(), market.id(), CoinItem.formatCopper(deal.price()), card ? " (card)" : "");
		}
		ServerPlayNetworking.send(player, new QuestResultS2C(TradeResult.SUCCESS, QuestResultS2C.Kind.SELL_ANTIQUES, deal.price(), deal.pieces().size()));
		BankService.sendAccount(player);
		send(player, market, plan(player, market, now), now);
	}

	private static void refuse(ServerPlayer player, TradeResult result) {
		ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.SELL_ANTIQUES, 0, 0));
	}

	private static void send(ServerPlayer player, Market market, AntiqueMath.Deal deal, long now) {
		ServerPlayNetworking.send(player, new AntiqueAppraisalS2C(market.id(), deal.pieces().size(), deal.sets(), deal.price(), left(market, now)));
	}
}
