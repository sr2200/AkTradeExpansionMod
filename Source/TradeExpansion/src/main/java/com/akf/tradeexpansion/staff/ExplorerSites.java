package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.TradeExpansion;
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

	/** An answer and what it was searched with: another center or radius makes it out of date. */
	private record Answer(BlockPos center, int radius, Optional<Place> place) {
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
		ANSWERS.put(new Key(market.id(), site), new Answer(market.center().immutable(), config().explorerSearchRadius, place));
	}

	/** {@link StaffS2C.Site#distance()} of {@code site}; {@code search}: look for it soon when it was not looked for yet. */
	static int distance(Market market, Identifier site, boolean search) {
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
		return !config().explorerNearby || find(server, market, site).isPresent();
	}

	/** Where the finds of {@code site} come from, or {@code null} when it does not matter ({@code staff.explorerNearby} off). */
	static Place place(MinecraftServer server, Market market, Identifier site) {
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
		Holder<Structure> structure = home.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(ResourceKey.create(Registries.STRUCTURE, site)).orElse(null);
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
			var placements = level.getChunkSource().getGeneratorState().getPlacementsForStructure(structure);
			if (placements.isEmpty()) continue; // not generated in this dimension
			double scale = DimensionType.getTeleportationScale(home.dimensionType(), level.dimensionType());
			BlockPos center = BlockPos.containing(market.center().getX() * scale, market.center().getY(), market.center().getZ() * scale);
			int rings = 1; // only as far as the radius reaches
			for (StructurePlacement placement : placements) {
				if (placement instanceof RandomSpreadStructurePlacement spread) rings = Math.max(rings, AdventureMath.searchRings(radius, spread.spacing()));
			}
			Pair<BlockPos, Holder<Structure>> found;
			try {
				found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), center, rings, false);
			} catch (RuntimeException e) {
				TradeExpansion.LOGGER.warn("Explorer site search for market #{} failed: {}", market.id(), e.toString());
				return Optional.empty();
			}
			if (found == null) return Optional.empty();
			double dx = found.getFirst().getX() - center.getX(), dz = found.getFirst().getZ() - center.getZ();
			int distance = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
			return distance > radius ? Optional.empty() : Optional.of(new Place(dimension, found.getFirst(), distance));
		}
		return Optional.empty();
	}
}
