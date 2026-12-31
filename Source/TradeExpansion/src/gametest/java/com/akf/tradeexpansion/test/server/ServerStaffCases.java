package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.entity.HiredHandEntity;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.SpecialtyPrices;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.staff.HiredHands;
import com.akf.tradeexpansion.staff.StaffRequests;
import com.akf.tradeexpansion.staff.StaffService;
import com.akf.tradeexpansion.staff.StaffTrading;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.full;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.list;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.markets;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.only;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.shared;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.staff;

/** Chapter 43 (design Q, v0.83): the staff improvements. */
final class ServerStaffCases {
	private ServerStaffCases() {
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("carrier_roams_to_the_best", List.of("43-1"),
				"「毎回選ぶ」で雇った運び屋が、出かけるたびに今いちばん儲かる行き先へ行き、儲かる行き先が変わると次の往復で行き先を変えること（行き先の一覧の「毎回選ぶ」の行は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.staff.accidentBase = 0;
						cfg.staff.carrierBackhaul = false;
						steadyPrices(cfg);
					});
					StaffTrading.resetDaily();
					markets(ctx, new int[] {0, 400, 800}, (c, player, m) -> {
						Market a = m.get(0), b = m.get(1), d = m.get(2);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 30_000);
						Identifier good = shared(c, a, 8, 0, b, d);
						// Dear only at the far market: worth the longer trip.
						for (Identifier g : a.goods().keySet()) a.good(g).setPressure(a.params(g).minPressure() * 0.8);
						for (Market o : List.of(b, d)) for (Identifier g : o.goods().keySet()) o.good(g).setPressure(o.params(g).maxPressure() * 0.8);
						a.good(good).setPressure(a.params(good).maxPressure() * 0.8);
						d.good(good).setPressure(d.params(good).minPressure() * 0.8);
						var hired = staff(c, player, a, StaffRequestC2S.Action.HIRE_CARRIER, 0, Employee.AUTO, Employee.ROAM, 64, 0, 0, 0, false);
						that(hired == TradeResult.SUCCESS, "hiring a roaming carrier gave %s", hired);
						StaffS2C.View e = only(c, player, a);
						that(e.roam(), "the carrier does not choose its destination");
						staff(c, player, a, StaffRequestC2S.Action.DEPOSIT_MONEY, e.id(), Employee.AUTO, 0, 0, 0, 0, 10_000, false);
						c.command(player, "aktradeex staff hurry");
						e = only(c, player, a);
						equal(Employee.Phase.OUTBOUND.ordinal(), e.phase(), "phase after buying");
						equal(d.id(), e.destination(), "the destination where the good is dear");
						// paused, it stops when it is back (instead of going out again at once)
						that(staff(c, player, a, StaffRequestC2S.Action.PAUSE, e.id(), Employee.AUTO, 0, 0, 0, 0, 0, false) == TradeResult.SUCCESS, "pausing failed");
						c.command(player, "aktradeex staff hurry"); // sells there, starts back
						c.command(player, "aktradeex staff hurry"); // home
						e = only(c, player, a);
						equal(Employee.Phase.HOME.ordinal(), e.phase(), "phase after the round trip");
						that(staff(c, player, a, StaffRequestC2S.Action.PAUSE, e.id(), Employee.AUTO, 0, 0, 0, 0, 0, false) == TradeResult.SUCCESS, "resuming failed");
						// Now it is dear at the near market only.
						d.good(good).setPressure(d.params(good).maxPressure() * 0.8);
						b.good(good).setPressure(b.params(good).minPressure() * 0.8);
						a.good(good).setPressure(a.params(good).maxPressure() * 0.8);
						// the first trip may have bought up a good with a small stock (bread: 16): stocked again
						a.good(good).setStock(a.params(good).maxStock());
						c.command(player, "aktradeex staff hurry");
						e = only(c, player, a);
						equal(b.id(), e.destination(), "the destination after the prices changed (a " + a.id() + ", b " + b.id() + ", d " + d.id() + ", " + describe(e) + ")");
						that(e.log().stream().anyMatch(l -> l.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
								&& t.getKey().equals("staff.ak_trade_expansion.log.roam_chose")), "no log line of the new destination");
					});
				}));
		cases.add(full("carrier_fulfills_shortage", List.of("9-9"), ctx -> {
			ctx.config(cfg -> {
				cfg.staff.accidentBase = 0;
				cfg.staff.carrierBackhaul = false;
				cfg.demand.fulfillCount = 4;
				cfg.demand.vigorPerPoint = 0;
			});
			markets(ctx, new int[] {0, 600}, (c, player, m) -> {
				Market a = m.get(0), b = m.get(1);
				c.command(player, "aktradeex reputation set 150");
				c.giveMoney(player, 20_000);
				Identifier good = shared(c, a, 8, 0, b);
				a.good(good).setPressure(a.params(good).maxPressure() * 0.8); // cheap here
				b.good(good).setPressure(b.params(good).minPressure() * 0.8); // dear there
				MarketUpkeep.touch(c.level(), b);
				b.clearShortages();
				b.shortages().put(good, 1.5);
				b.setVigor(60);
				var hired = staff(c, player, a, StaffRequestC2S.Action.HIRE_CARRIER, 0, good, b.id(), 20, 1_000_000, 1, 0, false);
				that(hired == TradeResult.SUCCESS, "hiring gave %s", hired);
				StaffS2C.View e = only(c, player, a);
				staff(c, player, a, StaffRequestC2S.Action.DEPOSIT_MONEY, e.id(), good, 0, 0, 0, 0, 5_000, false);
				c.command(player, "aktradeex staff hurry"); // buys, goes out
				c.forget(player);
				c.command(player, "aktradeex staff hurry"); // sells at b
				that(!b.shortages().containsKey(good), "the carrier's sale did not fulfill the shortage (sold %s)", b.shortageSold());
				equal(1, b.shortagesFulfilled(), "shortages fulfilled at the destination");
				that(Math.abs(60 + TradeExpansionConfig.get().demand.vigorGain - b.vigor()) < 1e-6, "vigor %.2f after the carrier fulfilled it", b.vigor());
				that(c.gotMessage(player, "message.ak_trade_expansion.shortage.fulfilled_grow"), "the owner was not told: %s", c.messages(player));
			});
		}));
		cases.add(partial("fixed_carrier_told_and_made_auto", List.of("43-2", "43-3"),
				"品を決めた運び屋が1日儲からないとログとチャットで一度だけ知らせ、「おまかせ」への変更で行き先と1回に運ぶ数はそのままおまかせになること（ボタンの表示は見ていない）",
				ctx -> {
					ctx.config(cfg -> cfg.staff.carrierBackhaul = false); // no empty trip for return cargo
					markets(ctx, new int[] {0, 600}, (c, player, m) -> {
						Market a = m.get(0), b = m.get(1);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 20_000);
						Identifier good = shared(c, a, 8, 0, b);
						a.good(good).setPressure(a.params(good).minPressure() * 0.8); // dear here
						b.good(good).setPressure(b.params(good).maxPressure() * 0.8); // cheap there: no profit
						var hired = staff(c, player, a, StaffRequestC2S.Action.HIRE_CARRIER, 0, good, b.id(), 20, 1_000_000, 1, 0, false);
						that(hired == TradeResult.SUCCESS, "hiring gave %s", hired);
						StaffS2C.View e = only(c, player, a);
						staff(c, player, a, StaffRequestC2S.Action.DEPOSIT_MONEY, e.id(), good, 0, 0, 0, 0, 5_000, false);
						c.command(player, "aktradeex staff hurry");
						e = only(c, player, a);
						equal(Employee.Status.NO_MARGIN.ordinal(), e.status(), "status where nothing pays");
						String key = "staff.ak_trade_expansion.log.no_margin_long";
						that(e.log().stream().noneMatch(l -> l.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && t.getKey().equals(key)),
								"told before a day had passed");
						c.command(player, "aktradeex clock advance 1.05");
						a.good(good).setPressure(a.params(good).minPressure() * 0.8);
						b.good(good).setPressure(b.params(good).maxPressure() * 0.8);
						c.forget(player);
						c.command(player, "aktradeex staff hurry");
						boolean chat = c.sent(player).stream().anyMatch(x -> x instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket p
								&& p.content().getString().contains(net.minecraft.network.chat.Component.translatable("staff.ak_trade_expansion.role.carrier").getString()));
						that(chat, "no chat line after a day without profit");
						e = only(c, player, a);
						long told = e.log().stream().filter(l -> l.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && t.getKey().equals(key)).count();
						equal(1L, told, "notices after a day");
						c.command(player, "aktradeex staff hurry");
						e = only(c, player, a);
						told = e.log().stream().filter(l -> l.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && t.getKey().equals(key)).count();
						equal(1L, told, "notices after trying again (only once)");
						var changed = staff(c, player, a, StaffRequestC2S.Action.CHANGE, e.id(), Employee.AUTO, e.destination(), e.quantity(), 1, 1, 0, false);
						that(changed == TradeResult.SUCCESS, "making it automatic gave %s", changed);
						StaffS2C.View after = only(c, player, a);
						that(after.auto(), "the carrier is not automatic");
						equal(b.id(), after.destination(), "destination after the change");
						equal(20, after.quantity(), "units per trip after the change");
					});
				}));
		cases.add(full("clerk_paid_by_share_and_faster", List.of("43-4", "43-5"), ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
			c.openStall(player, stall);
			c.command(player, "aktradeex reputation set 150");
			c.giveMoney(player, 5_000);
			StaffTrading.resetDaily();
			Identifier good = c.tradableGood(market, 0, 20);
			Item item = c.item(good);
			ServerCases.giveItems(player, item, 6);
			double x0 = market.good(good).pressure();
			var hired = staff(c, player, market, StaffRequestC2S.Action.HIRE_CLERK, 0, good, 0, 6, 0, 1, 0, false);
			that(hired == TradeResult.SUCCESS, "hiring a clerk gave %s", hired);
			c.command(player, "aktradeex staff hurry");
			StaffS2C.View e = only(c, player, market);
			int sold = 6 - e.stock();
			that(sold > 0, "the clerk sold nothing");
			double rate = TradeExpansionConfig.get().staff.clerkCommission;
			equal((long) Math.floor(e.earned() * rate), e.wages(), "the clerk's pay (a share of the sales)");
			equal(e.earned() - e.wages(), e.purse(), "the purse (sales less the pay)");
			that(Math.abs(e.commission() - rate) < 1e-9, "the pay share shown: %s", e.commission());
			double moved = market.good(good).pressure() - x0;
			double impact = TradeExpansionConfig.get().staff.clerkPriceImpact;
			that(Math.abs(moved - sold * impact) < 0.05, "selling %d moved X by %.2f (expected %.2f)", sold, moved, sold * impact);
			equal(0L, StaffService.clerkWage(market), "the clerk's daily wage");
		})));
		cases.add(full("staff_market_daily_limit", List.of("43-6"), ctx -> {
			ctx.config(cfg -> cfg.staff.marketDailyUnits = 3);
			ServerCases.withMarket(ctx, (c, player, market, stall) -> {
				c.openStall(player, stall);
				c.command(player, "aktradeex reputation set 150");
				c.giveMoney(player, 5_000);
				StaffTrading.resetDaily();
				Identifier good = c.tradableGood(market, 0, 20);
				ServerCases.giveItems(player, c.item(good), 8);
				var hired = staff(c, player, market, StaffRequestC2S.Action.HIRE_CLERK, 0, good, 0, 8, 0, 1, 0, false);
				that(hired == TradeResult.SUCCESS, "hiring a clerk gave %s", hired);
				c.command(player, "aktradeex staff hurry");
				c.command(player, "aktradeex staff hurry");
				StaffS2C.View e = only(c, player, market);
				equal(5, e.stock(), "goods left with a limit of 3 a day");
				equal(Employee.Status.MARKET_BUSY.ordinal(), e.status(), "status at the limit");
				c.command(player, "aktradeex clock advance 1");
				c.command(player, "aktradeex staff hurry");
				e = only(c, player, market);
				equal(2, e.stock(), "goods left the next day");
				StaffTrading.resetDaily();
			});
		}));
		cases.add(partial("employee_names_and_skill", List.of("71-25", "71-26"),
				"雇った運び屋と番頭に別々の名前が付き、市場の近くに立つ村人の名札と知らせに出ること。運び屋は10回目の往復を終えると腕が1になって知らせが出て、次の出発から移動が 2% 速いこと。番頭は売上 5,000c で腕が1になり、次の売り上げから歩合が 9.6% になること（記録を書きかえて、上がる直前から確かめる。前からの雇い人の名前は単体テスト）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.staff.accidentBase = 0;
						cfg.staff.carrierBackhaul = false;
						cfg.staff.showEmployees = true;
						steadyPrices(cfg);
					});
					StaffTrading.resetDaily();
					markets(ctx, new int[] {0, 600}, (c, player, m) -> {
						Market a = m.get(0), b = m.get(1);
						var server = c.level().getServer();
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 20_000);
						Identifier good = shared(c, a, 8, 0, b);
						that(staff(c, player, a, StaffRequestC2S.Action.HIRE_CARRIER, 0, good, b.id(), 4, 1_000_000, 1, 0, false) == TradeResult.SUCCESS, "hiring a carrier failed");
						int carrier = only(c, player, a).id();
						ServerCases.giveItems(player, c.item(good), 12);
						that(staff(c, player, a, StaffRequestC2S.Action.HIRE_CLERK, 0, good, 0, 12, 0, 1, 0, false) == TradeResult.SUCCESS, "hiring a clerk failed");
						StaffS2C.View v = view(c, player, a, carrier);
						StaffS2C.View w = list(c, player, a).stream().filter(x -> x.id() != carrier).findFirst().orElseThrow();
						int clerk = w.id();
						that(v.name() >= 0 && w.name() >= 0 && v.name() != w.name(), "names of the carrier and the clerk: %d, %d", v.name(), w.name());
						equal(0, v.level(), "skill of a new carrier");
						equal(0, w.level(), "skill of a new clerk");
						HiredHands.update(server, MarketRegistry.get(server));
						String name = net.minecraft.network.chat.Component.translatable(com.akf.tradeexpansion.core.ResidentMath.nameKey(w.name())).getString();
						that(hands(c, a).stream().anyMatch(h -> h.getCustomName().getString().contains(name)), "no villager is called %s: %s", name,
								hands(c, a).stream().map(h -> h.getCustomName().getString()).toList());

						// The carrier's tenth round trip.
						a.good(good).setPressure(a.params(good).maxPressure() * 0.8);
						b.good(good).setPressure(b.params(good).minPressure() * 0.8);
						staff(c, player, a, StaffRequestC2S.Action.PAUSE, clerk, good, 0, 0, 0, 0, 0, false);
						staff(c, player, a, StaffRequestC2S.Action.DEPOSIT_MONEY, carrier, good, 0, 0, 0, 0, 5_000, false);
						com.akf.tradeexpansion.test.StaffRecords.set(server, carrier, 9, 0);
						c.command(player, "aktradeex staff hurry");
						v = view(c, player, a, carrier);
						equal(Employee.Phase.OUTBOUND.ordinal(), v.phase(), "phase after buying");
						long plain = com.akf.tradeexpansion.core.StaffMath.travelTicks(MarketRegistry.linkedDistance(a, b), TradeExpansionConfig.get().staff.carrierBlocksPerDay);
						equal(plain, v.nextTime() - v.phaseStart(), "ticks of the tenth trip");
						c.command(player, "aktradeex staff hurry");
						c.forget(player);
						a.good(good).setPressure(a.params(good).maxPressure() * 0.8);
						b.good(good).setPressure(b.params(good).minPressure() * 0.8);
						c.command(player, "aktradeex staff hurry"); // home
						List<?> sent = List.copyOf(c.sent(player)); // asking for the list forgets them
						v = view(c, player, a, carrier);
						equal(10, v.trips(), "round trips");
						equal(1, v.level(), "skill after the tenth");
						that(logged(v, "skill_carrier"), "no log line of the carrier's skill");
						String who = net.minecraft.network.chat.Component.translatable(com.akf.tradeexpansion.core.ResidentMath.nameKey(v.name())).getString();
						that(sent.stream().anyMatch(x -> x instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket p
								&& p.content().getString().contains(who)), "no chat line with the name %s: %s", who, sent);
						if (v.phase() == Employee.Phase.HOME.ordinal()) {
							c.command(player, "aktradeex staff hurry");
							v = view(c, player, a, carrier);
						}
						equal(Employee.Phase.OUTBOUND.ordinal(), v.phase(), "phase of the eleventh trip (" + describe(v) + ")");
						equal(Math.round(plain * 0.98), v.nextTime() - v.phaseStart(), "ticks of the eleventh trip");

						// The clerk reaches 5,000c.
						staff(c, player, a, StaffRequestC2S.Action.PAUSE, carrier, good, 0, 0, 0, 0, 0, false);
						staff(c, player, a, StaffRequestC2S.Action.PAUSE, clerk, good, 0, 0, 0, 0, 0, false);
						double rate = TradeExpansionConfig.get().staff.clerkCommission;
						com.akf.tradeexpansion.test.StaffRecords.set(server, clerk, 0, 4_999);
						w = view(c, player, a, clerk);
						equal(0, w.level(), "skill at 4,999c");
						long wages = w.wages();
						Sale first = sale(c, player, a, clerk, good, w);
						equal((long) Math.floor(first.sales() * rate + 1e-9), first.after().wages() - wages, "the pay for the sale that reached 5,000c");
						equal(1, first.after().level(), "skill after it");
						that(logged(first.after(), "skill_clerk"), "no log line of the clerk's skill");
						that(Math.abs(first.after().commission() - rate * 0.96) < 1e-9, "the share shown: %s", first.after().commission());
						if (first.after().stock() > 0) {
							Sale second = sale(c, player, a, clerk, good, first.after());
							equal((long) Math.floor(second.sales() * (rate * 0.96)), second.after().wages() - first.after().wages(), "the pay after it got better");
						}
					});
				}));
		cases.add(partial("employees_stand_at_home", List.of("43-7", "43-8"),
				"番頭と、雇った村にいる運び屋が村人として市場の近くに立ち（名前つき）、持ち主が話しかけると交易画面が雇い人タブで開き、ほかの人には開かないこと。運び屋が出かけると消え、解雇すると消えること（村人の見た目は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.staff.accidentBase = 0;
						cfg.staff.carrierBackhaul = false;
						cfg.staff.showEmployees = true;
						steadyPrices(cfg);
					});
					StaffTrading.resetDaily();
					markets(ctx, new int[] {0, 600}, (c, player, m) -> {
						Market a = m.get(0), b = m.get(1);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 20_000);
						Identifier good = shared(c, a, 8, 0, b);
						var hired = staff(c, player, a, StaffRequestC2S.Action.HIRE_CARRIER, 0, Employee.AUTO, b.id(), 64, 0, 0, 0, false);
						that(hired == TradeResult.SUCCESS, "hiring gave %s", hired);
						StaffS2C.View e = only(c, player, a);
						HiredHands.update(c.level().getServer(), MarketRegistry.get(c.level().getServer()));
						List<HiredHandEntity> hands = hands(c, a);
						equal(1, hands.size(), "employees standing at the market");
						HiredHandEntity hand = hands.getFirst();
						equal(e.id(), hand.employeeId(), "the employee standing there");
						that(hand.hasCustomName() && hand.getCustomName().getString().contains(player.getPlainTextName()), "no name: %s", hand.getCustomName());
						that(hand.isInvulnerable() && !hand.isPushable(), "the employee can be hurt or pushed");
						player.closeContainer();
						c.emptyHand(player);
						player.teleportTo(hand.getX() + 1, hand.getY(), hand.getZ());
						player.interactOn(hand, InteractionHand.MAIN_HAND, Vec3.ZERO);
						that(player.containerMenu instanceof MarketMenu menu && menu.marketId() == a.id() && menu.initialTab().equals("staff:" + e.id()),
								"talking to the employee did not open the staff tab");
						that(player.containerMenu.stillValid(player), "the screen opened by the employee is not valid");
						player.closeContainer();
						ServerPlayer other = c.player(hand.blockPosition().east());
						other.interactOn(hand, InteractionHand.MAIN_HAND, Vec3.ZERO);
						that(!(other.containerMenu instanceof MarketMenu), "someone else's employee opened a trade screen");
						ServerChapterCases.openAt(c, player, m, 0);
						// It leaves on a trip: dear at B.
						a.good(good).setPressure(a.params(good).maxPressure() * 0.8);
						b.good(good).setPressure(b.params(good).minPressure() * 0.8);
						staff(c, player, a, StaffRequestC2S.Action.DEPOSIT_MONEY, e.id(), Employee.AUTO, 0, 0, 0, 0, 5_000, false);
						c.command(player, "aktradeex staff hurry");
						equal(Employee.Phase.OUTBOUND.ordinal(), only(c, player, a).phase(), "phase after buying");
						HiredHands.update(c.level().getServer(), MarketRegistry.get(c.level().getServer()));
						that(hand.isRemoved(), "the carrier still stands at home while on a trip");
						// paused, it stops when it is back (whether another trip pays depends on the good the markets have)
						that(staff(c, player, a, StaffRequestC2S.Action.PAUSE, e.id(), Employee.AUTO, 0, 0, 0, 0, 0, false) == TradeResult.SUCCESS, "pausing failed");
						c.command(player, "aktradeex staff hurry");
						c.command(player, "aktradeex staff hurry");
						StaffS2C.View back = only(c, player, a);
						equal(Employee.Phase.HOME.ordinal(), back.phase(), "phase after the trip (" + describe(back) + ")");
						HiredHands.update(c.level().getServer(), MarketRegistry.get(c.level().getServer()));
						equal(1, hands(c, a).size(), "employees standing after the trip");
						var dismissed = staff(c, player, a, StaffRequestC2S.Action.DISMISS, e.id(), Employee.AUTO, 0, 0, 0, 0, 0, false);
						that(dismissed == TradeResult.SUCCESS, "dismissing gave %s", dismissed);
						HiredHands.update(c.level().getServer(), MarketRegistry.get(c.level().getServer()));
						equal(0, hands(c, a).size(), "employees standing after the dismissal");
					});
				}));
		cases.add(partial("employee_stands_outdoors", List.of("43-10"),
				"番頭が立っている所に家を建てて立ち直させることを8回くり返すと、低い屋根の上・天井の高い部屋の中・屋台から2ブロック以内に立たず、空いた地面に立つこと。まわりが全部家でもどこかには立つこと（本物の村の家では見ていない）",
				ctx -> {
					ctx.config(cfg -> cfg.staff.showEmployees = true);
					// The second market: the first one stands within the walls of the test structure, with little room around it.
					markets(ctx, new int[] {0, 600}, (c, player, m) -> {
						Market market = m.get(1);
						var stall = market.center();
						that(c.isStall(stall), "no stall at the center %s", stall.toShortString());
						var server = c.level().getServer();
						ServerChapterCases.openAt(c, player, m, 1);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 5_000);
						var hired = staff(c, player, market, StaffRequestC2S.Action.HIRE_CLERK, 0, c.tradableGood(market, 0, 20), 0, 0, 0, 1, 0, false);
						that(hired == TradeResult.SUCCESS, "hiring a clerk gave %s", hired);
						int id = only(c, player, market).id();
						HiredHands.update(server, MarketRegistry.get(server));
						var level = c.level();
						int ground = stall.getY();
						// The test floor is one block thick over a gap, like a roof: make it ground.
						java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> under = new java.util.HashMap<>();
						for (var p : net.minecraft.core.BlockPos.betweenClosed(stall.offset(-9, -5, -9), stall.offset(9, -2, 9))) {
							under.put(p.immutable(), level.getBlockState(p));
							level.setBlock(p, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2 | 16);
						}
						c.atCleanUp(() -> {
							under.forEach((p, was) -> level.setBlock(p, was, 2 | 16));
							for (var p : net.minecraft.core.BlockPos.betweenClosed(stall.offset(-9, 0, -9), stall.offset(9, 6, 9))) {
								if (!p.equals(stall)) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
							}
						});
						// A second stall where the clerk stands now: it must not stand right beside that one either.
						net.minecraft.core.BlockPos first = hands(c, market).getFirst().blockPosition();
						level.setBlockAndUpdate(first, com.akf.tradeexpansion.registry.ModBlocks.MARKET_STALL.defaultBlockState());
						java.util.Set<net.minecraft.core.BlockPos> covered = new java.util.HashSet<>();
						for (int i = 0; i < 8; i++) {
							net.minecraft.core.BlockPos at = standAgain(c, player, market, id);
							String where = "stand " + i + " at " + at.toShortString() + " (stall " + stall.toShortString() + ")";
							that(!covered.contains(at.atY(ground)), "%s: on or in a house", where);
							equal(ground, at.getY(), where + ": height");
							for (var s : List.of(stall, first)) {
								that(Math.max(Math.abs(at.getX() - s.getX()), Math.abs(at.getZ() - s.getZ())) > 2, "%s: beside the stall at %s", where, s.toShortString());
							}
							// in turn a low roof (it can be stood on) and a high one (there is room under it)
							int roof = i % 2 == 0 ? 2 : 4;
							for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
								net.minecraft.core.BlockPos p = at.offset(dx, 0, dz);
								if (p.equals(stall) || p.equals(first)) continue;
								level.setBlockAndUpdate(p.above(roof), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
								covered.add(p);
							}
						}
						// Houses everywhere: it still stands somewhere.
						for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
							level.setBlockAndUpdate(stall.offset(dx, 4, dz), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState());
						}
						standAgain(c, player, market, id);
					});
				}));
		cases.add(partial("employees_stand_apart", List.of("43-10"),
				"村の屋台と同じ 7×7 の石の床のまわりだけが草地の市場で番頭を6人雇うと、全員が草地に立ち、同じ場所や隣のブロックに重ならないこと",
				ctx -> {
					ctx.config(cfg -> {
						cfg.staff.showEmployees = true;
						cfg.staff.maxPerPlayer = 6;
					});
					markets(ctx, new int[] {0, 600}, (c, player, m) -> {
						Market market = m.get(1);
						var stall = market.center();
						var level = c.level();
						java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.HashMap<>();
						for (var p : net.minecraft.core.BlockPos.betweenClosed(stall.offset(-9, -5, -9), stall.offset(9, -1, 9))) {
							was.put(p.immutable(), level.getBlockState(p));
							boolean floor = Math.abs(p.getX() - stall.getX()) <= 3 && Math.abs(p.getZ() - stall.getZ()) <= 3;
							level.setBlock(p, (floor || p.getY() < stall.getY() - 1 ? net.minecraft.world.level.block.Blocks.COBBLESTONE
									: net.minecraft.world.level.block.Blocks.GRASS_BLOCK).defaultBlockState(), 2 | 16);
						}
						c.atCleanUp(() -> was.forEach((p, state) -> level.setBlock(p, state, 2 | 16)));
						ServerChapterCases.openAt(c, player, m, 1);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 50_000);
						for (int i = 0; i < 6; i++) {
							var hired = staff(c, player, market, StaffRequestC2S.Action.HIRE_CLERK, 0, c.tradableGood(market, 0, 20), 0, 0, 0, 1, 0, false);
							that(hired == TradeResult.SUCCESS, "hiring clerk %d gave %s", i, hired);
						}
						HiredHands.update(level.getServer(), MarketRegistry.get(level.getServer()));
						List<HiredHandEntity> hands = hands(c, market);
						equal(6, hands.size(), "villagers of the six clerks");
						for (HiredHandEntity a : hands) {
							var at = a.blockPosition();
							that(level.getBlockState(at.below()).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK), "a clerk at %s is not on the grass", at.toShortString());
							for (HiredHandEntity b : hands) {
								if (a == b) continue;
								that(Math.max(Math.abs(at.getX() - b.getBlockX()), Math.abs(at.getZ() - b.getBlockZ())) > 1, "two clerks together at %s and %s",
										at.toShortString(), b.blockPosition().toShortString());
							}
						}
					});
				}));
		cases.add(partial("clerk_buys_ordered_specials", List.of("55-2", "55-3", "55-4"),
				"預ける数0で雇った番頭に注文すると、品が掘り出し物でない間は「掘り出し物待ち」で、掘り出し物に出ると所持金で注文の数だけ買い（給金は買った額の1割、ログに出る）、注文が消え、上限より高いと「値下がり待ち」で買わず、数0で注文が取り消され、「引取」で買った品を受け取れ、市場の品揃えにある品は注文できないこと（チャット・所持金不足・画面は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
			// v1.11 (Q-2): a clerk buys the goods of its orders when they are today's specials at its home market
			c.openStall(player, stall);
			c.command(player, "aktradeex reputation set 150");
			c.giveMoney(player, 20_000);
			StaffTrading.resetDaily();
			Identifier special = cheapestOrderable(market);
			that(special != null, "no good may be ordered here");
			var hired = staff(c, player, market, StaffRequestC2S.Action.HIRE_CLERK, 0, c.tradableGood(market, 0, 20), 0, 0, 0, 1, 0, false);
			that(hired == TradeResult.SUCCESS, "hiring a clerk with nothing to sell gave %s", hired);
			int id = only(c, player, market).id();
			that(staff(c, player, market, StaffRequestC2S.Action.DEPOSIT_MONEY, id, special, 0, 0, 0, 0, 10_000, false) == TradeResult.SUCCESS, "depositing failed");
			var ordered = staff(c, player, market, StaffRequestC2S.Action.ORDER, id, special, -1, 3, 1_000_000, 0, 0, false);
			that(ordered == TradeResult.SUCCESS, "ordering gave %s", ordered);
			c.command(player, "aktradeex staff hurry");
			StaffS2C.View e = only(c, player, market);
			equal(1, e.orders().size(), "orders before the good is a special");
			equal(0, e.boughtItems(), "goods bought before the good is a special");
			equal(Employee.Status.WAIT_SPECIAL.ordinal(), e.status(), "status while waiting (" + describe(e) + ")");
			// It turns up as today's special (the market's specials of today were chosen when the stall was opened).
			long now = MarketClock.now(c.levelOf(market));
			market.addGood(special, new GoodState(1.0, 0, 5, now));
			market.specials().add(special);
			market.good(special).setStock(5);
			long price = PriceModel.sumBuy(market.params(special), 0, 3);
			c.command(player, "aktradeex staff hurry");
			e = only(c, player, market);
			equal(3, e.boughtItems(), "goods bought for the order (" + describe(e) + ")");
			equal(0, e.orders().size(), "orders after buying the count");
			equal(2, (int) Math.floor(market.good(special).stock()), "the special's stock left");
			long pay = (long) Math.floor(price * StaffService.clerkCommission(market));
			equal(pay, e.wages(), "the clerk's pay (a share of the price)");
			equal(10_000 - price - pay, e.purse(), "the purse after buying");
			that(e.log().stream().anyMatch(l -> l.getString().contains("×3")), "no log line of the purchase: %s", e.log());
			// Above the highest price it waits.
			that(staff(c, player, market, StaffRequestC2S.Action.ORDER, id, special, -1, 1, 1, 0, 0, false) == TradeResult.SUCCESS, "ordering again failed");
			c.command(player, "aktradeex staff hurry");
			e = only(c, player, market);
			equal(3, e.boughtItems(), "goods bought above the highest price");
			equal(Employee.Status.WAIT_PRICE.ordinal(), e.status(), "status above the highest price");
			// The order is cancelled with 0, and the goods are taken.
			that(staff(c, player, market, StaffRequestC2S.Action.ORDER, id, special, -1, 0, 1, 0, 0, false) == TradeResult.SUCCESS, "cancelling failed");
			equal(0, only(c, player, market).orders().size(), "orders after cancelling");
			Item item = c.item(special);
			int before = c.count(player, item);
			that(staff(c, player, market, StaffRequestC2S.Action.WITHDRAW_ITEMS, id, special, 0, 0, 0, 0, 0, false) == TradeResult.SUCCESS, "taking the goods failed");
			equal(before + 3, c.count(player, item), "items the player took");
			equal(0, only(c, player, market).boughtItems(), "goods left after taking them");
			// A good the market deals in openly cannot be ordered.
			Identifier regular = c.tradableGood(market, 0, 20);
			var own = staff(c, player, market, StaffRequestC2S.Action.ORDER, id, regular, -1, 1, 100, 0, 0, false);
			that(own == TradeResult.NOT_AVAILABLE, "ordering one of the market's own goods gave %s", own);
			staff(c, player, market, StaffRequestC2S.Action.DISMISS, id, special, 0, 0, 0, 0, 0, false);
		})));
		cases.add(partial("employee_villager_hidden_and_placed", List.of("56-1", "56-2", "56-3"),
				"番頭の村人の姿を隠すと消え、出すとまた立ち、「場所を選ぶ」で画面が閉じ、床のブロックの右クリックでその上に移り（頭の上がふさがった所・市場の外では断られて選び続け）、選んだ後の右クリックはふつうに戻り、場所をふさぐと自動の場所に、空くと戻り、「自動の場所に戻す」で元の場所に戻ること（画面のボタン・チャットの文・しゃがんでやめる・30秒の期限・入り直しは見ていない）",
				ctx -> {
					ctx.config(cfg -> cfg.staff.showEmployees = true);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						var server = c.level().getServer();
						var registry = MarketRegistry.get(server);
						c.openStall(player, stall);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 5_000);
						var hired = staff(c, player, market, StaffRequestC2S.Action.HIRE_CLERK, 0, c.tradableGood(market, 0, 20), 0, 0, 0, 1, 0, false);
						that(hired == TradeResult.SUCCESS, "hiring a clerk gave %s", hired);
						int id = only(c, player, market).id();
						Identifier none = Employee.AUTO;
						HiredHands.update(server, registry);
						equal(1, hands(c, market).size(), "villagers before hiding");
						net.minecraft.core.BlockPos auto = hands(c, market).getFirst().blockPosition();
						// hidden: it goes away, and stays away
						that(staff(c, player, market, StaffRequestC2S.Action.HIDE, id, none, 0, 0, 0, 0, 1, false) == TradeResult.SUCCESS, "hiding failed");
						HiredHands.update(server, registry);
						equal(0, hands(c, market).size(), "villagers after hiding");
						that(only(c, player, market).hidden(), "the list does not say it is hidden");
						that(staff(c, player, market, StaffRequestC2S.Action.HIDE, id, none, 0, 0, 0, 0, 0, false) == TradeResult.SUCCESS, "showing failed");
						HiredHands.update(server, registry);
						equal(1, hands(c, market).size(), "villagers after showing");
						// "choose the place": the screen closes, and the next right-click on a floor block inside the market decides
						net.minecraft.world.phys.Vec3 start = player.position();
						net.minecraft.core.BlockPos here = market.center().offset(10, 0, 10);
						floor(c, here);
						var picking = staff(c, player, market, StaffRequestC2S.Action.STAND, id, none, 0, 0, 0, 0, 1, false);
						that(picking == TradeResult.SUCCESS, "choosing the place gave %s", picking);
						that(!(player.containerMenu instanceof MarketMenu), "the trade screen stays open while choosing the place");
						// a block above the floor: refused, still choosing
						c.level().setBlockAndUpdate(here, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
						click(c, player, here.below());
						that(standOf(registry, id).isEmpty(), "a place with no room was taken");
						c.level().setBlockAndUpdate(here, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
						// outside the market: refused
						net.minecraft.core.BlockPos outside = market.center().offset(TradeExpansionConfig.get().market.levelRadius + 8, 0, 0);
						floor(c, outside);
						click(c, player, outside.below());
						that(standOf(registry, id).isEmpty(), "a place outside the market was taken");
						// the floor inside the market
						click(c, player, here.below());
						HiredHands.update(server, registry);
						that(here.equals(hands(c, market).getFirst().blockPosition()), "where the villager stands: %s", hands(c, market).getFirst().blockPosition());
						that(java.util.Optional.of(here).equals(standOf(registry, id)), "the place in the list: %s", standOf(registry, id));
						// choosing is over: another right-click is a plain one
						that(StaffRequests.pickPlace(player, c.level(), hit(here.below())) == net.minecraft.world.InteractionResult.PASS, "still choosing after the place was taken");
						// a block put on the place: the automatic place until it is free again
						c.level().setBlockAndUpdate(here, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
						HiredHands.update(server, registry);
						that(auto.equals(hands(c, market).getFirst().blockPosition()), "where it stands with its place blocked: %s", hands(c, market).getFirst().blockPosition());
						c.level().setBlockAndUpdate(here, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
						HiredHands.update(server, registry);
						that(here.equals(hands(c, market).getFirst().blockPosition()), "where it stands with its place free again: %s", hands(c, market).getFirst().blockPosition());
						player.closeContainer();
						player.teleportTo(start.x, start.y, start.z);
						c.openStall(player, stall);
						// back to the automatic place
						that(staff(c, player, market, StaffRequestC2S.Action.STAND, id, none, 0, 0, 0, 0, 0, false) == TradeResult.SUCCESS, "the automatic place failed");
						HiredHands.update(server, registry);
						that(auto.equals(hands(c, market).getFirst().blockPosition()), "the automatic place: %s", hands(c, market).getFirst().blockPosition());
						that(only(c, player, market).stand().isEmpty(), "the list still has a place");
						staff(c, player, market, StaffRequestC2S.Action.DISMISS, id, none, 0, 0, 0, 0, 0, false);
					});
				}));
		return cases;
	}

	/** v1.12: the saved place of employee {@code id} (the staff list is sent only while the trade screen is open). */
	private static java.util.Optional<net.minecraft.core.BlockPos> standOf(MarketRegistry registry, int id) {
		for (Employee e : registry.employees()) if (e.id() == id) return e.stand();
		return java.util.Optional.empty();
	}

	/** v1.12: a floor block below {@code pos} and two free blocks from it. */
	/** What a clerk sold for in one step, and the clerk after it. */
	private record Sale(long sales, StaffS2C.View after) {
	}

	/** The good is dear again and the clerk {@code before} sells some. */
	private static Sale sale(ServerCtx c, ServerPlayer player, Market market, int clerk, Identifier good, StaffS2C.View before) {
		market.good(good).setPressure(market.params(good).minPressure() * 0.8);
		c.command(player, "aktradeex staff hurry");
		StaffS2C.View after = view(c, player, market, clerk);
		that(after.earned() > before.earned(), "the clerk sold nothing (%s)", describe(after));
		return new Sale(after.earned() - before.earned(), after);
	}

	private static StaffS2C.View view(ServerCtx c, ServerPlayer player, Market market, int id) {
		return list(c, player, market).stream().filter(x -> x.id() == id).findFirst().orElseThrow();
	}

	private static boolean logged(StaffS2C.View v, String key) {
		return v.log().stream().anyMatch(l -> l.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
				&& t.getKey().equals("staff.ak_trade_expansion.log." + key));
	}

	private static void floor(ServerCtx c, net.minecraft.core.BlockPos pos) {
		c.level().setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
		c.level().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
		c.level().setBlockAndUpdate(pos.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
	}

	private static net.minecraft.world.phys.BlockHitResult hit(net.minecraft.core.BlockPos pos) {
		return new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0, 0.5, 0), net.minecraft.core.Direction.UP, pos, false);
	}

	/** v1.12: the player right-clicks the top of {@code pos} while choosing a place (it must be taken by the choice). */
	private static void click(ServerCtx c, ServerPlayer player, net.minecraft.core.BlockPos pos) {
		var result = StaffRequests.pickPlace(player, c.level(), hit(pos));
		that(result == net.minecraft.world.InteractionResult.SUCCESS, "right-clicking while choosing gave %s", result);
	}

	/** v1.11: the cheapest good a clerk at {@code market} may be given an order for (not on its list, plain, buyable). */
	private static Identifier cheapestOrderable(Market market) {
		Identifier best = null;
		double price = Double.MAX_VALUE;
		for (var entry : GoodsCatalog.all().entrySet()) {
			var def = entry.getValue();
			if (!def.buy() || def.unit() != 1 || def.autoAdd().isPresent() || market.good(entry.getKey()) != null) continue;
			if (SpecialtyPrices.buysOnly(market, entry.getKey())) continue;
			if (def.basePrice() < price) {
				price = def.basePrice();
				best = entry.getKey();
			}
		}
		return best;
	}

	/** The status and the log of an employee, for the failure messages. */
	/**
	 * Nothing else moves the prices the case sets: in a full run, rival campaigns, market events, the weather, trends and
	 * shortages left by earlier cases (or starting on a day boundary) could change which trip pays, and the cases failed
	 * now and then (TODO 26-11-23). The employees' daily limit of earlier cases is reset by the callers.
	 */
	private static void steadyPrices(TradeExpansionConfig cfg) {
		cfg.rivals.enabled = false;
		cfg.events.enabled = false;
		cfg.weather.enabled = false;
		cfg.trend.popularCount = 0;
		cfg.trend.unpopularCount = 0;
		cfg.demand.maxShortages = 0;
	}

	private static String describe(StaffS2C.View e) {
		return "status " + Employee.Status.values()[e.status()] + ", phase " + Employee.Phase.values()[e.phase()] + ", purse " + e.purse() + ", log "
				+ e.log().stream().map(net.minecraft.network.chat.Component::getString).toList();
	}

	/** Hides the only employee and shows it again, so that a place is looked for anew. @return where it stands */
	private static net.minecraft.core.BlockPos standAgain(ServerCtx c, ServerPlayer player, Market market, int id) {
		var server = c.level().getServer();
		for (int hide = 1; hide >= 0; hide--) {
			that(staff(c, player, market, StaffRequestC2S.Action.HIDE, id, Employee.AUTO, 0, 0, 0, 0, hide, false) == TradeResult.SUCCESS, "hiding (%d) failed", hide);
			HiredHands.update(server, MarketRegistry.get(server));
		}
		equal(1, hands(c, market).size(), "villagers after hiding and showing");
		return hands(c, market).getFirst().blockPosition();
	}

	private static List<HiredHandEntity> hands(ServerCtx c, Market market) {
		return c.levelOf(market).getEntitiesOfClass(HiredHandEntity.class, new AABB(market.center()).inflate(16), h -> !h.isRemoved());
	}
}
