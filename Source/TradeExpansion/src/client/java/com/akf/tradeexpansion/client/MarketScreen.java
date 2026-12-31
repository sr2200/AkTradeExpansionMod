package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DevelopmentMath;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.item.WalletItem;
import com.akf.tradeexpansion.market.Frontier;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.menu.MarketLayout;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.mixin.client.AbstractContainerScreenAccessor;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.DevelopmentResultS2C;
import com.akf.tradeexpansion.network.ExchangeRequestC2S;
import com.akf.tradeexpansion.network.ExchangeResultS2C;
import com.akf.tradeexpansion.network.LotteryS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.MintRequestC2S;
import com.akf.tradeexpansion.network.MintResultS2C;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.network.SellAllC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.network.TradeRequestC2S;
import com.akf.tradeexpansion.network.TradeResultS2C;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeResult;
import com.akf.tradeexpansion.trade.TradeService;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Trade screen (design A-4): buy / sell / bank / board / request / exchange tabs, goods list with price meter,
 * change since opening (▲▼) and price graph, quantity, preview and confirm, card / cash switch (E-8), sell slot.
 * All prices are computed with the same {@link PriceModel} the server uses.
 */
public class MarketScreen extends AbstractContainerScreen<MarketMenu> {
	static final int LIST_X = 8;
	static final int LIST_Y = 36;
	static final int ROW_H = MarketLayout.ROW_H;
	static final int PANEL_W = 78;
	/** N-4 mint panel (exchange tab): top of its title and the height of one metal (icon and text, then the buttons). */
	private static final int MINT_Y = 36;
	private static final int MINT_ROW_H = 38;
	private static final int MINT_MAX_BATCHES = 64;
	/** Notes and warnings on the light right panel. */
	static final int COLOR_PANEL_NOTE = 0xFF606060;
	static final int COLOR_PANEL_WARN = 0xFFA02020;
	/** Prices on the light right panel ({@link #COLOR_GOLD} cannot be read on it). */
	static final int COLOR_PANEL_GOLD = 0xFF7A5000;
	private static final int TAB_W = 32;

	private static final int COLOR_BG = 0xFFC6C6C6;
	static final int COLOR_DARK = 0xFF555555;
	static final int COLOR_LIGHT = 0xFFFFFFFF;
	private static final int COLOR_LIST_BG = 0xFF8B8B8B;
	static final int COLOR_TEXT = 0xFF404040;
	static final int COLOR_WHITE = 0xFFFFFFFF;
	static final int COLOR_GRAY = 0xFFA0A0A0;
	static final int COLOR_RED = 0xFFFF5555;
	static final int COLOR_GREEN = 0xFF55FF55;
	static final int COLOR_GOLD = 0xFFFFD700;
	/** X: the prize lines of the lottery (lighter than COLOR_GRAY, which is hard to read on the list). */
	static final int COLOR_LIGHT_GRAY = 0xFFDDDDDD;
	static final int COLOR_ORANGE = 0xFFFFAA33;
	private static final int COLOR_RAIN = 0xFF66BBFF;
	static final int COLOR_WARNING = 0xFFA02020;
	private static final int COLOR_UNAVAILABLE_ROW = 0xFF7E6A6A;
	private static final int COLOR_SPECIAL = 0xFF8FE3FF;
	/** Width kept free at the right end of the title row (other mods may put buttons there, A-4). */
	private static final int TITLE_RIGHT_RESERVE = 24;
	/**
	 * A-4 (v1.56): the "?" (help) button; v1.64: in the bottom right corner, right of the hotbar (free whatever
	 * client.balancePosition is: the balance column ends above the hotbar), so it does not look like the sell slot's;
	 * right of the sell slot (v1.56) when the screen is too narrow. The top right of the title row is where other mods
	 * add their buttons (it was there in v1.55).
	 */
	static final int HELP_SIZE = 12;
	/** "Sell all" confirmation: over the list and the right panel (A-4, v0.32). */
	static final int SCROLLBAR_W = 6;
	private static final int COLOR_SCROLL_TRACK = 0xFF2B2B2B;
	private static final int COLOR_SCROLL_THUMB = 0xFFC6C6C6;
	private static final int SELL_ALL_X = 8;
	private static final int SELL_ALL_Y = 18;

	/** N-6: coin donations of the development tab. */

	private enum Tab {
		BUY("buy"), SELL("sell"), BANK("bank"), BOARD("board"), QUEST("quest"), EXCHANGE("exchange"), TOWN("town"), STAFF("staff"), COMPANY("company");

		final String key;

		Tab(String key) {
			this.key = key;
		}
	}

	private MarketSnapshotS2C snapshot;
	private Tab tab = Tab.BUY;
	private Identifier selected;
	private int quantity = 1;
	int scroll;
	boolean pending;
	private Component status = Component.empty();
	private int statusColor = COLOR_TEXT;
	/** Unit prices when the screen received its first snapshot, for the ▲▼ marks (Q17). */
	private final Map<Identifier, Long> baselineBuy = new HashMap<>();
	private final Map<Identifier, Long> baselineSell = new HashMap<>();
	/** Latest bank balance / card validity from the server (E-7 / E-8); {@code null} until received. */
	AccountS2C account;
	private boolean payByCard = true;
	/** Sell slot (A-4 操作2): last item seen there, to auto-select its good once. */
	private ItemStack lastSellSlot = ItemStack.EMPTY;

	private final Map<Tab, Button> tabButtons = new HashMap<>();
	private Button paymentButton;
	private Button confirmButton;
	private Button sellAllButton;
	private Button sellAllConfirmButton;
	private Button sellAllCancelButton;
	/** A-4 (v0.32): the "sell all" confirmation is open (drawn over the list and the right panel). */
	private boolean sellAllOpen;
	private boolean sellAllPending;
	/** The total the last "売る" of the box sent (the box is repriced every tick, so it may differ from an earlier read). */
	private long sellAllSentTotal;
	private final List<SellAllLine> sellAllLines = new ArrayList<>();
	private int sellAllScroll;
	/** Which scrollbar thumb is being dragged (A-4, v0.33.1). */
	private enum Drag { NONE, LIST, SELL_ALL }
	private Drag dragging = Drag.NONE;
	private double dragOffset;
	private final List<Button> tradeWidgets = new ArrayList<>();
	private final List<Button> exchangeWidgets = new ArrayList<>();
	/** N-4 mint: per metal of the snapshot's MintView, "9 blocks" and "all" (exchange tab, right panel). */
	private final List<Button[]> mintButtons = new ArrayList<>();
	/** Q (v0.48): the staff tab (its own widgets and drawing). */
	private final StaffTab staffTab = new StaffTab(this);
	/** AF (v1.99; v2.04: a tab of its own). */
	private final CompanyTab companyTab = new CompanyTab(this);
	private final TownTab townTab = new TownTab(this);
	private final BankTab bankTab = new BankTab(this);
	private final BoardTab boardTab = new BoardTab(this);
	private final QuestTab questTab = new QuestTab(this);
	/** A-4 (v1.55): the "how to play" help, over the list and the right panel. */
	private final HelpPanel help = new HelpPanel(this, c -> !(c.id().equals("town") && snapshot != null && !townAvailable())
			&& !(c.id().equals("staff") && snapshot != null && !staffAvailable()) && !(c.id().equals("company") && !companyAvailable()));
	private Button helpButton;
	/** Visibility of the screen's other widgets when the help opened, given back when it closes. */
	private final Map<net.minecraft.client.gui.components.AbstractWidget, Boolean> hiddenByHelp = new HashMap<>();

	/**
	 * A-4 (v0.33): sizes from the layout the menu was made with (fits the window when the screen opened). v0.77: made
	 * smaller when the window no longer fits it ({@link #fitWindow}).
	 */
	private MarketLayout layout;
	int listW;
	int rows;
	int panelX;
	/** Extra width of the list over the base 200: added to the name columns. */
	int wide;
	private int sellAllW;
	private int sellAllH;
	private int sellAllRows;

	public MarketScreen(MarketMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, menu.layout().width(), menu.layout().height());
		applyLayout(menu.layout());
		this.snapshot = ClientMarketCache.get(menu.marketId());
		if (snapshot != null) recordBaseline(snapshot);
		// N-4: a facility's sign opens its tab.
		for (Tab t : Tab.values()) {
			if (t.key.equals(menu.initialTab())) tab = t;
		}
		// v0.83: an employee at its home market opens the staff tab with itself selected ("staff:<id>").
		if (menu.initialTab().startsWith("staff:")) {
			tab = Tab.STAFF;
			try {
				staffPreselect = Integer.parseInt(menu.initialTab().substring("staff:".length()));
			} catch (NumberFormatException e) {
				staffPreselect = -1;
			}
		}
		// A-4 (v1.55): until the help is opened once, the status row points to the "?" button.
		if (TradeExpansionConfig.get().client.helpHint) status = Component.translatable("screen.ak_trade_expansion.help.hint");
	}

	/** v0.83: the employee to select when the screen opens on the staff tab (-1: none), and whether it was asked for. */
	private int staffPreselect = -1;
	private boolean staffOpened;

	/** A-4: the sizes that follow the layout. */
	private void applyLayout(MarketLayout l) {
		this.layout = l;
		this.wide = l.extraWidth();
		this.listW = 200 + wide;
		this.rows = l.rows();
		this.panelX = LIST_X + listW + 6;
		this.sellAllW = l.width() - 16;
		this.sellAllH = 134 + l.extraRows() * ROW_H;
		this.sellAllRows = 5 + l.extraRows();
	}

	/**
	 * A-4 (v0.77): when the window became too small for the screen (resized while open), the screen and its slots shrink
	 * to what fits. It does not grow again while open (a larger window is used the next time it opens).
	 */
	private void fitWindow() {
		MarketLayout fit = MarketLayout.fit(width, height);
		if (fit.extraRows() >= layout.extraRows() && fit.extraWidth() >= layout.extraWidth()) return;
		MarketLayout smaller = new MarketLayout(Math.min(fit.extraRows(), layout.extraRows()), Math.min(fit.extraWidth(), layout.extraWidth()));
		menu.relayout(smaller);
		var image = (AbstractContainerScreenAccessor) this;
		image.tradeExpansion$setImageWidth(smaller.width());
		image.tradeExpansion$setImageHeight(smaller.height());
		applyLayout(smaller);
		scroll = Math.clamp(scroll, 0, Math.max(0, rowCount() - rows));
	}

	@Override
	protected void init() {
		fitWindow(); // before super.init(), which centres the screen by its size
		super.init();
		int x = leftPos;
		int y = topPos;
		tabButtons.clear();
		tradeWidgets.clear();
		exchangeWidgets.clear();
		mintButtons.clear();
		bankTab.init(b -> addRenderableWidget(b), x, y, panelX); // E-7, X, Y

		Tab[] tabs = Tab.values();
		// The tabs fit above the list; each is as wide as its label needs (AF, v2.04: nine tabs).
		int[] widths = tabWidths(tabs);
		int tx = x + LIST_X;
		for (int i = 0; i < tabs.length; i++) {
			Tab t = tabs[i];
			tabButtons.put(t, addRenderableWidget(FittedButton.create(Component.translatable("screen.ak_trade_expansion.tab." + t.key), b -> setTab(t),
					tx, y + 18, widths[i], 14)));
			tx += widths[i] + 1;
		}
		paymentButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
			payByCard = !payByCard;
			updateButtons();
		}).bounds(x + panelX, y + 18, PANEL_W, 14).build());

		// Trade (buy / sell) panel
		tradeWidgets.add(addRenderableWidget(Button.builder(Component.literal("-"), b -> setQuantity(quantity - 1)).bounds(x + panelX, y + 60, 14, 14).build()));
		tradeWidgets.add(addRenderableWidget(Button.builder(Component.literal("+"), b -> setQuantity(quantity + 1)).bounds(x + panelX + 64, y + 60, 14, 14).build()));
		tradeWidgets.add(addRenderableWidget(Button.builder(Component.literal("1"), b -> setQuantity(1)).bounds(x + panelX, y + 78, 16, 14).build()));
		tradeWidgets.add(addRenderableWidget(Button.builder(Component.literal("8"), b -> setQuantity(8)).bounds(x + panelX + 18, y + 78, 16, 14).build()));
		tradeWidgets.add(addRenderableWidget(Button.builder(Component.literal("64"), b -> setQuantity(64)).bounds(x + panelX + 36, y + 78, 20, 14).build()));
		tradeWidgets.add(addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.max"), b -> setQuantity(maxQuantity(false)))
				.bounds(x + panelX + 58, y + 78, 20, 14).build()));
		confirmButton = addRenderableWidget(Button.builder(Component.empty(), b -> confirm()).bounds(x + panelX, y + 122, PANEL_W, 16).build());
		tradeWidgets.add(confirmButton);

		// Exchange tab (E-3): per tier above copper, break one tier down or make it from the tier below.
		CoinType[] coins = CoinType.values();
		for (int t = 1; t < coins.length; t++) {
			int tier = t;
			int ry = y + LIST_Y + 2 + (t - 1) * 26;
			exchangeWidgets.add(addRenderableWidget(Button.builder(Component.literal("↓1"), b -> exchange(tier, false, 1)).bounds(x + LIST_X + 112, ry, 20, 14).build()));
			exchangeWidgets.add(addRenderableWidget(Button.builder(Component.literal("↓10"), b -> exchange(tier, false, 10)).bounds(x + LIST_X + 133, ry, 20, 14).build()));
			exchangeWidgets.add(addRenderableWidget(Button.builder(Component.literal("↑1"), b -> exchange(tier, true, 1)).bounds(x + LIST_X + 156, ry, 20, 14).build()));
			exchangeWidgets.add(addRenderableWidget(Button.builder(Component.literal("↑10"), b -> exchange(tier, true, 10)).bounds(x + LIST_X + 177, ry, 20, 14).build()));
		}

		// N-4 mint: two metals (copper and iron blocks), each with "9 blocks" and "all" in the right panel.
		for (int i = 0; i < 2; i++) {
			int metal = i;
			int by = y + MINT_Y + 14 + i * MINT_ROW_H + 19;
			Button one = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.mint.one"), b -> mint(metal, 1))
					.bounds(x + panelX, by, 30, 14).build());
			Button all = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.mint.all"), b -> mint(metal, -1))
					.bounds(x + panelX + 32, by, PANEL_W - 32, 14).build());
			mintButtons.add(new Button[] {one, all});
		}

		townTab.init(b -> addRenderableWidget(b), x, y, panelX); // N-6

		// A-4 (v0.32): sell everything the market takes from the main inventory (not the hotbar) and the sell slot.
		sellAllButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.sell_all"), b -> openSellAll())
				.bounds(x + panelX, y + 139, PANEL_W, 14).build());
		sellAllConfirmButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.sell_all.confirm"), b -> confirmSellAll())
				.bounds(x + SELL_ALL_X + sellAllW - 108, y + SELL_ALL_Y + sellAllH - 18, 52, 14).build());
		sellAllCancelButton = addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> closeSellAll())
				.bounds(x + SELL_ALL_X + sellAllW - 54, y + SELL_ALL_Y + sellAllH - 18, 50, 14).build());
		questTab.init(b -> addRenderableWidget(b), x, y, panelX); // J
		boardTab.init(b -> addRenderableWidget(b), x, y, panelX); // I
		staffTab.init(b -> addRenderableWidget(b), x, y, panelX);
		companyTab.init(w -> addRenderableWidget(w), x, y, panelX); // AF
		hiddenByHelp.clear();
		int helpX = imageWidth - HELP_SIZE - 6;
		int helpY = imageHeight - HELP_SIZE - 6;
		if (helpX < layout.inventoryX() + 9 * 18 + 4) { // no room right of the hotbar: right of the sell slot
			helpX = layout.sellSlotX() + 16 + 6;
			helpY = layout.sellSlotY() + 2;
		}
		helpButton = addRenderableWidget(Button.builder(Component.literal("?"), b -> openHelp())
				.bounds(x + helpX, y + helpY, HELP_SIZE, HELP_SIZE)
				.tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.help.button"))).build());
		help.init(b -> addRenderableWidget(b), x + SELL_ALL_X, y + SELL_ALL_Y, sellAllW, sellAllH);
		updateButtons();
	}

	// ---- help (A-4, v1.55) ----

	/** Width of the title row left for the title, the reputation and the trends (the right end excluded). */
	private int titleRoom() {
		int room = imageWidth - 16 - TITLE_RIGHT_RESERVE;
		Player viewer = player();
		if (viewer != null && TradeExpansionConfig.get().client.balancePosition == TradeExpansionConfig.BalancePosition.TOP_RIGHT) {
			// The balance takes the right end of the title row: the title and the reputation stop before it.
			room = imageWidth - 16 - font.width(topRightBalance(viewer)) - 8;
		}
		return room;
	}

	private void openHelp() {
		if (help.isOpen() || sellAllOpen) return;
		boolean first = TradeExpansionConfig.get().client.helpHint;
		hiddenByHelp.clear();
		for (var child : children()) {
			if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && !help.widgets().contains(widget)) {
				hiddenByHelp.put(widget, widget.isVisible());
			}
		}
		help.open(tab.key, first);
		if (first) {
			// The hint has done its job: it is not shown again (kept in the client settings, all worlds).
			saveClientSettings(c -> c.helpHint = false);
			if (status.getString().equals(Component.translatable("screen.ak_trade_expansion.help.hint").getString())) status = Component.empty();
		}
		updateButtons();
	}

	void closeHelp() {
		if (!help.isOpen()) return;
		help.close();
		hiddenByHelp.forEach((widget, visible) -> widget.setVisible(visible));
		hiddenByHelp.clear();
		updateButtons();
	}

	/** For the tests: the help panel. */
	HelpPanel help() {
		return help;
	}

	/** Changes the client settings and writes them to the file (only the client section of it). */
	private static void saveClientSettings(Consumer<TradeExpansionConfig.Client> change) {
		TradeExpansionConfig live = ConfigManager.copy(TradeExpansionConfig.get());
		change.accept(live.client);
		TradeExpansionConfig.set(live);
		TradeExpansionConfig file = ConfigManager.read(ConfigManager.path());
		file.client = live.client;
		ConfigManager.write(ConfigManager.path(), file);
	}

	/** Tab widths from their labels: all labels shrunk alike when they do not fit above the list, widened up to TAB_W when they do. */
	private int[] tabWidths(Tab[] tabs) {
		int room = listW + 4 - tabs.length; // 1px between the tabs, and 3 of the 6 before the right panel
		int[] widths = new int[tabs.length];
		int total = 0;
		for (int i = 0; i < tabs.length; i++) {
			widths[i] = font.width(Component.translatable("screen.ak_trade_expansion.tab." + tabs[i].key)) + 8;
			total += widths[i];
		}
		if (total > room) {
			shrinkTabs(widths, 8, room);
		} else {
			int extra = (room - total) / tabs.length;
			for (int i = 0; i < tabs.length; i++) widths[i] = Math.max(widths[i], Math.min(TAB_W, widths[i] + extra));
		}
		return widths;
	}

	/**
	 * Makes tabs fit {@code room}: from widths of their labels and {@code padding} to widths at which {@link FittedButton}
	 * draws every label at the same scale; when they fit at full size, what is left is shared evenly.
	 */
	static void shrinkTabs(int[] widths, int padding, int room) {
		int margins = 4; // of a button's label, both sides
		int text = 0;
		for (int w : widths) text += w - padding;
		int left = Math.max(0, room - margins * widths.length);
		for (int i = 0; i < widths.length; i++) {
			int label = widths[i] - padding;
			widths[i] = margins + (left >= text ? label + (left - text) / widths.length : label * left / text);
		}
	}

	// ---- access for the staff tab (Q) ----

	long marketId() {
		return menu.marketId();
	}

	MarketSnapshotS2C snapshot() {
		return snapshot;
	}

	net.minecraft.client.gui.Font screenFont() {
		return font;
	}

	net.minecraft.world.Container sellSlot() {
		return menu.sellSlot();
	}

	int left() {
		return leftPos;
	}

	int top() {
		return topPos;
	}

	void status(Component text, boolean success) {
		setStatus(text, success);
	}

	void refreshButtons() {
		updateButtons();
	}

	void resetScroll() {
		scroll = 0;
	}

	boolean payingByCard() {
		return useCard();
	}

	net.minecraft.world.item.ItemStack sellSlotItem() {
		return menu.sellSlotItem();
	}

	void fit(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color, boolean shadow) {
		fitText(g, text, x, y, maxWidth, color, shadow);
	}

	/** As {@link #fit}, but shrunk down to {@code minScale} before it is cut. */
	void fit(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color, boolean shadow, float minScale) {
		fitText(g, text, x, y, maxWidth, color, shadow, minScale);
	}

	/** AF: the player's company and the shares at this market. */
	public void onCompany(com.akf.tradeexpansion.network.CompanyS2C data) {
		companyTab.onData(data);
	}

	CompanyTab company() {
		return companyTab;
	}

	/** AF: from the board's line on the shares: the company tab. */
	void openCompany() {
		if (companyAvailable()) setTab(Tab.COMPANY);
	}

	/** Q: the staff tab's data. */
	public void onStaff(StaffS2C data) {
		staffTab.onData(data);
	}

	// ---- packets ----

	public void onSnapshot(MarketSnapshotS2C newSnapshot) {
		if (newSnapshot.marketId() != menu.marketId()) return;
		snapshot = newSnapshot;
		recordBaseline(newSnapshot);
		if (sellAllOpen) rebuildSellAll(); // latest prices while the confirmation is open
		updateButtons();
	}

	private void recordBaseline(MarketSnapshotS2C s) {
		for (GoodView view : s.goods()) {
			baselineBuy.putIfAbsent(view.goods(), PriceModel.buyPrice(view.params(), view.pressure()));
			baselineSell.putIfAbsent(view.goods(), PriceModel.sellPrice(view.params(), view.pressure()));
		}
	}

	public void onResult(TradeResultS2C result) {
		pending = false;
		if (sellAllPending) {
			// A-4: result of "sell all"
			sellAllPending = false;
			if (result.result() == TradeResult.SUCCESS) {
				sellAllOpen = false;
				setStatus(Component.translatable("screen.ak_trade_expansion.sell_all.done", result.quantity(), CoinItem.formatCopper(result.total())), true);
			} else {
				rebuildSellAll(); // latest prices (a new snapshot follows)
				setStatus(Component.translatable(result.result().translationKey()), false);
			}
			updateButtons();
			return;
		}
		if (result.result() == TradeResult.SUCCESS) {
			GoodView view = selectedView();
			Component name = view == null ? Component.empty() : view.displayStack().getHoverName();
			int items = result.quantity() * (view == null ? 1 : view.unit());
			setStatus(Component.translatable(result.buy() ? "screen.ak_trade_expansion.bought" : "screen.ak_trade_expansion.sold",
					name, items, CoinItem.formatCopper(result.total())), true);
		} else {
			setStatus(Component.translatable(result.result().translationKey()), false);
		}
		updateButtons();
	}

	public void onAccount(AccountS2C newAccount) {
		account = newAccount;
		if (newAccount.result() >= 0) {
			BankService.Result result = BankService.Result.values()[newAccount.result()];
			setStatus(Component.translatable("bank.ak_trade_expansion.result." + result.name().toLowerCase(Locale.ROOT)), result.success());
		}
		updateButtons();
	}

	/** Y: the guild shares shown on the bank tab. */
	public void onStocks(StocksS2C newStocks) {
		bankTab.onStocks(newStocks);
	}

	/** Y-6: the share prices last sent (also for the share orders of clerks), or {@code null}. */
	StocksS2C stocks() {
		return bankTab.stocks();
	}

	/** X: the lottery shown on the bank tab. */
	public void onLottery(LotteryS2C newLottery) {
		bankTab.onLottery(newLottery);
	}

	public void onBoard(BoardS2C newBoard) {
		if (newBoard.marketId() != menu.marketId()) return;
		boardTab.onBoard(newBoard);
		updateButtons();
	}

	/** AB-20 (v1.62): what the player's surveyed maps are worth here. */
	public void onMapAppraisal(com.akf.tradeexpansion.network.MapAppraisalS2C payload) {
		questTab.onAppraisal(payload);
		updateButtons();
	}

	/** AB-21 (v1.65): what the player's antiques are worth to the appraiser here. */
	public void onAntiqueAppraisal(com.akf.tradeexpansion.network.AntiqueAppraisalS2C payload) {
		questTab.onAntiqueAppraisal(payload);
		updateButtons();
	}

	public void onQuestResult(QuestResultS2C result) {
		pending = false;
		questTab.onResult(result);
		updateButtons();
	}

	/** N-6: outcome of a donation / build / marker request. */
	public void onDevelopmentResult(DevelopmentResultS2C result) {
		pending = false;
		if (result.result() == TradeResult.SUCCESS) {
			setStatus(switch (result.action()) {
				case DONATE_COINS -> Component.translatable("screen.ak_trade_expansion.town.donated", CoinItem.formatCopper(result.amount()), points(result.points()));
				case DONATE_ITEMS -> Component.translatable("screen.ak_trade_expansion.town.donated_items", result.amount(), points(result.points()));
				case BUILD -> Component.translatable("screen.ak_trade_expansion.town.build_started", points(result.points()));
				case UPGRADE -> Component.translatable("screen.ak_trade_expansion.town.upgrade_started", points(result.points()));
				case MARKER -> Component.translatable("screen.ak_trade_expansion.town.marker_given");
				case GOAL_ITEMS -> Component.translatable("screen.ak_trade_expansion.town.goal.gave_items", result.amount()); // AC-5 (v1.52)
				case GOAL_COINS -> Component.translatable("screen.ak_trade_expansion.town.goal.gave_coins", CoinItem.formatCopper(result.amount()));
			}, true);
		} else {
			setStatus(Component.translatable(result.result().translationKey()), false);
		}
		updateButtons();
	}

	/** Development points as a whole number with digit grouping. */
	static String points(double value) {
		return String.format(Locale.ROOT, "%,d", (long) Math.floor(value + 1e-9));
	}

	/** Q (v0.48.2): staff is on, or the player still has employees (server-side decision, MarketSnapshotS2C.staffTab). */
	private boolean staffAvailable() {
		return snapshot != null && snapshot.staffTab();
	}

	/** AF: companies are on, or the player still has one (to take its money back); not at an expedition's camp. */
	private boolean companyAvailable() {
		return companyTab.available() && (snapshot == null || !snapshot.frontier().equals(com.akf.tradeexpansion.market.Frontier.CAMP));
	}

	boolean townAvailable() {
		return snapshot != null && snapshot.development().enabled();
	}

	public void onExchangeResult(ExchangeResultS2C result) {
		boolean ok = result.result() == TradeResult.SUCCESS;
		setStatus(ok ? Component.translatable("screen.ak_trade_expansion.exchange.done") : Component.translatable(result.result().translationKey()), ok);
	}

	private void setStatus(Component text, boolean success) {
		status = text;
		statusColor = success ? COLOR_GREEN : COLOR_RED;
	}

	// ---- state ----

	private boolean tradeTab() {
		return tab == Tab.BUY || tab == Tab.SELL;
	}

	private boolean bankAvailable() {
		return snapshot != null && (snapshot.level() >= TradeExpansionConfig.get().bank.minMarketLevel || snapshot.development().bank()); // N-4
	}

	/** Card payment is used when chosen and a valid card is carried (E-8). */
	private boolean useCard() {
		return payByCard && account != null && account.validCard();
	}

	/**
	 * Whether the chosen payment covers {@code amount}: the cash, or the account with the card fee (none at a market with
	 * a bank building), as the server's {@code Payments} checks (E-8, N-4).
	 */
	boolean canAfford(long amount) {
		Player player = player();
		if (player == null) return false;
		if (!useCard()) return WalletService.balance(player) >= amount;
		double fee = snapshot != null && snapshot.development().bank() ? 0 : TradeExpansionConfig.get().bank.cardTransactionFee;
		return account.bankBalance() >= amount + (long) Math.ceil(amount * fee);
	}

	/** Y (v1.32): the shares page of the bank tab can be opened here (the board's guild news). */
	boolean stocksReachable() {
		return bankAvailable() && bankTab.stocksShown();
	}

	/** Y (v1.32): opens the shares page of the bank tab with {@code guild} chosen; false when it cannot be opened here. */
	boolean openStocks(Identifier guild) {
		if (!stocksReachable()) return false;
		bankTab.showStocks(guild);
		setTab(Tab.BANK);
		return true;
	}

	private void setTab(Tab newTab) {
		tab = newTab;
		scroll = 0;
		selected = null;
		questTab.reset();
		townTab.reset();
		quantity = 1;
		if (newTab == Tab.BOARD) boardTab.open();
		if (newTab == Tab.STAFF) {
			staffOpened = true;
			staffTab.open();
		}
		if (newTab == Tab.COMPANY) companyTab.open();
		updateButtons();
	}

	/** N-4: mint {@code batches} times 9 blocks of {@code metal} (-1 = as many as held, at most 64 times). */
	private void mint(int metal, int batches) {
		MarketSnapshotS2C.MintOption option = mintOption(metal);
		if (option == null) return;
		int n = batches < 0 ? DevelopmentMath.mintBatches(mintHeld(option), MINT_MAX_BATCHES) : batches;
		if (n <= 0) return;
		ClientPlayNetworking.send(new MintRequestC2S(menu.marketId(), metal, n));
	}

	public void onMintResult(MintResultS2C result) {
		boolean ok = result.result() == TradeResult.SUCCESS;
		setStatus(ok ? Component.translatable("screen.ak_trade_expansion.mint.done", CoinItem.formatCopper(result.value()))
				: Component.translatable(result.result().translationKey()), ok);
	}

	private MarketSnapshotS2C.MintOption mintOption(int metal) {
		if (snapshot == null || !snapshot.mint().built() || metal >= snapshot.mint().options().size()) return null;
		return snapshot.mint().options().get(metal);
	}

	/** Blocks of the option's metal in the inventory (the server takes them from there, not from the sell slot). */
	private long mintHeld(MarketSnapshotS2C.MintOption option) {
		Player player = player();
		return player == null ? 0 : InventoryUtil.countPlain(player, BuiltInRegistries.ITEM.getValue(option.block()));
	}

	/** Shows the mint buttons on the exchange tab of a market with a mint; enabled when a minting is possible. */
	private void updateMintButtons() {
		for (int i = 0; i < mintButtons.size(); i++) {
			MarketSnapshotS2C.MintOption option = tab == Tab.EXCHANGE && !sellAllOpen ? mintOption(i) : null;
			int batches = option == null ? 0 : DevelopmentMath.mintBatches(mintHeld(option), MINT_MAX_BATCHES);
			for (Button b : mintButtons.get(i)) {
				b.setVisible(option != null);
				b.active = option != null && option.enabled() && batches > 0;
			}
			if (option != null) {
				mintButtons.get(i)[0].setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(
						"screen.ak_trade_expansion.mint.one.tooltip", DevelopmentMath.MINT_BATCH, CoinItem.formatCopper(option.value()))));
				mintButtons.get(i)[1].setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(
						"screen.ak_trade_expansion.mint.all.tooltip", batches * DevelopmentMath.MINT_BATCH, CoinItem.formatCopper(option.value() * batches))));
			}
		}
	}

	/** E-3: {@code up} makes {@code count} coins of {@code tier} from the tier below; otherwise breaks {@code count} of them. */
	private void exchange(int tier, boolean up, int count) {
		ClientPlayNetworking.send(new ExchangeRequestC2S(menu.marketId(), up ? tier - 1 : tier, up, count));
	}

	/**
	 * A-4: goods lists cheapest first by the base price B (ties by id). B does not move with trades,
	 * so a row stays in place while the player buys or sells it.
	 */
	private static final Comparator<GoodView> BY_PRICE = Comparator.<GoodView>comparingDouble(v -> v.params().basePrice())
			.thenComparing(v -> v.goods().toString());

	/** The list of {@link #visibleGoods()} and what it was made for; made again every tick (the player's items change). */
	private List<GoodView> visibleGoods;
	private MarketSnapshotS2C visibleGoodsOf;
	private Tab visibleGoodsTab;

	/** The rows of the buy / sell tab (read only); drawing a frame asks for them several times. */
	private List<GoodView> visibleGoods() {
		if (visibleGoods == null || visibleGoodsOf != snapshot || visibleGoodsTab != tab) {
			visibleGoods = List.copyOf(listGoods());
			visibleGoodsOf = snapshot;
			visibleGoodsTab = tab;
		}
		return visibleGoods;
	}

	private List<GoodView> listGoods() {
		List<GoodView> list = new ArrayList<>();
		if (snapshot == null) return list;
		Player player = player();
		for (GoodView view : snapshot.goods()) {
			if (!(tab == Tab.BUY ? view.buy() : view.sell())) continue;
			// AB-13: a market takes many relics; the sell tab lists only those the player has
			if (tab == Tab.SELL && isRelic(view) && (player == null || InventoryUtil.count(player, sellMatch(view), menu.sellSlot()) <= 0)) continue;
			list.add(view);
		}
		list.sort(BY_PRICE);
		return list;
	}

	private static boolean isRelic(GoodView view) {
		return BuiltInRegistries.ITEM.wrapAsHolder(BuiltInRegistries.ITEM.getValue(view.item())).is(GoodsGroups.RELIC_ITEMS);
	}

	private GoodView selectedView() {
		if (selected == null || !tradeTab()) return null;
		for (GoodView view : visibleGoods()) {
			if (view.goods().equals(selected)) return view;
		}
		return null;
	}

	/** Number of rows of the current list (for scrolling). */
	private int rowCount() {
		return switch (tab) {
			case BUY, SELL -> visibleGoods().size();
			case QUEST -> questTab.rowCount(); // AB-14 (v1.44): the map shop under the requests, AB-20 (v1.62): the surveyed maps, AB-21 (v1.65): the appraiser
			// The board's view buttons (or the header line of a market's goods) take a row: counted as one more.
			case BOARD -> boardTab.rowCount();
			case STAFF -> staffTab.rowCount();
			case COMPANY -> companyTab.rowCount();
			default -> 0;
		};
	}

	/** State extrapolated to the client's clock (lazy recovery, B-3). */
	GoodState currentState(GoodView view) {
		GoodState state = view.state();
		if (minecraft != null && minecraft.level != null && snapshot != null) {
			double days = (MarketClock.now(minecraft.level) - snapshot.gameTime()) / (double) PriceModel.TICKS_PER_DAY;
			TradeExpansionConfig config = TradeExpansionConfig.get();
			PriceModel.recover(view.params(), state, days, config.recovery.restockMultiplier);
		}
		return state;
	}

	Player player() {
		return minecraft == null ? null : minecraft.player;
	}

	private boolean shiftAll() {
		return minecraft != null && minecraft.hasShiftDown() && TradeExpansionConfig.get().trade.allowShiftAll;
	}

	/**
	 * Largest quantity (in trading units) the trade could succeed with right now (B-5).
	 *
	 * @param all Shift: beyond {@code trade.maxPerTransaction} (A-4, Q13)
	 */
	private int maxQuantity(boolean all) {
		GoodView view = selectedView();
		Player player = player();
		if (view == null || player == null) return 0;
		GoodParams params = view.params();
		GoodState state = currentState(view);
		InventoryUtil.Match match = view.match();
		int limit = all ? TradeService.MAX_ALL : TradeExpansionConfig.get().trade.maxPerTransaction;
		if (tab == Tab.BUY) {
			int max = (int) Math.min(limit, Math.max(0, Math.floor(state.stock())));
			max = Math.min(max, PriceModel.units(InventoryUtil.freeSpaceFor(player, match, !useCard()), view.unit()));
			long funds = useCard()
					? (long) Math.floor(account.bankBalance() / (1 + (snapshot.development().bank() ? 0 : TradeExpansionConfig.get().bank.cardTransactionFee)))
					: WalletService.balance(player);
			return PriceModel.maxAffordable(params, state.pressure(), funds, max, view.unit(), snapshot.bulkDiscount());
		}
		int held = PriceModel.units(InventoryUtil.count(player, sellMatch(view), menu.sellSlot()), view.unit());
		return Math.min(limit, Math.min(held, PriceModel.sellCapacity(params, state)));
	}

	private void setQuantity(int value) {
		quantity = Math.clamp(value, 1, TradeExpansionConfig.get().trade.maxPerTransaction);
		updateButtons();
	}

	/** Which stacks the market takes as {@code view} when selling (valuations S-7 included). */
	private InventoryUtil.Match sellMatch(GoodView view) {
		return snapshot == null ? view.match() : view.match(snapshot.goods());
	}

	private long previewTotal(GoodView view, int qty) {
		GoodState state = currentState(view);
		if (tab == Tab.BUY) return PriceModel.sumBuy(view.params(), state.pressure(), qty, view.unit(), snapshot.bulkDiscount());
		Player player = player();
		double[] ratios = player != null && view.unit() == 1 ? InventoryUtil.sellRatios(player, sellMatch(view), menu.sellSlot(), qty) : null;
		return ratios != null ? PriceModel.sumSell(view.params(), state.pressure(), ratios) : PriceModel.sumSell(view.params(), state.pressure(), qty);
	}

	private void confirm() {
		GoodView view = selectedView();
		if (view == null || pending) return;
		boolean all = shiftAll();
		int qty = all ? maxQuantity(true) : quantity;
		if (qty <= 0) return;
		pending = true;
		ClientPlayNetworking.send(new TradeRequestC2S(menu.marketId(), view.goods(), tab == Tab.BUY, qty, previewTotal(view, qty), useCard(), all));
		updateButtons();
	}

	private void updateButtons() {
		if (confirmButton == null) return;
		// v0.83: opened on the staff tab, it waits for the first snapshot before deciding the tab is not there
		if (tab == Tab.BANK && !bankAvailable() || tab == Tab.TOWN && !townAvailable() || tab == Tab.STAFF && snapshot != null && !staffAvailable()
				|| tab == Tab.COMPANY && companyTab.data() != null && !companyAvailable()) tab = Tab.BUY;
		if (tab == Tab.STAFF && !staffOpened) {
			staffOpened = true;
			staffTab.open(staffPreselect);
		}
		tabButtons.forEach((t, b) -> b.active = t != tab);
		tabButtons.get(Tab.BANK).setVisible(bankAvailable());
		tabButtons.get(Tab.TOWN).setVisible(townAvailable());
		tabButtons.get(Tab.STAFF).setVisible(staffAvailable());
		tabButtons.get(Tab.COMPANY).setVisible(companyAvailable());
		paymentButton.setVisible((tradeTab() || tab == Tab.QUEST || tab == Tab.TOWN || tab == Tab.STAFF || tab == Tab.COMPANY || tab == Tab.BANK && bankTab.mode() != 0) // X / Y: lottery, shares
				&& account != null && account.validCard());
		paymentButton.setMessage(Component.translatable(payByCard ? "screen.ak_trade_expansion.pay.card" : "screen.ak_trade_expansion.pay.cash"));
		for (Button b : tradeWidgets) b.setVisible(tradeTab());
		bankTab.updateButtons(tab == Tab.BANK);
		for (Button b : exchangeWidgets) b.setVisible(tab == Tab.EXCHANGE);
		updateMintButtons();
		townTab.updateButtons(tab == Tab.TOWN);
		confirmButton.setMessage(Component.translatable(tab == Tab.BUY ? "screen.ak_trade_expansion.confirm.buy" : "screen.ak_trade_expansion.confirm.sell"));
		confirmButton.active = !pending && selectedView() != null && (shiftAll() ? maxQuantity(true) > 0 : quantity <= maxQuantity(false));

		questTab.updateButtons(tab == Tab.QUEST);
		boardTab.updateButtons(tab == Tab.BOARD);
		sellAllButton.setVisible(tab == Tab.SELL && !sellAllOpen);
		sellAllButton.active = !pending && snapshot != null;
		if (sellAllOpen) {
			// The confirmation covers the list and the right panel: only its own buttons work.
			for (Button b : tradeWidgets) b.setVisible(false);
			tabButtons.values().forEach(b -> b.setVisible(false));
			paymentButton.setVisible(false);
			boardTab.hide();
			townTab.hide();
		} else {
			tabButtons.values().forEach(b -> b.setVisible(true));
			tabButtons.get(Tab.BANK).setVisible(bankAvailable());
			tabButtons.get(Tab.TOWN).setVisible(townAvailable());
			tabButtons.get(Tab.STAFF).setVisible(staffAvailable());
			tabButtons.get(Tab.COMPANY).setVisible(companyAvailable());
		}
		companyTab.updateButtons(tab == Tab.COMPANY && !sellAllOpen); // AF
		staffTab.updateButtons(tab == Tab.STAFF && !sellAllOpen);
		sellAllConfirmButton.setVisible(sellAllOpen);
		sellAllCancelButton.setVisible(sellAllOpen);
		sellAllConfirmButton.active = sellAllOpen && !sellAllPending && sellAllTotal() > 0;
		if (helpButton != null) helpButton.setVisible(!sellAllOpen && !help.isOpen());
		help.updateButtons();
		if (help.isOpen()) {
			// The help covers the list and the right panel: only its own button works (the inventory still does).
			for (var child : children()) {
				if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && !help.widgets().contains(widget)) widget.setVisible(false);
			}
		}
	}

	// ---- sell all (A-4, v0.32) ----

	/** One good of the "sell all" confirmation. */
	private record SellAllLine(GoodView view, ItemStack stack, String itemId, int heldUnits, int units, long total, boolean excluded) {
	}

	private void openSellAll() {
		sellAllOpen = true;
		sellAllScroll = 0;
		rebuildSellAll();
		updateButtons();
	}

	private void closeSellAll() {
		sellAllOpen = false;
		sellAllPending = false;
		updateButtons();
	}

	/** Goods the market takes that the player holds outside the hotbar, priced like single sales. */
	private void rebuildSellAll() {
		sellAllLines.clear();
		Player player = player();
		if (player == null || snapshot == null) return;
		TradeExpansionConfig.Client client = TradeExpansionConfig.get().client;
		List<GoodView> goods = new ArrayList<>(snapshot.goods());
		goods.sort(BY_PRICE);
		for (GoodView view : goods) {
			if (!view.sell()) continue;
			InventoryUtil.Match match = sellMatch(view);
			int heldUnits = PriceModel.units(InventoryUtil.count(player, match, menu.sellSlot(), true), view.unit());
			if (heldUnits <= 0) continue;
			GoodState state = currentState(view);
			int units = Math.min(heldUnits, PriceModel.sellCapacity(view.params(), state));
			double[] ratios = view.unit() == 1 && units > 0 ? InventoryUtil.sellRatios(player, match, menu.sellSlot(), units, true) : null;
			long total = units <= 0 ? 0 : ratios != null ? PriceModel.sumSell(view.params(), state.pressure(), ratios) : PriceModel.sumSell(view.params(), state.pressure(), units);
			ItemStack stack = view.displayStack();
			String itemId = view.item().toString();
			// Tools and armour (items with durability) are left out unless the player included them.
			boolean excluded = client.sellAllExclude.contains(itemId) || stack.isDamageableItem() && !client.sellAllInclude.contains(itemId);
			sellAllLines.add(new SellAllLine(view, stack, itemId, heldUnits, units, total, excluded));
		}
	}

	private long sellAllTotal() {
		long total = 0;
		for (SellAllLine line : sellAllLines) if (!line.excluded()) total += line.total();
		return total;
	}

	private void confirmSellAll() {
		List<SellAllC2S.Line> lines = new ArrayList<>();
		for (SellAllLine line : sellAllLines) {
			if (!line.excluded() && line.units() > 0) lines.add(new SellAllC2S.Line(line.view().goods(), line.units()));
		}
		if (lines.isEmpty() || sellAllPending) return;
		sellAllPending = true;
		pending = true;
		sellAllSentTotal = sellAllTotal();
		ClientPlayNetworking.send(new SellAllC2S(menu.marketId(), lines, sellAllSentTotal, useCard()));
		updateButtons();
	}

	/** Clicking a line includes / excludes its item; the choice is kept in the client settings (all worlds). */
	private void toggleSellAll(SellAllLine line) {
		saveClientSettings(client -> {
			client.sellAllExclude.remove(line.itemId());
			client.sellAllInclude.remove(line.itemId());
			boolean byDefault = line.stack().isDamageableItem();
			if (line.excluded()) {
				if (byDefault) client.sellAllInclude.add(line.itemId());
			} else {
				client.sellAllExclude.add(line.itemId());
			}
		});
		rebuildSellAll();
		updateButtons();
	}

	private void extractSellAll(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int x = leftPos + SELL_ALL_X;
		int y = topPos + SELL_ALL_Y;
		g.fill(x - 1, y - 1, x + sellAllW + 1, y + sellAllH + 1, COLOR_DARK);
		g.fill(x, y, x + sellAllW, y + sellAllH, 0xFF3A3A3A);
		g.text(font, Component.translatable("screen.ak_trade_expansion.sell_all.title"), x + 4, y + 4, COLOR_GOLD);
		int listY = y + 16;
		if (sellAllLines.isEmpty()) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.sell_all.none"), x + 4, listY + 4, COLOR_GRAY);
		}
		SellAllLine hovered = null;
		for (int row = 0; row < sellAllRows && sellAllScroll + row < sellAllLines.size(); row++) {
			SellAllLine line = sellAllLines.get(sellAllScroll + row);
			int ry = listY + row * ROW_H;
			boolean over = mouseX >= x && mouseX < x + sellAllW && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) {
				g.fill(x + 1, ry, x + sellAllW - 1, ry + ROW_H, 0xFF505050);
				hovered = line;
			}
			g.item(line.stack(), x + 3, ry + 1);
			int color = line.excluded() ? COLOR_GRAY : COLOR_WHITE;
			int items = line.units() * line.view().unit();
			String count = line.units() < line.heldUnits()
					? Component.translatable("screen.ak_trade_expansion.sell_all.partial", items, line.heldUnits() * line.view().unit()).getString()
					: "×" + items;
			String right = line.excluded() ? Component.translatable("screen.ak_trade_expansion.sell_all.excluded").getString()
					: line.units() <= 0 ? Component.translatable("screen.ak_trade_expansion.not_buying").getString() : CoinItem.formatCopper(line.total());
			int rightWidth = font.width(right);
			g.text(font, right, x + sellAllW - 11 - rightWidth, ry + 5, line.excluded() ? COLOR_GRAY : line.units() <= 0 ? COLOR_RED : COLOR_GOLD);
			int countX = x + sellAllW - 19 - rightWidth - font.width(count);
			g.text(font, count, countX, ry + 5, color);
			fitText(g, line.stack().getHoverName().getString(), x + 22, ry + 5, countX - x - 26, color, true);
		}
		extractScrollbar(g, sellAllScrollbar(), sellAllScroll, dragging == Drag.SELL_ALL);
		int count = (int) sellAllLines.stream().filter(l -> !l.excluded() && l.units() > 0).count();
		g.text(font, Component.translatable("screen.ak_trade_expansion.sell_all.total", CoinItem.formatCopper(sellAllTotal()), count),
				x + 4, y + sellAllH - 14, COLOR_GOLD);
		g.text(font, Component.translatable("screen.ak_trade_expansion.sell_all.hint"), x + 4, y + sellAllH - 25, COLOR_GRAY);
		if (hovered != null) g.setTooltipForNextFrame(font, hovered.stack(), mouseX, mouseY);
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		visibleGoods = null;
		autoSelectFromSellSlot();
		staffTab.tick(tab == Tab.STAFF);
		companyTab.tick(tab == Tab.COMPANY);
		// The box's prices recover over time like the single-sale preview: the server prices the sale when it arrives,
		// so a box priced only when the snapshot came would be refused after a wait at a price on a rounding edge.
		if (sellAllOpen && !sellAllPending) rebuildSellAll();
		// Inventory, balance, recovery and the Shift key change over time.
		updateButtons();
	}

	/** A-4 操作2: an item put into the sell slot selects its good on the sell tab with the slot's quantity. */
	private void autoSelectFromSellSlot() {
		ItemStack inSlot = menu.sellSlotItem();
		if (ItemStack.matches(inSlot, lastSellSlot)) return;
		lastSellSlot = inSlot.copy();
		if (inSlot.isEmpty() || snapshot == null) return;
		for (GoodView view : snapshot.goods()) {
			if (view.sell() && sellMatch(view).accepts(inSlot)) {
				if (tab != Tab.SELL) setTab(Tab.SELL);
				selected = view.goods();
				quantity = Math.clamp(PriceModel.units(inSlot.getCount(), view.unit()), 1, TradeExpansionConfig.get().trade.maxPerTransaction);
				return;
			}
		}
	}

	// ---- input ----

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (help.isOpen()) {
			if (help.click(event.x(), event.y())) return true;
			return super.mouseClicked(event, doubleClick); // its button and the inventory still work
		}
		int listScroll = clickScrollbar(listScrollbar(), scroll, event.x(), event.y(), false);
		if (listScroll >= 0) {
			scroll = listScroll;
			return true;
		}
		int sellScroll = clickScrollbar(sellAllScrollbar(), sellAllScroll, event.x(), event.y(), true);
		if (sellScroll >= 0) {
			sellAllScroll = sellScroll;
			return true;
		}
		if (sellAllOpen) {
			int x = leftPos + SELL_ALL_X;
			int listY = topPos + SELL_ALL_Y + 16;
			if (event.x() >= x && event.x() < x + sellAllW && event.y() >= listY && event.y() < listY + sellAllRows * ROW_H) {
				int index = sellAllScroll + (int) ((event.y() - listY) / ROW_H);
				if (index < sellAllLines.size() && !sellAllPending) toggleSellAll(sellAllLines.get(index));
				return true;
			}
			return super.mouseClicked(event, doubleClick); // its buttons and the inventory still work
		}
		double mx = event.x() - leftPos;
		double my = event.y() - topPos;
		if (tab == Tab.BANK && bankTab.click(mx, my)) return true;
		if (tab == Tab.TOWN && townTab.click(mx, my)) return true;
		int headerRows = tab == Tab.BOARD ? boardTab.headerRows() : 0; // I (v2.31): the board's view buttons
		if (mx >= LIST_X && mx < LIST_X + listW - SCROLLBAR_W && my >= LIST_Y + headerRows * ROW_H && my < LIST_Y + rows * ROW_H
				&& (tradeTab() || tab == Tab.QUEST || tab == Tab.BOARD || tab == Tab.COMPANY || tab == Tab.STAFF && staffTab.scrollable())) {
			int index = scroll + (int) ((my - LIST_Y) / ROW_H);
			switch (tab) {
				case BUY, SELL -> {
					List<GoodView> goods = visibleGoods();
					if (index < goods.size()) {
						selected = goods.get(index).goods();
						quantity = 1;
					}
				}
				case QUEST -> questTab.clickRow(index);
				case STAFF -> staffTab.clickRow(index);
				case COMPANY -> companyTab.clickRow(index);
				case BOARD -> boardTab.clickRow(index - headerRows);
				default -> {
				}
			}
			updateButtons();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** Esc and the inventory key close the help first, not the screen. */
	@Override
	public boolean keyPressed(KeyEvent event) {
		if (help.isOpen() && (event.isEscape() || minecraft.options.keyInventory.matches(event))) {
			closeHelp();
			return true;
		}
		if (tab == Tab.COMPANY && companyTab.keyPressed(event)) return true; // AF: typing the company's name
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (help.isOpen()) {
			help.scroll(mouseX, mouseY, scrollY);
			return true;
		}
		if (sellAllOpen) {
			int maxScroll = Math.max(0, sellAllLines.size() - sellAllRows);
			sellAllScroll = Math.clamp(sellAllScroll - (int) Math.signum(scrollY), 0, maxScroll);
			return true;
		}
		if (tab == Tab.TOWN && mouseX - leftPos < panelX && mouseY - topPos < LIST_Y + rows * ROW_H && townTab.scroll(scrollY)) {
			return true;
		}
		int maxScroll = tab == Tab.STAFF && staffTab.summaryOverflows() ? staffTab.summaryTotal() - staffTab.summaryVisible() // v0.77: by line
				: Math.max(0, rowCount() - rows);
		if (maxScroll > 0 && mouseX - leftPos < panelX && mouseY - topPos < LIST_Y + rows * ROW_H) {
			scroll = Math.clamp(scroll - (int) Math.signum(scrollY), 0, maxScroll);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	// ---- rendering ----

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		super.extractBackground(g);
		int x = leftPos;
		int y = topPos;

		g.fill(x, y, x + imageWidth, y + imageHeight, COLOR_BG);
		g.outline(x, y, imageWidth, imageHeight, COLOR_DARK);
		for (Slot slot : menu.slots) {
			g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, COLOR_DARK);
			g.fill(x + slot.x, y + slot.y, x + slot.x + 17, y + slot.y + 17, COLOR_LIGHT);
			g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, COLOR_LIST_BG);
		}

		if (sellSlotNotBuying()) {
			// A-4: red frame around the sell slot when the market does not take its item right now.
			int sx = x + layout.sellSlotX();
			int sy = y + layout.sellSlotY();
			g.outline(sx - 2, sy - 2, 20, 20, COLOR_RED);
		}

		if (help.isOpen()) {
			help.extract(g, mouseX, mouseY); // over the list and the right panel; the tabs are not drawn under it
			return;
		}
		g.fill(x + LIST_X - 1, y + LIST_Y - 1, x + LIST_X + listW + 1, y + LIST_Y + rows * ROW_H + 1, COLOR_DARK);
		g.fill(x + LIST_X, y + LIST_Y, x + LIST_X + listW, y + LIST_Y + rows * ROW_H, COLOR_LIST_BG);

		int lx = x + LIST_X;
		int ly = y + LIST_Y;
		switch (tab) {
			case BANK -> bankTab.extract(g, lx, ly, x + panelX, y, mouseX, mouseY);
			case EXCHANGE -> extractExchange(g, lx, ly);
			case TOWN -> townTab.extract(g, lx, ly, x + panelX, y, mouseX, mouseY);
			case QUEST -> questTab.extract(g, lx, ly, x + panelX, y, mouseX, mouseY);
			case BOARD -> boardTab.extract(g, lx, ly, mouseX, mouseY);
			case STAFF -> staffTab.extract(g, lx, ly, listW, rows, scroll, x + panelX, y, mouseX, mouseY);
			case COMPANY -> companyTab.extract(g, lx, ly, listW, rows, scroll, x + panelX, y, mouseX, mouseY);
			default -> {
				if (snapshot == null) {
					g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), lx + 4, ly + 4, COLOR_WHITE);
					return;
				}
				List<GoodView> goods = visibleGoods();
				if (goods.isEmpty()) g.text(font, Component.translatable("screen.ak_trade_expansion.empty"), lx + 4, ly + 4, COLOR_WHITE);
				for (int row = 0; row < rows && scroll + row < goods.size(); row++) {
					extractRow(g, goods.get(scroll + row), lx, ly + row * ROW_H, mouseX, mouseY);
				}
				extractPanel(g, x + panelX, y);
			}
		}
		extractScrollbar(g, listScrollbar(), scroll, dragging == Drag.LIST);
		if (sellAllOpen) extractSellAll(g, mouseX, mouseY);
	}

	/** The item in the sell slot is a good of this market that it does not take right now (stock at Scap). */
	private boolean sellSlotNotBuying() {
		ItemStack inSlot = menu.sellSlotItem();
		if (inSlot.isEmpty() || snapshot == null) return false;
		for (GoodView view : snapshot.goods()) {
			if (view.sell() && sellMatch(view).accepts(inSlot)) {
				return PriceModel.sellCapacity(view.params(), currentState(view)) < 1;
			}
		}
		return false;
	}

	// ---- scrollbars (A-4, v0.33.1) ----

	/** Scrollable area: where its bar is (screen coordinates) and how far it can scroll. */
	private record Scrollbar(int x, int y, int h, int total, int visible) {
		int max() {
			return Math.max(0, total - visible);
		}

		int thumbH() {
			return Math.max(10, h * visible / Math.max(1, total));
		}

		int thumbY(int scroll) {
			return max() == 0 ? 0 : (h - thumbH()) * scroll / max();
		}

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + SCROLLBAR_W && my >= y && my < y + h;
		}

		/** Scroll position for the thumb's top at {@code thumbTop} (dragging). */
		int scrollAt(double thumbTop) {
			int range = h - thumbH();
			if (range <= 0 || max() == 0) return 0;
			return (int) Math.clamp(Math.round((thumbTop - y) / range * max()), 0, max());
		}
	}

	/** The goods / requests / board list, or {@code null} on tabs without a list. */
	private Scrollbar listScrollbar() {
		if (tab == Tab.STAFF && staffTab.summaryOverflows() && !sellAllOpen) { // v0.77: the hiring setup page, by line
			return new Scrollbar(leftPos + LIST_X + listW - SCROLLBAR_W, topPos + LIST_Y, rows * ROW_H, staffTab.summaryTotal(), staffTab.summaryVisible());
		}
		if (!(tradeTab() || tab == Tab.QUEST || tab == Tab.BOARD || tab == Tab.COMPANY || tab == Tab.STAFF && staffTab.scrollable()) || sellAllOpen) return null;
		return new Scrollbar(leftPos + LIST_X + listW - SCROLLBAR_W, topPos + LIST_Y, rows * ROW_H, rowCount(), rows);
	}

	private Scrollbar sellAllScrollbar() {
		if (!sellAllOpen) return null;
		return new Scrollbar(leftPos + SELL_ALL_X + sellAllW - SCROLLBAR_W - 1, topPos + SELL_ALL_Y + 16, sellAllRows * ROW_H,
				sellAllLines.size(), sellAllRows);
	}

	/** Track always; the thumb only when there is more than fits. */
	private void extractScrollbar(GuiGraphicsExtractor g, Scrollbar bar, int scrollPos, boolean active) {
		if (bar == null) return;
		g.fill(bar.x(), bar.y(), bar.x() + SCROLLBAR_W, bar.y() + bar.h(), COLOR_SCROLL_TRACK);
		if (bar.max() == 0) return;
		int top = bar.y() + bar.thumbY(scrollPos);
		int bottom = top + bar.thumbH();
		g.fill(bar.x(), top, bar.x() + SCROLLBAR_W, bottom, active ? COLOR_LIGHT : COLOR_SCROLL_THUMB);
		g.fill(bar.x() + 1, top + 1, bar.x() + SCROLLBAR_W - 1, bottom - 1, active ? 0xFFE0E0E0 : 0xFFA8A8A8);
	}

	/**
	 * Clicks on a scrollbar: on the thumb starts dragging, elsewhere on the track scrolls one page towards the click.
	 *
	 * @return the new scroll position, or -1 if the click was not on {@code bar}
	 */
	private int clickScrollbar(Scrollbar bar, int scrollPos, double mx, double my, boolean sellAll) {
		if (bar == null || !bar.contains(mx, my)) return -1;
		if (bar.max() == 0) return scrollPos;
		int top = bar.y() + bar.thumbY(scrollPos);
		if (my >= top && my < top + bar.thumbH()) {
			dragging = sellAll ? Drag.SELL_ALL : Drag.LIST;
			dragOffset = my - top;
			return scrollPos;
		}
		return Math.clamp(scrollPos + (my < top ? -bar.visible() : bar.visible()), 0, bar.max());
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (help.drag(event.y())) return true;
		if (dragging == Drag.LIST && listScrollbar() != null) {
			scroll = listScrollbar().scrollAt(event.y() - dragOffset);
			return true;
		}
		if (dragging == Drag.SELL_ALL && sellAllScrollbar() != null) {
			sellAllScroll = sellAllScrollbar().scrollAt(event.y() - dragOffset);
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (help.release()) return true;
		if (dragging != Drag.NONE) {
			dragging = Drag.NONE;
			return true;
		}
		return super.mouseReleased(event);
	}

	private void extractRow(GuiGraphicsExtractor g, GoodView view, int rx, int ry, int mouseX, int mouseY) {
		GoodParams params = view.params();
		GoodState state = currentState(view);
		boolean buy = tab == Tab.BUY;
		boolean available = buy ? PriceModel.canBuy(state) : PriceModel.sellCapacity(params, state) >= 1;
		boolean hovered = mouseX >= rx && mouseX < rx + listW && mouseY >= ry && mouseY < ry + ROW_H;

		if (view.goods().equals(selected)) g.fill(rx, ry, rx + listW, ry + ROW_H, 0xFF6F6F9F);
		else if (hovered) g.fill(rx, ry, rx + listW, ry + ROW_H, 0xFF9B9B9B);
		else if (!available) g.fill(rx, ry, rx + listW, ry + ROW_H, COLOR_UNAVAILABLE_ROW); // A-4: sold out / not buying at a glance

		ItemStack stack = view.displayStack();
		g.item(stack, rx + 2, ry + 1);
		int textY = ry + 5;
		// K: shortages in orange; D-5: today's specials in light blue with a star.
		int textColor = !available ? COLOR_GRAY : view.shortage() ? COLOR_ORANGE : view.special() ? COLOR_SPECIAL : COLOR_WHITE;
		String name = (view.special() ? "★" : "") + stack.getHoverName().getString();

		long unitPrice = buy ? PriceModel.buyPrice(params, state.pressure()) : PriceModel.sellPrice(params, state.pressure());
		String price = !available
				? Component.translatable(buy ? "screen.ak_trade_expansion.sold_out" : "screen.ak_trade_expansion.not_buying").getString()
				: CoinItem.formatCopper(unitPrice) + (view.unit() > 1 ? "/" + view.unit() : "");
		// Columns: name | price (right edge PRICE_RIGHT) | ▲▼ | stock (right edge STOCK_RIGHT) | meter
		g.text(font, price, rx + PRICE_RIGHT + wide - font.width(price), textY, available ? COLOR_GOLD : COLOR_RED);
		// The name uses the space up to the price and shrinks when it does not fit.
		fitText(g, name, rx + 20, textY, PRICE_RIGHT + wide - 20 - font.width(price) - 4, textColor, true);

		// Q17: change since the screen opened.
		Long base = (buy ? baselineBuy : baselineSell).get(view.goods());
		if (available && base != null && base != unitPrice) {
			// A little smaller, so it fits between the price and the stock without touching either.
			g.pose().pushMatrix();
			g.pose().translate(rx + PRICE_RIGHT + 2 + wide, textY + 1);
			g.pose().scale(0.8f, 0.8f);
			g.text(font, unitPrice > base ? "▲" : "▼", 0, 0, unitPrice > base ? COLOR_RED : COLOR_GREEN);
			g.pose().popMatrix();
		}

		String stock = (int) Math.floor(state.stock()) + "/" + (int) params.targetStock();
		// "128/128" is wider than the column: it shrinks instead of running into the price (checklist 3-6).
		int stockW = STOCK_RIGHT - STOCK_LEFT;
		fitText(g, stock, rx + STOCK_RIGHT + wide - Math.min(font.width(stock), stockW), textY, stockW, textColor, true);

		// Q17: market meter. Center = normal price; right = expensive (red), left = cheap (green); log scale, ends at ×3 / ÷3.
		double v = PriceModel.multiplier(params, state.pressure());
		int mx0 = rx + 170 + wide;
		int mw = 22;
		g.fill(mx0, ry + 7, mx0 + mw, ry + 11, COLOR_DARK);
		double pos = Math.clamp(Math.log(v) / Math.log(3.0), -1, 1);
		int center = mx0 + mw / 2;
		int end = center + (int) Math.round(pos * (mw / 2.0));
		g.fill(Math.min(center, end), ry + 7, Math.max(center, end) + 1, ry + 11, v > 1.005 ? COLOR_RED : v < 0.995 ? COLOR_GREEN : COLOR_WHITE);
		g.fill(center, ry + 6, center + 1, ry + 12, COLOR_LIGHT);

		if (hovered && mouseX < rx + 18) g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
		else if (hovered && !available) {
			List<Component> lines = wrap(unavailableReason(view, buy));
			rowTooltipLines = lines.size();
			g.setTooltipForNextFrame(font, lines, Optional.empty(), mouseX, tooltipY(mouseY));
		} else if (hovered) {
			List<Component> lines = wrap(rowTooltip(view));
			rowTooltipLines = lines.size();
			if (!lines.isEmpty()) g.setTooltipForNextFrame(font, lines, Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** Tooltip of a goods row: special (D-5), shortage (K), trends (P), rival guild (O-5), market event (V-5), rain (U), debug values (A-4). */
	private List<Component> rowTooltip(GoodView view) {
		List<Component> lines = new ArrayList<>();
		if (view.special()) lines.add(Component.translatable("screen.ak_trade_expansion.special.tooltip"));
		if (view.shortage()) {
			lines.add(Component.translatable("screen.ak_trade_expansion.shortage.tooltip", multiplier(view.shortageMultiplier())).withColor(COLOR_ORANGE));
			if (view.shortageLeft() > 0) { // K-2 (v0.78)
				lines.add(Component.translatable("screen.ak_trade_expansion.shortage.left", view.shortageLeft()).withStyle(net.minecraft.ChatFormatting.GRAY));
			}
			if (snapshot.outlook().school()) lines.add(outlookLine("shortage", snapshot.outlook().shortageDays())); // v0.79 school
		}
		for (MarketSnapshotS2C.TrendView t : view.trends()) lines.add(trendLine(t, true));
		if (!view.trends().isEmpty() && snapshot.outlook().school()) lines.add(outlookLine("trend", snapshot.outlook().trendDays()));
		view.rival().ifPresent(r -> lines.add(rivalLine(r.guild(), r.buying(), r.daysLeft())));
		view.event().ifPresent(e -> lines.add(Component.translatable("screen.ak_trade_expansion.event.tooltip", // V-5
				MarketEvents.name(e.event()), multiplier(e.multiplier()), daysLeftText(e.daysLeft()))
				.withColor(e.multiplier() > 1 ? COLOR_RED : COLOR_GREEN)));
		if (snapshot.frontier().equals(Frontier.CAMP)) { // AB-24 (v1.74): the camp of an expedition
			if (view.frontierMultiplier() != 1.0) lines.add(Component.translatable("screen.ak_trade_expansion.camp." + (view.buy() ? "supply" : "find"),
					multiplier(view.frontierMultiplier())).withColor(view.buy() ? COLOR_ORANGE : COLOR_GREEN));
		} else if (view.frontierMultiplier() > 1.0) { // AB-11 (v1.40): supplies at a frontier market
			lines.add(Component.translatable("screen.ak_trade_expansion.frontier.supply", multiplier(view.frontierMultiplier()),
					Frontier.structureName(snapshot.frontier())).withColor(COLOR_ORANGE));
		}
		if (view.haulMultiplier() > 1.0 && view.haulReason() > 0 && view.haulReason() < com.akf.tradeexpansion.market.HaulDemand.Reason.values().length) {
			// AB-16 (v1.47): what adventurers bring back fetches more here
			lines.add(Component.translatable("screen.ak_trade_expansion.haul.tooltip", multiplier(view.haulMultiplier()),
					com.akf.tradeexpansion.market.HaulDemand.Reason.values()[view.haulReason()].label()).withColor(COLOR_ORANGE));
		}
		if (view.workMultiplier() > 1.0 || view.workPriceMultiplier() < 1.0) { // AC-1 / AC-2 (v1.48): the village's villagers make this
			lines.add((view.workPriceMultiplier() < 1.0
					? Component.translatable("screen.ak_trade_expansion.village_work.tooltip_price", multiplier(view.workMultiplier()), multiplier(view.workPriceMultiplier()))
					: Component.translatable("screen.ak_trade_expansion.village_work.tooltip", multiplier(view.workMultiplier()))).withColor(COLOR_GREEN));
		}
		if (view.shoppingPerDay() > 0) { // AC-3 (v1.50): the villagers buy this every day
			lines.add(Component.translatable("screen.ak_trade_expansion.village_shopping.tooltip",
					String.format(java.util.Locale.ROOT, "%.1f", view.shoppingPerDay()), multiplier(view.shoppingPriceMultiplier())).withColor(COLOR_ORANGE));
		}
		if (view.rainMultiplier() != 1.0) { // U (v0.82): a rainy spell
			lines.add(Component.translatable("screen.ak_trade_expansion.weather.rain.tooltip", multiplier(view.rainMultiplier())).withColor(COLOR_RAIN));
		}
		if (TradeExpansionConfig.get().client.showDebugTooltip) lines.addAll(debugLines(view));
		return lines;
	}

	/** The Nether and the End, where beds explode (settlers come without). */
	private static boolean noBedsHere() {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		return level != null && (level.dimension().equals(net.minecraft.world.level.Level.NETHER) || level.dimension().equals(net.minecraft.world.level.Level.END));
	}

	/** The title's tooltip: AD (v1.54) a settlement, AB-11 (v1.40) a frontier market, AC-2 (v1.48) the village's trait. */
	private List<Component> titleTooltip() {
		List<Component> lines = new ArrayList<>();
		snapshot.settlement().ifPresent(s -> { // AD (v1.54)
			lines.add(Component.translatable("screen.ak_trade_expansion.settlement.title").withColor(COLOR_ORANGE));
			if (s.minVillagers() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.settlement.villagers", s.villagers(), s.minVillagers()));
			if (s.minBeds() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.settlement.beds", s.beds(), s.minBeds()));
			lines.add(Component.translatable(noBedsHere() ? "screen.ak_trade_expansion.settlement.chance.no_beds" : "screen.ak_trade_expansion.settlement.chance", Math.round(s.chance() * 100)).withColor(COLOR_GRAY));
		});
		if (snapshot.frontier().equals(Frontier.CAMP)) { // AB-24 (v1.74)
			lines.add(Component.translatable("screen.ak_trade_expansion.camp.title").withColor(COLOR_ORANGE));
			lines.add(Component.translatable("screen.ak_trade_expansion.camp.desc"));
		} else if (!snapshot.frontier().isEmpty()) {
			lines.add(Component.translatable("screen.ak_trade_expansion.frontier.title", Frontier.structureName(snapshot.frontier())).withColor(COLOR_ORANGE));
			lines.add(Component.translatable("screen.ak_trade_expansion.frontier.desc"));
		}
		String trait = snapshot.villageTrait();
		if (!trait.isEmpty() && com.akf.tradeexpansion.core.VillageWorkMath.TRAITS.containsKey(trait)) {
			lines.add(Component.translatable("screen.ak_trade_expansion.village_trait.title",
					Component.translatable("screen.ak_trade_expansion.village_trait." + trait)).withColor(COLOR_GREEN));
			lines.add(Component.translatable("screen.ak_trade_expansion.village_trait." + trait + ".desc"));
		}
		snapshot.cart().ifPresent(cart -> lines.add(Component.translatable("screen.ak_trade_expansion.village_cart.tooltip", // AC-4 (v1.51)
				Component.translatable(cart.daysAgo() == 0 ? "screen.ak_trade_expansion.village_cart.today"
						: cart.daysAgo() == 1 ? "screen.ak_trade_expansion.village_cart.yesterday" : "screen.ak_trade_expansion.village_cart.days_ago", cart.daysAgo()),
				cart.partner(), cart.sent(), cart.received()).withColor(COLOR_GRAY)));
		return lines;
	}

	/** v0.79 school: "学舎の見立て：品不足はあと2日で入れ替わります". */
	private static Component outlookLine(String what, int days) {
		return Component.translatable("screen.ak_trade_expansion.outlook." + what, days).withColor(COLOR_GRAY);
	}

	/** "×1.22" */
	static String multiplier(double m) {
		return String.format(Locale.ROOT, "×%.2f", m);
	}

	/** P: "食料が人気（基準価格 ×1.22）" (thisMarket: "この村では今…"). */
	static Component trendLine(MarketSnapshotS2C.TrendView t, boolean thisMarket) {
		boolean popular = t.multiplier() >= 1;
		String key = "screen.ak_trade_expansion.trend." + (popular ? "popular" : "unpopular") + (thisMarket ? ".here" : "");
		return Component.translatable(key, GoodsGroups.name(t.group()), multiplier(t.multiplier()))
				.withColor(popular ? COLOR_RED : COLOR_GREEN);
	}

	/** O-5: "鉄槌商会が買い集め中：値上がりしています（あと2日）". */
	static Component rivalLine(Identifier guild, boolean buying, int daysLeft) {
		return Component.translatable(buying ? "screen.ak_trade_expansion.rival.buying" : "screen.ak_trade_expansion.rival.selling",
				RivalGuilds.name(guild), daysLeftText(daysLeft)).withColor(buying ? COLOR_RED : COLOR_GREEN);
	}

	static Component daysLeftText(int daysLeft) {
		return daysLeft <= 0 ? Component.translatable("screen.ak_trade_expansion.rival.today")
				: Component.translatable("screen.ak_trade_expansion.rival.days_left", daysLeft);
	}

	/**
	 * A-4 (client.showDebugTooltip): base price B, current multiplier V, stock and the recovery forecast, as the player
	 * sees them (shortage, special and reputation already in B).
	 */
	private List<Component> debugLines(GoodView view) {
		GoodParams p = view.params();
		GoodState state = currentState(view);
		double restock = TradeExpansionConfig.get().recovery.restockMultiplier;
		double v = PriceModel.multiplier(p, state.pressure());
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.debug.base", CoinItem.formatCopper(Math.round(p.basePrice()))).withStyle(net.minecraft.ChatFormatting.GRAY));
		lines.add(Component.translatable(v > 1.005 ? "screen.ak_trade_expansion.debug.multiplier.high" : v < 0.995 ? "screen.ak_trade_expansion.debug.multiplier.low"
				: "screen.ak_trade_expansion.debug.multiplier.normal", String.format("%.2f", v)).withStyle(net.minecraft.ChatFormatting.GRAY));
		lines.add(Component.translatable("screen.ak_trade_expansion.debug.prices", CoinItem.formatCopper(PriceModel.buyPrice(p, state.pressure())),
				CoinItem.formatCopper(PriceModel.sellPrice(p, state.pressure()))).withStyle(net.minecraft.ChatFormatting.GRAY));
		String maxStock = p.maxStock() >= 1e9 ? "∞" : String.valueOf((long) p.maxStock()); // E-5: unlimited emerald coins
		lines.add(Component.translatable("screen.ak_trade_expansion.debug.stock", (long) Math.floor(state.stock()), (long) p.targetStock(),
				maxStock).withStyle(net.minecraft.ChatFormatting.GRAY));
		// Recovery forecast (B-3): the price gap halves every H days; stock moves to T at r (below) or c (above) per day.
		if (Math.abs(v - 1) >= 0.005) {
			lines.add(Component.translatable("screen.ak_trade_expansion.debug.price_recovery", minutes(p.halfLifeDays())).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		double gap = p.targetStock() - state.stock();
		double rate = gap > 0 ? p.restockPerDay() * restock : p.consumePerDay() * restock;
		if (Math.abs(gap) >= 1 && rate > 0) {
			lines.add(Component.translatable(gap > 0 ? "screen.ak_trade_expansion.debug.restock" : "screen.ak_trade_expansion.debug.consume",
					minutes(Math.abs(gap) / rate)).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		return lines;
	}

	/** A-4: why a good cannot be bought / sold right now, and when that ends. */
	private List<Component> unavailableReason(GoodView view, boolean buy) {
		GoodState state = currentState(view);
		double restock = TradeExpansionConfig.get().recovery.restockMultiplier;
		double days = buy ? PriceModel.daysUntilRestock(view.params(), state, restock) : PriceModel.daysUntilBuying(view.params(), state, restock);
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable(buy ? "screen.ak_trade_expansion.sold_out.reason" : "screen.ak_trade_expansion.not_buying.reason"));
		if (Double.isFinite(days)) {
			lines.add(Component.translatable(buy ? "screen.ak_trade_expansion.restock_in" : "screen.ak_trade_expansion.buying_in", minutes(days)));
		} else if (buy) {
			lines.add(noRestockReason(view));
		}
		return lines;
	}

	/** A sold-out good that never restocks by itself (r = 0). */
	private static Component noRestockReason(GoodView view) {
		return Component.translatable("screen.ak_trade_expansion.no_restock");
	}

	static Component reputationName(int level) {
		return Component.translatable("screen.ak_trade_expansion.reputation.level." + Math.clamp(level, 0, 5));
	}

	/** M: what the reputation level gives and what the next level needs. */
	private List<Component> reputationTooltip() {
		MarketSnapshotS2C.ReputationView r = snapshot.reputation();
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.reputation.title", reputationName(r.level()), r.level()));
		lines.add(r.next() < 0
				? Component.translatable("screen.ak_trade_expansion.reputation.points_max", (long) Math.floor(r.points()))
				: Component.translatable("screen.ak_trade_expansion.reputation.points", (long) Math.floor(r.points()), r.next()));
		if (r.priceBonus() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.reputation.price", percent(r.priceBonus())));
		if (r.rewardBonus() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.reputation.reward", percent(r.rewardBonus())));
		lines.add(r.level() >= r.hardQuestLevel()
				? Component.translatable("screen.ak_trade_expansion.reputation.hard_quest.yes")
				: Component.translatable("screen.ak_trade_expansion.reputation.hard_quest.no", reputationName(r.hardQuestLevel())));
		lines.add(r.level() >= r.specialBonusLevel()
				? Component.translatable("screen.ak_trade_expansion.reputation.special.yes")
				: Component.translatable("screen.ak_trade_expansion.reputation.special.no", reputationName(r.specialBonusLevel())));
		lines.add(Component.translatable("screen.ak_trade_expansion.reputation.how").withStyle(net.minecraft.ChatFormatting.GRAY));
		return lines;
	}

	/**
	 * The mouse y a tooltip is placed from. A tooltip starts 12 pixels above the mouse, so near the top of the window
	 * (the title row of a small screen) its first line was cut off: it starts at the top edge at the highest.
	 */
	static int tooltipY(int mouseY) {
		return Math.max(mouseY, 16);
	}

	/** Tooltip lines of this screen, wrapped to fit it ({@link #wrapTooltip}). */
	List<Component> wrap(List<Component> lines) {
		return wrapTooltip(font, width, lines);
	}

	/**
	 * Wraps tooltip lines wider than the screen allows (at most 320 pixels): long explanations such as the reputation's
	 * or a rival campaign's otherwise ran off the right edge of a small screen. Styles (colors) are kept.
	 */
	static List<Component> wrapTooltip(Font font, int screenWidth, List<Component> lines) {
		int max = Math.max(120, Math.min(screenWidth - 24, 320));
		List<Component> out = new ArrayList<>();
		for (Component line : lines) {
			if (font.width(line) <= max) {
				out.add(line);
				continue;
			}
			for (FormattedText part : font.getSplitter().splitLines(line, max, Style.EMPTY)) {
				MutableComponent piece = Component.empty();
				part.visitUnbounded((style, text) -> {
					piece.append(Component.literal(text).withStyle(style));
					return Optional.empty();
				}, Style.EMPTY);
				out.add(piece);
			}
		}
		return out;
	}

	/** Smallest scale a name is shrunk to before it is cut with "…". */
	private static final float MIN_TEXT_SCALE = 0.6f;
	/** Goods rows: right edge of the price, left and right edge of the stock (after the ▲▼ mark), from the row's left. */
	private static final int PRICE_RIGHT = 124;
	private static final int STOCK_LEFT = PRICE_RIGHT + 10;
	private static final int STOCK_RIGHT = 168;

	/**
	 * Draws {@code text} within {@code maxWidth}: as is when it fits, otherwise shrunk (down to {@link #MIN_TEXT_SCALE},
	 * vertically centered on the normal line), and cut with "…" only when even that is too wide.
	 */
	private void fitText(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color, boolean shadow) {
		fitText(g, text, x, y, maxWidth, color, shadow, MIN_TEXT_SCALE);
	}

	private void fitText(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color, boolean shadow, float minScale) {
		int width = font.width(text);
		if (width <= maxWidth) {
			g.text(font, text, x, y, color, shadow);
			return;
		}
		float scale = Math.max(minScale, maxWidth / (float) width);
		String shown = text;
		if (width * scale > maxWidth) {
			int room = (int) (maxWidth / scale) - font.width("…");
			shown = font.plainSubstrByWidth(text, room) + "…";
		}
		g.pose().pushMatrix();
		g.pose().translate(x, y + font.lineHeight * (1 - scale) / 2);
		g.pose().scale(scale, scale);
		g.text(font, shown, 0, 0, color, shadow);
		g.pose().popMatrix();
	}

	/** 0.1 → "10", 0.093 → "9.3". */
	private static String percent(double rate) {
		double value = Math.round(rate * 1000) / 10.0;
		return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
	}

	/** In-game days as real minutes (1 day = 20 minutes), rounded up. */
	static int minutes(double days) {
		return (int) Math.ceil(days * 20);
	}

	private void extractPanel(GuiGraphicsExtractor g, int px, int y) {
		GoodView view = selectedView();
		if (view == null) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.select"), px, y + 38, PANEL_W, COLOR_TEXT, false);
			return;
		}
		GoodParams params = view.params();
		GoodState state = currentState(view);
		ItemStack stack = view.displayStack();
		g.item(stack, px, y + 36);
		// Long names wrap onto a second line (each line shrinks if it still does not fit).
		List<FormattedCharSequence> nameLines = font.split(stack.getHoverName(), PANEL_W - 18);
		if (nameLines.size() <= 1) {
			fitText(g, stack.getHoverName().getString(), px + 18, y + 40, PANEL_W - 18, COLOR_TEXT, false);
		} else {
			String full = stack.getHoverName().getString();
			String first = font.plainSubstrByWidth(full, PANEL_W - 18);
			g.text(font, first, px + 18, y + 35, COLOR_TEXT, false);
			fitText(g, full.substring(first.length()), px + 18, y + 45, PANEL_W - 18, COLOR_TEXT, false);
		}

		boolean all = shiftAll();
		int qty = all ? maxQuantity(true) : quantity;
		String qtyText = view.unit() > 1 ? qty + " (" + qty * view.unit() + ")" : String.valueOf(qty);
		g.text(font, qtyText, px + 39 - font.width(qtyText) / 2, y + 63, all ? 0xFF2050A0 : COLOR_TEXT, false);

		// Three lines between the quantity buttons (to y + 92) and the confirm button (from y + 122).
		int line1 = y + 95;
		int line2 = y + 104;
		int line3 = y + 113;
		fitText(g, Component.translatable("screen.ak_trade_expansion.total", CoinItem.formatCopper(previewTotal(view, Math.max(1, qty)))).getString(),
				px, line1, PANEL_W, COLOR_TEXT, false);
		if (tab == Tab.BUY) {
			// B-5: bulk discount reached by this quantity
			double rate = snapshot.bulkDiscount().rate(params, Math.max(1, qty), view.unit());
			if (rate > 0) {
				fitText(g, Component.translatable("screen.ak_trade_expansion.bulk_discount", percent(rate)).getString(), px, line3, PANEL_W, 0xFF207020, false);
			}
		}
		double restock = TradeExpansionConfig.get().recovery.restockMultiplier;
		if (tab == Tab.BUY && !PriceModel.canBuy(state)) {
			double days = PriceModel.daysUntilRestock(params, state, restock);
			Component text = Double.isFinite(days) ? Component.translatable("screen.ak_trade_expansion.restock_in", minutes(days)) : noRestockReason(view);
			fitText(g, text.getString(), px, line2, PANEL_W, COLOR_WARNING, false);
		} else if (tab == Tab.SELL && PriceModel.sellCapacity(params, state) < 1) {
			// A-4: the market is full; say so instead of "max: 0".
			double days = PriceModel.daysUntilBuying(params, state, restock);
			fitText(g, Component.translatable("screen.ak_trade_expansion.not_buying").getString(), px, line2, PANEL_W, COLOR_WARNING, false);
			if (Double.isFinite(days)) {
				fitText(g, Component.translatable("screen.ak_trade_expansion.buying_in", minutes(days)).getString(), px, line3, PANEL_W, COLOR_WARNING, false);
			}
		} else {
			fitText(g, Component.translatable("screen.ak_trade_expansion.max_quantity", maxQuantity(false)).getString(), px, line2, PANEL_W, COLOR_DARK, false);
		}
		if (TradeExpansionConfig.get().trade.allowShiftAll && tab == Tab.BUY) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.shift_all"), px, y + 141, COLOR_DARK, false);
		}
	}

	/** E-3: loose coins per tier and the exchange buttons. */
	private void extractExchange(GuiGraphicsExtractor g, int ex, int ey) {
		Player player = player();
		long[] counts = player == null ? new long[CoinType.values().length] : WalletService.coinCounts(player);
		CoinType[] coins = CoinType.values();
		for (int t = 1; t < coins.length; t++) {
			int ry = ey + 2 + (t - 1) * 26;
			g.item(new ItemStack(ModItems.coin(coins[t])), ex + 2, ry - 1);
			g.text(font, "×" + counts[t], ex + 20, ry + 3, COLOR_WHITE);
			g.item(new ItemStack(ModItems.coin(coins[t - 1])), ex + 56, ry - 1);
			g.text(font, "×" + counts[t - 1], ex + 74, ry + 3, COLOR_WHITE);
		}
		double fee = TradeExpansionConfig.get().currency.exchangeFee;
		g.text(font, Component.translatable("screen.ak_trade_expansion.exchange.help", Math.round(fee * 100)), ex + 4, ey + rows * ROW_H - 10, COLOR_GRAY);
		extractMint(g, leftPos + panelX, topPos);
	}

	/** N-4: the mint in the right panel of the exchange tab: per metal its block, how many are held and what 9 are worth. */
	private void extractMint(GuiGraphicsExtractor g, int px, int y) {
		updateMintButtons(); // the held blocks change while the screen is open
		if (snapshot == null || !snapshot.mint().built()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.mint.none"), px, y + MINT_Y, PANEL_W, COLOR_PANEL_NOTE, false);
			return;
		}
		g.text(font, Component.translatable("screen.ak_trade_expansion.mint.title"), px, y + MINT_Y, COLOR_TEXT, false);
		List<MarketSnapshotS2C.MintOption> options = snapshot.mint().options();
		for (int i = 0; i < options.size() && i < mintButtons.size(); i++) {
			MarketSnapshotS2C.MintOption option = options.get(i);
			int ry = y + MINT_Y + 14 + i * MINT_ROW_H;
			g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(option.block())), px, ry);
			fitText(g, "×" + mintHeld(option), px + 18, ry, PANEL_W - 18, COLOR_TEXT, false);
			Component value = option.enabled()
					? Component.translatable("screen.ak_trade_expansion.mint.value", DevelopmentMath.MINT_BATCH, CoinItem.formatCopper(option.value()))
					: Component.translatable("screen.ak_trade_expansion.mint.disabled");
			fitText(g, value.getString(), px + 18, ry + 9, PANEL_W - 18, option.enabled() ? COLOR_PANEL_NOTE : COLOR_PANEL_WARN, false);
		}
	}

	static String direction(int dx, int dz) {
		return Directions.of(dx, dz);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		// Title, then (M) the player's reputation right after it: "市場名（町）│ 評判：常連". The right end stays free for
		// buttons other mods add there; a long title shrinks so the reputation always shows.
		int room = titleRoom();
		String titleText = title.getString();
		// "市場名 │ 評判：常連 │ 流行" (M, P v0.46): the reputation and the trends follow the title, each with its details on
		// hover; a long title shrinks so both always show. client.trendPosition may move the trends to the right end of the
		// title row (as in 0.2.0) or to the right end of the status row below the list.
		String separator = " │ ";
		String repLabel = snapshot != null && snapshot.reputation().enabled()
				? Component.translatable("screen.ak_trade_expansion.reputation.label", reputationName(snapshot.reputation().level())).getString() : null;
		String trendText = snapshot != null && !snapshot.trends().isEmpty()
				? Component.translatable("screen.ak_trade_expansion.trend.label").getString() : null;
		TradeExpansionConfig.TrendPosition trendPosition = TradeExpansionConfig.get().client.trendPosition;
		String trendLabel = trendPosition == TradeExpansionConfig.TrendPosition.AFTER_REPUTATION ? trendText : null;
		int trendRightWidth = trendText != null && trendPosition == TradeExpansionConfig.TrendPosition.TITLE_RIGHT
				? font.width(separator + trendText) : 0;
		int suffixWidth = (repLabel == null ? 0 : font.width(separator + repLabel)) + (trendLabel == null ? 0 : font.width(separator + trendLabel))
				+ trendRightWidth;
		int titleWidth = Math.min(font.width(titleText), room - suffixWidth);
		fitText(g, titleText, 8, 6, titleWidth, COLOR_TEXT, false);
		int x = 8 + titleWidth;
		int mx = mouseX - leftPos;
		int my = mouseY - topPos;
		if (snapshot != null && (snapshot.settlement().isPresent() || !snapshot.frontier().isEmpty() || !snapshot.villageTrait().isEmpty() || snapshot.cart().isPresent()) && mx >= 8 && mx < x && my >= 4 && my < 16) { // AB-11 (v1.40), AC-2
			g.setTooltipForNextFrame(font, wrap(titleTooltip()), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		if (repLabel != null) {
			g.text(font, separator, x, 6, COLOR_GRAY, false);
			int rx = x + font.width(separator);
			g.text(font, repLabel, rx, 6, 0xFF6040A0, false);
			x = rx + font.width(repLabel);
			if (mx >= rx && mx < x && my >= 4 && my < 16) g.setTooltipForNextFrame(font, wrap(reputationTooltip()), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		if (trendLabel != null) {
			g.text(font, separator, x, 6, COLOR_GRAY, false);
			extractTrendLabel(g, trendLabel, x + font.width(separator), 6, mx, my, mouseX, mouseY);
		} else if (trendRightWidth > 0) {
			int tx = 8 + room - font.width(trendText);
			g.text(font, separator, tx - font.width(separator), 6, COLOR_GRAY, false);
			extractTrendLabel(g, trendText, tx, 6, mx, my, mouseX, mouseY);
		}
		Player player = player();
		if (player != null) extractBalance(g, player, mouseX - leftPos, mouseY - topPos, mouseX, mouseY);
		int statusY = LIST_Y + rows * ROW_H + 3;
		int statusRoom = imageWidth - 16;
		if (!sellAllOpen && !help.isOpen() && trendText != null && trendPosition == TradeExpansionConfig.TrendPosition.STATUS_ROW) {
			int tx = imageWidth - 8 - font.width(trendText);
			extractTrendLabel(g, trendText, tx, statusY, mx, my, mouseX, mouseY);
			statusRoom = tx - 8 - 6;
		}
		if (!sellAllOpen && !help.isOpen()) g.text(font, font.plainSubstrByWidth(status.getString(), statusRoom), 8, statusY,
				statusColor == COLOR_GREEN ? 0xFF207020 : statusColor == COLOR_RED ? 0xFFA02020 : COLOR_TEXT, false);
		g.text(font, Component.translatable("screen.ak_trade_expansion.sell_slot"), layout.sellSlotX() - 6, layout.sellSlotY() - 11, COLOR_TEXT, false);
	}

	/** The "流行" label at (x, y) in screen-local coordinates; hovering lists this village's trends (P). */
	private void extractTrendLabel(GuiGraphicsExtractor g, String label, int x, int y, int mx, int my, int mouseX, int mouseY) {
		g.text(font, label, x, y, 0xFFB05010, false);
		if (mx >= x && mx < x + font.width(label) && my >= y - 2 && my < y + 10) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.translatable("screen.ak_trade_expansion.trend.title"));
			for (MarketSnapshotS2C.TrendView t : snapshot.trends()) lines.add(trendLine(t, false));
			lines.add(Component.translatable("screen.ak_trade_expansion.trend.hint").withColor(COLOR_GRAY));
			if (snapshot.outlook().school()) lines.add(outlookLine("trend", snapshot.outlook().trendDays())); // v0.79 school
			g.setTooltipForNextFrame(font, wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/**
	 * Cash = coins + wallets (E-6); the bank balance is shown once known (E-7). Position: {@code client.balancePosition}
	 * (A-4). Hovering shows the breakdown (Q17).
	 */
	/** The one-line balance shown at the right end of the title row ({@code client.balancePosition = TOP_RIGHT}). */
	private Component topRightBalance(Player player) {
		long cash = WalletService.balance(player);
		return account == null
				? Component.translatable("screen.ak_trade_expansion.balance", CoinItem.formatCopper(cash))
				: Component.translatable("screen.ak_trade_expansion.balance_bank", CoinItem.formatCopper(cash), CoinItem.formatCopper(account.bankBalance()));
	}

	private void extractBalance(GuiGraphicsExtractor g, Player player, int mx, int my, int mouseX, int mouseY) {
		long cash = WalletService.balance(player);
		int x0;
		int y0;
		int x1;
		int y1;
		TradeExpansionConfig.BalancePosition position = TradeExpansionConfig.get().client.balancePosition;
		if (position == TradeExpansionConfig.BalancePosition.TOP_RIGHT) {
			Component balance = topRightBalance(player);
			x0 = imageWidth - 8 - font.width(balance);
			x1 = imageWidth - 8;
			y0 = 5;
			y1 = 15;
			g.text(font, balance, x0, 6, COLOR_TEXT, false);
		} else {
			// Two-line column: right of the player inventory (A, default) or below the sell slot (B).
			boolean right = position == TradeExpansionConfig.BalancePosition.INVENTORY_RIGHT;
			x0 = right ? layout.inventoryX() + 9 * 18 + 4 : 8;
			x1 = right ? imageWidth - 6 : layout.inventoryX() - 4;
			y0 = right ? layout.inventoryY() + 4 : layout.sellSlotY() + 22;
			int width = x1 - x0;
			int y = y0;
			g.text(font, Component.translatable("screen.ak_trade_expansion.cash_label"), x0, y, COLOR_DARK, false);
			g.text(font, fit(cash, width), x0, y + 10, COLOR_TEXT, false);
			y += 20;
			if (account != null) {
				g.text(font, Component.translatable("screen.ak_trade_expansion.bank_label"), x0, y, COLOR_DARK, false);
				g.text(font, fit(account.bankBalance(), width), x0, y + 10, COLOR_TEXT, false);
				y += 20;
			}
			y1 = y;
		}
		if (mx >= x0 && mx < x1 && my >= y0 && my < y1) {
			g.setTooltipForNextFrame(font, wrap(balanceBreakdown(player)), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** The amount as "12,345c", or shortened ("1.2Mc") when it does not fit {@code width}; the tooltip has the exact value. */
	private String fit(long copper, int width) {
		String full = CoinItem.formatCopper(copper);
		if (font.width(full) <= width) return full;
		String[] suffixes = {"k", "M", "G", "T"};
		double value = copper;
		int i = -1;
		while (Math.abs(value) >= 1000 && i < suffixes.length - 1) {
			value /= 1000;
			i++;
		}
		return (i < 0 ? String.valueOf(copper) : String.format(Locale.ROOT, value < 100 ? "%.1f%s" : "%.0f%s", value, suffixes[i])) + "c";
	}

	/** Q17: what the cash is made of. */
	private List<Component> balanceBreakdown(Player player) {
		List<Component> lines = new ArrayList<>();
		long[] counts = WalletService.coinCounts(player);
		CoinType[] types = CoinType.values();
		for (int t = types.length - 1; t >= 0; t--) {
			if (counts[t] > 0) lines.add(Component.translatable("item.ak_trade_expansion." + types[t].path()).append(" ×" + counts[t]));
		}
		List<ItemStack> wallets = WalletService.wallets(player);
		if (!wallets.isEmpty()) {
			long total = wallets.stream().mapToLong(WalletItem::balance).sum();
			lines.add(Component.translatable("screen.ak_trade_expansion.balance.wallet", CoinItem.formatCopper(total)));
		}
		if (account != null) lines.add(Component.translatable("screen.ak_trade_expansion.balance.bank", CoinItem.formatCopper(account.bankBalance())));
		if (lines.isEmpty()) lines.add(Component.translatable("screen.ak_trade_expansion.balance.none"));
		return lines;
	}

	/** Price graph of the hovered good (A-4, Q17), drawn above everything else. */
	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		rowTooltipLines = -1;
		super.extractRenderState(g);
		if (!tradeTab() || snapshot == null || sellAllOpen || help.isOpen()) return;
		int rx = leftPos + LIST_X;
		int ry = topPos + LIST_Y;
		if (mouseX < rx + 18 || mouseX >= rx + listW - SCROLLBAR_W || mouseY < ry || mouseY >= ry + rows * ROW_H) return;
		int index = scroll + (mouseY - ry) / ROW_H;
		List<GoodView> goods = visibleGoods();
		if (index >= goods.size()) return;
		// The lines of the tooltip the row really set this frame: an unavailable good shows why instead of rowTooltip, so
		// counting rowTooltip put the graph a line too high on the tooltip now and then.
		int lines = rowTooltipLines >= 0 ? rowTooltipLines : wrap(rowTooltip(goods.get(index))).size();
		if (lines == 0) {
			extractGraph(g, goods.get(index), mouseX + 10, mouseY + 6);
		} else if (mouseX - 10 - GRAPH_W >= 4) {
			// The tooltip is right of the cursor: the graph goes to the left.
			extractGraph(g, goods.get(index), mouseX - 10 - GRAPH_W, mouseY + 6);
		} else {
			// No room on the left (a small screen): below the tooltip, or above it when that does not fit (16-11).
			// Where vanilla puts it (DefaultTooltipPositioner): 12 above the mouse, moved up when it would run off the bottom.
			int tipH = lines * 10 + (lines > 1 ? 2 : 0);
			int tipY = tooltipY(mouseY) - 12;
			if (tipY + tipH + 3 > height) tipY = height - tipH - 3;
			int tipTop = tipY - 4;
			int tipBottom = tipY + tipH + 4;
			int gy = tipBottom + 2 + GRAPH_H + 4 <= height ? tipBottom + 2 : Math.max(4, tipTop - 2 - GRAPH_H);
			extractGraph(g, goods.get(index), mouseX + 12, gy);
		}
	}

	/** Lines of the goods row tooltip set in this frame, or -1 when none was set (reset at the start of each frame). */
	private int rowTooltipLines = -1;

	private static final int GRAPH_W = 120;
	private static final int GRAPH_H = 64;

	private void extractGraph(GuiGraphicsExtractor g, GoodView view, int gx, int gy) {
		boolean buy = tab == Tab.BUY;
		List<Double> xs = new ArrayList<>(view.history());
		xs.add(currentState(view).pressure());
		long[] prices = new long[xs.size()];
		long min = Long.MAX_VALUE;
		long max = Long.MIN_VALUE;
		for (int i = 0; i < prices.length; i++) {
			prices[i] = buy ? PriceModel.buyPrice(view.params(), xs.get(i)) : PriceModel.sellPrice(view.params(), xs.get(i));
			min = Math.min(min, prices[i]);
			max = Math.max(max, prices[i]);
		}
		int w = GRAPH_W;
		int h = GRAPH_H;
		gx = Math.max(4, Math.min(gx, width - w - 4));
		gy = Math.min(gy, height - h - 4);
		g.fill(gx, gy, gx + w, gy + h, 0xF0100010);
		g.outline(gx, gy, w, h, 0xFF5000FF);
		g.text(font, Component.translatable(buy ? "screen.ak_trade_expansion.graph.buy" : "screen.ak_trade_expansion.graph.sell"), gx + 4, gy + 3, COLOR_WHITE);
		double v = PriceModel.multiplier(view.params(), currentState(view).pressure());
		String pct = Math.round(v * 100) + "%";
		g.text(font, pct, gx + w - 4 - font.width(pct), gy + 3, v > 1.005 ? COLOR_RED : v < 0.995 ? COLOR_GREEN : COLOR_WHITE);

		int px0 = gx + 6;
		int py0 = gy + 16;
		int pw = w - 12;
		int ph = h - 30;
		g.fill(px0, py0 + ph, px0 + pw, py0 + ph + 1, COLOR_GRAY);
		long span = Math.max(1, max - min);
		int prevX = -1;
		int prevY = -1;
		for (int i = 0; i < prices.length; i++) {
			int px = prices.length == 1 ? px0 + pw : px0 + i * pw / (prices.length - 1);
			int py = py0 + ph - (int) Math.round((prices[i] - min) * (double) ph / span);
			if (prevX >= 0) line(g, prevX, prevY, px, py, COLOR_GOLD);
			g.fill(px - 1, py - 1, px + 1, py + 1, COLOR_WHITE);
			prevX = px;
			prevY = py;
		}
		g.text(font, CoinItem.formatCopper(min) + " - " + CoinItem.formatCopper(max), gx + 4, gy + h - 11, COLOR_GRAY);
		String days = Component.translatable("screen.ak_trade_expansion.graph.days", Math.max(0, prices.length - 1)).getString();
		g.text(font, days, gx + w - 4 - font.width(days), gy + h - 11, COLOR_GRAY);
	}

	/** Draws a 1px line with small rectangles (the GUI has no line primitive). */
	private static void line(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
		int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
		for (int s = 0; s <= steps; s++) {
			int x = x0 + (steps == 0 ? 0 : (x1 - x0) * s / steps);
			int y = y0 + (steps == 0 ? 0 : (y1 - y0) * s / steps);
			g.fill(x, y, x + 1, y + 1, color);
		}
	}
}
