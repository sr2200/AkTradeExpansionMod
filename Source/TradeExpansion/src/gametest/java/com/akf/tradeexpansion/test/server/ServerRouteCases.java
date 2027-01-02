package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.board.BoardService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.MintService;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.RailService;
import com.akf.tradeexpansion.market.SignpostHint;
import com.akf.tradeexpansion.market.TradeRoutes;
import com.akf.tradeexpansion.network.BoardRequestC2S;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.MintRequestC2S;
import com.akf.tradeexpansion.network.MintResultS2C;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.buildAndComplete;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.builder;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.town;

/** Server cases of chapter 37 (the mint), 38 (trade routes of signposts) and 48 (railways). */
final class ServerRouteCases {
	private ServerRouteCases() {
	}

	private static final Identifier MINT = TradeExpansion.id("mint");
	private static final net.minecraft.world.item.Item COPPER_BLOCK = MintService.METALS.get(0).block();

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		mint(cases);
		routes(cases);
		hub(cases);
		signpostDistance(cases);
		railways(cases);
		return cases;
	}

	// ---- 37. the mint

	private static void mint(List<ServerCase> cases) {
		cases.add(partial("mint_coins", List.of("37-2", "37-3", "37-4", "37-5"),
				"鋳造所の無い村では鋳造できず（NO_MINT）、鋳造所が建つと銅ブロック9個ずつが 96c 分のコインになり（2回で 192c、ブロックが18個減る）、"
						+ "持っている数より多い・65回以上の鋳造は断られて何も減らず、鉄ブロックは既定では「設定で無効」・鉄の鋳造を ON にすると9個で 960c、"
						+ "倍率を 2 にすると銅ブロック9個で 128c になること。看板が両替タブを開く種類であること（画面のボタンと表示は見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					ServerDevelopmentCases.ensureOpen(c, player, market);
					c.emptyInventory(player);
					ServerCases.giveItems(player, COPPER_BLOCK, 20);
					is(TradeResult.NO_MINT, mint(c, player, market, 0, 1).result(), "minting without a mint");
					equal(20, c.count(player, COPPER_BLOCK), "copper blocks after the refused minting");
					that(!c.lastSnapshot(player).mint().built(), "the snapshot shows a mint before it was built");

					buildAndComplete(c, player, market, MINT);
					is("exchange", FacilityKind.MINT.tab(), "tab the mint's sign opens");
					c.forget(player);
					player.closeContainer();
					ServerDevelopmentCases.ensureOpen(c, player, market);
					MarketSnapshotS2C.MintView view = c.lastSnapshot(player).mint();
					that(view.built() && view.options().size() == 2, "mint in the snapshot: %s", view);
					equal(96L, view.options().get(0).value(), "copper: value of 9 blocks");
					that(view.options().get(0).enabled() && !view.options().get(1).enabled(), "copper on and iron off by default: %s", view.options());

					long before = c.balance(player);
					MintResultS2C r = mint(c, player, market, 0, 2);
					is(TradeResult.SUCCESS, r.result(), "minting 2 × 9 copper blocks");
					equal(192L, r.value(), "value minted");
					equal(2, c.count(player, COPPER_BLOCK), "copper blocks left");
					equal(before + 192, c.balance(player), "money after minting");

					is(TradeResult.INSUFFICIENT_ITEMS, mint(c, player, market, 0, 1).result(), "minting with 2 blocks");
					is(TradeResult.INVALID_REQUEST, mint(c, player, market, 0, MintService.MAX_BATCHES + 1).result(), "65 mintings");
					is(TradeResult.INVALID_REQUEST, mint(c, player, market, 2, 1).result(), "an unknown metal");
					equal(2, c.count(player, COPPER_BLOCK), "copper blocks after the refused mintings");

					ServerCases.giveItems(player, Items.IRON_BLOCK, 9);
					is(TradeResult.MINTING_DISABLED, mint(c, player, market, 1, 1).result(), "iron minting by default");
					equal(9, c.count(player, Items.IRON_BLOCK), "iron blocks after the refused minting");
					c.config(cfg -> cfg.currency.allowIronMinting = true);
					before = c.balance(player);
					r = mint(c, player, market, 1, 1);
					is(TradeResult.SUCCESS, r.result(), "iron minting turned on");
					equal(960L, r.value(), "iron: value of 9 blocks");
					equal(0, c.count(player, Items.IRON_BLOCK), "iron blocks left");
					equal(before + 960, c.balance(player), "money after minting iron");

					c.config(cfg -> cfg.development.mintValueMultiplier = 2.0);
					ServerCases.giveItems(player, COPPER_BLOCK, 7);
					r = mint(c, player, market, 0, 1);
					equal(128L, r.value(), "copper with the multiplier 2");

					// The sign gone, the mint does not work any more.
					player.closeContainer();
					that(ServerDevelopmentCases.breakBlock(player, market.facilities().get(MINT).core()), "the mint's sign could not be broken");
					ServerDevelopmentCases.ensureOpen(c, player, market);
					ServerCases.giveItems(player, COPPER_BLOCK, 9);
					is(TradeResult.NO_MINT, mint(c, player, market, 0, 1).result(), "minting after the sign was broken");
				})));
	}

	private static MintResultS2C mint(ServerCtx c, ServerPlayer player, Market market, int metal, int batches) {
		int before = c.payloads(player, MintResultS2C.class).size();
		MintService.handle(player, new MintRequestC2S(market.id(), metal, batches));
		List<MintResultS2C> results = c.payloads(player, MintResultS2C.class);
		that(results.size() > before, "no answer to the minting");
		return results.getLast();
	}

	// ---- 38. trade routes

	private static void routes(List<ServerCase> cases) {
		cases.add(partial("signpost_route", List.of("38-2", "38-3", "38-4", "38-5", "38-6", "38-7", "49-1", "49-3"),
				"2つの市場（600ブロック、遠い方の端を 400 にした設定で連動 0%）の間に60ブロックおきに道標を並べると、最後の1本で「交易路ができました」と出て進捗「道をつなぐ」が付き、"
						+ "Aで売った相場の変化の 50% がBに伝わり、Aの掲示板に（半径 512 より遠い）Bが道の交易路（50%）つきで出て、道標の右クリックで道標の数・市場・交易路が出て、market info に相手が出て、保存データを書き出して読み直しても道標が残り、"
						+ "上限を 0 にすると「上限を超える」と出てつながらず、途中の道標を壊すとBに伝わらなくなること（道標は1本だけ実際に置き、ほかは保存データに登録した。道の見た目・音は見ていない）",
				ctx -> {
					ctx.config(cfg -> cfg.distance.farRadius = 400);
					ServerChapterCases.markets(ctx, new int[] {0, 600}, (c, player, m) -> {
						Market a = m.get(0), b = m.get(1);
						MarketRegistry registry = c.registry();
						Identifier good = ServerChapterCases.shared(c, a, 0, 64, b);
						that(TradeRoutes.partners(registry, a).isEmpty(), "a route before any signpost");
						// One real signpost by A (placed by the player), the rest recorded straight away (their chunks need not be loaded).
						BlockPos first = a.center().east(40).south(3);
						c.floor(first);
						player.closeContainer();
						c.emptyHand(player);
						player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModBlocks.SIGNPOST.asItem()));
						c.click(player, first.below(), Direction.UP);
						that(c.level().getBlockState(first).is(ModBlocks.SIGNPOST), "the signpost was not placed");
						that(registry.signposts(c.level().dimension()).contains(first), "the placed signpost was not recorded");
						that(c.gotMessage(player, "message.ak_trade_expansion.route.hint"), "placing a lone signpost did not explain the road");
						for (int x = 100; x <= 580; x += 60) {
							c.forget(player);
							TradeRoutes.onPlaced(c.level(), a.center().east(x), player);
						}
						that(c.gotMessage(player, "message.ak_trade_expansion.route.opened"), "the last signpost did not open a route");
						is(List.of(b), TradeRoutes.partners(registry, a), "partners of A");
						ServerAdvancementCases.done(c, player, "trade_route", "after opening a trade route"); // 49-3

						// Right-click: the road and its route.
						c.forget(player);
						c.emptyHand(player);
						c.click(player, first, Direction.SOUTH);
						that(c.gotMessage(player, "message.ak_trade_expansion.route.header"), "right-click: no header");
						that(c.gotMessage(player, "message.ak_trade_expansion.route.route"), "right-click: no route");
						c.forget(player);
						c.commandShown(player, "aktradeex market info");
						that(c.messages(player).stream().anyMatch(s -> s.contains("route ↔")), "market info lists no route: %s", c.messages(player));

						// Half of the change at A reaches B, 600 blocks away (beyond the far radius).
						ServerChapterCases.openAt(c, player, m, 0);
						// 49-1: the board lists B (beyond board.radius 512) with the road
						boardRoute(c, player, a, b, false, 50);
						double moved = sellAndMeasure(c, player, a, b, good, 32);
						double link = GoodsCatalog.get(good).link();
						that(Math.abs(moved - 32 * 0.5 * link) < 0.5, "B's X moved %.2f, expected %.2f", moved, 32 * 0.5 * link);

						// Saved and read back.
						RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, c.server().registryAccess());
						Tag saved = MarketRegistry.CODEC.encodeStart(ops, registry).getOrThrow();
						MarketRegistry back = MarketRegistry.CODEC.parse(ops, saved).getOrThrow();
						is(Set.copyOf(registry.signposts(c.level().dimension())), Set.copyOf(back.signposts(c.level().dimension())), "signposts read back");

						// The limit.
						c.config(cfg -> cfg.route.maxRoutesPerMarket = 0);
						that(TradeRoutes.partners(registry, a).isEmpty(), "a route over the limit");
						List<String> keys = new ArrayList<>();
						TradeRoutes.lines(registry, c.level().dimension(), first).forEach(l -> keys.add(l.getContents() instanceof
								net.minecraft.network.chat.contents.TranslatableContents t ? t.getKey() : ""));
						that(keys.contains("message.ak_trade_expansion.route.blocked"), "no line about the limit: %s", keys);
						c.config(cfg -> cfg.route.maxRoutesPerMarket = 4);
						is(List.of(b), TradeRoutes.partners(registry, a), "partners of A after the limit came back");

						// Breaking the real signpost cuts the road.
						that(ServerDevelopmentCases.breakBlock(player, first), "the signpost could not be broken");
						that(!registry.signposts(c.level().dimension()).contains(first), "the broken signpost is still recorded");
						that(TradeRoutes.partners(registry, a).isEmpty(), "the route is left after the first signpost was broken");
						ServerChapterCases.openAt(c, player, m, 0);
						double after = sellAndMeasure(c, player, a, b, good, 16);
						that(Math.abs(after) < 1e-6, "B's X moved %.2f without the route", after);
						for (int x = 100; x <= 580; x += 60) TradeRoutes.onRemoved(c.level(), a.center().east(x));
					});
				}));
	}

	private static void hub(List<ServerCase> cases) {
		cases.add(partial("trade_hub_advancement", List.of("49-3"),
				"300 ブロックおきの5つの市場を1本の道標の道でつなぐと、交易路が3本の間は「交易の要」が付かず、5つ目の市場に届いて4本になった時に付くこと（道標は保存データに登録した）",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0, 300, 600, 900, 1200}, (c, player, m) -> {
					MarketRegistry registry = c.registry();
					Market first = m.get(0);
					c.atCleanUp(() -> {
						for (int x = 60; x <= 1200; x += 60) TradeRoutes.onRemoved(c.level(), first.center().east(x));
					});
					for (int x = 60; x <= 900; x += 60) TradeRoutes.onPlaced(c.level(), first.center().east(x), player);
					equal(3, TradeRoutes.partners(registry, first).size(), "routes of the first market with four markets on the road");
					ServerAdvancementCases.done(c, player, "trade_route", "after opening trade routes");
					ServerAdvancementCases.notYet(c, player, "trade_hub");
					for (int x = 960; x <= 1200; x += 60) TradeRoutes.onPlaced(c.level(), first.center().east(x), player);
					equal(4, TradeRoutes.partners(registry, first).size(), "routes of the first market with five markets on the road");
					ServerAdvancementCases.done(c, player, "trade_hub", "after connecting a market with four routes");
				})));
	}

	private static void signpostDistance(List<ServerCase> cases) {
		cases.add(partial("signpost_distance", List.of("38-9"),
				"道標を持った時の案内の文：いちばん近い道標が 64 ブロック以内なら「つながります」（緑）、64 より遠く 128 以内なら「つながりません」（黄）で距離が入り、"
						+ "128 より遠い・道標が無い・範囲を 0 にした・route.enabled が OFF の時は出ないこと（ホットバーの上に出るところ・消えるところは見ていない）",
				c -> {
					var dim = c.level().dimension();
					MarketRegistry registry = c.registry();
					BlockPos post = c.center().offset(30000, 0, 30000); // far from the signposts of other cases
					that(SignpostHint.hint(registry, dim, post.east(10)) == null, "a hint with no signpost around");
					registry.addSignpost(dim, post);
					try {
						Component near = SignpostHint.hint(registry, dim, post.east(30).south(40)); // 50 blocks
						that(near != null && key(near).equals("message.ak_trade_expansion.route.distance.near"), "50 blocks: %s", near);
						is(50, ((TranslatableContents) near.getContents()).getArgs()[0], "distance shown at 50 blocks");
						Component far = SignpostHint.hint(registry, dim, post.west(100));
						that(far != null && key(far).equals("message.ak_trade_expansion.route.distance.far"), "100 blocks: %s", far);
						is(100, ((TranslatableContents) far.getContents()).getArgs()[0], "distance shown at 100 blocks");
						that(SignpostHint.hint(registry, dim, post.north(129)) == null, "a hint 129 blocks away");
						c.config(cfg -> cfg.route.signpostHintRange = 0);
						that(SignpostHint.hint(registry, dim, post.east(5)) == null, "a hint with the range 0");
						c.config(cfg -> {
							cfg.route.signpostHintRange = 128;
							cfg.route.enabled = false;
						});
						that(SignpostHint.hint(registry, dim, post.east(5)) == null, "a hint with routes turned off");
					} finally {
						registry.removeSignpost(dim, post);
					}
				}));
	}

	private static String key(Component component) {
		return component.getContents() instanceof TranslatableContents t ? t.getKey() : "";
	}

	// ---- 48. railways

	private static void railways(List<ServerCase> cases) {
		cases.add(partial("railway", List.of("48-2", "48-3", "48-4", "48-5", "48-6", "48-8", "48-9", "48-10", "49-2", "49-3"),
				"2つの市場（600ブロック、遠い方の端を 400 にした設定で連動 0%）で、Aの市場の中に駅を置くと「駅：市場名」と作り方が出て、市場の外では「市場の範囲の外」と出て、"
						+ "プレイヤーが乗ったトロッコが駅の横に来ると「出ました」とAが記録され、Bの駅に着いたことにすると「鉄道の交易路ができました」と出て進捗「鉄路」が付き、"
						+ "Aで売った相場の変化の 85% がBに伝わり、Aの掲示板に（半径 512 より遠い）Bが鉄道（85%・あと 30 日）つきで出て、駅のしゃがんで右クリックと market info に鉄道が出て、保存データを書き出して読み直しても残り、"
						+ "人が乗らない普通のトロッコは数えず、チェスト付きトロッコは数え、時間がかかりすぎた走行は「時間がかかりすぎた」で数えず、"
						+ "市場の時計を 22 日進めると連動が 67.5% に弱まり（最後に乗った人に「弱まり始めました」のチャットが1回だけ、しゃがんで右クリックで黄色の行）、もう一度走ると 85% に戻り、30 日進めると鉄道がなくなって「なくなりました」のチャットが1回だけ出て、ほかの人には出ず、いない人の分は保存され、"
						+ "交易路の上限を 1 本にしても鉄道は残り、0 本にすると「上限を超える」となり、route.enabled を OFF にすると駅が働かないこと"
						+ "（Bの駅は置かず、着いたことは RailService.pass で起こした。実際の線路を走らせてはいない）",
				ctx -> {
					ctx.config(cfg -> cfg.distance.farRadius = 400);
					ServerChapterCases.markets(ctx, new int[] {0, 600}, (c, player, m) -> {
						Market a = m.get(0), b = m.get(1);
						MarketRegistry registry = c.registry();
						var dim = c.level().dimension();
						Identifier good = ServerChapterCases.shared(c, a, 0, 64, b);
						that(registry.railways(dim).isEmpty(), "railways before any run: %s", registry.railways(dim));

						// The station block, placed by the player within A.
						BlockPos station = a.center().east(10).south(5);
						c.floor(station);
						player.closeContainer();
						c.emptyHand(player);
						c.forget(player);
						player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModBlocks.STATION.asItem()));
						c.click(player, station.below(), Direction.UP);
						that(c.level().getBlockState(station).is(ModBlocks.STATION), "the station was not placed");
						that(c.gotMessage(player, "message.ak_trade_expansion.station.header"), "placing a station did not name its market");
						that(c.gotMessage(player, "message.ak_trade_expansion.station.hint"), "placing a station did not explain the railway");
						List<String> outside = keys(TradeRoutes.stationLines(registry, dim, a.center().east(300), MarketClock.now(c.level())));
						that(outside.contains("message.ak_trade_expansion.station.no_market"), "no line about being outside a market: %s", outside);

						// A cart nobody rides is not counted; one the player rides is.
						BlockPos track = station.east();
						AbstractMinecart empty = cart(c, EntityTypes.MINECART, track);
						that(!RailService.counted(empty), "an empty minecart was counted");
						RailService.scanBlock(c.level(), station);
						that(empty.getAttached(RailService.DEPARTURE) == null, "an empty minecart got a departure");
						empty.discard();

						AbstractMinecart cart = cart(c, EntityTypes.MINECART, track);
						that(player.startRiding(cart, true, true), "the player could not ride the minecart");
						that(RailService.counted(cart), "a minecart the player rides was not counted");
						c.forget(player);
						RailService.scanBlock(c.level(), station);
						RailService.Departure left = cart.getAttached(RailService.DEPARTURE);
						that(left != null && left.market() == a.id(), "departure after passing A's station: %s", left);

						// Arriving at B's station: a railway.
						c.forget(player);
						is(RailService.Outcome.OPENED, RailService.pass(c.level(), cart, b), "arriving at B");
						that(c.gotMessage(player, "message.ak_trade_expansion.station.opened"), "no message about the railway");
						ServerAdvancementCases.done(c, player, "railway", "after riding a railway"); // 49-3
						is(List.of(b), TradeRoutes.partners(registry, a), "partners of A");
						that(registry.routes(dim).result().rail(a.id(), b.id()), "the route is not a railway");
						long now = MarketClock.now(c.level());
						double full = TradeRoutes.routeWeight(registry, a, b, now);
						that(Math.abs(full - 0.85) < 1e-9, "railway weight %.3f", full);
						left = cart.getAttached(RailService.DEPARTURE);
						that(left != null && left.market() == b.id(), "the cart did not take B as its departure: %s", left);
						player.stopRiding();
						cart.discard();

						// 85% of a change at A reaches B.
						ServerChapterCases.openAt(c, player, m, 0);
						double moved = sellAndMeasure(c, player, a, b, good, 32);
						double link = GoodsCatalog.get(good).link();
						that(Math.abs(moved - 32 * 0.85 * link) < 0.5, "B's X moved %.2f, expected %.2f", moved, 32 * 0.85 * link);
						// 49-2: the board lists B with the railway and its days left
						BoardS2C.RouteView rail = boardRoute(c, player, a, b, true, 85);
						that(rail.daysLeft() == 30 && !rail.fading(), "railway on the board: %s", rail);
						player.closeContainer();

						// Right-click and market info.
						c.forget(player);
						c.emptyHand(player);
						player.setShiftKeyDown(true); // v1.08: a plain right-click opens the coach (C-8)
						c.click(player, station, Direction.SOUTH);
						player.setShiftKeyDown(false);
						that(c.gotMessage(player, "message.ak_trade_expansion.station.railway"), "right-click: no railway");
						c.forget(player);
						c.commandShown(player, "aktradeex market info");
						that(c.messages(player).stream().anyMatch(s -> s.contains("railway ↔")), "market info lists no railway: %s", c.messages(player));

						// Saved and read back.
						RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, c.server().registryAccess());
						MarketRegistry back = MarketRegistry.CODEC.parse(ops, MarketRegistry.CODEC.encodeStart(ops, registry).getOrThrow()).getOrThrow();
						is(registry.railways(dim), back.railways(dim), "railways read back");

						// A chest minecart counts; a run that took too long does not.
						AbstractMinecart chest = cart(c, EntityTypes.CHEST_MINECART, track);
						that(RailService.counted(chest), "a chest minecart was not counted");
						chest.setAttached(RailService.DEPARTURE, new RailService.Departure(b.id(), c.level().getGameTime() - 1_000_000));
						is(RailService.Outcome.TOO_SLOW, RailService.pass(c.level(), chest, a), "a run of 1,000,000 ticks");
						chest.setAttached(RailService.DEPARTURE, new RailService.Departure(b.id(), c.level().getGameTime() - 100));
						is(RailService.Outcome.RENEWED, RailService.pass(c.level(), chest, a), "a chest minecart from B to A");

						// It fades after 14 days, comes back with a run and is gone after 30. v2.41: the last rider is told, once each.
						ServerPlayer other = c.player(station.west(2));
						c.forget(player);
						RailService.tellRiders(c.server(), registry, MarketClock.now(c.level()));
						that(!c.gotMessage(player, "message.ak_trade_expansion.station.weakens"), "a fresh railway was told to weaken");
						registry.addClockOffset(PriceModel.TICKS_PER_DAY * 22);
						now = MarketClock.now(c.level());
						c.forget(other);
						RailService.tellRiders(c.server(), registry, now);
						that(c.gotMessage(player, "message.ak_trade_expansion.station.weakens"), "the rider was not told that the railway weakens");
						that(!c.gotMessage(other, "message.ak_trade_expansion.station.weakens"), "someone who never rode it was told");
						c.forget(player);
						RailService.tellRiders(c.server(), registry, now);
						that(!c.gotMessage(player, "message.ak_trade_expansion.station.weakens"), "the rider was told twice");
						double faded = TradeRoutes.routeWeight(registry, a, b, now);
						that(Math.abs(faded - 0.675) < 1e-6, "railway weight after 22 days %.3f", faded);
						c.forget(player);
						player.setShiftKeyDown(true);
						c.click(player, station, Direction.SOUTH);
						player.setShiftKeyDown(false);
						that(c.gotMessage(player, "message.ak_trade_expansion.station.railway_fading"), "right-click: the railway is not shown fading");
						chest.setAttached(RailService.DEPARTURE, new RailService.Departure(b.id(), c.level().getGameTime()));
						is(RailService.Outcome.RENEWED, RailService.pass(c.level(), chest, a), "running again");
						that(Math.abs(TradeRoutes.routeWeight(registry, a, b, now) - 0.85) < 1e-9, "the railway did not come back to full strength");
						registry.addClockOffset(PriceModel.TICKS_PER_DAY * 30);
						now = MarketClock.now(c.level());
						registry.pruneRailways(now, PriceModel.TICKS_PER_DAY * 30);
						that(registry.railways(dim).isEmpty(), "the railway is left after 30 days");
						back = MarketRegistry.CODEC.parse(ops, MarketRegistry.CODEC.encodeStart(ops, registry).getOrThrow()).getOrThrow();
						that(back.railways(dim).isEmpty(), "a railway that is gone came back with the save");
						List<MarketRegistry.RailState> untold = new java.util.ArrayList<>();
						back.tellRailways(now, 0, (r, s) -> untold.add(s));
						that(untold.size() == 1 && untold.getFirst().gone() && untold.getFirst().rider().equals(java.util.Optional.of(player.getUUID())),
								"what is left to tell after saving: %s", untold);
						c.forget(player);
						c.forget(other);
						RailService.tellRiders(c.server(), registry, now);
						that(c.gotMessage(player, "message.ak_trade_expansion.station.gone"), "the rider was not told that the railway is gone");
						that(!c.gotMessage(other, "message.ak_trade_expansion.station.gone"), "someone who never rode it was told it is gone");
						c.forget(player);
						RailService.tellRiders(c.server(), registry, now);
						that(!c.gotMessage(player, "message.ak_trade_expansion.station.gone"), "the rider was told twice that it is gone");
						that(TradeRoutes.partners(registry, a).isEmpty(), "A still has a partner after the railway was gone");

						// The limit (railways before roads: RailMathTest).
						chest.setAttached(RailService.DEPARTURE, new RailService.Departure(b.id(), c.level().getGameTime()));
						is(RailService.Outcome.OPENED, RailService.pass(c.level(), chest, a), "a new run after the railway was gone");
						c.config(cfg -> cfg.route.maxRoutesPerMarket = 1);
						is(List.of(b), TradeRoutes.partners(registry, a), "partners of A with the limit 1");
						c.config(cfg -> cfg.route.maxRoutesPerMarket = 0);
						chest.setAttached(RailService.DEPARTURE, new RailService.Departure(b.id(), c.level().getGameTime()));
						is(RailService.Outcome.OVER_LIMIT, RailService.pass(c.level(), chest, a), "a run over the limit");
						c.config(cfg -> cfg.route.maxRoutesPerMarket = 4);

						// Routes off: stations do nothing.
						c.config(cfg -> cfg.route.enabled = false);
						chest.setAttached(RailService.DEPARTURE, new RailService.Departure(b.id(), c.level().getGameTime()));
						is(RailService.Outcome.IGNORED, RailService.pass(c.level(), chest, a), "a run with routes off");
						that(TradeRoutes.partners(registry, a).isEmpty(), "a partner with routes off");
						c.config(cfg -> cfg.route.enabled = true);
						chest.discard();
						registry.pruneRailways(Long.MAX_VALUE / 2, 0); // leave no railway for the next cases
					});
				}));
	}

	/** The board of {@code a} (its screen open): B is listed with a route of the kind and weight given. */
	private static BoardS2C.RouteView boardRoute(ServerCtx c, ServerPlayer player, Market a, Market b, boolean rail, int percent) {
		that(b.horizontalDistanceTo(a.center()) > TradeExpansionConfig.get().board.radius,
				"B is within the board's radius");
		c.forget(player);
		BoardService.handle(player, new BoardRequestC2S(a.id()));
		List<BoardS2C> boards = c.payloads(player, BoardS2C.class);
		that(!boards.isEmpty(), "no board was sent");
		BoardS2C.Entry entry = boards.getLast().markets().stream().filter(e -> e.id() == b.id()).findFirst()
				.orElseThrow(() -> new AutotestCheck.Failed("the board does not list B, a market on a route"));
		BoardS2C.RouteView route = entry.route().orElseThrow(() -> new AutotestCheck.Failed("B on the board has no route"));
		that(route.rail() == rail && route.percent() == percent, "route of B on the board: %s", route);
		return route;
	}

	static AbstractMinecart cart(ServerCtx c, EntityType<? extends AbstractMinecart> type, BlockPos pos) {
		c.floor(pos);
		return cartAt(c, type, pos);
	}

	/** A minecart at {@code pos} (nothing built under it). */
	static AbstractMinecart cartAt(ServerCtx c, EntityType<? extends AbstractMinecart> type, BlockPos pos) {
		AbstractMinecart cart = type.create(c.level(), EntitySpawnReason.COMMAND);
		that(cart != null, "no minecart");
		cart.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
		that(c.level().addFreshEntity(cart), "the minecart was not added");
		return cart;
	}

	private static List<String> keys(List<net.minecraft.network.chat.Component> lines) {
		List<String> keys = new ArrayList<>();
		lines.forEach(l -> keys.add(l.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t ? t.getKey() : ""));
		return keys;
	}

	/** Sells {@code qty} of {@code good} at A; how far B's X moved. */
	static double sellAndMeasure(ServerCtx c, ServerPlayer player, Market a, Market b, Identifier good, int qty) {
		MarketUpkeep.touch(c.level(), b);
		double before = b.good(good).pressure();
		ServerCases.giveItems(player, c.item(good), qty);
		c.trade(player, a, good, false, qty);
		that(c.lastTradeResult(player) == TradeResult.SUCCESS, "selling at A gave %s", c.lastTradeResult(player));
		MarketUpkeep.touch(c.level(), b);
		return b.good(good).pressure() - before;
	}

	private static void is(Object expected, Object actual, String what) {
		that(java.util.Objects.equals(expected, actual), "%s: expected %s but was %s", what, expected, actual);
	}
}
