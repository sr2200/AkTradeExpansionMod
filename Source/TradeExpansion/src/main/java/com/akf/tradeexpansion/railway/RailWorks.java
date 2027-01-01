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
	/** Railways of a player that can be taken up again: the latest ones. */
	private static final int MAX_LINES = 50;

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
		/** No torches, although the player wants light along the line: only where one would be placed now. */
		NO_TORCHES,
		/** No container beside the station (or no station). */
		NO_CHEST,
		/** No way over the terrain: waits for the player to go on. */
		BLOCKED,
		/** The station it goes to is gone: waits for the player. */
		NO_TARGET,
		/** Gave up looking for a way (too many places to look at): waits for the player to place stakes and go on. */
		TOO_FAR,
		/** The way is known: waits for the player to look at what it takes and say "lay it". */
		READY,
		/** Only told to the client: a railway is being taken up ({@link RailRemover}). */
		REMOVING;

		static final Codec<State> CODEC = Codec.STRING.xmap(
				s -> Arrays.stream(values()).filter(v -> v.name().equalsIgnoreCase(s)).findFirst().orElse(BLOCKED),
				s -> s.name().toLowerCase(java.util.Locale.ROOT));

		/** No way was found: waits for the player to change something and press "go on". */
		public boolean stuck() {
			return this == BLOCKED || this == TOO_FAR;
		}

		/** Goes on by itself once the material is there. */
		public boolean material() {
			return this == NO_RAILS || this == NO_BOOSTERS || this == NO_BLOCKS || this == NO_TORCHES || this == NO_CHEST;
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
		/** The rails come out of the container beside it. It may be moved: {@link #moveTo}. */
		public BlockPos station;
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
		/** What the player allows. */
		public RailOptions options;
		/** The player said "lay it" to the way found. */
		public boolean approved;
		/** The {@link RailLine} of what is laid, 0 before the first rail. */
		int line;
		int sinceLight;
		int sincePillar;
		/** Blocks dug away so far. */
		public int dug;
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
		public RailNeeds needs = RailNeeds.NONE;
		/** {@link State#NO_BLOCKS}: how many it takes to go on. */
		int blocksMissing = 1;
		/** Rails since the last slope. */
		int sinceSlope;

		Work(UUID owner, String ownerName, ResourceKey<Level> dimension, long toMarket, BlockPos station, BlockPos target, List<BlockPos> stakes,
				Optional<RailPlanner.Cell> head, int laid, int estimate, int sinceBooster, boolean boosters, boolean bridges, State state, Optional<BlockPos> stuck,
				More more) {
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
			options = more.options;
			approved = more.approved;
			line = more.line;
			sinceLight = more.sinceLight;
			sincePillar = more.sincePillar;
			dug = more.dug;
		}

		/** Since v2.34; in the same object as the rest (a codec takes 16 fields at most). Works from before were being laid. */
		record More(RailOptions options, boolean approved, int line, int sinceLight, int sincePillar, int dug) {
			static final com.mojang.serialization.MapCodec<More> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
					RailOptions.CODEC.optionalFieldOf("options", RailOptions.NONE).forGetter(More::options),
					Codec.BOOL.optionalFieldOf("approved", true).forGetter(More::approved),
					Codec.INT.optionalFieldOf("line", 0).forGetter(More::line),
					Codec.INT.optionalFieldOf("since_light", 0).forGetter(More::sinceLight),
					Codec.INT.optionalFieldOf("since_pillar", 0).forGetter(More::sincePillar),
					Codec.INT.optionalFieldOf("dug", 0).forGetter(More::dug)
			).apply(i, More::new));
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
				More.CODEC.forGetter(w -> new More(w.options, w.approved, w.line, w.sinceLight, w.sincePillar, w.dug))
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
			return state == State.NO_CHEST ? station : state.stuck() && stuck != null ? stuck : at();
		}

		/** The station was built anew elsewhere: the container is there now, and so is the start when nothing is laid yet. */
		void moveTo(BlockPos to) {
			station = to.immutable();
			if (laid > 0) return;
			head = null;
			replan();
			if (!state.material()) return;
			state = State.WORKING;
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
			Work.CODEC.listOf().optionalFieldOf("works", List.of()).forGetter(d -> List.copyOf(d.works)),
			RailLine.CODEC.listOf().optionalFieldOf("lines", List.of()).forGetter(d -> List.copyOf(d.lines))
	).apply(i, RailWorks::new));

	public static final SavedDataType<RailWorks> TYPE = new SavedDataType<>(TradeExpansion.id("rail_works"), RailWorks::new, CODEC, null);

	private final List<Stake> stakes = new ArrayList<>();
	private final List<Work> works = new ArrayList<>();
	private final List<RailLine> lines = new ArrayList<>();

	private RailWorks() {
	}

	private RailWorks(List<Stake> stakes, List<Work> works, List<RailLine> lines) {
		this.stakes.addAll(stakes);
		this.works.addAll(works);
		this.lines.addAll(lines);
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

	/** What was laid, the oldest first. */
	public List<RailLine> lines() {
		return lines;
	}

	/** The railway {@code player} has taken up, or null. */
	public RailLine removing(UUID player) {
		for (RailLine l : lines) if (l.removing && l.owner.equals(player)) return l;
		return null;
	}

	/** Where the parts {@code work} lays are noted down. */
	RailLine line(Work work) {
		for (RailLine l : lines) if (l.id == work.line) return l;
		RailLine line = new RailLine(lines.stream().mapToInt(l -> l.id).max().orElse(0) + 1, work.owner, work.dimension, work.toMarket, work.station, work.target);
		work.line = line.id;
		lines.add(line);
		List<RailLine> own = lines.stream().filter(l -> l.owner.equals(work.owner)).toList();
		if (own.size() > MAX_LINES) lines.remove(own.getFirst());
		return line;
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
