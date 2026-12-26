package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.api.ItemValuation;
import com.akf.tradeexpansion.api.TradeExpansionApi;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.ItemValuations;
import com.akf.tradeexpansion.trade.TradeService;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.api.FacilityLook;
import com.akf.tradeexpansion.api.RequestProvider;
import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.block.FacilitySignBlock;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.data.FacilityCatalog;
import com.akf.tradeexpansion.data.FacilityDefinition;
import com.akf.tradeexpansion.data.MarketProfile;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.development.FacilityBonuses;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.development.FacilityLooks;
import com.akf.tradeexpansion.development.FacilitySignLook;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.network.DevelopmentRequestC2S;
import com.akf.tradeexpansion.network.QuestDeliverC2S;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.quest.QuestService;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.quest.RequestProviders;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** Checklist 46: the API for other mods (design S). */
final class ServerApiCases {
	private ServerApiCases() {
	}

	/** What the API events delivered (listeners cannot be removed, so they are registered once and cleared per case). */
	private static final List<TradeExpansionEvents.StaffTrade> STAFF_TRADES = new ArrayList<>();
	private static final List<TradeExpansionEvents.RequestCompleted> REQUESTS = new ArrayList<>();
	private static final List<Set<Long>> CHANGED = new ArrayList<>();
	private static boolean registered;

	private static void listen() {
		if (!registered) {
			registered = true;
			TradeExpansionEvents.STAFF_TRADE.register(STAFF_TRADES::add);
			TradeExpansionEvents.REQUEST_COMPLETED.register(REQUESTS::add);
			TradeExpansionEvents.MARKETS_CHANGED.register((server, ids) -> CHANGED.add(ids));
		}
		STAFF_TRADES.clear();
		REQUESTS.clear();
		CHANGED.clear();
	}

	private static long buyPrice(MinecraftServer server, Market market, Identifier good) {
		return TradeExpansionApi.quote(server, market.id(), good).orElseThrow(() -> new AutotestCheck.Failed("no quote of " + good)).buyPrice();
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("api_staff_and_request_events", List.of("46-1"),
				"番頭が品を売ると STAFF_TRADE が来て（持ち主・番頭・売り・市場・品、合計が番頭の売上と同じ）、依頼を納品すると REQUEST_COMPLETED（GOODS・市場・品・数・報酬・現金）が来ること"
						+ "（運び屋と荷箱の配達は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					listen();
					MinecraftServer server = c.level().getServer();
					c.openStall(player, stall);
					c.command(player, "aktradeex reputation set 1000"); // clerks and 3-star requests need a reputation
					c.giveMoney(player, 5_000);
					Identifier good = c.tradableGood(market, 0, 20);
					Item item = c.item(good);
					ServerCases.giveItems(player, item, 4);
					var hired = ServerChapterCases.staff(c, player, market, StaffRequestC2S.Action.HIRE_CLERK, 0, good, 0, 4, 0, 1, 0, false);
					that(hired == TradeResult.SUCCESS, "hiring a clerk gave %s", hired);
					c.command(player, "aktradeex staff hurry");
					StaffS2C.View clerk = ServerChapterCases.only(c, player, market);
					that(clerk.earned() > 0, "the clerk sold nothing");
					that(!STAFF_TRADES.isEmpty(), "no STAFF_TRADE event");
					long total = 0;
					for (TradeExpansionEvents.StaffTrade t : STAFF_TRADES) {
						that(t.owner().equals(player.getUUID()), "STAFF_TRADE owner %s", t.owner());
						that(t.role() == TradeExpansionEvents.StaffRole.CLERK && !t.buy(), "STAFF_TRADE %s buy=%s", t.role(), t.buy());
						equal(market.id(), t.marketId(), "STAFF_TRADE market");
						that(t.goods().equals(good), "STAFF_TRADE goods %s", t.goods());
						equal(t.units(), t.itemCount(), "STAFF_TRADE items of a good traded one by one");
						that(t.server() == server, "STAFF_TRADE server");
						total += t.total();
					}
					equal(clerk.earned(), total, "STAFF_TRADE totals against what the clerk earned");

					Request request = market.requests().stream().filter(r -> !r.isTransport()).min(Comparator.comparingInt(Request::difficulty))
							.orElseThrow(() -> new AutotestCheck.Failed("the market has no request"));
					Item wanted = c.item(request.goods());
					ServerCases.giveItems(player, wanted, request.quantity());
					long now = MarketUpkeep.touch(c.level(), market);
					long reward = Reputation.reward(market, player.getUUID(), request, now);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					equal(1, REQUESTS.size(), "REQUEST_COMPLETED events");
					TradeExpansionEvents.RequestCompleted done = REQUESTS.getFirst();
					that(done.player() == player && done.kind() == TradeExpansionEvents.RequestKind.GOODS, "REQUEST_COMPLETED %s %s", done.player(), done.kind());
					equal(market.id(), done.marketId(), "REQUEST_COMPLETED market");
					equal(market.id(), done.sourceMarketId(), "REQUEST_COMPLETED source market");
					that(done.goods().equals(request.goods()), "REQUEST_COMPLETED goods %s", done.goods());
					equal(request.quantity(), done.quantity(), "REQUEST_COMPLETED quantity");
					equal(reward, done.reward(), "REQUEST_COMPLETED reward");
					that(!done.card(), "REQUEST_COMPLETED paid by card");
				})));
		cases.add(partial("api_external_trade", List.of("46-2"),
				"recordExternalTrade で買ったことにすると値段が上がって在庫が減り、売ったことにすると値段が下がって在庫が増え、MARKETS_CHANGED にその市場が入ること。"
						+ "在庫より多くは買えず（在庫の数だけ）、扱っていない品・無い市場は 0、数が範囲の外なら例外になること（周りの市場への波及は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					listen();
					MinecraftServer server = c.level().getServer();
					Identifier good = c.tradableGood(market, 3, 3);
					GoodState state = market.good(good);
					MarketUpkeep.touch(c.level(), market);
					// The pressure tells (down when bought): a cheap good (14c) rises by less than 1c for 3 units.
					long price0 = buyPrice(server, market, good);
					double pressure0 = state.pressure();
					double stock0 = state.stock();
					equal(3, TradeExpansionApi.recordExternalTrade(server, market.id(), good, true, 3), "units bought");
					that(state.pressure() < pressure0 && buyPrice(server, market, good) >= price0, "buying 3 %s did not raise the price: %d to %d, pressure %s to %s",
							good, price0, buyPrice(server, market, good), pressure0, state.pressure());
					that(Math.abs(state.stock() - (stock0 - 3)) < 1e-6, "stock after buying 3: %s (was %s)", state.stock(), stock0);
					that(CHANGED.stream().anyMatch(ids -> ids.contains(market.id())), "no MARKETS_CHANGED with the market: %s", CHANGED);
					long price1 = buyPrice(server, market, good);
					double pressure1 = state.pressure();
					equal(3, TradeExpansionApi.recordExternalTrade(server, market.id(), good, false, 3), "units sold");
					that(state.pressure() > pressure1 && buyPrice(server, market, good) <= price1, "selling 3 %s did not lower the price: %d to %d, pressure %s to %s",
							good, price1, buyPrice(server, market, good), pressure1, state.pressure());
					// Buying more than the stock: only the stock.
					int stock = (int) Math.floor(state.stock());
					int all = TradeExpansionApi.recordExternalTrade(server, market.id(), good, true, TradeExpansionApi.MAX_EXTERNAL_UNITS);
					equal(stock, all, "units bought when asking for more than the stock");
					equal(0, TradeExpansionApi.recordExternalTrade(server, market.id(), good, true, 1), "units bought with no stock");
					Identifier missing = GoodsCatalog.all().keySet().stream().filter(id -> market.good(id) == null)
							.findFirst().orElseThrow();
					equal(0, TradeExpansionApi.recordExternalTrade(server, market.id(), missing, false, 1), "units of goods the market does not deal in");
					equal(0, TradeExpansionApi.recordExternalTrade(server, -12345L, good, false, 1), "units at an unknown market");
					boolean thrown = false;
					try {
						TradeExpansionApi.recordExternalTrade(server, market.id(), good, false, 0);
					} catch (IllegalArgumentException e) {
						thrown = true;
					}
					that(thrown, "0 units did not throw");
				})));
		cases.add(partial("api_request_provider", List.of("46-6"),
				"依頼の種類（RequestProvider）を登録すると、市場の依頼にその種類の依頼（題・絵のアイテム・数）が出て、受け付ける品だけで納品でき、"
						+ "報酬が払われて REQUEST_COMPLETED が来ること。登録を外すと、次に依頼を見直した時に消えること（交易画面の表示は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					listen();
					c.config(cfg -> cfg.adventure.collector = false); // AB-9: the collector is a kind too, registered first
					Identifier kind = Identifier.parse("ak_trade_expansion_test:named_paper");
					RequestProvider.register(kind, new RequestProvider() {
						@Override
						public double chance(TradeExpansionApi.MarketInfo info) {
							return 1.0;
						}

						@Override
						public java.util.Optional<Offer> create(TradeExpansionApi.MarketInfo info, net.minecraft.util.RandomSource random) {
							return java.util.Optional.of(new Offer("wanted", Component.literal("Named paper"), Identifier.parse("minecraft:paper"), 2, 150));
						}

						@Override
						public boolean accepts(String data, ItemStack stack) {
							return data.equals("wanted") && stack.is(net.minecraft.world.item.Items.PAPER) && stack.has(DataComponents.CUSTOM_NAME);
						}
					});
					c.atCleanUp(() -> RequestProviders.unregister(kind));
					long now = MarketUpkeep.touch(c.level(), market);
					QuestService.reroll(c.level(), market, now);
					Request request = market.requests().stream().filter(Request::isCustom).findFirst()
							.orElseThrow(() -> new AutotestCheck.Failed("no request of the registered kind"));
					that(request.goods().equals(kind), "the request's kind is %s", request.goods());
					equal(2, request.quantity(), "items the request asks for");
					c.emptyInventory(player);
					ServerCases.giveItems(player, net.minecraft.world.item.Items.PAPER, 2); // plain paper does not count
					c.openStall(player, stall);
					c.command(player, "aktradeex reputation set 1000");
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(market.requests().contains(request), "delivered with plain paper");
					ItemStack named = new ItemStack(net.minecraft.world.item.Items.PAPER, 2);
					named.set(DataComponents.CUSTOM_NAME, Component.literal("for the request"));
					player.getInventory().add(named);
					long reward = Reputation.reward(market, player.getUUID(), request, now);
					QuestService.deliver(player, new QuestDeliverC2S(market.id(), request.id(), false));
					that(!market.requests().contains(request), "the request is still there after delivering");
					equal(2, InventoryUtil.countPlain(player, net.minecraft.world.item.Items.PAPER), "plain paper left");
					equal(1, REQUESTS.size(), "REQUEST_COMPLETED events");
					that(REQUESTS.getFirst().goods().equals(kind), "REQUEST_COMPLETED goods %s", REQUESTS.getFirst().goods());
					equal(reward, REQUESTS.getFirst().reward(), "REQUEST_COMPLETED reward");
					QuestService.reroll(c.level(), market, now);
					that(market.requests().stream().anyMatch(Request::isCustom), "no new request of the kind");
					RequestProviders.unregister(kind);
					QuestService.refresh(c.level(), market, now);
					that(market.requests().stream().noneMatch(Request::isCustom), "a request of an unregistered kind is still there");
				})));
		cases.add(partial("api_external_facility", List.of("46-7"),
				"ほかの Mod の建物の種類（データの kind が名前空間つきの ID、設計書 N-12）が完成すると、bonus の価格倍率が B に掛かり、依頼の枠が増え、"
						+ "看板の見た目は other、開くタブは定義の tab、保存の名前は ID のままで、API の facilityLevel が段階を返すこと。取り壊すと元に戻ること"
						+ "（建てる・資材・見た目の構造物・Lv2 以上は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					MinecraftServer server = c.level().getServer();
					long now = MarketUpkeep.touch(c.level(), market);
					Identifier good = c.tradableGood(market, 0, 20);
					var kind = FacilityKind.of(Identifier.parse("ak_trade_expansion_test:kiosk"));
					var bonus = new FacilityDefinition.Bonus(
							List.of(new MarketProfile.PriceModifier(java.util.Optional.empty(), java.util.Optional.empty(),
									java.util.Optional.of(good), 2.0)),
							List.of(), 0, List.of(new FacilityDefinition.RequestBonus(Identifier.parse("ak_trade_expansion_test:none"), 1.0, 1)));
					var def = new FacilityDefinition(kind, 99, Identifier.parse("minecraft:paper"), 100, "ak_trade_expansion:school",
							List.of(), java.util.Optional.empty(), 1, FacilityKind.Perk.NONE, "quest", bonus);
					Identifier id = Identifier.parse("ak_trade_expansion_test:kiosk");
					var before = new java.util.LinkedHashMap<>(FacilityCatalog.all());
					var with = new java.util.LinkedHashMap<>(before);
					with.put(id, def);
					FacilityCatalog.replace(with);
					net.minecraft.core.BlockPos core = stall.above(6);
					c.atCleanUp(() -> {
						FacilityCatalog.replace(before);
						market.facilities().remove(id);
						c.level().setBlock(core, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
					});
					that(kind.tab().equals("quest"), "the kind's tab is %s", kind.tab());
					that(kind.signLook() == FacilitySignLook.OTHER, "sign look of another mod's kind: %s", kind.signLook());
					double plain = market.basePriceFor(good);
					Facility f = new Facility(id, kind);
					f.start(core, net.minecraft.world.level.block.Rotation.NONE, core, new net.minecraft.world.level.levelgen.structure.BoundingBox(core),
							"plains", now, now + 2 * PriceModel.TICKS_PER_DAY);
					c.level().setBlock(core, ModBlocks.FACILITY_SIGN.defaultBlockState()
							.setValue(FacilitySignBlock.KIND, kind.signLook())
							.setValue(FacilitySignBlock.BUILT, true), 2);
					f.complete(core);
					market.facilities().put(id, f);
					that(Math.abs(market.basePriceFor(good) - plain * 2.0) < 1e-6, "B with the building: %s, without: %s", market.basePriceFor(good), plain);
					equal(1, FacilityBonuses.extraRequestSlots(market), "extra request slots");
					equal(1, TradeExpansionApi.facilityLevel(server, market.id(), kind.id()), "facilityLevel of the built kind");
					var saved = Facility.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, f).getOrThrow();
					that(saved.getAsJsonObject().get("kind").getAsString().equals("ak_trade_expansion_test:kiosk"), "saved kind %s", saved);
					that(Facility.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, saved).getOrThrow().kind() == kind,
							"the saved kind does not read back");
					market.facilities().remove(id);
					that(Math.abs(market.basePriceFor(good) - plain) < 1e-6, "B after taking the building away: %s, before: %s", market.basePriceFor(good), plain);
					equal(0, TradeExpansionApi.facilityLevel(server, market.id(), kind.id()), "facilityLevel without the building");
				})));
		cases.add(partial("api_facility_look", List.of("46-8"),
				"ほかの Mod の見た目（FacilityLook、設計書 N-13）：見た目の品を手に持って建てると、その見た目の構造物で建ち、看板が中に立ち、保存に見た目が残ること。"
						+ "断られた時・大きすぎる時は LOOK_REFUSED で建たないこと。Lv2 に上げても見た目が変わらないこと（AK Evolving Blueprints の設計図・画面のボタンの説明は見ていない）",
				ctx -> ServerDevelopmentCases.town(ctx, (c, player, market, stall) -> {
					Identifier lookId = Identifier.parse("ak_trade_expansion_test:box_look");
					Identifier warehouse = TradeExpansion.id("warehouse");
					// A box of cobblestone with a doorway in the middle of its front (z = 0); a paper named "look..." gives it.
					FacilityLook.register(lookId, new FacilityLook() {
						@Override
						public boolean accepts(ItemStack stack) {
							return stack.is(net.minecraft.world.item.Items.PAPER) && stack.getHoverName().getString().startsWith("look");
						}

						@Override
						public java.util.Optional<Component> refuse(MinecraftServer server, TradeExpansionApi.MarketInfo info, Identifier kind, ItemStack stack) {
							return stack.getHoverName().getString().equals("look:refuse") ? java.util.Optional.of(Component.literal("refused by the test"))
									: java.util.Optional.empty();
						}

						@Override
						public java.util.Optional<net.minecraft.nbt.CompoundTag> save(ItemStack stack) {
							net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
							tag.putInt("w", stack.getHoverName().getString().equals("look:big") ? 40 : 7);
							return java.util.Optional.of(tag);
						}

						@Override
						public java.util.Optional<net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate> template(MinecraftServer server,
								net.minecraft.nbt.CompoundTag data) {
							int w = data.getIntOr("w", 7), h = 4, d = 5;
							java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> blocks = new java.util.HashMap<>();
							var stone = net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState();
							for (int x = 0; x < w; x++) {
								for (int z = 0; z < d; z++) {
									blocks.put(new net.minecraft.core.BlockPos(x, 0, z), stone);
									boolean wall = x == 0 || z == 0 || x == w - 1 || z == d - 1;
									for (int y = 1; y < h; y++) {
										boolean door = z == 0 && x == w / 2 && y <= 2;
										if (y == h - 1 || wall && !door) blocks.put(new net.minecraft.core.BlockPos(x, y, z), stone);
									}
								}
							}
							return java.util.Optional.of(ServerCases.template(server, w, h, d, blocks));
						}
					});
					c.atCleanUp(() -> FacilityLooks.unregister(lookId));
					ServerDevelopmentCases.builder(c, player, market);
					java.util.function.Function<String, ItemStack> paper = name -> {
						ItemStack stack = new ItemStack(net.minecraft.world.item.Items.PAPER);
						stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
						return stack;
					};
					ServerDevelopmentCases.ensureOpen(c, player, market); // opening the screen empties the hand
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, paper.apply("look:refuse"));
					var refused = ServerDevelopmentCases.build(c, player, market, warehouse);
					that(refused == TradeResult.LOOK_REFUSED, "a refused look gave %s", refused);
					that(market.facilities().get(warehouse) == null, "a refused look started the building");
					ServerDevelopmentCases.ensureOpen(c, player, market); // opening the screen empties the hand
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, paper.apply("look:big"));
					var large = ServerDevelopmentCases.build(c, player, market, warehouse);
					that(large == TradeResult.LOOK_REFUSED, "a look 40 wide (lookMaxSize 32) gave %s", large);
					that(market.facilities().get(warehouse) == null, "a look too large started the building");
					ServerDevelopmentCases.ensureOpen(c, player, market); // opening the screen empties the hand
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, paper.apply("look"));
					ServerDevelopmentCases.buildAndComplete(c, player, market, warehouse);
					var f = market.facilities().get(warehouse);
					that(f.look() != null && f.look().provider().equals(lookId), "the building has no look: %s", f.look());
					that(Math.max(f.box().getXSpan(), f.box().getZSpan()) == 7 && Math.min(f.box().getXSpan(), f.box().getZSpan()) == 5, "the box of the look is not 7 × 5: %s", f.box());
					that(f.core() != null && c.level().getBlockState(f.core()).is(ModBlocks.FACILITY_SIGN),
							"no sign in the building in the look (core %s)", f.core());
					that(f.box().isInside(f.core()), "the sign %s is outside the building %s", f.core(), f.box());
					long stones = net.minecraft.core.BlockPos.betweenClosedStream(f.box())
							.filter(p -> c.level().getBlockState(p).is(net.minecraft.world.level.block.Blocks.COBBLESTONE)).count();
					that(stones > 50, "the building is not in the look (%d cobblestone)", stones);
					var saved = Facility.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, f).getOrThrow();
					var read = Facility.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow();
					that(f.look().equals(read.look()), "the saved look does not read back: %s", saved);
					// Lv2 keeps the look.
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
					var up = ServerDevelopmentCases.dev(c, player, market, DevelopmentRequestC2S.Action.UPGRADE, 0, warehouse.toString());
					that(up.result() == TradeResult.SUCCESS, "raising the building in the look gave %s", up.result());
					c.command(player, "aktradeex development complete");
					equal(2, f.level(), "level after the raise");
					that(f.look() != null, "the raise lost the look");
					long after = net.minecraft.core.BlockPos.betweenClosedStream(f.box())
							.filter(p -> c.level().getBlockState(p).is(net.minecraft.world.level.block.Blocks.COBBLESTONE)).count();
					equal(stones, after, "cobblestone after the raise");
				})));
		cases.add(partial("api_item_valuation", List.of("46-5"),
				"値付け（ItemValuation）を登録した商品で、ぴったりの品は1倍、値付けの品は倍率どおりの値段で、倍率の高い品から売れること。"
						+ "市場のほかの商品にぴったりの品は値付けの商品で数えないこと（まとめて売る・売却スロット・クライアントのプレビューは見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					long now = MarketUpkeep.touch(c.level(), market);
					Identifier good = c.tradableGood(market, 0, 4);
					Item item = BuiltInRegistries.ITEM.getValue(GoodsCatalog.get(good).item());
					Identifier otherGood = market.goods().keySet().stream().filter(id -> {
						GoodsDefinition def = GoodsCatalog.get(id);
						return def != null && def.sell() && def.unit() == 1 && def.components().isEmpty() && !def.item().equals(GoodsCatalog.get(good).item())
								&& Reputation.canSee(market, player.getUUID(), id, now);
					}).findFirst().orElseThrow(() -> new AutotestCheck.Failed("no second plain goods in the market"));
					Item other = BuiltInRegistries.ITEM.getValue(GoodsCatalog.get(otherGood).item());
					// Named stacks of the good's item are worth 3x; the other goods' plain item would be 2x but belongs to that goods.
					ItemValuation.register(good, stack -> stack.has(DataComponents.CUSTOM_NAME) ? 3.0 : stack.is(other) ? 2.0 : -1);
					c.atCleanUp(() -> ItemValuations.unregister(good));
					c.emptyInventory(player);
					ServerCases.giveItems(player, item, 2);
					ItemStack named = new ItemStack(item, 2);
					named.set(DataComponents.CUSTOM_NAME, Component.literal("valued"));
					player.getInventory().add(named);
					ServerCases.giveItems(player, other, 1);
					InventoryUtil.Match match = TradeService.sellMatch(market, player.getUUID(), good, now);
					equal(4, InventoryUtil.count(player, match, null), "items counted as the valued goods (2 plain + 2 named, not the other goods' item)");
					double[] ratios = InventoryUtil.sellRatios(player, match, null, 4);
					that(ratios != null && ratios[0] == 3.0 && ratios[1] == 3.0 && ratios[2] == 1.0 && ratios[3] == 1.0,
							"selling order and ratios: %s", java.util.Arrays.toString(ratios));
					var params = Reputation.params(market, player.getUUID(), good, now);
					long expected = PriceModel.sumSell(params, market.good(good).pressure(), ratios);
					that(expected > PriceModel.sumSell(params, market.good(good).pressure(), 4), "the valued items are not worth more (%d)", expected);
					c.openStall(player, stall); // the server takes trades only from the open trade screen
					TradeResult sold = c.tradeRaw(player, market.id(), good, false, 4, expected, false, false);
					that(sold == TradeResult.SUCCESS, "selling 4 of the valued goods gave %s", sold);
					equal(0, player.getInventory().countItem(item), "items of the good left (plain and named)");
					equal(1, InventoryUtil.countPlain(player, other), "the other goods' item left");
				})));
		cases.add(partial("api_money", List.of("46-3"),
				"deposit で口座が増え、withdraw は残高まで引けて、足りなければ false で変わらず、giveCash・takeCash で財布と硬貨が増減し、足りなければ false で変わらないこと。"
						+ "オフラインのプレイヤーの口座にも入れられること（利息の扱いは見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					MinecraftServer server = c.level().getServer();
					UUID id = player.getUUID();
					long bank0 = TradeExpansionApi.bankBalance(server, id);
					TradeExpansionApi.deposit(server, id, 1_000);
					equal(bank0 + 1_000, TradeExpansionApi.bankBalance(server, id), "bank after depositing 1000");
					that(!TradeExpansionApi.withdraw(server, id, bank0 + 1_001), "withdrawing more than the balance succeeded");
					equal(bank0 + 1_000, TradeExpansionApi.bankBalance(server, id), "bank after a refused withdrawal");
					that(TradeExpansionApi.withdraw(server, id, 400), "withdrawing 400 failed");
					equal(bank0 + 600, TradeExpansionApi.bankBalance(server, id), "bank after withdrawing 400");
					UUID offline = UUID.randomUUID();
					TradeExpansionApi.deposit(server, offline, 250);
					equal(250, TradeExpansionApi.bankBalance(server, offline), "bank of an offline player");

					long cash0 = TradeExpansionApi.cash(player);
					TradeExpansionApi.giveCash(player, 1_234);
					equal(cash0 + 1_234, TradeExpansionApi.cash(player), "cash after giving 1234");
					that(!TradeExpansionApi.takeCash(player, cash0 + 1_235), "taking more cash than carried succeeded");
					equal(cash0 + 1_234, TradeExpansionApi.cash(player), "cash after a refused payment");
					that(TradeExpansionApi.takeCash(player, 234), "taking 234 failed");
					equal(cash0 + 1_000, TradeExpansionApi.cash(player), "cash after paying 234");
				})));
		return cases;
	}
}
