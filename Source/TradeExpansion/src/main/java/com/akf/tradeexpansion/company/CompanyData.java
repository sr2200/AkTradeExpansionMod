package com.akf.tradeexpansion.company;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.development.MerchantCrest;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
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
				Codec.INT.optionalFieldOf("best_tier", 0).forGetter(b -> b.bestTier)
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

		Branch(long market, long now, long paid) {
			this(market, 0, now, Long.MIN_VALUE, 0, paid, false, 0);
		}

		private Branch(long market, double points, long pointsTime, long day, double today, long paid, boolean closed, int bestTier) {
			this.market = market;
			this.points = points;
			this.pointsTime = pointsTime;
			this.day = day;
			this.today = today;
			this.paid = paid;
			this.closed = closed;
			this.bestTier = bestTier;
		}

		public long market() {
			return market;
		}

		public boolean closed() {
			return closed;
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
				Branch.CODEC.listOf().optionalFieldOf("branches", List.of()).forGetter(c -> List.copyOf(c.branches))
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

		Company(UUID owner, String ownerName, String name, long day) {
			this(owner, ownerName, name, Optional.empty(), 0, -1, day, 0, List.of());
		}

		private Company(UUID owner, String ownerName, String name, Optional<MerchantCrest.Crest> crest, long funds, long headquarters, long upkeepDay,
				long lastUpkeep, List<Branch> branches) {
			this.owner = owner;
			this.ownerName = ownerName;
			this.name = name;
			this.crest = crest.orElse(null);
			this.funds = funds;
			this.headquarters = headquarters;
			this.upkeepDay = upkeepDay;
			this.lastUpkeep = lastUpkeep;
			this.branches = new ArrayList<>(branches);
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
			Company.CODEC.listOf().optionalFieldOf("companies", List.of()).forGetter(d -> List.copyOf(d.companies.values()))
	).apply(i, CompanyData::new));

	public static final SavedDataType<CompanyData> TYPE = new SavedDataType<>(TradeExpansion.id("companies"), CompanyData::new, CODEC, null);

	final Map<UUID, Company> companies = new LinkedHashMap<>();

	public CompanyData() {
	}

	private CompanyData(List<Company> list) {
		for (Company c : list) companies.put(c.owner, c);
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
