package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.adventure.AdventureNames;
import com.akf.tradeexpansion.adventure.AdventureRelics;
import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.adventure.CollectorRequests;
import com.akf.tradeexpansion.adventure.MapShop;
import com.akf.tradeexpansion.adventure.TargetData;
import com.akf.tradeexpansion.adventure.SurveyData;
import com.akf.tradeexpansion.adventure.SurveyShop;
import com.akf.tradeexpansion.adventure.AntiqueShop;
import com.akf.tradeexpansion.network.AntiqueAppraisalS2C;
import com.akf.tradeexpansion.network.AntiqueSellC2S;
import com.akf.tradeexpansion.network.MapAppraisalS2C;
import com.akf.tradeexpansion.network.MapSellC2S;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import com.akf.tradeexpansion.network.MapBuyC2S;
import com.akf.tradeexpansion.registry.ModItems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.adventure.ReliefService;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.network.QuestResultS2C;
import net.minecraft.world.entity.npc.villager.Villager;
import com.akf.tradeexpansion.board.BoardService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.GoodsCatalog;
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
import static com.akf.tradeexpansion.test.server.ServerCase.full;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** Server cases of chapter 63 (adventures, design AB). */
final class ServerAdventureCases {
	private static final Identifier PYRAMID = Identifier.withDefaultNamespace("desert_pyramid");
	private static final Identifier ANCIENT_COIN = Identifier.parse("ak_trade_expansion:ancient_coin");
	private static final Identifier OUTPOST = Identifier.withDefaultNamespace("pillager_outpost");

	private ServerAdventureCases() {
	}

	private static Identifier good(String name) {
		return Identifier.parse("ak_trade_expansion:" + name);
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
		cases.add(partial("adventure_explore_bonus", List.of("63-30"),
				"おまけの品の付いた探検の依頼（市場に直接入れた「砂丘の鍛冶型 ×1、+150c」）を、ふつうに報告すると品を取らずに報酬だけ、"
						+ "品も納めて報告する時は、品が無ければ INSUFFICIENT_ITEMS で何も取られず、持っていれば品が減って報酬におまけが上乗せされること。保存し直してもおまけが残ること（依頼が生まれる所・画面のボタンは見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.openStall(player, stall);
					long now = c.now();
					Identifier dune = Identifier.withDefaultNamespace("dune_armor_trim_smithing_template");
					var bonus = java.util.Optional.of(new Request.Adventure.Bonus(dune, 1, 150));
					Request plain = Request.adventure(market.takeRequestId(), PYRAMID, 1, 200, now + 5 * PriceModel.TICKS_PER_DAY, 1,
							Request.Adventure.explore(stall.east(400), bonus));
					Request withItems = Request.adventure(market.takeRequestId(), PYRAMID, 1, 200, now + 5 * PriceModel.TICKS_PER_DAY, 1,
							Request.Adventure.explore(stall.east(500), bonus));
					var encoded = Request.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, plain).getOrThrow();
					Request decoded = Request.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, encoded).getOrThrow();
					that(decoded.adventure().flatMap(Request.Adventure::bonus).equals(bonus), "the extra after saving: %s", decoded.adventure());
					market.requests().add(0, plain);
					market.requests().add(0, withItems);
					c.emptyInventory(player);
					ServerCases.giveItems(player, BuiltInRegistries.ITEM.getValue(dune), 1);
					for (Request r : List.of(plain, withItems)) {
						QuestService.accept(player, new QuestAcceptC2S(market.id(), r.id(), false));
						markDone(market, r.id(), player);
					}
					long before = c.balance(player);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), plain.id(), false, false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "the plain report gave %s", ServerChapterCases.questResult(c, player));
					long plainReward = c.balance(player) - before;
					that(plainReward >= 200 && plainReward < 350, "the plain report paid %d", plainReward);
					equal(1, c.count(player, BuiltInRegistries.ITEM.getValue(dune)), "templates after the plain report");
					c.emptyInventory(player);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), withItems.id(), false, true));
					that(ServerChapterCases.questResult(c, player) == TradeResult.INSUFFICIENT_ITEMS, "reporting with no template gave %s", ServerChapterCases.questResult(c, player));
					that(market.requests().stream().anyMatch(r -> r.id() == withItems.id()), "the request is gone after a refused report");
					// v1.63: a template not found at that ruin does not count
					ServerCases.giveItems(player, BuiltInRegistries.ITEM.getValue(dune), 1);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), withItems.id(), false, true));
					that(ServerChapterCases.questResult(c, player) == TradeResult.INSUFFICIENT_ITEMS, "reporting with a template from elsewhere gave %s",
							ServerChapterCases.questResult(c, player));
					c.emptyInventory(player);
					player.getInventory().add(found(dune, PYRAMID, player, stall.east(520)));
					before = c.balance(player);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), withItems.id(), false, true));
					that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "the report with the template gave %s", ServerChapterCases.questResult(c, player));
					equal(0, c.count(player, BuiltInRegistries.ITEM.getValue(dune)), "templates after the report with them");
					that(c.balance(player) - before >= plainReward + 150, "the report with the template paid %d (plain %d)", c.balance(player) - before, plainReward);
				})));
		cases.add(partial("map_shop", List.of("63-32", "63-72"),
				"地図屋（市場に直接入れた品「砂漠のピラミッド 120c」）が、画面のスナップショットの地図の一覧に方角・距離・値段つきで出て、違う値段で買うと PRICE_CHANGED で何も取られず、"
						+ "お金が足りないと INSUFFICIENT_FUNDS、正しい値段で買うと代金が財布から減って「遺跡の地図（砂漠のピラミッド）」が1枚もらえ、品が一覧から消えて、もう一度買うと NOT_AVAILABLE になること。買った地図の場所が「前に出した場所」に1度だけ残り、保存し直しても残ること"
						+ "（品が構造物を探して毎日そろう所・地図の見た目・画面のボタンは見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.openStall(player, stall);
					long now = c.now();
					BlockPos target = stall.east(400).north(300);
					MapShop.setOffers(market, now, List.of(new MapShop.Offer(PYRAMID, target, 120)));
					var maps = com.akf.tradeexpansion.network.MarketSnapshotS2C.of(market, player, now).maps();
					that(maps.size() == 1 && maps.getFirst().structure().equals(PYRAMID) && maps.getFirst().price() == 120
							&& maps.getFirst().dx() == target.getX() - market.center().getX() && maps.getFirst().dz() == target.getZ() - market.center().getZ(),
							"the snapshot's maps are %s", maps);
					c.emptyInventory(player);
					c.forget(player);
					MapShop.buy(player, new MapBuyC2S(market.id(), PYRAMID, 120, false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.INSUFFICIENT_FUNDS, "buying with no money gave %s", ServerChapterCases.questResult(c, player));
					c.giveMoney(player, 500);
					long before = c.balance(player);
					c.forget(player);
					MapShop.buy(player, new MapBuyC2S(market.id(), PYRAMID, 100, false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.PRICE_CHANGED, "buying for a wrong price gave %s", ServerChapterCases.questResult(c, player));
					equal(before, c.balance(player), "money after a refused purchase");
					equal(0, c.count(player, Items.FILLED_MAP), "maps after a refused purchase");
					c.forget(player);
					MapShop.buy(player, new MapBuyC2S(market.id(), PYRAMID, 120, false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "buying the map gave %s", ServerChapterCases.questResult(c, player));
					equal(before - 120, c.balance(player), "money after buying the map");
					equal(1, c.count(player, Items.FILLED_MAP), "maps after buying");
					ItemStack map = findMap(player);
					that(map.get(DataComponents.ITEM_NAME) != null && map.get(DataComponents.ITEM_NAME).getContents() instanceof TranslatableContents t
							&& t.getKey().equals("item.ak_trade_expansion.ruin_map"), "the map is named %s", map.get(DataComponents.ITEM_NAME));
					that(MapShop.offers(market, now).isEmpty(), "the bought map is still offered: %s", MapShop.offers(market, now));
					var dimension = market.dimension().identifier();
					TargetData targets = TargetData.get(c.level().getServer());
					targets.add(dimension, PYRAMID, target, now); // the same place again: kept once
					var saved = TargetData.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, targets).getOrThrow();
					var history = TargetData.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, saved).getOrThrow().history(dimension, PYRAMID);
					equal(1, history.stream().filter(p -> p.x() == target.getX() && p.z() == target.getZ() && p.time() == now).count(), "notes of the bought map's place");
					c.forget(player);
					MapShop.buy(player, new MapBuyC2S(market.id(), PYRAMID, 120, false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.NOT_AVAILABLE, "buying a sold map gave %s", ServerChapterCases.questResult(c, player));
					equal(1, c.count(player, Items.FILLED_MAP), "maps after buying a sold map");
				})));
		cases.add(partial("survey_maps", List.of("63-49", "63-50", "63-51"),
				"製図家のいない市場はスナップショットに地図の買い取りが無く、売ると NOT_AVAILABLE。製図家がいると買い取りが出て、全部埋めた縮尺0の地図（64チャンク）と半分埋めた隣の地図（32チャンク）は"
						+ "見積もりが2枚・96チャンク・48c、目印の付いた地図（探検家の地図）は数えないこと。違う値段で売ると PRICE_CHANGED で何も取られず、正しい値段で売ると2枚が1枚ずつ減って48c入り、"
						+ "同じ地図の写しはもう値が付かず（見積もり0枚、売ると NOT_AVAILABLE）、売った土地は保存し直しても残ること（本当に歩いて地図を埋める所・画面は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.adventure.surveyMaps = true;
						cfg.adventure.surveyPricePerChunk = 0.5;
						cfg.adventure.surveyMaxPerMap = 1000;
						cfg.adventure.surveyDistancePerThousand = 0; // the distance: case survey_far
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = player.level().getServer();
						SurveyData.get(server).clear();
						market.setVillageWork(java.util.Map.of(), java.util.Map.of());
						c.openStall(player, stall);
						long now = c.now();
						that(MarketSnapshotS2C.of(market, player, now).survey().isEmpty(), "a market without a cartographer buys maps");
						c.forget(player);
						SurveyShop.handle(player, new MapSellC2S(market.id(), true, 0, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.NOT_AVAILABLE, "selling without a cartographer gave %s",
								ServerChapterCases.questResult(c, player));
						market.setVillageWork(java.util.Map.of("cartographer", 1), java.util.Map.of());
						var survey = MarketSnapshotS2C.of(market, player, now).survey();
						that(survey.isPresent() && survey.get().perChunk() == 0.5 && survey.get().maxPerMap() == 1000, "the snapshot's survey is %s", survey);
						c.emptyInventory(player);
						ServerLevel level = player.level();
						// A walked map (all 128 x 128 blocks), two copies of it, the half-walked map next to it and an explorer map.
						ItemStack full = MapItem.create(level, stall.getX(), stall.getZ(), (byte) 0, false, false);
						java.util.Arrays.fill(MapItem.getSavedData(full, level).colors, (byte) 5);
						full.setCount(2);
						ItemStack half = MapItem.create(level, stall.getX() + 128, stall.getZ(), (byte) 0, false, false);
						byte[] colors = MapItem.getSavedData(half, level).colors;
						for (int z = 0; z < 128; z++) for (int x = 0; x < 64; x++) colors[x + z * 128] = 5;
						ItemStack explorer = MapItem.create(level, stall.getX(), stall.getZ(), (byte) 0, false, false);
						java.util.Arrays.fill(MapItem.getSavedData(explorer, level).colors, (byte) 5);
						MapItemSavedData.addTargetDecoration(explorer, stall.east(30), "+", MapDecorationTypes.TARGET_X);
						player.getInventory().setItem(9, full);
						player.getInventory().setItem(10, half);
						player.getInventory().setItem(11, explorer);
						c.forget(player);
						SurveyShop.handle(player, new MapSellC2S(market.id(), false, 0, false));
						MapAppraisalS2C a = appraisal(c, player);
						that(a.maps() == 2 && a.chunks() == 96 && a.price() == 48, "the appraisal is %s", a);
						long before = c.balance(player);
						c.forget(player);
						SurveyShop.handle(player, new MapSellC2S(market.id(), true, 40, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.PRICE_CHANGED, "selling for a wrong price gave %s",
								ServerChapterCases.questResult(c, player));
						equal(4, c.count(player, Items.FILLED_MAP), "maps after a refused sale");
						equal(before, c.balance(player), "money after a refused sale");
						c.forget(player);
						SurveyShop.handle(player, new MapSellC2S(market.id(), true, 48, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "selling the maps gave %s", ServerChapterCases.questResult(c, player));
						equal(before + 48, c.balance(player), "money after selling the maps");
						equal(2, c.count(player, Items.FILLED_MAP), "maps after selling (the copy and the explorer map stay)");
						that(appraisal(c, player).maps() == 0, "the appraisal after the sale is %s", appraisal(c, player));
						c.forget(player);
						SurveyShop.handle(player, new MapSellC2S(market.id(), true, 0, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.NOT_AVAILABLE, "selling the copy gave %s", ServerChapterCases.questResult(c, player));
						// The sold land is saved.
						String dimension = level.dimension().identifier().toString();
						var saved = SurveyData.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, SurveyData.get(server)).getOrThrow();
						SurveyData loaded = SurveyData.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow();
						equal(96, loaded.sold(dimension).size(), "chunks after saving and loading");
						SurveyData.get(server).clear();
					});
				}));
		cases.add(partial("survey_far", List.of("63-62", "63-63", "63-64"),
				"既定の設定で、市場から5,000ブロックの全部埋めた地図（64チャンク）は2倍の64c、ネザーの地図（市場の座標の8分の1から3,000ブロック）は6倍の192c、エンドの地図（0, 0 から3,000ブロック）は3倍の96cになり、"
						+ "売ると掲示板に次元ごとの測量のニュース（64チャンク）が出て、同じ日に同じ人が売った32チャンクは96チャンクに足され、64チャンクに届かない売却だけではニュースにならないこと。"
						+ "商人の手帳の地図に、今いる次元の売られた土地の数と近くの区画が届き、遠くの区画は届かず、買い取りを切ると届かないこと（画面は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						var d = new com.akf.tradeexpansion.config.TradeExpansionConfig.Adventure();
						cfg.adventure.surveyMaps = true;
						cfg.adventure.surveyPricePerChunk = 0.5;
						cfg.adventure.surveyMaxPerMap = 1000;
						cfg.adventure.surveyDistancePerThousand = d.surveyDistancePerThousand;
						cfg.adventure.surveyDistanceMax = d.surveyDistanceMax;
						cfg.adventure.surveyNetherMultiplier = d.surveyNetherMultiplier;
						cfg.adventure.surveyEndMultiplier = d.surveyEndMultiplier;
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = player.level().getServer();
						SurveyData.get(server).clear();
						market.feats().clear();
						market.setVillageWork(java.util.Map.of("cartographer", 1), java.util.Map.of());
						c.openStall(player, stall);
						c.emptyInventory(player);
						ServerLevel level = player.level();
						ServerLevel nether = server.getLevel(net.minecraft.world.level.Level.NETHER), end = server.getLevel(net.minecraft.world.level.Level.END);
						that(nether != null && end != null, "the test server has no Nether or End");
						var inventory = player.getInventory();
						inventory.setItem(9, walked(level, market.center().getX() + 5000, market.center().getZ(), 128));
						that(SurveyShop.appraise(SurveyShop.plan(player, market)).price() == 64, "the far map is worth %s", SurveyShop.appraise(SurveyShop.plan(player, market)));
						inventory.setItem(10, walked(nether, market.center().getX() / 8 + 3000, market.center().getZ() / 8, 128));
						inventory.setItem(11, walked(end, 0, 3000, 128));
						List<SurveyShop.Sale> sales = SurveyShop.plan(player, market);
						that(sales.size() == 3 && sales.get(1).price() == 192 && sales.get(2).price() == 96, "the maps of the Nether and the End are worth %s", sales);
						c.forget(player);
						SurveyShop.handle(player, new MapSellC2S(market.id(), false, 0, false));
						MapAppraisalS2C a = appraisal(c, player);
						that(a.price() == 352 && a.chunks() == 192 && Math.abs(a.multiplier() - 11 / 3.0) < 1e-6, "the appraisal is %s", a);
						c.forget(player);
						SurveyShop.handle(player, new MapSellC2S(market.id(), true, 352, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "selling the maps gave %s", ServerChapterCases.questResult(c, player));
						var news = market.feats().stream().filter(f -> f.kind() == Feat.Kind.SURVEY).toList();
						that(news.size() == 3 && news.stream().allMatch(f -> f.amount() == 64), "the news of the sale are %s", news);
						// 32 more chunks around the stall on the same day: added to the news of the Overworld.
						inventory.setItem(9, walked(level, stall.getX(), stall.getZ(), 64));
						SurveyShop.handle(player, new MapSellC2S(market.id(), true, SurveyShop.appraise(SurveyShop.plan(player, market)).price(), false));
						String overworld = level.dimension().identifier().toString();
						news = market.feats().stream().filter(f -> f.kind() == Feat.Kind.SURVEY && f.structure().get().toString().equals(overworld)).toList();
						that(news.size() == 1 && news.getFirst().amount() == 96, "the news of the Overworld after the second sale are %s", news);
						BoardS2C board = board(c, player, market);
						equal(3L, board.feats().stream().filter(f -> f.kind() == Feat.Kind.SURVEY.ordinal() && f.marketId() == market.id()).count(), "survey news on the board");
						// The notebook's map: the land of this dimension, the regions near the player only.
						c.forget(player);
						com.akf.tradeexpansion.notebook.LedgerService.send(player, false);
						var map = c.payloads(player, com.akf.tradeexpansion.network.NotebookS2C.class).getLast().survey();
						that(map.enabled() && map.total() == 96 && map.dimension().toString().equals(overworld), "the notebook's map is %s", map);
						that(!map.regions().isEmpty() && map.regions().stream().allMatch(r -> Math.abs(r.x() - (player.getBlockX() >> 9)) <= 1), "the regions sent are %s", map.regions());
						int bits = map.regions().stream().flatMapToLong(r -> java.util.Arrays.stream(r.bits())).mapToInt(Long::bitCount).sum();
						equal(32, bits, "chunks on the notebook's map near the player");
						// A small sale alone is no news.
						market.feats().clear();
						inventory.setItem(9, walked(level, stall.getX(), stall.getZ() + 256, 64));
						c.forget(player);
						SurveyShop.handle(player, new MapSellC2S(market.id(), true, SurveyShop.appraise(SurveyShop.plan(player, market)).price(), false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "selling the small map gave %s", ServerChapterCases.questResult(c, player));
						that(market.feats().isEmpty(), "a small sale is news: %s", market.feats());
						ctx.config(cfg -> cfg.adventure.surveyMaps = false);
						c.forget(player);
						com.akf.tradeexpansion.notebook.LedgerService.send(player, false);
						map = c.payloads(player, com.akf.tradeexpansion.network.NotebookS2C.class).getLast().survey();
						that(!map.enabled() && map.regions().isEmpty(), "the notebook's map with the purchase off is %s", map);
						SurveyData.get(server).clear();
						c.emptyInventory(player);
					});
				}));
		cases.add(partial("antique_appraisal", List.of("63-57", "63-58", "63-59", "53-5"),
				"ふつうの村はスナップショットに骨董品の鑑定が無く、売ると NOT_AVAILABLE。学びの村（司書の仕事 6）では鑑定が出て、砂の王の杯2・護符1・石板1と海の民の首飾り1の見積もりが5個・そろい1組・2,662c（そろいは1.5倍）になり、"
						+ "ホットバーの仮面は数えないこと。違う値段で売ると PRICE_CHANGED で何も取られず、正しい値段で売ると5個が減ってお金が入り、残り1個までしか買わず、6個で終わって（売ると NOT_AVAILABLE）、次の日にまた買い、"
						+ "売った数は保存し直しても残ること。別の次元で出土した品は1.5倍になること。売った品だけが図鑑に載り、チャットに出ること（本当の遺跡で拾う所・博物館のある村・画面は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.adventure.antiqueAppraisal = true;
						cfg.adventure.antiquePriceMultiplier = 1.5;
						cfg.adventure.antiqueSetMultiplier = 1.5;
						cfg.adventure.antiquesPerDay = 6;
						cfg.adventure.provenance = true;
						cfg.adventure.provenanceMax = 1.5;
						cfg.villager.production = true;
					});
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						market.setVillageWork(java.util.Map.of(), java.util.Map.of());
						c.openStall(player, stall);
						long now = c.now();
						that(MarketSnapshotS2C.of(market, player, now).antiques().isEmpty(), "a plain village has an appraiser");
						c.forget(player);
						AntiqueShop.handle(player, new AntiqueSellC2S(market.id(), true, 0, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.NOT_AVAILABLE, "selling without an appraiser gave %s",
								ServerChapterCases.questResult(c, player));
						market.setVillageWork(java.util.Map.of("librarian", 6), java.util.Map.of());
						var view = MarketSnapshotS2C.of(market, player, now).antiques();
						that(view.isPresent() && view.get().price() == 1.5 && view.get().set() == 1.5, "the snapshot's appraiser is %s", view);
						c.emptyInventory(player);
						var inventory = player.getInventory();
						inventory.setItem(0, new ItemStack(ModItems.ANTIQUE_MASK)); // hotbar: not sold
						inventory.setItem(9, new ItemStack(ModItems.ANTIQUE_GOBLET, 2));
						inventory.setItem(10, new ItemStack(ModItems.ANTIQUE_SCARAB));
						inventory.setItem(11, new ItemStack(ModItems.ANTIQUE_TABLET));
						inventory.setItem(12, new ItemStack(ModItems.ANTIQUE_NECKLACE));
						c.forget(player);
						AntiqueShop.handle(player, new AntiqueSellC2S(market.id(), false, 0, false));
						AntiqueAppraisalS2C a = antiques(c, player);
						that(a.items() == 5 && a.sets() == 1 && a.price() == 2662 && a.left() == 6, "the appraisal is %s", a);
						long before = c.balance(player);
						c.forget(player);
						AntiqueShop.handle(player, new AntiqueSellC2S(market.id(), true, 2000, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.PRICE_CHANGED, "selling for a wrong price gave %s",
								ServerChapterCases.questResult(c, player));
						equal(2, c.count(player, ModItems.ANTIQUE_GOBLET), "goblets after a refused sale");
						equal(before, c.balance(player), "money after a refused sale");
						c.forget(player);
						AntiqueShop.handle(player, new AntiqueSellC2S(market.id(), true, 2662, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "selling the antiques gave %s", ServerChapterCases.questResult(c, player));
						equal(before + 2662, c.balance(player), "money after selling the antiques");
						equal(0, c.count(player, ModItems.ANTIQUE_GOBLET) + c.count(player, ModItems.ANTIQUE_SCARAB) + c.count(player, ModItems.ANTIQUE_TABLET)
								+ c.count(player, ModItems.ANTIQUE_NECKLACE), "antiques after the sale");
						equal(1, c.count(player, ModItems.ANTIQUE_MASK), "the mask in the hotbar");
						// 53-5: what the appraiser bought is in the encyclopedia
						var seen = com.akf.tradeexpansion.notebook.Ledger.get(c.server()).book(player.getUUID()).seen();
						for (String sold : List.of("goblet", "scarab", "tablet", "necklace")) {
							that(seen.contains(com.akf.tradeexpansion.TradeExpansion.id("antique_" + sold)), "the %s sold is not in the encyclopedia: %s", sold, seen);
						}
						that(!seen.contains(com.akf.tradeexpansion.TradeExpansion.id("antique_mask")), "the mask kept is in the encyclopedia");
						that(c.gotMessage(player, "message.ak_trade_expansion.encyclopedia.recorded"), "no message about the encyclopedia");
						a = antiques(c, player);
						that(a.items() == 0 && a.left() == 1, "the appraisal after the sale is %s", a);
						// Only one more today; a find from the Nether brings 1.5 times.
						inventory.setItem(20, stamp(new ItemStack(ModItems.ANTIQUE_FIGURINE, 2), new com.akf.tradeexpansion.adventure.Provenance(
								Identifier.withDefaultNamespace("fortress"), 1, net.minecraft.world.level.Level.NETHER, 0, 0)));
						c.forget(player);
						AntiqueShop.handle(player, new AntiqueSellC2S(market.id(), true, 675, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "selling the last one gave %s", ServerChapterCases.questResult(c, player));
						equal(1, c.count(player, ModItems.ANTIQUE_FIGURINE), "figurines after the day's last sale");
						that(antiques(c, player).left() == 0, "the day is not full: %s", antiques(c, player));
						c.forget(player);
						AntiqueShop.handle(player, new AntiqueSellC2S(market.id(), true, 0, false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.NOT_AVAILABLE, "selling on a full day gave %s", ServerChapterCases.questResult(c, player));
						equal(6, AntiqueShop.left(market, now + 24_000), "antiques bought the next day");
						equal(675L, AntiqueShop.plan(player, market, now + 24_000).price(), "the figurine the next day");
						var saved = Market.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, market).getOrThrow();
						Market loaded = Market.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow();
						equal(0, AntiqueShop.left(loaded, now), "antiques still bought today after saving and loading");
						c.emptyInventory(player);
					});
				}));
		cases.add(partial("adventure_relic", List.of("63-17"),
				"遺跡の品の依頼（市場に直接入れた「試練の間から試練の鍵 ×3」）は、題が「～から～を持ち帰る」で絵が品、受ける前の報告は NOT_DONE_YET、受けると地図がもらえ、"
						+ "2個では INSUFFICIENT_ITEMS で何も取られず、3個そろえて報告すると品が3個減って報酬が入り、依頼が消えて掲示板に探検のニュースが出ること。"
						+ "表の品は構造物ごとに選ばれ（森の洋館はヴェックスの鍛冶型）、品の無い構造物（イグルー）は選ばれないこと（本当に依頼が生まれる所・遺跡で品を拾う所は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					Identifier vex = Identifier.withDefaultNamespace("vex_armor_trim_smithing_template");
					that(AdventureRelics.available(Identifier.withDefaultNamespace("mansion")).stream().anyMatch(r -> r.item().equals(vex)),
							"the mansion does not ask for the vex template: %s", AdventureRelics.available(Identifier.withDefaultNamespace("mansion")));
					that(AdventureRelics.available(Identifier.withDefaultNamespace("igloo")).isEmpty(), "the igloo has relics");
					c.openStall(player, stall);
					long now = c.now();
					Identifier key = Identifier.withDefaultNamespace("trial_key");
					Request request = Request.adventure(market.takeRequestId(), Identifier.withDefaultNamespace("trial_chambers"), 3, 300,
							now + 5 * PriceModel.TICKS_PER_DAY, 2, Request.Adventure.relic(stall.east(400), key));
					market.requests().add(0, request);
					that(AdventureNames.title(request).getContents() instanceof TranslatableContents t && t.getKey().equals("screen.ak_trade_expansion.quest.adventure.relic"),
							"the title is %s", AdventureNames.title(request));
					that(AdventureNames.icon(request.adventure().get()).equals(key), "the icon is %s", AdventureNames.icon(request.adventure().get()));
					c.emptyInventory(player);
					ServerCases.giveItems(player, Items.TRIAL_KEY, 3);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.NOT_DONE_YET, "reporting before accepting gave %s",
							ServerChapterCases.questResult(c, player));
					equal(3, c.count(player, Items.TRIAL_KEY), "keys after a refused report");
					QuestService.accept(player, new QuestAcceptC2S(market.id(), request.id(), false));
					equal(1, c.count(player, Items.FILLED_MAP), "maps after accepting");
					c.emptyInventory(player);
					ServerCases.giveItems(player, Items.TRIAL_KEY, 2);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.INSUFFICIENT_ITEMS, "reporting with 2 keys gave %s",
							ServerChapterCases.questResult(c, player));
					equal(2, c.count(player, Items.TRIAL_KEY), "keys after reporting with too few");
					ServerCases.giveItems(player, Items.TRIAL_KEY, 2);
					long before = c.balance(player);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "the report gave %s", ServerChapterCases.questResult(c, player));
					equal(1, c.count(player, Items.TRIAL_KEY), "keys left after the report");
					that(c.balance(player) - before >= 300, "the reward was %d", c.balance(player) - before);
					that(market.requests().stream().noneMatch(r -> r.id() == request.id()), "the request is still listed after the report");
					BoardS2C board = board(c, player, market);
					that(board.feats().stream().anyMatch(f -> f.kind() == Feat.Kind.EXPLORE.ordinal()), "no exploration news on the board: %s", board.feats());
				})));
		cases.add(partial("relic_found_there", List.of("63-54", "63-55"),
				"遺跡の品の依頼（森の洋館からヴェックスの鍛冶型 ×1、目的地は市場の東400）は、出土の記録の無い品・ほかの遺跡（砂漠のピラミッド）の記録の品・"
						+ "目的地から160ブロックより遠くで見つけた品・別の次元で見つけた品では INSUFFICIENT_ITEMS で何も取られず、目的地のそばで見つけた品なら報告でき、"
						+ "記録の付かない品（試練の鍵・古い金貨）は記録が無くても数え、設定 adventure.relicProvenance を切ると記録の無い品でも報告できること"
						+ "（本当に遺跡で拾う所・画面の数は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					ctx.config(cfg -> cfg.adventure.provenance = true);
					c.openStall(player, stall);
					long now = c.now();
					Identifier mansion = Identifier.withDefaultNamespace("mansion");
					Identifier vex = Identifier.withDefaultNamespace("vex_armor_trim_smithing_template");
					BlockPos target = stall.east(400);
					Request request = Request.adventure(market.takeRequestId(), mansion, 1, 600, now + 5 * PriceModel.TICKS_PER_DAY, 2,
							Request.Adventure.relic(target, vex)).accept(player.getUUID());
					market.requests().add(0, request);
					var level = player.level();
					List<ItemStack> wrong = List.of(new ItemStack(Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE), found(vex, PYRAMID, player, target.east(10)),
							found(vex, mansion, player, target.east(200)),
							stamp(new ItemStack(Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE), new com.akf.tradeexpansion.adventure.Provenance(mansion, 1,
									net.minecraft.world.level.Level.NETHER, target.getX(), target.getZ())));
					for (ItemStack stack : wrong) {
						c.emptyInventory(player);
						player.getInventory().add(stack.copy());
						c.forget(player);
						QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.INSUFFICIENT_ITEMS, "reporting with %s gave %s",
								stack.get(com.akf.tradeexpansion.registry.ModDataComponents.PROVENANCE), ServerChapterCases.questResult(c, player));
						equal(1, c.count(player, Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE), "templates after a refused report");
					}
					c.emptyInventory(player);
					player.getInventory().add(found(vex, mansion, player, target.offset(40, 0, -60)));
					long before = c.balance(player);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "reporting with a template found there gave %s",
							ServerChapterCases.questResult(c, player));
					equal(0, c.count(player, Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE), "templates after the report");
					that(c.balance(player) - before >= 600, "the reward was %d", c.balance(player) - before);
					// Items that never get a provenance count without one.
					that(com.akf.tradeexpansion.adventure.AdventureRelics.foundThere(new ItemStack(Items.TRIAL_KEY), request, level.dimension(), 160),
							"a trial key without a provenance does not count");
					that(com.akf.tradeexpansion.adventure.AdventureRelics.foundThere(new ItemStack(com.akf.tradeexpansion.registry.ModItems.ANCIENT_COIN),
							request, level.dimension(), 160), "an ancient coin without a provenance does not count");
					// With the setting off, a plain template counts.
					ctx.config(cfg -> cfg.adventure.relicProvenance = false);
					Request second = Request.adventure(market.takeRequestId(), mansion, 1, 600, now + 5 * PriceModel.TICKS_PER_DAY, 2,
							Request.Adventure.relic(target, vex)).accept(player.getUUID());
					market.requests().add(0, second);
					c.emptyInventory(player);
					ServerCases.giveItems(player, Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE, 1);
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), second.id(), false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "with relicProvenance off the report gave %s",
							ServerChapterCases.questResult(c, player));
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
		cases.add(partial("adventure_escort", List.of("63-40", "63-41", "63-42", "63-43", "63-73"),
				"護衛の依頼が 160〜800 ブロックの別の市場を行き先に作られ（範囲に市場が無ければ作られない）、受けると行商人が出て護衛の地図がもらえ、ほかの人は ESCORT_TAKEN で受けられないこと。"
						+ "行商人は 3 ブロックより離れると受けた人の方へ歩き、20 ブロックより離れると呼び寄せられ、道のりの 1/3 を過ぎると略奪者の襲撃が1回数えられ（2回目はまだ）、"
						+ "略奪者は行商人を狙うこと。行き先の 16 ブロック以内に着くと報酬が入って依頼が消え、行き先の掲示板に護衛のニュースが出て、行商人が印を外され値引きして"
						+ "しばらく残ること。行商人が倒れると依頼が消えて評判が下がり、失敗のチャットが届くこと。"
						+ "護衛の間はプレイヤーの攻撃が効かず、ほかのダメージは効き、透明の間は光って見え、依頼が無くなった行商人には攻撃が効くこと（本当に歩いて連れて行く所・略奪者との戦い・画面の表示は見ていない）",
				ctx -> {
					BlockPos mid = ctx.center().east(150);
					ctx.floor(mid);
					ctx.floor(mid.east(26));
					ServerChapterCases.markets(ctx, new int[] {0, 300}, (c, player, m) -> {
						Market a = m.get(0);
						Market b = m.get(1);
						long now = c.now();
						c.config(cfg -> cfg.adventure.escortMaxDistance = 100);
						that(com.akf.tradeexpansion.adventure.EscortService.create(c.level(), a, new java.util.Random(1), now) == null, "an escort with no market in reach");
						c.config(cfg -> cfg.adventure.escortMaxDistance = 800);
						Request request = com.akf.tradeexpansion.adventure.EscortService.create(c.level(), a, new java.util.Random(1), now);
						that(request != null && request.isEscort(), "no escort request: %s", request);
						equal(b.id(), request.adventure().get().escort().get().destination(), "destination of the escort");
						that(b.center().equals(request.adventure().get().target()), "target of the escort: %s", request.adventure().get().target());
						a.requests().add(0, request);
						BlockPos stall = a.stalls().iterator().next();
						c.openStall(player, stall);
						QuestService.accept(player, new QuestAcceptC2S(a.id(), request.id(), false));
						Request accepted = a.requests().stream().filter(r -> r.id() == request.id()).findFirst().orElseThrow();
						that(accepted.accepted().contains(player.getUUID()), "the escort was not accepted");
						var traderId = accepted.adventure().get().escort().get().trader();
						that(traderId.isPresent(), "no trader in the escort");
						var trader = (net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader) c.level().getEntity(traderId.get());
						that(trader != null && trader.entityTags().contains(com.akf.tradeexpansion.adventure.EscortService.TAG), "the trader is missing or untagged: %s", trader);
						ItemStack map = findMap(player);
						that(map.get(DataComponents.ITEM_NAME) != null && map.get(DataComponents.ITEM_NAME).getContents() instanceof TranslatableContents t
								&& t.getKey().equals("item.ak_trade_expansion.escort_map"), "the map is named %s", map.get(DataComponents.ITEM_NAME));
						ServerPlayer other = c.player(stall.south(2));
						c.openStall(other, stall);
						c.forget(other);
						QuestService.accept(other, new QuestAcceptC2S(a.id(), request.id(), false));
						that(ServerChapterCases.questResult(c, other) == TradeResult.ESCORT_TAKEN, "another player's accept gave %s", ServerChapterCases.questResult(c, other));
						player.closeContainer();
						other.closeContainer();

						// 63-41: following, being brought along, the ambushes
						trader.teleportTo(mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5);
						player.teleportTo(mid.getX() + 8.5, mid.getY(), mid.getZ() + 0.5);
						trader.setOnGround(true); // paths are made only on the ground (in play the trader stands on it)
						com.akf.tradeexpansion.adventure.EscortService.tick(c.level().getServer());
						that(trader.getNavigation().isInProgress(), "the trader does not walk after the player (%.1f blocks)", trader.distanceTo(player));
						Request onWay = a.requests().stream().filter(r -> r.id() == request.id()).findFirst().orElseThrow();
						equal(1, onWay.adventure().get().escort().get().ambushes(), "ambushes half way");
						com.akf.tradeexpansion.adventure.EscortService.tick(c.level().getServer());
						equal(1, a.requests().stream().filter(r -> r.id() == request.id()).findFirst().orElseThrow().adventure().get().escort().get().ambushes(),
								"ambushes half way after a second check");
						BlockPos far = mid.east(26);
						player.teleportTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5);
						player.setOnGround(true);
						com.akf.tradeexpansion.adventure.EscortService.tick(c.level().getServer());
						that(trader.distanceTo(player) < 3, "the trader was not brought to the player (%.1f blocks)", trader.distanceTo(player));
						int raiders = com.akf.tradeexpansion.adventure.EscortService.ambush(c.level(), trader, 3, 7L, 3, 6);
						equal(3, raiders, "raiders of an ambush");
						var spawned = c.level().getEntitiesOfClass(net.minecraft.world.entity.raid.Raider.class, trader.getBoundingBox().inflate(8));
						that(spawned.size() >= 3 && spawned.stream().allMatch(r -> r.getTarget() == trader), "the raiders do not go for the trader: %s", spawned);
						// v1.90: the log line of a raider of an ambush that died (by its tag)
						that(spawned.stream().allMatch(r -> r.entityTags().contains(com.akf.tradeexpansion.adventure.EscortService.AMBUSH_TAG)), "raiders without the ambush tag: %s", spawned);
						spawned.getFirst().kill(c.level());
						that(spawned.getFirst().isDeadOrDying(), "the raider did not die");
						spawned.forEach(net.minecraft.world.entity.Entity::discard);

						// 63-73 (v2.16): players cannot hurt the trader, anything else can; its outline shows while it is invisible
						float health = trader.getHealth();
						trader.hurtServer(c.level(), c.level().damageSources().playerAttack(player), 5);
						trader.hurtServer(c.level(), c.level().damageSources().playerAttack(other), 5);
						that(trader.getHealth() == health, "a player hurt the escorted trader (%.1f -> %.1f)", health, trader.getHealth());
						trader.hurtServer(c.level(), c.level().damageSources().generic(), 1);
						that(trader.getHealth() < health, "nothing hurts the escorted trader (%.1f)", trader.getHealth());
						that(!trader.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING), "a visible trader glows");
						trader.setInvisible(true);
						com.akf.tradeexpansion.adventure.EscortService.tick(c.level().getServer());
						that(trader.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING), "an invisible trader does not glow");
						trader.setInvisible(false);

						// 63-42: arriving
						long before = c.balance(player);
						BlockPos bs = b.center();
						player.teleportTo(bs.getX() + 3.5, bs.getY(), bs.getZ() + 0.5);
						trader.teleportTo(bs.getX() + 1.5, bs.getY(), bs.getZ() + 0.5);
						c.forget(player);
						com.akf.tradeexpansion.adventure.EscortService.tick(c.level().getServer());
						that(a.requests().stream().noneMatch(r -> r.id() == request.id()), "the escort is still listed after arriving");
						that(c.balance(player) - before >= request.reward(), "the reward was %d (expected %d)", c.balance(player) - before, request.reward());
						that(c.gotMessage(player, "message.ak_trade_expansion.escort.arrived"), "no arrival message: %s", c.messages(player));
						that(!trader.entityTags().contains(com.akf.tradeexpansion.adventure.EscortService.TAG), "the trader is still tagged");
						that(trader.getDespawnDelay() > 0 && trader.getDespawnDelay() <= PriceModel.TICKS_PER_DAY, "the trader stays %d ticks", trader.getDespawnDelay());
						that(trader.getOffers().stream().anyMatch(o -> o.getSpecialPriceDiff() < 0) || trader.getOffers().stream().allMatch(o -> o.getBaseCostA().getCount() <= 1),
								"the trader's offers are not cheaper: %s", trader.getOffers());
						that(b.feats().stream().anyMatch(f -> f.kind() == Feat.Kind.ESCORT && f.player().equals(player.getPlainTextName())), "no escort news at the destination: %s", b.feats());
						c.openStall(player, b.stalls().iterator().next());
						BoardS2C board = board(c, player, b);
						player.closeContainer();
						that(board.feats().stream().anyMatch(f -> f.kind() == Feat.Kind.ESCORT.ordinal() && f.marketId() == b.id()), "no escort news on the board: %s", board.feats());

						// 63-43: the trader dies
						Request second = com.akf.tradeexpansion.adventure.EscortService.create(c.level(), a, new java.util.Random(2), c.now());
						that(second != null, "no second escort request");
						a.requests().add(0, second);
						player.teleportTo(stall.getX() + 0.5, stall.getY(), stall.getZ() + 2.5);
						c.openStall(player, stall);
						QuestService.accept(player, new QuestAcceptC2S(a.id(), second.id(), false));
						player.closeContainer();
						var secondTrader = c.level().getEntity(a.requests().stream().filter(r -> r.id() == second.id()).findFirst().orElseThrow()
								.adventure().get().escort().get().trader().orElseThrow());
						double rep = Reputation.points(a, player.getUUID(), c.now());
						c.forget(player);
						((net.minecraft.world.entity.LivingEntity) secondTrader).hurtServer(c.level(), c.level().damageSources().generic(), 1000);
						that(a.requests().stream().noneMatch(r -> r.id() == second.id()), "the escort is still listed after the trader died");
						that(Reputation.points(a, player.getUUID(), c.now()) < rep, "no reputation lost (%s, before %s)", Reputation.points(a, player.getUUID(), c.now()), rep);
						that(c.gotMessage(player, "message.ak_trade_expansion.escort.failed"), "no failure message: %s", c.messages(player));

						// 63-73: once the request is gone the trader is an ordinary one again, even with the tag still on it
						trader.addTag(com.akf.tradeexpansion.adventure.EscortService.TAG);
						float left = trader.getHealth();
						trader.hurtServer(c.level(), c.level().damageSources().playerAttack(player), 5);
						that(trader.getHealth() < left, "a trader no longer under escort cannot be hurt (%.1f)", trader.getHealth());
						trader.discard();
					});
				}));
		cases.add(partial("caravan_ambush", List.of("63-44"),
				"輸送依頼の荷箱を持って運ぶと、道のりの半分を過ぎた所で略奪者の襲撃が1回数えられ（荷箱に残る）、同じ荷箱では2回目が無く、行き先の近くや出発してすぐは襲われないこと。略奪者の出る場所が無い所では数えず、場所のある所に来た時に襲うこと。"
						+ "設定 quest.transportAmbushes を 0 にすると襲われないこと。輸送依頼の報酬が襲撃の分（+25%）だけ増えること（本当に運ぶ所・略奪者との戦いは見ていない）",
				ctx -> {
					BlockPos mid = ctx.center().east(150);
					ctx.floor(mid);
					ServerChapterCases.markets(ctx, new int[] {0, 300}, (c, player, m) -> {
						Market a = m.get(0);
						Market b = m.get(1);
						Market from = a.center().getX() < b.center().getX() ? a : b;
						Market to = from == a ? b : a;
						ItemStack crate = new ItemStack(ModItems.CARGO_CRATE);
						Identifier goods = to.regularGoods().iterator().next();
						crate.set(com.akf.tradeexpansion.registry.ModDataComponents.CARGO, new com.akf.tradeexpansion.quest.Cargo(from.id(),
								com.akf.tradeexpansion.market.MarketNames.name(from), to.id(), com.akf.tradeexpansion.market.MarketNames.name(to), to.center(),
								to.dimension(), goods, com.akf.tradeexpansion.data.GoodsCatalog.get(goods).item(), 1, 100, 50, c.now() + PriceModel.TICKS_PER_DAY, 1, -1));
						c.emptyInventory(player);
						player.getInventory().setItem(9, crate);
						TradeExpansionConfig.Quest q = TradeExpansionConfig.get().quest;
						BlockPos start = from.center();
						player.teleportTo(start.getX() + 0.5, start.getY(), start.getZ() + 2.5);
						that(!com.akf.tradeexpansion.adventure.CaravanService.check(player, q), "an attack right after leaving");
						player.teleportTo(mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5);
						c.config(cfg -> cfg.quest.transportAmbushes = 0);
						com.akf.tradeexpansion.adventure.CaravanService.tick(c.server());
						equal(0, com.akf.tradeexpansion.quest.Cargo.of(player.getInventory().getItem(9)).ambushes(), "attacks with quest.transportAmbushes 0");
						c.config(cfg -> cfg.quest.transportAmbushes = 1);
						// v2.22: no ground within reach (high up): not counted, and tried again later
						player.teleportTo(mid.getX() + 0.5, mid.getY() + 40, mid.getZ() + 0.5);
						that(!com.akf.tradeexpansion.adventure.CaravanService.check(player, TradeExpansionConfig.get().quest), "an attack without raiders was counted");
						equal(0, com.akf.tradeexpansion.quest.Cargo.of(player.getInventory().getItem(9)).ambushes(), "attacks without a place for raiders");
						that(!c.gotMessage(player, "message.ak_trade_expansion.caravan.ambush"), "a message for an attack without raiders");
						player.teleportTo(mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5);
						com.akf.tradeexpansion.adventure.CaravanService.tick(c.server());
						equal(1, com.akf.tradeexpansion.quest.Cargo.of(player.getInventory().getItem(9)).ambushes(), "attacks half way");
						that(c.gotMessage(player, "message.ak_trade_expansion.caravan.ambush"), "no message of the attack: %s", c.messages(player));
						that(!com.akf.tradeexpansion.adventure.CaravanService.check(player, TradeExpansionConfig.get().quest), "a second attack on the same crate");
						// the reward pays for the danger
						double bonus = com.akf.tradeexpansion.core.QuestMath.ambushMultiplier(TradeExpansionConfig.get().quest.transportAmbushes,
								TradeExpansionConfig.get().quest.transportAmbushReward);
						that(Math.abs(bonus - 1.25) < 1e-9, "reward multiplier of the attacks: %s", bonus);
						c.config(cfg -> cfg.quest.transportAmbushes = 3);
						BlockPos end = to.center();
						player.teleportTo(end.getX() + 0.5, end.getY(), end.getZ() + 2.5);
						that(!com.akf.tradeexpansion.adventure.CaravanService.check(player, TradeExpansionConfig.get().quest), "an attack next to the destination");
					});
				}));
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
		cases.add(partial("adventure_relief", List.of("63-10", "63-11", "63-12"),
				"市場の近くでプレイヤーが倒した村人は数えず、ほかの理由で1日に2人亡くなると、その市場が救援を求めて（チャット）、食料・材木の救援の依頼が2つ出て、"
						+ "掲示板に救援を求めるニュースが出ること。持っている分だけ届けると数が減って報酬と評判と進捗「救いの手」が入り、残りを届けると依頼が消えて、"
						+ "発展度と元気が上がり、チャットと掲示板の救援のニュースが出ること。依頼は受けられないこと（本物の襲撃や、2人で届けるところは見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.config(cfg -> cfg.adventure.reliefValue = 100); // small requests (8 units)
					ReliefService.clearDeaths();
					market.requests().removeIf(Request::isRelief);
					c.openStall(player, stall);
					c.forget(player);
					killVillager(c, stall.east(3), player);
					killVillager(c, stall.east(3), player);
					that(ReliefService.requests(market).isEmpty(), "villagers killed by a player made a call for relief: %s", market.requests());
					killVillager(c, stall.east(3), null);
					that(ReliefService.requests(market).isEmpty(), "one death made a call for relief");
					killVillager(c, stall.east(3), null);
					List<Request> relief = ReliefService.requests(market);
					equal(2, relief.size(), "relief requests after two deaths");
					that(c.gotMessage(player, "message.ak_trade_expansion.relief.call"), "no call for relief: %s", c.messages(player));
					BoardS2C board = board(c, player, market);
					that(board.feats().stream().anyMatch(f -> f.kind() == BoardS2C.FeatNews.APPEAL && f.marketId() == market.id()),
							"no call for relief on the board: %s", board.feats());
					Request first = relief.getFirst();
					that(first.quantity() >= 8, "the request wants %d", first.quantity());
					QuestService.accept(player, new QuestAcceptC2S(market.id(), first.id(), false));
					that(find(market, first.id()).accepted().isEmpty(), "a relief request was accepted");
					// part of it
					ServerAdvancementCases.notYet(c, player, "relief_given");
					double reputation = Reputation.points(market, player.getUUID(), c.now());
					long before = c.balance(player);
					player.getInventory().add(new ItemStack(c.item(first.goods()), 3));
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), first.id(), false));
					QuestResultS2C result = c.payloads(player, QuestResultS2C.class).getLast();
					that(result.result() == TradeResult.SUCCESS && result.kind() == QuestResultS2C.Kind.RELIEF && result.count() == 3,
							"delivering 3 gave %s", result);
					equal(first.quantity() - 3, find(market, first.id()).left(), "units still wanted");
					equal(0, c.count(player, c.item(first.goods())), "units left in the inventory");
					that(c.balance(player) > before, "no reward for a delivery");
					that(Reputation.points(market, player.getUUID(), c.now()) > reputation, "the reputation did not rise");
					ServerAdvancementCases.done(c, player, "relief_given", "after bringing relief");
					// the rest, and more than wanted
					double development = market.development();
					double vigor = market.vigor();
					player.getInventory().add(new ItemStack(c.item(first.goods()), first.quantity() - 3 + 5));
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), first.id(), false));
					result = c.payloads(player, QuestResultS2C.class).getLast();
					that(result.result() == TradeResult.SUCCESS && result.count() == first.quantity() - 3, "delivering the rest gave %s", result);
					equal(5, c.count(player, c.item(first.goods())), "units left over");
					that(market.requests().stream().noneMatch(r -> r.id() == first.id()), "the filled request is still listed");
					that(c.gotMessage(player, "message.ak_trade_expansion.relief.filled_grow") || c.gotMessage(player, "message.ak_trade_expansion.relief.filled"),
							"no message that the relief came: %s", c.messages(player));
					if (com.akf.tradeexpansion.development.Development.enabled(market)) {
						that(market.development() > development, "the development did not rise");
						that(market.vigor() > vigor || vigor >= 100, "the vigor did not rise (%s → %s)", vigor, market.vigor());
					}
					that(market.feats().stream().anyMatch(f -> f.kind() == Feat.Kind.RELIEF && f.player().equals(player.getPlainTextName())),
							"no relief feat: %s", market.feats());
					board = board(c, player, market);
					that(board.feats().stream().anyMatch(f -> f.kind() == Feat.Kind.RELIEF.ordinal()), "no relief news on the board: %s", board.feats());
					// with an empty hand nothing is delivered
					Request second = ReliefService.requests(market).getFirst();
					c.forget(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), second.id(), false));
					that(ServerChapterCases.questResult(c, player) == TradeResult.INSUFFICIENT_ITEMS, "delivering nothing gave %s",
							ServerChapterCases.questResult(c, player));
					market.requests().removeIf(Request::isRelief);
				})));
		cases.add(partial("relief_cooldown", List.of("63-69"),
				"救援を1個でも届けた市場では、その後すぐ村人が2人亡くなっても新しい救援が出ず、7日たつと、または設定 adventure.reliefCooldownDays が 0 なら、また出ること。"
						+ "だれも届けなかった市場では、待たずにまた出ること（本物のゾンビ化は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.config(cfg -> cfg.adventure.reliefValue = 100); // small requests (8 units)
					ReliefService.clearDeaths();
					market.setLastRelief(Long.MIN_VALUE);
					market.requests().removeIf(Request::isRelief);
					c.openStall(player, stall);
					callForRelief(c, stall);
					equal(2, ReliefService.requests(market).size(), "relief requests of the first call");
					// nobody helped: the next call comes at once
					market.requests().removeIf(Request::isRelief);
					callForRelief(c, stall);
					equal(2, ReliefService.requests(market).size(), "relief requests after a call nobody answered");
					// one unit is enough to start the cooldown
					Request first = ReliefService.requests(market).getFirst();
					player.getInventory().add(new ItemStack(c.item(first.goods()), 1));
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), first.id(), false));
					that(market.lastRelief() != Long.MIN_VALUE, "the delivery was not noted");
					market.requests().removeIf(Request::isRelief);
					callForRelief(c, stall);
					that(ReliefService.requests(market).isEmpty(), "a call for relief right after relief came: %s", market.requests());
					market.setLastRelief(c.now() - 7 * PriceModel.TICKS_PER_DAY);
					callForRelief(c, stall);
					equal(2, ReliefService.requests(market).size(), "relief requests 7 days after relief came");
					market.requests().removeIf(Request::isRelief);
					market.setLastRelief(c.now());
					c.config(cfg -> cfg.adventure.reliefCooldownDays = 0);
					callForRelief(c, stall);
					equal(2, ReliefService.requests(market).size(), "relief requests without a cooldown");
					market.requests().removeIf(Request::isRelief);
					ReliefService.clearDeaths();
				})));
		cases.add(full("relief_skips_cheap_goods", List.of("63-70"),
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					market.requests().removeIf(Request::isRelief);
					for (Identifier id : List.copyOf(market.goods().keySet())) market.removeGood(id);
					List<Identifier> dear = List.of(good("bread"), good("beef"), good("pumpkin_pie"));
					List<Identifier> cheap = List.of(good("cobblestone"), good("melon_slice"), good("sand"));
					for (Identifier id : dear) market.addGood(id, new GoodState(1.0, 0, GoodsCatalog.get(id).targetStock(), c.now()));
					for (Identifier id : cheap) market.addGood(id, new GoodState(1.0, 0, GoodsCatalog.get(id).targetStock(), c.now()));
					for (int i = 0; i < 40; i++) {
						that(ReliefService.post(c.level(), market, c.now() + i), "no call for relief");
						List<Identifier> asked = ReliefService.requests(market).stream().map(Request::goods).toList();
						that(asked.size() == 2 && dear.containsAll(asked), "relief asks for cheap goods: %s", asked);
						market.requests().removeIf(Request::isRelief);
					}
					// one good that is worth it: the dearest of the cheap ones joins it
					market.removeGood(good("beef"));
					market.removeGood(good("pumpkin_pie"));
					Identifier dearest = cheap.stream().max(java.util.Comparator.comparingDouble(id -> market.params(id).basePrice())).orElseThrow();
					ReliefService.post(c.level(), market, c.now());
					List<Identifier> asked = ReliefService.requests(market).stream().map(Request::goods).toList();
					that(asked.equals(List.of(good("bread"), dearest)), "relief goods of a poor market: %s, not bread and %s", asked, dearest);
					market.requests().removeIf(Request::isRelief);
				})));
		cases.add(partial("adventure_rumor", List.of("63-13"),
				"掲示板の半径より遠い（700ブロック先）、まだ取引していない市場に品不足があると、掲示板にうわさ（方角と100ブロック単位の距離、品の名前、開けない行）が設定の数まで出て、"
						+ "設定で切ると出ないこと（本当に行って高く売るところ・取引した市場が外れるところは見ていない）",
				ctx -> {
					BlockPos stall = ctx.center();
					BlockPos farStall = stall.east(700); // beyond the board's radius (512), within adventure.rumorRadius
					ctx.village(stall, 3, 3);
					// Beds only there: villagers spawned before the far chunks load would turn up in a later case.
					ctx.floor(farStall);
					ctx.village(farStall, 3, 0);
					ctx.later(ServerCases.SETTLE, c -> {
						ServerPlayer player = c.player(stall.south(2));
						c.placeStall(player, stall);
						Market market = c.marketAt(stall);
						// no villagers at the far market: the beds are enough there
						c.config(cfg -> cfg.market.newMarketRequires = TradeExpansionConfig.NewMarketRequires.BEDS);
						ServerPlayer founder = c.player(farStall.south(2));
						c.placeStall(founder, farStall);
						Market far = c.marketAt(farStall);
						that(market != null && far != null, "the markets were not founded: %s / %s %s", market, far, c.messages(founder));
						MarketUpkeep.touch(c.level(), far);
						if (far.shortages().isEmpty()) far.shortages().put(far.goods().keySet().iterator().next(), 1.5);
						c.openStall(player, stall);
						BoardS2C board = board(c, player, market);
						that(board.markets().stream().noneMatch(e -> e.id() == far.id()), "the far market is on the board");
						List<BoardS2C.FeatNews> rumors = board.feats().stream().filter(f -> f.kind() == BoardS2C.FeatNews.RUMOR).toList();
						that(!rumors.isEmpty() && rumors.size() <= TradeExpansionConfig.get().adventure.rumorCount, "rumours on the board: %s", board.feats());
						that(rumors.stream().anyMatch(r -> r.dx() == 700 && r.dz() == 0), "no rumour of the market 700 blocks east: %s", rumors);
						for (BoardS2C.FeatNews r : rumors) {
							that(r.marketId() == -1 && r.player().isEmpty() && !r.structure().getString().isEmpty(), "a rumour is %s", r);
						}
						c.config(cfg -> cfg.adventure.rumors = false);
						board = board(c, player, market);
						that(board.feats().stream().noneMatch(f -> f.kind() == BoardS2C.FeatNews.RUMOR), "rumours with adventure.rumors off: %s", board.feats());
					});
				}));
		cases.add(partial("adventure_ancient_coins", List.of("63-15"),
				"遺跡のチェスト（埋もれた宝）の戦利品に古い金貨が2〜5枚入り、怪しげな砂（砂漠の井戸）は元の品の代わりに古い金貨1枚になること（設定の倍率を上げて確かめる）。"
						+ "倍率0なら出ないこと。どの市場でも売却タブで古い金貨を売れること（本当の遺跡を探す・ブラシで掘るところは見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.config(cfg -> cfg.adventure.ancientCoins = 10);
					for (int i = 0; i < 10; i++) {
						List<ItemStack> chest = roll(c, "chests/buried_treasure", LootContextParamSets.CHEST, stall, player);
						int coins = chest.stream().filter(s -> s.is(ModItems.ANCIENT_COIN)).mapToInt(ItemStack::getCount).sum();
						that(coins >= 2 && coins <= 5, "ancient coins in a buried treasure: %d (%s)", coins, chest);
						List<ItemStack> sand = roll(c, "archaeology/desert_well", LootContextParamSets.ARCHAEOLOGY, stall, player);
						that(sand.size() == 1 && sand.getFirst().is(ModItems.ANCIENT_COIN) && sand.getFirst().getCount() == 1,
								"suspicious sand gave %s", sand);
					}
					c.config(cfg -> cfg.adventure.ancientCoins = 0);
					for (int i = 0; i < 20; i++) {
						List<ItemStack> chest = roll(c, "chests/buried_treasure", LootContextParamSets.CHEST, stall, player);
						that(chest.stream().noneMatch(s -> s.is(ModItems.ANCIENT_COIN)), "ancient coins with adventure.ancientCoins 0: %s", chest);
					}
					c.openStall(player, stall);
					that(market.good(ANCIENT_COIN) != null, "the market does not buy ancient coins");
					c.emptyInventory(player);
					ServerCases.giveItems(player, ModItems.ANCIENT_COIN, 2);
					long total = c.previewTotal(player, market, ANCIENT_COIN, false, 1);
					that(total > 0, "an ancient coin sells for %d", total);
					var r = c.tradeRaw(player, market.id(), ANCIENT_COIN, false, 1, total, false, false);
					that(r == TradeResult.SUCCESS, "selling an ancient coin gave %s", r);
					equal(1, c.count(player, ModItems.ANCIENT_COIN), "ancient coins left");
				})));
		cases.add(partial("provenance", List.of("63-45", "63-46"),
				"遺跡の外で出た遺物には出土の記録が付かず、/place で置いた砂漠のピラミッドの中で出たチェストの砂の王の杯には「砂漠のピラミッド・日・場所」が付くこと。出土の記録の付いた品も同じ品として売れ、"
						+ "2,000 ブロック離れた市場で売ると 1.5 倍（上限）、200 ブロックで 1.05 倍の上乗せが入ってチャットが出て、記録の無い品は上乗せが無いこと。別の次元の出土は上限、設定を切ると記録が付かず上乗せも無いこと。保存し直しても残ること"
						+ "（本当に遺跡で拾う所・ツールチップの見た目は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.config(cfg -> { cfg.adventure.antiques = 10; cfg.adventure.ancientCoins = 0; cfg.adventure.provenance = true; });
					var PROV = com.akf.tradeexpansion.registry.ModDataComponents.PROVENANCE;
					// 63-45: no structure here: no provenance
					List<ItemStack> outside = roll(c, "chests/desert_pyramid", LootContextParamSets.CHEST, stall, player);
					that(outside.stream().filter(st -> st.is(ModItems.ANTIQUE_GOBLET)).allMatch(st -> st.get(PROV) == null), "a find outside every structure has a provenance: %s", outside);
					// a desert pyramid placed far away
					BlockPos site = ctx.center().east(2400);
					c.floor(site);
					// "/place structure" only puts the blocks: make the start the way it does and keep it in the chunk, as worldgen would
					var level = c.level();
					var holder = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
							.getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.STRUCTURE, Identifier.withDefaultNamespace("desert_pyramid")));
					var generator = level.getChunkSource().getGenerator();
					var randomState = level.getChunkSource().randomState();
					var chunkPos = net.minecraft.world.level.ChunkPos.containing(site);
					var start = holder.value().generate(holder, level.dimension(), level.registryAccess(), generator, generator.getBiomeSource(), randomState.createClimateSampler(net.minecraft.world.level.levelgen.densityfunction.SamplerContext.EMPTY_UNCACHED),
							randomState, level.getServer().getStructureTemplateManager(), level.getSeed(), chunkPos, level, b -> true);
					that(!start.getPieces().isEmpty(), "the desert pyramid was not made");
					var chunk = level.getChunk(site);
					chunk.setStartForStructure(holder.value(), start);
					chunk.addReferenceForStructure(holder.value(), net.minecraft.world.level.ChunkPos.pack(site));
					BlockPos inside = start.getBoundingBox().getCenter();
					that(com.akf.tradeexpansion.adventure.ProvenanceService.at(c.level(), inside) != null, "no structure piece at %s", inside);
					List<ItemStack> found = roll(c, "chests/desert_pyramid", LootContextParamSets.CHEST, inside, player);
					ItemStack goblet = found.stream().filter(st -> st.is(ModItems.ANTIQUE_GOBLET)).findFirst().orElse(null);
					that(goblet != null, "no goblet in the chest: %s", found);
					var provenance = goblet.get(PROV);
					that(provenance != null && provenance.site().equals(Identifier.withDefaultNamespace("desert_pyramid")), "the goblet's provenance: %s", provenance);
					equal(inside.getX(), provenance.x(), "x of the find");
					equal(inside.getZ(), provenance.z(), "z of the find");
					that(found.stream().filter(st -> !st.is(com.akf.tradeexpansion.data.GoodsGroups.RELIC_ITEMS)).allMatch(st -> st.get(PROV) == null),
							"a find that is no relic has a provenance: %s", found);
					// saved and loaded again
					var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, c.server().registryAccess());
					ItemStack copy = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, goblet).getOrThrow()).getOrThrow();
					that(provenance.equals(copy.get(PROV)), "the provenance after saving: %s", copy.get(PROV));
					// 63-46: sold far away for more (a trial key, which every overworld market buys)
					Identifier key = Identifier.parse("ak_trade_expansion:trial_key");
					c.openStall(player, stall);
					that(market.good(key) != null, "the market does not buy trial keys");
					c.emptyInventory(player);
					long day = AdventureService.day(c.now());
					ItemStack far = new ItemStack(Items.TRIAL_KEY);
					far.set(PROV, new com.akf.tradeexpansion.adventure.Provenance(Identifier.withDefaultNamespace("trial_chambers"), day, c.level().dimension(),
							market.center().getX() + 2000, market.center().getZ()));
					ItemStack near = new ItemStack(Items.TRIAL_KEY);
					near.set(PROV, new com.akf.tradeexpansion.adventure.Provenance(Identifier.withDefaultNamespace("trial_chambers"), day, c.level().dimension(),
							market.center().getX() + 200, market.center().getZ()));
					player.getInventory().setItem(0, far);
					player.getInventory().setItem(1, near);
					player.getInventory().setItem(2, new ItemStack(Items.TRIAL_KEY));
					equal(3, com.akf.tradeexpansion.trade.InventoryUtil.count(player, com.akf.tradeexpansion.data.GoodsCatalog.match(key), null), "trial keys that count as the goods");
					double[] expected = {1.5, 1.05, 1.0};
					for (int i = 0; i < 3; i++) {
						long total = c.previewTotal(player, market, key, false, 1);
						long before = c.balance(player);
						c.forget(player);
						var r = c.tradeRaw(player, market.id(), key, false, 1, total, false, false);
						that(r == TradeResult.SUCCESS, "selling trial key %d gave %s", i + 1, r);
						long extra = com.akf.tradeexpansion.core.ProvenanceMath.extra(total, expected[i], 1);
						equal(total + extra, c.balance(player) - before, "money for trial key " + (i + 1));
						that(extra == 0 || c.gotMessage(player, "message.ak_trade_expansion.provenance.extra"), "no message of the extra: %s", c.messages(player));
						that(extra > 0 || !c.gotMessage(player, "message.ak_trade_expansion.provenance.extra"), "a message of an extra for a plain key");
					}
					var nether = new com.akf.tradeexpansion.adventure.Provenance(Identifier.withDefaultNamespace("fortress"), day, net.minecraft.world.level.Level.NETHER,
							market.center().getX(), market.center().getZ());
					that(Math.abs(com.akf.tradeexpansion.adventure.ProvenanceService.multiplier(nether, market) - 1.5) < 1e-9, "a find from the Nether");
					c.config(cfg -> cfg.adventure.provenance = false);
					that(com.akf.tradeexpansion.adventure.ProvenanceService.multiplier(nether, market) == 1.0, "a multiplier with adventure.provenance off");
					List<ItemStack> off = roll(c, "chests/desert_pyramid", LootContextParamSets.CHEST, inside, player);
					that(off.stream().allMatch(st -> st.get(PROV) == null), "a provenance with adventure.provenance off: %s", off);
				})));
		cases.add(ServerCase.full("relics_stack", List.of("63-67"), ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
			that(!com.akf.tradeexpansion.config.TradeExpansionConfig.defaults().adventure.provenance, "the records are on by default");
			ctx.config(cfg -> cfg.adventure.provenance = false);
			c.openStall(player, stall);
			Identifier vex = Identifier.withDefaultNamespace("vex_armor_trim_smithing_template");
			Identifier mansion = Identifier.withDefaultNamespace("mansion");
			var PROV = com.akf.tradeexpansion.registry.ModDataComponents.PROVENANCE;
			ItemStack one = found(vex, mansion, player, stall.east(400));
			ItemStack two = found(vex, mansion, player, stall.east(900));
			that(!ItemStack.isSameItemSameComponents(one, two), "finds of two places stack with their records");
			c.emptyInventory(player);
			player.closeContainer();
			player.getInventory().setItem(0, one);
			player.getInventory().setItem(20, two);
			// a chest with old finds, opened
			var chest = new net.minecraft.world.SimpleContainer(27);
			chest.setItem(5, found(vex, PYRAMID, player, stall.east(30)));
			player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, p) ->
					net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory, chest), net.minecraft.network.chat.Component.literal("chest")));
			player.containerMenu.setCarried(found(vex, PYRAMID, player, stall.east(60)));
			com.akf.tradeexpansion.adventure.ProvenanceService.clear(player);
			ItemStack plain = new ItemStack(Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE);
			for (ItemStack stack : List.of(player.getInventory().getItem(0), player.getInventory().getItem(20), chest.getItem(5), player.containerMenu.getCarried())) {
				that(stack.get(PROV) == null && ItemStack.isSameItemSameComponents(stack, plain), "a find that still does not stack: %s", stack.getComponentsPatch());
			}
			player.containerMenu.setCarried(ItemStack.EMPTY);
			player.closeContainer();
			// without records a relic request counts any relic, though relicProvenance is on
			long now = c.now();
			Request request = Request.adventure(market.takeRequestId(), mansion, 1, 600, now + 5 * PriceModel.TICKS_PER_DAY, 2,
					Request.Adventure.relic(stall.east(400), vex)).accept(player.getUUID());
			market.requests().add(0, request);
			c.emptyInventory(player);
			player.getInventory().add(plain.copy());
			c.openStall(player, stall);
			c.forget(player);
			QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
			that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "reporting with a plain template gave %s", ServerChapterCases.questResult(c, player));
			equal(0, c.count(player, Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE), "templates after the report");
		})));
		cases.add(partial("antiques", List.of("63-34"),
				"砂漠のピラミッドのチェストに砂の王の杯が入り、怪しげな砂（砂漠の井戸）はときどき元の品の代わりに杯1つになり、古い金貨が出た時は杯は出ないこと（設定の倍率を上げて確かめる）。倍率0なら出ないこと。"
						+ "骨董品12種が売るだけの遺物の商品で、遺跡の品の依頼（砂漠のピラミッド・古代都市）と収集家が求めること（本当の遺跡を探す・砂漠の市場で売るところは見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.config(cfg -> { cfg.adventure.antiques = 10; cfg.adventure.ancientCoins = 0; });
					int goblets = 0;
					for (int i = 0; i < 20; i++) {
						List<ItemStack> chest = roll(c, "chests/desert_pyramid", LootContextParamSets.CHEST, stall, player);
						equal(1, chest.stream().filter(s -> s.is(ModItems.ANTIQUE_GOBLET)).mapToInt(ItemStack::getCount).sum(), "goblets in a desert pyramid chest");
						// 6% × 10 = 60%: a goblet in place of the item, or the item alone
						List<ItemStack> sand = roll(c, "archaeology/desert_well", LootContextParamSets.ARCHAEOLOGY, stall, player);
						that(sand.size() == 1, "suspicious sand gave %s", sand);
						if (sand.getFirst().is(ModItems.ANTIQUE_GOBLET)) goblets++;
					}
					that(goblets >= 3, "suspicious sand gave a goblet %d times of 20", goblets);
					c.config(cfg -> cfg.adventure.ancientCoins = 10);
					for (int i = 0; i < 10; i++) {
						List<ItemStack> sand = roll(c, "archaeology/desert_well", LootContextParamSets.ARCHAEOLOGY, stall, player);
						that(sand.size() == 1 && sand.getFirst().is(ModItems.ANCIENT_COIN), "suspicious sand with coins and antiques gave %s", sand);
					}
					c.config(cfg -> { cfg.adventure.antiques = 0; cfg.adventure.ancientCoins = 0; });
					for (int i = 0; i < 20; i++) {
						List<ItemStack> chest = roll(c, "chests/ancient_city", LootContextParamSets.CHEST, stall, player);
						that(chest.stream().noneMatch(s -> ModItems.ANTIQUES.contains(s.getItem())), "antiques with adventure.antiques 0: %s", chest);
					}
					for (Item antique : ModItems.ANTIQUES) {
						Identifier id = BuiltInRegistries.ITEM.getKey(antique);
						var def = com.akf.tradeexpansion.data.GoodsCatalog.get(id);
						that(def != null && !def.buy() && def.sell() && def.autoAdd().isPresent(), "the antique %s is no sell-only relic: %s", id, def);
						that(com.akf.tradeexpansion.data.GoodsGroups.contains(com.akf.tradeexpansion.data.GoodsGroups.RELICS, id), "%s is not in the relics", id);
					}
					Identifier goblet = BuiltInRegistries.ITEM.getKey(ModItems.ANTIQUE_GOBLET);
					Identifier mask = BuiltInRegistries.ITEM.getKey(ModItems.ANTIQUE_MASK);
					that(AdventureRelics.available(Identifier.withDefaultNamespace("desert_pyramid")).stream().anyMatch(r -> r.item().equals(goblet)),
							"the desert pyramid does not ask for the goblet");
					that(AdventureRelics.available(Identifier.withDefaultNamespace("ancient_city")).stream().anyMatch(r -> r.item().equals(mask)),
							"the ancient city does not ask for the mask");
					for (Item antique : ModItems.ANTIQUES) {
						that(CollectorRequests.WISHES.stream().anyMatch(w -> w.weight() > 0 && w.tag().map(t -> new ItemStack(antique).is(t)).orElse(false)),
								"the collector does not want %s", antique);
					}
				})));
		cases.add(partial("relic_goods", List.of("63-25"),
				"地上の市場が遺物（試練の鍵）を売るだけの商品として扱い、ネザーの遺物（ピグステップ）は扱わないこと。続けて売ると1個ごとに値が下がり、在庫の上限（3個）で断られること。"
						+ "遺物は図鑑に数えず、収集家・博物館・遺跡の品の依頼は鍛冶型・陶片・レコード・試練の鍵をまだ求めること（交易画面で持っていない遺物の行が隠れるところは見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					Identifier key = Identifier.parse("ak_trade_expansion:trial_key");
					c.openStall(player, stall);
					that(market.good(key) != null, "the overworld market does not buy trial keys");
					that(market.good(Identifier.parse("ak_trade_expansion:music_disc_pigstep")) == null, "the overworld market buys the Nether's relic");
					c.emptyInventory(player);
					ServerCases.giveItems(player, Items.TRIAL_KEY, 4);
					long last = Long.MAX_VALUE;
					for (int i = 0; i < 3; i++) {
						long total = c.previewTotal(player, market, key, false, 1);
						that(total > 0 && total < last, "trial key %d sells for %d (before %d)", i + 1, total, last);
						var r = c.tradeRaw(player, market.id(), key, false, 1, total, false, false);
						that(r == TradeResult.SUCCESS, "selling trial key %d gave %s", i + 1, r);
						last = total;
					}
					var full = c.tradeRaw(player, market.id(), key, false, 1, Math.max(1, last), false, false);
					that(full == TradeResult.STOCK_FULL, "a fourth trial key gave %s", full);
					equal(1, c.count(player, Items.TRIAL_KEY), "trial keys left");
					that(!com.akf.tradeexpansion.notebook.Encyclopedia.goods().contains(key), "the encyclopedia lists a relic");
					that(com.akf.tradeexpansion.adventure.Museum.Section.SHERDS.items().contains("minecraft:archer_pottery_sherd")
							&& com.akf.tradeexpansion.adventure.Museum.Section.TRIMS.items().contains("minecraft:dune_armor_trim_smithing_template")
							&& com.akf.tradeexpansion.adventure.Museum.Section.DISCS.items().contains("minecraft:music_disc_cat"), "the museum no longer takes relic goods");
					that(AdventureRelics.available(Identifier.withDefaultNamespace("trial_chambers")).stream()
							.anyMatch(r -> r.item().equals(Identifier.withDefaultNamespace("trial_key"))), "the relic requests no longer ask for trial keys");
				})));
		cases.add(partial("collector_week", List.of("63-27"),
				"今週の収集家の品が3つ（重ならない）決まり、同じ週は同じで、残りの日数が1〜7日。収集家の依頼の一部がその品になり、報酬が1.5倍以上。掲示板のニュースに出て、設定を0にすると無くなること。"
						+ "旗の模様とヤギの角笛も求める品に入り、旗の模様は模様の名前が付くこと（掲示板の見た目は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.config(cfg -> {
						cfg.adventure.collector = true; // off in the other cases (ServerChecklistTests)
						cfg.adventure.collectorChance = 1.0;
						cfg.adventure.collectorWeeklyItems = 3;
					});
					var server = c.level().getServer();
					long now = MarketUpkeep.touch(c.level(), market);
					List<Item> weekly = CollectorRequests.weekly(server, now);
					equal(3, weekly.size(), "items of the week");
					equal(3, weekly.stream().distinct().count(), "different items of the week");
					that(weekly.equals(CollectorRequests.weekly(server, now)), "the week changed its items");
					int left = CollectorRequests.daysLeft(now);
					that(left >= 1 && left <= CollectorRequests.WEEK_DAYS, "days left of the week: %d", left);
					int found = 0;
					for (int i = 0; i < 30 && found == 0; i++) {
						QuestService.reroll(c.level(), market, now + i); // the requests are drawn from the tick: another tick each try
						for (Request r : market.requests()) {
							if (!r.goods().equals(CollectorRequests.KIND)) continue;
							Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(r.custom().orElseThrow().data()));
							if (!weekly.contains(item)) continue;
							found++;
							CollectorRequests.Wish wish = CollectorRequests.WISHES.stream()
									.filter(w -> w.item().map(item::equals).orElse(false) || w.tag().map(t -> new ItemStack(item).is(t)).orElse(false))
									.findFirst().orElseThrow();
							that(r.reward() >= wish.value() * r.quantity() * 1.5, "reward %d for %d × %s of the week", r.reward(), r.quantity(), wish.value());
						}
					}
					that(found > 0, "no collector request for an item of the week in 30 tries (%s)", weekly);
					c.openStall(player, stall);
					BoardS2C board = board(c, player, market);
					that(board.feats().stream().anyMatch(f -> f.kind() == BoardS2C.FeatNews.COLLECTOR && f.daysAgo() == left), "no news of the week: %s", board.feats());
					c.config(cfg -> cfg.adventure.collectorWeeklyItems = 0);
					that(CollectorRequests.weekly(server, now).isEmpty(), "items of the week with collectorWeeklyItems 0");
					board = board(c, player, market);
					that(board.feats().stream().noneMatch(f -> f.kind() == BoardS2C.FeatNews.COLLECTOR), "news of the week with collectorWeeklyItems 0");
					that(CollectorRequests.WISHES.stream().anyMatch(w -> w.item().map(Items.GOAT_HORN::equals).orElse(false)), "the collectors do not want goat horns");
					that(new ItemStack(Items.PIGLIN_BANNER_PATTERN).is(CollectorRequests.WISHES.get(4).tag().orElseThrow()), "the piglin banner pattern is not wanted");
					that(CollectorRequests.name(Items.PIGLIN_BANNER_PATTERN).getContents() instanceof TranslatableContents t
							&& t.getKey().equals("quest.ak_trade_expansion.collector.banner_pattern"), "the name of a banner pattern is %s", CollectorRequests.name(Items.PIGLIN_BANNER_PATTERN));
				})));
		cases.add(partial("bank_ancient_coins", List.of("63-28", "53-5"),
				"銀行が古い金貨を全部1枚40cで引き取って口座に入れ、持っていなければ断り、設定を0にすると引き取らないこと。引き取った古い金貨が図鑑に載ること（銀行タブのボタンは見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.config(cfg -> cfg.bank.minMarketLevel = 1);
					c.openStall(player, stall);
					c.emptyInventory(player);
					ServerCases.giveItems(player, ModItems.ANCIENT_COIN, 5);
					long before = com.akf.tradeexpansion.bank.BankService.accounts(player).balance(player.getUUID());
					{ var r = bank(c, player, market); that(r == com.akf.tradeexpansion.bank.BankService.Result.ANCIENT_COINS_SOLD, "selling 5 ancient coins: %s", r); }
					equal(before + 5 * 40, com.akf.tradeexpansion.bank.BankService.accounts(player).balance(player.getUUID()), "the account after 5 coins");
					equal(0, c.count(player, ModItems.ANCIENT_COIN), "ancient coins left");
					that(com.akf.tradeexpansion.notebook.Ledger.get(c.server()).book(player.getUUID()).seen().contains(com.akf.tradeexpansion.TradeExpansion.id("ancient_coin")),
							"the ancient coin sold to the bank is not in the encyclopedia");
					{ var r = bank(c, player, market); that(r == com.akf.tradeexpansion.bank.BankService.Result.NO_ANCIENT_COINS, "selling with no coins: %s", r); }
					c.config(cfg -> cfg.bank.ancientCoinPrice = 0);
					ServerCases.giveItems(player, ModItems.ANCIENT_COIN, 1);
					{ var r = bank(c, player, market); that(r == com.akf.tradeexpansion.bank.BankService.Result.ANCIENT_COINS_OFF, "selling with ancientCoinPrice 0: %s", r); }
					equal(1, c.count(player, ModItems.ANCIENT_COIN), "ancient coins kept when the bank does not take them");
				})));
		cases.add(partial("adventure_collector", List.of("63-16"),
				"収集家の依頼が1つの市場に1件だけ出て（題は「収集家：品」、絵は求める品）、ほかの品では納められず、求める品で納めると商品でなくても報酬（品の値打ち以上）が払われること。"
						+ "設定で切ると出ないこと（交易画面の表示は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					c.config(cfg -> {
						cfg.adventure.collector = true; // off in the other cases (ServerChecklistTests)
						cfg.adventure.collectorChance = 1.0;
					});
					long now = MarketUpkeep.touch(c.level(), market);
					QuestService.reroll(c.level(), market, now);
					List<Request> wanted = market.requests().stream().filter(r -> r.goods().equals(CollectorRequests.KIND)).toList();
					equal(1, wanted.size(), "collector requests at the market");
					Request request = wanted.getFirst();
					Request.Custom custom = request.custom().orElseThrow();
					Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(custom.data()));
					that(item != Items.AIR && custom.icon().equals(BuiltInRegistries.ITEM.getKey(item)), "the request wants %s with the icon %s", custom.data(), custom.icon());
					that(custom.title().getContents() instanceof TranslatableContents t && t.getKey().equals("quest.ak_trade_expansion.collector.title"),
							"the title is %s", custom.title());
					CollectorRequests.Wish wish = CollectorRequests.WISHES.stream()
							.filter(w -> w.item().map(item::equals).orElse(false) || w.tag().map(t -> new ItemStack(item).is(t)).orElse(false))
							.findFirst().orElseThrow(() -> new AutotestCheck.Failed("no wish has " + item));
					that(request.quantity() >= wish.min() && request.quantity() <= wish.max(), "quantity %d of %s", request.quantity(), item);
					that(request.reward() >= wish.value() * request.quantity(), "reward %d for %d × %s", request.reward(), request.quantity(), wish.value());
					c.emptyInventory(player);
					ServerCases.giveItems(player, Items.DIRT, request.quantity());
					c.openStall(player, stall);
					c.command(player, "aktradeex reputation set 1000");
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(market.requests().contains(request), "delivered with dirt");
					ServerCases.giveItems(player, item, request.quantity());
					long before = c.balance(player);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(!market.requests().contains(request), "the collector's request is still there after delivering");
					equal(0, c.count(player, item), "wanted items left");
					that(c.balance(player) > before, "no reward: %d -> %d", before, c.balance(player));
					c.config(cfg -> cfg.adventure.collector = false);
					market.requests().removeIf(r -> r.goods().equals(CollectorRequests.KIND));
					QuestService.reroll(c.level(), market, now);
					that(market.requests().stream().noneMatch(r -> r.goods().equals(CollectorRequests.KIND)), "a collector request with adventure.collector off");
				})));
		return cases;
	}

	/** The items of one roll of the vanilla loot table {@code path} at {@code pos}. */
	private static List<ItemStack> roll(ServerCtx c, String path, net.minecraft.util.context.ContextKeySet set, BlockPos pos, ServerPlayer player) {
		var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, Identifier.withDefaultNamespace(path));
		var table = c.level().getServer().reloadableRegistries().getLootTable(key);
		var builder = new LootParams.Builder(c.level()).withParameter(LootContextParams.ORIGIN, net.minecraft.world.phys.Vec3.atCenterOf(pos))
				.withParameter(LootContextParams.THIS_ENTITY, player);
		if (set == LootContextParamSets.ARCHAEOLOGY) builder.withParameter(LootContextParams.TOOL, new ItemStack(Items.BRUSH));
		return new ArrayList<>(table.getRandomItems(builder.create(set)));
	}

	/** Two villagers die near the stall, not by a player. */
	private static void callForRelief(ServerCtx c, BlockPos stall) {
		killVillager(c, stall.east(3), null);
		killVillager(c, stall.east(3), null);
	}

	/** A villager at {@code pos} dies, killed by {@code killer} (or by no player when it is {@code null}). */
	private static void killVillager(ServerCtx c, BlockPos pos, ServerPlayer killer) {
		c.floor(pos);
		Villager villager = EntityTypes.VILLAGER.spawn(c.level(), pos, EntitySpawnReason.COMMAND);
		that(villager != null, "no villager");
		villager.hurtServer(c.level(), killer == null ? c.level().damageSources().generic() : killer.damageSources().playerAttack(killer), 1000);
		that(!villager.isAlive(), "the villager survived");
	}

	private static com.akf.tradeexpansion.bank.BankService.Result bank(ServerCtx c, ServerPlayer player, Market market) {
		c.forget(player);
		com.akf.tradeexpansion.bank.BankService.handle(player, new com.akf.tradeexpansion.network.BankRequestC2S(market.id(),
				com.akf.tradeexpansion.network.BankRequestC2S.Action.SELL_ANCIENT_COINS, 0));
		var list = c.payloads(player, com.akf.tradeexpansion.network.AccountS2C.class);
		that(!list.isEmpty() && list.getLast().result() >= 0, "no bank result was sent");
		return com.akf.tradeexpansion.bank.BankService.Result.values()[list.getLast().result()];
	}

	/** A map of scale 0 around x, z with its first {@code columns} columns of pixels explored. */
	private static ItemStack walked(ServerLevel level, int x, int z, int columns) {
		ItemStack map = MapItem.create(level, x, z, (byte) 0, false, false);
		byte[] colors = MapItem.getSavedData(map, level).colors;
		for (int row = 0; row < 128; row++) for (int column = 0; column < columns; column++) colors[column + row * 128] = 5;
		return map;
	}

	private static BoardS2C board(ServerCtx c, ServerPlayer player, Market market) {
		c.forget(player);
		BoardService.handle(player, new BoardRequestC2S(market.id()));
		List<BoardS2C> boards = c.payloads(player, BoardS2C.class);
		that(!boards.isEmpty(), "no board was sent");
		return boards.getLast();
	}

	/** v1.63: one {@code item} found at {@code site} at {@code where} (in the player's dimension). */
	private static ItemStack found(Identifier item, Identifier site, ServerPlayer player, BlockPos where) {
		return stamp(new ItemStack(BuiltInRegistries.ITEM.getValue(item)),
				new com.akf.tradeexpansion.adventure.Provenance(site, 1, player.level().dimension(), where.getX(), where.getZ()));
	}

	private static ItemStack stamp(ItemStack stack, com.akf.tradeexpansion.adventure.Provenance provenance) {
		stack.set(com.akf.tradeexpansion.registry.ModDataComponents.PROVENANCE, provenance);
		return stack;
	}

	/** AB-20 (v1.62): the last appraisal of surveyed maps the player got. */
	private static MapAppraisalS2C appraisal(ServerCtx c, ServerPlayer player) {
		var list = c.payloads(player, MapAppraisalS2C.class);
		if (list.isEmpty()) throw new AutotestCheck.Failed("no map appraisal");
		return list.getLast();
	}

	/** AB-21 (v1.65): the last appraisal of antiques the player got. */
	private static AntiqueAppraisalS2C antiques(ServerCtx c, ServerPlayer player) {
		var list = c.payloads(player, AntiqueAppraisalS2C.class);
		if (list.isEmpty()) throw new AutotestCheck.Failed("no appraisal of antiques");
		return list.getLast();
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
