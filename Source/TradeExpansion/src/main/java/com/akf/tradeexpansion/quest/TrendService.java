package com.akf.tradeexpansion.quest;

import com.akf.tradeexpansion.company.CompanyMatches;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.TrendMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketFactory;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Village trends (design P): every {@code trend.durationDays} (shifted per market) a market chooses goods groups in
 * fashion and out of fashion; the multiplier of B is applied in {@link Market#params}.
 */
public final class TrendService {
	private TrendService() {
	}

	/** Chooses the trends again when a new period has started. @return {@code true} if they changed */
	public static boolean refresh(ServerLevel level, Market market, long now) {
		TradeExpansionConfig.Trend config = TradeExpansionConfig.get().trend;
		long seed = MarketFactory.seed(level, market.center());
		long offset = TrendMath.offset(seed, config.durationDays);
		long period = TrendMath.period(now, config.durationDays, offset);
		market.setTrendEnd(TrendMath.periodEnd(period, config.durationDays, offset));
		if (period == market.trendPeriod()) return false;
		market.setTrendPeriod(period);
		roll(market, seed, period);
		CompanyMatches.applyTrends(level.getServer(), market, new Random(seed ^ period)); // AF-5
		market.trends().forEach((group, multiplier) -> TradeExpansionConfig.logPlay("Trend at market #{}: {} x{}", market.id(), group,
				String.format(java.util.Locale.ROOT, "%.2f", multiplier)));
		return true;
	}

	/** Chooses the trends of {@code period} (also after {@code market reroll}). */
	public static void roll(Market market, long seed, long period) {
		TradeExpansionConfig.Trend config = TradeExpansionConfig.get().trend;
		market.trends().clear();
		List<Identifier> candidates = candidates(market, config.minGoods);
		Random random = new Random(seed ^ (period * 0x9E3779B97F4A7C15L) ^ 0x51ED27L);
		for (int i = 0; i < config.popularCount && !candidates.isEmpty(); i++) {
			Identifier pick = candidates.remove(random.nextInt(candidates.size()));
			market.trends().put(pick, TrendMath.multiplier(random.nextDouble(), config.popularMin, config.popularMax));
		}
		for (int i = 0; i < config.unpopularCount && !candidates.isEmpty(); i++) {
			Identifier pick = candidates.remove(random.nextInt(candidates.size()));
			market.trends().put(pick, TrendMath.multiplier(random.nextDouble(), config.unpopularMin, config.unpopularMax));
		}
	}

	/** AF-5: puts {@code group} in fashion or out of it in place of another one, which takes its place if it was on the other side (nothing when the market lacks its goods). */
	public static void force(Market market, Identifier group, boolean popular, Random random) {
		TradeExpansionConfig.Trend config = TradeExpansionConfig.get().trend;
		if ((popular ? config.popularCount : config.unpopularCount) <= 0 || !candidates(market, config.minGoods).contains(group)) return;
		Map<Identifier, Double> trends = market.trends();
		Double now = trends.get(group);
		if (now != null && now > 1 == popular) return;
		trends.remove(group);
		Identifier other = trends.entrySet().stream().filter(e -> e.getValue() > 1 == popular).findFirst().map(Map.Entry::getKey).orElse(null);
		trends.remove(other);
		trends.put(group, multiplier(config, popular, random));
		if (now != null && other != null) trends.put(other, multiplier(config, !popular, random));
		Map<Identifier, Double> old = new LinkedHashMap<>(trends); // in fashion first
		trends.clear();
		old.forEach((g, m) -> { if (m > 1) trends.put(g, m); });
		old.forEach(trends::putIfAbsent);
	}

	private static double multiplier(TradeExpansionConfig.Trend config, boolean popular, Random random) {
		return popular ? TrendMath.multiplier(random.nextDouble(), config.popularMin, config.popularMax)
				: TrendMath.multiplier(random.nextDouble(), config.unpopularMin, config.unpopularMax);
	}

	/** AF-8: two groups that could be in fashion after the running period (the same until it ends); none when no group is ever. */
	public static List<Identifier> nextChoices(ServerLevel level, Market market) {
		TradeExpansionConfig.Trend config = TradeExpansionConfig.get().trend;
		if (config.popularCount <= 0) return List.of();
		List<Identifier> candidates = candidates(market, config.minGoods);
		candidates.removeIf(g -> market.trends().getOrDefault(g, 1.0) > 1);
		Random random = new Random(MarketFactory.seed(level, market.center()) ^ ((market.trendPeriod() + 1) * 0x9E3779B97F4A7C15L) ^ 0xAF8L);
		List<Identifier> picked = new ArrayList<>();
		while (picked.size() < 2 && !candidates.isEmpty()) picked.add(candidates.remove(random.nextInt(candidates.size())));
		return picked;
	}

	/** Groups with at least {@code minGoods} of the market's goods (no specials, auto_add or multi-item units), by id. */
	public static List<Identifier> candidates(Market market, int minGoods) {
		Map<Identifier, Integer> counts = new LinkedHashMap<>();
		for (Identifier goodsId : market.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (def == null || def.autoAdd().isPresent() || def.unit() != 1 || market.isSpecial(goodsId)) continue;
			for (Identifier group : GoodsGroups.groupsOf(goodsId)) counts.merge(group, 1, Integer::sum);
		}
		List<Identifier> list = new ArrayList<>();
		counts.forEach((group, n) -> {
			if (n >= minGoods) list.add(group);
		});
		list.sort(Comparator.comparing(Identifier::toString));
		return list;
	}
}
