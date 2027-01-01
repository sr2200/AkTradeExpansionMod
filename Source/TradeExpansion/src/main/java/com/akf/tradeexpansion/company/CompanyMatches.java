package com.akf.tradeexpansion.company;

import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.company.CompanyData.Branch;
import com.akf.tradeexpansion.company.CompanyData.Company;
import com.akf.tradeexpansion.company.CompanyData.Ended;
import com.akf.tradeexpansion.company.CompanyData.Match;
import com.akf.tradeexpansion.company.CompanyData.NextTrend;
import com.akf.tradeexpansion.company.CompanyData.Outcome;
import com.akf.tradeexpansion.company.CompanyData.Truce;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.RivalMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.CompanyS2C;
import com.akf.tradeexpansion.quest.TrendService;
import com.akf.tradeexpansion.rival.RivalService;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AF-5 (v2.00): matches between a player's company and a rival guild: who sells more of the guild's goods at a village.
 * The guild's sales are fixed when it challenges; only what the owner sells on the trade screen counts for the company.
 */
public final class CompanyMatches {
	/** Days to answer a challenge. */
	public static final int OFFER_DAYS = 3;
	/** Days a beaten guild starts no campaign at the village. */
	public static final int TRUCE_DAYS = 7;
	/** A guild challenges only where the market takes this many of its goods. */
	private static final int MIN_GOODS = 3;
	private static final int MAX_LISTED = 40;
	private static final String M = "message.ak_trade_expansion.company.match.";

	private CompanyMatches() {
	}

	private static TradeExpansionConfig.Company config() {
		return TradeExpansionConfig.get().company;
	}

	private static long now(MinecraftServer server) {
		return MarketClock.now(server.overworld());
	}

	// ---- what a match is about ----

	/** A good of the guild that the market buys, and what is easily sold of it in a match; {@code added}: brought from elsewhere (auto_add). */
	private record Seller(Identifier goods, long sales, boolean added, boolean hard) {
	}

	private static List<Seller> sellers(Market market, RivalGuilds.Guild guild, int days) {
		List<Seller> list = new ArrayList<>();
		for (Identifier id : market.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(id);
			if (def == null || !def.sell() || market.isSpecial(id) || !guild.dealsIn(id)) continue;
			GoodParams p = market.paramsAt(id, Long.MAX_VALUE); // without the shortages, trends and events of the moment
			if (p != null) list.add(new Seller(id, CompanyMath.easySales(p, days, TradeExpansionConfig.get().recovery.restockMultiplier),
					def.autoAdd().isPresent(), def.hardToGet()));
		}
		list.sort(Comparator.comparingLong(Seller::sales).reversed().thenComparing(s -> s.goods().toString()));
		return list;
	}

	private static Match make(Market market, Identifier guildId, long now) {
		RivalGuilds.Guild guild = RivalGuilds.get(guildId);
		if (guild == null) return null;
		// Specialties and the like count when they are sold, but the goal is about what every village trades.
		Map<Boolean, List<Long>> sales = sellers(market, guild, config().matchDays).stream().filter(s -> !s.added())
				.collect(Collectors.partitioningBy(Seller::hard, Collectors.mapping(Seller::sales, Collectors.toList())));
		List<Long> easy = sales.get(false), hard = sales.get(true);
		if (easy.isEmpty() || easy.size() + hard.size() < MIN_GOODS) return null;
		long goal = CompanyMath.matchGoal(easy, hard, market.level(), guild.strength(), config().matchDifficulty);
		return new Match(guildId, market.id(), goal, CompanyMath.matchFee(config().matchFee, market.level(), goal),
				now + OFFER_DAYS * PriceModel.TICKS_PER_DAY);
	}

	// ---- offers ----

	/** Once a day while its owner plays: maybe a guild challenges the company at a village visited lately. */
	private static void roll(MinecraftServer server, MarketRegistry registry, CompanyData data, Company c, ServerPlayer player, long now) {
		long today = RivalService.day(now);
		CompanyData.Matches m = c.matches;
		if (m.lastDay > today) m.lastDay = today; // the clock was set back
		if (m.rollDay == today) return;
		m.rollDay = today;
		data.setDirty();
		if (m.current != null || !TradeExpansionConfig.get().rivals.enabled) return;
		if (m.lastDay != Long.MIN_VALUE && today - m.lastDay < config().matchIntervalDays) return;
		Random random = new Random((server.overworld().getSeed() ^ today * 0x9E3779B97F4A7C15L) + c.owner.hashCode() * 0x2545F4914F6CDD1DL);
		if (random.nextDouble() >= config().matchChancePerDay) return;
		record Place(Market market, Identifier guild) {
		}
		List<Place> places = new ArrayList<>();
		for (Branch b : c.branches) {
			Market market = registry.get(b.market);
			if (market == null || b.closed || !RivalMath.visitedLately(market.lastVisit(), today, RivalService.RECENT_DAYS)) continue;
			for (Map.Entry<Identifier, RivalGuilds.Guild> e : RivalGuilds.all().entrySet()) {
				if (e.getValue().weight() > 0) places.add(new Place(market, e.getKey()));
			}
		}
		// Any of the possible ones, alike, but the guilds not beaten yet first (v2.35): the ranks ask for different ones.
		// The goal takes some counting, so no more of them than needed.
		Collections.shuffle(places, random);
		places.sort(Comparator.comparing(p -> m.beaten.contains(p.guild))); // stable
		for (Place place : places) {
			Match match = make(place.market, place.guild, now);
			if (match == null || match.goal < config().matchMinGoal) continue; // v2.10: too little to be a match
			offer(registry, data, c, player, match);
			return;
		}
	}

	private static void offer(MarketRegistry registry, CompanyData data, Company c, ServerPlayer player, Match match) {
		c.matches.current = match;
		data.setDirty();
		log("OFFER", c, match);
		player.sendSystemMessage(Component.translatable(M + "offer", RivalGuilds.name(match.guild), c.name, MarketNames.name(registry.get(match.market)),
				OFFER_DAYS).withStyle(ChatFormatting.GOLD));
	}

	/** {@code /aktradeex company challenge}: a challenge at {@code market} now, in place of an offer. @return why not, or {@code null} */
	public static TradeResult challenge(ServerPlayer player, Market market, Identifier guild) {
		MinecraftServer server = player.level().getServer();
		CompanyData data = CompanyData.get(server);
		Company c = data.find(player.getUUID());
		if (c == null || c.branch(market.id()) == null) return TradeResult.COMPANY_NO_BRANCH;
		if (c.matches.current != null && c.matches.current.accepted()) return TradeResult.NOT_AVAILABLE;
		long now = now(server);
		List<Match> choices = new ArrayList<>();
		for (Identifier id : guild != null ? List.of(guild) : List.copyOf(RivalGuilds.all().keySet())) {
			Match match = make(market, id, now);
			if (match != null) choices.add(match);
		}
		if (choices.isEmpty()) return TradeResult.NOT_AVAILABLE;
		offer(MarketRegistry.get(server), data, c, player, choices.get(player.getRandom().nextInt(choices.size())));
		return null;
	}

	static TradeResult accept(MinecraftServer server, CompanyData data, Company c, long goal) {
		Match m = c.matches.current;
		if (m == null || m.accepted() || m.goal != goal || now(server) >= m.end) return TradeResult.NOT_AVAILABLE;
		if (c.funds < m.fee) return TradeResult.COMPANY_FUNDS;
		c.funds -= m.fee;
		m.length = config().matchDays * PriceModel.TICKS_PER_DAY;
		m.end = now(server) + m.length;
		data.setDirty();
		log("ACCEPT", c, m);
		return TradeResult.SUCCESS;
	}

	static TradeResult decline(MinecraftServer server, CompanyData data, Company c) {
		Match m = c.matches.current;
		if (m == null || m.accepted()) return TradeResult.NOT_AVAILABLE;
		c.matches.current = null;
		c.matches.lastDay = RivalService.day(now(server));
		data.setDirty();
		log("DECLINE", c, m);
		return TradeResult.SUCCESS;
	}

	// ---- the match ----

	/** The owner's own trade on the screen (or a line of "sell all"). */
	public static void onTrade(ServerPlayer player, Market market, Identifier goodsId, long total, boolean buy, long now) {
		if (!config().enabled) return;
		MinecraftServer server = player.level().getServer();
		CompanyData data = CompanyData.get(server);
		Company c = data.find(player.getUUID());
		Match m = c == null ? null : c.matches.current;
		if (m == null || m.market != market.id() || now >= m.end) return;
		RivalGuilds.Guild guild = RivalGuilds.get(m.guild);
		if (guild == null || !guild.dealsIn(goodsId)) return;
		m.score += buy ? -total : total;
		if (!m.accepted()) m.score = Math.min(0, m.score); // buying up goods before saying yes does not help either
		data.setDirty();
		if (m.accepted() && m.score >= m.goal) finish(server, data, c, Outcome.WON);
	}

	/** The owner closed the branch there for good: a match going on is lost, an offer is gone. */
	static void onBranchClosed(MinecraftServer server, CompanyData data, Company c, long market) {
		Match m = c.matches.current;
		if (m == null || m.market != market) return;
		if (m.accepted()) finish(server, data, c, Outcome.LOST);
		else decline(server, data, c);
	}

	/** Every second: offers and matches that are over, the results to tell, and the day's challenge. */
	static void update(MinecraftServer server, MarketRegistry registry, CompanyData data) {
		long now = now(server), today = RivalService.day(now);
		if (data.truces.removeIf(t -> t.day() <= today)) data.setDirty();
		if (data.nextTrends.removeIf(t -> registry.get(t.market()) == null)) data.setDirty();
		for (Company c : data.all()) {
			Match m = c.matches.current;
			if (m != null) {
				boolean off = !config().enabled || registry.get(m.market) == null || RivalGuilds.get(m.guild) == null;
				if (off) finish(server, data, c, Outcome.CANCELLED);
				else if (now >= m.end) finish(server, data, c, m.accepted() ? Outcome.LOST : Outcome.EXPIRED);
			}
			ServerPlayer player = server.getPlayerList().getPlayer(c.owner);
			if (player == null) continue;
			tell(data, c, player);
			if (config().enabled) roll(server, registry, data, c, player, now);
		}
	}

	private static void finish(MinecraftServer server, CompanyData data, Company c, Outcome outcome) {
		Match m = c.matches.current;
		long now = now(server), today = RivalService.day(now);
		long back = !m.accepted() ? 0 : outcome == Outcome.WON ? m.fee * 3 : outcome == Outcome.CANCELLED ? m.fee : 0;
		c.matches.current = null;
		c.matches.lastDay = today;
		c.funds += back;
		data.setDirty();
		log(outcome.name(), c, m);
		if (outcome != Outcome.CANCELLED || m.accepted()) c.matches.ended = new Ended(m.guild, outcome, back);
		if (outcome == Outcome.WON || outcome == Outcome.LOST) {
			boolean won = outcome == Outcome.WON;
			Market market = MarketRegistry.get(server).get(m.market);
			if (won) {
				c.matches.won++;
				if (!c.matches.beaten.contains(m.guild)) c.matches.beaten.add(m.guild);
				CompanyHall.sync(server, c.owner); // AF-10
				data.truces.add(new Truce(m.guild, m.market, today + TRUCE_DAYS));
				Branch branch = c.branch(m.market);
				if (branch != null && market != null) CompanyService.addPoints(server, data, c, branch, market, CompanyMath.MATCH_POINTS, now);
			} else {
				c.matches.lost++;
			}
			Identifier group = market == null ? null : group(market, m.guild);
			if (group != null) {
				data.nextTrends.removeIf(t -> t.market() == m.market && (t.group().equals(group) || t.popular() == won));
				data.nextTrends.add(new NextTrend(m.market, group, won));
			}
			TradeExpansionEvents.COMPANY_MATCH_ENDED.invoker().onCompanyMatchEnded(
					new TradeExpansionEvents.CompanyMatchEnded(server, c.owner, c.name, m.guild, m.market, won));
		}
		ServerPlayer player = server.getPlayerList().getPlayer(c.owner);
		if (player != null) tell(data, c, player);
	}

	private static void tell(CompanyData data, Company c, ServerPlayer player) {
		Ended e = c.matches.ended;
		if (e == null) return;
		c.matches.ended = null;
		data.setDirty();
		player.sendSystemMessage(Component.translatable(M + e.outcome().getSerializedName(), RivalGuilds.name(e.guild()), c.name, CoinItem.formatCopper(e.amount()))
				.withStyle(switch (e.outcome()) {
					case WON -> ChatFormatting.GOLD;
					case LOST -> ChatFormatting.YELLOW;
					default -> ChatFormatting.GRAY;
				}));
	}

	private static void log(String what, Company c, Match m) {
		TradeExpansionConfig.logPlay("COMPANY MATCH {} {} {} @market#{} goal={} fee={} score={}", what, c.ownerName, m.guild, m.market,
				CoinItem.formatCopper(m.goal), CoinItem.formatCopper(m.fee), CoinItem.formatCopper(m.score));
	}

	// ---- what it does to the village ----

	/** The guilds that start no campaign at {@code market} on {@code day}. */
	public static Set<Identifier> truced(MinecraftServer server, long market, long day) {
		return CompanyData.get(server).truces.stream().filter(t -> t.market() == market && day < t.day()).map(Truce::guild).collect(Collectors.toSet());
	}

	/** The guild's group with the most goods at the market: the one its trend is about. */
	private static Identifier group(Market market, Identifier guildId) {
		RivalGuilds.Guild guild = RivalGuilds.get(guildId);
		if (guild == null) return null;
		return guild.groups().stream().max(Comparator.comparingLong(g -> market.goods().keySet().stream().filter(id -> GoodsGroups.contains(g, id)).count()))
				.orElse(null);
	}

	/** P: new trends were chosen at the market: those won and lost there come first. */
	public static void applyTrends(MinecraftServer server, Market market, Random random) {
		CompanyData data = CompanyData.get(server);
		List<NextTrend> mine = data.nextTrends.stream().filter(t -> t.market() == market.id()).toList();
		if (mine.isEmpty()) return;
		data.nextTrends.removeAll(mine);
		data.setDirty();
		for (NextTrend t : mine) TrendService.force(market, t.group(), t.popular(), random);
	}

	// ---- views ----

	static Optional<CompanyS2C.MatchView> view(MinecraftServer server, Company c) {
		Match m = c.matches.current;
		Market market = m == null ? null : MarketRegistry.get(server).get(m.market);
		RivalGuilds.Guild guild = m == null ? null : RivalGuilds.get(m.guild);
		if (market == null || guild == null) return Optional.empty();
		long now = now(server);
		int days = m.accepted() ? (int) (m.length / PriceModel.TICKS_PER_DAY) : config().matchDays;
		List<CompanyS2C.MatchGood> goods = new ArrayList<>();
		for (Seller s : sellers(market, guild, days)) {
			if (goods.size() >= MAX_LISTED) break;
			GoodParams p = market.params(s.goods());
			GoodState state = market.good(s.goods());
			goods.add(new CompanyS2C.MatchGood(stack(s.goods()), PriceModel.canSell(p, state) ? PriceModel.sellPrice(p, state.pressure()) : 0));
		}
		return Optional.of(new CompanyS2C.MatchView(m.guild, m.market, MarketNames.name(market), m.accepted(), m.goal, m.fee, m.score,
				m.accepted() ? CompanyMath.guildSales(m.goal, now - (m.end - m.length), m.length) : 0, days, CompanyMath.daysLeft(now, m.end), goods));
	}

	static ItemStack stack(Identifier goodsId) {
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(GoodsCatalog.get(goodsId).item()));
		stack.applyComponents(GoodsCatalog.patch(goodsId));
		return stack;
	}

	/** T: the morning report's line on the match or the challenge. */
	static Optional<Component> reportLine(MinecraftServer server, Company c) {
		return view(server, c).map(v -> (Component) (v.accepted()
				? Component.translatable("notebook.ak_trade_expansion.report.company_match", RivalGuilds.name(v.guild()), CoinItem.formatCopper(v.score()),
						CoinItem.formatCopper(v.goal()), CoinItem.formatCopper(v.rival()), v.daysLeft())
				: Component.translatable("notebook.ak_trade_expansion.report.company_offer", RivalGuilds.name(v.guild()), v.daysLeft())).copy()
				.withStyle(ChatFormatting.GOLD));
	}
}
