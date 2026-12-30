package com.akf.tradeexpansion.company;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The saved form of the companies (design AF-7, {@code ak_trade_expansion:companies}). */
class CompanyDataTest {
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static CompanyData parse(JsonElement json) {
		return CompanyData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	@Test
	void roundTrip() {
		CompanyData data = new CompanyData();
		CompanyData.Company c = new CompanyData.Company(A, "Steve", "暁商会", 12);
		c.funds = 345;
		c.headquarters = 7;
		c.lastUpkeep = 80;
		c.branches.add(new CompanyData.Branch(7, 1000, 0));
		CompanyData.Branch b = new CompanyData.Branch(9, 2000, 4000);
		b.points = 12.5;
		b.day = 12;
		b.today = 3.5;
		b.closed = true;
		b.bestTier = 2;
		c.branches.add(b);
		data.companies.put(A, c);

		CompanyData.Company again = parse(CompanyData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow()).find(A);
		assertEquals("暁商会", again.name());
		assertEquals("Steve", again.ownerName);
		assertEquals(345, again.funds());
		assertEquals(7, again.headquarters());
		assertEquals(12, again.upkeepDay);
		assertEquals(80, again.lastUpkeep);
		assertNull(again.crest());
		assertEquals(1, again.others());
		CompanyData.Branch b2 = again.branch(9);
		assertEquals(12.5, b2.points);
		assertEquals(2000, b2.pointsTime);
		assertEquals(3.5, b2.today(12));
		assertEquals(0, b2.today(13));
		assertEquals(4000, b2.paid);
		assertTrue(b2.closed());
		assertEquals(2, b2.bestTier);
	}

	/** Only the ids are needed: everything else has a default (F-1). */
	@Test
	void missingFieldsHaveDefaults() {
		assertTrue(parse(JsonParser.parseString("{}")).all().isEmpty());
		CompanyData.Company c = parse(JsonParser.parseString("{\"companies\": [{\"owner\": [0, 0, 0, 10], \"branches\": [{\"market\": 3}]}]}")).find(A);
		assertEquals(0, c.funds());
		assertEquals(-1, c.headquarters());
		assertFalse(c.branch(3).closed());
	}
}
