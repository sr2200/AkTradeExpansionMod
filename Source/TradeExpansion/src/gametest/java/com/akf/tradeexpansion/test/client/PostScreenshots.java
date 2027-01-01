package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.adventure.Museum;
import com.akf.tradeexpansion.block.MarketStallBlockEntity;
import com.akf.tradeexpansion.board.AuctionService;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.company.CompanyData;
import com.akf.tradeexpansion.company.CompanyMatches;
import com.akf.tradeexpansion.company.CompanyRanks;
import com.akf.tradeexpansion.company.CompanyService;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.FacilityCatalog;
import com.akf.tradeexpansion.data.FacilityDefinition;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.development.FacilityBuilder;
import com.akf.tradeexpansion.development.SiteFinder;
import com.akf.tradeexpansion.entity.TraderEntity;
import com.akf.tradeexpansion.event.EventService;
import com.akf.tradeexpansion.market.AuctionLot;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketAccess;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.network.CompanyRequestC2S;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.rival.RivalService;
import com.akf.tradeexpansion.test.AutotestReport;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Screenshots for the download page (docs/release/post-draft.md), taken by release.bat through shots.bat
 * (runClientGameTestShots, system property {@code ak.autotest.shots}). A normal world with a fixed seed: the village
 * with a generated stall (or, when none of the nearest villages has one, a stall building put in the first village),
 * grown with the buildings of the village development and the player's own company, a few named markets further away
 * with news and auctions, and a price history for the graph. The images (1920x1080) go to {@code ak.shots.dir}:
 * stall, village, museum, trade, board, auction, company.
 */
final class PostScreenshots {
	/** World seed: the first villages around spawn are searched for a generated stall. */
	private static final String SEED = "20261114";
	private static final int WIDTH = 1920;
	private static final int HEIGHT = 1080;
	/** Screens are drawn smaller than "auto" (4): ten rows of a list instead of six. */
	private static final int GUI_SCALE = 3;
	/** Longest wait for the chunks of a view: the farthest ones of the new world are never all drawn. */
	private static final int CHUNK_TICKS = 500;
	/** Facilities to put up, in the order tried (each takes the nearest free site). */
	private static final List<String> FACILITIES = List.of("fountain", "clock_tower", "company_hall", "inn", "museum", "tavern", "market_hall", "guild_hall");
	/** Of these, those raised to level 3 (the taller look). */
	private static final List<String> RAISED = List.of("clock_tower", "inn", "tavern");
	private static final String HOME_NAME = "麦の丘の村";
	private static final List<String> OTHER_NAMES = List.of("せせらぎ市場", "石切り場の市", "みずうみの港市", "東の森の村", "風見の丘", "砂利浜の市場");
	private static final String COMPANY = "暁商会";

	private PostScreenshots() {
	}

	record Village(BlockPos stall, Direction facing, long market) {
	}

	static void run(ClientGameTestContext context) {
		Path dir = Path.of(System.getProperty("ak.shots.dir", AutotestReport.directory().resolve("post-screenshots").toString()));
		List<String> failed = new ArrayList<>();
		// Before the world: the integrated server takes its view distance from here when it starts.
		context.runOnClient(client -> {
			client.options.renderDistance().set(12);
			client.options.bobView().set(false);
		});
		TestSingleplayerContext world = context.worldBuilder().adjustSettings(PostScreenshots::normalWorld).create();
		try {
			context.getInput().resizeWindow(WIDTH, HEIGHT);
			context.runOnClient(client -> {
				client.options.guiScale().set(GUI_SCALE);
				client.resizeGui();
				// No hotbar or chat in the pictures (screens are still drawn).
				if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			world.getServer().runCommand("time set 6000");
			world.getServer().runCommand("weather clear");
			if (System.getProperty("ak.shots.only", "").equals("staff")) {
				staffShots(context, world, dir, failed);
				check(failed.isEmpty(), "screenshots not taken: %s (see the log)", failed);
				return;
			}
			Village village = world.getServer().computeOnServer(PostScreenshots::prepareVillage);
			AutotestReport.LOGGER.info("SHOTS village stall at {} facing {}, market #{}", village.stall(), village.facing(), village.market());

			shot(failed, "stall", () -> stallShot(context, world, village, dir));
			shot(failed, "village", () -> {
				foundCompany(context, world, village);
				List<Facility> buildings = world.getServer().computeOnServer(server -> buildFacilities(server, village));
				villageShot(context, world, village, buildings, dir);
			});
			shot(failed, "museum", () -> museumShot(context, world, village, dir));
			shot(failed, "trade", () -> tradeShot(context, world, village, dir));
			shot(failed, "board", () -> boardShot(context, world, village, dir));
			shot(failed, "auction", () -> auctionShot(context, world, village, dir));
			shot(failed, "company", () -> companyShot(context, world, village, dir));
		} finally {
			context.setScreen(() -> null);
			context.runOnClient(client -> {
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			world.close();
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(client -> {
				client.options.guiScale().set(0);
				client.options.renderDistance().set(5);
				client.resizeGui();
			});
		}
		check(failed.isEmpty(), "screenshots not taken: %s (see the log)", failed);
	}

	/**
	 * Checklist 43-10 (not for the download page; -Pautotest.shotsOnly=staff): six clerks each at the stalls of the
	 * nearest villages, where they stand by themselves, from two sides above; the log says what each stands on.
	 */
	private static void staffShots(ClientGameTestContext context, TestSingleplayerContext world, Path dir, List<String> failed) {
		int[][] from = {{0, 0}, {800, 0}, {0, 800}, {-800, 0}, {0, -800}, {1600, 0}, {-1600, 0}, {0, 1600}};
		List<BlockPos> seen = new ArrayList<>();
		int number = 0;
		for (int[] f : from) {
			if (number >= 5) break;
			BlockPos stall = world.getServer().computeOnServer(server -> {
				ServerLevel level = server.overworld();
				var villages = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(StructureTags.VILLAGE);
				var near = level.getChunkSource().getGenerator().findNearestMapStructure(level, villages, level.getRespawnData().pos().offset(f[0], 0, f[1]), 60, false);
				if (near == null || seen.contains(near.getFirst())) return null;
				seen.add(near.getFirst());
				BlockPos found = findStall(level, near.getFirst());
				return found != null ? found : putStallBuilding(level, near.getFirst());
			});
			if (stall == null) continue;
			int village = ++number;
			shot(failed, "staff_" + village, () -> {
				world.getServer().runCommand("gamemode spectator @a");
				world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %d %d %d", stall.getX(), stall.getY() + 12, stall.getZ()));
				context.waitTicks(60);
				BlockPos center = world.getServer().computeOnServer(server -> {
					ServerLevel level = server.overworld();
					Market market = ((MarketStallBlockEntity) level.getBlockEntity(stall)).resolveMarket(level).market();
					MarketRegistry registry = MarketRegistry.get(server);
					Identifier good = market.regularGoods().getFirst();
					ServerPlayer player = player(server);
					for (int i = 0; i < 6; i++) {
						registry.employees().add(clerk(registry.takeEmployeeId(), player, market.id(), good, MarketClock.now(level)));
					}
					com.akf.tradeexpansion.staff.HiredHands.update(server, registry);
					return market.center();
				});
				context.waitTicks(20);
				Vec3 target = Vec3.atCenterOf(center);
				world.getServer().runOnServer(server -> {
					ServerLevel level = server.overworld();
					var hands = level.getEntitiesOfClass(com.akf.tradeexpansion.entity.HiredHandEntity.class, new AABB(center).inflate(12));
					AutotestReport.LOGGER.info("SHOTS staff village {} at {} ({}): {} of 6 stand there", village, center.toShortString(),
							FacilityBuilder.style(level, center), hands.size());
					for (var hand : hands) {
						BlockPos p = hand.blockPosition();
						AutotestReport.LOGGER.info("SHOTS staff {} on {} dx {} dy {} dz {} (from the stall {} {})", village, level.getBlockState(p.below()),
								p.getX() - center.getX(), p.getY() - center.getY(), p.getZ() - center.getZ(), p.getX() - stall.getX(), p.getZ() - stall.getZ());
					}
				});
				Direction facing = world.getServer().computeOnServer(server -> server.overworld().getBlockState(stall).getValue(HorizontalDirectionalBlock.FACING));
				double front = Math.toDegrees(Math.atan2(facing.getStepZ(), facing.getStepX()));
				for (int side = 0; side < 2; side++) {
					double yaw = front + 30 + side * 180;
					Vec3 eye = world.getServer().computeOnServer(server -> findView(server.overworld(), target, yaw, new double[] {9, 11, 7}, new double[] {9, 12}));
					view(context, world, eye, target);
					save(context, dir, "staff_" + village + (side == 0 ? "a" : "b"));
				}
			});
		}
		check(number > 0, "no village found around spawn");
	}

	/** Employee.hire is the mod's own; the employee needs no trade screen, reputation or fee this way. */
	private static com.akf.tradeexpansion.staff.Employee clerk(int id, ServerPlayer owner, long market, Identifier good, long now) {
		for (var m : com.akf.tradeexpansion.staff.Employee.class.getDeclaredMethods()) {
			if (!m.getName().equals("hire")) continue;
			try {
				m.setAccessible(true);
				return (com.akf.tradeexpansion.staff.Employee) m.invoke(null, id, owner.getUUID(), owner.getPlainTextName(),
						com.akf.tradeexpansion.staff.Employee.Role.CLERK, market, good, -1L, 0, 1L, 1L, now, 24_000L);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		}
		throw new AssertionError("no Employee.hire");
	}

	private interface Shot {
		void take() throws Exception;
	}

	private static void shot(List<String> failed, String name, Shot shot) {
		try {
			shot.take();
		} catch (Throwable t) {
			AutotestReport.LOGGER.error("Screenshot {} failed", name, t);
			failed.add(name);
		}
	}

	static void normalWorld(WorldCreationUiState creator) {
		var preset = creator.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL);
		creator.setWorldType(new WorldCreationUiState.WorldTypeEntry(preset));
		creator.setSeed(SEED);
		creator.setGenerateStructures(true);
	}

	// ---- the world

	/** Finds a village with a generated stall (or puts a stall building in the first one), its market and other markets. */
	static Village prepareVillage(MinecraftServer server) {
		ServerLevel level = server.overworld();
		var villages = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(StructureTags.VILLAGE);
		BlockPos spawn = level.getRespawnData().pos();
		List<BlockPos> found = new ArrayList<>();
		BlockPos stall = null;
		// The nearest village from a few points around spawn: the first with a stall wins.
		int[][] from = {{0, 0}, {800, 0}, {0, 800}, {-800, 0}, {0, -800}, {800, 800}, {-800, -800}};
		for (int[] f : from) {
			var near = level.getChunkSource().getGenerator().findNearestMapStructure(level, villages, spawn.offset(f[0], 0, f[1]), 60, false);
			if (near == null || found.contains(near.getFirst())) continue;
			BlockPos center = near.getFirst();
			found.add(center);
			stall = findStall(level, center);
			if (stall != null) break;
		}
		check(!found.isEmpty(), "no village found around spawn");
		if (stall == null) stall = putStallBuilding(level, found.getFirst());
		MarketStallBlockEntity entity = (MarketStallBlockEntity) level.getBlockEntity(stall);
		Market market = entity.resolveMarket(level).market();
		check(market != null, "the stall at %s has no market", stall);
		entity.ensureTrader(level, market.id());
		Direction facing = level.getBlockState(stall).getValue(HorizontalDirectionalBlock.FACING);
		market.setName(HOME_NAME);
		otherMarkets(level, market);
		priceHistory(level, market);
		ServerPlayer player = player(server);
		WalletService.give(player, 17_480); // 5,000c of it found the company
		// What a merchant carries
		for (ItemStack stack : List.of(new ItemStack(Items.WHEAT, 64), new ItemStack(Items.WHEAT, 64), new ItemStack(Items.IRON_INGOT, 32),
				new ItemStack(Items.LEATHER, 18), new ItemStack(Items.AMETHYST_SHARD, 12), new ItemStack(Items.HONEY_BOTTLE, 6))) {
			player.getInventory().add(stack);
		}
		return new Village(stall.immutable(), facing, market.id());
	}

	/** A stall of a generated village building within 96 blocks of the village center (chunks generated here). */
	static BlockPos findStall(ServerLevel level, BlockPos center) {
		BlockPos best = null;
		for (int cx = (center.getX() >> 4) - 6; cx <= (center.getX() >> 4) + 6; cx++) {
			for (int cz = (center.getZ() >> 4) - 6; cz <= (center.getZ() >> 4) + 6; cz++) {
				for (var be : level.getChunk(cx, cz).getBlockEntities().values()) {
					if (be instanceof MarketStallBlockEntity && (best == null || be.getBlockPos().distSqr(center) < best.distSqr(center))) {
						best = be.getBlockPos();
					}
				}
			}
		}
		return best;
	}

	/** Puts the plains stall building (with its trader) on the ground next to the village center. */
	private static BlockPos putStallBuilding(ServerLevel level, BlockPos center) {
		StructureTemplate template = level.getServer().getStructureTemplateManager()
				.get(Identifier.fromNamespaceAndPath("ak_trade_expansion", "village/plains/market_stall")).orElseThrow();
		BlockPos ground = ground(level.getServer(), center.getX() + 12, center.getZ());
		var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings()
				.addProcessor(net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor.INSTANCE); // as in a village
		template.placeInWorld(level, ground.below(), ground.below(), settings, level.getRandom(), 3);
		for (BlockPos p : BlockPos.betweenClosed(ground.below(), ground.offset(template.getSize().getX(), template.getSize().getY(), template.getSize().getZ()))) {
			if (level.getBlockState(p).is(ModBlocks.MARKET_STALL)) return p.immutable();
		}
		throw new AssertionError("the stall building put at " + ground + " has no stall");
	}

	/** Six markets 200–400 blocks away (stalls on the ground), guild news from two of them, an event and three auctions. */
	private static void otherMarkets(ServerLevel level, Market home) {
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		int[][] offsets = {{230, 70}, {-160, 230}, {110, -280}, {330, -60}, {-300, -120}, {60, 390}};
		List<Market> others = new ArrayList<>();
		for (int[] o : offsets) {
			BlockPos pos = ground(level.getServer(), home.center().getX() + o[0], home.center().getZ() + o[1]);
			level.setBlockAndUpdate(pos, ModBlocks.MARKET_STALL.defaultBlockState());
			if (level.getBlockEntity(pos) instanceof MarketStallBlockEntity stall) {
				Market m = stall.resolveMarket(level).market();
				if (m != null && m != home) {
					m.setName(OTHER_NAMES.get(others.size()));
					others.add(m);
				}
			}
		}
		long now = MarketClock.now(level);
		for (Market m : others.subList(0, Math.min(2, others.size()))) {
			MarketUpkeep.touch(level, m);
			RivalService.startNow(level, registry, m, MarketUpkeep.touch(level, m));
		}
		// Some trading in the other markets, so the board shows deals.
		Random random = new Random(7);
		for (Market m : others) {
			m.goods().forEach((id, state) -> {
				var params = m.params(id);
				if (params != null) state.setPressure(params.clampPressure(state.pressure() + (random.nextDouble() - 0.5) * 40));
			});
			m.refresh(now);
		}
		if (EventService.startNow(level, registry, id("bumper_harvest"), home, now) == null) AutotestReport.LOGGER.warn("SHOTS no harvest at the village");
		// Auctions: elytra at the village, a totem at another market, each with a guild's bid
		long today = AuctionService.today(level.getServer());
		List<Identifier> guilds = List.copyOf(RivalGuilds.all().keySet());
		home.setAuction(AuctionLot.open("minecraft:elytra", 6000, today, today + 3, 3000, guilds.getFirst(), 4000).withGuildBid(3300, today));
		if (!others.isEmpty()) {
			others.getFirst().setAuction(AuctionLot.open("minecraft:totem_of_undying", 2400, today, today + 2, 1200, guilds.getLast(), 2000).withGuildBid(1450, today));
		}
		if (others.size() > 2) {
			others.get(2).setAuction(AuctionLot.open("minecraft:enchanted_golden_apple", 4200, today, today + 1, 2100, guilds.get(1), 3000).withGuildBid(2310, today));
		}
		registry.setDirty();
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("ak_trade_expansion", path);
	}

	/** The player's banner: blue with a golden sun and border. */
	private static ItemStack banner(ServerLevel level) {
		var patterns = level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
		ItemStack stack = new ItemStack(Items.BANNER.blue());
		stack.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers.Builder()
				.add(patterns.getOrThrow(BannerPatterns.CIRCLE_MIDDLE), DyeColor.YELLOW)
				.add(patterns.getOrThrow(BannerPatterns.BORDER), DyeColor.YELLOW).build());
		return stack;
	}

	/** A company of the player with its seat in the village: a guild's challenge, all guilds beaten (for the hall's frames). */
	private static void foundCompany(ClientGameTestContext context, TestSingleplayerContext world, Village village) {
		world.getServer().runOnServer(server -> {
			TradeExpansionConfig config = ConfigManager.copy(TradeExpansionConfig.get());
			config.merchant.ranks = false;
			ConfigManager.apply(config);
			ServerPlayer player = player(server);
			Market market = MarketRegistry.get(server).get(village.market());
			market.setStanding(new Market.Standing(player.getUUID(), 400, MarketClock.now(server.overworld())));
		});
		openMarket(context, world, village);
		world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			Market market = MarketRegistry.get(server).get(village.market());
			ItemStack held = player.getMainHandItem().copy();
			player.setItemInHand(InteractionHand.MAIN_HAND, banner(server.overworld()));
			CompanyService.handle(player, new CompanyRequestC2S(market.id(), CompanyRequestC2S.Action.FOUND, 0, COMPANY, false));
			player.setItemInHand(InteractionHand.MAIN_HAND, held);
			CompanyData.Company company = CompanyData.get(server).find(player.getUUID());
			check(company != null, "no company was founded");
			CompanyRanks.set(player, 3);
			company.matches().beaten().addAll(RivalGuilds.all().keySet());
			set(company, "funds", 8_600L);
			if (CompanyMatches.challenge(player, market, null) != null) AutotestReport.LOGGER.warn("SHOTS no guild challenges the company");
		});
		context.setScreen(() -> null);
		context.waitTicks(5);
	}

	/** Ten days of price history (a random walk) for every good of the market: the graph has something to show. */
	private static void priceHistory(ServerLevel level, Market market) {
		long now = MarketUpkeep.touch(level, market);
		Random random = new Random(11);
		for (var entry : market.goods().entrySet()) {
			GoodState state = entry.getValue();
			var params = market.params(entry.getKey());
			if (params == null) continue;
			List<Double> history = state.history();
			history.clear();
			double x = (random.nextDouble() - 0.5) * 20;
			for (int day = 0; day < 10; day++) {
				x = params.clampPressure(Math.clamp(x + (random.nextDouble() - 0.5) * 18, -40, 40));
				history.add(x);
			}
			state.setPressure(x);
		}
		market.refresh(now);
		MarketRegistry.get(level.getServer()).setDirty();
	}

	/** Puts up {@link #FACILITIES} at once (as finished buildings with the player's crest). @return them */
	private static List<Facility> buildFacilities(MinecraftServer server, Village village) {
		ServerLevel level = server.overworld();
		Market market = MarketRegistry.get(server).get(village.market());
		long now = MarketClock.now(level);
		List<Facility> built = new ArrayList<>();
		for (String name : FACILITIES) {
			Identifier id = Identifier.fromNamespaceAndPath("ak_trade_expansion", name);
			FacilityDefinition def = FacilityCatalog.get(id);
			if (def == null) continue;
			String style = FacilityBuilder.style(level, market.center());
			StructureTemplate template = FacilityBuilder.template(server, def, style).orElse(null);
			if (template == null) continue;
			SiteFinder.Site site = SiteFinder.find(level, market, template, def.landRows()).site();
			if (site == null) {
				AutotestReport.LOGGER.info("SHOTS no site for {}", id);
				continue;
			}
			Facility facility = new Facility(id, def.kind());
			facility.start(site.origin(), site.rotation(), site.front(), site.box(), style, now, now);
			ServerPlayer player = player(server);
			facility.setBuilder(player.getUUID(), player.getPlainTextName());
			facility.setCrest(CompanyData.get(server).find(player.getUUID()).crest());
			market.facilities().put(id, facility);
			FacilityBuilder.completeNow(level, market);
			for (int next = 2; RAISED.contains(name) && next <= 3; next++) {
				boolean tall = next == 3 && FacilityBuilder.template(server, def, style, 3, true, "a").isPresent();
				facility.startUpgrade("a", tall, now);
				FacilityBuilder.completeNow(level, market);
			}
			AutotestReport.LOGGER.info("SHOTS {} level {} at {}", id, facility.level(), facility.box());
			built.add(facility);
		}
		MarketRegistry.get(server).setDirty();
		check(!built.isEmpty(), "no facility found a site around the market");
		return built;
	}

	// ---- the shots

	private static void stallShot(ClientGameTestContext context, TestSingleplayerContext world, Village village, Path dir) {
		BlockPos s = village.stall();
		Direction f = village.facing();
		// The trader stands in front of the stall: look at the trader with the stall behind it.
		Vec3 target = new Vec3(s.getX() + 0.5 + f.getStepX() * 0.6, s.getY() + 1.0, s.getZ() + 0.5 + f.getStepZ() * 0.6);
		double baseYaw = Math.toDegrees(Math.atan2(f.getStepZ(), f.getStepX()));
		Vec3 eye = world.getServer().computeOnServer(server -> findView(server.overworld(), target, baseYaw, new double[] {7, 8, 6, 9, 5},
				new double[] {2.0, 3.0, 1.2}));
		// The trader looks around on its own (and not at a spectator): its head was caught turned down, the face hidden
		// under the hood. Hold it still, facing the camera, while the picture is taken.
		boolean posed = world.getServer().computeOnServer(server -> poseTrader(server.overworld(), s, eye, true));
		if (!posed) AutotestReport.LOGGER.warn("SHOTS no trader near the stall at {}", s);
		try {
			view(context, world, eye, target, CHUNK_TICKS);
			world.getServer().runOnServer(server -> poseTrader(server.overworld(), s, eye, true));
			context.waitTicks(10);
			save(context, dir, "stall");
		} finally {
			world.getServer().runOnServer(server -> poseTrader(server.overworld(), s, eye, false));
		}
	}

	/**
	 * Turns the trader of the stall (body and head) to look at {@code eye} and stops its AI ({@code hold}), or lets it
	 * move again. @return whether a trader was found
	 */
	private static boolean poseTrader(ServerLevel level, BlockPos stall, Vec3 eye, boolean hold) {
		var traders = level.getEntitiesOfClass(TraderEntity.class, new AABB(stall).inflate(4));
		for (TraderEntity trader : traders) {
			trader.setNoAi(hold);
			if (!hold) continue;
			Vec3 d = eye.subtract(trader.getEyePosition());
			float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
			// A little less than straight at the camera: the face stays under the hood but the eyes show.
			float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z))) * 0.7f;
			trader.setYRot(yaw);
			trader.setYBodyRot(yaw);
			trader.setYHeadRot(yaw);
			trader.setXRot(pitch);
			trader.yRotO = yaw;
			trader.xRotO = pitch;
			trader.setDeltaMovement(Vec3.ZERO);
		}
		return !traders.isEmpty();
	}

	/**
	 * The grown village from above: of the eyes around the stall, the one that sees the most of the buildings (each
	 * counts more the nearer it is and with its front in sight; the stall too), without anything between or close by.
	 */
	private static void villageShot(ClientGameTestContext context, TestSingleplayerContext world, Village village, List<Facility> buildings, Path dir) {
		world.getServer().runCommand("time set 1500");
		Vec3[] best = world.getServer().computeOnServer(server -> bestView(server.overworld(), village, buildings));
		view(context, world, best[0], best[1], CHUNK_TICKS);
		save(context, dir, "village");
		world.getServer().runCommand("time set 6000");
	}

	private static Vec3[] bestView(ServerLevel level, Village village, List<Facility> buildings) {
		List<Vec3> marks = new ArrayList<>();
		for (Facility f : buildings) {
			BoundingBox b = f.box();
			marks.add(new Vec3((b.minX() + b.maxX() + 1) / 2.0, b.maxY() + 0.5, (b.minZ() + b.maxZ() + 1) / 2.0));
		}
		marks.add(Vec3.atCenterOf(village.stall()).add(0, 4, 0));
		Vec3 middle = Vec3.ZERO;
		for (Vec3 m : marks) middle = middle.add(m.scale(1.0 / marks.size()));
		Vec3[] best = null;
		double bestScore = Double.NEGATIVE_INFINITY;
		for (int yaw = 0; yaw < 360; yaw += 10) {
			for (double distance : new double[] {24, 32, 40, 48}) {
				for (double height : new double[] {8, 13, 18}) {
					double a = Math.toRadians(yaw);
					Vec3 eye = middle.add(Math.cos(a) * distance, height, Math.sin(a) * distance);
					Vec3 target = middle.add(0, -4, 0);
					Vec3 look = target.subtract(eye).normalize();
					if (!level.getBlockState(BlockPos.containing(eye)).isAir()) continue;
					double score = 0;
					if (buildings.stream().anyMatch(f -> AABB.of(f.box()).inflate(9).contains(eye))) continue;
					for (int i = 0; i < marks.size(); i++) {
						Vec3 m = marks.get(i);
						Vec3 d = m.subtract(eye);
						double across = Math.toDegrees(Math.acos(Math.clamp((d.x * look.x + d.z * look.z) / (Math.hypot(d.x, d.z) * Math.hypot(look.x, look.z)), -1, 1)));
						if (across > 42 || d.length() < 12) continue;
						if (!clear(level, eye, m)) continue;
						score += 1 + 12 / d.length();
						if (i < buildings.size()) {
							Direction front = SiteFinder.facing(buildings.get(i).rotation());
							score += 1.5 * -(d.x * front.getStepX() + d.z * front.getStepZ()) / Math.hypot(d.x, d.z);
						}
					}
					if (score > bestScore) {
						bestScore = score;
						best = new Vec3[] {eye, target};
					}
				}
			}
		}
		check(best != null, "no view of the village");
		AutotestReport.LOGGER.info("SHOTS village from {} (score {})", best[0], bestScore);
		return best;
	}

	/** Inside the museum with exhibits of its sections on the walls, from the door to the back wall. */
	private static void museumShot(ClientGameTestContext context, TestSingleplayerContext world, Village village, Path dir) {
		Vec3[] room = world.getServer().computeOnServer(server -> {
			Market market = MarketRegistry.get(server).get(village.market());
			Facility museum = market.facilities().get(id("museum"));
			check(museum != null, "the museum found no site");
			List<List<String>> sections = new ArrayList<>();
			for (Museum.Section section : List.of(Museum.Section.ANTIQUES, Museum.Section.TRIMS, Museum.Section.SHERDS, Museum.Section.DISCS)) sections.add(section.items());
			for (int i = 0; i < 40; i++) {
				for (List<String> items : sections) if (i < items.size()) market.museum().add(items.get(i));
			}
			Museum.syncFrames(server.overworld(), market, museum);
			// From inside the door along the middle of the room to the back wall
			BoundingBox b = museum.box();
			Direction front = SiteFinder.facing(museum.rotation());
			double half = (front.getAxis() == Direction.Axis.X ? b.getXSpan() : b.getZSpan()) / 2.0;
			Vec3 middle = new Vec3((b.minX() + b.maxX() + 1) / 2.0, b.minY() + 2.7, (b.minZ() + b.maxZ() + 1) / 2.0);
			Vec3 out = new Vec3(front.getStepX(), 0, front.getStepZ());
			return new Vec3[] {middle.add(out.scale(half - 2.2)), middle.add(out.scale(-half)).add(0, -0.4, 0)};
		});
		world.getServer().runCommand("effect give @a minecraft:night_vision infinite 0 true");
		int fov = context.computeOnClient(client -> client.options.fov().get());
		try {
			context.runOnClient(client -> client.options.fov().set(85));
			view(context, world, room[0], room[1], CHUNK_TICKS);
			save(context, dir, "museum");
		} finally {
			context.runOnClient(client -> client.options.fov().set(fov));
			world.getServer().runCommand("effect clear @a");
		}
	}

	private static void tradeShot(ClientGameTestContext context, TestSingleplayerContext world, Village village, Path dir) {
		// Again: the grown village deals in more goods than at the start, and those have no history yet
		world.getServer().runOnServer(server -> priceHistory(server.overworld(), MarketRegistry.get(server).get(village.market())));
		MarketScreen screen = openMarket(context, world, village);
		context.clickScreenButton("screen.ak_trade_expansion.tab.buy");
		context.waitTicks(3);
		List<MarketSnapshotS2C.GoodView> goods = visibleGoods(context, screen);
		check(goods.size() >= 3, "the buy tab lists only %d goods", goods.size());
		// Hover the most expensive good without a row tooltip that eight can be bought of (the graph is then drawn right of
		// the mouse; cheap goods draw a flat line), in the fourth row: the graph covers the empty middle of the rows.
		int hover = 2;
		double best = -1;
		for (int i = 2; i < goods.size(); i++) {
			MarketSnapshotS2C.GoodView v = goods.get(i);
			boolean tooltip = context.computeOnClient(client -> !((List<?>) call(screen, "rowTooltip", v)).isEmpty());
			if (!tooltip && v.params().basePrice() > best && v.params().basePrice() < 200) {
				best = v.params().basePrice();
				hover = i;
			}
		}
		int rows = context.computeOnClient(client -> (Integer) get(screen, "rows"));
		int scroll = Math.max(0, Math.min(hover - 3, goods.size() - rows));
		int row = hover - scroll;
		// The hovered good is also the selected one (quantity 8: the panel shows a total).
		select(context, screen, goods.get(hover).goods());
		context.runOnClient(client -> {
			set(screen, "quantity", 8);
			set(screen, "scroll", scroll);
			call(screen, "updateButtons");
		});
		int rowY = context.computeOnClient(client -> topPos(screen)) + constant(MarketScreen.class, "LIST_Y") + row * constant(MarketScreen.class, "ROW_H");
		hoverAt(context, listX(context, screen) + 50, rowY + constant(MarketScreen.class, "ROW_H") / 2.0);
		context.waitTicks(5);
		save(context, dir, "trade");
		mouseAway(context);
		context.setScreen(() -> null);
	}

	private static void auctionShot(ClientGameTestContext context, TestSingleplayerContext world, Village village, Path dir) {
		MarketScreen screen = openMarket(context, world, village);
		context.clickScreenButton("screen.ak_trade_expansion.tab.board");
		context.waitTicks(20);
		ClientDisplayCases.boardView(context, screen, "AUCTIONS");
		int x = context.computeOnClient(c -> leftPos(screen)) + constant(MarketScreen.class, "LIST_X") + 20;
		hoverAt(context, x, ClientDisplayCases.boardRowsY(context, screen) + 5);
		context.getInput().pressMouse(1);
		context.waitTicks(5);
		mouseAway(context);
		save(context, dir, "auction");
		context.setScreen(() -> null);
	}

	private static void companyShot(ClientGameTestContext context, TestSingleplayerContext world, Village village, Path dir) {
		// A third of the trade (now: the guilds' part grows with the level of the market)
		world.getServer().runOnServer(server -> {
			Market market = MarketRegistry.get(server).get(village.market());
			CompanyData.Company company = CompanyData.get(server).find(player(server).getUUID());
			double rivals = CompanyMath.rivalPoints(market.level(), TradeExpansionConfig.get().company.rivalStrength);
			company.branch(market.id()).setPoints(Math.round(rivals * 0.45), MarketClock.now(server.overworld()));
		});
		MarketScreen screen = openMarket(context, world, village);
		Object tab = context.computeOnClient(c -> get(screen, "companyTab"));
		check(waitClient(context, c -> get(tab, "data") != null, 60), "no company data");
		context.clickScreenButton("screen.ak_trade_expansion.tab.company");
		context.waitTicks(10);
		mouseAway(context);
		save(context, dir, "company");
		context.setScreen(() -> null);
	}

	private static void boardShot(ClientGameTestContext context, TestSingleplayerContext world, Village village, Path dir) {
		// Calmer prices than for the graph: with those the board tells of gains no player sees (+742%)
		world.getServer().runOnServer(server -> {
			MarketRegistry registry = MarketRegistry.get(server);
			for (Market m : registry.all()) {
				long now = MarketUpkeep.touch(server.overworld(), m);
				m.goods().values().forEach(state -> state.setPressure(state.pressure() * 0.25));
				m.refresh(now);
			}
			registry.setDirty();
		});
		MarketScreen screen = openMarket(context, world, village);
		context.clickScreenButton("screen.ak_trade_expansion.tab.board");
		context.waitTicks(20);
		// The farthest market (the last row): its good buys on the right, its tooltip clear of the buttons and the other rows
		int x = context.computeOnClient(c -> leftPos(screen)) + constant(MarketScreen.class, "LIST_X") + 90;
		hoverAt(context, x, ClientDisplayCases.boardRowsY(context, screen) + (OTHER_NAMES.size() - 1) * constant(MarketScreen.class, "ROW_H") + 14);
		context.waitTicks(3);
		save(context, dir, "board");
		context.setScreen(() -> null);
	}

	/**
	 * Moves the mouse to a point in GUI pixels and corrects it with the position the game reads back (at 1920x1080 the
	 * window coordinates need not match the GUI scale exactly).
	 */
	private static void hoverAt(ClientGameTestContext context, double guiX, double guiY) {
		moveTo(context, guiX, guiY);
		// 26.4 has no MouseHandler.xpos(): the window position is estimated from the GUI one, then corrected step by step.
		double[] raw = null;
		for (int i = 0; i < 3; i++) {
			double[] now = context.computeOnClient(client -> new double[] {
					client.mouseHandler.getScaledXPos(client.getWindow()), client.mouseHandler.getScaledYPos(client.getWindow()),
					(double) client.getWindow().getScreenWidth() / client.getWindow().getGuiScaledWidth(),
					(double) client.getWindow().getScreenHeight() / client.getWindow().getGuiScaledHeight()});
			double dx = guiX - now[0];
			double dy = guiY - now[1];
			if (Math.abs(dx) < 1 && Math.abs(dy) < 1) return;
			if (raw == null) raw = new double[] {now[0] * now[2], now[1] * now[3]};
			raw[0] += dx * now[2];
			raw[1] += dy * now[3];
			context.getInput().setCursorPos(raw[0], raw[1]);
			context.waitTicks(1);
		}
	}

	/** Opens the market screen of the village stall, standing behind its trader. */
	private static MarketScreen openMarket(ClientGameTestContext context, TestSingleplayerContext world, Village village) {
		BlockPos s = village.stall();
		Direction f = village.facing();
		world.getServer().runCommand("gamemode survival @a");
		Vec3 at = new Vec3(s.getX() + 0.5 + f.getStepX() * 3, s.getY(), s.getZ() + 0.5 + f.getStepZ() * 3);
		float yaw = f.getOpposite().toYRot();
		world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f 10", at.x, at.y, at.z, yaw));
		context.waitTicks(5);
		world.getServer().runOnServer(server -> {
			ServerPlayer player = player(server);
			ServerLevel level = server.overworld();
			Market market = MarketRegistry.get(server).get(village.market());
			MarketAccess.open(player, level, market, (MarketStallBlockEntity) level.getBlockEntity(s));
		});
		context.waitForScreen(MarketScreen.class);
		context.waitTicks(10);
		return screen(context);
	}

	/**
	 * The first eye position (around {@code baseYaw}, the direction from the target towards the camera, in degrees)
	 * that is in the air and sees the target without a block in between.
	 */
	static Vec3 findView(ServerLevel level, Vec3 target, double baseYaw, double[] distances, double[] heights) {
		double[] turns = {0, 20, -20, 40, -40, 65, -65, 90, -90};
		for (double h : heights) {
			for (double d : distances) {
				for (double turn : turns) {
					double a = Math.toRadians(baseYaw + turn);
					Vec3 eye = new Vec3(target.x + Math.cos(a) * d, target.y + h, target.z + Math.sin(a) * d);
					if (clear(level, eye, target)) return eye;
				}
			}
		}
		double a = Math.toRadians(baseYaw);
		AutotestReport.LOGGER.warn("SHOTS no clear view of {}: taking it from above", target);
		return new Vec3(target.x + Math.cos(a) * distances[0], target.y + heights[0] + 6, target.z + Math.sin(a) * distances[0]);
	}

	private static boolean clear(ServerLevel level, Vec3 eye, Vec3 target) {
		BlockPos feet = BlockPos.containing(eye.x, eye.y - 1.62, eye.z);
		for (BlockPos p : List.of(feet, feet.above(), BlockPos.containing(eye))) {
			if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getFluidState(p).isEmpty()) return false;
		}
		// Stop just before the target: the target itself may be inside a block (the building).
		Vec3 end = target.add(eye.subtract(target).normalize().scale(1.5));
		var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS;
	}

	/** Spectator at {@code eye} looking at {@code target}, the HUD hidden, chunks drawn. */
	static void view(ClientGameTestContext context, TestSingleplayerContext world, Vec3 eye, Vec3 target) {
		view(context, world, eye, target, 2400);
	}

	private static void view(ClientGameTestContext context, TestSingleplayerContext world, Vec3 eye, Vec3 target, int chunkTicks) {
		world.getServer().runCommand("gamemode spectator @a");
		Vec3 d = target.subtract(eye);
		float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
		float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
		world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.2f %.2f", eye.x, eye.y - 1.62, eye.z, yaw, pitch));
		context.waitTicks(10);
		try {
			world.getConnection().waitForChunksRender(chunkTicks);
		} catch (AssertionError e) {
			// Far chunks still generating: take the picture with what is drawn by now.
			AutotestReport.LOGGER.warn("SHOTS chunks not all drawn: {}", e.getMessage());
		}
		context.waitTicks(40);
	}

	/** Takes a screenshot and copies it to {@code dir/<name>.png}. */
	private static void save(ClientGameTestContext context, Path dir, String name) {
		context.runOnClient(client -> {
			client.gui.toastManager().clear();
			client.gui.hud.getChat().clearMessages(false);
		});
		context.waitTicks(1);
		Path taken = context.takeScreenshot("post_" + name);
		try {
			Files.createDirectories(dir);
			Files.copy(taken, dir.resolve(name + ".png"), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			throw new RuntimeException("Could not copy the screenshot " + taken, e);
		}
		AutotestReport.LOGGER.info("SHOTS saved {}", dir.resolve(name + ".png"));
	}
}
