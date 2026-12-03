package com.akf.tradeexpansion.development;

import com.akf.tradeexpansion.data.FacilityDefinition;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Facility kinds as ids (design N-12, v0.98): this mod's kinds keep their saved names, other mods' kinds are added by data. */
class FacilityKindTest {
	@Test
	void builtInKindsKeepTheirNames() {
		assertEquals(23, FacilityKind.builtIns().size());
		assertSame(FacilityKind.PARK, FacilityKind.byName("park"));
		assertSame(FacilityKind.PARK, FacilityKind.byName("ak_trade_expansion:park"));
		assertEquals("park", FacilityKind.PARK.getSerializedName());
		assertEquals("facility.ak_trade_expansion.park", FacilityKind.PARK.translationKey());
		assertEquals(FacilitySignLook.PARK, FacilityKind.PARK.signLook());
		assertNull(FacilityKind.byName("castle"), "a bare name that is not one of this mod's kinds");
		for (FacilityKind kind : FacilityKind.builtIns()) {
			assertNotEquals(FacilitySignLook.OTHER, kind.signLook(), kind + " has no sign look of its own");
		}
	}

	@Test
	void otherModsKindsAreSavedByTheirId() {
		FacilityKind florist = FacilityKind.byName("test_mod:florist");
		assertNotNull(florist);
		assertSame(florist, FacilityKind.of(Identifier.parse("test_mod:florist")));
		assertFalse(florist.isBuiltIn());
		assertEquals("test_mod:florist", florist.getSerializedName());
		assertEquals("facility.test_mod.florist", florist.translationKey());
		assertEquals("facility.test_mod.florist", FacilityKind.translationKey("test_mod:florist"));
		assertEquals(FacilitySignLook.OTHER, florist.signLook());
		var json = FacilityKind.CODEC.encodeStart(JsonOps.INSTANCE, florist).getOrThrow();
		assertSame(florist, FacilityKind.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
	}

	@Test
	void defineSetsOnlyOtherModsKinds() {
		FacilityKind kind = FacilityKind.define(Identifier.parse("test_mod:stall"), 2, FacilityKind.Perk.REPUTATION, "quest");
		assertEquals(2, kind.effects());
		assertEquals("quest", kind.tab());
		FacilityKind.define(Identifier.parse("test_mod:stall"), 5, null, "nowhere");
		assertEquals(2, kind.effects(), "effects are 0..2");
		assertEquals("town", kind.tab(), "an unknown tab is the development tab");
		FacilityKind.define(FacilityKind.BANK.id(), 0, FacilityKind.Perk.NONE, "town");
		assertEquals("bank", FacilityKind.BANK.tab(), "this mod's kinds keep their own");
		assertEquals(1, FacilityKind.BANK.effects());
	}

	@Test
	void definitionReadsTheBonus() {
		FacilityDefinition def = FacilityDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
				{"kind": "test_mod:florist", "icon": "minecraft:poppy", "cost": 2500, "structure": "test_mod:florist",
				 "effects": 2, "perk": "development", "tab": "quest",
				 "bonus": {"price_modifiers": [{"goods": "test_mod:any_flower", "multiplier": 1.25}],
				           "goods": ["test_mod:cut_rose"], "extra_goods": 2,
				           "requests": [{"kind": "test_mod:flower", "chance_multiplier": 2.0, "extra_slots": 1}]}}
				""")).getOrThrow();
		assertEquals(Identifier.parse("test_mod:florist"), def.structureId());
		assertEquals(2, def.effects());
		assertEquals(FacilityKind.Perk.DEVELOPMENT, def.perk());
		assertEquals(1.25, def.bonus().priceMultiplier(Identifier.parse("test_mod:any_flower"), Identifier.parse("minecraft:poppy")), 1e-9);
		assertEquals(1.0, def.bonus().priceMultiplier(Identifier.parse("test_mod:other"), Identifier.parse("minecraft:poppy")), 1e-9);
		assertEquals(2, def.bonus().extraGoods());
		assertEquals(1, def.bonus().requests().getFirst().extraSlots());
	}

	@Test
	void oldDefinitionsHaveNoBonus() {
		FacilityDefinition def = FacilityDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
				"{\"kind\": \"park\", \"icon\": \"minecraft:oak_sapling\", \"cost\": 2000, \"structure\": \"park\"}")).getOrThrow();
		assertSame(FacilityKind.PARK, def.kind());
		assertSame(FacilityDefinition.Bonus.NONE.getClass(), def.bonus().getClass());
		assertTrue(def.bonus().priceModifiers().isEmpty());
		assertEquals(Identifier.parse("ak_trade_expansion:park"), def.structureId());
	}
}
