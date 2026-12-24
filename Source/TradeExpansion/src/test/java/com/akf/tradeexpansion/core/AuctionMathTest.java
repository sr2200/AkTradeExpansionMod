package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AuctionMathTest {
	@Test
	void parsesItemsWithAndWithoutEnchantments() {
		AuctionMath.Spec elytra = AuctionMath.parse("minecraft:elytra=6000");
		assertEquals("minecraft:elytra", elytra.item());
		assertEquals("", elytra.enchantment());
		assertEquals(6000, elytra.value());
		assertEquals("minecraft:elytra", elytra.key());
		AuctionMath.Spec book = AuctionMath.parse(" minecraft:enchanted_book # minecraft:mending = 1500 ");
		assertEquals("minecraft:enchanted_book", book.item());
		assertEquals("minecraft:mending", book.enchantment());
		assertEquals(1500, book.value());
		assertEquals("minecraft:enchanted_book#minecraft:mending", book.key());
		assertNull(AuctionMath.parse("minecraft:elytra"));
		assertNull(AuctionMath.parse("minecraft:elytra="));
		assertNull(AuctionMath.parse("=100"));
		assertNull(AuctionMath.parse("minecraft:elytra=0"));
		assertNull(AuctionMath.parse("minecraft:elytra=abc"));
		assertNull(AuctionMath.parse("minecraft:enchanted_book#=100"));
		assertNull(AuctionMath.parse(null));
	}

	@Test
	void bidsRiseByTheRaise() {
		assertEquals(3000, AuctionMath.startBid(6000, 0.5));
		assertEquals(1, AuctionMath.startBid(1, 0.1));
		assertEquals(3000, AuctionMath.nextBid(3000, false, 0.1));
		assertEquals(3300, AuctionMath.nextBid(3000, true, 0.1));
		assertEquals(2, AuctionMath.nextBid(1, true, 0.1)); // at least 1 copper more
		assertEquals(101, AuctionMath.nextBid(100, true, 0));
	}

	@Test
	void theGuildAnswersUpToItsLimit() {
		assertEquals(5400, AuctionMath.rivalLimit(6000, 0.9, 1.5, 0));
		assertEquals(9000, AuctionMath.rivalLimit(6000, 0.9, 1.5, 1.0));
		assertEquals(7200, AuctionMath.rivalLimit(6000, 1.5, 0.9, 0.5)); // min and max swapped
		assertEquals(3300, AuctionMath.rivalAnswer(5400, 3000, 0.1));
		assertEquals(5390, AuctionMath.rivalAnswer(5400, 4900, 0.1));
		assertEquals(-1, AuctionMath.rivalAnswer(5400, 5000, 0.1)); // 5500 is over the limit
	}

	@Test
	void daysLeftCountTheMorningsBeforeTheEnd() {
		assertEquals(2, AuctionMath.daysLeft(13, 10));
		assertEquals(0, AuctionMath.daysLeft(11, 10));
		assertEquals(0, AuctionMath.daysLeft(9, 10));
	}
}
