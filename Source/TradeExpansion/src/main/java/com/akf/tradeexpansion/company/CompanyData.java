package com.akf.tradeexpansion.company;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.development.MerchantCrest;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The companies of the players (design AF-7: {@code ak_trade_expansion:companies}), one for each founder. */
public final class CompanyData extends SavedData {
	/** A branch at a market. The first of a company is its headquarters unless it was moved. */
	public static final class Branch {
		static final Codec<Branch> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("market").forGetter(b -> b.market),
				Codec.DOUBLE.optionalFieldOf("points", 0.0).forGetter(b -> b.points),
				Codec.LONG.optionalFieldOf("points_time", 0L).forGetter(b -> b.pointsTime),
				Codec.LONG.optionalFieldOf("day", Long.MIN_VALUE).forGetter(b -> b.day),
				Codec.DOUBLE.optionalFieldOf("today", 0.0).forGetter(b -> b.today),
				Codec.LONG.optionalFieldOf("paid", 0L).forGetter(b -> b.paid),
				Codec.BOOL.optionalFieldOf("closed", false).forGetter(b -> b.closed),
				Codec.INT.optionalFieldOf("best_tier", 0).forGetter(b -> b.bestTier),
				Identifier.CODEC.optionalFieldOf("policy").forGetter(b -> Optional.ofNullable(b.policy)),
				Codec.LONG.optionalFieldOf("policy_day", Long.MIN_VALUE).forGetter(b -> b.policyDay),
				Codec.LONG.optionalFieldOf("trend_period", Long.MIN_VALUE).forGetter(b -> b.trendPeriod)
		).apply(i, Branch::new));

		final long market;
		/** AF-4: trade points as of {@link #pointsTime} (they halve over time). */
		double points;
		long pointsTime;
		/** Points made on {@link #day} (at most {@code company.dailyPoints}). */
		long day;
		double today;
		/** What opening it cost (half of it comes back when its market is gone). */
		long paid;
		/** The upkeep could not be paid: it does nothing until the funds are enough again. */
		boolean closed;
		/** The best tier its owner was told of. */
		int bestTier;
		/** AF-8 (v2.01): the goods group it deals in above all ({@code null}: none), and the day that was chosen. */
		Identifier policy;
		long policyDay;
		/** AF-8 (v2.01): the period of the market's trends in which the owner last chose the next ones. */
		long trendPeriod;

		Branch(long market, long now, long paid) {
			this(market, 0, now, Long.MIN_VALUE, 0, paid, false, 0, Optional.empty(), Long.MIN_VALUE, Long.MIN_VALUE);
		}

		private Branch(long market, double points, long pointsTime, long day, double today, long paid, boolean closed, int bestTier,
				Optional<Identifier> policy, long policyDay, long trendPeriod) {
			this.market = market;
			this.points = points;
			this.pointsTime = pointsTime;
			this.day = day;
			this.today = today;
			this.paid = paid;
			this.closed = closed;
			this.bestTier = bestTier;
			this.policy = policy.orElse(null);
			this.policyDay = policyDay;
			this.trendPeriod = trendPeriod;
		}

		public long market() {
			return market;
		}

		public boolean closed() {
			return closed;
		}

		/** AF-8: a goods group, or {@code null}. */
		public Identifier policy() {
			return policy;
		}

		/** The points left at {@code now}. */
		public double points(long now, double halfLifeDays) {
			return CompanyMath.decay(points, now - pointsTime, halfLifeDays);
		}

		public double today(long day) {
			return this.day == day ? today : 0;
		}

		/** Sets the points (tests). */
		public void setPoints(double points, long now) {
			this.points = points;
			this.pointsTime = now;
		}
	}

	/** AF-5: a guild's challenge, and the match once it is accepted. */
	public static final class Match {
		static final Codec<Match> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("guild").forGetter(m -> m.guild),
				Codec.LONG.fieldOf("market").forGetter(m -> m.market),
				Codec.LONG.fieldOf("goal").forGetter(m -> m.goal),
				Codec.LONG.optionalFieldOf("fee", 0L).forGetter(m -> m.fee),
				Codec.LONG.fieldOf("end").forGetter(m -> m.end),
				Codec.LONG.optionalFieldOf("length", 0L).forGetter(m -> m.length),
				Codec.LONG.optionalFieldOf("score", 0L).forGetter(m -> m.score)
		).apply(i, Match::new));

		final Identifier guild;
		final long market;
		/** Copper to be sold, and what taking part costs. */
		final long goal;
		final long fee;
		/** Market-clock time the offer ends, or the match once accepted. */
		long end;
		/** Ticks the match lasts (0: not accepted yet). */
		long length;
		/** What the owner sold of the guild's goods, less what they bought of them (since the offer). */
		long score;

		Match(Identifier guild, long market, long goal, long fee, long end) {
			this(guild, market, goal, fee, end, 0, 0);
		}

		private Match(Identifier guild, long market, long goal, long fee, long end, long length, long score) {
			this.guild = guild;
			this.market = market;
			this.goal = goal;
			this.fee = fee;
			this.end = end;
			this.length = length;
			this.score = score;
		}

		public Identifier guild() {
			return guild;
		}

		public long market() {
			return market;
		}

		public long goal() {
			return goal;
		}

		public long fee() {
			return fee;
		}

		public long score() {
			return score;
		}

		public boolean accepted() {
			return length > 0;
		}
	}

	/** AF-5: how a match ended, until its owner is in the game to be told. */
	public enum Outcome implements StringRepresentable {
		WON("won"), LOST("lost"), CANCELLED("cancelled"), EXPIRED("expired");

		static final Codec<Outcome> CODEC = StringRepresentable.fromEnum(Outcome::values);
		private final String id;

		Outcome(String id) {
			this.id = id;
		}

		@Override
		public String getSerializedName() {
			return id;
		}
	}

	record Ended(Identifier guild, Outcome outcome, long amount) {
		static final Codec<Ended> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("guild").forGetter(Ended::guild),
				Outcome.CODEC.fieldOf("outcome").forGetter(Ended::outcome),
				Codec.LONG.optionalFieldOf("amount", 0L).forGetter(Ended::amount)
		).apply(i, Ended::new));
	}

	/** AF-5: the matches of a company: the one offered or going on, and what came of the earlier ones. */
	public static final class Matches {
		static final Codec<Matches> CODEC = RecordCodecBuilder.create(i -> i.group(
				Match.CODEC.optionalFieldOf("current").forGetter(m -> Optional.ofNullable(m.current)),
				Codec.LONG.optionalFieldOf("last_day", Long.MIN_VALUE).forGetter(m -> m.lastDay),
				Codec.LONG.optionalFieldOf("roll_day", Long.MIN_VALUE).forGetter(m -> m.rollDay),
				Codec.INT.optionalFieldOf("won", 0).forGetter(m -> m.won),
				Codec.INT.optionalFieldOf("lost", 0).forGetter(m -> m.lost),
				Identifier.CODEC.listOf().optionalFieldOf("beaten", List.of()).forGetter(m -> List.copyOf(m.beaten)),
				Ended.CODEC.optionalFieldOf("ended").forGetter(m -> Optional.ofNullable(m.ended))
		).apply(i, Matches::new));

		Match current;
		/** The day the last match ended or the last offer was turned down. */
		long lastDay = Long.MIN_VALUE;
		/** The last day a challenge was rolled for. */
		long rollDay = Long.MIN_VALUE;
		int won;
		int lost;
		/** Guilds beaten at least once. */
		final List<Identifier> beaten = new ArrayList<>();
		Ended ended;

		Matches() {
		}

		private Matches(Optional<Match> current, long lastDay, long rollDay, int won, int lost, List<Identifier> beaten, Optional<Ended> ended) {
			this.current = current.orElse(null);
			this.lastDay = lastDay;
			this.rollDay = rollDay;
			this.won = won;
			this.lost = lost;
			this.beaten.addAll(beaten);
			this.ended = ended.orElse(null);
		}

		/** The match offered or going on, or {@code null}. */
		public Match current() {
			return current;
		}

		public int won() {
			return won;
		}

		public int lost() {
			return lost;
		}

		public List<Identifier> beaten() {
			return beaten;
		}
	}

	/** AF-5: a beaten guild starts no campaign at {@code market} before {@code day}. */
	record Truce(Identifier guild, long market, long day) {
		static final Codec<Truce> CODEC = RecordCodecBuilder.create(i -> i.group(
				Identifier.CODEC.fieldOf("guild").forGetter(Truce::guild),
				Codec.LONG.fieldOf("market").forGetter(Truce::market),
				Codec.LONG.fieldOf("day").forGetter(Truce::day)
		).apply(i, Truce::new));
	}

	/** AF-5: the next trends at {@code market} (P) have {@code group} in fashion ({@code popular}) or out of it. */
	record NextTrend(long market, Identifier group, boolean popular) {
		static final Codec<NextTrend> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("market").forGetter(NextTrend::market),
				Identifier.CODEC.fieldOf("group").forGetter(NextTrend::group),
				Codec.BOOL.fieldOf("popular").forGetter(NextTrend::popular)
		).apply(i, NextTrend::new));
	}

	public static final class Company {
		static final Codec<Company> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("owner").forGetter(c -> c.owner),
				Codec.STRING.optionalFieldOf("owner_name", "").forGetter(c -> c.ownerName),
				Codec.STRING.optionalFieldOf("name", "").forGetter(c -> c.name),
				MerchantCrest.Crest.CODEC.optionalFieldOf("crest").forGetter(c -> Optional.ofNullable(c.crest)),
				Codec.LONG.optionalFieldOf("funds", 0L).forGetter(c -> c.funds),
				Codec.LONG.optionalFieldOf("headquarters", -1L).forGetter(c -> c.headquarters),
				Codec.LONG.optionalFieldOf("upkeep_day", Long.MIN_VALUE).forGetter(c -> c.upkeepDay),
				Codec.LONG.optionalFieldOf("last_upkeep", 0L).forGetter(c -> c.lastUpkeep),
				Branch.CODEC.listOf().optionalFieldOf("branches", List.of()).forGetter(c -> List.copyOf(c.branches)),
				Matches.CODEC.optionalFieldOf("matches").forGetter(c -> Optional.of(c.matches)),
				Codec.INT.optionalFieldOf("rank", CompanyMath.RANK_NEW).forGetter(c -> c.rank)
		).apply(i, Company::new));

		final UUID owner;
		String ownerName;
		String name;
		MerchantCrest.Crest crest;
		long funds;
		/** Market id of the headquarters (-1: none left). */
		long headquarters;
		/** The last day the upkeep was charged for, and how much that was. */
		long upkeepDay;
		long lastUpkeep;
		/** Oldest first. */
		final List<Branch> branches;
		/** AF-5 (v2.00). */
		final Matches matches;
		/** AF-8 (v2.01): 1..4, never lower than it was. */
		int rank;

		Company(UUID owner, String ownerName, String name, long day) {
			this(owner, ownerName, name, Optional.empty(), 0, -1, day, 0, List.of(), Optional.empty(), CompanyMath.RANK_NEW);
		}

		private Company(UUID owner, String ownerName, String name, Optional<MerchantCrest.Crest> crest, long funds, long headquarters, long upkeepDay,
				long lastUpkeep, List<Branch> branches, Optional<Matches> matches, int rank) {
			this.owner = owner;
			this.ownerName = ownerName;
			this.name = name;
			this.crest = crest.orElse(null);
			this.funds = funds;
			this.headquarters = headquarters;
			this.upkeepDay = upkeepDay;
			this.lastUpkeep = lastUpkeep;
			this.branches = new ArrayList<>(branches);
			this.matches = matches.orElseGet(Matches::new);
			this.rank = rank;
		}

		public UUID owner() {
			return owner;
		}

		public String name() {
			return name;
		}

		public MerchantCrest.Crest crest() {
			return crest;
		}

		public long funds() {
			return funds;
		}

		public long headquarters() {
			return headquarters;
		}

		public List<Branch> branches() {
			return branches;
		}

		public Matches matches() {
			return matches;
		}

		public int rank() {
			return rank;
		}

		public Branch branch(long market) {
			for (Branch b : branches) if (b.market == market) return b;
			return null;
		}

		/** Branches besides the headquarters. */
		public int others() {
			return (int) branches.stream().filter(b -> b.market != headquarters).count();
		}
	}

	public static final Codec<CompanyData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Company.CODEC.listOf().optionalFieldOf("companies", List.of()).forGetter(d -> List.copyOf(d.companies.values())),
			Truce.CODEC.listOf().optionalFieldOf("truces", List.of()).forGetter(d -> List.copyOf(d.truces)),
			NextTrend.CODEC.listOf().optionalFieldOf("next_trends", List.of()).forGetter(d -> List.copyOf(d.nextTrends))
	).apply(i, CompanyData::new));

	public static final SavedDataType<CompanyData> TYPE = new SavedDataType<>(TradeExpansion.id("companies"), CompanyData::new, CODEC, null);

	final Map<UUID, Company> companies = new LinkedHashMap<>();
	final List<Truce> truces = new ArrayList<>();
	final List<NextTrend> nextTrends = new ArrayList<>();

	public CompanyData() {
	}

	private CompanyData(List<Company> list, List<Truce> truces, List<NextTrend> nextTrends) {
		for (Company c : list) companies.put(c.owner, c);
		this.truces.addAll(truces);
		this.nextTrends.addAll(nextTrends);
	}

	public static CompanyData get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	/** The company of {@code owner}, or {@code null}. */
	public Company find(UUID owner) {
		return companies.get(owner);
	}

	public Collection<Company> all() {
		return companies.values();
	}
}
