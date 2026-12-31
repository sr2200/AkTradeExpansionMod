package com.akf.tradeexpansion.bank;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.InterestMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bank accounts of every player, one per server (design E-7 / F-1: {@code ak_trade_expansion:bank}).
 */
public final class BankAccounts extends SavedData {
	/**
	 * Mutable account: balance in copper, the number of the only card that works (E-8), and for the interest (E-7,
	 * v0.29.1) the market-clock time it was last paid up to and the fraction of a copper carried over.
	 */
	public static final class Account {
		private long balance;
		private int cardNumber;
		private long interestSince;
		private double interestFraction;
		/** N-4 (v0.38): market whose bank building the account is registered with, -1 for none. */
		private long bankFacility = -1;
		/** AE (v2.26): lots the player was outbid on while away, told at the next join. */
		private final List<Outbid> outbid = new ArrayList<>();
		/** AE (v2.28): lots the player won and has not fetched yet. */
		private final List<Won> won = new ArrayList<>();

		Account(long balance, int cardNumber, long interestSince, double interestFraction) {
			this.balance = balance;
			this.cardNumber = cardNumber;
			this.interestSince = interestSince;
			this.interestFraction = interestFraction;
		}

		public long balance() {
			return balance;
		}

		public int cardNumber() {
			return cardNumber;
		}
	}

	/** A bid of an absent player that went back into the account: the lot ({@code item} of {@code market}, ending on {@code endDay}). */
	public record Outbid(long market, String item, long endDay, long paid) {
		static final Codec<Outbid> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("market").forGetter(Outbid::market),
				Codec.STRING.fieldOf("item").forGetter(Outbid::item),
				Codec.LONG.fieldOf("end_day").forGetter(Outbid::endDay),
				Codec.LONG.fieldOf("paid").forGetter(Outbid::paid)
		).apply(i, Outbid::new));
	}

	/** A lot won in the auction of {@code market}, which keeps the item until the winner comes for it. */
	public record Won(long market, String item, long endDay, long paid) {
		static final Codec<Won> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("market").forGetter(Won::market),
				Codec.STRING.fieldOf("item").forGetter(Won::item),
				Codec.LONG.fieldOf("end_day").forGetter(Won::endDay),
				Codec.LONG.fieldOf("paid").forGetter(Won::paid)
		).apply(i, Won::new));
	}

	private record Entry(UUID uuid, long balance, int cardNumber, long interestSince, double interestFraction, long bankFacility,
			List<Outbid> outbid, List<Won> won) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("uuid").forGetter(Entry::uuid),
				Codec.LONG.fieldOf("balance").forGetter(Entry::balance),
				Codec.INT.optionalFieldOf("card_number", 0).forGetter(Entry::cardNumber),
				Codec.LONG.optionalFieldOf("interest_since", Long.MIN_VALUE).forGetter(Entry::interestSince),
				Codec.DOUBLE.optionalFieldOf("interest_fraction", 0.0).forGetter(Entry::interestFraction),
				Codec.LONG.optionalFieldOf("bank_facility", -1L).forGetter(Entry::bankFacility),
				Outbid.CODEC.listOf().optionalFieldOf("outbid", List.of()).forGetter(Entry::outbid),
				Won.CODEC.listOf().optionalFieldOf("won", List.of()).forGetter(Entry::won)
		).apply(i, Entry::new));
	}

	public static final Codec<BankAccounts> CODEC = Entry.CODEC.listOf().fieldOf("accounts").codec()
			.xmap(BankAccounts::new, BankAccounts::entries);

	public static final SavedDataType<BankAccounts> TYPE = new SavedDataType<>(
			TradeExpansion.id("bank"), BankAccounts::new, CODEC, null);

	private final Map<UUID, Account> accounts = new LinkedHashMap<>();

	private BankAccounts() {
	}

	private BankAccounts(List<Entry> entries) {
		entries.forEach(e -> {
			Account a = new Account(e.balance(), e.cardNumber(), e.interestSince(), e.interestFraction());
			a.bankFacility = e.bankFacility();
			a.outbid.addAll(e.outbid());
			a.won.addAll(e.won());
			accounts.put(e.uuid(), a);
		});
	}

	private List<Entry> entries() {
		List<Entry> list = new ArrayList<>();
		accounts.forEach((uuid, a) -> list.add(new Entry(uuid, a.balance, a.cardNumber, a.interestSince, a.interestFraction, a.bankFacility,
				List.copyOf(a.outbid), List.copyOf(a.won))));
		return list;
	}

	public static BankAccounts get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	public long balance(UUID player) {
		Account a = accounts.get(player);
		return a == null ? 0 : a.balance;
	}

	public int cardNumber(UUID player) {
		Account a = accounts.get(player);
		return a == null ? 0 : a.cardNumber;
	}

	public void add(UUID player, long amount) {
		Account a = accounts.computeIfAbsent(player, k -> new Account(0, 0, Long.MIN_VALUE, 0));
		a.balance = Math.max(0, Math.addExact(a.balance, amount));
		setDirty();
	}

	public void set(UUID player, long balance) {
		accounts.computeIfAbsent(player, k -> new Account(0, 0, Long.MIN_VALUE, 0)).balance = Math.max(0, balance);
		setDirty();
	}

	/**
	 * E-7 (v0.29.1): pays the interest from the last time up to {@code now} (market clock), compounded daily on the balance
	 * up to {@code cap}; fractions of a copper are carried over. Call before reading or changing the balance.
	 */
	public void accrue(UUID player, long now, double ratePerDay, long cap) {
		Account a = accounts.get(player);
		if (a == null) return;
		if (a.interestSince == Long.MIN_VALUE || now < a.interestSince) {
			a.interestSince = now;
			setDirty();
			return;
		}
		double days = (now - a.interestSince) / (double) PriceModel.TICKS_PER_DAY;
		if (days <= 0) return;
		double total = InterestMath.accrue(a.balance + a.interestFraction, days, ratePerDay, cap);
		long whole = (long) Math.floor(total);
		a.interestFraction = total - whole;
		a.balance = whole;
		a.interestSince = now;
		setDirty();
	}

	/** N-4: market whose bank building the account is registered with, or -1. */
	public long bankFacility(UUID player) {
		Account a = accounts.get(player);
		return a == null ? -1 : a.bankFacility;
	}

	public void setBankFacility(UUID player, long marketId) {
		Account a = accounts.get(player);
		if (a == null || a.bankFacility == marketId) return;
		a.bankFacility = marketId;
		setDirty();
	}

	/** AE (v2.26): the player, who is away, was outbid (the bid is already back in the account). */
	public void addOutbid(UUID player, Outbid outbid) {
		accounts.computeIfAbsent(player, k -> new Account(0, 0, Long.MIN_VALUE, 0)).outbid.add(outbid);
		setDirty();
	}

	/** What {@link #addOutbid} noted since the last call. */
	public List<Outbid> takeOutbid(UUID player) {
		Account a = accounts.get(player);
		if (a == null || a.outbid.isEmpty()) return List.of();
		List<Outbid> list = List.copyOf(a.outbid);
		a.outbid.clear();
		setDirty();
		return list;
	}

	/** AE (v2.28): the market keeps the item for the winner. */
	public void addWon(UUID player, Won won) {
		accounts.computeIfAbsent(player, k -> new Account(0, 0, Long.MIN_VALUE, 0)).won.add(won);
		setDirty();
	}

	/** The lots waiting for the player to come. */
	public List<Won> won(UUID player) {
		Account a = accounts.get(player);
		return a == null ? List.of() : List.copyOf(a.won);
	}

	/** The item was handed over (or paid back); false when it was not waiting any more. */
	public boolean removeWon(UUID player, Won won) {
		Account a = accounts.get(player);
		if (a == null || !a.won.remove(won)) return false;
		setDirty();
		return true;
	}

	/** Everybody with an item waiting at {@code market}. */
	public List<UUID> winnersAt(long market) {
		return accounts.entrySet().stream().filter(e -> e.getValue().won.stream().anyMatch(w -> w.market() == market)).map(Map.Entry::getKey).toList();
	}

	/** Re-issue: the account's card number goes up, so every older card stops working. */
	public int nextCardNumber(UUID player) {
		Account a = accounts.computeIfAbsent(player, k -> new Account(0, 0, Long.MIN_VALUE, 0));
		a.cardNumber++;
		setDirty();
		return a.cardNumber;
	}
}
