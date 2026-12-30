package com.akf.tradeexpansion.development;

import net.minecraft.util.StringRepresentable;

/**
 * The look of a facility's sign (block state {@code kind} of {@code facility_sign}, design N-4): one per kind of this mod,
 * with the same names as before v0.98, and {@link #OTHER} for the kinds of other mods (N-12). Which facility a sign belongs
 * to is found by its position, not by this.
 */
public enum FacilitySignLook implements StringRepresentable {
	QUEST_HALL("quest_hall"), WAREHOUSE("warehouse"), INN("inn"), BANK("bank"), FOUNTAIN("fountain"), PARK("park"),
	CLOCK_TOWER("clock_tower"), WATCHTOWER("watchtower"), TAVERN("tavern"), MARKET_HALL("market_hall"), HARBOR("harbor"),
	THEATER("theater"), HOT_SPRING("hot_spring"), FESTIVAL("festival"), MINT("mint"), STATION("station"), APPRAISER("appraiser"),
	WHOLESALER("wholesaler"), GUILD_HALL("guild_hall"), CHAPEL("chapel"), TOWN_HALL("town_hall"), WORKSHOP("workshop"),
	SCHOOL("school"), MUSEUM("museum"), COMPANY_HALL("company_hall"),
	/** N-12: a kind of another mod. */
	OTHER("other");

	private final String name;

	FacilitySignLook(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	public static FacilitySignLook byName(String name) {
		for (FacilitySignLook look : values()) {
			if (look.name.equals(name)) return look;
		}
		return OTHER;
	}
}
