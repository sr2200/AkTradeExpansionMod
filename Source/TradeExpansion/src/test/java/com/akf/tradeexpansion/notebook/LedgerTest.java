package com.akf.tradeexpansion.notebook;

import com.akf.tradeexpansion.core.LedgerMath;
import com.akf.tradeexpansion.development.MerchantCrest;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** T: the saved merchant's ledgers ({@code ak_trade_expansion:ledger}). */
class LedgerTest {
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	private static final Identifier WHEAT = Identifier.parse("minecraft:wheat"), BREAD = Identifier.parse("minecraft:bread");

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static Ledger parse(JsonElement json) {
		return Ledger.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	private static Ledger parse(String json) {
		return parse(JsonParser.parseString(json));
	}

	private static Ledger again(Ledger data) {
		return parse(Ledger.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow());
	}

	@Test
	void roundTrip() {
		Ledger data = parse("{}");
		Ledger.Book b = data.book(A);
		b.basis.put(WHEAT, new LedgerMath.Basis(12, 80));
		b.basis(BREAD); // nothing bought: not worth saving
		LedgerMath.GoodsLine line = new LedgerMath.GoodsLine(WHEAT.toString(), 3, 21, 4);
		b.days.put(7L, new LedgerMath.Day(7, 21, 80, 4, 50, -30, 2, List.of(line)));
		b.reportedDay = 7;
		b.reportedStockMoves = 9;
		b.reportOff = true;
		b.notes.add(new Ledger.PriceNote(3, 6, List.of(new Ledger.NotePrice(WHEAT, 8, -1))));
		b.seen.add(BREAD);
		b.volume = 5_000;
		b.requests = 8;
		b.markets.add(3L);
		b.rank = 2;
		b.shopTakings = 120;
		b.shopCustomerItems = 6;
		b.setCrest(new MerchantCrest.Crest(DyeColor.RED, BannerPatternLayers.EMPTY));

		Ledger.Book c = again(data).find(A);
		assertEquals(Set.of(WHEAT), c.basis.keySet());
		assertEquals(12, c.basis(WHEAT).items());
		assertEquals(80, c.basis(WHEAT).cost());
		LedgerMath.Day day = c.days().getFirst();
		assertEquals(7, day.day());
		assertEquals(21, day.sales());
		assertEquals(80, day.purchases());
		assertEquals(4, day.profit());
		assertEquals(50, day.quests());
		assertEquals(-30, day.staff());
		assertEquals(2, day.trades());
		assertEquals(List.of(line), List.copyOf(day.goods()));
		assertEquals(7, c.reportedDay);
		assertEquals(9, c.reportedStockMoves);
		assertTrue(c.reportOff());
		assertEquals(b.notes(), c.notes());
		assertEquals(Set.of(BREAD), c.seen());
		assertEquals(5_000, c.volume());
		assertEquals(8, c.requests());
		assertTrue(c.tradedAt(3));
		assertEquals(1, c.marketCount());
		assertEquals(2, c.rank());
		assertEquals(120, c.shopTakings());
		assertEquals(6, c.shopCustomerItems());
		assertEquals(b.crest(), c.crest());
	}

	/** W: a ledger from before v1.09 starts the encyclopedia and the volume from what it still knows. */
	@Test
	void olderLedgersStartFromWhatTheyKnow() {
		Ledger.Book b = parse("""
				{"players": [{"uuid": [0, 0, 0, 10],
				"basis": [{"goods": "minecraft:wheat", "items": 4, "cost": 20}],
				"days": [{"day": 1, "sales": 30, "purchases": 20, "goods": [{"goods": "minecraft:bread"}, {"goods": "Not An Id"}]},
				{"day": 2, "sales": 5}]}]}""").find(A);
		assertEquals(Set.of(WHEAT, BREAD), b.seen());
		assertEquals(55, b.volume());
		assertEquals(Long.MIN_VALUE, b.reportedDay);
		assertEquals(-1, b.reportedStockMoves);
		assertFalse(b.reportOff());
		assertEquals(0, b.rank());
		assertNull(b.crest());
	}

	/** An encyclopedia that is saved and empty stays empty. */
	@Test
	void anEmptyEncyclopediaIsNotStartedAgain() {
		Ledger data = parse("{}");
		data.book(A).basis.put(WHEAT, new LedgerMath.Basis(1, 5));
		assertTrue(again(data).find(A).seen().isEmpty());
		assertNull(data.find(UUID.fromString("00000000-0000-0000-0000-00000000000b")));
	}

	@Test
	void oldDaysAreDropped() {
		Ledger.Book b = parse("{}").book(A);
		for (long d = 1; d <= 10; d++) b.day(d, 7);
		assertEquals(List.of(3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L), b.days().stream().map(LedgerMath.Day::day).toList());
		b.day(5, 7); // the clock was set back
		assertEquals(5, b.days().getLast().day());
	}
}
