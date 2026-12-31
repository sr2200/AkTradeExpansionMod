package com.akf.tradeexpansion.market;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.VillageWorkMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;

import net.minecraft.resources.Identifier;

/**
 * AC-4 (v1.51): the villagers' carts. Once a day a market with villagers sends its surplus stock (above the target) to
 * one of its nearest markets that is short of it, and brings back what the other has too much of and it lacks. Like the
 * rival guilds (O-4) nothing walks: the day is worked out when the market is touched, making up for at most
 * {@link VillageWorkMath#TRANSPORT_CATCH_UP_DAYS} days. Unlike the guilds, who push prices for their own gain, the carts
 * even out the stock of neighbouring villages.
 */
public final class VillageCarts {
	private VillageCarts() {
	}

	/** One good the carts could move: from {@code from} to {@code to}. */
	private record Candidate(Identifier goods, Market from, Market to, int amount) {
	}

	/** Runs the carts of {@code market} for the days since they last ran. @return whether anything changed */
	public static boolean apply(MarketRegistry registry, Market market, long now) {
		long today = Math.floorDiv(now, PriceModel.TICKS_PER_DAY);
		long last = market.cartDay();
		if (last != Long.MIN_VALUE && last >= today) return false;
		market.setCartDay(today);
		VillageWork.log(market);
		com.akf.tradeexpansion.development.FacilityLog.log(market, now);
		TradeExpansionConfig.Villager c = TradeExpansionConfig.get().villager;
		if (!c.transport) return true;
		long days = last == Long.MIN_VALUE ? 1 : Math.min(today - last, VillageWorkMath.TRANSPORT_CATCH_UP_DAYS);
		int capacity = (int) Math.min(Integer.MAX_VALUE, VillageWorkMath.transportCapacity(market.villagePeople(), c.transportPerVillager, c.transportMax) * days);
		if (capacity <= 0) return true;
		Market partner = partner(registry, market, today, c.transportRange);
		if (partner == null) return true;
		partner.refresh(now); // its stock as of now before the carts arrive
		int[] moved = run(market, partner, capacity, today, c.transportPressure);
		if (moved[0] + moved[1] > 0) {
			TradeExpansionConfig.logPlay("Carts of market #{} -> #{}: sent {} brought {} (room {}, {} days)", market.id(), partner.id(), moved[0], moved[1],
					capacity, days);
		}
		return true;
	}

	/** The market the carts go to on {@code day}: one of the nearest within {@code range}, taking turns. */
	public static Market partner(MarketRegistry registry, Market market, long day, double range) {
		List<Market> near = new ArrayList<>(registry.within(market.dimension(), market.center(), range));
		near.removeIf(m -> m.id() == market.id());
		if (near.isEmpty()) return null;
		near.sort(Comparator.comparingDouble((Market m) -> market.horizontalDistanceTo(m.center())).thenComparingLong(Market::id));
		int i = VillageWorkMath.partnerIndex(day, market.id(), near.size());
		return near.get(i);
	}

	/**
	 * Moves up to {@code capacity} items between the two markets, both ways, and remembers the trip in both.
	 *
	 * @param pressure share of each item that also moves X (the sender's price recovers, the receiver's falls)
	 * @return items sent from {@code market} and brought back to it
	 */
	public static int[] run(Market market, Market partner, int capacity, long day, double pressure) {
		List<Candidate> candidates = new ArrayList<>();
		collect(market, partner, candidates);
		collect(partner, market, candidates);
		List<VillageWorkMath.Load> wanted = new ArrayList<>();
		for (int i = 0; i < candidates.size(); i++) wanted.add(new VillageWorkMath.Load(i, candidates.get(i).amount()));
		int sent = 0;
		int received = 0;
		for (VillageWorkMath.Load load : VillageWorkMath.plan(wanted, capacity)) {
			Candidate cand = candidates.get(load.index());
			move(cand.goods(), cand.from(), cand.to(), load.amount(), pressure);
			if (cand.from() == market) sent += load.amount();
			else received += load.amount();
		}
		if (sent + received > 0) {
			market.setCart(new Market.Cart(day, partner.id(), sent, received));
			partner.setCart(new Market.Cart(day, market.id(), received, sent));
		}
		return new int[] {sent, received};
	}

	/** Goods {@code from} has too much of and {@code to} lacks (whole items, within {@code to}'s stock cap). */
	private static void collect(Market from, Market to, List<Candidate> out) {
		for (Identifier goodsId : from.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			// tokens (unit > 1 / auto_add) and today's specials stay where they are
			if (def == null || def.unit() != 1 || def.autoAdd().isPresent() || from.isSpecial(goodsId) || to.isSpecial(goodsId)) continue;
			GoodState src = from.good(goodsId);
			GoodState dst = to.good(goodsId);
			GoodParams ps = from.params(goodsId);
			GoodParams pd = to.params(goodsId);
			if (src == null || dst == null || ps == null || pd == null || ps.maxStock() >= 1e9 || pd.maxStock() >= 1e9) continue;
			double surplus = src.stock() - ps.targetStock();
			double lack = Math.min(pd.targetStock() - dst.stock(), pd.maxStock() - dst.stock());
			int amount = (int) Math.floor(Math.min(surplus, lack) + 1e-9);
			if (amount > 0) out.add(new Candidate(goodsId, from, to, amount));
		}
	}

	private static void move(Identifier goodsId, Market from, Market to, int amount, double pressure) {
		GoodState src = from.good(goodsId);
		GoodState dst = to.good(goodsId);
		src.setStock(src.stock() - amount);
		dst.setStock(dst.stock() + amount);
		if (pressure > 0) {
			// the glut that made it cheap leaves (X back down toward 0); the goods arriving where it was dear bring X back up
			// toward 0. Never past 0: the carts even prices out, they do not make them.
			if (src.pressure() > 0) src.setPressure(Math.max(0, src.pressure() - amount * pressure));
			if (dst.pressure() < 0) dst.setPressure(Math.min(0, dst.pressure() + amount * pressure));
		}
	}
}
