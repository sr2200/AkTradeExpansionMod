package com.akf.tradeexpansion.market;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.core.VillageWorkMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.phys.AABB;

/**
 * AC (v1.48): the village's villagers and what they make. They are counted with the level check
 * ({@link MarketFactory#resize}), since unloaded villagers cannot be counted when the market is touched later.
 * AC-1: the goods of their professions restock faster; AC-2: those goods are cheaper, skilled villagers add goods and
 * the strongest family of professions is the village's trait.
 */
public final class VillageWork {
	private VillageWork() {
	}

	/** What the villagers around a market do: profession → sum of levels, and → villagers of level 4 or 5. */
	public record Counts(Map<String, Integer> work, Map<String, Integer> skilled, int people) {
	}

	/** Counts the villagers around {@code center} by profession (no jobless / nitwits). */
	public static Counts count(ServerLevel level, BlockPos center) {
		Map<String, Integer> work = new TreeMap<>();
		Map<String, Integer> skilled = new TreeMap<>();
		int people = 0;
		int radius = TradeExpansionConfig.get().market.levelRadius;
		AABB box = new AABB(center).inflate(radius, MarketFactory.VILLAGER_HEIGHT, radius);
		for (Villager v : level.getEntitiesOfClass(Villager.class, box,
				v -> DistanceModel.horizontalDistance(v.getX(), v.getZ(), center.getX() + 0.5, center.getZ() + 0.5) <= radius)) {
			people++;
			var data = v.getVillagerData();
			var key = data.profession().unwrapKey().orElse(null);
			if (key == null || key.equals(VillagerProfession.NONE) || key.equals(VillagerProfession.NITWIT)) continue;
			String profession = key.identifier().getPath();
			work.merge(profession, Math.max(1, data.level()), Integer::sum);
			if (data.level() >= VillageWorkMath.SKILLED_LEVEL) skilled.merge(profession, 1, Integer::sum);
		}
		return new Counts(work, skilled, people);
	}

	/** Counts the villagers again and keeps the result in {@code market}. */
	public static void recount(ServerLevel level, Market market) {
		Counts counts = count(level, market.center());
		market.setVillageWork(counts.work(), counts.skilled());
		market.setVillagePeople(counts.people());
	}

	private static boolean on() {
		return TradeExpansionConfig.get().villager.production;
	}

	private static int work(Market market, Identifier goodsId) {
		if (!on()) return 0;
		int sites = com.akf.tradeexpansion.development.WorkGoalService.work(market, goodsId); // AC-5 (v1.52): the work sites help
		if (market.villageWork().isEmpty() || !goodsId.getNamespace().equals(TradeExpansion.MOD_ID)) return sites;
		return VillageWorkMath.work(market.villageWork(), goodsId.getPath()) + sites;
	}

	/** AC-1: multiplier of the restock r of {@code goodsId} at {@code market} (1 when off or nobody makes it). */
	public static double restockMultiplier(Market market, Identifier goodsId) {
		TradeExpansionConfig.Villager c = TradeExpansionConfig.get().villager;
		return VillageWorkMath.restockMultiplier(work(market, goodsId), c.productionPerLevel, c.productionMax);
	}

	/** AC-2: multiplier of B of {@code goodsId} at {@code market} (1 when off or nobody makes it). */
	public static double priceMultiplier(Market market, Identifier goodsId) {
		TradeExpansionConfig.Villager c = TradeExpansionConfig.get().villager;
		return VillageWorkMath.priceMultiplier(work(market, goodsId), c.productionPricePerLevel, c.productionPriceMax);
	}

	/** AC-2: how many goods the skilled villagers add to the market's count. */
	public static int extraGoods(Market market) {
		if (!on()) return 0;
		return VillageWorkMath.extraGoods(market.villageSkilled(), TradeExpansionConfig.get().villager.productionExtraGoods);
	}

	/**
	 * AC-2: the goods the skilled villagers bring, most skilled profession first (then by name), in the table's order.
	 * Goods missing from the catalog are left out.
	 */
	public static List<Identifier> goods(Market market) {
		List<Identifier> goods = new ArrayList<>();
		if (extraGoods(market) <= 0) return goods;
		List<Map.Entry<String, Integer>> skilled = new ArrayList<>(market.villageSkilled().entrySet());
		skilled.sort(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()));
		for (Map.Entry<String, Integer> e : skilled) {
			for (String path : VillageWorkMath.GOODS.getOrDefault(e.getKey(), List.of())) {
				Identifier id = TradeExpansion.id(path);
				if (GoodsCatalog.get(id) != null && !goods.contains(id)) goods.add(id);
			}
		}
		return goods;
	}

	/** AC-3 (v1.50): items of {@code goodsId} the village's villagers buy from the stock per day (0 when off or not needed). */
	public static double shoppingPerDay(Market market, Identifier goodsId) {
		TradeExpansionConfig.Villager c = TradeExpansionConfig.get().villager;
		if (!c.shopping || market.villagePeople() <= 0 || !goodsId.getNamespace().equals(TradeExpansion.MOD_ID)) return 0.0;
		return VillageWorkMath.shoppingPerDay(market.villagePeople(), goodsId.getPath(), c.shoppingPerVillager);
	}

	/** AC-3: multiplier of B for buying {@code perDay} items a day of a good with half-life H and elasticity τ. */
	public static double shoppingPriceMultiplier(double perDay, double halfLifeDays, double elasticity) {
		return VillageWorkMath.shoppingPriceMultiplier(perDay, halfLifeDays, elasticity, TradeExpansionConfig.get().villager.shoppingPriceMax);
	}

	/** AC-3: the multiplier of B the villagers' shopping puts on {@code goodsId} at {@code market} (1 when none). */
	public static double shoppingPriceMultiplier(Market market, Identifier goodsId) {
		double perDay = shoppingPerDay(market, goodsId);
		if (perDay <= 0) return 1.0;
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		var state = market.good(goodsId);
		if (def == null || state == null) return 1.0;
		GoodParams p = def.params(state.priceFactor(), 1.0, TradeExpansionConfig.get());
		return shoppingPriceMultiplier(perDay, p.halfLifeDays(), p.elasticity());
	}

	/** Market id to the last line of {@link #log}, so that a village is written again only when something changed. */
	private static final Map<Long, String> LOGGED = new java.util.concurrent.ConcurrentHashMap<>();

	/** What the villagers do to the prices and the restock of {@code market}, for the log (once a day at most). */
	static void log(Market market) {
		if (!TradeExpansionConfig.get().log.trades) return;
		List<String> shopping = new ArrayList<>();
		List<String> made = new ArrayList<>();
		for (Identifier goodsId : market.goods().keySet()) {
			double dearer = shoppingPriceMultiplier(market, goodsId);
			if (dearer > 1.005) shopping.add(String.format(java.util.Locale.ROOT, "%s x%.2f", goodsId.getPath(), dearer));
			double restock = restockMultiplier(market, goodsId);
			if (restock > 1.005) made.add(String.format(java.util.Locale.ROOT, "%s x%.2f", goodsId.getPath(), restock));
		}
		String line = "people " + market.villagePeople() + ", trait " + (trait(market).isEmpty() ? "none" : trait(market)) + ", shopping " + shopping
				+ ", made " + made;
		if (!line.equals(LOGGED.put(market.id(), line))) TradeExpansion.LOGGER.info("Village of market #{}: {}", market.id(), line);
	}

	public static void init() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s -> LOGGED.clear());
	}

	/** AC-2: the village's trait ("" when none or off). */
	public static String trait(Market market) {
		if (!on()) return "";
		Map<String, Integer> levels = new TreeMap<>(market.villageWork());
		com.akf.tradeexpansion.development.WorkGoalService.traitWork(market).forEach((k, v) -> levels.merge(k, v, Integer::sum)); // AC-5
		return VillageWorkMath.trait(levels);
	}
}
