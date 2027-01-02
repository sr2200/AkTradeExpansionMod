package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.core.FreightMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.WeatherMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.freight.CoachService;
import com.akf.tradeexpansion.freight.FreightService;
import com.akf.tradeexpansion.freight.Stations;
import com.akf.tradeexpansion.freight.Waybill;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.RailService;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.network.CoachRideC2S;
import com.akf.tradeexpansion.network.CoachS2C;
import com.akf.tradeexpansion.quest.Cargo;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.trade.TradeResult;
import com.akf.tradeexpansion.weather.WeatherService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** Server cases of chapter 50 (waybills, C-7) and 51 (the coach, C-8). */
final class ServerFreightCases {
	private ServerFreightCases() {
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		waybills(cases);
		coach(cases);
		coachArrival(cases);
		return cases;
	}

	// ---- 50. waybills

	private static void waybills(List<ServerCase> cases) {
		cases.add(partial("waybill", List.of("50-2", "50-3", "50-4", "50-5", "50-6", "50-7", "50-8"),
				"2つの市場（600ブロック）で、送り状を右クリックすると名前が書かれ、ほかの人の送り状は書き換えられず、送り状を持ってBの駅を右クリックすると行き先がBになり、"
						+ "しゃがんで右クリックで行き先が消え、チェスト付きトロッコ（送り状・Bあての荷箱・品）をAの駅からBの駅に着いたことにすると、荷箱がなくなって報酬と保証金が口座に入り、"
						+ "Bが買い取る品が手数料 5% を引いた額で売れて口座に入り、付加情報のある品は残り、チャットに「【送り状】」が出て、"
						+ "Bの駅に止まったままのトロッコはもう売らず、行き先のない送り状では荷箱だけ届けて品を売らず、送り状のないトロッコは何もせず、"
						+ "オフライン（いないプレイヤー）の送り状でもその人の口座に入り、期限切れの荷箱は届けず、freight.waybill を OFF にすると何もしないこと"
						+ "（着いたことは RailService.pass で起こした。実際の線路は走らせていない）",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0, 600}, (c, player, m) -> {
					Market a = m.get(0), b = m.get(1);
					Identifier good = ServerChapterCases.shared(c, a, 0, 16, b);
					player.closeContainer();
					c.emptyInventory(player);

					// 50-2: signing
					ItemStack waybill = new ItemStack(ModItems.WAYBILL);
					player.setItemInHand(InteractionHand.MAIN_HAND, waybill);
					c.forget(player);
					ModItems.WAYBILL.use(c.level(), player, InteractionHand.MAIN_HAND);
					Waybill signed = Waybill.of(player.getMainHandItem());
					that(signed != null && signed.owner().equals(player.getUUID()) && !signed.hasDestination(), "after signing: %s", signed);
					that(c.gotMessage(player, "message.ak_trade_expansion.waybill.signed"), "no message about signing");
					ItemStack others = new ItemStack(ModItems.WAYBILL);
					others.set(ModDataComponents.WAYBILL, Waybill.signed(UUID.randomUUID(), "someone"));
					player.setItemInHand(InteractionHand.MAIN_HAND, others);
					c.forget(player);
					ModItems.WAYBILL.use(c.level(), player, InteractionHand.MAIN_HAND);
					that(!Waybill.of(player.getMainHandItem()).owner().equals(player.getUUID()), "someone else's waybill was rewritten");
					that(c.gotMessage(player, "message.ak_trade_expansion.waybill.not_yours"), "no message about someone else's waybill");

					// 50-3: the destination from B's station block
					BlockPos stationA = station(c, player, a);
					BlockPos stationB = station(c, player, b);
					that(a.stationBlocks().contains(stationA) && b.stationBlocks().contains(stationB), "station blocks not recorded: %s / %s",
							a.stationBlocks(), b.stationBlocks());
					player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.WAYBILL));
					c.forget(player);
					c.click(player, stationB, Direction.SOUTH);
					Waybill toB = Waybill.of(player.getMainHandItem());
					that(toB != null && toB.destination() == b.id() && toB.owner().equals(player.getUUID()), "after using it on B's station: %s", toB);
					that(c.gotMessage(player, "message.ak_trade_expansion.waybill.destination_set"), "no message about the destination");
					player.setShiftKeyDown(true);
					ModItems.WAYBILL.use(c.level(), player, InteractionHand.MAIN_HAND);
					player.setShiftKeyDown(false);
					that(!Waybill.of(player.getMainHandItem()).hasDestination(), "Sneak + use did not clear the destination");
					ItemStack waybillToB = new ItemStack(ModItems.WAYBILL);
					waybillToB.set(ModDataComponents.WAYBILL, toB);
					player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

					// 50-4 / 50-5: a cart from A to B with a crate for B and goods
					long now = MarketUpkeep.touch(c.level(), b);
					ItemStack crate = crate(a, b, 100, 50, now + PriceModel.TICKS_PER_DAY);
					ItemStack named = new ItemStack(c.item(good), 3);
					named.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("named"));
					AbstractMinecart cart = ServerRouteCases.cart(c, EntityTypes.CHEST_MINECART, stationA.east());
					Container chest = (Container) cart;
					chest.setItem(0, waybillToB.copy());
					chest.setItem(1, crate);
					chest.setItem(2, new ItemStack(c.item(good), 16));
					chest.setItem(3, named);
					UUID me = player.getUUID();
					long before = bank(c, me);
					GoodParams params = Reputation.params(b, me, good, now);
					int units = Math.min(16, PriceModel.sellCapacity(params, b.good(good)));
					long total = PriceModel.sumSell(params, b.good(good).pressure(), units);
					long fee = FreightMath.sellFee(total, 0.05);
					double storm = WeatherService.stormMultiplier(c.server(), b);
					long cargoPaid = WeatherMath.stormReward(100, storm) + 50;
					RailService.pass(c.level(), cart, a); // leaves A: nothing for A in the cart
					that(chest.getItem(1).is(ModItems.CARGO_CRATE), "the crate for B was delivered at A");
					c.forget(player);
					cart.setAttached(RailService.DEPARTURE, new RailService.Departure(a.id(), c.level().getGameTime()));
					FreightService.Result r = FreightService.atStation(c.level(), cart, b, cart.getAttached(RailService.DEPARTURE));
					that(r.crates() == 1 && r.cargoPaid() == cargoPaid, "crates at B: %s (expected paid %d)", r, cargoPaid);
					that(r.items() == units && r.sold() == total - fee && r.fee() == fee, "sale at B: %s (expected %d items, %d - fee %d)", r, units, total, fee);
					that(!chest.getItem(1).is(ModItems.CARGO_CRATE), "the crate is still in the cart");
					that(chest.getItem(3).getCount() == 3, "the named goods were sold: %s", chest.getItem(3));
					long after = bank(c, me);
					that(Math.abs(after - before - cargoPaid - (total - fee)) <= 1, "bank %d → %d, expected +%d", before, after, cargoPaid + total - fee);
					that(c.gotMessage(player, "message.ak_trade_expansion.waybill.report"), "no chat report to the owner");

					// 50-6: the cart stays at B (it came from B now): no more sales; no destination: crates only; no waybill: nothing
					chest.setItem(2, new ItemStack(c.item(good), 4));
					cart.setAttached(RailService.DEPARTURE, new RailService.Departure(b.id(), c.level().getGameTime()));
					r = FreightService.atStation(c.level(), cart, b, cart.getAttached(RailService.DEPARTURE));
					that(!r.any() && chest.getItem(2).getCount() == 4, "a cart standing at B sold: %s", r);
					ItemStack plain = new ItemStack(ModItems.WAYBILL);
					plain.set(ModDataComponents.WAYBILL, Waybill.signed(me, player.getPlainTextName()));
					chest.setItem(0, plain);
					chest.setItem(1, crate(a, b, 10, 5, now + PriceModel.TICKS_PER_DAY));
					cart.setAttached(RailService.DEPARTURE, new RailService.Departure(a.id(), c.level().getGameTime()));
					r = FreightService.atStation(c.level(), cart, b, cart.getAttached(RailService.DEPARTURE));
					that(r.crates() == 1 && r.items() == 0 && chest.getItem(2).getCount() == 4, "no destination: %s", r);
					chest.setItem(0, ItemStack.EMPTY);
					chest.setItem(1, crate(a, b, 10, 5, now + PriceModel.TICKS_PER_DAY));
					r = FreightService.atStation(c.level(), cart, b, new RailService.Departure(a.id(), c.level().getGameTime()));
					that(!r.any() && chest.getItem(1).is(ModItems.CARGO_CRATE), "a cart without a waybill did something: %s", r);

					// 50-7: an offline owner still gets the money
					UUID offline = UUID.randomUUID();
					ItemStack theirs = new ItemStack(ModItems.WAYBILL);
					theirs.set(ModDataComponents.WAYBILL, Waybill.signed(offline, "away"));
					chest.setItem(0, theirs);
					r = FreightService.atStation(c.level(), cart, b, new RailService.Departure(a.id(), c.level().getGameTime()));
					that(r.crates() == 1 && bank(c, offline) >= 15, "offline owner: %s, bank %d", r, bank(c, offline));

					// 50-8: an expired crate is not delivered; waybills off: nothing
					chest.setItem(1, crate(a, b, 10, 5, now - 1));
					r = FreightService.atStation(c.level(), cart, b, new RailService.Departure(a.id(), c.level().getGameTime()));
					that(r.crates() == 0 && chest.getItem(1).is(ModItems.CARGO_CRATE), "an expired crate was delivered: %s", r);
					chest.setItem(1, crate(a, b, 10, 5, now + PriceModel.TICKS_PER_DAY));
					c.config(cfg -> cfg.freight.waybill = false);
					r = FreightService.atStation(c.level(), cart, b, new RailService.Departure(a.id(), c.level().getGameTime()));
					that(!r.any(), "waybills off: %s", r);
					c.config(cfg -> cfg.freight.waybill = true);
					cart.discard();
				})));
	}

	/** A crate of a transport request from {@code a} to {@code b}. */
	private static ItemStack crate(Market a, Market b, long reward, long deposit, long deadline) {
		ItemStack crate = new ItemStack(ModItems.CARGO_CRATE);
		Identifier goods = b.regularGoods().iterator().next();
		crate.set(ModDataComponents.CARGO, new Cargo(a.id(), MarketNames.name(a), b.id(), MarketNames.name(b), b.center(), b.dimension(), goods,
				GoodsCatalog.get(goods).item(), 1, reward, deposit, deadline, 1, -1));
		return crate;
	}

	private static long bank(ServerCtx c, UUID player) {
		return BankService.accounts(c.server(), player).balance(player);
	}

	/** {@code player} places a station block within {@code market} (10 east, 5 south of its center). */
	static BlockPos station(ServerCtx c, ServerPlayer player, Market market) {
		BlockPos pos = market.center().east(10).south(5);
		c.floor(pos);
		c.emptyHand(player);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModBlocks.STATION.asItem()));
		c.click(player, pos.below(), Direction.UP);
		that(c.level().getBlockState(pos).is(ModBlocks.STATION), "the station was not placed at %s", pos);
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		return pos;
	}

	// ---- 51. the coach

	private static void coach(List<ServerCase> cases) {
		cases.add(partial("coach", List.of("51-1", "51-2", "51-3", "51-4", "51-5", "51-7"),
				"鉄道でつながった2つの市場（600ブロック）に駅を置き、Aの駅を右クリックすると乗合馬車の画面にB（鉄道・運賃 40c）が出て、しゃがんで右クリックするとチャットに鉄道の説明が出て、"
						+ "「乗る」でお金が 40c 減ってBの駅の横に着き、チャットに「着きました」が出て、すぐにもう一度乗ろうとすると「少し待って」になり、"
						+ "商品を持つと値段の 5% だけ運賃が上がって（不死のトーテムは1個まで数えず、2個目から数える）前の運賃では「値段が変わった」になり、シュルカーボックスの中の荷箱でも乗れず、駅から離れると「遠い」、お金が足りないと乗れず、"
						+ "保存データを書き出して読み直しても駅の位置が残り、Bの駅のブロックを壊すとBが行き先から消え、鉄道がなくなると行き先がなくなり、"
						+ "freight.coach を OFF にすると右クリックで線路を引く画面が、route.railBuilder も OFF なら鉄道の説明が出ること",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0, 600}, (c, player, m) -> {
					Market a = m.get(0), b = m.get(1);
					MarketRegistry registry = c.registry();
					var dim = c.level().dimension();
					player.closeContainer();
					c.emptyInventory(player);
					BlockPos stationA = station(c, player, a);
					BlockPos stationB = station(c, player, b);
					registry.recordRailway(dim, a.id(), b.id(), MarketClock.now(c.level()));
					that(registry.routes(dim).result().rail(a.id(), b.id()), "no railway between A and B");

					// 51-1: the screen; Sneak + right-click: the railways in the chat
					player.teleportTo(stationA.getX() + 0.5, stationA.getY(), stationA.getZ() + 2.5);
					CoachS2C view = open(c, player, stationA);
					that(view.destinations().size() == 1 && view.destinations().getFirst().id() == b.id(), "destinations from A: %s", view.destinations());
					CoachS2C.Destination toB = view.destinations().getFirst();
					long fare = FreightMath.distanceFare(600, 20, 10, true, 0.5);
					that(toB.rail() && toB.fare() == fare && toB.distance() == 600, "B on the coach screen: %s (expected fare %d)", toB, fare);
					c.forget(player);
					player.setShiftKeyDown(true);
					c.click(player, stationA, Direction.SOUTH);
					player.setShiftKeyDown(false);
					that(c.gotMessage(player, "message.ak_trade_expansion.station.header") && c.payloads(player, CoachS2C.class).isEmpty(),
							"Sneak + right-click did not show the railways");

					// 51-2: riding
					c.giveMoney(player, 1000);
					long money = c.balance(player);
					c.forget(player);
					CoachService.ride(player, new CoachRideC2S(b.id(), fare, false));
					that(c.balance(player) == money - fare, "money %d → %d, fare %d", money, c.balance(player), fare);
					that(player.position().distanceTo(Vec3.atCenterOf(stationB)) < 5, "after the ride the player is at %s, B's station at %s", player.position(), stationB);
					that(c.gotMessage(player, "message.ak_trade_expansion.coach.arrived"), "no message about arriving");
					that(c.payloads(player, CoachS2C.class).stream().anyMatch(CoachS2C::close), "the screen was not told to close");

					// 51-4: at once again: wait
					open(c, player, stationB);
					is(TradeResult.COOLDOWN, rideResult(c, player, a.id(), fare), "riding again at once");
					c.config(cfg -> cfg.freight.coachCooldownSeconds = 0);

					// 51-3: goods raise the fare
					Identifier good = b.regularGoods().iterator().next();
					ServerCases.giveItems(player, c.item(good), 10);
					view = open(c, player, stationB);
					that(view.cargoValue() > 0 && view.destinations().getFirst().fare() > fare, "goods did not raise the fare: %s", view);
					is(FreightMath.cargoFare(view.cargoValue(), 0.05), view.cargoFare(), "5%% of the goods' value");
					that(view.destinations().getFirst().fare() == fare + view.cargoFare(), "the fare with goods: %s", view);
					long goodsValue = view.cargoValue(); // v2.43: one totem is not counted, the second is
					player.getInventory().add(new ItemStack(Items.TOTEM_OF_UNDYING));
					is(goodsValue, CoachService.cargoValue(player, b), "the value of the goods with one totem");
					player.getInventory().add(new ItemStack(Items.TOTEM_OF_UNDYING));
					that(CoachService.cargoValue(player, b) > goodsValue, "the second totem was not counted");
					view = open(c, player, stationB);
					is(TradeResult.PRICE_CHANGED, rideResult(c, player, a.id(), fare), "riding for the fare without the goods");
					c.emptyInventory(player);
					c.giveMoney(player, 1000);

					// 51-4: a crate in a shulker box; too far; too little money
					ItemStack box = new ItemStack(Items.SHULKER_BOX);
					box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(crate(b, a, 10, 5, MarketClock.now(c.level()) + 24000))));
					player.getInventory().add(box);
					open(c, player, stationB);
					is(TradeResult.CARRYING_CARGO, rideResult(c, player, a.id(), fare), "riding with a crate in a shulker box");
					c.emptyInventory(player);
					player.teleportTo(stationB.getX() + 20.5, stationB.getY(), stationB.getZ() + 0.5);
					is(TradeResult.TOO_FAR, rideResult(c, player, a.id(), fare), "riding 20 blocks from the station");
					player.teleportTo(stationB.getX() + 0.5, stationB.getY(), stationB.getZ() + 2.5);
					is(TradeResult.INSUFFICIENT_FUNDS, rideResult(c, player, a.id(), fare), "riding without money");

					// Saved and read back
					RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, c.server().registryAccess());
					MarketRegistry back = MarketRegistry.CODEC.parse(ops, MarketRegistry.CODEC.encodeStart(ops, registry).getOrThrow()).getOrThrow();
					that(back.get(b.id()).stationBlocks().contains(stationB), "B's station block was not read back");

					// 51-5: B without its station block is no destination; no railway: no destination
					that(ServerDevelopmentCases.breakBlock(player, stationB), "B's station could not be broken");
					that(!b.stationBlocks().contains(stationB) && !Stations.has(b), "B still has a station after it was broken");
					that(CoachService.destinations(registry, a).isEmpty(), "B is a destination without a station");
					station(c, player, b);
					that(CoachService.destinations(registry, a).size() == 1, "B is no destination with a new station");
					registry.pruneRailways(Long.MAX_VALUE / 2, 0);
					that(CoachService.destinations(registry, a).isEmpty(), "B is a destination without a route");

					// 51-7: the coach off: right-click opens the laying of a railway (C-9); that off too: shows the railways
					c.config(cfg -> cfg.freight.coach = false);
					c.forget(player);
					player.teleportTo(stationA.getX() + 0.5, stationA.getY(), stationA.getZ() + 2.5);
					c.emptyHand(player);
					c.click(player, stationA, Direction.SOUTH);
					that(!c.payloads(player, com.akf.tradeexpansion.network.RailWorkS2C.class).isEmpty() && c.payloads(player, CoachS2C.class).isEmpty(),
							"with the coach off, right-click did not open the railway screen");
					c.config(cfg -> cfg.route.railBuilder = false);
					c.forget(player);
					player.teleportTo(stationA.getX() + 0.5, stationA.getY(), stationA.getZ() + 2.5);
					c.emptyHand(player);
					c.click(player, stationA, Direction.SOUTH);
					that(c.gotMessage(player, "message.ak_trade_expansion.station.header") && c.payloads(player, CoachS2C.class).isEmpty(),
							"with the coach off, right-click did not show the railways");
					c.config(cfg -> {
						cfg.freight.coach = true;
						cfg.route.railBuilder = true;
						cfg.freight.coachCooldownSeconds = 10;
					});
				})));
	}

	private static void coachArrival(List<ServerCase> cases) {
		cases.add(partial("coach_arrival", List.of("51-5"),
				"Bの駅のまわり（3ブロックまで）を石でふさぐと、「乗る」が「降りられる場所がありません」になって、お金が減らず、その場から動かず、"
						+ "空いた1か所がレールか水の中の時も同じで、そこを空けるとすぐに（待ち時間なしで）乗れてその場所に着き、"
						+ "Bの駅のブロックを壊して駅舎だけにしてもBが行き先に出て、乗ると駅舎の入口の前の、体が埋まらない固い床の上に着くこと",
				ctx -> ServerFacilityCases.townMarkets(ctx, new int[] {0, 600}, (c, player, m) -> {
					Market a = m.get(0), b = m.get(1);
					MarketRegistry registry = c.registry();
					var level = c.level();
					player.closeContainer();
					c.emptyInventory(player);
					BlockPos stationA = station(c, player, a);
					BlockPos stationB = station(c, player, b);
					registry.recordRailway(level.dimension(), a.id(), b.id(), MarketClock.now(level));
					c.giveMoney(player, 1000);

					// Every place beside B's station is filled: refused, nothing paid, not moved
					List<BlockPos> filled = new ArrayList<>();
					for (BlockPos p : BlockPos.betweenClosed(stationB.offset(-3, 0, -3), stationB.offset(3, 2, 3))) {
						if (level.getBlockState(p).isAir()) filled.add(p.immutable());
					}
					for (BlockPos p : filled) level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
					noArrival(c, player, stationA, b, "with B's station walled in");

					// One gap, but with a rail or water in it: still no place
					BlockPos gap = stationB.east(2);
					that(filled.contains(gap) && filled.contains(gap.above()), "the place for the gap %s was not free", gap);
					level.setBlock(gap.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					level.setBlock(gap, Blocks.RAIL.defaultBlockState(), Block.UPDATE_ALL);
					noArrival(c, player, stationA, b, "with only a rail to stand on");
					level.setBlock(gap, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
					noArrival(c, player, stationA, b, "with only water to stand in");

					// The gap is free: the refused rides started no waiting time, and the player arrives in it
					level.setBlock(gap, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					ride(c, player, stationA, b);
					is(gap, player.blockPosition(), "the place of arrival with one gap");
					for (BlockPos p : filled) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);

					// Only a station building: in front of its entrance
					that(ServerDevelopmentCases.breakBlock(player, stationB), "B's station could not be broken");
					that(CoachService.destinations(registry, a).isEmpty(), "B is a destination without a station");
					ServerDevelopmentCases.builder(c, player, b);
					Identifier id = TradeExpansion.id("station");
					ServerDevelopmentCases.buildAndComplete(c, player, b, id);
					that(b.stationBlocks().isEmpty(), "B has station blocks: %s", b.stationBlocks());
					Facility building = b.facilities().get(id);
					player.closeContainer();
					c.emptyInventory(player);
					c.giveMoney(player, 1000);
					c.config(cfg -> cfg.freight.coachCooldownSeconds = 0);
					ride(c, player, stationA, b);
					BlockPos at = player.blockPosition();
					BlockPos front = building.front();
					that(Math.max(Math.abs(at.getX() - front.getX()), Math.abs(at.getZ() - front.getZ())) <= 3 && Math.abs(at.getY() - front.getY()) <= 1,
							"arrived at %s, the front of the station building is %s", at, front);
					that(level.noCollision(player), "the player is stuck in blocks at %s", at);
					that(level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP), "no floor under the player at %s", at);
				})));
	}

	/** At A's station: the ride to {@code b} is refused for want of a place, with nothing paid and the player not moved. */
	private static void noArrival(ServerCtx c, ServerPlayer player, BlockPos stationA, Market b, String what) {
		player.teleportTo(stationA.getX() + 0.5, stationA.getY(), stationA.getZ() + 2.5);
		long fare = open(c, player, stationA).destinations().getFirst().fare();
		long money = c.balance(player);
		Vec3 before = player.position();
		is(TradeResult.NO_ARRIVAL, rideResult(c, player, b.id(), fare), what);
		is(money, c.balance(player), "money " + what);
		that(player.position().distanceTo(before) < 0.01, "%s the player moved from %s to %s", what, before, player.position());
		that(!c.gotMessage(player, "message.ak_trade_expansion.coach.arrived"), "%s: a message about arriving", what);
	}

	/** Rides from A's station to {@code b}, its only destination, for the fare on the screen. */
	private static void ride(ServerCtx c, ServerPlayer player, BlockPos stationA, Market b) {
		player.teleportTo(stationA.getX() + 0.5, stationA.getY(), stationA.getZ() + 2.5);
		List<CoachS2C.Destination> to = open(c, player, stationA).destinations();
		that(to.size() == 1 && to.getFirst().id() == b.id(), "destinations from A: %s", to);
		long money = c.balance(player);
		is(TradeResult.SUCCESS, rideResult(c, player, b.id(), to.getFirst().fare()), "riding to B");
		is(money - to.getFirst().fare(), c.balance(player), "money after the ride");
	}

	/** Right-click on the station at {@code pos} (empty hand): the coach screen sent. */
	private static CoachS2C open(ServerCtx c, ServerPlayer player, BlockPos pos) {
		c.forget(player);
		c.emptyHand(player);
		c.click(player, pos, Direction.SOUTH);
		List<CoachS2C> views = c.payloads(player, CoachS2C.class);
		that(!views.isEmpty() && views.getLast().open(), "right-click on the station did not open the coach: %s", views);
		return views.getLast();
	}

	private static TradeResult rideResult(ServerCtx c, ServerPlayer player, long destination, long fare) {
		c.forget(player);
		CoachService.ride(player, new CoachRideC2S(destination, fare, false));
		List<CoachS2C> views = c.payloads(player, CoachS2C.class);
		that(!views.isEmpty(), "no answer to the ride");
		return views.getLast().close() ? TradeResult.SUCCESS : views.getLast().result();
	}

	private static void is(Object expected, Object actual, String what) {
		that(java.util.Objects.equals(expected, actual), "%s: expected %s but was %s", what, expected, actual);
	}
}
