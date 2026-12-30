package com.akf.tradeexpansion.test;

import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.staff.Employee;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;

import java.util.List;

/** AF-9: employees that have worked for long (their saved record is changed, as if the game had been played). */
public final class StaffRecords {
	private StaffRecords() {
	}

	/** Employee {@code id} has made {@code trips} round trips and sold for {@code earned}. */
	public static void set(MinecraftServer server, int id, int trips, long earned) {
		MarketRegistry registry = MarketRegistry.get(server);
		List<Employee> all = registry.employees();
		int at = 0;
		while (all.get(at).id() != id) at++;
		RegistryOps<JsonElement> ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		JsonObject json = Employee.CODEC.encodeStart(ops, all.get(at)).getOrThrow().getAsJsonObject();
		JsonObject stats = json.getAsJsonObject("stats");
		stats.addProperty("trips", trips);
		stats.addProperty("earned", earned);
		all.set(at, Employee.CODEC.parse(ops, json).getOrThrow());
		registry.setDirty();
	}
}
