package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.board.BoardService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketOrigin;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.network.BoardRequestC2S;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.QuestAcceptC2S;
import com.akf.tradeexpansion.network.QuestDeliverC2S;
import com.akf.tradeexpansion.quest.QuestService;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** Server cases of chapter 63 (adventures, design AB). */
final class ServerAdventureCases {
	private static final Identifier PYRAMID = Identifier.withDefaultNamespace("desert_pyramid");
	private static final Identifier OUTPOST = Identifier.withDefaultNamespace("pillager_outpost");

	private ServerAdventureCases() {
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("adventure_discovery", List.of("63-6", "63-7"),
				"市場の無い村の屋台（生成された屋台と同じ natural）を初めて開くと市場ができ、開いた人が発見者・名付け親になって、ほかの市場までの距離どおりの発見の報酬が財布に入り、"
						+ "評判が上がって金色のチャットと進捗「新しい村」が出て、掲示板の冒険のニュースに発見の行が出ること。2回目に開いても報酬は出ないこと（本物の村の屋台・名札・見た目は見ていない）",
				ctx -> {
					BlockPos stall = ctx.center();
					ctx.village(stall, 3, 3);
					ctx.later(ServerCases.SETTLE, c -> {
						ServerPlayer player = c.player(stall.south(2));
						Market other = c.registry().nearestWithin(c.level().dimension(), stall, Double.MAX_VALUE);
						double nearest = other == null ? Double.POSITIVE_INFINITY : other.horizontalDistanceTo(stall);
						c.level().setBlockAndUpdate(stall, ModBlocks.MARKET_STALL.defaultBlockState()); // natural, no market yet
						ServerAdvancementCases.notYet(c, player, "village_found");
						long before = c.balance(player);
						c.openStall(player, stall);
						Market market = c.marketAt(stall);
						that(market != null && market.origin() == MarketOrigin.NATURAL, "no natural market was founded: %s", market);
						that(market.discovery() != null && market.discovery().player().equals(player.getUUID()), "the finder is %s", market.discovery());
						that(player.getUUID().equals(market.namer()), "the finder is not the namer: %s", market.namer());
						TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
						long reward = AdventureMath.discoveryReward(config.discoveryReward, config.discoveryPerThousandBlocks, nearest, config.discoveryMaxReward);
						that(reward > 0, "the finder's reward is 0");
						equal(reward, c.balance(player) - before, "money for finding the village");
						that(Reputation.points(market, player.getUUID(), c.now()) >= config.discoveryReputation - 1e-6, "the reputation did not rise");
						that(c.gotMessage(player, "message.ak_trade_expansion.adventure.discovery"), "no discovery message: %s", c.messages(player));
						ServerAdvancementCases.done(c, player, "village_found", "after finding a village");
						that(market.feats().stream().anyMatch(f -> f.kind() == Feat.Kind.DISCOVERY), "no discovery feat: %s", market.feats());
						BoardS2C board = board(c, player, market);
						that(board.feats().stream().anyMatch(f -> f.kind() == Feat.Kind.DISCOVERY.ordinal() && f.marketId() == market.id()
								&& f.player().equals(player.getPlainTextName())), "no discovery news on the board: %s", board.feats());
						player.closeContainer();
						long after = c.balance(player);
						c.openStall(player, stall);
						equal(after, c.balance(player), "money when opening the stall again");
					});
				}));
		cases.add(partial("adventure_explore", List.of("63-2", "63-3", "63-7"),
				"探検の依頼（市場に直接入れたもの）を受けると探検の地図が1枚もらえ、もう一度受けても増えず、果たす前の報告は NOT_DONE_YET で断られ、"
						+ "果たした（構造物に入った扱いにした）後に報告すると報酬が財布に入って依頼が消え、進捗「地図の先へ」と掲示板の探検のニュースが出ること（本物の構造物に入る所・地図の見た目は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.openStall(player, stall);
					long now = c.now();
					Request request = Request.adventure(market.takeRequestId(), PYRAMID, 1, 200, now + 5 * PriceModel.TICKS_PER_DAY, 1,
							new Request.Adventure(Request.Adventure.Kind.EXPLORE, stall.east(400)));
					market.requests().add(0, request);
					QuestService.accept(player, new QuestAcceptC2S(market.id(), request.id(), false));
					equal(1, c.count(player, Items.FILLED_MAP), "maps after accepting");
					ItemStack map = findMap(player);
					that(map.get(DataComponents.ITEM_NAME) != null && map.get(DataComponents.ITEM_NAME).getContents() instanceof TranslatableContents t
							&& t.getKey().equals("item.ak_trade_expansion.explore_map"), "the map is named %s", map.get(DataComponents.ITEM_NAME));
					QuestService.accept(player, new QuestAcceptC2S(market.id(), request.id(), false));
					equal(1, c.count(player, Items.FILLED_MAP), "maps after accepting twice");
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.NOT_DONE_YET, "reporting before exploring gave %s",
							ServerChapterCases.questResult(c, player));
					that(market.requests().stream().anyMatch(r -> r.id() == request.id()), "the request is gone after a refused report");
					markDone(market, request.id(), player);
					ServerAdvancementCases.notYet(c, player, "explored");
					long before = c.balance(player);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "the report gave %s", ServerChapterCases.questResult(c, player));
					that(c.balance(player) - before >= 200, "the reward was %d", c.balance(player) - before);
					that(market.requests().stream().noneMatch(r -> r.id() == request.id()), "the request is still listed after the report");
					ServerAdvancementCases.done(c, player, "explored", "after reporting an exploration");
					BoardS2C board = board(c, player, market);
					that(board.feats().stream().anyMatch(f -> f.kind() == Feat.Kind.EXPLORE.ordinal()), "no exploration news on the board: %s", board.feats());
				})));
		cases.add(partial("adventure_bounty", List.of("63-4"),
				"討伐の懸賞（市場に直接入れたもの）を受けた人が目的地の近くでピリジャーを倒すと数が増え、遠くで倒した分は数えず、決まった数で果たした知らせが出て、"
						+ "報告すると報酬と進捗「賞金稼ぎ」が出ること。受けていない人が倒しても数えないこと（本物の前哨基地は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.openStall(player, stall);
					long now = c.now();
					BlockPos target = stall.east(6);
					Request request = Request.adventure(market.takeRequestId(), OUTPOST, 2, 300, now + 5 * PriceModel.TICKS_PER_DAY, 2,
							new Request.Adventure(Request.Adventure.Kind.BOUNTY, target));
					market.requests().add(0, request);
					ServerPlayer stranger = c.player(stall.north(2));
					kill(c, stranger, target);
					equal(0, adventure(market, request.id()).killsOf(stranger.getUUID()), "kills of a player who did not accept");
					QuestService.accept(player, new QuestAcceptC2S(market.id(), request.id(), false));
					kill(c, player, target.east((int) TradeExpansionConfig.get().adventure.bountyRadius + 20)); // too far
					equal(0, adventure(market, request.id()).killsOf(player.getUUID()), "kills far from the target");
					kill(c, player, target);
					equal(1, adventure(market, request.id()).killsOf(player.getUUID()), "kills after the first raider");
					that(!AdventureService.done(find(market, request.id()), player.getUUID()), "done after one of two raiders");
					c.forget(player);
					kill(c, player, target);
					that(AdventureService.done(find(market, request.id()), player.getUUID()), "not done after two raiders");
					that(c.gotMessage(player, "message.ak_trade_expansion.adventure.bounty_done"), "no bounty done message: %s", c.messages(player));
					long before = c.balance(player);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "the report gave %s", ServerChapterCases.questResult(c, player));
					that(c.balance(player) - before >= 300, "the reward was %d", c.balance(player) - before);
					ServerAdvancementCases.done(c, player, "bounty_done", "after reporting a bounty");
				})));
		cases.add(partial("adventure_raid", List.of("63-5"),
				"襲撃に勝った時の処理（RaidMixin が呼ぶもの）を市場の近くで呼ぶと、設定どおりのお礼が財布に入り、評判と発展度が上がって、チャットと進捗「村の守り手」と掲示板のニュースが出ること。"
						+ "市場から遠い襲撃では何も出ないこと（本物の襲撃は起こしていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
					long now = c.now();
					double reputation = Reputation.points(market, player.getUUID(), now);
					double development = market.development();
					long before = c.balance(player);
					AdventureService.onRaidWon(player, stall.east(1000)); // far from every market of the case
					equal(before, c.balance(player), "money for a raid far away");
					AdventureService.onRaidWon(player, stall.east(20));
					equal(config.raidReward, c.balance(player) - before, "money for defending the village");
					that(Reputation.points(market, player.getUUID(), c.now()) > reputation, "the reputation did not rise");
					that(market.development() > development, "the development did not rise");
					that(c.gotMessage(player, "message.ak_trade_expansion.adventure.raid"), "no raid message: %s", c.messages(player));
					ServerAdvancementCases.done(c, player, "raid_defended", "after defending a village");
					c.openStall(player, stall);
					BoardS2C board = board(c, player, market);
					that(board.feats().stream().anyMatch(f -> f.kind() == Feat.Kind.RAID.ordinal()), "no raid news on the board: %s", board.feats());
				})));
		return cases;
	}

	private static BoardS2C board(ServerCtx c, ServerPlayer player, Market market) {
		c.forget(player);
		BoardService.handle(player, new BoardRequestC2S(market.id()));
		List<BoardS2C> boards = c.payloads(player, BoardS2C.class);
		that(!boards.isEmpty(), "no board was sent");
		return boards.getLast();
	}

	private static ItemStack findMap(ServerPlayer player) {
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(Items.FILLED_MAP)) return stack;
		}
		throw new AutotestCheck.Failed("no map in the inventory");
	}

	private static Request find(Market market, int id) {
		return market.requests().stream().filter(r -> r.id() == id).findFirst()
				.orElseThrow(() -> new AutotestCheck.Failed("request " + id + " is gone: " + market.requests()));
	}

	private static Request.Adventure adventure(Market market, int id) {
		return find(market, id).adventure().orElseThrow();
	}

	/** As if {@code player} entered the structure of the exploration request {@code id}. */
	private static void markDone(Market market, int id, ServerPlayer player) {
		List<Request> requests = market.requests();
		for (int i = 0; i < requests.size(); i++) {
			Request r = requests.get(i);
			if (r.id() == id) requests.set(i, r.withAdventure(r.adventure().orElseThrow().markDone(player.getUUID())));
		}
	}

	/** {@code player} kills a pillager at {@code pos}. */
	private static void kill(ServerCtx c, ServerPlayer player, BlockPos pos) {
		c.floor(pos);
		Pillager pillager = EntityTypes.PILLAGER.spawn(c.level(), pos, EntitySpawnReason.COMMAND);
		that(pillager != null, "no pillager");
		pillager.hurtServer(c.level(), player.damageSources().playerAttack(player), 1000);
		that(!pillager.isAlive(), "the pillager survived");
	}
}
