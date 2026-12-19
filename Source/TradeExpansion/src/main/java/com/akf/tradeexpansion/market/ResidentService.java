package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.ResidentMath;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Z-1 (v1.25): villagers who come to a market (the inn, fulfilled shortages) get a name and are remembered as its
 * residents; nearby players are told who came.
 */
public final class ResidentService {
	/** Entity tag of a named resident (kept in the villager's own data). */
	public static final String TAG = "ak_trade_expansion.resident";
	private static final double NOTIFY_RADIUS = 128;

	private ResidentService() {
	}

	private static TradeExpansionConfig.Residents config() {
		return TradeExpansionConfig.get().residents;
	}

	public static void register() {
		// A resident who dies is no longer one (it cannot move or be met again).
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity instanceof Villager) || !entity.entityTags().contains(TAG) || !(entity.level() instanceof ServerLevel level)) return;
			forget(MarketRegistry.get(level.getServer()), entity.getUUID());
		});
	}

	/** Removes the resident with this entity from every market. @return the market it lived in, or {@code null} */
	public static Market forget(MarketRegistry registry, UUID entity) {
		for (Market m : registry.all()) {
			if (m.residents().removeIf(r -> r.entity().equals(entity))) {
				registry.setDirty();
				return m;
			}
		}
		return null;
	}

	/** The resident with this entity, or {@code null}. */
	public static Resident find(Market market, UUID entity) {
		for (Resident r : market.residents()) {
			if (r.entity().equals(entity)) return r;
		}
		return null;
	}

	/** The name of a resident, translated on each client. */
	public static MutableComponent name(int index) {
		return Component.translatable(ResidentMath.nameKey(index));
	}

	/**
	 * {@code count} villagers come to {@code market} near {@code center} (N-4 inn, K-2 fulfilled shortages). With
	 * {@code residents.enabled} each gets a name and is remembered; the players near the market are told.
	 *
	 * @return the villagers that came
	 */
	public static List<Villager> arrive(ServerLevel level, Market market, BlockPos center, int count, Resident.Cause cause) {
		List<Villager> came = spawn(level, center, count);
		if (came.isEmpty() || !config().enabled) return came;
		Set<Integer> used = new HashSet<>();
		market.residents().forEach(r -> used.add(r.name()));
		Random random = new Random(level.getRandom().nextLong());
		long now = MarketClock.now(level);
		List<Component> names = new ArrayList<>();
		for (Villager v : came) {
			int name = ResidentMath.pickName(random, used);
			used.add(name);
			nameVillager(v, name);
			market.residents().add(new Resident(v.getUUID(), name, -1, now, cause));
			names.add(name(name));
		}
		MarketRegistry.get(level.getServer()).setDirty();
		TradeExpansion.LOGGER.info("{} named villager(s) came to market #{} ({})", came.size(), market.id(), cause.key());
		tell(level, market, Component.translatable("message.ak_trade_expansion.resident.arrived." + cause.key(), MarketNames.name(market),
				ComponentUtils.formatList(names, Component.translatable("message.ak_trade_expansion.resident.separator")))
				.withStyle(ChatFormatting.GREEN));
		return came;
	}

	/** Gives a villager the name of a resident: shown when it is looked at (not always above its head). */
	public static void nameVillager(Villager villager, int name) {
		villager.setCustomName(name(name));
		villager.setCustomNameVisible(false);
		villager.addTag(TAG);
	}

	/** Spawns {@code count} plain villagers on a free spot near {@code center}. */
	public static List<Villager> spawn(ServerLevel level, BlockPos center, int count) {
		BlockPos spot = center;
		for (BlockPos p : BlockPos.betweenClosed(center.offset(-3, 0, -3), center.offset(3, 1, 3))) {
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && !level.getBlockState(p.below()).isAir()) {
				spot = p.immutable();
				break;
			}
		}
		List<Villager> came = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			Villager v = EntityTypes.VILLAGER.spawn(level, spot, EntitySpawnReason.MOB_SUMMONED);
			if (v != null) came.add(v);
		}
		return came;
	}

	/** Tells the players near the market. */
	static void tell(ServerLevel level, Market market, Component message) {
		for (ServerPlayer p : level.players()) {
			if (market.horizontalDistanceTo(p.blockPosition()) <= NOTIFY_RADIUS) p.sendSystemMessage(message);
		}
	}
}
