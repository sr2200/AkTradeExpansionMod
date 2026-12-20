package com.akf.tradeexpansion.lottery;

import com.akf.tradeexpansion.TradeExpansion;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The lottery of the server (design X-4: {@code ak_trade_expansion:lottery}): the round on sale, the next draw day, the
 * jackpot, the tickets sold in this round and the results of the rounds drawn.
 */
public final class LotteryData extends SavedData {
	/** X-2: results kept (the newest ones). */
	public static final int HISTORY = 1000;

	/**
	 * A drawn round: winning number, the prize of each tier (1st: each ticket's share), the 1st-tier tickets and (v1.33,
	 * for the morning report) the day of the draw ({@code Long.MIN_VALUE} for rounds drawn before it was kept).
	 */
	public record Result(int round, int number, long prize1, long prize2, long prize3, int winners, long day) {
		static final Codec<Result> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("round").forGetter(Result::round),
				Codec.INT.fieldOf("number").forGetter(Result::number),
				Codec.LONG.fieldOf("prize1").forGetter(Result::prize1),
				Codec.LONG.fieldOf("prize2").forGetter(Result::prize2),
				Codec.LONG.fieldOf("prize3").forGetter(Result::prize3),
				Codec.INT.optionalFieldOf("winners", 0).forGetter(Result::winners),
				Codec.LONG.optionalFieldOf("day", Long.MIN_VALUE).forGetter(Result::day)
		).apply(i, Result::new));
	}

	private record Stored(int round, long nextDrawDay, long jackpot, double jackpotFraction, int sold, Map<String, Integer> counts,
			List<Result> history) {
		static final Codec<Stored> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.optionalFieldOf("round", 1).forGetter(Stored::round),
				Codec.LONG.optionalFieldOf("next_draw_day", Long.MIN_VALUE).forGetter(Stored::nextDrawDay),
				Codec.LONG.optionalFieldOf("jackpot", -1L).forGetter(Stored::jackpot),
				Codec.DOUBLE.optionalFieldOf("jackpot_fraction", 0.0).forGetter(Stored::jackpotFraction),
				Codec.INT.optionalFieldOf("sold", 0).forGetter(Stored::sold),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("counts", Map.of()).forGetter(Stored::counts),
				Result.CODEC.listOf().optionalFieldOf("history", List.of()).forGetter(Stored::history)
		).apply(i, Stored::new));
	}

	public static final Codec<LotteryData> CODEC = Stored.CODEC.xmap(LotteryData::new, LotteryData::stored);

	public static final SavedDataType<LotteryData> TYPE = new SavedDataType<>(
			TradeExpansion.id("lottery"), LotteryData::new, CODEC, null);

	/** The round on sale (from 1). */
	int round = 1;
	/** Day of the next draw ({@code Long.MIN_VALUE} until the first check). */
	long nextDrawDay = Long.MIN_VALUE;
	/** The 1st prize pool; -1 until set to {@code lottery.jackpotSeed}. */
	long jackpot = -1;
	/** Fractions of a copper of the jackpot share carried over. */
	double jackpotFraction;
	/** Tickets sold in this round. */
	int sold;
	/** Tickets of this round per number. */
	final Map<Integer, Integer> counts = new HashMap<>();
	/** Drawn rounds by round number, oldest first. */
	final LinkedHashMap<Integer, Result> history = new LinkedHashMap<>();

	private LotteryData() {
	}

	private LotteryData(Stored s) {
		round = Math.max(1, s.round());
		nextDrawDay = s.nextDrawDay();
		jackpot = s.jackpot();
		jackpotFraction = s.jackpotFraction();
		sold = s.sold();
		s.counts().forEach((k, v) -> {
			try {
				counts.put(Integer.parseInt(k), v);
			} catch (NumberFormatException ignored) {
				// a broken key: the ticket still exists, it just cannot win the jackpot share it would have had
			}
		});
		s.history().forEach(r -> history.put(r.round(), r));
	}

	private Stored stored() {
		Map<String, Integer> c = new LinkedHashMap<>();
		counts.forEach((k, v) -> c.put(Integer.toString(k), v));
		return new Stored(round, nextDrawDay, jackpot, jackpotFraction, sold, c, new ArrayList<>(history.values()));
	}

	public static LotteryData get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	public int round() {
		return round;
	}

	public long nextDrawDay() {
		return nextDrawDay;
	}

	public long jackpot() {
		return Math.max(0, jackpot);
	}

	public int sold() {
		return sold;
	}

	/** The result of {@code round}, or {@code null} when it was not drawn (or no longer kept). */
	public Result result(int round) {
		return history.get(round);
	}

	/** The newest result, or {@code null}. */
	public Result lastResult() {
		Result last = null;
		for (Result r : history.values()) last = r;
		return last;
	}

	void addResult(Result result) {
		history.put(result.round(), result);
		while (history.size() > HISTORY) history.remove(history.keySet().iterator().next());
	}
}
