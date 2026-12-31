package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.adventure.CollectorRequests;
import com.akf.tradeexpansion.client.FittedButton;
import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.client.NotebookScreen;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Pictures of screens that only show after days of play (a share chart, trade routes, a request of an event, ...) for a
 * person to look at, at 854×480 with GUI scale 4 in Japanese and English. The layout is checked as well. Where the
 * screen only draws what the server sent, the packet is made up on the client.
 */
final class ClientPictureCases {
	private ClientPictureCases() {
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

	private static void config(Session s, Consumer<TradeExpansionConfig> change) {
		s.world.getServer().runOnServer(server -> {
			TradeExpansionConfig config = ConfigManager.copy(TradeExpansionConfig.get());
			change.accept(config);
			ConfigManager.apply(config);
		});
	}

	private static MarketScreen openTab(Session s, String tab) {
		MarketScreen screen = ClientDisplayCases.reopen(s);
		s.context.clickScreenButton(S + "tab." + tab);
		s.context.waitTicks(5);
		return screen;
	}

	private static int listY(ClientGameTestContext context, MarketScreen screen) {
		return context.computeOnClient(c -> topPos(screen)) + constant(MarketScreen.class, "LIST_Y");
	}

	/** The tooltip under the mouse at {@code x, y}: on the screen, with {@code line} in it (wrapped or not). */
	private static void tooltipAt(ClientGameTestContext context, CaseResult.Builder result, double x, double y, String line, String shot, List<String> problems) {
		moveTo(context, x, y);
		context.waitTicks(2);
		try {
			String all = String.join("", strings(ClientDisplayCases.tip(context))).replaceAll("\\s", "");
			if (!all.contains(line.replaceAll("\\s", ""))) problems.add(shot + ": the tooltip has no \"" + line + "\": " + all);
		} catch (AssertionError e) {
			problems.add(shot + ": " + e.getMessage());
		}
		screenshot(context, result, shot);
		mouseAway(context);
	}

	private static void none(List<String> problems) {
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	/** 59-4 / 59-8: the shares after 30 days: charts, ▲▼, shares held with a gain and a loss, a campaign's gold name. */
	static void stocks(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		List<String> problems = new ArrayList<>();
		try {
			s.world.getServer().runOnServer(server -> WalletService.give(player(server), 50_000));
			MarketScreen screen = openTab(s, "bank");
			clickWidget(context, text(S + "bank.mode.stocks"));
			context.waitTicks(3);
			Object bank = get(screen, "bankTab");
			StocksS2C real = context.computeOnClient(c -> (StocksS2C) get(bank, "stocks"));
			List<StocksS2C.Row> rows = new ArrayList<>();
			int i = 0;
			for (Identifier guild : RivalGuilds.all().keySet()) {
				List<Long> history = new ArrayList<>();
				for (int d = 0; d < 30; d++) history.add(Math.max(10, Math.round(100 + (i - 3) * d * 0.9 + 14 * Math.sin(d * 0.6 + i))));
				long price = history.getLast();
				int shares = i == 0 ? 100 : i == 5 ? 25 : i == 7 ? 3 : 0;
				boolean campaign = i % 3 == 0;
				rows.add(new StocksS2C.Row(guild, true, price, history.get(28), history, shares, shares * 100L,
						campaign ? Identifier.withDefaultNamespace("iron_ingot") : null, i == 0, Component.literal("Frontier Market #2"), 2,
						List.of(), 1_229, 800, 90 + 4L * i));
				i++;
			}
			StocksS2C made = new StocksS2C(true, true, real.fee(), real.maxShares(), 0.01, 7, 3, rows);
			context.runOnClient(c -> {
				set(bank, "stocks", made);
				set(bank, "selectedGuild", rows.get(5).guild());
				call(screen, "updateButtons");
			});
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				resize(context, 854, 480, 4);
				ClientChecklistTests.checkLayout(context, result, "59-4_stocks_30days " + language, true, problems, null);
				tooltipAt(context, result, listX(context, screen) + 40, listY(context, screen) + 7, RivalGuilds.name(rows.getFirst().guild()).getString(),
						"59-8_stocks_tooltip_" + language, problems);
			}
			// The first guild was bought at 100c and is worth less.
			context.runOnClient(c -> {
				set(bank, "selectedGuild", rows.getFirst().guild());
				call(screen, "updateButtons");
			});
			ClientChecklistTests.checkLayout(context, result, "59-8_stocks_loss en_us", true, problems, null);
		} finally {
			reset(context);
		}
		none(problems);
	}

	/** 63-29: the card and the ancient coin buttons side by side: their whole labels show (shrunk at most, not scrolling). */
	static void bankButtons(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		List<String> problems = new ArrayList<>();
		try {
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen screen = openTab(s, "bank");
				resize(context, 854, 480, 4);
				ClientChecklistTests.checkLayout(context, result, "63-29_bank_buttons " + language, true, problems, null);
				// Without the tabs above the list (fitted buttons too since AF).
				List<FittedButton> buttons = context.computeOnClient(c -> screen.children().stream()
						.filter(w -> w instanceof FittedButton b && b.isVisible() && b.getY() > topPos(screen) + 40).map(w -> (FittedButton) w).toList());
				check(buttons.size() == 2, "63-29: %d fitted buttons on the bank tab, not 2", buttons.size());
				for (FittedButton b : buttons) {
					float scale = context.computeOnClient(c -> b.label(c.font).scale());
					if (scale < 0.8f) problems.add(language + ": \"" + b.getMessage().getString() + "\" is shrunk to " + scale);
				}
			}
		} finally {
			reset(context);
		}
		none(problems);
	}

	/** 49-1 / 49-2 / 63-29: a road, a railway and a fading one on the board, and what the collectors want this week. */
	static void board(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		List<String> problems = new ArrayList<>();
		try {
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen screen = openTab(s, "board");
				BoardS2C real = ClientDisplayCases.board(context, screen);
				resize(context, 854, 480, 4);
				List<BoardS2C.RouteView> routes = List.of(new BoardS2C.RouteView(false, 50, -1, false), new BoardS2C.RouteView(true, 85, 14, false),
						new BoardS2C.RouteView(true, 60, 3, true));
				List<BoardS2C.Entry> entries = new ArrayList<>();
				for (int i = 0; i < 4; i++) {
					String name = i == 1 ? "Riverside Trading Settlement of the Far North (Town)" : "Frontier Market #" + (i + 2) + " (Hamlet)";
					List<BoardS2C.Good> goods = new ArrayList<>();
					for (int n = 0; n < 12; n++) goods.add(new BoardS2C.Good(Identifier.withDefaultNamespace("iron_ingot"), 1, 60, 50, 16, false, n < 11 ? 12 : 0, n < 10 ? 15 : 0));
					entries.add(new BoardS2C.Entry(900 + i, Component.literal(name), 600 + i * 700, -400, BlockPos.ZERO, goods, List.of(),
							i < 3 ? Optional.of(routes.get(i)) : Optional.empty()));
				}
				Component longest = Component.literal(ClientAdventureCases.longestCollectorName());
				BoardS2C made = new BoardS2C(real.marketId(), real.radius(), entries, List.of(), List.of(), List.of(),
						List.of(new BoardS2C.FeatNews(BoardS2C.FeatNews.COLLECTOR, "", longest, Component.empty(), -1, 0, 0, 5)));
				context.runOnClient(c -> {
					set(get(screen, "boardTab"), "board", made);
					call(screen, "updateButtons");
				});
				ClientDisplayCases.boardView(context, screen, "MARKETS");
				ClientChecklistTests.checkLayout(context, result, "49-1_board_routes " + language, true, problems, null);
				int x = listX(context, screen) + 60, y = ClientDisplayCases.boardRowsY(context, screen) + 8, rowH = constant(MarketScreen.class, "ROW_H");
				String[] lines = {text(S + "board.route.road", 50), text(S + "board.route.rail", 85, 14), text(S + "board.route.rail_fading", 60, 3)};
				for (int i = 0; i < 3; i++) {
					tooltipAt(context, result, x, y + i * rowH, lines[i], "49-" + (i == 0 ? 1 : 2) + "_board_route_" + i + "_" + language, problems);
				}
				ClientDisplayCases.boardView(context, screen, "NEWS");
				ClientChecklistTests.checkLayout(context, result, "63-29_board_collector " + language, true, problems, null);
				tooltipAt(context, result, x, y, longest.getString(), "63-29_board_collector_" + language, problems);
			}
		} finally {
			reset(context);
		}
		none(problems);
	}

	/**
	 * 49-5: a request of a market event: orange, "【鉱山の事故】で品不足" under the mouse and in the panel. 63-31: an
	 * exploration with an extra (a long template name) not accepted, accepted and done; with the item in hand.
	 */
	static void requests(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos stall = s.stall;
		List<String> problems = new ArrayList<>();
		Identifier event = MarketEvents.all().keySet().stream().filter(id -> id.getPath().equals("mine_accident")).findFirst().orElseThrow();
		Identifier template = Identifier.withDefaultNamespace("wayfinder_armor_trim_smithing_template");
		int[] ids = s.world.getServer().computeOnServer(server -> {
			Market market = market(server, stall);
			long deadline = MarketClock.now(server.overworld()) + 5 * PriceModel.TICKS_PER_DAY;
			UUID me = player(server).getUUID();
			Request shortage = new Request(market.takeRequestId(), GoodsCatalog.all().keySet().stream().filter(g -> g.getPath().equals("iron_ingot")).findFirst().orElseThrow(), 24, 2_345, deadline, 2, List.of(),
					Optional.empty(), Optional.empty(), Optional.of(event));
			int[] made = new int[5];
			made[0] = shortage.id();
			for (int i = 0; i < 3; i++) {
				Request.Adventure a = Request.Adventure.explore(stall.offset(-700, 0, 300), Optional.of(new Request.Adventure.Bonus(template, 1, 225)));
				Request r = Request.adventure(market.takeRequestId(), Identifier.withDefaultNamespace("desert_pyramid"), 1, 450, deadline, 2, i == 2 ? a.markDone(me) : a);
				market.requests().addFirst(i == 0 ? r : r.accept(me));
				made[i + 1] = r.id();
			}
			market.requests().addFirst(shortage);
			Request collector = Request.custom(market.takeRequestId(), CollectorRequests.KIND, new Request.Custom(template.toString(),
					Component.translatable("quest.ak_trade_expansion.collector.title", CollectorRequests.name(Items.WAYFINDER_ARMOR_TRIM_SMITHING_TEMPLATE)), template),
					1, 675, deadline, 2);
			market.requests().addFirst(collector);
			made[4] = collector.id();
			MarketRegistry.get(server).setDirty();
			giveItems(player(server), Items.WAYFINDER_ARMOR_TRIM_SMITHING_TEMPLATE, 1);
			return made;
		});
		String[] names = {"49-5_event_request", "63-31_bonus_new", "63-31_bonus_accepted", "63-31_bonus_done", "63-29_collector"};
		try {
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen screen = openTab(s, "quest");
				resize(context, 854, 480, 4);
				for (int i = 0; i < ids.length; i++) {
					ClientBankQuestCases.selectRequest(context, screen, ids[i]);
					ClientChecklistTests.checkLayout(context, result, names[i] + " " + language, true, problems, null);
				}
				int y = ClientBankQuestCases.showRequest(context, screen, ids[0]);
				tooltipAt(context, result, listX(context, screen) + 60, y + 8, text(S + "quest.event", MarketEvents.name(event)), "49-5_event_tooltip_" + language, problems);
			}
		} finally {
			s.world.getServer().runOnServer(server -> {
				market(server, stall).requests().removeIf(r -> java.util.Arrays.stream(ids).anyMatch(id -> id == r.id()));
				MarketRegistry.get(server).setDirty();
				player(server).getInventory().clearOrCountMatchingItems(i -> i.is(Items.WAYFINDER_ARMOR_TRIM_SMITHING_TEMPLATE), false, 1, player(server).inventoryMenu.getCraftSlots());
			});
			reset(context);
		}
		none(problems);
	}

	/** 66-6: every chapter of the help in both languages. 66-7: without the development and staff tabs their chapters are gone. */
	static void help(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		List<String> problems = new ArrayList<>();
		try {
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				MarketScreen screen = ClientDisplayCases.reopen(s);
				resize(context, 854, 480, 4);
				clickWidget(context, "?");
				context.waitTicks(2);
				Object help = context.computeOnClient(c -> call(screen, "help"));
				List<?> chapters = context.computeOnClient(c -> (List<?>) call(help, "visible"));
				for (Object chapter : chapters) {
					context.runOnClient(c -> {
						call(help, "select", chapter);
						call(help, "scrollChapterIntoView");
					});
					String id = context.computeOnClient(c -> (String) get(chapter, "id"));
					ClientChecklistTests.checkLayout(context, result, "66-6_help_" + id + " " + language, true, problems, null);
				}
			}
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			context.setScreen(() -> null);
			config(s, c -> {
				c.development.enabled = false;
				c.staff.enabled = false;
				c.company.enabled = false; // the staff tab stays while companies are on (AF-6)
			});
			MarketScreen screen = ClientDisplayCases.reopen(s);
			clickWidget(context, "?");
			context.waitTicks(2);
			List<String> ids = context.computeOnClient(c -> ((List<?>) call(call(screen, "help"), "visible")).stream().map(ch -> (String) get(ch, "id")).toList());
			check(!ids.contains("town") && !ids.contains("staff") && !ids.contains("company") && ids.contains("reputation"), "66-7: the chapters are %s", ids);
			ClientChecklistTests.checkLayout(context, result, "66-7_help_without_tabs ja_jp", true, problems, null);
		} finally {
			config(s, c -> {
				c.development.enabled = true;
				c.staff.enabled = true;
				c.company.enabled = true;
			});
			reset(context);
		}
		none(problems);
	}

	/**
	 * 40-14: the notebook on a lectern, and its screen opened with the use key: "書見台から取る" beside the morning
	 * report's button. In adventure mode there is no such button.
	 */
	static void lectern(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		context.setScreen(() -> null);
		List<String> problems = new ArrayList<>();
		float[] rot = context.computeOnClient(c -> new float[] {c.player.getYRot(), c.player.getXRot()});
		BlockState[] before = new BlockState[1];
		BlockPos pos = s.world.getServer().computeOnServer(server -> {
			var player = player(server);
			BlockPos feet = player.blockPosition();
			BlockPos at = null;
			for (BlockPos p : List.of(feet.east(2), feet.west(2), feet.south(2), feet.north(2))) {
				if (at == null && player.level().getBlockState(p).isAir()) at = p;
			}
			check(at != null, "no room for a lectern around the player");
			before[0] = player.level().getBlockState(at);
			var facing = net.minecraft.core.Direction.getNearest(feet.getX() - at.getX(), 0, feet.getZ() - at.getZ(), net.minecraft.core.Direction.NORTH);
			BlockState state = Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, facing);
			player.level().setBlock(at, state, 3);
			LecternBlock.tryPlaceBook(player, player.level(), at, state, new ItemStack(ModItems.MERCHANT_NOTEBOOK));
			return at;
		});
		try {
			context.getInput().lookAt(pos);
			context.waitTicks(5);
			screenshot(context, result, "40-14_lectern");
			for (String language : LANGUAGES) {
				ClientChecklistTests.setLanguage(context, language);
				context.getInput().lookAt(pos);
				context.waitTicks(2);
				context.getInput().pressKey(options -> options.keyUse);
				context.waitForScreen(NotebookScreen.class);
				resize(context, 854, 480, 4);
				String take = text(S + "notebook.take");
				check(context.computeOnClient(c -> ClientChecklistTests.widgets(c.gui.screen())).stream().anyMatch(w -> w.label().equals(take)), "no \"%s\" button", take);
				ClientChecklistTests.checkLayout(context, result, "40-14_notebook " + language, true, problems, null);
				context.setScreen(() -> null);
				context.waitTicks(2);
			}
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
			s.world.getServer().runCommand("gamemode adventure @a");
			context.waitTicks(3);
			context.getInput().lookAt(pos);
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitForScreen(NotebookScreen.class);
			String take = text(S + "notebook.take");
			check(context.computeOnClient(c -> ClientChecklistTests.widgets(c.gui.screen())).stream().noneMatch(w -> w.label().equals(take)),
					"adventure mode has the \"%s\" button", take);
			ClientChecklistTests.checkLayout(context, result, "40-14_notebook_adventure ja_jp", true, problems, null);
		} finally {
			s.world.getServer().runCommand("gamemode survival @a");
			s.world.getServer().runOnServer(server -> {
				var level = player(server).level();
				if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.LecternBlockEntity l) l.setBook(ItemStack.EMPTY);
				level.setBlock(pos, before[0], 3);
			});
			reset(context);
			context.getInput().lookAt(rot[0], rot[1]);
			context.waitTicks(2);
		}
		none(problems);
	}

	/**
	 * 19-5: opened at 1920×1080 and shrunk: a click with the mouse takes the torches where they are drawn and puts them
	 * into the sell slot and back into the first inventory slot, so the slots are where they look.
	 */
	static void shrunkSlots(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		s.world.getServer().runOnServer(server -> giveItems(player(server), Items.TORCH, 5));
		List<String> problems = new ArrayList<>();
		try {
			for (int[] size : new int[][] {{854, 480, 0}, {854, 480, 4}, {1920, 1080, 4}}) {
				context.setScreen(() -> null);
				resize(context, 1920, 1080, 2);
				MarketScreen screen = ClientChecklistTests.openStall(s);
				resize(context, size[0], size[1], size[2]);
				putInSellSlot(context, screen, Items.TORCH);
				context.waitTicks(3);
				int sell = context.computeOnClient(c -> (Integer) get(screen.getMenu(), "sellSlotIndex"));
				String where = String.format("%dx%d GUI %d", size[0], size[1], size[2]);
				check(s.world.getServer().computeOnServer(server -> player(server).containerMenu.getSlot(sell).getItem().is(Items.TORCH)),
						"%s: the click did not put the torches into the sell slot", where);
				ClientChecklistTests.checkLayout(context, result, "19-5_shrunk " + where, true, problems, null);
				Slot slot = context.computeOnClient(c -> screen.getMenu().slots.get(sell));
				int left = context.computeOnClient(c -> leftPos(screen)), top = context.computeOnClient(c -> topPos(screen));
				Slot free = context.computeOnClient(c -> screen.getMenu().slots.stream().filter(f -> f.container == c.player.getInventory() && !f.hasItem()).findFirst().orElseThrow());
				clickAt(context, left + slot.x + 8, top + slot.y + 8);
				clickAt(context, left + free.x + 8, top + free.y + 8);
				context.waitTicks(3);
				check(s.world.getServer().computeOnServer(server -> player(server).containerMenu.getSlot(free.index).getItem().is(Items.TORCH)),
						"%s: the click did not put the torches back into the inventory", where);
			}
		} finally {
			reset(context);
		}
		none(problems);
	}
}
