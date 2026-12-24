package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.SurveyMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.MapAppraisalS2C;
import com.akf.tradeexpansion.network.MapSellC2S;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.MapDecorations;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AB-20 (v1.62): a market with a cartographer buys the maps players filled by walking: each map for the chunks of land
 * it shows that no map sold on the server showed yet ({@code surveyPricePerChunk} each, at most {@code surveyMaxPerMap}).
 * Maps with markers (explorer maps, the map shop's maps) are not bought: they were not walked. One map of a stack is
 * sold; a map with no new land stays with the player.
 */
public final class SurveyShop {
	/** One map to buy: its inventory slot, dimension, the new chunks and the price. */
	public record Sale(int slot, String dimension, long[] chunks, long price) {
	}

	/** What the player's maps are worth here: how many maps, chunks of new land and the total price. */
	public record Appraisal(int maps, int chunks, long price) {
		public static final Appraisal NONE = new Appraisal(0, 0, 0);
	}

	private SurveyShop() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	/** The market buys surveyed maps: on, and a cartographer works in its village (AC-1). */
	public static boolean buys(Market market) {
		return config().surveyMaps && market != null && market.villageWork().getOrDefault("cartographer", 0) > 0;
	}

	/** The maps of the player's inventory the market would buy, in slot order (a later copy of the same land is worth nothing). */
	public static List<Sale> plan(ServerPlayer player) {
		SurveyData data = SurveyData.get(player.level().getServer());
		Map<String, Set<Long>> planned = new HashMap<>();
		List<Sale> sales = new ArrayList<>();
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (!stack.is(Items.FILLED_MAP)) continue;
			MapDecorations decorations = stack.get(DataComponents.MAP_DECORATIONS);
			if (decorations != null && !decorations.decorations().isEmpty()) continue; // explorer maps: not walked
			MapItemSavedData map = MapItem.getSavedData(stack, player.level());
			if (map == null) continue;
			String dimension = map.dimension.identifier().toString();
			SurveyMath.ChunkSet sold = data.sold(dimension);
			Set<Long> taken = planned.computeIfAbsent(dimension, d -> new HashSet<>());
			List<Long> fresh = new ArrayList<>();
			Set<Long> seen = new HashSet<>();
			for (long chunk : SurveyMath.chunks(map.colors, map.centerX, map.centerZ, map.scale)) {
				if (!sold.contains(chunk) && !taken.contains(chunk) && seen.add(chunk)) fresh.add(chunk);
			}
			long price = SurveyMath.price(fresh.size(), config().surveyPricePerChunk, config().surveyMaxPerMap);
			if (price <= 0) continue;
			taken.addAll(fresh);
			sales.add(new Sale(slot, dimension, fresh.stream().mapToLong(Long::longValue).toArray(), price));
		}
		return sales;
	}

	public static Appraisal appraise(List<Sale> sales) {
		int chunks = 0;
		long price = 0;
		for (Sale s : sales) {
			chunks += s.chunks().length;
			price += s.price();
		}
		return new Appraisal(sales.size(), chunks, price);
	}

	/** "Appraise" (the row is selected) or "Sell" on the request tab. */
	public static void handle(ServerPlayer player, MapSellC2S request) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market market = registry.get(request.marketId());
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), market, request.expectedPrice() >= 0);
		if (access != MarketMenu.Access.OK) {
			if (request.sell()) ServerPlayNetworking.send(player, new QuestResultS2C(access.result(), QuestResultS2C.Kind.SELL_MAP, 0, 0));
			return;
		}
		if (!buys(market)) {
			if (request.sell()) ServerPlayNetworking.send(player, new QuestResultS2C(TradeResult.NOT_AVAILABLE, QuestResultS2C.Kind.SELL_MAP, 0, 0));
			return;
		}
		List<Sale> sales = plan(player);
		Appraisal appraisal = appraise(sales);
		if (!request.sell()) {
			send(player, market, appraisal);
			return;
		}
		TradeResult result;
		if (sales.isEmpty()) {
			result = TradeResult.NOT_AVAILABLE;
		} else if (appraisal.price() != request.expectedPrice()) {
			result = TradeResult.PRICE_CHANGED;
		} else {
			SurveyData data = SurveyData.get(player.level().getServer());
			for (Sale s : sales) {
				player.getInventory().getItem(s.slot()).shrink(1);
				data.add(s.dimension(), s.chunks());
			}
			boolean card = request.useCard() && BankService.hasValidCard(player);
			Payments.receive(player, appraisal.price(), card);
			if (TradeExpansionConfig.get().log.trades) {
				TradeExpansion.LOGGER.info("{} SELL MAPS {} chunks={} @market#{} price={}{}", player.getPlainTextName(), appraisal.maps(),
						appraisal.chunks(), market.id(), CoinItem.formatCopper(appraisal.price()), card ? " (card)" : "");
			}
			ServerPlayNetworking.send(player, new QuestResultS2C(TradeResult.SUCCESS, QuestResultS2C.Kind.SELL_MAP, appraisal.price(), appraisal.maps()));
			BankService.sendAccount(player);
			send(player, market, appraise(plan(player)));
			return;
		}
		ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.SELL_MAP, 0, 0));
		send(player, market, appraisal);
	}

	private static void send(ServerPlayer player, Market market, Appraisal a) {
		ServerPlayNetworking.send(player, new MapAppraisalS2C(market.id(), a.maps(), a.chunks(), a.price()));
	}
}
