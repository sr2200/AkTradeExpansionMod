package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.client.config.ConfigScreen;
import com.akf.tradeexpansion.client.config.GoodsManagerScreen;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.GoodsOverride;
import com.akf.tradeexpansion.config.ServerConfig;
import com.akf.tradeexpansion.config.SettingGuide;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import dev.isxander.yacl3.api.ButtonOption;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionGroup;
import dev.isxander.yacl3.gui.YACLScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Client cases of the settings screen (YACL) and the dedicated server (checklist chapters 1, 13 and 14). Kept apart
 * from {@link ClientChecklistTests}: the run without YACL (checklist 1-1) never loads this class.
 */
final class ClientConfigCases {
	private ClientConfigCases() {
	}

	private static final String KEY = "config.ak_trade_expansion.";
	private static final String GOODS_KEY = KEY + "goods_manager.";

	// ---- 1-3 the layout of every tab

	/** Window sizes and GUI scales (0 = auto) the settings screens are checked at. */
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 0}, {1920, 1080, 2}};

	/**
	 * 1-3: the texts of every tab of the settings screen (opened from the title screen) do not overlap, leave the
	 * screen or show a translation key (Japanese and English, at {@link #SIZES}). The goods manager button is grayed
	 * out there: the screen needs the items' data, loaded only with a world (it crashed the game).
	 */
	static void layout(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		YACLScreen title = openConfig(context);
		check(!((ButtonOption) option(title, GOODS_KEY + "open")).available(), "the goods manager button can be pressed on the title screen");
		eachLanguageAndSize(context, (at, problems) -> configTabs(context, result, at, problems));
	}

	/** 1-3 (partly): the goods manager screen in its three modes, in a world, as {@link #layout}. */
	static void goodsManagerLayout(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		eachLanguageAndSize(context, (at, problems) -> goodsManagerModes(context, result, at, problems));
	}

	private static void eachLanguageAndSize(ClientGameTestContext context, java.util.function.BiConsumer<String, List<String>> check) {
		List<String> problems = new ArrayList<>();
		try {
			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				for (int[] size : SIZES) {
					resize(context, size);
					check.accept(String.format("%s %dx%d GUI %s", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]), problems);
				}
			}
		} finally {
			resize(context, SIZES[0]);
			ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static void resize(ClientGameTestContext context, int[] size) {
		context.getInput().resizeWindow(size[0], size[1]);
		context.runOnClient(client -> {
			client.options.guiScale().set(size[2]);
			client.resizeGui();
		});
		context.waitTicks(3);
	}

	private static void configTabs(ClientGameTestContext context, CaseResult.Builder result, String at, List<String> problems) {
		openBasic(context, TitleScreen::new);
		eachTab(context, result, at, problems);
		openConfig(context, TitleScreen::new);
		eachTab(context, result, at + " all", problems);
	}

	/**
	 * 13-12: the settings screen opens with the most used settings only ({@link SettingGuide#BASIC}); the button at the end of
	 * a tab shows every setting of the file under headings, on the same tab, and refuses while a change is not saved.
	 */
	static void basicAndAll(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		YACLScreen basic = openBasic(context, () -> null);
		java.util.Set<String> shown = keys(basic);
		check(shown.equals(SettingGuide.BASIC), "the first view has %s", difference(shown, SettingGuide.BASIC));
		screenshot(context, result, "13-12_basic");
		ConfigCategory staff = basic.config.categories().stream().filter(c -> c.name().equals(Component.translatable(KEY + "category.staff"))).findFirst().orElseThrow();
		ButtonOption button = showAll(basic, staff);

		@SuppressWarnings("unchecked")
		Option<Boolean> changed = (Option<Boolean>) option(basic, KEY + "staff.enabled");
		context.runOnClient(client -> {
			changed.requestSet(!changed.pendingValue());
			button.action().accept(basic, button);
		});
		context.waitTicks(3);
		check(context.computeOnClient(client -> client.gui.screen()) == basic, "the whole list opened over an unsaved change");
		context.runOnClient(client -> {
			changed.forgetPendingValue();
			button.action().accept(basic, button);
		});
		context.waitTicks(5);
		Screen opened = context.computeOnClient(client -> client.gui.screen());
		check(opened instanceof YACLScreen && opened != basic, "the button did not open the whole list (%s)", opened);
		YACLScreen all = (YACLScreen) opened;
		String tab = context.computeOnClient(client -> tabTitles(tabBar(all)).get(tabBar(all).getTabs().indexOf(all.tabManager.getCurrentTab())));
		check(tab.equals(staff.name().getString()), "it opened on the tab \"%s\"", tab);
		check(context.computeOnClient(client -> all.tabNavigationBar.getScrollOffset()) > 0, "the tab bar did not scroll to the tab it opened on");
		java.util.Set<String> every = keys(all);
		check(every.containsAll(SettingGuide.BASIC), "missing from the whole list: %s", difference(every, SettingGuide.BASIC));
		check(every.size() > 400, "the whole list has only %d settings", every.size());
		screenshot(context, result, "13-12_all_folded");
		context.runOnClient(client -> all.updateGlobalSearch("探検家")); // folded headings must not hide what is searched
		context.waitTicks(3);
		screenshot(context, result, "13-12_all_search");
		context.setScreen(() -> null);
	}

	/** The settings a screen lists ({@code quest.durationDays}), without its buttons. */
	private static java.util.Set<String> keys(YACLScreen screen) {
		java.util.Set<String> keys = new java.util.TreeSet<>();
		for (ConfigCategory category : screen.config.categories()) {
			for (OptionGroup group : category.groups()) {
				for (Option<?> option : group.options()) {
					if (option instanceof ButtonOption || !(option.name().getContents() instanceof TranslatableContents t)) continue;
					String[] parts = t.getKey().substring(KEY.length()).split("\\.");
					keys.add(parts[0] + "." + parts[1]);
				}
			}
		}
		return keys;
	}

	private static String difference(java.util.Set<String> got, java.util.Set<String> wanted) {
		java.util.Set<String> extra = new java.util.TreeSet<>(got), missing = new java.util.TreeSet<>(wanted);
		extra.removeAll(wanted);
		missing.removeAll(got);
		return "extra " + extra + ", missing " + missing;
	}

	private static void eachTab(ClientGameTestContext context, CaseResult.Builder result, String at, List<String> problems) {
		int tabs = context.computeOnClient(client -> tabBar(client.gui.screen()).getTabs().size());
		for (int i = 0; i < tabs; i++) {
			int index = i;
			context.runOnClient(client -> tabBar(client.gui.screen()).selectTab(index, false));
			String title = context.computeOnClient(client -> tabTitles(tabBar(client.gui.screen())).get(index));
			// YACL's tab bar scrolls sideways: its tabs beyond the screen and its arrows are YACL's own layout, not checked.
			int tabsBottom = context.computeOnClient(client -> ((YACLScreen) client.gui.screen()).tabArea.top());
			checkScreen(context, result, String.format("config %s %02d %s", at, i + 1, title), t -> t.y0() >= tabsBottom, null, problems);
		}
	}

	/** The goods manager screen (opened on its own with a copy of the settings: nothing is saved) in its three modes. */
	private static void goodsManagerModes(ClientGameTestContext context, CaseResult.Builder result, String at, List<String> problems) {
		TradeExpansionConfig copy = ConfigManager.copy(TradeExpansionConfig.get());
		// The HUD under the screen (the hotbar's item counts) is not part of the screen's layout: its texts, recorded with
		// no screen open, are left out.
		context.setScreen(() -> null);
		mouseAway(context);
		List<TextRecorder.Text> hud = TextRecorder.capture(context);
		java.util.function.Predicate<TextRecorder.Text> ownText = t -> hud.stream().noneMatch(h -> h.text().equals(t.text())
				&& h.x0() == t.x0() && h.y0() == t.y0());
		context.setScreen(() -> new GoodsManagerScreen(null, copy, () -> {
		}));
		context.waitTicks(3);
		for (String mode : List.of("goods", "consumable_add", "consumable_remove")) {
			// The screen opens in the first mode, whose button is grayed out.
			if (!mode.equals("goods")) context.clickScreenButton(GOODS_KEY + "mode." + mode);
			context.waitTicks(2);
			LayoutCheck.Panel panel = context.computeOnClient(client -> {
				Screen screen = client.gui.screen();
				int left = (Integer) call(screen, "left");
				int top = (Integer) call(screen, "top");
				return new LayoutCheck.Panel(left, top, left + constant(GoodsManagerScreen.class, "PANEL_W"), top + constant(GoodsManagerScreen.class, "PANEL_H"));
			});
			checkScreen(context, result, "goods manager " + at + " " + mode, ownText, panel, problems);
		}
		context.setScreen(() -> null);
	}

	private static void checkScreen(ClientGameTestContext context, CaseResult.Builder result, String where,
			java.util.function.Predicate<TextRecorder.Text> checked, LayoutCheck.Panel panel, List<String> problems) {
		mouseAway(context);
		context.runOnClient(client -> client.gui.toastManager().clear());
		context.waitTicks(3);
		List<TextRecorder.Text> texts = TextRecorder.capture(context).stream().filter(checked).toList();
		List<String> found = context.computeOnClient(client -> ClientChecklistTests.layoutProblems(client, where, texts, panel));
		if (!found.isEmpty()) screenshot(context, result, "layout_" + where);
		problems.addAll(found);
	}

	static TabNavigationBar tabBar(Screen screen) {
		return screen.children().stream().filter(c -> c instanceof TabNavigationBar).map(c -> (TabNavigationBar) c).findFirst()
				.orElseThrow(() -> new AssertionError("the config screen has no tab bar"));
	}

	// ---- 13-1 saving in singleplayer

	/**
	 * 13-1: in singleplayer, a value changed on the settings screen and saved applies at once: trade.maxPerTransaction
	 * 64 → 48, and the "64" quantity button of the trade screen then sets 48.
	 */
	static void saveApplies(Session s, CaseResult.Builder result) throws IOException {
		ClientGameTestContext context = s.context;
		byte[] file = Files.readAllBytes(ConfigManager.path());
		try {
			int before = TradeExpansionConfig.get().trade.maxPerTransaction;
			int value = before == 48 ? 40 : 48;
			YACLScreen screen = openConfig(context);
			@SuppressWarnings("unchecked")
			Option<Integer> option = (Option<Integer>) option(screen, KEY + "trade.maxPerTransaction");
			check(option.available(), "trade.maxPerTransaction is grayed out in singleplayer");
			context.runOnClient(client -> option.requestSet(value));
			context.waitTicks(2);
			save(context, screen);
			check(waitClient(context, client -> TradeExpansionConfig.get().trade.maxPerTransaction == value, 40),
					"after saving, trade.maxPerTransaction is %d, not %d", TradeExpansionConfig.get().trade.maxPerTransaction, value);
			check(ConfigManager.read(ConfigManager.path()).trade.maxPerTransaction == value, "the config file does not have the new value");
			context.setScreen(() -> null);
			applyTestConfig(s.world.getServer()); // the reload read the file again

			MarketScreen market = ClientChecklistTests.openStall(s);
			context.clickScreenButton("screen.ak_trade_expansion.tab.buy");
			context.waitTicks(2);
			var good = visibleGoods(context, market).stream().filter(v -> v.stock() >= 64).findFirst()
					.orElseThrow(() -> new AssertionError("no good with stock for 64"));
			select(context, market, good.goods());
			clickWidget(context, "64");
			mouseAway(context);
			int quantity = context.computeOnClient(client -> (Integer) get(market, "quantity"));
			check(quantity == value, "with trade.maxPerTransaction %d the \"64\" button set %d", value, quantity);
			screenshot(context, result, "13-1_max_per_transaction_48");
		} finally {
			restore(s, file);
		}
	}

	// ---- 33-3 the settings of the specials

	/**
	 * 33-3 (partly): the "市場" tab has "掘り出し物を市場の規模に合わせる" and "高い掘り出し物の出にくさ"; changed and
	 * saved, the values apply at once and are in the file.
	 */
	static void specialSettings(Session s, CaseResult.Builder result) throws IOException {
		ClientGameTestContext context = s.context;
		byte[] file = Files.readAllBytes(ConfigManager.path());
		try {
			boolean grade = TradeExpansionConfig.get().market.specialUseGrade;
			double exponent = TradeExpansionConfig.get().market.specialPriceExponent == 1.5 ? 1.2 : 1.5;
			YACLScreen screen = openConfig(context);
			String market = Component.translatable(KEY + "category.market").getString();
			for (String key : List.of(KEY + "market.specialUseGrade", KEY + "market.specialPriceExponent")) {
				String category = categoryOf(screen, key);
				check(category.equals(market), "%s is on the tab \"%s\", not \"%s\"", Component.translatable(key).getString(), category, market);
			}
			@SuppressWarnings("unchecked")
			Option<Boolean> useGrade = (Option<Boolean>) option(screen, KEY + "market.specialUseGrade");
			@SuppressWarnings("unchecked")
			Option<Double> priceExponent = (Option<Double>) option(screen, KEY + "market.specialPriceExponent");
			// Show the tab, for a person to look at.
			int index = context.computeOnClient(client -> {
				List<String> titles = tabTitles(tabBar(client.gui.screen()));
				return titles.indexOf(market);
			});
			check(index >= 0, "no tab \"%s\" on the config screen", market);
			context.runOnClient(client -> tabBar(client.gui.screen()).selectTab(index, false));
		context.waitTicks(3);
			mouseAway(context);
			screenshot(context, result, "33-3_market_tab");
			context.runOnClient(client -> {
				useGrade.requestSet(!grade);
				priceExponent.requestSet(exponent);
			});
			context.waitTicks(2);
			save(context, screen);
			check(waitClient(context, client -> TradeExpansionConfig.get().market.specialUseGrade == !grade
					&& TradeExpansionConfig.get().market.specialPriceExponent == exponent, 40),
					"after saving, specialUseGrade %s / specialPriceExponent %s (expected %s / %s)", TradeExpansionConfig.get().market.specialUseGrade,
					TradeExpansionConfig.get().market.specialPriceExponent, !grade, exponent);
			TradeExpansionConfig saved = ConfigManager.read(ConfigManager.path());
			check(saved.market.specialUseGrade == !grade && saved.market.specialPriceExponent == exponent, "the config file does not have the new values");
		} finally {
			restore(s, file);
		}
	}

	private static String categoryOf(YACLScreen screen, String key) {
		for (ConfigCategory category : screen.config.categories()) {
			for (OptionGroup group : category.groups()) {
				for (Option<?> option : group.options()) {
					if (option.name().getContents() instanceof TranslatableContents t && t.getKey().equals(key)) return category.name().getString();
				}
			}
		}
		throw new AssertionError("no option " + key + " on the config screen");
	}

	// ---- 13-6 / 13-8 / 13-9 the goods manager

	/**
	 * 13-6 / 13-8 / 13-9 on the goods manager screen, with the mouse and the keyboard: a new good is added with an icon
	 * and a base price, a good already in the catalog is refused, one good is added to the consumables and one
	 * removed; "完了" writes {@code goods} and {@code consumables} to the file, and {@code /aktradeex consumable list}
	 * shows the change.
	 */
	static void goodsManager(Session s, CaseResult.Builder result) throws IOException {
		ClientGameTestContext context = s.context;
		byte[] file = Files.readAllBytes(ConfigManager.path());
		TradeExpansionConfig config = TradeExpansionConfig.get();
		Item newItem = List.of("minecraft:dead_bush", "minecraft:fern", "minecraft:poppy", "minecraft:allium", "minecraft:cornflower").stream()
				.map(id -> BuiltInRegistries.ITEM.getValue(Identifier.parse(id)))
				.filter(item -> GoodsCatalog.all().values().stream().noneMatch(d -> d.item().equals(BuiltInRegistries.ITEM.getKey(item))))
				.findFirst().orElseThrow(() -> new AssertionError("every candidate item is already a good"));
		Map.Entry<Identifier, GoodsDefinition> notConsumable = GoodsCatalog.all().entrySet().stream()
				.filter(e -> !GoodsCatalog.fromConfig(e.getKey()) && !e.getValue().consumable(config)).findFirst()
				.orElseThrow(() -> new AssertionError("no good that is not a consumable"));
		Map.Entry<Identifier, GoodsDefinition> consumable = GoodsCatalog.all().entrySet().stream()
				.filter(e -> !GoodsCatalog.fromConfig(e.getKey()) && e.getValue().consumable(config)).findFirst()
				.orElseThrow(() -> new AssertionError("no consumable good"));
		Item addItem = BuiltInRegistries.ITEM.getValue(notConsumable.getValue().item());
		Item removeItem = BuiltInRegistries.ITEM.getValue(consumable.getValue().item());
		String newGoodsId = "ak_trade_expansion:" + BuiltInRegistries.ITEM.getKey(newItem).getPath();
		try {
			YACLScreen yacl = openConfig(context);
			ButtonOption open = (ButtonOption) option(yacl, GOODS_KEY + "open");
			check(open.available(), "the goods manager button is grayed out in singleplayer");
			context.runOnClient(client -> open.action().accept(yacl, open));
			context.waitForScreen(GoodsManagerScreen.class);
		context.waitTicks(3);
			GoodsManagerScreen screen = (GoodsManagerScreen) context.computeOnClient(client -> client.gui.screen());

			// 13-6: search, pick the icon, type the price, "追加".
			pick(context, screen, newItem);
			// v0.92: picking fills in a suggested base price.
			EditBox priceBox = (EditBox) get(screen, "price");
			String suggested = context.computeOnClient(client -> priceBox.getValue());
			check(statusKey(context, screen).startsWith(GOODS_KEY + "suggested.") && !suggested.isEmpty() && Double.parseDouble(suggested) > 0,
					"picking %s suggests \"%s\" (%s)", newItem, suggested, status(context, screen));
			clickWidget(context, priceBox);
			context.runOnClient(client -> priceBox.setValue(""));
			context.getInput().typeChars("123");
			context.clickScreenButton(GOODS_KEY + "add");
			context.waitTicks(2);
			check(GOODS_KEY.concat("added").equals(statusKey(context, screen)), "adding %s says \"%s\"", newItem, status(context, screen));
			check(entries(context, screen).contains(newGoodsId), "%s is not listed after \"追加\": %s", newGoodsId, entries(context, screen));
			screenshot(context, result, "13-6_goods_added");

			// 13-9: a good of the catalog is refused.
			Item catalogItem = BuiltInRegistries.ITEM.getValue(notConsumable.getValue().item());
			List<String> listed = entries(context, screen);
			pick(context, screen, catalogItem);
			context.clickScreenButton(GOODS_KEY + "add");
			context.waitTicks(2);
			check(GOODS_KEY.concat("already_goods").equals(statusKey(context, screen)), "adding the good %s says \"%s\"", catalogItem, status(context, screen));
			check(entries(context, screen).equals(listed), "the list changed after the refusal: %s", entries(context, screen));
			screenshot(context, result, "13-9_already_goods");

			// 13-8: add one consumable, remove another.
			context.clickScreenButton(GOODS_KEY + "mode.consumable_add");
			context.waitTicks(2);
			pick(context, screen, addItem);
			context.clickScreenButton(GOODS_KEY + "add");
			context.waitTicks(2);
			check(entries(context, screen).contains(BuiltInRegistries.ITEM.getKey(addItem).toString()), "%s is not listed as added consumable", addItem);
			// One more, then its icon in the list and "削除" take it out again.
			String extra = "minecraft:stick";
			pick(context, screen, BuiltInRegistries.ITEM.getValue(Identifier.parse(extra)));
			context.clickScreenButton(GOODS_KEY + "add");
			context.waitTicks(2);
			List<String> withExtra = entries(context, screen);
			int at = withExtra.indexOf(extra);
			check(at >= 0 && at < 32, "%s is listed at %d: %s", extra, at, withExtra);
			int[] corner = context.computeOnClient(client -> new int[] {(Integer) call(screen, "left"), (Integer) call(screen, "top")});
			clickAt(context, corner[0] + 176 + (at % 8) * 18 + 8, corner[1] + 114 + (at / 8) * 18 + 8);
			mouseAway(context);
			context.clickScreenButton(GOODS_KEY + "remove");
			context.waitTicks(2);
			check(!entries(context, screen).contains(extra), "\"削除\" left %s in the list: %s", extra, entries(context, screen));
			context.clickScreenButton(GOODS_KEY + "mode.consumable_remove");
			context.waitTicks(2);
			pick(context, screen, removeItem);
			context.clickScreenButton(GOODS_KEY + "add");
			context.waitTicks(2);
			check(entries(context, screen).contains(BuiltInRegistries.ITEM.getKey(removeItem).toString()), "%s is not listed as removed consumable", removeItem);
			screenshot(context, result, "13-8_consumable_remove");

			context.clickScreenButton("gui.done");
			check(waitClient(context, client -> client.gui.screen() instanceof YACLScreen, 20), "\"完了\" did not go back to the settings screen");
			TradeExpansionConfig saved = ConfigManager.read(ConfigManager.path());
			GoodsOverride added = saved.goods.get(newGoodsId);
			check(added != null, "the file has no goods.%s: %s", newGoodsId, saved.goods.keySet());
			check(added.item().map(BuiltInRegistries.ITEM.getKey(newItem).toString()::equals).orElse(false), "goods.%s has item %s", newGoodsId, added.item());
			check(added.basePrice().map(p -> Math.abs(p - 123) < 1e-9).orElse(false), "goods.%s has base_price %s", newGoodsId, added.basePrice());
			check(saved.consumables.add.contains(BuiltInRegistries.ITEM.getKey(addItem).toString()), "consumables.add is %s", saved.consumables.add);
			check(saved.consumables.remove.contains(BuiltInRegistries.ITEM.getKey(removeItem).toString()), "consumables.remove is %s", saved.consumables.remove);
			check(!saved.consumables.add.contains("minecraft:stick"), "the deleted entry is in consumables.add: %s", saved.consumables.add);

			// The reload on the server applies the file: the command lists the change.
			String addPath = notConsumable.getValue().item().getPath();
			String removePath = consumable.getValue().item().getPath();
			boolean listedNow = false;
			List<String> goods = List.of();
			for (int i = 0; i < 40 && !listedNow; i++) {
				context.waitTick();
				goods = consumableList(s);
				listedNow = goods.contains(addPath) && !goods.contains(removePath);
			}
			check(listedNow, "/aktradeex consumable list shows %s (want %s in it and %s not)", goods, addPath, removePath);
			check(GoodsCatalog.all().containsKey(Identifier.parse(newGoodsId)), "the catalog has no %s after \"完了\"", newGoodsId);
		} finally {
			restore(s, file);
		}
	}

	/** Types the item's ID into the search box and clicks its icon in the grid. */
	private static void pick(ClientGameTestContext context, GoodsManagerScreen screen, Item item) {
		EditBox search = (EditBox) get(screen, "search");
		clickWidget(context, search);
		context.runOnClient(client -> search.setValue(""));
		context.getInput().typeChars(BuiltInRegistries.ITEM.getKey(item).toString());
		context.waitTicks(2);
		@SuppressWarnings("unchecked")
		int index = context.computeOnClient(client -> ((List<Item>) get(screen, "filtered")).indexOf(item));
		check(index >= 0 && index < 63, "the search for %s puts it at %d", item, index);
		int[] at = context.computeOnClient(client -> new int[] {(Integer) call(screen, "left"), (Integer) call(screen, "top")});
		clickAt(context, at[0] + (index % 9) * 18 + 8, at[1] + 44 + (index / 9) * 18 + 8);
		mouseAway(context);
		Object picked = context.computeOnClient(client -> get(screen, "picked"));
		check(picked == item, "clicking the icon of %s picked %s", item, picked);
	}

	@SuppressWarnings("unchecked")
	private static List<String> entries(ClientGameTestContext context, GoodsManagerScreen screen) {
		return context.computeOnClient(client -> ((List<Map.Entry<String, Item>>) call(screen, "entries")).stream().map(Map.Entry::getKey).toList());
	}

	private static String statusKey(ClientGameTestContext context, GoodsManagerScreen screen) {
		return context.computeOnClient(client -> get(screen, "status") instanceof Component c && c.getContents() instanceof TranslatableContents t ? t.getKey() : "");
	}

	private static String status(ClientGameTestContext context, GoodsManagerScreen screen) {
		return context.computeOnClient(client -> ((Component) get(screen, "status")).getString());
	}

	/** The goods (item paths) the first line of {@code /aktradeex consumable list} names. */
	private static List<String> consumableList(Session s) {
		return s.world.getServer().computeOnServer(server -> {
			List<Component> out = new ArrayList<>();
			CommandSource collector = new CommandSource() {
				@Override
				public void sendSystemMessage(Component message) {
					out.add(message);
				}

				@Override
				public boolean acceptsSuccess() {
					return true;
				}

				@Override
				public boolean acceptsFailure() {
					return true;
				}

				@Override
				public boolean shouldInformAdmins() {
					return false;
				}
			};
			CommandSourceStack source = server.createCommandSourceStack().withSource(collector);
			server.getCommands().performPrefixedCommand(source, "aktradeex consumable list");
			check(!out.isEmpty() && out.getFirst().getContents() instanceof TranslatableContents, "no output of the command: %s", out);
			Object[] args = ((TranslatableContents) out.getFirst().getContents()).getArgs();
			String list = args[args.length - 1] instanceof Component c ? c.getString() : String.valueOf(args[args.length - 1]);
			return List.of(list.split(",\\s*"));
		});
	}

	// ---- 13-2 / 14-1 the dedicated server

	/**
	 * 14-1 / 14-5 / 13-2 with a dedicated server (started in this process): one player connects, places a stall in a
	 * village, opens the trade screen, buys one and sells one. On the settings screen the server options are grayed out,
	 * a display (client) option can be changed, and saving writes only that. Then the server moves the market clock and
	 * changes a setting (the server shares this process, so its settings are this client's too): after disconnecting,
	 * the settings are those of the client's own file again and the client's market clock offset is 0.
	 */
	static void dedicatedServer(Session s, CaseResult.Builder result, CaseResult.Builder settings) throws IOException {
		ClientGameTestContext context = s.context;
		byte[] file = Files.readAllBytes(ConfigManager.path());
		try (TestDedicatedServerContext server = context.worldBuilder().createServer()) {
			int own;
			try (TestDedicatedServerConnection connection = server.connect()) {
				own = connected(context, server, connection, result, settings);
			}
			// Disconnected (the server still runs).
			// The client reloads its own file on the disconnect event, run later on the client thread; the same task puts the
			// market clock offset back to 0. On a busy machine (a full run) it came after 60 ticks once (TODO 26-12-12):
			// wait for the offset first, longer, then check the settings.
			int ownValue = own;
			boolean handled = waitClient(context, client -> (Long) staticField(MarketClock.class, "clientOffset") == 0, 200);
			waitClient(context, client -> TradeExpansionConfig.get().trade.maxPerTransaction == ownValue, 20);
			int now = TradeExpansionConfig.get().trade.maxPerTransaction;
			check(now == own, "after disconnecting, trade.maxPerTransaction is %d, not the client's own %d (%s)", now, own,
					handled ? "the disconnect task ran: something set the server's value again" : "the disconnect task had not run in 200 ticks");
			long offset = context.computeOnClient(client -> (Long) staticField(MarketClock.class, "clientOffset"));
			check(offset == 0, "after disconnecting, the client's market clock is still %d ticks ahead", offset);
		} finally {
			Files.write(ConfigManager.path(), file);
			ConfigManager.load();
		}
	}

	/** The part of {@link #dedicatedServer} while connected. Returns trade.maxPerTransaction of the client's own file. */
	private static int connected(ClientGameTestContext context, TestDedicatedServerContext server, TestDedicatedServerConnection connection,
			CaseResult.Builder result, CaseResult.Builder settings) {
		{
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			int players = server.computeOnServer(srv -> srv.getPlayerList().getPlayerCount());
			check(players == 1, "the dedicated server has %d players", players);
			BlockPos stall = villageAndStall(server);
			context.waitTicks(5);
			context.getInput().lookAt(stall.below());
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			check(server.computeOnServer(srv -> srv.overworld().getBlockState(stall).is(ModBlocks.MARKET_STALL)), "the stall was not placed on the dedicated server");
			context.getInput().lookAt(stall);
			context.waitTicks(2);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitForScreen(MarketScreen.class);
			MarketScreen market = screen(context);
			check(waitClient(context, client -> get(market, "snapshot") != null, 40), "the trade screen got no snapshot from the dedicated server");
			mouseAway(context);
			screenshot(context, result, "14-1_dedicated_trade_screen");
			buyAndSell(context, server, market);
			context.setScreen(() -> null);

			// 13-2: the settings screen while connected.
			try {
				YACLScreen yacl = openConfig(context);
				Option<?> serverOption = option(yacl, KEY + "trade.maxPerTransaction");
				Option<?> goodsButton = option(yacl, GOODS_KEY + "open");
				@SuppressWarnings("unchecked")
				Option<Boolean> clientOption = (Option<Boolean>) option(yacl, KEY + "client.showDebugTooltip");
				check(!serverOption.available(), "trade.maxPerTransaction can be changed while connected to a server");
				check(!goodsButton.available(), "the goods manager opens while connected to a server");
				check(clientOption.available(), "the display option client.showDebugTooltip is grayed out while connected");
				int before = TradeExpansionConfig.get().trade.maxPerTransaction;
				boolean value = !TradeExpansionConfig.get().client.showDebugTooltip;
				context.runOnClient(client -> clientOption.requestSet(value));
				context.waitTicks(2);
				screenshot(context, settings, "13-2_settings_on_server");
				save(context, yacl);
				context.waitTicks(3);
				check(TradeExpansionConfig.get().client.showDebugTooltip == value, "the display option did not apply after saving");
				check(ConfigManager.read(ConfigManager.path()).client.showDebugTooltip == value, "the display option is not in the file");
				check(TradeExpansionConfig.get().trade.maxPerTransaction == before, "saving changed trade.maxPerTransaction");
				context.setScreen(() -> null);
			} catch (Throwable t) {
				throw new SettingsFailed(t);
			}

			// 14-5: the server's clock and settings while connected.
			server.runCommand("aktradeex clock advance 0.5");
			long serverOffset = server.computeOnServer(srv -> MarketRegistry.get(srv).clockOffset());
			check(serverOffset > 0, "clock advance did not move the dedicated server's market clock");
			check(waitClient(context, client -> client.level != null && MarketClock.offset(client.level) == serverOffset, 40),
					"the client did not get the server's clock offset %d", serverOffset);
			int own = ConfigManager.read(ConfigManager.path()).trade.maxPerTransaction;
			int changed = own == 48 ? 32 : 48;
			server.runOnServer(srv -> {
				TradeExpansionConfig c = ConfigManager.copy(TradeExpansionConfig.get());
				c.trade.maxPerTransaction = changed;
				ConfigManager.apply(c);
				ServerConfig.sync(srv);
			});
			check(waitClient(context, client -> TradeExpansionConfig.get().trade.maxPerTransaction == changed, 40),
					"the server's trade.maxPerTransaction %d did not reach the client", changed);
			return own;
		}
	}

	/** 14-5: buys one of a good and sells one of another on the dedicated server, with the screen's buttons. */
	private static void buyAndSell(ClientGameTestContext context, TestDedicatedServerContext server, MarketScreen screen) {
		server.runOnServer(srv -> WalletService.give(player(srv), 100_000));
		context.waitTicks(3);
		MarketSnapshotS2C snapshot = snapshot(context, screen);
		MarketSnapshotS2C.GoodView buy = snapshot.goods().stream()
				.filter(v -> v.buy() && v.unit() == 1 && v.patch().isEmpty() && !v.special() && v.stock() >= 2)
				.findFirst().orElseThrow(() -> new AssertionError("no good to buy on the dedicated server"));
		Item bought = itemOf(buy);
		int had = server.computeOnServer(srv -> count(player(srv), bought));
		long money = server.computeOnServer(srv -> WalletService.balance(player(srv)));
		select(context, screen, buy.goods());
		mouseAway(context);
		context.clickScreenButton("screen.ak_trade_expansion.confirm.buy");
		check(waitServer(context, server, srv -> count(player(srv), bought) == had + 1, 40), "buying %s on the dedicated server gave no item", buy.goods());
		long afterBuy = server.computeOnServer(srv -> WalletService.balance(player(srv)));
		check(afterBuy < money, "buying %s on the dedicated server took no money", buy.goods());
		MarketSnapshotS2C next = newSnapshot(context, screen, snapshot);

		MarketSnapshotS2C.GoodView sell = next.goods().stream()
				.filter(v -> v.sell() && v.unit() == 1 && v.patch().isEmpty() && !v.special() && !v.goods().equals(buy.goods())
						&& context.computeOnClient(client -> client.player.getInventory().countItem(itemOf(v))) == 0)
				.findFirst().orElseThrow(() -> new AssertionError("no good to sell on the dedicated server"));
		Item sold = itemOf(sell);
		context.setScreen(() -> null);
		server.runOnServer(srv -> giveItems(player(srv), sold, 1));
		check(waitClient(context, client -> client.player.getInventory().countItem(sold) == 1, 40), "the item to sell did not reach the client");
		context.getInput().pressKey(options -> options.keyUse); // still looking at the stall
		context.waitForScreen(MarketScreen.class);
		MarketScreen again = screen(context);
		check(waitClient(context, client -> get(again, "snapshot") != null, 40), "the reopened trade screen got no snapshot");
		putInSellSlot(context, again, sold);
		context.waitTicks(3);
		context.clickScreenButton("screen.ak_trade_expansion.confirm.sell");
		check(waitServer(context, server, srv -> count(player(srv), sold) == 0
				&& WalletService.balance(player(srv)) > afterBuy, 40), "selling %s on the dedicated server did not go through", sell.goods());
	}

	private static boolean waitServer(ClientGameTestContext context, TestDedicatedServerContext server,
			java.util.function.Predicate<net.minecraft.server.MinecraftServer> condition, int ticks) {
		for (int i = 0; i < ticks; i++) {
			if (server.computeOnServer(condition::test)) return true;
			context.waitTick();
		}
		return server.computeOnServer(condition::test);
	}

	private static Object staticField(Class<?> owner, String name) {
		try {
			java.lang.reflect.Field f = owner.getDeclaredField(name);
			f.setAccessible(true);
			return f.get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** 1-7: YACL without Mod Menu: the title screen comes up and the settings screen still opens (from code). */
	static void yaclWithoutModMenu(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		check(net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("yet_another_config_lib_v3"), "YACL is not loaded");
		check(!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("modmenu"), "Mod Menu is loaded (the run should leave it out)");
		context.waitForScreen(TitleScreen.class);
		screenshot(context, result, "1-7_title_without_modmenu");
		YACLScreen yacl = openConfig(context);
		check(!yacl.config.categories().isEmpty(), "the settings screen has no tabs");
		context.waitTicks(5);
		screenshot(context, result, "1-7_settings_without_modmenu");
		context.setScreen(() -> null);
	}

	/** 13-2 failed (recorded on its own result) while 14-1 passed. */
	static final class SettingsFailed extends ClientChecklistTests.AlsoFailed {
		SettingsFailed(Throwable cause) {
			super(cause);
		}
	}

	// ---- helpers

	/** The settings screen with every setting (its first view has only the most used ones: "すべて表示…" opens the rest). */
	private static YACLScreen openConfig(ClientGameTestContext context) {
		return openConfig(context, () -> null);
	}

	private static YACLScreen openConfig(ClientGameTestContext context, java.util.function.Supplier<Screen> parent) {
		YACLScreen basic = openBasic(context, parent);
		context.runOnClient(client -> showAll(basic, basic.config.categories().getFirst()).action().accept(basic, null));
		context.waitTicks(5);
		Screen screen = context.computeOnClient(client -> client.gui.screen());
		check(screen instanceof YACLScreen && screen != basic, "\"すべて表示…\" did not open the whole settings screen (%s)", screen);
		return (YACLScreen) screen;
	}

	/** The button to the rest of the settings at the end of a tab. */
	private static ButtonOption showAll(YACLScreen screen, ConfigCategory category) {
		Option<?> last = category.groups().getLast().options().getLast();
		check(last instanceof ButtonOption && last.name().getContents() instanceof TranslatableContents t && t.getKey().equals(KEY + "show_all"),
				"the tab \"%s\" has no button to the rest of the settings", category.name().getString());
		return (ButtonOption) last;
	}

	private static YACLScreen openBasic(ClientGameTestContext context, java.util.function.Supplier<Screen> parent) {
		context.setScreen(() -> ConfigScreen.create(parent.get()));
		context.waitTicks(5);
		Screen screen = context.computeOnClient(client -> client.gui.screen());
		check(screen instanceof YACLScreen, "the config screen did not open (%s)", screen);
		return (YACLScreen) screen;
	}

	private static Option<?> option(YACLScreen screen, String key) {
		for (ConfigCategory category : screen.config.categories()) {
			for (OptionGroup group : category.groups()) {
				for (Option<?> option : group.options()) {
					if (option.name().getContents() instanceof TranslatableContents t && t.getKey().equals(key)) return option;
				}
			}
		}
		throw new AssertionError("no option " + key + " on the config screen");
	}

	/** The save button of YACL ("変更を保存"), or the same action when its text is not found. */
	private static void save(ClientGameTestContext context, YACLScreen screen) {
		if (!context.tryClickScreenButton("yacl.gui.save")) {
			AutotestReport.LOGGER.info("No YACL save button found by its key: saving through YACLScreen.finishOrSave");
			context.runOnClient(client -> screen.finishOrSave());
		}
		context.waitTicks(3);
	}

	/** Writes the config file back and reloads it (in singleplayer the integrated server reloads it too). */
	private static void restore(Session s, byte[] file) throws IOException {
		Path path = ConfigManager.path();
		Files.write(path, file);
		s.context.setScreen(() -> null);
		if (s.world != null) {
			s.world.getServer().runOnServer(ServerConfig::reload);
			s.context.waitTicks(3);
			applyTestConfig(s.world.getServer());
		} else {
			ConfigManager.load();
		}
	}
}
