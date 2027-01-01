package com.akf.tradeexpansion.railway;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.RailPlanner;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * C-9 (v2.27): the rail stakes that stand in the world, in the order they were placed, and the railways being laid
 * ({@code ak_trade_expansion:rail_works}). A player has at most one railway under construction.
 */
public final class RailWorks extends SavedData {
	/** A stake {@code owner} placed: a railway of this player goes through it. */
	public record Stake(ResourceKey<Level> dimension, BlockPos pos, UUID owner) {
		static final Codec<Stake> CODEC = RecordCodecBuilder.create(i -> i.group(
				Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Stake::dimension),
				BlockPos.CODEC.fieldOf("pos").forGetter(Stake::pos),
				UUIDUtil.CODEC.fieldOf("owner").forGetter(Stake::owner)
		).apply(i, Stake::new));
	}

	/** What the work is doing. Sent to the client by its ordinal. */
	public enum State {
		WORKING,
		/** Only told to the client: {@link #WORKING}, and the way is not known yet. */
		SEARCHING,
		/** The container beside the station has no rails. */
		NO_RAILS,
		/** No powered rails or redstone torches, although the work began with some. */
		NO_BOOSTERS,
		/** Nothing to build the bridge on, although the work began with some. */
		NO_BLOCKS,
		/** No container beside the station (or no station). */
		NO_CHEST,
		/** No way over the terrain: waits for the player to go on. */
		BLOCKED,
		/** The station it goes to is gone: waits for the player. */
		NO_TARGET,
		/** Gave up looking for a way (too many places to look at): waits for the player to place stakes and go on. */
		TOO_FAR;

		static final Codec<State> CODEC = Codec.STRING.xmap(
				s -> Arrays.stream(values()).filter(v -> v.name().equalsIgnoreCase(s)).findFirst().orElse(BLOCKED),
				s -> s.name().toLowerCase(java.util.Locale.ROOT));

		/** No way was found: waits for the player to change something and press "go on". */
		public boolean stuck() {
			return this == BLOCKED || this == TOO_FAR;
		}

		/** Goes on by itself once the material is there. */
		public boolean material() {
			return this == NO_RAILS || this == NO_BOOSTERS || this == NO_BLOCKS || this == NO_CHEST;
		}
	}

	private static final Codec<RailPlanner.Cell> CELL = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("pos").forGetter(c -> new BlockPos(c.x(), c.y(), c.z())),
			Codec.INT.optionalFieldOf("dir", -1).forGetter(RailPlanner.Cell::dir),
			Codec.INT.optionalFieldOf("dy", 0).forGetter(RailPlanner.Cell::dy)
	).apply(i, (pos, dir, dy) -> new RailPlanner.Cell(pos.getX(), pos.getY(), pos.getZ(), dir, dy)));

	/** A railway being laid from {@link #station} to {@link #target}. */
	public static final class Work {
		public final UUID owner;
		public final String ownerName;
		public final ResourceKey<Level> dimension;
		public final long toMarket;
		public final BlockPos station;
		public final BlockPos target;
		/** Stakes still ahead, in order. */
		public final List<BlockPos> stakes;
		/** The next rail to lay (it is laid when the one after it is known); null before the first plan. */
		RailPlanner.Cell head;
		public int laid;
		/** About how many rails the whole way takes. */
		public int estimate;
		/** Rails since the last powered one. */
		int sinceBooster;
		/** Lay powered rails (the container had some at the start). */
		public boolean boosters;
		/** Build bridges (the container had blocks for them at the start). */
		public boolean bridges;
		/** What may be cleared out of the way. */
		public RailClearing.Allowed allowed;
		State state;
		/** {@link State#stuck}: the place nearest to the goal that can be reached; the obstacle is there. */
		BlockPos stuck;

		// not saved: found again after a restart
		RailTerrain terrain;
		RailPlanner planner;
		/** The way found so far while looking for it: over how many of the stakes ahead. */
		int legs;
		final java.util.ArrayDeque<RailPlanner.Cell> found = new java.util.ArrayDeque<>();
		/** The whole way ahead of {@link #head}, once it is known. */
		final java.util.ArrayDeque<RailPlanner.Cell> queue = new java.util.ArrayDeque<>();
		boolean known;

		Work(UUID owner, String ownerName, ResourceKey<Level> dimension, long toMarket, BlockPos station, BlockPos target, List<BlockPos> stakes,
				Optional<RailPlanner.Cell> head, int laid, int estimate, int sinceBooster, boolean boosters, boolean bridges, State state, Optional<BlockPos> stuck,
				RailClearing.Allowed allowed) {
			this.owner = owner;
			this.ownerName = ownerName;
			this.dimension = dimension;
			this.toMarket = toMarket;
			this.station = station.immutable();
			this.target = target.immutable();
			this.stakes = new ArrayList<>(stakes);
			this.head = head.orElse(null);
			this.laid = laid;
			this.estimate = estimate;
			this.sinceBooster = sinceBooster;
			this.boosters = boosters;
			this.bridges = bridges;
			this.state = state;
			this.stuck = stuck.orElse(null);
			this.allowed = allowed;
		}

		static final Codec<Work> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("owner").forGetter(w -> w.owner),
				Codec.STRING.optionalFieldOf("owner_name", "").forGetter(w -> w.ownerName),
				Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(w -> w.dimension),
				Codec.LONG.fieldOf("to_market").forGetter(w -> w.toMarket),
				BlockPos.CODEC.fieldOf("station").forGetter(w -> w.station),
				BlockPos.CODEC.fieldOf("target").forGetter(w -> w.target),
				BlockPos.CODEC.listOf().optionalFieldOf("stakes", List.of()).forGetter(w -> List.copyOf(w.stakes)),
				CELL.optionalFieldOf("head").forGetter(w -> Optional.ofNullable(w.head)),
				Codec.INT.optionalFieldOf("laid", 0).forGetter(w -> w.laid),
				Codec.INT.optionalFieldOf("estimate", 0).forGetter(w -> w.estimate),
				Codec.INT.optionalFieldOf("since_booster", 0).forGetter(w -> w.sinceBooster),
				Codec.BOOL.optionalFieldOf("boosters", false).forGetter(w -> w.boosters),
				Codec.BOOL.optionalFieldOf("bridges", false).forGetter(w -> w.bridges),
				State.CODEC.optionalFieldOf("state", State.WORKING).forGetter(w -> w.state),
				BlockPos.CODEC.optionalFieldOf("stuck").forGetter(w -> Optional.ofNullable(w.stuck)),
				RailClearing.Allowed.CODEC.optionalFieldOf("clearing", RailClearing.Allowed.NONE).forGetter(w -> w.allowed)
		).apply(i, Work::new));

		public State state() {
			return state;
		}

		/** Where the work is now. */
		public BlockPos at() {
			return head == null ? station : new BlockPos(head.x(), head.y(), head.z());
		}

		/** What to tell the player: the obstacle, or where the work is. */
		public BlockPos place() {
			return state.stuck() && stuck != null ? stuck : at();
		}

		/** Forgets the way found so far (the world or the stakes changed). */
		void replan() {
			planner = null;
			terrain = null;
			legs = 0;
			found.clear();
			queue.clear();
			known = false;
		}
	}

	public static final Codec<RailWorks> CODEC = RecordCodecBuilder.create(i -> i.group(
			Stake.CODEC.listOf().optionalFieldOf("stakes", List.of()).forGetter(d -> List.copyOf(d.stakes)),
			Work.CODEC.listOf().optionalFieldOf("works", List.of()).forGetter(d -> List.copyOf(d.works))
	).apply(i, RailWorks::new));

	public static final SavedDataType<RailWorks> TYPE = new SavedDataType<>(TradeExpansion.id("rail_works"), RailWorks::new, CODEC, null);

	private final List<Stake> stakes = new ArrayList<>();
	private final List<Work> works = new ArrayList<>();

	private RailWorks() {
	}

	private RailWorks(List<Stake> stakes, List<Work> works) {
		this.stakes.addAll(stakes);
		this.works.addAll(works);
	}

	public static RailWorks get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	public List<Work> works() {
		return works;
	}

	/** The railway {@code player} is laying, or null. */
	public Work work(UUID player) {
		for (Work w : works) if (w.owner.equals(player)) return w;
		return null;
	}

	/** The stakes of {@code player} that stand in {@code dimension}, the oldest first. */
	public List<BlockPos> stakes(ResourceKey<Level> dimension, UUID player) {
		return stakes.stream().filter(s -> s.dimension() == dimension && s.owner().equals(player)).map(Stake::pos).toList();
	}

	public void addStake(ResourceKey<Level> dimension, BlockPos pos, UUID owner) {
		stakes.removeIf(s -> s.dimension() == dimension && s.pos().equals(pos));
		stakes.add(new Stake(dimension, pos.immutable(), owner));
		setDirty();
	}

	/** The stake at {@code pos} is gone: the works do not go there any more. */
	public void removeStake(ResourceKey<Level> dimension, BlockPos pos) {
		if (!stakes.removeIf(s -> s.dimension() == dimension && s.pos().equals(pos))) return;
		for (Work w : works) {
			if (w.dimension == dimension && w.stakes.remove(pos)) w.replan();
		}
		setDirty();
	}
}
