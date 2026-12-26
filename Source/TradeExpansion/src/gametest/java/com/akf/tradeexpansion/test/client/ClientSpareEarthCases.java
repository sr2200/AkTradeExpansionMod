package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.core.GoodState;
import com.akf.sparearth.api.ResourceWorldKind;
import com.akf.sparearth.api.SpareEarthApi;
import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.adventure.RecoveryData;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.PriceModel;

import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.staff.Explorers;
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

import static com.akf.tradeexpansion.test.client.ClientSurveyCases.openQuest;
import static com.akf.tradeexpansion.test.client.ClientSurveyCases.resize;
import static com.akf.tradeexpansion.test.client.ClientSurveyCases.showRow;
import static com.akf.tradeexpansion.test.client.ClientSurveyCases.text;
import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Client case with AK Spare Earth installed (checklist 69; runClientGameTestSpareEarth): one expedition with the real mod. */
final class ClientSpareEarthCases {
	private static final Identifier CHAMBERS = Identifier.withDefaultNamespace("trial_chambers");

	private static final String R = "screen.ak_trade_expansion.quest.recovery";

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
		BlockPos back = s.world.getServer().computeOnServer(server -> player(server).blockPosition());
		if (!waitServer(s, server -> camp(server) != null, 300)) { // the entry may be at sea: a camp comes where the player goes
			s.world.getServer().runOnServer(server -> {
				ServerPlayer player = player(server);
				ServerLevel level = player.level();
				var plains = level.findClosestBiome3d(b -> b.is(net.minecraft.world.level.biome.Biomes.PLAINS) || b.is(net.minecraft.world.level.biome.Biomes.DESERT)
						|| b.is(net.minecraft.world.level.biome.Biomes.SNOWY_PLAINS) || b.is(net.minecraft.world.level.biome.Biomes.SAVANNA), player.blockPosition(), 6400, 32, 64);
				check(plains != null, "no flat land around the entry");
				BlockPos at = plains.getFirst();
				level.getChunk(at);
				player.teleportTo(level, at.getX() + 0.5, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()),
						at.getZ() + 0.5, Set.of(), 0, 0, true);
			});
			check(waitServer(s, server -> camp(server) != null, 1200), "no camp in the resource world");
		}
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
		recovery(s, result);
		explorer(s, result);
	}

	/**
	 * 69-22 (AB-26): the explorer's sites in the present resource world are searched for and listed after the normal ones,
	 * what is found is really there, and one can be chosen and hired for. List and explanation fit at every size.
	 */
	private static void explorer(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		s.world.getServer().runOnServer(server -> {
			TradeExpansionConfig config = ConfigManager.copy(TradeExpansionConfig.get());
			TradeExpansionConfig.Staff st = config.staff;
			st.explorerNearby = true;
			st.explorerSearchRadius = 10_000;
			st.explorerSites = new ArrayList<>(List.of("minecraft:trial_chambers|minecraft:chests/trial_chambers/reward|2|3.0|0.7|minecraft:trial_key",
					"minecraft:ancient_city|minecraft:chests/ancient_city|2|4.0|0.5|minecraft:sculk"));
			ConfigManager.apply(config);
			ServerPlayer player = player(server); // well known enough to hire
			market(server, s.stall).setStanding(new Market.Standing(player.getUUID(), 300, MarketClock.now(server.overworld())));
			com.akf.tradeexpansion.currency.WalletService.give(player, 5_000);
			com.akf.tradeexpansion.staff.ExplorerSites.clear();
		});
		List<String> problems = new ArrayList<>();
		try {
			resize(context, new int[] {854, 480, 0});
			Object staff = ClientStaffCases.openTab(s);
			MarketScreen screen = screen(context);
			ClientStaffCases.select(context, staff, -1);
			clickWidget(context, text(ClientStaffCases.K + "hire.explorer"));
			mouseAway(context);
			check(waitClient(context, c -> sites(staff).stream().noneMatch(x -> x.distance() == StaffS2C.Site.SEARCHING), 1200), "the sites were not searched for");
			List<StaffS2C.Site> sites = context.computeOnClient(c -> sites(staff));
			int row = 0;
			while (row < sites.size() && Explorers.expeditionKind(sites.get(row).site()) == null) row++;
			check(row < sites.size(), "no site in the resource world: %s", sites);
			StaffS2C.Site there = sites.get(row);
			check(there.rolls() == 3 && there.fee() == Math.round(100 * there.days() * 1.5) && there.minutesLeft() > 0, "the site there: %s", there);
			s.world.getServer().runOnServer(server -> {
				var place = com.akf.tradeexpansion.staff.ExplorerSites.findExpedition(server, there.site()).orElseThrow();
				ServerLevel level = server.getLevel(place.dimension());
				check(SpareEarthApi.isResourceLevel(place.dimension()), "the site is in %s", place.dimension());
				var structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(Explorers.structure(there.site()));
				var start = level.getChunk(place.pos().getX() >> 4, place.pos().getZ() >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS)
						.getStartForStructure(structure);
				check(start != null && !start.getPieces().isEmpty(), "no such structure at %s", place);
			});
			String tip = ClientStaffCases.rowTooltip(context, screen, staff, row);
			check(tip.contains(ClientStaffCases.squeeze(Explorers.name(there.site()).getString())), "the tooltip is %s", tip);
			screenshot(context, result, "69-22_explorer_sites");
			mouseAway(context);
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : ClientSurveyCases.SIZES) {
					resize(context, size);
					String where = String.format("%s %dx%d GUI %s expedition explorer", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					Object tab = ClientStaffCases.openTab(s);
					ClientStaffCases.select(context, tab, -1);
					clickWidget(context, text(ClientStaffCases.K + "hire.explorer"));
					mouseAway(context);
					context.waitTicks(5);
					ClientChecklistTests.checkLayout(context, result, where + " sites", size == ClientSurveyCases.SIZES[0], problems, null);
					ClientStaffCases.clickRow(context, screen(context), tab, row);
					check(ClientStaffCases.mode(context, tab).equals("SETUP"), "%s: the site opened %s", where, ClientStaffCases.mode(context, tab));
					ClientChecklistTests.checkLayout(context, result, where + " explanation", size == ClientSurveyCases.SIZES[0], problems, null);
					if (language.equals("en_us") && size == ClientSurveyCases.SIZES[2]) {
						clickWidget(context, text(ClientStaffCases.K + "confirm", com.akf.tradeexpansion.item.CoinItem.formatCopper(500)));
						mouseAway(context);
						check(waitClient(context, c -> ((StaffS2C) get(tab, "data")).staff().stream().anyMatch(v -> v.goods().equals(there.site())), 60), "nobody was hired");
						context.waitTicks(3);
					}
					context.setScreen(() -> null);
				}
			}
			resize(context, new int[] {854, 480, 0});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			Object tab = ClientStaffCases.openTab(s);
			int id = context.computeOnClient(c -> ((StaffS2C) get(tab, "data")).staff().getFirst().id());
			ClientStaffCases.select(context, tab, id);
			screenshot(context, result, "69-22_explorer_hired");
		} finally {
			resize(context, new int[] {854, 480, 0});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
		}
		check(problems.isEmpty(), "%d layout problems: %s", problems.size(), String.join(" / ", problems));
	}

	private static List<StaffS2C.Site> sites(Object staff) {
		return ((StaffS2C) get(staff, "data")).sites();
	}

	/**
	 * 69-17 to 69-19 (AB-25): the player goes there again and dies, once insured and once not. The request tab gives the
	 * things back for nothing, or has them fetched from where nobody is any more, for a fee. The row and the panel fit at
	 * every size in both languages.
	 */
	private static void recovery(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		BlockPos home = s.world.getServer().computeOnServer(server -> player(server).blockPosition());
		List<String> problems = new ArrayList<>();
		try {
			dieThere(s, home, true);
			MarketScreen screen = recoveryRow(s, 0);
			screenshot(context, result, "69-17_insured");
			clickWidget(context, text(R + ".receive"));
			check(waitClient(context, c -> lost(screen).isEmpty(), 100), "the row is still there");
			check(diamonds(s) == 12, "%d of 12 diamonds received", diamonds(s));
			context.setScreen(() -> null);

			dieThere(s, home, false);
			MarketScreen lost = recoveryRow(s, 0);
			screenshot(context, result, "69-18_lost");
			layout(s, result, problems, "lying");
			MarketScreen asked = recoveryRow(s, 0);
			s.world.getServer().runOnServer(server -> com.akf.tradeexpansion.currency.WalletService.give(player(server), 2_000));
			context.waitTicks(5);
			clickWidget(context, text(R + ".fetch"));
			check(waitServer(s, server -> RecoveryData.get(server).all().stream().allMatch(RecoveryData.Claim::kept), 600), "nothing was fetched");
			check(waitClient(context, c -> lost(asked).map(v -> v.kept()).orElse(false), 100), "the screen does not show what was fetched");
			context.waitTicks(2);
			screenshot(context, result, "69-18_fetched");
			layout(s, result, problems, "fetched");
			MarketScreen last = recoveryRow(s, 0);
			long money = serverMoney(s);
			long fee = context.computeOnClient(c -> lost(last).orElseThrow().fee());
			clickWidget(context, text(R + ".receive"));
			check(waitClient(context, c -> lost(last).isEmpty(), 100), "the row is still there after paying");
			check(diamonds(s) == 12, "%d of 12 diamonds fetched", diamonds(s));
			check(fee > 50 && money - serverMoney(s) == fee, "paid %d, the fee was %d", money - serverMoney(s), fee);
		} finally {
			resize(context, new int[] {854, 480, 0});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
		}
		check(problems.isEmpty(), "%d layout problems: %s", problems.size(), String.join(" / ", problems));
	}

	private static java.util.Optional<com.akf.tradeexpansion.network.MarketSnapshotS2C.RecoveryView> lost(MarketScreen screen) {
		return ((com.akf.tradeexpansion.network.MarketSnapshotS2C) call(screen, "snapshot")).recovery();
	}

	private static int diamonds(Session s) {
		return s.world.getServer().computeOnServer(server -> count(player(server), Items.DIAMOND));
	}

	/** Goes to the resource world, dies there with 12 diamonds and three other things, and comes back to {@code home}. */
	private static void dieThere(Session s, BlockPos home, boolean insured) {
		ClientGameTestContext context = s.context;
		s.world.getServer().runOnServer(server -> Expeditions.bridge().enter(player(server), Expeditions.Kind.OVERWORLD, Duration.ZERO));
		check(waitServer(s, ClientSpareEarthCases::inside, 1200), "could not enter the resource world again");
		context.waitTicks(20);
		s.world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			var inventory = player.getInventory();
			inventory.clearContent();
			inventory.setItem(9, new ItemStack(Items.DIAMOND, 12));
			inventory.setItem(10, new ItemStack(Items.IRON_PICKAXE));
			inventory.setItem(11, new ItemStack(Items.BREAD, 30));
			inventory.setItem(12, new ItemStack(Items.OAK_LOG, 64));
			inventory.setItem(13, new ItemStack(Items.TORCH, 40));
			if (insured) inventory.setItem(14, new ItemStack(ModItems.EXPEDITION_INSURANCE));
			player.kill(player.level());
		});
		check(waitClient(context, c -> c.gui.screen() instanceof net.minecraft.client.gui.screens.DeathScreen, 100), "the player did not die");
		check(s.world.getServer().computeOnServer(server -> RecoveryData.get(server).of(player(server).getUUID(), insured).size()) == 1, "no claim");
		context.runOnClient(c -> c.player.respawn());
		check(waitClient(context, c -> c.player != null && c.player.isAlive() && !(c.gui.screen() instanceof net.minecraft.client.gui.screens.DeathScreen), 200),
				"the player did not respawn");
		context.setScreen(() -> null);
		s.world.getServer().runOnServer(server -> player(server).teleportTo(server.overworld(), home.getX() + 0.5, home.getY(), home.getZ() + 0.5, Set.of(), 0, 0, true));
		context.waitTicks(40); // the chunks there are left
		s.world.getConnection().waitForChunksRender();
	}

	/** Opens the request tab and selects the row of the lost things, the last one. */
	private static MarketScreen recoveryRow(Session s, int wait) {
		ClientGameTestContext context = s.context;
		MarketScreen screen = openQuest(s);
		check(snapshot(context, screen).recovery().isPresent(), "the snapshot has nothing lost");
		int y = showRow(context, screen, context.computeOnClient(c -> (Integer) call(screen, "rowCount")) - 1);
		clickAt(context, listX(context, screen) + 60, y + 8);
		mouseAway(context);
		context.waitTicks(2 + wait);
		return screen;
	}

	private static void layout(Session s, CaseResult.Builder result, List<String> problems, String what) {
		ClientGameTestContext context = s.context;
		context.setScreen(() -> null);
		for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
			ClientChecklistTests.setLanguage(context, language);
			for (int[] size : ClientSurveyCases.SIZES) {
				resize(context, size);
				recoveryRow(s, 0);
				String where = String.format("%s %dx%d GUI %s %s", language, size[0], size[1], size[2] == 0 ? "auto" : size[2], what);
				ClientChecklistTests.checkLayout(context, result, where, size == ClientSurveyCases.SIZES[0], problems, null);
				context.setScreen(() -> null);
			}
		}
		resize(context, new int[] {854, 480, 0});
		ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
	}
}
