package com.akf.tradeexpansion.company;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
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
		b.policy = Identifier.parse("ak_trade_expansion:food");
		b.policyDay = 11;
		b.trendPeriod = 4;
		c.rank = 3;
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
		assertEquals(b.policy, b2.policy());
		assertEquals(11, b2.policyDay);
		assertEquals(4, b2.trendPeriod);
		assertEquals(3, again.rank());
	}

	/** AF-5: the match, its result and what it leaves behind. */
	@Test
	void matchesRoundTrip() {
		Identifier guild = Identifier.parse("ak_trade_expansion:harvest"), food = Identifier.parse("ak_trade_expansion:food");
		CompanyData data = new CompanyData();
		CompanyData.Company c = new CompanyData.Company(A, "Steve", "暁商会", 12);
		c.matches.current = new CompanyData.Match(guild, 7, 1_500, 500, 90_000);
		c.matches.current.length = 168_000;
		c.matches.current.score = -20;
		c.matches.lastDay = 3;
		c.matches.rollDay = 4;
		c.matches.won = 2;
		c.matches.lost = 1;
		c.matches.beaten.add(guild);
		c.matches.ended = new CompanyData.Ended(guild, CompanyData.Outcome.LOST, 0);
		data.companies.put(A, c);
		data.truces.add(new CompanyData.Truce(guild, 7, 19));
		data.nextTrends.add(new CompanyData.NextTrend(7, food, true));

		CompanyData again = parse(CompanyData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow());
		CompanyData.Matches m = again.find(A).matches();
		assertEquals(1_500, m.current().goal());
		assertEquals(500, m.current().fee());
		assertEquals(-20, m.current().score());
		assertTrue(m.current().accepted());
		assertEquals(90_000, m.current().end);
		assertEquals(3, m.lastDay);
		assertEquals(4, m.rollDay);
		assertEquals(2, m.won());
		assertEquals(1, m.lost());
		assertEquals(java.util.List.of(guild), m.beaten());
		assertEquals(c.matches.ended, m.ended);
		assertEquals(data.truces, again.truces);
		assertEquals(data.nextTrends, again.nextTrends);
	}

	/** Only the ids are needed: everything else has a default (F-1). */
	@Test
	void missingFieldsHaveDefaults() {
		assertTrue(parse(JsonParser.parseString("{}")).all().isEmpty());
		CompanyData.Company c = parse(JsonParser.parseString("{\"companies\": [{\"owner\": [0, 0, 0, 10], \"branches\": [{\"market\": 3}]}]}")).find(A);
		assertEquals(0, c.funds());
		assertEquals(-1, c.headquarters());
		assertFalse(c.branch(3).closed());
		assertNull(c.matches().current());
		assertEquals(1, c.rank());
		assertNull(c.branch(3).policy());
	}
}
