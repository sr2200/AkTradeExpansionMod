package com.akf.tradeexpansion.market;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * AE (v1.59): the lot a market puts up for auction on the bulletin board.
 *
 * @param item        the item: {@code namespace:item} or {@code namespace:item#namespace:enchantment} (an enchanted book)
 * @param value       its value (copper) when it was put up
 * @param startDay    the day (of the market clock) it was put up
 * @param endDay      the morning it ends
 * @param bid         the highest bid, or the opening bid while nobody bid
 * @param bidder      the player of the highest bid; empty while nobody bid or when the guild bid last
 * @param bidderName  that player's name then
 * @param bidders     every player who bid on it (for the morning report)
 * @param guild       the rival guild bidding against the players
 * @param limit       the most the guild pays
 * @param guildBid    the guild bid last ({@code bid} is the guild's)
 * @param answeredDay the last morning the guild answered
 * @param ended       the auction is over (the winner is {@code bidder}, or the guild when it is empty)
 * @param delivered   the item was handed to the winning player (always true when the guild won)
 */
public record AuctionLot(String item, long value, long startDay, long endDay, long bid, Optional<UUID> bidder, String bidderName,
		List<UUID> bidders, Identifier guild, long limit, boolean guildBid, long answeredDay, boolean ended, boolean delivered) {
	public static final Codec<AuctionLot> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("item").forGetter(AuctionLot::item),
			Codec.LONG.fieldOf("value").forGetter(AuctionLot::value),
			Codec.LONG.fieldOf("start_day").forGetter(AuctionLot::startDay),
			Codec.LONG.fieldOf("end_day").forGetter(AuctionLot::endDay),
			Codec.LONG.fieldOf("bid").forGetter(AuctionLot::bid),
			UUIDUtil.CODEC.optionalFieldOf("bidder").forGetter(AuctionLot::bidder),
			Codec.STRING.optionalFieldOf("bidder_name", "").forGetter(AuctionLot::bidderName),
			UUIDUtil.CODEC.listOf().optionalFieldOf("bidders", List.of()).forGetter(AuctionLot::bidders),
			Identifier.CODEC.fieldOf("guild").forGetter(AuctionLot::guild),
			Codec.LONG.fieldOf("limit").forGetter(AuctionLot::limit),
			Codec.BOOL.optionalFieldOf("guild_bid", false).forGetter(AuctionLot::guildBid),
			Codec.LONG.optionalFieldOf("answered_day", Long.MIN_VALUE).forGetter(AuctionLot::answeredDay),
			Codec.BOOL.optionalFieldOf("ended", false).forGetter(AuctionLot::ended),
			Codec.BOOL.optionalFieldOf("delivered", false).forGetter(AuctionLot::delivered)
	).apply(i, AuctionLot::new));

	public AuctionLot {
		bidders = List.copyOf(bidders);
	}

	/** A new lot: nobody bid yet. */
	public static AuctionLot open(String item, long value, long startDay, long endDay, long startBid, Identifier guild, long limit) {
		return new AuctionLot(item, value, startDay, endDay, startBid, Optional.empty(), "", List.of(), guild, limit, false, startDay, false, false);
	}

	/** Somebody (a player or the guild) bid. */
	public boolean anyBid() {
		return bidder.isPresent() || guildBid;
	}

	/** A player bid {@code amount}. */
	public AuctionLot withPlayerBid(UUID player, String name, long amount) {
		List<UUID> all = new ArrayList<>(bidders);
		if (!all.contains(player)) all.add(player);
		return new AuctionLot(item, value, startDay, endDay, amount, Optional.of(player), name, all, guild, limit, false, answeredDay, ended, delivered);
	}

	/** The guild bid {@code amount} on the morning {@code day}. */
	public AuctionLot withGuildBid(long amount, long day) {
		return new AuctionLot(item, value, startDay, endDay, amount, Optional.empty(), "", bidders, guild, limit, true, day, ended, delivered);
	}

	/** The guild looked at the lot on the morning {@code day} (and did not bid). */
	public AuctionLot answered(long day) {
		return new AuctionLot(item, value, startDay, endDay, bid, bidder, bidderName, bidders, guild, limit, guildBid, day, ended, delivered);
	}

	/** The auction is over; the guild's win needs no handing over. */
	public AuctionLot end() {
		return new AuctionLot(item, value, startDay, endDay, bid, bidder, bidderName, bidders, guild, limit, guildBid, answeredDay, true, bidder.isEmpty());
	}

	public AuctionLot handedOver() {
		return new AuctionLot(item, value, startDay, endDay, bid, bidder, bidderName, bidders, guild, limit, guildBid, answeredDay, ended, true);
	}
}
