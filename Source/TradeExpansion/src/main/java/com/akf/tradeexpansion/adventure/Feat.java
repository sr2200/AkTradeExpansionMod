package com.akf.tradeexpansion.adventure;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;

import java.util.Optional;

/**
 * AB-5 (v1.35): something a player did for a market, shown as news on the boards around it for a few days.
 *
 * @param kind      what was done
 * @param player    the player's name (as it was then)
 * @param day       the day of the market clock ({@code AdventureService.day})
 * @param structure BOUNTY / EXPLORE / EXPEDITION: the structure; RELIEF: the goods' id; WORK_GOAL: the work goal's id;
 *                  SURVEY: the dimension of the land
 * @param amount    SURVEY (v1.69): the chunks of new land; EXPEDITION (v1.71): the resource world's generation; else 0
 */
public record Feat(Kind kind, String player, long day, Optional<Identifier> structure, int amount) {
	public Feat(Kind kind, String player, long day, Optional<Identifier> structure) {
		this(kind, player, day, structure, 0);
	}

	public enum Kind implements StringRepresentable {
		/** AB-4: found the village (founded its market). */
		DISCOVERY("discovery"),
		/** AB-3: defended the village from a raid. */
		RAID("raid"),
		/** AB-2: reported a bounty. */
		BOUNTY("bounty"),
		/** AB-2: reported an exploration. */
		EXPLORE("explore"),
		/** AB-7 (v1.36): a relief request was filled; {@code player} delivered the most, {@code structure} is the goods' id. */
		RELIEF("relief"),
		/** AC-5 (v1.56): a work goal was finished; {@code player} gave the most, {@code structure} is the goal's id. */
		WORK_GOAL("work_goal"),
		/** AB-17 (v1.58): a wandering trader was escorted here (the feat is the destination's); {@code player} escorted it. */
		ESCORT("escort"),
		/** AB-20 (v1.69): {@code player} sold maps of {@code amount} chunks of new land here. */
		SURVEY("survey"),
		/** AB-22 (v1.71): {@code player} first found a {@code structure} in the resource world of generation {@code amount}. */
		EXPEDITION("expedition");

		public static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
		private final String name;

		Kind(String name) {
			this.name = name;
		}

		@Override
		public String getSerializedName() {
			return name;
		}
	}

	public static final Codec<Feat> CODEC = RecordCodecBuilder.create(i -> i.group(
			Kind.CODEC.fieldOf("kind").forGetter(Feat::kind),
			Codec.STRING.fieldOf("player").forGetter(Feat::player),
			Codec.LONG.fieldOf("day").forGetter(Feat::day),
			Identifier.CODEC.optionalFieldOf("structure").forGetter(Feat::structure),
			Codec.INT.optionalFieldOf("amount", 0).forGetter(Feat::amount)
	).apply(i, Feat::new));
}
