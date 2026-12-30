package com.akf.tradeexpansion.advancement;

import java.util.Set;

/**
 * Event names of {@link TradeEventTrigger} (design R), used by data/ak_trade_expansion/advancement/*.json. Kept free of
 * Minecraft classes so the tests can check the bundled advancements against them.
 */
public interface AdvancementEvents {
	/** A buy or sell; value: the total in copper. */
	String TRADE = "trade";
	/** A buy; value: trading units bought at once. */
	String BULK_BUY = "bulk_buy";
	/** A sale filled the market's stock (it stops buying the good). */
	String SELL_STOPPED = "sell_stopped";
	/** Sold a good the market is short of. */
	String SHORTAGE_SOLD = "shortage_sold";
	/** Sold a good a rival guild is buying up around this market. */
	String RIVAL_SOLD = "rival_sold";
	/** Value: number of markets the player has traded at. */
	String MARKETS = "markets";
	String TRADE_NETHER = "trade_nether";
	String TRADE_END = "trade_end";
	/** Value: cash plus the bank account, in copper. */
	String WEALTH = "wealth";
	/** Value: the amount deposited. */
	String BANK_DEPOSIT = "bank_deposit";
	String CARD_ISSUED = "card_issued";
	/** Value: the stars of the delivered request. */
	String QUEST_DELIVERED = "quest_delivered";
	String CARGO_DELIVERED = "cargo_delivered";
	/** Value: the reputation level with a market. */
	String REPUTATION = "reputation";
	String DONATED = "donated";
	/** Value: completed buildings of a market the player helped develop. */
	String FACILITIES = "facilities";
	/** Value: kinds of completed buildings of a market the player helped develop. */
	String FACILITY_KINDS = "facility_kinds";
	/** v0.87 (N-11): value: the highest level of a completed building of a market the player helped develop. */
	String FACILITY_LEVEL = "facility_level";
	/** v0.87 (N-11): a building of a market the player helped develop is a tall level 3 (second storey or higher shape). */
	String FACILITY_TALL = "facility_tall";
	/** v0.87 (N-11): value: completed buildings of a market the player helped develop when all of them are level 3, else 0. */
	String FACILITIES_MAX_LEVEL = "facilities_max_level";
	String STAFF_HIRED = "staff_hired";
	/** Value: a carrier's profit on one round trip, after its pay. */
	String STAFF_PROFIT = "staff_profit";
	/** v1.06 (C-5): the player's signpost opened a trade route. */
	String ROUTE_OPENED = "route_opened";
	/** v1.06 (C-6): a cart the player rode opened (or ran again) a railway. */
	String RAILWAY_RUN = "railway_run";
	/** v1.06: value: routes of a market at either end of a route the player opened or ran. */
	String ROUTES = "routes";
	/** W-1: value: the merchant's rank the player rose to (0 apprentice .. 4 great merchant). */
	String RANK = "rank";
	/** W-2: value: goods recorded in the encyclopedia. */
	String ENCYCLOPEDIA = "encyclopedia";
	/** W-2: value: categories of the encyclopedia completed. */
	String ENCYCLOPEDIA_CATEGORIES = "encyclopedia_categories";
	/** W-2: every goods of the encyclopedia is recorded. */
	String ENCYCLOPEDIA_COMPLETE = "encyclopedia_complete";
	/** W-3: sold a specialty; value: its price multiplier for the distance from its origin, in percent. */
	String SPECIALTY_SOLD = "specialty_sold";
	/** W-3 (v1.40): sold a specialty of another dimension (the Nether's or the End's) in the Overworld. */
	String SPECIALTY_OTHER_DIMENSION = "specialty_other_dimension";
	/** AA (v1.31): something sold from the player's shop shelf; value: the shop's takings in total (copper). */
	String SHOP_TAKINGS = "shop_takings";
	/** AA (v1.31): another player bought from the player's shop shelf; value: items other players bought in total. */
	String SHOP_CUSTOMER = "shop_customer";
	/** Y (v1.32): bought guild shares; value: the shares held of that guild after the buy. */
	String SHARES_BOUGHT = "shares_bought";
	/** Y (v1.32): sold guild shares for more than they cost (after the fees); value: the profit of that sale (copper). */
	String STOCK_PROFIT = "stock_profit";
	/** X (v1.33): bought lottery tickets or scratch cards; value: how many at once. */
	String LOTTERY_BOUGHT = "lottery_bought";
	/** X (v1.33): won a prize by cashing a ticket or scratching cards; value: the prize in total (copper). */
	String LOTTERY_WON = "lottery_won";
	/** X (v1.33): won a 1st prize of the draw or of a scratch card. */
	String LOTTERY_FIRST_PRIZE = "lottery_first_prize";
	/** N-14 (v1.34): put the merchant's crest up on a building the player built. */
	String CREST_RAISED = "crest_raised";
	/** AB-4 (v1.35): found a village (founded its market); value: villages the player found in total. */
	String VILLAGE_FOUND = "village_found";
	/** AB-3 (v1.35): defended a village with a market from a raid. */
	String RAID_DEFENDED = "raid_defended";
	/** AB-2 (v1.35): reported an exploration request. */
	String EXPLORED = "explored";
	/** AB-2 (v1.35): reported a bounty request. */
	String BOUNTY_DONE = "bounty_done";
	/** AB-7 (v1.36): delivered goods to a village calling for relief. */
	String RELIEF_GIVEN = "relief_given";
	/** AB-11 (v1.40): sold supplies at a frontier market. */
	String FRONTIER_SUPPLIED = "frontier_supplied";
	/** AB-12 (v1.40): donated pieces to a museum; value: the pieces the museum shows after it. */
	String MUSEUM_DONATED = "museum_donated";
	/** AB-12: completed a collection of a museum (every piece of one kind). */
	String MUSEUM_COLLECTION = "museum_collection";

	/** AD (v1.54): founded a settlement with a permit. */
	String SETTLEMENT_FOUNDED = "settlement_founded";
	/** AD (v1.54): a settlement the player founded became an ordinary market. */
	String SETTLEMENT_GROWN = "settlement_grown";

	/** AF-10 (v2.03): the rank of the player's company (1..4). */
	String COMPANY_RANK = "company_rank";
	/** AF-10: built the company's hall. */
	String COMPANY_HALL = "company_hall";
	/** AF-10: guilds the player's company has beaten in a match; COMPANY_ALL_BEATEN: every one there is. */
	String COMPANY_BEATEN = "company_beaten";
	String COMPANY_ALL_BEATEN = "company_all_beaten";

	Set<String> ALL = Set.of(TRADE, BULK_BUY, SELL_STOPPED, SHORTAGE_SOLD, RIVAL_SOLD, MARKETS, TRADE_NETHER, TRADE_END, WEALTH,
			BANK_DEPOSIT, CARD_ISSUED, QUEST_DELIVERED, CARGO_DELIVERED, REPUTATION, DONATED, FACILITIES, FACILITY_KINDS,
			FACILITY_LEVEL, FACILITY_TALL, FACILITIES_MAX_LEVEL, STAFF_HIRED, STAFF_PROFIT, ROUTE_OPENED, RAILWAY_RUN, ROUTES,
			RANK, ENCYCLOPEDIA, ENCYCLOPEDIA_CATEGORIES, ENCYCLOPEDIA_COMPLETE, SPECIALTY_SOLD, SPECIALTY_OTHER_DIMENSION, SHOP_TAKINGS, SHOP_CUSTOMER,
			SHARES_BOUGHT, STOCK_PROFIT, LOTTERY_BOUGHT, LOTTERY_WON, LOTTERY_FIRST_PRIZE,
			CREST_RAISED,
			VILLAGE_FOUND, RAID_DEFENDED, EXPLORED, BOUNTY_DONE, RELIEF_GIVEN, FRONTIER_SUPPLIED, MUSEUM_DONATED, MUSEUM_COLLECTION,
			SETTLEMENT_FOUNDED, SETTLEMENT_GROWN, COMPANY_RANK, COMPANY_HALL, COMPANY_BEATEN, COMPANY_ALL_BEATEN);
}
