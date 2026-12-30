package com.akf.tradeexpansion.trade;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

/** Result codes of a trade (design A-4 / B-5). */
public enum TradeResult {
	SUCCESS,
	INVALID_REQUEST,
	TOO_FAR,
	CREATIVE_NOT_ALLOWED,
	NOT_AVAILABLE,
	INSUFFICIENT_STOCK,
	INSUFFICIENT_FUNDS,
	INSUFFICIENT_ITEMS,
	INVENTORY_FULL,
	STOCK_FULL,
	PRICE_CHANGED,
	/** Card payment chosen without a valid card (E-8). Appended last: ordinals are sent over the network. */
	CARD_INVALID,
	/** M (v0.29): a 3-star request needs a better reputation with the market. */
	REPUTATION_TOO_LOW,
	/** J-2 (v0.35): another player already took the cargo crate of the transport request. */
	CARGO_TAKEN,
	/** J-2: no cargo crate for this market in the inventory. */
	NO_CARGO,
	/** J-2: the only crates for this market are past their deadline. */
	CARGO_EXPIRED,
	/** N (v0.38): the market lacks the development points for the facility. */
	NOT_ENOUGH_POINTS,
	/** N-5: development.maxConcurrentBuilds facilities are already under construction. */
	BUILD_LIMIT,
	/** N-5: no free, flat place around the market. */
	NO_SITE,
	/** N-5: the building site stake stands where the building cannot be built. */
	MARKER_BLOCKED,
	/** N-4: the facility is already built or under construction. */
	ALREADY_BUILT,
	/** N-2: no wanted materials in the inventory (or the facility has all it needs). */
	NOTHING_TO_DONATE,
	/** N-5: the player already carries a building site stake. */
	HAS_MARKER,
	/** N-4: the building's structure file is missing from the data packs. */
	NO_TEMPLATE,
	/** N-2 (v0.42, development.requireMaterials): not all wanted materials are donated yet. */
	MATERIALS_MISSING,
	/** Q (v0.48): staff.maxPerPlayer employees are already hired. */
	STAFF_LIMIT,
	/** Q: the carrier is on the way; it can be dismissed or have its goods taken back only at its home market. */
	STAFF_AWAY,
	/** Q: the action needs the employee's home market. */
	STAFF_NOT_HOME,
	/** N-4: minting needs a completed mint at the market. */
	NO_MINT,
	/** N-4 / E-2: minting that metal is off (currency.allowMinting / allowIronMinting). */
	MINTING_DISABLED,
	/** A-4 (v0.77): the open screen's market was deleted ({@code market delete}). */
	MARKET_GONE,
	/** N-11 (v0.86): only a completed building can be raised to the next level. */
	NOT_BUILT,
	/** N-11: the building is at its top level already. */
	MAX_LEVEL,
	/** C-8 (v1.08): the coach does not take a player carrying a cargo crate. */
	CARRYING_CARGO,
	/** C-8: the player rode the coach a moment ago (freight.coachCooldownSeconds). */
	COOLDOWN,
	/** C-8: no place to stand at the destination's station. */
	NO_ARRIVAL,
	/** C-8: the player is riding something (a horse, a minecart...). */
	RIDING,
	/** N-13 (v1.13): the look of the held item (a blueprint) cannot be used for this building; the chat says why. */
	LOOK_REFUSED,
	/** Q-6 (v1.12): an employee cannot stand where the player is (outside the market, or no floor / no room). */
	STAFF_NO_PLACE,
	/** AB-2 (v1.35): an adventure request reported before it was done. */
	NOT_DONE_YET,
	/** AB-17 (v1.58): another player already escorts the trader of this request. */
	ESCORT_TAKEN,
	/** AE (v1.59): the player's own bid leads the auction already. */
	AUCTION_LEADING,
	/** AF: the merchant's rank is too low to found a company. */
	COMPANY_RANK,
	/** AF: no name was given. */
	COMPANY_NAME,
	/** AF: no company can be at this market (a settlement that is no village yet). */
	COMPANY_PLACE,
	/** AF: as many branches as the merchant's rank allows. */
	COMPANY_LIMIT,
	/** AF: the company has no branch at this market. */
	COMPANY_NO_BRANCH,
	/** AF: the company's funds do not hold that much. */
	COMPANY_FUNDS,
	/** AF: no banner in the hand, and no crest on a building. */
	COMPANY_NO_BANNER,
	/** AF-10: the hall is for a company of the third rank with its headquarters at the market. */
	COMPANY_HALL,
	/** AF-10: the statue is for a company of the top rank. */
	COMPANY_STATUE;

	public static final StreamCodec<ByteBuf, TradeResult> STREAM_CODEC =
			ByteBufCodecs.VAR_INT.map(i -> values()[i], TradeResult::ordinal);

	public String translationKey() {
		return "trade.ak_trade_expansion.result." + name().toLowerCase(Locale.ROOT);
	}
}
