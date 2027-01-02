package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.RailMath;
import com.akf.tradeexpansion.core.RouteMath;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.freight.FreightService;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Railways (design C-6, v1.04): a minecart that runs from a station of one market to a station of another market of
 * the same dimension makes a railway route between them ({@link MarketRegistry#recordRailway}). The tracks are never
 * looked at: only the cart passing the two stations, fast enough ({@code route.railMinSpeed}). A railway lasts while
 * carts keep running it and fades away when they stop ({@code route.railFadeDays} / {@code route.railExpireDays}).
 * <p>
 * Stations: a completed station building (N-4; its whole site) and the station block ({@code StationBlock}) placed
 * within a market. Counted carts: one a player rides, and a chest minecart.
 */
public final class RailService {
	/** How often stations look for carts (ticks); a cart at full speed (8 blocks/s) moves 2 blocks in this time. */
	public static final int SCAN_INTERVAL = 5;
	/** How often railways that are gone are forgotten (ticks). */
	private static final int PRUNE_INTERVAL = 1200;

	/** The station a cart last passed: the market, and the game time it was there. */
	public record Departure(long market, long gameTime) {
		static final Codec<Departure> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("market").forGetter(Departure::market),
				Codec.LONG.fieldOf("game_time").forGetter(Departure::gameTime)
		).apply(i, Departure::new));
	}

	/** Saved with the cart, so a run survives the cart's chunk being unloaded and the world being reopened. */
	public static final AttachmentType<Departure> DEPARTURE = AttachmentRegistry.create(TradeExpansion.id("rail_departure"),
			builder -> builder.persistent(Departure.CODEC));

	/** What passing a station did (for messages and the tests). */
	public enum Outcome {
		/** Not a counted cart, routes off, or the station is in no market. */
		IGNORED,
		/** The cart left this market (or is still at its station). */
		DEPARTED,
		/** A new railway. */
		OPENED,
		/** A railway that was there: run again (back to full strength). */
		RENEWED,
		/** The railway was recorded, but one of the markets has as many routes as it may have. */
		OVER_LIMIT,
		/** The run took too long to count (route.railMinSpeed). */
		TOO_SLOW
	}

	private RailService() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RailService::tick);
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (!TradeExpansionConfig.get().route.enabled) return;
		MarketRegistry registry = MarketRegistry.get(server);
		if (tick % PRUNE_INTERVAL == 0) {
			long now = MarketClock.now(server.overworld());
			registry.pruneRailways(now, (long) TradeExpansionConfig.get().route.railExpireDays * PriceModel.TICKS_PER_DAY);
			tellRiders(server, registry, now);
		}
		if (tick % SCAN_INTERVAL != 0) return;
		for (ServerLevel level : server.getAllLevels()) scanBuildings(level, registry);
	}

	/**
	 * v2.41: tells the player who last rode a railway (everyone online when nobody is known) that it has begun to weaken
	 * and that it is gone. A rider who is away is told after joining again.
	 */
	public static void tellRiders(MinecraftServer server, MarketRegistry registry, long now) {
		TradeExpansionConfig.Route config = TradeExpansionConfig.get().route;
		registry.tellRailways(now, (long) config.railFadeDays * PriceModel.TICKS_PER_DAY, (route, state) -> {
			Market a = registry.get(route.a()), b = registry.get(route.b());
			if (a == null || b == null) return true;
			List<ServerPlayer> players = state.rider().map(id -> java.util.Optional.ofNullable(server.getPlayerList().getPlayer(id)).stream().toList())
					.orElseGet(() -> List.copyOf(server.getPlayerList().getPlayers()));
			if (players.isEmpty()) return false;
			Component pair = Component.translatable("message.ak_trade_expansion.route.pair", MarketNames.name(a), MarketNames.name(b));
			Component message = state.gone()
					? Component.translatable("message.ak_trade_expansion.station.gone", pair).withStyle(ChatFormatting.RED)
					: Component.translatable("message.ak_trade_expansion.station.weakens", pair,
							RailMath.daysLeft(TradeRoutes.ageDays(state.lastRun(), now), config.railExpireDays)).withStyle(ChatFormatting.YELLOW);
			for (ServerPlayer p : players) p.sendSystemMessage(message);
			if (!state.gone()) TradeExpansionConfig.logPlay("RAILWAY WEAKENS market#{} - market#{}", a.id(), b.id());
			return true;
		});
	}

	/** Station buildings of the level's markets: carts on their sites. */
	public static void scanBuildings(ServerLevel level, MarketRegistry registry) {
		for (Market market : registry.inDimension(level.dimension())) {
			for (Facility f : market.facilities().values()) {
				if (f.kind() != FacilityKind.STATION || !f.complete()) continue;
				BoundingBox box = f.box();
				if (!level.isLoaded(box.getCenter())) continue;
				AABB area = AABB.of(box).inflate(1);
				for (AbstractMinecart cart : level.getEntitiesOfClass(AbstractMinecart.class, area, RailService::counted)) {
					pass(level, cart, market);
				}
			}
		}
	}

	/** A station block at {@code pos}: carts beside it (two blocks to each side, the rail beside it or under it). */
	public static void scanBlock(ServerLevel level, BlockPos pos) {
		if (!TradeExpansionConfig.get().route.enabled) return;
		List<AbstractMinecart> carts = level.getEntitiesOfClass(AbstractMinecart.class,
				new AABB(pos).inflate(2, 1, 2).expandTowards(0, 1, 0), RailService::counted);
		if (carts.isEmpty()) return;
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Market market = registry.nearestWithin(level.dimension(), pos, TradeExpansionConfig.get().distance.mergeRadius);
		if (market == null) return;
		for (AbstractMinecart cart : carts) pass(level, cart, market);
	}

	/** A cart that counts: one a player rides, or a chest minecart. */
	public static boolean counted(Entity entity) {
		if (!(entity instanceof AbstractMinecart cart) || !cart.isAlive()) return false;
		if (cart instanceof MinecartChest) return true;
		for (Entity passenger : cart.getPassengers()) if (passenger instanceof ServerPlayer) return true;
		return false;
	}

	/** The cart is at a station of {@code market}. */
	public static Outcome pass(ServerLevel level, AbstractMinecart cart, Market market) {
		if (!TradeExpansionConfig.get().route.enabled || !counted(cart)) return Outcome.IGNORED;
		long gameTime = level.getGameTime();
		Departure before = cart.getAttached(DEPARTURE);
		if (cart instanceof MinecartChest) FreightService.atStation(level, cart, market, before); // C-7: waybills
		cart.setAttached(DEPARTURE, new Departure(market.id(), gameTime));
		if (before == null || before.market() == market.id()) {
			if (before == null) tell(cart, Component.translatable("message.ak_trade_expansion.station.departed", MarketNames.name(market)), true);
			return Outcome.DEPARTED;
		}
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Market from = registry.get(before.market());
		if (from == null || from.dimension() != market.dimension()) {
			tell(cart, Component.translatable("message.ak_trade_expansion.station.departed", MarketNames.name(market)), true);
			return Outcome.DEPARTED;
		}
		TradeExpansionConfig.Route config = TradeExpansionConfig.get().route;
		double distance = DistanceModel.horizontalDistance(from.center().getX(), from.center().getZ(), market.center().getX(), market.center().getZ());
		long ticks = gameTime - before.gameTime();
		if (!RailMath.counts(distance, ticks, config.railMinSpeed)) {
			tell(cart, Component.translatable("message.ak_trade_expansion.station.too_slow", MarketNames.name(from), MarketNames.name(market),
					RailMath.maxTicks(distance, config.railMinSpeed) / 20).withStyle(ChatFormatting.GRAY), true);
			return Outcome.TOO_SLOW;
		}
		long now = MarketClock.now(level);
		Long lastRun = registry.lastRailRun(market.dimension(), from.id(), market.id());
		boolean opened = registry.recordRailway(market.dimension(), from.id(), market.id(), now,
				cart.getPassengers().stream().filter(ServerPlayer.class::isInstance).map(Entity::getUUID).findFirst().orElse(null));
		RouteMath.Result result = registry.routes(market.dimension()).result();
		Component pair = Component.translatable("message.ak_trade_expansion.route.pair", MarketNames.name(from), MarketNames.name(market));
		if (!result.rail(from.id(), market.id())) {
			tell(cart, Component.translatable("message.ak_trade_expansion.station.blocked", pair,
					Math.min(TradeRoutes.maxRoutes(from), TradeRoutes.maxRoutes(market))).withStyle(ChatFormatting.RED), false);
			return Outcome.OVER_LIMIT;
		}
		for (Entity passenger : cart.getPassengers()) {
			if (passenger instanceof ServerPlayer p) TradeAdvancements.onRoute(p, registry, from, market, true); // R (v1.06)
		}
		String percent = String.valueOf(Math.round(TradeRoutes.routeWeight(registry, from, market, now) * 100));
		if (opened) {
			tell(cart, Component.translatable("message.ak_trade_expansion.station.opened", pair, percent).withStyle(ChatFormatting.GREEN), false);
			TradeExpansion.LOGGER.info("Railway opened between market #{} and #{} in {}", from.id(), market.id(), market.dimension().identifier());
			return Outcome.OPENED;
		}
		logRenewed(from, market, lastRun, now, config);
		tell(cart, Component.translatable("message.ak_trade_expansion.station.renewed", pair, percent, config.railExpireDays)
				.withStyle(ChatFormatting.GREEN), true);
		return Outcome.RENEWED;
	}

	/** For the play log: a railway run again. Carts that run all day are left out unless it had begun to weaken. */
	private static void logRenewed(Market from, Market to, @Nullable Long lastRun, long now, TradeExpansionConfig.Route config) {
		if (lastRun == null) return;
		double days = Math.max(0, now - lastRun) / (double) PriceModel.TICKS_PER_DAY;
		boolean weakened = RailMath.fading(days, config.railFadeDays);
		if (days < 1 && !weakened) return;
		TradeExpansionConfig.logPlay("RAILWAY RENEWED market#{} - market#{} after {} days{}", Math.min(from.id(), to.id()),
				Math.max(from.id(), to.id()), String.format(Locale.ROOT, "%.1f", days), weakened ? " (weakened)" : "");
	}

	/** To the players riding the cart (chat, or above the hotbar). */
	private static void tell(AbstractMinecart cart, Component message, boolean actionBar) {
		List<ServerPlayer> riders = new ArrayList<>();
		for (Entity passenger : cart.getPassengers()) if (passenger instanceof ServerPlayer p) riders.add(p);
		for (ServerPlayer p : riders) {
			if (actionBar) p.sendOverlayMessage(message);
			else p.sendSystemMessage(message);
		}
	}
}
