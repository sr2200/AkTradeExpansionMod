package com.akf.tradeexpansion.quest;

import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.api.RequestProvider;
import com.akf.tradeexpansion.api.TradeExpansionApi;
import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.company.CompanyOrders;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.QuestMath;
import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.core.WeatherMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.development.Development;
import com.akf.tradeexpansion.development.FacilityBonuses;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.event.EventService;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.FriendshipService;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketFactory;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.CargoDeliverC2S;
import com.akf.tradeexpansion.network.QuestAcceptC2S;
import com.akf.tradeexpansion.network.QuestDeliverC2S;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeResult;
import com.akf.tradeexpansion.trade.TradeService;
import com.akf.tradeexpansion.weather.WeatherService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Delivery requests (design J): markets post up to {@code quest.maxPerMarket} requests, refilled every
 * {@code quest.refreshDays}; anyone may deliver (first come). Rewards are new money, tuned by the multipliers.
 * <p>
 * Transport requests (J-2, v0.35): up to {@code quest.transportPerMarket} more per market. Taking one pays a deposit
 * (the goods' value) and gives a cargo crate; delivering the crate at the destination market pays the reward
 * (growing with the distance) plus the deposit back, and raises the reputation with both markets.
 */
public final class QuestService {
	private QuestService() {
	}

	private static TradeExpansionConfig.Quest config() {
		return TradeExpansionConfig.get().quest;
	}

	/** Drops expired requests and refills the free slots when the refresh interval has passed. @return changed */
	public static boolean refresh(ServerLevel level, Market market, long now) {
		TradeExpansionConfig.Quest config = config();
		// M: players who accepted a request that expires undelivered lose reputation (J-2: the taker of a crate too).
		market.requests().stream().filter(r -> r.deadline() < now).forEach(r -> Reputation.onExpired(market, r, now));
		boolean changed = market.requests().removeIf(r -> r.deadline() < now);
		// S-8: a request whose kind is gone (its mod was removed) cannot be delivered any more.
		changed |= market.requests().removeIf(r -> r.isCustom() && RequestProviders.get(r.goods()) == null);
		changed |= CompanyOrders.prune(level.getServer(), market); // AF-8
		long interval = Math.round(config.refreshDays * PriceModel.TICKS_PER_DAY);
		if (market.lastRequestRefresh() != Long.MIN_VALUE && now - market.lastRequestRefresh() < interval) return changed;
		market.setLastRequestRefresh(now);
		Random random = new Random(MarketFactory.seed(level, market.center()) ^ now);
		// N-4: a request hall adds slots.
		boolean hall = market.hasFacility(FacilityKind.QUEST_HALL);
		TradeExpansionConfig.Development dev = TradeExpansionConfig.get().development;
		int maxRequests = config.maxPerMarket + (hall ? FacilityEffects.count(market, FacilityKind.QUEST_HALL, 0, dev.questHallExtraQuests) : 0); // N-11
		maxRequests += FacilityBonuses.extraRequestSlots(market); // N-12 (v0.98)
		int maxTransport = config.transportPerMarket + (hall ? FacilityEffects.count(market, FacilityKind.QUEST_HALL, 1, dev.questHallExtraTransport) : 0);
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		while (market.requests().stream().filter(r -> !r.isTransport() && !r.isAdventure() && !r.isRelief() && !r.isOrder()).count() < maxRequests) {
			Request request = createForEvent(registry, market, random, now); // V-6 (v1.06)
			if (request == null) request = createCustom(market, random, now);
			if (request == null) request = create(registry, market, random, now);
			if (request == null) break;
			market.requests().add(request);
			logSpecial(market, request);
			changed = true;
		}
		if (maxTransport > 0) {
			while (market.requests().stream().filter(Request::isTransport).count() < maxTransport) {
				Request request = createTransport(registry, market, random, now);
				if (request == null) break;
				market.requests().add(request);
				changed = true;
			}
		}
		changed |= AdventureService.fill(level.getServer(), market, random, now); // AB-2 (v1.35)
		changed |= CompanyOrders.fill(level.getServer(), market, random, now); // AF-8 (v2.01)
		return changed;
	}

	/** For tools/playlog: how often the requests of events (V-6) and of other kinds (S-8, the collector's) are posted, and what they want. */
	private static void logSpecial(Market market, Request request) {
		request.custom().ifPresent(custom -> TradeExpansionConfig.logPlay("Market #{} posts a request of {}: {} x{} (reward {}c)", market.id(),
				request.goods(), custom.icon(), request.quantity(), request.reward()));
		request.event().ifPresent(event -> TradeExpansionConfig.logPlay("Market #{} posts a request for event {}: {} x{} (reward {}c)", market.id(),
				event, request.goods(), request.quantity(), request.reward()));
	}

	/** Replaces every request (used by {@code market reroll}, design K). Crates already taken can still be delivered. */
	public static void reroll(ServerLevel level, Market market, long now) {
		market.requests().clear();
		market.setLastRequestRefresh(Long.MIN_VALUE);
		refresh(level, market, now);
	}

	/** Goods that can be a request: one item per unit, no tokens (auto_add), plain items only (no components). */
	private static boolean requestable(GoodsDefinition def) {
		return def.unit() == 1 && def.autoAdd().isEmpty() && def.components().isEmpty();
	}

	private static Set<Identifier> requestedGoods(Market market) {
		Set<Identifier> taken = new HashSet<>();
		market.requests().forEach(r -> taken.add(r.goods()));
		return taken;
	}

	/**
	 * S-8 (v0.97): a request of another mod's kind, or {@code null}. Each registered kind that has no request at this
	 * market yet gets its chance, in the order they were registered. Reward and difficulty as for an ordinary request.
	 */
	private static Request createCustom(Market market, Random random, long now) {
		List<Map.Entry<Identifier, RequestProvider>> kinds = RequestProviders.all();
		if (kinds.isEmpty()) return null;
		Set<Identifier> taken = requestedGoods(market);
		TradeExpansionApi.MarketInfo info = TradeExpansionApi.info(market);
		for (Map.Entry<Identifier, RequestProvider> kind : kinds) {
			if (taken.contains(kind.getKey())) continue;
			try {
				double chance = kind.getValue().chance(info) * FacilityBonuses.requestChance(market, kind.getKey()); // N-12
				if (random.nextDouble() >= Math.clamp(chance, 0.0, 1.0)) continue;
				Optional<RequestProvider.Offer> offer = kind.getValue().create(info,
						net.minecraft.util.RandomSource.create(random.nextLong()));
				if (offer.isEmpty()) continue;
				RequestProvider.Offer o = offer.get();
				double value = Math.max(1, o.value()) * TradeExpansionConfig.get().price.globalMultiplier;
				int difficulty = QuestMath.difficulty(value, thresholds());
				long reward = Math.max(1, QuestMath.reward(value, difficulty, multipliers()));
				long deadline = now + Math.round(config().durationDays * PriceModel.TICKS_PER_DAY);
				return Request.custom(market.takeRequestId(), kind.getKey(), new Request.Custom(o.data(), o.title(), o.icon()),
						Math.max(1, o.quantity()), reward, deadline, difficulty);
			} catch (RuntimeException e) {
				TradeExpansion.LOGGER.error("Request kind {} failed", kind.getKey(), e);
			}
		}
		return null;
	}

	/**
	 * V-6 (v1.06): the base price of a good as a request of {@code market} values it. A good the market deals in already
	 * has the market events in its B ({@link Market#params}); for any other good the running events are applied here, so
	 * that a request near a mine accident pays more for iron too.
	 */
	public static double requestPrice(MarketRegistry registry, Market market, Identifier goodsId, long now) {
		double base = market.basePriceFor(goodsId);
		if (market.good(goodsId) != null || !TradeExpansionConfig.get().events.enabled) return base;
		long today = EventService.day(now);
		for (MarketEvent e : registry.events()) {
			base *= EventService.multiplier(registry, market, e, goodsId, today);
		}
		return base;
	}

	/**
	 * V-6 (v1.06): a request for a good a running event makes short around this market ({@code events.requestChance}), or
	 * {@code null}. Only events that raise prices and are felt here; at most one such request per market; never a good this
	 * market sells to players (buying it here to deliver here would pay). It ends with the event at the latest.
	 */
	public static Request createForEvent(MarketRegistry registry, Market market, Random random, long now) {
		TradeExpansionConfig.Events events = TradeExpansionConfig.get().events;
		if (!events.enabled || events.requestChance <= 0) return null;
		if (market.requests().stream().anyMatch(r -> r.event().isPresent())) return null;
		long today = EventService.day(now);
		Set<Identifier> taken = requestedGoods(market);
		MarketEvent best = null;
		List<Identifier> pool = new ArrayList<>();
		double bestEffect = 1.0;
		for (MarketEvent e : registry.events()) {
			if (!e.raises() || !e.activeOn(today)) continue;
			List<Identifier> goods = new ArrayList<>();
			double effect = 1.0;
			for (Identifier goodsId : e.goods()) {
				GoodsDefinition def = GoodsCatalog.get(goodsId);
				if (def == null || taken.contains(goodsId) || !requestable(def)) continue;
				if (market.good(goodsId) != null && def.buy()) continue;
				double m = EventService.multiplier(registry, market, e, goodsId, today);
				if (m <= 1.0) continue;
				goods.add(goodsId);
				effect = Math.max(effect, m);
			}
			if (!goods.isEmpty() && effect > bestEffect) {
				best = e;
				bestEffect = effect;
				pool = goods;
			}
		}
		if (best == null) return null;
		if (random.nextDouble() >= events.requestChance) return null;
		pool.sort(Identifier::compareTo);
		Identifier goodsId = pool.get(random.nextInt(pool.size()));
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		int quantity = 1 + random.nextInt(Math.max(1, (int) Math.round(def.targetStock())));
		double value = requestPrice(registry, market, goodsId, now) * quantity;
		int difficulty = QuestMath.difficulty(value, thresholds());
		long reward = Math.max(1, QuestMath.reward(value, difficulty, multipliers()));
		long deadline = Math.min(now + Math.round(config().durationDays * PriceModel.TICKS_PER_DAY), best.endDay() * PriceModel.TICKS_PER_DAY - 1);
		return new Request(market.takeRequestId(), goodsId, quantity, reward, deadline, difficulty, List.of(), Optional.empty(), Optional.empty(),
				Optional.of(best.event()));
	}

	/**
	 * Z-3 (v1.25): a named resident asks a favour: {@code quantity} of its favourite goods, for
	 * {@link ResidentMath#REQUEST_REWARD_MULTIPLIER} times the usual reward. Added to the market's requests.
	 */
	public static Request askFavour(MarketRegistry registry, Market market, Identifier goodsId, int quantity, Request.Asker asker, long now) {
		double value = requestPrice(registry, market, goodsId, now) * quantity;
		int difficulty = Math.min(2, QuestMath.difficulty(value, thresholds())); // never 3 stars: no reputation needed
		long reward = Math.max(1, Math.round(QuestMath.reward(value, difficulty, multipliers()) * ResidentMath.REQUEST_REWARD_MULTIPLIER));
		long deadline = now + Math.round(config().durationDays * PriceModel.TICKS_PER_DAY);
		Request request = new Request(market.takeRequestId(), goodsId, quantity, reward, deadline, difficulty, List.of(), Optional.empty(),
				Optional.empty(), Optional.empty(), Optional.of(asker));
		market.requests().add(request);
		registry.setDirty();
		return request;
	}

	/**
	 * AF-8 (v2.01): an order to the company of {@code owner} for goods of {@code group}, more of them and better paid than an
	 * ordinary request. Never goods this market sells to players (buying them here to deliver them here would pay);
	 * {@code null} when the group has no others. It pays at most {@link CompanyMath#ORDER_MAX_REWARD} (v2.39).
	 */
	public static Request createOrder(MarketRegistry registry, Market market, Identifier group, UUID owner, Random random, long now) {
		Set<Identifier> taken = requestedGoods(market);
		List<Identifier> pool = new ArrayList<>();
		for (Map.Entry<Identifier, GoodsDefinition> e : GoodsCatalog.all().entrySet()) {
			GoodsDefinition def = e.getValue();
			if (!GoodsGroups.contains(group, e.getKey()) || taken.contains(e.getKey()) || !requestable(def)) continue;
			if (market.good(e.getKey()) == null || !def.buy()) pool.add(e.getKey());
		}
		if (pool.isEmpty()) return null;
		pool.sort(Identifier::compareTo);
		Collections.shuffle(pool, random);
		double max = CompanyMath.ORDER_MAX_REWARD * TradeExpansionConfig.get().price.globalMultiplier;
		long deadline = now + Math.round(config().durationDays * PriceModel.TICKS_PER_DAY);
		for (Identifier goodsId : pool) {
			int wanted = CompanyMath.orderQuantity(GoodsCatalog.get(goodsId).targetStock(), random.nextDouble());
			double price = requestPrice(registry, market, goodsId, now);
			// The stars are those of all that is wanted: they set what each one pays, also when fewer are asked for (v2.39).
			int difficulty = QuestMath.difficulty(price * wanted, thresholds());
			double each = price * multipliers()[difficulty - 1] * CompanyMath.ORDER_REWARD;
			int quantity = QuestMath.unitsWithin(wanted, each, max);
			if (quantity < 1) continue; // one alone pays too much
			return Request.order(market.takeRequestId(), goodsId, quantity, Math.max(1, Math.round(each * quantity)), deadline, difficulty, owner);
		}
		return null;
	}

	private static Request create(MarketRegistry registry, Market market, Random random, long now) {
		TradeExpansionConfig.Quest config = config();
		Set<Identifier> taken = requestedGoods(market);
		// Prefer goods this market does not sell to players, so buying here and delivering here cannot profit.
		List<Identifier> preferred = new ArrayList<>();
		List<Identifier> others = new ArrayList<>();
		for (Map.Entry<Identifier, GoodsDefinition> e : GoodsCatalog.all().entrySet()) {
			GoodsDefinition def = e.getValue();
			if (taken.contains(e.getKey()) || !requestable(def)) continue;
			boolean soldHere = market.good(e.getKey()) != null && def.buy();
			(soldHere ? others : preferred).add(e.getKey());
		}
		List<Identifier> pool = preferred.isEmpty() ? others : preferred;
		if (pool.isEmpty()) return null;
		Identifier goodsId = pool.get(random.nextInt(pool.size()));
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		int quantity = 1 + random.nextInt(Math.max(1, (int) Math.round(def.targetStock())));
		double price = requestPrice(registry, market, goodsId, now); // V-6: with the market events
		int difficulty = QuestMath.difficulty(price * quantity, thresholds());
		// v2.40: fewer of dear goods, one at least; the stars, and so what each one pays, stay those of all that was wanted.
		quantity = Math.max(1, QuestMath.unitsWithin(quantity, price * multipliers()[difficulty - 1],
				QuestMath.MAX_REWARD * TradeExpansionConfig.get().price.globalMultiplier));
		long reward = Math.max(1, QuestMath.reward(price * quantity, difficulty, multipliers()));
		long deadline = now + Math.round(config.durationDays * PriceModel.TICKS_PER_DAY);
		return new Request(market.takeRequestId(), goodsId, quantity, reward, deadline, difficulty);
	}

	/**
	 * J-2: a transport request. Destination: another market linked with this one (same dimension, or Overworld ↔ Nether
	 * when linked, C-2) between {@code quest.transportMinDistance} and {@code transportMaxDistance}. Goods: what this
	 * market sells, preferring goods the destination does not sell (the trip makes sense). Deposit = the goods' value here.
	 */
	private static Request createTransport(MarketRegistry registry, Market market, Random random, long now) {
		TradeExpansionConfig.Quest config = config();
		List<Market> destinations = new ArrayList<>();
		for (Market other : registry.linkedTo(market.dimension())) {
			if (other.id() == market.id()) continue;
			double distance = MarketRegistry.linkedDistance(market, other);
			if (distance >= config.transportMinDistance && distance <= config.transportMaxDistance) destinations.add(other);
		}
		if (destinations.isEmpty()) return null;
		destinations.sort((a, b) -> Long.compare(a.id(), b.id())); // the same seed gives the same choice
		Market destination = destinations.get(random.nextInt(destinations.size()));

		Set<Identifier> taken = requestedGoods(market);
		List<Identifier> preferred = new ArrayList<>();
		List<Identifier> others = new ArrayList<>();
		for (Identifier goodsId : market.regularGoods()) {
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (def == null || taken.contains(goodsId) || !def.buy() || !requestable(def)) continue;
			boolean soldThere = destination.good(goodsId) != null;
			(soldThere ? others : preferred).add(goodsId);
		}
		List<Identifier> pool = preferred.isEmpty() ? others : preferred;
		if (pool.isEmpty()) return null;
		pool.sort(Identifier::compareTo);
		Identifier goodsId = pool.get(random.nextInt(pool.size()));
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		int quantity = 1 + random.nextInt(Math.max(1, (int) Math.round(def.targetStock())));
		double value = market.basePriceFor(goodsId) * quantity;
		long deposit = Math.max(1, (long) Math.ceil(value - 1e-9));
		double multiplier = QuestMath.transportMultiplier(MarketRegistry.linkedDistance(market, destination), config.transportBaseMultiplier,
				config.transportPerThousandBlocks, config.transportMaxMultiplier)
				* QuestMath.ambushMultiplier(config.transportAmbushes, config.transportAmbushReward); // AB-18 (v1.58): pays for the danger
		if (harbor(market) || harbor(destination)) { // v0.51; N-11: the stronger of the two harbors
			double base = TradeExpansionConfig.get().development.harborRewardMultiplier;
			multiplier *= Math.max(harbor(market) ? FacilityEffects.raise(market, FacilityKind.HARBOR, 0, base) : 1.0,
					harbor(destination) ? FacilityEffects.raise(destination, FacilityKind.HARBOR, 0, base) : 1.0);
		}
		long reward = Math.max(1, (long) Math.ceil(value * multiplier - 1e-9));
		int difficulty = QuestMath.difficulty(value, thresholds());
		long deadline = now + Math.round(config.durationDays * PriceModel.TICKS_PER_DAY);
		return new Request(market.takeRequestId(), goodsId, quantity, reward, deadline, difficulty, List.of(),
				Optional.of(new Request.Transport(destination.id(), deposit)));
	}

	private static int[] thresholds() {
		return config().difficultyThresholds.stream().mapToInt(Integer::intValue).toArray();
	}

	private static boolean harbor(Market market) {
		return market != null && market.hasFacility(FacilityKind.HARBOR);
	}

	private static double[] multipliers() {
		return config().rewardMultipliers.stream().mapToDouble(Double::doubleValue).toArray();
	}

	/**
	 * M (v0.29): marks a request as accepted by the player (more reputation when delivered, less if it expires).
	 * J-2: for a transport request this takes the cargo crate (deposit paid).
	 */
	public static void accept(ServerPlayer player, QuestAcceptC2S request) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market market = registry.get(request.marketId());
		MarketMenu menu = MarketMenu.open(player, market);
		if (menu == null || !menu.stillValid(player)) return;
		long now = MarketClock.now(player.level());
		refresh(player.level(), market, now);
		List<Request> requests = market.requests();
		for (int i = 0; i < requests.size(); i++) {
			Request r = requests.get(i);
			if (r.id() != request.requestId() || !r.isFor(player.getUUID())) continue;
			if (r.isTransport()) {
				takeCargo(player, registry, market, i, request.useCard(), now);
				return;
			}
			if (r.isEscort()) { // AB-17 (v1.58): one player escorts the trader, who comes out now
				TradeResult result = com.akf.tradeexpansion.adventure.EscortService.accept(player, registry, market, i, now);
				if (result == TradeResult.SUCCESS) TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
				else ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.TAKE_CARGO, 0, 0));
				return;
			}
			if (r.accepted().contains(player.getUUID()) || r.isRelief()) return; // AB-7: relief requests are not accepted, just delivered
			requests.set(i, r.accept(player.getUUID()));
			if (r.isAdventure()) AdventureService.giveMap(player, market, r); // AB-2: a map to the target
			registry.setDirty();
			TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
			return;
		}
		// The request is gone (expired, or delivered / taken by another player first).
		ServerPlayNetworking.send(player, new QuestResultS2C(TradeResult.NOT_AVAILABLE, QuestResultS2C.Kind.TAKE_CARGO, 0, 0));
	}

	/** J-2: pays the deposit and gives the cargo crate of {@code market.requests().get(index)}. */
	private static void takeCargo(ServerPlayer player, MarketRegistry registry, Market market, int index, boolean card, long now) {
		Request r = market.requests().get(index);
		Request.Transport transport = r.transport().orElseThrow();
		Market destination = registry.get(transport.destination());
		GoodsDefinition def = GoodsCatalog.get(r.goods());
		long deposit = transport.deposit();
		TradeResult result;
		if (r.taken()) {
			result = TradeResult.CARGO_TAKEN;
		} else if (destination == null || def == null) {
			result = TradeResult.NOT_AVAILABLE;
		} else if (MarketMenu.creativeBlocked(player)) {
			result = TradeResult.CREATIVE_NOT_ALLOWED;
		} else if (card && !BankService.hasValidCard(player)) {
			result = TradeResult.CARD_INVALID;
		} else if (!Reputation.canDeliver(market, player.getUUID(), r, now)) {
			result = TradeResult.REPUTATION_TOO_LOW; // M: 3-star requests need reputation.hardQuestLevel
		} else {
			if (!Payments.canPay(player, market, deposit, card)) { // N-4: no card fee with a bank building
				result = TradeResult.INSUFFICIENT_FUNDS;
			} else if (InventoryUtil.freeSpaceFor(player, ModItems.CARGO_CRATE, !card) < 1) {
				result = TradeResult.INVENTORY_FULL;
			} else {
				long reward = Reputation.reward(market, player.getUUID(), r, now); // fixed now, with the reputation bonus
				ItemStack crate = new ItemStack(ModItems.CARGO_CRATE);
				crate.set(ModDataComponents.CARGO, new Cargo(market.id(), MarketNames.name(market), destination.id(), MarketNames.name(destination),
						destination.center(), destination.dimension(), r.goods(), def.item(), r.quantity(), reward, deposit, r.deadline(),
						r.difficulty(), r.id(), 0));
				Payments.payWhile(player, market, deposit, card, () -> give(player, crate));
				market.requests().set(index, r.accept(player.getUUID()));
				registry.setDirty();
				if (TradeExpansionConfig.get().log.trades) {
					TradeExpansion.LOGGER.info("{} TAKE CARGO {} x{} @market#{} -> market#{} deposit={} reward={}{}", player.getPlainTextName(),
							def.item(), r.quantity(), market.id(), destination.id(), CoinItem.formatCopper(deposit), CoinItem.formatCopper(reward),
							card ? " (card)" : "");
				}
				TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
				ServerPlayNetworking.send(player, new QuestResultS2C(TradeResult.SUCCESS, QuestResultS2C.Kind.TAKE_CARGO, deposit, 0));
				BankService.sendAccount(player);
				return;
			}
		}
		ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.TAKE_CARGO, 0, 0));
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY); // dropped if the inventory is full
	}

	/**
	 * J-2: delivers every cargo crate for this market in the player's inventory. Pays reward + deposit (to the account
	 * with the card), raises the reputation with the source (as a delivered, accepted request) and with this market.
	 * Expired crates stay in the inventory (their deposit is lost).
	 */
	public static void deliverCargo(ServerPlayer player, CargoDeliverC2S request) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market market = registry.get(request.marketId());
		TradeResult result;
		long paid = 0;
		int delivered = 0;
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), market, true);
		if (access != MarketMenu.Access.OK) {
			result = access.result();
		} else if (request.useCard() && !BankService.hasValidCard(player)) {
			result = TradeResult.CARD_INVALID;
		} else {
			long now = MarketClock.now(player.level());
			Inventory inventory = player.getInventory();
			List<Integer> slots = Cargo.slotsFor(player, market.id());
			Set<Long> changed = new HashSet<>();
			changed.add(market.id());
			boolean expired = false;
			double storm = WeatherService.stormMultiplier(player.level().getServer(), market); // U (v0.82)
			long stormBonus = 0;
			for (int slot : slots) {
				Cargo cargo = Cargo.of(inventory.getItem(slot));
				if (cargo == null) continue;
				if (cargo.expired(now)) {
					expired = true;
					continue;
				}
				inventory.setItem(slot, ItemStack.EMPTY);
				long reward = WeatherMath.stormReward(cargo.reward(), storm); // U: delivered in a thunderstorm
				stormBonus += reward - cargo.reward();
				reward = MerchantRanks.cargoReward(player.level().getServer(), player.getUUID(), reward); // W-1: peddler
				long amount = reward + cargo.deposit();
				Payments.receive(player, amount, request.useCard());
				paid += amount;
				delivered++;
				Market source = registry.get(cargo.source());
				Reputation.onCargoDelivered(source, market, player.getUUID(), cargo, now);
				// N-2: the reward counts for both the source and this market.
				if (source != null) Development.onRequest(source, player, cargo.reward(), now);
				Development.onRequest(market, player, cargo.reward(), now);
				LedgerService.onCargoDelivered(player, reward); // T
				TradeExpansionEvents.REQUEST_COMPLETED.invoker().onRequestCompleted(new TradeExpansionEvents.RequestCompleted(
						player, TradeExpansionEvents.RequestKind.CARGO, market.id(), cargo.source(), cargo.goods(), cargo.item(),
						cargo.quantity(), reward, request.useCard())); // S
				TradeAdvancements.event(player, TradeAdvancements.CARGO_DELIVERED); // R
				if (source != null) {
					source.requests().removeIf(r -> r.id() == cargo.requestId() && r.isTransport());
					changed.add(source.id());
				}
				if (TradeExpansionConfig.get().log.trades) {
					TradeExpansion.LOGGER.info("{} DELIVER CARGO {} x{} market#{} -> market#{} paid={}{}", player.getPlainTextName(), cargo.item(),
							cargo.quantity(), cargo.source(), market.id(), CoinItem.formatCopper(amount), (request.useCard() ? " (card)" : "") + (storm > 1 ? " (storm)" : ""));
				}
			}
			inventory.setChanged();
			if (delivered > 0) {
				TradeAdvancements.checkMarket(player, market, now); // R
				TradeAdvancements.checkWealth(player);
				registry.setDirty();
				result = TradeResult.SUCCESS;
				TradeService.broadcast(player.level().getServer(), registry, changed, now);
				if (stormBonus > 0) { // U (v0.82)
					player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.ak_trade_expansion.weather.storm_bonus",
							WeatherService.multiplier(storm), CoinItem.formatCopper(stormBonus))
							.withStyle(net.minecraft.ChatFormatting.GOLD));
				}
			} else {
				result = expired ? TradeResult.CARGO_EXPIRED : TradeResult.NO_CARGO;
			}
		}
		ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.DELIVER_CARGO, paid, delivered));
		BankService.sendAccount(player);
	}

	/**
	 * AB-2 (v1.35): reports an adventure request the player did: pays the reward like a delivered request (reputation,
	 * development, ledger, rank) and removes the request. A relic request (AB-10, v1.38) takes the relics the player holds
	 * (accepted first). An exploration reported {@code withBonus} (v1.42) takes its extra items too and pays their reward.
	 * @return the reward, -1 when the player has not done it, -2 when the player lacks relics (or the extra items)
	 */
	private static long report(ServerPlayer player, MarketRegistry registry, Market market, Request target, net.minecraft.world.Container extra,
			boolean card, boolean withBonus, long now) {
		if (target.adventure().get().kind() == Request.Adventure.Kind.RELIC) {
			if (!target.accepted().contains(player.getUUID())) return -1;
			InventoryUtil.Match relics = com.akf.tradeexpansion.adventure.AdventureRelics.match(target, market.dimension());
			if (relics.item() == Items.AIR || InventoryUtil.count(player, relics, extra) < target.quantity()) return -2;
			InventoryUtil.remove(player, relics, extra, target.quantity());
		} else if (!AdventureService.done(target, player.getUUID())) {
			return -1;
		}
		Request.Adventure.Bonus bonus = withBonus ? target.adventure().get().bonus().orElse(null) : null;
		if (bonus != null) { // v1.42: the extra items, checked before anything is paid
			InventoryUtil.Match items = com.akf.tradeexpansion.adventure.AdventureRelics.bonusMatch(target, market.dimension()); // v1.63: found there
			if (items.item() == Items.AIR || InventoryUtil.count(player, items, extra) < bonus.quantity()) return -2;
			InventoryUtil.remove(player, items, extra, bonus.quantity());
		}
		String note = bonus != null ? " with " + bonus.quantity() + " " + bonus.item() : "";
		return finishAdventure(player, registry, market, target, bonus == null ? 0 : bonus.reward(), card, note, now);
	}

	/**
	 * AB-2: pays an adventure request the player did (reported, or AB-17: an escort that arrived) like a delivered request
	 * (reputation, development, ledger, rank, news), removes it and tells the others.
	 *
	 * @param extra copper paid on top of the reward (an exploration's extra)
	 * @return the reward paid
	 */
	public static long finishAdventure(ServerPlayer player, MarketRegistry registry, Market market, Request target, long extra, boolean card,
			String note, long now) {
		long reward = Reputation.reward(market, player.getUUID(), target, now) + extra;
		reward = MerchantRanks.requestReward(player.level().getServer(), player.getUUID(), reward); // W-1: wealthy merchant
		Payments.receive(player, reward, card);
		Reputation.onDeliver(market, player.getUUID(), target, now);
		Development.onRequest(market, player, reward, now); // N-2
		LedgerService.onRequestDelivered(player, null, target.quantity(), reward); // T
		TradeAdvancements.event(player, TradeAdvancements.QUEST_DELIVERED, target.difficulty()); // R
		AdventureService.onReported(player, market, target, now);
		TradeAdvancements.checkMarket(player, market, now);
		TradeAdvancements.checkWealth(player);
		market.requests().remove(target);
		registry.setDirty();
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} REPORT {} {} @market#{} reward={}{}", player.getPlainTextName(), target.adventure().get().kind().getSerializedName(),
					target.goods(), market.id(), CoinItem.formatCopper(reward), (card ? " (card)" : "") + note);
		}
		TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
		TradeExpansionEvents.REQUEST_COMPLETED.invoker().onRequestCompleted(new TradeExpansionEvents.RequestCompleted(
				player, TradeExpansionEvents.RequestKind.ADVENTURE, market.id(), market.id(), target.goods(),
				com.akf.tradeexpansion.adventure.AdventureNames.icon(target.adventure().get()),
				target.quantity(), reward, card)); // S
		return reward;
	}

	public static void deliver(ServerPlayer player, QuestDeliverC2S request) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market market = registry.get(request.marketId());
		long reward = 0;
		TradeResult result;
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), market, true);
		if (access != MarketMenu.Access.OK) {
			result = access.result();
		} else if (request.useCard() && !BankService.hasValidCard(player)) {
			result = TradeResult.CARD_INVALID;
		} else {
			MarketMenu menu = (MarketMenu) player.containerMenu;
			long now = MarketClock.now(player.level());
			refresh(player.level(), market, now);
			Request target = market.requests().stream().filter(r -> r.id() == request.requestId() && !r.isTransport() && r.isFor(player.getUUID())).findFirst().orElse(null);
			if (target != null && target.isAdventure()) { // AB-2 (v1.35): report a bounty or an exploration
				reward = report(player, registry, market, target, menu.sellSlot(), request.useCard(), request.withBonus(), now);
				ServerPlayNetworking.send(player, new QuestResultS2C(reward == -2 ? TradeResult.INSUFFICIENT_ITEMS : reward < 0 ? TradeResult.NOT_DONE_YET : TradeResult.SUCCESS,
						QuestResultS2C.Kind.REPORT, Math.max(0, reward), 0));
				BankService.sendAccount(player);
				return;
			}
			if (target != null && target.isRelief()) { // AB-7 (v1.36): deliver what the player holds, up to what is still wanted
				long[] done = MarketMenu.creativeBlocked(player) ? null
						: com.akf.tradeexpansion.adventure.ReliefService.deliver(player, registry, market, target, menu.sellSlot(), request.useCard(), now);
				if (done != null) {
					TradeAdvancements.checkMarket(player, market, now);
					TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
				}
				ServerPlayNetworking.send(player, new QuestResultS2C(MarketMenu.creativeBlocked(player) ? TradeResult.CREATIVE_NOT_ALLOWED
						: done == null ? TradeResult.INSUFFICIENT_ITEMS : TradeResult.SUCCESS, QuestResultS2C.Kind.RELIEF,
						done == null ? 0 : done[1], done == null ? 0 : (int) done[0]));
				BankService.sendAccount(player);
				return;
			}
			boolean custom = target != null && target.isCustom();
			GoodsDefinition def = target == null || custom ? null : GoodsCatalog.get(target.goods());
			// S-8: a request of another mod's kind takes what its provider accepts; it is shown with its icon.
			Identifier itemId = custom ? target.custom().get().icon() : def == null ? null : def.item();
			Item item = itemId == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(itemId);
			// Requests take exact items only (with the good's components), never damaged ones.
			InventoryUtil.Match match = custom ? RequestProviders.match(target)
					: def == null ? null : new InventoryUtil.Match(item, GoodsCatalog.patch(target.goods()), false);
			if (target == null || (custom ? RequestProviders.get(target.goods()) == null : item == Items.AIR)) {
				result = TradeResult.NOT_AVAILABLE; // expired or delivered by someone else
			} else if (!Reputation.canDeliver(market, player.getUUID(), target, now)) {
				result = TradeResult.REPUTATION_TOO_LOW; // M: 3-star requests need reputation.hardQuestLevel
			} else if (InventoryUtil.count(player, match, menu.sellSlot()) < target.quantity()) {
				result = TradeResult.INSUFFICIENT_ITEMS;
			} else {
				InventoryUtil.remove(player, match, menu.sellSlot(), target.quantity());
				reward = Reputation.reward(market, player.getUUID(), target, now); // M: reward bonus of the reputation level
				reward = MerchantRanks.requestReward(player.level().getServer(), player.getUUID(), reward); // W-1: wealthy merchant
				Payments.receive(player, reward, request.useCard());
				Reputation.onDeliver(market, player.getUUID(), target, now);
				Development.onRequest(market, player, reward, now); // N-2
				target.resident().ifPresent(asker -> FriendshipService.onFavourDone(player, market, asker, now)); // Z-3
				LedgerService.onRequestDelivered(player, custom ? null : target.goods(), target.quantity(), reward); // T
				TradeAdvancements.event(player, TradeAdvancements.QUEST_DELIVERED, target.difficulty()); // R
				TradeAdvancements.checkMarket(player, market, now);
				TradeAdvancements.checkWealth(player);
				market.requests().remove(target);
				registry.setDirty();
				result = TradeResult.SUCCESS;
				if (TradeExpansionConfig.get().log.trades) {
					TradeExpansion.LOGGER.info("{} DELIVER {} x{} @market#{} reward={}{}{}{}", player.getPlainTextName(), custom ? target.goods() : itemId,
							target.quantity(), market.id(), CoinItem.formatCopper(reward), request.useCard() ? " (card)" : "",
							custom ? " item=" + itemId : "", target.isOrder() ? " order" : target.event().map(e -> " event=" + e).orElse(""));
				}
				TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
				TradeExpansionEvents.REQUEST_COMPLETED.invoker().onRequestCompleted(new TradeExpansionEvents.RequestCompleted(
						player, TradeExpansionEvents.RequestKind.GOODS, market.id(), market.id(), target.goods(), itemId,
						target.quantity(), reward, request.useCard())); // S
			}
		}
		ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.DELIVER, reward, 0));
		BankService.sendAccount(player);
	}
}
