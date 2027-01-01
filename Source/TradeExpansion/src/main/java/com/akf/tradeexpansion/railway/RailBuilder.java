package com.akf.tradeexpansion.railway;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.RailMath;
import com.akf.tradeexpansion.core.RailPlanner;
import com.akf.tradeexpansion.core.RailPlanner.Cell;
import com.akf.tradeexpansion.core.RailPlanner.Shape;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.RailWorkC2S;
import com.akf.tradeexpansion.network.RailWorkS2C;
import com.akf.tradeexpansion.railway.RailWorks.State;
import com.akf.tradeexpansion.railway.RailWorks.Work;
import com.akf.tradeexpansion.registry.ModBlocks;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * C-9 (v2.27): lays a railway from a station block to the station block of another market, with the rails (and powered
 * rails and redstone torches) in the container beside the station. It goes over the player's stakes ({@link RailWorks})
 * and follows the ground ({@link RailTerrain}, {@link RailPlanner}), over bridges where there are blocks for them. The whole
 * way is found first, loading the chunks it looks at, so that no rail is wasted when there is none. Without material the
 * work waits. It rests while the player is away.
 * The trade route itself still comes from running a cart (C-6).
 */
public final class RailBuilder {
	/** How far from the station block the player may be when using its screen (blocks). */
	private static final double REACH = 8.0;
	/** Chunks loaded around the end of the line while rails are laid. */
	private static final int RADIUS = 2;
	/** Looking for the way: how long in a tick. */
	private static final long LOOK_NANOS = 3_000_000L;
	/**
	 * Between two stakes: a careful look first; where hills and forests have too many ways around (over about 1,000
	 * blocks), a second one that goes straighter to the goal.
	 */
	private static final List<RailPlanner.Search> SEARCHES = List.of(new RailPlanner.Search(2, 300_000), new RailPlanner.Search(4, 1_000_000));
	/** Rails beside the station start and end at most this far from it: carts are seen there ({@code RailService}). */
	private static final int BESIDE = 2;
	private static final int CHECK_MATERIAL = 40;
	private static final int DESTINATIONS = 40;
	/** The shape of a rail is given, not guessed from its neighbours. */
	private static final int LAY = Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_ON_PLACE;

	private static TicketType ticket;

	/** The station block whose screen a player opened (not saved). */
	private record Session(ResourceKey<Level> dimension, BlockPos pos) {
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();

	private RailBuilder() {
	}

	public static void init() {
		// loads chunks without running them; gone 10 seconds after the work stops asking for it
		ticket = Registry.register(BuiltInRegistries.TICKET_TYPE, TradeExpansion.id("rail_work"), new TicketType(200L, TicketType.FLAG_LOADING));
		ServerTickEvents.END_SERVER_TICK.register(RailBuilder::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SESSIONS.remove(handler.getPlayer().getUUID()));
	}

	public static boolean enabled() {
		TradeExpansionConfig.Route c = TradeExpansionConfig.get().route;
		return c.enabled && c.railBuilder;
	}

	// ---- the screen

	/** The player used the station block at {@code pos}: the screen, when opened, is about this station. */
	public static void at(ServerPlayer player, ServerLevel level, BlockPos pos) {
		SESSIONS.put(player.getUUID(), new Session(level.dimension(), pos.immutable()));
	}

	/** Opens the screen (from the station block when the coach is off). */
	public static void open(ServerPlayer player) {
		handle(player, new RailWorkC2S(RailWorkC2S.Action.OPEN, 0, RailClearing.Allowed.NONE));
	}

	public static void handle(ServerPlayer player, RailWorkC2S request) {
		Session session = SESSIONS.get(player.getUUID());
		ServerLevel level = player.level();
		if (!enabled() || session == null || session.dimension() != level.dimension()) return;
		BlockPos station = session.pos();
		if (player.position().distanceToSqr(Vec3.atCenterOf(station)) > REACH * REACH || !level.getBlockState(station).is(ModBlocks.STATION)) return;
		RailWorks data = RailWorks.get(level.getServer());
		Work work = data.work(player.getUUID());
		Component notice = Component.empty();
		switch (request.action()) {
			case OPEN, REFRESH -> { }
			case START -> notice = work != null ? Component.empty() : start(player, level, station, request.destination(), request.allowed());
			case RESUME -> {
				if (work != null) {
					work.allowed = request.allowed();
					resume(data, work, container(level, work.station, true));
				}
			}
			case STOP -> {
				if (work != null) {
					data.works().remove(work);
					data.setDirty();
					TradeExpansionConfig.logPlay("RAILWORK {} STOP laid={}", work.ownerName, work.laid);
					notice = text("stopped", work.laid);
				}
			}
		}
		send(player, level, station, request.action() == RailWorkC2S.Action.OPEN, notice);
	}

	private static net.minecraft.network.chat.MutableComponent text(String key, Object... args) {
		return Component.translatable("message.ak_trade_expansion.railwork." + key, args);
	}

	private static void send(ServerPlayer player, ServerLevel level, BlockPos station, boolean open, Component notice) {
		RailWorks data = RailWorks.get(level.getServer());
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Market here = registry.nearestWithin(level.dimension(), station, TradeExpansionConfig.get().distance.mergeRadius);
		List<BlockPos> stakes = data.stakes(level.dimension(), player.getUUID());
		Work work = data.work(player.getUUID());
		List<RailWorkS2C.Destination> list = new ArrayList<>();
		if (work == null && here != null) {
			for (Market m : destinations(registry, here, station)) {
				BlockPos target = target(m, stakes.isEmpty() ? station : stakes.getLast());
				int length = RailMath.length(plan(stakes, station, target), xz(station), xz(target));
				list.add(new RailWorkS2C.Destination(m.id(), MarketNames.name(m), target.getX() - station.getX(), target.getZ() - station.getZ(),
						(int) Math.round(Math.sqrt(station.distSqr(target))), RailMath.railsNeeded(length), RailMath.boostersNeeded(length)));
			}
		}
		Container chest = container(level, work == null ? station : work.station, work != null);
		RailWorkS2C.Progress progress = null;
		if (work != null) {
			Market to = registry.get(work.toMarket);
			progress = new RailWorkS2C.Progress(to == null ? Component.literal("?") : MarketNames.name(to),
					work.state == State.WORKING && !work.known ? State.SEARCHING : work.state, work.laid, Math.max(work.laid + 1, work.estimate),
					work.place(), work.allowed);
		}
		ServerPlayNetworking.send(player, new RailWorkS2C(open, here == null ? Component.literal("?") : MarketNames.name(here), list,
				chest == null ? -1 : chest.countItem(Items.RAIL), chest == null ? 0 : chest.countItem(Items.POWERED_RAIL),
				chest == null ? 0 : chest.countItem(Items.REDSTONE_TORCH), chest == null ? 0 : blocks(chest), stakes.size(), java.util.Optional.ofNullable(progress), notice));
	}

	/** Markets of the dimension with a station block within {@code route.railBuildMaxDistance}, the nearest first. */
	private static List<Market> destinations(MarketRegistry registry, Market here, BlockPos station) {
		double max = TradeExpansionConfig.get().route.railBuildMaxDistance;
		return registry.inDimension(here.dimension()).stream().filter(m -> m.id() != here.id() && !m.stationBlocks().isEmpty())
				.filter(m -> target(m, station).distSqr(station) <= max * max)
				.sorted(Comparator.comparingDouble(m -> target(m, station).distSqr(station))).limit(DESTINATIONS).toList();
	}

	/** The station block of {@code market} nearest to {@code from}. */
	private static BlockPos target(Market market, BlockPos from) {
		return Collections.min(market.stationBlocks(), Comparator.comparingDouble(p -> p.distSqr(from)));
	}

	private static int[] xz(BlockPos p) {
		return new int[] {p.getX(), p.getZ()};
	}

	private static List<int[]> plan(List<BlockPos> stakes, BlockPos from, BlockPos to) {
		return inOrder(stakes, from, to).stream().map(RailBuilder::xz).toList();
	}

	/** The stakes in the order they were placed, or the other way round when that is shorter (placed from the other end). */
	private static List<BlockPos> inOrder(List<BlockPos> stakes, BlockPos from, BlockPos to) {
		List<BlockPos> back = new ArrayList<>(stakes);
		Collections.reverse(back);
		return RailMath.length(back.stream().map(RailBuilder::xz).toList(), xz(from), xz(to))
				< RailMath.length(stakes.stream().map(RailBuilder::xz).toList(), xz(from), xz(to)) ? back : stakes;
	}

	private static Component start(ServerPlayer player, ServerLevel level, BlockPos station, long destination, RailClearing.Allowed allowed) {
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Market here = registry.nearestWithin(level.dimension(), station, TradeExpansionConfig.get().distance.mergeRadius);
		Market to = here == null ? null : destinations(registry, here, station).stream().filter(m -> m.id() == destination).findFirst().orElse(null);
		if (to == null) return text("no_target");
		Container chest = container(level, station, false);
		if (chest == null) return text("no_chest");
		if (chest.countItem(Items.RAIL) == 0) return text("no_rails");
		List<BlockPos> stakes = RailWorks.get(level.getServer()).stakes(level.dimension(), player.getUUID());
		boolean boosters = begin(player, level, station, target(to, stakes.isEmpty() ? station : stakes.getLast()), to.id(), chest, allowed).boosters;
		return boosters ? text("started") : text("started_plain");
	}

	/** Starts the work from {@code station} to {@code target} over the player's stakes (the tests call it too). */
	public static Work begin(ServerPlayer player, ServerLevel level, BlockPos station, BlockPos target, long toMarket, Container chest,
			RailClearing.Allowed allowed) {
		RailWorks data = RailWorks.get(level.getServer());
		List<BlockPos> stakes = inOrder(data.stakes(level.dimension(), player.getUUID()), station, target);
		int length = RailMath.length(stakes.stream().map(RailBuilder::xz).toList(), xz(station), xz(target));
		Work work = new Work(player.getUUID(), player.getPlainTextName(), level.dimension(), toMarket, station, target, stakes, java.util.Optional.empty(), 0,
				RailMath.railsNeeded(length), RailMath.BOOST_FLAT, boosters(chest), blocks(chest) > 0, State.WORKING,
				java.util.Optional.empty(), allowed);
		data.works().add(work);
		data.setDirty();
		TradeExpansionConfig.logPlay("RAILWORK {} START -> market#{} length={} stakes={} boosters={} bridges={} trees={} torches={}", work.ownerName, toMarket, length,
				stakes.size(), work.boosters, work.bridges, allowed.trees(), allowed.torches());
		return work;
	}

	/** "Go on": looks for a way again, over the stakes placed since too. */
	private static void resume(RailWorks data, Work work, Container chest) {
		if (chest != null) { // what was put in since counts
			work.boosters = boosters(chest);
			work.bridges = blocks(chest) > 0;
		}
		List<int[]> route = new ArrayList<>(work.stakes.stream().map(RailBuilder::xz).toList());
		for (BlockPos stake : data.stakes(work.dimension, work.owner)) {
			if (work.stakes.contains(stake)) continue;
			work.stakes.add(RailMath.insertStake(route, xz(stake), xz(work.at()), xz(work.target)), stake);
		}
		work.replan();
		work.estimate = Math.max(work.estimate, work.laid + RailMath.railsNeeded(RailMath.length(route, xz(work.at()), xz(work.target))));
		work.state = State.WORKING;
		data.setDirty();
	}

	// ---- the work

	private static void tick(MinecraftServer server) {
		if (!enabled()) return;
		RailWorks data = RailWorks.get(server);
		if (data.works().isEmpty()) return;
		for (Work work : List.copyOf(data.works())) {
			ServerPlayer owner = server.getPlayerList().getPlayer(work.owner);
			ServerLevel level = server.getLevel(work.dimension);
			if (owner != null && level != null && !work.state.stuck() && work.state != State.NO_TARGET) step(data, work, level, owner, server.getTickCount());
		}
	}

	private static void step(RailWorks data, Work work, ServerLevel level, ServerPlayer owner, int tick) {
		if (tick % CHECK_MATERIAL == 0) {
			level.getChunkSource().addTicketWithRadius(ticket, ChunkPos.containing(work.station), 1);
			if (work.known && !work.state.material()) level.getChunkSource().addTicketWithRadius(ticket, ChunkPos.containing(work.at()), RADIUS);
		}
		if (work.state.material()) {
			if (tick % CHECK_MATERIAL != 0 || !loaded(level, ChunkPos.containing(work.station), 1)) return;
			if (missing(level, work) == null) {
				work.state = State.WORKING;
				data.setDirty();
			}
			return;
		}
		if (!work.known) {
			look(data, work, level, owner);
			return;
		}
		int speed = Math.max(1, TradeExpansionConfig.get().route.railBuildSpeed);
		if (tick % Math.max(1, 20 / speed) == 0) lay(data, work, level, owner);
	}

	private static boolean loaded(ServerLevel level, ChunkPos center, int radius) {
		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) if (level.getChunkSource().getChunkNow(center.x() + x, center.z() + z) == null) return false;
		}
		return true;
	}

	/** Looks for the way over all the stakes to the station, a slice each tick; nothing is laid before it is known. */
	private static void look(RailWorks data, Work work, ServerLevel level, ServerPlayer owner) {
		if (work.planner == null) {
			BlockPos at = work.at();
			if (work.terrain == null) work.terrain = new RailTerrain(level, owner, work, ticket);
			RailTerrain terrain = work.terrain;
			List<Cell> starts = new ArrayList<>();
			if (!work.found.isEmpty()) {
				starts.add(work.found.getLast());
			} else if (!terrain.ready(at.getX() - BESIDE, at.getZ() - BESIDE) || !terrain.ready(at.getX() + BESIDE, at.getZ() + BESIDE)) {
				return;
			} else if (work.head != null) {
				starts.add(work.head);
			} else {
				RailPlanner.Goal beside = new RailPlanner.Goal(at.getX(), at.getY(), at.getZ(), BESIDE);
				for (BlockPos p : BlockPos.betweenClosed(at.offset(-BESIDE, -1, -BESIDE), at.offset(BESIDE, 1, BESIDE))) {
					if (beside.reached(p.getX(), p.getY(), p.getZ()) && terrain.cost(p.getX(), p.getY(), p.getZ()) >= 0) {
						starts.add(Cell.start(p.getX(), p.getY(), p.getZ()));
					}
				}
			}
			boolean last = work.legs == work.stakes.size();
			BlockPos to = last ? work.target : work.stakes.get(work.legs);
			work.planner = new RailPlanner(terrain, starts, new RailPlanner.Goal(to.getX(), to.getY(), to.getZ(), last ? BESIDE : 0), SEARCHES);
		}
		long until = System.nanoTime() + LOOK_NANOS;
		RailPlanner planner = work.planner;
		while (!planner.run(100)) {
			if (planner.waiting() || System.nanoTime() > until) return;
		}
		work.planner = null;
		if (planner.end() != RailPlanner.End.GOAL) {
			boolean limit = planner.end() == RailPlanner.End.LIMIT;
			Cell near = planner.nearest();
			TradeExpansionConfig.logPlay("RAILWORK {} {} after {} places", work.ownerName, limit ? "gave up" : "no way", planner.expanded());
			stop(data, work, owner, limit ? State.TOO_FAR : State.BLOCKED, near == null ? null : new BlockPos(near.x(), near.y(), near.z()));
			return;
		}
		List<Cell> path = planner.path();
		for (Cell c : path.subList(work.found.isEmpty() ? 0 : 1, path.size())) {
			work.found.add(c);
			work.terrain.take(c);
		}
		if (work.legs++ < work.stakes.size()) return;

		// the whole way is known
		work.head = work.found.removeFirst();
		work.queue.addAll(work.found);
		work.found.clear();
		work.known = true;
		work.estimate = work.laid + work.queue.size() + 1;
		int bridge = work.terrain.bridged(work.head) ? 1 : 0;
		for (Cell c : work.queue) if (work.terrain.bridged(c)) bridge++;
		work.terrain = null;
		data.setDirty();
		owner.sendSystemMessage(text(bridge > 0 ? "planned_bridge" : "planned", work.queue.size() + 1, bridge).withStyle(ChatFormatting.GRAY));
		TradeExpansionConfig.logPlay("RAILWORK {} WAY rails={} bridge={}", work.ownerName, work.queue.size() + 1, bridge);
	}

	/** Lays the rail at the head of the line: the one after it is known, so its shape is too. */
	private static void lay(RailWorks data, Work work, ServerLevel level, ServerPlayer owner) {
		if (!loaded(level, ChunkPos.containing(work.at()), 1) || !loaded(level, ChunkPos.containing(work.station), 0)) return;
		Cell next = work.queue.peekFirst();
		if (next == null && !level.getBlockState(work.target).is(ModBlocks.STATION)) {
			stop(data, work, owner, State.NO_TARGET, null);
			return;
		}
		BlockPos at = work.at();
		if (!work.stakes.isEmpty() && work.stakes.getFirst().equals(at)) takeStake(data, work, level, at);
		if (!place(data, work, level, owner, next)) return;
		data.setDirty();
		if (next != null) {
			work.head = next;
			work.queue.removeFirst();
			return;
		}
		data.works().remove(work);
		Market to = MarketRegistry.get(level.getServer()).get(work.toMarket);
		owner.sendSystemMessage(text("done", to == null ? "?" : MarketNames.name(to), work.laid).withStyle(ChatFormatting.GREEN));
		TradeExpansionConfig.logPlay("RAILWORK {} DONE market#{} laid={}", work.ownerName, work.toMarket, work.laid);
	}

	/** The line has come to the stake: it goes back into the container (or drops where it stood). */
	private static void takeStake(RailWorks data, Work work, ServerLevel level, BlockPos stake) {
		boolean stood = level.getBlockState(stake).is(ModBlocks.RAIL_STAKE);
		work.stakes.remove(stake); // first: the way ahead stays as it is
		data.removeStake(work.dimension, stake);
		if (!stood) return;
		level.setBlock(stake, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		ItemStack left = new ItemStack(ModBlocks.RAIL_STAKE);
		Container chest = container(level, work.station, true);
		if (chest != null) left = HopperBlockEntity.addItem(null, chest, left, null);
		if (!left.isEmpty()) Block.popResource(level, stake, left);
	}

	/** The work waits ({@code state}); without material the way stays known. */
	private static void stop(RailWorks data, Work work, ServerPlayer owner, State state, BlockPos stuck) {
		if (!state.material()) work.replan();
		work.state = state;
		work.stuck = stuck;
		data.setDirty();
		BlockPos at = work.place();
		String where = at.getX() + ", " + at.getY() + ", " + at.getZ();
		net.minecraft.network.chat.MutableComponent text = switch (state) {
			case BLOCKED -> text(work.bridges ? "blocked" : "blocked_no_blocks", where);
			case TOO_FAR -> text(work.bridges ? "too_far" : "too_far_no_blocks", where);
			case NO_BLOCKS -> text("wait_blocks", work.laid);
			case NO_TARGET -> text("target_gone");
			case NO_BOOSTERS -> text("wait_boosters", work.laid);
			case NO_CHEST -> text("wait_chest");
			default -> text("wait_rails", work.laid);
		};
		owner.sendSystemMessage(text.withStyle(ChatFormatting.YELLOW));
		TradeExpansionConfig.logPlay("RAILWORK {} {} at {} laid={}", work.ownerName, state, where, work.laid);
	}

	/** What the next rail lacks, or null. */
	private static State missing(ServerLevel level, Work work) {
		Container chest = container(level, work.station, true);
		if (chest == null) return State.NO_CHEST;
		if (chest.countItem(Items.RAIL) == 0) return State.NO_RAILS;
		if (work.state == State.NO_BLOCKS && blocks(chest) == 0) return State.NO_BLOCKS;
		if (work.boosters && (chest.countItem(Items.POWERED_RAIL) == 0 || chest.countItem(Items.REDSTONE_TORCH) == 0)) return State.NO_BOOSTERS;
		return null;
	}

	/** Lays the rail at the head; false when it could not (the work waits, stops, or looks for another way). */
	private static boolean place(RailWorks data, Work work, ServerLevel level, ServerPlayer owner, Cell next) {
		Cell cell = work.head;
		RailTerrain terrain = new RailTerrain(level, owner, work, ticket);
		if (terrain.look(cell.x(), cell.y(), cell.z()) < 0) {
			stop(data, work, owner, State.BLOCKED, null); // somebody built here since
			return false;
		}
		if (next != null && terrain.look(next.x(), next.y(), next.z()) < 0) {
			BlockPos p = new BlockPos(next.x(), next.y(), next.z());
			TradeExpansionConfig.logPlay("RAILWORK {} way blocked at {}: {} on {} under {}, laid={}", work.ownerName, p.toShortString(),
					level.getBlockState(p).getBlock(), level.getBlockState(p.below()).getBlock(), level.getBlockState(p.above()).getBlock(), work.laid);
			work.replan();
			return false;
		}
		State missing = missing(level, work);
		if (missing == null && RailTerrain.clear(level.getBlockState(work.at().below())) && blocks(container(level, work.station, true)) == 0) missing = State.NO_BLOCKS;
		if (missing != null) {
			stop(data, work, owner, missing, null);
			return false;
		}
		Container chest = container(level, work.station, true);
		BlockPos pos = work.at();
		Shape shape = RailPlanner.shape(cell, next);
		boolean slope = cell.dy() != 0 || next != null && next.dy() != 0;
		BlockPos torch = work.boosters && shape.straight() && work.sinceBooster >= (slope ? RailMath.BOOST_SLOPE : RailMath.BOOST_FLAT)
				? torchSpot(work, level, owner, pos, shape, blocks(chest) > 1) : null;

		for (int up = 0; up <= (slope ? 2 : 1); up++) {
			terrain.clearing.clear(pos.above(up), chest);
			clearAway(level, pos.above(up));
		}
		if (RailTerrain.clear(level.getBlockState(pos.below()))) {
			clearAway(level, pos.below());
			level.setBlock(pos.below(), takeBlock(chest), Block.UPDATE_ALL);
		}
		if (level.getBlockState(pos.below()).is(Blocks.DIRT_PATH)) level.setBlock(pos.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
		if (torch != null) {
			take(chest, Items.POWERED_RAIL);
			take(chest, Items.REDSTONE_TORCH);
			level.setBlock(pos, Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE, railShape(shape)).setValue(PoweredRailBlock.POWERED, true), LAY);
			clearAway(level, torch);
			if (RailTerrain.clear(level.getBlockState(torch.below()))) { // on a bridge
				clearAway(level, torch.below());
				level.setBlock(torch.below(), takeBlock(chest), Block.UPDATE_ALL);
			}
			level.setBlock(torch, Blocks.REDSTONE_TORCH.defaultBlockState(), Block.UPDATE_ALL);
			work.sinceBooster = 0;
		} else {
			take(chest, Items.RAIL);
			level.setBlock(pos, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, railShape(shape)), LAY);
			work.sinceBooster++;
		}
		level.getBlockState(pos).getSounds(level).placeSound().ifPresent(s -> level.playSound(null, pos, s.value(), SoundSource.BLOCKS, 0.6f, 1.0f));
		work.laid++;
		return true;
	}

	/**
	 * Beside the rail, where a redstone torch powers it: free, on firm ground, and not where the line goes on
	 * (also two below: the block under the torch would be in its way, where a line winds down a hill). On a
	 * bridge ({@code blocks} to spare) a block for the torch is added.
	 */
	private static BlockPos torchSpot(Work work, ServerLevel level, ServerPlayer owner, BlockPos pos, Shape shape, boolean blocks) {
		BlockPos bridge = null;
		for (int side : new int[] {(shape.a() + 1) & 3, (shape.a() + 3) & 3}) {
			BlockPos p = pos.relative(Direction.from2DDataValue(side));
			BlockState state = level.getBlockState(p);
			BlockState under = level.getBlockState(p.below());
			boolean open = RailTerrain.clear(under);
			if (!RailTerrain.clear(state) || under.hasBlockEntity() || !open && !under.isFaceSturdy(level, p.below(), Direction.UP)) continue;
			if (!level.mayInteract(owner, p)) continue;
			if (work.queue.stream().anyMatch(c -> c.x() == p.getX() && c.z() == p.getZ() && Math.abs(c.y() - p.getY()) <= 2)) continue;
			if (!open) return p;
			if (bridge == null) bridge = p;
		}
		return blocks && work.bridges ? bridge : null;
	}

	private static void clearAway(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!state.isAir() && RailTerrain.clear(state)) level.destroyBlock(pos, false);
	}

	private static RailShape railShape(Shape s) {
		if (s.up() >= 0) {
			return switch (s.up()) {
				case 0 -> RailShape.ASCENDING_SOUTH;
				case 1 -> RailShape.ASCENDING_WEST;
				case 2 -> RailShape.ASCENDING_NORTH;
				default -> RailShape.ASCENDING_EAST;
			};
		}
		if (s.straight()) return (s.a() & 1) == 0 ? RailShape.NORTH_SOUTH : RailShape.EAST_WEST;
		boolean south = s.a() == 0 || s.b() == 0;
		boolean east = s.a() == 3 || s.b() == 3;
		return south ? east ? RailShape.SOUTH_EAST : RailShape.SOUTH_WEST : east ? RailShape.NORTH_EAST : RailShape.NORTH_WEST;
	}

	// ---- the container

	/** The container beside the station (or on or under it), one with rails first; null without one. */
	private static Container container(ServerLevel level, BlockPos station, boolean onlyLoaded) {
		if (onlyLoaded && !loaded(level, ChunkPos.containing(station), 0)) return null;
		Container first = null;
		for (Direction d : Direction.values()) {
			BlockPos p = station.relative(d);
			if (!level.getBlockState(p).hasBlockEntity() || level.getBlockState(p).is(ModBlocks.SHOP_SHELF)) continue;
			Container c = HopperBlockEntity.getContainerAt(level, p);
			if (c == null) continue;
			if (c.countItem(Items.RAIL) > 0) return c;
			if (first == null) first = c;
		}
		return first;
	}

	private static boolean boosters(Container chest) {
		return chest.countItem(Items.POWERED_RAIL) > 0 && chest.countItem(Items.REDSTONE_TORCH) > 0;
	}

	/** What bridges are built of besides planks and wooden slabs: cheap stone, nothing anybody keeps for decoration. */
	private static final Set<Item> BRIDGE_BLOCKS = Set.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.STONE_BRICKS, Items.STONE, Items.ANDESITE,
			Items.DIORITE, Items.GRANITE, Items.DEEPSLATE, Items.COBBLESTONE_SLAB, Items.COBBLED_DEEPSLATE_SLAB, Items.STONE_BRICK_SLAB);

	private static boolean isBlock(ItemStack stack) {
		return stack.is(ItemTags.PLANKS) || stack.is(ItemTags.WOODEN_SLABS) || BRIDGE_BLOCKS.contains(stack.getItem());
	}

	private static int blocks(Container chest) {
		int n = 0;
		for (int slot = 0; slot < chest.getContainerSize(); slot++) if (isBlock(chest.getItem(slot))) n += chest.getItem(slot).getCount();
		return n;
	}

	private static BlockState takeBlock(Container chest) {
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			ItemStack stack = chest.getItem(slot);
			if (!isBlock(stack) || !(stack.getItem() instanceof BlockItem item)) continue;
			BlockState state = item.getBlock().defaultBlockState();
			if (state.hasProperty(SlabBlock.TYPE)) state = state.setValue(SlabBlock.TYPE, SlabType.TOP); // a rail does not lie on a lower slab
			chest.removeItem(slot, 1);
			chest.setChanged();
			return state;
		}
		throw new IllegalStateException("no blocks for the bridge"); // missing() looked
	}

	private static void take(Container chest, Item item) {
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			if (chest.getItem(slot).is(item)) {
				chest.removeItem(slot, 1);
				chest.setChanged();
				return;
			}
		}
	}
}
