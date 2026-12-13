package com.akf.tradeexpansion.development;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.api.FacilityLook;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The looks other mods registered for the village buildings (design N-13, {@link FacilityLook}) and the structures made
 * from saved looks (kept for a while: the site search, the completion and the stake outlines ask again and again).
 */
public final class FacilityLooks {
	private static final Map<Identifier, FacilityLook> LOOKS = new ConcurrentHashMap<>();
	private static final int CACHE_LIMIT = 16;
	private static final Map<Facility.Look, Optional<StructureTemplate>> CACHE = new LinkedHashMap<>(32, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Facility.Look, Optional<StructureTemplate>> eldest) {
			return size() > CACHE_LIMIT;
		}
	};

	private FacilityLooks() {
	}

	public static void register(Identifier id, FacilityLook look) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(look, "look");
		if (LOOKS.put(id, look) != null) TradeExpansion.LOGGER.warn("Facility look {} replaced", id);
		clearCache();
	}

	/** Removes the look {@code id} (the in-game tests put back what they registered). */
	public static void unregister(Identifier id) {
		LOOKS.remove(id);
		clearCache();
	}

	public static void clearCache() {
		synchronized (CACHE) {
			CACHE.clear();
		}
	}

	/** The look that accepts {@code stack} (its id and the look), or empty. */
	public static Optional<Map.Entry<Identifier, FacilityLook>> find(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return Optional.empty();
		for (Map.Entry<Identifier, FacilityLook> e : LOOKS.entrySet()) {
			try {
				if (e.getValue().accepts(stack)) return Optional.of(e);
			} catch (RuntimeException ex) {
				TradeExpansion.LOGGER.warn("Facility look {} failed on {}", e.getKey(), stack, ex);
			}
		}
		return Optional.empty();
	}

	/** Some mod registered a look (the build button then tells how to use it). */
	public static boolean any() {
		return !LOOKS.isEmpty();
	}

	/** Some look accepts {@code stack} (the hint on the build button). */
	public static boolean accepts(ItemStack stack) {
		return find(stack).isPresent();
	}

	/** The structure of a saved look, or empty when its mod is gone or the look cannot be made any more. */
	public static Optional<StructureTemplate> template(MinecraftServer server, Facility.Look look) {
		if (look == null) return Optional.empty();
		FacilityLook provider = LOOKS.get(look.provider());
		if (provider == null) return Optional.empty();
		synchronized (CACHE) {
			Optional<StructureTemplate> cached = CACHE.get(look);
			if (cached != null) return cached;
		}
		Optional<StructureTemplate> made;
		try {
			made = provider.template(server, look.data());
		} catch (RuntimeException e) {
			TradeExpansion.LOGGER.warn("Facility look {} could not make its structure", look.provider(), e);
			made = Optional.empty();
		}
		synchronized (CACHE) {
			CACHE.put(look, made);
		}
		return made;
	}
}
