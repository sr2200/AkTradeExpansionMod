package com.akf.tradeexpansion.shop;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.block.ShopShelfBlockEntity;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ShopMath;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.PriceSuggester;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.menu.ShopBuyMenu;
import com.akf.tradeexpansion.menu.ShopMenu;
import com.akf.tradeexpansion.network.ShopBuyC2S;
import com.akf.tradeexpansion.network.ShopBuyS2C;
import com.akf.tradeexpansion.network.ShopRequestC2S;
import com.akf.tradeexpansion.network.ShopS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Player shops (design AA, v1.28): villager customers buy from shop shelves inside a market, the screen's view and its
 * requests. The sales are worked out lazily from the time since the shelf's last update (when it is opened, broken, and
 * every {@link ShopShelfBlockEntity#TICK_INTERVAL} ticks while loaded), like the recovery of the market (B-3).
 */
public final class ShopService {
	/** Highest price per item the screen accepts (copper). */
	public static final long MAX_PRICE = 1_000_000_000L;

	/** Estimated prices of items that are not goods ({@link PriceSuggester}, slow: kept until the data is reloaded). */
	private static final Map<Item, Double> ESTIMATES = new ConcurrentHashMap<>();

	private ShopService() {
	}

	/**
	 * The market price of one item of {@code stack} (AA-2).
	 *
	 * @param value   copper per item, 0 = unknown (customers do not buy it)
	 * @param goodsId the market's goods the item is (its sales move that price), or {@code null}
	 * @param listed  the market deals in it (otherwise customers buy it {@link ShopMath#UNLISTED_FACTOR} times as much)
	 */
	public record Reference(double value, Identifier goodsId, boolean listed) {
		static final Reference UNKNOWN = new Reference(0, null, false);
	}

	/**
	 * The market price of {@code stack} at {@code market} (may be null): the market's middle price of the goods it is, else
	 * the base price of goods it is anywhere, else an estimate from the recipes / the item's traits.
	 */
	public static Reference reference(MinecraftServer server, Market market, ItemStack stack) {
		if (stack.isEmpty() || stack.getItem() instanceof CoinItem) return Reference.UNKNOWN;
		if (market != null) {
			Reference best = null;
			for (Identifier goodsId : market.goods().keySet()) {
				GoodsDefinition def = GoodsCatalog.get(goodsId);
				GoodState state = market.good(goodsId);
				GoodParams p = def == null || state == null ? null : market.params(goodsId);
				if (p == null) continue;
				double ratio = GoodsCatalog.match(goodsId).ratio(stack);
				if (ratio <= 0) continue;
				double value = ShopMath.reference(p.basePrice(), PriceModel.multiplier(p, state.pressure()), def.unit()) * ratio;
				Reference r = new Reference(value, goodsId, true);
				if (GoodsCatalog.match(goodsId).exact(stack)) return r;
				if (best == null) best = r;
			}
			if (best != null) return best;
		}
		for (Map.Entry<Identifier, GoodsDefinition> e : GoodsCatalog.all().entrySet()) {
			GoodsDefinition def = e.getValue();
			double ratio = GoodsCatalog.match(e.getKey()).ratio(stack);
			if (ratio > 0) return new Reference(def.basePrice() / Math.max(1, def.unit()) * ratio, null, false);
		}
		if (!stack.getComponentsPatch().isEmpty() && !stack.isDamageableItem()) return Reference.UNKNOWN; // a named / enchanted item…
		double estimate = ESTIMATES.computeIfAbsent(stack.getItem(), item -> PriceSuggester.suggest(server, item).price());
		if (stack.isDamageableItem()) estimate *= Math.max(0, 1.0 - stack.getDamageValue() / (double) Math.max(1, stack.getMaxDamage()));
		return estimate > 0 ? new Reference(estimate, null, false) : Reference.UNKNOWN;
	}

	/** What a shop sale is kept under in the owner's ledger: the market's goods it is, else the item. */
	private static Identifier ledgerKey(Reference ref, ItemStack stack) {
		return ref.goodsId() != null ? ref.goodsId() : BuiltInRegistries.ITEM.getKey(stack.getItem());
	}

	/** Forgets the estimates (after a data pack or config reload). */
	public static void clearEstimates() {
		ESTIMATES.clear();
	}

	/** The market whose customers come to a shelf at {@code pos} (the nearest within {@code market.levelRadius}), or null. */
	public static Market marketOf(ServerLevel level, BlockPos pos) {
		return Reputation.marketNear(level, pos);
	}

	/**
	 * AA-2: the customers' purchases since the last update. Each slot sells {@link ShopMath#itemsPerDay} for the time
	 * passed (no more than it holds); the owner gets the price less the fee into the till, and the sales push the market
	 * price of the goods down like selling to the market.
	 *
	 * @param effects show happy villager particles when something sold (the regular update while loaded)
	 */
	public static void update(ServerLevel level, ShopShelfBlockEntity shelf, boolean effects) {
		long now = MarketClock.now(level);
		long last = shelf.lastUpdate();
		if (last < 0 || now < last) { // first update, or the market clock went back (DAY_TIME clock, Q41)
			shelf.setLastUpdate(now);
			return;
		}
		if (now == last) return;
		shelf.setLastUpdate(now);
		TradeExpansionConfig.Shop config = TradeExpansionConfig.get().shop;
		if (!config.enabled || shelf.owner() == null) return;
		Market market = marketOf(level, shelf.getBlockPos());
		if (market == null) return;
		MarketUpkeep.touch(level, market); // the latest market prices
		double days = (now - last) / (double) PriceModel.TICKS_PER_DAY;
		double levelFactor = ShopMath.levelFactor(market.level());
		long soldItems = 0;
		long takings = 0;
		boolean marketChanged = false;
		for (int slot = 0; slot < ShopShelfBlockEntity.SLOTS; slot++) {
			ItemStack stack = shelf.container().getItem(slot);
			ShopListing listing = shelf.listing(slot);
			if (stack.isEmpty()) {
				listing.carry = 0;
				continue;
			}
			Reference ref = reference(level.getServer(), market, stack);
			if (listing.follow && ref.value() > 0) listing.price = ShopMath.ratioPrice(ref.value(), listing.ratio);
			double factor = levelFactor * (ref.listed() ? 1.0 : ShopMath.UNLISTED_FACTOR);
			double perDay = ShopMath.itemsPerDay(listing.price, ref.value(), config.dailyBudget, factor, config.maxPriceRatio);
			ShopMath.Sale sale = ShopMath.sell(perDay, days, listing.carry, stack.getCount());
			listing.carry = sale.carry();
			if (sale.items() <= 0) continue;
			long gross = sale.items() * listing.price;
			long net = ShopMath.net(gross, config.feeRate);
			Identifier ledgerKey = ledgerKey(ref, stack);
			Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()); // for the log: an emptied stack is air
			stack.shrink(sale.items());
			LedgerService.onShopSale(level.getServer(), shelf.owner(), ledgerKey, sale.items(), net, false); // T / W-1 / R
			com.akf.tradeexpansion.company.CompanyService.onShopSale(level.getServer(), shelf.owner(), market, net); // AF-4
			listing.sold += sale.items();
			soldItems += sale.items();
			takings += net;
			if (ref.goodsId() != null) {
				// The villagers now have these: the market price of the goods falls as if they were sold there (B-2).
				GoodState state = market.good(ref.goodsId());
				GoodParams p = market.params(ref.goodsId());
				GoodsDefinition def = GoodsCatalog.get(ref.goodsId());
				if (state != null && p != null && def != null) {
					state.setPressure(p.clampPressure(state.pressure() + sale.items() / (double) Math.max(1, def.unit())));
					marketChanged = true;
				}
			}
			if (TradeExpansionConfig.get().log.trades) {
				TradeExpansion.LOGGER.info("shop of {} at {} SOLD {} x{} @market#{} total={} (net {})", shelf.ownerName(),
						shelf.getBlockPos().toShortString(), itemId, sale.items(), market.id(),
						CoinItem.formatCopper(gross), CoinItem.formatCopper(net));
			}
		}
		if (marketChanged) MarketRegistry.get(level.getServer()).setDirty();
		if (soldItems > 0) {
			shelf.addTill(takings);
			shelf.addUnseen(soldItems, takings);
			if (effects) {
				BlockPos pos = shelf.getBlockPos();
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 6, 0.4, 0.2, 0.4, 0);
			}
		} else {
			shelf.changed(); // the carried fractions and the followed prices
		}
	}

	/** AA-1: a newly stocked item gets the "normal" suggested price; an item without a known market price gets none. */
	public static void prepare(ServerLevel level, ShopShelfBlockEntity shelf) {
		Market market = marketOf(level, shelf.getBlockPos());
		boolean changed = false;
		for (int slot = 0; slot < ShopShelfBlockEntity.SLOTS; slot++) {
			ItemStack stack = shelf.container().getItem(slot);
			if (stack.isEmpty()) continue;
			ShopListing listing = shelf.listing(slot);
			Identifier item = BuiltInRegistries.ITEM.getKey(stack.getItem());
			if (item.equals(listing.pricedFor) && listing.price > 0) continue;
			Reference ref = reference(level.getServer(), market, stack);
			listing.price = ref.value() > 0 ? ShopMath.tierPrice(ref.value(), ShopMath.Tier.NORMAL) : 0;
			listing.follow = false;
			listing.ratio = ShopMath.Tier.NORMAL.ratio();
			listing.carry = 0;
			listing.pricedFor = item;
			changed = true;
		}
		if (changed) shelf.changed();
	}

	/** The screen's view of the shelf for {@code player}. */
	public static ShopS2C view(ServerLevel level, ShopShelfBlockEntity shelf) {
		TradeExpansionConfig.Shop config = TradeExpansionConfig.get().shop;
		Market market = marketOf(level, shelf.getBlockPos());
		List<ShopS2C.Entry> entries = new ArrayList<>();
		for (int slot = 0; slot < ShopShelfBlockEntity.SLOTS; slot++) {
			ShopListing listing = shelf.listing(slot);
			Reference ref = reference(level.getServer(), market, shelf.container().getItem(slot));
			entries.add(new ShopS2C.Entry(listing.price, listing.follow, listing.ratio, ref.value(), ref.listed(), listing.sold));
		}
		return new ShopS2C(shelf.getBlockPos(), config.enabled, market != null,
				market == null ? Component.empty() : MarketNames.name(market), market == null ? 1 : market.level(),
				config.dailyBudget, config.feeRate, config.maxPriceRatio, shelf.till(), entries);
	}

	public static void sendView(ServerLevel level, ServerPlayer player, ShopShelfBlockEntity shelf) {
		ServerPlayNetworking.send(player, view(level, shelf));
	}

	/** Right-click: the owner opens the shelf (and hears what sold while away); others open its buy screen (AA-4). */
	public static void open(ServerLevel level, ServerPlayer player, ShopShelfBlockEntity shelf) {
		if (shelf.owner() == null) shelf.setOwner(player); // placed by a command or a structure: the first to open it owns it
		update(level, shelf, false);
		if (!shelf.isOwner(player)) {
			ShopBuyMenu.openFor(player, shelf); // the menu sends the view
			return;
		}
		if (shelf.unseenItems() > 0) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.shop.sold_while_away", shelf.unseenItems(),
					CoinItem.formatCopper(shelf.unseenTakings())).withStyle(ChatFormatting.GREEN));
			shelf.clearUnseen();
		}
		if (!TradeExpansionConfig.get().shop.enabled) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.shop.disabled").withStyle(ChatFormatting.YELLOW));
		}
		player.openMenu(shelf);
	}

	/** AA-4: another player's view of what the shelf sells; {@code message} (may be null) tells how a purchase went. */
	public static ShopBuyS2C buyView(ServerLevel level, ServerPlayer player, ShopShelfBlockEntity shelf, Component message, boolean ok) {
		List<ShopBuyS2C.Offer> offers = new ArrayList<>();
		for (int slot = 0; slot < ShopShelfBlockEntity.SLOTS; slot++) {
			ItemStack stack = shelf.container().getItem(slot);
			long price = shelf.listing(slot).price;
			if (!stack.isEmpty() && price > 0) offers.add(new ShopBuyS2C.Offer(slot, stack.copy(), price));
		}
		Market market = marketOf(level, shelf.getBlockPos());
		double cardFee = market != null && market.hasFacility(FacilityKind.BANK) ? 0 : TradeExpansionConfig.get().bank.cardTransactionFee;
		return new ShopBuyS2C(shelf.getBlockPos(), TradeExpansionConfig.get().shop.enabled, BankService.hasValidCard(player),
				BankService.accounts(player).balance(player.getUUID()), cardFee, offers, message == null ? Component.empty() : message, ok);
	}

	public static void sendBuyView(ServerLevel level, ServerPlayer player, ShopShelfBlockEntity shelf, Component message, boolean ok) {
		ServerPlayNetworking.send(player, buyView(level, player, shelf, message, ok));
	}

	/**
	 * AA-4: another player buys from the shelf at its price, in cash or by card like at the market (E-6 / E-8). The owner
	 * gets the price less {@code shop.feeRate} into the till; the market price does not move (the goods go to a player,
	 * not to the villagers).
	 */
	public static void buy(ServerPlayer player, ShopBuyC2S request) {
		ShopBuyMenu menu = ShopBuyMenu.open(player, request.pos());
		if (menu == null || !menu.stillValid(player) || !(player.level() instanceof ServerLevel level)) return;
		ShopShelfBlockEntity shelf = menu.shelf();
		TradeResult refused = checkBuy(level, player, shelf, request);
		if (refused != null) {
			sendBuyView(level, player, shelf, Component.translatable(refused.translationKey()), false);
			menu.markSent();
			return;
		}
		int slot = request.slot();
		int qty = request.qty();
		ItemStack stack = shelf.container().getItem(slot);
		ShopListing listing = shelf.listing(slot);
		long total = qty * listing.price;
		boolean card = request.card();
		Market market = marketOf(level, shelf.getBlockPos());
		InventoryUtil.Match match = new InventoryUtil.Match(stack.getItem(), stack.getComponentsPatch(), false);
		Component name = stack.getHoverName();
		Identifier ledgerKey = ledgerKey(reference(level.getServer(), market, stack), stack);
		long paid = Payments.cardCharge(market, total, card);
		Payments.payWhile(player, market, total, card, () -> InventoryUtil.give(player, match, qty));
		stack.shrink(qty);
		long net = ShopMath.net(total, TradeExpansionConfig.get().shop.feeRate);
		listing.sold += qty;
		shelf.addTill(net);
		LedgerService.onShopSale(level.getServer(), shelf.owner(), ledgerKey, qty, net, true); // T / W-1 / R
		com.akf.tradeexpansion.company.CompanyService.onShopSale(level.getServer(), shelf.owner(), market, net); // AF-4
		ServerPlayer owner = shelf.owner() == null ? null : level.getServer().getPlayerList().getPlayer(shelf.owner());
		if (owner != null) {
			owner.sendSystemMessage(Component.translatable("message.ak_trade_expansion.shop.bought_by", player.getDisplayName(), name, qty,
					CoinItem.formatCopper(net)).withStyle(ChatFormatting.GREEN));
		} else {
			shelf.addUnseen(qty, net); // told when they next open the shelf (AA-2)
		}
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} BOUGHT {} x{} from the shop of {} at {} total={}{} (net {})", player.getPlainTextName(),
					BuiltInRegistries.ITEM.getKey(match.item()), qty, shelf.ownerName(), shelf.getBlockPos().toShortString(),
					CoinItem.formatCopper(total), card ? " (card)" : "", CoinItem.formatCopper(net));
		}
		sendBuyView(level, player, shelf, Component.translatable("message.ak_trade_expansion.shop.bought", name, qty, CoinItem.formatCopper(paid)), true);
		menu.markSent();
	}

	/** Why the purchase cannot be made, or null. Brings the shelf up to date first (the customers' sales, followed prices). */
	private static TradeResult checkBuy(ServerLevel level, ServerPlayer player, ShopShelfBlockEntity shelf, ShopBuyC2S request) {
		if (!TradeExpansionConfig.get().shop.enabled) return TradeResult.NOT_AVAILABLE;
		if (MarketMenu.creativeBlocked(player)) return TradeResult.CREATIVE_NOT_ALLOWED;
		int slot = request.slot();
		if (slot < 0 || slot >= ShopShelfBlockEntity.SLOTS || request.qty() < 1 || request.price() < 1) return TradeResult.INVALID_REQUEST;
		if (request.card() && !BankService.hasValidCard(player)) return TradeResult.CARD_INVALID;
		update(level, shelf, false);
		ItemStack stack = shelf.container().getItem(slot);
		ShopListing listing = shelf.listing(slot);
		if (stack.isEmpty()) return TradeResult.INSUFFICIENT_STOCK;
		if (!BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(request.item()) || listing.price != request.price()) {
			return TradeResult.PRICE_CHANGED;
		}
		if (request.qty() > stack.getCount()) return TradeResult.INSUFFICIENT_STOCK;
		long total = request.qty() * listing.price;
		if (!Payments.canPay(player, marketOf(level, shelf.getBlockPos()), total, request.card())) return TradeResult.INSUFFICIENT_FUNDS;
		InventoryUtil.Match match = new InventoryUtil.Match(stack.getItem(), stack.getComponentsPatch(), false);
		if (InventoryUtil.freeSpaceFor(player, match, !request.card()) < request.qty()) return TradeResult.INVENTORY_FULL;
		return null;
	}

	/** AA-3: a request of the shelf's screen. */
	public static void handle(ServerPlayer player, ShopRequestC2S request) {
		ShopMenu menu = ShopMenu.open(player, request.pos());
		if (menu == null || !menu.stillValid(player) || !(player.level() instanceof ServerLevel level)) return;
		ShopShelfBlockEntity shelf = menu.shelf();
		switch (request.action()) {
			case SET_PRICE -> {
				int slot = request.slot();
				if (slot < 0 || slot >= ShopShelfBlockEntity.SLOTS || request.price() < 1 || request.price() > MAX_PRICE) return;
				update(level, shelf, false); // the old price up to now
				ShopListing listing = shelf.listing(slot);
				ItemStack stack = shelf.container().getItem(slot);
				listing.price = request.price();
				listing.follow = false;
				if (request.follow()) {
					Reference ref = reference(level.getServer(), marketOf(level, shelf.getBlockPos()), stack);
					if (ref.value() > 0) {
						listing.follow = true;
						listing.ratio = Math.clamp(request.price() / ref.value(), 0.01, 100);
					}
				}
				listing.pricedFor = stack.isEmpty() ? listing.pricedFor : BuiltInRegistries.ITEM.getKey(stack.getItem());
				shelf.changed();
			}
			case COLLECT -> {
				if (MarketMenu.creativeBlocked(player)) {
					player.sendOverlayMessage(Component.translatable(TradeResult.CREATIVE_NOT_ALLOWED.translationKey()).withStyle(ChatFormatting.RED));
					return;
				}
				update(level, shelf, false);
				long amount = shelf.takeTill();
				if (amount <= 0) return;
				WalletService.give(player, amount);
				player.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.shop.collected", CoinItem.formatCopper(amount))
						.withStyle(ChatFormatting.GREEN));
			}
		}
	}
}
