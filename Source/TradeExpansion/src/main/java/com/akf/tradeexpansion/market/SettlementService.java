package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.AdvancementEvents;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.block.MarketStallBlockEntity;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.SettlementMath;
import com.akf.tradeexpansion.core.SettlerMath;
import com.akf.tradeexpansion.registry.ModItems;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * AD (v1.54): settlements. With a settlement permit a crafted stall may found a small market where nobody lives yet;
 * settlers come while there are free beds, sooner with finished buildings, and once the place meets
 * {@code market.newMarketRequires} it becomes an ordinary market. The distance to other markets (C-1) still applies.
 */
public final class SettlementService {
	private static int tickCounter;
	/** Settlements loaded at the last look: villagers may load a little after their chunk, so they are counted at the next. */
	private static final Set<Long> loaded = new HashSet<>();

	private SettlementService() {
	}

	private static TradeExpansionConfig.Settlement config() {
		return TradeExpansionConfig.get().settlement;
	}

	/** Whether settlements can be founded on this server (not where markets belong to villages only). */
	public static boolean available() {
		return config().enabled && TradeExpansionConfig.get().market.newMarketRequires != TradeExpansionConfig.NewMarketRequires.VILLAGE;
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> loaded.clear());
		SettlementSpots.register();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++tickCounter % ResidentService.CHECK_TICKS == 0) check(server, MarketRegistry.get(server), MarketClock.now(server.overworld()));
		});
	}

	// ---- founding

	/** Whether a stall of {@code player} refused for this reason may found a settlement (they carry a permit). */
	public static boolean canFound(ServerPlayer player, MarketRegistry.Rejection rejection) {
		return rejection == MarketRegistry.Rejection.NOT_A_SETTLEMENT && available() && permit(player) != null;
	}

	/** Whether the player carries a settlement permit. */
	public static boolean hasPermit(ServerPlayer player) {
		return permit(player) != null;
	}

	private static ItemStack permit(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i).is(ModItems.SETTLEMENT_PERMIT)) return inventory.getItem(i);
		}
		return null;
	}

	/**
	 * A crafted stall was refused a market because nobody lives there: founds a settlement with a permit of the player
	 * (one is used up in survival). Without one the player is told about permits.
	 *
	 * @return the new assignment, or {@code refused} itself
	 */
	public static MarketRegistry.Assignment tryFound(ServerPlayer player, ServerLevel level, MarketStallBlockEntity stall, MarketRegistry.Assignment refused) {
		if (refused.market() != null || refused.rejection() != MarketRegistry.Rejection.NOT_A_SETTLEMENT || !available()) return refused;
		ItemStack permit = permit(player);
		if (permit == null) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.settlement.permit_hint").withStyle(ChatFormatting.GRAY));
			return refused;
		}
		Market.Settlement settlement = new Market.Settlement(player.getUUID(), player.getPlainTextName(),
				ResidentService.day(MarketClock.now(level)), Long.MIN_VALUE, Long.MIN_VALUE);
		Market market = stall.foundSettlement(level, settlement);
		market.setNamer(player.getUUID()); // C-4
		if (!player.hasInfiniteMaterials()) permit.shrink(1);
		player.sendSystemMessage(Component.translatable(MarketFactory.usesVillagers(level)
				? "message.ak_trade_expansion.settlement.founded.no_beds" : "message.ak_trade_expansion.settlement.founded", requirement(level)).withStyle(ChatFormatting.GREEN));
		TradeExpansionConfig.logPlay("Settlement #{} of {} was founded at {} in {}", market.id(), settlement.name(), market.center().toShortString(),
				level.dimension().identifier());
		TradeAdvancements.event(player, AdvancementEvents.SETTLEMENT_FOUNDED);
		return new MarketRegistry.Assignment(market, null, refused.nearestDistance(), true);
	}

	/** Beds a market here needs, 0 when they do not count. */
	public static int minBeds(ServerLevel level) {
		SettlementMath.Requirement r = SettlementRule.requirement(TradeExpansionConfig.get().market);
		return MarketFactory.usesVillagers(level) || r.mode() == SettlementMath.Mode.VILLAGERS ? 0 : r.minBeds();
	}

	/** Villagers a market here needs, 0 when they do not count. */
	public static int minVillagers(ServerLevel level) {
		SettlementMath.Requirement r = SettlementRule.requirement(TradeExpansionConfig.get().market);
		return SettlementMath.needsVillagers(r.mode(), MarketFactory.usesVillagers(level)) ? r.minVillagers() : 0;
	}

	/** "3 beds and 3 villagers" */
	private static Component requirement(ServerLevel level) {
		int beds = minBeds(level);
		int villagers = minVillagers(level);
		return beds > 0 && villagers > 0 ? Component.translatable("message.ak_trade_expansion.settlement.need.both", beds, villagers)
				: beds > 0 ? Component.translatable("message.ak_trade_expansion.settlement.need.beds", beds)
				: Component.translatable("message.ak_trade_expansion.settlement.need.villagers", villagers);
	}

	/** Chance per day that a settler comes to {@code market}. */
	public static double chance(Market market) {
		return SettlerMath.chance(config().settlerChancePerDay, config().settlerChancePerFacility, market.completedFacilities());
	}

	// ---- growing

	/** Every {@link ResidentService#CHECK_TICKS}: the loaded settlements grow, the forgotten ones are given up. */
	public static void check(MinecraftServer server, MarketRegistry registry, long now) {
		Set<Long> before = Set.copyOf(loaded);
		loaded.clear();
		for (Market market : List.copyOf(registry.all())) {
			if (!market.isSettlement()) continue;
			if (abandoned(registry, market, now)) {
				giveUp(server, registry, market);
				continue;
			}
			ServerLevel level = server.getLevel(market.dimension());
			if (level == null || !level.isPositionEntityTicking(market.center())) continue;
			loaded.add(market.id());
			if (before.contains(market.id())) update(level, registry, market, now);
		}
	}

	/** One look at a loaded settlement: it becomes a market when enough people live there, or a settler may come. */
	public static void update(ServerLevel level, MarketRegistry registry, Market market, long now) {
		if (!market.isSettlement() || promote(level, registry, market, now) || !config().enabled) return;
		Market.Settlement s = market.settlement();
		long today = ResidentService.day(now);
		if (s.rolled() == today) return;
		boolean noBeds = MarketFactory.usesVillagers(level);
		long villagers = MarketFactory.countVillagers(level, market.center());
		int needed = SettlementRule.requirement(TradeExpansionConfig.get().market).minVillagers();
		if (!SettlerMath.room(noBeds, noBeds ? 0 : MarketFactory.countBeds(level, market.center()), villagers, needed)) return; // the day's chance is kept
		market.setSettlement(s.rolledOn(today));
		registry.setDirty();
		if (level.getRandom().nextDouble() >= chance(market)) return;
		if (ResidentService.arrive(level, market, market.center(), 1, Resident.Cause.SETTLER).isEmpty()) return;
		if (!TradeExpansionConfig.get().residents.enabled) { // otherwise told with the name
			ResidentService.tell(level, market, Component.translatable("message.ak_trade_expansion.settlement.settler", MarketNames.name(market))
					.withStyle(ChatFormatting.GREEN));
		}
		promote(level, registry, market, now);
	}

	/** Makes the settlement an ordinary market when it meets {@code market.newMarketRequires}. */
	private static boolean promote(ServerLevel level, MarketRegistry registry, Market market, long now) {
		if (SettlementRule.check(level, market.center()) != null) return false;
		Market.Settlement s = market.settlement();
		market.setSettlement(s.grownOn(ResidentService.day(now)));
		MarketFactory.resize(level, market, registry.linkedTo(level.dimension())); // the goods and level of a market
		if (config().growReputation > 0) Reputation.add(market, s.founder(), config().growReputation, now);
		registry.setDirty();
		TradeExpansion.LOGGER.info("Settlement #{} of {} became a market (level {}, {} goods)", market.id(), s.name(), market.level(), market.goods().size());
		ResidentService.tell(level, market, Component.translatable("message.ak_trade_expansion.settlement.grown", MarketNames.name(market),
				MarketNames.levelName(market)).withStyle(ChatFormatting.GOLD));
		ServerPlayer founder = level.getServer().getPlayerList().getPlayer(s.founder());
		if (founder != null) TradeAdvancements.event(founder, AdvancementEvents.SETTLEMENT_GROWN); // offline: when they open it next (checkMarket)
		return true;
	}

	// ---- giving up

	private static boolean abandoned(MarketRegistry registry, Market market, long now) {
		if (!market.residents().isEmpty() || !market.arrivals().isEmpty() || !market.facilities().isEmpty()) return false;
		long visited = market.lastVisit() == Long.MIN_VALUE ? Long.MIN_VALUE : ResidentService.day(market.lastVisit());
		return SettlerMath.abandoned(market.settlement().founded(), visited, ResidentService.day(now), config().abandonDays)
				&& registry.employees().stream().noneMatch(e -> e.home() == market.id());
	}

	private static void giveUp(MinecraftServer server, MarketRegistry registry, Market market) {
		Component name = MarketNames.name(market);
		registry.remove(market.id());
		TradeExpansion.LOGGER.info("Settlement #{} of {} was given up (nobody lives there or came by)", market.id(), market.settlement().name());
		ServerPlayer founder = server.getPlayerList().getPlayer(market.settlement().founder());
		if (founder != null) founder.sendSystemMessage(Component.translatable("message.ak_trade_expansion.settlement.given_up", name).withStyle(ChatFormatting.YELLOW));
	}
}
