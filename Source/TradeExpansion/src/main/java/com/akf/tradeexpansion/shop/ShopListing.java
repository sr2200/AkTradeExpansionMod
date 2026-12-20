package com.akf.tradeexpansion.shop;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/**
 * One slot of a shop shelf (design AA-1): its price and what has been sold. The item itself is in the shelf's
 * container. Saved with the block entity (snake_case names; new fields optional).
 */
public final class ShopListing {
	public static final Codec<ShopListing> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.optionalFieldOf("price", 0L).forGetter(l -> l.price),
			Codec.BOOL.optionalFieldOf("follow", false).forGetter(l -> l.follow),
			Codec.DOUBLE.optionalFieldOf("ratio", 1.0).forGetter(l -> l.ratio),
			Codec.DOUBLE.optionalFieldOf("carry", 0.0).forGetter(l -> l.carry),
			Codec.LONG.optionalFieldOf("sold", 0L).forGetter(l -> l.sold),
			Identifier.CODEC.optionalFieldOf("priced_for").forGetter(l -> Optional.ofNullable(l.pricedFor))
	).apply(i, (price, follow, ratio, carry, sold, pricedFor) -> {
		ShopListing l = new ShopListing();
		l.price = price;
		l.follow = follow;
		l.ratio = ratio;
		l.carry = carry;
		l.sold = sold;
		l.pricedFor = pricedFor.orElse(null);
		return l;
	}));

	/** Price per item (copper); 0 = not priced yet. With {@link #follow} it is the last price worked out from the market. */
	public long price;
	/** AA-3: the price follows the market price ({@link #ratio} times it). */
	public boolean follow;
	/** AA-3: price / market price when {@link #follow} was turned on. */
	public double ratio = 1.0;
	/** AA-2: fraction of an item the customers have "half bought" ({@code ShopMath.sell}). */
	public double carry;
	/** Items sold from this slot so far. */
	public long sold;
	/** The item the price was set for: another item in the slot gets a new suggested price (AA-1). */
	public Identifier pricedFor;
}
