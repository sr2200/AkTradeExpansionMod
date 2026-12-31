package com.akf.tradeexpansion.staff;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Saved form of an employee (design Q, F-1): round trip, and fields missing from older saves take their defaults. */
class EmployeeCodecTest {
	private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@Test
	void roundTrip() {
		Employee e = Employee.hire(7, OWNER, "Alex", Employee.Role.CARRIER, 3, Identifier.parse("ak_trade_expansion:iron_ingot"), 9, 16, 60, 55,
				24_000, 24_000);
		e.purse = 1234;
		e.stock = 12;
		e.cargoCost = 700;
		e.phase = Employee.Phase.OUTBOUND;
		e.status = Employee.Status.RESTING;
		e.trips = 2;
		e.returnSince = 23_500;
		e.addLog(new Employee.LogEntry(25_000, "bought", Optional.of(Identifier.parse("ak_trade_expansion:iron_ingot")), 9, List.of(12L, 700L)));

		JsonElement json = Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow();
		Employee back = Employee.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertEquals(7, back.id());
		assertEquals(OWNER, back.owner());
		assertEquals(Employee.Role.CARRIER, back.role());
		assertEquals(3, back.home());
		assertEquals(9, back.destination());
		assertEquals(1234, back.purse());
		assertEquals(12, back.stock());
		assertEquals(Employee.Phase.OUTBOUND, back.phase());
		assertEquals(Employee.Status.RESTING, back.status());
		assertEquals(23_500, back.returnSince);
		assertEquals(16, back.quantity);
		assertEquals(60, back.buyLimit);
		assertEquals(55, back.sellLimit);
		assertEquals(48_000, back.wageDue); // the first day is part of the fee
		assertEquals(1, back.log.size());
		assertEquals(List.of(12L, 700L), back.log.getFirst().values());
		// snake_case names (F-1)
		assertTrue(json.getAsJsonObject().getAsJsonObject("state").has("cargo_cost"));
		assertTrue(json.getAsJsonObject().getAsJsonObject("settings").has("buy_limit"));
	}

	/** An explorer brought an item of a mod that is gone now: only that item is lost (saved data keeps what could be read). */
	@Test
	void itemOfAMissingModLosesNothingElse() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		com.google.gson.JsonObject json = JsonParser.parseString("""
				{"schema_version": 2, "currency_ratios": [10, 20, 10, 10], "next_id": 3,
				 "markets": [{"id": 1, "dimension": "minecraft:overworld", "center": [0, 64, 0], "origin": "natural",
				              "stalls": [], "last_update": 0, "goods": []}],
				 "next_employee_id": 6}
				""").getAsJsonObject();
		com.google.gson.JsonArray employees = new com.google.gson.JsonArray();
		for (int id = 4; id <= 5; id++) {
			employees.add(Employee.CODEC.encodeStart(JsonOps.INSTANCE, Employee.hire(id, OWNER, "Alex", Employee.Role.EXPLORER, 1,
					Identifier.parse("minecraft:trail_ruins"), -1, 0, 1, 1, 0, 24_000)).getOrThrow());
		}
		employees.get(0).getAsJsonObject().add("finds", JsonParser.parseString("[{\"id\": \"gone_mod:thing\", \"count\": 1}]"));
		json.add("employees", employees);
		var registry = com.akf.tradeexpansion.market.MarketRegistry.CODEC.parse(JsonOps.INSTANCE, json).resultOrPartial(e -> { }).orElseThrow();
		assertEquals(1, registry.all().size());
		assertEquals(List.of(4, 5), registry.employees().stream().map(Employee::id).toList());
		assertEquals(6, registry.takeEmployeeId());
	}

	@Test
	void employeesOfOlderSavesGetNamesOfTheirOwn() { // AF-9
		java.util.ArrayList<Employee> all = new java.util.ArrayList<>();
		for (int id = 1; id <= 20; id++) {
			Employee e = Employee.hire(id, OWNER, "Alex", Employee.Role.CARRIER, 1, Employee.AUTO, 2, 64, 1, 1, 0, 24_000);
			JsonElement json = Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow();
			all.add(Employee.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
		}
		assertTrue(all.stream().allMatch(e -> e.name() == Employee.NO_NAME));
		Employee.nameAll(all);
		assertTrue(all.stream().allMatch(e -> e.name() >= 0));
		assertEquals(20, all.stream().map(Employee::name).distinct().count());
		Employee last = all.getLast();
		int name = last.name();
		Employee back = Employee.CODEC.parse(JsonOps.INSTANCE, Employee.CODEC.encodeStart(JsonOps.INSTANCE, last).getOrThrow()).getOrThrow();
		assertEquals(name, back.name()); // saved
		Employee.nameAll(all);
		assertEquals(name, last.name()); // and kept
		last.trips = 60;
		assertEquals(3, last.skill());
	}

	@Test
	void minimalSaveTakesDefaults() {
		JsonElement json = JsonParser.parseString("""
				{"id": 1, "owner": [0, 0, 0, 1], "settings": {"role": "clerk", "home": 4, "goods": "ak_trade_expansion:bread"},
				 "state": {"phase": "something_new", "status": "working"}}
				""");
		Employee e = Employee.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertEquals(Employee.Role.CLERK, e.role());
		assertEquals(-1, e.destination());
		assertEquals(0, e.purse());
		assertEquals(Employee.Phase.HOME, e.phase()); // unknown names fall back instead of failing the whole save
		assertEquals(1, e.sellLimit);
		assertEquals(0, e.returnSince);
		assertTrue(e.log.isEmpty());
	}

	@Test
	void automaticCarrierKeepsItsCargoByGood() {
		Employee e = Employee.hire(3, OWNER, "Alex", Employee.Role.CARRIER, 1, Employee.AUTO, 2, 64, 1, 1, 0, 24_000);
		assertTrue(e.auto());
		e.cargo.add(new Employee.CargoLine(Identifier.parse("ak_trade_expansion:iron_ingot"), 5, 300));
		e.cargo.add(new Employee.CargoLine(Identifier.parse("ak_trade_expansion:bread"), 12, 250));
		JsonElement json = Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow();
		Employee back = Employee.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertTrue(back.auto());
		assertEquals(2, back.cargo.size());
		assertEquals(Identifier.parse("ak_trade_expansion:bread"), back.cargo.get(1).goods);
		assertEquals(12, back.cargo.get(1).units);
		assertEquals(250, back.cargo.get(1).cost);
		// a carrier with one good has no cargo list
		assertTrue(Employee.CODEC.parse(JsonOps.INSTANCE, Employee.CODEC.encodeStart(JsonOps.INSTANCE,
				Employee.hire(4, OWNER, "Alex", Employee.Role.CARRIER, 1, Identifier.parse("ak_trade_expansion:bread"), 2, 16, 30, 20, 0, 24_000))
				.getOrThrow()).getOrThrow().cargo.isEmpty());
	}

	@Test
	void returnCargoIsKeptApartFromTheCargo() {
		// v0.54: a carrier with one good also carries return cargo (several goods) in its own list
		Employee e = Employee.hire(5, OWNER, "Alex", Employee.Role.CARRIER, 1, Identifier.parse("ak_trade_expansion:bread"), 2, 16, 30, 20, 0, 24_000);
		assertTrue(!e.loaded());
		e.returnCargo.add(new Employee.CargoLine(Identifier.parse("ak_trade_expansion:iron_ingot"), 4, 200));
		e.returnCargo.add(new Employee.CargoLine(Identifier.parse("ak_trade_expansion:wheat"), 6, 60));
		assertEquals(10, e.returnUnits());
		assertTrue(e.loaded());
		JsonElement json = Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow();
		assertTrue(json.getAsJsonObject().has("return_cargo")); // snake_case (F-1)
		Employee back = Employee.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertEquals(0, back.stock());
		assertTrue(back.cargo.isEmpty());
		assertEquals(2, back.returnCargo.size());
		assertEquals(200, back.returnCargo.getFirst().cost);
		assertEquals(10, back.returnUnits());
		// saves from before v0.54 have none
		JsonElement old = JsonParser.parseString("""
				{"id": 1, "owner": [0, 0, 0, 1], "settings": {"role": "carrier", "home": 4, "goods": "ak_trade_expansion:bread"}, "state": {}}
				""");
		assertTrue(Employee.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow().returnCargo.isEmpty());
	}

	/** v0.83: a carrier choosing its destination every trip, and the notice of a closed price gap, are kept; older saves have neither. */
	@Test
	void roamingAndTheNoticeAreKept() {
		Employee e = Employee.hire(6, OWNER, "Alex", Employee.Role.CARRIER, 1, Employee.AUTO, 2, 64, 1, 1, 0, 24_000);
		e.roam = true;
		e.marginWarned = true;
		JsonElement json = Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow();
		assertTrue(json.getAsJsonObject().getAsJsonObject("settings").has("roam"));
		assertTrue(json.getAsJsonObject().getAsJsonObject("state").has("margin_warned")); // snake_case (F-1)
		Employee back = Employee.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertTrue(back.roam());
		assertTrue(back.marginWarned);
		JsonElement old = JsonParser.parseString("""
				{"id": 1, "owner": [0, 0, 0, 1], "settings": {"role": "carrier", "home": 4, "goods": "ak_trade_expansion:bread"},
				 "state": {"status": "market_busy"}}
				""");
		Employee o = Employee.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
		assertTrue(!o.roam() && !o.marginWarned);
		assertEquals(Employee.Status.MARKET_BUSY, o.status());
	}

	@Test
	void logKeepsTheNewestLines() {
		Employee e = Employee.hire(1, OWNER, "Alex", Employee.Role.CLERK, 1, Identifier.parse("ak_trade_expansion:bread"), -1, 0, 0, 10, 0, 24_000);
		for (int i = 0; i < Employee.LOG_SIZE + 5; i++) e.addLog(new Employee.LogEntry(i, "clerk_sold", Optional.empty(), -1, List.of((long) i, 1L)));
		assertEquals(Employee.LOG_SIZE, e.log.size());
		assertEquals(5, e.log.getFirst().time());
	}
	@Test
	void clerkKeepsItsOrdersAndBoughtGoods() {
		Employee e = Employee.hire(4, OWNER, "Alex", Employee.Role.CLERK, 1, Identifier.parse("ak_trade_expansion:bread"), -1, 0, 0, 20, 0, 24_000);
		assertTrue(!e.ordering());
		e.orders.add(new Employee.Order(Identifier.parse("ak_trade_expansion:diamond"), 900, 3));
		e.bought.add(new Employee.CargoLine(Identifier.parse("ak_trade_expansion:ender_pearl"), 2, 150));
		assertTrue(e.ordering());
		assertTrue(e.loaded());
		JsonElement json = Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow();
		Employee back = Employee.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertEquals(1, back.orders.size());
		assertEquals(Identifier.parse("ak_trade_expansion:diamond"), back.orders.getFirst().goods());
		assertEquals(900, back.orders.getFirst().maxPrice());
		assertEquals(3, back.orders.getFirst().remaining());
		assertEquals(2, back.boughtUnits());
		assertEquals(150, back.bought.getFirst().cost);
		assertTrue(json.getAsJsonObject().getAsJsonArray("orders").get(0).getAsJsonObject().has("max_price")); // snake_case (F-1)
	}

	/** Y-6 (v1.77). */
	@Test
	void clerkKeepsItsShareOrders() {
		Employee e = Employee.hire(8, OWNER, "Alex", Employee.Role.CLERK, 1, Identifier.parse("ak_trade_expansion:bread"), -1, 0, 0, 20, 0, 24_000);
		JsonElement without = Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow();
		without.getAsJsonObject().remove("share_orders"); // as saved before
		assertTrue(Employee.CODEC.parse(JsonOps.INSTANCE, without).getOrThrow().shareOrders.isEmpty());
		e.shareOrders.add(new Employee.ShareOrder(Identifier.parse("ak_trade_expansion:iron_hammer"), false, 80, 10));
		e.shareOrders.add(new Employee.ShareOrder(Identifier.parse("ak_trade_expansion:iron_hammer"), true, 120, 7));
		Employee back = Employee.CODEC.parse(JsonOps.INSTANCE, Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow()).getOrThrow();
		assertEquals(2, back.shareOrders.size());
		Employee.ShareOrder buy = back.shareOrders.getFirst(), sell = back.shareOrders.getLast();
		assertTrue(!buy.sell && buy.price == 80 && buy.remaining == 10 && sell.sell && sell.price == 120 && sell.remaining == 7);
		assertTrue(buy.met(80) && !buy.met(81) && sell.met(120) && !sell.met(119));
	}

	@Test
	void villagerHiddenAndItsPlaceAreKept() {
		Employee e = Employee.hire(5, OWNER, "Alex", Employee.Role.CLERK, 1, Identifier.parse("ak_trade_expansion:bread"), -1, 0, 0, 20, 0, 24_000);
		Employee fresh = Employee.CODEC.parse(JsonOps.INSTANCE, Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow()).getOrThrow();
		assertTrue(!fresh.hidden && fresh.stand == null); // shown at the automatic place by default
		e.hidden = true;
		e.stand = new net.minecraft.core.BlockPos(10, 64, -3);
		JsonElement json = Employee.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow();
		Employee back = Employee.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertTrue(back.hidden);
		assertEquals(new net.minecraft.core.BlockPos(10, 64, -3), back.stand);
		assertTrue(json.getAsJsonObject().getAsJsonObject("settings").has("stand_pos")); // snake_case (F-1)
	}
}
