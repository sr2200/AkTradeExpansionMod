package com.akf.tradeexpansion.adventure;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.quest.QuestService;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.trade.TradeResult;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;

/**
 * AB-17 (v1.58): escorting a wandering trader. An adventure request asks to lead a trader to another market. Accepting
 * it brings the trader out at the stall; it follows the player who accepted (and is brought to them when left behind).
 * Raiders attack it {@code adventure.escortAmbushes} times on the way. When it reaches the destination the reward is
 * paid at once, and the trader stays there for a while, selling cheaper. If it dies, the escort fails.
 */
public final class EscortService {
	/** The entity tag of a trader under escort. */
	public static final String TAG = "ak_trade_expansion.escort";
	/** The entity tag of raiders sent by an ambush (AB-17, AB-18), to log how it went. */
	public static final String AMBUSH_TAG = "ak_trade_expansion.ambush";
	/** The "goods" of an escort request: the trader. */
	public static final Identifier TRADER = Identifier.withDefaultNamespace("wandering_trader");
	/** The trader has arrived this close to the destination's center (blocks, horizontally). */
	public static final double ARRIVE_RADIUS = 16;
	/** The trader follows the player within this distance; farther away it waits. */
	private static final double FOLLOW_RANGE = 64;
	/** Farther than this from the player, the trader is brought to them (like a tamed animal). */
	private static final double TELEPORT_DISTANCE = 20;
	/** Ambushes come only while the player is this close to the trader. */
	private static final double AMBUSH_RANGE = 32;
	/** v2.16: an invisible trader's outline is renewed every second and lasts this long (ticks). */
	private static final int GLOW_TICKS = 40;

	private EscortService() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	/** An escort request of {@code market} to a random market of its dimension in reach, or {@code null} when there is none. */
	public static Request create(ServerLevel level, Market market, Random random, long now) {
		TradeExpansionConfig.Adventure config = config();
		List<Market> candidates = new ArrayList<>();
		for (Market m : MarketRegistry.get(level.getServer()).all()) {
			if (m == market || !m.dimension().equals(market.dimension())) continue;
			double d = market.horizontalDistanceTo(m.center());
			if (d >= config.escortMinDistance && d <= config.escortMaxDistance) candidates.add(m);
		}
		if (candidates.isEmpty()) return null;
		candidates.sort(java.util.Comparator.comparingLong(Market::id)); // the same draw for the same random
		Market destination = candidates.get(random.nextInt(candidates.size()));
		double distance = market.horizontalDistanceTo(destination.center());
		long reward = AdventureMath.requestReward(config.escortReward, distance, config.rewardPerThousandBlocks, config.rewardMaxMultiplier);
		if (reward <= 0) return null;
		int difficulty = AdventureMath.difficulty(reward, TradeExpansionConfig.get().quest.difficultyThresholds.stream().mapToInt(Integer::intValue).toArray());
		long deadline = now + Math.round(config.durationDays * PriceModel.TICKS_PER_DAY);
		TradeExpansion.LOGGER.info("Market #{} posts an escort request to market #{} ({} blocks, reward {})", market.id(), destination.id(),
				Math.round(distance), CoinItem.formatCopper(reward));
		return Request.adventure(market.takeRequestId(), TRADER, 1, reward, deadline, difficulty,
				Request.Adventure.escort(destination.center(), destination.id()));
	}

	/**
	 * Accepts the escort {@code market.requests().get(index)}: the trader comes out next to the player, who gets a map
	 * to the destination.
	 */
	public static TradeResult accept(ServerPlayer player, MarketRegistry registry, Market market, int index, long now) {
		Request r = market.requests().get(index);
		Request.Adventure a = r.adventure().orElseThrow();
		Request.Adventure.Escort escort = a.escort().orElse(null);
		if (r.accepted().contains(player.getUUID())) return TradeResult.SUCCESS;
		if (r.escortTaken()) return TradeResult.ESCORT_TAKEN;
		if (com.akf.tradeexpansion.menu.MarketMenu.creativeBlocked(player)) return TradeResult.CREATIVE_NOT_ALLOWED;
		Market destination = escort == null ? null : registry.get(escort.destination());
		if (destination == null || r.deadline() < now) return TradeResult.NOT_AVAILABLE;
		ServerLevel level = player.level();
		WanderingTrader trader = EntityTypes.WANDERING_TRADER.spawn(level, player.blockPosition(), EntitySpawnReason.EVENT);
		if (trader == null) return TradeResult.NOT_AVAILABLE;
		trader.addTag(TAG);
		// It stays until the request's deadline, then goes away like any trader.
		trader.setDespawnDelay((int) Math.min(Integer.MAX_VALUE, Math.max(PriceModel.TICKS_PER_DAY, r.deadline() - now)));
		trader.setWanderTarget(null);
		market.requests().set(index, r.accept(player.getUUID()).withAdventure(a.withEscort(new Request.Adventure.Escort(escort.destination(),
				Optional.of(trader.getUUID()), 0))));
		AdventureService.give(player, AdventureService.map(level, destination.center(), MapDecorationTypes.TARGET_POINT,
				Component.translatable("item.ak_trade_expansion.escort_map", MarketNames.name(destination))));
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.escort.started", MarketNames.name(destination))
				.withStyle(ChatFormatting.YELLOW));
		registry.setDirty();
		return TradeResult.SUCCESS;
	}

	/** Moves the escorted traders after their players, sends the ambushes and finishes the escorts that arrived. */
	public static void tick(MinecraftServer server) {
		if (server.getPlayerList().getPlayers().isEmpty()) return;
		MarketRegistry registry = MarketRegistry.get(server);
		for (Market market : List.copyOf(registry.all())) {
			List<Request> requests = market.requests();
			for (int i = 0; i < requests.size(); i++) {
				Request r = requests.get(i);
				if (!r.isEscort() || r.accepted().isEmpty()) continue;
				Request.Adventure a = r.adventure().get();
				Request.Adventure.Escort escort = a.escort().orElse(null);
				if (escort == null || escort.trader().isEmpty()) continue;
				ServerLevel level = server.getLevel(market.dimension());
				ServerPlayer player = server.getPlayerList().getPlayer(r.accepted().getFirst());
				if (level == null || player == null || !player.isAlive() || player.level() != level) continue; // dead: the reward would be lost
				long now = MarketClock.now(level);
				if (r.deadline() < now) continue; // the refresh removes it
				if (!(level.getEntity(escort.trader().get()) instanceof WanderingTrader trader) || !trader.isAlive()) continue; // not loaded
				Market destination = registry.get(escort.destination());
				if (destination == null) continue;
				if (step(level, registry, market, i, r, escort, destination, trader, player, now)) i--; // finished: removed
			}
		}
	}

	/**
	 * One step of an escort: follow, ambush, arrive.
	 *
	 * @return whether the escort finished (its request was removed)
	 */
	public static boolean step(ServerLevel level, MarketRegistry registry, Market market, int index, Request r, Request.Adventure.Escort escort,
			Market destination, WanderingTrader trader, ServerPlayer player, long now) {
		BlockPos to = destination.center();
		double left = Math.sqrt(horizontal(trader.getX(), trader.getZ(), to.getX() + 0.5, to.getZ() + 0.5));
		if (left <= ARRIVE_RADIUS) {
			arrive(level, registry, market, r, destination, trader, player, now);
			return true;
		}
		// v2.16: traders drink a potion of invisibility at night; the outline shows the players where the trader is.
		if (trader.isInvisible()) trader.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW_TICKS, 0, false, false));
		double distance = trader.distanceTo(player);
		if (distance <= FOLLOW_RANGE && !player.isSpectator()) {
			if (distance > TELEPORT_DISTANCE && player.onGround()) {
				trader.teleportTo(player.getX(), player.getY(), player.getZ());
				trader.getNavigation().stop();
			} else if (distance > 3) {
				trader.getNavigation().moveTo(player, 0.6);
			}
		}
		// Ambushes, spread over the way: the k-th once the trader is k / (n + 1) of the way there.
		int planned = config().escortAmbushes;
		double total = market.horizontalDistanceTo(to);
		if (distance <= AMBUSH_RANGE) {
			if (com.akf.tradeexpansion.core.QuestMath.ambushDue(escort.ambushes(), planned, left, total)) {
				int spawned = ambush(level, trader, config().escortRaiders, level.getRandom().nextLong(), AMBUSH_MIN, AMBUSH_MAX);
				Request.Adventure a = r.adventure().get().withEscort(new Request.Adventure.Escort(escort.destination(), escort.trader(), escort.ambushes() + 1));
				market.requests().set(index, r.withAdventure(a));
				registry.setDirty();
				TradeExpansionConfig.logPlay("{} ESCORT AMBUSH {} raiders, market#{} -> market#{} ({} blocks left)", player.getPlainTextName(), spawned,
						market.id(), escort.destination(), Math.round(left));
				if (spawned > 0) {
					player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.escort.ambush").withStyle(ChatFormatting.RED));
				}
			}
		}
		return false;
	}

	private static double horizontal(double x1, double z1, double x2, double z2) {
		double dx = x1 - x2;
		double dz = z1 - z2;
		return dx * dx + dz * dz;
	}

	/** An ambush comes out this far from the trader (blocks). */
	public static final double AMBUSH_MIN = 14;
	public static final double AMBUSH_MAX = 20;

	/**
	 * Raiders (pillagers and vindicators) come out {@code min}–{@code max} blocks from {@code trader} and go for it.
	 *
	 * @return how many came out (none where there is no ground)
	 */
	public static int ambush(ServerLevel level, LivingEntity trader, int count, long seed, double min, double max) {
		Random random = new Random(seed);
		int spawned = 0;
		for (int i = 0; i < count; i++) {
			for (int attempt = 0; attempt < 8; attempt++) {
				double angle = random.nextDouble() * Math.PI * 2;
				double radius = min + random.nextDouble() * (max - min);
				int x = (int) Math.floor(trader.getX() + Math.cos(angle) * radius);
				int z = (int) Math.floor(trader.getZ() + Math.sin(angle) * radius);
				if (!level.hasChunk(x >> 4, z >> 4)) continue;
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				BlockPos pos = new BlockPos(x, y, z);
				if (!level.getFluidState(pos.below()).isEmpty() || Math.abs(y - trader.getY()) > 12) continue;
				EntityType<? extends Raider> type = i % 2 == 0 ? EntityTypes.PILLAGER : EntityTypes.VINDICATOR;
				Raider raider = type.spawn(level, pos, EntitySpawnReason.EVENT);
				if (raider == null) continue;
				raider.setCanJoinRaid(false);
				raider.setTarget(trader);
				raider.addTag(AMBUSH_TAG);
				spawned++;
				break;
			}
		}
		return spawned;
	}

	/** The escort arrived: the reward, the news at the destination, and the trader stays there selling cheaper. */
	static void arrive(ServerLevel level, MarketRegistry registry, Market market, Request r, Market destination, WanderingTrader trader,
			ServerPlayer player, long now) {
		TradeExpansionConfig.Adventure config = config();
		trader.removeTag(TAG);
		trader.getNavigation().stop();
		trader.setWanderTarget(destination.center());
		trader.setDespawnDelay((int) Math.max(1, Math.round(config.escortStayDays * PriceModel.TICKS_PER_DAY)));
		discount(trader, config.escortDiscount);
		long reward = QuestService.finishAdventure(player, registry, market, r, 0, false, " to market#" + destination.id(), now);
		AdventureService.addFeat(destination, new Feat(Feat.Kind.ESCORT, player.getPlainTextName(), AdventureService.day(now), Optional.empty()));
		registry.setDirty();
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.escort.arrived", MarketNames.name(destination),
				CoinItem.formatCopper(reward)).withStyle(ChatFormatting.GREEN));
	}

	/** Lowers the price (the first cost) of each of the trader's offers by {@code share} (at least 1 item stays). */
	public static void discount(WanderingTrader trader, double share) {
		if (share <= 0) return;
		for (MerchantOffer offer : trader.getOffers()) {
			int base = offer.getBaseCostA().getCount();
			int cut = (int) Math.floor(base * share);
			if (cut > 0) offer.setSpecialPriceDiff(-Math.min(cut, base - 1));
		}
	}

	/** How an ambush went, for the log: a raider of one died, or a player died to one. */
	static void logFight(LivingEntity dead, net.minecraft.world.damagesource.DamageSource source) {
		Entity by = source.getEntity();
		if (dead.entityTags().contains(AMBUSH_TAG)) {
			TradeExpansionConfig.logPlay("AMBUSH raider {} died ({})", net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(dead.getType()),
					by instanceof ServerPlayer p ? "by " + p.getPlainTextName() : source.getMsgId());
		} else if (dead instanceof ServerPlayer player && by != null && by.entityTags().contains(AMBUSH_TAG)) {
			TradeExpansionConfig.logPlay("{} AMBUSH LOST: died to a raider", player.getPlainTextName());
		}
	}

	/** The market whose escort request {@code trader} belongs to, with the request; {@code null} when it is not under escort (any more). */
	private static Escorted find(MarketRegistry registry, Entity trader) {
		UUID id = trader.getUUID();
		for (Market market : registry.all()) {
			for (Request r : market.requests()) {
				if (r.isEscort() && r.adventure().get().escort().flatMap(Request.Adventure.Escort::trader).map(id::equals).orElse(false)) {
					return new Escorted(market, r);
				}
			}
		}
		return null;
	}

	private record Escorted(Market market, Request request) {
	}

	/**
	 * v2.16: players cannot hurt a trader under escort (a stray blow in a fight, or at night when it is invisible, would
	 * fail the escort). Everything else still hurts it.
	 */
	static boolean allowDamage(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source) {
		if (!(source.getEntity() instanceof Player) || !entity.entityTags().contains(TAG)) return true;
		return !(entity.level() instanceof ServerLevel level) || find(MarketRegistry.get(level.getServer()), entity) == null;
	}

	/** An escorted trader died: its escort fails (the escort loses reputation as for an expired request). */
	public static void onTraderDied(Entity trader, net.minecraft.world.damagesource.DamageSource source) {
		if (!(trader.level() instanceof ServerLevel level)) return;
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		Escorted found = find(registry, trader);
		if (found == null) return;
		Market market = found.market();
		Request r = found.request();
		long now = MarketClock.now(level);
		Reputation.onExpired(market, r, now);
		market.requests().remove(r);
		registry.setDirty();
		for (UUID uuid : r.accepted()) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(uuid);
			if (p != null) p.sendSystemMessage(Component.translatable("message.ak_trade_expansion.escort.failed").withStyle(ChatFormatting.RED));
		}
		TradeExpansion.LOGGER.info("The escort of market #{} failed: the trader died ({})", market.id(),
				source.getEntity() == null ? source.getMsgId() : source.getEntity().getType().toShortString()
						+ (source.getEntity().entityTags().contains(AMBUSH_TAG) ? ", ambush" : ""));
		com.akf.tradeexpansion.trade.TradeService.broadcast(level.getServer(), registry, java.util.Set.of(market.id()), now);
	}
}
