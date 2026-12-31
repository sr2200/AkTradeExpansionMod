package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.adventure.Provenance;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.staff.ExplorerSites;
import com.akf.tradeexpansion.staff.StaffRequests;
import com.akf.tradeexpansion.staff.StaffTrading;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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
						cfg.adventure.provenance = true;
						cfg.staff.quitChance = 0;
						cfg.staff.explorerHireFee = 500;
						cfg.staff.explorerFeePerDay = 100;
						cfg.staff.explorerProvisionsPerDay = 4;
						cfg.staff.explorerRestDays = 1.0;
						cfg.staff.explorerMaxFinds = 27;
						cfg.staff.explorerNearby = false; // the test world has no structures (see explorer_extras)
						cfg.staff.explorerSkillPerSuccess = 0;
						cfg.staff.explorerSites = new ArrayList<>(List.of(
								"minecraft:desert_pyramid|minecraft:chests/desert_pyramid|3|1.0|1.0|minecraft:sandstone",
								"minecraft:ancient_city|minecraft:chests/ancient_city|2|1.0|0.0|minecraft:sculk"));
					});
					StaffTrading.resetDaily();
					markets(ctx, new int[] {0}, (c, player, m) -> {
						Market a = m.get(0);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 30_000);
						List<Identifier> foods = foods(c, a);
						that(!foods.isEmpty(), "the test market sells no food (%s)", a.goods().keySet());
						for (Identifier g : foods) a.good(g).setStock(a.params(g).maxStock());
						// the sites come with the list
						c.forget(player);
						StaffRequests.handle(player, new StaffRequestC2S(a.id(), StaffRequestC2S.Action.LIST, 0, Employee.AUTO, 0, 0, 0, 0, 0, false));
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
		cases.add(partial("explorer_extras", List.of("68-8", "68-9", "68-10"),
				"探検家に食料を預けると（金のリンゴと名前を付けたパンは預からない、数の上限まで）、出かける時に先に使って足りない分だけ市場で買うこと、品が無い時の「引取」と解雇で食料が返ること、"
						+ "近くに無い遺跡では雇えず、行き先が近くに無くなると「行ける遺跡なし」で待ち、遺物の出土の記録が見つけた場所になること、うまくいった探検で腕（しくじりにくさ）が上がること"
						+ "（本当の世界で遺跡を探す所は explorer_real_sites、画面は staff_explorer_extras）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.adventure.provenance = true;
						cfg.staff.quitChance = 0;
						cfg.staff.explorerHireFee = 0;
						cfg.staff.explorerFeePerDay = 100;
						cfg.staff.explorerProvisionsPerDay = 10;
						cfg.staff.explorerMaxFinds = 270;
						cfg.staff.explorerMaxFood = 24;
						cfg.staff.explorerNearby = true;
						cfg.staff.explorerSearchRadius = 3000;
						cfg.staff.explorerSkillPerSuccess = 0.1;
						cfg.staff.explorerSkillMax = 0.15;
						cfg.staff.explorerSites = new ArrayList<>(List.of(
								"minecraft:desert_pyramid|minecraft:chests/desert_pyramid|8|1.0|1.0|minecraft:sandstone",
								"minecraft:ancient_city|minecraft:chests/ancient_city|2|1.0|1.0|minecraft:sculk"));
					});
					StaffTrading.resetDaily();
					markets(ctx, new int[] {0}, (c, player, m) -> {
						Market a = m.get(0);
						c.command(player, "aktradeex reputation set 150");
						c.giveMoney(player, 30_000);
						List<Identifier> foods = foods(c, a);
						for (Identifier g : foods) a.good(g).setStock(a.params(g).maxStock());
						ExplorerSites.clear();
						// not looked at yet, then searched for: this world has none; one set by hand is near
						equal(StaffS2C.Site.SEARCHING, sites(c, player, a, 0).getFirst().distance(), "the distance before searching");
						TradeResult none = staff(c, player, a, StaffRequestC2S.Action.HIRE_EXPLORER, 0, CITY, -1, 0, 0, 0, 0, false);
						gave(TradeResult.NOT_AVAILABLE, none, "hiring for a site that is not near");
						equal(StaffS2C.Site.NOT_NEAR, sites(c, player, a, 0).get(1).distance(), "the distance of a site that is not near");
						BlockPos ruin = a.center().offset(1200, 0, -500);
						ExplorerSites.set(a, PYRAMID, Optional.of(new ExplorerSites.Place(a.dimension(), ruin, 1300)));
						equal(1300, sites(c, player, a, 1).getFirst().distance(), "the distance of the site near");
						gave(TradeResult.SUCCESS, staff(c, player, a, StaffRequestC2S.Action.HIRE_EXPLORER, 0, PYRAMID, -1, 0, 0, 0, 0, false), "hiring");
						int id = only(c, player, a).id();
						gave(TradeResult.NOT_AVAILABLE, staff(c, player, a, StaffRequestC2S.Action.CHANGE, id, CITY, 0, 0, 0, 0, 0, false),
								"sending it to a site that is not near");
						// food: precious and named food stays with the player
						gave(TradeResult.INSUFFICIENT_ITEMS, food(c, player, a, id, 10), "leaving food without any");
						ItemStack named = new ItemStack(Items.BREAD, 3);
						named.set(DataComponents.CUSTOM_NAME, Component.literal("lunch"));
						player.getInventory().add(named);
						player.getInventory().add(new ItemStack(Items.GOLDEN_APPLE, 5));
						gave(TradeResult.INSUFFICIENT_ITEMS, food(c, player, a, id, 10), "leaving precious and named food");
						player.getInventory().add(new ItemStack(Items.BREAD, 40));
						gave(TradeResult.SUCCESS, food(c, player, a, id, 6), "leaving 6 bread");
						equal(6, only(c, player, a).food(), "food with the explorer");
						equal(37, c.count(player, Items.BREAD), "bread left with the player");
						equal(5, c.count(player, Items.GOLDEN_APPLE), "golden apples left with the player");
						// it eats that first and buys the other 4
						double before = foodStock(a, foods);
						staff(c, player, a, StaffRequestC2S.Action.DEPOSIT_MONEY, id, PYRAMID, 0, 0, 0, 0, 10_000, false);
						c.command(player, "aktradeex staff hurry");
						StaffS2C.View e = only(c, player, a);
						equal(Employee.Phase.OUTBOUND.ordinal(), e.phase(), "phase after leaving food and money");
						equal(0, e.food(), "food left after setting out");
						that(logged(e, "explore_departed_own"), "no log line of eating its owner's food: %s", e.log());
						that(foodStock(a, foods) < before, "the missing food was not bought");
						// enough food for the next: nothing is bought; the limit
						gave(TradeResult.SUCCESS, food(c, player, a, id, 1000), "leaving much bread");
						equal(24, only(c, player, a).food(), "food at the limit");
						gave(TradeResult.STOCK_FULL, food(c, player, a, id, 1), "leaving food above the limit");
						near(0.0, only(c, player, a).skill(), "skill before the first expedition is over");
						before = foodStock(a, foods);
						c.command(player, "aktradeex staff hurry"); // back, and out again at once
						e = only(c, player, a);
						near(0.1, e.skill(), "skill after one success");
						equal(14, e.food(), "food after the second departure");
						near(before, foodStock(a, foods), "stock of food in the market (nothing to buy)");
						// a relic's provenance is the place that was found
						int relics = 0;
						for (int i = 0; i < 6; i++) {
							for (ItemStack s : employee(c, id).finds()) {
								Provenance p = s.get(ModDataComponents.PROVENANCE);
								if (p == null) continue;
								relics++;
								that(p.x() == ruin.getX() && p.z() == ruin.getZ() && p.dimension().equals(a.dimension()), "provenance %s, the ruin is at %s", p, ruin);
							}
							if (relics > 0) break;
							c.command(player, "aktradeex staff hurry");
						}
						that(relics > 0, "no relic with a provenance in %s", employee(c, id).finds());
						while (only(c, player, a).trips() < 3) c.command(player, "aktradeex staff hurry");
						near(0.15, only(c, player, a).skill(), "skill at its limit");
						// the site is gone: it waits at home
						ExplorerSites.set(a, PYRAMID, Optional.empty());
						while (only(c, player, a).phase() == Employee.Phase.OUTBOUND.ordinal()) c.command(player, "aktradeex staff hurry");
						c.command(player, "aktradeex staff hurry");
						e = only(c, player, a);
						equal(Employee.Phase.HOME.ordinal(), e.phase(), "phase without a site");
						equal(Employee.Status.NO_SITE.ordinal(), e.status(), "status without a site");
						// taking: the finds first, then the food; dismissing gives the food back too
						food(c, player, a, id, 1000);
						int kept = only(c, player, a).food();
						that(kept > 0, "no food with it before taking");
						player.getInventory().clearContent();
						gave(TradeResult.SUCCESS, staff(c, player, a, StaffRequestC2S.Action.WITHDRAW_ITEMS, id, PYRAMID, 0, 0, 0, 0, 0, false), "taking the finds");
						equal(kept, only(c, player, a).food(), "food after taking the finds");
						player.getInventory().clearContent();
						gave(TradeResult.SUCCESS, staff(c, player, a, StaffRequestC2S.Action.WITHDRAW_ITEMS, id, PYRAMID, 0, 0, 0, 0, 0, false), "taking the food");
						equal(kept, c.count(player, Items.BREAD), "bread taken back");
						gave(TradeResult.SUCCESS, food(c, player, a, id, 5), "leaving food again");
						gave(TradeResult.SUCCESS, staff(c, player, a, StaffRequestC2S.Action.DISMISS, id, PYRAMID, 0, 0, 0, 0, 0, false), "dismissing");
						equal(kept, c.count(player, Items.BREAD), "bread after dismissing");
						ExplorerSites.clear();
					});
				}));
		return cases;
	}

	private static void gave(TradeResult expected, TradeResult actual, String what) {
		that(actual == expected, "%s gave %s, not %s", what, actual, expected);
	}

	private static void near(double expected, double actual, String what) {
		that(Math.abs(expected - actual) < 1e-6, "%s: %s, not %s", what, actual, expected);
	}

	private static TradeResult food(ServerCtx c, ServerPlayer player, Market market, int id, int items) {
		return staff(c, player, market, StaffRequestC2S.Action.DEPOSIT_ITEMS, id, PYRAMID, 0, items, 0, 0, 0, false);
	}

	/** The sites as listed; {@code looking} 1: the page of the sites is open. */
	private static List<StaffS2C.Site> sites(ServerCtx c, ServerPlayer player, Market market, int looking) {
		c.forget(player);
		StaffRequests.handle(player, new StaffRequestC2S(market.id(), StaffRequestC2S.Action.LIST, 0, Employee.AUTO, 0, looking, 0, 0, 0, false));
		return c.payloads(player, StaffS2C.class).getLast().sites();
	}

	/**
	 * Food the market sells (what an explorer may buy). The goods of a test market depend on its random place: it may
	 * have no food, or only raw chicken, which an explorer does not take along. So some are added first.
	 */
	private static List<Identifier> foods(ServerCtx c, Market market) {
		for (String id : List.of("bread", "carrot", "apple")) {
			Identifier g = Identifier.parse("ak_trade_expansion:" + id);
			if (market.good(g) == null) market.addGood(g, new GoodState(1.0, 0, GoodsCatalog.get(g).targetStock(), MarketClock.now(c.server().overworld())));
		}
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
