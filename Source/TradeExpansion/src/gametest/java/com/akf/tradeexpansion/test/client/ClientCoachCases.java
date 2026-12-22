package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.CoachScreen;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.CoachS2C;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Client case of the coach's screen (design C-8, checklist 51-6): a made-up view of nine destinations (card payment,
 * cargo on the fare) and one with none, opened at every size in Japanese and English. No texts on top of each other
 * or off the screen, the rows shown fit the screen and the mouse wheel moves them, and with no destination the screen
 * tells how to get one. The server's side (fares, riding) is the server case {@code coach}.
 */
final class ClientCoachCases {
	private ClientCoachCases() {
	}

	private static final String S = "screen.ak_trade_expansion.coach.";
	private static final int[][] SIZES = {{854, 480, 0}, {854, 480, 4}, {1920, 1080, 1}, {1920, 1080, 2}, {1920, 1080, 3}, {1920, 1080, 4}};

	private static void resize(ClientGameTestContext context, int[] size) {
		context.getInput().resizeWindow(size[0], size[1]);
		context.runOnClient(client -> {
			client.options.guiScale().set(size[2]);
			client.resizeGui();
		});
		context.waitTicks(3);
	}

	/** Nine markets, the long names first (one is very long), half by rail; card payment and cargo on the fare. */
	private static CoachS2C view(boolean destinations) {
		List<CoachS2C.Destination> list = new ArrayList<>();
		if (destinations) {
			String[] names = {"とても長い名前の港町の大きな市場（東の果て）", "Riverside Market of the Old Kingdom", "北の村", "砂丘の市場", "Taiga Hamlet",
					"湖のほとりの村", "Mesa Trading Post", "竹林の里", "雪原の町"};
			for (int i = 0; i < names.length; i++) {
				int distance = 300 + i * 450;
				list.add(new CoachS2C.Destination(1000 + i, Component.literal(names[i]), distance * (i % 2 == 0 ? 1 : -1), distance / 2, distance,
						i % 2 == 0, 12_345 + i * 1_000L));
			}
		}
		return new CoachS2C(true, false, TradeResult.SUCCESS, 1, Component.literal("とても長い名前の駅前の市場"), list, 4_500, 450, false, 0, true);
	}

	private static CoachScreen open(ClientGameTestContext context, CoachS2C data) {
		context.setScreen(() -> new CoachScreen(data));
		context.waitForScreen(CoachScreen.class);
		context.waitTicks(2);
		return context.computeOnClient(client -> (CoachScreen) client.gui.screen());
	}

	/** The names of the destinations drawn now, from the made-up view. */
	private static List<String> shownNames(ClientGameTestContext context, CoachS2C data) {
		mouseAway(context);
		context.waitTicks(2);
		List<String> texts = strings(TextRecorder.capture(context));
		List<String> names = new ArrayList<>();
		for (CoachS2C.Destination d : data.destinations()) {
			String name = d.name().getString();
			// A long name is shrunk or cut with "…": its first part is there.
			if (texts.stream().anyMatch(t -> t.equals(name) || t.endsWith("…") && name.startsWith(t.substring(0, t.length() - 1)) && t.length() > 2)) {
				names.add(name);
			}
		}
		return names;
	}

	/**
	 * 51-6: the screen at every size, in Japanese and English: no texts on top of each other or off the screen; the
	 * rows shown fit the screen, the wheel moves them by one ("1-N / 9" in the title row); with no destination, how to
	 * get one is shown.
	 */
	static void screen(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		List<String> problems = new ArrayList<>();
		CoachS2C many = view(true);
		CoachS2C none = view(false);
		try {
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size);
					String where = String.format("%s %dx%d GUI %s coach", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					CoachScreen screen = open(context, many);
					ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					List<String> first = shownNames(context, many);
					check(!first.isEmpty() && first.getFirst().equals(many.destinations().getFirst().name().getString()),
							"%s: the first destination is not shown first: %s", where, first);
					// The fares of the rows shown, as the screen writes them.
					List<String> texts = strings(TextRecorder.capture(context));
					String fare = CoinItem.formatCopper(many.destinations().getFirst().fare());
					check(texts.contains(fare), "%s: no fare %s: %s", where, fare, texts);
					String more = "1-" + first.size() + " / " + many.destinations().size();
					check(texts.contains(more), "%s: no \"%s\" in the title row: %s", where, more, texts);
					context.runOnClient(c -> screen.mouseScrolled(c.getWindow().getGuiScaledWidth() / 2.0, c.getWindow().getGuiScaledHeight() / 2.0, 0, -1));
					context.waitTicks(2);
					List<String> scrolled = shownNames(context, many);
					check(!scrolled.isEmpty() && scrolled.getFirst().equals(many.destinations().get(1).name().getString()),
							"%s: the wheel did not move the rows by one: %s", where, scrolled);
					ClientChecklistTests.checkLayout(context, result, where + " scrolled", false, problems, null);
					if (size == SIZES[1]) screenshot(context, result, "51-6_coach_" + language + "_854x480_gui4");
					if (size == SIZES[0]) screenshot(context, result, "51-6_coach_" + language);

					open(context, none);
					ClientChecklistTests.checkLayout(context, result, where + " none", false, problems, null);
					String how = squeeze(Component.translatable(S + "none").getString());
					String shown = squeeze(String.join("", strings(TextRecorder.capture(context))));
					check(shown.contains(how.substring(0, Math.min(12, how.length()))), "%s: with no destination, \"%s\" is not shown: %s", where, how, shown);
					if (size == SIZES[1]) screenshot(context, result, "51-6_coach_none_" + language);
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
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static String squeeze(String s) {
		return s.replaceAll("\\s", "").replace("…", "");
	}
}
