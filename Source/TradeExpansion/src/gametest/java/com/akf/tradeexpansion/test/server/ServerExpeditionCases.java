package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.adventure.ExpeditionData;
import com.akf.tradeexpansion.adventure.ExpeditionService;
import com.akf.tradeexpansion.adventure.Feat;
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
import com.akf.tradeexpansion.network.QuestAcceptC2S;
import com.akf.tradeexpansion.network.QuestDeliverC2S;
import com.akf.tradeexpansion.quest.QuestService;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
		final List<Duration> extended = new ArrayList<>();
		final List<Expeditions.Kind> entered = new ArrayList<>();

		Expeditions.World world() {
			return new Expeditions.World(Expeditions.Kind.NETHER, Level.NETHER, enabled, open, generation, theme);
		}

		@Override
		public Optional<Expeditions.World> world(MinecraftServer server, Expeditions.Kind kind) {
			return kind == Expeditions.Kind.NETHER ? Optional.of(world()) : Optional.empty();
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
				"AK Spare Earth の代わりにネザーを資源ネザーに見立てて：遠征の依頼が作られ（入れない設定なら作られない、同じ物は2つ作られない）、受けると地図は無くチャットだけ、向こうに入ると"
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
		return cases;
	}
}
