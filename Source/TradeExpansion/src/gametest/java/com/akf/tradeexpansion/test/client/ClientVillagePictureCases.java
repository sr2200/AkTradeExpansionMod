package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.client.NotebookScreen;
import com.akf.tradeexpansion.core.LedgerMath;
import com.akf.tradeexpansion.data.FacilityCatalog;
import com.akf.tradeexpansion.data.FacilityDefinition;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.data.WorkGoals;
import com.akf.tradeexpansion.development.FacilityBuilder;
import com.akf.tradeexpansion.development.SiteFinder;
import com.akf.tradeexpansion.development.WorkSiteDecor;
import com.akf.tradeexpansion.lottery.LotteryTicket;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.SettlementSpots;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.NotebookS2C;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * More pictures for a person to look at (see {@link ClientPictureCases}): the life of a village (work goals, their decor,
 * the tooltips of the villagers' work), small items, the places suggested for settlements and buildings among the houses
 * of a generated village; and the keyboard moving over the trade screen.
 */
final class ClientVillagePictureCases {
	private ClientVillagePictureCases() {
	}

	private static final String S = "screen.ak_trade_expansion.";
	private static final List<String> LANGUAGES = List.of(ClientChecklistTests.LANGUAGE, "en_us");

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static void resize(ClientGameTestContext context, int width, int height, int guiScale) {
		context.getInput().resizeWindow(width, height);
		context.runOnClient(client -> {
			client.options.guiScale().set(guiScale);
			client.resizeGui();
		});
		context.waitTicks(3);
	}

	private static void reset(ClientGameTestContext context) {
		context.setScreen(() -> null);
		resize(context, 854, 480, 0);
		ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
		mouseAway(context);
	}

	private static void none(List<String> problems) {
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static String squeeze(String text) {
		return text.replaceAll("\\s", "");
	}

	/** The tooltip under the mouse at {@code x, y}: on the screen, with every one of {@code lines} in it; a picture of it. */
	private static void tooltipAt(ClientGameTestContext context, CaseResult.Builder result, double x, double y, List<String> lines, String shot, List<String> problems) {
		moveTo(context, x, y);
		context.waitTicks(2);
		try {
			List<TextRecorder.Text> tip = ClientDisplayCases.tip(context);
			// The game's own inventory: its tooltip is not told apart from the other texts.
			if (context.computeOnClient(c -> c.gui.screen() instanceof InventoryScreen)) {
				tip = TextRecorder.capture(context);
				int[] size = context.computeOnClient(c -> new int[] {c.getWindow().getGuiScaledWidth(), c.getWindow().getGuiScaledHeight()});
				tip.stream().filter(t -> t.x0() < 0 || t.y0() < 0 || t.x1() > size[0] || t.y1() > size[1]).forEach(t -> problems.add(shot + ": off the screen: " + t.text()));
			}
			String all = squeeze(String.join("", strings(tip)));
			for (String line : lines) if (!all.contains(squeeze(line))) problems.add(shot + ": the tooltip has no \"" + line + "\": " + all);
		} catch (AssertionError e) {
			problems.add(shot + ": " + e.getMessage());
		}
		screenshot(context, result, shot);
		mouseAway(context);
	}

	/** A copy of {@code record} with some of its components replaced (by name). */
	@SuppressWarnings("unchecked")
	private static <T extends Record> T with(T record, Map<String, Object> changes) {
		var components = record.getClass().getRecordComponents();
		Class<?>[] types = new Class<?>[components.length];
		Object[] values = new Object[components.length];
		int changed = 0;
		try {
			for (int i = 0; i < components.length; i++) {
				types[i] = components[i].getType();
				components[i].getAccessor().setAccessible(true);
				if (changes.containsKey(components[i].getName())) {
					values[i] = changes.get(components[i].getName());
					changed++;
				} else values[i] = components[i].getAccessor().invoke(record);
			}
			check(changed == changes.size(), "%s has not all of %s", record.getClass().getSimpleName(), changes.keySet());
			var constructor = record.getClass().getDeclaredConstructor(types);
			constructor.setAccessible(true);
			return (T) constructor.newInstance(values);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot copy " + record, e);
		}
	}

	private static int listY(ClientGameTestContext context, MarketScreen screen) {
		return context.computeOnClient(c -> topPos(screen)) + constant(MarketScreen.class, "LIST_Y");
	}

	/** 64-12: the panel of each work goal, half done, with two sites, and the tooltips of its name and of a material. */
	static void workGoal(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		List<String> problems = new ArrayList<>();
		List<Identifier> goals = s.world.getServer().computeOnServer(server -> List.copyOf(WorkGoals.all().keySet()));
		Market.Goal before = s.world.getServer().computeOnServer(server -> market(server, s.stall).goal());
		Map<Identifier, Integer> sites = s.world.getServer().computeOnServer(server -> new LinkedHashMap<>(market(server, s.stall).workSites()));
		try {
			for (int i = 0; i < goals.size(); i++) {
				Identifier id = goals.get(i);
				boolean fresh = i == 0; // nothing given yet: the footer counts the days left
				s.world.getServer().runOnServer(server -> {
					Market market = market(server, s.stall);
					WorkGoals.Definition def = WorkGoals.get(id);
					Map<String, Integer> given = new LinkedHashMap<>();
					if (!fresh) def.materials().stream().limit(1).forEach(w -> given.put(w.key(), 1_000));
					ServerPlayer player = player(server);
					market.setGoal(new Market.Goal(id, 3, Math.floorDiv(MarketClock.now(server.overworld()), 24_000L), given, fresh ? 0 : 777,
							fresh ? List.of() : List.of(new Market.Help(player.getUUID(), player.getScoreboardName(), 1_234))));
					market.workSites().clear();
					if (!fresh) for (Identifier site : goals) market.workSites().put(site, 2);
				});
				MarketScreen screen = ClientDisplayCases.reopen(s);
				context.clickScreenButton(S + "tab.town");
				context.waitTicks(5);
				AbstractWidget goalButton = context.computeOnClient(c -> (AbstractWidget) get(screen, "goalButton"));
				clickWidget(context, goalButton);
				context.waitTicks(3);
				for (String language : LANGUAGES) {
					ClientChecklistTests.setLanguage(context, language);
					resize(context, 854, 480, 4);
					String at = id.getPath() + "_" + language;
					String name = text("work_goal." + id.getNamespace() + "." + id.getPath());
					String shown = squeeze(String.join("", strings(TextRecorder.capture(context))));
					if (!shown.contains(squeeze(text(S + "town.goal.coins")))) problems.add(at + ": the goal's panel is not shown: " + shown);
					ClientChecklistTests.checkLayout(context, result, "64-12_goal " + at, true, problems, null);
					tooltipAt(context, result, listX(context, screen) + 30, listY(context, screen) + 5, List.of(name), "64-12_goal_tooltip_" + at, problems);
					if (i == 1) tooltipAt(context, result, listX(context, screen) + 30, listY(context, screen) + 16, List.of(), "64-12_goal_material_" + at, problems);
				}
				ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
				resize(context, 854, 480, 0);
			}
		} finally {
			reset(context);
			s.world.getServer().runOnServer(server -> {
				Market market = market(server, s.stall);
				market.setGoal(before);
				market.workSites().clear();
				market.workSites().putAll(sites);
			});
		}
		none(problems);
	}

	/** 64-1 / 64-3 / 64-6 / 64-9: the tooltips of goods the villagers make and buy, of the village's trait and of the carts. */
	static void villageLife(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		List<String> problems = new ArrayList<>();
		try {
			MarketScreen screen = ClientDisplayCases.reopen(s);
			context.clickScreenButton(S + "tab.buy");
			context.waitTicks(3);
			MarketSnapshotS2C real = snapshot(context, screen);
			Identifier good = visibleGoods(context, screen).stream().filter(v -> !v.special() && v.patch().isEmpty() && v.buy()).findFirst().orElseThrow().goods();
			List<MarketSnapshotS2C.GoodView> goods = real.goods().stream().map(v -> !v.goods().equals(good) ? v
					: with(v, Map.of("workMultiplier", 1.3, "workPriceMultiplier", 0.92, "shoppingPerDay", 12.5, "shoppingPriceMultiplier", 1.2, "rainMultiplier", 0.85))).toList();
			for (String trait : com.akf.tradeexpansion.core.VillageWorkMath.TRAITS.keySet()) {
				MarketSnapshotS2C made = with(real, Map.of("goods", goods, "villageTrait", trait,
						"cart", Optional.of(new MarketSnapshotS2C.CartView(Component.literal("Frontier Market #2"), 24, 18, 1))));
				for (String language : LANGUAGES) {
					ClientChecklistTests.setLanguage(context, language);
					resize(context, 854, 480, 4);
					context.runOnClient(c -> set(screen, "snapshot", made));
					int left = context.computeOnClient(c -> leftPos(screen)), top = context.computeOnClient(c -> topPos(screen));
					tooltipAt(context, result, left + 12, top + 9, List.of(text(S + "village_trait." + trait), text(S + "village_trait." + trait + ".desc"), "Frontier Market #2"),
							"64-5_trait_" + trait + "_" + language, problems);
				}
			}
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				resize(context, 854, 480, 4);
				context.runOnClient(c -> set(screen, "snapshot", with(real, Map.of("goods", goods))));
				int y = showRow(context, screen, good);
				tooltipAt(context, result, listX(context, screen) + 40, y + 5, List.of(text(S + "village_work.tooltip_price", "×1.30", "×0.92"),
						text(S + "village_shopping.tooltip", "12.5", "×1.20")), "64-1_village_work_" + language, problems);
			}
		} finally {
			reset(context);
		}
		none(problems);
	}

	/** 59-11 / 59-12: the tooltip of a share moved by market events, at its longest (the longest names, two events and a campaign). */
	static void stockEvents(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		List<String> problems = new ArrayList<>();
		try {
			MarketScreen screen = ClientDisplayCases.reopen(s);
			context.clickScreenButton(S + "tab.bank");
			context.waitTicks(5);
			clickWidget(context, text(S + "bank.mode.stocks"));
			context.waitTicks(3);
			Object bank = get(screen, "bankTab");
			StocksS2C real = context.computeOnClient(c -> (StocksS2C) get(bank, "stocks"));
			List<Identifier> events = new ArrayList<>(MarketEvents.all().keySet());
			events.sort((a, b) -> Integer.compare(MarketEvents.name(b).getString().length(), MarketEvents.name(a).getString().length()));
			List<StocksS2C.Row> rows = new ArrayList<>();
			for (Identifier guild : RivalGuilds.all().keySet()) {
				rows.add(new StocksS2C.Row(guild, true, 123, 110, List.of(100L, 104L, 99L, 110L, 123L), 100, 10_000, Identifier.withDefaultNamespace("iron_ingot"), true,
						Component.literal("Frontier Market #2"), 2, List.of(new StocksS2C.EventLine(events.get(0), true, false, 3),
						new StocksS2C.EventLine(events.get(1), false, true, 0)), 1_229, 800, 110));
			}
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				resize(context, 854, 480, 4);
				context.runOnClient(c -> set(bank, "stocks", new StocksS2C(true, true, real.fee(), real.maxShares(), 0.01, 7, 3, rows)));
				tooltipAt(context, result, listX(context, screen) + 40, listY(context, screen) + 7,
						List.of(text(S + "stocks.event.up", MarketEvents.name(events.get(0)), 3), text(S + "stocks.event.forecast.down", MarketEvents.name(events.get(1)))),
						"59-11_stock_events_" + language, problems);
			}
		} finally {
			reset(context);
		}
		none(problems);
	}

	/** 58-3 / 63-34: a ticket of ten numbers, the scratch card and the twelve antiques in the inventory, and their tooltips. */
	static void smallItems(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		List<String> problems = new ArrayList<>();
		ItemStack[] kept = s.world.getServer().computeOnServer(server -> {
			var inventory = player(server).getInventory();
			ItemStack[] all = new ItemStack[36];
			for (int i = 0; i < 36; i++) all[i] = inventory.getItem(i).copy();
			ItemStack ticket = new ItemStack(ModItems.LOTTERY_TICKET);
			ticket.set(ModDataComponents.LOTTERY_TICKET, new LotteryTicket(12, List.of(7, 42, 108, 256, 333, 404, 512, 777, 900, 999)));
			for (int i = 0; i < 36; i++) inventory.setItem(i, ItemStack.EMPTY);
			inventory.setItem(9, ticket);
			inventory.setItem(10, new ItemStack(ModItems.SCRATCH_CARD, 5));
			List<Item> antiques = ModItems.ANTIQUES;
			for (int i = 0; i < antiques.size(); i++) inventory.setItem(18 + i, new ItemStack(antiques.get(i)));
			return all;
		});
		try {
			context.setScreen(() -> null);
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyInventory);
			context.waitForScreen(InventoryScreen.class);
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				resize(context, 854, 480, 4);
				InventoryScreen screen = (InventoryScreen) context.computeOnClient(c -> c.gui.screen());
				mouseAway(context);
				screenshot(context, result, "63-34_items_" + language);
				for (int i = 0; i < 2 + ModItems.ANTIQUES.size(); i++) {
					int index = i < 2 ? 9 + i : 16 + i;
					double[] at = context.computeOnClient(c -> screen.getMenu().slots.stream()
							.filter(slot -> slot.container == c.player.getInventory() && slot.getContainerSlot() == index)
							.map(slot -> new double[] {leftPos(screen) + slot.x + 8, topPos(screen) + slot.y + 8}).findFirst().orElseThrow());
					String name = context.computeOnClient(c -> c.player.getInventory().getItem(index).getHoverName().getString());
					tooltipAt(context, result, at[0], at[1], i == 0 ? List.of(name, "007", "999") : List.of(name),
							(i == 0 ? "58-3_ticket_" : i == 1 ? "58-6_scratch_" : "63-34_antique" + (i - 1) + "_") + language, problems);
				}
			}
		} finally {
			reset(context);
			s.world.getServer().runOnServer(server -> {
				for (int i = 0; i < 36; i++) player(server).getInventory().setItem(i, kept[i]);
			});
			context.waitTicks(2);
		}
		none(problems);
	}

	/**
	 * 40-11 / 40-16: the tooltip of a day in the notebook (its best goods, the longest names) and the morning report in
	 * the chat of the default width: no line is wrapped.
	 */
	static void notebookDay(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		List<String> problems = new ArrayList<>();
		try {
			s.world.getServer().runOnServer(server -> LedgerService.send(player(server), true));
			context.waitForScreen(NotebookScreen.class);
			context.waitTicks(3);
			NotebookS2C real = context.computeOnClient(c -> (NotebookS2C) get(c.gui.screen(), "data"));
			List<Identifier> goods = new ArrayList<>(com.akf.tradeexpansion.data.GoodsCatalog.all().keySet());
			LedgerMath.Day sum = s.world.getServer().computeOnServer(server -> {
				LedgerMath.Day day = new LedgerMath.Day(3);
				goods.sort((a, b) -> Integer.compare(new ItemStack(item(b)).getHoverName().getString().length(), new ItemStack(item(a)).getHoverName().getString().length()));
				for (int i = 0; i < 3; i++) day.sold(goods.get(i).toString(), 64 + i, 12_345 + 100L * i, 2_345);
				day.bought(3_456);
				day.quest(1_500, 0);
				day.staff(-240);
				return day;
			});
			s.world.getServer().runOnServer(server -> {
				var ledger = com.akf.tradeexpansion.notebook.Ledger.get(server);
				var book = ledger.book(player(server).getUUID());
				int keep = com.akf.tradeexpansion.config.TradeExpansionConfig.get().notebook.keepDays;
				LedgerMath.Day day = book.day(LedgerService.today(server), keep);
				day.add(sum);
				ledger.setDirty();
				LedgerService.send(player(server), true);
			});
			check(waitClient(context, c -> c.gui.screen() instanceof NotebookScreen n && get(n, "data") != real, 40), "the notebook was not sent again");
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				resize(context, 854, 480, 4);
				if (!context.computeOnClient(c -> String.valueOf(get(c.gui.screen(), "tab")).equalsIgnoreCase("days"))) clickWidget(context, text(S + "notebook.tab.days"));
				context.waitTicks(2);
				String sales = context.computeOnClient(c -> {
					NotebookS2C data = (NotebookS2C) get(c.gui.screen(), "data");
					return com.akf.tradeexpansion.item.CoinItem.formatCopper(data.days().stream().max(java.util.Comparator.comparingLong(NotebookS2C.DayView::day)).orElseThrow().sales());
				});
				TextRecorder.Text row = TextRecorder.capture(context).stream().filter(t -> t.text().equals(sales)).findFirst().orElseThrow(() -> new AssertionError("no row of today with " + sales));
				tooltipAt(context, result, (row.x0() + row.x1()) / 2.0, (row.y0() + row.y1()) / 2.0, List.of(text(S + "notebook.best")), "40-11_day_tooltip_" + language, problems);
			}
			for (String language : LANGUAGES) {
				reset(context);
				ClientChecklistTests.setLanguage(context, language);
				context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
				s.world.getServer().runOnServer(server -> LedgerService.report(player(server), sum, 3, 3, List.of()).forEach(player(server)::sendSystemMessage));
				context.waitTicks(5);
				String header = text("notebook.ak_trade_expansion.report.header", 4);
				String shown = squeeze(String.join("", strings(TextRecorder.capture(context))));
				if (!shown.contains(squeeze(header))) problems.add("the chat does not show \"" + header + "\": " + shown);
				screenshot(context, result, "40-16_morning_report_" + language);
			}
		} finally {
			reset(context);
		}
		none(problems);
	}

	/**
	 * 19-7: Minecraft 26.4 moves over the slots with the keyboard: on every tab, whatever Tab and the arrow keys reach is
	 * shown and on the screen (a slot or a button of another tab is never focused), and the slots are reached.
	 */
	static void keyboard(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		List<String> problems = new ArrayList<>();
		int[] keys = {com.mojang.blaze3d.platform.InputConstants.KEY_TAB, com.mojang.blaze3d.platform.InputConstants.KEY_DOWN, com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT,
				com.mojang.blaze3d.platform.InputConstants.KEY_UP, com.mojang.blaze3d.platform.InputConstants.KEY_LEFT};
		int tabs = 0;
		try {
			for (String tab : List.of("buy", "sell", "quest", "town", "staff", "bank", "board", "company")) {
				MarketScreen screen = ClientDisplayCases.reopen(s);
				if (!context.tryClickScreenButton(S + "tab." + tab)) {
					AutotestReport.LOGGER.info("KEYBOARD {}: this market has no such tab", tab);
					continue;
				}
				tabs++;
				context.waitTicks(3);
				int slots = 0;
				java.util.Set<GuiEventListener> reached = new java.util.HashSet<>();
				for (int i = 0; i < 72; i++) {
					context.getInput().pressKey(keys[i % 24 < 12 ? 0 : 1 + i % 4]);
					context.waitTick();
					if (context.computeOnClient(c -> c.gui.screen()) != screen) {
						problems.add(tab + ": a key closed the screen");
						break;
					}
					String[] bad = new String[1];
					GuiEventListener focus = context.computeOnClient(c -> {
						GuiEventListener f = screen;
						while (f instanceof ContainerEventHandler h && h.getFocused() != null) f = h.getFocused();
						if (f instanceof AbstractWidget w && (!w.isVisible() || !w.isActive() || w.getX() < 0 || w.getY() < 0
								|| w.getRight() > screen.width || w.getBottom() > screen.height)) {
							bad[0] = w.getClass().getSimpleName() + " \"" + w.getMessage().getString() + "\" at " + w.getX() + "," + w.getY();
						}
						return f;
					});
					if (bad[0] != null) problems.add(tab + ": the focus is on the hidden " + bad[0]);
					if (reached.add(focus) && focus instanceof SlotWidget) slots++;
				}
				AutotestReport.LOGGER.info("KEYBOARD {}: {} widgets reached, {} of them slots", tab, reached.size(), slots);
				if (slots == 0) problems.add(tab + ": no slot is reached with the keyboard");
				screenshot(context, result, "19-7_keyboard_" + tab);
			}
			check(tabs >= 6, "only %d tabs", tabs);
		} finally {
			reset(context);
		}
		none(problems);
	}

	/**
	 * 12-15: a villager with twelve trades: after scrolling with the wheel, and after choosing trades further down with the
	 * keyboard, every coin price shown is on the row of its own trade.
	 */
	static void villagerList(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		context.setScreen(() -> null);
		BlockPos at = s.world.getServer().computeOnServer(server -> player(server).blockPosition()).east(2);
		UUID id = ClientScreenCases.farmer(s, at);
		List<String> problems = new ArrayList<>();
		try {
			s.world.getServer().runOnServer(server -> {
				var villager = (net.minecraft.world.entity.npc.villager.Villager) server.overworld().getEntity(id);
				var offers = new net.minecraft.world.item.trading.MerchantOffers();
				for (int i = 1; i <= 12; i++) {
					offers.add(new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(net.minecraft.world.item.Items.EMERALD, i * 2),
							new ItemStack(net.minecraft.world.item.Items.BELL, i), 12, 1, 0.05f));
				}
				villager.setOffers(offers);
			});
			var screen = ClientResidentMoreCases.openTrades(context, at);
			int left = context.computeOnClient(c -> leftPos(screen)), top = context.computeOnClient(c -> topPos(screen));
			onTheirRows(context, screen, "at the top", problems);
			String first = context.computeOnClient(c -> com.akf.tradeexpansion.item.CoinItem.formatCopper(com.akf.tradeexpansion.villager.VillagerCoins.price(c.player, 0)));
			moveTo(context, left + 49, top + 60);
			for (int i = 0; i < 30; i++) context.getInput().scroll(-1);
			context.waitTicks(3);
			mouseAway(context);
			onTheirRows(context, screen, "scrolled", problems);
			if (strings(TextRecorder.capture(context)).contains(first)) problems.add("the list did not scroll: the first price is still shown");
			screenshot(context, result, "12-15_trades_scrolled");

			var again = ClientResidentMoreCases.openTrades(context, at);
			for (int i = 0; i < 20 && context.computeOnClient(c -> focus(again)).isEmpty(); i++) context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_TAB);
			for (int i = 0; i < 9; i++) {
				context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_DOWN);
				context.waitTick();
			}
			context.waitTicks(3);
			String focused = context.computeOnClient(c -> focus(again));
			if (!focused.contains("Trade")) problems.add("the keyboard did not reach the trades but " + focused);
			onTheirRows(context, again, "chosen with the keyboard", problems);
			screenshot(context, result, "12-15_trades_keyboard");
		} finally {
			context.runOnClient(c -> {
				if (c.player != null && c.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.MerchantScreen) c.player.closeContainer();
			});
			s.world.getServer().runOnServer(server -> {
				var villager = server.overworld().getEntity(id);
				if (villager != null) villager.discard();
			});
			mouseAway(context);
			context.waitTicks(3);
		}
		none(problems);
	}

	/** The class of the focused widget, "" for none. */
	private static String focus(net.minecraft.client.gui.screens.Screen screen) {
		GuiEventListener f = screen;
		while (f instanceof ContainerEventHandler h && h.getFocused() != null) f = h.getFocused();
		return f == screen ? "" : f.getClass().getName();
	}

	private static void buttons(ContainerEventHandler parent, List<AbstractWidget> out) {
		for (GuiEventListener child : parent.children()) {
			if (child instanceof AbstractWidget w && w.getClass().getName().endsWith("TradeOfferButton")) out.add(w);
			else if (child instanceof ContainerEventHandler h) buttons(h, out);
		}
	}

	/** Each coin price drawn lies on the trade button it belongs to; at least six are shown. */
	private static void onTheirRows(ClientGameTestContext context, net.minecraft.client.gui.screens.inventory.MerchantScreen screen, String where, List<String> problems) {
		Map<String, int[]> rows = context.computeOnClient(c -> {
			List<AbstractWidget> buttons = new ArrayList<>();
			buttons(screen, buttons);
			Map<String, int[]> map = new LinkedHashMap<>();
			for (int i = 0; i < buttons.size(); i++) {
				map.put(com.akf.tradeexpansion.item.CoinItem.formatCopper(com.akf.tradeexpansion.villager.VillagerCoins.price(c.player, i)),
						new int[] {buttons.get(i).getX() + 5, buttons.get(i).getY() + 10});
			}
			return map;
		});
		if (rows.size() != 12) problems.add(where + ": " + rows.size() + " trades with prices of their own, not 12");
		int shown = 0;
		int left = context.computeOnClient(c -> leftPos(screen));
		for (TextRecorder.Text t : TextRecorder.capture(context)) {
			int[] at = rows.get(t.text());
			if (at == null || t.x0() > left + 60) continue; // also the line under the payment slots
			shown++;
			if (Math.abs(t.x0() - at[0]) > 1 || Math.abs(t.y0() - at[1]) > 1) problems.add(where + ": the price " + t + " is not on its trade at " + at[0] + "," + at[1]);
		}
		if (shown < 6) problems.add(where + ": only " + shown + " prices are shown");
	}

	// ---- a generated village

	private static final List<String> TIMBER = List.of("quest_hall", "warehouse", "inn", "tavern", "appraiser", "wholesaler", "workshop", "school");

	/**
	 * 65-17 / 64-14 / 22-54 / 22-59: in a normal world (fixed seed): the places suggested for a settlement (how long the first
	 * search takes, pictures of the places and of the notebook's map), and the timber houses and the work sites' decor put
	 * up around the stall of a generated village, from the outside and (the houses) from the inside.
	 */
	static void normalWorld(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		TestSingleplayerContext world = context.worldBuilder().adjustSettings(PostScreenshots::normalWorld).create();
		List<String> problems = new ArrayList<>();
		try {
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			world.getServer().runCommand("time set 6000");
			world.getServer().runCommand("weather clear");
			PostScreenshots.Village village = world.getServer().computeOnServer(PostScreenshots::prepareVillage);
			world.getServer().runCommand(String.format("tp @a %d %d %d", village.stall().getX(), village.stall().getY() + 1, village.stall().getZ()));
			context.waitTicks(20);

			// As after some play: the player looked at the prices of the markets around.
			world.getServer().runOnServer(server -> {
				for (Market market : MarketRegistry.get(server).inDimension(server.overworld().dimension())) {
					LedgerService.notePrices(player(server), market, com.akf.tradeexpansion.market.MarketUpkeep.touch(server.overworld(), market));
				}
			});
			long[] nanos = new long[2];
			List<SettlementSpots.Suggestion> spots = world.getServer().computeOnServer(server -> {
				long start = System.nanoTime();
				List<SettlementSpots.Suggestion> first = SettlementSpots.suggest(player(server));
				nanos[0] = System.nanoTime() - start;
				start = System.nanoTime();
				SettlementSpots.suggest(player(server));
				nanos[1] = System.nanoTime() - start;
				return first;
			});
			AutotestReport.LOGGER.info("SPOTS first search {} ms, again {} ms", nanos[0] / 1_000_000.0, nanos[1] / 1_000_000.0);
			check(!spots.isEmpty(), "no places are suggested in a normal world");
			world.getServer().runOnServer(server -> {
				player(server).getInventory().setItem(20, new ItemStack(ModItems.SETTLEMENT_PERMIT));
				LedgerService.send(player(server), true);
			});
			context.waitForScreen(NotebookScreen.class);
			context.waitTicks(2);
			clickWidget(context, text(S + "notebook.tab.survey"));
			context.waitTicks(2);
			mouseAway(context);
			screenshot(context, result, "65-17_map");
			context.setScreen(() -> null);

			List<Shot> shots = world.getServer().computeOnServer(server -> build(server, village, problems));
			for (Shot shot : shots) {
				Vec3 eye = world.getServer().computeOnServer(server -> eye(server, village, shot));
				PostScreenshots.view(context, world, eye, shot.target());
				screenshot(context, result, shot.name());
				if (!shot.inside()) continue;
				BoundingBox b = shot.box();
				Vec3 middle = new Vec3((b.minX() + b.maxX() + 1) / 2.0, b.minY() + 1.2, (b.minZ() + b.maxZ() + 1) / 2.0);
				double dx = Math.signum(middle.x - eye.x) * (b.getXSpan() / 2.0 - 2), dz = Math.signum(middle.z - eye.z) * (b.getZSpan() / 2.0 - 2);
				PostScreenshots.view(context, world, middle.add(-dx, 1.9, -dz), middle.add(dx, 0, dz));
				screenshot(context, result, shot.name() + "_in1");
				PostScreenshots.view(context, world, middle.add(dx, 1.9, dz), middle.add(-dx, 0, -dz));
				screenshot(context, result, shot.name() + "_in2");
			}

			for (int i = 0; i < spots.size(); i++) {
				SettlementSpots.Suggestion spot = spots.get(i);
				BlockPos at = world.getServer().computeOnServer(server -> ground(server, spot.x(), spot.z()));
				boolean wet = world.getServer().computeOnServer(server -> !server.overworld().getFluidState(at.below()).isEmpty());
				String biome = world.getServer().computeOnServer(server -> server.overworld().getBiome(at).getRegisteredName());
				AutotestReport.LOGGER.info("SPOTS {}: {} in {}, {}", i + 1, at, biome, spot.reason().getString());
				if (wet) problems.add("the suggested place " + at + " is in water");
				Vec3 target = Vec3.atCenterOf(at);
				PostScreenshots.view(context, world, target.add(26, 24, 26), target);
				screenshot(context, result, "65-17_spot" + (i + 1));
			}
		} finally {
			context.runOnClient(client -> {
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
			});
			world.close();
		}
		none(problems);
	}

	/** Something put up and to be looked at. */
	private record Shot(String name, BoundingBox box, boolean inside) {
		Vec3 target() {
			return new Vec3((box.minX() + box.maxX() + 1) / 2.0, box.minY() + box.getYSpan() * 0.35, (box.minZ() + box.maxZ() + 1) / 2.0);
		}
	}

	private static List<Shot> build(MinecraftServer server, PostScreenshots.Village village, List<String> problems) {
		ServerLevel level = server.overworld();
		Market market = MarketRegistry.get(server).get(village.market());
		long now = MarketClock.now(level);
		String style = FacilityBuilder.style(level, market.center());
		List<Shot> shots = new ArrayList<>();
		for (String name : TIMBER) {
			Identifier id = Identifier.fromNamespaceAndPath("ak_trade_expansion", name);
			FacilityDefinition def = FacilityCatalog.get(id);
			StructureTemplate template = def == null ? null : FacilityBuilder.template(server, def, style).orElse(null);
			if (template == null) {
				problems.add("no building " + name);
				continue;
			}
			SiteFinder.Site site = SiteFinder.find(level, market, template, def.landRows()).site();
			if (site == null) {
				AutotestReport.LOGGER.info("PICTURES no site for {}", id);
				continue;
			}
			Facility facility = new Facility(id, def.kind());
			facility.start(site.origin(), site.rotation(), site.front(), site.box(), style, now, now);
			market.facilities().put(id, facility);
			FacilityBuilder.completeNow(level, market);
			shots.add(new Shot("22-54_village_" + name, site.box(), true));
		}
		int decors = 0;
		for (Map.Entry<Identifier, WorkGoals.Definition> e : WorkGoals.all().entrySet()) {
			if (e.getValue().decor().isEmpty()) continue;
			WorkSiteDecor.Placed placed = WorkSiteDecor.place(level, market, e.getValue().decor().get());
			if (placed == null) {
				AutotestReport.LOGGER.info("PICTURES no place for the decor of {}", e.getKey());
				continue;
			}
			decors++;
			AutotestReport.LOGGER.info("PICTURES decor {} at {}, {} blocks from the stall", e.getKey(), placed.box(),
					Math.round(Math.sqrt(placed.box().getCenter().distSqr(village.stall()))));
			shots.add(new Shot("64-14_decor_" + e.getKey().getPath(), placed.box(), false));
		}
		if (shots.size() - decors < 4) problems.add("only " + (shots.size() - decors) + " of the timber houses found a place");
		if (decors < 3) problems.add("only " + decors + " of the work sites' decor found a place");
		return shots;
	}

	private static Vec3 eye(MinecraftServer server, PostScreenshots.Village village, Shot shot) {
		BlockPos center = village.stall();
		Vec3 target = shot.target();
		double yaw = Math.toDegrees(Math.atan2(center.getZ() + 0.5 - target.z, center.getX() + 0.5 - target.x));
		double size = Math.max(shot.box().getXSpan(), shot.box().getZSpan());
		return PostScreenshots.findView(server.overworld(), target, yaw, new double[] {size + 5, size * 1.3 + 7, size * 0.8 + 3},
				new double[] {shot.box().getYSpan() * 0.5 + 3, shot.box().getYSpan() + 5});
	}
}
