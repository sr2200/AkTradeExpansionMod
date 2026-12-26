package com.akf.tradeexpansion.compat.sparearth;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Expeditions to the disposable resource worlds of AK Spare Earth (design AB-22, v1.71): the way to that mod. Nothing here
 * names its classes, so this mod works without it; {@link SpareEarthBridge} does, and is loaded only when the mod is there
 * and new enough to have an API.
 */
public final class Expeditions {
	private static final String MOD_ID = "ak_spare_earth";
	private static final String API_CLASS = "com.akf.sparearth.api.SpareEarthApi";

	/** What the expeditions need from AK Spare Earth. Called on the server thread. */
	public interface Bridge {
		/** The resource world of this kind now; empty while the server starts. */
		Optional<World> world(MinecraftServer server, Kind kind);

		/**
		 * AB-25 (v1.75): the generation of the resource world {@code dimension} (also the End's): from 1, 0 while there is
		 * none, -1 when it is no resource world or not known yet (the server starts).
		 */
		long generation(MinecraftServer server, ResourceKey<Level> dimension);

		/** Whether a dimension is a resource world. */
		boolean isResourceLevel(ResourceKey<Level> dimension);

		/**
		 * Takes the player into the resource world (making it when there is none), with {@code extraStay} more time there. The
		 * reason of a refusal is told to the player by AK Spare Earth. Completes on the server thread.
		 */
		CompletableFuture<Boolean> enter(ServerPlayer player, Kind kind, Duration extraStay);

		/** Lets the player stay longer (or shorter) in the present resource world; false when the stay has no limit. */
		boolean extendStay(ServerPlayer player, Kind kind, Duration time);
	}

	/** The resource worlds with structures to look for (the End is not used). */
	public enum Kind {
		OVERWORLD(Level.OVERWORLD), NETHER(Level.NETHER);

		private final ResourceKey<Level> base;

		Kind(ResourceKey<Level> base) {
			this.base = base;
		}

		/** The normal dimension this one is made like: tells which structures it can have before it is made. */
		public ResourceKey<Level> base() {
			return base;
		}
	}

	/**
	 * A resource world.
	 *
	 * @param enabled    AK Spare Earth's setting lets people in
	 * @param open       it exists now
	 * @param generation counts up each time it is made anew
	 * @param theme      AB-23 (v1.72): what this generation is like: {@code normal}, {@code rugged}, {@code vast}, {@code ruins}, or one unknown here
	 * @param expiresAt  AB-26 (v1.76): when it is to be made anew (epoch milliseconds), 0 when that is not known
	 */
	public record World(Kind kind, ResourceKey<Level> dimension, boolean enabled, boolean open, long generation, String theme, long expiresAt) {
	}

	private static Bridge bridge = load();

	private Expeditions() {
	}

	private static Bridge load() {
		if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) return null;
		try {
			Class.forName(API_CLASS, false, Expeditions.class.getClassLoader());
			Class.forName("com.akf.sparearth.api.ResourceWorldInfo", false, Expeditions.class.getClassLoader()).getMethod("theme"); // v1.72
			return (Bridge) Class.forName("com.akf.tradeexpansion.compat.sparearth.SpareEarthBridge").getDeclaredConstructor().newInstance();
		} catch (ReflectiveOperationException | LinkageError e) {
			TradeExpansion.LOGGER.warn("This version of AK Spare Earth cannot be used for expeditions (update it): {}", e.toString());
			return null;
		}
	}

	/** The way to AK Spare Earth, or {@code null} without it or when {@code adventure.expeditions} is off. */
	public static Bridge bridge() {
		return TradeExpansionConfig.get().adventure.expeditions ? bridge : null;
	}

	/** Whether AK Spare Earth is there (whatever the setting; also on the client). */
	public static boolean installed() {
		return bridge != null;
	}

	/** Whether expeditions are possible here. */
	public static boolean available() {
		return bridge() != null;
	}

	/** Replaces the way to AK Spare Earth (the in-game tests, which run without that mod); returns the one before. */
	public static Bridge replaceBridge(Bridge other) {
		Bridge before = bridge;
		bridge = other;
		return before;
	}

	/** The resource world {@code dimension} is; empty when it is none, or not one with expeditions. */
	public static Optional<World> worldOf(MinecraftServer server, ResourceKey<Level> dimension) {
		Bridge b = bridge();
		if (b == null || !b.isResourceLevel(dimension)) return Optional.empty();
		for (Kind kind : Kind.values()) {
			Optional<World> world = b.world(server, kind).filter(w -> w.open() && w.dimension().equals(dimension));
			if (world.isPresent()) return world;
		}
		return Optional.empty();
	}
}
