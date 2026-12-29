package com.akf.tradeexpansion.villager;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankAccounts;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.FriendshipService;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.network.VillagerPaymentC2S;
import com.akf.tradeexpansion.network.VillagerPricesS2C;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Villager trades paid in coins (design H, stage 14a): the emeralds an offer asks for are paid from the player's
 * wallet and coins instead ({@code villager.coinTrades}). Vanilla offers stay as they are, so discounts, demand,
 * restocking and experience keep working; only the payment changes. Since v1.15 ({@code villager.acceptEmeralds}) the
 * emeralds of the offer in the payment slots also pay for it, unless the result is a market good (bought with
 * emeralds and sold to a market, it would turn emeralds into coins). Since v1.16 that takes vanilla's emerald count
 * × {@code villager.emeraldMultiplier}, and a block of emerald in the slots counts as 9 (change back in emeralds).
 * <p>
 * The coin price of every offer is worked out on the server when the offers are sent (open / refresh) and sent to
 * the client ({@link VillagerPricesS2C}); both sides look prices up here by offer index. {@code -1} = not a coin offer
 * (no emerald in the cost, e.g. selling crops to the villager).
 */
public final class VillagerCoins {
	/**
	 * Prices of the trade screen a player has open: container id + price per offer index. {@code cardBalance} is the bank
	 * balance a valid card can draw on ({@code -1} = no valid card); it goes down as trades are paid by card, so both
	 * sides keep predicting the same. {@code cardFeeFree}: a market with a bank building is near (N-4).
	 */
	public static final class Prices {
		private final int containerId;
		private final long[] prices;
		private final long[] emeralds;
		private final boolean cardFeeFree;
		private long cardBalance;

		/** {@code emeralds}: emeralds that pay for each offer instead of coins (0 = coins only), by offer index. */
		public Prices(int containerId, long[] prices, long[] emeralds, long cardBalance, boolean cardFeeFree) {
			this.containerId = containerId;
			this.prices = prices;
			this.emeralds = emeralds;
			this.cardBalance = cardBalance;
			this.cardFeeFree = cardFeeFree;
		}

		public long[] emeralds() {
			return emeralds;
		}

		public int containerId() {
			return containerId;
		}

		public long[] prices() {
			return prices;
		}

		public long cardBalance() {
			return cardBalance;
		}

		public boolean cardFeeFree() {
			return cardFeeFree;
		}
	}

	/** How a coin trade is paid: from wallet and coins, by card from the bank, or not at all. */
	public enum Payment {
		CASH, CARD, NONE
	}

	private static final Map<UUID, Prices> PRICES = new ConcurrentHashMap<>();

	private VillagerCoins() {
	}

	public static void put(UUID player, Prices prices) {
		PRICES.put(player, prices);
	}

	public static void clear(UUID player) {
		PRICES.remove(player);
	}

	/**
	 * v1.94: players who chose to pay with emeralds where a trade takes them (the others pay in coins). Kept until the
	 * game (or the server) is closed, not saved.
	 */
	private static final java.util.Set<UUID> EMERALD_PAYERS = ConcurrentHashMap.newKeySet();

	public static boolean paysEmeralds(Player player) {
		return EMERALD_PAYERS.contains(player.getUUID());
	}

	public static void setPaysEmeralds(Player player, boolean emeralds) {
		if (emeralds) EMERALD_PAYERS.add(player.getUUID());
		else EMERALD_PAYERS.remove(player.getUUID());
	}

	/**
	 * v1.94: chooses how to pay and moves the payment of offer {@code index} accordingly: what is in the payment slots goes
	 * back to the inventory, then the trade's cost is moved in (emeralds only when they are to pay). Both sides, as vanilla
	 * does when a trade is chosen.
	 */
	public static void choosePayment(Player player, MerchantMenu menu, int index, boolean emeralds) {
		setPaysEmeralds(player, emeralds);
		menu.setSelectionHint(index);
		menu.tryMoveItems(index);
	}

	/** Server: the payment button of the trade screen (v1.94). */
	public static void handle(ServerPlayer player, VillagerPaymentC2S request) {
		if (!(player.containerMenu instanceof MerchantMenu menu) || menu.containerId != request.containerId() || !menu.stillValid(player)) return;
		if (!active(player) || price(player, request.offer()) < 0 || request.offer() >= menu.getOffers().size()) return;
		choosePayment(player, menu, request.offer(), request.emeralds());
	}

	/** Emeralds one stack of blocks is worth: a trade that asks for more cannot be paid with emeralds. */
	public static final int MAX_EMERALDS = 64 * 9;

	/** Whether {@code need} emeralds can be moved into a payment slot as loose emeralds: one stack at most, and carried. */
	public static boolean looseEmeraldsPay(Player player, int need, ItemStack inSlot) {
		return need > 0 && need <= Items.EMERALD.getDefaultMaxStackSize()
				&& count(player, Items.EMERALD) + (inSlot.is(Items.EMERALD) ? inSlot.getCount() : 0) >= need;
	}

	/** Whether {@code need} emeralds can be moved into a payment slot as blocks of emerald: one stack at most, and carried. */
	public static boolean blocksPay(Player player, int need, ItemStack inSlot) {
		int blocks = count(player, Items.EMERALD_BLOCK) + (inSlot.is(Items.EMERALD_BLOCK) ? inSlot.getCount() : 0);
		return need > 0 && Math.min(blocks, Items.EMERALD_BLOCK.getDefaultMaxStackSize()) * EMERALDS_PER_BLOCK >= need;
	}

	/** Emeralds in the player's inventory, blocks counted as 9. */
	public static int emeraldsCarried(Player player) {
		return count(player, Items.EMERALD) + count(player, Items.EMERALD_BLOCK) * EMERALDS_PER_BLOCK;
	}

	/** Count of {@code item} in the player's inventory (main only: hotbar included, armor and offhand not). */
	private static int count(Player player, Item item) {
		int n = 0;
		Inventory inventory = player.getInventory();
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.is(item)) n += stack.getCount();
		}
		return n;
	}

	/** Coin price of offer {@code index} in the player's open trade screen, or {@code -1}. */
	public static long price(Player player, int index) {
		Prices p = PRICES.get(player.getUUID());
		if (p == null || player.containerMenu == null || player.containerMenu.containerId != p.containerId()) return -1;
		return index >= 0 && index < p.prices().length ? p.prices()[index] : -1;
	}

	/** v1.15: emeralds that pay for offer {@code index} instead of coins, or 0 (coins only). */
	public static int emeraldPrice(Player player, int index) {
		Prices p = PRICES.get(player.getUUID());
		if (p == null || player.containerMenu == null || player.containerMenu.containerId != p.containerId()) return 0;
		return index >= 0 && index < p.emeralds().length ? (int) p.emeralds()[index] : 0;
	}

	/** v1.15: whether the payment slots hold the emeralds that pay for offer {@code index} (then they pay, not coins). */
	public static boolean paidWithEmeralds(Player player, int index, ItemStack slotA, ItemStack slotB) {
		int need = emeraldPrice(player, index);
		return need > 0 && emeraldsIn(slotA) + emeraldsIn(slotB) >= need;
	}

	/**
	 * v1.15: whether offer {@code index} is paid with emeralds: it takes emeralds and the payment slots hold some. Then
	 * only the emeralds pay (too few: the trade cannot be taken), so shift-clicking stops when they run out instead of
	 * going on in coins.
	 */
	public static boolean usesEmeralds(Player player, int index, ItemStack slotA, ItemStack slotB) {
		return emeraldPrice(player, index) > 0 && emeraldsIn(slotA) + emeraldsIn(slotB) > 0;
	}

	/** Whether offer {@code index} (coin price {@code price}) can be paid now: with the emeralds in the slots, else in coins or by card. */
	public static boolean canPay(Player player, int index, long price, ItemStack slotA, ItemStack slotB) {
		return usesEmeralds(player, index, slotA, slotB) ? paidWithEmeralds(player, index, slotA, slotB) : canPay(player, price);
	}

	/** Emeralds a stack is worth as payment: emeralds count 1, blocks of emerald 9 (v1.16). */
	public static int emeraldsIn(ItemStack stack) {
		if (stack.is(Items.EMERALD)) return stack.getCount();
		return stack.is(Items.EMERALD_BLOCK) ? stack.getCount() * EMERALDS_PER_BLOCK : 0;
	}

	public static final int EMERALDS_PER_BLOCK = 9;

	/**
	 * v1.15: takes {@code count} emeralds out of the payment slots: loose emeralds first, then (v1.16) blocks of emerald,
	 * whose change goes back to the player as emeralds (server side; the client gets the inventory from the server).
	 */
	public static void takeEmeralds(net.minecraft.world.Container slots, int count, Player player) {
		for (int slot = 0; slot < 2 && count > 0; slot++) {
			ItemStack paid = slots.getItem(slot);
			if (!paid.is(Items.EMERALD)) continue;
			int n = Math.min(count, paid.getCount());
			paid.shrink(n);
			count -= n;
			slots.setItem(slot, paid);
		}
		for (int slot = 0; slot < 2 && count > 0; slot++) {
			ItemStack paid = slots.getItem(slot);
			if (!paid.is(Items.EMERALD_BLOCK)) continue;
			int blocks = Math.min(paid.getCount(), (count + EMERALDS_PER_BLOCK - 1) / EMERALDS_PER_BLOCK);
			paid.shrink(blocks);
			int change = blocks * EMERALDS_PER_BLOCK - count;
			count = Math.max(0, count - blocks * EMERALDS_PER_BLOCK);
			slots.setItem(slot, paid);
			if (change > 0 && !player.level().isClientSide()) player.getInventory().placeItemBackInInventory(new ItemStack(Items.EMERALD, change), net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/**
	 * A coin trade whose payment failed after the result slot handed the item out: takes the offer's result back from the
	 * taken stack (on the cursor when picked up), then from the cursor and the inventory (where a shift-click put it).
	 * Should not happen ({@code mayPickup} checks the same payment); a guard against free items.
	 */
	public static void takeBack(Player player, ItemStack taken, MerchantOffer offer) {
		ItemStack result = offer.getResult();
		int need = result.getCount();
		need -= shrinkMatching(taken, result, need);
		if (need > 0) need -= shrinkMatching(player.containerMenu.getCarried(), result, need);
		net.minecraft.world.entity.player.Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize() && need > 0; i++) need -= shrinkMatching(inventory.getItem(i), result, need);
		inventory.setChanged();
		if (!player.level().isClientSide()) {
			TradeExpansion.LOGGER.warn("{}: villager trade not paid, took back {} (missing {})", player.getGameProfile().name(),
					BuiltInRegistries.ITEM.getKey(result.getItem()), Math.max(0, need));
		}
	}

	private static int shrinkMatching(ItemStack stack, ItemStack like, int max) {
		if (max <= 0 || stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, like)) return 0;
		int n = Math.min(max, stack.getCount());
		stack.shrink(n);
		return n;
	}

	public static boolean active(Player player) {
		Prices p = PRICES.get(player.getUUID());
		return p != null && player.containerMenu != null && player.containerMenu.containerId == p.containerId();
	}

	/**
	 * How the player pays {@code price} in the open trade screen: wallet and coins first; when they are short, a valid
	 * card pays the whole price (plus {@code bank.cardTransactionFee}) from the bank account.
	 */
	public static Payment payment(Player player, long price) {
		if (WalletService.canPay(player, price)) return Payment.CASH;
		Prices p = PRICES.get(player.getUUID());
		return p != null && p.cardBalance >= 0 && p.cardBalance >= cardCharge(p, price) ? Payment.CARD : Payment.NONE;
	}

	public static boolean canPay(Player player, long price) {
		return payment(player, price) != Payment.NONE;
	}

	/** What a card payment of {@code price} takes from the account (no fee near a bank building, N-4). */
	public static long cardCharge(Prices prices, long price) {
		return prices.cardFeeFree ? price : BankService.cardCharge(price);
	}

	/** The card charge of {@code price} in the player's open trade screen, or {@code -1} if there is none. */
	public static long cardCharge(Player player, long price) {
		Prices p = PRICES.get(player.getUUID());
		return p == null ? -1 : cardCharge(p, price);
	}

	/** The bank balance the player's card can draw on in the open trade screen, or {@code -1} (no valid card). */
	public static long cardBalance(Player player) {
		Prices p = PRICES.get(player.getUUID());
		return p == null ? -1 : p.cardBalance;
	}

	public static boolean isEmerald(ItemCost cost) {
		return cost.item().value() == Items.EMERALD;
	}

	/** The non-emerald part of an offer's cost (e.g. the book of an enchanted book trade), as a stack with the price count. */
	public static @Nullable ItemStack otherCost(MerchantOffer offer) {
		if (!isEmerald(offer.getItemCostA())) return offer.getCostA();
		Optional<ItemCost> b = offer.getItemCostB();
		return b.isPresent() && !isEmerald(b.get()) ? offer.getCostB() : null;
	}

	/** Whether the payment slots hold the non-emerald part of the cost (always true when there is none). */
	public static boolean otherCostPaid(MerchantOffer offer, ItemStack slotA, ItemStack slotB) {
		ItemCost other = otherItemCost(offer);
		if (other == null) return true;
		int need = otherCost(offer).getCount();
		return (other.test(slotA) && slotA.getCount() >= need) || (other.test(slotB) && slotB.getCount() >= need);
	}

	public static @Nullable ItemCost otherItemCost(MerchantOffer offer) {
		if (!isEmerald(offer.getItemCostA())) return offer.getItemCostA();
		return offer.getItemCostB().filter(b -> !isEmerald(b)).orElse(null);
	}

	/**
	 * Server: works out and sends the coin prices when a merchant's offers are sent to {@code player}. Villagers trade in
	 * coins while {@code villager.coinTrades} is on (14a); the wandering trader also needs {@code villager.wanderingTraderCoins}
	 * (14b). Other merchants (other mods) keep vanilla payment.
	 */
	public static void sendPrices(ServerPlayer player, int containerId, MerchantOffers offers, net.minecraft.world.item.trading.Merchant merchant) {
		TradeExpansionConfig config = TradeExpansionConfig.get();
		boolean coins = config.villager.coinTrades && (merchant instanceof net.minecraft.world.entity.npc.villager.Villager
				|| (merchant instanceof net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader && config.villager.wanderingTraderCoins));
		if (!coins) {
			clear(player.getUUID());
			ServerPlayNetworking.send(player, new VillagerPricesS2C(containerId, new long[0], new long[0], -1, false, paysEmeralds(player)));
			return;
		}
		long[] prices = new long[offers.size()];
		long[] emeralds = new long[offers.size()];
		// Z-3 (v1.25): a named resident sells cheaper to its friends (not market goods, whose floor is the market price)
		double friend = merchant instanceof net.minecraft.world.entity.npc.villager.Villager v
				? FriendshipService.tradeMultiplier(MarketRegistry.get(player.level().getServer()), v.getUUID(),
						player.getUUID(), MarketClock.now(player.level()))
				: 1.0;
		for (int i = 0; i < offers.size(); i++) {
			prices[i] = price(player, offers.get(i), config);
			emeralds[i] = prices[i] >= 0 ? emeraldPrice(offers.get(i), config) : 0;
			if (friend < 1.0 && prices[i] > 0 && goodsOf(offers.get(i).getResult()) == null) {
				prices[i] = discounted(prices[i], friend);
				if (emeralds[i] > 0) emeralds[i] = Math.max(1, (long) Math.ceil(emeralds[i] * friend - 1e-9));
			}
		}
		long cardBalance = BankService.hasValidCard(player)
				? BankService.accounts(player).balance(player.getUUID()) : -1;
		boolean feeFree = nearBankBuilding(player.level(), player.blockPosition());
		put(player.getUUID(), new Prices(containerId, prices, emeralds, cardBalance, feeFree));
		ServerPlayNetworking.send(player, new VillagerPricesS2C(containerId, prices, emeralds, cardBalance, feeFree, paysEmeralds(player)));
	}

	/** Emeralds in the cost of an offer (after vanilla's discounts and demand). */
	public static int emeraldCount(MerchantOffer offer) {
		int emeralds = 0;
		if (isEmerald(offer.getItemCostA())) emeralds += offer.getCostA().getCount();
		if (offer.getItemCostB().filter(VillagerCoins::isEmerald).isPresent()) emeralds += offer.getCostB().getCount();
		return emeralds;
	}

	/**
	 * H-3 (v1.15): the emeralds that may pay for a coin trade instead of coins: vanilla's count × (v1.16)
	 * {@code villager.emeraldMultiplier}, while {@code villager.acceptEmeralds} is on and the result is not a market
	 * good; else 0 (coins only).
	 */
	public static int emeraldPrice(MerchantOffer offer, TradeExpansionConfig config) {
		if (!config.villager.acceptEmeralds || goodsOf(offer.getResult()) != null) return 0;
		return emeraldCount(offer) * config.villager.emeraldMultiplier;
	}

	/**
	 * H-2: emeralds × {@code villager.emeraldPrice}, but for goods at least (案A, 14a) the nearest market's buy price and
	 * (14c) {@code base_price × villager.minGoodsPriceMultiplier}, so a villager far from any market cannot sell goods
	 * below what markets pay for them. {@code -1} = not paid in emeralds.
	 */
	public static long price(ServerPlayer player, MerchantOffer offer, TradeExpansionConfig config) {
		int emeralds = emeraldCount(offer);
		if (emeralds == 0) return -1;
		long price = (long) emeralds * config.villager.emeraldPrice;
		ItemStack result = offer.getResult();
		Identifier goodsId = goodsOf(result);
		double workshop = workshop(player.level(), player.blockPosition()); // v0.79
		if (goodsId == null) return discounted(price, workshop);
		long definitionFloor = (long) Math.ceil(GoodsCatalog.get(goodsId).basePrice() * config.villager.minGoodsPriceMultiplier - 1e-9) * result.getCount();
		// The workshop lowers the emerald price and the definition floor, never below what the nearest market asks (案A).
		return Math.max(discounted(Math.max(price, definitionFloor), workshop), marketFloor(player.level(), player.blockPosition(), goodsId, result.getCount()));
	}

	/** v0.79: the workshop's multiplier if a market within distance.mergeRadius of {@code pos} has one, else 1. */
	public static double workshop(ServerLevel level, BlockPos pos) {
		double radius = TradeExpansionConfig.get().distance.mergeRadius;
		for (Market market : MarketRegistry.get(level.getServer()).within(level.dimension(), pos, radius)) {
			if (market.horizontalDistanceTo(pos) <= radius && market.hasFacility(FacilityKind.WORKSHOP)) {
				return FacilityEffects.raise(market, FacilityKind.WORKSHOP, 0, TradeExpansionConfig.get().development.workshopVillagerPriceMultiplier); // N-11
			}
		}
		return 1.0;
	}

	/** N-4: whether a market within distance.mergeRadius of {@code pos} has a bank building (no card fee there). */
	public static boolean nearBankBuilding(ServerLevel level, BlockPos pos) {
		double radius = TradeExpansionConfig.get().distance.mergeRadius;
		for (Market market : MarketRegistry.get(level.getServer()).within(level.dimension(), pos, radius)) {
			if (market.horizontalDistanceTo(pos) <= radius && market.hasFacility(FacilityKind.BANK)) return true;
		}
		return false;
	}

	private static long discounted(long price, double multiplier) {
		return multiplier >= 1.0 ? price : Math.max(1, (long) Math.ceil(price * multiplier - 1e-9));
	}

	/** The plain single-unit good a stack is, or {@code null} (enchanted / named items, maps, ... are not goods). */
	public static @Nullable Identifier goodsOf(ItemStack stack) {
		if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) return null;
		Identifier item = BuiltInRegistries.ITEM.getKey(stack.getItem());
		for (Map.Entry<Identifier, GoodsDefinition> e : GoodsCatalog.all().entrySet()) {
			GoodsDefinition def = e.getValue();
			if (def.item().equals(item) && def.unit() == 1 && def.components().isEmpty()) return e.getKey();
		}
		return null;
	}

	/** 案A: buy price of the good at the nearest market (within {@code distance.farRadius}) that sells it, else 0. */
	private static long marketFloor(ServerLevel level, BlockPos pos, Identifier id, int count) {
		if (!GoodsCatalog.get(id).buy()) return 0;
		double far = TradeExpansionConfig.get().distance.farRadius;
		Market market = MarketRegistry.get(level.getServer()).within(level.dimension(), pos, far).stream()
				.filter(m -> m.good(id) != null && m.horizontalDistanceTo(pos) <= far)
				.min(Comparator.comparingDouble(m -> m.horizontalDistanceTo(pos)))
				.orElse(null);
		if (market == null) return 0;
		MarketUpkeep.touch(level, market);
		GoodParams params = market.params(id);
		GoodState state = market.good(id);
		return params == null ? 0 : PriceModel.buyPrice(params, state.pressure()) * count;
	}

	/** 14c ({@code /aktradeex audit villagers}): the best price a market of the dimension pays for {@code count} of the good, or 0. */
	public static long bestMarketSell(ServerLevel level, BlockPos pos, Identifier id, int count) {
		if (!GoodsCatalog.get(id).sell()) return 0;
		double far = TradeExpansionConfig.get().distance.farRadius;
		long best = 0;
		for (Market market : MarketRegistry.get(level.getServer()).within(level.dimension(), pos, far)) {
			if (market.good(id) == null || market.horizontalDistanceTo(pos) > far) continue;
			MarketUpkeep.touch(level, market);
			GoodParams params = market.params(id);
			GoodState state = market.good(id);
			if (params != null && PriceModel.canSell(params, state)) best = Math.max(best, PriceModel.sumSell(params, state.pressure(), count));
		}
		return best;
	}

	/** v1.15: logs a coin trade paid with emeralds ({@code log.trades}, server). */
	public static void logEmeraldTrade(Player player, int emeralds, MerchantOffer offer) {
		if (player.level().isClientSide() || !TradeExpansionConfig.get().log.trades) return;
		TradeExpansion.LOGGER.info("{} VILLAGER {} x{} emeralds={}", player.getGameProfile().name(),
				BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()), offer.getResult().getCount(), emeralds);
	}

	/**
	 * Charges a coin trade: from wallet and coins, else by card (see {@link #payment}). The server takes the money; the
	 * client only lowers its copy of the card balance, so the next prediction matches.
	 */
	public static boolean charge(Player player, long price, MerchantOffer offer) {
		Payment payment = payment(player, price);
		if (payment == Payment.NONE) return false;
		Prices p = PRICES.get(player.getUUID());
		long cardCharge = payment == Payment.CARD ? cardCharge(p, price) : 0;
		if (!player.level().isClientSide()) {
			if (payment == Payment.CASH) {
				if (!WalletService.pay(player, price)) return false;
			} else {
				// Checked again against the account itself: the card may have been dropped or the balance spent elsewhere.
				if (!(player instanceof ServerPlayer sp) || !BankService.hasValidCard(sp)) return false;
				BankAccounts bank = BankService.accounts(sp);
				if (bank.balance(sp.getUUID()) < cardCharge) return false;
				bank.add(sp.getUUID(), -cardCharge);
			}
			if (TradeExpansionConfig.get().log.trades) {
				TradeExpansion.LOGGER.info("{} VILLAGER {} x{} total={}{}", player.getGameProfile().name(),
						BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()), offer.getResult().getCount(), CoinItem.formatCopper(price),
						payment == Payment.CARD ? " card=" + CoinItem.formatCopper(cardCharge) : "");
			}
		}
		if (payment == Payment.CARD) p.cardBalance -= cardCharge;
		return true;
	}
}
