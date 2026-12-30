package com.akf.tradeexpansion.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

class VillageWorkMathTest {
	@Test
	void workSumsTheLevelsOfMatchingProfessions() {
		Map<String, Integer> levels = Map.of("farmer", 7, "fisherman", 2, "nitwit", 3);
		assertEquals(7, VillageWorkMath.work(levels, "wheat"));
		assertEquals(2, VillageWorkMath.work(levels, "cod"));
		assertEquals(0, VillageWorkMath.work(levels, "diamond"));
		// iron_axe comes from two professions
		assertEquals(5, VillageWorkMath.work(Map.of("weaponsmith", 2, "toolsmith", 3), "iron_axe"));
	}

	@Test
	void restockGrowsUpToTheCap() {
		assertEquals(1.0, VillageWorkMath.restockMultiplier(0, 0.1, 1.0), 1e-9);
		assertEquals(1.3, VillageWorkMath.restockMultiplier(3, 0.1, 1.0), 1e-9);
		assertEquals(2.0, VillageWorkMath.restockMultiplier(30, 0.1, 1.0), 1e-9);
		assertEquals(1.0, VillageWorkMath.restockMultiplier(5, 0, 1.0), 1e-9);
	}

	@Test
	void traitIsTheFamilyWithTheMostWork() {
		assertEquals("", VillageWorkMath.trait(Map.of("farmer", 5)));
		assertEquals("farm", VillageWorkMath.trait(Map.of("farmer", 4, "butcher", 2)));
		assertEquals("smith", VillageWorkMath.trait(Map.of("farmer", 6, "armorer", 3, "toolsmith", 4)));
		assertEquals("farm", VillageWorkMath.trait(Map.of("farmer", 6, "fisherman", 6))); // a tie: the first
	}

	@Test
	void priceAndExtraGoods() {
		assertEquals(0.9, VillageWorkMath.priceMultiplier(10, 0.01, 0.15), 1e-9);
		assertEquals(0.85, VillageWorkMath.priceMultiplier(40, 0.01, 0.15), 1e-9);
		assertEquals(1.0, VillageWorkMath.priceMultiplier(0, 0.01, 0.15), 1e-9);
		assertEquals(2, VillageWorkMath.extraGoods(Map.of("armorer", 1, "toolsmith", 1, "nitwit", 4), 3));
		assertEquals(3, VillageWorkMath.extraGoods(Map.of("armorer", 5), 3));
		assertEquals(0, VillageWorkMath.extraGoods(Map.of("armorer", 5), 0));
	}

	@Test
	void shopping() {
		assertEquals(4.0, VillageWorkMath.shoppingPerDay(20, "bread", 1.0), 1e-9);
		assertEquals(0.0, VillageWorkMath.shoppingPerDay(20, "diamond", 1.0), 1e-9);
		assertEquals(0.0, VillageWorkMath.shoppingPerDay(0, "bread", 1.0), 1e-9);
		// 2 a day, H = 2, tau = 128: exp(4 / (ln 2 × 128))
		assertEquals(Math.exp(4 / (Math.log(2) * 128)), VillageWorkMath.shoppingPriceMultiplier(2, 2, 128, 0.2), 1e-9);
		assertEquals(1.2, VillageWorkMath.shoppingPriceMultiplier(4, 2, 32, 0.2), 1e-9); // capped
		assertEquals(1.0, VillageWorkMath.shoppingPriceMultiplier(0, 2, 32, 0.2), 1e-9);
		assertEquals(6.0, VillageWorkMath.shoppingRestock(8, 2), 1e-9);
		assertEquals(2.0, VillageWorkMath.shoppingRestock(8, 10), 1e-9);
	}

	@Test
	void transport() {
		assertEquals(20, VillageWorkMath.transportCapacity(20, 1.0, 64));
		assertEquals(64, VillageWorkMath.transportCapacity(100, 1.0, 64));
		assertEquals(0, VillageWorkMath.transportCapacity(0, 1.0, 64));
		var plan = VillageWorkMath.plan(java.util.List.of(new VillageWorkMath.Load(0, 5), new VillageWorkMath.Load(1, 12), new VillageWorkMath.Load(2, 8)), 18);
		assertEquals(java.util.List.of(new VillageWorkMath.Load(1, 12), new VillageWorkMath.Load(2, 6)), plan);
		assertEquals(java.util.List.of(), VillageWorkMath.plan(java.util.List.of(new VillageWorkMath.Load(0, 5)), 0));
		assertEquals(-1, VillageWorkMath.partnerIndex(5, 1, 0));
		assertEquals(0, VillageWorkMath.partnerIndex(5, 1, 1));
		assertEquals(0, VillageWorkMath.partnerIndex(5, 1, 3)); // (5 + 1) % 3
		assertEquals(1, VillageWorkMath.partnerIndex(6, 1, 5)); // at most 3 partners
	}

	@Test
	void shortageSkip() {
		assertEquals(0.0, VillageWorkMath.shortageSkipChance(1.0), 1e-9);
		assertEquals(0.5, VillageWorkMath.shortageSkipChance(2.0), 1e-9);
		// v2.08: the weight of the good: a quarter as often, on top of the villagers' work; 0 = never
		assertEquals(0.0, VillageWorkMath.shortageSkipChance(1.0, 1.0), 1e-9);
		assertEquals(0.75, VillageWorkMath.shortageSkipChance(1.0, 0.25), 1e-9);
		assertEquals(0.875, VillageWorkMath.shortageSkipChance(2.0, 0.25), 1e-9);
		assertEquals(1.0, VillageWorkMath.shortageSkipChance(1.0, 0.0), 1e-9);
	}
}
