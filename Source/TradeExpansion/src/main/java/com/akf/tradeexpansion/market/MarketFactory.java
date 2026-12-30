package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DevelopmentMath;
import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.GoodsSelector;
import com.akf.tradeexpansion.core.MarketLevel;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.MarketContext;
import com.akf.tradeexpansion.data.MarketProfile;
import com.akf.tradeexpansion.data.MarketProfiles;
import com.akf.tradeexpansion.data.condition.MarketCondition;
import com.akf.tradeexpansion.development.FacilityBonuses;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Builds the goods of a market: profile choice, level, goods selection (design D-1 / D-4).
 */
public final class MarketFactory {
	/** Villagers are counted within this height above / below the market center (D-4). */
	static final int VILLAGER_HEIGHT = 32;

	/** AB-24 (v1.74): the goods outside N a camp deals in too. */
	private static final Set<Identifier> CAMP_AUTO_GOODS = Set.of(TradeExpansion.id("emerald_coin"), TradeExpansion.id("expedition_permit"),
			TradeExpansion.id("expedition_insurance"));

	private MarketFactory() {
	}

	/** Seed of every random choice of a market: same place, same goods (D-1). */
	public static long seed(ServerLevel level, BlockPos center) {
		return level.getSeed() ^ center.asLong() * 0x9E3779B97F4A7C15L;
	}

	/**
	 * Seed of the goods draw (D-1): {@link #seed} with the number of rerolls mixed in (v0.77), so each
	 * {@code market reroll} draws other goods. With no reroll it is {@link #seed} itself (markets keep their goods).
	 */
	public static long goodsSeed(ServerLevel level, Market market) {
		return seed(level, market.center()) ^ rerollSalt(market.rerolls());
	}

	static long rerollSalt(int rerolls) {
		return rerolls * 0xC2B2AE3D27D4EB4FL;
	}

	/** D-4 (v1.86): worlds from before the staples get them when the server starts, also in markets nobody visits. */
	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			MarketRegistry registry = MarketRegistry.get(server);
			int changed = 0;
			for (Market market : List.copyOf(registry.all())) {
				ServerLevel level = server.getLevel(market.dimension());
				if (level != null && ensureStaples(level, market, registry.linkedTo(market.dimension()))) changed++;
			}
			if (changed == 0) return;
			registry.setDirty();
			TradeExpansion.LOGGER.info("Added the staple goods to {} markets", changed);
		});
	}

	/** D-4 (v1.86): {@code market.staples}: the goods every market deals in, besides the drawn ones (a camp has its own list). */
	public static List<Identifier> staples(Market market) {
		if (market.isCamp()) return List.of();
		return TradeExpansionConfig.get().market.staples.stream().map(Identifier::parse).filter(id -> {
			GoodsDefinition def = GoodsCatalog.get(id);
			return def != null && def.autoAdd().isEmpty();
		}).toList();
	}

	/**
	 * Lists the staples the market lacks: a shelved one comes back, today's special stays for good.
	 *
	 * @return {@code true} if the goods changed
	 */
	public static boolean ensureStaples(ServerLevel level, Market market, List<Market> neighbors) {
		Set<Identifier> regular = new HashSet<>(market.regularGoods());
		List<Identifier> missing = staples(market).stream().filter(id -> !regular.contains(id)).toList();
		if (missing.isEmpty()) return false;
		long now = MarketClock.now(level);
		market.refresh(now); // a shelved good recovers up to now
		Random random = new Random(goodsSeed(level, market) ^ 0x57A91EL);
		for (Identifier id : missing) {
			if (market.shelvedGoods().contains(id)) {
				if (market.isSpecial(id)) market.removeGood(id); // the shelved state wins, as in grow
				market.unshelve(id);
				continue;
			}
			market.bonusSpecials().remove(id);
			if (!market.specials().remove(id)) addGood(market, id, random, neighbors, now);
		}
		return true;
	}

	/** Fills a freshly created (empty) market: profile, level, goods (D-1). */
	public static void populate(ServerLevel level, Market market, List<Market> neighbors) {
		populate(level, market, neighbors, MarketLevel.MIN_LEVEL);
	}

	/**
	 * {@code /aktradeex market reroll}: profile and goods again with the current data packs, at the measured level (kept at
	 * least at its previous value when {@code market.shrinkOnLevelDown} is off, Q21); price factors and pressure start over.
	 */
	public static void reroll(ServerLevel level, Market market, List<Market> neighbors) {
		int previous = TradeExpansionConfig.get().market.shrinkOnLevelDown ? MarketLevel.MIN_LEVEL : market.level();
		market.goods().clear();
		market.clearShelved();
		market.specials().clear();
		market.bonusSpecials().clear();
		market.setSpecialDay(Long.MIN_VALUE); // D-5: chosen again by the next upkeep
		// Shortages and requests depend on the goods, so they are chosen again too (K).
		market.clearShortages();
		market.setShortagePeriod(Long.MIN_VALUE);
		market.trends().clear(); // P: the groups depend on the goods too
		market.setTrendPeriod(Long.MIN_VALUE);
		market.requests().clear();
		market.setLastRequestRefresh(Long.MIN_VALUE);
		market.addReroll(); // v0.77: another draw each time
		populate(level, market, neighbors, previous);
	}

	private static void populate(ServerLevel level, Market market, List<Market> neighbors, int minLevel) {
		long now = MarketClock.now(level);
		Random random = new Random(goodsSeed(level, market));
		MarketContext context = new MarketContext(level, market.center(), market.origin());

		int measured = measureLevel(level, market.center());
		if (market.isSettlement() || market.isCamp()) measured = MarketLevel.MIN_LEVEL; // AD (v1.54), AB-24
		market.setMeasuredLevel(measured);
		market.setLevel(Math.max(minLevel, DevelopmentMath.effectiveLevel(measured, levelBonus(market)))); // N-3
		market.setLastLevelCheckGameTime(now);
		market.setProfileId(MarketProfiles.choose(context, random));
		SpecialtyPrices.invalidate(); // W-3: the profile decides the specialties it stocks
		if (market.isCamp()) market.setFrontier(""); // AB-24: none is looked for
		Frontier.check(level, market); // AB-11 (v1.40): a frontier market lists supplies first

		TradeExpansionConfig config = TradeExpansionConfig.get();
		int target = goodsTarget(market, market.level());
		MarketProfile profile = MarketProfiles.get(market.profileId());
		if (market.isCamp() && profile != null) target = profile.always().size(); // AB-24: always the same goods
		List<String> selected;
		// AB-11 (v1.40): a frontier market's extra goods are supplies, listed first (so they are the last to be shelved)
		List<Identifier> supplies = Frontier.supplies(market);
		supplies = supplies.subList(0, Math.min(supplies.size(), Frontier.extraGoods(market)));
		for (Identifier id : supplies) addGood(market, id, random, neighbors, now);
		int total = target;
		target -= supplies.size() + staples(market).size();
		if (profile != null) {
			selected = GoodsSelector.select(profile.alwaysGoods(), profile.selectorPools(), market.level(), target, random);
		} else {
			TradeExpansion.LOGGER.warn("No market profile for market #{}; using the first {} goods", market.id(), target);
			selected = GoodsCatalog.all().entrySet().stream()
					.filter(e -> e.getValue().autoAdd().isEmpty())
					.limit(target).map(e -> e.getKey().toString()).toList();
		}
		if (selected.size() < target) {
			TradeExpansion.LOGGER.warn("Market #{} ({}): only {} of {} goods available", market.id(), market.profileId(), selected.size(), target);
		}
		for (String goodsId : selected) addGood(market, Identifier.parse(goodsId), random, neighbors, now);
		ensureStaples(level, market, neighbors);
		if (profile != null && !market.isCamp() && market.regularGoods().size() < total) {
			// a staple (or supply) was drawn too: another good takes its place
			Set<String> existing = new HashSet<>();
			market.regularGoods().forEach(id -> existing.add(id.toString()));
			for (String goodsId : GoodsSelector.grow(existing, profile.selectorPools(), market.level(), total, random)) addGood(market, Identifier.parse(goodsId), random, neighbors, now);
		}

		addAutoGoods(market, context, random, neighbors, now);
	}

	/** D-1 step 0: goods with auto_add conditions (e.g. the emerald coin, every market since v0.30), outside N. */
	private static boolean addAutoGoods(Market market, MarketContext context, Random random, List<Market> neighbors, long now) {
		boolean added = false;
		for (Map.Entry<Identifier, GoodsDefinition> e : GoodsCatalog.all().entrySet()) {
			List<MarketCondition> conditions = e.getValue().autoAdd().orElse(null);
			if (market.isCamp() && !CAMP_AUTO_GOODS.contains(e.getKey())) continue;
			if (conditions != null && market.good(e.getKey()) == null && MarketCondition.all(conditions, context)) {
				addGood(market, e.getKey(), random, neighbors, now);
				added = true;
			}
		}
		return added;
	}

	/**
	 * Adds auto_add goods the market lacks (markets created before a data pack change, e.g. the emerald coin of v0.30).
	 *
	 * @return {@code true} if a good was added
	 */
	public static boolean ensureAutoGoods(ServerLevel level, Market market, List<Market> neighbors) {
		boolean missing = GoodsCatalog.all().entrySet().stream()
				.anyMatch(e -> e.getValue().autoAdd().isPresent() && market.good(e.getKey()) == null);
		if (!missing) return false;
		Random random = new Random(seed(level, market.center()) ^ 0x5DEECE66DL);
		return addAutoGoods(market, new MarketContext(level, market.center(), market.origin()), random, neighbors, MarketClock.now(level));
	}

	/**
	 * Re-measures the level when the check interval has passed (D-4). Growing brings back shelved goods first, then adds
	 * new ones; shrinking (v0.27, Q21) shelves the most recently listed goods, keeping their state.
	 *
	 * @return {@code 1} if the market grew, {@code -1} if it shrank, {@code 0} otherwise
	 */
	public static int resizeIfDue(ServerLevel level, Market market, List<Market> neighbors) {
		if (market.isCamp()) return 0; // AB-24
		long now = MarketClock.now(level);
		TradeExpansionConfig config = TradeExpansionConfig.get();
		double interval = config.market.levelCheckIntervalDays * PriceModel.TICKS_PER_DAY;
		if (now - market.lastLevelCheckGameTime() < interval) return 0;
		return resize(level, market, neighbors);
	}

	/** N-3: completed facilities give a level bonus ({@code development.levelBonusThresholds}). */
	public static int levelBonus(Market market) {
		if (market.isSettlement()) return 0; // AD (v1.54): it grows with people first
		return DevelopmentMath.levelBonus(market.completedFacilities(), TradeExpansionConfig.get().development.levelBonusThresholdArray());
	}

	/**
	 * Measures the level now (a facility was completed or destroyed, N-3) and grows or shrinks the goods like
	 * {@link #resizeIfDue}.
	 *
	 * @return {@code 1} if the market grew, {@code -1} if it shrank, {@code 0} otherwise
	 */
	public static int resize(ServerLevel level, Market market, List<Market> neighbors) {
		if (market.isCamp()) return 0; // AB-24
		long now = MarketClock.now(level);
		TradeExpansionConfig config = TradeExpansionConfig.get();
		int measuredLevel = market.isSettlement() ? MarketLevel.MIN_LEVEL : measureLevel(level, market.center());
		// v1.97: a building may be completed seconds after a player comes back, while villagers are still being loaded.
		// Fewer villagers than before mean nothing then: keep the last count, and measure again at the next opening.
		if (countVillagers(level, market.center()) < market.villagePeople() && !villageLoaded(level, market.center())) {
			measuredLevel = Math.max(measuredLevel, market.measuredLevel());
		} else {
			market.setLastLevelCheckGameTime(now);
			VillageWork.recount(level, market); // AC (v1.48): what the villagers make
		}
		market.setMeasuredLevel(measuredLevel);
		// Z-2: where moving residents can find a bed (not in the Nether / End, which have no beds)
		if (!usesVillagers(level)) market.setFreeBeds((int) Math.max(0, countBeds(level, market.center()) - knownVillagers(level, market)));
		int measured = DevelopmentMath.effectiveLevel(measuredLevel, levelBonus(market)); // N-3: with the facility bonus
		if (measured < market.level() && !config.market.shrinkOnLevelDown) measured = market.level();
		ensureStaples(level, market, neighbors);
		int before = market.regularGoods().size();
		int target = goodsTarget(market, measured);
		// v0.51: the market hall changes the count without a level change
		if (measured == market.level() && (before == target || before > target && !config.market.shrinkOnLevelDown)) return 0;
		boolean grew = measured > market.level() || measured == market.level() && before < target;
		market.refresh(now); // shelved / restored goods carry their state as of now
		int oldLevel = market.level();
		market.setLevel(measured);
		if (grew) {
			grow(level, market, neighbors, target, now);
		} else {
			List<Identifier> regular = market.regularGoods();
			List<Identifier> staples = staples(market); // these stay
			int left = regular.size();
			for (int i = regular.size() - 1; i >= 0 && left > target; i--) {
				if (staples.contains(regular.get(i))) continue;
				market.shelve(regular.get(i));
				left--;
			}
		}
		if (measured == oldLevel && market.regularGoods().size() == before) return 0; // nothing more to list (profile exhausted)
		TradeExpansion.LOGGER.info("Market #{} {} to level {} ({} goods)", market.id(), grew ? "grew" : "shrank", measured, market.regularGoods().size());
		return grew ? 1 : -1;
	}

	/** Regular goods a market of {@code level} lists: D-4, plus the market hall's extra goods (v0.51). */
	public static int goodsTarget(Market market, int level) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		int target = MarketLevel.goodsCount(level, config.market.minGoods, config.market.maxGoods);
		if (market.isSettlement()) target = Math.min(target, config.settlement.goods); // AD (v1.54)
		if (market.hasFacility(FacilityKind.MARKET_HALL)) target += FacilityEffects.count(market, FacilityKind.MARKET_HALL, 0, config.development.marketHallExtraGoods); // N-11
		target += FacilityBonuses.extraGoods(market); // N-12 (v0.98): goods the buildings bring
		target += Frontier.extraGoods(market); // AB-11 (v1.40): the supplies of a frontier market
		target += VillageWork.extraGoods(market); // AC-2 (v1.48): goods of the skilled villagers
		target += com.akf.tradeexpansion.development.WorkGoalService.extraGoods(market); // AC-5 (v1.52): goods of the work sites
		target += staples(market).size(); // v1.86: the goods every market deals in
		return target;
	}

	private static void grow(ServerLevel level, Market market, List<Market> neighbors, int target, long now) {
		// Goods shelved when the market shrank come back first (last shelved, first back), with their old state.
		List<Identifier> shelved = market.shelvedGoods();
		for (int i = shelved.size() - 1; i >= 0 && market.regularGoods().size() < target; i--) {
			Identifier goodsId = shelved.get(i);
			if (market.isSpecial(goodsId)) market.removeGood(goodsId); // listed today as a special: the shelved state wins
			market.unshelve(goodsId);
		}
		// N-12 (v0.98): the goods the buildings bring come before the profile's
		Random bonusRandom = new Random(goodsSeed(level, market) ^ market.level() ^ 0x5EEDL);
		List<Identifier> bonus = new ArrayList<>(FacilityBonuses.goods(market));
		java.util.Collections.shuffle(bonus, bonusRandom);
		// AB-11 (v1.40): a frontier market's supplies before the buildings' goods
		List<Identifier> supplies = Frontier.supplies(market);
		int frontierCount = Math.min(supplies.size(), Frontier.extraGoods(market));
		bonus.addAll(0, supplies.subList(0, frontierCount));
		// AC-2 (v1.48): then the goods of the skilled villagers (those not listed yet, as many as they add)
		List<Identifier> crafts = VillageWork.goods(market).stream().filter(id -> !market.regularGoods().contains(id)).toList();
		int craftCount = Math.min(crafts.size(), VillageWork.extraGoods(market));
		bonus.addAll(frontierCount, crafts.subList(0, craftCount));
		// AC-5 (v1.52): then the goods of the work sites
		List<Identifier> sites = com.akf.tradeexpansion.development.WorkGoalService.goods(market).stream()
				.filter(id -> !market.regularGoods().contains(id) && !crafts.contains(id)).toList();
		bonus.addAll(frontierCount + craftCount, sites.subList(0, Math.min(sites.size(), com.akf.tradeexpansion.development.WorkGoalService.extraGoods(market))));
		for (Identifier id : bonus) {
			if (market.regularGoods().size() >= target) break;
			if (GoodsCatalog.get(id) == null || market.regularGoods().contains(id)) continue;
			if (market.shelvedGoods().contains(id)) {
				market.unshelve(id);
				continue;
			}
			market.bonusSpecials().remove(id);
			if (!market.specials().remove(id)) addGood(market, id, bonusRandom, neighbors, now);
		}
		Identifier profileId = market.profileId() != null ? market.profileId() : MarketProfiles.defaultFor(level.dimension());
		MarketProfile profile = MarketProfiles.get(profileId);
		if (profile == null) return;
		Set<String> existing = new HashSet<>();
		market.regularGoods().forEach(id -> existing.add(id.toString())); // auto_add goods and specials are outside N
		Random random = new Random(goodsSeed(level, market) ^ market.level());
		for (String goodsId : GoodsSelector.grow(existing, profile.selectorPools(), market.level(), target, random)) {
			Identifier id = Identifier.parse(goodsId);
			// A special chosen for good becomes a regular good with its current state (D-5).
			market.bonusSpecials().remove(id);
			if (!market.specials().remove(id)) addGood(market, id, random, neighbors, now);
		}
	}

	/**
	 * D-4: beds around the center (and, with {@code market.levelUsesVillagers}, villagers too: the lower level wins), or
	 * villagers alone in the Nether / End where beds explode.
	 */
	public static int measureLevel(ServerLevel level, BlockPos center) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		if (usesVillagers(level)) {
			return MarketLevel.level(countVillagers(level, center), config.market.villagerThresholdArray());
		}
		if (!config.market.levelUsesVillagers) return MarketLevel.level(countBeds(level, center), config.market.levelThresholdArray());
		// v0.27.5: beds and villagers both count; the lower level wins.
		return MarketLevel.levelOfBoth(countBeds(level, center), config.market.levelThresholdArray(),
				countVillagers(level, center), config.market.villagerThresholdArray());
	}

	public static boolean usesVillagers(ServerLevel level) {
		return level.dimension().equals(Level.NETHER) || level.dimension().equals(Level.END);
	}

	/** Beds within the horizontal radius, at any height (D-4). */
	public static long countBeds(ServerLevel level, BlockPos center) {
		int radius = TradeExpansionConfig.get().market.levelRadius;
		return level.getPoiManager().getInSquare(h -> h.is(PoiTypes.HOME), center, radius, PoiManager.Occupancy.ANY)
				.filter(r -> DistanceModel.horizontalDistance(r.getPos().getX(), r.getPos().getZ(), center.getX(), center.getZ()) <= radius)
				.count();
	}

	public static long countVillagers(ServerLevel level, BlockPos center) {
		int radius = TradeExpansionConfig.get().market.levelRadius;
		AABB box = new AABB(center).inflate(radius, VILLAGER_HEIGHT, radius);
		return level.getEntitiesOfClass(Villager.class, box,
				v -> DistanceModel.horizontalDistance(v.getX(), v.getZ(), center.getX() + 0.5, center.getZ() + 0.5) <= radius).size();
	}

	/** v1.97: the villagers around the market; the last count when some of them are not loaded now and fewer are seen. */
	public static long knownVillagers(ServerLevel level, Market market) {
		long seen = countVillagers(level, market.center());
		return seen >= market.villagePeople() || villageLoaded(level, market.center()) ? seen : market.villagePeople();
	}

	/**
	 * v1.97: whether the entities are loaded in every chunk around {@code center} with a bed or a job site (those are known
	 * for unloaded chunks too). Other chunks are not asked for: few villagers are there, and they may never load.
	 */
	static boolean villageLoaded(ServerLevel level, BlockPos center) {
		int radius = TradeExpansionConfig.get().market.levelRadius;
		return level.getPoiManager().getInSquare(h -> h.is(PoiTypes.HOME) || h.is(PoiTypeTags.ACQUIRABLE_JOB_SITE), center, radius, PoiManager.Occupancy.ANY)
				.mapToLong(r -> ChunkPos.pack(r.getPos().getX() >> 4, r.getPos().getZ() >> 4)).distinct()
				.allMatch(level::areEntitiesLoaded);
	}

	/**
	 * D-5: once per in-game day, replaces today's specials: goods outside the market's list, a few per level, with a
	 * higher price and a small stock. They are not counted in N, not shortages and gone the next day. Since v0.57 only
	 * goods whose grade fits the market level are picked, and expensive goods less often (market.specialUseGrade /
	 * specialPriceExponent).
	 *
	 * @return {@code true} if they changed
	 */
	public static boolean refreshSpecials(ServerLevel level, Market market, long now) {
		long day = Math.floorDiv(now, PriceModel.TICKS_PER_DAY);
		if (day == market.specialDay()) return false;
		market.setSpecialDay(day);
		for (Identifier old : List.copyOf(market.specials())) market.removeGood(old);

		TradeExpansionConfig config = TradeExpansionConfig.get();
		int regular = config.market.specialGoodsAt(market.level());
		if (market.hasFacility(FacilityKind.APPRAISER)) {
			regular += FacilityEffects.count(market, FacilityKind.APPRAISER, 0, config.development.appraiserExtraSpecials); // v0.79: the appraiser finds one more (N-11: more with its level)
		}
		// M: the last specialBonusCount specials are shown only to players with a good reputation.
		int bonus = config.reputation.enabled ? config.reputation.specialBonusCount : 0;
		int count = regular + bonus;
		List<GoodsSelector.SpecialCandidate> candidates = new ArrayList<>();
		Set<Identifier> shelved = new HashSet<>(market.shelvedGoods());
		for (Map.Entry<Identifier, GoodsDefinition> e : GoodsCatalog.all().entrySet()) {
			GoodsDefinition def = e.getValue();
			// Buyable plain goods only; tokens such as the emerald coin (auto_add / unit > 1) are excluded.
			if (!def.buy() || def.unit() != 1 || def.autoAdd().isPresent()) continue;
			if (market.good(e.getKey()) != null || shelved.contains(e.getKey())) continue;
			candidates.add(new GoodsSelector.SpecialCandidate(e.getKey().toString(), def.basePrice(), def.grade()));
		}
		candidates.sort(java.util.Comparator.comparing(GoodsSelector.SpecialCandidate::goods)); // stable order for the seeded choice
		Random random = new Random(seed(level, market.center()) ^ (day * 0x2545F4914F6CDD1DL));
		List<String> picks = GoodsSelector.pickSpecials(candidates, market.level(), count, config.market.specialUseGrade,
				config.market.specialPriceExponent, random);
		for (int i = 0; i < picks.size(); i++) {
			Identifier pick = Identifier.parse(picks.get(i));
			double priceFactor = 1 + (random.nextDouble() * 2 - 1) * config.price.jitter;
			market.addGood(pick, new GoodState(priceFactor, 0, 0, now));
			market.specials().add(pick);
			if (i >= regular) market.bonusSpecials().add(pick);
			GoodParams params = market.params(pick);
			market.good(pick).setStock(Math.max(1, Math.floor(params.targetStock() * config.market.specialStockRatio)));
		}
		return true;
	}

	/** Adds one good with a rolled priceFactor, the C-1 initial pressure and stock T. */
	private static void addGood(Market market, Identifier goodsId, Random random, List<Market> neighbors, long now) {
		if (GoodsCatalog.get(goodsId) == null || market.good(goodsId) != null) return;
		TradeExpansionConfig config = TradeExpansionConfig.get();
		double priceFactor = 1 + (random.nextDouble() * 2 - 1) * config.price.jitter;
		market.addGood(goodsId, new GoodState(priceFactor, 0, 0, now));
		GoodParams params = market.params(goodsId);
		GoodState state = market.good(goodsId);
		state.setPressure(params.clampPressure(initialPressure(goodsId, market, neighbors, now, config)));
		state.setStock(params.targetStock());
	}

	/** C-1: start from the distance-weighted average of nearby markets' X instead of 0. */
	private static double initialPressure(Identifier goodsId, Market market, List<Market> others, long now, TradeExpansionConfig config) {
		List<DistanceModel.Neighbor> neighbors = new ArrayList<>();
		for (Market other : others) {
			if (other == market) continue;
			double d = MarketRegistry.linkedDistance(other, market); // C-2: Nether ×8 when linked
			if (d >= config.distance.farRadius || other.good(goodsId) == null) continue;
			other.refresh(now);
			neighbors.add(new DistanceModel.Neighbor(d, other.good(goodsId).pressure()));
		}
		return DistanceModel.initialPressure(neighbors, config.distance.nearRadius, config.distance.farRadius, config.distance.falloffExponent);
	}
}
