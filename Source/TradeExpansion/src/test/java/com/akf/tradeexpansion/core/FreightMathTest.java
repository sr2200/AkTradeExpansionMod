package com.akf.tradeexpansion.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FreightMathTest {
	@Test
	void sellFeeRoundsUpAndNeverExceedsTheTotal() {
		assertEquals(50, FreightMath.sellFee(1000, 0.05));
		assertEquals(1, FreightMath.sellFee(3, 0.05)); // 0.15 → 1
		assertEquals(0, FreightMath.sellFee(1000, 0));
		assertEquals(0, FreightMath.sellFee(0, 0.05));
		assertEquals(5, FreightMath.sellFee(5, 1.5)); // capped at the total
	}

	@Test
	void distanceFareFromTheBaseAndTheDistance() {
		assertEquals(120, FreightMath.distanceFare(1000, 20, 10, false, 0.5));
		assertEquals(60, FreightMath.distanceFare(1000, 20, 10, true, 0.5)); // railway
		assertEquals(20, FreightMath.distanceFare(0, 20, 10, false, 0.5));
		assertEquals(46, FreightMath.distanceFare(255, 20, 10, false, 0.5)); // 45.5 → 46
		assertEquals(0, FreightMath.distanceFare(1000, 0, 0, false, 0.5));
	}

	@Test
	void cargoFareIsAShareOfTheValue() {
		assertEquals(100, FreightMath.cargoFare(1000, 0.1));
		assertEquals(1, FreightMath.cargoFare(5, 0.1));
		assertEquals(0, FreightMath.cargoFare(0, 0.1));
		assertEquals(0, FreightMath.cargoFare(1000, 0));
	}
}
