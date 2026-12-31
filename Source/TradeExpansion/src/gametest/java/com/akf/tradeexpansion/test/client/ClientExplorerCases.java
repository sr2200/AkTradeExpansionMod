package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.adventure.TargetData;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.ExplorerMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketOrigin;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.staff.ExplorerSites;
import com.akf.tradeexpansion.staff.Explorers;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.akf.tradeexpansion.test.client.ClientStaffCases.K;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.all;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.cleanUp;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.data;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.mode;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.openTab;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.rowStrings;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.rowTooltip;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.select;
import static com.akf.tradeexpansion.test.client.ClientStaffCases.squeeze;
import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Q-7 (v1.61): hiring an explorer on the staff tab (checklist 68-1). */
final class ClientExplorerCases {
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 2}, {1920, 1080, 4}};

	private ClientExplorerCases() {
	}

	/**
	 * "探検家を雇う" (the third hire button) lists the sites with their days and chance of success (the tooltip says the
	 * costs), a site opens the explanation with "雇う（500c）", which hires the explorer; the hire panel, the sites, the
	 * explanation and the explorer's panel fit at every size in both languages.
	 */
	static void hire(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientStaffMoreCases.fresh(s, st -> {
			st.explorerSites = new ArrayList<>(new TradeExpansionConfig.Staff().explorerSites);
			st.explorerNearby = false; // the test world has no structures (see extras)
		});
		List<String> problems = new ArrayList<>();
		try {
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size);
					String where = String.format("%s %dx%d GUI %d explorer", language, size[0], size[1], size[2]);
					Object staff = openTab(s);
					MarketScreen screen = screen(context);
					select(context, staff, -1);
					String hireLabel = context.computeOnClient(c -> Component.translatable(K + "hire.explorer").getString());
					Button hire = (Button) get(staff, "hireExplorerButton");
					check(hire.isVisible() && hire.active, "%s: \"%s\" cannot be pressed", where, hireLabel);
					ClientChecklistTests.checkLayout(context, result, where + " hire", size == SIZES[0], problems, null);
					clickWidget(context, hireLabel);
					mouseAway(context);
					check(mode(context, staff).equals("PICK_GOODS"), "%s: \"%s\" opened %s", where, hireLabel, mode(context, staff));
					StaffS2C.Site first = data(context, staff).sites().getFirst();
					String pyramid = context.computeOnClient(c -> Component.translatable("adventure.ak_trade_expansion.structure.minecraft.desert_pyramid").getString());
					String row = String.join("", rowStrings(context, screen, staff, 0));
					String days = context.computeOnClient(c -> Component.translatable(K + "site.row", "2", "85").getString());
					check(squeeze(row).contains(squeeze(pyramid)) && squeeze(row).contains(squeeze(days)), "%s: the first site row is %s", where, row);
					String tip = rowTooltip(context, screen, staff, 0);
					check(tip.contains(squeeze(CoinItem.formatCopper(first.fee()))), "%s: the site's tooltip does not say its pay: %s", where, tip);
					ClientChecklistTests.checkLayout(context, result, where + " sites", size == SIZES[0], problems, null);
					ClientStaffCases.clickRow(context, screen, staff, 0);
					check(mode(context, staff).equals("SETUP"), "%s: the site opened %s", where, mode(context, staff));
					String summary = context.computeOnClient(c -> Component.translatable(K + "summary.explorer", pyramid).getString());
					String shown = all(context);
					check(shown.contains(squeeze(summary)), "%s: the explanation does not say \"%s\": %s", where, summary, shown);
					String confirm = context.computeOnClient(c -> Component.translatable(K + "confirm", CoinItem.formatCopper(500)).getString());
					check(ClientStaffCases.shownWithText(context, confirm), "%s: no button \"%s\"", where, confirm);
					ClientChecklistTests.checkLayout(context, result, where + " explanation", size == SIZES[0], problems, null);
					if (language.equals(ClientChecklistTests.LANGUAGE) && size == SIZES[0]) {
						clickWidget(context, confirm);
						mouseAway(context);
						check(waitClient(context, c -> ((StaffS2C) get(staff, "data")).staff().stream().anyMatch(v -> v.role() == Employee.Role.EXPLORER.ordinal()), 60),
								"\"%s\" hired no explorer", confirm);
						context.waitTicks(3);
						screenshot(context, result, "68-1_explorer_hired");
					}
					// the explorer's own panel
					int id = data(context, staff).staff().stream().filter(v -> v.role() == Employee.Role.EXPLORER.ordinal()).findFirst().orElseThrow().id();
					context.runOnClient(c -> { // back to the list (from the explanation; already there after hiring)
						call(staff, "back");
						call(staff, "back");
					});
					select(context, staff, id);
					String panel = ClientStaffCases.panel(context, screen);
					int nameIndex = data(context, staff).staff().stream().filter(v -> v.id() == id).findFirst().orElseThrow().name(); // AF-9
					String name = context.computeOnClient(c -> Component.translatable(com.akf.tradeexpansion.core.ResidentMath.nameKey(nameIndex)).getString());
					// the site's name may be cut with "…" next to the villager's button
					check(panel.contains(squeeze(name)) && panel.contains(squeeze(pyramid).substring(0, 3)), "%s: the explorer's panel is %s", where, panel);
					ClientChecklistTests.checkLayout(context, result, where + " panel", size == SIZES[0], problems, null);
					context.setScreen(() -> null);
				}
			}
		} finally {
			resize(context, new int[] {854, 480, 0});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> MarketRegistry.get(server).setDirty());
			cleanUp(s);
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/**
	 * v1.68: the sites near the market (a distance), not near (grey, cannot be chosen) and not searched for yet; food left
	 * with the explorer by the "食料" button; its skill in the tooltip and in the chances of the sites it may change to.
	 */
	static void extras(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientStaffMoreCases.fresh(s, st -> {
			st.explorerSites = new ArrayList<>(new TradeExpansionConfig.Staff().explorerSites);
			st.explorerNearby = true;
			st.explorerSkillPerSuccess = 0.2;
			st.explorerSkillMax = 0.4;
		});
		Identifier pyramid = Identifier.withDefaultNamespace("desert_pyramid");
		s.world.getServer().runOnServer(server -> {
			Market market = market(server, s.stall);
			ExplorerSites.clear();
			ExplorerSites.set(market, pyramid, Optional.of(new ExplorerSites.Place(market.dimension(), market.center().offset(1200, 0, -500), 1300)));
			player(server).getInventory().add(new ItemStack(Items.BREAD, 64));
		});
		List<String> problems = new ArrayList<>();
		try {
			resize(context, SIZES[0]);
			Object staff = openTab(s);
			MarketScreen screen = screen(context);
			select(context, staff, -1);
			clickWidget(context, text(context, "hire.explorer"));
			mouseAway(context);
			// searched for one at a time (this world has none), without pressing anything
			check(waitClient(context, c -> ((StaffS2C) get(staff, "data")).sites().stream().noneMatch(x -> x.distance() == StaffS2C.Site.SEARCHING), 400),
					"the sites were not searched for: %s", data(context, staff).sites());
			check(squeeze(String.join("", rowStrings(context, screen, staff, 1))).contains(squeeze(text(context, "site.not_near"))),
					"the row of a site not near is %s", rowStrings(context, screen, staff, 1));
			ClientStaffCases.clickRow(context, screen, staff, 1);
			check(mode(context, staff).equals("PICK_GOODS"), "a site that is not near could be chosen");
			ClientStaffCases.clickRow(context, screen, staff, 0);
			check(mode(context, staff).equals("SETUP"), "the site near could not be chosen");
			clickWidget(context, text(context, "confirm", CoinItem.formatCopper(500)));
			mouseAway(context);
			check(waitClient(context, c -> !((StaffS2C) get(staff, "data")).staff().isEmpty(), 60), "no explorer was hired");
			context.waitTicks(3);
			StaffS2C.View hired = data(context, staff).staff().getFirst();
			select(context, staff, hired.id());
			clickWidget(context, text(context, "deposit_food"));
			mouseAway(context);
			check(waitClient(context, c -> ((StaffS2C) get(staff, "data")).staff().getFirst().food() == 16, 60), "\"%s\" left %d food items",
					text(context, "deposit_food"), data(context, staff).staff().getFirst().food());
			s.world.getServer().runOnServer(server -> { // one successful expedition: a skill of 0.2
				for (Employee e : MarketRegistry.get(server).employees()) if (e.id() == hired.id()) set(e, "trips", 1);
			});
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size);
					String where = String.format("%s %dx%d GUI %d explorer extras", language, size[0], size[1], size[2]);
					Object tab = openTab(s);
					MarketScreen shown = screen(context);
					select(context, tab, hired.id());
					String panel = ClientStaffCases.panel(context, shown);
					check(panel.contains(squeeze(text(context, "deposit_food"))), "%s: no food button in %s", where, panel);
					ClientChecklistTests.checkLayout(context, result, where + " panel", size == SIZES[0], problems, null);
					String tip = rowTooltip(context, shown, tab, 0);
					check(tip.contains(squeeze(text(context, "tooltip.explorer.skill", "20"))) && tip.contains(squeeze(text(context, "tooltip.explorer.food", 16))),
							"%s: the explorer's tooltip is %s", where, tip);
					context.runOnClient(c -> call(tab, "startChange"));
					context.waitTicks(5); // the list asked for has come; then no more of them for a while
					context.runOnClient(c -> {
						set(tab, "refresh", -10_000);
						set(tab, "data", searching((StaffS2C) get(tab, "data")));
					});
					context.waitTicks(1);
					String near = String.join("", rowStrings(context, shown, tab, 0));
					check(squeeze(near).contains(squeeze(text(context, "site.row", "2", "88"))), "%s: 85%% with a skill of 20%% is shown as %s", where, near);
					ClientChecklistTests.checkLayout(context, result, where + " sites", size == SIZES[0], problems, null);
					tip = rowTooltip(context, shown, tab, 0);
					check(tip.contains(squeeze(text(context, "site.distance", "1,300"))), "%s: the tooltip of the site near is %s", where, tip);
					rowTooltip(context, shown, tab, 1);
					context.setScreen(() -> null);
				}
			}
		} finally {
			resize(context, new int[] {854, 480, 0});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				ExplorerSites.clear();
				var inventory = player(server).getInventory();
				for (int i = 0; i < inventory.getContainerSize(); i++) if (inventory.getItem(i).is(Items.BREAD)) inventory.setItem(i, ItemStack.EMPTY);
			});
			cleanUp(s);
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static String text(ClientGameTestContext context, String key, Object... args) {
		return context.computeOnClient(c -> Component.translatable(K + key, args).getString());
	}

	/** {@code data} with the third site not searched for yet. */
	private static StaffS2C searching(StaffS2C d) {
		List<StaffS2C.Site> sites = new ArrayList<>(d.sites());
		StaffS2C.Site x = sites.get(2);
		sites.set(2, new StaffS2C.Site(x.site(), x.icon(), x.rolls(), x.days(), x.success(), x.fee(), x.provisions(), StaffS2C.Site.SEARCHING, x.minutesLeft()));
		return with(d, d.staff(), sites);
	}

	private static StaffS2C with(StaffS2C d, List<StaffS2C.View> staff, List<StaffS2C.Site> sites) {
		return new StaffS2C(d.marketId(), d.action(), d.result(), d.amount(), d.subject(), d.info(), staff, d.carrierGoods(), d.clerkGoods(),
				d.destinationGoods(), d.destinations(), d.hints(), d.carrierHints(), d.clerkHints(), d.orders(), d.orderGoods(), sites);
	}

	/** v1.68: in a normal world the default sites are searched for: what is found is really there, within the radius. */
	static void realSites(Session s, CaseResult.Builder result) {
		TestSingleplayerContext world = s.context.worldBuilder().adjustSettings(PostScreenshots::normalWorld).create();
		try {
			// Only its place matters: a market that is not registered
			Market market = world.getServer().computeOnServer(server -> new Market(999_999, server.overworld().dimension(), player(server).blockPosition(),
					MarketOrigin.NATURAL, 0));
			List<String> bad = new ArrayList<>();
			int found = 0;
			for (ExplorerMath.Site site : Explorers.sites()) { // one task each, like the server's own searches
				Identifier id = Identifier.parse(site.site());
				Boolean there = world.getServer().computeOnServer(server -> {
					Optional<ExplorerSites.Place> place = ExplorerSites.find(server, market, id);
					if (place.isEmpty()) return null;
					BlockPos pos = place.get().pos();
					ServerLevel level = server.getLevel(place.get().dimension());
					Structure structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(id);
					StructureStart start = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure);
					return start != null && !start.getPieces().isEmpty() && place.get().distance() <= TradeExpansionConfig.get().staff.explorerSearchRadius;
				});
				if (there == null) continue;
				found++;
				if (!there) bad.add(site.site());
			}
			check(bad.isEmpty(), "no such structure where it was found: %s", bad);
			check(found > 0, "none of the default sites was found near %s", market.center());
			AutotestReport.LOGGER.info("{} of the default explorer sites found near {}", found, market.center());
			// AB-2 (v1.85): the targets of adventure requests and maps for sale are never farther than adventure.maxDistance
			int limit = 3000;
			int targets = 0;
			List<String> outOfReach = new ArrayList<>();
			for (String id : TradeExpansionConfig.get().adventure.exploreStructures) {
				Double distance = world.getServer().computeOnServer(server -> {
					TradeExpansionConfig.get().adventure.maxDistance = limit;
					ServerLevel level = server.overworld();
					var structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(Identifier.parse(id)).orElse(null);
					if (structure == null || level.getChunkSource().getGeneratorState().getPlacementsForStructure(structure).isEmpty()) return null;
					BlockPos target = AdventureService.findTarget(level, market, structure, 0, MarketClock.now(level));
					return target == null ? null : market.horizontalDistanceTo(target);
				});
				if (distance == null) {
					if (world.getServer().computeOnServer(server -> !placed(server, id))) continue;
					outOfReach.add(id);
					continue;
				}
				targets++;
				check(distance <= limit, "%s is a target %s blocks away", id, distance);
			}
			check(targets > 0, "no target for adventure requests within %s blocks of %s", limit, market.center());
			notTheSamePlace(world, market);
			explorationsAreFound(world, market, outOfReach);
		} finally {
			world.getServer().runOnServer(server -> ExplorerSites.clear());
			world.close();
		}
	}

	/** AB-2 (v2.06): a place that was a target is avoided, also after the game forgot that a map points to it. */
	private static void notTheSamePlace(TestSingleplayerContext world, Market market) {
		Identifier id = Identifier.withDefaultNamespace("ruined_portal"); // many near every place
		BlockPos first = world.getServer().computeOnServer(server -> target(server, market, id));
		check(first != null, "no %s near %s", id, market.center());
		forgetMark(world, first, id);
		BlockPos again = world.getServer().computeOnServer(server -> target(server, market, id));
		check(first.equals(again), "the game did not forget the mark of %s: %s was found next", first, again);
		forgetMark(world, first, id);
		BlockPos other = world.getServer().computeOnServer(server -> {
			TargetData.get(server).add(market.dimension().identifier(), id, first, MarketClock.now(server.overworld()));
			return target(server, market, id);
		});
		AutotestReport.LOGGER.info("targets for {}: {}, then {}", id, first, other);
		check(other != null && !other.equals(first), "the target after %s is %s", first, other);
	}

	/** Whether the overworld generates structures of the kind {@code id}. */
	private static boolean placed(MinecraftServer server, String id) {
		var structure = server.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(Identifier.parse(id)).orElse(null);
		return structure != null && !server.overworld().getChunkSource().getGeneratorState().getPlacementsForStructure(structure).isEmpty();
	}

	/** AB-2 (v2.21): an exploration goes on to another kind of structure when the first one is not within reach. */
	private static void explorationsAreFound(TestSingleplayerContext world, Market market, List<String> outOfReach) {
		check(!outOfReach.isEmpty(), "every kind of structure is within reach of %s: nothing to go on from", market.center());
		// One kind within reach among others that are not (fewer than the kinds searched for one request)
		List<String> kinds = new ArrayList<>(outOfReach.subList(0, Math.min(5, outOfReach.size())));
		kinds.add("minecraft:ruined_portal");
		int days = 10;
		int posted = 0;
		for (int i = 0; i < days; i++) {
			int day = i;
			posted += world.getServer().computeOnServer(server -> {
				TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
				double chance = config.requestChance, bounties = config.bountyShare;
				boolean escort = config.escort;
				List<String> structures = config.exploreStructures;
				config.exploreStructures = kinds;
				config.requestChance = 1;
				config.bountyShare = 0;
				config.escort = false;
				try {
					market.requests().removeIf(r -> r.isAdventure());
					long now = MarketClock.now(server.overworld()) + day * 24_000L; // the searches of another day
					AdventureService.fill(server, market, new java.util.Random(day), now);
					return (int) AdventureService.count(market);
				} finally {
					config.requestChance = chance;
					config.bountyShare = bounties;
					config.escort = escort;
					config.exploreStructures = structures;
				}
			});
		}
		AutotestReport.LOGGER.info("explorations: {} of {} days, one kind within reach among {}", posted, days, kinds);
		check(posted == days, "only %s explorations in %s days, one kind is within reach among %s", posted, days, kinds);
	}

	private static BlockPos target(MinecraftServer server, Market market, Identifier id) {
		ServerLevel level = server.overworld();
		return AdventureService.findTarget(level, market, level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(id).orElseThrow(), 0,
				MarketClock.now(level));
	}

	/** Takes back the mark "a map points here", like loading a chunk again that was not saved since. */
	private static void forgetMark(TestSingleplayerContext world, BlockPos pos, Identifier id) {
		world.getServer().runOnServer(server -> {
			ServerLevel level = server.overworld();
			var chunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS);
			chunk.getStartForStructure(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(id)).setReferences(0);
			level.onStructureStartsAvailable(chunk);
		});
	}

	private static void resize(ClientGameTestContext context, int[] size) {
		context.getInput().resizeWindow(size[0], size[1]);
		context.runOnClient(client -> {
			client.options.guiScale().set(size[2]);
			client.resizeGui();
		});
		context.waitTicks(3);
	}
}
