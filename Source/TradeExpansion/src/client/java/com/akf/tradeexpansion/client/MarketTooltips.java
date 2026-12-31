package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Frontier;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.akf.tradeexpansion.client.MarketScreen.*;

/**
 * The explanations of the trade screen: the tooltips of a goods row, the title and the reputation, and the lines on
 * trends, rival guilds and days that other tabs use too. Split out of {@link MarketScreen}.
 */
final class MarketTooltips {
	private final MarketScreen screen;
	private static final int COLOR_RAIN = 0xFF66BBFF;

	MarketTooltips(MarketScreen screen) {
		this.screen = screen;
	}

	/** Tooltip of a goods row: special (D-5), shortage (K), trends (P), rival guild (O-5), market event (V-5), rain (U), debug values (A-4). */
	List<Component> rowTooltip(GoodView view) {
		List<Component> lines = new ArrayList<>();
		if (view.special()) lines.add(Component.translatable("screen.ak_trade_expansion.special.tooltip"));
		if (view.shortage()) {
			lines.add(Component.translatable("screen.ak_trade_expansion.shortage.tooltip", multiplier(view.shortageMultiplier())).withColor(COLOR_ORANGE));
			if (view.shortageLeft() > 0) { // K-2 (v0.78)
				lines.add(Component.translatable("screen.ak_trade_expansion.shortage.left", view.shortageLeft()).withStyle(net.minecraft.ChatFormatting.GRAY));
			}
			if (screen.snapshot.outlook().school()) lines.add(outlookLine("shortage", screen.snapshot.outlook().shortageDays())); // v0.79 school
		}
		for (MarketSnapshotS2C.TrendView t : view.trends()) lines.add(trendLine(t, true));
		if (!view.trends().isEmpty() && screen.snapshot.outlook().school()) lines.add(outlookLine("trend", screen.snapshot.outlook().trendDays()));
		view.rival().ifPresent(r -> lines.add(rivalLine(r.guild(), r.buying(), r.daysLeft())));
		view.event().ifPresent(e -> lines.add(Component.translatable("screen.ak_trade_expansion.event.tooltip", // V-5
				MarketEvents.name(e.event()), multiplier(e.multiplier()), daysLeftText(e.daysLeft()))
				.withColor(e.multiplier() > 1 ? COLOR_RED : COLOR_GREEN)));
		if (screen.snapshot.frontier().equals(Frontier.CAMP)) { // AB-24 (v1.74): the camp of an expedition
			if (view.frontierMultiplier() != 1.0) lines.add(Component.translatable("screen.ak_trade_expansion.camp." + (view.buy() ? "supply" : "find"),
					multiplier(view.frontierMultiplier())).withColor(view.buy() ? COLOR_ORANGE : COLOR_GREEN));
		} else if (view.frontierMultiplier() > 1.0) { // AB-11 (v1.40): supplies at a frontier market
			lines.add(Component.translatable("screen.ak_trade_expansion.frontier.supply", multiplier(view.frontierMultiplier()),
					Frontier.structureName(screen.snapshot.frontier())).withColor(COLOR_ORANGE));
		}
		if (view.haulMultiplier() > 1.0 && view.haulReason() > 0 && view.haulReason() < com.akf.tradeexpansion.market.HaulDemand.Reason.values().length) {
			// AB-16 (v1.47): what adventurers bring back fetches more here
			lines.add(Component.translatable("screen.ak_trade_expansion.haul.tooltip", multiplier(view.haulMultiplier()),
					com.akf.tradeexpansion.market.HaulDemand.Reason.values()[view.haulReason()].label()).withColor(COLOR_ORANGE));
		}
		if (view.workMultiplier() > 1.0 || view.workPriceMultiplier() < 1.0) { // AC-1 / AC-2 (v1.48): the village's villagers make this
			lines.add((view.workPriceMultiplier() < 1.0
					? Component.translatable("screen.ak_trade_expansion.village_work.tooltip_price", multiplier(view.workMultiplier()), multiplier(view.workPriceMultiplier()))
					: Component.translatable("screen.ak_trade_expansion.village_work.tooltip", multiplier(view.workMultiplier()))).withColor(COLOR_GREEN));
		}
		if (view.shoppingPerDay() > 0) { // AC-3 (v1.50): the villagers buy this every day
			lines.add(Component.translatable("screen.ak_trade_expansion.village_shopping.tooltip",
					String.format(java.util.Locale.ROOT, "%.1f", view.shoppingPerDay()), multiplier(view.shoppingPriceMultiplier())).withColor(COLOR_ORANGE));
		}
		if (view.rainMultiplier() != 1.0) { // U (v0.82): a rainy spell
			lines.add(Component.translatable("screen.ak_trade_expansion.weather.rain.tooltip", multiplier(view.rainMultiplier())).withColor(COLOR_RAIN));
		}
		if (TradeExpansionConfig.get().client.showDebugTooltip) lines.addAll(debugLines(view));
		return lines;
	}

	/** The Nether and the End, where beds explode (settlers come without). */
	private static boolean noBedsHere() {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		return level != null && (level.dimension().equals(net.minecraft.world.level.Level.NETHER) || level.dimension().equals(net.minecraft.world.level.Level.END));
	}

	/** The title's tooltip: AD (v1.54) a settlement, AB-11 (v1.40) a frontier market, AC-2 (v1.48) the village's trait. */
	List<Component> titleTooltip() {
		List<Component> lines = new ArrayList<>();
		screen.snapshot.settlement().ifPresent(s -> { // AD (v1.54)
			lines.add(Component.translatable("screen.ak_trade_expansion.settlement.title").withColor(COLOR_ORANGE));
			if (s.minVillagers() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.settlement.villagers", s.villagers(), s.minVillagers()));
			if (s.minBeds() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.settlement.beds", s.beds(), s.minBeds()));
			lines.add(Component.translatable(noBedsHere() ? "screen.ak_trade_expansion.settlement.chance.no_beds" : "screen.ak_trade_expansion.settlement.chance", Math.round(s.chance() * 100)).withColor(COLOR_GRAY));
		});
		if (screen.snapshot.frontier().equals(Frontier.CAMP)) { // AB-24 (v1.74)
			lines.add(Component.translatable("screen.ak_trade_expansion.camp.title").withColor(COLOR_ORANGE));
			lines.add(Component.translatable("screen.ak_trade_expansion.camp.desc"));
		} else if (!screen.snapshot.frontier().isEmpty()) {
			lines.add(Component.translatable("screen.ak_trade_expansion.frontier.title", Frontier.structureName(screen.snapshot.frontier())).withColor(COLOR_ORANGE));
			lines.add(Component.translatable("screen.ak_trade_expansion.frontier.desc"));
		}
		String trait = screen.snapshot.villageTrait();
		if (!trait.isEmpty() && com.akf.tradeexpansion.core.VillageWorkMath.TRAITS.containsKey(trait)) {
			lines.add(Component.translatable("screen.ak_trade_expansion.village_trait.title",
					Component.translatable("screen.ak_trade_expansion.village_trait." + trait)).withColor(COLOR_GREEN));
			lines.add(Component.translatable("screen.ak_trade_expansion.village_trait." + trait + ".desc"));
		}
		screen.snapshot.cart().ifPresent(cart -> lines.add(Component.translatable("screen.ak_trade_expansion.village_cart.tooltip", // AC-4 (v1.51)
				Component.translatable(cart.daysAgo() == 0 ? "screen.ak_trade_expansion.village_cart.today"
						: cart.daysAgo() == 1 ? "screen.ak_trade_expansion.village_cart.yesterday" : "screen.ak_trade_expansion.village_cart.days_ago", cart.daysAgo()),
				cart.partner(), cart.sent(), cart.received()).withColor(COLOR_GRAY)));
		return lines;
	}

	/** v0.79 school: "学舎の見立て：品不足はあと2日で入れ替わります". */
	static Component outlookLine(String what, int days) {
		return Component.translatable("screen.ak_trade_expansion.outlook." + what, days).withColor(COLOR_GRAY);
	}

	/** "×1.22" */
	static String multiplier(double m) {
		return String.format(Locale.ROOT, "×%.2f", m);
	}

	/** P: "食料が人気（基準価格 ×1.22）" (thisMarket: "この村では今…"). */
	static Component trendLine(MarketSnapshotS2C.TrendView t, boolean thisMarket) {
		boolean popular = t.multiplier() >= 1;
		String key = "screen.ak_trade_expansion.trend." + (popular ? "popular" : "unpopular") + (thisMarket ? ".here" : "");
		return Component.translatable(key, GoodsGroups.name(t.group()), multiplier(t.multiplier()))
				.withColor(popular ? COLOR_RED : COLOR_GREEN);
	}

	/** O-5: "鉄槌商会が買い集め中：値上がりしています（あと2日）". */
	static Component rivalLine(Identifier guild, boolean buying, int daysLeft) {
		return Component.translatable(buying ? "screen.ak_trade_expansion.rival.buying" : "screen.ak_trade_expansion.rival.selling",
				RivalGuilds.name(guild), daysLeftText(daysLeft)).withColor(buying ? COLOR_RED : COLOR_GREEN);
	}

	static Component daysLeftText(int daysLeft) {
		return daysLeft <= 0 ? Component.translatable("screen.ak_trade_expansion.rival.today")
				: Component.translatable("screen.ak_trade_expansion.rival.days_left", daysLeft);
	}

	/**
	 * A-4 (client.showDebugTooltip): base price B, current multiplier V, stock and the recovery forecast, as the player
	 * sees them (shortage, special and reputation already in B).
	 */
	private List<Component> debugLines(GoodView view) {
		GoodParams p = view.params();
		GoodState state = screen.currentState(view);
		double restock = TradeExpansionConfig.get().recovery.restockMultiplier;
		double v = PriceModel.multiplier(p, state.pressure());
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.debug.base", CoinItem.formatCopper(Math.round(p.basePrice()))).withStyle(net.minecraft.ChatFormatting.GRAY));
		lines.add(Component.translatable(v > 1.005 ? "screen.ak_trade_expansion.debug.multiplier.high" : v < 0.995 ? "screen.ak_trade_expansion.debug.multiplier.low"
				: "screen.ak_trade_expansion.debug.multiplier.normal", String.format("%.2f", v)).withStyle(net.minecraft.ChatFormatting.GRAY));
		lines.add(Component.translatable("screen.ak_trade_expansion.debug.prices", CoinItem.formatCopper(PriceModel.buyPrice(p, state.pressure())),
				CoinItem.formatCopper(PriceModel.sellPrice(p, state.pressure()))).withStyle(net.minecraft.ChatFormatting.GRAY));
		String maxStock = p.maxStock() >= 1e9 ? "∞" : String.valueOf((long) p.maxStock()); // E-5: unlimited emerald coins
		lines.add(Component.translatable("screen.ak_trade_expansion.debug.stock", (long) Math.floor(state.stock()), (long) p.targetStock(),
				maxStock).withStyle(net.minecraft.ChatFormatting.GRAY));
		// Recovery forecast (B-3): the price gap halves every H days; stock moves to T at r (below) or c (above) per day.
		if (Math.abs(v - 1) >= 0.005) {
			lines.add(Component.translatable("screen.ak_trade_expansion.debug.price_recovery", minutes(p.halfLifeDays())).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		double gap = p.targetStock() - state.stock();
		double rate = gap > 0 ? p.restockPerDay() * restock : p.consumePerDay() * restock;
		if (Math.abs(gap) >= 1 && rate > 0) {
			lines.add(Component.translatable(gap > 0 ? "screen.ak_trade_expansion.debug.restock" : "screen.ak_trade_expansion.debug.consume",
					minutes(Math.abs(gap) / rate)).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		return lines;
	}

	/** A-4: why a good cannot be bought / sold right now, and when that ends. */
	List<Component> unavailableReason(GoodView view, boolean buy) {
		GoodState state = screen.currentState(view);
		double restock = TradeExpansionConfig.get().recovery.restockMultiplier;
		double days = buy ? PriceModel.daysUntilRestock(view.params(), state, restock) : PriceModel.daysUntilBuying(view.params(), state, restock);
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable(buy ? "screen.ak_trade_expansion.sold_out.reason" : "screen.ak_trade_expansion.not_buying.reason"));
		if (Double.isFinite(days)) {
			lines.add(Component.translatable(buy ? "screen.ak_trade_expansion.restock_in" : "screen.ak_trade_expansion.buying_in", minutes(days)));
		} else if (buy) {
			lines.add(noRestockReason(view));
		}
		return lines;
	}

	/** A sold-out good that never restocks by itself (r = 0). */
	static Component noRestockReason(GoodView view) {
		return Component.translatable("screen.ak_trade_expansion.no_restock");
	}

	static Component reputationName(int level) {
		return Component.translatable("screen.ak_trade_expansion.reputation.level." + Math.clamp(level, 0, 5));
	}

	/** M: what the reputation level gives and what the next level needs. */
	List<Component> reputationTooltip() {
		MarketSnapshotS2C.ReputationView r = screen.snapshot.reputation();
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.reputation.title", reputationName(r.level()), r.level()));
		lines.add(r.next() < 0
				? Component.translatable("screen.ak_trade_expansion.reputation.points_max", (long) Math.floor(r.points()))
				: Component.translatable("screen.ak_trade_expansion.reputation.points", (long) Math.floor(r.points()), r.next()));
		if (r.priceBonus() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.reputation.price", percent(r.priceBonus())));
		if (r.rewardBonus() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.reputation.reward", percent(r.rewardBonus())));
		lines.add(r.level() >= r.hardQuestLevel()
				? Component.translatable("screen.ak_trade_expansion.reputation.hard_quest.yes")
				: Component.translatable("screen.ak_trade_expansion.reputation.hard_quest.no", reputationName(r.hardQuestLevel())));
		lines.add(r.level() >= r.specialBonusLevel()
				? Component.translatable("screen.ak_trade_expansion.reputation.special.yes")
				: Component.translatable("screen.ak_trade_expansion.reputation.special.no", reputationName(r.specialBonusLevel())));
		lines.add(Component.translatable("screen.ak_trade_expansion.reputation.how").withStyle(net.minecraft.ChatFormatting.GRAY));
		return lines;
	}

	/** 0.1 → "10", 0.093 → "9.3". */
	static String percent(double rate) {
		double value = Math.round(rate * 1000) / 10.0;
		return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
	}

	/** In-game days as real minutes (1 day = 20 minutes), rounded up. */
	static int minutes(double days) {
		return (int) Math.ceil(days * 20);
	}
}
