package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.core.ExplorerMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.staff.Explorers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.client.StaffLabels.*;

/**
 * The text of the setup page: what the employee being hired (or changed) will do, what a trip should bring and what it
 * costs. Split out of {@link StaffTab}.
 */
final class StaffSummary {
	private final MarketScreen screen;
	private final StaffTab tab;

	StaffSummary(MarketScreen screen, StaffTab tab) {
		this.screen = screen;
		this.tab = tab;
	}

	/**
	 * "片道 約 6分・事故の確率 7%", with the harbor and watchtower multipliers the server worked out for that route
	 * (the same as the trip itself).
	 */
	net.minecraft.network.chat.MutableComponent travelLine(int distance, double travelMultiplier, double accidentMultiplier) {
		StaffS2C.Info info = tab.data.info();
		StaffS2C.View working = tab.changedView(); // AF-9: a carrier hired already may be faster
		if (working == null && tab.editing >= 0) working = tab.data.staff().stream().filter(v -> v.id() == tab.editing).findFirst().orElse(null);
		double pace = working == null ? 1 : StaffMath.carrierPace(working.level());
		long ticks = StaffMath.travelTicks(distance, info.blocksPerDay(), travelMultiplier * pace);
		double chance = StaffMath.accidentChance(distance, info.accidentBase(), info.accidentPerThousand(), info.accidentMax()) * accidentMultiplier;
		return Component.translatable("screen.ak_trade_expansion.staff.travel", minutes(ticks), percent(chance));
	}

	/** The setup page: what the employee will do and what it costs. */
	void extractSummary(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll) {
		List<Component> lines = new ArrayList<>();
		StaffS2C.Info info = tab.data.info();
		GoodView view = tab.goodView(tab.goods);
		Component item = view == null ? Component.literal(String.valueOf(tab.goods)) : view.displayStack().getHoverName();
		StaffS2C.View edited = tab.editing < 0 ? null : tab.data.staff().stream().filter(v -> v.id() == tab.editing).findFirst().orElse(null);
		if (tab.hiringExplorer) { // v1.61
			tab.extractPage(g, font, explorerSummary(), lx, ly, listW, rows, scroll);
			return;
		}
		if (tab.hiringCarrier) {
			Component to = tab.destination != null ? tab.destination.name() : edited != null ? edited.destinationName() : Component.empty();
			int distance = tab.destination != null ? tab.destination.distance() : edited != null ? edited.distance() : 0;
			double travelMultiplier = tab.destination != null ? tab.destination.travelMultiplier() : edited != null ? edited.travelMultiplier() : 1.0;
			double accidentMultiplier = tab.destination != null ? tab.destination.accidentMultiplier() : edited != null ? edited.accidentMultiplier() : 1.0;
			StaffS2C.Destination d = tab.setupDestination();
			boolean roaming = d != null ? StaffTab.roam(d) : edited != null && edited.roam(); // v0.83
			// v0.54: the return cargo's expected profit right after the trip's own (the explanations below are long; on
			// small screens the page scrolls and its first lines are seen first).
			Component back = info.backhaul() && d != null ? returnLine(d) : null;
			if (tab.auto()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.auto", to).withColor(COLOR_GOLD));
				lines.add(travelLine(distance, travelMultiplier, accidentMultiplier));
				if (d != null) lines.add(autoLine(d));
				if (back != null) lines.add(back);
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.auto.how", tab.quantity));
				if (roaming) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.roam", info.roamChoices()));
			} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier", item, to).withColor(COLOR_GOLD));
			lines.add(travelLine(distance, travelMultiplier, accidentMultiplier));
			if (d != null) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.prices", CoinItem.formatCopper(Math.max(0, d.buyPrice())),
						d.sellPrice() < 0 ? Component.translatable("screen.ak_trade_expansion.not_buying").getString() : CoinItem.formatCopper(d.sellPrice())));
				lines.add(recommendLine(d, unit(view)));
				d.outlook().ifPresent(o -> lines.addAll(outlookLines(o))); // v0.79 school
				if (back != null) lines.add(back);
			}
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier.how", tab.quantity * unit(view), CoinItem.formatCopper(tab.buyLimit),
					CoinItem.formatCopper(tab.sellLimit)));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier.auto"));
			if (roaming) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.roam", info.roamChoices()));
			}
			if (info.backhaul()) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.return")); // v0.54: return cargo
			// v1.81: with no wait the leftovers are brought back, otherwise they go at any price after it
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier.wait" + (info.maxWaitDays() > 0 ? ".clear" : ""),
					minutes(Math.round(info.maxWaitDays() * PriceModel.TICKS_PER_DAY))));
			lines.add(info.quitChance() > 0 ? Component.translatable("screen.ak_trade_expansion.staff.summary.accident.quit", percent(info.quitChance()))
					: Component.translatable("screen.ak_trade_expansion.staff.summary.accident"));
			// v0.83: after the explanations (on small screens the first lines are seen first)
			if (!tab.auto()) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier.one").withStyle(ChatFormatting.GRAY));
		} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.clerk", item).withColor(COLOR_GOLD));
			if (view != null) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.clerk.price", CoinItem.formatCopper(tab.sellPriceHere(view))));
			}
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.clerk.how", CoinItem.formatCopper(tab.sellLimit)));
			StaffS2C.ClerkHint hint = tab.clerkHint(tab.goods);
			if (hint != null) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.hint.clerk", CoinItem.formatCopper(hint.limit()), hint.items(),
						CoinItem.formatCopper(hint.revenue())).withColor(COLOR_GREEN));
			}
			if (tab.editing < 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.clerk.held", tab.heldUnits(tab.goods) * unit(view)));
		}
		StaffS2C.View old = tab.changedView();
		if (old != null && (old.stock() > 0 || old.returnItems() > 0)) {
			// Right after the first line: on small screens the page scrolls, and the first lines are seen first.
			lines.add(Math.min(1, lines.size()), Component.translatable("screen.ak_trade_expansion.staff.summary.change", old.stock() * (old.auto() ? 1 : old.unit()) + old.returnItems())
					.withColor(COLOR_GOLD));
		}
		if (tab.editing < 0 && tab.changing < 0) {
			lines.add(tab.hiringCarrier
					? Component.translatable("screen.ak_trade_expansion.staff.summary.cost.carrier", CoinItem.formatCopper(info.carrierFee()), percent(info.commission()))
					: Component.translatable("screen.ak_trade_expansion.staff.summary.cost", CoinItem.formatCopper(info.clerkFee()), percent(info.clerkCommission())));
		if (!tab.hiringCarrier && info.clerkWage() > 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.cost.clerk_wage", CoinItem.formatCopper(info.clerkWage())));
		}
			if (tab.hiringCarrier && info.carrierWage() > 0) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.cost.carrier_wage", CoinItem.formatCopper(info.carrierWage())));
			}
			lines.add(tab.hiringCarrier // AF-9
					? Component.translatable("screen.ak_trade_expansion.staff.summary.skill.carrier", percent(1 - StaffMath.carrierPace(StaffMath.SKILL_MAX)))
					: Component.translatable("screen.ak_trade_expansion.staff.summary.skill.clerk", percent(1 - StaffMath.clerkShare(StaffMath.SKILL_MAX))));
			lines.add(Component.translatable(tab.hiringCarrier ? "screen.ak_trade_expansion.staff.summary.purse.carrier"
					: "screen.ak_trade_expansion.staff.summary.purse.clerk").withStyle(ChatFormatting.GRAY));
		}
		tab.extractPage(g, font, lines, lx, ly, listW, rows, scroll);
	}

	/** v0.48.1: "今なら1往復 約40個（5種類）・見込み +60c" of an automatic carrier. */
	static Component autoLine(StaffS2C.Destination d) {
		if (d.units() <= 0 || d.profit() <= 0) return Component.translatable("screen.ak_trade_expansion.staff.hint.carrier.none").withColor(COLOR_GRAY);
		return Component.translatable("screen.ak_trade_expansion.staff.hint.auto.trip", d.units(), d.kinds(), CoinItem.formatCopper(d.profit())).withColor(COLOR_GREEN);
	}

	/** v0.54: "帰り荷：今なら 約30個（4種類）・見込み +25c", or null when there is none now. */
	static Component returnLine(StaffS2C.Destination d) {
		if (d.returnItems() <= 0 || d.returnProfit() <= 0) return null;
		return Component.translatable("screen.ak_trade_expansion.staff.hint.return", d.returnItems(), d.returnKinds(), CoinItem.formatCopper(d.returnProfit()))
				.withColor(COLOR_GREEN);
	}

	/**
	 * v0.79 school: what moves the price at the destination and how long it lasts, e.g. "学舎の見立て：品不足 ×1.80（あと2日）",
	 * so the player knows whether the price there will still be high when the carrier arrives.
	 */
	static List<Component> outlookLines(StaffS2C.Outlook o) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.outlook").withColor(COLOR_GOLD));
		if (o.shortage() != 1.0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.outlook.shortage", String.format(java.util.Locale.ROOT, "×%.2f", o.shortage()),
					o.shortageDays()).withStyle(ChatFormatting.GRAY));
		}
		if (o.trend() != 1.0) {
			lines.add(Component.translatable(o.trend() > 1 ? "screen.ak_trade_expansion.staff.outlook.trend_up" : "screen.ak_trade_expansion.staff.outlook.trend_down",
					String.format(java.util.Locale.ROOT, "×%.2f", o.trend()), o.trendDays()).withStyle(ChatFormatting.GRAY));
		}
		o.rivalGuild().ifPresent(g -> lines.add(Component.translatable(o.rivalBuying() ? "screen.ak_trade_expansion.staff.outlook.rival_buying"
				: "screen.ak_trade_expansion.staff.outlook.rival_selling", RivalGuilds.name(g),
				o.rivalDays() <= 0 ? Component.translatable("screen.ak_trade_expansion.rival.today")
						: Component.translatable("screen.ak_trade_expansion.rival.days_left", o.rivalDays())).withStyle(ChatFormatting.GRAY)));
		o.event().ifPresent(e -> lines.add(Component.translatable("screen.ak_trade_expansion.staff.outlook.event", // V-5
				MarketEvents.name(e.event()), String.format(java.util.Locale.ROOT, "×%.2f", e.multiplier()),
				e.daysLeft() <= 0 ? Component.translatable("screen.ak_trade_expansion.rival.today")
						: Component.translatable("screen.ak_trade_expansion.rival.days_left", e.daysLeft())).withStyle(ChatFormatting.GRAY)));
		return lines;
	}

	/** v0.48.1: "おすすめ：上限 66c・下限 70c、今なら1往復 約12個・見込み +45c". */
	static Component recommendLine(StaffS2C.Destination d, int unit) {
		if (d.units() <= 0 || d.profit() <= 0) return Component.translatable("screen.ak_trade_expansion.staff.hint.carrier.none").withColor(COLOR_GRAY);
		return Component.translatable("screen.ak_trade_expansion.staff.hint.recommend", CoinItem.formatCopper((long) Math.ceil(d.buyLimit() * 1.05)),
				CoinItem.formatCopper(d.sellLimit()), d.units() * unit, CoinItem.formatCopper(d.profit())).withColor(COLOR_GREEN);
	}

	static String distanceKey(StaffS2C.Site s) {
		return Explorers.expeditionKind(s.site()) != null ? "screen.ak_trade_expansion.staff.site.distance.expedition" : "screen.ak_trade_expansion.staff.site.distance";
	}

	/** AB-26 (v1.76): "the resource world is made anew in 5 h 20 min" (real time). */
	static net.minecraft.network.chat.MutableComponent worldEnds(StaffS2C.Site s) {
		return Component.translatable("screen.ak_trade_expansion.staff.site.world_ends", s.minutesLeft() / 60, s.minutesLeft() % 60);
	}

	/** v1.68: the chance of success at {@code s} for {@code explorer} (its experience counts), or for a new one ({@code null}). */
	static double successOf(StaffS2C.Site s, StaffS2C.View explorer) {
		return explorer == null ? s.success() : ExplorerMath.skilledSuccess(s.success(), explorer.skill());
	}

	/** The explanation of the explorer being hired (or sent to another site). */
	private List<Component> explorerSummary() {
		List<Component> lines = new ArrayList<>();
		StaffS2C.Info info = tab.data.info();
		StaffS2C.Site s = tab.site(tab.goods);
		if (s == null) return lines;
		String name = siteName(s.site()).getString(); // plain text: a component argument made the line wrap at its end
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer", name).withColor(COLOR_GOLD));
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.trip", days(s.days()),
				minutes(Math.round(s.days() * PriceModel.TICKS_PER_DAY)), percent(successOf(s, tab.changedView()))));
		if (s.distance() >= 0) lines.add(Component.translatable(distanceKey(s), String.format("%,d", s.distance()))); // v1.68
		if (Explorers.expeditionKind(s.site()) != null) { // AB-26 (v1.76)
			if (s.minutesLeft() > 0) lines.add(worldEnds(s));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.expedition").withStyle(ChatFormatting.YELLOW));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.cost", CoinItem.formatCopper(s.fee()), s.provisions()));
		if (info.explorerMaxFood() > 0 && s.provisions() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.food")); // v1.68
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.found", name, s.rolls()));
		lines.add(info.quitChance() > 0
				? Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.fail.quit", days(info.explorerRestDays()), percent(info.quitChance()))
				: Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.fail", days(info.explorerRestDays())));
		if (info.explorerSkillPerSuccess() > 0 && info.explorerSkillMax() > 0) { // v1.68
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.skill", percent(info.explorerSkillPerSuccess()), percent(info.explorerSkillMax())));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.finds", info.explorerMaxFinds()));
		if (tab.changing < 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.cost.explorer", CoinItem.formatCopper(info.explorerFee())));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.purse.explorer").withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}
}
