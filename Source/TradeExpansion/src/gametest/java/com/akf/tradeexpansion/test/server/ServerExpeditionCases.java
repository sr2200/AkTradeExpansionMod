package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.adventure.ExpeditionData;
import com.akf.tradeexpansion.adventure.ExpeditionService;
import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.adventure.RecoveryData;
import com.akf.tradeexpansion.adventure.RecoveryService;
import com.akf.tradeexpansion.board.BoardService;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.event.EventService;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.BoardRequestC2S;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.RecoveryView;
import com.akf.tradeexpansion.network.QuestAcceptC2S;
import com.akf.tradeexpansion.network.QuestDeliverC2S;
import com.akf.tradeexpansion.network.RecoverC2S;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.quest.QuestService;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.staff.ExplorerSites;
import com.akf.tradeexpansion.staff.Explorers;
import com.akf.tradeexpansion.staff.StaffRequests;
import com.akf.tradeexpansion.staff.StaffTrading;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CompletableFuture;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/**
 * Expeditions (design AB-22, v1.71, checklist 69) without AK Spare Earth: the Nether of the test server stands in for its
 * resource Nether. With the real mod: runClientGameTestSpareEarth.
 */
final class ServerExpeditionCases {
	private static final Identifier FORTRESS = Identifier.withDefaultNamespace("fortress");

	private ServerExpeditionCases() {
	}

	/** AK Spare Earth as far as the expeditions see it. */
	private static final class Fake implements Expeditions.Bridge {
		boolean enabled = true;
		boolean open;
		boolean lets = true;
		boolean limited = true;
		long generation = 3;
		String theme = "normal";
		long expiresAt;
		final List<Duration> extended = new ArrayList<>();
		final List<Expeditions.Kind> entered = new ArrayList<>();

		Expeditions.World world() {
			return new Expeditions.World(Expeditions.Kind.NETHER, Level.NETHER, enabled, open, generation, theme, expiresAt);
		}

		@Override
		public Optional<Expeditions.World> world(MinecraftServer server, Expeditions.Kind kind) {
			return kind == Expeditions.Kind.NETHER ? Optional.of(world()) : Optional.empty();
		}

		@Override
		public long generation(MinecraftServer server, ResourceKey<Level> dimension) {
			return !dimension.equals(Level.NETHER) ? -1 : open ? generation : 0;
		}

		@Override
		public boolean isResourceLevel(ResourceKey<Level> dimension) {
			return dimension.equals(Level.NETHER);
		}

		@Override
		public CompletableFuture<Boolean> enter(ServerPlayer player, Expeditions.Kind kind, Duration extraStay) {
			entered.add(kind);
			return CompletableFuture.completedFuture(lets);
		}

		@Override
		public boolean extendStay(ServerPlayer player, Expeditions.Kind kind, Duration time) {
			if (limited) extended.add(time);
			return limited;
		}
	}

	/** Puts the stand-in in place until the case is cleaned up. */
	private static Fake fake(ServerCtx ctx) {
		Fake fake = new Fake();
		Expeditions.Bridge before = Expeditions.replaceBridge(fake);
		ExpeditionData.get(ctx.server()).clear();
		ctx.config(cfg -> cfg.adventure.expeditionCamp = false); // only where it is looked at
		ctx.atCleanUp(() -> {
			Expeditions.replaceBridge(before);
			ExpeditionData.get(ctx.server()).clear();
		});
		return fake;
	}

	private static void same(Object expected, Object actual, String what) {
		that(java.util.Objects.equals(expected, actual), "%s: %s, not %s", what, actual, expected);
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("expedition_request", List.of("69-2", "69-3", "69-4"),
				"AK Spare Earth の代わりにネザーを資源ネザーに見立てて：遠征の依頼が作られ（入れない設定なら作られない、同じ物は2つ作られない）、受けると地図は無くチャットだけ（許可証での入り方も出る）、向こうに入ると"
						+ "（テスト用の世界には構造物が無いので）近くに無いと1回だけ知らせ、要塞に入った扱いにすると果たした印と発見の報酬100c（同じ世代では1回、2人目も報酬はもらえる、次の世代ではまたもらえる）、"
						+ "市場に戻ると掲示板に最初の発見のニュース、報告で500c以上。保存は単体テスト（本物の資源ワールドは別のテスト）",
				ctx -> {
					Fake fake = fake(ctx);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						long now = c.now();
						market.requests().clear();
						fake.enabled = false;
						that(ExpeditionService.post(c.level(), market, new Random(1), now) == null, "a request to a closed resource world");
						fake.enabled = true;
						c.config(cfg -> cfg.adventure.expeditionStructures = new ArrayList<>(List.of("minecraft:fortress", "minecraft:igloo")));
						Request request = ExpeditionService.post(c.level(), market, new Random(1), now);
						that(request != null, "no expedition request");
						same(FORTRESS, request.goods(), "the structure (an igloo is not in the Nether)");
						same(Optional.of(Level.NETHER.identifier()), request.adventure().get().dimension(), "the resource world");
						market.requests().add(0, request);
						that(ExpeditionService.post(c.level(), market, new Random(1), now) == null, "the same request twice");

						c.openStall(player, stall);
						QuestService.accept(player, new QuestAcceptC2S(market.id(), request.id(), false));
						equal(0, c.count(player, Items.FILLED_MAP), "maps after accepting");
						that(c.gotMessage(player, "message.ak_trade_expansion.expedition.accepted"), "messages %s", c.messages(player));
						that(c.gotMessage(player, "message.ak_trade_expansion.expedition.enter.nether"), "how to enter is not told: %s", c.messages(player));
						QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.NOT_DONE_YET, "reporting before going gave %s",
								ServerChapterCases.questResult(c, player));
						player.closeContainer();

						// there: a map to a real fortress, once
						fake.open = true;
						ServerLevel nether = c.dimension(Level.NETHER);
						player.teleportTo(nether, 0.5, 80, 0.5, java.util.Set.of(), 0, 0, true);
						ExpeditionService.tick(c.server());
						ExpeditionService.tick(c.server());
						// The test server's worlds have no structures: the player is told so, once.
						equal(1, c.messages(player).stream().filter("message.ak_trade_expansion.expedition.none"::equals).count(), "times told that there is none");
						ExpeditionData data = ExpeditionData.get(c.server());
						long before = c.balance(player);
						ExpeditionService.entered(player, fake.world(), FORTRESS, data);
						ExpeditionService.entered(player, fake.world(), FORTRESS, data);
						equal(100L, c.balance(player) - before, "the reward of the find");
						that(market.requests().getFirst().adventure().get().done().contains(player.getUUID()), "the expedition is not done");
						ServerPlayer second = c.player(stall.south(3));
						before = c.balance(second);
						ExpeditionService.entered(second, fake.world(), FORTRESS, data);
						equal(100L, c.balance(second) - before, "the second finder's reward");
						that(!data.hasNews(second.getUUID()), "news of the second finder");
						fake.generation++;
						before = c.balance(player);
						ExpeditionService.entered(player, fake.world(), FORTRESS, data);
						equal(100L, c.balance(player) - before, "the reward in the next generation");

						// back at the market: news, and the report
						player.teleportTo(c.level(), stall.getX() + 0.5, stall.getY(), stall.getZ() + 2.5, java.util.Set.of(), 0, 0, true);
						ExpeditionService.tick(c.server());
						List<Feat> news = market.feats().stream().filter(f -> f.kind() == Feat.Kind.EXPEDITION).toList();
						same(List.of(3, 4), news.stream().map(Feat::amount).toList(), "the generations of the news");
						c.openStall(player, stall);
						c.forget(player);
						BoardService.handle(player, new BoardRequestC2S(market.id()));
						that(c.payloads(player, BoardS2C.class).getLast().feats().stream().filter(f -> f.kind() == Feat.Kind.EXPEDITION.ordinal()).count() == 2,
								"the board's news: %s", c.payloads(player, BoardS2C.class).getLast().feats());
						before = c.balance(player);
						QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
						that(ServerChapterCases.questResult(c, player) == TradeResult.SUCCESS, "the report gave %s", ServerChapterCases.questResult(c, player));
						that(c.balance(player) - before >= 500, "the reward was %d", c.balance(player) - before);
					});
				}));
		cases.add(partial("expedition_permit", List.of("69-5", "69-6"),
				"AK Spare Earth の代わりを使って：市場が遠征の許可証を売り、使うと入れた時だけ1枚減って滞在時間30分が渡り、断られた時は減らない、向こうで使うと30分延びて1枚減り、"
						+ "制限が無ければ減らない。設定を切ると（AK Spare Earth が無い時と同じ）使えず、新しい市場は許可証を売らない（本物の資源ワールドは別のテスト）",
				ctx -> {
					Fake fake = fake(ctx);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						Identifier permit = TradeExpansion.id("expedition_permit");
						that(market.good(permit) != null, "the market has no expedition permits");
						ServerCases.giveItems(player, ModItems.EXPEDITION_PERMIT, 3);
						fake.lets = false;
						ExpeditionService.usePermit(player, Expeditions.Kind.OVERWORLD);
						equal(3, c.count(player, ModItems.EXPEDITION_PERMIT), "permits after a refusal");
						fake.lets = true;
						ExpeditionService.usePermit(player, Expeditions.Kind.NETHER);
						equal(2, c.count(player, ModItems.EXPEDITION_PERMIT), "permits after entering");
						same(List.of(Expeditions.Kind.OVERWORLD, Expeditions.Kind.NETHER), fake.entered, "the worlds");
						same(List.of(), fake.extended, "the stay taken back");

						fake.open = true;
						player.teleportTo(c.dimension(Level.NETHER), 0.5, 80, 0.5, java.util.Set.of(), 0, 0, true);
						ExpeditionService.usePermit(player, Expeditions.Kind.OVERWORLD);
						same(List.of(Duration.ofMinutes(30)), fake.extended, "the stay after a permit there");
						equal(1, c.count(player, ModItems.EXPEDITION_PERMIT), "permits after staying longer");
						fake.limited = false;
						ExpeditionService.usePermit(player, Expeditions.Kind.OVERWORLD);
						equal(1, c.count(player, ModItems.EXPEDITION_PERMIT), "permits without a limit");
						that(c.gotMessage(player, "message.ak_trade_expansion.expedition.no_limit"), "messages %s", c.messages(player));

						c.config(cfg -> cfg.adventure.expeditions = false);
						that(!Expeditions.available(), "expeditions with the setting off");
						ExpeditionService.usePermit(player, Expeditions.Kind.OVERWORLD);
						equal(1, c.count(player, ModItems.EXPEDITION_PERMIT), "permits with the setting off");
						that(c.gotMessage(player, "message.ak_trade_expansion.expedition.unavailable"), "messages %s", c.messages(player));
						market.goods().remove(permit);
						com.akf.tradeexpansion.market.MarketFactory.ensureAutoGoods(c.level(), market, List.of());
						that(market.good(permit) == null, "permits for sale with the setting off");
						same(true, new TradeExpansionConfig.Adventure().expeditions, "the default");
					});
				}));
		cases.add(partial("expedition_theme", List.of("69-9", "69-10"),
				"AK Spare Earth の代わりを使って：遺跡の世代が開くと、市場イベント「遺跡の世代」が1回だけ始まってパン・松明・矢などの基準価格が上がり（1日目は一部、3日目に全部）、資源ワールドにいる人にも知らせ、"
						+ "発見の報酬が 200c になる。次の「鉱脈の世代」では鉄・銅・金・石炭が安くなるイベントが始まり、報酬は 100c に戻る。平常の世代・知らないテーマ・設定 OFF では始まらない。ふつうの日にテーマのイベントは選ばれない（本物の資源ワールドは別のテスト）",
				ctx -> {
					Fake fake = fake(ctx);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						MarketRegistry registry = MarketRegistry.get(c.server());
						registry.events().clear();
						c.atCleanUp(() -> registry.events().clear());
						// what a market deals in is drawn: these are always there for the events
						for (String name : List.of("bread", "iron_ingot")) {
							Identifier good = TradeExpansion.id(name);
							if (market.good(good) == null) market.addGood(good, new GoodState(1.0, 0, 16, MarketClock.now(c.server().overworld())));
						}
						for (String name : List.of("theme_rugged", "theme_vast", "theme_ruins", "theme_veins", "theme_gems")) {
							equal(0, MarketEvents.get(TradeExpansion.id(name)).weight(), "the daily weight of " + name);
						}
						ExpeditionService.tick(c.server());
						equal(0, registry.events().size(), "events before a world is made");
						fake.open = true;
						ExpeditionService.tick(c.server());
						fake.generation++;
						fake.theme = "no_such_theme";
						ExpeditionService.tick(c.server());
						fake.generation++;
						fake.theme = "ruins";
						c.config(cfg -> cfg.adventure.expeditionThemeEvents = false);
						ExpeditionService.tick(c.server());
						equal(0, registry.events().size(), "events of an ordinary world, an unknown theme and with the setting off");
						c.config(cfg -> cfg.adventure.expeditionThemeEvents = true);

						fake.generation++;
						player.teleportTo(c.dimension(Level.NETHER), 0.5, 80, 0.5, java.util.Set.of(), 0, 0, true);
						ExpeditionService.tick(c.server());
						ExpeditionService.tick(c.server());
						equal(1, registry.events().size(), "events of the ruins");
						MarketEvent event = registry.events().getFirst();
						same(TradeExpansion.id("theme_ruins"), event.event(), "the event");
						that(event.multiplier() >= 1.3 && event.multiplier() <= 1.5 && event.days() >= 5 && event.days() <= 8, "the event %s", event);
						equal(1, c.messages(player).stream().filter("message.ak_trade_expansion.event.start"::equals).count(), "times the player there was told");
						Market center = registry.get(event.market());
						Identifier good = event.goods().getFirst();
						double first = EventService.multiplier(registry, center, event, good, event.startDay());
						double full = EventService.multiplier(registry, center, event, good, event.startDay() + 2);
						that(first > 1 && first < full && Math.abs(full - event.multiplier()) < 1e-9, "the multipliers %s and %s of %s", first, full, event);

						long before = c.balance(player);
						ExpeditionService.entered(player, fake.world(), FORTRESS, ExpeditionData.get(c.server()));
						equal(200L, c.balance(player) - before, "the reward of a find in the ruins");

						fake.generation++;
						fake.theme = "veins";
						ExpeditionService.tick(c.server());
						equal(2, registry.events().size(), "events with the veins");
						MarketEvent veins = registry.events().getLast();
						same(TradeExpansion.id("theme_veins"), veins.event(), "the event of the veins");
						that(veins.multiplier() >= 0.65 && veins.multiplier() <= 0.8, "the event %s", veins);
						before = c.balance(player);
						ExpeditionService.entered(player, fake.world(), FORTRESS, ExpeditionData.get(c.server()));
						equal(100L, c.balance(player) - before, "the reward of a find in the veins");
					});
				}));
		cases.add(partial("expedition_camp", List.of("69-12", "69-13", "69-14", "69-15"),
				"AK Spare Earth の代わりを使って：資源ネザーに見立てたネザーを市場を作らない次元にしたまま、最初に入った人の近くに屋台・商人・焚き火の野営地が1つできて場所をチャットで知らせ（2人目にも1回、設定 OFF では作らない）、"
						+ "屋台でも商人でも画面が開く。補給品（パン）は 1.4 倍で買え、鉄は買えずに 0.7 倍で売れる。依頼・掘り出し物・品不足は無く、雇えず、価格メモ・取引した市場の数に入らず、市場イベントの中心にならず、壊せず、名前も変えられない。"
						+ "次の世代になると市場が消えて新しい野営地ができ、世界が閉じた時・AK Spare Earth が無い時も消える（本物の資源ワールドは別のテスト）",
				ctx -> {
					Fake fake = fake(ctx);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						MarketRegistry registry = MarketRegistry.get(c.server());
						ServerLevel nether = c.dimension(Level.NETHER);
						c.config(cfg -> cfg.market.excludedDimensions = new ArrayList<>(List.of("minecraft:the_nether")));
						c.atCleanUp(() -> camps(registry).forEach(m -> registry.remove(m.id())));
						BlockPos room = new BlockPos(stall.getX(), 80, stall.getZ());
						c.floor(nether, room);
						fake.open = true;
						BlockPos corner = room.offset(-9, 0, 0);
						player.teleportTo(nether, corner.getX() + 0.5, corner.getY(), corner.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
						ServerDimensionCases.whenLoaded(c, nether, room, 6000, d -> { // a trader set up before the entities there are loaded is lost
							ExpeditionService.tick(c.server());
							equal(0, camps(registry).size(), "camps with the setting off");
							c.config(cfg -> cfg.adventure.expeditionCamp = true);
							ExpeditionService.tick(c.server());
							ExpeditionService.tick(c.server());
							equal(1, camps(registry).size(), "camps after the first player came");
							Market camp = camps(registry).getFirst();
							equal(1, told(c, player), "times the player was told");
							ServerPlayer second = c.player(nether, corner);
							ExpeditionService.tick(c.server());
							ExpeditionService.tick(c.server());
							equal(1, told(c, second), "times the second player was told");
							BlockPos at = camp.center();
							that(at.distManhattan(corner) >= 6 && at.distManhattan(corner) <= 40, "the camp at %s, the player at %s", at, corner);
							that(c.isStall(nether, at), "no stall at the camp");
							var near = new net.minecraft.world.phys.AABB(at).inflate(4);
							that(BlockPos.betweenClosedStream(near).anyMatch(p -> nether.getBlockState(p).is(net.minecraft.world.level.block.Blocks.CAMPFIRE)), "no campfire");
							List<com.akf.tradeexpansion.entity.TraderEntity> traders = nether.getEntitiesOfClass(com.akf.tradeexpansion.entity.TraderEntity.class, near);
							equal(1, traders.size(), "traders at the camp");
							that(!c.gotMessage(player, "message.ak_trade_expansion.stall_excluded_dimension"), "messages %s", c.messages(player));

							// the trader and the stall both open the screen, though there are no markets here
							player.teleportTo(nether, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
							c.emptyHand(player);
							traders.getFirst().interact(player, net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.phys.Vec3.ZERO);
							that(player.containerMenu instanceof com.akf.tradeexpansion.menu.MarketMenu, "the trader did not open the screen");
							player.closeContainer();
							c.forget(player);
							that(((com.akf.tradeexpansion.block.MarketStallBlockEntity) nether.getBlockEntity(at)).resolveMarket(nether).market() == camp, "the stall's market");
							com.akf.tradeexpansion.market.MarketAccess.open(player, nether, camp, (com.akf.tradeexpansion.block.MarketStallBlockEntity) nether.getBlockEntity(at));
							same(com.akf.tradeexpansion.market.Frontier.CAMP, c.lastSnapshot(player).frontier(), "the snapshot's mark");

							// its prices
							Identifier bread = TradeExpansion.id("bread"), iron = TradeExpansion.id("iron_ingot"), permit = TradeExpansion.id("expedition_permit");
							for (Identifier id : List.of(bread, iron)) camp.good(id).setPressure(0);
							ratio(1.4, camp, bread);
							ratio(1.4, camp, permit);
							ratio(0.7, camp, iron);
							that(camp.good(TradeExpansion.id("emerald_coin")) != null, "no emerald coins");
							c.giveMoney(player, 1000);
							c.trade(player, camp, bread, true, 2);
							same(TradeResult.SUCCESS, c.lastTradeResult(player), "buying bread");
							c.trade(player, camp, iron, true, 1);
							that(c.lastTradeResult(player) != TradeResult.SUCCESS, "a camp sold iron");
							ServerCases.giveItems(player, Items.IRON_INGOT, 2);
							c.trade(player, camp, iron, false, 2);
							same(TradeResult.SUCCESS, c.lastTradeResult(player), "selling iron");

							// none of what a village does
							equal(0, camp.requests().size() + camp.specials().size() + camp.shortages().size() + camp.trends().size(), "requests, specials, shortages and trends");
							same(TradeResult.NOT_AVAILABLE, ServerChapterCases.staff(c, player, camp, StaffRequestC2S.Action.HIRE_CLERK, 0, iron, 0, 0, 0, 0, 0, false), "hiring");
							that(!com.akf.tradeexpansion.notebook.LedgerService.knownMarkets(player).contains(camp.id()), "the camp is in the notebook");
							that(!com.akf.tradeexpansion.market.MarketNames.canRename(player, camp), "the camp can be renamed");
							registry.events().clear();
							c.atCleanUp(() -> registry.events().clear());
							registry.remove(market.id());
							that(EventService.startNow(c.server().overworld(), registry, TradeExpansion.id("theme_ruins"), null, c.now()) == null
									|| registry.events().getLast().market() != camp.id(), "an event around the camp");
							player.closeContainer();
							that(!player.gameMode.destroyBlock(at) && c.isStall(nether, at), "the camp's stall was broken");

							// gone with its generation; another in the next, not on the first one's place
							player.teleportTo(nether, corner.getX() + 0.5, corner.getY(), corner.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
							c.floor(nether, room);
							fake.generation++;
							ExpeditionService.tick(c.server());
							equal(1, camps(registry).size(), "camps in the next generation");
							that(registry.get(camp.id()) == null, "the old camp is still there");
							fake.open = false;
							ExpeditionService.tick(c.server());
							equal(0, camps(registry).size(), "camps after the world was closed");
							fake.open = true;
							fake.generation++;
							c.floor(nether, room);
							ExpeditionService.tick(c.server());
							equal(1, camps(registry).size(), "camps in the third generation");
							Expeditions.replaceBridge(null);
							ExpeditionService.tick(c.server());
							equal(0, camps(registry).size(), "camps without AK Spare Earth");
						});
					});
				}));
		cases.add(partial("expedition_recovery", List.of("69-17", "69-18", "69-19", "69-20"),
				"AK Spare Earth の代わりを使って：資源ネザーに見立てたネザーで、保険証を2枚持って死ぬと何も落ちず（防具・左手の物も）、保険証は1枚だけ減り、復活すると知らせが出て、市場で無料で全部受け取れる（2回は受け取れない、設定 OFF・AK Spare Earth なしでも受け取れる）。"
						+ "保険証なしで死ぬと今までどおり落ち、回収を頼むと残っている物だけが地面から消えて預かりになり（近くにあった他の物は取らない）、手数料は基本料＋値打ちの割合、所持金が足りない・金額が違う時は受け取れない。自分で拾った時・世代が変わった時は請求が消える。"
						+ "ふつうの次元・設定 OFF・keepInventory では何も変わらない（遠くの読み込まれていない所の回収は本物の資源ワールドのテスト）",
				ctx -> {
					Fake fake = fake(ctx);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						RecoveryData data = RecoveryData.get(c.server());
						data.clear();
						c.atCleanUp(data::clear);
						ServerLevel nether = c.dimension(Level.NETHER);
						BlockPos room = new BlockPos(stall.getX(), 80, stall.getZ());
						c.floor(nether, room);
						// The player leaves for the market and is back within a tick: without this the chunk may be let go meanwhile,
						// and the things dropped there are not found.
						nether.setChunkForced(room.getX() >> 4, room.getZ() >> 4, true);
						c.atCleanUp(() -> nether.setChunkForced(room.getX() >> 4, room.getZ() >> 4, false));
						c.atCleanUp(() -> lying(nether, room).forEach(net.minecraft.world.entity.Entity::discard));
						fake.open = true;
						to(player, nether, room);
						c.later(ServerCases.SETTLE, d -> { // the chunks there have loaded
							// insured
							c.emptyInventory(player);
							player.getInventory().setItem(3, new ItemStack(ModItems.EXPEDITION_INSURANCE, 2));
							player.getInventory().setItem(20, new ItemStack(Items.DIAMOND, 5));
							player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
							player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
							ServerChapterCases.clientLoaded(player); // a test player is invulnerable until then
							player.hasChangedDimension(); // nor does it say that it arrived
							player.kill(nether);
							that(player.isDeadOrDying(), "the player did not die");
							equal(0, lying(nether, room).size(), "things on the ground after an insured death");
							ServerPlayer back = c.respawn(player);
							that(c.gotMessage(back, "message.ak_trade_expansion.recovery.insured"), "messages %s", c.messages(back));
							equal(0, c.count(back, Items.DIAMOND), "diamonds after respawning");
							c.config(cfg -> cfg.adventure.recovery = false);
							Expeditions.replaceBridge(null);
							at(c, back, stall);
							RecoveryView view = c.lastSnapshot(back).recovery().orElse(null);
							that(view != null && view.kept() && view.items() == 8 && view.fee() == 0, "the row is %s", view);
same(TradeResult.SUCCESS, recover(c, back, market, view), "receiving");
							same(TradeResult.NOT_AVAILABLE, recover(c, back, market, view), "receiving twice");
							equal(5, c.count(back, Items.DIAMOND), "diamonds received");
							equal(1, c.count(back, Items.IRON_HELMET), "helmets received");
							equal(1, c.count(back, Items.SHIELD), "shields received");
							equal(1, c.count(back, ModItems.EXPEDITION_INSURANCE), "insurances left");
							back.closeContainer();

							// nothing with the setting off, in another dimension, or with keepInventory
							Expeditions.replaceBridge(fake);
							ServerPlayer off = die(c, back, nether, room, Items.DIAMOND, 1, true);
							equal(0, data.all().size(), "claims with the setting off");
							equal(2, lying(nether, room).size(), "stacks on the ground with the setting off");
							clear(nether, room);
							c.config(cfg -> cfg.adventure.recovery = true);
							ServerPlayer home = die(c, off, c.level(), stall.above(2), Items.DIAMOND, 1, true);
							equal(0, data.all().size(), "claims after a death at home");
							clear(c.level(), stall);
							var rules = nether.getGameRules();
							rules.set(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY, true, c.server());
							ServerPlayer keeper;
							try {
								keeper = die(c, home, nether, room, Items.DIAMOND, 1, true);
							} finally {
								rules.set(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY, false, c.server());
							}
							equal(0, data.all().size(), "claims with keepInventory");
							equal(1, c.count(keeper, ModItems.EXPEDITION_INSURANCE), "insurances with keepInventory");

							// not insured: fetched for a fee, only what is still there
							var stranger = new net.minecraft.world.entity.item.ItemEntity(nether, room.getX() + 0.5, room.getY(), room.getZ() + 0.5, new ItemStack(Items.EMERALD, 7));
							nether.addFreshEntity(stranger);
							c.emptyInventory(keeper);
							keeper.getInventory().setItem(5, new ItemStack(Items.IRON_INGOT, 10));
							ServerPlayer loser = die(c, keeper, nether, room, Items.DIAMOND, 10, false);
							that(c.gotMessage(loser, "message.ak_trade_expansion.recovery.lost"), "messages %s", c.messages(loser));
							equal(3, lying(nether, room).size(), "stacks on the ground");
							at(c, loser, stall);
							view = c.lastSnapshot(loser).recovery().orElse(null);
							long both = fee(c, 10, 10);
							that(view != null && !view.kept() && !view.searching() && view.items() == 20 && view.fee() == both, "the row is %s, the fee %d", view, both);
							lying(nether, room).stream().filter(i -> i.getItem().is(Items.IRON_INGOT)).forEach(net.minecraft.world.entity.Entity::discard);
							same(TradeResult.PRICE_CHANGED, recover(c, loser, market, new RecoveryView(false, false, 20, both + 1, List.of())), "another fee");
							c.giveMoney(loser, both);
							same(TradeResult.SUCCESS, recover(c, loser, market, view), "asking for the search");
							equal(both, c.balance(loser), "money after asking");
							that(c.lastSnapshot(loser).recovery().get().searching(), "no search");
							same(TradeResult.NOT_AVAILABLE, recover(c, loser, market, view), "asking twice");
							c.later(60, e -> { // the chunks around load for the search
								ExpeditionService.tick(c.server());
								List<net.minecraft.world.entity.item.ItemEntity> left = lying(nether, room);
								that(left.size() == 1 && left.getFirst().getItem().is(Items.EMERALD), "%d stacks on the ground after the search", left.size());
								that(c.gotMessage(loser, "message.ak_trade_expansion.recovery.fetched"), "messages %s", c.messages(loser));
								RecoveryView found = c.lastSnapshot(loser).recovery().orElse(null);
								long diamonds = fee(c, 10, 0);
								that(found != null && found.kept() && found.items() == 10 && found.fee() == diamonds, "the row is %s, the fee %d", found, diamonds);
								// the world made anew does not touch what he has
								fake.generation++;
								ExpeditionService.tick(c.server());
								c.emptyInventory(loser);
								same(TradeResult.INSUFFICIENT_FUNDS, recover(c, loser, market, found), "receiving without money");
								equal(1, data.all().size(), "claims after failing to pay");
								c.giveMoney(loser, diamonds + 5);
								same(TradeResult.SUCCESS, recover(c, loser, market, found), "receiving what was fetched");
								equal(5, c.balance(loser), "money left");
								equal(10, c.count(loser, Items.DIAMOND), "diamonds fetched");
								that(c.lastSnapshot(loser).recovery().isEmpty(), "the row is still there");
								loser.closeContainer();
								clear(nether, room);

								// picked up by oneself, or gone with the world
								ServerPlayer next = die(c, loser, nether, room, Items.DIAMOND, 3, false);
								equal(1, data.all().size(), "claims after another death");
								ExpeditionService.tick(c.server());
								equal(1, data.all().size(), "claims while the things lie there");
								clear(nether, room);
								ExpeditionService.tick(c.server());
								equal(0, data.all().size(), "claims after picking everything up");
								next = die(c, next, nether, room, Items.DIAMOND, 3, false);
								fake.generation++;
								c.forget(next);
								ExpeditionService.tick(c.server());
								equal(0, data.all().size(), "claims in the next generation");
								that(c.gotMessage(next, "message.ak_trade_expansion.recovery.gone"), "messages %s", c.messages(next));
							});
						});
					});
				}));
		cases.add(partial("expedition_explorer", List.of("69-22", "69-23", "69-24"),
				"AK Spare Earth の代わりを使って：ネザーを資源ネザーに見立て、要塞を今の世代に置くと、探検家の行き先に「資源ネザーのネザー要塞」（距離・作り直されるまでの時間・給金 1.5 倍）が出て、雇うと給金 150c を払って出かけ、品を持ち帰り、遺物の出土の記録が資源ネザーの場所になる。"
						+ "遺跡の世代では宝箱の回数が1回増える。途中で世代が変わると手ぶらで帰り、けがはせず、新しい世代に要塞が無ければ「行ける遺跡なし」で待って、できるとまた出かける。世界が無い時・入れない設定・設定 OFF・AK Spare Earth なしでは一覧に出ず雇えない（本物の世界で遺跡を探す所は別のテスト）",
				ctx -> {
					Fake fake = fake(ctx);
					ctx.config(cfg -> {
						cfg.adventure.provenance = true;
						cfg.staff.quitChance = 0;
						cfg.staff.explorerHireFee = 0;
						cfg.staff.explorerFeePerDay = 100;
						cfg.staff.explorerProvisionsPerDay = 0;
						cfg.staff.explorerMaxFinds = 270;
						cfg.staff.explorerNearby = true;
						cfg.staff.explorerSites = new ArrayList<>(List.of("minecraft:fortress|minecraft:chests/desert_pyramid|8|1.0|1.0|minecraft:nether_bricks"));
					});
					StaffTrading.resetDaily();
					ExplorerSites.clear();
					ctx.atCleanUp(ExplorerSites::clear);
					ServerChapterCases.markets(ctx, new int[] {0}, (c, player, m) -> {
						Market market = m.getFirst();
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 10_000);
						// no world yet: only the normal site
						equal(1, sites(c, player, market).size(), "sites without a resource world");
						same(TradeResult.NOT_AVAILABLE, explorer(c, player, market, StaffRequestC2S.Action.HIRE_EXPLORER, 0, NETHER_FORTRESS, 0), "hiring without a world");
						fake.open = true;
						fake.expiresAt = System.currentTimeMillis() + 90 * 60_000 + 30_000;
						equal(StaffS2C.Site.SEARCHING, sites(c, player, market).getLast().distance(), "the distance before searching");
						same(TradeResult.NOT_AVAILABLE, explorer(c, player, market, StaffRequestC2S.Action.HIRE_EXPLORER, 0, NETHER_FORTRESS, 0), "hiring without a fortress there");
						equal(1, sites(c, player, market).size(), "sites while the world has no fortress");
						BlockPos ruin = new BlockPos(320, 60, -480);
						ExplorerSites.set(fake.world(), NETHER_FORTRESS, Optional.of(new ExplorerSites.Place(Level.NETHER, ruin, 577)));
						fake.enabled = false;
						equal(1, sites(c, player, market).size(), "sites while nobody may enter");
						fake.enabled = true;
						c.config(cfg -> cfg.staff.explorerExpeditions = false);
						equal(1, sites(c, player, market).size(), "sites with the setting off");
						c.config(cfg -> cfg.staff.explorerExpeditions = true);
						List<StaffS2C.Site> sites = sites(c, player, market);
						equal(2, sites.size(), "sites with a fortress in this generation");
						StaffS2C.Site there = sites.getLast();
						that(there.site().equals(NETHER_FORTRESS) && there.distance() == 577 && there.fee() == 150 && there.rolls() == 8 && there.minutesLeft() == 90,
								"the site in the resource Nether: %s", there);
						equal(0, sites.getFirst().minutesLeft(), "minutes left of a normal site");
						fake.theme = "ruins";
						equal(9, sites(c, player, market).getLast().rolls(), "chests in a world of the ruins");
						fake.theme = "normal";

						// there and back
						same(TradeResult.SUCCESS, explorer(c, player, market, StaffRequestC2S.Action.HIRE_EXPLORER, 0, NETHER_FORTRESS, 0), "hiring");
						int id = ServerChapterCases.only(c, player, market).id();
						explorer(c, player, market, StaffRequestC2S.Action.DEPOSIT_MONEY, id, NETHER_FORTRESS, 5_000);
						c.command(player, "aktradeex staff hurry");
						StaffS2C.View e = ServerChapterCases.only(c, player, market);
						equal(Employee.Phase.OUTBOUND.ordinal(), e.phase(), "phase after setting out");
						equal(150, e.wages(), "the pay taken");
						c.command(player, "aktradeex staff hurry"); // back, and out again at once
						e = ServerChapterCases.only(c, player, market);
						that(e.stock() > 0 && e.lost() == 0 && logged(e, "explore_found"), "finds %d, failed %d", e.stock(), e.lost());
						int relics = 0;
						for (int i = 0; i < 6 && relics == 0; i++) {
							for (Employee held : MarketRegistry.get(c.server()).employees()) {
								if (held.id() != id) continue;
								for (ItemStack s : held.finds()) {
									var p = s.get(com.akf.tradeexpansion.registry.ModDataComponents.PROVENANCE);
									if (p == null) continue;
									relics++;
									that(p.site().equals(FORTRESS) && p.dimension().equals(Level.NETHER) && p.x() == ruin.getX() && p.z() == ruin.getZ(), "provenance %s", p);
								}
							}
							if (relics == 0) c.command(player, "aktradeex staff hurry");
						}
						that(relics > 0, "no relic with a provenance");

						// the world is made anew on the way: empty-handed, not hurt; the next one has no fortress
						e = ServerChapterCases.only(c, player, market);
						equal(Employee.Phase.OUTBOUND.ordinal(), e.phase(), "phase before the world goes");
						int finds = e.stock();
						fake.generation++;
						c.forget(player);
						c.command(player, "aktradeex staff hurry");
						that(c.gotMessage(player, "staff.ak_trade_expansion.chat"), "the owner was not told: %s", c.messages(player));
						c.command(player, "aktradeex staff hurry");
						e = ServerChapterCases.only(c, player, market);
						that(logged(e, "explore_world_gone"), "no log line of the world made anew");
						equal(finds, e.stock(), "finds after the world was made anew");
						equal(1, e.lost(), "failed expeditions");
						equal(Employee.Phase.HOME.ordinal(), e.phase(), "phase without a fortress");
						equal(Employee.Status.NO_SITE.ordinal(), e.status(), "status without a fortress");
						long wages = e.wages();
						c.command(player, "aktradeex staff hurry");
						equal(wages, ServerChapterCases.only(c, player, market).wages(), "pay while it waits");
						ExplorerSites.set(fake.world(), NETHER_FORTRESS, Optional.of(new ExplorerSites.Place(Level.NETHER, ruin, 577)));
						c.command(player, "aktradeex staff hurry");
						equal(Employee.Phase.OUTBOUND.ordinal(), ServerChapterCases.only(c, player, market).phase(), "phase when a later world has a fortress");
						// without AK Spare Earth
						Expeditions.replaceBridge(null);
						c.command(player, "aktradeex staff hurry");
						c.command(player, "aktradeex staff hurry");
						e = ServerChapterCases.only(c, player, market);
						equal(2, e.lost(), "failed expeditions without AK Spare Earth");
						equal(Employee.Status.NO_SITE.ordinal(), e.status(), "status without AK Spare Earth");
						equal(1, sites(c, player, market).size(), "sites without AK Spare Earth");
						same(TradeResult.NOT_AVAILABLE, explorer(c, player, market, StaffRequestC2S.Action.CHANGE, id, NETHER_FORTRESS, 0), "sending it there without AK Spare Earth");
					});
				}));
		return cases;
	}

	private static final Identifier NETHER_FORTRESS = Explorers.expedition(Expeditions.Kind.NETHER, FORTRESS);

	private static List<StaffS2C.Site> sites(ServerCtx c, ServerPlayer player, Market market) {
		c.forget(player);
		StaffRequests.handle(player, new StaffRequestC2S(market.id(), StaffRequestC2S.Action.LIST, 0, Employee.AUTO, 0, 1, 0, 0, 0, false));
		return c.payloads(player, StaffS2C.class).getLast().sites();
	}

	private static TradeResult explorer(ServerCtx c, ServerPlayer player, Market market, StaffRequestC2S.Action action, int id, Identifier site, long money) {
		return ServerChapterCases.staff(c, player, market, action, id, site, action == StaffRequestC2S.Action.HIRE_EXPLORER ? -1 : 0, 0, 0, 0, money, false);
	}

	private static boolean logged(StaffS2C.View e, String key) {
		return e.log().stream().anyMatch(l -> l.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
				&& t.getKey().equals("staff.ak_trade_expansion.log." + key));
	}

	private static void to(ServerPlayer player, ServerLevel level, BlockPos at) {
		player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
	}

	/** Dies at {@code at} with {@code n} of {@code item} (and an insurance); returns the respawned player. */
	private static ServerPlayer die(ServerCtx c, ServerPlayer player, ServerLevel level, BlockPos at, net.minecraft.world.item.Item item, int n, boolean insured)
			throws ReflectiveOperationException {
		to(player, level, at);
		if (insured) c.emptyInventory(player);
		player.getInventory().setItem(20, new ItemStack(item, n));
		player.getInventory().setItem(21, insured ? new ItemStack(ModItems.EXPEDITION_INSURANCE) : ItemStack.EMPTY);
		ServerChapterCases.clientLoaded(player);
		player.hasChangedDimension(); // nor does it say that it arrived
		player.kill(level);
		that(player.isDeadOrDying(), "the player did not die");
		return c.respawn(player);
	}

	private static List<net.minecraft.world.entity.item.ItemEntity> lying(ServerLevel level, BlockPos at) {
		return level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(8), e -> e.isAlive());
	}

	private static void clear(ServerLevel level, BlockPos at) {
		lying(level, at).forEach(net.minecraft.world.entity.Entity::discard);
	}

	/** Puts {@code player} at the stall with its screen open. */
	private static void at(ServerCtx c, ServerPlayer player, BlockPos stall) {
		to(player, c.level(), stall.south(2));
		c.openStall(player, stall);
	}

	private static TradeResult recover(ServerCtx c, ServerPlayer player, Market market, RecoveryView view) {
		RecoveryService.handle(player, new RecoverC2S(market.id(), view.kept(), view.fee(), false));
		return ServerChapterCases.questResult(c, player);
	}

	/** The fee of the design: 50 and a fifth of the base prices, at most 1000. */
	private static long fee(ServerCtx c, int diamonds, int iron) {
		double value = diamonds * com.akf.tradeexpansion.data.GoodsCatalog.get(TradeExpansion.id("diamond")).basePrice()
				+ iron * com.akf.tradeexpansion.data.GoodsCatalog.get(TradeExpansion.id("iron_ingot")).basePrice();
		return (long) Math.min(1000, Math.ceil(50 + value * 0.2 - 1e-9));
	}

	private static List<Market> camps(MarketRegistry registry) {
		return registry.all().stream().filter(Market::isCamp).toList();
	}

	private static long told(ServerCtx c, ServerPlayer player) {
		return c.messages(player).stream().filter("message.ak_trade_expansion.expedition.camp"::equals).count();
	}

	/** The base price of {@code id} at {@code camp} against the goods' own, without the market's jitter. */
	private static void ratio(double expected, Market camp, Identifier id) {
		double ratio = camp.params(id).basePrice() / camp.good(id).priceFactor() / com.akf.tradeexpansion.data.GoodsCatalog.get(id).basePrice();
		that(Math.abs(ratio - expected) < 1e-6, "the price of %s is multiplied by %s, not %s", id, ratio, expected);
	}
}
