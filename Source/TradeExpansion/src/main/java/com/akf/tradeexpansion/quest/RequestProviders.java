package com.akf.tradeexpansion.quest;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.api.RequestProvider;
import com.akf.tradeexpansion.trade.InventoryUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The request kinds other mods registered (design S-8, v0.97): kind id to {@link RequestProvider}. Shared by server and client. */
public final class RequestProviders {
	private static final Map<Identifier, RequestProvider> BY_KIND = new LinkedHashMap<>();

	private RequestProviders() {
	}

	public static synchronized void register(Identifier kind, RequestProvider provider) {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(provider, "provider");
		if (BY_KIND.put(kind, provider) != null) TradeExpansion.LOGGER.warn("Request kind {} replaced", kind);
	}

	/** Removes the kind (the in-game tests put back what they registered). */
	public static synchronized void unregister(Identifier kind) {
		BY_KIND.remove(kind);
	}

	public static synchronized RequestProvider get(Identifier kind) {
		return kind == null ? null : BY_KIND.get(kind);
	}

	/** Every kind, in the order they were registered (the same seed gives the same choice). */
	public static synchronized List<Map.Entry<Identifier, RequestProvider>> all() {
		return List.copyOf(BY_KIND.entrySet());
	}

	/**
	 * The items that count for a request of another mod's kind: those its provider accepts. Never matches anything when the
	 * kind is gone. Used with {@link InventoryUtil#count} and {@link InventoryUtil#remove} (through the valuation hook of S-7).
	 */
	public static InventoryUtil.Match match(Request request) {
		RequestProvider provider = request.custom().isPresent() ? get(request.goods()) : null;
		String data = request.custom().map(Request.Custom::data).orElse("");
		// AIR never matches a real stack exactly, so only the provider decides.
		return new InventoryUtil.Match(Items.AIR, net.minecraft.core.component.DataComponentPatch.EMPTY, false,
				stack -> provider != null && !stack.isEmpty() && accepts(provider, data, stack) ? 1.0 : -1.0, List.of());
	}

	private static boolean accepts(RequestProvider provider, String data, ItemStack stack) {
		try {
			return provider.accepts(data, stack);
		} catch (RuntimeException e) {
			TradeExpansion.LOGGER.error("Request kind failed on {}", stack, e);
			return false;
		}
	}
}
