package com.akf.tradeexpansion.market;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Z-1 (v1.25): a named villager living in a market.
 *
 * @param entity      the villager's entity UUID (a new one each time it moves)
 * @param name        index of its name ({@link com.akf.tradeexpansion.core.ResidentMath#nameKey})
 * @param from        the market it moved from, or -1 (came from far away)
 * @param arrived     market-clock time it came
 * @param cause       why it came
 * @param settled     Z-2: it has traded (gained experience), so it does not move away any more
 * @param id          Z-3: the resident itself, kept when it moves (the entity UUID it first had)
 * @param favorite    Z-3: the goods it likes to be given (chosen when first needed)
 * @param bonds       Z-3: friendship with each player
 * @param requestDay  Z-3: market-clock day it last asked a favour (posted a request)
 */
public record Resident(UUID entity, int name, long from, long arrived, Cause cause, boolean settled, UUID id, Optional<Identifier> favorite,
		List<Bond> bonds, long requestDay) {
	public enum Cause {
		/** N-4: came to a completed (or larger) inn. */
		INN,
		/** K-2: came when shortages were fulfilled. */
		SHORTAGE,
		/** Z-2: moved from another market. */
		MOVED,
		/** AD (v1.54): came to a settlement founded with a permit. */
		SETTLER;

		static final Codec<Cause> CODEC = Codec.STRING.xmap(s -> {
			for (Cause c : values()) {
				if (c.name().toLowerCase(Locale.ROOT).equals(s)) return c;
			}
			return INN;
		}, c -> c.name().toLowerCase(Locale.ROOT));

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/**
	 * Z-3: one player's friendship with a resident.
	 *
	 * @param points   friendship points as of {@code since} (they fade with {@code residents.friendshipHalfLifeDays})
	 * @param since    market-clock time the points were last brought up to date
	 * @param giftDay  market-clock day of the last gift (one a day counts)
	 * @param rewarded the highest friendship level the thank-you gift was given for
	 */
	public record Bond(UUID player, double points, long since, long giftDay, int rewarded) {
		public static final Codec<Bond> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("player").forGetter(Bond::player),
				Codec.DOUBLE.fieldOf("points").forGetter(Bond::points),
				Codec.LONG.fieldOf("since").forGetter(Bond::since),
				Codec.LONG.optionalFieldOf("gift_day", Long.MIN_VALUE).forGetter(Bond::giftDay),
				Codec.INT.optionalFieldOf("rewarded", 0).forGetter(Bond::rewarded)
		).apply(i, Bond::new));
	}

	public static final Codec<Resident> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("entity").forGetter(Resident::entity),
			Codec.INT.fieldOf("name").forGetter(Resident::name),
			Codec.LONG.optionalFieldOf("from", -1L).forGetter(Resident::from),
			Codec.LONG.optionalFieldOf("arrived", 0L).forGetter(Resident::arrived),
			Cause.CODEC.optionalFieldOf("cause", Cause.INN).forGetter(Resident::cause),
			Codec.BOOL.optionalFieldOf("settled", false).forGetter(Resident::settled),
			UUIDUtil.CODEC.optionalFieldOf("id").forGetter(r -> Optional.of(r.id())),
			Identifier.CODEC.optionalFieldOf("favorite").forGetter(Resident::favorite),
			Bond.CODEC.listOf().optionalFieldOf("bonds", List.of()).forGetter(Resident::bonds),
			Codec.LONG.optionalFieldOf("request_day", Long.MIN_VALUE).forGetter(Resident::requestDay)
	).apply(i, (entity, name, from, arrived, cause, settled, id, favorite, bonds, requestDay) ->
			new Resident(entity, name, from, arrived, cause, settled, id.orElse(entity), favorite, bonds, requestDay)));

	public Resident {
		bonds = List.copyOf(bonds);
	}

	/** A newcomer: no friendships yet, its own entity as its id. */
	public static Resident newcomer(UUID entity, int name, long from, long arrived, Cause cause, Optional<Identifier> favorite) {
		return new Resident(entity, name, from, arrived, cause, false, entity, favorite, List.of(), Long.MIN_VALUE);
	}

	public Resident settle() {
		return new Resident(entity, name, from, arrived, cause, true, id, favorite, bonds, requestDay);
	}

	/** Z-2: the same resident in another body (a new entity in the market it moved to), arrived now. */
	public Resident movedTo(UUID newEntity, long from, long now) {
		return new Resident(newEntity, name, from, now, Cause.MOVED, false, id, favorite, bonds, requestDay);
	}

	public Resident withFavorite(Identifier goods) {
		return new Resident(entity, name, from, arrived, cause, settled, id, Optional.of(goods), bonds, requestDay);
	}

	public Resident withRequestDay(long day) {
		return new Resident(entity, name, from, arrived, cause, settled, id, favorite, bonds, day);
	}

	/** The bond of {@code player}, or {@code null}. */
	public Bond bond(UUID player) {
		for (Bond b : bonds) {
			if (b.player().equals(player)) return b;
		}
		return null;
	}

	public Resident withBond(Bond bond) {
		List<Bond> list = new ArrayList<>(bonds);
		list.removeIf(b -> b.player().equals(bond.player()));
		list.add(bond);
		return new Resident(entity, name, from, arrived, cause, settled, id, favorite, list, requestDay);
	}

	/**
	 * Z-2 (v1.25): a resident who moved from one market to another, remembered by the market it moved to for the news.
	 *
	 * @param name its name
	 * @param from the market it left
	 * @param day  market-clock day it left
	 */
	public record Move(int name, long from, long day) {
		public static final Codec<Move> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("name").forGetter(Move::name),
				Codec.LONG.fieldOf("from").forGetter(Move::from),
				Codec.LONG.fieldOf("day").forGetter(Move::day)
		).apply(i, Move::new));
	}
}
