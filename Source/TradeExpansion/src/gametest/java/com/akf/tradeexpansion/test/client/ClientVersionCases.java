package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.network.VersionCheck;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.DisconnectionDetails;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** 14-6 (1.0): the version check while joining (F-2). No YACL here, so it runs in every client variant. */
final class ClientVersionCases {
	private ClientVersionCases() {
	}

	/**
	 * 14-6: this client answers the server's version check with another protocol (as an older or newer version would)
	 * and is turned away before joining: the disconnect screen names the server's version and the client's.
	 */
	static void mismatch(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		String fake = "0.0.1-other";
		ClientConfigurationNetworking.unregisterGlobalReceiver(VersionCheck.TYPE);
		ClientConfigurationNetworking.registerGlobalReceiver(VersionCheck.TYPE,
				(payload, ctx) -> ctx.responseSender().sendPacket(new VersionCheck(VersionCheck.PROTOCOL + 1, fake)));
		try (TestDedicatedServerContext server = context.worldBuilder().createServer()) {
			int port = server.computeOnServer(srv -> srv.getPort());
			String address = "localhost:" + port;
			// TestDedicatedServerContext.connect() waits for the world, which never loads here: connect by hand.
			context.runOnClient(client -> ConnectScreen.startConnecting(client.gui.screen(), client, ServerAddress.parseString(address),
					new ServerData("localhost", address, ServerData.Type.OTHER), false, null));
			boolean refused = waitClient(context, client -> client.gui.screen() instanceof DisconnectedScreen, 600);
			String level = context.computeOnClient(client -> String.valueOf(client.level));
			check(refused, "a client with another protocol was not turned away (no disconnect screen in 30 seconds; level %s)", level);
			String reason = context.computeOnClient(client -> ((DisconnectionDetails) get(client.gui.screen(), "details")).reason().getString());
			screenshot(context, result, "14-6_version_mismatch");
			check(reason.contains(fake) && reason.contains(VersionCheck.localVersion()),
					"the disconnect message does not name both versions (server %s, client %s): %s", VersionCheck.localVersion(), fake, reason);
			int players = server.computeOnServer(srv -> srv.getPlayerList().getPlayerCount());
			check(players == 0, "the dedicated server still has %d players after turning the client away", players);
			context.setScreen(TitleScreen::new);
		} finally {
			ClientConfigurationNetworking.unregisterGlobalReceiver(VersionCheck.TYPE);
			ClientConfigurationNetworking.registerGlobalReceiver(VersionCheck.TYPE,
					(payload, ctx) -> ctx.responseSender().sendPacket(VersionCheck.ours()));
		}
	}
}
