package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.MerchantMath;
import com.akf.tradeexpansion.data.Specialties;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * W-3: the prices of the regional specialties at each market. A market of an origin profile stocks the specialty as any
 * other goods. Any other market only buys it: no stock of its own (T = r = 0) and a price raised by the distance to the
 * nearest market of the origin in the same dimension ({@link MerchantMath#specialtyMultiplier}), or (v1.40) a fixed
 * multiplier when the origin is in another dimension. The distances are
 * cached per market and worked out again when a market is created or removed, or the data is reloaded.
 */
public final class SpecialtyPrices {
	/** The registry of the running server (bound when it is loaded). */
	private static MarketRegistry registry;
	/** Market id → specialty → distance to the nearest origin market (-1: none). */
	private static final Map<Long, Map<Identifier, Double>> DISTANCES = new HashMap<>();
	private static int generation = -1;

	private SpecialtyPrices() {
	}

	/** The server stopped: its markets are not kept in memory until the next world is opened. */
	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			registry = null;
			invalidate();
		});
	}

	/** The running server's registry (a new world, or the first use after loading, clears the cache). */
	static void bind(MarketRegistry loaded) {
		if (registry == loaded) return;
		registry = loaded;
		invalidate();
	}

	/** Markets were created or removed (or a profile changed): every distance is worked out again on next use. */
	public static void invalidate() {
		DISTANCES.clear();
	}

	/** Whether {@code market} stocks the specialty {@code goodsId} itself (false for goods that are no specialty). */
	public static boolean isOrigin(Market market, Identifier goodsId) {
		Specialties s = Specialties.get(goodsId);
		return s != null && s.isOrigin(market.profileId());
	}

	/** Whether {@code goodsId} is a specialty that {@code market} only buys. */
	public static boolean buysOnly(Market market, Identifier goodsId) {
		if (market.isCamp()) return false; // AB-24: its own prices
		Specialties s = Specialties.get(goodsId);
		return s != null && !s.isOrigin(market.profileId());
	}

	/** Blocks from {@code market} to the nearest market of the specialty's origin (0 at an origin, -1 when none is known). */
	public static double distance(Market market, Identifier goodsId) {
		Specialties s = Specialties.get(goodsId);
		if (s == null) return -1;
		if (s.isOrigin(market.profileId())) return 0;
		if (generation != Specialties.generation()) {
			DISTANCES.clear();
			generation = Specialties.generation();
		}
		Map<Identifier, Double> cached = DISTANCES.computeIfAbsent(market.id(), k -> new HashMap<>());
		Double d = cached.get(goodsId);
		if (d == null) {
			d = nearestOrigin(market, s);
			cached.put(goodsId, d);
		}
		return d;
	}

	private static double nearestOrigin(Market market, Specialties s) {
		if (registry == null) return -1;
		double best = -1;
		for (Market other : registry.all()) {
			if (other == market || !other.dimension().equals(market.dimension()) || !s.isOrigin(other.profileId())) continue;
			double dx = other.center().getX() - market.center().getX();
			double dz = other.center().getZ() - market.center().getZ();
			double d = Math.sqrt(dx * dx + dz * dz);
			if (best < 0 || d < best) best = d;
		}
		return best;
	}

	/** Multiplier of B of {@code goodsId} at {@code market}: 1 at an origin and for goods that are no specialty. */
	public static double multiplier(Market market, Identifier goodsId) {
		if (!buysOnly(market, goodsId)) return 1.0;
		TradeExpansionConfig.Merchant c = TradeExpansionConfig.get().merchant;
		// v1.40: a specialty of the Nether or the End, brought to the Overworld: one price for the trip between dimensions
		if (fromOtherDimension(market, goodsId)) return Math.max(1.0, c.specialtyOtherDimensionMultiplier);
		return MerchantMath.specialtyMultiplier(distance(market, goodsId), c.specialtyBonusPer1000, c.specialtyMaxMultiplier);
	}

	/** v1.40: whether {@code goodsId} is a specialty whose origin is in another dimension than {@code market}. */
	public static boolean fromOtherDimension(Market market, Identifier goodsId) {
		Specialties s = Specialties.get(goodsId);
		return s != null && s.fromOtherDimension(market.dimension().identifier());
	}

	/** The params of a specialty (or a find at a camp, AB-24) at a market that only buys it: no stock of its own (T = r = 0); others unchanged. */
	public static GoodParams apply(Market market, Identifier goodsId, GoodParams p) {
		if (!buysOnly(market, goodsId) && !Frontier.isCampFind(market, com.akf.tradeexpansion.data.GoodsCatalog.get(goodsId))) return p;
		return new GoodParams(p.basePrice(), p.elasticity(), p.spread(), 0, p.maxStock(), 0, p.minMultiplier(), p.maxMultiplier(),
				p.consumePerDay(), p.halfLifeDays());
	}
}
