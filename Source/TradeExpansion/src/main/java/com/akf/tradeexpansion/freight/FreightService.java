package com.akf.tradeexpansion.freight;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.FreightMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.WeatherMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.Development;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Propagation;
import com.akf.tradeexpansion.market.RailService;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.quest.Cargo;
import com.akf.tradeexpansion.quest.DemandService;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeService;
import com.akf.tradeexpansion.weather.WeatherService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Freight by chest minecart (design C-7). When a chest minecart with a signed waybill passes a station of a market
 * ({@link RailService#pass}), it
 * <ol>
 * <li>delivers the cargo crates in its chest bound for that market (reward + deposit to the waybill owner's bank
 * account, like delivering them in person), and</li>
 * <li>if the waybill's destination is that market and the cart came from another market's station, sells the goods in
 * its chest that the market buys (priced like a sale on the trade screen with the owner's reputation, minus
 * {@code freight.sellFee}; proceeds to the owner's bank account). What the market does not take stays in the cart.</li>
 * </ol>
 * The owner may be offline. Only plain items (no name, damage or valued components) are sold.
 */
public final class FreightService {
	private FreightService() {
	}

	/** What a cart did at a station (for the messages and the tests). */
	public record Result(int crates, long cargoPaid, int items, long sold, long fee) {
		public static final Result NONE = new Result(0, 0, 0, 0, 0);

		public boolean any() {
			return crates > 0 || items > 0;
		}
	}

	/**
	 * The cart is at a station of {@code market}; {@code before} is the station it passed before this one (or {@code null}),
	 * read before {@link RailService#pass} records this station.
	 */
	public static Result atStation(ServerLevel level, AbstractMinecart cart, Market market, RailService.Departure before) {
		if (!TradeExpansionConfig.get().freight.waybill || !(cart instanceof Container chest)) return Result.NONE;
		Waybill waybill = Waybill.find(chest);
		if (waybill == null) return Result.NONE;
		boolean arrived = before != null && before.market() != market.id(); // came from another market's station
		boolean sell = arrived && waybill.destination() == market.id();
		if (!sell && !hasCrateFor(chest, market.id())) return Result.NONE;

		MinecraftServer server = level.getServer();
		MarketRegistry registry = MarketRegistry.get(server);
		long now = MarketUpkeep.touch(level, market);
		Set<Long> changed = new HashSet<>();
		changed.add(market.id());
		long[] cargo = deliverCrates(server, registry, market, chest, waybill, now, changed);
		long[] sale = sell ? sell(level, registry, market, chest, waybill, now, changed) : new long[3];
		Result result = new Result((int) cargo[0], cargo[1], (int) sale[0], sale[1], sale[2]);
		if (!result.any()) return result;
		chest.setChanged();
		registry.setDirty();
		TradeService.broadcast(server, registry, changed, now);
		ServerPlayer owner = server.getPlayerList().getPlayer(waybill.owner());
		if (owner != null) {
			tell(owner, market, result);
			BankService.sendAccount(owner);
			TradeAdvancements.checkWealth(owner);
		}
		return result;
	}

	private static boolean hasCrateFor(Container chest, long marketId) {
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			Cargo cargo = Cargo.of(chest.getItem(slot));
			if (cargo != null && cargo.destination() == marketId) return true;
		}
		return false;
	}

	/** @return {crates delivered, copper paid (reward + deposit)} */
	private static long[] deliverCrates(MinecraftServer server, MarketRegistry registry, Market market, Container chest, Waybill waybill, long now,
			Set<Long> changed) {
		UUID owner = waybill.owner();
		ServerPlayer online = server.getPlayerList().getPlayer(owner);
		double storm = WeatherService.stormMultiplier(server, market); // U (v0.82)
		long paid = 0;
		int delivered = 0;
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			Cargo cargo = Cargo.of(chest.getItem(slot));
			if (cargo == null || cargo.destination() != market.id() || cargo.expired(now)) continue;
			chest.setItem(slot, ItemStack.EMPTY);
			long reward = WeatherMath.stormReward(cargo.reward(), storm);
			reward = MerchantRanks.cargoReward(server, owner, reward); // W-1: peddler
			long amount = reward + cargo.deposit();
			BankService.accounts(server, owner).add(owner, amount);
			paid += amount;
			delivered++;
			Market source = registry.get(cargo.source());
			Reputation.onCargoDelivered(source, market, owner, cargo, now);
			if (source != null) Development.onRequest(source, owner, waybill.ownerName(), cargo.reward(), now); // N-2: both markets
			Development.onRequest(market, owner, waybill.ownerName(), cargo.reward(), now);
			LedgerService.onFreightCargo(server, owner, reward); // T
			if (online != null) {
				TradeExpansionEvents.REQUEST_COMPLETED.invoker().onRequestCompleted(
						new TradeExpansionEvents.RequestCompleted(online,
								TradeExpansionEvents.RequestKind.CARGO, market.id(), cargo.source(), cargo.goods(), cargo.item(),
								cargo.quantity(), reward, true)); // S: only with the owner online (the event carries the player)
				TradeAdvancements.event(online, TradeAdvancements.CARGO_DELIVERED); // R
			} else {
				com.akf.tradeexpansion.company.CompanyService.onRequest(server, owner, market.id(), reward); // AF-4: without the event
			}
			if (source != null) {
				source.requests().removeIf(r -> r.id() == cargo.requestId() && r.isTransport());
				changed.add(source.id());
			}
			if (TradeExpansionConfig.get().log.trades) {
				TradeExpansion.LOGGER.info("{} DELIVER CARGO {} x{} market#{} -> market#{} paid={} (waybill){}", waybill.ownerName(), cargo.item(),
						cargo.quantity(), cargo.source(), market.id(), CoinItem.formatCopper(amount), storm > 1 ? " (storm)" : "");
			}
		}
		return new long[] {delivered, paid};
	}

	/** One goods to sell: the slots holding it and how many items. */
	private record Line(Identifier goods, GoodsDefinition def, InventoryUtil.Match match, List<Integer> slots, int items) {
	}

	/** @return {items sold, copper to the owner (after the fee), fee} */
	private static long[] sell(ServerLevel level, MarketRegistry registry, Market market, Container chest, Waybill waybill, long now, Set<Long> changed) {
		UUID owner = waybill.owner();
		Map<Identifier, Line> lines = new LinkedHashMap<>();
		for (Identifier goodsId : market.goods().keySet()) {
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (def == null || !def.sell() || !Reputation.canSee(market, owner, goodsId, now)) continue;
			InventoryUtil.Match match = GoodsCatalog.match(goodsId);
			List<Integer> slots = new ArrayList<>();
			int items = 0;
			for (int slot = 0; slot < chest.getContainerSize(); slot++) {
				ItemStack stack = chest.getItem(slot);
				if (stack.isEmpty() || !match.exact(stack)) continue; // plain items only (no damaged / valued stacks)
				slots.add(slot);
				items += stack.getCount();
			}
			if (items >= def.unit()) lines.put(goodsId, new Line(goodsId, def, match, slots, items));
		}
		double feeRate = TradeExpansionConfig.get().freight.sellFee;
		long itemsSold = 0;
		long net = 0;
		long fees = 0;
		for (Line line : lines.values()) {
			GoodParams params = Reputation.params(market, owner, line.goods(), now);
			GoodState state = market.good(line.goods());
			if (params == null || state == null) continue;
			int units = Math.min(line.items() / line.def().unit(), PriceModel.sellCapacity(params, state));
			if (units <= 0) continue;
			long total = PriceModel.sumSell(params, state.pressure(), units);
			long fee = FreightMath.sellFee(total, feeRate);
			int itemCount = units * line.def().unit();
			take(chest, line.slots(), itemCount);
			PriceModel.applySell(params, state, units);
			state.setLastTradeGameTime(now);
			Propagation.apply(registry, market, line.goods(), units, now).forEach(m -> changed.add(m.id()));
			Reputation.onTrade(market, owner, total, market.shortages().containsKey(line.goods()), now);
			Development.onTrade(market, owner, waybill.ownerName(), total, now); // N-2
			DemandService.onCarrierSold(level.getServer(), market, owner, waybill.ownerName(), line.goods(), units, now); // K-2
			BankService.accounts(level.getServer(), owner).add(owner, total - fee);
			LedgerService.onFreightSale(level.getServer(), owner, line.goods(), itemCount, total - fee); // T
			com.akf.tradeexpansion.company.CompanyService.onFreightSale(level.getServer(), owner, market, total); // AF-4
			itemsSold += itemCount;
			net += total - fee;
			fees += fee;
			if (TradeExpansionConfig.get().log.trades) {
				TradeExpansion.LOGGER.info("{} SELL {} x{} @market#{} total={} fee={} (waybill)", waybill.ownerName(), line.def().item(), itemCount,
						market.id(), CoinItem.formatCopper(total), CoinItem.formatCopper(fee));
			}
		}
		return new long[] {itemsSold, net, fees};
	}

	private static void take(Container chest, List<Integer> slots, int count) {
		for (int slot : slots) {
			if (count <= 0) return;
			ItemStack stack = chest.getItem(slot);
			int n = Math.min(count, stack.getCount());
			stack.shrink(n);
			if (stack.isEmpty()) chest.setItem(slot, ItemStack.EMPTY);
			count -= n;
		}
	}

	private static void tell(ServerPlayer owner, Market market, Result r) {
		List<Component> parts = new ArrayList<>();
		if (r.crates() > 0) {
			parts.add(Component.translatable("message.ak_trade_expansion.waybill.delivered", r.crates(), CoinItem.formatCopper(r.cargoPaid())));
		}
		if (r.items() > 0) {
			parts.add(Component.translatable("message.ak_trade_expansion.waybill.sold", r.items(), CoinItem.formatCopper(r.sold()),
					CoinItem.formatCopper(r.fee())));
		}
		Component body = parts.size() == 1 ? parts.getFirst() : Component.translatable("message.ak_trade_expansion.waybill.both", parts.get(0), parts.get(1));
		owner.sendSystemMessage(Component.translatable("message.ak_trade_expansion.waybill.report", MarketNames.name(market), body)
				.withStyle(ChatFormatting.GOLD));
	}
}
