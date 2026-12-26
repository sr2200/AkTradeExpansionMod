package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.StaffS2C;
import com.mojang.datafixers.util.Pair;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Q-7 (v1.68): which sites of {@code staff.explorerSites} really exist near a market ({@code staff.explorerNearby}). A
 * structure search is slow, so each market and site is searched once, the ones an open screen waits for one at a time
 * ({@link #SEARCH_INTERVAL}), and the answer is kept in memory until the server stops (structures do not move).
 */
public final class ExplorerSites {
	/** Ticks between two searches for the screen. */
	private static final int SEARCH_INTERVAL = 10;

	/** Where a site was found. {@code distance}: blocks from the market, measured in that dimension. */
	public record Place(ResourceKey<Level> dimension, BlockPos pos, int distance) {
	}

	private record Key(long market, Identifier site) {
	}

	/** An answer and what it was searched with: another center, radius or (AB-26) generation of the resource world makes it out of date. */
	private record Answer(BlockPos center, int radius, long generation, Optional<Place> place) {
	}

	private static final Map<Key, Answer> ANSWERS = new HashMap<>();
	private static final Set<Key> QUEUE = new LinkedHashSet<>();

	private ExplorerSites() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!QUEUE.isEmpty() && server.getTickCount() % SEARCH_INTERVAL == 0) searchNext(server);
		});
	}

	/** Forgets every answer. */
	public static void clear() {
		ANSWERS.clear();
		QUEUE.clear();
	}

	private static TradeExpansionConfig.Staff config() {
		return TradeExpansionConfig.get().staff;
	}

	private static Answer answer(Market market, Identifier site) {
		Answer a = ANSWERS.get(new Key(market.id(), site));
		return a == null || a.radius() != config().explorerSearchRadius || !a.center().equals(market.center()) ? null : a;
	}

	/** Sets the answer for {@code site} without searching (the in-game tests: their worlds have no structures). */
	public static void set(Market market, Identifier site, Optional<Place> place) {
		ANSWERS.put(new Key(market.id(), site), new Answer(market.center().immutable(), config().explorerSearchRadius, 0, place));
	}

	// ---- AB-26 (v1.76): sites in the resource worlds, the same for every market ----

	/** {@link Key#market()} of the sites in the resource worlds. */
	private static final long EVERY_MARKET = -1;

	/** The resource world {@code site} lies in when explorers can go there now, or {@code null}. */
	static Expeditions.World world(MinecraftServer server, Identifier site) {
		Expeditions.Kind kind = Explorers.expeditionKind(site);
		Expeditions.Bridge bridge = Expeditions.bridge();
		if (kind == null || bridge == null || !config().explorerExpeditions) return null;
		return bridge.world(server, kind).filter(w -> w.enabled() && w.open()).orElse(null);
	}

	/**
	 * The present generation of the resource world {@code site} lies in: 0 when there is none (or no expeditions any more),
	 * -1 while that is not known (the server starts).
	 */
	static long generation(MinecraftServer server, Identifier site) {
		Expeditions.Bridge bridge = Expeditions.bridge();
		return bridge == null ? 0 : bridge.world(server, Explorers.expeditionKind(site)).map(w -> w.open() ? w.generation() : 0L).orElse(-1L);
	}

	private static Answer answer(Expeditions.World world, Identifier site) {
		Answer a = ANSWERS.get(new Key(EVERY_MARKET, site));
		return a == null || a.radius() != config().explorerSearchRadius || a.generation() != world.generation() ? null : a;
	}

	/** Like {@link #set(Market, Identifier, Optional)}, for a site in the resource world {@code world}. */
	public static void set(Expeditions.World world, Identifier site, Optional<Place> place) {
		ANSWERS.put(new Key(EVERY_MARKET, site), new Answer(BlockPos.ZERO, config().explorerSearchRadius, world.generation(), place));
	}

	/** The nearest {@code site} to the entry of the present resource world, searched for now when it was not looked for yet. */
	public static Optional<Place> findExpedition(MinecraftServer server, Identifier site) {
		Expeditions.World world = world(server, site);
		if (world == null) return Optional.empty();
		Answer a = answer(world, site);
		if (a != null) return a.place();
		ServerLevel level = server.getLevel(world.dimension());
		if (level == null) return Optional.empty();
		long start = System.nanoTime();
		BlockPos entry = BlockPos.containing(level.getWorldBorder().getCenterX(), 0, level.getWorldBorder().getCenterZ());
		Holder<Structure> structure = structure(level, Explorers.structure(site));
		Optional<Place> place = structure == null ? Optional.empty() : nearest(level, structure, entry, config().explorerSearchRadius)
				.filter(p -> level.getWorldBorder().isWithinBounds(p.pos()));
		TradeExpansion.LOGGER.info("Explorer site {} {} in generation {} ({} ms)", site, place.map(p -> "found " + p.distance() + " blocks from the entry").orElse("not found"),
				world.generation(), (System.nanoTime() - start) / 1_000_000);
		set(world, site, place);
		return place;
	}

	/** Whether {@code site} can be in the resource world {@code world} at all. */
	static boolean generates(MinecraftServer server, Expeditions.World world, Identifier site) {
		ServerLevel level = server.getLevel(world.dimension());
		Holder<Structure> structure = level == null ? null : structure(level, Explorers.structure(site));
		return structure != null && !level.getChunkSource().getGeneratorState().getPlacementsForStructure(structure).isEmpty();
	}

	/** {@link StaffS2C.Site#distance()} of {@code site}; {@code search}: look for it soon when it was not looked for yet. */
	static int distance(MinecraftServer server, Market market, Identifier site, boolean search) {
		if (Explorers.expeditionKind(site) != null) {
			Expeditions.World world = world(server, site);
			if (world == null) return StaffS2C.Site.NOT_NEAR;
			Answer a = answer(world, site);
			if (a == null && search) QUEUE.add(new Key(EVERY_MARKET, site));
			return a == null ? StaffS2C.Site.SEARCHING : a.place().map(Place::distance).orElse(StaffS2C.Site.NOT_NEAR);
		}
		if (!config().explorerNearby) return StaffS2C.Site.ANYWHERE;
		Answer a = answer(market, site);
		if (a == null) {
			if (search) QUEUE.add(new Key(market.id(), site));
			return StaffS2C.Site.SEARCHING;
		}
		return a.place().map(Place::distance).orElse(StaffS2C.Site.NOT_NEAR);
	}

	/** Explorers of {@code market} can go to {@code site} (searches for it now when it was not looked for yet). */
	static boolean reachable(MinecraftServer server, Market market, Identifier site) {
		if (Explorers.expeditionKind(site) != null) return findExpedition(server, site).isPresent();
		return !config().explorerNearby || find(server, market, site).isPresent();
	}

	/** Where the finds of {@code site} come from, or {@code null} when it does not matter ({@code staff.explorerNearby} off). */
	static Place place(MinecraftServer server, Market market, Identifier site) {
		if (Explorers.expeditionKind(site) != null) return findExpedition(server, site).orElse(null);
		return config().explorerNearby ? find(server, market, site).orElse(null) : null;
	}

	/** The nearest {@code site} to {@code market}, searched for now when it was not looked for yet. */
	public static Optional<Place> find(MinecraftServer server, Market market, Identifier site) {
		Answer a = answer(market, site);
		if (a != null) return a.place();
		long start = System.nanoTime();
		Optional<Place> place = search(server, market, site);
		TradeExpansion.LOGGER.info("Market #{}: explorer site {} {} ({} ms)", market.id(), site,
				place.map(p -> "found " + p.distance() + " blocks away").orElse("not found nearby"), (System.nanoTime() - start) / 1_000_000);
		set(market, site, place);
		return place;
	}

	private static void searchNext(MinecraftServer server) {
		Iterator<Key> it = QUEUE.iterator();
		Key key = it.next();
		it.remove();
		if (key.market() == EVERY_MARKET) {
			findExpedition(server, key.site());
			return;
		}
		Market market = MarketRegistry.get(server).get(key.market());
		if (market != null && config().explorerNearby) find(server, market, key.site());
	}

	/**
	 * The nearest {@code site} within {@code staff.explorerSearchRadius}: in the market's dimension when it generates
	 * there, otherwise in the Overworld or the Nether around the same place (Nether coordinates × 8).
	 */
	private static Optional<Place> search(MinecraftServer server, Market market, Identifier site) {
		ServerLevel home = server.getLevel(market.dimension());
		if (home == null) return Optional.empty();
		Holder<Structure> structure = structure(home, site);
		if (structure == null) return Optional.empty();
		Set<ResourceKey<Level>> dimensions = new LinkedHashSet<>();
		dimensions.add(market.dimension());
		if (market.dimension() != Level.END) {
			dimensions.add(Level.OVERWORLD);
			dimensions.add(Level.NETHER);
		}
		int radius = config().explorerSearchRadius;
		for (ResourceKey<Level> dimension : dimensions) {
			ServerLevel level = server.getLevel(dimension);
			if (level == null) continue;
			if (level.getChunkSource().getGeneratorState().getPlacementsForStructure(structure).isEmpty()) continue; // not generated in this dimension
			double scale = DimensionType.getTeleportationScale(home.dimensionType(), level.dimensionType());
			BlockPos center = BlockPos.containing(market.center().getX() * scale, market.center().getY(), market.center().getZ() * scale);
			return nearest(level, structure, center, radius);
		}
		return Optional.empty();
	}

	private static Holder<Structure> structure(ServerLevel level, Identifier id) {
		return level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(ResourceKey.create(Registries.STRUCTURE, id)).orElse(null);
	}

	/** The nearest {@code structure} in {@code level} within {@code radius} blocks of {@code center}. */
	private static Optional<Place> nearest(ServerLevel level, Holder<Structure> structure, BlockPos center, int radius) {
		int rings = 1; // only as far as the radius reaches
		for (StructurePlacement placement : level.getChunkSource().getGeneratorState().getPlacementsForStructure(structure)) {
			if (placement instanceof RandomSpreadStructurePlacement spread) rings = Math.max(rings, AdventureMath.searchRings(radius, spread.spacing()));
		}
		Pair<BlockPos, Holder<Structure>> found;
		try {
			found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), center, rings, false);
		} catch (RuntimeException e) {
			TradeExpansion.LOGGER.warn("Explorer site search in {} failed: {}", level.dimension().identifier(), e.toString());
			return Optional.empty();
		}
		if (found == null) return Optional.empty();
		double dx = found.getFirst().getX() - center.getX(), dz = found.getFirst().getZ() - center.getZ();
		int distance = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
		return distance > radius ? Optional.empty() : Optional.of(new Place(level.dimension(), found.getFirst(), distance));
	}
}
