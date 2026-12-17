package com.akf.tradeexpansion.trade;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.bank.BankAccounts;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.development.Development;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.market.Propagation;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.TradeRequestC2S;
import com.akf.tradeexpansion.network.TradeResultS2C;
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
		return market != null && player.containerMenu instanceof MarketMenu menu && menu.marketId() == market.id();
	}

	/** Largest quantity of a Shift trade: a full main inventory of single items (B-5). */
	public static final int MAX_ALL = 2304;

	private static TradeResultS2C process(ServerPlayer player, MarketRegistry registry, Market market, TradeRequestC2S request, long now) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		boolean buy = request.buy();
		int qty = request.quantity();

		// 1. Validation. Shift ("all") may exceed trade.maxPerTransaction up to a full inventory (A-4, Q13).
		int limit = request.all() && config.trade.allowShiftAll ? MAX_ALL : config.trade.maxPerTransaction;
		if (MarketMenu.gone(player, request.marketId(), market)) return fail(TradeResult.MARKET_GONE, request);
		if (market == null || !(player.containerMenu instanceof MarketMenu menu) || menu.marketId() != market.id()
				|| qty <= 0 || qty > limit) {
			return fail(TradeResult.INVALID_REQUEST, request);
		}
		if (!menu.stillValid(player)) return fail(TradeResult.TOO_FAR, request);
		if (player.isCreative() && !config.trade.allowCreative) return fail(TradeResult.CREATIVE_NOT_ALLOWED, request);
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
		BankAccounts bank = BankService.accounts(player); // E-7: interest paid up to now
		if (buy) {
			long charge = card ? BankService.cardCharge(market, total) : total; // N-4: no fee with a bank building
			boolean affordable = card ? bank.balance(player.getUUID()) >= charge : WalletService.canPay(player, total);
			if (!affordable) return fail(TradeResult.INSUFFICIENT_FUNDS, request);
			// Coin slots count as free only when the coins are collected (cash payment, E-3).
			if (InventoryUtil.freeSpaceFor(player, match, !card) < itemCount) return fail(TradeResult.INVENTORY_FULL, request);

			if (card) {
				bank.add(player.getUUID(), -charge);
				InventoryUtil.give(player, match, itemCount);
			} else {
				long change = WalletService.take(player, total);
				InventoryUtil.give(player, match, itemCount);
				WalletService.give(player, change); // into the wallet; coins that do not fit are dropped (E-3)
			}
			PriceModel.applyBuy(params, state, qty);
		} else {
			if (InventoryUtil.count(player, match, sellSlot) < itemCount) return fail(TradeResult.INSUFFICIENT_ITEMS, request);
			InventoryUtil.remove(player, match, sellSlot, itemCount);
			if (card) {
				bank.add(player.getUUID(), total); // proceeds go to the account when paying by card (E-8)
			} else {
				WalletService.give(player, total);
			}
			PriceModel.applySell(params, state, qty);
		}
		state.setLastTradeGameTime(now);
		// M: reputation for the trade (selling a good the market is short of counts more)
		Reputation.onTrade(market, player.getUUID(), total, !buy && market.shortages().containsKey(goodsId), now);
		Development.onTrade(market, player, total, now); // N-2
		if (!buy) com.akf.tradeexpansion.quest.DemandService.onSold(player.level(), market, player, goodsId, qty, now); // K-2: fulfilling a shortage

		// 6-7. Propagate X to nearby markets (C-2)
		double deltaX = buy ? -qty : qty;
		List<Market> affected = Propagation.apply(registry, market, goodsId, deltaX, now);

		// 8. Save + log
		registry.setDirty();
		if (config.log.trades) {
			TradeExpansion.LOGGER.info("{} {} {} x{} @market#{} total={}{}", player.getPlainTextName(), buy ? "BUY" : "SELL",
					def.item(), itemCount, market.id(), CoinItem.formatCopper(total), card ? " (card)" : "");
		}

		// 9. Sync everyone looking at a changed market
		Set<Long> changed = new HashSet<>();
		changed.add(market.id());
		affected.forEach(m -> changed.add(m.id()));
		broadcast(player.level().getServer(), registry, changed, now);

		// S: API event
		com.akf.tradeexpansion.api.TradeExpansionEvents.TRADE.invoker().onTrade(new com.akf.tradeexpansion.api.TradeExpansionEvents.Trade(
				player, market.id(), goodsId, def.item(), buy, qty, itemCount, total, card, com.akf.tradeexpansion.api.TradeExpansionEvents.Source.SCREEN));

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
			com.akf.tradeexpansion.api.TradeExpansionEvents.MARKETS_CHANGED.invoker().onMarketsChanged(server, Set.copyOf(marketIds)); // S
		}
	}
}
