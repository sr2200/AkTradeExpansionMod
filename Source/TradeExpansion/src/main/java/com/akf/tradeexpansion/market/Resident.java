package com.akf.tradeexpansion.market;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;

import java.util.Locale;
import java.util.UUID;

/**
 * Z-1 (v1.25): a named villager living in a market.
 *
 * @param entity  the villager's entity UUID
 * @param name    index of its name ({@link com.akf.tradeexpansion.core.ResidentMath#nameKey})
 * @param from    the market it moved from, or -1 (came from far away)
 * @param arrived market-clock time it came
 * @param cause   why it came
 */
public record Resident(UUID entity, int name, long from, long arrived, Cause cause) {
	public enum Cause {
		/** N-4: came to a completed (or larger) inn. */
		INN,
		/** K-2: came when shortages were fulfilled. */
		SHORTAGE,
		/** Z-2: moved from another market. */
		MOVED;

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

	public static final Codec<Resident> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("entity").forGetter(Resident::entity),
			Codec.INT.fieldOf("name").forGetter(Resident::name),
			Codec.LONG.optionalFieldOf("from", -1L).forGetter(Resident::from),
			Codec.LONG.optionalFieldOf("arrived", 0L).forGetter(Resident::arrived),
			Cause.CODEC.optionalFieldOf("cause", Cause.INN).forGetter(Resident::cause)
	).apply(i, Resident::new));
}
