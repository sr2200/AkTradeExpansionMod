package com.akf.tradeexpansion.company;

import com.akf.tradeexpansion.company.CompanyData.Branch;
import com.akf.tradeexpansion.company.CompanyData.Company;
import com.akf.tradeexpansion.company.CompanyData.NextTrend;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.network.CompanyS2C;
import com.akf.tradeexpansion.quest.TrendService;
import com.akf.tradeexpansion.rival.RivalService;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * AF-8 (v2.01): the rank of a company, the policy of a branch (a goods group whose sales count more, and which the
 * village orders) and the next trend of a village the company leads.
 */
public final class CompanyRanks {
	private CompanyRanks() {
	}

	// ---- the rank ----

	static CompanyS2C.Standing standing(MarketRegistry registry, CompanyData data, Company c, long now) {
		int influential = 0, leading = 0;
		for (Branch b : c.branches) {
			Market market = registry.get(b.market);
			int tier = market == null ? 0 : CompanyMath.tier(CompanyService.share(data, market, b, now));
			if (tier >= 2) influential++;
			if (tier >= 3) leading++;
		}
		return new CompanyS2C.Standing(c.rank, c.branches.size(), influential, leading, c.matches.beaten.size());
	}

	/** Every second while its owner plays: maybe a higher rank. */
	static void update(MarketRegistry registry, CompanyData data, Company c, ServerPlayer player, long now) {
		if (c.rank >= CompanyMath.RANK_MAX) return;
		CompanyS2C.Standing s = standing(registry, data, c, now);
		int rank = CompanyMath.rank(c.rank, s.branches(), s.influential(), s.leading(), s.beaten());
		if (rank == c.rank) return;
		int before = c.rank;
		c.rank = rank;
		data.setDirty();
		TradeExpansionConfig.logPlay("COMPANY RANK {} {} branches={} influential={} leading={} beaten={}", c.ownerName, rank, s.branches(), s.influential(),
				s.leading(), s.beaten());
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.company.rank", c.name,
				Component.translatable("company.ak_trade_expansion.rank." + rank)).withStyle(ChatFormatting.GOLD));
		if (rank == CompanyMath.RANK_POLICY) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.company.rank.policy").withStyle(ChatFormatting.GOLD));
		}
		// AF-10: what the ranks above bring
		if (before < CompanyMath.RANK_HALL && rank >= CompanyMath.RANK_HALL) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.company.rank.hall").withStyle(ChatFormatting.GOLD));
		}
		if (rank == CompanyMath.RANK_MAX) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.company.rank.statue").withStyle(ChatFormatting.GOLD));
		}
	}

	/** {@code /aktradeex company rank}. @return the player has a company */
	public static boolean set(ServerPlayer player, int rank) {
		CompanyData data = CompanyData.get(player.level().getServer());
		Company c = data.find(player.getUUID());
		if (c == null) return false;
		c.rank = Math.clamp(rank, CompanyMath.RANK_NEW, CompanyMath.RANK_MAX);
		data.setDirty();
		return true;
	}

	/** {@code /aktradeex company points}: the trade points of the branch at {@code market}. @return there is one */
	public static boolean setPoints(ServerPlayer player, Market market, double points) {
		MinecraftServer server = player.level().getServer();
		CompanyData data = CompanyData.get(server);
		Company c = data.find(player.getUUID());
		Branch b = c == null ? null : c.branch(market.id());
		if (b == null) return false;
		b.setPoints(0, MarketClock.now(server.overworld()));
		CompanyService.addPoints(server, data, c, b, market, points, MarketClock.now(server.overworld()));
		return true;
	}

	// ---- the policy of a branch ----

	/** What the points of a sale of {@code goods} at the branch are multiplied by. */
	static double policyMultiplier(Branch b, Identifier goods) {
		return b.policy != null && goods != null && GoodsGroups.contains(b.policy, goods) ? CompanyMath.POLICY : 1;
	}

	static TradeResult choosePolicy(ServerPlayer player, CompanyData data, Company c, Market market, String raw) {
		Branch b = c.branch(market.id());
		Identifier group = Identifier.tryParse(raw);
		long today = RivalService.day(MarketClock.now(player.level()));
		if (b == null || group == null || c.rank < CompanyMath.RANK_POLICY || group.equals(b.policy) || CompanyMath.policyDays(b.policyDay, today) > 0
				|| !TrendService.candidates(market, 1).contains(group)) return TradeResult.NOT_AVAILABLE;
		b.policy = group;
		b.policyDay = today;
		data.setDirty();
		TradeExpansionConfig.logPlay("COMPANY POLICY {} @market#{} {}", c.ownerName, market.id(), group);
		return TradeResult.SUCCESS;
	}

	// ---- the next trend of a village ----

	/** The groups the company may bring into fashion next at {@code market}: none when it does not lead there or has chosen already. */
	private static List<Identifier> trendChoices(ServerLevel level, CompanyData data, Market market, Branch b, long now) {
		if (b == null || b.closed || b.trendPeriod == market.trendPeriod() || CompanyMath.tier(CompanyService.share(data, market, b, now)) < 3) return List.of();
		return TrendService.nextChoices(level, market);
	}

	static TradeResult chooseTrend(ServerPlayer player, CompanyData data, Company c, Market market, String raw) {
		long now = MarketUpkeep.touch(player.level(), market); // a new period may have begun
		Branch b = c.branch(market.id());
		Identifier group = Identifier.tryParse(raw);
		if (group == null || !trendChoices(player.level(), data, market, b, now).contains(group)) return TradeResult.NOT_AVAILABLE;
		b.trendPeriod = market.trendPeriod();
		data.nextTrends.removeIf(t -> t.market() == market.id() && (t.popular() || t.group().equals(group)));
		data.nextTrends.add(new NextTrend(market.id(), group, true));
		data.setDirty();
		TradeExpansionConfig.logPlay("COMPANY TREND {} @market#{} {}", c.ownerName, market.id(), group);
		return TradeResult.SUCCESS;
	}

	/** T: villages where the next trend can be chosen, for the morning report. */
	static long trendsToChoose(MinecraftServer server, CompanyData data, Company c, long now) {
		MarketRegistry registry = MarketRegistry.get(server);
		return c.branches.stream().filter(b -> {
			Market market = registry.get(b.market);
			ServerLevel level = market == null ? null : server.getLevel(market.dimension());
			return level != null && !trendChoices(level, data, market, b, now).isEmpty();
		}).count();
	}

	// ---- views ----

	static Optional<CompanyS2C.Choices> choices(ServerLevel level, CompanyData data, Company c, Market market, long now) {
		Branch b = c == null || market == null ? null : c.branch(market.id());
		if (b == null) return Optional.empty();
		List<CompanyS2C.GroupView> groups = c.rank < CompanyMath.RANK_POLICY ? List.of()
				: TrendService.candidates(market, 1).stream().map(g -> view(market, g)).toList();
		List<CompanyS2C.GroupView> trends = trendChoices(level, data, market, b, now).stream().map(g -> view(market, g)).toList();
		Optional<Identifier> next = data.nextTrends.stream().filter(t -> t.market() == market.id() && t.popular()).map(NextTrend::group).findFirst();
		return Optional.of(new CompanyS2C.Choices(groups, CompanyMath.policyDays(b.policyDay, RivalService.day(now)), trends, next,
				CompanyMath.daysLeft(now, market.trendEnd())));
	}

	/** A group as the page lists it: with the first of its goods at the market, and how many it takes. */
	private static CompanyS2C.GroupView view(Market market, Identifier group) {
		List<Identifier> goods = market.goods().keySet().stream().filter(id -> {
			GoodsDefinition def = GoodsCatalog.get(id);
			return def != null && def.autoAdd().isEmpty() && !market.isSpecial(id) && GoodsGroups.contains(group, id);
		}).sorted().toList();
		return new CompanyS2C.GroupView(group, goods.isEmpty() ? ItemStack.EMPTY : CompanyMatches.stack(goods.getFirst()), goods.size());
	}
}
