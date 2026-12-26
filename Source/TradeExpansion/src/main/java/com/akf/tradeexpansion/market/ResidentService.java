package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ResidentMath;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Z (v1.25): villagers who come to a market (the inn, fulfilled shortages) get a name and are remembered as its
 * residents; nearby players are told who came (Z-1). Named residents who have not traded move to a more appealing
 * market nearby, at most one a day in the world (Z-2).
 */
public final class ResidentService {
	/** Entity tag of a named resident (kept in the villager's own data). */
	public static final String TAG = "ak_trade_expansion.resident";
	private static final double NOTIFY_RADIUS = 128;
	/** Ticks between two looks at the loaded markets (arrivals, settled residents, the day's move). */
	static final int CHECK_TICKS = 100;
	/** Spreads the daily seed; different from the events' and the rival guilds'. */
	private static final long DAY_MIX = 0x510E527FADE682D1L;

	private static int tickCounter;
	/** Villagers that moved away while unloaded and were loaded again: removed on the next tick. */
	private static final List<Entity> leaving = new ArrayList<>();

	private ResidentService() {
	}

	private static TradeExpansionConfig.Residents config() {
		return TradeExpansionConfig.get().residents;
	}

	public static void register() {
		// A resident who dies is no longer one (it cannot move or be met again).
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity instanceof Villager) || !entity.entityTags().contains(TAG) || !(entity.level() instanceof ServerLevel level)) return;
			forget(MarketRegistry.get(level.getServer()), entity.getUUID());
		});
		// Z-2: a resident that moved away while its village was not loaded leaves when it is loaded again.
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!(entity instanceof Villager) || !entity.entityTags().contains(TAG)) return;
			for (Market m : MarketRegistry.get(level.getServer()).all()) {
				if (m.departed().contains(entity.getUUID())) {
					synchronized (leaving) {
						leaving.add(entity);
					}
					return;
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			List<Entity> gone;
			synchronized (leaving) {
				gone = List.copyOf(leaving);
				leaving.clear();
			}
			if (!gone.isEmpty()) {
				MarketRegistry registry = MarketRegistry.get(server);
				for (Entity e : gone) leave(registry, e);
			}
			if (++tickCounter % CHECK_TICKS != 0) return;
			check(server, MarketRegistry.get(server), MarketClock.now(server.overworld()));
		});
	}

	/** Removes the resident with this entity from every market. @return the market it lived in, or {@code null} */
	public static Market forget(MarketRegistry registry, UUID entity) {
		for (Market m : registry.all()) {
			if (m.residents().removeIf(r -> r.entity().equals(entity))) {
				registry.setDirty();
				return m;
			}
		}
		return null;
	}

	/** The resident with this entity, or {@code null}. */
	public static Resident find(Market market, UUID entity) {
		for (Resident r : market.residents()) {
			if (r.entity().equals(entity)) return r;
		}
		return null;
	}

	/** The name of a resident, translated on each client. */
	public static MutableComponent name(int index) {
		return Component.translatable(ResidentMath.nameKey(index));
	}

	/**
	 * {@code count} villagers come to {@code market} near {@code center} (N-4 inn, K-2 fulfilled shortages). With
	 * {@code residents.enabled} each gets a name and is remembered; the players near the market are told.
	 *
	 * @return the villagers that came
	 */
	public static List<Villager> arrive(ServerLevel level, Market market, BlockPos center, int count, Resident.Cause cause) {
		List<Villager> came = spawn(level, center, count);
		if (came.isEmpty() || !config().enabled) return came;
		Set<Integer> used = new HashSet<>();
		market.residents().forEach(r -> used.add(r.name()));
		Random random = new Random(level.getRandom().nextLong());
		long now = MarketClock.now(level);
		List<Component> names = new ArrayList<>();
		for (Villager v : came) {
			int name = ResidentMath.pickName(random, used);
			used.add(name);
			nameVillager(v, name);
			market.residents().add(Resident.newcomer(v.getUUID(), name, -1, now, cause, Optional.ofNullable(FriendshipService.pickFavorite(random))));
			names.add(name(name));
		}
		MarketRegistry.get(level.getServer()).setDirty();
		TradeExpansion.LOGGER.info("{} named villager(s) came to market #{} ({})", came.size(), market.id(), cause.key());
		tell(level, market, Component.translatable("message.ak_trade_expansion.resident.arrived." + cause.key(), MarketNames.name(market),
				ComponentUtils.formatList(names, Component.translatable("message.ak_trade_expansion.resident.separator")))
				.withStyle(ChatFormatting.GREEN));
		return came;
	}

	/** Gives a villager the name of a resident: shown when it is looked at (not always above its head). */
	public static void nameVillager(Villager villager, int name) {
		villager.setCustomName(name(name));
		villager.setCustomNameVisible(false);
		villager.addTag(TAG);
	}

	/** Spawns {@code count} plain villagers on a free spot near {@code center}. */
	public static List<Villager> spawn(ServerLevel level, BlockPos center, int count) {
		BlockPos spot = level.getBlockState(center).isAir() ? center : center.above();
		for (BlockPos p : BlockPos.betweenClosed(center.offset(-3, 0, -3), center.offset(3, 1, 3))) {
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && !level.getBlockState(p.below()).isAir()
					&& level.getFluidState(p.below()).isEmpty()) { // not on lava (Nether) or water
				spot = p.immutable();
				break;
			}
		}
		List<Villager> came = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			Villager v = EntityTypes.VILLAGER.spawn(level, spot, EntitySpawnReason.MOB_SUMMONED);
			if (v != null) came.add(v);
		}
		return came;
	}

	// ---- Z-2: moving

	/** Markets whose residents can move: not in the Nether / End (no beds there), nor settlements (AD: new people come there). */
	private static boolean movable(Market market) {
		return !market.isSettlement() && !market.isCamp() && !market.dimension().equals(Level.NETHER) && !market.dimension().equals(Level.END);
	}

	public static double appeal(Market market) {
		return ResidentMath.appeal(market.level(), market.completedFacilities(), market.vigor());
	}

	/**
	 * Every {@link #CHECK_TICKS}: residents on their way appear in loaded markets, residents that traded settle down, and
	 * the day's move is rolled.
	 */
	public static void check(MinecraftServer server, MarketRegistry registry, long now) {
		for (Market m : registry.all()) {
			if (m.arrivals().isEmpty() && m.residents().isEmpty()) continue;
			ServerLevel level = server.getLevel(m.dimension());
			if (level == null || !level.isPositionEntityTicking(m.center())) continue;
			settle(level, registry, m);
			if (!m.arrivals().isEmpty()) settleArrivals(level, registry, m, now);
		}
		roll(server, registry, now);
	}

	/** Residents that gained experience (traded with a player) stay where they are. */
	private static void settle(ServerLevel level, MarketRegistry registry, Market market) {
		List<Resident> residents = market.residents();
		for (int i = 0; i < residents.size(); i++) {
			Resident r = residents.get(i);
			if (!r.settled() && level.getEntity(r.entity()) instanceof Villager v && v.getVillagerXp() > 0) {
				residents.set(i, r.settle());
				registry.setDirty();
			}
		}
	}

	/** Residents on their way to {@code market} appear near its center with their names. */
	public static void settleArrivals(ServerLevel level, MarketRegistry registry, Market market, long now) {
		List<Resident> coming = List.copyOf(market.arrivals());
		market.arrivals().clear();
		registry.setDirty();
		for (Resident r : coming) {
			List<Villager> came = spawn(level, market.center().above(), 1);
			if (came.isEmpty()) continue;
			Villager v = came.getFirst();
			nameVillager(v, r.name());
			market.residents().add(r.movedTo(v.getUUID(), r.from(), now)); // friendships and the favourite go along
			if (market.freeBeds() > 0) market.setFreeBeds(market.freeBeds() - 1); // until the next level check
			Market from = registry.get(r.from());
			TradeExpansion.LOGGER.info("Resident {} arrived at market #{} from #{}", r.name(), market.id(), r.from());
			tell(level, market, Component.translatable("message.ak_trade_expansion.resident.arrived.moved", MarketNames.name(market), name(r.name()),
					from == null ? Component.translatable("message.ak_trade_expansion.resident.far_away") : MarketNames.name(from))
					.withStyle(ChatFormatting.GREEN));
		}
	}

	public static long day(long time) {
		return Math.floorDiv(time, PriceModel.TICKS_PER_DAY);
	}

	/** At most one move a day in the world: rolled with the day's seed, so looking again the same day gives the same answer. */
	public static void roll(MinecraftServer server, MarketRegistry registry, long now) {
		if (!config().enabled || !config().moving) return;
		long today = day(now);
		for (Market m : registry.all()) {
			for (Resident.Move move : m.moves()) {
				if (move.day() == today) return;
			}
		}
		Random random = new Random(server.overworld().getSeed() ^ (today * DAY_MIX));
		if (random.nextDouble() >= config().moveChancePerDay) return;
		Candidate chosen = choose(server, registry, random.nextDouble());
		if (chosen != null) move(server, registry, chosen.from(), chosen.to(), chosen.resident(), now);
	}

	/** A possible move: a resident of {@code from} who would move to {@code to}. */
	public record Candidate(Market from, Market to, Resident resident, double weight) {
	}

	/** Z-2: every possible move now (one per pair of markets, the oldest resident who may move). */
	public static List<Candidate> candidates(MinecraftServer server, MarketRegistry registry) {
		List<Candidate> list = new ArrayList<>();
		int radius = config().moveRadius;
		for (Market from : registry.all()) {
			if (!movable(from)) continue;
			Resident leaver = leaver(server, registry, from);
			if (leaver == null) continue;
			double here = appeal(from);
			for (Market to : registry.within(from.dimension(), from.center(), radius)) {
				if (to == from || !movable(to) || to.horizontalDistanceTo(from.center()) > radius) continue;
				double w = ResidentMath.moveWeight(here, appeal(to), to.freeBeds() - to.arrivals().size());
				if (w > 0) list.add(new Candidate(from, to, leaver, w));
			}
		}
		return list;
	}

	/** The resident of {@code market} who would move: the oldest one that has not traded. */
	private static Resident leaver(MinecraftServer server, MarketRegistry registry, Market market) {
		ServerLevel level = server.getLevel(market.dimension());
		List<Resident> residents = market.residents();
		for (int i = 0; i < residents.size(); i++) {
			Resident r = residents.get(i);
			if (r.settled()) continue;
			if (level != null && level.getEntity(r.entity()) instanceof Villager v && v.getVillagerXp() > 0) {
				residents.set(i, r.settle()); // traded since the last look
				registry.setDirty();
				continue;
			}
			return r;
		}
		return null;
	}

	private static Candidate choose(MinecraftServer server, MarketRegistry registry, double roll) {
		List<Candidate> all = candidates(server, registry);
		int i = ResidentMath.pick(all.stream().map(Candidate::weight).toList(), roll);
		return i < 0 ? null : all.get(i);
	}

	/**
	 * Z-2: {@code resident} leaves {@code from} for {@code to}. A loaded villager is removed at once, an unloaded one
	 * when it is loaded; it appears at {@code to} when that market is loaded. Players near both are told.
	 */
	public static void move(MinecraftServer server, MarketRegistry registry, Market from, Market to, Resident resident, long now) {
		if (!from.residents().remove(resident)) return;
		ServerLevel level = server.getLevel(from.dimension());
		Entity entity = level == null ? null : level.getEntity(resident.entity());
		if (entity != null) entity.discard();
		else from.departed().add(resident.entity());
		if (from.freeBeds() >= 0) from.setFreeBeds(from.freeBeds() + 1); // until the next level check
		to.arrivals().add(resident.movedTo(resident.entity(), from.id(), now));
		long today = day(now);
		to.moves().removeIf(m -> m.day() <= today - ResidentMath.NEWS_DAYS);
		to.moves().add(new Resident.Move(resident.name(), from.id(), today));
		registry.setDirty();
		TradeExpansion.LOGGER.info("Resident {} moves from market #{} to #{} (appeal {} -> {})", resident.name(), from.id(), to.id(),
				appeal(from), appeal(to));
		if (level != null) {
			tell(level, from, Component.translatable("message.ak_trade_expansion.resident.left", MarketNames.name(from), name(resident.name()),
					MarketNames.name(to)).withStyle(ChatFormatting.YELLOW));
		}
		ServerLevel there = server.getLevel(to.dimension());
		if (there != null && there.isPositionEntityTicking(to.center())) settleArrivals(there, registry, to, now);
	}

	/** A villager that moved away while unloaded was loaded again: it is gone now. */
	private static void leave(MarketRegistry registry, Entity entity) {
		if (entity.isRemoved()) return;
		for (Market m : registry.all()) {
			if (m.departed().remove(entity.getUUID())) {
				registry.setDirty();
				entity.discard();
				TradeExpansion.LOGGER.info("A resident that moved away from market #{} left on loading", m.id());
				return;
			}
		}
	}

	/** Tells the players near the market. */
	static void tell(ServerLevel level, Market market, Component message) {
		for (ServerPlayer p : level.players()) {
			if (market.horizontalDistanceTo(p.blockPosition()) <= NOTIFY_RADIUS) p.sendSystemMessage(message);
		}
	}
}
