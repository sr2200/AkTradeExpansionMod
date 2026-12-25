package com.akf.tradeexpansion.core;

import com.akf.tradeexpansion.core.AntiqueMath.Deal;
import com.akf.tradeexpansion.core.AntiqueMath.Piece;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AntiqueMathTest {
	private static Deal deal(int limit, Piece... pieces) {
		return AntiqueMath.deal(List.of(pieces), 3, 1.5, limit);
	}

	@Test
	void singlesBringTheirValue() {
		Deal d = deal(6, new Piece(0, 0, 0, 100.9), new Piece(1, 0, 1, 200), new Piece(2, 1, 2, 300));
		assertEquals(3, d.pieces().size());
		assertEquals(0, d.sets()); // two ages make no set
		assertEquals(600, d.price());
	}

	@Test
	void aSetBringsMore() {
		Deal d = deal(6, new Piece(0, 0, 0, 100), new Piece(1, 0, 1, 200), new Piece(2, 0, 2, 300), new Piece(3, 0, 0, 80));
		assertEquals(1, d.sets());
		assertEquals(4, d.pieces().size());
		assertEquals(900 + 80, d.price()); // the better goblet is in the set
	}

	@Test
	void theSameKindIsNoSet() {
		Deal d = deal(6, new Piece(0, 0, 0, 100), new Piece(0, 0, 0, 100), new Piece(0, 0, 0, 100));
		assertEquals(0, d.sets());
		assertEquals(300, d.price());
	}

	@Test
	void theLimitTakesTheBestSetFirst() {
		List<Piece> pieces = new ArrayList<>();
		for (int age = 0; age < 2; age++) {
			for (int kind = 0; kind < 3; kind++) pieces.add(new Piece(age * 3 + kind, age, kind, age == 0 ? 100 : 200));
		}
		Deal d = AntiqueMath.deal(pieces, 3, 1.5, 4);
		assertEquals(1, d.sets());
		assertEquals(4, d.pieces().size());
		assertEquals(900 + 100, d.price());
		Deal two = AntiqueMath.deal(pieces, 3, 1.5, 2); // no room for a set
		assertEquals(0, two.sets());
		assertEquals(400, two.price());
	}

	@Test
	void nothingToBuy() {
		assertTrue(deal(0, new Piece(0, 0, 0, 100)).pieces().isEmpty());
		assertTrue(deal(6).pieces().isEmpty());
		assertTrue(deal(6, new Piece(0, 0, 0, 0.5)).pieces().isEmpty()); // worth nothing: stays with the player
	}

	@Test
	void aSetNeverBringsLess() {
		Deal d = AntiqueMath.deal(List.of(new Piece(0, 0, 0, 100), new Piece(1, 0, 1, 100), new Piece(2, 0, 2, 100)), 3, 0.5, 6);
		assertEquals(300, d.price());
	}
}
