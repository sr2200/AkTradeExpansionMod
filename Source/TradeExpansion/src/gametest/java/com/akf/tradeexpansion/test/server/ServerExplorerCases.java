package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.adventure.Provenance;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.staff.StaffService;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.markets;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.only;
import static com.akf.tradeexpansion.test.server.ServerChapterCases.staff;

/** Chapter 68 (design Q-7, v1.61): the explorer. */
final class ServerExplorerCases {
	private ServerExplorerCases() {
	}

	private static final Identifier PYRAMID = Identifier.withDefaultNamespace("desert_pyramid");
	private static final Identifier CITY = Identifier.withDefaultNamespace("ancient_city");

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("explorer", List.of("68-2", "68-3", "68-4", "68-5"),
				"探検家を雇うと、所持金が足りる時に給金を払い市場で食料を買って出かけ（食料の在庫が減る）、帰ると遺跡の戦利品を持ち帰って「引取」で受け取れること、"
						+ "しくじると手ぶらで休むこと、行き先を変えられること、荷がいっぱいだと出かけず受け取ると出かけること、出かけている間は解雇できないこと"
						+ "（画面の表示・村人の姿は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.staff.quitChance = 0;
						cfg.staff.explorerHireFee = 500;
						cfg.staff.explorerFeePerDay = 100;
						cfg.staff.explorerProvisionsPerDay = 4;
						cfg.staff.explorerRestDays = 1.0;
						cfg.staff.explorerMaxFinds = 27;
						cfg.staff.explorerSites = new ArrayList<>(List.of(
								"minecraft:desert_pyramid|minecraft:chests/desert_pyramid|3|1.0|1.0|minecraft:sandstone",
								"minecraft:ancient_city|minecraft:chests/ancient_city|2|1.0|0.0|minecraft:sculk"));
					});
					StaffService.resetDaily();
					markets(ctx, new int[] {0}, (c, player, m) -> {
						Market a = m.get(0);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 30_000);
						List<Identifier> foods = foods(a);
						that(!foods.isEmpty(), "the test market sells no food (%s)", a.goods().keySet());
						for (Identifier g : foods) a.good(g).setStock(a.params(g).maxStock());
						// the sites come with the list
						c.forget(player);
						StaffService.handle(player, new StaffRequestC2S(a.id(), StaffRequestC2S.Action.LIST, 0, Employee.AUTO, 0, 0, 0, 0, 0, false));
						List<StaffS2C.Site> sites = c.payloads(player, StaffS2C.class).getLast().sites();
						equal(2, sites.size(), "sites listed");
						equal(100, sites.getFirst().fee(), "the pay of one expedition");
						equal(4, sites.getFirst().provisions(), "the food of one expedition");
						// not a site
						TradeResult wrong = staff(c, player, a, StaffRequestC2S.Action.HIRE_EXPLORER, 0, Identifier.withDefaultNamespace("igloo"), -1, 0, 0, 0, 0, false);
						equal(TradeResult.NOT_AVAILABLE.ordinal(), wrong == null ? -1 : wrong.ordinal(), "hiring for a site not listed");
						long money = c.balance(player);
						TradeResult hired = staff(c, player, a, StaffRequestC2S.Action.HIRE_EXPLORER, 0, PYRAMID, -1, 0, 0, 0, 0, false);
						that(hired == TradeResult.SUCCESS, "hiring an explorer gave %s", hired);
						equal(500, money - c.balance(player), "the hire fee paid");
						StaffS2C.View e = only(c, player, a);
						equal(Employee.Role.EXPLORER.ordinal(), e.role(), "role");
						// no money: it waits
						c.command(player, "aktradeex staff hurry");
						e = only(c, player, a);
						equal(Employee.Phase.HOME.ordinal(), e.phase(), "phase without money");
						equal(Employee.Status.WAIT_FUNDS.ordinal(), e.status(), "status without money");
						// with money it pays itself, buys food here and sets out
						double foodBefore = foodStock(a, foods);
						staff(c, player, a, StaffRequestC2S.Action.DEPOSIT_MONEY, e.id(), PYRAMID, 0, 0, 0, 0, 2_000, false);
						c.command(player, "aktradeex staff hurry");
						e = only(c, player, a);
						that(e.phase() == Employee.Phase.OUTBOUND.ordinal(), "the explorer did not set out (phase %s, status %s)", e.phase(), e.status());
						that(foodStock(a, foods) < foodBefore, "no food was bought (stock %.1f before, %.1f after)", foodBefore, foodStock(a, foods));
						that(e.spent() > 0, "the food cost nothing");
						equal(100, e.wages(), "the pay taken");
						equal(2_000 - 100 - e.spent(), e.purse(), "the purse after setting out");
						that(logged(e, "explore_departed"), "no log line of setting out");
						// paused on the way, it stays home when it is back
						that(staff(c, player, a, StaffRequestC2S.Action.PAUSE, e.id(), PYRAMID, 0, 0, 0, 0, 0, false) == TradeResult.SUCCESS, "pausing failed");
						// dismissing while away is refused
						TradeResult away = staff(c, player, a, StaffRequestC2S.Action.DISMISS, e.id(), PYRAMID, 0, 0, 0, 0, 0, false);
						equal(TradeResult.STAFF_AWAY.ordinal(), away == null ? -1 : away.ordinal(), "dismissing while away");
						// back with the pyramid's loot (paused: it stays home)
						c.forget(player);
						c.command(player, "aktradeex staff hurry");
						that(c.gotMessage(player, "staff.ak_trade_expansion.chat"), "the owner was not told: %s", c.messages(player));
						e = only(c, player, a);
						equal(Employee.Phase.HOME.ordinal(), e.phase(), "phase after the expedition");
						that(e.stock() > 0, "it brought nothing back: %s", e.log());
						that(logged(e, "explore_found"), "no log line of the finds");
						Employee held = employee(c, e.id());
						for (ItemStack s : held.finds()) {
							if (!s.is(GoodsGroups.RELIC_ITEMS)) continue;
							Provenance p = s.get(ModDataComponents.PROVENANCE);
							that(p != null && p.site().equals(PYRAMID), "a relic from the pyramid has provenance %s", p);
						}
						int finds = e.stock();
						int before = items(player);
						TradeResult taken = staff(c, player, a, StaffRequestC2S.Action.WITHDRAW_ITEMS, e.id(), PYRAMID, 0, 0, 0, 0, 0, false);
						that(taken == TradeResult.SUCCESS, "taking the finds gave %s", taken);
						equal(finds, items(player) - before, "items taken");
						equal(0, only(c, player, a).stock(), "finds left with the explorer");
						// another site where it always fails: it comes back hurt and empty-handed
						that(staff(c, player, a, StaffRequestC2S.Action.CHANGE, e.id(), CITY, 0, 0, 0, 0, 0, false) == TradeResult.SUCCESS, "changing the site failed");
						that(CITY.equals(only(c, player, a).goods()), "the site after the change: %s", only(c, player, a).goods());
						that(staff(c, player, a, StaffRequestC2S.Action.PAUSE, e.id(), CITY, 0, 0, 0, 0, 0, false) == TradeResult.SUCCESS, "resuming failed");
						c.command(player, "aktradeex staff hurry"); // sets out
						equal(Employee.Phase.OUTBOUND.ordinal(), only(c, player, a).phase(), "phase on the way to the city");
						c.command(player, "aktradeex staff hurry"); // fails
						e = only(c, player, a);
						equal(Employee.Status.RESTING.ordinal(), e.status(), "status after failing");
						equal(0, e.stock(), "finds after failing");
						equal(1, e.lost(), "failed expeditions");
						that(logged(e, "explore_failed"), "no log line of the failure");
						// a full pack: it stays home until the finds are taken
						c.config(cfg -> cfg.staff.explorerMaxFinds = 1);
						staff(c, player, a, StaffRequestC2S.Action.CHANGE, e.id(), PYRAMID, 0, 0, 0, 0, 0, false);
						staff(c, player, a, StaffRequestC2S.Action.DEPOSIT_MONEY, e.id(), PYRAMID, 0, 0, 0, 0, 2_000, false);
						c.command(player, "aktradeex staff hurry"); // the rest is over: sets out
						c.command(player, "aktradeex staff hurry"); // back with finds, then stays home
						e = only(c, player, a);
						equal(Employee.Phase.HOME.ordinal(), e.phase(), "phase with a full pack");
						equal(Employee.Status.FINDS_FULL.ordinal(), e.status(), "status with a full pack");
						staff(c, player, a, StaffRequestC2S.Action.WITHDRAW_ITEMS, e.id(), PYRAMID, 0, 0, 0, 0, 0, false);
						c.command(player, "aktradeex staff hurry");
						equal(Employee.Phase.OUTBOUND.ordinal(), only(c, player, a).phase(), "phase after the finds were taken");
					});
				}));
		return cases;
	}

	/** Food the market sells (what an explorer may buy). */
	private static List<Identifier> foods(Market market) {
		List<Identifier> list = new ArrayList<>();
		for (Identifier g : market.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(g);
			if (def == null || !def.buy() || !def.autoAdd().isEmpty() || market.isSpecial(g)) continue;
			if (BuiltInRegistries.ITEM.getValue(def.item()).components().has(DataComponents.FOOD)) list.add(g);
		}
		return list;
	}

	private static double foodStock(Market market, List<Identifier> foods) {
		double stock = 0;
		for (Identifier g : foods) stock += market.good(g).stock();
		return stock;
	}

	private static int items(ServerPlayer player) {
		int n = 0;
		for (ItemStack s : player.getInventory()) n += s.getCount();
		return n;
	}

	private static boolean logged(StaffS2C.View e, String key) {
		return e.log().stream().anyMatch(l -> l.getContents() instanceof TranslatableContents t && t.getKey().equals("staff.ak_trade_expansion.log." + key));
	}

	private static Employee employee(ServerCtx c, int id) {
		for (Employee e : MarketRegistry.get(c.level().getServer()).employees()) if (e.id() == id) return e;
		throw new AssertionError("no employee " + id);
	}
}
