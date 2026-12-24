package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Resident;
import com.akf.tradeexpansion.market.ResidentService;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Client case of the residents list of the development tab (design Z-4, checklist 60-13): the button with the number of
 * residents, the rows (friendship, why they came, the ones on their way), the selected resident in the right panel, a
 * row's tooltip, the way back to the buildings, and the layout at every size in Japanese and English. The residents
 * are added to the market on the server without villagers and removed at the end.
 */
final class ClientResidentCases {
	private ClientResidentCases() {
	}

	private static final String T = "screen.ak_trade_expansion.town.residents";
	private static final int TOWN_HEADER_H = 10;
	/** Name indices not used by other cases. */
	private static final int FRIEND = 60;
	private static final int NEWCOMER = 61;
	private static final int TRAVELLER = 62;
	private static final Set<Integer> NAMES = Set.of(FRIEND, NEWCOMER, TRAVELLER);
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 1}, {1920, 1080, 2}, {1920, 1080, 3}, {1920, 1080, 4}};

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static String squeeze(String s) {
		return s.replaceAll("\\s", "").replace("…", "");
	}

	private static String shown(ClientGameTestContext context) {
		mouseAway(context);
		return squeeze(String.join("", strings(TextRecorder.capture(context))));
	}

	private static Button toggle(ClientGameTestContext context, MarketScreen screen) {
		return context.computeOnClient(c -> (Button) get(screen, "residentsButton"));
	}

	private static int index(MarketSnapshotS2C.ResidentsView view, int name) {
		for (int i = 0; i < view.list().size(); i++) if (view.list().get(i).name() == name) return i;
		throw new AssertionError("the residents list has no resident " + name + ": " + view.list());
	}

	/**
	 * Opens the town tab with the traveller still on its way: the server settles arrivals every 5 seconds (a villager that
	 * may also stand in the way of the click), so it is put on its way again, and once more if it arrived just then.
	 */
	private static MarketScreen openWithTraveller(Session s) {
		BlockPos stall = s.stall;
		for (int i = 0; ; i++) {
			s.context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				Market market = market(server, stall);
				for (Resident r : market.residents()) {
					net.minecraft.world.entity.Entity e = r.name() == TRAVELLER ? server.overworld().getEntity(r.entity()) : null;
					if (e != null) e.discard();
				}
				market.residents().removeIf(r -> r.name() == TRAVELLER);
				market.arrivals().removeIf(r -> r.name() == TRAVELLER);
				long now = MarketClock.now(server.overworld());
				market.arrivals().add(Resident.newcomer(UUID.randomUUID(), TRAVELLER, -1, now, Resident.Cause.INN, Optional.empty())
						.movedTo(UUID.randomUUID(), market.id(), now));
			});
			s.context.waitTicks(3);
			MarketScreen screen = ClientTownCases.openTown(s);
			if (i >= 3 || snapshot(s.context, screen).development().residents().list().stream()
					.anyMatch(r -> r.state() == MarketSnapshotS2C.ResidentView.ARRIVING)) return screen;
		}
	}

	/** 60-13: the residents list. */
	static void list(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		List<String> problems = new ArrayList<>();
		try {
			s.world.getServer().runOnServer(server -> {
				Market market = market(server, stall);
				long now = MarketClock.now(server.overworld());
				UUID me = player(server).getUUID();
				Resident friend = Resident.newcomer(UUID.randomUUID(), FRIEND, -1, now, Resident.Cause.INN, Optional.empty())
						.withBond(new Resident.Bond(me, 35.5, now, ResidentService.day(now), 2));
				Resident newcomer = Resident.newcomer(UUID.randomUUID(), NEWCOMER, -1, now - 3 * PriceModel.TICKS_PER_DAY, Resident.Cause.SHORTAGE, Optional.empty());
				market.residents().add(friend);
				market.residents().add(newcomer);
				MarketRegistry.get(server).setDirty();
			});
			MarketScreen screen = openWithTraveller(s);
			MarketSnapshotS2C.ResidentsView view = snapshot(context, screen).development().residents();
			check(view.enabled() && view.friendship(), "the snapshot has no residents list: %s", view);
			int living = (int) view.list().stream().filter(r -> r.state() != MarketSnapshotS2C.ResidentView.ARRIVING).count();
			Button button = toggle(context, screen);
			check(button.isVisible() && button.getMessage().getString().equals(text(T, living)), "the residents button says \"%s\" (visible %s), not \"%s\"",
					button.getMessage().getString(), button.isVisible(), text(T, living));
			clickWidget(context, button);
			mouseAway(context);
			check(toggle(context, screen).getMessage().getString().equals(text(T + ".back")), "the button does not say \"%s\" in the residents list", text(T + ".back"));
			String shown = shown(context);
			List<String> wanted = new ArrayList<>(List.of(text(T + ".header", living), text(T + ".arriving_count", view.list().size() - living),
					text(ResidentMath.nameKey(FRIEND)), text(ResidentMath.nameKey(NEWCOMER)), text(ResidentMath.nameKey(TRAVELLER)),
					text("resident.ak_trade_expansion.friendship.2"), text(T + ".state.1"), text(T + ".state.3"), text(T + ".footer"), text(T + ".hint")));
			for (String line : wanted) check(shown.contains(squeeze(line)), "the residents list does not say \"%s\": %s", line, shown);
			screenshot(context, result, "60-13_residents");

			// The friend selected: its favourite, the friendship and today's gift in the right panel.
			int friend = index(view, FRIEND);
			MarketSnapshotS2C.ResidentView row = view.list().get(friend);
			check(row.favorite().isPresent() && row.giftedToday() && Math.abs(row.points() - 35.5) < 0.4, "the friend's row: %s", row);
			String favourite = new ItemStack(BuiltInRegistries.ITEM.getValue(row.favorite().get())).getHoverName().getString();
			context.runOnClient(c -> set(screen, "selectedResident", friend));
			shown = shown(context);
			for (String line : List.of(text(T + ".cause.0"), text(T + ".favorite"), "35/60", text(T + ".gifted.short"))) {
				check(shown.contains(squeeze(line)), "the selected resident's panel does not say \"%s\": %s", line, shown);
			}
			// The favourite's name may be cut to the panel's width: its first characters are there.
			check(shown.contains(squeeze(favourite).substring(0, Math.min(3, squeeze(favourite).length()))), "the panel does not show the favourite %s: %s", favourite, shown);
			screenshot(context, result, "60-13_resident_selected");

			// A row's tooltip: why it came, the favourite, the friendship, where it is.
			int n = view.list().size();
			int rowH = context.computeOnClient(c -> (Integer) call(screen, "townRowH", n));
			int top = context.computeOnClient(c -> topPos(screen)) + constant(MarketScreen.class, "LIST_Y") + TOWN_HEADER_H;
			moveTo(context, listX(context, screen) + 60, top + friend * rowH + rowH / 2.0);
			context.waitTicks(3);
			String tip = squeeze(String.join("", strings(tooltip(TextRecorder.capture(context)))));
			for (String line : List.of(text(T + ".favorite.line", favourite), text(T + ".unsettled"), text(T + ".away"), text(T + ".gifted"))) {
				check(tip.contains(squeeze(line)), "the row's tooltip does not say \"%s\": %s", line, tip);
			}
			screenshot(context, result, "60-13_resident_tooltip");
			mouseAway(context);

			// Back to the buildings: the donations again.
			clickWidget(context, toggle(context, screen));
			mouseAway(context);
			@SuppressWarnings("unchecked")
			List<Button> donations = context.computeOnClient(c -> (List<Button>) get(screen, "townWidgets"));
			check(donations.getFirst().isVisible() && toggle(context, screen).getMessage().getString().equals(text(T, living)),
					"\"%s\" did not go back to the buildings", text(T + ".back"));
			context.setScreen(() -> null);

			// The layout of the list with the friend selected, at every size, in Japanese and English.
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen sized = openWithTraveller(s);
				for (int[] size : SIZES) {
					context.getInput().resizeWindow(size[0], size[1]);
					context.runOnClient(client -> {
						client.options.guiScale().set(size[2]);
						client.resizeGui();
					});
					context.waitTicks(3);
					context.runOnClient(c -> {
						set(sized, "residentsMode", true);
						set(sized, "selectedResident", friend);
						call(sized, "updateButtons");
					});
					String where = String.format("%s %dx%d GUI %s residents", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					if (language.equals("en_us") && size == SIZES[0]) screenshot(context, result, "60-13_residents_en");
				}
				context.setScreen(() -> null);
			}
		} finally {
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(client -> {
				client.options.guiScale().set(0);
				client.resizeGui();
			});
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			mouseAway(context);
			context.setScreen(() -> null);
			s.world.getServer().runOnServer(server -> {
				Market market = market(server, stall);
				// The traveller may have arrived meanwhile (a villager was spawned for it): remove the villagers too.
				for (Resident r : market.residents()) {
					if (!NAMES.contains(r.name())) continue;
					net.minecraft.world.entity.Entity e = server.overworld().getEntity(r.entity());
					if (e != null) e.discard();
				}
				market.residents().removeIf(r -> NAMES.contains(r.name()));
				market.arrivals().removeIf(r -> NAMES.contains(r.name()));
				MarketRegistry.get(server).setDirty();
			});
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}
}
