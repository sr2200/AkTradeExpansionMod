package com.akf.tradeexpansion.development;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.market.Market;

/**
 * What a village looks like day by day, for the log ({@code log.trades}): its completed buildings with the strength of
 * their effects, and the figures the buildings move. tools/playlog compares the days before and after a building.
 */
public final class FacilityLog {
	private FacilityLog() {
	}

	/** One line for {@code market}; called once a day. */
	public static void log(Market market, long now) {
		if (!TradeExpansionConfig.get().log.trades || !Development.enabled(market)) return;
		TradeExpansionConfig.logPlay("Day of market #{}: goods {}, specials {}, requests {}, shortages {}, points {}, vigor {}, buildings [{}]", market.id(),
				market.goods().size(), market.specials().size(), market.requests().size(), market.shortages().size(),
				Math.round(Development.points(market, now)), Math.round(market.vigor()), buildings(market));
	}

	/** "tavern lv3 x2.00, harbor lv2 x1.75/1.25": each building's level and the strength of its effects. */
	public static String buildings(Market market) {
		List<String> parts = new ArrayList<>();
		for (Facility f : market.facilities().values()) {
			if (!f.complete()) continue;
			List<String> strengths = new ArrayList<>();
			for (int i = 0; i < f.kind().effects(); i++) {
				strengths.add(String.format(Locale.ROOT, "%.2f", FacilityEffects.strength(f.kind(), f.level(), f.branch(), i)));
			}
			parts.add(f.kind().getSerializedName() + " lv" + f.level() + (strengths.isEmpty() ? "" : " x" + String.join("/", strengths)));
		}
		return String.join(", ", parts);
	}
}
