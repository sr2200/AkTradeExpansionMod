package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.event.EventService;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.registry.ModItems;
import com.mojang.datafixers.util.Pair;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * AB-22 (v1.71): expeditions to the resource worlds of AK Spare Earth. Markets ask to explore a structure there, finding
 * one for the first time in a generation pays, and a permit takes its holder there for longer.
 */
public final class ExpeditionService {
	/** Finds one player's return puts on the boards at most (the latest ones). */
	private static final int NEWS_PER_RETURN = 3;
	/** A permit whose journey has not ended after this many ticks may be used again. */
	private static final int JOURNEY_TIMEOUT = 20 * 60;

	/** Players on their way with a permit, and the server tick they set out. */
	private static final Map<UUID, Integer> JOURNEYS = new HashMap<>();

	private ExpeditionService() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> JOURNEYS.clear());
	}

	// ---- the requests ----

	private record Goal(Expeditions.World world, Holder<Structure> structure) {
	}

	/** A request to explore a structure of a resource world; {@code null} when there is none to ask for. */
	static Request create(ServerLevel level, Market market, Random random, long now) {
		// A world without structures has none in its resource worlds either.
		return level.structureManager().shouldGenerateStructures() ? post(level, market, random, now) : null;
	}

	/** {@link #create} whatever the world's setting for structures (the in-game tests, whose world has none). */
	public static Request post(ServerLevel level, Market market, Random random, long now) {
		Expeditions.Bridge bridge = Expeditions.bridge();
		if (bridge == null) return null;
		MinecraftServer server = level.getServer();
		List<Goal> goals = new ArrayList<>();
		for (Expeditions.Kind kind : Expeditions.Kind.values()) {
			Expeditions.World world = bridge.world(server, kind).filter(Expeditions.World::enabled).orElse(null);
			if (world == null) continue;
			// Before it is made, the normal dimension tells what it will have.
			ServerLevel like = world.open() ? server.getLevel(world.dimension()) : null;
			if (like == null) like = server.getLevel(kind.base());
			if (like == null) continue;
			for (Holder<Structure> s : AdventureService.structures(like, config().expeditionStructures)) goals.add(new Goal(world, s));
		}
		// Not twice the same at one market
		goals.removeIf(g -> market.requests().stream().anyMatch(r -> isExpedition(r) && g.structure().is(r.goods())
				&& r.adventure().get().dimension().equals(Optional.of(g.world().dimension().identifier()))));
		if (goals.isEmpty()) return null;
		Goal goal = goals.get(random.nextInt(goals.size()));
		Identifier id = goal.structure().unwrapKey().map(ResourceKey::identifier).orElse(null);
		if (id == null) return null;
		ServerLevel open = goal.world().open() ? server.getLevel(goal.world().dimension()) : null;
		if (open != null) { // the present world must have one within its border
			if (!AdventureService.takeSearch(now)) return null;
			if (find(open, goal.structure(), BlockPos.containing(open.getWorldBorder().getCenterX(), 0, open.getWorldBorder().getCenterZ())) == null) return null;
		}
		long reward = (long) Math.ceil(config().expeditionReward);
		if (reward <= 0) return null;
		int difficulty = AdventureMath.difficulty(reward, TradeExpansionConfig.get().quest.difficultyThresholds.stream().mapToInt(Integer::intValue).toArray());
		TradeExpansion.LOGGER.info("Market #{} posts an expedition request: {} in {} (reward {})", market.id(), id, goal.world().dimension().identifier(),
				CoinItem.formatCopper(reward));
		return Request.adventure(market.takeRequestId(), id, 1, reward, now + Math.round(config().durationDays * PriceModel.TICKS_PER_DAY), difficulty,
				Request.Adventure.expedition(market.center(), goal.world().dimension().identifier()));
	}

	static boolean isExpedition(Request request) {
		return request.adventure().map(a -> a.kind() == Request.Adventure.Kind.EXPEDITION).orElse(false);
	}

	/** The nearest such structure within the world border, or {@code null}. */
	private static BlockPos find(ServerLevel level, Holder<Structure> structure, BlockPos from) {
		try {
			Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure),
					from, config().searchRadiusChunks, false);
			return found == null || !level.getWorldBorder().isWithinBounds(found.getFirst()) ? null : found.getFirst();
		} catch (RuntimeException e) {
			TradeExpansion.LOGGER.warn("Structure search in {} failed: {}", level.dimension().identifier(), e.toString());
			return null;
		}
	}

	// ---- in the resource worlds ----

	/** Called about once a second: who is where in the resource worlds, and who came back to a market. */
	public static void tick(MinecraftServer server) {
		ExpeditionCamp.tick(server); // AB-24: also takes away camps when the mod is gone
		RecoveryService.tick(server); // AB-25
		if (!Expeditions.available()) return;
		ExpeditionData data = ExpeditionData.get(server);
		for (Expeditions.Kind kind : Expeditions.Kind.values()) {
			Expeditions.bridge().world(server, kind).filter(Expeditions.World::open).ifPresent(world -> theme(server, world, data));
		}
		boolean searched = false;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) continue;
			Expeditions.World world = Expeditions.worldOf(server, player.level().dimension()).orElse(null);
			if (world == null) {
				if (data.hasNews(player.getUUID())) tell(player, data);
				continue;
			}
			look(player, world, data);
			if (!searched) searched = giveMap(player, world, data); // one search a second at most
		}
	}

	/**
	 * AB-23 (v1.72): a generation with a theme starts its market event ({@code theme_<name>}, V-1) once, around a market the
	 * players visited lately. Those in the resource world are told too; the others hear of it as of any event.
	 */
	private static void theme(MinecraftServer server, Expeditions.World world, ExpeditionData data) {
		if (!data.addTheme(world.dimension().identifier().toString(), world.generation())) return;
		if (!config().expeditionThemeEvents || !TradeExpansionConfig.get().events.enabled) return;
		Identifier id = Identifier.tryBuild(TradeExpansion.MOD_ID, "theme_" + world.theme());
		if (id == null || MarketEvents.get(id) == null) return; // "normal", or a theme unknown here
		MarketRegistry registry = MarketRegistry.get(server);
		MarketEvent event = EventService.startNow(server.overworld(), registry, id, null, MarketClock.now(server.overworld()));
		if (event == null) return; // no market deals in its goods yet
		TradeExpansion.LOGGER.info("The theme {} of {} generation {} starts a market event at #{}", world.theme(), world.dimension().identifier(),
				world.generation(), event.market());
		EventService.announce(server, registry, event, false);
		Market center = registry.get(event.market());
		ServerLevel level = server.getLevel(world.dimension());
		if (level == null || center == null || !TradeExpansionConfig.get().events.notifyChat) return;
		for (ServerPlayer player : level.players()) player.sendSystemMessage(EventService.message(event, center, false));
	}

	/** The structures {@code player} stands in: finds, and requests done. */
	private static void look(ServerPlayer player, Expeditions.World world, ExpeditionData data) {
		ServerLevel level = player.level();
		for (Holder<Structure> structure : AdventureService.structures(level, wanted(player, world))) {
			var start = level.structureManager().getStructureAt(player.blockPosition(), structure.value());
			if (start == null || start.getPieces().isEmpty()) continue;
			structure.unwrapKey().ifPresent(key -> entered(player, world, key.identifier(), data));
		}
	}

	/** The structures that count as finds, and those of the requests {@code player} accepted. */
	private static List<String> wanted(ServerPlayer player, Expeditions.World world) {
		List<String> ids = new ArrayList<>(config().expeditionStructures);
		forRequests(player, world, (market, i) -> {
			String id = market.requests().get(i).goods().toString();
			if (!ids.contains(id)) ids.add(id);
			return false;
		});
		return ids;
	}

	private interface RequestAction {
		/** @return {@code true} to stop */
		boolean run(Market market, int index);
	}

	/** The expedition requests to {@code world} that {@code player} accepted and has not done yet. */
	private static void forRequests(ServerPlayer player, Expeditions.World world, RequestAction action) {
		long now = MarketClock.now(player.level());
		Optional<Identifier> dimension = Optional.of(world.dimension().identifier());
		for (Market market : MarketRegistry.get(player.level().getServer()).all()) {
			for (int i = 0; i < market.requests().size(); i++) {
				Request r = market.requests().get(i);
				if (!isExpedition(r) || r.deadline() < now || !r.accepted().contains(player.getUUID())) continue;
				Request.Adventure a = r.adventure().get();
				if (a.done().contains(player.getUUID()) || !a.dimension().equals(dimension)) continue;
				if (action.run(market, i)) return;
			}
		}
	}

	/** {@code player} is in a {@code structure} of {@code world} (public for the in-game tests). */
	public static void entered(ServerPlayer player, Expeditions.World world, Identifier structure, ExpeditionData data) {
		forRequests(player, world, (market, i) -> {
			Request r = market.requests().get(i);
			if (!r.goods().equals(structure)) return false;
			market.requests().set(i, r.withAdventure(r.adventure().get().markDone(player.getUUID())));
			MarketRegistry.get(player.level().getServer()).setDirty();
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.adventure.explored", AdventureNames.structure(structure),
					MarketNames.name(market)).withStyle(ChatFormatting.GREEN));
			return false;
		});
		String dimension = world.dimension().identifier().toString();
		if (!config().expeditionStructures.contains(structure.toString()) || data.found(dimension, world.generation(), structure, player.getUUID())) return;
		boolean first = data.addFound(dimension, world.generation(), structure, player.getUUID());
		if (first) data.addNews(new ExpeditionData.News(player.getUUID(), structure, world.generation()));
		long reward = MarketMenu.creativeBlocked(player) ? 0 : (long) Math.ceil(config().expeditionDiscoveryReward
				* ("ruins".equals(world.theme()) ? config().expeditionRuinsMultiplier : 1));
		if (reward > 0) Payments.receive(player, reward, false);
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.expedition.found", AdventureNames.dimension(world.dimension().identifier()),
				world.generation(), AdventureNames.structure(structure), CoinItem.formatCopper(reward)).withStyle(ChatFormatting.GOLD));
		TradeExpansion.LOGGER.info("{} found {} in {} generation {} (reward {})", player.getPlainTextName(), structure, dimension, world.generation(),
				CoinItem.formatCopper(reward));
	}

	/**
	 * A map to the structure of a request {@code player} accepted, once for each generation (it lies elsewhere in the
	 * next); or the news that this one has none near.
	 *
	 * @return whether a search was made
	 */
	private static boolean giveMap(ServerPlayer player, Expeditions.World world, ExpeditionData data) {
		boolean[] searched = {false};
		String dimension = world.dimension().identifier().toString();
		forRequests(player, world, (market, i) -> {
			Request r = market.requests().get(i);
			String key = player.getUUID() + "/" + market.id() + "/" + r.id();
			if (data.hasMap(dimension, world.generation(), key)) return false;
			data.addMap(dimension, world.generation(), key);
			ServerLevel level = player.level();
			List<Holder<Structure>> structures = AdventureService.structures(level, List.of(r.goods().toString()));
			BlockPos target = structures.isEmpty() ? null : find(level, structures.getFirst(), player.blockPosition());
			searched[0] = true;
			Component name = AdventureNames.structure(r.goods());
			if (target == null) {
				player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.expedition.none", name).withStyle(ChatFormatting.YELLOW));
				return true;
			}
			AdventureService.give(player, AdventureService.map(level, target, MapDecorationTypes.TARGET_X,
					Component.translatable("item.ak_trade_expansion.expedition_map", world.generation(), name)));
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.expedition.map", name).withStyle(ChatFormatting.GREEN));
			return true;
		});
		return searched[0];
	}

	/** {@code player} came back near a market: their finds are news on its boards (AB-5). */
	private static void tell(ServerPlayer player, ExpeditionData data) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market market = registry.nearestWithin(player.level().dimension(), player.blockPosition(), TradeExpansionConfig.get().market.levelRadius);
		if (market == null) return;
		List<ExpeditionData.News> news = data.takeNews(player.getUUID());
		long day = AdventureService.day(MarketClock.now(player.level()));
		for (ExpeditionData.News n : news.subList(Math.max(0, news.size() - NEWS_PER_RETURN), news.size())) {
			AdventureService.addFeat(market, new Feat(Feat.Kind.EXPEDITION, player.getPlainTextName(), day, Optional.of(n.structure()), (int) n.generation()));
		}
		registry.setDirty();
	}

	// ---- the permit ----

	/**
	 * {@code player} uses an expedition permit: outside it takes them to the resource world ({@code kind}) with more time to
	 * stay, inside it lets them stay longer. The permit is used up only when that worked.
	 */
	public static void usePermit(ServerPlayer player, Expeditions.Kind kind) {
		Expeditions.Bridge bridge = Expeditions.bridge();
		if (bridge == null) {
			player.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.expedition.unavailable"));
			return;
		}
		MinecraftServer server = player.level().getServer();
		Duration time = Duration.ofMinutes(config().expeditionPermitMinutes);
		if (bridge.isResourceLevel(player.level().dimension())) {
			Expeditions.World here = Expeditions.worldOf(server, player.level().dimension()).orElse(null);
			if (here == null || time.isZero() || !bridge.extendStay(player, here.kind(), time)) {
				player.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.expedition.no_limit"));
				return;
			}
			usedUp(player);
			TradeExpansionConfig.logPlay("{} PERMIT stays longer in {} generation {}", player.getPlainTextName(), here.dimension().identifier(), here.generation());
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.expedition.extended", config().expeditionPermitMinutes)
					.withStyle(ChatFormatting.GREEN));
			return;
		}
		Integer since = JOURNEYS.get(player.getUUID());
		if (since != null && server.getTickCount() - since < JOURNEY_TIMEOUT) return;
		UUID uuid = player.getUUID();
		JOURNEYS.put(uuid, server.getTickCount());
		bridge.enter(player, kind, time).whenComplete((entered, error) -> {
			JOURNEYS.remove(uuid);
			if (error != null) TradeExpansion.LOGGER.warn("The expedition of {} failed", player.getPlainTextName(), error);
			if (error != null || !entered) return;
			TradeExpansionConfig.logPlay("{} PERMIT enters the resource world ({})", player.getPlainTextName(), kind);
			ServerPlayer now = server.getPlayerList().getPlayer(uuid);
			// Dropped or put away on the way: the extra time is taken back.
			if (now != null && !usedUp(now)) bridge.extendStay(now, kind, time.negated());
		});
	}

	/** Takes one permit from the player (none from a creative one); false when they have none. */
	private static boolean usedUp(ServerPlayer player) {
		if (player.hasInfiniteMaterials()) return true;
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.is(ModItems.EXPEDITION_PERMIT)) continue;
			stack.shrink(1);
			return true;
		}
		return false;
	}
}
