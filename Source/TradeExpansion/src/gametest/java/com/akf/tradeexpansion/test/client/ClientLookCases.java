package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.data.FacilityCatalog;
import com.akf.tradeexpansion.data.FacilityDefinition;
import com.akf.tradeexpansion.development.FacilityBuilder;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Pictures of the buildings (checklist 22-50〜22-56, 28-2〜28-6, 29-2, 29-14; runClientGameTestLooks): every building
 * of every look placed as its construction completes it (the structure with block updates), one look at a time, south
 * of the test stall, each taken from the side of its sign. A person looks at the pictures (materials and shapes); the
 * server cases check that no part falls off and no water runs out.
 */
final class ClientLookCases {
	static final List<String> STYLES = List.of("plains", "desert", "savanna", "snowy", "taiga", "nether", "end");
	/** Distance between the buildings of one look (the largest is 15 wide). */
	private static final int SPACING = 32;
	private static final int COLUMNS = 4;

	private ClientLookCases() {
	}

	private record Placed(Identifier id, BoundingBox box, BlockPos sign) {
	}

	/**
	 * System property {@code ak.looks.only} (gradle {@code -Pautotest.looks}): "plains+desert:inn+warehouse" takes only
	 * these looks and, after the colon, these buildings; empty takes everything.
	 */
	private static final String[] ONLY = System.getProperty("ak.looks.only", "").split(":", 2);

	/**
	 * System property {@code ak.looks.level} (gradle {@code -Pautotest.looksLevel}, v0.87): the level of the buildings in
	 * the pictures, "1" (default), "2" or "3"; with "t" the tall look of level 3, with "b" the look of direction b.
	 */
	private static final String LEVEL = System.getProperty("ak.looks.level", "1");
	private static final int LEVEL_NUMBER = LEVEL.chars().filter(Character::isDigit).map(ch -> ch - '0').findFirst().orElse(1);
	private static final boolean LEVEL_TALL = LEVEL.contains("t");
	private static final String LEVEL_BRANCH = LEVEL.contains("b") ? "b" : "a";

	/** "i" in the level: pictures from inside the ground floor (two corners), the museum with its exhibits on the walls (63-37). */
	private static final boolean INSIDE = LEVEL.contains("i");

	/** "c" in the level: a merchant's crest on every banner of the building's look (N-14, 62-4). */
	private static final boolean CREST = LEVEL.contains("c");

	/** The picture's name: look_<look>_<building>, from level 2 with _lv<level> (and t, b) after it. */
	private static String pictureName(String style, String building) {
		return "look_" + style + "_" + building + (LEVEL.equals("1") ? "" : "_lv" + LEVEL);
	}

	private static boolean wanted(int part, String name) {
		if (ONLY.length <= part || ONLY[part].isBlank()) return true;
		return List.of(ONLY[part].split("\\+")).contains(name);
	}

	private static BlockPos base(Session s) {
		return s.stall.offset(-48, 0, 60);
	}

	/** Places every building of the look (no rotation), one per cell of the grid, with block updates. */
	private static List<Placed> placeAll(MinecraftServer server, BlockPos base, String style) {
		ServerLevel level = server.overworld();
		List<Placed> placed = new ArrayList<>();
		int i = 0;
		for (var entry : FacilityCatalog.all().entrySet()) {
			if (!wanted(1, entry.getKey().getPath())) continue;
			FacilityDefinition def = entry.getValue();
			StructureTemplate template = FacilityBuilder.template(server, def, style, LEVEL_NUMBER, LEVEL_TALL, LEVEL_BRANCH)
					.or(() -> FacilityBuilder.template(server, def, style, LEVEL_NUMBER, false, LEVEL_BRANCH)).orElseThrow();
			BlockPos cell = ground(server, base.getX() + i % COLUMNS * SPACING, base.getZ() + i / COLUMNS * SPACING);
			StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(Rotation.NONE);
			BlockPos origin = cell.offset(-template.getSize().getX() / 2, 0, -template.getSize().getZ() / 2);
			template.placeInWorld(level, origin, origin, settings, RandomSource.create(i), Block.UPDATE_ALL);
			BoundingBox box = template.getBoundingBox(settings, origin);
			if (CREST) raiseCrest(level, entry.getKey(), origin, box, template);
			BlockPos sign = null;
			for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
				if (level.getBlockState(p).is(ModBlocks.FACILITY_SIGN)) {
					sign = p.immutable();
					break;
				}
			}
			placed.add(new Placed(entry.getKey(), box, sign));
			i++;
		}
		return placed;
	}

	/** Yellow with a red cross and a black border, by the code that puts a player's banner up. */
	private static void raiseCrest(ServerLevel level, Identifier id, BlockPos origin, BoundingBox box, StructureTemplate template) {
		var patterns = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BANNER_PATTERN);
		var layers = new net.minecraft.world.level.block.entity.BannerPatternLayers.Builder()
				.add(patterns.getOrThrow(net.minecraft.world.level.block.entity.BannerPatterns.STRAIGHT_CROSS), net.minecraft.world.item.DyeColor.RED)
				.add(patterns.getOrThrow(net.minecraft.world.level.block.entity.BannerPatterns.BORDER), net.minecraft.world.item.DyeColor.BLACK).build();
		var facility = new com.akf.tradeexpansion.development.Facility(id, FacilityCatalog.get(id).kind());
		facility.start(origin, Rotation.NONE, origin, box, "plains", 0, 0);
		facility.setCrest(new com.akf.tradeexpansion.development.MerchantCrest.Crest(net.minecraft.world.item.DyeColor.YELLOW, layers));
		int banners = com.akf.tradeexpansion.development.MerchantCrest.apply(level, facility, template);
		AutotestReport.LOGGER.info("LOOKS crest on {}: {} banners", id, banners);
	}

	/** Eye and target for a wall banner of each side of the building it hangs towards, and a standing one: close, a little from the side. */
	private static List<Vec3[]> flags(ServerLevel level, BoundingBox b) {
		java.util.Map<net.minecraft.core.Direction, Vec3[]> found = new java.util.EnumMap<>(net.minecraft.core.Direction.class);
		for (BlockPos p : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
			var state = level.getBlockState(p);
			if (!(state.getBlock() instanceof net.minecraft.world.level.block.AbstractBannerBlock)) continue;
			boolean wall = state.getBlock() instanceof net.minecraft.world.level.block.WallBannerBlock;
			var facing = wall ? state.getValue(net.minecraft.world.level.block.WallBannerBlock.FACING) : net.minecraft.core.Direction.UP;
			Vec3 at = Vec3.atCenterOf(p).add(0, wall ? -0.5 : 0.5, 0);
			Vec3 out = wall ? new Vec3(facing.getStepX(), 0, facing.getStepZ()) : new Vec3(0, 0, -1);
			Vec3 side = new Vec3(-out.z, 0, out.x);
			found.putIfAbsent(facing, new Vec3[] {at.add(out.scale(2.2)).add(side.scale(1.2)).add(0, 0.4, 0), at});
		}
		return List.copyOf(found.values());
	}

	private static void clear(MinecraftServer server, List<Placed> placed) {
		ServerLevel level = server.overworld();
		for (Placed p : placed) {
			BoundingBox b = p.box();
			for (BlockPos q : BlockPos.betweenClosed(b.minX() - 4, b.minY(), b.minZ() - 4, b.maxX() + 4, b.maxY() + 3, b.maxZ() + 4)) {
				if (!level.getBlockState(q).isAir()) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
			}
			for (Entity e : level.getEntities((Entity) null, AABB.of(b).inflate(5), e -> !(e instanceof Player))) e.discard();
		}
	}

	/** The spectator's eye: in front of the building (templates face north), a little to its left and above. */
	private static Vec3[] camera(Placed p) {
		BoundingBox b = p.box();
		Vec3 center = new Vec3((b.minX() + b.maxX() + 1) / 2.0, b.minY() + b.getYSpan() * 0.4, (b.minZ() + b.maxZ() + 1) / 2.0);
		double dx = 0, dz = -1;
		double reach = Math.max(Math.max(b.getXSpan(), b.getZSpan()), b.getYSpan()) * 1.25 + 4;
		// Turned 35 degrees to the left of straight in front: two sides of the building in the picture.
		double angle = Math.toRadians(35);
		double ex = dx * Math.cos(angle) - dz * Math.sin(angle);
		double ez = dx * Math.sin(angle) + dz * Math.cos(angle);
		Vec3 eye = center.add(ex * reach, b.getYSpan() * 0.5 + 3, ez * reach);
		return new Vec3[] {eye, center};
	}

	/**
	 * The two places on the ground floor furthest from each other (eye level, 3 above the ground, over free blocks, with a
	 * block of the building on all four sides and above), as eye and target.
	 */
	private static Vec3[] inside(ServerLevel level, BoundingBox b) {
		List<BlockPos> room = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(b.minX() + 1, b.minY() + 2, b.minZ() + 1, b.maxX() - 1, b.minY() + 2, b.maxZ() - 1)) {
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && enclosed(level, b, p)) room.add(p.immutable());
		}
		BlockPos from = null, to = null;
		for (BlockPos p : room) for (BlockPos q : room) {
			if (from == null || p.distSqr(q) > from.distSqr(to)) {
				from = p;
				to = q;
			}
		}
		return from == null ? null : new Vec3[] {Vec3.atCenterOf(from).add(0, 0.3, 0), Vec3.atCenterOf(to).add(0, -0.2, 0)};
	}

	private static boolean enclosed(ServerLevel level, BoundingBox b, BlockPos p) {
		for (var d : List.of(net.minecraft.core.Direction.UP, net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.SOUTH,
				net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.WEST)) {
			BlockPos q = p.relative(d);
			while (b.isInside(q) && level.getBlockState(q).isAir()) q = q.relative(d);
			if (!b.isInside(q)) return false;
		}
		return true;
	}

	/** Hangs one of every exhibit in the museum just placed, with the code of the real one; the market forgets them again. */
	private static void hangExhibits(MinecraftServer server, BlockPos stall, Placed p) {
		var def = FacilityCatalog.get(p.id());
		if (def.kind() != com.akf.tradeexpansion.development.FacilityKind.MUSEUM) return;
		var market = ((com.akf.tradeexpansion.block.MarketStallBlockEntity) server.overworld().getBlockEntity(stall)).resolveMarket(server.overworld()).market();
		List<String> before = List.copyOf(market.museum());
		for (var section : com.akf.tradeexpansion.adventure.Museum.Section.values()) market.museum().addAll(section.items());
		var facility = new com.akf.tradeexpansion.development.Facility(p.id(), def.kind());
		BlockPos origin = new BlockPos(p.box().minX(), p.box().minY(), p.box().minZ());
		facility.start(origin, Rotation.NONE, origin, p.box(), "plains", 0, 0);
		facility.complete(p.sign());
		com.akf.tradeexpansion.adventure.Museum.syncFrames(server.overworld(), market, facility);
		market.museum().clear();
		market.museum().addAll(before);
		AutotestReport.LOGGER.info("LOOKS museum level {}: {} frames", LEVEL,
				com.akf.tradeexpansion.adventure.Museum.frames(server.overworld(), p.box()).size());
	}

	static void view(Session s, Vec3 eye, Vec3 target) {
		Vec3 d = target.subtract(eye);
		float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
		float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
		s.world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.2f %.2f", eye.x, eye.y - 1.62, eye.z, yaw, pitch));
		s.context.waitTicks(5);
		try {
			s.world.getConnection().waitForChunksRender(1200);
		} catch (AssertionError e) {
			AutotestReport.LOGGER.warn("LOOKS chunks not all drawn: {}", e.getMessage());
		}
		s.context.waitTicks(15);
	}

	/**
	 * 22-50〜22-56, 28-2〜28-6, 29-2, 29-14 (pictures): each of the 25 buildings in each of the 7 looks, placed as built,
	 * taken from its front (175 pictures: look_&lt;look&gt;_&lt;building&gt;.png); every building has its sign.
	 */
	static void buildings(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos base = base(s);
		s.world.getServer().runCommand("weather clear");
		s.world.getServer().runCommand("gamemode spectator @a");
		context.getInput().resizeWindow(1280, 720);
		context.runOnClient(client -> {
			client.resizeGui();
			if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
		});
		List<String> noSign = new ArrayList<>();
		if (INSIDE) {
			s.world.getServer().runCommand("effect give @a minecraft:night_vision infinite 0 true");
			context.runOnClient(client -> client.options.fov().set(90));
		}
		try {
			for (String style : STYLES) {
				if (!wanted(0, style)) continue;
				s.world.getServer().runCommand("time set 6000");
				List<Placed> placed = s.world.getServer().computeOnServer(server -> placeAll(server, base, style));
				try {
					context.waitTicks(10);
					for (Placed p : placed) {
						if (p.sign() == null) noSign.add(style + "/" + p.id().getPath());
						if (INSIDE) {
							s.world.getServer().runOnServer(server -> hangExhibits(server, s.stall, p));
							Vec3[] room = s.world.getServer().computeOnServer(server -> inside(server.overworld(), p.box()));
							if (room == null) {
								AutotestReport.LOGGER.warn("LOOKS no room in {}/{}", style, p.id());
								continue;
							}
							for (int side = 0; side < 2; side++) {
								view(s, room[side], room[1 - side]);
								screenshot(context, result, pictureName(style, p.id().getPath()) + (side == 0 ? "_a" : "_b"));
							}
							continue;
						}
						if (CREST) {
							List<Vec3[]> flags = s.world.getServer().computeOnServer(server -> flags(server.overworld(), p.box()));
							for (int k = 0; k < flags.size(); k++) {
								view(s, flags.get(k)[0], flags.get(k)[1]);
								screenshot(context, result, pictureName(style, p.id().getPath()) + "_" + (k + 1));
							}
							continue;
						}
						Vec3[] cam = camera(p);
						view(s, cam[0], cam[1]);
						screenshot(context, result, pictureName(style, p.id().getPath()));
					}
				} finally {
					s.world.getServer().runOnServer(server -> clear(server, placed));
				}
			}
		} finally {
			if (INSIDE) {
				s.world.getServer().runCommand("effect clear @a minecraft:night_vision");
				context.runOnClient(client -> client.options.fov().set(70));
			}
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(client -> {
				client.resizeGui();
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			s.world.getServer().runCommand("gamemode survival @a");
			BlockPos stall = s.stall;
			teleport(s, stall.getX() + 0.5, stall.getY(), stall.getZ() + 2.5);
		}
		check(noSign.isEmpty(), "buildings without their sign: %s", noSign);
	}
}
