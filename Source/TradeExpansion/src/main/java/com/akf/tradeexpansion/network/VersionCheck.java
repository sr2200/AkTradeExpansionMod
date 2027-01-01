package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.network.ConfigurationTask;

import java.util.function.Consumer;

/**
 * F-2 (1.0): compares the network protocol of the server and the joining client during the configuration phase.
 * The server sends its {@link #PROTOCOL} and mod version; the client answers with its own. A client with another
 * protocol, or without this mod (or a version before 1.0), is turned away with a message naming both versions,
 * instead of failing later on a packet it cannot read.
 *
 * @param protocol   {@link #PROTOCOL} of the sender
 * @param modVersion mod version of the sender, only for the message
 */
public record VersionCheck(int protocol, String modVersion) implements CustomPacketPayload {
	/**
	 * Raise this whenever a packet changes shape (fields, order, enum values) or one is added or removed.
	 * Versions with the same number can play together (fixes only).
	 */
	public static final int PROTOCOL = 44; // 44: C-9 (v2.36) waiting for torches (RailWorks.State.NO_TORCHES, RailWorkC2S.Action.LIGHTS), 43: C-9 (v2.34) what a railway takes, taking it up, more options (RailWorkC2S, RailWorkS2C), 42: C-9 (v2.33) cutting trees and moving torches (RailWorkC2S, RailWorkS2C.Progress), 41: C-9 (v2.32) RailWorks.State.TOO_FAR (RailWorkS2C), 40: C-9 (v2.27) laying railways (RailWorkC2S, RailWorkS2C), 39: Y-2 / Y-7 (v2.19) the value of the guilds and the dividends (StocksS2C), 38: AF-10 (v2.03) the hall and the statue (CompanyRequestC2S.Action, CompanyS2C.Terms, TradeResult), 37: AF-9 (v2.02) names and skill of employees (StaffS2C.View), 36: AF-8 (v2.01) ranks, policies, orders and trend choices (CompanyRequestC2S.Action, CompanyS2C, Request.orderFor), 35: AF-5 (v2.00) matches against guilds (CompanyRequestC2S.Action, CompanyS2C.MatchView), 34: AF (v1.99) companies (CompanyRequestC2S, CompanyS2C, the notebook's company, new trade results), 33: H-3 (v1.94) the payment button of the villagers' trade screen; 2: AA (v1.28) shop shelf packets, 3: AA-4 (v1.29) buying from shop shelves, 4: AB (v1.35) adventures, 5: AB-7 (v1.36) relief, 6: AB-10 (v1.38) relic requests, 7: AB-11 / AB-12 (v1.40) frontier markets and museums, 8: AB-9 (v1.42) the collectors' week on the board, the bank takes ancient coins (config sync), 9: AB-2 (v1.42) the extras of the explorations (Request.Adventure, QuestDeliverC2S), 10: AB-14 (v1.44) the map shop (MapBuyC2S, the snapshot's maps, QuestResultS2C.Kind), 11: AB-16 (v1.47) what adventurers bring back (GoodView's haul), 12: AC-1 (v1.48) the villagers' work (GoodView's workMultiplier), 13: AC-2 (v1.48) the village's trait and the villagers' price multiplier, 14: AC-3 (v1.50) the villagers' shopping (GoodView), 15: AC-4 (v1.51) the villagers' carts (the snapshot's cart), 16: AC-5 (v1.52) the work goals (DevelopmentRequestC2S actions, DevelopmentView's goal and sites), 17: AD (v1.54) settlements (the snapshot's settlement, ResidentView's state), 18: AC-5 (v1.56) work goal news on the board (FeatNews kind 5), 19: AB-17 (v1.58) escorts (Request.Adventure's escort, kind ESCORT, RequestView's escort, TradeResult.ESCORT_TAKEN, FeatNews kind 6; AB-18 the cargo crate's ambushes), 20: AE (v1.59) auctions (AuctionBidC2S, BoardS2C's lots, QuestResultS2C.Kind.BID, TradeResult.AUCTION_LEADING), 21: Q-7 (v1.61) explorers (StaffRequestC2S.Action.HIRE_EXPLORER, StaffS2C sites and Info explorer fields, Employee.Role.EXPLORER and Status.FINDS_FULL ordinals), 22: AB-20 (v1.62) surveyed maps (MapSellC2S, MapAppraisalS2C, QuestResultS2C.Kind.SELL_MAP, the snapshot's survey), 23: v1.63 relics found at the ruin (ConfigSyncS2C relicProvenance, relicProvenanceRadius), 24: AB-21 (v1.65) the appraiser (AntiqueSellC2S, AntiqueAppraisalS2C, QuestResultS2C.Kind.SELL_ANTIQUES, the snapshot's antiques), 25: Q-7 (v1.68) explorers' food, skill and nearby sites (StaffS2C Info, Site and View, Employee.Status.NO_SITE), 26: AB-20 (v1.69) far land, the news and the map of sold land (MapAppraisalS2C multiplier, the snapshot's survey, NotebookS2C survey, Feat.Kind.SURVEY), 27: AD-4 (v1.70) places for a settlement (NotebookS2C survey spots), 28: AB-22 (v1.71) expeditions (Request.Adventure kind and dimension, Feat.Kind.EXPEDITION), 29: AB-25 (v1.75) things lost in the resource worlds (RecoverC2S, QuestResultS2C.Kind.RECOVER, the snapshot's recovery), 30: AB-26 (v1.76) explorers in the resource worlds (StaffS2C.Site.minutesLeft), 31: Y-6 (v1.77) share orders of clerks (StaffS2C, StaffRequestC2S.ORDER_SHARES), 32: AE (v1.84) the worth of a lot and the guild's range (BoardS2C.LotView)

	public static final Type<VersionCheck> TYPE = new Type<>(TradeExpansion.id("version_check"));
	public static final StreamCodec<FriendlyByteBuf, VersionCheck> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, VersionCheck::protocol,
			ByteBufCodecs.STRING_UTF8, VersionCheck::modVersion,
			VersionCheck::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	/** This side's protocol and version. */
	public static VersionCheck ours() {
		return new VersionCheck(PROTOCOL, localVersion());
	}

	public static String localVersion() {
		return FabricLoader.getInstance().getModContainer(TradeExpansion.MOD_ID)
				.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	/** The disconnect message; the client may not have this mod's language file, hence the English fallback. */
	static Component mismatch(String clientVersion) {
		return Component.translatableWithFallback("disconnect.ak_trade_expansion.version",
				"This server uses AK Trade Expansion %s, but you have %s. Please install the same version as the server.",
				localVersion(), clientVersion);
	}

	static Component missing() {
		return Component.translatableWithFallback("disconnect.ak_trade_expansion.missing",
				"This server needs AK Trade Expansion %s. Please install the same version as the server.",
				localVersion());
	}

	/** Holds the configuration phase until the client answers. */
	private record Task() implements ConfigurationTask {
		static final ConfigurationTask.Type KEY = new ConfigurationTask.Type(TradeExpansion.MOD_ID + ":version_check");

		@Override
		public void start(Consumer<Packet<?>> sender) {
			sender.accept(ServerConfigurationNetworking.createClientboundPacket(ours()));
		}

		@Override
		public ConfigurationTask.Type type() {
			return KEY;
		}
	}

	static void init() {
		PayloadTypeRegistry.clientboundConfiguration().register(TYPE, CODEC);
		PayloadTypeRegistry.serverboundConfiguration().register(TYPE, CODEC);
		ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
			if (ServerConfigurationNetworking.canSend(handler, TYPE)) {
				handler.addTask(new Task());
			} else {
				TradeExpansion.LOGGER.info("{} joined without AK Trade Expansion {} (or with a version before 1.0); turned away",
						handler.getOwner().name(), localVersion());
				handler.disconnect(missing());
			}
		});
		ServerConfigurationNetworking.registerGlobalReceiver(TYPE, (payload, context) -> {
			if (payload.protocol() != PROTOCOL) {
				TradeExpansion.LOGGER.info("{} joined with AK Trade Expansion {} (protocol {}), the server has {} (protocol {}); turned away",
						context.packetListener().getOwner().name(), payload.modVersion(), payload.protocol(), localVersion(), PROTOCOL);
				context.packetListener().disconnect(mismatch(payload.modVersion()));
				return;
			}
			context.packetListener().completeTask(Task.KEY);
		});
	}
}
