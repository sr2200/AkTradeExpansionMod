package com.akf.tradeexpansion.board;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * AE (v2.26): being outbid is also told above the hotbar, for about twenty seconds and with a bell, because the chat line
 * drowns in the other messages of the morning. A notice waits while the player sleeps, is dead or has a container open;
 * several notices are shown one after the other. (Screens the server does not know of, like the inventory, cannot be
 * waited for.) Not saved: the chat line has already told it.
 */
public final class AuctionNotices {
	/** How often a notice is sent again (ticks): before the client starts to fade it out (after 40 of its 60 ticks). */
	private static final int INTERVAL = 20;
	/**
	 * How often a notice is sent (the last one stays for 3 seconds): the chat covers this place on small windows until
	 * its lines fade out after 10 seconds, so the notice stays about 10 seconds longer.
	 */
	public static final int TIMES = 18;
	/** Steps to wait after joining, while the world is still loading on the client. */
	static final int JOIN_WAIT = 5;

	private static final class Notice {
		final long market;
		final Component text;
		int wait;
		int left = TIMES;

		Notice(long market, Component text, int wait) {
			this.market = market;
			this.text = text;
			this.wait = wait;
		}
	}

	private static final Map<UUID, Deque<Notice>> WAITING = new HashMap<>();

	private AuctionNotices() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % INTERVAL == 0) step(server);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WAITING.remove(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WAITING.clear());
	}

	/** Shows {@code text} about the lot of {@code market} as soon as the player can see it, after {@code wait} steps. */
	static void add(ServerPlayer player, long market, Component text, int wait) {
		drop(player, market);
		WAITING.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>()).add(new Notice(market, text, wait));
	}

	/** The player bid on the lot of {@code market} again: its notice is out of date. */
	static void drop(ServerPlayer player, long market) {
		Deque<Notice> notices = WAITING.get(player.getUUID());
		if (notices != null) notices.removeIf(n -> n.market == market);
	}

	/** A notice is on the player's screen: the hints that write above the hotbar all the time leave it alone. */
	public static boolean showing(ServerPlayer player) {
		Deque<Notice> notices = WAITING.get(player.getUUID());
		return notices != null && !notices.isEmpty() && notices.getFirst().left < TIMES && canSee(player);
	}

	/** Once a second (the tests call it too). */
	public static void step(MinecraftServer server) {
		if (WAITING.isEmpty()) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Deque<Notice> notices = WAITING.get(player.getUUID());
			if (notices == null || notices.isEmpty() || !canSee(player)) continue;
			Notice notice = notices.getFirst();
			if (notice.wait > 0) {
				notice.wait--;
				continue;
			}
			if (notice.left == TIMES) {
				// only this player hears it
				player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.BELL_BLOCK),
						SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), 0.5f, 1.2f, player.getRandom().nextLong()));
				TradeExpansionConfig.logPlay("{} AUCTION NOTICE shown @market#{}", player.getPlainTextName(), notice.market);
			}
			player.sendOverlayMessage(notice.text);
			if (--notice.left == 0) notices.removeFirst();
		}
		WAITING.values().removeIf(Deque::isEmpty);
	}

	private static boolean canSee(ServerPlayer player) {
		return player.isAlive() && !player.isSleeping() && player.containerMenu == player.inventoryMenu;
	}
}
