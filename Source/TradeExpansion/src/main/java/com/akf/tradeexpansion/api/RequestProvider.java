package com.akf.tradeexpansion.api;

import com.akf.tradeexpansion.quest.RequestProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * A kind of delivery request of another mod (design S-8, v0.97), e.g. "a cold-hardy red double flower" that no goods'
 * {@code components} can describe. A market fills each free request slot with a request of a registered kind at the
 * kind's {@link #chance}; the kind says what it wants ({@link Offer}), and which items count ({@link #accepts}). The
 * reward, difficulty, deadline, reputation and the rest are those of an ordinary request (J), computed from the offer's
 * value.
 * <p>
 * Register in common code ({@code ModInitializer}): the client asks {@link #accepts} too, to show how many items the
 * player holds. A request whose kind is no longer registered (the mod was removed) disappears at the next refresh.
 */
public interface RequestProvider {
	/**
	 * What a request asks for.
	 *
	 * @param data     what the kind wants, in the kind's own words (saved with the request and given back to {@link #accepts})
	 * @param title    shown in the request list instead of an item name (keep it short, e.g. "Cold-hardy red double tulip")
	 * @param icon     the item drawn next to the title
	 * @param quantity items to deliver (at least 1)
	 * @param value    what the items are worth at this market, in copper (all of them): the reward and difficulty come from it
	 */
	record Offer(String data, Component title, Identifier icon, int quantity, double value) {
	}

	/** Chance (0..1) that a free request slot of {@code market} gets a request of this kind. Server only. */
	double chance(TradeExpansionApi.MarketInfo market);

	/** A new request for {@code market}, or empty (then the slot gets an ordinary request). Server only. */
	Optional<Offer> create(TradeExpansionApi.MarketInfo market, RandomSource random);

	/**
	 * Whether one item of {@code stack} counts for the request with {@code data}. Called on the server and the client, for
	 * each stack in the inventory, so keep it quick and free of side effects.
	 */
	boolean accepts(String data, ItemStack stack);

	/** Registers (or replaces) the request kind {@code kind}. */
	static void register(Identifier kind, RequestProvider provider) {
		RequestProviders.register(kind, provider);
	}
}
