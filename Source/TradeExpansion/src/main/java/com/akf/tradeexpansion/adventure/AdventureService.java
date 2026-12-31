package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.TargetHistory;
import com.akf.tradeexpansion.development.Development;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketOrigin;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.quest.Request;
import com.mojang.datafixers.util.Pair;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Adventures (design AB, v1.35): bounty and exploration requests (AB-2), a reward for defending a village from a raid
 * (AB-3), and for finding a village (AB-4). What players did is news on the boards (AB-5).
 */
public final class AdventureService {
	/** AB-5: feats stay on the boards this many days. */
	public static final int NEWS_DAYS = 3;
	/** AB-2: players are checked for entering an exploration target this often (ticks). */
	private static final int CHECK_INTERVAL = 20;
	/** AB-2: an exploration target is checked only this close (blocks, horizontally). */
	private static final double CHECK_RANGE = 256;
	/** AB-3: a raid counts for the nearest market this far from its center (× market.levelRadius). */
	private static final double RAID_RANGE_FACTOR = 2.0;

	/** AB-2: structure searches made on the current day of the market clock (whole server). */
	private static long searchDay = Long.MIN_VALUE;
	private static int searchesToday;

	private AdventureService() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	/** Day of the market clock. */
	public static long day(long now) {
		return Math.floorDiv(now, PriceModel.TICKS_PER_DAY);
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> EscortService.allowDamage(entity, source)); // AB-17 (v2.16)
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Raider && source.getEntity() instanceof ServerPlayer player) onRaiderKilled(player, entity.blockPosition());
			if (entity.entityTags().contains(EscortService.TAG)) EscortService.onTraderDied(entity, source); // AB-17
			EscortService.logFight(entity, source);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_INTERVAL == 0) {
				checkExplorers(server);
				EscortService.tick(server); // AB-17 (v1.58)
				CaravanService.tick(server); // AB-18 (v1.58)
				ExpeditionService.tick(server); // AB-22 (v1.71)
			}
		});
	}

	// ---- AB-2: bounty and exploration requests ----

	/** AB-2: adventure requests in {@code market}. */
	public static long count(Market market) {
		return market.requests().stream().filter(Request::isAdventure).count();
	}

	/**
	 * AB-2: fills the free adventure slots of {@code market} (called by the request refresh). Each free slot gets a request
	 * with {@code adventure.requestChance}; finding its structure costs one of the server's searches of the day.
	 */
	public static boolean fill(MinecraftServer server, Market market, Random random, long now) {
		TradeExpansionConfig.Adventure config = config();
		if (!config.requests) return false;
		ServerLevel level = server.getLevel(market.dimension());
		if (level == null) return false;
		boolean changed = false;
		for (long free = config.requestsPerMarket - count(market); free > 0; free--) {
			if (random.nextDouble() >= config.requestChance) continue;
			Request request = create(level, market, random, now);
			if (request == null) break;
			market.requests().add(request);
			changed = true;
		}
		return changed;
	}

	/** AB-2 (v2.21): kinds of structures searched for one request at most (each costs one of the searches of the day). */
	private static final int TARGET_TRIES = 6;

	private static Request create(ServerLevel level, Market market, Random random, long now) {
		TradeExpansionConfig.Adventure config = config();
		List<Holder<Structure>> bounties = structures(level, config.bountyStructures);
		List<Holder<Structure>> explores = structures(level, config.exploreStructures);
		boolean bounty = !bounties.isEmpty() && (explores.isEmpty() || random.nextDouble() < config.bountyShare);
		List<Holder<Structure>> pool = bounty ? bounties : explores;
		// AB-17 (v1.58): an escort of a wandering trader to another market needs no structure search.
		if (config.escort && random.nextDouble() < config.escortShare) {
			Request escort = EscortService.create(level, market, random, now);
			if (escort != null) return escort;
		}
		// AB-22 (v1.71): an expedition to a resource world of AK Spare Earth
		if (Expeditions.available() && random.nextDouble() < config.expeditionShare) {
			Request expedition = ExpeditionService.create(level, market, random, now);
			if (expedition != null) return expedition;
		}
		// v2.21: most kinds are not within reach of a given market, so an exploration goes on to another kind
		pool = new ArrayList<>(pool);
		Holder<Structure> structure = null;
		BlockPos target = null;
		int searches = 0;
		while (target == null && !pool.isEmpty() && searches < TARGET_TRIES && takeSearch(now)) {
			searches++;
			structure = pool.remove(random.nextInt(pool.size()));
			try {
				target = findTarget(level, market, structure, config.minDistance, now);
			} catch (RuntimeException e) {
				TradeExpansion.LOGGER.warn("Structure search for market #{} failed: {}", market.id(), e.toString());
				return null;
			}
		}
		if (target == null) {
			TradeExpansionConfig.logPlay("Market #{} has no place for a {} request ({} kinds searched)", market.id(), bounty ? "bounty" : "explore", searches);
			return null;
		}
		double distance = market.horizontalDistanceTo(target);
		Identifier id = structure.unwrapKey().map(ResourceKey::identifier).orElse(null);
		if (id == null) return null;
		// AB-10 (v1.38): some explorations ask to bring back a relic of the structure instead of just going inside.
		Optional<AdventureRelics.Relic> relic = bounty || random.nextDouble() >= config.relicShare ? Optional.empty() : AdventureRelics.pick(id, random);
		double base = bounty ? config.bountyReward : relic.map(r -> config.relicReward * r.rewardFactor()).orElse(config.exploreReward);
		long reward = AdventureMath.requestReward(base, distance, config.rewardPerThousandBlocks, config.rewardMaxMultiplier);
		if (reward <= 0) return null;
		int difficulty = AdventureMath.difficulty(reward, TradeExpansionConfig.get().quest.difficultyThresholds.stream().mapToInt(Integer::intValue).toArray());
		long deadline = now + Math.round(config.durationDays * PriceModel.TICKS_PER_DAY);
		Request.Adventure.Kind kind = bounty ? Request.Adventure.Kind.BOUNTY : relic.isPresent() ? Request.Adventure.Kind.RELIC : Request.Adventure.Kind.EXPLORE;
		TradeExpansion.LOGGER.info("Market #{} posts a {} request: {} at {} ({} blocks, reward {}){}", market.id(), kind.getSerializedName(), id,
				target.toShortString(), Math.round(distance), CoinItem.formatCopper(reward), relic.map(r -> " for " + r.quantity() + " " + r.item()).orElse(""));
		TargetData.get(level.getServer()).add(market.dimension().identifier(), id, target, now);
		if (relic.isPresent()) {
			return Request.adventure(market.takeRequestId(), id, relic.get().quantity(), reward, deadline, difficulty,
					Request.Adventure.relic(target, relic.get().item()));
		}
		if (!bounty) {
			// v1.42: an exploration may ask for one relic of the structure as an extra (reward × exploreBonusShare × its factor)
			Optional<Request.Adventure.Bonus> bonus = config.exploreBonusShare <= 0 ? Optional.empty() : AdventureRelics.pick(id, random)
					.map(r -> new Request.Adventure.Bonus(r.item(), r.quantity(), Math.max(1, Math.round(reward * config.exploreBonusShare * r.rewardFactor()))));
			return Request.adventure(market.takeRequestId(), id, 1, reward, deadline, difficulty, Request.Adventure.explore(target, bonus));
		}
		return Request.adventure(market.takeRequestId(), id, config.bountyKills, reward, deadline, difficulty,
				new Request.Adventure(kind, target));
	}

	/**
	 * AB-2 / AB-14: the target of a request or a map: the nearest {@code structure} that was no target lately, or else the
	 * one used longest ago ({@link TargetHistory}, v2.06); {@code null} when none is between {@code minDistance} and
	 * {@code adventure.maxDistance} (v1.85). The caller notes the target in {@link TargetData} once it is used.
	 */
	public static BlockPos findTarget(ServerLevel level, Market market, Holder<Structure> structure, double minDistance, long now) {
		TradeExpansionConfig.Adventure config = config();
		// Only as far as the distance reaches: the search counts cells of the structure's spacing, so 50 can be 25,000 blocks.
		int rings = 1;
		for (StructurePlacement placement : level.getChunkSource().getGeneratorState().getPlacementsForStructure(structure)) {
			if (placement instanceof RandomSpreadStructurePlacement spread) rings = Math.max(rings, AdventureMath.searchRings(config.maxDistance, spread.spacing()));
		}
		int radius = Math.min(rings, config.searchRadiusChunks);
		Identifier id = structure.unwrapKey().map(ResourceKey::identifier).orElse(null);
		if (id == null) return null;
		long hold = Math.round(config.durationDays * PriceModel.TICKS_PER_DAY); // the last request for it may still be open
		long avoid = Math.max(hold, Math.round(TargetHistory.AVOID_DAYS * PriceModel.TICKS_PER_DAY));
		TargetHistory.Place place = TargetHistory.pick(TargetData.get(level.getServer()).history(market.dimension().identifier(), id),
				market.center().getX(), market.center().getZ(), minDistance, config.maxDistance, now, avoid, hold, () -> {
					// Each search marks what it finds, so the next one goes on to another place
					Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator().findNearestMapStructure(level,
							HolderSet.direct(structure), market.center(), radius, true);
					return found == null ? null : new TargetHistory.Place(found.getFirst().getX(), found.getFirst().getZ(), now);
				});
		return place == null ? null : new BlockPos(place.x(), 0, place.z());
	}

	/** The structures of {@code ids} that the level's generator places (an unknown id is skipped). */
	static List<Holder<Structure>> structures(ServerLevel level, List<String> ids) {
		List<Holder<Structure>> list = new ArrayList<>();
		var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (String s : ids) {
			Identifier id = Identifier.tryParse(s);
			if (id == null) continue;
			registry.get(ResourceKey.create(Registries.STRUCTURE, id)).ifPresent(holder -> {
				if (!level.getChunkSource().getGeneratorState().getPlacementsForStructure(holder).isEmpty()) list.add(holder);
			});
		}
		return list;
	}

	/** AB-2: uses one structure search of the day; false when none is left. */
	static synchronized boolean takeSearch(long now) {
		long today = day(now);
		if (today != searchDay) {
			searchDay = today;
			searchesToday = 0;
		}
		if (searchesToday >= config().searchesPerDay) return false;
		searchesToday++;
		return true;
	}

	/**
	 * AB-2: accepting an adventure request gives the player a map to its target (once). The map is like an explorer
	 * map: the area around the target, with the target marked.
	 */
	public static void giveMap(ServerPlayer player, Market market, Request request) {
		Request.Adventure adventure = request.adventure().orElseThrow();
		if (adventure.kind() == Request.Adventure.Kind.EXPEDITION) { // AB-22: the map comes in the resource world
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.expedition.accepted",
					AdventureNames.dimension(adventure.dimension().orElseThrow()), AdventureNames.structure(request.goods())));
			player.sendSystemMessage(AdventureNames.howToEnter(adventure.dimension().orElseThrow()));
			return;
		}
		ServerLevel level = player.level().getServer().getLevel(market.dimension());
		if (level == null) return;
		boolean bounty = adventure.kind() == Request.Adventure.Kind.BOUNTY;
		give(player, map(level, adventure.target(), bounty ? MapDecorationTypes.RED_X : MapDecorationTypes.TARGET_X,
				Component.translatable(bounty ? "item.ak_trade_expansion.bounty_map" : "item.ak_trade_expansion.explore_map",
						AdventureNames.structure(request.goods()))));
	}

	/**
	 * AB-2: a map like an explorer map: the area around {@code target} with the target marked by {@code decoration}, named
	 * {@code name}. AB-14 (v1.44): the map shop sells the same maps.
	 */
	static ItemStack map(ServerLevel level, BlockPos target, Holder<MapDecorationType> decoration, Component name) {
		ItemStack map = MapItem.create(level, target.getX(), target.getZ(), (byte) 2, true, true);
		MapItem.renderBiomePreviewMap(level, map);
		MapItemSavedData.addTargetDecoration(map, target, "+", decoration);
		map.set(DataComponents.ITEM_NAME, name);
		return map;
	}

	/** Puts {@code stack} into the player's inventory (dropped if the inventory is full). */
	static void give(ServerPlayer player, ItemStack stack) {
		Inventory inventory = player.getInventory();
		inventory.placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
	}

	/** AB-2: a raider killed by {@code player}: counts for the bounties the player accepted whose target is near. */
	static void onRaiderKilled(ServerPlayer player, BlockPos pos) {
		MinecraftServer server = player.level().getServer();
		MarketRegistry registry = MarketRegistry.get(server);
		UUID uuid = player.getUUID();
		long now = MarketClock.now(player.level());
		double radius = config().bountyRadius;
		boolean changed = false;
		for (Market market : registry.all()) {
			if (!market.dimension().equals(player.level().dimension())) continue;
			List<Request> requests = market.requests();
			for (int i = 0; i < requests.size(); i++) {
				Request r = requests.get(i);
				if (r.adventure().isEmpty() || r.deadline() < now || !r.accepted().contains(uuid)) continue;
				Request.Adventure a = r.adventure().get();
				if (a.kind() != Request.Adventure.Kind.BOUNTY || a.done().contains(uuid)) continue;
				if (!AdventureMath.near(pos.getX(), pos.getZ(), a.target().getX(), a.target().getZ(), radius)) continue;
				a = a.addKill(uuid);
				int kills = a.killsOf(uuid);
				if (kills >= r.quantity()) {
					a = a.markDone(uuid);
					player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.adventure.bounty_done", AdventureNames.structure(r.goods()),
							MarketNames.name(market)).withStyle(ChatFormatting.GREEN));
				} else {
					player.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.adventure.bounty_progress", kills, r.quantity()));
				}
				requests.set(i, r.withAdventure(a));
				changed = true;
			}
		}
		if (changed) registry.setDirty();
	}

	/** AB-2: players inside the structure of an exploration request they accepted have done it. */
	private static void checkExplorers(MinecraftServer server) {
		if (server.getPlayerList().getPlayers().isEmpty()) return;
		MarketRegistry registry = MarketRegistry.get(server);
		boolean changed = false;
		for (Market market : registry.all()) {
			List<Request> requests = market.requests();
			for (int i = 0; i < requests.size(); i++) {
				Request r = requests.get(i);
				if (r.adventure().isEmpty() || r.accepted().isEmpty()) continue;
				Request.Adventure a = r.adventure().get();
				if (a.kind() != Request.Adventure.Kind.EXPLORE) continue;
				ServerLevel level = server.getLevel(market.dimension());
				if (level == null) continue;
				Structure structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(r.goods());
				if (structure == null) continue;
				long now = MarketClock.now(level);
				if (r.deadline() < now) continue;
				for (UUID uuid : r.accepted()) {
					if (a.done().contains(uuid)) continue;
					ServerPlayer player = server.getPlayerList().getPlayer(uuid);
					if (player == null || player.level() != level || player.isSpectator()) continue;
					BlockPos pos = player.blockPosition();
					if (!AdventureMath.near(pos.getX(), pos.getZ(), a.target().getX(), a.target().getZ(), CHECK_RANGE)) continue;
					var start = level.structureManager().getStructureAt(pos, structure);
					if (start == null || start.getPieces().isEmpty()) continue;
					a = a.markDone(uuid);
					requests.set(i, r.withAdventure(a));
					r = requests.get(i);
					changed = true;
					player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.adventure.explored", AdventureNames.structure(r.goods()),
							MarketNames.name(market)).withStyle(ChatFormatting.GREEN));
				}
			}
		}
		if (changed) registry.setDirty();
	}

	/**
	 * AB-2: whether {@code player} did the adventure of {@code request} (and may report it). A relic request (AB-10) is
	 * done when the player holds the relics, which only {@link com.akf.tradeexpansion.quest.QuestService} can count.
	 */
	public static boolean done(Request request, UUID player) {
		return request.adventure().map(a -> a.done().contains(player)).orElse(false);
	}

	/** AB-2: an adventure request reported: news on the boards and the advancement. */
	public static void onReported(ServerPlayer player, Market market, Request request, long now) {
		Request.Adventure.Kind kind = request.adventure().orElseThrow().kind();
		if (kind == Request.Adventure.Kind.ESCORT) return; // AB-17: the destination's news, added by EscortService
		addFeat(market, new Feat(kind == Request.Adventure.Kind.BOUNTY ? Feat.Kind.BOUNTY : Feat.Kind.EXPLORE, player.getPlainTextName(),
				day(now), Optional.of(request.goods())));
		TradeAdvancements.event(player, kind == Request.Adventure.Kind.BOUNTY ? TradeAdvancements.BOUNTY_DONE : TradeAdvancements.EXPLORED);
	}

	// ---- AB-3: raids ----

	/**
	 * AB-3: {@code hero} won a raid centered at {@code center} (called for each hero of the village, by the mixin on
	 * {@code Raid}). The nearest market within 2 × {@code market.levelRadius} thanks them.
	 */
	public static void onRaidWon(ServerPlayer hero, BlockPos center) {
		TradeExpansionConfig.Adventure config = config();
		ServerLevel level = hero.level();
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Market market = registry.nearestWithin(level.dimension(), center, TradeExpansionConfig.get().market.levelRadius * RAID_RANGE_FACTOR);
		if (market == null || market.isCamp()) return;
		long now = MarketClock.now(level);
		long reward = MarketMenu.creativeBlocked(hero) ? 0 : Math.max(0, config.raidReward);
		Payments.receive(hero, reward, !hero.isAlive()); // on the death screen coins would be lost: into the account
		if (config.raidReputation > 0) Reputation.add(market, hero.getUUID(), config.raidReputation, now);
		if (config.raidDevelopment > 0 && Development.enabled(market)) Development.add(market, hero, config.raidDevelopment, now);
		addFeat(market, new Feat(Feat.Kind.RAID, hero.getPlainTextName(), day(now), Optional.empty()));
		registry.setDirty();
		hero.sendSystemMessage(Component.translatable("message.ak_trade_expansion.adventure.raid", MarketNames.name(market),
				CoinItem.formatCopper(reward)).withStyle(ChatFormatting.GREEN));
		TradeAdvancements.event(hero, TradeAdvancements.RAID_DEFENDED);
		TradeExpansion.LOGGER.info("{} defended market #{} from a raid (reward {})", hero.getPlainTextName(), market.id(), CoinItem.formatCopper(reward));
	}

	// ---- AB-4: finding a village ----

	/**
	 * AB-4: {@code player} founded {@code market} by opening a village stall that had no market yet ({@code nearest}:
	 * distance to the nearest other market of the dimension, infinite when there is none). Crafted stalls do not count.
	 */
	public static void onMarketFounded(ServerPlayer player, Market market, double nearest) {
		TradeExpansionConfig.Adventure config = config();
		if (!config.discovery || market.origin() != MarketOrigin.NATURAL || market.discovery() != null) return;
		ServerLevel level = player.level();
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		long now = MarketClock.now(level);
		market.setDiscovery(new Market.Discovery(player.getUUID(), player.getPlainTextName(), day(now)));
		if (market.namer() == null) market.setNamer(player.getUUID()); // C-4: the finder may name the village
		long reward = MarketMenu.creativeBlocked(player) ? 0
				: AdventureMath.discoveryReward(config.discoveryReward, config.discoveryPerThousandBlocks, nearest, config.discoveryMaxReward);
		Payments.receive(player, reward, false);
		if (config.discoveryReputation > 0) Reputation.add(market, player.getUUID(), config.discoveryReputation, now);
		addFeat(market, new Feat(Feat.Kind.DISCOVERY, player.getPlainTextName(), day(now), Optional.empty()));
		registry.setDirty();
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.adventure.discovery", MarketNames.name(market),
				CoinItem.formatCopper(reward)).withStyle(ChatFormatting.GOLD));
		long found = registry.all().stream().filter(m -> m.discovery() != null && m.discovery().player().equals(player.getUUID())).count();
		TradeAdvancements.event(player, TradeAdvancements.VILLAGE_FOUND, found);
		TradeExpansion.LOGGER.info("{} found the village of market #{} (reward {})", player.getPlainTextName(), market.id(), CoinItem.formatCopper(reward));
	}

	// ---- AB-5: news ----

	/** AB-5: adds a feat to the market's news, dropping the ones older than {@link #NEWS_DAYS}. */
	public static void addFeat(Market market, Feat feat) {
		market.feats().removeIf(f -> f.day() <= feat.day() - NEWS_DAYS);
		market.feats().add(feat);
	}
}
