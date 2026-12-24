package com.akf.tradeexpansion.development;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiFunction;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoalMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.VillageWorkMath;
import com.akf.tradeexpansion.data.FacilityDefinition;
import com.akf.tradeexpansion.data.WorkGoals;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketFactory;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.market.VillageWork;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * AC-5 (v1.52): the villages' work goals. A market with villagers posts one goal (when it is touched); players give
 * materials and coins in the development tab; the finished goal raises the level of that work site, which makes its
 * goods restock faster, keep more stock, count as villagers' work (AC-1 / AC-2) and adds goods to the market.
 */
public final class WorkGoalService {
	private WorkGoalService() {
	}

	private static TradeExpansionConfig.Villager config() {
		return TradeExpansionConfig.get().villager;
	}

	/** Whether {@code market} posts goals: on, development on there, enough villagers, and goals in the data. */
	public static boolean enabled(Market market) {
		TradeExpansionConfig.Villager c = config();
		return c.goals && Development.enabled(market) && market.villagePeople() >= c.goalMinVillagers && !WorkGoals.all().isEmpty();
	}

	/** The name of a goal ({@code work_goal.<ns>.<path>}). */
	public static Component name(Identifier id) {
		return Component.translatable("work_goal." + id.getNamespace() + "." + id.getPath());
	}

	/**
	 * Posts a goal when there is none, or when nobody helped with the current one for {@code villager.goalExpireDays}
	 * (or it is no longer valid). Called when the market is touched.
	 *
	 * @return whether the goal changed
	 */
	public static boolean refresh(ServerLevel level, Market market, long now) {
		if (!enabled(market)) return false;
		long today = Math.floorDiv(now, PriceModel.TICKS_PER_DAY);
		Market.Goal goal = market.goal();
		Identifier exclude = null;
		if (goal != null) {
			boolean valid = WorkGoals.get(goal.id()) != null && market.workSites().getOrDefault(goal.id(), 0) < config().goalMaxLevel;
			if (valid && !GoalMath.expired(goal.posted(), today, config().goalExpireDays, goal.helped())) return false;
			exclude = goal.id();
		}
		Market.Goal next = choose(level, market, today, exclude);
		if (next == null && goal == null) return false;
		market.setGoal(next);
		return true;
	}

	/** A new goal for {@code market} on {@code today}, not {@code exclude} when another can be chosen; null when none can. */
	public static Market.Goal choose(ServerLevel level, Market market, long today, Identifier exclude) {
		TradeExpansionConfig.Villager c = config();
		List<Identifier> ids = new ArrayList<>();
		List<Double> weights = new ArrayList<>();
		String trait = VillageWork.trait(market);
		for (Map.Entry<Identifier, WorkGoals.Definition> e : WorkGoals.all().entrySet()) {
			if (market.workSites().getOrDefault(e.getKey(), 0) >= c.goalMaxLevel) continue;
			WorkGoals.Definition def = e.getValue();
			int shortGoods = 0;
			int lowNeeds = 0;
			for (Identifier g : def.goods()) {
				if (market.shortages().containsKey(g)) shortGoods++;
				GoodState state = market.good(g);
				GoodParams p = state == null ? null : market.params(g);
				if (p != null && VillageWork.shoppingPerDay(market, g) > 0 && state.stock() < p.targetStock()) lowNeeds++;
			}
			ids.add(e.getKey());
			weights.add(GoalMath.weight(!def.trait().isEmpty() && def.trait().equals(trait), shortGoods, lowNeeds));
		}
		if (ids.size() > 1 && exclude != null) {
			int i = ids.indexOf(exclude);
			if (i >= 0) {
				ids.remove(i);
				weights.remove(i);
			}
		}
		Random random = new Random(MarketFactory.seed(level, market.center()) ^ (today * 0x2545F4914F6CDD1DL) ^ 0x60A1L);
		int pick = GoalMath.pick(weights, random);
		if (pick < 0) return null;
		Identifier id = ids.get(pick);
		return new Market.Goal(id, market.workSites().getOrDefault(id, 0) + 1, today, Map.of(), 0, List.of());
	}

	/** Items of {@code wanted} the current goal still needs. */
	public static int left(Market.Goal goal, FacilityDefinition.Wanted wanted) {
		return Math.max(0, GoalMath.required(wanted.count(), goal.level()) - goal.given().getOrDefault(wanted.key(), 0));
	}

	/** Copper the current goal still needs. */
	public static long coinsLeft(Market.Goal goal, WorkGoals.Definition def) {
		return Math.max(0, GoalMath.coins(def.coins(), goal.level()) - goal.coins());
	}

	/** Whether everything the goal needs has been given. */
	public static boolean ready(Market.Goal goal, WorkGoals.Definition def) {
		for (FacilityDefinition.Wanted w : def.materials()) if (left(goal, w) > 0) return false;
		return coinsLeft(goal, def) <= 0;
	}

	/**
	 * Gives the materials the player carries, up to what the goal still needs.
	 *
	 * @param take  removes up to n matching items from the player: (wanted, n) → items taken
	 * @param value copper value of one item of a material
	 * @return items given (0 when there is no goal or nothing to give)
	 */
	public static int giveItems(ServerPlayer player, Market market, BiFunction<FacilityDefinition.Wanted, Integer, Integer> take,
			java.util.function.ToDoubleFunction<FacilityDefinition.Wanted> value, long now) {
		Market.Goal goal = market.goal();
		WorkGoals.Definition def = goal == null ? null : WorkGoals.get(goal.id());
		if (def == null) return 0;
		Map<String, Integer> given = new LinkedHashMap<>(goal.given());
		int items = 0;
		double worth = 0;
		for (FacilityDefinition.Wanted w : def.materials()) {
			int want = left(goal, w);
			if (want <= 0) continue;
			int taken = take.apply(w, want);
			if (taken <= 0) continue;
			given.merge(w.key(), taken, Integer::sum);
			items += taken;
			worth += taken * value.applyAsDouble(w);
		}
		if (items == 0) return 0;
		Market.Goal updated = new Market.Goal(goal.id(), goal.level(), goal.posted(), Map.copyOf(given), goal.coins(), helped(goal, player, worth));
		market.setGoal(updated);
		finishIfReady((ServerLevel) player.level(), market, player, now);
		return items;
	}

	/** Copper the player may give now: at most what the goal still needs. */
	public static long coinsAccepted(Market market, long amount) {
		Market.Goal goal = market.goal();
		WorkGoals.Definition def = goal == null ? null : WorkGoals.get(goal.id());
		if (def == null) return 0;
		return Math.max(0, Math.min(amount, coinsLeft(goal, def)));
	}

	/** Records {@code amount} copper (already paid) from the player toward the goal. */
	public static void giveCoins(ServerPlayer player, Market market, long amount, long now) {
		Market.Goal goal = market.goal();
		if (goal == null || amount <= 0) return;
		market.setGoal(new Market.Goal(goal.id(), goal.level(), goal.posted(), goal.given(), goal.coins() + amount, helped(goal, player, amount)));
		finishIfReady((ServerLevel) player.level(), market, player, now);
	}

	private static List<Market.Help> helped(Market.Goal goal, ServerPlayer player, double worth) {
		List<Market.Help> helpers = new ArrayList<>();
		boolean found = false;
		for (Market.Help h : goal.helpers()) {
			if (h.player().equals(player.getUUID())) {
				helpers.add(new Market.Help(h.player(), player.getPlainTextName(), h.value() + worth));
				found = true;
			} else {
				helpers.add(h);
			}
		}
		if (!found) helpers.add(new Market.Help(player.getUUID(), player.getPlainTextName(), worth));
		return List.copyOf(helpers);
	}

	/** Finishes the goal when everything was given: the site's level, points and reputation, the news, the next goal. */
	public static boolean finishIfReady(ServerLevel level, Market market, ServerPlayer by, long now) {
		Market.Goal goal = market.goal();
		WorkGoals.Definition def = goal == null ? null : WorkGoals.get(goal.id());
		if (def == null || !ready(goal, def)) return false;
		TradeExpansionConfig.Villager c = config();
		market.workSites().put(goal.id(), Math.min(c.goalMaxLevel, goal.level()));
		WorkSiteDecor.onSiteRaised(level, market, goal.id()); // v1.57: a plot near the market for each level
		double all = goal.helpers().stream().mapToDouble(Market.Help::value).sum();
		for (Market.Help h : goal.helpers()) {
			double points = GoalMath.share(h.value(), all, c.goalPoints * goal.level());
			if (points > 0) Development.add(market, h.player(), h.name(), points, now);
			double rep = GoalMath.share(h.value(), all, c.goalReputation * goal.level());
			if (rep > 0) Reputation.add(market, h.player(), rep, now);
		}
		Component message = Component.translatable("message.ak_trade_expansion.work_goal.finished", MarketNames.name(market), name(goal.id()), goal.level())
				.withStyle(ChatFormatting.GREEN);
		for (Market.Help h : goal.helpers()) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(h.player());
			if (p != null) p.sendSystemMessage(message);
		}
		if (by != null && goal.helpers().stream().noneMatch(h -> h.player().equals(by.getUUID()))) by.sendSystemMessage(message);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("Market #{} finished the work goal {} (site level {})", market.id(), goal.id(), goal.level());
		}
		// The news on the boards around (AB-5): named after the one who gave the most.
		goal.helpers().stream().max(java.util.Comparator.comparingDouble(Market.Help::value)).ifPresent(most ->
				com.akf.tradeexpansion.adventure.AdventureService.addFeat(market, new com.akf.tradeexpansion.adventure.Feat(
						com.akf.tradeexpansion.adventure.Feat.Kind.WORK_GOAL, most.name(), com.akf.tradeexpansion.adventure.AdventureService.day(now),
						java.util.Optional.of(goal.id()))));
		market.setGoal(null);
		market.setGoal(choose(level, market, Math.floorDiv(now, PriceModel.TICKS_PER_DAY), goal.id()));
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		MarketFactory.resize(level, market, registry.linkedTo(level.dimension())); // the site's goods
		return true;
	}

	// ---- the sites' effects ----

	/** Sum of the levels of the sites that make {@code goodsId} (0 when goals are off). */
	public static int siteLevel(Market market, Identifier goodsId) {
		if (!config().goals || market.workSites().isEmpty()) return 0;
		int sum = 0;
		for (Map.Entry<Identifier, Integer> e : market.workSites().entrySet()) {
			WorkGoals.Definition def = WorkGoals.get(e.getKey());
			if (def != null && def.goods().contains(goodsId)) sum += e.getValue();
		}
		return sum;
	}

	/** Multiplier of the target stock T of {@code goodsId}. */
	public static double stockMultiplier(Market market, Identifier goodsId) {
		return GoalMath.siteMultiplier(siteLevel(market, goodsId), config().goalStockPerLevel);
	}

	/** Multiplier of the restock r of {@code goodsId}. */
	public static double restockMultiplier(Market market, Identifier goodsId) {
		return GoalMath.siteMultiplier(siteLevel(market, goodsId), config().goalRestockPerLevel);
	}

	/** Villager levels the sites add to the work on {@code goodsId} (AC-1 / AC-2). */
	public static int work(Market market, Identifier goodsId) {
		return siteLevel(market, goodsId) * config().goalWorkPerLevel;
	}

	/** Profession levels the sites add to the village's trait (to the first profession of each site's family). */
	public static Map<String, Integer> traitWork(Market market) {
		Map<String, Integer> work = new LinkedHashMap<>();
		if (!config().goals) return work;
		market.workSites().forEach((id, lvl) -> {
			WorkGoals.Definition def = WorkGoals.get(id);
			List<String> family = def == null ? null : VillageWorkMath.TRAITS.get(def.trait());
			if (family != null && !family.isEmpty()) work.merge(family.getFirst(), lvl * config().goalWorkPerLevel, Integer::sum);
		});
		return work;
	}

	/** Goods the sites add to the market's count. */
	public static int extraGoods(Market market) {
		if (!config().goals) return 0;
		int levels = 0;
		for (Map.Entry<Identifier, Integer> e : market.workSites().entrySet()) if (WorkGoals.get(e.getKey()) != null) levels += e.getValue();
		return GoalMath.extraGoods(levels, config().goalExtraGoods);
	}

	/** The sites' goods, highest site first, in each site's order. */
	public static List<Identifier> goods(Market market) {
		List<Identifier> goods = new ArrayList<>();
		if (extraGoods(market) <= 0) return goods;
		List<Map.Entry<Identifier, Integer>> sites = new ArrayList<>(market.workSites().entrySet());
		sites.sort(Map.Entry.<Identifier, Integer>comparingByValue(java.util.Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()));
		for (Map.Entry<Identifier, Integer> e : sites) {
			WorkGoals.Definition def = WorkGoals.get(e.getKey());
			if (def == null) continue;
			for (Identifier g : def.goods()) if (!goods.contains(g)) goods.add(g);
		}
		return goods;
	}
}
