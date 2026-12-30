package com.akf.tradeexpansion.trade;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.Development;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.HaulDemand;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Propagation;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.TradeRequestC2S;
import com.akf.tradeexpansion.network.TradeResultS2C;
import com.akf.tradeexpansion.quest.DemandService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Buy / sell processing (design 4-3). Runs on the server thread only.
 */
public final class TradeService {
	private TradeService() {
	}

	public static void handle(ServerPlayer player, TradeRequestC2S request) {
		MinecraftServer server = player.level().getServer();
		MarketRegistry registry = MarketRegistry.get(server);
		Market market = registry.get(request.marketId());
		long now = MarketClock.now(player.level());

		TradeResultS2C result = process(player, registry, market, request, now);
		ServerPlayNetworking.send(player, result);
		BankService.sendAccount(player); // bank balance / card validity may have changed (E-7 / E-8)
		if (result.result() != TradeResult.SUCCESS && viewing(player, market)) {
			// Show the latest prices / stock after a refused trade (only of the market on the open screen: the request
			// may name any market, and its prices must not be had from afar).
			now = MarketUpkeep.touch(player.level(), market);
			ServerPlayNetworking.send(player, MarketSnapshotS2C.of(market, player, now));
		}
	}

	/** The player has the trade screen of {@code market} open (it may be too far away to trade). */
	static boolean viewing(ServerPlayer player, Market market) {
		return MarketMenu.open(player, market) != null;
	}

	/** Largest quantity of a Shift trade: a full main inventory of single items (B-5). */
	public static final int MAX_ALL = 2304;

	private static TradeResultS2C process(ServerPlayer player, MarketRegistry registry, Market market, TradeRequestC2S request, long now) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		boolean buy = request.buy();
		int qty = request.quantity();

		// 1. Validation. Shift ("all") may exceed trade.maxPerTransaction up to a full inventory (A-4, Q13).
		int limit = request.all() && config.trade.allowShiftAll ? MAX_ALL : config.trade.maxPerTransaction;
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), market, qty > 0 && qty <= limit);
		if (access != MarketMenu.Access.OK) return fail(access.result(), request);
		MarketMenu menu = (MarketMenu) player.containerMenu;
		boolean card = request.useCard();
		if (card && !BankService.hasValidCard(player)) return fail(TradeResult.CARD_INVALID, request);

		// 2. Lazy recovery, today's specials (D-5), shortages (K) and requests (J); O-3: a player trades here. Before the
		// goods is looked up: a new day takes yesterday's specials off, and their old state must not be traded.
		MarketUpkeep.visit(player.level(), market);

		Identifier goodsId = request.goods();
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		GoodState state = market.good(goodsId);
		Item item = def == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(def.item());
		if (def == null || state == null || item == Items.AIR || (buy ? !market.sells(goodsId, def) : !def.sell())
				|| !Reputation.canSee(market, player.getUUID(), goodsId, now)) { // M: bonus specials need the reputation
			return fail(TradeResult.NOT_AVAILABLE, request);
		}

		GoodParams params = Reputation.params(market, player.getUUID(), goodsId, now); // M: the player's price bonus
		int unit = def.unit();
		int itemCount = qty * unit; // qty counts trading units (B-5)
		InventoryUtil.Match match = sellMatch(market, player.getUUID(), goodsId, now); // components (D-2), damaged items (A-4), valuations (S-7)
		Container sellSlot = menu.sellSlot(); // sold before the inventory (A-4 操作2)

		// 3. Price + checks (all-or-nothing, B-5)
		long total;
		if (buy) {
			if (qty > Math.floor(state.stock())) return fail(TradeResult.INSUFFICIENT_STOCK, request);
			total = PriceModel.sumBuy(params, state.pressure(), qty, unit, config.trade.bulkDiscount()); // B-5: bulk discount
		} else {
			if (qty > PriceModel.sellCapacity(params, state)) return fail(TradeResult.STOCK_FULL, request);
			double[] ratios = unit == 1 ? InventoryUtil.sellRatios(player, match, sellSlot, qty) : null;
			total = ratios != null ? PriceModel.sumSell(params, state.pressure(), ratios) : PriceModel.sumSell(params, state.pressure(), qty);
		}

		// 4. Compare with the previewed amount (A-4)
		if (Math.abs(total - request.expectedTotal()) > request.expectedTotal() * config.trade.priceTolerance) {
			return new TradeResultS2C(TradeResult.PRICE_CHANGED, buy, qty, total);
		}

		// 5. Move items and money: card = bank account (E-8, no splitting with cash, Q34); cash = wallets then coins (E-6)
		if (buy) {
			// N-4: no card fee with a bank building
			if (!Payments.canPay(player, market, total, card)) return fail(TradeResult.INSUFFICIENT_FUNDS, request);
			// Coin slots count as free only when the coins are collected (cash payment, E-3).
			if (InventoryUtil.freeSpaceFor(player, match, !card) < itemCount) return fail(TradeResult.INVENTORY_FULL, request);
			Payments.payWhile(player, market, total, card, () -> InventoryUtil.give(player, match, itemCount));
			PriceModel.applyBuy(params, state, qty);
		} else {
			if (InventoryUtil.count(player, match, sellSlot) < itemCount) return fail(TradeResult.INSUFFICIENT_ITEMS, request);
			long extra = com.akf.tradeexpansion.adventure.ProvenanceService.extra(player, market, match, sellSlot, itemCount, total, false); // AB-19
			InventoryUtil.remove(player, match, sellSlot, itemCount);
			Payments.receive(player, total + extra, card); // proceeds go to the account when paying by card (E-8)
			com.akf.tradeexpansion.adventure.ProvenanceService.tell(player, extra);
			PriceModel.applySell(params, state, qty);
		}
		// 6-8. Reputation, development, shortages, propagation (C-2) and the log
		List<Market> affected = afterLine(player, registry, market, goodsId, def, state, buy, qty, total, card, now, "");
		registry.setDirty();

		// 9. Sync everyone looking at a changed market
		Set<Long> changed = new HashSet<>();
		changed.add(market.id());
		affected.forEach(m -> changed.add(m.id()));
		broadcast(player.level().getServer(), registry, changed, now);

		// S: API event
		fireEvent(player, market, goodsId, def, buy, qty, total, card, TradeExpansionEvents.Source.SCREEN);

		// R: advancements
		if (!buy) TradeAdvancements.afterSale(player, registry, market, goodsId, PriceModel.sellCapacity(params, state) < 1, now);
		TradeAdvancements.afterTrade(player, market, buy, qty, total, now);

		return new TradeResultS2C(TradeResult.SUCCESS, buy, qty, total);
	}

	/**
	 * Which stacks count as {@code goodsId} at {@code market} for {@code player}: {@link GoodsCatalog#match} and, for a
	 * valued goods (S-7), without the stacks another goods the player sees there takes (same as the client's snapshot).
	 */
	public static InventoryUtil.Match sellMatch(Market market, java.util.UUID player, Identifier goodsId, long now) {
		InventoryUtil.Match match = GoodsCatalog.match(goodsId);
		if (match.valuation() == null) return match;
		List<InventoryUtil.Match> others = new java.util.ArrayList<>();
		for (Identifier other : market.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(other);
			if (other.equals(goodsId) || def == null || !def.sell() || ItemValuations.has(other) || !Reputation.canSee(market, player, other, now)) continue;
			InventoryUtil.Match m = GoodsCatalog.match(other);
			others.add(new InventoryUtil.Match(m.item(), m.patch(), m.acceptDamaged()));
		}
		return match.withOthers(others);
	}

	/**
	 * What follows one goods line of a trade on the screen or of "sell all" (A-4), after the items and money moved:
	 * the time of the last trade, reputation (M: selling a good the market is short of counts more), development
	 * (N-2), shortages (K-2), propagation to nearby markets (C-2) and the trade log.
	 *
	 * @param units  units of the goods ({@code def.unit()} items each)
	 * @param suffix added to the log line
	 * @return the other markets the propagation changed
	 */
	static List<Market> afterLine(ServerPlayer player, MarketRegistry registry, Market market, Identifier goodsId, GoodsDefinition def,
			GoodState state, boolean buy, int units, long total, boolean card, long now, String suffix) {
		state.setLastTradeGameTime(now);
		boolean shortage = !buy && market.shortages().containsKey(goodsId); // before this sale may end it
		Reputation.onTrade(market, player.getUUID(), total, shortage, now);
		com.akf.tradeexpansion.company.CompanyService.onTrade(player, market, goodsId, total, buy, shortage); // AF-4
		com.akf.tradeexpansion.company.CompanyMatches.onTrade(player, market, goodsId, total, buy, now); // AF-5
		Development.onTrade(market, player, total, now);
		if (!buy) DemandService.onSold(player.level(), market, player, goodsId, units, now);
		List<Market> affected = Propagation.apply(registry, market, goodsId, buy ? -units : units, now);
		if (TradeExpansionConfig.get().log.trades) {
			HaulDemand.Reason haul = HaulDemand.reason(market, goodsId); // AB-16
			TradeExpansion.LOGGER.info("{} {} {} x{} @market#{} total={}{}{}", player.getPlainTextName(), buy ? "BUY" : "SELL",
					def.item(), units * def.unit(), market.id(), CoinItem.formatCopper(total), card ? " (card)" : "",
					suffix + (haul == HaulDemand.Reason.NONE ? "" : " (haul " + haul.name().toLowerCase(java.util.Locale.ROOT) + ")"));
		}
		return affected;
	}

	/** S: the API's trade event for one goods line. */
	static void fireEvent(ServerPlayer player, Market market, Identifier goodsId, GoodsDefinition def, boolean buy, int units, long total,
			boolean card, TradeExpansionEvents.Source source) {
		TradeExpansionEvents.TRADE.invoker().onTrade(new TradeExpansionEvents.Trade(
				player, market.id(), goodsId, def.item(), buy, units, units * def.unit(), total, card, source));
	}

	private static TradeResultS2C fail(TradeResult result, TradeRequestC2S request) {
		return new TradeResultS2C(result, request.buy(), request.quantity(), 0);
	}

	/** Sends a fresh snapshot to every player whose open market screen shows one of {@code marketIds}. */
	public static void broadcast(MinecraftServer server, MarketRegistry registry, Set<Long> marketIds, long now) {
		for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
			if (viewer.containerMenu instanceof MarketMenu menu && marketIds.contains(menu.marketId())) {
				Market m = registry.get(menu.marketId());
				if (m == null) continue;
				m.refresh(now);
				ServerPlayNetworking.send(viewer, MarketSnapshotS2C.of(m, viewer, now));
			}
		}
		if (!marketIds.isEmpty()) {
			TradeExpansionEvents.MARKETS_CHANGED.invoker().onMarketsChanged(server, Set.copyOf(marketIds)); // S
		}
	}
}
