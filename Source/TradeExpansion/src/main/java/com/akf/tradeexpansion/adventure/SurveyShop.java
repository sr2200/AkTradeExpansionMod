package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.SurveyMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.MapAppraisalS2C;
import com.akf.tradeexpansion.network.MapSellC2S;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.MapDecorations;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * AB-20 (v1.62): a market with a cartographer buys the maps players filled by walking: each map for the chunks of land
 * it shows that no map sold on the server showed yet ({@code surveyPricePerChunk} each, at most {@code surveyMaxPerMap}).
 * Maps with markers (explorer maps, the map shop's maps) are not bought: they were not walked. One map of a stack is
 * sold; a map with no new land stays with the player.
 * <p>
 * v1.69: land far from the market pays more ({@code surveyDistancePerThousand}, {@code surveyDistanceMax}), and so do maps
 * of the Nether and the End ({@code surveyNetherMultiplier}, {@code surveyEndMultiplier}). A sale of {@link #NEWS_CHUNKS}
 * chunks or more is news on the boards around the market; the sold land is on the map page of the merchant's notebook.
 */
public final class SurveyShop {
	/** One map to buy: its inventory slot, dimension, the new chunks and the price. */
	public record Sale(int slot, String dimension, long[] chunks, long price, double multiplier) {
	}

	/** What the player's maps are worth here: how many maps, chunks of new land, the total price and the mean multiplier (by chunk). */
	public record Appraisal(int maps, int chunks, long price, double multiplier) {
	}

	/** v1.69: a sale of at least this much new land is news. */
	public static final int NEWS_CHUNKS = 64;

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
	public static List<Sale> plan(ServerPlayer player, Market market) {
		MinecraftServer server = player.level().getServer();
		SurveyData data = SurveyData.get(server);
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
			long[] chunks = fresh.stream().mapToLong(Long::longValue).toArray();
			double multiplier = multiplier(server, market, map.dimension, chunks);
			long price = SurveyMath.price(chunks.length, config().surveyPricePerChunk, config().surveyMaxPerMap, multiplier);
			if (price <= 0) continue;
			taken.addAll(fresh);
			sales.add(new Sale(slot, dimension, chunks, price, multiplier));
		}
		return sales;
	}

	/**
	 * v1.69: how much more the market pays for {@code chunks} of {@code dimension}: the distance from the market (from the
	 * same place in the other dimension, e.g. an eighth of its coordinates in the Nether; from 0, 0 when either is the End)
	 * and the dimension's own multiplier.
	 */
	public static double multiplier(MinecraftServer server, Market market, ResourceKey<Level> dimension, long[] chunks) {
		double x = market.center().getX(), z = market.center().getZ();
		if (!dimension.equals(market.dimension())) {
			ServerLevel from = server.getLevel(market.dimension()), to = server.getLevel(dimension);
			boolean end = dimension.equals(Level.END) || market.dimension().equals(Level.END);
			double scale = end || from == null || to == null ? 0 : DimensionType.getTeleportationScale(from.dimensionType(), to.dimensionType());
			x *= scale;
			z *= scale;
		}
		double own = dimension.equals(Level.NETHER) ? config().surveyNetherMultiplier : dimension.equals(Level.END) ? config().surveyEndMultiplier : 1;
		return own * SurveyMath.distanceMultiplier(chunks, x, z, config().surveyDistancePerThousand, config().surveyDistanceMax);
	}

	public static Appraisal appraise(List<Sale> sales) {
		int chunks = 0;
		long price = 0;
		double weighted = 0;
		for (Sale s : sales) {
			chunks += s.chunks().length;
			price += s.price();
			weighted += s.multiplier() * s.chunks().length;
		}
		return new Appraisal(sales.size(), chunks, price, chunks == 0 ? 1 : weighted / chunks);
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
		List<Sale> sales = plan(player, market);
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
			news(player, market, sales);
			registry.setDirty();
			boolean card = request.useCard() && BankService.hasValidCard(player);
			Payments.receive(player, appraisal.price(), card);
			if (TradeExpansionConfig.get().log.trades) {
				TradeExpansion.LOGGER.info("{} SELL MAPS {} chunks={} @market#{} price={}{}", player.getPlainTextName(), appraisal.maps(),
						appraisal.chunks(), market.id(), CoinItem.formatCopper(appraisal.price()), card ? " (card)" : "");
			}
			ServerPlayNetworking.send(player, new QuestResultS2C(TradeResult.SUCCESS, QuestResultS2C.Kind.SELL_MAP, appraisal.price(), appraisal.maps()));
			BankService.sendAccount(player);
			send(player, market, appraise(plan(player, market)));
			return;
		}
		ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.SELL_MAP, 0, 0));
		send(player, market, appraisal);
	}

	/** v1.69: the news of the sale, one per dimension; more land sold by the same player on the same day adds up. */
	private static void news(ServerPlayer player, Market market, List<Sale> sales) {
		Map<String, Integer> land = new TreeMap<>();
		for (Sale s : sales) land.merge(s.dimension(), s.chunks().length, Integer::sum);
		String name = player.getPlainTextName();
		long day = AdventureService.day(MarketClock.now(player.level()));
		land.forEach((dimension, chunks) -> {
			Optional<Identifier> where = Optional.of(Identifier.parse(dimension));
			Feat earlier = market.feats().stream().filter(f -> f.kind() == Feat.Kind.SURVEY && f.player().equals(name) && f.day() == day
					&& f.structure().equals(where)).findFirst().orElse(null);
			if (earlier == null && chunks < NEWS_CHUNKS) return;
			if (earlier != null) market.feats().remove(earlier);
			AdventureService.addFeat(market, new Feat(Feat.Kind.SURVEY, name, day, where, chunks + (earlier == null ? 0 : earlier.amount())));
		});
	}

	private static void send(ServerPlayer player, Market market, Appraisal a) {
		ServerPlayNetworking.send(player, new MapAppraisalS2C(market.id(), a.maps(), a.chunks(), a.price(), a.multiplier()));
	}
}
