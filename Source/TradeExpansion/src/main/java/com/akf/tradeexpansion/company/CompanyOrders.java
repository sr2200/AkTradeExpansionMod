package com.akf.tradeexpansion.company;

import com.akf.tradeexpansion.company.CompanyData.Branch;
import com.akf.tradeexpansion.company.CompanyData.Company;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.quest.QuestService;
import com.akf.tradeexpansion.quest.Request;
import net.minecraft.server.MinecraftServer;

import java.util.Random;

/**
 * AF-8 (v2.01): the orders of a village for a company influential there: a request of its own, for goods of the branch's
 * policy, that only its owner sees and delivers.
 */
public final class CompanyOrders {
	/** From this tier on the village orders. */
	private static final int TIER = 2;

	private CompanyOrders() {
	}

	/** Drops the orders for branches that are gone. @return changed */
	public static boolean prune(MinecraftServer server, Market market) {
		if (market.requests().stream().noneMatch(Request::isOrder)) return false;
		CompanyData data = CompanyData.get(server);
		return market.requests().removeIf(r -> {
			if (!r.isOrder()) return false;
			Company c = data.find(r.orderFor().get());
			return c == null || c.branch(market.id()) == null;
		});
	}

	/** With the other new requests of the market: one order for each company influential here that has none. @return changed */
	public static boolean fill(MinecraftServer server, Market market, Random random, long now) {
		if (!TradeExpansionConfig.get().company.enabled) return false;
		CompanyData data = CompanyData.get(server);
		boolean changed = false;
		for (Company c : data.all()) {
			Branch b = c.branch(market.id());
			if (b == null || b.closed || b.policy == null || CompanyMath.tier(CompanyService.share(data, market, b, now)) < TIER) continue;
			if (market.requests().stream().anyMatch(r -> r.isOrder() && r.orderFor().get().equals(c.owner))) continue;
			Request order = QuestService.createOrder(MarketRegistry.get(server), market, b.policy, c.owner, random, now);
			if (order == null) continue;
			market.requests().add(order);
			TradeExpansionConfig.logPlay("COMPANY ORDER {} @market#{} {} x{} reward={}", c.ownerName, market.id(), order.goods(), order.quantity(),
					CoinItem.formatCopper(order.reward()));
			changed = true;
		}
		return changed;
	}
}
