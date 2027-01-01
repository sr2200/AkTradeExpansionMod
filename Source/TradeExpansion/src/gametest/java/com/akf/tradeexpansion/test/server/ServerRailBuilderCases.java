package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.network.RailWorkC2S;
import com.akf.tradeexpansion.network.RailWorkS2C;
import com.akf.tradeexpansion.railway.RailBuilder;
import com.akf.tradeexpansion.railway.RailClearing.Allowed;
import com.akf.tradeexpansion.railway.RailWorks;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** C-9 (v2.27): railways laid by a station (checklist chapter 73). */
final class ServerRailBuilderCases {
	private static final int LENGTH = 280;

	private ServerRailBuilderCases() {
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("rail_builder", List.of("73-1", "73-2", "73-3", "73-4", "73-5", "73-6"),
				"280ブロック離れた2つの市場の駅の間（丘・壁・川と橋・道・木の葉・花がある、テスト用の地面）で、駅の隣のチェストの線路を使って線路が敷かれること。線路の杭を通り、杭はチェストに戻ること。"
						+ "壁を回り、川は橋だけを渡り、置いてあるブロックは変わらないこと。線路が足りないと待って知らせ、足すと続くこと。パワードレールがすべて光っていること。"
						+ "敷けた線路を、荷物でいっぱいのチェスト付きトロッコが走り切って鉄道の交易路になること。地面が切れていると、線路を1本も使わずに止まって場所を知らせること。チェストに橋のブロックを入れて「続ける」で橋をかけて進み、足りなくなると待って、足すと続くこと。「やめる」で終わること。保存し直しても続きが残ること（普通の世界の地形は見ていない）",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0, LENGTH}, ServerRailBuilderCases::run)));
		cases.add(partial("rail_around_torch", List.of("73-10"),
				"平らな地面で、線路のまっすぐ先にたいまつがあると、チェストにハーフブロックがあっても、橋で上を越えずに横によけること（線路がすべて地面の高さで、ハーフブロックは減らず、たいまつは残る。テスト用の地面）",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0}, (c, player, m) -> aroundTorch(c, player))));
		cases.add(partial("rail_clears_way", List.of("73-12", "73-13"),
				"線路の通り道（幅1の地面）に木と松明がある時：両方 OFF なら止まって何も変わらないこと。ON でも、板材が触れている木は切らずに止まること。板材を外すと、木を丸ごと切って原木がすべてチェストに入り、松明は線路の横に移って、駅まで敷けること（テスト用の地面と木。見た目は見ていない）",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0}, (c, player, m) -> clearsWay(c, player))));
		return cases;
	}

	/** 73-12, 73-13: one lane of ground with a tree and a torch on it. */
	private static void clearsWay(ServerCtx c, ServerPlayer player) {
		ServerLevel level = c.level();
		BlockPos from = c.center().offset(0, 0, 40);
		int length = 28;
		List<BlockPos> placed = new ArrayList<>();
		c.config(cfg -> cfg.route.railBuildSpeed = 20);
		java.util.Set<net.minecraft.world.level.ChunkPos> forced = new java.util.HashSet<>();
		for (int dx = 0; dx <= length; dx++) {
			BlockPos p = from.offset(dx, -1, 0);
			for (int dz = -8; dz <= 8; dz += 8) {
				BlockPos q = p.offset(0, 0, dz);
				if (level.setChunkForced(q.getX() >> 4, q.getZ() >> 4, true)) forced.add(net.minecraft.world.level.ChunkPos.containing(q));
			}
			set(level, placed, p, Blocks.GRASS_BLOCK);
		}
		BlockPos to = from.east(length), trunk = from.east(10), torch = from.east(18), beside = torch.north(), chestPos = from.above(), planks = trunk.above().north();
		set(level, placed, beside.below(), Blocks.GRASS_BLOCK);
		for (BlockPos p : BlockPos.betweenClosed(trunk.offset(-2, 3, -2), trunk.offset(2, 5, 2))) set(level, placed, p.immutable(), Blocks.OAK_LEAVES);
		for (int h = 0; h < 5; h++) set(level, placed, trunk.above(h), Blocks.OAK_LOG);
		set(level, placed, trunk.offset(1, 4, 1), Blocks.OAK_LOG); // a branch
		set(level, placed, torch, Blocks.TORCH);
		set(level, placed, planks, Blocks.OAK_PLANKS);
		set(level, placed, from, ModBlocks.STATION);
		set(level, placed, to, ModBlocks.STATION);
		set(level, placed, chestPos, Blocks.CHEST);
		RailWorks data = RailWorks.get(c.server());
		c.atCleanUp(() -> {
			data.works().clear();
			BlockPos.betweenClosed(from.offset(-1, 0, -3), to.offset(1, 6, 3)).forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32));
			placed.reversed().forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32));
			forced.forEach(p -> level.setChunkForced(p.x(), p.z(), false));
		});
		Container chest = HopperBlockEntity.getContainerAt(level, chestPos);
		chest.setItem(0, new ItemStack(Items.RAIL, 64));
		RailWorks.Work off = RailBuilder.begin(player, level, from, to, -1, chest, Allowed.NONE);
		waitFor(c, 1200, "stopped at the tree", () -> off.state() == RailWorks.State.BLOCKED, c1 -> {
			equal(trunk.getX() - 1, off.place().getX(), "x of the place told");
			that(level.getBlockState(trunk).is(Blocks.OAK_LOG) && level.getBlockState(torch).is(Blocks.TORCH), "something was cleared although it is not allowed");
			data.works().clear();
			RailWorks.Work house = RailBuilder.begin(player, level, from, to, -1, chest, new Allowed(true, true));
			waitFor(c1, 1200, "stopped at the house", () -> house.state() == RailWorks.State.BLOCKED, c2 -> {
				equal(trunk.getX() - 1, house.place().getX(), "x of the place told at the house");
				that(level.getBlockState(trunk).is(Blocks.OAK_LOG), "a log that touches planks was cut");
				equal(64, chest.countItem(Items.RAIL), "rails used although there is no way");
				RailWorks copy = RailWorks.CODEC.parse(JsonOps.INSTANCE, RailWorks.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow()).getOrThrow();
				that(copy.work(player.getUUID()).allowed.equals(new Allowed(true, true)), "what is allowed, after saving");
				data.works().clear();
				level.setBlock(planks, Blocks.AIR.defaultBlockState(), 2 | 16);
				RailWorks.Work work = RailBuilder.begin(player, level, from, to, -1, chest, new Allowed(true, true));
				waitFor(c2, 1200, "the railway through the tree", () -> !data.works().contains(work), c3 -> {
					for (BlockPos p : BlockPos.betweenClosed(trunk.offset(-2, 0, -2), trunk.offset(2, 5, 2))) that(!level.getBlockState(p).is(Blocks.OAK_LOG), "a log is left at %s", p);
					equal(6, chest.countItem(Items.OAK_LOG), "logs in the chest");
					that(level.getBlockState(trunk).getBlock() instanceof BaseRailBlock && level.getBlockState(torch).getBlock() instanceof BaseRailBlock, "no rail where the tree and the torch were");
					that(level.getBlockState(beside).is(Blocks.TORCH), "the torch is not beside the line: %s", level.getBlockState(beside));
					equal(0, chest.countItem(Items.TORCH), "torches in the chest");
				});
			});
		});
	}

	/** 73-10: one lane of ground at both ends, wide in the middle, with a torch in the lane's line. */
	private static void aroundTorch(ServerCtx c, ServerPlayer player) {
		ServerLevel level = c.level();
		BlockPos from = c.center().offset(0, 0, 40);
		int length = 32;
		List<BlockPos> placed = new ArrayList<>();
		c.config(cfg -> cfg.route.railBuildSpeed = 20);
		java.util.Set<net.minecraft.world.level.ChunkPos> forced = new java.util.HashSet<>();
		for (int dx = 0; dx <= length; dx++) {
			boolean lane = dx < 8 || dx > length - 8;
			for (int dz = lane ? 0 : -6; dz <= (lane ? 0 : 6); dz++) {
				BlockPos p = from.offset(dx, -1, dz);
				if (level.setChunkForced(p.getX() >> 4, p.getZ() >> 4, true)) forced.add(net.minecraft.world.level.ChunkPos.containing(p));
				set(level, placed, p, Blocks.GRASS_BLOCK);
			}
		}
		BlockPos to = from.east(length), torch = from.east(length / 2), chestPos = from.above();
		set(level, placed, from, ModBlocks.STATION);
		set(level, placed, to, ModBlocks.STATION);
		set(level, placed, torch, Blocks.TORCH);
		set(level, placed, chestPos, Blocks.CHEST);
		c.atCleanUp(() -> {
			RailWorks.get(c.server()).works().clear();
			BlockPos.betweenClosed(from.offset(-1, 0, -7), to.offset(1, 4, 7)).forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32));
			placed.reversed().forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32));
			forced.forEach(p -> level.setChunkForced(p.x(), p.z(), false));
		});
		Container chest = HopperBlockEntity.getContainerAt(level, chestPos);
		chest.setItem(0, new ItemStack(Items.RAIL, 64));
		chest.setItem(1, new ItemStack(Items.STONE_BRICK_SLAB, 64));
		RailWorks.Work work = RailBuilder.begin(player, level, from, to, -1, chest, Allowed.NONE);
		waitFor(c, 1200, "the railway past the torch", () -> !RailWorks.get(c.server()).works().contains(work), c1 -> {
			for (BlockPos p : BlockPos.betweenClosed(from.offset(0, 1, -6), to.offset(0, 4, 6))) {
				that(!(level.getBlockState(p).getBlock() instanceof BaseRailBlock), "a rail above the ground at +%d, +%d, %d", p.getX() - from.getX(), p.getY() - from.getY(), p.getZ() - from.getZ());
			}
			equal(64, chest.countItem(Items.STONE_BRICK_SLAB), "slabs left");
			that(level.getBlockState(torch).is(Blocks.TORCH), "the torch is gone");
		});
	}

	private static void waitFor(ServerCtx c, int ticks, String what, BooleanSupplier done, ServerCase.Body then) {
		c.later(1, cc -> {
			if (done.getAsBoolean()) {
				then.run(cc);
				return;
			}
			RailWorks.Work w = RailWorks.get(cc.server()).works().stream().findFirst().orElse(null);
			that(ticks > 0, "%s: not in time (work: %s)", what, w == null ? "none" : w.state() + " at " + w.at() + " laid " + w.laid);
			waitFor(cc, ticks - 1, what, done, then);
		});
	}

	private static void request(ServerPlayer player, RailWorkC2S.Action action, long destination) {
		RailBuilder.handle(player, new RailWorkC2S(action, destination, Allowed.NONE));
	}

	private static void run(ServerCtx c, ServerPlayer player, List<Market> m) {
		ServerLevel level = c.level();
		Market a = m.get(0), b = m.get(1);
		c.config(cfg -> cfg.route.railBuildSpeed = 20);
		BlockPos stationA = ServerFreightCases.station(c, player, a);
		BlockPos stationB = ServerFreightCases.station(c, player, b);
		int y = stationA.getY(), z = stationA.getZ(), x0 = stationA.getX();

		// ---- the ground between the two floors
		List<BlockPos> placed = new ArrayList<>();
		java.util.Set<net.minecraft.world.level.ChunkPos> forced = new java.util.HashSet<>();
		for (int x = x0; x <= x0 + LENGTH; x++) {
			for (int dz = -8; dz <= 18; dz++) {
				BlockPos p = new BlockPos(x, y - 1, z + dz);
				if (level.setChunkForced(p.getX() >> 4, p.getZ() >> 4, true)) forced.add(net.minecraft.world.level.ChunkPos.containing(p));
				int dx = x - x0;
				boolean river = dx >= 128 && dx <= 130;
				if (river && dz != 12) {
					set(level, placed, p.below(), Blocks.STONE);
					set(level, placed, p, Blocks.WATER);
					continue;
				}
				if (!level.getBlockState(p).isAir()) continue;
				set(level, placed, p, river ? Blocks.OAK_PLANKS : dx == 150 ? Blocks.DIRT_PATH : Blocks.GRASS_BLOCK);
				int hill = Math.max(0, 5 - Math.abs(dx - 65));
				for (int h = 0; h < hill; h++) set(level, placed, p.above(h + 1), Blocks.DIRT);
				if (dx == 100 && dz < 8) for (int h = 1; h <= 3; h++) set(level, placed, p.above(h), Blocks.COBBLESTONE);
				if (dx == 40) set(level, placed, p.above(), dz % 2 == 0 ? Blocks.POPPY : Blocks.SHORT_GRASS);
				if (dx == 160) set(level, placed, p.above(2), Blocks.OAK_LEAVES);
			}
		}
		c.atCleanUp(() -> {
			RailWorks.get(c.server()).works().clear();
			for (BlockPos p : BlockPos.betweenClosed(new BlockPos(x0 - 3, y - 2, z - 9), new BlockPos(x0 + LENGTH + 3, y + 7, z + 19))) {
				BlockState s = level.getBlockState(p);
				if (s.getBlock() instanceof BaseRailBlock || s.is(Blocks.REDSTONE_TORCH) || s.is(ModBlocks.RAIL_STAKE) || s.is(Blocks.CHEST)) {
					level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
				}
			}
			placed.reversed().forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16 | 32));
			forced.forEach(p -> level.setChunkForced(p.x(), p.z(), false));
		});

		// ---- a stake, the chest and the screen
		BlockPos stake = new BlockPos(x0 + 170, y, z + 14);
		level.setBlock(stake, ModBlocks.RAIL_STAKE.defaultBlockState(), Block.UPDATE_ALL);
		RailWorks data = RailWorks.get(c.server());
		data.addStake(level.dimension(), stake, player.getUUID());
		player.teleportTo(x0 + 0.5, y, z + 2.5);
		c.emptyHand(player);
		c.click(player, stationA, Direction.SOUTH);
		c.forget(player);
		request(player, RailWorkC2S.Action.OPEN, 0);
		RailWorkS2C view = c.payloads(player, RailWorkS2C.class).getLast();
		that(view.open() && view.rails() == -1 && view.stakes() == 1 && view.work().isEmpty(), "the screen without a chest: %s", view);
		that(view.destinations().size() == 1 && view.destinations().getFirst().id() == b.id() && view.destinations().getFirst().rails() >= LENGTH, "destinations: %s", view);
		request(player, RailWorkC2S.Action.START, b.id());
		that(data.works().isEmpty(), "started without a chest");
		BlockPos chestPos = stationA.west();
		level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
		Container chest = HopperBlockEntity.getContainerAt(level, chestPos);
		chest.setItem(0, new ItemStack(Items.RAIL, 60));
		chest.setItem(1, new ItemStack(Items.POWERED_RAIL, 64));
		chest.setItem(2, new ItemStack(Items.REDSTONE_TORCH, 64));
		request(player, RailWorkC2S.Action.START, b.id());
		RailWorks.Work work = data.work(player.getUUID());
		that(work != null && work.boosters && work.stakes.equals(List.of(stake)), "the work: %s", work);
		c.forget(player);

		waitFor(c, 1200, "out of rails", () -> work.state() == RailWorks.State.NO_RAILS, c1 -> {
			that(c1.gotMessage(player, "message.ak_trade_expansion.railwork.wait_rails"), "not told about the missing rails: %s", c1.messages(player));
			equal(0, chest.countItem(Items.RAIL), "rails left");
			// saved and loaded again: where it was, and the stake ahead
			RailWorks copy = RailWorks.CODEC.parse(JsonOps.INSTANCE, RailWorks.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow()).getOrThrow();
			RailWorks.Work saved = copy.work(player.getUUID());
			that(saved.at().equals(work.at()) && saved.laid == work.laid && saved.state() == work.state() && saved.stakes.equals(work.stakes)
					&& copy.stakes(level.dimension(), player.getUUID()).equals(List.of(stake)), "after saving: %s %s", saved.at(), work.at());
			chest.setItem(3, new ItemStack(Items.RAIL, 64));
			chest.setItem(4, new ItemStack(Items.RAIL, 64));
			chest.setItem(5, new ItemStack(Items.RAIL, 64));
			chest.setItem(6, new ItemStack(Items.RAIL, 64));
			waitFor(c1, 2400, "the railway", () -> data.works().isEmpty(), c2 -> {
				that(c2.gotMessage(player, "message.ak_trade_expansion.railwork.done"), "not told that it is done: %s", c2.messages(player));
				finished(c2, player, a, b, stationA, stationB, stake, chest, work, placed);
			});
		});
	}

	private static void set(ServerLevel level, List<BlockPos> placed, BlockPos pos, Block block) {
		level.setBlock(pos, block.defaultBlockState(), 2 | 16);
		placed.add(pos);
	}

	private static void finished(ServerCtx c, ServerPlayer player, Market a, Market b, BlockPos stationA, BlockPos stationB, BlockPos stake, Container chest,
			RailWorks.Work work, List<BlockPos> placed) {
		ServerLevel level = c.level();
		int y = stationA.getY(), z = stationA.getZ(), x0 = stationA.getX();
		int rails = 0, powered = 0;
		BlockPos first = null;
		for (BlockPos p : BlockPos.betweenClosed(new BlockPos(x0 - 3, y - 1, z - 9), new BlockPos(x0 + LENGTH + 3, y + 6, z + 19))) {
			BlockState s = level.getBlockState(p);
			if (!(s.getBlock() instanceof BaseRailBlock)) continue;
			rails++;
			if (s.is(Blocks.POWERED_RAIL)) {
				powered++;
				that(s.getValue(PoweredRailBlock.POWERED), "the powered rail at %s has no power", p);
			}
			if (first == null || p.getX() < first.getX()) first = p.immutable();
			int dx = p.getX() - x0;
			if (dx >= 128 && dx <= 130) equal(z + 12, p.getZ(), "crossing the river away from the bridge, z");
			if (dx == 100) that(p.getZ() >= z + 8, "through the wall at %s", p);
		}
		equal(work.laid, rails, "rails in the world");
		equal(60 + 4 * 64 + 64 - work.laid, chest.countItem(Items.RAIL) + chest.countItem(Items.POWERED_RAIL), "rails left in the chest");
		equal(64 - powered, chest.countItem(Items.REDSTONE_TORCH), "torches left");
		that(powered >= rails / 20, "%d powered rails of %d", powered, rails);
		that(level.getBlockState(stake).getBlock() instanceof BaseRailBlock, "the railway does not go through the stake: %s", level.getBlockState(stake));
		equal(1, chest.countItem(ModBlocks.RAIL_STAKE.asItem()), "the stake in the chest");
		that(RailWorks.get(c.server()).stakes(level.dimension(), player.getUUID()).isEmpty(), "the stake is still recorded");
		for (BlockPos p : placed) {
			int dx = p.getX() - x0;
			if (dx == 100 && p.getY() >= y) that(level.getBlockState(p).is(Blocks.COBBLESTONE), "the wall was changed at %s", p);
			if (dx == 129 && p.getY() == y - 1 && p.getZ() == z + 12) that(level.getBlockState(p).is(Blocks.OAK_PLANKS), "the bridge was changed");
		}
		int length = rails;
		int boosted = powered;

		// ---- 73-5: a full chest minecart runs along it
		MinecartChest cart = (MinecartChest) ServerRouteCases.cartAt(c, net.minecraft.world.entity.EntityTypes.CHEST_MINECART, first);
		for (int i = 0; i < cart.getContainerSize(); i++) cart.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
		c.atCleanUp(cart::discard);
		long began = level.getGameTime();
		waitFor(c, length * 10 + 200, "the cart at " + "B", () -> {
			// at first it stands: the station looks around every 5 ticks
			if (level.getGameTime() - began == 10) cart.setDeltaMovement(0.4, 0, 0);
			return c.registry().routes(level.dimension()).result().rail(a.id(), b.id());
		}, c1 -> {
			long ticks = level.getGameTime() - began;
			com.akf.tradeexpansion.TradeExpansion.LOGGER.info("RAILBUILDER cart: {} rails ({} powered) in {} ticks = {} blocks/s", length, boosted, ticks, length * 20.0 / ticks);
			cart.discard();
			blocked(c1, player, b, stationA, stationB, chest);
		});
	}

	/** 73-6: a gap in the ground all the way across: no way; with blocks in the chest a bridge; "stop". */
	private static void blocked(ServerCtx c, ServerPlayer player, Market b, BlockPos stationA, BlockPos stationB, Container chest) {
		ServerLevel level = c.level();
		int x = stationA.getX() + 30, y = stationA.getY(), z = stationA.getZ();
		// wider than the ground of this case: the floors of earlier cases may lie beside it, a way around the gap
		for (int dz = -60; dz <= 60; dz++) {
			BlockPos p = new BlockPos(x, y - 1, z + dz);
			if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3 | 32);
		}
		chest.setItem(0, new ItemStack(Items.RAIL, 64));
		c.forget(player);
		request(player, RailWorkC2S.Action.START, b.id());
		RailWorks data = RailWorks.get(c.server());
		RailWorks.Work work = data.work(player.getUUID());
		that(work != null, "a second railway was not started: %s", c.payloads(player, RailWorkS2C.class));
		waitFor(c, 1200, "blocked", () -> work.state() == RailWorks.State.BLOCKED, c1 -> {
			that(c1.gotMessage(player, "message.ak_trade_expansion.railwork.blocked_no_blocks"), "not told that it is blocked: %s", c1.messages(player));
			equal(x - 1, work.place().getX(), "x of the place told");
			equal(0, work.laid, "rails used although there is no way");
			for (int dz = -8; dz <= 18; dz++) level.setBlock(new BlockPos(x, y - 3, z + dz), Blocks.STONE.defaultBlockState(), 2 | 16);
			for (int dz = -8; dz <= 18; dz++) level.setBlock(new BlockPos(x + 1, y - 1, z + dz), Blocks.AIR.defaultBlockState(), 3 | 32);
			for (int dz = -8; dz <= 18; dz++) level.setBlock(new BlockPos(x + 1, y - 3, z + dz), Blocks.STONE.defaultBlockState(), 2 | 16);
			c1.atCleanUp(() -> {
				for (int dz = -8; dz <= 18; dz++) for (int dx = 0; dx <= 1; dx++) level.setBlock(new BlockPos(x + dx, y - 3, z + dz), Blocks.AIR.defaultBlockState(), 2 | 16);
			});
			for (int slot = 0; slot < chest.getContainerSize(); slot++) if (chest.getItem(slot).is(Items.POWERED_RAIL)) chest.setItem(slot, ItemStack.EMPTY);
			chest.setItem(20, new ItemStack(Items.OAK_SLAB, 1));
			request(player, RailWorkC2S.Action.RESUME, 0);
			waitFor(c1, 1200, "out of blocks on the bridge", () -> work.state() == RailWorks.State.NO_BLOCKS, c2 -> {
				that(c2.gotMessage(player, "message.ak_trade_expansion.railwork.wait_blocks"), "not told about the missing blocks: %s", c2.messages(player));
				long slabs = java.util.stream.IntStream.rangeClosed(-8, 18).mapToObj(dz -> new BlockPos(x, y - 1, z + dz))
						.filter(p -> level.getBlockState(p).is(Blocks.OAK_SLAB)
								&& level.getBlockState(p).getValue(net.minecraft.world.level.block.SlabBlock.TYPE) == net.minecraft.world.level.block.state.properties.SlabType.TOP
								&& level.getBlockState(p.above()).getBlock() instanceof BaseRailBlock).count();
				equal(1, slabs, "upper slabs under the rails of the bridge");
				chest.setItem(20, new ItemStack(Items.ANDESITE, 3));
				waitFor(c2, 1200, "over the bridge", () -> work.at().getX() > x + 5, c3 -> {
					equal(2, chest.countItem(Items.ANDESITE), "andesite left");
					request(player, RailWorkC2S.Action.STOP, 0);
					that(data.works().isEmpty(), "the work goes on after stopping");
				});
			});
		});
	}
}
