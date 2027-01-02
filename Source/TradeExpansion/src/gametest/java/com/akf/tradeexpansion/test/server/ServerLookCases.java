package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.data.FacilityCatalog;
import com.akf.tradeexpansion.data.FacilityDefinition;
import com.akf.tradeexpansion.development.FacilityBuilder;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/**
 * Server cases of the buildings' looks (22-50 to 22-56, 28-6, 29-2, 29-14): every building of every look (the five
 * village types, the Nether and the End) is placed as its construction completes it (the structure with block updates),
 * in each of the four directions, on a stone floor away from the test area; nothing may fall off (no dropped items), no
 * block may change in the ticks after (with fast random ticks: lava must not set anything on fire), and no water or
 * lava may run out. Each look has its own structure of each building, with the parts the checklist names.
 */
final class ServerLookCases {
	private ServerLookCases() {
	}

	static final List<String> STYLES = List.of("plains", "desert", "savanna", "snowy", "taiga", "nether", "end");
	private static final Rotation[] ROTATIONS = Rotation.values();
	/** Distance between the buildings of one round (the largest is 15 wide). */
	private static final int SPACING = 24;
	private static final int COLUMNS = 4;
	/** Ticks the placed buildings stand before they are compared. */
	private static final int STAND = 30;

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("buildings_stand_every_way", List.of("29-2", "22-50"),
				"25種類の建物を7種類の見た目（平原・砂漠・サバンナ・雪原・タイガ・ネザー・エンド）と4つの向きで、完成の時と同じく構造物をブロックの更新つきで石の床に置くと、落ちて物になる部品（ボタン・旗・松明・はしご・吊り看板・ろうそく・ケーキなど）が無く、ランダムティックを速めて30ティック進めてもブロックが変わらず（火が付かない。時計塔の避雷針は蝋引きで錆びない。ブロックの下の草と菌糸が土とネザーラックになる・つる・サトウキビ・竹が伸びるのは除く）、水と溶岩が建物の外に流れ出ないこと（材料と形の見た目は画像で見る。村の家や木の近くでは見ていない）",
				ServerLookCases::stand));
		cases.add(partial("raised_buildings_stand", List.of("45-1"),
				"Lv3 の見た目（25種類の建物の2階建て・高い形（礼拝堂・駅舎・噴水・時計塔・見張り塔・公園・市場・港・劇場・温泉・祭りの広場）を4つの向きで、2階なしの Lv3 を北向きで、7種類の見た目それぞれ）を、Lv1 と同じく構造物をブロックの更新つきで石の床に置くと、落ちて物になる部品が無く、30ティック進めてもブロックが変わらず、水と溶岩が建物の外に流れ出ないこと（Lv2 の飾りと方向 b の旗は Lv3 に含まれるので置いていない。見た目そのものは画像で見る）",
				ServerLookCases::standRaised));
		cases.add(partial("upstairs_reachable", List.of("45-3"),
				"2階建ての Lv3（木組みの家8種・銀行・鋳造所・商人組合の会館・村役場・依頼所）を7種類の見た目と4つの向きで置き、プレイヤーと同じ大きさの箱（幅 0.6・高さ 1.8）を、段差は 0.6 まで歩いて・1.25 まで跳んで動かすと、入口から2階の床まで行けること。跳ばずに段差 0.6 までの歩きだけでも行けること（階段の途中で頭がつかえない。依頼所ははしご）。宿屋の2階にもベッドがあること（村の見た目。寝られるか・本当に歩いて上がれるかはゲームの中で見る）",
				ServerLookCases::upstairs));
		cases.add(partial("player_walks_upstairs", List.of("45-3"),
				"2階建ての Lv3 14種類×7種類の見た目で、本物のプレイヤーの動き（ゲームの当たり判定と段差）で入口から2階まで歩いて上がれること（依頼所ははしご）。2階の床の穴のいちばん深い所へ落ちても落下のけがが無いこと。宿屋の2階のベッドの1つまで歩いて行けて、右クリックで「遠すぎる」「ふさがれている」と断られないこと（村の見た目）",
				ServerLookCases::walkUpstairs));
		cases.add(partial("building_parts_by_style",List.of("29-14", "22-52", "22-53", "22-55", "22-56", "28-6"),
				"7種類の見た目それぞれに25種類の建物の構造物があり（平原に代わらない）、看板（建物の目印）が1つずつあること。宿屋は村の見た目でベッド4つ・ネザーとエンドはベッドなしでカーペット、煙突に火の付いた焚き火（エンドはエンドロッド）。依頼所と時計塔に鐘、時計塔にボタンと避雷針、見張り塔にはしご・旗・松明、酒場に吊り看板とろうそく、市場にハチの巣（bee_nest）と飾り壺、劇場と祭りの広場に旗、祭りの広場にろうそくのケーキ、銀行に鉄格子、温泉にソウルサンド、鋳造所に溶鉱炉・金床・鍛冶台と煙突の火（エンドはエンドロッド）、駅舎にレールと鐘、目利きの店にアメジストの塊・模様入りの本棚・書見台、問屋にチェスト・干し草、商人組合の会館にエメラルドブロック・旗・ろうそく、礼拝堂に鐘・ろうそく・色付きガラス、村役場に旗・書見台・本棚、職人の工房に金床・作業台・石切台と煙突の火、学舎に本棚・書見台・ろうそく、博物館に飾り壺・スケルトンの頭蓋骨・アメジストの塊・書見台・旗。噴水広場はネザーで溶岩・ほかは水、公園はネザーで真紅のキノコと溶岩・エンドでコーラスとエンドロッド・村で葉（材料の見た目、鐘を鳴らせる・寝られる・村人が来るは見ていない）",
				ServerLookCases::parts));
		cases.add(partial("villager_fits_through_doors", List.of("22-60"),
				"扉のあるすべての建物を7種類の見た目の Lv1 と Lv3（2階建て・高い形）で置き、村人と同じ大きさの箱（幅 0.6・高さ 1.95）を動かすと、開いた扉の外から中のいちばん奥まで行けること（扉の内側のカーペットで頭がつかえない）",
				ServerLookCases::villagerFits));
		cases.add(partial("villagers_walk_inside", List.of("22-60"),
				"宿屋と酒場を7種類の見た目の Lv1 と Lv3 で建て、本物の村人（自分の頭で歩き、扉を開ける）が入口の外から、宿屋なら1階のベッドのそばと中のいちばん奥、酒場なら中のいちばん奥まで行き、また外に出られること（1人ずつ。2階は見ていない）",
				ServerLookCases::villagersInside));
		cases.add(partial("chimneys_do_not_spread_fire", List.of("22-55", "22-61"),
				"煙突に焚き火のある建物（宿屋・鋳造所・職人の工房）を村の5種類の見た目で建て、焚き火のまわりを木の葉・板・羊毛で囲んで、火が広がる設定でランダムティックを速めて200ティック進めても、火が付かず、まわりのブロックも変わらないこと",
				ServerLookCases::chimneys));
		cases.add(partial("attics_are_lit", List.of("22-62"),
				"25種類の建物を7種類の見た目の Lv1・Lv3・Lv3（2階建て・高い形）で置くと、屋根の下の高さ5以上（屋根裏・塔の上の部屋）に、ゾンビが立てて明かりが 0 の場所が無いこと（ゲームの明るさで判定。Lv2 と方向 b は構造物のデータを tools/structures/darkspots.js で見ている）",
				ServerLookCases::atticsLit));
		cases.add(partial("facility_sign_passable", List.of("22-58"),
				"建物の看板（完成・工事中）が、村人の大きさの箱の当たりにならず、枠（右クリックと壊す時の形）は残っていること。幅1の通路の真ん中に看板を立てると、村人が歩いて通り抜けること。隣に水を流しても看板が流されないこと（本当の建物の中での動きは見ていない）",
				ServerLookCases::passSign));
		cases.add(ServerCase.full("look_by_biome", List.of("22-51"), ctx -> {
			// The biome of the market's center decides the look: the village type, jungles and swamps the plains look.
			Map<String, String> expected = new LinkedHashMap<>();
			expected.put("minecraft:jungle", "plains");
			expected.put("minecraft:swamp", "plains");
			expected.put("minecraft:mangrove_swamp", "plains");
			expected.put("minecraft:plains", "plains");
			expected.put("minecraft:desert", "desert");
			expected.put("minecraft:savanna", "savanna");
			expected.put("minecraft:snowy_plains", "snowy");
			expected.put("minecraft:snowy_taiga", "snowy");
			expected.put("minecraft:taiga", "taiga");
			BlockPos at = ctx.center();
			String before = ctx.level().getBiome(at).unwrapKey().orElseThrow().identifier().toString();
			List<String> wrong = new ArrayList<>();
			try {
				for (Map.Entry<String, String> e : expected.entrySet()) {
					ctx.fillBiome(at, 4, e.getKey());
					String look = FacilityBuilder.style(ctx.level(), at);
					if (!look.equals(e.getValue())) wrong.add(e.getKey() + " -> " + look + " (expected " + e.getValue() + ")");
				}
			} finally {
				ctx.fillBiome(at, 4, before);
			}
			that(wrong.isEmpty(), "looks by biome: %s", wrong);
		}));
		return cases;
	}

	/** 22-58: a villager walks through the sign in a corridor 1 wide; water beside the sign does not wash it away. */
	private static void passSign(ServerCtx ctx) {
		ServerLevel level = ctx.level();
		BlockPos sign = ctx.center();
		for (boolean built : new boolean[] {true, false}) {
			BlockState state = ModBlocks.FACILITY_SIGN.defaultBlockState()
					.setValue(com.akf.tradeexpansion.block.FacilitySignBlock.BUILT, built);
			that(state.getCollisionShape(level, sign).isEmpty(), "the sign (built=%s) has a collision shape", built);
			that(!state.getShape(level, sign).isEmpty(), "the sign (built=%s) has no outline to click", built);
		}
		// The corridor runs along x, closed at both ends and roofed; the sign faces along it.
		for (int x = -4; x <= 4; x++) for (int y = 0; y <= 2; y++) for (int z = -1; z <= 1; z++) {
			boolean inside = z == 0 && Math.abs(x) < 4 && y < 2;
			level.setBlockAndUpdate(sign.offset(x, y, z), (inside ? Blocks.AIR : Blocks.STONE).defaultBlockState());
		}
		level.setBlockAndUpdate(sign, ModBlocks.FACILITY_SIGN.defaultBlockState()
				.setValue(com.akf.tradeexpansion.block.FacilitySignBlock.FACING, net.minecraft.core.Direction.EAST));
		var villager = net.minecraft.world.entity.EntityTypes.VILLAGER.spawn(level, sign.west(3), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		that(villager != null, "no villager spawned");
		double[] farthest = { villager.getX() };
		for (int i = 0; i < 40; i++) {
			ctx.later(5, c -> {
				farthest[0] = Math.max(farthest[0], villager.getX());
				// asked again each time: the villager's own brain may choose another target in between
				if (farthest[0] < sign.getX() + 2) villager.getNavigation().moveTo(sign.getX() + 3.5, sign.getY(), sign.getZ() + 0.5, 0.6);
			});
		}
		ctx.later(1, c -> {
			that(farthest[0] >= sign.getX() + 2, "the villager did not get past the sign: x %.2f, the sign at %d", farthest[0], sign.getX());
			villager.discard();
			c.level().setBlockAndUpdate(sign.west(), Blocks.WATER.defaultBlockState());
		});
		ctx.later(40, c -> {
			that(c.level().getBlockState(sign).is(ModBlocks.FACILITY_SIGN), "water washed the sign away: %s", c.level().getBlockState(sign));
			that(c.level().getFluidState(sign.west()).is(FluidTags.WATER), "there was no water beside the sign");
			for (int x = -4; x <= 4; x++) for (int y = 0; y <= 2; y++) for (int z = -1; z <= 1; z++) {
				c.level().setBlockAndUpdate(sign.offset(x, y, z), Blocks.AIR.defaultBlockState());
			}
		});
	}

	// ---- placing

	/** The structure of a building in a look; fails when the look has none of its own (the plains one would be used). */
	static StructureTemplate template(ServerCtx c, Identifier id, String style) {
		FacilityDefinition def = FacilityCatalog.get(id);
		Identifier base = TradeExpansion.id(def.structure());
		Identifier styled = Identifier.fromNamespaceAndPath(base.getNamespace(), "facility/" + style + "/" + base.getPath());
		that(c.server().getStructureTemplateManager().get(styled).isPresent(), "the %s look has no structure of its own for %s (%s)", style, id, styled);
		return FacilityBuilder.template(c.server(), def, style).orElseThrow();
	}

	private record Placed(Identifier id, BoundingBox box) {
	}

	/** Where the buildings go: south of the test area, on a stone floor laid for the case (and taken away after it). */
	private static BlockPos base(ServerCtx c) {
		return c.center().offset(0, 0, 400);
	}

	/** Lays the stone floor under the grid of buildings and keeps its chunks loaded; all of it goes back after the case. */
	private static void prepare(ServerCtx c) {
		ServerLevel level = c.level();
		BlockPos base = base(c);
		int size = COLUMNS * SPACING;
		BlockPos from = base.offset(-4, -1, -4), to = base.offset(size + 4, 26, size + 4);
		Map<BlockPos, BlockState> saved = new HashMap<>();
		List<ChunkPos> forced = new ArrayList<>();
		for (int cx = from.getX() >> 4; cx <= to.getX() >> 4; cx++) {
			for (int cz = from.getZ() >> 4; cz <= to.getZ() >> 4; cz++) {
				if (level.setChunkForced(cx, cz, true)) forced.add(new ChunkPos(cx, cz));
			}
		}
		for (BlockPos p : BlockPos.betweenClosed(from, to)) {
			BlockState was = level.getBlockState(p);
			BlockState now = p.getY() == from.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
			if (was != now) {
				saved.put(p.immutable(), was);
				level.setBlock(p, now, 2 | 16);
			}
		}
		c.atCleanUp(() -> {
			for (BlockPos p : BlockPos.betweenClosed(from, to)) {
				BlockState back = saved.getOrDefault(p, null);
				if (back != null) level.setBlock(p, back, 2 | 16);
				else if (p.getY() > from.getY()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
			}
			for (Entity e : level.getEntities((Entity) null, AABB.of(BoundingBox.fromCorners(from, to)).inflate(4), e -> !(e instanceof Player))) e.discard();
			for (ChunkPos ch : forced) level.setChunkForced(ch.x(), ch.z(), false);
		});
	}

	/** Places every building of {@code style} turned by {@code rotation}, one per cell of the grid, with block updates. */
	private static List<Placed> placeAll(ServerCtx c, String style, Rotation rotation) {
		return placeAll(c, style, rotation, 1, false);
	}

	/**
	 * v0.87: the same with the look of {@code level} (N-11; {@code tall}: the tall look of level 3 where the building has
	 * one, else the plain level 3).
	 */
	private static List<Placed> placeAll(ServerCtx c, String style, Rotation rotation, int level, boolean tall) {
		List<Placed> placed = new ArrayList<>();
		int i = 0;
		for (Identifier id : FacilityCatalog.all().keySet()) {
			FacilityDefinition def = FacilityCatalog.get(id);
			StructureTemplate template = level <= 1 ? template(c, id, style)
					: FacilityBuilder.template(c.server(), def, style, level, tall, "a")
							.or(() -> FacilityBuilder.template(c.server(), def, style, level, false, "a")).orElseThrow();
			placed.add(place(c, i, id, template, rotation));
			i++;
		}
		return placed;
	}

	// ---- 22-62: no monsters in the attics

	/** Waits until the light engine (on its own thread) has worked through the changes in the chunks of {@code box}. */
	static void awaitLight(ServerCtx c, BoundingBox box) {
		var engine = c.level().getChunkSource().getLightEngine();
		for (int cx = box.minX() - 15 >> 4; cx <= box.maxX() + 15 >> 4; cx++) {
			for (int cz = box.minZ() - 15 >> 4; cz <= box.maxZ() + 15 >> 4; cz++) {
				var done = engine.waitForPendingTasks(cx, cz);
				engine.tryScheduleUpdate();
				c.server().managedBlock(done::isDone);
			}
		}
	}

	private static void atticsLit(ServerCtx ctx) {
		prepare(ctx);
		List<String> dark = new ArrayList<>();
		int[] looked = {0};
		for (String style : STYLES) for (int look = 0; look < 3; look++) {
			int lv = look == 0 ? 1 : 3;
			boolean tall = look == 2;
			@SuppressWarnings("unchecked")
			List<Placed>[] placed = new List[1];
			ctx.later(1, c -> placed[0] = placeAll(c, style, Rotation.NONE, lv, tall));
			ctx.later(2, c -> {
				try {
					for (Placed p : placed[0]) awaitLight(c, p.box());
					for (Placed p : placed[0]) {
						BoundingBox b = p.box();
						if (b.maxY() < b.minY() + 5) continue; // too low for an attic (and betweenClosed would never end)
						for (BlockPos q : BlockPos.betweenClosed(b.minX(), b.minY() + 5, b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
							ServerLevel level = c.level();
							if (!level.getBlockState(q.below()).isValidSpawn(level, q.below(), net.minecraft.world.entity.EntityTypes.ZOMBIE)
									|| !level.getBlockState(q).getCollisionShape(level, q).isEmpty()
									|| !level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty() || level.canSeeSky(q)) continue;
							looked[0]++;
							if (level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, q) == 0) {
								dark.add(style + " " + p.id().getPath() + " Lv" + lv + (tall ? " tall" : "") + " " + q.subtract(new BlockPos(b.minX(), b.minY(), b.minZ())).toShortString());
							}
						}
					}
				} finally {
					clear(c, placed[0]);
				}
			});
		}
		ctx.later(1, c -> {
			that(looked[0] >= 500, "only %d places under the roofs were looked at", looked[0]);
			that(dark.isEmpty(), "%d of %d places under the roofs are dark: %s", dark.size(), looked[0], dark.stream().limit(20).toList());
		});
	}

	/** Places {@code template} turned around the middle of cell {@code i} of the grid, with block updates. */
	private static Placed place(ServerCtx c, int i, Identifier id, StructureTemplate template, Rotation rotation) {
		BlockPos cell = base(c).offset(i % COLUMNS * SPACING + SPACING / 2, 0, i / COLUMNS * SPACING + SPACING / 2);
		StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation);
		BlockPos origin = cell.subtract(StructureTemplate.transform(new BlockPos(template.getSize().getX() / 2, 0, template.getSize().getZ() / 2),
				settings.getMirror(), rotation, BlockPos.ZERO));
		template.placeInWorld(c.level(), origin, origin, settings, RandomSource.create(i), Block.UPDATE_ALL);
		return new Placed(id, template.getBoundingBox(settings, origin));
	}

	/** Fire spreads although no player is near (by default it only does around players). */
	private static void fireSpreads(ServerCtx ctx) {
		var rules = ctx.level().getGameRules();
		int radius = rules.get(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER);
		rules.set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, -1, ctx.server());
		ctx.atCleanUp(() -> rules.set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, radius, ctx.server()));
	}

	// ---- 22-60: villagers inside

	private static void villagerFits(ServerCtx ctx) {
		prepare(ctx);
		List<String> stuck = new ArrayList<>();
		int[] rooms = {0};
		for (int lv : new int[] {1, 3}) for (String style : STYLES) {
			ctx.later(1, c -> {
				List<Placed> placed = placeAll(c, style, Rotation.NONE, lv, true);
				try {
					for (Placed p : placed) {
						Inside inside = Inside.of(c.level(), p.box());
						if (inside == null) continue; // open to the sides, or no door
						rooms[0]++;
						BoundingBox b = p.box();
						for (BlockPos q : BlockPos.betweenClosed(b.minX(), b.minY() + 1, b.minZ(), b.maxX(), b.minY() + 2, b.maxZ())) {
							if (c.level().getBlockState(q).is(BlockTags.DOORS)) c.level().setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16); // open
						}
						if (!Walker.reaches(c.level(), b, inside.outside(), inside.farthest(), VILLAGER_HEIGHT)) stuck.add(style + " " + p.id().getPath() + " Lv" + lv);
					}
				} finally {
					clear(c, placed);
				}
			});
		}
		ctx.later(1, c -> {
			com.akf.tradeexpansion.TradeExpansion.LOGGER.info("Rooms a villager was walked into: {}", rooms[0]);
			that(rooms[0] >= 7 * 2 * 10, "only %d rooms behind doors were found", rooms[0]);
			that(stuck.isEmpty(), "a villager does not get in (%d of %d): %s", stuck.size(), rooms[0], stuck);
		});
	}

	private static final double VILLAGER_HEIGHT = 1.95;

	/** One villager on its way through a building: the places still to reach, in order. */
	private static final class Visit {
		private final String where;
		private final net.minecraft.world.entity.npc.villager.Villager villager;
		private final java.util.ArrayDeque<BlockPos> goals;

		private Visit(String where, net.minecraft.world.entity.npc.villager.Villager villager, List<BlockPos> goals) {
			this.where = where;
			this.villager = villager;
			this.goals = new java.util.ArrayDeque<>(goals);
		}

		/** Sends the villager on, as its own brain does (it walks and opens doors by itself). */
		private void step() {
			while (!goals.isEmpty() && villager.position().distanceTo(Vec3.atBottomCenterOf(goals.getFirst())) < 1.6) goals.removeFirst();
			if (goals.isEmpty()) return;
			var target = villager.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
			if (target.isPresent() && target.get().getTarget().currentBlockPosition().equals(goals.getFirst())) return;
			villager.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
					new net.minecraft.world.entity.ai.memory.WalkTarget(goals.getFirst(), 0.6f, 1));
		}
	}

	private static void villagersInside(ServerCtx ctx) {
		prepare(ctx);
		List<String> stuck = new ArrayList<>();
		for (int lv : new int[] {1, 3}) {
			List<Placed> placed = new ArrayList<>();
			List<Visit> visits = new ArrayList<>();
			ctx.later(1, c -> {
				// Morning: at night villagers go to bed instead.
				long time = Math.floorMod(c.server().overworld().getOverworldClockTime(), 24_000L);
				ServerCtx.runCommand(c.server().createCommandSourceStack().withSuppressedOutput(), "time add " + Math.floorMod(1_000 - time, 24_000L));
				int i = 0;
				for (String style : STYLES) for (String name : List.of("inn", "tavern")) {
					Identifier id = TradeExpansion.id(name);
					FacilityDefinition def = FacilityCatalog.get(id);
					StructureTemplate template = lv <= 1 ? template(c, id, style) : FacilityBuilder.template(c.server(), def, style, lv, true, "a")
							.or(() -> FacilityBuilder.template(c.server(), def, style, lv, false, "a")).orElseThrow();
					Placed p = place(c, i++, id, template, Rotation.NONE);
					placed.add(p);
					Inside inside = Inside.of(c.level(), p.box());
					that(inside != null, "%s %s Lv%d: no room behind a door found", style, name, lv);
					List<BlockPos> goals = new ArrayList<>();
					for (BlockPos q : BlockPos.betweenClosed(p.box().minX(), p.box().minY() + 1, p.box().minZ(), p.box().maxX(), p.box().minY() + 1, p.box().maxZ())) {
						BlockState s = c.level().getBlockState(q);
						if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) goals.add(q.immutable());
					}
					goals.add(inside.farthest());
					goals.add(inside.outside());
					var villager = net.minecraft.world.entity.EntityTypes.VILLAGER.spawn(c.level(), inside.outside(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
					that(villager != null, "no villager spawned");
					// One who looks for no work: the others leave for a job block of another building of the grid.
					villager.setVillagerData(villager.getVillagerData().withProfession(c.level().registryAccess(), net.minecraft.world.entity.npc.villager.VillagerProfession.NITWIT));
					visits.add(new Visit(style + " " + name + " Lv" + lv, villager, goals));
				}
			});
			for (int t = 0; t < 1200; t++) {
				ctx.later(1, c -> visits.forEach(Visit::step));
			}
			ctx.later(1, c -> {
				for (Visit v : visits) {
					if (!v.goals.isEmpty()) stuck.add(String.format("%s: at %s, did not get to %s", v.where, v.villager.blockPosition().toShortString(), v.goals));
				}
				clear(c, placed);
			});
		}
		ctx.later(1, c -> that(stuck.isEmpty(), "villagers stuck: %s", stuck));
	}

	/** The room behind a building's door: where one stands before the door and the place inside farthest from it. */
	private record Inside(BlockPos outside, BlockPos farthest) {
		private static Inside of(ServerLevel level, BoundingBox b) {
			int y = b.minY() + 1;
			Inside best = null;
			int most = 0;
			for (BlockPos door : BlockPos.betweenClosed(b.minX(), y, b.minZ(), b.maxX(), y, b.maxZ())) {
				if (!level.getBlockState(door).is(BlockTags.DOORS)) continue;
				for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
					List<BlockPos> room = room(level, b, door.relative(d));
					if (room == null || room.size() <= most || !stands(level, door.relative(d.getOpposite()))) continue;
					most = room.size();
					best = new Inside(door.relative(d.getOpposite()).immutable(), room.getLast());
				}
			}
			return best;
		}

		/** The floor reached from {@code start} without a door, nearest first; null when it leads out of the building. */
		private static List<BlockPos> room(ServerLevel level, BoundingBox b, BlockPos start) {
			if (!stands(level, start)) return null;
			List<BlockPos> found = new ArrayList<>(List.of(start.immutable()));
			for (int i = 0; i < found.size(); i++) {
				for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
					BlockPos q = found.get(i).relative(d);
					if (!b.isInside(q)) return null;
					if (!found.contains(q) && stands(level, q)) found.add(q);
				}
			}
			return found;
		}

		/** A villager fits here, on this floor (over a rug at most), and it is no door. */
		private static boolean stands(ServerLevel level, BlockPos q) {
			if (level.getBlockState(q).is(BlockTags.DOORS)) return false;
			return level.noCollision(new AABB(q.getX() + 0.2, q.getY() + 0.1, q.getZ() + 0.2, q.getX() + 0.8, q.getY() + 2.05, q.getZ() + 0.8));
		}
	}

	// ---- 22-61: chimneys

	private static void chimneys(ServerCtx ctx) {
		prepare(ctx);
		ServerLevel level = ctx.level();
		int speed = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
		level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, 200, ctx.server());
		ctx.atCleanUp(() -> level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, speed, ctx.server()));
		fireSpreads(ctx);
		List<Placed> placed = new ArrayList<>();
		Map<BlockPos, Block> around = new HashMap<>();
		List<BlockState> fuel = List.of(
				Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true),
				Blocks.OAK_PLANKS.defaultBlockState(), Blocks.WOOL.white().defaultBlockState());
		ctx.later(1, c -> {
			int i = 0;
			for (String style : STYLES.subList(0, 5)) for (String name : List.of("inn", "mint", "workshop")) {
				Identifier id = TradeExpansion.id(name);
				Placed p = place(c, i++, id, template(c, id, style), Rotation.NONE);
				placed.add(p);
				List<BlockPos> fires = new ArrayList<>();
				for (BlockPos q : BlockPos.betweenClosed(p.box().minX(), p.box().minY(), p.box().minZ(), p.box().maxX(), p.box().maxY(), p.box().maxZ())) {
					BlockState s = level.getBlockState(q);
					if (s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT)) fires.add(q.immutable());
				}
				that(!fires.isEmpty(), "%s %s has no lit campfire", style, name);
				for (BlockPos fire : fires) for (BlockPos q : BlockPos.betweenClosed(fire.offset(-2, -1, -2), fire.offset(2, 2, 2))) {
					if (!level.getBlockState(q).isAir() || q.equals(fire.above())) continue; // the smoke's way stays open
					BlockState s = fuel.get(around.size() % fuel.size());
					level.setBlock(q, s, 2 | 16);
					around.put(q.immutable(), s.getBlock());
				}
			}
		});
		ctx.later(200, c -> {
			try {
				List<String> bad = new ArrayList<>();
				around.forEach((q, b) -> {
					if (!level.getBlockState(q).is(b)) bad.add(q.toShortString() + " " + b + " -> " + level.getBlockState(q));
				});
				for (Placed p : placed) for (BlockPos q : BlockPos.betweenClosed(p.box().minX() - 3, p.box().minY(), p.box().minZ() - 3,
						p.box().maxX() + 3, p.box().maxY() + 3, p.box().maxZ() + 3)) {
					if (level.getBlockState(q).is(BlockTags.FIRE)) bad.add(p.id().getPath() + ": fire at " + q.toShortString());
				}
				that(bad.isEmpty(), "the chimneys set fire: %s", bad.subList(0, Math.min(10, bad.size())));
			} finally {
				clear(c, placed);
				around.keySet().forEach(q -> level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16));
			}
		});
	}

	private static void clear(ServerCtx c, List<Placed> placed) {
		ServerLevel level = c.level();
		for (Placed p : placed) {
			BoundingBox b = p.box();
			for (BlockPos q : BlockPos.betweenClosed(b.minX() - 3, b.minY(), b.minZ() - 3, b.maxX() + 3, b.maxY() + 2, b.maxZ() + 3)) {
				level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
			}
			for (Entity e : level.getEntities((Entity) null, AABB.of(b).inflate(4), e -> !(e instanceof Player))) e.discard();
		}
	}

	// ---- 29-2 / 22-50: standing in every direction

	private record Round(String style, Rotation rotation, int level, boolean tall) {
		@Override
		public String toString() {
			return style + " look" + (level > 1 ? " Lv" + level + (tall ? " tall" : "") : "") + " turned " + rotation;
		}
	}

	private static void stand(ServerCtx ctx) {
		List<Round> rounds = new ArrayList<>();
		for (String style : STYLES) for (Rotation rotation : ROTATIONS) rounds.add(new Round(style, rotation, 1, false));
		stand(ctx, rounds);
	}

	/** 45-1 (v0.87): the tall looks of level 3 in every direction, the plain level 3 facing north. */
	private static void standRaised(ServerCtx ctx) {
		List<Round> rounds = new ArrayList<>();
		for (String style : STYLES) {
			for (Rotation rotation : ROTATIONS) rounds.add(new Round(style, rotation, 3, true));
			rounds.add(new Round(style, Rotation.NONE, 3, false));
		}
		stand(ctx, rounds);
	}

	private static void stand(ServerCtx ctx, List<Round> rounds) {
		prepare(ctx);
		ServerLevel level = ctx.level();
		int speed = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
		level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, 200, ctx.server());
		ctx.atCleanUp(() -> level.getGameRules().set(GameRules.RANDOM_TICK_SPEED, speed, ctx.server()));
		fireSpreads(ctx);
		for (Round round : rounds) {
			{
				String style = round.toString();
				@SuppressWarnings("unchecked")
				List<Placed>[] placed = new List[1];
				@SuppressWarnings("unchecked")
				Map<BlockPos, Block>[] before = new Map[1];
				ctx.later(1, c -> {
					placed[0] = placeAll(c, round.style(), round.rotation(), round.level(), round.tall());
					// What fell off while it was placed lies around as items.
					List<String> dropped = drops(c, placed[0]);
					that(dropped.isEmpty(), "%s: parts fell off when placed: %s", style, dropped);
					before[0] = new HashMap<>();
					for (Placed p : placed[0]) {
						for (BlockPos q : BlockPos.betweenClosed(p.box().minX(), p.box().minY(), p.box().minZ(), p.box().maxX(), p.box().maxY(), p.box().maxZ())) {
							before[0].put(q.immutable(), c.level().getBlockState(q).getBlock());
						}
					}
				});
				ctx.later(STAND, c -> {
					try {
						List<String> dropped = drops(c, placed[0]);
						that(dropped.isEmpty(), "%s: parts fell off within %d ticks: %s", style, STAND, dropped);
						List<String> changed = new ArrayList<>();
						before[0].forEach((q, b) -> {
							Block now = c.level().getBlockState(q).getBlock();
							if (now == b || changed.size() >= 10) return;
							// Grass and nylium under a block turn to dirt and netherrack (not to be seen); flowing water and lava settle.
							boolean covered = !c.level().getBlockState(q.above()).isAir();
							if (covered && (b == Blocks.GRASS_BLOCK && now == Blocks.DIRT || b.defaultBlockState().is(BlockTags.NYLIUM) && now == Blocks.NETHERRACK)) return;
							if ((b == Blocks.AIR || b == Blocks.WATER || b == Blocks.LAVA) && (now == Blocks.WATER || now == Blocks.LAVA || now == Blocks.AIR)) return;
							if (b == Blocks.WATER && now == Blocks.BUBBLE_COLUMN) return; // over soul sand
							String was = BuiltInRegistries.BLOCK.getKey(b).getPath(), is = BuiltInRegistries.BLOCK.getKey(now).getPath(); // the clock tower's rod is waxed, so copper must not weather either
							if (java.util.stream.Stream.of(was, is).anyMatch(x -> x.contains("vines") || x.equals("sugar_cane") || x.contains("bamboo"))) return; // plants grow
							changed.add(name(q, c.level(), b) + " -> " + BuiltInRegistries.BLOCK.getKey(now).getPath());
						});
						that(changed.isEmpty(), "%s: blocks changed within %d ticks: %s", style, STAND, changed);
						List<String> outside = new ArrayList<>();
						for (Placed p : placed[0]) {
							BoundingBox b = p.box();
							for (BlockPos q : BlockPos.betweenClosed(b.minX() - 3, b.minY(), b.minZ() - 3, b.maxX() + 3, b.maxY() + 1, b.maxZ() + 3)) {
								if (b.isInside(q)) continue;
								BlockState s = c.level().getBlockState(q);
								if ((!c.level().getFluidState(q).isEmpty() || s.is(BlockTags.FIRE)) && outside.size() < 10) {
									outside.add(p.id().getPath() + " " + q.toShortString() + " " + BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath());
								}
							}
							for (BlockPos q : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
								if (c.level().getBlockState(q).is(BlockTags.FIRE) && outside.size() < 10) outside.add(p.id().getPath() + " fire at " + q.toShortString());
							}
						}
						that(outside.isEmpty(), "%s: water, lava or fire outside the buildings (or fire in them): %s", style, outside);
					} finally {
						clear(c, placed[0]);
					}
				});
			}
		}
	}

	private static List<String> drops(ServerCtx c, List<Placed> placed) {
		List<String> out = new ArrayList<>();
		for (Placed p : placed) {
			for (ItemEntity e : c.level().getEntitiesOfClass(ItemEntity.class, AABB.of(p.box()).inflate(3))) {
				out.add(p.id().getPath() + ": " + e.getItem().getCount() + " " + BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).getPath() + " at "
						+ e.blockPosition().toShortString());
			}
		}
		return out;
	}

	private static String name(BlockPos q, ServerLevel level, Block b) {
		return q.toShortString() + " " + BuiltInRegistries.BLOCK.getKey(b).getPath();
	}

	// ---- 45-3: the way up to the second storey

	/** The kinds whose tall level 3 has a second storey (genfacility.js: spec.tall), the quest hall with a ladder. */
	private static final java.util.Set<FacilityKind> STOREYS = java.util.Set.of(FacilityKind.QUEST_HALL, FacilityKind.BANK, FacilityKind.WAREHOUSE,
			FacilityKind.INN, FacilityKind.TAVERN, FacilityKind.MINT, FacilityKind.APPRAISER, FacilityKind.WHOLESALER, FacilityKind.GUILD_HALL,
			FacilityKind.TOWN_HALL, FacilityKind.WORKSHOP, FacilityKind.SCHOOL, FacilityKind.MUSEUM, FacilityKind.COMPANY_HALL);
	/** Height of the second storey's floor over the ground (genfacility.js: wall). */
	private static final int UPPER_FLOOR = 4;

	private static void upstairs(ServerCtx ctx) {
		prepare(ctx);
		List<String> failed = new ArrayList<>();
		for (String style : STYLES) {
			for (Rotation rotation : ROTATIONS) {
				ctx.later(1, c -> {
					List<Placed> placed = placeAll(c, style, rotation, 3, true);
					try {
						for (Placed p : placed) {
							FacilityKind kind = FacilityCatalog.get(p.id()).kind();
							if (!STOREYS.contains(kind)) continue;
							String where = style + " " + p.id().getPath() + " turned " + rotation;
							String result = Walker.upstairs(c.level(), p.box(), true);
							if (result != null) failed.add(where + ": " + result);
							else if ((result = Walker.upstairs(c.level(), p.box(), false)) != null) failed.add(where + " without a jump: " + result);
							boolean village = !style.equals("nether") && !style.equals("end");
							if (kind == FacilityKind.INN && village) {
								int upper = 0;
								BoundingBox b = p.box();
								for (BlockPos q : BlockPos.betweenClosed(b.minX(), b.minY() + UPPER_FLOOR + 1, b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
									BlockState s = c.level().getBlockState(q);
									if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) upper++;
								}
								if (upper == 0) failed.add(where + ": no bed on the second storey");
							}
						}
					} finally {
						clear(c, placed);
					}
				});
			}
		}
		ctx.later(1, c -> that(failed.isEmpty(), "the way up to the second storey: %s", failed));
	}

	/** 45-3: the way {@link Walker} finds, walked by a real player entity; the holes in the upper floor; the inn's beds. */
	private static void walkUpstairs(ServerCtx ctx) {
		prepare(ctx);
		List<String> failed = new ArrayList<>();
		double[] deepest = { 0 };
		ctx.later(1, first -> {
			var player = first.player(base(first).offset(-3, 0, -3));
			for (String style : STYLES) {
				ctx.later(1, c -> {
					List<Placed> placed = placeAll(c, style, Rotation.NONE, 3, true);
					try {
						for (Placed p : placed) {
							FacilityKind kind = FacilityCatalog.get(p.id()).kind();
							if (!STOREYS.contains(kind)) continue;
							String where = style + " " + p.id().getPath();
							Walker w = new Walker(c.level(), p.box().minY());
							double floor = p.box().minY() + UPPER_FLOOR + 1;
							if (w.explore(p.box(), n -> false) != null) {
								failed.add(where + ": no door on the ground");
								continue;
							}
							List<double[]> way = w.way(n -> n[1] >= floor - Walker.E && n[1] < floor + 0.5);
							String result = way == null ? "no way up" : follow(player, way);
							if (result != null) failed.add(where + ": " + result);
							double drop = w.deepestDrop(floor);
							deepest[0] = Math.max(deepest[0], drop);
							if (drop > player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.SAFE_FALL_DISTANCE)) {
								failed.add(where + String.format(": a fall of %.2f from the second storey hurts", drop));
							}
							if (kind == FacilityKind.INN && !style.equals("nether") && !style.equals("end")) {
								String bed = toBed(c, player, w, p.box());
								if (bed != null) failed.add(where + ": " + bed);
							}
						}
					} finally {
						player.snapTo(base(c).getX() - 3, base(c).getY(), base(c).getZ() - 3);
						clear(c, placed);
					}
				});
			}
			ctx.later(1, c -> {
				com.akf.tradeexpansion.TradeExpansion.LOGGER.info("Deepest fall from a second storey: {} blocks", deepest[0]);
				that(failed.isEmpty(), "walking up to the second storey: %s", failed);
			});
		});
	}

	/** Moves {@code player} along {@code way} with the game's own collisions. @return where it got stuck, or null */
	private static String follow(net.minecraft.server.level.ServerPlayer player, List<double[]> way) {
		var self = net.minecraft.world.entity.MoverType.SELF;
		double[] start = way.getFirst();
		player.snapTo(start[0], start[1], start[2]);
		for (double[] n : way) {
			double up = n[1] - player.getY();
			// A jump, or a ladder; lower steps are the game's to climb while walking.
			boolean climbs = up > 0 && Math.abs(n[0] - player.getX()) < 0.05 && Math.abs(n[2] - player.getZ()) < 0.05;
			if (climbs || up > player.maxUpStep()) player.move(self, new net.minecraft.world.phys.Vec3(0, climbs ? up : up + 0.01, 0));
			player.setOnGround(true);
			player.move(self, new net.minecraft.world.phys.Vec3(n[0] - player.getX(), 0, n[2] - player.getZ()));
			double down = n[1] - player.getY();
			if (down < 0) player.move(self, new net.minecraft.world.phys.Vec3(0, down, 0));
			if (Math.abs(player.getX() - n[0]) > 0.05 || Math.abs(player.getZ() - n[2]) > 0.05 || Math.abs(player.getY() - n[1]) > 0.1) {
				return String.format("the player is at %.2f %.2f %.2f instead of %.2f %.2f %.2f", player.getX(), player.getY(), player.getZ(), n[0], n[1], n[2]);
			}
		}
		return null;
	}

	/** Walks to a bed on the second storey and right-clicks it. @return why no bed there can be used, or null */
	private static String toBed(ServerCtx c, net.minecraft.server.level.ServerPlayer player, Walker w, BoundingBox b) {
		String why = "no bed on the second storey";
		for (BlockPos q : BlockPos.betweenClosed(b.minX(), b.minY() + UPPER_FLOOR + 1, b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
			BlockState s = c.level().getBlockState(q);
			if (!(s.getBlock() instanceof BedBlock) || s.getValue(BedBlock.PART) != BedPart.HEAD) continue;
			BlockPos bed = q.immutable();
			List<double[]> way = w.way(n -> Math.abs(n[1] - bed.getY()) < 0.7
					&& Math.abs(n[0] - bed.getX() - 0.5) <= 1.5 && Math.abs(n[2] - bed.getZ() - 0.5) <= 1.5);
			why = way == null ? "no way to the bed at " + bed.toShortString() : follow(player, way);
			if (why != null) continue;
			c.forget(player);
			c.emptyHand(player);
			c.click(player, bed, net.minecraft.core.Direction.UP);
			boolean slept = player.isSleeping();
			if (slept) player.stopSleepInBed(true, true);
			// By day the bed answers "you can sleep only at night", which comes after the checks of the place.
			if (slept || c.gotMessage(player, "block.minecraft.bed.no_sleep")) return null;
			why = "the bed at " + bed.toShortString() + " answered " + c.messages(player);
		}
		return why;
	}

	/**
	 * A rough walk of a player's body (0.6 wide, 1.8 high) over the block shapes, on a grid of quarter blocks: it steps up
	 * 0.6 as it walks (vanilla's step height) or 1.25 with a jump, rising in place first so that the head must be free,
	 * falls where nothing holds it and climbs ladders. A quarter block a move, the body stands across two block columns
	 * on the way, as a player's does on a staircase, and can stand off the middle of a block to pass a hanging lantern.
	 */
	static final class Walker {
		private static final double HALF = 0.3, PLAYER_HEIGHT = 1.8, E = 1e-3, STEP = 1.0 / 16, GRID = 0.25;
		private static final double WALK = 9 * STEP, JUMP = 20 * STEP;
		private static final int[][] DIRECTIONS = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };

		private final ServerLevel level;
		private final double bottom;
		private final double height;
		/** How high one move may go. */
		private final double[] lifts;
		/** Every place reached, as {gridX, gridZ, steps up, index of the place before it (-1: a start)}. */
		private final List<long[]> nodes = new ArrayList<>();
		private final java.util.Set<String> seen = new java.util.HashSet<>();

		private Walker(ServerLevel level, double bottom) {
			this(level, bottom, true);
		}

		private Walker(ServerLevel level, double bottom, boolean jumps) {
			this(level, bottom, jumps, PLAYER_HEIGHT);
		}

		private Walker(ServerLevel level, double bottom, boolean jumps, double height) {
			this.height = height;
			this.level = level;
			this.bottom = bottom;
			this.lifts = jumps ? new double[] { WALK, JUMP } : new double[] { WALK };
		}

		/** @return null when the second storey's floor of the building in {@code box} can be reached from a door, else why not */
		static String upstairs(ServerLevel level, BoundingBox box, boolean jumps) {
			Walker w = new Walker(level, box.minY(), jumps);
			double goal = box.minY() + UPPER_FLOOR + 1;
			String none = w.explore(box, n -> n[1] >= goal - E && n[1] < goal + 0.5);
			if (none != null) return none;
			if (w.way(n -> n[1] >= goal - E && n[1] < goal + 0.5) != null) return null;
			double highest = w.nodes.stream().mapToDouble(n -> n[2] * STEP).max().orElse(box.minY());
			return String.format("could not get higher than %.2f over the ground (the floor of the second storey is at %d)", highest - box.minY(), UPPER_FLOOR);
		}

		/** Whether a body of {@code height} gets from the middle of {@code from} to {@code to} on the same floor (doors are gone). */
		static boolean reaches(ServerLevel level, BoundingBox box, BlockPos from, BlockPos to, double height) {
			Walker w = new Walker(level, box.minY(), true, height);
			w.add(-1, from.getX() + 0.5, from.getZ() + 0.5, w.settle(from.getX() + 0.5, from.getY() + 2 * STEP, from.getZ() + 0.5));
			java.util.function.Predicate<double[]> there = n -> Math.abs(n[0] - to.getX() - 0.5) < 0.5 && Math.abs(n[2] - to.getZ() - 0.5) < 0.5 && Math.abs(n[1] - to.getY()) < 0.6;
			w.spread(box, there);
			return w.way(there) != null;
		}

		/** Walks everywhere from the doors on the ground until {@code done} ({x, feet, z}) holds. @return why it cannot start, or null */
		String explore(BoundingBox box, java.util.function.Predicate<double[]> done) {
			// Seeds: the middle of the blocks on both sides of each door on the ground (a door is open to go through).
			for (BlockPos q : BlockPos.betweenClosed(box.minX(), box.minY() + 1, box.minZ(), box.maxX(), box.minY() + 1, box.maxZ())) {
				if (!level.getBlockState(q).is(BlockTags.DOORS)) continue;
				for (int[] d : DIRECTIONS) {
					double x = q.getX() + d[0] + 0.5, z = q.getZ() + d[1] + 0.5;
					double feet = settle(x, box.minY() + 1 + 2 * STEP, z); // over a rug, under a lantern hanging low
					if (free(x, feet, z)) add(-1, x, z, feet);
				}
			}
			if (nodes.isEmpty()) return "no door on the ground";
			spread(box, done);
			return null;
		}

		/** Walks on from the places reached until {@code done} holds. */
		private void spread(BoundingBox box, java.util.function.Predicate<double[]> done) {
			for (int i = 0; i < nodes.size(); i++) {
				long[] n = nodes.get(i);
				double x = n[0] * GRID, z = n[1] * GRID, feet = n[2] * STEP;
				if (done.test(new double[] { x, feet, z })) return;
				for (int[] d : DIRECTIONS) {
					double nx = x + d[0] * GRID, nz = z + d[1] * GRID;
					if (nx < box.minX() - 1 || nx > box.maxX() + 2 || nz < box.minZ() - 1 || nz > box.maxZ() + 2) continue;
					for (double lift : lifts) {
						double to = move(x, z, feet, nx, nz, lift);
						if (!Double.isNaN(to) && to <= box.maxY()) add(i, nx, nz, to);
					}
				}
				// Ladders: on one, the body climbs.
				if (level.getBlockState(BlockPos.containing(x, feet + E, z)).is(BlockTags.CLIMBABLE) && free(x, feet + 0.5, z)) {
					add(i, x, z, feet + 0.5);
				}
			}
		}

		/** The way from a door to the first place reached for which {@code goal} ({x, feet, z}) holds, or null. */
		List<double[]> way(java.util.function.Predicate<double[]> goal) {
			for (int i = 0; i < nodes.size(); i++) {
				if (!goal.test(at(i))) continue;
				java.util.LinkedList<double[]> way = new java.util.LinkedList<>();
				for (int k = i; k >= 0; k = (int) nodes.get(k)[3]) way.addFirst(at(k));
				return way;
			}
			return null;
		}

		/** The deepest fall of one move off the second storey's {@code floor}. */
		double deepestDrop(double floor) {
			double deepest = 0;
			for (long[] n : nodes) {
				double x = n[0] * GRID, z = n[1] * GRID, feet = n[2] * STEP;
				if (Math.abs(feet - floor) > E) continue;
				for (int[] d : DIRECTIONS) {
					double to = move(x, z, feet, x + d[0] * GRID, z + d[1] * GRID, WALK);
					if (!Double.isNaN(to)) deepest = Math.max(deepest, feet - to);
				}
			}
			return deepest;
		}

		private double[] at(int i) {
			long[] n = nodes.get(i);
			return new double[] { n[0] * GRID, n[2] * STEP, n[1] * GRID };
		}

		private void add(int before, double x, double z, double feet) {
			long gx = Math.round(x / GRID), gz = Math.round(z / GRID), f = Math.round(feet / STEP);
			if (seen.add(gx + "," + gz + "," + f)) nodes.add(new long[] { gx, gz, f, before });
		}

		private AABB body(double x, double feet, double z) {
			return new AABB(x - HALF + E, feet + E, z - HALF + E, x + HALF - E, feet + height - E, z + HALF - E);
		}

		private boolean free(double x, double feet, double z) {
			return level.noCollision(body(x, feet, z));
		}

		/** Falls from {@code feet} to what holds the body (or a few blocks under the ground, where it stops looking). */
		private double settle(double x, double feet, double z) {
			double f = feet;
			while (f > bottom - 3 && free(x, f - STEP, z) && !level.getBlockState(BlockPos.containing(x, f + E, z)).is(BlockTags.CLIMBABLE)) f -= STEP;
			return f;
		}

		/** @return the height of the feet after moving from (x, z) to (nx, nz), NaN when the body cannot */
		private double move(double x, double z, double feet, double nx, double nz, double lift) {
			double f = feet;
			if (!free(nx, f, nz)) {
				double up = Double.NaN;
				for (double l = STEP; l <= lift + E; l += STEP) {
					if (!free(x, f + l, z)) break; // the head hits something as it rises
					if (free(nx, f + l, nz)) {
						up = f + l;
						break;
					}
				}
				if (Double.isNaN(up)) return Double.NaN;
				f = up;
			}
			return settle(nx, f, nz);
		}
	}

	// ---- 29-14 and others: the parts of each look

	private static void parts(ServerCtx ctx) {
		prepare(ctx);
		List<String> missing = new ArrayList<>();
		for (String style : STYLES) {
			ctx.later(1, c -> {
				List<Placed> placed = placeAll(c, style, Rotation.NONE);
				try {
					for (Placed p : placed) {
						Map<String, Integer> n = count(c.level(), p.box());
						FacilityKind kind = FacilityCatalog.get(p.id()).kind();
						boolean village = !style.equals("nether") && !style.equals("end");
						List<String> wanted = new ArrayList<>();
						if (n.getOrDefault("@sign", 0) != 1) missing.add(style + " " + p.id().getPath() + ": " + n.getOrDefault("@sign", 0) + " building signs");
						switch (kind.getSerializedName()) {
							case "inn" -> {
								if (village && n.getOrDefault("@bed", 0) != 4) missing.add(style + " inn: " + n.getOrDefault("@bed", 0) + " beds, not 4");
								if (!village && n.getOrDefault("@bed", 0) != 0) missing.add(style + " inn: " + n.getOrDefault("@bed", 0) + " beds, none expected");
								if (!village) wanted.add("@carpet");
								wanted.add(style.equals("end") ? "end_rod" : "@lit_campfire"); // the End's chimney: an end rod
							}
							case "quest_hall" -> wanted.add("bell");
							case "clock_tower" -> wanted.addAll(List.of("bell", "@button", "lightning_rod"));
							case "watchtower" -> wanted.addAll(List.of("ladder", "@banner", "torch"));
							case "tavern" -> wanted.addAll(List.of("@hanging_sign", "@candle"));
							case "market_hall" -> wanted.addAll(List.of("bee_nest", "decorated_pot"));
							case "theater" -> wanted.add("@banner");
							case "festival" -> wanted.addAll(List.of("@banner", "@candle_cake"));
							case "bank" -> wanted.add("iron_bars");
							case "hot_spring" -> wanted.add("soul_sand");
							case "station" -> wanted.addAll(List.of("rail", "bell"));
							case "appraiser" -> wanted.addAll(List.of("amethyst_cluster", "chiseled_bookshelf", "lectern"));
							case "wholesaler" -> wanted.addAll(List.of("chest", "hay_block"));
							case "guild_hall" -> wanted.addAll(List.of("emerald_block", "@banner", "@candle"));
							case "chapel" -> wanted.addAll(List.of("bell", "@candle", "white_stained_glass_pane"));
							case "town_hall" -> wanted.addAll(List.of("@banner", "lectern", "bookshelf"));
							case "workshop" -> wanted.addAll(List.of("anvil", "crafting_table", "stonecutter", style.equals("end") ? "end_rod" : "@lit_campfire"));
							case "school" -> wanted.addAll(List.of("bookshelf", "lectern", "@candle"));
							case "museum" -> wanted.addAll(List.of("decorated_pot", "skeleton_skull", "amethyst_cluster", "lectern", "@banner"));
							case "company_hall" -> wanted.addAll(List.of("gold_block", "chest", "@candle", "@banner"));
							case "mint" -> wanted.addAll(List.of("blast_furnace", "anvil", "smithing_table", style.equals("end") ? "end_rod" : "@lit_campfire")); // chimney top
							case "fountain" -> wanted.add(style.equals("nether") ? "@lava" : "@water");
							case "park" -> wanted.addAll(style.equals("nether") ? List.of("crimson_fungus", "@lava") : style.equals("end") ? List.of("chorus", "end_rod")
									: List.of("@leaves"));
							default -> {
							}
						}
						for (String w : wanted) {
							if (n.getOrDefault(w, 0) == 0) missing.add(style + " " + p.id().getPath() + ": no " + w);
						}
					}
				} finally {
					clear(c, placed);
				}
			});
		}
		ctx.later(1, c -> that(missing.isEmpty(), "parts missing: %s", missing));
	}

	/**
	 * Counts of the blocks in {@code box} by name part ("bell", "torch", ...; every word of each block's path counts) and
	 * by kinds starting with "@" (beds by their heads, buttons, banners, ...).
	 */
	private static Map<String, Integer> count(ServerLevel level, BoundingBox box) {
		Map<String, Integer> n = new LinkedHashMap<>();
		for (BlockPos q : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockState s = level.getBlockState(q);
			String path = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
			n.merge(path, 1, Integer::sum);
			for (String word : List.of("bell", "torch", "ladder", "lightning_rod", "bee_nest", "decorated_pot", "iron_bars", "soul_sand", "crimson_fungus", "chorus",
					"end_rod")) {
				if (path.contains(word) && !path.equals(word)) n.merge(word, 1, Integer::sum);
			}
			if (s.is(ModBlocks.FACILITY_SIGN)) n.merge("@sign", 1, Integer::sum);
			if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) n.merge("@bed", 1, Integer::sum);
			if (s.is(BlockTags.WOOL_CARPETS)) n.merge("@carpet", 1, Integer::sum);
			if (s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT)) n.merge("@lit_campfire", 1, Integer::sum);
			if (s.is(BlockTags.BUTTONS)) n.merge("@button", 1, Integer::sum);
			if (s.is(BlockTags.BANNERS)) n.merge("@banner", 1, Integer::sum);
			if (s.is(BlockTags.ALL_HANGING_SIGNS)) n.merge("@hanging_sign", 1, Integer::sum);
			if (s.is(BlockTags.CANDLES)) n.merge("@candle", 1, Integer::sum);
			if (s.is(BlockTags.CANDLE_CAKES)) n.merge("@candle_cake", 1, Integer::sum);
			if (s.is(BlockTags.LEAVES)) n.merge("@leaves", 1, Integer::sum);
			if (level.getFluidState(q).is(FluidTags.WATER)) n.merge("@water", 1, Integer::sum);
			if (level.getFluidState(q).is(FluidTags.LAVA)) n.merge("@lava", 1, Integer::sum);
		}
		return n;
	}
}
