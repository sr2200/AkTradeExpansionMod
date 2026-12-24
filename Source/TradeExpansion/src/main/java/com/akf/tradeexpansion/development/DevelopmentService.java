package com.akf.tradeexpansion.development;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.bank.BankAccounts;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DevelopmentMath;
import com.akf.tradeexpansion.data.FacilityCatalog;
import com.akf.tradeexpansion.data.FacilityDefinition;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.registry.ModBlocks;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import java.util.Map;
import com.akf.tradeexpansion.core.FacilityLevelMath;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.DevelopmentRequestC2S;
import com.akf.tradeexpansion.network.DevelopmentResultS2C;
import com.akf.tradeexpansion.trade.TradeResult;
import com.akf.tradeexpansion.trade.TradeService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;

/**
 * Development tab actions (design N-6). Runs on the server thread; checks the open screen, the distance to the stall,
 * the dimension and the amounts before changing anything.
 */
public final class DevelopmentService {
	/** Largest single coin donation (1e9 copper). */
	public static final long MAX_DONATION = 1_000_000_000L;

	private DevelopmentService() {
	}

	public static void handle(ServerPlayer player, DevelopmentRequestC2S request) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market market = registry.get(request.marketId());
		long now = MarketClock.now(player.level());
		DevelopmentResultS2C result;
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), market, true);
		if (access != MarketMenu.Access.OK) {
			result = fail(access.result(), request);
		} else if (!Development.enabled(market)) {
			result = fail(TradeResult.NOT_AVAILABLE, request);
		} else {
			MarketMenu menu = (MarketMenu) player.containerMenu;
			result = switch (request.action()) {
				case DONATE_COINS -> donateCoins(player, market, request, now);
				case DONATE_ITEMS -> donateItems(player, menu, market, request, now);
				case BUILD -> build(player, market, request, now);
				case UPGRADE -> upgrade(player, market, request, now);
				case MARKER -> marker(player, request);
				case GOAL_ITEMS -> goalItems(player, menu, market, request, now);
				case GOAL_COINS -> goalCoins(player, market, request, now);
			};
		}
		if (result.result() == TradeResult.SUCCESS) {
			if (request.action() == DevelopmentRequestC2S.Action.DONATE_COINS || request.action() == DevelopmentRequestC2S.Action.DONATE_ITEMS
					|| request.action() == DevelopmentRequestC2S.Action.GOAL_ITEMS || request.action() == DevelopmentRequestC2S.Action.GOAL_COINS) {
				TradeAdvancements.event(player, TradeAdvancements.DONATED); // R
			}
			TradeAdvancements.checkMarket(player, market, now);
			registry.setDirty();
			TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
		}
		ServerPlayNetworking.send(player, result);
		BankService.sendAccount(player);
	}

	private static DevelopmentResultS2C fail(TradeResult result, DevelopmentRequestC2S request) {
		return new DevelopmentResultS2C(result, request.action(), 0, 0);
	}

	/**
	 * N-2: the wanted materials of a facility not yet built (or destroyed) that the player carries, up to what it still
	 * wants, become development points (base price B of the market, or the entry's value, × count × materialMultiplier).
	 */
	private static DevelopmentResultS2C donateItems(ServerPlayer player, MarketMenu menu, Market market, DevelopmentRequestC2S request, long now) {
		Identifier id = Identifier.tryParse(request.facility());
		FacilityDefinition def = id == null ? null : FacilityCatalog.get(id);
		if (def == null) return fail(TradeResult.NOT_AVAILABLE, request);
		Facility existing = market.facilities().get(id);
		if (!FacilityBuilder.takesMaterials(market, id)) { // N-11 (v0.86): also for the raise to the next level
			return fail(existing != null && existing.complete() && existing.level() >= FacilityLevelMath.MAX_LEVEL
					? TradeResult.MAX_LEVEL : TradeResult.ALREADY_BUILT, request);
		}
		Map<String, Integer> donated = market.donations(id);
		int items = 0;
		double points = 0;
		for (FacilityDefinition.Wanted wanted : def.wanted()) {
			int want = DevelopmentMath.acceptable(FacilityBuilder.required(market, id, wanted), donated.getOrDefault(wanted.key(), 0), Integer.MAX_VALUE);
			if (want <= 0) continue;
			int taken = take(player, menu.sellSlot(), wanted, want);
			if (taken <= 0) continue;
			donated.merge(wanted.key(), taken, Integer::sum);
			items += taken;
			points += DevelopmentMath.materialPoints(value(market, wanted), taken, Development.config().materialMultiplier);
		}
		if (items == 0) return fail(TradeResult.NOTHING_TO_DONATE, request);
		double added = Development.add(market, player, points, now); // with the park bonus
		Reputation.add(market, player.getUUID(), points * Development.config().reputationPerPoint, now);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} DONATE {} items for {} @market#{} (+{} development)", player.getPlainTextName(), items, id, market.id(),
					(long) Math.floor(added));
		}
		return new DevelopmentResultS2C(TradeResult.SUCCESS, request.action(), items, (long) Math.floor(added));
	}

	/** Base price of a wanted item: the market's B when it is a plain good, otherwise the entry's value (tags too). */
	private static double value(Market market, FacilityDefinition.Wanted wanted) {
		if (wanted.item().isPresent()) {
			for (Map.Entry<Identifier, GoodsDefinition> e : GoodsCatalog.all().entrySet()) {
				GoodsDefinition g = e.getValue();
				if (g.item().equals(wanted.item().get()) && g.unit() == 1 && g.components().isEmpty() && g.autoAdd().isEmpty()) {
					return market.basePriceFor(e.getKey());
				}
			}
		}
		return wanted.value();
	}

	/** Removes up to {@code max} matching items: the sell slot first, then the inventory. @return how many */
	private static int take(ServerPlayer player, Container sellSlot, FacilityDefinition.Wanted wanted, int max) {
		int left = max;
		left -= takeFrom(sellSlot, 0, wanted, left);
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE && left > 0; slot++) left -= takeFrom(inventory, slot, wanted, left);
		inventory.setChanged();
		sellSlot.setChanged();
		return max - left;
	}

	private static int takeFrom(Container container, int slot, FacilityDefinition.Wanted wanted, int max) {
		ItemStack stack = container.getItem(slot);
		if (max <= 0 || !wanted.matches(stack)) return 0;
		int n = Math.min(max, stack.getCount());
		stack.shrink(n);
		if (stack.isEmpty()) container.setItem(slot, ItemStack.EMPTY);
		return n;
	}

	/** N-5: starts building a facility. */
	private static DevelopmentResultS2C build(ServerPlayer player, Market market, DevelopmentRequestC2S request, long now) {
		Identifier id = Identifier.tryParse(request.facility());
		if (id == null) return fail(TradeResult.INVALID_REQUEST, request);
		FacilityBuilder.Outcome outcome = FacilityBuilder.build(player, player.level(), market, id, now, player.getMainHandItem()); // N-13: a blueprint in hand
		if (outcome.reason() != null) player.sendSystemMessage(outcome.reason().copy().withStyle(net.minecraft.ChatFormatting.YELLOW));
		return new DevelopmentResultS2C(outcome.result(), request.action(), 0, outcome.cost());
	}

	/** N-11 (v0.86): raises a completed building to the next level. */
	private static DevelopmentResultS2C upgrade(ServerPlayer player, Market market, DevelopmentRequestC2S request, long now) {
		Identifier id = Identifier.tryParse(request.facility());
		if (id == null || request.amount() < 0 || request.amount() > 1) return fail(TradeResult.INVALID_REQUEST, request);
		FacilityBuilder.Outcome outcome = FacilityBuilder.upgrade(player, player.level(), market, id, (int) request.amount(), now);
		if (outcome.reason() != null) player.sendSystemMessage(outcome.reason().copy().withStyle(net.minecraft.ChatFormatting.YELLOW));
		return new DevelopmentResultS2C(outcome.result(), request.action(), 0, outcome.cost());
	}

	/** N-5: one building site stake, if the player does not carry one already. */
	private static DevelopmentResultS2C marker(ServerPlayer player, DevelopmentRequestC2S request) {
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (inventory.getItem(slot).is(ModBlocks.CONSTRUCTION_MARKER.asItem())) return fail(TradeResult.HAS_MARKER, request);
		}
		inventory.placeItemBackInInventory(new ItemStack(ModBlocks.CONSTRUCTION_MARKER), Prediction.SERVER_ONLY);
		return new DevelopmentResultS2C(TradeResult.SUCCESS, request.action(), 1, 0);
	}

	/** AC-5 (v1.52): the materials of the work goal the player carries, up to what it still needs. */
	private static DevelopmentResultS2C goalItems(ServerPlayer player, MarketMenu menu, Market market, DevelopmentRequestC2S request, long now) {
		if (market.goal() == null) return fail(TradeResult.NOT_AVAILABLE, request);
		int items = WorkGoalService.giveItems(player, market, (w, max) -> take(player, menu.sellSlot(), w, max), w -> value(market, w), now);
		if (items == 0) return fail(TradeResult.NOTHING_TO_DONATE, request);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} GOAL {} items @market#{}", player.getPlainTextName(), items, market.id());
		}
		return new DevelopmentResultS2C(TradeResult.SUCCESS, request.action(), items, 0);
	}

	/** AC-5: copper toward the work goal, at most what it still needs (from the wallets and loose coins, or the account). */
	private static DevelopmentResultS2C goalCoins(ServerPlayer player, Market market, DevelopmentRequestC2S request, long now) {
		if (request.amount() <= 0 || request.amount() > MAX_DONATION) return fail(TradeResult.INVALID_REQUEST, request);
		if (market.goal() == null) return fail(TradeResult.NOT_AVAILABLE, request);
		long amount = WorkGoalService.coinsAccepted(market, request.amount());
		if (amount <= 0) return fail(TradeResult.NOTHING_TO_DONATE, request);
		boolean card = request.useCard();
		if (card && !BankService.hasValidCard(player)) return fail(TradeResult.CARD_INVALID, request);
		if (card) {
			BankAccounts bank = BankService.accounts(player);
			if (bank.balance(player.getUUID()) < amount) return fail(TradeResult.INSUFFICIENT_FUNDS, request);
			bank.add(player.getUUID(), -amount); // no card fee, as donations (N-2)
		} else if (!WalletService.pay(player, amount)) {
			return fail(TradeResult.INSUFFICIENT_FUNDS, request);
		}
		WorkGoalService.giveCoins(player, market, amount, now);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} GOAL {} @market#{}{}", player.getPlainTextName(), CoinItem.formatCopper(amount), market.id(), card ? " (card)" : "");
		}
		return new DevelopmentResultS2C(TradeResult.SUCCESS, request.action(), amount, 0);
	}

	/** N-2: coins (from the wallets and loose coins, or from the account with a card) become development points. */
	private static DevelopmentResultS2C donateCoins(ServerPlayer player, Market market, DevelopmentRequestC2S request, long now) {
		long amount = request.amount();
		if (amount <= 0 || amount > MAX_DONATION) return fail(TradeResult.INVALID_REQUEST, request);
		boolean card = request.useCard();
		if (card && !BankService.hasValidCard(player)) return fail(TradeResult.CARD_INVALID, request);
		if (card) {
			BankAccounts bank = BankService.accounts(player);
			if (bank.balance(player.getUUID()) < amount) return fail(TradeResult.INSUFFICIENT_FUNDS, request);
			bank.add(player.getUUID(), -amount); // no card fee: the money goes to the village (N-2)
		} else if (!WalletService.pay(player, amount)) {
			return fail(TradeResult.INSUFFICIENT_FUNDS, request);
		}
		double points = amount * Development.config().pointsPerCoin;
		double added = Development.add(market, player, points, now); // with the park bonus
		Reputation.add(market, player.getUUID(), points * Development.config().reputationPerPoint, now);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} DONATE {} @market#{}{}", player.getPlainTextName(), CoinItem.formatCopper(amount), market.id(),
					card ? " (card)" : "");
		}
		return new DevelopmentResultS2C(TradeResult.SUCCESS, request.action(), amount, (long) Math.floor(added));
	}
}
