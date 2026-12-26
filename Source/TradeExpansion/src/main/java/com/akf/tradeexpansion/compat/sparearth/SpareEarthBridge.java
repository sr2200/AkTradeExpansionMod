package com.akf.tradeexpansion.compat.sparearth;

import com.akf.sparearth.api.ResourceEntryResult;
import com.akf.sparearth.api.ResourceWorldKind;
import com.akf.sparearth.api.SpareEarthApi;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** The expeditions' use of AK Spare Earth's API. Loaded only by {@link Expeditions}, when that mod is there. */
final class SpareEarthBridge implements Expeditions.Bridge {
	SpareEarthBridge() {
	}

	private static ResourceWorldKind kind(Expeditions.Kind kind) {
		return kind == Expeditions.Kind.NETHER ? ResourceWorldKind.NETHER : ResourceWorldKind.OVERWORLD;
	}

	@Override
	public Optional<Expeditions.World> world(MinecraftServer server, Expeditions.Kind kind) {
		return SpareEarthApi.info(server, kind(kind)).map(i -> new Expeditions.World(kind, i.dimension(), i.enabled(), i.exists(), i.generation(),
				i.theme(), i.expiresAt()));
	}

	@Override
	public long generation(MinecraftServer server, ResourceKey<Level> dimension) {
		return SpareEarthApi.info(server, dimension).map(i -> i.exists() ? i.generation() : 0L).orElse(-1L);
	}

	@Override
	public boolean isResourceLevel(ResourceKey<Level> dimension) {
		return SpareEarthApi.isResourceLevel(dimension);
	}

	@Override
	public CompletableFuture<Boolean> enter(ServerPlayer player, Expeditions.Kind kind, Duration extraStay) {
		return SpareEarthApi.enter(player, kind(kind), extraStay).thenApply(r -> r == ResourceEntryResult.ENTERED);
	}

	@Override
	public boolean extendStay(ServerPlayer player, Expeditions.Kind kind, Duration time) {
		return SpareEarthApi.extendStay(player, kind(kind), time);
	}
}
