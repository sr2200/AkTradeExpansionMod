package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.stocks.StockService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.akf.tradeexpansion.staff.ExplorerWork.giveFinds;
import static com.akf.tradeexpansion.staff.ExplorerWork.giveStacks;
import static com.akf.tradeexpansion.staff.ExplorerWork.hireExplorer;
import static com.akf.tradeexpansion.staff.ExplorerWork.leaveFood;
import static com.akf.tradeexpansion.staff.ExplorerWork.siteViews;
import static com.akf.tradeexpansion.staff.StaffService.RETRY_TICKS;
import static com.akf.tradeexpansion.staff.StaffService.config;
import static com.akf.tradeexpansion.staff.StaffText.log;
import static com.akf.tradeexpansion.staff.StaffText.titledName;
import static com.akf.tradeexpansion.staff.StaffTrading.AutoPlan;
import static com.akf.tradeexpansion.staff.StaffTrading.Forecast;
import static com.akf.tradeexpansion.staff.StaffTrading.forecast;
import static com.akf.tradeexpansion.staff.StaffTrading.linked;
import static com.akf.tradeexpansion.staff.StaffTrading.regular;
import static com.akf.tradeexpansion.staff.StaffViews.atHome;
import static com.akf.tradeexpansion.staff.StaffViews.autoHint;
import static com.akf.tradeexpansion.staff.StaffViews.candidates;
import static com.akf.tradeexpansion.staff.StaffViews.carrierHint;
import static com.akf.tradeexpansion.staff.StaffViews.clerkHint;
import static com.akf.tradeexpansion.staff.StaffViews.destinations;
import static com.akf.tradeexpansion.staff.StaffViews.hireable;
import static com.akf.tradeexpansion.staff.StaffViews.info;
import static com.akf.tradeexpansion.staff.StaffViews.orderGoods;
import static com.akf.tradeexpansion.staff.StaffViews.orderable;
import static com.akf.tradeexpansion.staff.StaffViews.outlook;
import static com.akf.tradeexpansion.staff.StaffViews.returnPlans;
import static com.akf.tradeexpansion.staff.StaffViews.roamStart;
import static com.akf.tradeexpansion.staff.StaffViews.views;

/** A player's requests: hiring, orders, money, cargo and choosing where an employee stands. */
public final class StaffRequests {
	private StaffRequests() {
	}

	// ---- v1.12 (Q-6): choosing where an employee's villager stands ----

	/** A player choosing the place of employee {@code employee}: the next block they right-click before {@code until} (game time). */
	private record Pick(int employee, long until) {
	}

	/** Seconds a player has to right-click the floor after "choose the place". */
	static final int PICK_SECONDS = 30;
	static final Map<UUID, Pick> PICKS = new HashMap<>();

	/**
	 * v1.12: right-clicking a block while choosing a place: the employee stands on it (on top of the block clicked) when
	 * one can stand there inside its home market; sneaking stops choosing. Other clicks are left alone.
	 */
	public static net.minecraft.world.InteractionResult pickPlace(net.minecraft.world.entity.player.Player player, Level level,
			net.minecraft.world.phys.BlockHitResult hit) {
		if (level.isClientSide() || !(player instanceof ServerPlayer sp)) return net.minecraft.world.InteractionResult.PASS;
		Pick pick = PICKS.get(sp.getUUID());
		if (pick == null) return net.minecraft.world.InteractionResult.PASS;
		if (level.getGameTime() > pick.until()) {
			PICKS.remove(sp.getUUID());
			return net.minecraft.world.InteractionResult.PASS;
		}
		if (sp.isShiftKeyDown()) {
			PICKS.remove(sp.getUUID());
			sp.sendSystemMessage(Component.translatable("staff.ak_trade_expansion.pick.cancelled").withStyle(ChatFormatting.GRAY));
			return net.minecraft.world.InteractionResult.SUCCESS;
		}
		MarketRegistry registry = MarketRegistry.get(sp.level().getServer());
		Employee e = find(registry, sp.getUUID(), pick.employee());
		Market home = e == null ? null : registry.get(e.home);
		if (e == null || home == null || e.quit()) {
			PICKS.remove(sp.getUUID());
			return net.minecraft.world.InteractionResult.PASS;
		}
		net.minecraft.core.BlockPos pos = hit.getBlockPos().above();
		if (!HiredHands.canStand(level, home, pos)) {
			sp.sendSystemMessage(Component.translatable("trade.ak_trade_expansion.result.staff_no_place").withStyle(ChatFormatting.RED));
			return net.minecraft.world.InteractionResult.SUCCESS; // still choosing
		}
		PICKS.remove(sp.getUUID());
		e.stand = pos.immutable();
		registry.setDirty();
		HiredHands.update(sp.level().getServer(), registry);
		sp.sendSystemMessage(Component.translatable("staff.ak_trade_expansion.pick.done", titledName(e), pos.getX(), pos.getY(), pos.getZ())
				.withStyle(ChatFormatting.GOLD));
		return net.minecraft.world.InteractionResult.SUCCESS;
	}

	// ---- the staff tab ----

	public static void handle(ServerPlayer player, StaffRequestC2S request) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market market = registry.get(request.marketId());
		MarketMenu menu = MarketMenu.open(player, market);
		if (menu == null) return;
		long now = MarketUpkeep.touch(player.level(), market);
		StaffRequestC2S.Action action = request.action();
		boolean plain = action == StaffRequestC2S.Action.LIST || action == StaffRequestC2S.Action.DESTINATIONS || action == StaffRequestC2S.Action.GOODS
				|| action == StaffRequestC2S.Action.ORDER_GOODS;
		Outcome outcome = new Outcome(null, 0, -1);
		if (!plain) {
			outcome = act(player, registry, market, menu, request, now);
			if (outcome.result() == TradeResult.SUCCESS) registry.setDirty();
		}
		MinecraftServer server = player.level().getServer();
		List<StaffS2C.Destination> destinations = List.of();
		Optional<Identifier> destinationGoods = Optional.empty();
		if (action == StaffRequestC2S.Action.DESTINATIONS) {
			destinations = destinations(market, candidates(server, registry, market), request.goods(),
					forecast(registry, player.getUUID(), -1, now));
			destinationGoods = Optional.of(request.goods());
			if (market.hasFacility(FacilityKind.SCHOOL) && !Employee.AUTO.equals(request.goods())) { // v0.79: the school's outlook
				ServerLevel level = server.getLevel(market.dimension());
				Identifier goods = request.goods();
				destinations = destinations.stream().map(d -> {
					Market m = registry.get(d.id());
					return m == null || level == null ? d : d.withOutlook(outlook(registry, level, m, goods, now));
				}).toList();
			}
		}
		List<Identifier> carrierGoods = hireable(player, market, true, now);
		List<Identifier> clerkGoods = hireable(player, market, false, now);
		List<StaffS2C.CarrierHint> carrierHints = List.of();
		List<StaffS2C.ClerkHint> clerkHints = List.of();
		boolean hints = action == StaffRequestC2S.Action.GOODS;
		if (hints) {
			List<Market> candidates = candidates(server, registry, market);
			Forecast when = forecast(registry, player.getUUID(), -1, now);
			Map<Long, AutoPlan> returns = returnPlans(market, candidates, when);
			List<StaffS2C.CarrierHint> list = new ArrayList<>();
			list.add(autoHint(market, candidates, returns, when)); // the automatic carrier first
			carrierGoods.forEach(g -> list.add(carrierHint(market, candidates, returns, g, when)));
			carrierHints = list;
			clerkHints = clerkGoods.stream().map(g -> clerkHint(market, g)).toList();
		}
		boolean orders = action == StaffRequestC2S.Action.ORDER_GOODS;
		List<StaffS2C.OrderGood> orderGoods = orders ? orderGoods(market, player.getUUID(), now) : List.of();
		ServerPlayNetworking.send(player, new StaffS2C(market.id(), plain ? -1 : action.ordinal(), Optional.ofNullable(outcome.result()),
				outcome.amount(), outcome.subject(), info(player, market, now), views(server, registry, market, player.getUUID()), carrierGoods, clerkGoods,
				destinationGoods, destinations, hints, carrierHints, clerkHints, orders, orderGoods, siteViews(player.level().getServer(), market, action == StaffRequestC2S.Action.LIST && request.quantity() > 0)));
		if (!plain) BankService.sendAccount(player);
		if (orders) StockService.send(player); // Y-6: today's share prices for the orders pages
	}

	record Outcome(TradeResult result, long amount, int subject) {
		Outcome(TradeResult result) {
			this(result, 0, -1);
		}
	}

	/** Q: employees a player may have: {@code staff.maxPerPlayer}, more for a merchant (W-1) and for the branches of a company (AF-3). */
	public static int maxPerPlayer(net.minecraft.server.MinecraftServer server, java.util.UUID player) {
		return config().maxPerPlayer + MerchantRanks.extraStaff(server, player) + com.akf.tradeexpansion.company.CompanyService.extraStaff(server, player); // AF
	}

	private static Employee find(MarketRegistry registry, UUID owner, int id) {
		for (Employee e : registry.employees()) {
			if (e.id == id && e.owner.equals(owner)) return e;
		}
		return null;
	}

	private static Outcome act(ServerPlayer player, MarketRegistry registry, Market market, MarketMenu menu, StaffRequestC2S request, long now) {
		if (!menu.stillValid(player)) return new Outcome(TradeResult.TOO_FAR);
		// With staff off, employees stand still; their purse and goods can still be taken (and they can be let go).
		boolean takingBack = request.action() == StaffRequestC2S.Action.WITHDRAW_MONEY || request.action() == StaffRequestC2S.Action.WITHDRAW_ITEMS
				|| request.action() == StaffRequestC2S.Action.DISMISS;
		if (!config().enabled && !takingBack) return new Outcome(TradeResult.NOT_AVAILABLE);
		if (MarketMenu.creativeBlocked(player)) return new Outcome(TradeResult.CREATIVE_NOT_ALLOWED);
		if (request.useCard() && !BankService.hasValidCard(player)) return new Outcome(TradeResult.CARD_INVALID);
		return switch (request.action()) {
			case HIRE_CARRIER, HIRE_CLERK, HIRE_EXPLORER -> hire(player, registry, market, menu, request, now);
			default -> {
				Employee e = find(registry, player.getUUID(), request.employee());
				if (e == null) yield new Outcome(TradeResult.NOT_AVAILABLE);
				yield manage(player, registry, market, menu, e, request, now);
			}
		};
	}

	private static Outcome hire(ServerPlayer player, MarketRegistry registry, Market market, MarketMenu menu, StaffRequestC2S request, long now) {
		if (market.isCamp()) return new Outcome(TradeResult.NOT_AVAILABLE); // AB-24
		TradeExpansionConfig.Staff c = config();
		boolean carrier = request.action() == StaffRequestC2S.Action.HIRE_CARRIER;
		if (TradeExpansionConfig.get().reputation.enabled && Reputation.level(market, player.getUUID(), now) < c.minReputationLevel) {
			return new Outcome(TradeResult.REPUTATION_TOO_LOW);
		}
		long hired = registry.employees().stream().filter(e -> e.owner.equals(player.getUUID()) && !e.quit()).count();
		if (hired >= maxPerPlayer(player.level().getServer(), player.getUUID())) return new Outcome(TradeResult.STAFF_LIMIT);
		if (request.action() == StaffRequestC2S.Action.HIRE_EXPLORER) return hireExplorer(player, registry, market, request, now); // v1.61
		Identifier goodsId = request.goods();
		boolean auto = carrier && Employee.AUTO.equals(goodsId); // v0.48.1: the carrier chooses its goods
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (!auto && (def == null || !regular(market, goodsId) || !Reputation.canSee(market, player.getUUID(), goodsId, now)
				|| (carrier ? !def.buy() : !def.sell()))) {
			return new Outcome(TradeResult.NOT_AVAILABLE);
		}
		long sellLimit = Math.max(1, request.sellLimit());
		InventoryUtil.Match match = auto ? null : new InventoryUtil.Match(BuiltInRegistries.ITEM.getValue(def.item()), GoodsCatalog.patch(goodsId), false);
		int units = 0;
		long destinationId = -1;
		boolean roam = carrier && request.destination() == Employee.ROAM; // v0.83: a new destination every trip
		if (roam) {
			destinationId = roamStart(player.level().getServer(), registry, market, goodsId, request,
					forecast(registry, player.getUUID(), -1, now));
			if (destinationId < 0) return new Outcome(TradeResult.NOT_AVAILABLE);
		} else if (carrier) {
			Market destination = registry.get(request.destination());
			if (destination == null || destination.id() == market.id() || !linked(market, destination)
					|| MarketRegistry.linkedDistance(market, destination) > c.carrierMaxDistance
					|| !auto && (!def.sell() || !regular(destination, goodsId))) {
				return new Outcome(TradeResult.NOT_AVAILABLE);
			}
			destinationId = destination.id();
		} else {
			units = Math.clamp(request.quantity(), 0, c.clerkCapacity); // v1.11: 0 = only orders for now
			if (InventoryUtil.count(player, match, menu.sellSlot()) < units * def.unit()) return new Outcome(TradeResult.INSUFFICIENT_ITEMS);
		}
		long fee = carrier ? c.carrierHireFee : c.clerkHireFee;
		if (!Payments.pay(player, market, fee, request.useCard())) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
		int quantity = carrier ? Math.clamp(request.quantity(), 1, c.carrierCapacity) : 0;
		Employee e = Employee.hire(registry.takeEmployeeId(), player.getUUID(), player.getPlainTextName(),
				carrier ? Employee.Role.CARRIER : Employee.Role.CLERK, market.id(), goodsId, destinationId, quantity,
				Math.max(1, request.buyLimit()), sellLimit, now, PriceModel.TICKS_PER_DAY);
		e.roam = roam;
		if (!carrier && units > 0) {
			InventoryUtil.remove(player, match, menu.sellSlot(), units * def.unit());
			e.stock = units;
		}
		Employee.giveName(e, registry.employees(), market.residents().stream().map(r -> r.name()).toList()); // AF-9
		log(e, now, "hired", null, -1, fee);
		registry.employees().add(e);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} HIRE {} #{} {} @market#{}{} fee={}", player.getPlainTextName(), e.role.name().toLowerCase(java.util.Locale.ROOT),
					e.id, auto ? goodsId : def.item(), market.id(), carrier ? " -> market#" + destinationId + (roam ? " (roam)" : "") : " x" + units * def.unit(),
					CoinItem.formatCopper(fee));
		}
		TradeAdvancements.event(player, TradeAdvancements.STAFF_HIRED); // R
		return new Outcome(TradeResult.SUCCESS, fee, e.id);
	}

	private static Outcome manage(ServerPlayer player, MarketRegistry registry, Market market, MarketMenu menu, Employee e, StaffRequestC2S request,
			long now) {
		Market home = registry.get(e.home);
		boolean atHome = atHome(e, market, home);
		StaffRequestC2S.Action action = request.action();
		if (action == StaffRequestC2S.Action.PAUSE) {
			if (e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
			e.paused = !e.paused;
			if (!e.paused && e.nextTime > now + RETRY_TICKS && e.phase == Employee.Phase.HOME) e.nextTime = now;
			return new Outcome(TradeResult.SUCCESS, 0, e.id);
		}
		if (!atHome) return new Outcome(TradeResult.STAFF_NOT_HOME);
		GoodsDefinition def = GoodsCatalog.get(e.goods);
		Item item = def == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(def.item());
		InventoryUtil.Match match = new InventoryUtil.Match(item, GoodsCatalog.patch(e.goods), false);
		int unit = def == null ? 1 : Math.max(1, def.unit());
		switch (action) {
			case CHANGE -> {
				return change(player, registry, market, menu, e, request, match, unit, now);
			}
			case ORDER -> {
				return order(market, e, request, now);
			}
			case ORDER_SHARES -> { // Y-6 (v1.77)
				return orderShares(market, e, request, now);
			}
			case HIDE -> { // v1.12 (Q-6)
				if (e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
				e.hidden = request.amount() > 0;
				HiredHands.update(player.level().getServer(), registry);
				return new Outcome(TradeResult.SUCCESS, request.amount() > 0 ? 1 : 0, e.id);
			}
			case STAND -> { // v1.12 (Q-6)
				if (e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
				if (request.amount() > 0) {
					// The player right-clicks the floor next (the screen closes): pickPlace
					PICKS.put(player.getUUID(), new Pick(e.id, player.level().getGameTime() + PICK_SECONDS * 20L));
					player.sendSystemMessage(Component.translatable("staff.ak_trade_expansion.pick.start", titledName(e), PICK_SECONDS)
							.withStyle(ChatFormatting.GOLD));
					player.closeContainer();
					return new Outcome(TradeResult.SUCCESS, 1, e.id);
				}
				e.stand = null;
				HiredHands.update(player.level().getServer(), registry);
				return new Outcome(TradeResult.SUCCESS, 0, e.id);
			}
			case CONFIGURE -> {
				if (e.quit() || e.role == Employee.Role.EXPLORER) return new Outcome(TradeResult.NOT_AVAILABLE);
				if (e.role == Employee.Role.CARRIER) {
					e.quantity = Math.clamp(request.quantity(), 1, config().carrierCapacity);
					e.buyLimit = Math.max(1, request.buyLimit());
				}
				e.sellLimit = Math.max(1, request.sellLimit());
				if (e.phase != Employee.Phase.OUTBOUND && e.phase != Employee.Phase.RETURNING && e.status != Employee.Status.RESTING) e.nextTime = now;
				return new Outcome(TradeResult.SUCCESS, 0, e.id);
			}
			case DEPOSIT_MONEY -> {
				if (e.quit() || request.amount() <= 0) return new Outcome(TradeResult.INVALID_REQUEST);
				if (!Payments.pay(player, market, request.amount(), request.useCard())) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
				e.purse += request.amount();
				// One waiting for money tries again now (not after RETRY_TICKS); a carrier on the road or resting keeps its time.
				if (!e.paused && e.status != Employee.Status.RESTING && (e.role == Employee.Role.CLERK || e.phase == Employee.Phase.HOME)) {
					e.nextTime = Math.min(e.nextTime, now);
				}
				return new Outcome(TradeResult.SUCCESS, request.amount(), e.id);
			}
			case WITHDRAW_MONEY -> {
				long amount = request.amount() <= 0 ? e.purse : Math.min(e.purse, request.amount());
				if (amount <= 0) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
				e.purse -= amount;
				Payments.receive(player, amount, request.useCard());
				return new Outcome(TradeResult.SUCCESS, amount, e.id);
			}
			case DEPOSIT_ITEMS -> {
				if (e.role == Employee.Role.EXPLORER) return leaveFood(player, e, request.quantity(), now); // v1.68
				if (e.role != Employee.Role.CLERK || e.quit() || def == null) return new Outcome(TradeResult.NOT_AVAILABLE);
				int room = config().clerkCapacity - e.stock;
				int units = Math.min(room, PriceModel.units(InventoryUtil.count(player, match, menu.sellSlot()), unit));
				if (units <= 0) return new Outcome(room <= 0 ? TradeResult.STOCK_FULL : TradeResult.INSUFFICIENT_ITEMS);
				InventoryUtil.remove(player, match, menu.sellSlot(), units * unit);
				e.stock += units;
				if (!e.paused) e.nextTime = now;
				return new Outcome(TradeResult.SUCCESS, (long) units * unit, e.id);
			}
			case WITHDRAW_ITEMS -> {
				if (e.role != Employee.Role.CLERK && e.phase != Employee.Phase.HOME && !e.quit() && config().enabled) return new Outcome(TradeResult.STAFF_AWAY);
				if (e.role == Employee.Role.EXPLORER) { // v1.61: its finds; v1.68: without any, the food left with it
					if (e.finds.isEmpty() && e.food.isEmpty()) return new Outcome(TradeResult.INSUFFICIENT_ITEMS);
					long items = e.finds.isEmpty() ? giveStacks(player, e.food) : giveFinds(player, e);
					if (!e.paused && e.status == Employee.Status.FINDS_FULL) e.nextTime = Math.min(e.nextTime, now);
					return new Outcome(TradeResult.SUCCESS, items, e.id);
				}
				if (e.returnCargo.isEmpty() && e.bought.isEmpty() && (e.stock <= 0 || def == null && !e.auto())) return new Outcome(TradeResult.INSUFFICIENT_ITEMS);
				long items = giveCargo(player, e, match, unit); // what does not fit is dropped
				return new Outcome(TradeResult.SUCCESS, items, e.id);
			}
			case DISMISS -> {
				if (e.role != Employee.Role.CLERK && e.phase != Employee.Phase.HOME && !e.quit() && config().enabled) return new Outcome(TradeResult.STAFF_AWAY);
				long amount = e.purse;
				Payments.receive(player, amount, request.useCard());
				if (e.loaded()) giveCargo(player, e, match, unit);
				registry.employees().remove(e);
				if (TradeExpansionConfig.get().log.trades) {
					TradeExpansion.LOGGER.info("{} DISMISS {} #{} paid back={}", player.getPlainTextName(), e.role.name().toLowerCase(java.util.Locale.ROOT),
							e.id, CoinItem.formatCopper(amount));
				}
				return new Outcome(TradeResult.SUCCESS, amount, e.id);
			}
			default -> {
				return new Outcome(TradeResult.INVALID_REQUEST);
			}
		}
	}

	/**
	 * v0.48.3: another good (a carrier: also another destination, or おまかせ) for an employee, at its home market. A carrier
	 * must be at home. The goods it holds come back to the player first; a clerk takes {@code request.quantity()} units of
	 * the new good (0: none yet). No fee.
	 *
	 * @param match the employee's present good (to give it back)
	 */
	private static Outcome change(ServerPlayer player, MarketRegistry registry, Market market, MarketMenu menu, Employee e, StaffRequestC2S request,
			InventoryUtil.Match match, int unit, long now) {
		if (e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
		if (e.role == Employee.Role.EXPLORER) { // v1.61: another site (its finds stay with it)
			if (e.phase != Employee.Phase.HOME) return new Outcome(TradeResult.STAFF_AWAY);
			if (Explorers.site(request.goods()) == null || !ExplorerSites.reachable(player.level().getServer(), market, request.goods())) {
				return new Outcome(TradeResult.NOT_AVAILABLE);
			}
			e.goods = request.goods();
			if (e.status != Employee.Status.RESTING) {
				e.nextTime = now;
				e.status = Employee.Status.WORKING;
			}
			log(e, now, "explore_changed", e.goods, -1);
			return new Outcome(TradeResult.SUCCESS, 0, e.id);
		}
		boolean carrier = e.role == Employee.Role.CARRIER;
		if (carrier && e.phase != Employee.Phase.HOME) return new Outcome(TradeResult.STAFF_AWAY);
		TradeExpansionConfig.Staff c = config();
		Identifier goodsId = request.goods();
		boolean auto = carrier && Employee.AUTO.equals(goodsId);
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (!auto && (def == null || !regular(market, goodsId) || !Reputation.canSee(market, player.getUUID(), goodsId, now)
				|| (carrier ? !def.buy() || !def.sell() : !def.sell()))) {
			return new Outcome(TradeResult.NOT_AVAILABLE);
		}
		long destinationId = -1;
		boolean roam = carrier && request.destination() == Employee.ROAM; // v0.83
		if (roam) {
			destinationId = roamStart(player.level().getServer(), registry, market, goodsId, request,
					forecast(registry, player.getUUID(), e.id, now));
			if (destinationId < 0) return new Outcome(TradeResult.NOT_AVAILABLE);
		} else if (carrier) {
			Market destination = registry.get(request.destination());
			if (destination == null || destination.id() == market.id() || !linked(market, destination)
					|| MarketRegistry.linkedDistance(market, destination) > c.carrierMaxDistance || !auto && !regular(destination, goodsId)) {
				return new Outcome(TradeResult.NOT_AVAILABLE);
			}
			destinationId = destination.id();
		}
		InventoryUtil.Match newMatch = auto ? null : new InventoryUtil.Match(BuiltInRegistries.ITEM.getValue(def.item()), GoodsCatalog.patch(goodsId), false);
		int newUnit = auto ? 1 : Math.max(1, def.unit());
		int units = 0;
		if (!carrier) {
			units = Math.clamp(request.quantity(), 0, c.clerkCapacity);
			int held = InventoryUtil.count(player, newMatch, menu.sellSlot());
			if (goodsId.equals(e.goods)) held += e.stock * unit; // the old goods come back first
			if (held < units * newUnit) return new Outcome(TradeResult.INSUFFICIENT_ITEMS);
		}
		long returned = e.loaded() ? giveCargo(player, e, match, unit) : 0; // what does not fit is dropped
		e.stock = 0; // goods of a good no longer defined cannot be given back; they do not become the new good
		e.cargoCost = 0;
		e.goods = goodsId;
		e.destination = destinationId;
		e.roam = roam;
		e.marginWarned = false;
		if (carrier) {
			e.quantity = Math.clamp(request.quantity(), 1, c.carrierCapacity);
			e.buyLimit = Math.max(1, request.buyLimit());
		}
		e.sellLimit = Math.max(1, request.sellLimit());
		if (units > 0) {
			InventoryUtil.remove(player, newMatch, menu.sellSlot(), units * newUnit);
			e.stock = units;
		}
		e.tripCost = 0;
		e.tripRevenue = 0;
		e.phaseStart = now;
		e.nextTime = now;
		e.status = Employee.Status.WORKING;
		log(e, now, "changed", null, destinationId);
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} CHANGE {} #{} -> {}{}", player.getPlainTextName(), e.role.name().toLowerCase(java.util.Locale.ROOT), e.id, goodsId,
					carrier ? " -> market#" + destinationId : " x" + units * newUnit);
		}
		return new Outcome(TradeResult.SUCCESS, returned, e.id);
	}

	/**
	 * v1.11: gives a clerk an order of today's special {@code request.goods()} at its home market ({@code quantity} items
	 * at most {@code buyLimit} each), replacing its order of the same good; quantity 0 cancels that order. At most
	 * {@code staff.clerkOrders} orders. It looks at the market at once (the good may be a special today).
	 */
	private static Outcome order(Market market, Employee e, StaffRequestC2S request, long now) {
		if (e.role != Employee.Role.CLERK || e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
		Identifier goodsId = request.goods();
		Employee.Order existing = null;
		for (Employee.Order o : e.orders) if (o.goods.equals(goodsId)) existing = o;
		if (request.quantity() <= 0) {
			if (existing == null) return new Outcome(TradeResult.INVALID_REQUEST);
			e.orders.remove(existing);
			return new Outcome(TradeResult.SUCCESS, 0, e.id);
		}
		if (!orderable(market, goodsId, GoodsCatalog.get(goodsId))) return new Outcome(TradeResult.NOT_AVAILABLE);
		if (existing == null && e.orders.size() >= config().clerkOrders) return new Outcome(TradeResult.STAFF_LIMIT);
		int count = Math.clamp(request.quantity(), 1, config().clerkCapacity);
		long maxPrice = Math.max(1, request.buyLimit());
		if (existing != null) {
			existing.maxPrice = maxPrice;
			existing.remaining = count;
		} else {
			e.orders.add(new Employee.Order(goodsId, maxPrice, count));
		}
		if (!e.paused) e.nextTime = Math.min(e.nextTime, now);
		return new Outcome(TradeResult.SUCCESS, count, e.id);
	}

	/**
	 * Y-6 (v1.77): gives a clerk an order of shares of guild {@code request.goods()}: buys ({@code amount} 0) or sells (1)
	 * {@code quantity} shares while one costs at most / at least {@code buyLimit}. It replaces its order of the same guild
	 * and side; quantity 0 cancels that order. At most {@code staff.clerkStockOrders} orders, at a market with a bank.
	 */
	private static Outcome orderShares(Market market, Employee e, StaffRequestC2S request, long now) {
		if (e.role != Employee.Role.CLERK || e.quit()) return new Outcome(TradeResult.NOT_AVAILABLE);
		Identifier guild = request.goods();
		boolean sell = request.amount() == 1;
		Employee.ShareOrder existing = null;
		for (Employee.ShareOrder o : e.shareOrders) if (o.guild.equals(guild) && o.sell == sell) existing = o;
		if (request.quantity() <= 0) {
			if (existing == null) return new Outcome(TradeResult.INVALID_REQUEST);
			e.shareOrders.remove(existing);
			return new Outcome(TradeResult.SUCCESS, 0, e.id);
		}
		if (!StockService.available() || !BankService.hasBank(market) || RivalGuilds.get(guild) == null || config().clerkStockOrders <= 0) {
			return new Outcome(TradeResult.NOT_AVAILABLE);
		}
		if (existing == null && e.shareOrders.size() >= config().clerkStockOrders) return new Outcome(TradeResult.STAFF_LIMIT);
		int count = Math.clamp(request.quantity(), 1, Math.max(1, TradeExpansionConfig.get().stocks.maxSharesPerGuild));
		long price = Math.max(1, request.buyLimit());
		if (existing != null) {
			existing.price = price;
			existing.remaining = count;
		} else {
			e.shareOrders.add(new Employee.ShareOrder(guild, sell, price, count));
		}
		if (!e.paused) e.nextTime = Math.min(e.nextTime, now);
		return new Outcome(TradeResult.SUCCESS, count, e.id);
	}

	/**
	 * Gives the employee's goods to the player (an automatic carrier's goods by kind, then the return cargo, v0.54) and
	 * empties them. Goods of a good no longer defined stay with the employee. @return items given
	 */
	private static long giveCargo(ServerPlayer player, Employee e, InventoryUtil.Match match, int unit) {
		long items = 0;
		if (e.auto()) {
			items += giveLines(player, e.cargo);
			e.stock = 0;
			e.cargoCost = 0;
		} else if (e.stock > 0 && match != null && match.item() != Items.AIR) {
			items = (long) e.stock * unit;
			InventoryUtil.give(player, match, (int) items);
			e.stock = 0;
			e.cargoCost = 0;
		}
		items += giveLines(player, e.returnCargo);
		items += giveLines(player, e.bought); // v1.11: a clerk's bought goods, v1.83: a carrier's unsold return cargo
		items += giveFinds(player, e); // v1.61: an explorer's finds
		items += giveStacks(player, e.food); // v1.68: and its food
		return items;
	}

	/** Gives the goods of {@code lines} to the player and empties them. @return items given */
	private static long giveLines(ServerPlayer player, List<Employee.CargoLine> lines) {
		long items = 0;
		for (Employee.CargoLine line : lines) {
			GoodsDefinition d = GoodsCatalog.get(line.goods);
			if (d == null || line.units <= 0) continue;
			int n = line.units * Math.max(1, d.unit());
			InventoryUtil.give(player, new InventoryUtil.Match(BuiltInRegistries.ITEM.getValue(d.item()), GoodsCatalog.patch(line.goods), false), n);
			items += n;
		}
		lines.clear();
		return items;
	}
}
