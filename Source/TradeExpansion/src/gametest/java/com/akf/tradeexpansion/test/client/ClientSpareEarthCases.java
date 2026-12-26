package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.core.GoodState;
import com.akf.sparearth.api.ResourceWorldKind;
import com.akf.sparearth.api.SpareEarthApi;
import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.PriceModel;

import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Client case with AK Spare Earth installed (checklist 69; runClientGameTestSpareEarth): one expedition with the real mod. */
final class ClientSpareEarthCases {
	private static final Identifier CHAMBERS = Identifier.withDefaultNamespace("trial_chambers");

	private ClientSpareEarthCases() {
	}

	private static boolean waitServer(Session s, Predicate<MinecraftServer> condition, int ticks) {
		for (int i = 0; i < ticks; i += 5) {
			if (s.world.getServer().computeOnServer(condition::test)) return true;
			s.context.waitTicks(5);
		}
		return s.world.getServer().computeOnServer(condition::test);
	}

	private static boolean inside(MinecraftServer server) {
		return SpareEarthApi.isResourceLevel(player(server).level().dimension());
	}

	/**
	 * Always a world of the ruins (69-9, 69-10): the theme is drawn, and it changes the pay for a find. Before the first world
	 * is made, which is when the player enters.
	 */
	private static void onlyRuins(Session s) {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("ak_spare_earth.json");
		try {
			JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
			json.addProperty("themeChancePercent", 100);
			JsonArray themes = new JsonArray();
			themes.add("ruins");
			json.add("themes", themes);
			Files.writeString(file, json.toString());
		} catch (IOException e) {
			throw new AssertionError("Could not write " + file, e);
		}
		s.world.getServer().runCommand("akspareearth reload");
	}

	/** 69-12 and 69-13: the camp near the entry: seen from its front, and its trade screen with both tooltips. */
	private static void camp(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		check(waitServer(s, server -> camp(server) != null, 1200), "no camp in the resource world");
		BlockPos back = s.world.getServer().computeOnServer(server -> player(server).blockPosition());
		BlockPos stall = s.world.getServer().computeOnServer(server -> camp(server).center());
		var front = s.world.getServer().computeOnServer(server -> player(server).level().getBlockState(stall)
				.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING));
		stand(s, stall.relative(front, 8).relative(front.getClockWise(), 3).above(2));
		context.getInput().lookAt(stall.above());
		context.waitTicks(40);
		screenshot(context, result, "69-12_camp");
		stand(s, stall.relative(front, 3).relative(front.getClockWise(), -1));
		context.getInput().lookAt(stall);
		context.waitTicks(10);
		s.world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			ServerLevel level = player.level();
			com.akf.tradeexpansion.market.MarketAccess.open(player, level, camp(server),
					(com.akf.tradeexpansion.block.MarketStallBlockEntity) level.getBlockEntity(stall));
		});
		context.waitForScreen(com.akf.tradeexpansion.client.MarketScreen.class);
		context.waitTicks(20);
		screenshot(context, result, "69-13_camp_screen");
		context.setScreen(() -> null);
		stand(s, back);
		context.waitTicks(10);
	}

	private static Market camp(MinecraftServer server) {
		return MarketRegistry.get(server).all().stream().filter(Market::isCamp).findFirst().orElse(null);
	}

	private static void stand(Session s, BlockPos at) {
		s.world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			player.teleportTo(player.level(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), 0, 0, true);
		});
		s.context.waitTicks(5);
	}

	/**
	 * 69-1 to 69-5, 69-9 and 69-10: an accepted expedition; the permit used with the use key takes the player to the resource world and is used
	 * up; a map to real trial chambers comes; standing in them does the request and pays the find; another permit lets them
	 * stay 30 minutes longer; a stall there founds no market; back at the market the find is news.
	 */
	static void expedition(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		check(Expeditions.available(), "AK Spare Earth is not loaded, or its API was not found");
		ClientChecklistTests.ensureStall(s);
		onlyRuins(s);
		BlockPos stall = s.stall;
		int id = s.world.getServer().computeOnServer(server -> {
			TradeExpansionConfig config = ConfigManager.copy(TradeExpansionConfig.get());
			config.adventure.expeditionStructures = new ArrayList<>(List.of(CHAMBERS.toString()));
			ConfigManager.apply(config);
			ServerPlayer player = player(server);
			Market market = market(server, stall);
			// what a market deals in is drawn: the event of the ruins needs one of its goods
			Identifier bread = TradeExpansion.id("bread");
			if (market.good(bread) == null) market.addGood(bread, new GoodState(1.0, 0, 16, MarketClock.now(server.overworld())));
			Request request = Request.adventure(market.takeRequestId(), CHAMBERS, 1, 500, MarketClock.now(server.overworld()) + 5 * PriceModel.TICKS_PER_DAY, 2,
					Request.Adventure.expedition(market.center(), Identifier.parse("ak_spare_earth:resource"))).accept(player.getUUID());
			market.requests().addFirst(request);
			player.getInventory().setItem(player.getInventory().getSelectedSlot(), new ItemStack(ModItems.EXPEDITION_PERMIT, 2));
			return request.id();
		});
		context.setScreen(() -> null);
		context.waitTicks(10);
		// up, so that the key does not hit the stall
		context.getInput().lookAt(stall.above(20));
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		check(waitServer(s, ClientSpareEarthCases::inside, 2400), "the permit did not take the player to the resource world");
		s.world.getServer().runCommand("effect give @a minecraft:resistance infinite 255 true");
		s.world.getServer().runCommand("effect give @a minecraft:water_breathing infinite 0 true");
		String theme = s.world.getServer().computeOnServer(server -> SpareEarthApi.info(server, ResourceWorldKind.OVERWORLD).orElseThrow().theme());
		check(theme.equals("ruins"), "the theme of the world is %s, not ruins", theme);
		check(waitServer(s, server -> MarketRegistry.get(server).events().stream()
				.filter(e -> e.event().equals(TradeExpansion.id("theme_ruins"))).count() == 1, 400), "no market event of the ruins");
		context.waitTicks(20);
		check(s.world.getServer().computeOnServer(server -> count(player(server), ModItems.EXPEDITION_PERMIT)) == 1, "the permit was not used up");
		check(waitServer(s, server -> count(player(server), Items.FILLED_MAP) == 1, 1200), "no map to the trial chambers");
		screenshot(context, result, "69-3_resource_world");
		camp(s, result);

		long[] stay = s.world.getServer().computeOnServer(server -> {
			ServerPlayer player = player(server);
			long before = SpareEarthApi.remainingStay(player, ResourceWorldKind.OVERWORLD).orElse(Duration.ZERO).toMinutes();
			com.akf.tradeexpansion.adventure.ExpeditionService.usePermit(player, Expeditions.Kind.OVERWORLD);
			return new long[]{before, SpareEarthApi.remainingStay(player, ResourceWorldKind.OVERWORLD).orElse(Duration.ZERO).toMinutes(),
					count(player, ModItems.EXPEDITION_PERMIT)};
		});
		// 90 minutes and the permit's 30, less what passed
		check(stay[0] >= 115 && stay[0] <= 120, "%d minutes to stay after entering with a permit, not 120", stay[0]);
		check(stay[1] - stay[0] == 30 && stay[2] == 0, "the second permit: from %d to %d minutes, %d permits left", stay[0], stay[1], stay[2]);

		boolean refused = s.world.getServer().computeOnServer(server -> MarketRegistry.excluded(player(server).level().dimension()));
		check(refused, "the resource world may have markets");

		long money = serverMoney(s);
		s.world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			ServerLevel level = player.level();
			var structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(ResourceKey.create(Registries.STRUCTURE, CHAMBERS));
			var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), player.blockPosition(), 50, false);
			check(found != null, "no trial chambers near the entry");
			BlockPos at = found.getFirst();
			var start = level.getChunk(at.getX() >> 4, at.getZ() >> 4).getStartForStructure(structure.value());
			check(start != null && !start.getPieces().isEmpty(), "no trial chambers start at %s", at);
			BlockPos in = start.getPieces().getFirst().getBoundingBox().getCenter();
			player.teleportTo(level, in.getX() + 0.5, in.getY(), in.getZ() + 0.5, Set.of(), 0, 0, true);
		});
		check(waitServer(s, server -> market(server, stall).requests().stream().anyMatch(r -> r.id() == id
				&& r.adventure().get().done().contains(player(server).getUUID())), 600), "standing in the trial chambers did not do the request");
		check(serverMoney(s) - money == 200, "the find in the ruins paid %d, not 200", serverMoney(s) - money);
		context.waitTicks(20);
		screenshot(context, result, "69-4_found");

		s.world.getServer().runOnServer(server -> {
			check(SpareEarthApi.leave(player(server)), "could not leave the resource world");
		});
		check(waitServer(s, server -> !inside(server), 200), "still in the resource world");
		check(waitServer(s, server -> market(server, stall).feats().stream().anyMatch(f -> f.kind() == Feat.Kind.EXPEDITION && f.amount() == 1), 200),
				"no news of the find at the market");
		check(s.world.getServer().computeOnServer(server -> camp(server) != null), "the camp went before its world");
	}
}
