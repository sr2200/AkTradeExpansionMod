package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketFactory;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.market.Resident;
import com.akf.tradeexpansion.market.ResidentService;
import com.akf.tradeexpansion.market.SettlementService;
import com.akf.tradeexpansion.market.SettlementSpots;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.NotebookS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.registry.ModItems;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.full;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** AD (v1.54): settlements founded with a permit (checklist chapter 65). */
final class ServerSettlementCases {
	private ServerSettlementCases() {
	}

	/** {@code player} carries {@code permits} permits and places a stall at {@code stall}. */
	private static Market found(ServerCtx c, ServerPlayer player, BlockPos stall, int permits) {
		player.getInventory().setItem(20, new ItemStack(ModItems.SETTLEMENT_PERMIT, permits));
		c.placeStall(player, stall);
		return c.marketAt(stall);
	}

	private static void days(ServerCtx c, int days) {
		c.registry().addClockOffset(days * (long) PriceModel.TICKS_PER_DAY);
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(full("settlement_founded", List.of("65-1", "65-2"), ctx -> {
			BlockPos stall = ctx.center();
			ServerPlayer without = ctx.player(stall.south(2));
			ctx.placeStall(without, stall);
			that(!ctx.isStall(stall) && ctx.registry().all().isEmpty(), "a stall stayed without a permit");
			that(ctx.gotMessage(without, "message.ak_trade_expansion.settlement.permit_hint"), "no word of the permit: %s", ctx.messages(without));

			ServerPlayer player = ctx.player(stall.south(2));
			ServerAdvancementCases.notYet(ctx, player, "settlement_founded");
			Market market = found(ctx, player, stall, 2);
			that(ctx.isStall(stall) && market != null, "no settlement was founded");
			that(market.isSettlement() && market.settlement().founder().equals(player.getUUID()), "settlement %s", market.settlement());
			that(player.getUUID().equals(market.namer()), "the founder is not the namer");
			equal(1, ctx.count(player, ModItems.SETTLEMENT_PERMIT), "permits left");
			that(ctx.gotMessage(player, "message.ak_trade_expansion.settlement.founded"), "messages %s", ctx.messages(player));
			that(!ctx.gotMessage(player, "message.ak_trade_expansion.new_market.beds_and_villagers.enough"), "the refusal was shown too");
			ServerAdvancementCases.done(ctx, player, "settlement_founded", "after founding a settlement");
			equal(1, market.level(), "level");
			int regular = market.regularGoods().size();
			that(regular >= 1 && regular < TradeExpansionConfig.get().market.minGoods, "%s regular goods", regular);

			ctx.openStall(player, stall);
			MarketSnapshotS2C snapshot = ctx.lastSnapshot(player);
			that(snapshot.settlement().isPresent(), "the snapshot tells nothing of the settlement");
			MarketSnapshotS2C.SettlementView view = snapshot.settlement().get();
			equal(0, view.beds(), "beds shown");
			equal(TradeExpansionConfig.get().market.newMarketMinVillagers, view.minVillagers(), "villagers needed");
			player.closeContainer();

			// saved and loaded again
			var ops = RegistryOps.create(JsonOps.INSTANCE, ctx.server().registryAccess());
			Market copy = Market.CODEC.parse(ops, Market.CODEC.encodeStart(ops, market).getOrThrow()).getOrThrow();
			that(market.settlement().equals(copy.settlement()), "the settlement after saving is %s", copy.settlement());
		}));
		cases.add(full("settlement_refused", List.of("65-3"), ctx -> {
			BlockPos stall = ctx.center();
			ServerPlayer player = ctx.player(stall.south(2));
			ctx.config(cfg -> cfg.market.newMarketRequires = TradeExpansionConfig.NewMarketRequires.VILLAGE);
			that(found(ctx, player, stall, 1) == null, "founded with VILLAGE");
			equal(1, ctx.count(player, ModItems.SETTLEMENT_PERMIT), "permits (VILLAGE)");
			ctx.config(cfg -> {
				cfg.market.newMarketRequires = TradeExpansionConfig.NewMarketRequires.BEDS_AND_VILLAGERS;
				cfg.settlement.enabled = false;
			});
			that(found(ctx, player, stall, 1) == null, "founded with settlement.enabled off");
			equal(1, ctx.count(player, ModItems.SETTLEMENT_PERMIT), "permits (off)");
			ctx.config(cfg -> cfg.settlement.enabled = true);
			that(found(ctx, player, stall, 1) != null, "not founded");
			BlockPos near = stall.east(100);
			ctx.floor(near);
			ServerPlayer other = ctx.player(near.south(2));
			found(ctx, other, near, 1);
			that(!ctx.isStall(near), "a settlement 100 blocks from a market");
			equal(1, ctx.registry().all().size(), "markets");
			equal(1, ctx.count(other, ModItems.SETTLEMENT_PERMIT), "permits (too close)");
			that(ctx.gotMessage(other, "message.ak_trade_expansion.stall_too_close"), "messages %s", ctx.messages(other));
		}));
		cases.add(full("settlement_grows", List.of("65-4", "65-5"), ctx -> {
			BlockPos stall = ctx.center();
			ctx.config(cfg -> cfg.settlement.settlerChancePerDay = 1);
			ServerPlayer player = ctx.player(stall.south(2));
			Market market = found(ctx, player, stall, 1);
			int before = market.regularGoods().size();
			SettlementService.update(ctx.level(), ctx.registry(), market, ctx.now());
			equal(0, market.residents().size(), "settlers without a bed");
			for (int i = 0; i < 3; i++) ctx.bed(stall.offset(-6 + 3 * i, 0, -6));
			ctx.later(ServerCases.SETTLE, c -> {
				MarketRegistry registry = c.registry();
				SettlementService.update(c.level(), registry, market, c.now());
				equal(1, market.residents().size(), "settlers on the first day");
				that(market.residents().getFirst().cause() == Resident.Cause.SETTLER, "resident %s", market.residents().getFirst());
				that(c.gotMessage(player, "message.ak_trade_expansion.resident.arrived.settler"), "messages %s", c.messages(player));
				SettlementService.update(c.level(), registry, market, c.now());
				equal(1, market.residents().size(), "settlers after a second look on the same day");
				that(ResidentService.candidates(c.server(), registry).isEmpty(), "a settler may move away");
				days(c, 1);
			});
			ctx.later(2, c -> {
				SettlementService.update(c.level(), c.registry(), market, c.now());
				equal(2, market.residents().size(), "settlers on the second day");
				that(market.isSettlement(), "a market with two villagers");
				ServerAdvancementCases.notYet(c, player, "settlement_grown");
				days(c, 1);
			});
			ctx.later(2, c -> {
				SettlementService.update(c.level(), c.registry(), market, c.now());
				equal(3, market.residents().size(), "settlers on the third day");
				that(!market.isSettlement() && market.settlement().hasGrown(), "it did not become a market: %s", market.settlement());
				that(market.regularGoods().size() > before, "%s goods, before %s", market.regularGoods().size(), before);
				equal(MarketFactory.goodsTarget(market, market.level()), market.regularGoods().size(), "goods of the market");
				that(c.gotMessage(player, "message.ak_trade_expansion.settlement.grown"), "messages %s", c.messages(player));
				ServerAdvancementCases.done(c, player, "settlement_grown", "after it became a market");
				that(Reputation.points(market, player.getUUID(), c.now()) >= TradeExpansionConfig.get().settlement.growReputation - 1, "no reputation");
				c.openStall(player, stall);
				that(c.lastSnapshot(player).settlement().isEmpty(), "still shown as a settlement");
			});
		}));
		cases.add(partial("settlement_given_up", List.of("65-6"), "日数は市場の時計を進めて確かめた。建物のある開拓地が残ることは見ていない", ctx -> {
			BlockPos stall = ctx.center();
			ServerPlayer player = ctx.player(stall.south(2));
			Market market = found(ctx, player, stall, 1);
			int limit = TradeExpansionConfig.get().settlement.abandonDays;
			days(ctx, limit - 1);
			SettlementService.check(ctx.server(), ctx.registry(), ctx.now());
			that(ctx.registry().get(market.id()) != null, "given up a day early");
			market.residents().add(Resident.newcomer(java.util.UUID.randomUUID(), 0, -1, ctx.now(), Resident.Cause.SETTLER, java.util.Optional.empty()));
			days(ctx, 1);
			SettlementService.check(ctx.server(), ctx.registry(), ctx.now());
			that(ctx.registry().get(market.id()) != null, "given up with a resident");
			market.residents().clear();
			SettlementService.check(ctx.server(), ctx.registry(), ctx.now());
			that(ctx.registry().get(market.id()) == null, "not given up");
			that(ctx.gotMessage(player, "message.ak_trade_expansion.settlement.given_up"), "messages %s", ctx.messages(player));
			// the stall is still there: a permit founds it again
			ctx.emptyHand(player);
			ctx.click(player, stall, net.minecraft.core.Direction.SOUTH);
			that(ctx.marketAt(stall) == null, "a market without a permit");
			player.getInventory().setItem(20, new ItemStack(ModItems.SETTLEMENT_PERMIT));
			ctx.openStall(player, stall);
			that(ctx.marketAt(stall) != null && ctx.marketAt(stall).isSettlement(), "not founded again");
			equal(0, ctx.count(player, ModItems.SETTLEMENT_PERMIT), "permits left");
		}));
		cases.add(partial("settlement_permit_sold", List.of("65-7"), "買えること・売れないことのみ（画面は見ていない）", ctx -> {
			BlockPos stall = ctx.center();
			ctx.village(stall, 3, 3);
			ctx.later(ServerCases.SETTLE, c -> {
				ServerPlayer player = c.player(stall.south(2));
				c.placeStall(player, stall);
				Market market = c.marketAt(stall);
				that(market != null && market.settlement() == null, "an ordinary market is %s", market);
				var id = com.akf.tradeexpansion.TradeExpansion.id("settlement_permit");
				that(market.good(id) != null && !market.regularGoods().contains(id), "the permit is not sold beside the regular goods");
				c.openStall(player, stall);
				c.giveMoney(player, 100_000);
				long price = c.trade(player, market, id, true, 1);
				that(price >= 1000 && price <= 2500, "the permit costs %s", price);
				equal(1, c.count(player, ModItems.SETTLEMENT_PERMIT), "permits bought");
				var view = c.lastSnapshot(player).goods().stream().filter(g -> g.goods().equals(id)).findFirst().orElseThrow();
				that(view.buy() && !view.sell(), "buy %s, sell %s", view.buy(), view.sell());
			});
		}));
		cases.add(full("settlement_spots", List.of("65-11", "65-12", "65-14"), ctx -> {
			ServerPlayer player = ctx.player(ctx.center().south(2));
			Market west = distant(ctx, ctx.center());
			Market east = distant(ctx, ctx.center().east(800));
			know(ctx, player, west);
			know(ctx, player, east);
			List<SettlementSpots.Suggestion> spots = SettlementSpots.suggest(player);
			equal(3, spots.size(), "spots");
			SettlementSpots.Suggestion best = spots.getFirst();
			that(Math.abs(best.x() - west.center().getX() - 400) <= 16 && Math.abs(best.z() - west.center().getZ()) <= 16, "the best spot is not the middle: %s", best);
			that(best.reason().equals(reason("between", west, east)) || best.reason().equals(reason("between", east, west)), "the reason is %s", best.reason());
			apart(ctx, spots);

			// using the permit tells them and keeps it
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.SETTLEMENT_PERMIT, 2));
			ctx.forget(player);
			ModItems.SETTLEMENT_PERMIT.use(ctx.level(), player, InteractionHand.MAIN_HAND);
			equal(3L, lines(ctx, player), "lines in the chat");
			equal(2, ctx.count(player, ModItems.SETTLEMENT_PERMIT), "permits left");
			equal(3, notebookSpots(ctx, player), "spots in the notebook");
			// the command does without a permit, the notebook does not
			ctx.emptyInventory(player);
			ctx.forget(player);
			ctx.commandShown(player, "aktradeex where suggest");
			equal(3L, lines(ctx, player), "lines of the command");
			equal(0, notebookSpots(ctx, player), "spots in the notebook without a permit");

			// a market the player does not know rules spots out but is not named
			Market hidden = distant(ctx, ctx.center().east(400));
			spots = SettlementSpots.suggest(player);
			that(!spots.isEmpty(), "no spots beside an unknown market");
			apart(ctx, spots);
			for (SettlementSpots.Suggestion s : spots) {
				that(List.of(((TranslatableContents) s.reason().getContents()).getArgs()).stream().noneMatch(MarketNames.name(hidden)::equals),
						"the unknown market is named: %s", s.reason());
			}
		}));
		cases.add(full("settlement_spots_refused", List.of("65-13"), ctx -> {
			ServerPlayer player = ctx.player(ctx.center());
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.SETTLEMENT_PERMIT));
			ctx.config(cfg -> cfg.settlement.enabled = false);
			ModItems.SETTLEMENT_PERMIT.use(ctx.level(), player, InteractionHand.MAIN_HAND);
			that(ctx.gotMessage(player, SPOTS + "unavailable") && lines(ctx, player) == 0, "settlement.enabled off: %s", ctx.messages(player));
			equal(0, notebookSpots(ctx, player), "spots in the notebook (off)");
			ctx.config(cfg -> cfg.settlement.enabled = true);

			ServerLevel nether = ctx.dimension(Level.NETHER);
			BlockPos pos = new BlockPos(ctx.center().getX(), 64, ctx.center().getZ());
			ctx.floor(nether, pos);
			ServerPlayer there = ctx.player(nether, pos);
			there.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.SETTLEMENT_PERMIT));
			ModItems.SETTLEMENT_PERMIT.use(nether, there, InteractionHand.MAIN_HAND);
			that(ctx.gotMessage(there, SPOTS + "overworld_only") && lines(ctx, there) == 0, "in the Nether: %s", ctx.messages(there));
			equal(0, notebookSpots(ctx, there), "spots in the notebook (Nether)");
			equal(1, ctx.count(there, ModItems.SETTLEMENT_PERMIT), "permits left");
		}));
		return cases;
	}

	private static final String SPOTS = "message.ak_trade_expansion.spots.";

	/** A market at {@code pos} without a stall. */
	private static Market distant(ServerCtx c, BlockPos pos) {
		return c.registry().foundSettlement(c.level(), pos, new Market.Settlement(java.util.UUID.randomUUID(), "someone", 0, Long.MIN_VALUE, Long.MIN_VALUE));
	}

	private static void know(ServerCtx c, ServerPlayer player, Market market) {
		LedgerService.notePrices(player, market, c.now());
	}

	private static Component reason(String key, Market a, Market b) {
		return Component.translatable(SPOTS + key, MarketNames.name(a), MarketNames.name(b));
	}

	/** Every spot keeps the distance to every market. */
	private static void apart(ServerCtx c, List<SettlementSpots.Suggestion> spots) {
		double min = TradeExpansionConfig.get().distance.minNewMarketDistance;
		for (SettlementSpots.Suggestion s : spots) {
			for (Market m : c.registry().all()) {
				double d = m.horizontalDistanceTo(new BlockPos(s.x(), 0, s.z()));
				that(d >= min, "%s is only %s blocks from market #%s", s, d, m.id());
			}
		}
	}

	private static long lines(ServerCtx c, ServerPlayer player) {
		return c.messages(player).stream().filter((SPOTS + "line")::equals).count();
	}

	private static int notebookSpots(ServerCtx c, ServerPlayer player) {
		c.forget(player);
		LedgerService.send(player, true);
		return c.payloads(player, NotebookS2C.class).getLast().survey().spots().size();
	}
}
