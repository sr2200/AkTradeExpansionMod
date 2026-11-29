package com.akf.tradeexpansion.development;

import com.akf.tradeexpansion.core.FacilityLevelMath;
import com.akf.tradeexpansion.data.FacilityCatalog;
import com.akf.tradeexpansion.data.FacilityDefinition;
import com.akf.tradeexpansion.market.Market;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * N-12 (v0.98): the effects written in facility definitions ({@code bonus}) of a market's completed buildings. Prices grow
 * with the building's first effect (N-11), goods and requests with its last.
 */
public final class FacilityBonuses {
	private FacilityBonuses() {
	}

	private record Built(Facility facility, FacilityDefinition def) {
	}

	private static List<Built> built(Market market) {
		List<Built> out = new ArrayList<>();
		if (market == null) return out;
		for (Facility f : market.facilities().values()) {
			if (!f.complete()) continue;
			FacilityDefinition def = FacilityCatalog.get(f.id());
			if (def != null && def.bonus() != FacilityDefinition.Bonus.NONE) out.add(new Built(f, def));
		}
		return out;
	}

	private static double strength(Built b, boolean first) {
		int effects = b.facility().kind().effects();
		int effect = first || effects <= 1 ? 0 : effects - 1;
		return FacilityEffects.strength(b.facility().kind(), b.facility().level(), b.facility().branch(), effect);
	}

	/** Multiplier of B for one goods: the product of the buildings' matching {@code price_modifiers}. */
	public static double priceMultiplier(Market market, Identifier goodsId, Identifier itemId) {
		double m = 1.0;
		for (Built b : built(market)) {
			double base = b.def().bonus().priceMultiplier(goodsId, itemId);
			if (base != 1.0) m *= FacilityLevelMath.raise(base, strength(b, true));
		}
		return m;
	}

	/** Goods the market deals in over D-4's count while the buildings stand. */
	public static int extraGoods(Market market) {
		int n = 0;
		for (Built b : built(market)) {
			if (b.def().bonus().extraGoods() > 0) n += FacilityLevelMath.count(b.def().bonus().extraGoods(), strength(b, false));
		}
		return n;
	}

	/** The goods the buildings bring, in order (a market adds these before its profile's goods when it grows). */
	public static Set<Identifier> goods(Market market) {
		Set<Identifier> out = new LinkedHashSet<>();
		for (Built b : built(market)) {
			if (b.def().bonus().extraGoods() > 0) out.addAll(b.def().bonus().goods());
		}
		return out;
	}

	/** S-8: the chance multiplier of request kind {@code kind} at the market. */
	public static double requestChance(Market market, Identifier kind) {
		double m = 1.0;
		for (Built b : built(market)) {
			for (FacilityDefinition.RequestBonus r : b.def().bonus().requests()) {
				if (r.kind().equals(kind)) m *= FacilityLevelMath.raise(r.chanceMultiplier(), strength(b, false));
			}
		}
		return m;
	}

	/** S-8: more request slots at the market. */
	public static int extraRequestSlots(Market market) {
		int n = 0;
		for (Built b : built(market)) {
			for (FacilityDefinition.RequestBonus r : b.def().bonus().requests()) {
				if (r.extraSlots() > 0) n += FacilityLevelMath.count(r.extraSlots(), strength(b, false));
			}
		}
		return n;
	}
}
