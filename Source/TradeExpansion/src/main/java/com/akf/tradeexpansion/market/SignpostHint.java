package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DistanceModel;
import com.akf.tradeexpansion.registry.ModBlocks;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Action bar hint while holding a signpost (design C-5, v1.10): the horizontal distance from the player to the nearest
 * saved signpost of the dimension, green when a signpost placed here would join its road ({@code route.signpostSpacing})
 * and yellow when it would be too far. Nothing is shown when no signpost is within {@code route.signpostHintRange}.
 */
public final class SignpostHint {
	private static final int INTERVAL = 10;
	/** Players who were last shown a hint, so the action bar is cleared once they walk away or put the signpost down. */
	private static final Set<UUID> SHOWN = new HashSet<>();

	private SignpostHint() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SignpostHint::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % INTERVAL != 0) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (com.akf.tradeexpansion.board.AuctionNotices.showing(player)) continue;
			Component hint = holdsSignpost(player)
					? hint(MarketRegistry.get(server), player.level().dimension(), player.blockPosition())
					: null;
			if (hint != null) {
				player.sendOverlayMessage(hint);
				SHOWN.add(player.getUUID());
			} else if (SHOWN.remove(player.getUUID())) {
				player.sendOverlayMessage(Component.empty());
			}
		}
		if (!SHOWN.isEmpty()) SHOWN.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
	}

	private static boolean holdsSignpost(ServerPlayer player) {
		return player.getItemInHand(InteractionHand.MAIN_HAND).is(ModBlocks.SIGNPOST.asItem())
				|| player.getItemInHand(InteractionHand.OFF_HAND).is(ModBlocks.SIGNPOST.asItem());
	}

	/** The hint at {@code pos}, or null when routes are off, the hint is off, or no signpost is within range (tests too). */
	public static @Nullable Component hint(MarketRegistry registry, ResourceKey<Level> dimension, BlockPos pos) {
		TradeExpansionConfig.Route config = TradeExpansionConfig.get().route;
		if (!config.enabled || config.signpostHintRange <= 0) return null;
		double nearest = Double.POSITIVE_INFINITY;
		for (BlockPos p : registry.signposts(dimension)) {
			nearest = Math.min(nearest, DistanceModel.horizontalDistance(p.getX(), p.getZ(), pos.getX(), pos.getZ()));
		}
		if (nearest > config.signpostHintRange) return null;
		int blocks = (int) Math.round(nearest);
		return nearest <= config.signpostSpacing
				? Component.translatable("message.ak_trade_expansion.route.distance.near", blocks, config.signpostSpacing).withStyle(ChatFormatting.GREEN)
				: Component.translatable("message.ak_trade_expansion.route.distance.far", blocks, config.signpostSpacing).withStyle(ChatFormatting.YELLOW);
	}
}
