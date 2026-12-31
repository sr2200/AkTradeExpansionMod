package com.akf.tradeexpansion.adventure;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.QuestMath;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.quest.Cargo;
import com.akf.tradeexpansion.registry.ModDataComponents;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * AB-18 (v1.58): raiders go for the cargo crates. A player carrying a crate of a transport request (J-2) is attacked
 * {@code quest.transportAmbushes} times on the way, spread over the distance like the escorts' ambushes (AB-17); the
 * transport rewards are higher for it ({@code quest.transportAmbushReward}). The crate counts its attacks;
 * one without a place for the raiders is not counted and tried again a second later (v2.22).
 */
public final class CaravanService {
	/** No attack this close to the destination (the village guards it). */
	private static final double SAFE_RADIUS = 32;

	/** The players whose attack is waiting for a place, so that the log tells it only once. */
	private static final Set<ServerPlayer> WAITING = Collections.newSetFromMap(new WeakHashMap<>());

	private CaravanService() {
	}

	/** Checks every player carrying a crate (called once a second). */
	public static void tick(MinecraftServer server) {
		TradeExpansionConfig.Quest config = TradeExpansionConfig.get().quest;
		if (config.transportAmbushes <= 0) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || player.isCreative()) continue;
			check(player, config);
		}
	}

	/**
	 * Sends the next attack on the first of {@code player}'s crates that is due one.
	 *
	 * @return whether an attack was counted
	 */
	public static boolean check(ServerPlayer player, TradeExpansionConfig.Quest config) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			ItemStack stack = inventory.getItem(slot);
			Cargo cargo = Cargo.of(stack);
			if (cargo == null || !player.level().dimension().equals(cargo.destinationDimension())) continue;
			Market source = registry.get(cargo.source());
			if (source == null || !source.dimension().equals(cargo.destinationDimension())) continue;
			double total = source.horizontalDistanceTo(cargo.destinationCenter());
			double dx = player.getX() - (cargo.destinationCenter().getX() + 0.5);
			double dz = player.getZ() - (cargo.destinationCenter().getZ() + 0.5);
			double left = Math.sqrt(dx * dx + dz * dz);
			if (left <= SAFE_RADIUS || !QuestMath.ambushDue(cargo.ambushes(), config.transportAmbushes, left, total)) continue;
			int spawned = EscortService.ambush(player.level(), player, config.transportAmbushRaiders, player.getRandom().nextLong(),
					EscortService.AMBUSH_MIN, EscortService.AMBUSH_MAX);
			if (!QuestMath.ambushCounts(spawned, cargo.ambushes(), config.transportAmbushes, left, total)) {
				if (WAITING.add(player)) {
					TradeExpansionConfig.logPlay("{} CARGO AMBUSH waits: no place for the raiders, market#{} -> market#{} ({} blocks left)",
							player.getPlainTextName(), cargo.source(), cargo.destination(), Math.round(left));
				}
				return false; // the other crates are at the same place
			}
			WAITING.remove(player);
			stack.set(ModDataComponents.CARGO, cargo.withAmbush());
			TradeExpansionConfig.logPlay("{} CARGO AMBUSH {} raiders, market#{} -> market#{} ({} blocks left)", player.getPlainTextName(), spawned,
					cargo.source(), cargo.destination(), Math.round(left));
			if (spawned > 0) player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.caravan.ambush").withStyle(ChatFormatting.RED));
			return true;
		}
		return false;
	}
}
