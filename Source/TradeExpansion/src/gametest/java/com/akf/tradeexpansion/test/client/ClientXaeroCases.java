package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.core.XaeroShareText;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.level.Level;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Client case with Xaero's Minimap and World Map installed (checklist 20-2; runClientGameTestXaero). Xaero's has no
 * API: it is reached by reflection, by the names in Xaero's Minimap 26.6.3 (Minecraft 26.4).
 */
final class ClientXaeroCases {
	private static final String NS = "ak_trade_expansion";
	private static final String ADD_SCREEN = "xaero.common.gui.GuiAddWaypoint";
	private static final String ADD_PREFIX = "xaero_waypoint_add:";

	private ClientXaeroCases() {
	}

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	/** A public method of Xaero's with no arguments. */
	private static Object invoke(Object target, String method) {
		try {
			Method m = target.getClass().getMethod(method);
			return m.invoke(target);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot call " + target.getClass().getName() + "." + method, e);
		}
	}

	/** The style of the "add" link in Xaero's message for a shared waypoint, if the chat has one. */
	private static Optional<Style> addLink(Minecraft c) {
		for (GuiMessage m : ClientScreenCases.chat(c)) {
			Optional<Style> link = m.content().visitUnbounded((style, s) -> style.getClickEvent() instanceof ClickEvent.RunCommand run
					&& run.command().contains(ADD_PREFIX) ? Optional.of(style) : Optional.<Style>empty(), Style.EMPTY);
			if (link.isPresent()) return link;
		}
		return Optional.empty();
	}

	private static String chatLines(Minecraft c) {
		return ClientScreenCases.chat(c).stream().map(m -> m.content().getString()).toList().toString();
	}

	/** Xaero's turned the share line into its own message with an "add" link (and the share line itself is gone). */
	private static Style waitAddLink(ClientGameTestContext context, String what) {
		check(waitClient(context, c -> addLink(c).isPresent(), 40), "Xaero's did not turn the share line of %s into an \"add\" link: %s", what,
				context.computeOnClient(ClientXaeroCases::chatLines));
		boolean raw = context.computeOnClient(c -> ClientScreenCases.chat(c).stream().anyMatch(m -> m.content().getString().contains("xaero-waypoint:")));
		check(!raw, "the share line of %s is still in the chat as it was", what);
		return context.computeOnClient(c -> addLink(c).orElseThrow());
	}

	/** Clicks the link as the chat screen does; Xaero's opens its "add waypoint" screen. */
	private static Screen clickAddLink(ClientGameTestContext context, Style link, String what) {
		context.setScreen(() -> new ChatScreen("", false));
		context.waitTicks(2);
		context.runOnClient(c -> call(c.gui.screen(), "handleComponentClicked", link, false));
		check(waitClient(context, c -> c.gui.screen() != null && c.gui.screen().getClass().getName().equals(ADD_SCREEN), 40),
				"clicking Xaero's \"add\" link of %s did not open its add-waypoint screen (%s)", what,
				context.computeOnClient(c -> c.gui.screen() == null ? "no screen" : c.gui.screen().getClass().getName()));
		return context.computeOnClient(c -> c.gui.screen());
	}

	/** The waypoint on Xaero's add-waypoint screen: its name, position, colour and the dimension it goes to. */
	private static void checkAddScreen(ClientGameTestContext context, Screen screen, String name, BlockPos pos, Object dimension, String what) {
		context.runOnClient(c -> {
			List<?> edited = (List<?>) get(screen, "waypointsEdited");
			check(edited != null && edited.size() == 1, "Xaero's add-waypoint screen of %s has %s waypoints, not 1", what, edited == null ? "no" : edited.size());
			Object w = edited.getFirst();
			String got = (String) invoke(w, "getName");
			check(got.equals(name), "the waypoint of %s is named \"%s\", not \"%s\"", what, got, name);
			BlockPos at = new BlockPos((Integer) invoke(w, "getX"), (Integer) invoke(w, "getY"), (Integer) invoke(w, "getZ"));
			check(at.equals(pos), "the waypoint of %s is at %s, not %s", what, at.toShortString(), pos.toShortString());
			int color = ((Enum<?>) invoke(w, "getWaypointColor")).ordinal();
			check(color == XaeroShareText.COLOR_GOLD, "the waypoint of %s has Xaero's colour %d, not gold (%d)", what, color, XaeroShareText.COLOR_GOLD);
			Object world = get(screen, "defaultWorld");
			Object dim = invoke(world, "getDimId");
			check(dimension.equals(dim), "the waypoint of %s goes to the dimension %s, not %s", what, dim, dimension);
		});
	}

	private static int waypointCount(ClientGameTestContext context, Screen screen) {
		return context.computeOnClient(c -> (Integer) invoke(invoke(get(screen, "defaultWorld"), "getCurrentWaypointSet"), "size"));
	}

	/**
	 * 20-2: with Xaero's Minimap, the board's "この市場の座標" writes the coordinates and the share line; Xaero's turns the
	 * share line into its own message whose "add" link opens its add-waypoint screen with this market (name, the
	 * market's center, gold, the Overworld); confirming adds one waypoint. A share line for a market in the Nether,
	 * with "-", "_" and ":" in its name, opens the screen for the Nether with the name unchanged (the line is written
	 * to the chat as the board does, without a market there).
	 */
	static void shareLine(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		check(FabricLoader.getInstance().isModLoaded("xaerominimap"), "Xaero's Minimap is not loaded");
		check(FabricLoader.getInstance().isModLoaded("xaeroworldmap"), "Xaero's World Map is not loaded");
		ClientChecklistTests.ensureStall(s);
		// Xaero's knows the world only some ticks after joining.
		context.waitTicks(40);

		context.setScreen(() -> null);
		MarketScreen screen = ClientChecklistTests.openStall(s);
		context.clickScreenButton("screen." + NS + ".tab.board");
		check(waitClient(context, c -> get(screen, "board") != null, 60), "the board did not arrive");
		mouseAway(context);
		String here = "screen." + NS + ".board.map.here";
		check(ClientScreenCases.visible(context, here), "the market list of the board has no \"%s\"", text(here));
		MarketSnapshotS2C snapshot = snapshot(context, screen);
		String title = context.computeOnClient(c -> screen.getTitle().getString());
		context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
		context.clickScreenButton(here);
		mouseAway(context);
		ClientScreenCases.checkCoordsInChat(context, Component.literal(title), snapshot.center(), "this market");
		Style link = waitAddLink(context, "this market");
		context.setScreen(() -> null);
		context.waitTicks(2);
		screenshot(context, result, "20-2_xaero_chat");

		Screen add = clickAddLink(context, link, "this market");
		String name = title.length() > XaeroShareText.MAX_NAME ? title.substring(0, XaeroShareText.MAX_NAME) : title;
		checkAddScreen(context, add, name, snapshot.center(), Level.OVERWORLD, "this market");
		screenshot(context, result, "20-2_xaero_add");
		int before = waypointCount(context, add);
		AbstractWidget confirm = context.computeOnClient(c -> (AbstractWidget) get(add, add.getClass(), "confirmButton"));
		clickWidget(context, confirm);
		check(waitClient(context, c -> c.gui.screen() == null || !c.gui.screen().getClass().getName().equals(ADD_SCREEN), 40), "Xaero's add-waypoint screen did not close on confirm");
		check(waypointCount(context, add) == before + 1, "confirming did not add one waypoint (%d before, %d after)", before, waypointCount(context, add));

		// A market in the Nether, with "-", "_" and ":" in its name.
		context.setScreen(() -> null);
		context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
		String nether = "ネザー_港-1: 東";
		BlockPos pos = new BlockPos(-120, 70, 340);
		context.runOnClient(c -> c.player.sendSystemMessage(Component.literal(XaeroShareText.of(nether, pos.getX(), pos.getY(), pos.getZ(), "the_nether"))));
		Style netherLink = waitAddLink(context, "a market in the Nether");
		Screen netherAdd = clickAddLink(context, netherLink, "a market in the Nether");
		checkAddScreen(context, netherAdd, nether, pos, Level.NETHER, "a market in the Nether");
		pressEscape(context);
		context.setScreen(() -> null);
		context.waitTicks(2);
	}
}
