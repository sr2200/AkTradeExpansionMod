package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.core.DemandMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.Development;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketFactory;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.trade.InventoryUtil;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * AB-7 (v1.36): a village whose villagers died (not by a player's hand) calls for relief: relief requests for food and
 * timber that anyone may deliver part of. Every delivery pays coins and reputation; when a request is filled the village
 * grows (development points shared by who delivered, vigor) and it is news on the boards.
 */
public final class ReliefService {
	/** Players this close to the market are told when it calls for relief or a request is filled. */
	private static final double NOTIFY_RADIUS = 128;
	/** Relief requests ask for at least / at most this many units. */
	static final int MIN_UNITS = 8;
	static final int MAX_UNITS = 128;
	/** v1.93: goods whose {@link #MAX_UNITS} units are worth less than this share of the wanted value are too cheap. */
	private static final double MIN_VALUE_SHARE = 0.5;

	/** Times (market clock) villagers died lately, per market id. Not saved: a restart forgets the deaths. */
	private static final Map<Long, Deque<Long>> DEATHS = new HashMap<>();

	private ReliefService() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	public static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager && entity.level() instanceof ServerLevel level && !(source.getEntity() instanceof ServerPlayer)) {
				onVillagerDied(level, entity.blockPosition());
			}
		});
	}

	/** AB-7: relief requests in {@code market}. */
	public static List<Request> requests(Market market) {
		return market.requests().stream().filter(Request::isRelief).toList();
	}

	/** AB-7: a villager died at {@code pos} (not killed by a player). */
	static void onVillagerDied(ServerLevel level, BlockPos pos) {
		TradeExpansionConfig.Adventure config = config();
		if (!config.relief) return;
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Market market = registry.nearestWithin(level.dimension(), pos, TradeExpansionConfig.get().market.levelRadius);
		if (market == null || market.isCamp()) return;
		long now = MarketClock.now(level);
		Deque<Long> deaths;
		synchronized (DEATHS) {
			deaths = DEATHS.computeIfAbsent(market.id(), id -> new ArrayDeque<>());
			deaths.addLast(now);
			while (!deaths.isEmpty() && deaths.peekFirst() <= now - PriceModel.TICKS_PER_DAY) deaths.removeFirst();
			if (!AdventureMath.reliefDue(deaths.stream().mapToLong(Long::longValue).toArray(), now, PriceModel.TICKS_PER_DAY, config.reliefDeaths)) return;
			if (!requests(market).isEmpty()) return; // already calling for relief
			deaths.clear();
			// v1.89: turning villagers into zombies again and again (to cure them) is no way to earn
			if (!AdventureMath.reliefRested(market.lastRelief(), now, PriceModel.TICKS_PER_DAY, config.reliefCooldownDays)) {
				TradeExpansion.LOGGER.info("Market #{} does not call for relief again yet (relief came {} days ago)", market.id(),
						String.format(java.util.Locale.ROOT, "%.1f", (now - market.lastRelief()) / (double) PriceModel.TICKS_PER_DAY));
				return;
			}
		}
		if (post(level, market, now)) registry.setDirty();
	}

	/**
	 * AB-7: {@code market} calls for relief: {@code adventure.reliefGoods} relief requests for consumable goods it deals
	 * in (food, timber; B-3). Goods too cheap to reach half of {@code adventure.reliefValue} are asked for only when there
	 * are not enough others, the dearest first (v1.93). The players near the market are told.
	 *
	 * @return whether any request was posted
	 */
	public static boolean post(ServerLevel level, Market market, long now) {
		TradeExpansionConfig.Adventure config = config();
		List<Identifier> candidates = new ArrayList<>();
		for (Identifier goodsId : market.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (def == null || !def.sell() || def.unit() != 1 || def.autoAdd().isPresent() || def.components().isPresent()
					|| market.isSpecial(goodsId) || market.params(goodsId) == null) continue;
			if (!new ItemStack(BuiltInRegistries.ITEM.getValue(def.item())).is(GoodsDefinition.CONSUMABLES)) continue;
			candidates.add(goodsId);
		}
		if (candidates.isEmpty()) return false;
		List<Identifier> cheap = new ArrayList<>(candidates);
		candidates.removeIf(id -> !AdventureMath.reliefWorthwhile(config.reliefValue, market.params(id).basePrice(), MAX_UNITS, MIN_VALUE_SHARE));
		cheap.removeAll(candidates);
		cheap.sort(Comparator.comparingDouble((Identifier id) -> market.params(id).basePrice()).reversed());
		Random random = new Random(MarketFactory.seed(level, market.center()) ^ now);
		long deadline = now + Math.round(config.reliefDays * PriceModel.TICKS_PER_DAY);
		List<Component> names = new ArrayList<>();
		for (int i = 0; i < config.reliefGoods && !(candidates.isEmpty() && cheap.isEmpty()); i++) {
			Identifier goodsId = candidates.isEmpty() ? cheap.removeFirst() : candidates.remove(random.nextInt(candidates.size()));
			double base = market.params(goodsId).basePrice();
			int quantity = AdventureMath.reliefQuantity(config.reliefValue, base, MIN_UNITS, MAX_UNITS);
			long reward = AdventureMath.reliefReward(base, quantity, config.reliefRewardRatio);
			market.requests().add(Request.relief(market.takeRequestId(), goodsId, quantity, reward, deadline));
			names.add(goodsName(goodsId));
		}
		TradeExpansion.LOGGER.info("Market #{} calls for relief: {}", market.id(), names.stream().map(Component::getString).toList());
		tell(level, market, List.of(), Component.translatable("message.ak_trade_expansion.relief.call", MarketNames.name(market), join(names))
				.withStyle(ChatFormatting.YELLOW));
		return true;
	}

	/** The goods' item name. */
	public static Component goodsName(Identifier goodsId) {
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		return def == null ? Component.literal(goodsId.toString()) : new ItemStack(BuiltInRegistries.ITEM.getValue(def.item())).getHoverName();
	}

	/** "A・B・C" (with the separator of the language). */
	public static Component join(List<Component> names) {
		MutableComponent text = Component.empty();
		for (int i = 0; i < names.size(); i++) {
			if (i > 0) text.append(Component.translatable("message.ak_trade_expansion.relief.separator"));
			text.append(names.get(i));
		}
		return text;
	}

	/**
	 * AB-7: {@code player} delivers what they hold (up to what is still wanted) to the relief request {@code target}.
	 *
	 * @return {units, reward}, or {@code null} when the player holds none
	 */
	public static long[] deliver(ServerPlayer player, MarketRegistry registry, Market market, Request target, Container sellSlot, boolean card, long now) {
		GoodsDefinition def = GoodsCatalog.get(target.goods());
		if (def == null) return null;
		InventoryUtil.Match match = new InventoryUtil.Match(BuiltInRegistries.ITEM.getValue(def.item()), GoodsCatalog.patch(target.goods()), false);
		int units = Math.min(InventoryUtil.count(player, match, sellSlot), target.left());
		if (units <= 0) return null;
		InventoryUtil.remove(player, match, sellSlot, units);
		market.setLastRelief(now);
		TradeExpansionConfig.Adventure config = config();
		// The reward is for the whole quantity; a delivery gets its share (rounded up), with the reputation bonus (M).
		long share = (long) Math.ceil(target.reward() * (double) units / target.quantity() - 1e-9);
		long reward = Reputation.reward(market, player.getUUID(), target.withReward(share), now);
		reward = MerchantRanks.requestReward(player.level().getServer(), player.getUUID(), reward); // W-1: wealthy merchant
		Payments.receive(player, reward, card);
		double reputation = share * TradeExpansionConfig.get().reputation.pointsPerCoin * config.reliefReputationMultiplier;
		if (reputation > 0) Reputation.add(market, player.getUUID(), reputation, now);
		Development.onRequest(market, player, share, now); // N-2, like a delivered request
		LedgerService.onReliefDelivered(player, target.goods(), units, reward); // T
		TradeAdvancements.event(player, TradeAdvancements.RELIEF_GIVEN);
		TradeAdvancements.checkWealth(player);
		Request after = target.withRelief(target.relief().orElseThrow().add(player.getUUID(), player.getPlainTextName(), units));
		int index = market.requests().indexOf(target);
		if (after.left() <= 0) {
			market.requests().remove(index);
			filled(player, market, after, reward, card, now);
		} else {
			market.requests().set(index, after);
		}
		registry.setDirty();
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} RELIEF {} x{} @market#{} reward={}{} ({} / {})", player.getPlainTextName(), target.goods(), units, market.id(),
					CoinItem.formatCopper(reward), card ? " (card)" : "", after.quantity() - after.left(), after.quantity());
		}
		return new long[] {units, reward};
	}

	/** AB-7: the relief request {@code request} got all it wanted; {@code player} delivered the last units. */
	private static void filled(ServerPlayer player, Market market, Request request, long lastReward, boolean card, long now) {
		TradeExpansionConfig.Adventure config = config();
		Request.Relief relief = request.relief().orElseThrow();
		double value = request.reward() / Math.max(1e-9, config.reliefRewardRatio); // the goods' worth at the base price
		double points = 0;
		boolean develops = Development.enabled(market);
		if (develops) {
			for (Request.Relief.Given g : relief.given()) {
				points += Development.add(market, g.player(), g.name(), value * config.reliefDevelopmentRatio * g.count() / request.quantity(), now);
			}
			market.setVigor(DemandMath.vigor(market.vigor(), config.reliefVigor));
		}
		Request.Relief.Given most = relief.given().stream().max(Comparator.comparingInt(Request.Relief.Given::count)).orElseThrow();
		AdventureService.addFeat(market, new Feat(Feat.Kind.RELIEF, most.name(), AdventureService.day(now), Optional.of(request.goods())));
		MinecraftServer server = player.level().getServer();
		LedgerService.onReliefFilled(server, relief.given().stream().map(Request.Relief.Given::player).toList()); // W-1
		ServerLevel level = server.getLevel(market.dimension());
		Component message = develops
				? Component.translatable("message.ak_trade_expansion.relief.filled_grow", MarketNames.name(market), goodsName(request.goods()),
						(long) Math.floor(points), (long) Math.floor(market.vigor()))
				: Component.translatable("message.ak_trade_expansion.relief.filled", MarketNames.name(market), goodsName(request.goods()));
		List<ServerPlayer> givers = new ArrayList<>();
		for (Request.Relief.Given g : relief.given()) {
			ServerPlayer p = server.getPlayerList().getPlayer(g.player());
			if (p != null) givers.add(p);
		}
		if (level != null) tell(level, market, givers, message.copy().withStyle(ChatFormatting.GREEN));
		TradeExpansion.LOGGER.info("The relief request for {} at market #{} was filled by {} players", request.goods(), market.id(), relief.given().size());
		GoodsDefinition def = GoodsCatalog.get(request.goods());
		TradeExpansionEvents.REQUEST_COMPLETED.invoker().onRequestCompleted(new TradeExpansionEvents.RequestCompleted(
				player, TradeExpansionEvents.RequestKind.RELIEF, market.id(), market.id(), request.goods(),
				def == null ? request.goods() : def.item(), request.quantity(), lastReward, card)); // S
	}

	/** {@code others} (wherever they are) and the players near the market. */
	private static void tell(ServerLevel level, Market market, List<ServerPlayer> others, Component message) {
		for (ServerPlayer p : others) p.sendSystemMessage(message);
		for (ServerPlayer p : level.players()) {
			if (!others.contains(p) && market.horizontalDistanceTo(p.blockPosition()) <= NOTIFY_RADIUS) p.sendSystemMessage(message);
		}
	}

	/** Forgets the deaths (tests). */
	public static void clearDeaths() {
		synchronized (DEATHS) {
			DEATHS.clear();
		}
	}
}
