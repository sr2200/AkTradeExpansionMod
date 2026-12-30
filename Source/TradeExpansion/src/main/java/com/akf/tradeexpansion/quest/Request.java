package com.akf.tradeexpansion.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A delivery request of a market (design J), or a transport request (J-2, v0.35).
 *
 * @param id         unique within its market
 * @param deadline   game time (market clock) after which the request disappears
 * @param difficulty 1..3 (stars)
 * @param accepted   players who accepted it (M, v0.29): more reputation for delivering it, less when it expires. For a
 *                   transport request: the one player who took the cargo crate (then nobody else can take it)
 * @param transport  present for a transport request: carry the goods (in a cargo crate) to another market
 * @param custom     present for a request of another mod's kind (S-8, v0.97): {@code goods} is then the kind's id, and the
 *                   kind's {@link com.akf.tradeexpansion.api.RequestProvider} decides which items count
 * @param event      V-6 (v1.06): the market event this request was posted for (its goods are short around here)
 * @param resident   Z-3 (v1.25): the named resident who asked this favour
 * @param adventure  AB-2 (v1.35): present for a bounty or exploration request: {@code goods} is then the structure's id,
 *                   {@code quantity} the kills a bounty needs (1 to explore)
 * @param relief     AB-7 (v1.36): present for a relief request: anyone may deliver part of {@code quantity}; it lasts until
 *                   all were delivered
 * @param orderFor   AF-8 (v2.01): present for an order to a player's company: only its owner sees and delivers it
 */
public record Request(int id, Identifier goods, int quantity, long reward, long deadline, int difficulty, List<UUID> accepted,
		Optional<Transport> transport, Optional<Custom> custom, Optional<Identifier> event, Optional<Asker> resident,
		Optional<Adventure> adventure, Optional<Relief> relief, Optional<UUID> orderFor) {
	/**
	 * AB-7 (v1.36): what the players delivered to a relief request so far.
	 *
	 * @param given per player, in the order they first delivered
	 */
	public record Relief(List<Given> given) {
		/** Units {@code player} (named {@code name} then) delivered. */
		public record Given(UUID player, String name, int count) {
			public static final Codec<Given> CODEC = RecordCodecBuilder.create(i -> i.group(
					UUIDUtil.CODEC.fieldOf("player").forGetter(Given::player),
					Codec.STRING.fieldOf("name").forGetter(Given::name),
					Codec.INT.fieldOf("count").forGetter(Given::count)
			).apply(i, Given::new));
			public static final StreamCodec<ByteBuf, Given> STREAM_CODEC = StreamCodec.composite(
					UUIDUtil.STREAM_CODEC, Given::player,
					ByteBufCodecs.STRING_UTF8, Given::name,
					ByteBufCodecs.VAR_INT, Given::count,
					Given::new);
		}

		public static final Codec<Relief> CODEC = RecordCodecBuilder.create(i -> i.group(
				Given.CODEC.listOf().optionalFieldOf("given", List.of()).forGetter(Relief::given)
		).apply(i, Relief::new));
		public static final StreamCodec<ByteBuf, Relief> STREAM_CODEC = StreamCodec.composite(
				Given.STREAM_CODEC.apply(ByteBufCodecs.list()), Relief::given,
				Relief::new);

		public static final Relief EMPTY = new Relief(List.of());

		public Relief {
			given = List.copyOf(given);
		}

		/** Units delivered by everybody. */
		public int total() {
			int sum = 0;
			for (Given g : given) sum += g.count();
			return sum;
		}

		/** Units {@code player} delivered. */
		public int of(UUID player) {
			for (Given g : given) {
				if (g.player().equals(player)) return g.count();
			}
			return 0;
		}

		/** {@code units} more from {@code player}. */
		public Relief add(UUID player, String name, int units) {
			List<Given> list = new ArrayList<>();
			boolean found = false;
			for (Given g : given) {
				if (g.player().equals(player)) {
					list.add(new Given(player, name, g.count() + units));
					found = true;
				} else {
					list.add(g);
				}
			}
			if (!found) list.add(new Given(player, name, units));
			return new Relief(list);
		}
	}

	/**
	 * AB-2 (v1.35): a bounty or exploration request.
	 *
	 * @param kind   what to do there
	 * @param target where the structure is (the position the map points to)
	 * @param done   players who did it (they may report it at the market; the first report ends the request)
	 * @param kills  BOUNTY: raiders each accepting player defeated near the target so far
	 * @param escort ESCORT (AB-17, v1.58): where the trader goes, and how the escort goes
	 * @param dimension EXPEDITION (AB-22, v1.71): the resource world the structure is in ({@code target} is the market)
	 */
	public record Adventure(Kind kind, BlockPos target, List<UUID> done, List<Kills> kills, Optional<Identifier> relic, Optional<Bonus> bonus,
			Optional<Escort> escort, Optional<Identifier> dimension) {
		/**
		 * AB-17 (v1.58): a wandering trader to be escorted to another market.
		 *
		 * @param destination the market the trader goes to ({@code target} is its center)
		 * @param trader      the trader, once the request was accepted
		 * @param ambushes    ambushes of raiders so far
		 */
		public record Escort(long destination, Optional<UUID> trader, int ambushes) {
			public static final Codec<Escort> CODEC = RecordCodecBuilder.create(i -> i.group(
					Codec.LONG.fieldOf("destination").forGetter(Escort::destination),
					UUIDUtil.CODEC.optionalFieldOf("trader").forGetter(Escort::trader),
					Codec.INT.optionalFieldOf("ambushes", 0).forGetter(Escort::ambushes)
			).apply(i, Escort::new));
			public static final StreamCodec<ByteBuf, Escort> STREAM_CODEC = StreamCodec.composite(
					ByteBufCodecs.VAR_LONG, Escort::destination,
					ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Escort::trader,
					ByteBufCodecs.VAR_INT, Escort::ambushes,
					Escort::new);
		}

		/**
		 * AB-2 (v1.42): an exploration's extra: bring back {@code quantity} of {@code item} from the structure as well, and
		 * the report with them pays {@code reward} more.
		 */
		public record Bonus(Identifier item, int quantity, long reward) {
			public static final Codec<Bonus> CODEC = RecordCodecBuilder.create(i -> i.group(
					Identifier.CODEC.fieldOf("item").forGetter(Bonus::item),
					Codec.INT.fieldOf("quantity").forGetter(Bonus::quantity),
					Codec.LONG.fieldOf("reward").forGetter(Bonus::reward)
			).apply(i, Bonus::new));
			public static final StreamCodec<ByteBuf, Bonus> STREAM_CODEC = StreamCodec.composite(
					Identifier.STREAM_CODEC, Bonus::item,
					ByteBufCodecs.VAR_INT, Bonus::quantity,
					ByteBufCodecs.VAR_LONG, Bonus::reward,
					Bonus::new);
		}

		public enum Kind implements StringRepresentable {
			EXPLORE("explore"),
			BOUNTY("bounty"),
			/** AB-10 (v1.38): bring back {@link #relic} (the request's quantity) from the structure. */
			RELIC("relic"),
			/** AB-17 (v1.58): lead a wandering trader to the market of {@link #escort}; it ends when they arrive. */
			ESCORT("escort"),
			/** AB-22 (v1.71): explore such a structure of the resource world {@link #dimension}, wherever it lies there. */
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

		/** BOUNTY: raiders {@code player} defeated near the target. */
		public record Kills(UUID player, int count) {
			public static final Codec<Kills> CODEC = RecordCodecBuilder.create(i -> i.group(
					UUIDUtil.CODEC.fieldOf("player").forGetter(Kills::player),
					Codec.INT.fieldOf("count").forGetter(Kills::count)
			).apply(i, Kills::new));
			public static final StreamCodec<ByteBuf, Kills> STREAM_CODEC = StreamCodec.composite(
					UUIDUtil.STREAM_CODEC, Kills::player,
					ByteBufCodecs.VAR_INT, Kills::count,
					Kills::new);
		}

		public static final Codec<Adventure> CODEC = RecordCodecBuilder.create(i -> i.group(
				Kind.CODEC.fieldOf("kind").forGetter(Adventure::kind),
				BlockPos.CODEC.fieldOf("target").forGetter(Adventure::target),
				UUIDUtil.CODEC.listOf().optionalFieldOf("done", List.of()).forGetter(Adventure::done),
				Kills.CODEC.listOf().optionalFieldOf("kills", List.of()).forGetter(Adventure::kills),
				Identifier.CODEC.optionalFieldOf("relic").forGetter(Adventure::relic),
				Bonus.CODEC.optionalFieldOf("bonus").forGetter(Adventure::bonus),
				Escort.CODEC.optionalFieldOf("escort").forGetter(Adventure::escort),
				Identifier.CODEC.optionalFieldOf("dimension").forGetter(Adventure::dimension)
		).apply(i, Adventure::new));
		public static final StreamCodec<ByteBuf, Adventure> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.idMapper(i -> Kind.values()[i], Kind::ordinal), Adventure::kind,
				BlockPos.STREAM_CODEC, Adventure::target,
				UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), Adventure::done,
				Kills.STREAM_CODEC.apply(ByteBufCodecs.list()), Adventure::kills,
				ByteBufCodecs.optional(Identifier.STREAM_CODEC), Adventure::relic,
				ByteBufCodecs.optional(Bonus.STREAM_CODEC), Adventure::bonus,
				ByteBufCodecs.optional(Escort.STREAM_CODEC), Adventure::escort,
				ByteBufCodecs.optional(Identifier.STREAM_CODEC), Adventure::dimension,
				Adventure::new);

		public Adventure {
			target = target.immutable();
			done = List.copyOf(done);
			kills = List.copyOf(kills);
		}

		public Adventure(Kind kind, BlockPos target, List<UUID> done, List<Kills> kills, Optional<Identifier> relic, Optional<Bonus> bonus) {
			this(kind, target, done, kills, relic, bonus, Optional.empty(), Optional.empty());
		}

		public Adventure(Kind kind, BlockPos target) {
			this(kind, target, List.of(), List.of(), Optional.empty(), Optional.empty());
		}

		/** AB-17: an escort of a wandering trader to the market {@code destination} whose center is {@code target}. */
		public static Adventure escort(BlockPos target, long destination) {
			return new Adventure(Kind.ESCORT, target, List.of(), List.of(), Optional.empty(), Optional.empty(),
					Optional.of(new Escort(destination, Optional.empty(), 0)), Optional.empty());
		}

		/** AB-22: an expedition to the resource world {@code dimension}, asked by the market at {@code market}. */
		public static Adventure expedition(BlockPos market, Identifier dimension) {
			return new Adventure(Kind.EXPEDITION, market, List.of(), List.of(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(dimension));
		}

		/** AB-17: this escort with another state. */
		public Adventure withEscort(Escort state) {
			return new Adventure(kind, target, done, kills, relic, bonus, Optional.of(state), dimension);
		}

		/** AB-2 (v1.42): an exploration of the structure at {@code target} with an extra to bring back. */
		public static Adventure explore(BlockPos target, Optional<Bonus> bonus) {
			return new Adventure(Kind.EXPLORE, target, List.of(), List.of(), Optional.empty(), bonus);
		}

		/** AB-10: a request to bring back {@code relic} from the structure at {@code target}. */
		public static Adventure relic(BlockPos target, Identifier relic) {
			return new Adventure(Kind.RELIC, target, List.of(), List.of(), Optional.of(relic), Optional.empty());
		}

		/** BOUNTY: raiders {@code player} defeated near the target so far. */
		public int killsOf(UUID player) {
			for (Kills k : kills) {
				if (k.player().equals(player)) return k.count();
			}
			return 0;
		}

		/** BOUNTY: one more raider defeated by {@code player}. */
		public Adventure addKill(UUID player) {
			List<Kills> list = new ArrayList<>();
			boolean found = false;
			for (Kills k : kills) {
				if (k.player().equals(player)) {
					list.add(new Kills(player, k.count() + 1));
					found = true;
				} else {
					list.add(k);
				}
			}
			if (!found) list.add(new Kills(player, 1));
			return new Adventure(kind, target, done, list, relic, bonus, escort, dimension);
		}

		/** {@code player} did it. */
		public Adventure markDone(UUID player) {
			if (done.contains(player)) return this;
			List<UUID> list = new ArrayList<>(done);
			list.add(player);
			return new Adventure(kind, target, list, kills, relic, bonus, escort, dimension);
		}
	}

	/**
	 * Z-3 (v1.25): the resident who asked a favour.
	 *
	 * @param id   the resident ({@code Resident.id})
	 * @param name its name index
	 */
	public record Asker(UUID id, int name) {
		public static final Codec<Asker> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("id").forGetter(Asker::id),
				Codec.INT.fieldOf("name").forGetter(Asker::name)
		).apply(i, Asker::new));
		public static final StreamCodec<ByteBuf, Asker> STREAM_CODEC = StreamCodec.composite(
				UUIDUtil.STREAM_CODEC, Asker::id,
				ByteBufCodecs.VAR_INT, Asker::name,
				Asker::new);
	}

	/**
	 * S-8: a request of another mod's kind.
	 *
	 * @param data  what the kind wants, in the kind's own words (only the kind reads it)
	 * @param title what the request list shows instead of an item name
	 * @param icon  the item drawn in the list
	 */
	public record Custom(String data, Component title, Identifier icon) {
		public static final Codec<Custom> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("data").forGetter(Custom::data),
				ComponentSerialization.CODEC.fieldOf("title").forGetter(Custom::title),
				Identifier.CODEC.fieldOf("icon").forGetter(Custom::icon)
		).apply(i, Custom::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, Custom> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.STRING_UTF8, Custom::data,
				ComponentSerialization.STREAM_CODEC, Custom::title,
				Identifier.STREAM_CODEC, Custom::icon,
				Custom::new);
	}

	/**
	 * J-2: where the goods go and what the crate costs.
	 *
	 * @param destination id of the market the crate must be delivered to
	 * @param deposit     paid when taking the crate, paid back on delivery (the goods' value at the issuing market)
	 */
	public record Transport(long destination, long deposit) {
		public static final Codec<Transport> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("destination").forGetter(Transport::destination),
				Codec.LONG.fieldOf("deposit").forGetter(Transport::deposit)
		).apply(i, Transport::new));
		public static final StreamCodec<ByteBuf, Transport> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, Transport::destination,
				ByteBufCodecs.VAR_LONG, Transport::deposit,
				Transport::new);
	}

	public static final Codec<Request> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("id").forGetter(Request::id),
			Identifier.CODEC.fieldOf("goods").forGetter(Request::goods),
			Codec.INT.fieldOf("quantity").forGetter(Request::quantity),
			Codec.LONG.fieldOf("reward").forGetter(Request::reward),
			Codec.LONG.fieldOf("deadline").forGetter(Request::deadline),
			Codec.INT.fieldOf("difficulty").forGetter(Request::difficulty),
			UUIDUtil.CODEC.listOf().optionalFieldOf("accepted", List.of()).forGetter(Request::accepted),
			Transport.CODEC.optionalFieldOf("transport").forGetter(Request::transport),
			Custom.CODEC.optionalFieldOf("custom").forGetter(Request::custom),
			Identifier.CODEC.optionalFieldOf("event").forGetter(Request::event),
			Asker.CODEC.optionalFieldOf("resident").forGetter(Request::resident),
			Adventure.CODEC.optionalFieldOf("adventure").forGetter(Request::adventure),
			Relief.CODEC.optionalFieldOf("relief").forGetter(Request::relief),
			UUIDUtil.CODEC.optionalFieldOf("order_for").forGetter(Request::orderFor)
	).apply(i, Request::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.ofMember(Request::write, Request::read);

	public Request {
		accepted = List.copyOf(accepted);
	}

	public Request(int id, Identifier goods, int quantity, long reward, long deadline, int difficulty, List<UUID> accepted,
			Optional<Transport> transport, Optional<Custom> custom, Optional<Identifier> event, Optional<Asker> resident,
			Optional<Adventure> adventure, Optional<Relief> relief) {
		this(id, goods, quantity, reward, deadline, difficulty, accepted, transport, custom, event, resident, adventure, relief, Optional.empty());
	}

	/** AF-8: an order to the company of {@code owner}. */
	public static Request order(int id, Identifier goods, int quantity, long reward, long deadline, int difficulty, UUID owner) {
		return new Request(id, goods, quantity, reward, deadline, difficulty, List.of(), Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(owner));
	}

	/** AF-8: an order to a player's company. */
	public boolean isOrder() {
		return orderFor.isPresent();
	}

	/** AF-8: the player may see and deliver it: everything but the orders to other companies. */
	public boolean isFor(UUID player) {
		return orderFor.isEmpty() || orderFor.get().equals(player);
	}

	public Request(int id, Identifier goods, int quantity, long reward, long deadline, int difficulty, List<UUID> accepted,
			Optional<Transport> transport, Optional<Custom> custom, Optional<Identifier> event, Optional<Asker> resident) {
		this(id, goods, quantity, reward, deadline, difficulty, accepted, transport, custom, event, resident, Optional.empty());
	}

	public Request(int id, Identifier goods, int quantity, long reward, long deadline, int difficulty, List<UUID> accepted,
			Optional<Transport> transport, Optional<Custom> custom, Optional<Identifier> event, Optional<Asker> resident,
			Optional<Adventure> adventure) {
		this(id, goods, quantity, reward, deadline, difficulty, accepted, transport, custom, event, resident, adventure, Optional.empty());
	}

	/**
	 * AB-7 (v1.36): a relief request for {@code quantity} units of {@code goods}; {@code reward} is what one unit pays
	 * (before the reputation bonus).
	 */
	public static Request relief(int id, Identifier goods, int quantity, long reward, long deadline) {
		return new Request(id, goods, quantity, reward, deadline, 1, List.of(), Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty(), Optional.empty(), Optional.of(Relief.EMPTY));
	}

	/** AB-7: a relief request. */
	public boolean isRelief() {
		return relief.isPresent();
	}

	/** AB-7: units still wanted (the whole quantity for other requests). */
	public int left() {
		return relief.map(r -> Math.max(0, quantity - r.total())).orElse(quantity);
	}

	/** AB-7: this request with what was delivered so far. */
	public Request withRelief(Relief state) {
		return new Request(id, goods, quantity, reward, deadline, difficulty, accepted, transport, custom, event, resident, adventure, Optional.of(state), orderFor);
	}

	/** AB-2: a bounty or exploration request for the structure {@code structure}. */
	public static Request adventure(int id, Identifier structure, int quantity, long reward, long deadline, int difficulty, Adventure adventure) {
		return new Request(id, structure, quantity, reward, deadline, difficulty, List.of(), Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty(), Optional.of(adventure));
	}

	/** AB-2: a bounty or exploration request. */
	public boolean isAdventure() {
		return adventure.isPresent();
	}

	/** AB-2: this request with another adventure state (kills, players who did it). */
	public Request withAdventure(Adventure state) {
		return new Request(id, goods, quantity, reward, deadline, difficulty, accepted, transport, custom, event, resident, Optional.of(state), relief, orderFor);
	}

	public Request(int id, Identifier goods, int quantity, long reward, long deadline, int difficulty) {
		this(id, goods, quantity, reward, deadline, difficulty, List.of(), Optional.empty(), Optional.empty(), Optional.empty());
	}

	public Request(int id, Identifier goods, int quantity, long reward, long deadline, int difficulty, List<UUID> accepted,
			Optional<Transport> transport, Optional<Custom> custom, Optional<Identifier> event) {
		this(id, goods, quantity, reward, deadline, difficulty, accepted, transport, custom, event, Optional.empty());
	}

	public Request(int id, Identifier goods, int quantity, long reward, long deadline, int difficulty, List<UUID> accepted,
			Optional<Transport> transport, Optional<Custom> custom) {
		this(id, goods, quantity, reward, deadline, difficulty, accepted, transport, custom, Optional.empty());
	}

	public Request(int id, Identifier goods, int quantity, long reward, long deadline, int difficulty, List<UUID> accepted,
			Optional<Transport> transport) {
		this(id, goods, quantity, reward, deadline, difficulty, accepted, transport, Optional.empty(), Optional.empty());
	}

	/** S-8: a request of another mod's kind {@code kind}. */
	public static Request custom(int id, Identifier kind, Custom custom, int quantity, long reward, long deadline, int difficulty) {
		return new Request(id, kind, quantity, reward, deadline, difficulty, List.of(), Optional.empty(), Optional.of(custom), Optional.empty());
	}

	/** S-8: a request of another mod's kind. */
	public boolean isCustom() {
		return custom.isPresent();
	}

	public boolean isTransport() {
		return transport.isPresent();
	}

	/** AB-17 (v1.58): an escort of a wandering trader. */
	public boolean isEscort() {
		return adventure.map(a -> a.kind() == Adventure.Kind.ESCORT).orElse(false);
	}

	/** AB-17: an escort somebody already accepted (then nobody else can). */
	public boolean escortTaken() {
		return isEscort() && !accepted.isEmpty();
	}

	/** J-2: a transport request whose crate somebody already took. */
	public boolean taken() {
		return isTransport() && !accepted.isEmpty();
	}

	/** This request with {@code player} added to the accepted players. */
	public Request accept(UUID player) {
		if (accepted.contains(player)) return this;
		List<UUID> players = new ArrayList<>(accepted);
		players.add(player);
		return new Request(id, goods, quantity, reward, deadline, difficulty, players, transport, custom, event, resident, adventure, relief, orderFor);
	}

	/** The same request with another reward (the reward a player sees with their reputation bonus). */
	public Request withReward(long newReward) {
		return new Request(id, goods, quantity, newReward, deadline, difficulty, accepted, transport, custom, event, resident, adventure, relief, orderFor);
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(id);
		Identifier.STREAM_CODEC.encode(buf, goods);
		buf.writeVarInt(quantity);
		buf.writeVarLong(reward);
		buf.writeVarLong(deadline);
		buf.writeVarInt(difficulty);
		UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, accepted);
		ByteBufCodecs.optional(Transport.STREAM_CODEC).encode(buf, transport);
		ByteBufCodecs.optional(Custom.STREAM_CODEC).encode(buf, custom);
		ByteBufCodecs.optional(Identifier.STREAM_CODEC).encode(buf, event);
		ByteBufCodecs.optional(Asker.STREAM_CODEC).encode(buf, resident);
		ByteBufCodecs.optional(Adventure.STREAM_CODEC).encode(buf, adventure);
		ByteBufCodecs.optional(Relief.STREAM_CODEC).encode(buf, relief);
		ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).encode(buf, orderFor);
	}

	private static Request read(RegistryFriendlyByteBuf buf) {
		return new Request(buf.readVarInt(), Identifier.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarLong(), buf.readVarLong(),
				buf.readVarInt(), UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf),
				ByteBufCodecs.optional(Transport.STREAM_CODEC).decode(buf), ByteBufCodecs.optional(Custom.STREAM_CODEC).decode(buf),
				ByteBufCodecs.optional(Identifier.STREAM_CODEC).decode(buf), ByteBufCodecs.optional(Asker.STREAM_CODEC).decode(buf),
				ByteBufCodecs.optional(Adventure.STREAM_CODEC).decode(buf), ByteBufCodecs.optional(Relief.STREAM_CODEC).decode(buf),
				ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).decode(buf));
	}
}
