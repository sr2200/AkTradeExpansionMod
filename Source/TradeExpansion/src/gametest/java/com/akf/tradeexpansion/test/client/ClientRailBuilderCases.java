package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.RailWorkScreen;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.network.RailWorkS2C;
import com.akf.tradeexpansion.railway.RailBuilder;
import com.akf.tradeexpansion.railway.RailWorks;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** C-9 (v2.27): railways laid by a station (checklist chapter 73). */
final class ClientRailBuilderCases {
	private static final int DISTANCE = 350;

	private ClientRailBuilderCases() {
	}

	/** Solid ground near x, z (not water, not a tree), or null. */
	private static BlockPos ground(ServerLevel level, int x, int z) {
		for (int r = 0; r < 48; r += 4) {
			for (int dx = -r; dx <= r; dx += 4) {
				for (int dz = -r; dz <= r; dz += 4) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
					level.getChunk((x + dx) >> 4, (z + dz) >> 4);
					BlockPos p = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x + dx, 0, z + dz));
					if (level.getFluidState(p.below()).isEmpty() && level.getBlockState(p.below()).is(net.minecraft.tags.BlockTags.DIRT)
							|| level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK) || level.getBlockState(p.below()).is(Blocks.SAND)) return p;
				}
			}
		}
		return null;
	}

	private static RailWorkS2C view(boolean destinations, RailWorks.State state, String notice) {
		List<RailWorkS2C.Destination> list = new ArrayList<>();
		if (destinations) {
			String[] names = {"とても長い名前の港町の大きな市場（東の果て）", "Riverside Market of the Old Kingdom", "北の村", "砂丘の市場", "Taiga Hamlet", "湖のほとりの村", "Mesa Trading Post"};
			for (int i = 0; i < names.length; i++) list.add(new RailWorkS2C.Destination(1000 + i, Component.literal(names[i]), -300 - i * 400, 120, 320 + i * 400, 460 + i * 440, 51 + i * 49));
		}
		return new RailWorkS2C(true, Component.literal("とても長い名前の駅前の市場"), list, 1_728, 256, 256, 1_024, 12,
				state == null ? Optional.empty() : Optional.of(new RailWorkS2C.Progress(Component.literal("とても長い名前の港町の大きな市場（東の果て）"), state, 1_234, 3_300, new BlockPos(-12_345, 64, -23_456), new com.akf.tradeexpansion.railway.RailClearing.Allowed(true, false))),
				notice == null ? Component.empty() : Component.translatable("message.ak_trade_expansion.railwork." + notice));
	}

	/** 73-8: the screen at every size, in Japanese and English: the list, no market to go to, and every state of the work. */
	static void screen(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		List<String> problems = new ArrayList<>();
		try {
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : ClientCoachCases.SIZES) {
					ClientCoachCases.resize(context, size);
					String where = String.format("%s %dx%d GUI %s rail work", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					show(context, result, view(true, null, "started_plain"), where + " list", problems);
					if (size == ClientCoachCases.SIZES[0]) screenshot(context, result, "73-8_rail_list_" + language);
					if (size == ClientCoachCases.SIZES[1]) screenshot(context, result, "73-8_rail_list_" + language + "_gui4");
					show(context, result, view(false, null, null), where + " none", problems);
					for (RailWorks.State state : RailWorks.State.values()) {
						show(context, result, view(true, state, null), where + " " + state, problems);
						if (state == RailWorks.State.BLOCKED && size == ClientCoachCases.SIZES[0]) screenshot(context, result, "73-8_rail_blocked_" + language);
						if (state == RailWorks.State.BLOCKED && size == ClientCoachCases.SIZES[1]) screenshot(context, result, "73-8_rail_blocked_" + language + "_gui4");
						if (state == RailWorks.State.TOO_FAR && size == ClientCoachCases.SIZES[1]) screenshot(context, result, "73-8_rail_too_far_" + language + "_gui4");
					}
				}
				context.setScreen(() -> null);
			}
		} finally {
			ClientCoachCases.resize(context, new int[] {854, 480, 0});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static void show(ClientGameTestContext context, CaseResult.Builder result, RailWorkS2C data, String where, List<String> problems) {
		context.setScreen(() -> new RailWorkScreen(data));
		context.waitForScreen(RailWorkScreen.class);
		context.waitTicks(1);
		for (String text : strings(TextRecorder.capture(context))) if (text.contains("ak_trade_expansion.")) problems.add(where + ": no text for " + text);
		ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
	}

	private static void fill(Container chest) {
		for (int slot = 0; slot < 27; slot++) chest.setItem(slot, new ItemStack(slot < 20 ? Items.RAIL : slot < 22 ? Items.POWERED_RAIL : slot < 24 ? Items.REDSTONE_TORCH : Items.OAK_PLANKS, 64));
	}

	/** 73-7: over the terrain of a normal world, four ways: how many are finished, how long they are, how long ticks take. */
	static void normalWorld(Session s, CaseResult.Builder result) {
		lines(s, result, DISTANCE, new int[][] {{1, 0}, {0, 1}, {-1, 0}, {0, -1}}, 3, "73-7_railway_");
	}

	/** 73-11: a station over 1,000 blocks away, down a steep hill first: a way is found and laid to the end. */
	static void longWay(Session s, CaseResult.Builder result) {
		lines(s, result, 1_400, new int[][] {{-1, 0}}, 1, "73-11_long_railway_");
	}

	private static void lines(Session s, CaseResult.Builder result, int distance, int[][] ways, int enough, String picture) {
		ClientGameTestContext context = s.context;
		TestSingleplayerContext world = context.worldBuilder().adjustSettings(PostScreenshots::normalWorld).create();
		int done = 0;
		int before = TradeExpansionConfig.get().route.railBuildSpeed;
		try {
			TradeExpansionConfig.get().route.railBuildSpeed = 20;
			world.getServer().runCommand("time set 6000");
			world.getServer().runCommand("gamemode spectator @a");
			BlockPos[][] ends = new BlockPos[ways.length][];
			RailWorks.Work[] works = new RailWorks.Work[ways.length];
			for (int i = 0; i < ways.length; i++) {
				int[] way = ways[i];
				int n = i;
				world.getServer().runOnServer(server -> {
					ServerLevel level = server.overworld();
					BlockPos spawn = level.getRespawnData().pos();
					BlockPos a = ground(level, spawn.getX() + way[0] * 20, spawn.getZ() + way[1] * 20);
					BlockPos b = ground(level, spawn.getX() + way[0] * distance, spawn.getZ() + way[1] * distance);
					if (a == null || b == null) return;
					level.setBlock(a, ModBlocks.STATION.defaultBlockState(), Block.UPDATE_ALL);
					level.setBlock(b, ModBlocks.STATION.defaultBlockState(), Block.UPDATE_ALL);
					level.setBlock(a.above(), Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
					Container chest = HopperBlockEntity.getContainerAt(level, a.above());
					fill(chest);
					ends[n] = new BlockPos[] {a, b};
					works[n] = RailBuilder.begin(player(server), level, a, b, -1, chest, com.akf.tradeexpansion.railway.RailClearing.Allowed.NONE);
				});
			}
			// all at once, which is harder on the ticks than what a player can start
			List<List<BlockPos>> lines = new ArrayList<>();
			for (int i = 0; i < ways.length; i++) lines.add(new ArrayList<>());
			long worst = 0;
			int waited = 0;
			boolean going = true;
			while (going && waited < 3000 + distance * 3) {
				context.waitTicks(5);
				waited += 5;
				going = world.getServer().computeOnServer(server -> {
					boolean any = false;
					for (int i = 0; i < works.length; i++) {
						if (works[i] == null) continue;
						if (distance > DISTANCE && HopperBlockEntity.getContainerAt(server.overworld(), ends[i][0].above()) instanceof Container chest) fill(chest); // one chest is not enough
						any |= RailWorks.get(server).works().contains(works[i]) && works[i].state() == RailWorks.State.WORKING;
						BlockPos at = works[i].at();
						if (lines.get(i).isEmpty() || !lines.get(i).getLast().equals(at)) lines.get(i).add(at);
					}
					return any;
				});
				for (long t : world.getServer().computeOnServer(server -> server.getTickTimesNanos().clone())) worst = Math.max(worst, t);
			}
			AutotestReport.LOGGER.info("PICTURES railways: {} ticks, slowest tick {} ms", waited, worst / 1_000_000);
			boolean wasted = false;
			for (int i = 0; i < works.length; i++) {
				RailWorks.Work work = works[i];
				if (work == null) {
					AutotestReport.LOGGER.info("PICTURES railway {}: no ground", i);
					continue;
				}
				boolean finished = world.getServer().computeOnServer(server -> !RailWorks.get(server).works().contains(work));
				if (finished) done++;
				wasted |= !finished && work.laid > 0;
				int straight = Math.abs(ends[i][0].getX() - ends[i][1].getX()) + Math.abs(ends[i][0].getZ() - ends[i][1].getZ());
				AutotestReport.LOGGER.info("PICTURES railway {}: {} {} -> {}, state {} at {}, {} rails for {} blocks", i, finished ? "DONE" : "NOT DONE",
						ends[i][0].toShortString(), ends[i][1].toShortString(), work.state(), work.place().toShortString(), work.laid, straight);
				Vec3 target = Vec3.atCenterOf(finished ? lines.get(i).get(lines.get(i).size() * 2 / 3) : work.place());
				PostScreenshots.view(context, world, target.add(16, 22, 16), target);
				screenshot(context, result, picture + i);
			}
			check(!wasted, "a railway stopped after rails were laid (see the log)");
		} finally {
			TradeExpansionConfig.get().route.railBuildSpeed = before;
			world.close();
		}
		check(done >= enough, "only " + done + " of the railways were finished (see the log)");
	}
}
