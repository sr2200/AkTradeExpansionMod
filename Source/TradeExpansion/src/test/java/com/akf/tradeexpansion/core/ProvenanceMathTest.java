package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProvenanceMathTest {
	@Test
	void farFindsSellForMore() {
		assertEquals(1.0, ProvenanceMath.multiplier(0, 0.25, 1.5), 1e-9);
		assertEquals(1.05, ProvenanceMath.multiplier(200, 0.25, 1.5), 1e-9);
		assertEquals(1.25, ProvenanceMath.multiplier(1000, 0.25, 1.5), 1e-9);
		assertEquals(1.5, ProvenanceMath.multiplier(5000, 0.25, 1.5), 1e-9); // capped
		assertEquals(1.5, ProvenanceMath.multiplier(-1, 0.25, 1.5), 1e-9); // another dimension
		assertEquals(1.0, ProvenanceMath.multiplier(1000, -1, 1.5), 1e-9);
		assertEquals(1.0, ProvenanceMath.multiplier(1000, 0.25, 0.5), 1e-9); // a cap under 1 is 1
	}

	@Test
	void theExtraIsRoundedDown() {
		assertEquals(50, ProvenanceMath.extra(100, 1.5, 1));
		assertEquals(5, ProvenanceMath.extra(100, 1.05, 1));
		assertEquals(10, ProvenanceMath.extra(100, 1.05, 2));
		assertEquals(0, ProvenanceMath.extra(100, 1.0, 1));
		assertEquals(0, ProvenanceMath.extra(0, 1.5, 1));
		assertEquals(0, ProvenanceMath.extra(9, 1.1, 1));
	}
}
