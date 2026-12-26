package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.MapBuyC2S;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.trade.TradeResult;
import com.akf.tradeexpansion.trade.TradeService;
import com.mojang.datafixers.util.Pair;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * AB-14 (v1.44): the map shop of the request tab. Every market offers up to {@code adventure.mapOffers} explorer maps a
 * day, each to a structure of a different kind from {@code exploreStructures} that no map pointed to yet; the price grows
 * with the distance like the rewards of the explorations. The offers are not saved: they are made when the screen is
 * first opened on a day (one structure search each, at most {@code mapSearchesPerDay} a day on the whole server) and
 * kept in memory; a bought map leaves the offers for everybody.
 */
public final class MapShop {
	/** One map for sale: the structure, where it is and what it costs. */
	public record Offer(Identifier structure, BlockPos target, long price) {
	}

	private record Day(long day, List<Offer> offers) {
	}

	/** The offers of each market (by id) for the day they were made. */
	private static final Map<Long, Day> OFFERS = new HashMap<>();
	private static long searchDay = Long.MIN_VALUE;
	private static int searchesToday;

	private MapShop() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	/** Forgets every offer (the server stopped). */
	public static synchronized void clear() {
		OFFERS.clear();
		searchDay = Long.MIN_VALUE;
		searchesToday = 0;
	}

	/** The offers of {@code market} today (none when they were not made yet: see {@link #prepare}). */
	public static synchronized List<Offer> offers(Market market, long now) {
		if (!config().mapShop) return List.of();
		Day day = OFFERS.get(market.id());
		return day == null || day.day() != AdventureService.day(now) ? List.of() : List.copyOf(day.offers());
	}

	/** Sets today's offers of {@code market} without searching (the in-game tests: their worlds have no structures). */
	public static synchronized void setOffers(Market market, long now, List<Offer> offers) {
		OFFERS.put(market.id(), new Day(AdventureService.day(now), new ArrayList<>(offers)));
	}

	/** Makes today's offers of {@code market} if they were not made yet (the trade screen is opened). */
	public static synchronized void prepare(ServerLevel level, Market market, long now) {
		TradeExpansionConfig.Adventure config = config();
		if (!config.mapShop || config.mapOffers <= 0 || market.isCamp()) return;
		long today = AdventureService.day(now);
		Day day = OFFERS.get(market.id());
		if (day != null && day.day() == today) return;
		List<Holder<Structure>> pool = new ArrayList<>(AdventureService.structures(level, config.exploreStructures));
		pool.sort(Comparator.comparing(h -> h.unwrapKey().map(k -> k.identifier().toString()).orElse("")));
		Collections.shuffle(pool, new Random(today * 0x9E3779B97F4A7C15L ^ market.id()));
		List<Offer> offers = new ArrayList<>();
		for (Holder<Structure> structure : pool) {
			if (offers.size() >= config.mapOffers || !takeSearch(today)) break;
			Offer offer = find(level, market, structure);
			if (offer != null) offers.add(offer);
		}
		OFFERS.put(market.id(), new Day(today, offers));
		if (!offers.isEmpty()) TradeExpansion.LOGGER.info("Market #{} sells {} maps today", market.id(), offers.size());
	}

	private static Offer find(ServerLevel level, Market market, Holder<Structure> structure) {
		TradeExpansionConfig.Adventure config = config();
		Identifier id = structure.unwrapKey().map(ResourceKey::identifier).orElse(null);
		if (id == null) return null;
		Pair<BlockPos, Holder<Structure>> found;
		try {
			// Like an explorer map: a structure no map pointed to yet (finding it marks it, so the next map goes elsewhere).
			found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), market.center(),
					config.searchRadiusChunks, true);
		} catch (RuntimeException e) {
			TradeExpansion.LOGGER.warn("Map shop search for market #{} failed: {}", market.id(), e.toString());
			return null;
		}
		if (found == null) return null;
		double distance = market.horizontalDistanceTo(found.getFirst());
		long price = AdventureMath.requestReward(config.mapPrice, distance, config.rewardPerThousandBlocks, config.rewardMaxMultiplier);
		return price <= 0 ? null : new Offer(id, found.getFirst(), price);
	}

	/** Uses one map shop search of the day; false when none is left. */
	private static boolean takeSearch(long today) {
		if (today != searchDay) {
			searchDay = today;
			searchesToday = 0;
		}
		if (searchesToday >= config().mapSearchesPerDay) return false;
		searchesToday++;
		return true;
	}

	/** Takes the offer of {@code structure} out of today's offers of {@code market}; null when it is not there. */
	private static synchronized Offer take(Market market, Identifier structure, long now) {
		Day day = OFFERS.get(market.id());
		if (day == null || day.day() != AdventureService.day(now)) return null;
		for (Offer offer : day.offers()) {
			if (offer.structure().equals(structure)) {
				day.offers().remove(offer);
				return offer;
			}
		}
		return null;
	}

	private static synchronized Offer find(Market market, Identifier structure, long now) {
		return offers(market, now).stream().filter(o -> o.structure().equals(structure)).findFirst().orElse(null);
	}

	/** "Buy" on the request tab: pays the price the screen showed and gives the map. */
	public static void buy(ServerPlayer player, MapBuyC2S request) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market market = registry.get(request.marketId());
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), market, request.expectedPrice() > 0);
		TradeResult result;
		long now = MarketClock.now(player.level());
		Offer offer = access == MarketMenu.Access.OK ? find(market, request.structure(), now) : null;
		ServerLevel level = market == null ? null : player.level().getServer().getLevel(market.dimension());
		if (access != MarketMenu.Access.OK) {
			result = access.result();
		} else if (offer == null || level == null) {
			result = TradeResult.NOT_AVAILABLE; // sold to another player, or a new day
		} else if (offer.price() != request.expectedPrice()) {
			result = TradeResult.PRICE_CHANGED;
		} else if (request.useCard() && !BankService.hasValidCard(player)) {
			result = TradeResult.CARD_INVALID;
		} else if (!Payments.canPay(player, market, offer.price(), request.useCard())) {
			result = TradeResult.INSUFFICIENT_FUNDS;
		} else if (take(market, offer.structure(), now) == null) {
			result = TradeResult.NOT_AVAILABLE;
		} else {
			ItemStack map = AdventureService.map(level, offer.target(), MapDecorationTypes.TARGET_X,
					Component.translatable("item.ak_trade_expansion.ruin_map", AdventureNames.structure(offer.structure())));
			Payments.payWhile(player, market, offer.price(), request.useCard(), () -> AdventureService.give(player, map));
			if (TradeExpansionConfig.get().log.trades) {
				TradeExpansion.LOGGER.info("{} BUY MAP {} at {} @market#{} price={}{}", player.getPlainTextName(), offer.structure(),
						offer.target().toShortString(), market.id(), CoinItem.formatCopper(offer.price()), request.useCard() ? " (card)" : "");
			}
			TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
			ServerPlayNetworking.send(player, new QuestResultS2C(TradeResult.SUCCESS, QuestResultS2C.Kind.BUY_MAP, offer.price(), 0));
			BankService.sendAccount(player);
			return;
		}
		ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.BUY_MAP, 0, 0));
		if (market != null && (result == TradeResult.PRICE_CHANGED || result == TradeResult.NOT_AVAILABLE)) {
			TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now); // the screen shows the offers again
		}
	}
}
