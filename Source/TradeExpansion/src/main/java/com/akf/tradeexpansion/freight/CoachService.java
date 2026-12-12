package com.akf.tradeexpansion.freight;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankAccounts;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.core.FreightMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.TradeRoutes;
import com.akf.tradeexpansion.network.CoachRideC2S;
import com.akf.tradeexpansion.network.CoachS2C;
import com.akf.tradeexpansion.quest.Cargo;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The coach (design C-8): from a station block, a player rides to a market connected to this one by a trade route
 * (road or railway) that has a station, for a fare: {@code freight.coachBaseFare} + {@code coachFarePer100Blocks} per
 * 100 blocks between the centers (× {@code coachRailMultiplier} on a railway) + {@code coachCargoRate} of the value of
 * the goods carried. A player carrying a cargo crate cannot ride. The player arrives beside a station block of the
 * destination (or in front of its station building) at once.
 */
public final class CoachService {
	/** How far from the station block the player may be when riding (blocks). */
	private static final double REACH = 8.0;

	/** The station block a player opened the coach screen at (not saved). */
	private record Boarding(ResourceKey<Level> dimension, BlockPos pos) {
	}

	private static final Map<UUID, Boarding> BOARDING = new HashMap<>();
	/** Game time of each player's last ride (not saved). */
	private static final Map<UUID, Long> LAST_RIDE = new HashMap<>();

	private CoachService() {
	}

	public static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			BOARDING.remove(handler.getPlayer().getUUID());
			LAST_RIDE.remove(handler.getPlayer().getUUID());
		});
	}

	public static boolean enabled() {
		TradeExpansionConfig c = TradeExpansionConfig.get();
		return c.freight.coach && c.route.enabled;
	}

	/** A player used the station block at {@code pos}: open the coach screen. */
	public static void open(ServerPlayer player, ServerLevel level, BlockPos pos) {
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Market market = registry.nearestWithin(level.dimension(), pos, TradeExpansionConfig.get().distance.mergeRadius);
		if (market == null) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.station.no_market",
					(int) TradeExpansionConfig.get().distance.mergeRadius).withStyle(ChatFormatting.RED));
			return;
		}
		BOARDING.put(player.getUUID(), new Boarding(level.dimension(), pos.immutable()));
		ServerPlayNetworking.send(player, view(player, registry, market, true, false, TradeResult.SUCCESS));
	}

	/** The markets the coach from {@code market} goes to: on a trade route with it, with a station. */
	public static List<Market> destinations(MarketRegistry registry, Market market) {
		if (!enabled()) return List.of();
		List<Market> list = new ArrayList<>();
		for (Market other : TradeRoutes.partners(registry, market)) {
			if (other.dimension() == market.dimension() && Stations.has(other)) list.add(other);
		}
		list.sort(java.util.Comparator.comparingDouble(m -> distance(market, m)));
		return list;
	}

	static double distance(Market a, Market b) {
		return DistanceModel.horizontalDistance(a.center().getX(), a.center().getZ(), b.center().getX(), b.center().getZ());
	}

	/** The fare from {@code from} to {@code to} for a player carrying goods worth {@code cargoValue}. */
	public static long fare(MarketRegistry registry, Market from, Market to, long cargoValue) {
		TradeExpansionConfig.Freight c = TradeExpansionConfig.get().freight;
		boolean rail = registry.routes(from.dimension()).result().rail(from.id(), to.id());
		return FreightMath.distanceFare(distance(from, to), c.coachBaseFare, c.coachFarePer100Blocks, rail, c.coachRailMultiplier)
				+ FreightMath.cargoFare(cargoValue, c.coachCargoRate);
	}

	private static CoachS2C view(ServerPlayer player, MarketRegistry registry, Market market, boolean open, boolean close, TradeResult result) {
		long cargo = cargoValue(player, market);
		List<CoachS2C.Destination> list = new ArrayList<>();
		for (Market other : destinations(registry, market)) {
			list.add(new CoachS2C.Destination(other.id(), MarketNames.name(other), other.center().getX() - market.center().getX(),
					other.center().getZ() - market.center().getZ(), (int) Math.round(distance(market, other)),
					registry.routes(market.dimension()).result().rail(market.id(), other.id()), fare(registry, market, other, cargo)));
		}
		return new CoachS2C(open, close, result, market.id(), MarketNames.name(market), list, cargo,
				FreightMath.cargoFare(cargo, TradeExpansionConfig.get().freight.coachCargoRate), carriesCrate(player), cooldownLeft(player),
				BankService.hasValidCard(player));
	}

	private static int cooldownLeft(ServerPlayer player) {
		Long last = LAST_RIDE.get(player.getUUID());
		if (last == null) return 0;
		long left = last + TradeExpansionConfig.get().freight.coachCooldownSeconds * 20L - player.level().getGameTime();
		return left <= 0 ? 0 : (int) Math.ceil(left / 20.0);
	}

	/** The coach screen asks to ride. */
	public static void ride(ServerPlayer player, CoachRideC2S request) {
		Boarding boarding = BOARDING.get(player.getUUID());
		ServerLevel level = player.level();
		if (boarding == null || boarding.dimension() != level.dimension()) return;
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Market market = registry.nearestWithin(level.dimension(), boarding.pos(), TradeExpansionConfig.get().distance.mergeRadius);
		if (market == null) return;
		TradeResult result = tryRide(player, level, registry, market, boarding, request);
		if (result == TradeResult.SUCCESS) {
			BOARDING.remove(player.getUUID());
			BankService.sendAccount(player);
			return;
		}
		ServerPlayNetworking.send(player, view(player, registry, market, false, false, result));
		BankService.sendAccount(player);
	}

	private static TradeResult tryRide(ServerPlayer player, ServerLevel level, MarketRegistry registry, Market market, Boarding boarding,
			CoachRideC2S request) {
		if (!enabled()) return TradeResult.NOT_AVAILABLE;
		if (!level.getBlockState(boarding.pos()).is(ModBlocks.STATION)
				|| player.position().distanceToSqr(Vec3.atCenterOf(boarding.pos())) > REACH * REACH) {
			return TradeResult.TOO_FAR;
		}
		Market destination = null;
		for (Market m : destinations(registry, market)) {
			if (m.id() == request.destination()) destination = m;
		}
		if (destination == null) return TradeResult.NOT_AVAILABLE;
		if (player.isPassenger()) return TradeResult.RIDING;
		if (carriesCrate(player)) return TradeResult.CARRYING_CARGO;
		if (cooldownLeft(player) > 0) return TradeResult.COOLDOWN;
		if (request.useCard() && !BankService.hasValidCard(player)) return TradeResult.CARD_INVALID;
		long fare = fare(registry, market, destination, cargoValue(player, market));
		if (fare != request.expectedFare()) return TradeResult.PRICE_CHANGED;
		ServerLevel target = level.getServer().getLevel(destination.dimension());
		if (target == null) return TradeResult.NOT_AVAILABLE;
		BankAccounts bank = BankService.accounts(player);
		long charge = request.useCard() ? BankService.cardCharge(market, fare) : fare;
		boolean affordable = request.useCard() ? bank.balance(player.getUUID()) >= charge : WalletService.canPay(player, fare);
		if (!affordable) return TradeResult.INSUFFICIENT_FUNDS;
		Vec3 arrival = Stations.arrival(target, destination); // loads the destination's chunks
		if (arrival == null) return TradeResult.NO_ARRIVAL;

		if (request.useCard()) {
			bank.add(player.getUUID(), -charge);
		} else {
			WalletService.give(player, WalletService.take(player, fare));
		}
		ServerPlayNetworking.send(player, new CoachS2C(false, true, TradeResult.SUCCESS, market.id(), MarketNames.name(market), List.of(), 0, 0,
				false, 0, false));
		level.playSound(null, player.blockPosition(), SoundEvents.HORSE_GALLOP, SoundSource.PLAYERS, 0.8f, 1.0f);
		player.teleportTo(target, arrival.x, arrival.y, arrival.z, Set.of(), player.getYRot(), player.getXRot(), true);
		player.resetFallDistance();
		LAST_RIDE.put(player.getUUID(), target.getGameTime());
		target.playSound(null, player.blockPosition(), SoundEvents.HORSE_GALLOP, SoundSource.PLAYERS, 0.8f, 1.2f);
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.coach.arrived", MarketNames.name(destination),
				CoinItem.formatCopper(fare)).withStyle(ChatFormatting.GREEN));
		if (TradeExpansionConfig.get().log.trades) {
			TradeExpansion.LOGGER.info("{} COACH market#{} -> market#{} fare={}{}", player.getPlainTextName(), market.id(), destination.id(),
					CoinItem.formatCopper(fare), request.useCard() ? " (card)" : "");
		}
		return TradeResult.SUCCESS;
	}

	// ---- what the player carries

	/** Every stack the player carries: the inventory (armor and offhand too) and what is inside shulker boxes and bundles. */
	private static Stream<ItemStack> carried(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		List<ItemStack> list = new ArrayList<>();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.isEmpty()) continue;
			list.add(stack);
			addInside(stack, list, 0);
		}
		return list.stream();
	}

	private static void addInside(ItemStack stack, List<ItemStack> list, int depth) {
		if (depth > 2) return;
		ItemContainerContents container = stack.get(DataComponents.CONTAINER);
		if (container != null) {
			container.nonEmptyItemCopyStream().forEach(inner -> {
				list.add(inner);
				addInside(inner, list, depth + 1);
			});
		}
		BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		if (bundle != null) {
			bundle.itemCopies().forEach(inner -> {
				if (inner.isEmpty()) return;
				list.add(inner);
				addInside(inner, list, depth + 1);
			});
		}
	}

	public static boolean carriesCrate(ServerPlayer player) {
		return carried(player).anyMatch(stack -> Cargo.of(stack) != null);
	}

	/**
	 * Value of the goods the player carries (copper): each stack that counts as a goods, at its base price at
	 * {@code market} (or the goods definition's, times price.globalMultiplier, where the market does not trade it).
	 */
	public static long cargoValue(ServerPlayer player, Market market) {
		record Entry(Identifier id, GoodsDefinition def, InventoryUtil.Match match) {
		}
		List<Entry> goods = new ArrayList<>();
		GoodsCatalog.all().forEach((id, def) -> {
			if (def.autoAdd().isEmpty()) goods.add(new Entry(id, def, GoodsCatalog.match(id))); // not the coins (emerald coins etc.)
		});
		double value = 0;
		for (ItemStack stack : carried(player).toList()) {
			for (Entry e : goods) {
				double ratio = e.match().ratio(stack);
				if (ratio < 0) continue;
				GoodParams p = market.params(e.id());
				double base = p != null ? p.basePrice() : e.def().basePrice() * TradeExpansionConfig.get().price.globalMultiplier;
				value += ratio * base * stack.getCount() / Math.max(1, e.def().unit());
				break;
			}
		}
		return (long) Math.ceil(value - 1e-9);
	}
}
