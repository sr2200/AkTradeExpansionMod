package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.item.WalletItem;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.menu.MarketLayout;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BankRequestC2S;
import com.akf.tradeexpansion.network.BoardRequestC2S;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.ExchangeRequestC2S;
import com.akf.tradeexpansion.network.ExchangeResultS2C;
import com.akf.tradeexpansion.network.MintRequestC2S;
import com.akf.tradeexpansion.network.MintResultS2C;
import com.akf.tradeexpansion.core.DevelopmentMath;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.RequestView;
import com.akf.tradeexpansion.network.QuestAcceptC2S;
import com.akf.tradeexpansion.network.CargoDeliverC2S;
import com.akf.tradeexpansion.network.DevelopmentRequestC2S;
import com.akf.tradeexpansion.network.DevelopmentResultS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.TransportView;
import com.akf.tradeexpansion.quest.Cargo;
import com.akf.tradeexpansion.client.map.MapWaypoints;
import com.akf.tradeexpansion.network.SellAllC2S;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.network.QuestDeliverC2S;
import com.akf.tradeexpansion.network.QuestResultS2C;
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

/**
 * Trade screen (design A-4): buy / sell / bank / board / request / exchange tabs, goods list with price meter,
 * change since opening (▲▼) and price graph, quantity, preview and confirm, card / cash switch (E-8), sell slot.
 * All prices are computed with the same {@link PriceModel} the server uses.
 */
public class MarketScreen extends AbstractContainerScreen<MarketMenu> {
	private static final int LIST_X = 8;
	private static final int LIST_Y = 36;
	private static final int ROW_H = MarketLayout.ROW_H;
	private static final int PANEL_W = 78;
	/** N-4 mint panel (exchange tab): top of its title and the height of one metal (icon and text, then the buttons). */
	private static final int MINT_Y = 36;
	private static final int MINT_ROW_H = 38;
	private static final int MINT_MAX_BATCHES = 64;
	/** Notes and warnings on the light right panel. */
	private static final int COLOR_PANEL_NOTE = 0xFF606060;
	private static final int COLOR_PANEL_WARN = 0xFFA02020;
	private static final int TAB_W = 32;

	private static final int COLOR_BG = 0xFFC6C6C6;
	private static final int COLOR_DARK = 0xFF555555;
	private static final int COLOR_LIGHT = 0xFFFFFFFF;
	private static final int COLOR_LIST_BG = 0xFF8B8B8B;
	private static final int COLOR_TEXT = 0xFF404040;
	private static final int COLOR_WHITE = 0xFFFFFFFF;
	private static final int COLOR_GRAY = 0xFFA0A0A0;
	private static final int COLOR_RED = 0xFFFF5555;
	private static final int COLOR_GREEN = 0xFF55FF55;
	private static final int COLOR_GOLD = 0xFFFFD700;
	/** X: the prize lines of the lottery (lighter than COLOR_GRAY, which is hard to read on the list). */
	private static final int COLOR_LIGHT_GRAY = 0xFFDDDDDD;
	private static final int COLOR_ORANGE = 0xFFFFAA33;
	private static final int COLOR_RAIN = 0xFF66BBFF;
	private static final int COLOR_WARNING = 0xFFA02020;
	private static final int COLOR_UNAVAILABLE_ROW = 0xFF7E6A6A;
	private static final int COLOR_SPECIAL = 0xFF8FE3FF;
	/** Height of the header line above a market's goods on the board tab. */
	private static final int BOARD_HEADER_H = 10;
	/** Width kept free at the right end of the title row (other mods may put buttons there, A-4). */
	private static final int TITLE_RIGHT_RESERVE = 24;
	/** "Sell all" confirmation: over the list and the right panel (A-4, v0.32). */
	private static final int SCROLLBAR_W = 6;
	private static final int COLOR_SCROLL_TRACK = 0xFF2B2B2B;
	private static final int COLOR_SCROLL_THUMB = 0xFFC6C6C6;
	private static final int SELL_ALL_X = 8;
	private static final int SELL_ALL_Y = 18;


	private static final long[] BANK_AMOUNTS = {100, 1_000, 10_000, -1}; // -1 = everything
	/** N-6: coin donations of the development tab. */
	private static final long[] DONATIONS = {100, 1_000, 10_000};

	private enum Tab {
		BUY("buy"), SELL("sell"), BANK("bank"), BOARD("board"), QUEST("quest"), EXCHANGE("exchange"), TOWN("town"), STAFF("staff");

		final String key;

		Tab(String key) {
			this.key = key;
		}
	}

	private MarketSnapshotS2C snapshot;
	private Tab tab = Tab.BUY;
	private Identifier selected;
	private int quantity = 1;
	private int scroll;
	/** First facility row shown on the development tab (v0.51: more buildings than rows). */
	private int townScroll;
	private boolean pending;
	private Component status = Component.empty();
	private int statusColor = COLOR_TEXT;
	/** Unit prices when the screen received its first snapshot, for the ▲▼ marks (Q17). */
	private final Map<Identifier, Long> baselineBuy = new HashMap<>();
	private final Map<Identifier, Long> baselineSell = new HashMap<>();
	/** Latest bank balance / card validity from the server (E-7 / E-8); {@code null} until received. */
	private AccountS2C account;
	private boolean payByCard = true;
	/** X: the lottery from the server ({@code null} until received), and whether the bank tab shows it instead of the account. */
	private com.akf.tradeexpansion.network.LotteryS2C lottery;
	/** X / Y: what the bank tab shows: 0 the account, 1 the lottery, 2 the guild shares. */
	private int bankMode;
	/** Y: the guild shares from the server ({@code null} until received) and the guild chosen in the list. */
	private com.akf.tradeexpansion.network.StocksS2C stocks;
	private Identifier selectedGuild;
	/** Bulletin board (I): data and the market whose goods are shown ({@code -1} = market list). */
	private BoardS2C board;
	private long boardMarket = -1;
	/** Request tab (J): selected request id. */
	private int selectedRequest = -1;
	/** Sell slot (A-4 操作2): last item seen there, to auto-select its good once. */
	private ItemStack lastSellSlot = ItemStack.EMPTY;

	private final Map<Tab, Button> tabButtons = new HashMap<>();
	private Button paymentButton;
	private Button confirmButton;
	private Button deliverButton;
	private Button acceptButton;
	/** J-2 (v0.35): delivers the cargo crates for this market. */
	private Button cargoButton;
	/** I (v0.34): adds the market shown on the board to the map (JourneyMap) or writes its coordinates to the chat. */
	private Button mapButton;
	/** I (v0.40): adds the market of this screen itself to the map (the board's market list). */
	private Button mapHereButton;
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
	private Button boardBackButton;
	private final List<Button> tradeWidgets = new ArrayList<>();
	private final List<Button> bankWidgets = new ArrayList<>();
	/** X: the bank tab's "account" / "lottery" switch (right panel) and the lottery's buy buttons (ticket ×1, ×10, card ×1, ×10). */
	private Button bankAccountButton;
	private Button bankLotteryButton;
	private final List<Button> lotteryWidgets = new ArrayList<>();
	/** Y: the bank tab's "株" switch and the share buttons (buy 1, buy 10, sell 1, sell all). */
	private Button bankStocksButton;
	private final List<Button> stockWidgets = new ArrayList<>();
	private final List<Button> exchangeWidgets = new ArrayList<>();
	/** N-4 mint: per metal of the snapshot's MintView, "9 blocks" and "all" (exchange tab, right panel). */
	private final List<Button[]> mintButtons = new ArrayList<>();
	/** N (v0.36): development tab buttons (coin donations), shown while no facility is selected. */
	private final List<Button> townWidgets = new ArrayList<>();
	/** N-6 (v0.38): selected facility id on the development tab, or {@code null}. */
	private String selectedFacility;
	private Button buildButton;
	private Button donateItemsButton;
	private Button markerButton;
	/** N-11 (v0.86): the two directions to choose when a building is raised to level 2. */
	private Button branchAButton;
	private Button branchBButton;
	/** Q (v0.48): the staff tab (its own widgets and drawing). */
	private final StaffTab staffTab = new StaffTab(this);

	/**
	 * A-4 (v0.33): sizes from the layout the menu was made with (fits the window when the screen opened). v0.77: made
	 * smaller when the window no longer fits it ({@link #fitWindow}).
	 */
	private MarketLayout layout;
	private int listW;
	private int rows;
	private int panelX;
	/** Extra width of the list over the base 200: added to the name columns. */
	private int wide;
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
		var image = (com.akf.tradeexpansion.mixin.client.AbstractContainerScreenAccessor) this;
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
		bankWidgets.clear();
		lotteryWidgets.clear();
		stockWidgets.clear();
		exchangeWidgets.clear();
		mintButtons.clear();
		townWidgets.clear();

		Tab[] tabs = Tab.values();
		// The tabs fit above the list; each is as wide as its label needs (Q, v0.48: eight tabs).
		int[] widths = tabWidths(tabs);
		int tx = x + LIST_X;
		for (int i = 0; i < tabs.length; i++) {
			Tab t = tabs[i];
			tabButtons.put(t, addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.tab." + t.key), b -> setTab(t))
					.bounds(tx, y + 18, widths[i], 14).build()));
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

		// Bank tab (E-7)
		for (int i = 0; i < BANK_AMOUNTS.length; i++) {
			long amount = BANK_AMOUNTS[i];
			Component label = amount < 0 ? Component.translatable("screen.ak_trade_expansion.bank.all") : Component.literal(CoinItem.formatCopper(amount));
			bankWidgets.add(addRenderableWidget(Button.builder(label, b -> bank(BankRequestC2S.Action.DEPOSIT, amount))
					.bounds(x + LIST_X + 4 + i * 49, y + LIST_Y + 44, 47, 14).build()));
			bankWidgets.add(addRenderableWidget(Button.builder(label, b -> bank(BankRequestC2S.Action.WITHDRAW, amount))
					.bounds(x + LIST_X + 4 + i * 49, y + LIST_Y + 74, 47, 14).build()));
		}
		bankWidgets.add(addRenderableWidget(Button.builder(Component.empty(), b -> bank(BankRequestC2S.Action.ISSUE_CARD, 0))
				.bounds(x + LIST_X + 4, y + LIST_Y + 92, 192, 14).build()));
		// X: the lottery on the bank tab
		bankAccountButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.bank.mode.account"), b -> {
			bankMode = 0;
			updateButtons();
		}).bounds(x + panelX, y + LIST_Y, PANEL_W, 14).build());
		bankLotteryButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.bank.mode.lottery"), b -> {
			bankMode = 1;
			updateButtons();
		}).bounds(x + panelX, y + LIST_Y + 16, PANEL_W, 14).build());
		// Y: guild shares on the bank tab
		bankStocksButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.bank.mode.stocks"), b -> {
			bankMode = 2;
			updateButtons();
		}).bounds(x + panelX, y + LIST_Y + 32, PANEL_W, 14).build());
		int stockW = (listW - 8 - 6) / 4;
		String[] stockLabels = {"buy1", "buy10", "sell1", "sell_all"};
		for (int i = 0; i < 4; i++) {
			boolean buy = i < 2;
			int count = i == 0 || i == 2 ? 1 : i == 1 ? 10 : 0;
			stockWidgets.add(addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.stocks." + stockLabels[i]), b -> trade(buy, count))
					.bounds(x + LIST_X + 4 + i * (stockW + 2), y + LIST_Y + rows * ROW_H - 16, stockW, 14).build()));
		}
		for (int i = 0; i < 4; i++) {
			BankRequestC2S.Action action = i < 2 ? BankRequestC2S.Action.BUY_TICKET : BankRequestC2S.Action.BUY_SCRATCH;
			int count = i % 2 == 0 ? 1 : 10;
			lotteryWidgets.add(addRenderableWidget(Button.builder(Component.empty(), b -> bank(action, count))
					.bounds(x + LIST_X + 4 + (i % 2) * 98, y + LIST_Y + (i < 2 ? 33 : 71), 96, 14).build()));
		}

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

		// Development tab (N-6): coin donations and the stake in the right panel; a selected facility's buttons.
		for (int i = 0; i < DONATIONS.length; i++) {
			long amount = DONATIONS[i];
			townWidgets.add(addRenderableWidget(Button.builder(Component.literal(CoinItem.formatCopper(amount)), b -> donate(amount))
					.bounds(x + panelX, y + 50 + i * 16, PANEL_W, 14).build()));
		}
		markerButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.town.marker"),
				b -> townRequest(DevelopmentRequestC2S.Action.MARKER, "")).bounds(x + panelX, y + 104, PANEL_W, 14).build());
		buildButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.town.build"),
				b -> buildOrRaise()).bounds(x + panelX, y + 122, PANEL_W, 16).build());
		donateItemsButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.town.donate_items"),
				b -> townRequest(DevelopmentRequestC2S.Action.DONATE_ITEMS, selectedFacility)).bounds(x + panelX, y + 139, PANEL_W, 14).build());
		// N-11 (v0.86): raising a building to level 2 chooses one of two directions; to level 3 uses the build button
		int half = (PANEL_W - 2) / 2;
		branchAButton = addRenderableWidget(FittedButton.createWrapping(Component.empty(), b -> upgradeRequest(0), x + panelX, y + 122, half, 16));
		branchBButton = addRenderableWidget(FittedButton.createWrapping(Component.empty(), b -> upgradeRequest(1), x + panelX + PANEL_W - half, y + 122, half, 16));

		// Request tab (J) and board (I)
		deliverButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.quest.deliver"), b -> deliver())
				.bounds(x + panelX, y + 122, PANEL_W, 16).build());
		// A-4 (v0.32): sell everything the market takes from the main inventory (not the hotbar) and the sell slot.
		sellAllButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.sell_all"), b -> openSellAll())
				.bounds(x + panelX, y + 139, PANEL_W, 14).build());
		sellAllConfirmButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.sell_all.confirm"), b -> confirmSellAll())
				.bounds(x + SELL_ALL_X + sellAllW - 108, y + SELL_ALL_Y + sellAllH - 18, 52, 14).build());
		sellAllCancelButton = addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> closeSellAll())
				.bounds(x + SELL_ALL_X + sellAllW - 54, y + SELL_ALL_Y + sellAllH - 18, 50, 14).build());
		// M (v0.29): accepting a request gives more reputation when delivered, and costs some if it expires.
		acceptButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.quest.accept"), b -> accept())
				.bounds(x + panelX, y + 102, PANEL_W, 14).build());
		cargoButton = addRenderableWidget(Button.builder(Component.empty(), b -> deliverCargo())
				.bounds(x + panelX, y + 139, PANEL_W, 14).build());
		mapButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.board.map"), b -> addToMap())
				.bounds(x + panelX, y + BOARD_MAP_BUTTON_Y, PANEL_W, 14).build());
		mapHereButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.board.map.here"), b -> addHereToMap())
				.bounds(x + panelX, y + 139, PANEL_W, 14).build());
		staffTab.init(b -> addRenderableWidget(b), x, y, panelX);
		boardBackButton = addRenderableWidget(Button.builder(Component.translatable("screen.ak_trade_expansion.board.back"), b -> {
			boardMarket = -1;
			scroll = 0;
			updateButtons();
		}).bounds(x + panelX, y + 122, PANEL_W, 16).build());
		updateButtons();
	}

	/** Tab widths from their labels: shrunk evenly when they do not fit the list width, widened up to TAB_W when they do. */
	private int[] tabWidths(Tab[] tabs) {
		int room = listW + 1 - tabs.length; // 1px between the tabs
		int[] widths = new int[tabs.length];
		int total = 0;
		for (int i = 0; i < tabs.length; i++) {
			widths[i] = font.width(Component.translatable("screen.ak_trade_expansion.tab." + tabs[i].key)) + 8;
			total += widths[i];
		}
		if (total > room) {
			for (int i = 0; i < tabs.length; i++) widths[i] = Math.max(16, widths[i] * room / total);
		} else {
			int extra = (room - total) / tabs.length;
			for (int i = 0; i < tabs.length; i++) widths[i] = Math.max(widths[i], Math.min(TAB_W, widths[i] + extra));
		}
		return widths;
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

	void fit(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color, boolean shadow) {
		fitText(g, text, x, y, maxWidth, color, shadow);
	}

	/** Q: the staff tab's data. */
	public void onStaff(com.akf.tradeexpansion.network.StaffS2C data) {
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
	public void onStocks(com.akf.tradeexpansion.network.StocksS2C newStocks) {
		stocks = newStocks;
		updateButtons();
	}

	/** Y-1: buys or sells shares of the chosen guild ({@code count} 0 when selling = all). */
	private void trade(boolean buy, int count) {
		if (selectedGuild == null) return;
		ClientPlayNetworking.send(new com.akf.tradeexpansion.network.StockRequestC2S(menu.marketId(), selectedGuild, buy, count, useCard()));
	}

	/** Y: the chosen guild's row, or {@code null}. */
	private com.akf.tradeexpansion.network.StocksS2C.Row selectedStock() {
		if (stocks == null || selectedGuild == null) return null;
		for (var row : stocks.rows()) if (row.guild().equals(selectedGuild)) return row;
		return null;
	}

	/** X: the lottery shown on the bank tab. */
	public void onLottery(com.akf.tradeexpansion.network.LotteryS2C newLottery) {
		lottery = newLottery;
		updateButtons();
	}

	public void onBoard(BoardS2C newBoard) {
		if (newBoard.marketId() != menu.marketId()) return;
		board = newBoard;
		updateButtons();
	}

	public void onQuestResult(QuestResultS2C result) {
		pending = false;
		if (result.result() == TradeResult.SUCCESS) {
			String amount = CoinItem.formatCopper(result.amount());
			setStatus(switch (result.kind()) {
				case DELIVER -> Component.translatable("screen.ak_trade_expansion.quest.delivered", amount);
				case TAKE_CARGO -> Component.translatable("screen.ak_trade_expansion.quest.cargo.taken", amount);
				case DELIVER_CARGO -> Component.translatable("screen.ak_trade_expansion.quest.cargo.delivered", result.count(), amount);
			}, true);
			if (result.kind() == QuestResultS2C.Kind.DELIVER) selectedRequest = -1;
		} else {
			setStatus(Component.translatable(result.result().translationKey()), false);
		}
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
			}, true);
		} else {
			setStatus(Component.translatable(result.result().translationKey()), false);
		}
		updateButtons();
	}

	/** Development points as a whole number with digit grouping. */
	private static String points(double value) {
		return String.format(Locale.ROOT, "%,d", (long) Math.floor(value + 1e-9));
	}

	/** Q (v0.48.2): staff is on, or the player still has employees (server-side decision, MarketSnapshotS2C.staffTab). */
	private boolean staffAvailable() {
		return snapshot != null && snapshot.staffTab();
	}

	private boolean townAvailable() {
		return snapshot != null && snapshot.development().enabled();
	}

	private void townRequest(DevelopmentRequestC2S.Action action, String facility) {
		if (pending || facility == null) return;
		pending = true;
		ClientPlayNetworking.send(new DevelopmentRequestC2S(menu.marketId(), action, 0, facility, useCard()));
		updateButtons();
	}

	/**
	 * The build button: builds the selected facility, or raises it when it is a completed building above level 1 (the
	 * button then reads "Lv3 に上げる"; the server keeps the direction chosen at level 2).
	 */
	private void buildOrRaise() {
		MarketSnapshotS2C.FacilityView facility = selectedFacilityView();
		if (facility != null && raisable(facility)) {
			upgradeRequest(0);
		} else {
			townRequest(DevelopmentRequestC2S.Action.BUILD, selectedFacility);
		}
	}

	/** N-11 (v0.86): raise the selected building to the next level; {@code branch} chooses the direction at level 1. */
	private void upgradeRequest(int branch) {
		if (pending || selectedFacility == null) return;
		pending = true;
		ClientPlayNetworking.send(new DevelopmentRequestC2S(menu.marketId(), DevelopmentRequestC2S.Action.UPGRADE, branch, selectedFacility, useCard()));
		updateButtons();
	}

	/** N-13 (v1.13): the build button tells which look the held item gives, or how to give one (when a mod has looks). */
	private net.minecraft.client.gui.components.Tooltip lookTooltip() {
		if (minecraft == null || minecraft.player == null || !com.akf.tradeexpansion.development.FacilityLooks.any()) return null;
		net.minecraft.world.item.ItemStack held = minecraft.player.getMainHandItem();
		if (com.akf.tradeexpansion.development.FacilityLooks.accepts(held)) {
			return net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.town.build.look", held.getHoverName()));
		}
		return net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.town.build.look_hint")
				.withStyle(net.minecraft.ChatFormatting.GRAY));
	}

	/** N-11: the selected building can be raised now (the levels are on and it is completed, below the top, not being raised). */
	private boolean raisable(MarketSnapshotS2C.FacilityView f) {
		return f != null && snapshot != null && snapshot.development().levels().enabled() && f.upgradeable() && f.facilityKind() != null;
	}

	/** Why the selected facility cannot be built or raised now, or {@code null}. */
	private Component buildReason(MarketSnapshotS2C.DevelopmentView d, MarketSnapshotS2C.FacilityView facility) {
		return !d.canChoose() ? Component.translatable("screen.ak_trade_expansion.town.reason.reputation", reputationName(d.buildLevel()))
				: d.freeBuilds() <= 0 ? Component.translatable("screen.ak_trade_expansion.town.reason.limit")
				: !facility.materialsReady() ? missingReason(facility)
				: d.points() + 1e-9 < facility.cost() ? Component.translatable("screen.ak_trade_expansion.town.reason.points", points(facility.cost() - d.points()))
				: null;
	}

	/** N-11: the tooltip of a direction's button: what it does and how strong the effects get at level 2. */
	private List<Component> branchLines(MarketSnapshotS2C.FacilityView f, String branch, Component reason) {
		List<Component> lines = new ArrayList<>();
		String key = f.translationKey() + ".branch." + branch;
		lines.add(Component.translatable(key));
		lines.add(Component.translatable(key + ".desc").withStyle(net.minecraft.ChatFormatting.GRAY));
		lines.addAll(strengthLines(f, f.level() + 1, branch));
		if (reason != null) lines.add(reason.copy().withStyle(net.minecraft.ChatFormatting.RED));
		return lines;
	}

	/** N-11: how strong each effect of the building is at {@code level} in direction {@code branch} (100% = as at level 1). */
	private List<Component> strengthLines(MarketSnapshotS2C.FacilityView f, int level, String branch) {
		List<Component> lines = new ArrayList<>();
		com.akf.tradeexpansion.development.FacilityKind kind = f.facilityKind();
		if (kind == null || snapshot == null) return lines;
		MarketSnapshotS2C.DevelopmentView.Levels levels = snapshot.development().levels();
		for (int i = 0; i < kind.effects(); i++) {
			long percent = Math.round(levels.strength(kind, level, branch, i) * 100);
			lines.add(Component.translatable("screen.ak_trade_expansion.town.strength",
					Component.translatable(f.translationKey() + ".effect." + i), percent).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		com.akf.tradeexpansion.development.FacilityKind.Perk perk = kind.perk(branch);
		if (perk != com.akf.tradeexpansion.development.FacilityKind.Perk.NONE) {
			long percent = Math.round((levels.perk(kind, level, branch) - 1) * 100);
			lines.add(Component.translatable("screen.ak_trade_expansion.town.perk." + perk.name().toLowerCase(Locale.ROOT), percent)
					.withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		return lines;
	}

	/** Lines of a button's tooltip as one text (line breaks between them). */
	private static Component joinLines(List<Component> lines) {
		net.minecraft.network.chat.MutableComponent text = Component.empty();
		for (int i = 0; i < lines.size(); i++) {
			if (i > 0) text.append("\n");
			text.append(lines.get(i));
		}
		return text;
	}

	/** N-11: "Lv2", with the direction's name after level 1 ("Lv2 · Big rooms"). */
	private static Component levelName(MarketSnapshotS2C.FacilityView f) {
		if (f.branch().isEmpty()) return Component.translatable("screen.ak_trade_expansion.town.level_short", f.level());
		return Component.translatable("screen.ak_trade_expansion.town.level_branch", f.level(),
				Component.translatable(f.translationKey() + ".branch." + f.branch()));
	}

	private MarketSnapshotS2C.FacilityView selectedFacilityView() {
		if (snapshot == null || selectedFacility == null) return null;
		for (MarketSnapshotS2C.FacilityView f : snapshot.development().facilities()) {
			if (f.id().equals(selectedFacility)) return f;
		}
		return null;
	}

	/** Wanted materials of a facility the player carries (inventory and sell slot), up to what it still wants. */
	private int donatable(MarketSnapshotS2C.FacilityView f) {
		Player player = player();
		if (player == null) return 0;
		int total = 0;
		for (MarketSnapshotS2C.WantedView w : f.wanted()) {
			int held = 0;
			for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) held += wantedCount(w, player.getInventory().getItem(slot));
			held += wantedCount(w, menu.sellSlotItem());
			total += Math.min(held, Math.max(0, w.required() - w.donated()));
		}
		return total;
	}

	/** v0.42: materials still to donate before the facility can be built. */
	private static int missing(MarketSnapshotS2C.FacilityView f) {
		int total = 0;
		for (MarketSnapshotS2C.WantedView w : f.wanted()) total += Math.max(0, w.required() - w.donated());
		return total;
	}

	/** "N more materials needed", then one line per material still wanted ("Glass Pane: 64 more"). */
	private static Component missingReason(MarketSnapshotS2C.FacilityView f) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.town.reason.materials", missing(f)));
		for (MarketSnapshotS2C.WantedView w : f.wanted()) {
			int left = Math.max(0, w.required() - w.donated());
			if (left == 0) continue;
			Component name = new ItemStack(BuiltInRegistries.ITEM.getValue(w.item())).getHoverName();
			if (!w.tag().isEmpty()) name = Component.translatable("screen.ak_trade_expansion.town.wanted.tag", name);
			lines.add(Component.translatable("screen.ak_trade_expansion.town.reason.materials.item", name, left));
		}
		return joinLines(lines);
	}

	private static int wantedCount(MarketSnapshotS2C.WantedView w, ItemStack stack) {
		if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) return 0;
		boolean match = w.tag().isEmpty()
				? BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(w.item())
				: stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.parse(w.tag())));
		return match ? stack.getCount() : 0;
	}

	private void donate(long amount) {
		if (pending) return;
		pending = true;
		ClientPlayNetworking.send(new DevelopmentRequestC2S(menu.marketId(), DevelopmentRequestC2S.Action.DONATE_COINS, amount, "", useCard()));
		updateButtons();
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
	private boolean canAfford(long amount) {
		Player player = player();
		if (player == null) return false;
		if (!useCard()) return WalletService.balance(player) >= amount;
		double fee = snapshot != null && snapshot.development().bank() ? 0 : TradeExpansionConfig.get().bank.cardTransactionFee;
		return account.bankBalance() >= amount + (long) Math.ceil(amount * fee);
	}

	private void setTab(Tab newTab) {
		tab = newTab;
		scroll = 0;
		selected = null;
		selectedRequest = -1;
		selectedFacility = null;
		townScroll = 0;
		quantity = 1;
		if (newTab == Tab.BOARD) {
			boardMarket = -1;
			ClientPlayNetworking.send(new BoardRequestC2S(menu.marketId()));
		}
		if (newTab == Tab.STAFF) {
			staffOpened = true;
			staffTab.open();
		}
		updateButtons();
	}

	private void bank(BankRequestC2S.Action action, long amount) {
		Player player = player();
		if (player == null) return;
		long value = amount;
		if (amount < 0) value = action == BankRequestC2S.Action.DEPOSIT ? WalletService.balance(player) : account == null ? 0 : account.bankBalance();
		boolean lottery = action == BankRequestC2S.Action.BUY_TICKET || action == BankRequestC2S.Action.BUY_SCRATCH;
		ClientPlayNetworking.send(new BankRequestC2S(menu.marketId(), action, value, lottery && useCard())); // X: tickets by card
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

	private List<GoodView> visibleGoods() {
		List<GoodView> list = new ArrayList<>();
		if (snapshot == null) return list;
		for (GoodView view : snapshot.goods()) {
			if (tab == Tab.BUY ? view.buy() : view.sell()) list.add(view);
		}
		list.sort(BY_PRICE);
		return list;
	}

	private GoodView selectedView() {
		if (selected == null || !tradeTab()) return null;
		for (GoodView view : visibleGoods()) {
			if (view.goods().equals(selected)) return view;
		}
		return null;
	}

	private RequestView selectedRequestView() {
		if (snapshot == null) return null;
		for (RequestView r : snapshot.requests()) {
			if (r.request().id() == selectedRequest) return r;
		}
		return null;
	}

	private BoardS2C.Entry boardEntry() {
		if (board == null || boardMarket < 0) return null;
		return board.markets().stream().filter(e -> e.id() == boardMarket).findFirst().orElse(null);
	}

	/** Number of rows of the current list (for scrolling). */
	private int rowCount() {
		return switch (tab) {
			case BUY, SELL -> visibleGoods().size();
			case QUEST -> snapshot == null ? 0 : snapshot.requests().size();
			// A market's goods list has a header line, so one row fewer fits: count it as one more row.
			case BOARD -> board == null ? 0 : boardEntry() != null ? boardEntry().goods().size() + 1 : board.newsCount() + board.markets().size();
			case STAFF -> staffTab.rowCount();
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

	private Player player() {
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

	/** I (v0.34): the selected board market as a JourneyMap waypoint, or its coordinates in the chat. */
	private void addToMap() {
		BoardS2C.Entry entry = boardEntry();
		if (entry == null || minecraft == null || minecraft.level == null) return;
		boolean journeyMap = MapWaypoints.register(entry.id(), entry.title(), entry.center(), minecraft.level.dimension());
		setStatus(Component.translatable(journeyMap ? "screen.ak_trade_expansion.board.map.added" : "screen.ak_trade_expansion.board.map.chat",
				entry.title()), true);
	}

	/** I (v0.40): this market as a JourneyMap waypoint, or its coordinates in the chat. */
	private void addHereToMap() {
		if (snapshot == null || minecraft == null || minecraft.level == null) return;
		boolean journeyMap = MapWaypoints.register(menu.marketId(), title, snapshot.center(), minecraft.level.dimension());
		setStatus(Component.translatable(journeyMap ? "screen.ak_trade_expansion.board.map.added" : "screen.ak_trade_expansion.board.map.chat",
				title), true);
	}

	private void accept() {
		RequestView r = selectedRequestView();
		if (r == null || r.accepted() || pending) return;
		// J-2: taking a cargo crate is answered with a result; plain accepting is not.
		if (r.transport().isPresent()) pending = true;
		ClientPlayNetworking.send(new QuestAcceptC2S(menu.marketId(), r.request().id(), useCard()));
		updateButtons();
	}

	/** J-2: delivers every cargo crate for this market. */
	private void deliverCargo() {
		if (pending) return;
		pending = true;
		ClientPlayNetworking.send(new CargoDeliverC2S(menu.marketId(), useCard()));
		updateButtons();
	}

	private void deliver() {
		RequestView r = selectedRequestView();
		if (r == null || pending) return;
		pending = true;
		ClientPlayNetworking.send(new QuestDeliverC2S(menu.marketId(), r.request().id(), useCard()));
		updateButtons();
	}

	private void updateButtons() {
		if (confirmButton == null) return;
		// v0.83: opened on the staff tab, it waits for the first snapshot before deciding the tab is not there
		if (tab == Tab.BANK && !bankAvailable() || tab == Tab.TOWN && !townAvailable() || tab == Tab.STAFF && snapshot != null && !staffAvailable()) tab = Tab.BUY;
		if (tab == Tab.STAFF && !staffOpened) {
			staffOpened = true;
			staffTab.open(staffPreselect);
		}
		tabButtons.forEach((t, b) -> b.active = t != tab);
		tabButtons.get(Tab.BANK).setVisible(bankAvailable());
		tabButtons.get(Tab.TOWN).setVisible(townAvailable());
		tabButtons.get(Tab.STAFF).setVisible(staffAvailable());
		paymentButton.setVisible((tradeTab() || tab == Tab.QUEST || tab == Tab.TOWN || tab == Tab.STAFF || tab == Tab.BANK && bankMode != 0) // X / Y: lottery, shares
				&& account != null && account.validCard());
		paymentButton.setMessage(Component.translatable(payByCard ? "screen.ak_trade_expansion.pay.card" : "screen.ak_trade_expansion.pay.cash"));
		for (Button b : tradeWidgets) b.setVisible(tradeTab());
		boolean lotteryOn = lottery != null && lottery.enabled(); // X
		boolean stocksOn = stocks != null && stocks.shown(); // Y
		if (bankMode == 1 && !lotteryOn || bankMode == 2 && !stocksOn) bankMode = 0;
		for (Button b : bankWidgets) b.setVisible(tab == Tab.BANK && bankMode == 0);
		bankAccountButton.setVisible(tab == Tab.BANK && (lotteryOn || stocksOn));
		bankLotteryButton.setVisible(tab == Tab.BANK && lotteryOn);
		bankStocksButton.setVisible(tab == Tab.BANK && stocksOn);
		bankStocksButton.setY(topPos + LIST_Y + (lotteryOn ? 32 : 16));
		bankAccountButton.active = bankMode != 0;
		bankLotteryButton.active = bankMode != 1;
		bankStocksButton.active = bankMode != 2;
		updateStockButtons();
		for (int i = 0; i < lotteryWidgets.size(); i++) {
			Button b = lotteryWidgets.get(i);
			b.setVisible(tab == Tab.BANK && bankMode == 1);
			if (lottery == null) continue;
			int count = i % 2 == 0 ? 1 : 10;
			long price = (i < 2 ? lottery.ticketPrice() : lottery.scratchPrice()) * count;
			b.setMessage(Component.translatable("screen.ak_trade_expansion.lottery.buy", count, CoinItem.formatCopper(price)));
			b.active = !pending && canAfford(price);
			b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(i < 2
					? "screen.ak_trade_expansion.lottery.ticket.usage" : "screen.ak_trade_expansion.lottery.scratch.usage")));
		}
		for (Button b : exchangeWidgets) b.setVisible(tab == Tab.EXCHANGE);
		updateMintButtons();
		MarketSnapshotS2C.FacilityView facility = tab == Tab.TOWN ? selectedFacilityView() : null;
		for (Button b : townWidgets) {
			b.setVisible(tab == Tab.TOWN && facility == null);
			b.active = !pending;
		}
		markerButton.setVisible(tab == Tab.TOWN && facility == null);
		markerButton.active = !pending;
		boolean open = facility != null && (facility.state() == MarketSnapshotS2C.FacilityView.NONE || facility.state() == MarketSnapshotS2C.FacilityView.DESTROYED);
		boolean raise = raisable(facility); // N-11 (v0.86)
		boolean choose = raise && facility.level() == 1;
		buildButton.setVisible(open || raise && !choose);
		branchAButton.setVisible(choose);
		branchBButton.setVisible(choose);
		donateItemsButton.setVisible((open || raise) && !facility.wanted().isEmpty());
		buildButton.setMessage(raise ? Component.translatable("screen.ak_trade_expansion.town.upgrade", facility.level() + 1)
				: Component.translatable("screen.ak_trade_expansion.town.build"));
		if (open || raise) {
			MarketSnapshotS2C.DevelopmentView d = snapshot.development();
			Component reason = buildReason(d, facility);
			buildButton.active = !pending && reason == null;
			buildButton.setTooltip(reason == null ? null : net.minecraft.client.gui.components.Tooltip.create(reason));
			if (open && reason == null) buildButton.setTooltip(lookTooltip()); // N-13 (v1.13): a blueprint in hand
			if (raise && !choose) {
				List<Component> lines = new ArrayList<>(strengthLines(facility, facility.level() + 1, facility.branch()));
				if (facility.level() + 1 == com.akf.tradeexpansion.core.FacilityLevelMath.MAX_LEVEL && facility.tallLook()) {
					lines.add(Component.translatable("screen.ak_trade_expansion.town.upgrade.tall").withStyle(net.minecraft.ChatFormatting.GRAY));
				}
				if (reason != null) lines.add(reason.copy().withStyle(net.minecraft.ChatFormatting.RED));
				buildButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(joinLines(lines)));
			}
			for (int b = 0; b < 2 && choose; b++) {
				String branch = b == 0 ? "a" : "b";
				Button button = b == 0 ? branchAButton : branchBButton;
				button.setMessage(Component.translatable(facility.translationKey() + ".branch." + branch));
				button.active = !pending && reason == null;
				button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(joinLines(branchLines(facility, branch, reason))));
			}
			int donatable = donatable(facility);
			donateItemsButton.active = !pending && donatable > 0;
			donateItemsButton.setMessage(Component.translatable("screen.ak_trade_expansion.town.donate_items", donatable));
		}
		bankWidgets.getLast().setMessage(Component.translatable("screen.ak_trade_expansion.bank.issue_card",
				CoinItem.formatCopper(TradeExpansionConfig.get().bank.cardFee)));
		confirmButton.setMessage(Component.translatable(tab == Tab.BUY ? "screen.ak_trade_expansion.confirm.buy" : "screen.ak_trade_expansion.confirm.sell"));
		confirmButton.active = !pending && selectedView() != null && (shiftAll() ? maxQuantity(true) > 0 : quantity <= maxQuantity(false));

		RequestView r = selectedRequestView();
		Player player = player();
		boolean transport = r != null && r.transport().isPresent();
		deliverButton.setVisible(tab == Tab.QUEST && !transport);
		deliverButton.active = !pending && r != null && player != null && !r.locked()
				&& InventoryUtil.count(player, requestMatch(r), menu.sellSlot()) >= r.request().quantity();
		// J-2: on a transport request the button takes the cargo crate (unless another player already took it).
		acceptButton.setVisible(tab == Tab.QUEST && r != null && !r.locked()
				&& (transport ? !r.request().taken() || r.accepted() : snapshot != null && snapshot.reputation().enabled()));
		acceptButton.active = r != null && !r.accepted() && !pending;
		acceptButton.setMessage(Component.translatable(transport
				? (r.accepted() ? "screen.ak_trade_expansion.quest.cargo.took" : "screen.ak_trade_expansion.quest.cargo.take")
				: (r != null && r.accepted() ? "screen.ak_trade_expansion.quest.accepted" : "screen.ak_trade_expansion.quest.accept")));
		int crates = player == null ? 0 : Cargo.slotsFor(player, menu.marketId()).size();
		cargoButton.setVisible(tab == Tab.QUEST && crates > 0);
		cargoButton.active = !pending;
		cargoButton.setMessage(Component.translatable("screen.ak_trade_expansion.quest.cargo.deliver", crates));
		boardBackButton.setVisible(tab == Tab.BOARD && boardMarket >= 0);
		mapButton.setVisible(tab == Tab.BOARD && boardMarket >= 0);
		mapButton.setMessage(Component.translatable(MapWaypoints.journeyMapReady() ? "screen.ak_trade_expansion.board.map.journeymap" : "screen.ak_trade_expansion.board.map"));
		mapHereButton.setVisible(tab == Tab.BOARD && boardMarket < 0 && snapshot != null);
		mapHereButton.setMessage(Component.translatable(MapWaypoints.journeyMapReady() ? "screen.ak_trade_expansion.board.map.here.journeymap" : "screen.ak_trade_expansion.board.map.here"));
		sellAllButton.setVisible(tab == Tab.SELL && !sellAllOpen);
		sellAllButton.active = !pending && snapshot != null;
		if (sellAllOpen) {
			// The confirmation covers the list and the right panel: only its own buttons work.
			for (Button b : tradeWidgets) b.setVisible(false);
			tabButtons.values().forEach(b -> b.setVisible(false));
			paymentButton.setVisible(false);
			mapHereButton.setVisible(false);
			buildButton.setVisible(false);
			branchAButton.setVisible(false);
			branchBButton.setVisible(false);
			donateItemsButton.setVisible(false);
			markerButton.setVisible(false);
		} else {
			tabButtons.values().forEach(b -> b.setVisible(true));
			tabButtons.get(Tab.BANK).setVisible(bankAvailable());
			tabButtons.get(Tab.TOWN).setVisible(townAvailable());
		tabButtons.get(Tab.STAFF).setVisible(staffAvailable());
		}
		staffTab.updateButtons(tab == Tab.STAFF && !sellAllOpen);
		sellAllConfirmButton.setVisible(sellAllOpen);
		sellAllCancelButton.setVisible(sellAllOpen);
		sellAllConfirmButton.active = sellAllOpen && !sellAllPending && sellAllTotal() > 0;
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
		TradeExpansionConfig live = ConfigManager.copy(TradeExpansionConfig.get());
		List<String> exclude = live.client.sellAllExclude;
		List<String> include = live.client.sellAllInclude;
		exclude.remove(line.itemId());
		include.remove(line.itemId());
		boolean byDefault = line.stack().isDamageableItem();
		if (line.excluded()) {
			if (byDefault) include.add(line.itemId());
		} else {
			exclude.add(line.itemId());
		}
		TradeExpansionConfig.set(live);
		TradeExpansionConfig file = ConfigManager.read(ConfigManager.path());
		file.client = live.client;
		ConfigManager.write(ConfigManager.path(), file);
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
		autoSelectFromSellSlot();
		staffTab.tick(tab == Tab.STAFF);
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
		if (tab == Tab.BANK && bankMode == 2 && stocks != null && mx >= LIST_X && mx < LIST_X + listW) { // Y: choose a guild
			int index = stockRowAt(my);
			if (index >= 0) {
				Identifier guild = stocks.rows().get(index).guild();
				selectedGuild = guild.equals(selectedGuild) ? null : guild;
				updateButtons();
				return true;
			}
		}
		if (tab == Tab.TOWN && snapshot != null && mx >= LIST_X && mx < LIST_X + listW && my >= LIST_Y + TOWN_HEADER_H) {
			List<MarketSnapshotS2C.FacilityView> facilities = snapshot.development().facilities();
			int row = (int) ((my - LIST_Y - TOWN_HEADER_H) / townRowH(facilities.size()));
			int index = row + townScroll;
			if (row < townVisible(facilities.size()) && index < facilities.size()) {
				String id = facilities.get(index).id();
				selectedFacility = id.equals(selectedFacility) ? null : id; // a second click goes back to the donations
				updateButtons();
				return true;
			}
		}
		if (mx >= LIST_X && mx < LIST_X + listW - SCROLLBAR_W && my >= LIST_Y && my < LIST_Y + rows * ROW_H
				&& (tradeTab() || tab == Tab.QUEST || tab == Tab.BOARD || tab == Tab.STAFF && staffTab.scrollable())) {
			int index = scroll + (int) ((my - LIST_Y) / ROW_H);
			switch (tab) {
				case BUY, SELL -> {
					List<GoodView> goods = visibleGoods();
					if (index < goods.size()) {
						selected = goods.get(index).goods();
						quantity = 1;
					}
				}
				case QUEST -> {
					if (snapshot != null && index < snapshot.requests().size()) selectedRequest = snapshot.requests().get(index).request().id();
				}
				case STAFF -> staffTab.clickRow(index);
				case BOARD -> {
					if (board != null && boardMarket < 0) {
						// O-5 / V-5: news rows come first; a news row opens its center market when it is listed.
						long id = -1;
						if (index < board.newsCount()) id = board.newsMarket(index);
						else if (index - board.newsCount() < board.markets().size()) id = board.markets().get(index - board.newsCount()).id();
						long chosen = id;
						if (id >= 0 && board.markets().stream().anyMatch(e -> e.id() == chosen)) {
							boardMarket = id;
							scroll = 0;
						}
					}
				}
				default -> {
				}
			}
			updateButtons();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (sellAllOpen) {
			int maxScroll = Math.max(0, sellAllLines.size() - sellAllRows);
			sellAllScroll = Math.clamp(sellAllScroll - (int) Math.signum(scrollY), 0, maxScroll);
			return true;
		}
		if (tab == Tab.TOWN && snapshot != null && mouseX - leftPos < panelX && mouseY - topPos < LIST_Y + rows * ROW_H) {
			int count = snapshot.development().facilities().size();
			int maxTown = Math.max(0, count - townVisible(count));
			if (maxTown > 0) {
				townScroll = Math.clamp(townScroll - (int) Math.signum(scrollY), 0, maxTown);
				return true;
			}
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

		g.fill(x + LIST_X - 1, y + LIST_Y - 1, x + LIST_X + listW + 1, y + LIST_Y + rows * ROW_H + 1, COLOR_DARK);
		g.fill(x + LIST_X, y + LIST_Y, x + LIST_X + listW, y + LIST_Y + rows * ROW_H, COLOR_LIST_BG);

		int lx = x + LIST_X;
		int ly = y + LIST_Y;
		switch (tab) {
			case BANK -> {
				if (bankMode == 1 && lottery != null) extractLottery(g, lx, ly);
				else if (bankMode == 2 && stocks != null) {
					extractStocks(g, lx, ly, mouseX, mouseY);
					extractStockPanel(g, x + panelX, y);
				} else extractBank(g, lx, ly);
			}
			case EXCHANGE -> extractExchange(g, lx, ly);
			case TOWN -> extractTown(g, lx, ly, x + panelX, y, mouseX, mouseY);
			case QUEST -> {
				extractRequests(g, lx, ly, mouseX, mouseY);
				extractRequestPanel(g, x + panelX, y);
			}
			case BOARD -> extractBoard(g, lx, ly, mouseX, mouseY);
			case STAFF -> staffTab.extract(g, lx, ly, listW, rows, scroll, x + panelX, y, mouseX, mouseY);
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
		if (!(tradeTab() || tab == Tab.QUEST || tab == Tab.BOARD || tab == Tab.STAFF && staffTab.scrollable()) || sellAllOpen) return null;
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
		else if (hovered && !available) g.setTooltipForNextFrame(font, wrap(unavailableReason(view, buy)), Optional.empty(), mouseX, tooltipY(mouseY));
		else if (hovered) {
			List<Component> lines = rowTooltip(view);
			if (!lines.isEmpty()) g.setTooltipForNextFrame(font, wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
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
				com.akf.tradeexpansion.data.MarketEvents.name(e.event()), multiplier(e.multiplier()), daysLeftText(e.daysLeft()))
				.withColor(e.multiplier() > 1 ? COLOR_RED : COLOR_GREEN)));
		if (view.rainMultiplier() != 1.0) { // U (v0.82): a rainy spell
			lines.add(Component.translatable("screen.ak_trade_expansion.weather.rain.tooltip", multiplier(view.rainMultiplier())).withColor(COLOR_RAIN));
		}
		if (TradeExpansionConfig.get().client.showDebugTooltip) lines.addAll(debugLines(view));
		return lines;
	}

	/** v0.79 school: "学舎の見立て：品不足はあと2日で入れ替わります". */
	private static Component outlookLine(String what, int days) {
		return Component.translatable("screen.ak_trade_expansion.outlook." + what, days).withColor(COLOR_GRAY);
	}

	/** "×1.22" */
	private static String multiplier(double m) {
		return String.format(Locale.ROOT, "×%.2f", m);
	}

	/** P: "食料が人気（基準価格 ×1.22）" (thisMarket: "この村では今…"). */
	private static Component trendLine(MarketSnapshotS2C.TrendView t, boolean thisMarket) {
		boolean popular = t.multiplier() >= 1;
		String key = "screen.ak_trade_expansion.trend." + (popular ? "popular" : "unpopular") + (thisMarket ? ".here" : "");
		return Component.translatable(key, com.akf.tradeexpansion.data.GoodsGroups.name(t.group()), multiplier(t.multiplier()))
				.withColor(popular ? COLOR_RED : COLOR_GREEN);
	}

	/** O-5: "鉄槌商会が買い集め中：値上がりしています（あと2日）". */
	private static Component rivalLine(Identifier guild, boolean buying, int daysLeft) {
		return Component.translatable(buying ? "screen.ak_trade_expansion.rival.buying" : "screen.ak_trade_expansion.rival.selling",
				com.akf.tradeexpansion.data.RivalGuilds.name(guild), daysLeftText(daysLeft)).withColor(buying ? COLOR_RED : COLOR_GREEN);
	}

	private static Component daysLeftText(int daysLeft) {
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

	private static Component reputationName(int level) {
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
	private static int tooltipY(int mouseY) {
		return Math.max(mouseY, 16);
	}

	/** Tooltip lines of this screen, wrapped to fit it ({@link #wrapTooltip}). */
	private List<Component> wrap(List<Component> lines) {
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
		int width = font.width(text);
		if (width <= maxWidth) {
			g.text(font, text, x, y, color, shadow);
			return;
		}
		float scale = Math.max(MIN_TEXT_SCALE, maxWidth / (float) width);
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
	private static int minutes(double days) {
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

	/** E-7: balances, deposit / withdraw buttons, card issue. */
	private void extractBank(GuiGraphicsExtractor g, int bx, int by) {
		Player player = player();
		long bank = account == null ? 0 : account.bankBalance();
		g.text(font, Component.translatable("screen.ak_trade_expansion.bank.balance", CoinItem.formatCopper(bank)), bx + 4, by + 4, COLOR_GOLD);
		if (player != null) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.bank.cash", CoinItem.formatCopper(WalletService.balance(player))), bx + 4, by + 16, COLOR_WHITE);
		}
		TradeExpansionConfig.Bank bankConfig = TradeExpansionConfig.get().bank;
		if (bankConfig.interestRatePerDay > 0) {
			// E-7: interest rate (and the balance it is paid on)
			String rate = String.valueOf(Math.round(bankConfig.interestRatePerDay * 100_000) / 1000.0).replaceAll("\\.?0+$", "");
			long cap = account == null ? bankConfig.interestMaxBalance : account.interestCap(); // N-4: higher with a bank building
			Component text = cap > 0
					? (account != null && !account.bankName().isEmpty()
							? Component.translatable("screen.ak_trade_expansion.bank.interest.registered", rate, CoinItem.formatCopper(cap), account.bankName())
							: Component.translatable("screen.ak_trade_expansion.bank.interest", rate, CoinItem.formatCopper(cap)))
					: Component.translatable("screen.ak_trade_expansion.bank.interest.no_cap", rate);
			fitText(g, text.getString(), bx + 4, by + 25, listW - 8, COLOR_GRAY, true);
		}
		g.text(font, Component.translatable("screen.ak_trade_expansion.bank.deposit"), bx + 4, by + 34, COLOR_WHITE);
		g.text(font, Component.translatable("screen.ak_trade_expansion.bank.withdraw"), bx + 4, by + 64, COLOR_WHITE);
	}

	/** Y: top of the first guild row, under the header line. */
	private static final int STOCK_HEADER_H = 13;
	/** Y: dark green of a gain on the light right panel. */
	private static final int COLOR_PANEL_GAIN = 0xFF207020;

	/** Y: height of a guild row: lower when more guilds than fit (the buttons stay at the bottom). */
	private int stockRowH(int count) {
		int room = rows * ROW_H - STOCK_HEADER_H - 18;
		return count <= 0 ? ROW_H : Math.clamp(room / count, 10, ROW_H);
	}

	/** Y: index of the guild row at {@code my} (relative to the screen's top), or -1. */
	private int stockRowAt(double my) {
		if (stocks == null) return -1;
		int n = Math.min(stocks.rows().size(), (rows * ROW_H - STOCK_HEADER_H - 18) / stockRowH(stocks.rows().size()));
		double rel = my - LIST_Y - STOCK_HEADER_H;
		if (rel < 0) return -1;
		int index = (int) (rel / stockRowH(stocks.rows().size()));
		return index < n ? index : -1;
	}

	/** Y: the share buttons: shown on the shares page, active when the chosen guild can be bought or sold. */
	private void updateStockButtons() {
		var row = selectedStock();
		for (int i = 0; i < stockWidgets.size(); i++) {
			Button b = stockWidgets.get(i);
			b.setVisible(tab == Tab.BANK && bankMode == 2);
			if (stocks == null || row == null) {
				b.active = false;
				b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.stocks.select")));
				continue;
			}
			boolean buy = i < 2;
			int count = i == 0 || i == 2 ? 1 : i == 1 ? 10 : row.shares();
			long amount = row.price() * Math.max(1, count);
			long fee = com.akf.tradeexpansion.core.StockMath.fee(amount, stocks.fee());
			Component tip;
			if (buy) {
				boolean limit = row.shares() + count > stocks.maxShares();
				b.active = !pending && stocks.buying() && row.known() && !limit && canAfford(amount + fee);
				tip = !stocks.buying() || !row.known() ? Component.translatable("screen.ak_trade_expansion.stocks.off")
						: limit ? Component.translatable("screen.ak_trade_expansion.stocks.limit", stocks.maxShares())
						: Component.translatable("screen.ak_trade_expansion.stocks.buy.tip", CoinItem.formatCopper(amount), CoinItem.formatCopper(fee),
								CoinItem.formatCopper(amount + fee));
			} else {
				b.active = !pending && row.shares() >= Math.max(1, count);
				tip = Component.translatable("screen.ak_trade_expansion.stocks.sell.tip", CoinItem.formatCopper(amount), CoinItem.formatCopper(fee),
						CoinItem.formatCopper(Math.max(0, amount - fee)));
			}
			b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tip));
		}
	}

	/** Y: "▲1.2%" / "▼0.8%" / "±0%" from the previous day's price. */
	private static String stockChange(long price, long previous) {
		if (previous <= 0 || price == previous) return "±0%";
		double pct = (price - previous) * 100.0 / previous;
		return (pct > 0 ? "▲" : "▼") + String.format(Locale.ROOT, "%.1f%%", Math.abs(pct));
	}

	/** Y: the guild rows (name, price, change, shares held, chart of the last days) and the header line. */
	private void extractStocks(GuiGraphicsExtractor g, int bx, int by, int mouseX, int mouseY) {
		var s = stocks;
		String header = Component.translatable("screen.ak_trade_expansion.stocks.header",
				String.valueOf(Math.round(s.fee() * 1000) / 10.0).replaceAll("\\.0$", ""), s.maxShares()).getString();
		fitText(g, header, bx + 4, by + 3, listW - 8, COLOR_LIGHT_GRAY, true);
		int n = s.rows().size();
		int rowH = stockRowH(n);
		int shown = Math.min(n, (rows * ROW_H - STOCK_HEADER_H - 18) / rowH);
		int extra = listW - 200;
		var hovered = (com.akf.tradeexpansion.network.StocksS2C.Row) null;
		for (int i = 0; i < shown; i++) {
			var row = s.rows().get(i);
			int ry = by + STOCK_HEADER_H + i * rowH;
			boolean selected = row.guild().equals(selectedGuild);
			boolean over = mouseX >= bx && mouseX < bx + listW && mouseY >= ry && mouseY < ry + rowH;
			if (selected) g.fill(bx + 1, ry, bx + listW - 1, ry + rowH, 0x60FFFFFF);
			else if (over) g.fill(bx + 1, ry, bx + listW - 1, ry + rowH, 0x30FFFFFF);
			if (over) hovered = row;
			int ty = ry + (rowH - font.lineHeight) / 2 + 1;
			Component name = row.known() ? com.akf.tradeexpansion.data.RivalGuilds.name(row.guild())
					: Component.translatable("screen.ak_trade_expansion.stocks.unknown", row.guild().toString());
			fitText(g, name.getString(), bx + 4, ty, 52 + extra, row.item() != null ? COLOR_GOLD : COLOR_WHITE, true);
			String price = CoinItem.formatCopper(row.price());
			int priceRight = bx + 100 + extra;
			g.text(font, price, priceRight - font.width(price), ty, COLOR_WHITE);
			String change = stockChange(row.price(), row.previous());
			g.text(font, change, priceRight + 4, ty, row.price() > row.previous() ? COLOR_GREEN : row.price() < row.previous() ? COLOR_RED : COLOR_LIGHT_GRAY);
			int chartX = bx + listW - 38;
			if (row.shares() > 0) {
				String held = Component.translatable("screen.ak_trade_expansion.stocks.shares", row.shares()).getString();
				int room = chartX - 4 - (priceRight + 4 + font.width(change) + 3);
				int w = Math.min(font.width(held), Math.max(8, room));
				fitText(g, held, chartX - 4 - w, ty, w, COLOR_ORANGE, true);
			}
			extractStockChart(g, row.history(), chartX, ry + 2, 34, rowH - 4);
		}
		if (hovered != null) g.setTooltipForNextFrame(font, wrap(stockTooltip(hovered)), Optional.empty(), mouseX, tooltipY(mouseY));
	}

	/** Y: a small line chart of the daily prices (green when up over the days shown, red when down). */
	private void extractStockChart(GuiGraphicsExtractor g, List<Long> history, int x, int y, int w, int h) {
		if (history.size() < 2 || h < 3) return;
		long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
		for (long p : history) {
			min = Math.min(min, p);
			max = Math.max(max, p);
		}
		int color = history.getLast() >= history.getFirst() ? COLOR_GREEN : COLOR_RED;
		int count = history.size();
		int prevY = -1;
		for (int i = 0; i < count; i++) {
			int px = x + (int) Math.round(i * (w - 1) / (double) (count - 1));
			int py = max == min ? y + h / 2 : y + (int) Math.round((max - history.get(i)) * (h - 1) / (double) (max - min));
			if (prevY < 0) g.fill(px, py, px + 1, py + 1, color);
			else {
				int prevX = x + (int) Math.round((i - 1) * (w - 1) / (double) (count - 1));
				g.fill(prevX + 1, Math.min(prevY, py), px + 1, Math.max(prevY, py) + 1, color);
			}
			prevY = py;
		}
	}

	/** Y: the tooltip of a guild row: its running campaign, the shares held, and how the price moves. */
	private List<Component> stockTooltip(com.akf.tradeexpansion.network.StocksS2C.Row row) {
		List<Component> lines = new ArrayList<>();
		lines.add(row.known() ? com.akf.tradeexpansion.data.RivalGuilds.name(row.guild()).copy().withStyle(net.minecraft.ChatFormatting.GOLD)
				: Component.translatable("screen.ak_trade_expansion.stocks.unknown", row.guild().toString()));
		if (row.item() != null) {
			Component item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(row.item()).getDefaultInstance().getHoverName();
			lines.add(Component.translatable(row.campaignBuying() ? "screen.ak_trade_expansion.stocks.campaign.buying" : "screen.ak_trade_expansion.stocks.campaign.selling",
					item, row.center(), row.daysLeft()).withStyle(row.campaignBuying() ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.GREEN));
		} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.stocks.campaign.none").withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		if (row.shares() > 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.stocks.tooltip.value", row.shares(), CoinItem.formatCopper(row.price() * row.shares()),
					CoinItem.formatCopper(row.cost())));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.stocks.tooltip.how").withStyle(net.minecraft.ChatFormatting.GRAY));
		return lines;
	}

	/** Y: the chosen guild in the right panel: price, shares held, average cost and the gain or loss. */
	private void extractStockPanel(GuiGraphicsExtractor g, int px, int y) {
		var row = selectedStock();
		int top = y + LIST_Y + 50;
		if (row == null) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.stocks.select"), px, top, PANEL_W, COLOR_PANEL_NOTE, false);
			return;
		}
		Component name = row.known() ? com.akf.tradeexpansion.data.RivalGuilds.name(row.guild())
				: Component.translatable("screen.ak_trade_expansion.stocks.unknown", row.guild().toString());
		fitText(g, name.getString(), px, top, PANEL_W, COLOR_TEXT, false);
		fitText(g, Component.translatable("screen.ak_trade_expansion.stocks.price", CoinItem.formatCopper(row.price())).getString(), px, top + 11, PANEL_W, COLOR_TEXT, false);
		fitText(g, Component.translatable("screen.ak_trade_expansion.stocks.held", row.shares()).getString(), px, top + 21, PANEL_W, COLOR_TEXT, false);
		if (row.shares() > 0) {
			long average = Math.round(row.cost() / (double) row.shares());
			fitText(g, Component.translatable("screen.ak_trade_expansion.stocks.average", CoinItem.formatCopper(average)).getString(), px, top + 31, PANEL_W, COLOR_TEXT, false);
			long gain = row.price() * row.shares() - row.cost();
			String sign = gain > 0 ? "+" : gain < 0 ? "-" : "";
			fitText(g, Component.translatable("screen.ak_trade_expansion.stocks.profit", sign + CoinItem.formatCopper(Math.abs(gain))).getString(), px, top + 41, PANEL_W,
					gain > 0 ? COLOR_PANEL_GAIN : gain < 0 ? COLOR_PANEL_WARN : COLOR_TEXT, false);
		}
	}

	/** X: the drawn lottery and the scratch card (the buy buttons are widgets). */
	private void extractLottery(GuiGraphicsExtractor g, int bx, int by) {
		com.akf.tradeexpansion.network.LotteryS2C l = lottery;
		int w = listW - 8;
		fitText(g, Component.translatable("screen.ak_trade_expansion.lottery.ticket.title", l.round(), l.daysLeft()).getString(), bx + 4, by + 3, w, COLOR_GOLD, true);
		fitText(g, Component.translatable("screen.ak_trade_expansion.lottery.ticket.jackpot", CoinItem.formatCopper(l.jackpot())).getString(), bx + 4, by + 13, w, COLOR_WHITE, true);
		fitText(g, Component.translatable("screen.ak_trade_expansion.lottery.ticket.prizes", CoinItem.formatCopper(l.prize2()), CoinItem.formatCopper(l.prize3()),
				CoinItem.formatCopper(l.ticketPrice())).getString(), bx + 4, by + 23, w, COLOR_LIGHT_GRAY, true);
		long[] p = l.scratchPrizes();
		fitText(g, Component.translatable("screen.ak_trade_expansion.lottery.scratch.title", CoinItem.formatCopper(l.scratchPrice())).getString(), bx + 4, by + 51, w, COLOR_GOLD, true);
		if (p.length >= 4) {
			fitText(g, Component.translatable("screen.ak_trade_expansion.lottery.scratch.prizes", CoinItem.formatCopper(p[0]), CoinItem.formatCopper(p[1]),
					CoinItem.formatCopper(p[2]), CoinItem.formatCopper(p[3])).getString(), bx + 4, by + 61, w, COLOR_LIGHT_GRAY, true);
		}
		if (l.lastRound() > 0) {
			String number = com.akf.tradeexpansion.lottery.LotteryTicket.format(l.lastNumber());
			Component last = l.lastWinners() > 0
					? Component.translatable("screen.ak_trade_expansion.lottery.last", l.lastRound(), number, CoinItem.formatCopper(l.lastPrize1()), l.lastWinners())
					: Component.translatable("screen.ak_trade_expansion.lottery.last.carried", l.lastRound(), number);
			fitText(g, last.getString(), bx + 4, by + 91, w, COLOR_LIGHT_GRAY, true);
		}
	}

	/** Height of the development tab's header line (points and level). */
	private static final int TOWN_HEADER_H = 10;
	/** Height kept under the facility list for the contributors line. */
	private static final int TOWN_FOOTER_H = 14;

	/** Height of a facility row: smaller than the goods rows when they would not all fit (six buildings at the base size). */
	private int townRowH(int count) {
		int room = rows * ROW_H - TOWN_HEADER_H - TOWN_FOOTER_H;
		return count <= 0 ? ROW_H : Math.clamp(room / count, 12, ROW_H);
	}

	/** Facility rows that fit; the rest is reached with the mouse wheel. */
	private int townVisible(int count) {
		return Math.max(1, (rows * ROW_H - TOWN_HEADER_H - TOWN_FOOTER_H) / townRowH(count));
	}

	/**
	 * N-6: header (points, level breakdown), one row per facility, the contributors; in the right panel the coin
	 * donations and the stake, or the selected facility with its materials and buttons.
	 */
	private void extractTown(GuiGraphicsExtractor g, int tx, int ty, int px, int y, int mouseX, int mouseY) {
		if (snapshot == null) return;
		MarketSnapshotS2C.DevelopmentView d = snapshot.development();
		g.fill(tx, ty, tx + listW, ty + TOWN_HEADER_H, COLOR_DARK);
		Component pointsText = Component.translatable("screen.ak_trade_expansion.town.points", points(d.points()));
		g.text(font, pointsText, tx + 4, ty + 1, COLOR_GOLD);
		String level = Component.translatable("screen.ak_trade_expansion.town.level", com.akf.tradeexpansion.block.MarketStallBlockEntity.levelName(snapshot.level()), snapshot.level()).getString();
		int levelX = tx + listW - 4 - font.width(level);
		g.text(font, level, levelX, ty + 1, COLOR_WHITE);
		// K-2 (v0.78): the village's vigor, between the points and the level when it fits (always in the tooltip)
		String vigor = Component.translatable("screen.ak_trade_expansion.town.vigor", (long) Math.floor(d.vigor())).getString();
		int vigorX = tx + 4 + font.width(pointsText) + 8;
		if (vigorX + font.width(vigor) <= levelX - 6) g.text(font, vigor, vigorX, ty + 1, vigorColor(d.vigor()));
		boolean overHeader = mouseX >= tx && mouseX < tx + listW && mouseY >= ty && mouseY < ty + TOWN_HEADER_H;

		List<MarketSnapshotS2C.FacilityView> facilities = d.facilities();
		if (facilities.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.town.no_facilities"), tx + 4, ty + TOWN_HEADER_H + 4, listW - 8, COLOR_WHITE, false);
		}
		MarketSnapshotS2C.FacilityView hovered = null;
		int rowH = townRowH(facilities.size());
		float iconScale = Math.min(1f, (rowH - 2) / 16f);
		int textDy = (rowH - 8) / 2;
		int visible = townVisible(facilities.size());
		townScroll = Math.clamp(townScroll, 0, Math.max(0, facilities.size() - visible));
		if (facilities.size() > visible) { // scroll bar
			int barH = visible * rowH;
			int knobH = Math.max(6, barH * visible / facilities.size());
			int knobY = ty + TOWN_HEADER_H + (barH - knobH) * townScroll / (facilities.size() - visible);
			g.fill(tx + listW - 3, ty + TOWN_HEADER_H, tx + listW, ty + TOWN_HEADER_H + barH, COLOR_DARK);
			g.fill(tx + listW - 3, knobY, tx + listW, knobY + knobH, COLOR_LIGHT);
		}
		for (int i = townScroll; i < facilities.size() && i < townScroll + visible; i++) {
			MarketSnapshotS2C.FacilityView f = facilities.get(i);
			int rowY = ty + TOWN_HEADER_H + (i - townScroll) * rowH;
			boolean over = mouseX >= tx && mouseX < tx + listW && mouseY >= rowY && mouseY < rowY + rowH;
			if (f.id().equals(selectedFacility)) g.fill(tx, rowY, tx + listW, rowY + rowH, 0xFF6F6F9F);
			else if (over) g.fill(tx, rowY, tx + listW, rowY + rowH, 0xFF9B9B9B);
			if (over) hovered = f;
			g.pose().pushMatrix();
			g.pose().translate(tx + 2 + (16 - 16 * iconScale) / 2, rowY + (rowH - 16 * iconScale) / 2);
			g.pose().scale(iconScale, iconScale);
			g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(f.icon())), 0, 0);
			g.pose().popMatrix();
			String status;
			int color;
			switch (f.state()) {
				case MarketSnapshotS2C.FacilityView.CONSTRUCTING -> {
					status = Component.translatable("screen.ak_trade_expansion.town.state.constructing", minutesUntil(f.due())).getString();
					color = COLOR_ORANGE;
				}
				case MarketSnapshotS2C.FacilityView.COMPLETE -> {
					// N-11 (v0.86): the level when the levels are on; a raise under way shows how long it still takes
					status = (d.levels().enabled() && f.level() > 1 ? Component.translatable("screen.ak_trade_expansion.town.state.complete_level", f.level())
							: Component.translatable("screen.ak_trade_expansion.town.state.complete")).getString();
					if (f.kind().equals("festival") && d.festivalIn() >= 0) { // v0.51
						status = (d.festivalIn() == 0 ? Component.translatable("screen.ak_trade_expansion.town.state.festival_today")
								: Component.translatable("screen.ak_trade_expansion.town.state.festival_in", d.festivalIn())).getString();
					}
					color = COLOR_GREEN;
					if (f.upgrading()) {
						status = Component.translatable("screen.ak_trade_expansion.town.state.upgrading", f.level() + 1, minutesUntil(f.due())).getString();
						color = COLOR_ORANGE;
					}
				}
				case MarketSnapshotS2C.FacilityView.DESTROYED -> {
					status = Component.translatable("screen.ak_trade_expansion.town.state.destroyed", points(f.cost())).getString();
					color = COLOR_RED;
				}
				default -> {
					status = Component.translatable("screen.ak_trade_expansion.town.state.cost", points(f.cost())).getString();
					color = d.points() + 1e-9 >= f.cost() ? COLOR_GOLD : COLOR_GRAY;
				}
			}
			g.text(font, status, tx + listW - 6 - font.width(status), rowY + textDy, color);
			fitText(g, facilityName(f).getString(), tx + 20, rowY + textDy, listW - 32 - font.width(status), COLOR_WHITE, true);
		}
		// Contributors: the first one and the player; the top five on hover.
		int bottom = ty + rows * ROW_H;
		List<MarketSnapshotS2C.ContributorView> top = d.top();
		String first = top.isEmpty() ? Component.translatable("screen.ak_trade_expansion.town.contributors.none").getString()
				: "1. " + top.getFirst().name() + " " + points(top.getFirst().points());
		String mine = Component.translatable("screen.ak_trade_expansion.town.mine", points(d.mine())).getString();
		g.text(font, mine, tx + listW - 4 - font.width(mine), bottom - 10, COLOR_WHITE);
		fitText(g, Component.translatable("screen.ak_trade_expansion.town.contributors").getString() + " " + first, tx + 4, bottom - 10,
				listW - 16 - font.width(mine), COLOR_GRAY, true);
		boolean overContributors = mouseX >= tx && mouseX < tx + listW && mouseY >= bottom - 12 && mouseY < bottom;

		MarketSnapshotS2C.FacilityView facility = selectedFacilityView();
		if (facility == null) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.town.donate"), px, y + 38, PANEL_W, COLOR_TEXT, false);
		} else {
			extractFacilityPanel(g, facility, px, y, mouseX, mouseY);
		}

		if (hovered != null) g.setTooltipForNextFrame(font, wrap(facilityTooltip(hovered)), Optional.empty(), mouseX, tooltipY(mouseY));
		else if (overHeader) g.setTooltipForNextFrame(font, wrap(levelTooltip(d)), Optional.empty(), mouseX, tooltipY(mouseY));
		else if (overContributors) g.setTooltipForNextFrame(font, wrap(contributorsTooltip(d)), Optional.empty(), mouseX, tooltipY(mouseY));
	}

	/** N-6: the selected facility: name, effect, cost, wanted materials (still wanted / required). */
	private void extractFacilityPanel(GuiGraphicsExtractor g, MarketSnapshotS2C.FacilityView f, int px, int y, int mouseX, int mouseY) {
		g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(f.icon())), px, y + 36);
		// v0.58: the size (width x depth x height) under the name, beside the icon; the full wording on hover.
		// A name too long for one line takes both lines instead, and the size is shown only on hover.
		String size = f.size().getX() > 0 ? Component.translatable("screen.ak_trade_expansion.town.size.short", f.size().getX(), f.size().getZ(), f.size().getY()).getString() : "";
		// N-11 (v0.86): the level of a built (or destroyed, rebuilt at it) building before the size
		boolean levels = snapshot != null && snapshot.development().levels().enabled();
		if (levels && f.state() != MarketSnapshotS2C.FacilityView.NONE && f.level() > 1) {
			size = Component.translatable("screen.ak_trade_expansion.town.level_short", f.level()).getString() + (size.isEmpty() ? "" : " " + size);
		}
		String name = facilityName(f).getString();
		int nx = px + 18;
		int nameW = PANEL_W - 18;
		if (font.width(name) <= nameW) {
			if (size.isEmpty()) {
				g.text(font, name, nx, y + 40, COLOR_TEXT, false);
			} else {
				g.text(font, name, nx, y + 36, COLOR_TEXT, false);
				fitText(g, size, nx, y + 45, nameW, COLOR_DARK, false);
			}
		} else {
			List<FormattedCharSequence> nameLines = font.split(Component.literal(name), nameW);
			if (nameLines.size() <= 2) {
				for (int i = 0; i < nameLines.size(); i++) g.text(font, nameLines.get(i), nx, y + 36 + i * 9, COLOR_TEXT, false);
			} else {
				fitText(g, name, nx, y + 40, nameW, COLOR_TEXT, false);
			}
		}
		if (!size.isEmpty() && mouseX >= nx && mouseX < px + PANEL_W && mouseY >= y + 36 && mouseY < y + 54) {
			List<Component> lines = new ArrayList<>();
			if (levels && f.state() != MarketSnapshotS2C.FacilityView.NONE) {
				lines.add(levelName(f));
				if (f.state() == MarketSnapshotS2C.FacilityView.COMPLETE) lines.addAll(strengthLines(f, f.level(), f.branch()));
			}
			if (f.size().getX() > 0) lines.add(sizeLine(f));
			g.setTooltipForNextFrame(font, wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		// The effect: three lines above the cost (y + 83); while building there is no cost, materials or button, so down
		// to where the lower button ends (y + 153). A longer one ends its last line with "…" and is shown whole on hover.
		Component effectText = Component.translatable(f.translationKey() + ".effect");
		int maxLines = f.state() == MarketSnapshotS2C.FacilityView.CONSTRUCTING ? 11 : 3;
		List<FormattedCharSequence> effect = font.split(effectText, PANEL_W);
		boolean cut = effect.size() > maxLines;
		int shownLines = Math.min(maxLines, effect.size());
		for (int i = 0; i < shownLines; i++) {
			if (cut && i == shownLines - 1) {
				List<FormattedText> parts = font.getSplitter().splitLines(effectText, PANEL_W, Style.EMPTY);
				StringBuilder rest = new StringBuilder();
				for (int j = i; j < parts.size(); j++) parts.get(j).visitUnbounded((style, s) -> {
					rest.append(s);
					return Optional.empty();
				}, Style.EMPTY);
				String last = font.plainSubstrByWidth(rest.toString(), PANEL_W - font.width("…")) + "…";
				g.text(font, last, px, y + 54 + i * 9, COLOR_DARK, false);
			} else {
				g.text(font, effect.get(i), px, y + 54 + i * 9, COLOR_DARK, false);
			}
		}
		if (cut && mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 54 && mouseY < y + 54 + shownLines * 9) {
			g.setTooltipForNextFrame(font, wrap(List.of(effectText)), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		if (f.state() == MarketSnapshotS2C.FacilityView.CONSTRUCTING) return;
		if (f.state() == MarketSnapshotS2C.FacilityView.COMPLETE) {
			// N-11 (v0.86): a raise under way, the top level, or what the next level costs (its materials below, as for building)
			if (!levels) return;
			if (f.upgrading()) {
				fitText(g, Component.translatable("screen.ak_trade_expansion.town.upgrading", f.level() + 1, minutesUntil(f.due())).getString(), px, y + 83,
						PANEL_W, COLOR_TEXT, false);
				return;
			}
			if (f.level() >= com.akf.tradeexpansion.core.FacilityLevelMath.MAX_LEVEL) {
				fitText(g, Component.translatable("screen.ak_trade_expansion.town.max_level").getString(), px, y + 83, PANEL_W, COLOR_TEXT, false);
				return;
			}
			fitText(g, Component.translatable("screen.ak_trade_expansion.town.upgrade_cost", f.level() + 1, points(f.cost())).getString(), px, y + 83,
					PANEL_W, COLOR_TEXT, false);
		} else {
			fitText(g, Component.translatable("screen.ak_trade_expansion.town.cost", points(f.cost())).getString(), px, y + 83, PANEL_W, COLOR_TEXT, false);
		}
		// Wanted materials: icon and the number still wanted (green when done). All of them: up to three 26 apart, more
		// (e.g. a building another mod adds) squeezed into the panel's width with the number under the icon.
		int count = f.wanted().size();
		int step = count <= 3 ? 26 : (PANEL_W - 16) / (count - 1);
		for (int i = 0; i < count; i++) {
			MarketSnapshotS2C.WantedView w = f.wanted().get(i);
			int ix = px + i * step;
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(w.item()));
			g.item(stack, ix, y + 94);
			int left = Math.max(0, w.required() - w.donated());
			String text = left == 0 ? "✔" : String.valueOf(left);
			int color = left == 0 ? 0xFF207020 : COLOR_TEXT;
			if (count <= 3) {
				g.text(font, text, ix + 17 - font.width(text) / 2, y + 112, color, false);
			} else {
				// Squeezed: the number centred under its icon, made smaller so neighbours keep a gap.
				float scale = Math.min(1f, (step - 6f) / Math.max(1, font.width(text)));
				g.pose().pushMatrix();
				g.pose().translate(ix + 8 - font.width(text) * scale / 2, y + 112 + font.lineHeight * (1 - scale) / 2);
				g.pose().scale(scale, scale);
				g.text(font, text, 0, 0, color, false);
				g.pose().popMatrix();
			}
			int hoverW = Math.min(16, step);
			if (mouseX >= ix && mouseX < ix + hoverW && mouseY >= y + 94 && mouseY < y + 110) {
				List<Component> lines = new ArrayList<>();
				lines.add(w.tag().isEmpty() ? stack.getHoverName() : Component.translatable("screen.ak_trade_expansion.town.wanted.tag", stack.getHoverName()));
				lines.add(Component.translatable("screen.ak_trade_expansion.town.wanted.count", w.donated(), w.required()));
				g.setTooltipForNextFrame(font, wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
			}
		}
	}

	/** v0.58: "Size: W wide × D deep × H high". */
	private static Component sizeLine(MarketSnapshotS2C.FacilityView f) {
		return Component.translatable("screen.ak_trade_expansion.town.size", f.size().getX(), f.size().getZ(), f.size().getY());
	}

	private static Component facilityName(MarketSnapshotS2C.FacilityView f) {
		return Component.translatable(f.translationKey());
	}

	private int minutesUntil(long time) {
		if (minecraft == null || minecraft.level == null) return 0;
		return minutes(Math.max(0, time - MarketClock.now(minecraft.level)) / (double) PriceModel.TICKS_PER_DAY);
	}

	private List<Component> facilityTooltip(MarketSnapshotS2C.FacilityView f) {
		List<Component> lines = new ArrayList<>();
		lines.add(facilityName(f));
		lines.add(Component.translatable(f.translationKey() + ".effect").withStyle(net.minecraft.ChatFormatting.GRAY));
		if (snapshot != null && snapshot.development().levels().enabled() && f.state() == MarketSnapshotS2C.FacilityView.COMPLETE) { // N-11
			lines.add(levelName(f).copy().withStyle(net.minecraft.ChatFormatting.GREEN));
			lines.addAll(strengthLines(f, f.level(), f.branch()));
		}
		if (f.size().getX() > 0) lines.add(sizeLine(f).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
		for (MarketSnapshotS2C.WantedView w : f.wanted()) {
			Component name = new ItemStack(BuiltInRegistries.ITEM.getValue(w.item())).getHoverName();
			if (!w.tag().isEmpty()) name = Component.translatable("screen.ak_trade_expansion.town.wanted.tag", name);
			lines.add(Component.translatable("screen.ak_trade_expansion.town.wanted.line", name, w.donated(), w.required()).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.town.select_hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
		return lines;
	}

	/** N-3: level from beds and villagers + bonus from completed facilities. */
	private List<Component> levelTooltip(MarketSnapshotS2C.DevelopmentView d) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.town.level.measured", com.akf.tradeexpansion.block.MarketStallBlockEntity.levelName(d.measuredLevel()), d.measuredLevel()));
		lines.add(Component.translatable("screen.ak_trade_expansion.town.level.bonus", d.bonus()));
		lines.add(Component.translatable("screen.ak_trade_expansion.town.level.total", com.akf.tradeexpansion.block.MarketStallBlockEntity.levelName(snapshot.level()), snapshot.level()));
		lines.add(Component.translatable("screen.ak_trade_expansion.town.how").withStyle(net.minecraft.ChatFormatting.GRAY));
		// K-2 (v0.78): vigor, its effect on the points and the shortages fulfilled
		lines.add(Component.translatable("screen.ak_trade_expansion.town.vigor", (long) Math.floor(d.vigor())).withColor(vigorColor(d.vigor())));
		if (d.vigorMultiplier() < 1 - 1e-9) {
			lines.add(Component.translatable("screen.ak_trade_expansion.town.vigor.low", multiplier(d.vigorMultiplier())).withColor(COLOR_ORANGE));
		}
		if (d.villagersEvery() > 0) {
			int next = d.villagersEvery() - d.shortagesFulfilled() % d.villagersEvery();
			lines.add(Component.translatable("screen.ak_trade_expansion.town.vigor.fulfilled", d.shortagesFulfilled(), next).withStyle(net.minecraft.ChatFormatting.GRAY));
		} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.town.vigor.fulfilled_only", d.shortagesFulfilled()).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.town.vigor.how").withStyle(net.minecraft.ChatFormatting.GRAY));
		return lines;
	}

	/** K-2: green from 50 up, yellow from 25, red below. */
	private static int vigorColor(double vigor) {
		return vigor >= 50 ? COLOR_GREEN : vigor >= 25 ? COLOR_GOLD : COLOR_RED;
	}

	private List<Component> contributorsTooltip(MarketSnapshotS2C.DevelopmentView d) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.town.contributors.title"));
		if (d.top().isEmpty()) lines.add(Component.translatable("screen.ak_trade_expansion.town.contributors.none").withStyle(net.minecraft.ChatFormatting.GRAY));
		for (int i = 0; i < d.top().size(); i++) {
			MarketSnapshotS2C.ContributorView c = d.top().get(i);
			lines.add(Component.literal((i + 1) + ". " + c.name() + "  " + points(c.points())));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.town.mine", points(d.mine())).withStyle(net.minecraft.ChatFormatting.GOLD));
		return lines;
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

	/** J: request list. */
	private void extractRequests(GuiGraphicsExtractor g, int rx, int ry, int mouseX, int mouseY) {
		if (snapshot == null || snapshot.requests().isEmpty()) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.quest.none"), rx + 4, ry + 4, COLOR_WHITE);
			return;
		}
		List<RequestView> requests = snapshot.requests();
		for (int row = 0; row < rows && scroll + row < requests.size(); row++) {
			RequestView r = requests.get(scroll + row);
			int y = ry + row * ROW_H;
			if (r.request().id() == selectedRequest) g.fill(rx, y, rx + listW, y + ROW_H, 0xFF6F6F9F);
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(r.item()));
			g.item(stack, rx + 2, y + 1);
			String label = requestName(r, stack) + " ×" + r.request().quantity();
			if (r.transport().isPresent()) label += " → " + r.transport().get().destinationName().getString(); // J-2
			boolean othersCargo = r.request().taken() && !r.accepted(); // J-2: another player carries it
			String reward = othersCargo ? Component.translatable("screen.ak_trade_expansion.quest.cargo.carrying").getString()
					: CoinItem.formatCopper(r.request().reward());
			int rewardX = rx + listW - 8 - font.width(reward);
			g.text(font, reward, rewardX, y + 5, othersCargo ? COLOR_GRAY : COLOR_GOLD);
			// Stars and ✔ stay left of the reward, so that a large reward ("25,200c") does not run into them.
			String stars = "★".repeat(r.request().difficulty());
			int starsX = Math.min(rx + 132 + wide, rewardX - 3 - font.width(stars));
			g.text(font, stars, starsX, y + 5, r.locked() ? COLOR_GRAY : COLOR_GOLD);
			if (r.accepted()) g.text(font, "✔", starsX - 8, y + 5, COLOR_GREEN);
			// V-6 (v1.06): a request for a good a market event makes short is orange, with the event under the mouse
			int labelColor = othersCargo ? COLOR_GRAY : r.request().event().isPresent() ? COLOR_ORANGE : COLOR_WHITE;
			fitText(g, label, rx + 20, y + 5, Math.min(100 + wide, starsX - 8 - 4 - (rx + 20)), labelColor, true);
			if (mouseX >= rx + 2 && mouseX < rx + 18 && mouseY >= y && mouseY < y + ROW_H) {
				if (r.request().isCustom()) g.setTooltipForNextFrame(font, r.request().custom().get().title(), mouseX, mouseY);
				else g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
			} else if (r.request().event().isPresent() && mouseX >= rx + 18 && mouseX < rx + listW - SCROLLBAR_W && mouseY >= y && mouseY < y + ROW_H) {
				g.setTooltipForNextFrame(font, wrap(List.of(requestEventLine(r.request()))), Optional.empty(), mouseX, tooltipY(mouseY));
			}
		}
	}

	/** V-6 (v1.06): "【鉱山の事故】で品不足": the market event a request was posted for. */
	private static Component requestEventLine(com.akf.tradeexpansion.quest.Request request) {
		return Component.translatable("screen.ak_trade_expansion.quest.event",
				request.event().map(com.akf.tradeexpansion.data.MarketEvents::name).orElse(Component.empty())).withColor(COLOR_ORANGE);
	}

	/** The name of what a request asks for: the item, or the title of another mod's request kind (S-8). */
	private static String requestName(RequestView r, ItemStack stack) {
		return r.request().isCustom() ? r.request().custom().get().title().getString() : stack.getHoverName().getString();
	}

	/** Which items count for the request: the plain item, or what another mod's request kind accepts (S-8). */
	private static InventoryUtil.Match requestMatch(RequestView r) {
		return r.request().isCustom() ? com.akf.tradeexpansion.quest.RequestProviders.match(r.request())
				: InventoryUtil.Match.plain(BuiltInRegistries.ITEM.getValue(r.item()));
	}

	private void extractRequestPanel(GuiGraphicsExtractor g, int px, int y) {
		RequestView r = selectedRequestView();
		if (r == null) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.quest.select"), px, y + 38, PANEL_W, COLOR_TEXT, false);
			return;
		}
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(r.item()));
		g.item(stack, px, y + 36);
		if (r.request().isCustom()) { // S-8: what another mod's kind wants, next to its icon
			fitText(g, r.request().custom().get().title().getString() + " ×" + r.request().quantity(), px + 18, y + 40, PANEL_W - 18, COLOR_TEXT, false);
		} else {
			g.text(font, "×" + r.request().quantity(), px + 18, y + 40, COLOR_TEXT, false);
		}
		if (r.request().event().isPresent()) { // V-6 (v1.06)
			fitText(g, Component.translatable("screen.ak_trade_expansion.quest.event", com.akf.tradeexpansion.data.MarketEvents.name(r.request().event().get())).getString(),
					px, y + 50, PANEL_W, 0xFFA05000, false);
		}
		if (r.transport().isPresent()) {
			extractTransportPanel(g, px, y, r, r.transport().get());
			return;
		}
		g.text(font, Component.translatable("screen.ak_trade_expansion.quest.reward", CoinItem.formatCopper(r.request().reward())), px, y + 60, COLOR_TEXT, false);
		long minutes = 0;
		if (minecraft != null && minecraft.level != null) {
			long left = r.request().deadline() - MarketClock.now(minecraft.level);
			minutes = Math.max(0, (long) Math.ceil(left / (double) PriceModel.TICKS_PER_DAY * 20));
		}
		g.text(font, Component.translatable("screen.ak_trade_expansion.quest.time_left", minutes), px, y + 72, COLOR_TEXT, false);
		Player player = player();
		int held = player == null ? 0 : InventoryUtil.count(player, requestMatch(r), menu.sellSlot());
		g.text(font, Component.translatable("screen.ak_trade_expansion.quest.held", held), px, y + 84, held >= r.request().quantity() ? 0xFF207020 : 0xFFA02020, false);
		if (r.locked() && snapshot != null) {
			// M: 3-star requests need reputation.hardQuestLevel.
			int needed = snapshot.reputation().hardQuestLevel();
			twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.locked", reputationName(needed)).getString(), px, y + 103, PANEL_W, COLOR_WARNING);
		}
	}

	/** Wraps text onto up to two lines (the second is shrunk if still too long), instead of shrinking it all onto one. */
	private void twoLineText(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color) {
		if (font.width(text) <= maxWidth) {
			g.text(font, text, x, y, color, false);
			return;
		}
		String first = font.plainSubstrByWidth(text, maxWidth);
		// Prefer breaking after a closing bracket or a space when one is near the end of the first line.
		int cut = Math.max(first.lastIndexOf('」'), first.lastIndexOf(' '));
		if (cut > first.length() / 2) first = first.substring(0, cut + 1);
		g.text(font, first.stripTrailing(), x, y, color, false);
		fitText(g, text.substring(first.length()).stripLeading(), x, y + 9, maxWidth, color, false);
	}

	/** J-2 (v0.35): destination, direction / distance, reward, deposit and time left of a transport request. */
	private void extractTransportPanel(GuiGraphicsExtractor g, int px, int y, RequestView r, TransportView t) {
		fitText(g, "→ " + t.destinationName().getString(), px, y + 53, PANEL_W, COLOR_TEXT, false);
		fitText(g, Component.translatable("screen.ak_trade_expansion.quest.cargo.where", direction(t.dx(), t.dz()), t.distance()).getString(),
				px, y + 63, PANEL_W, COLOR_TEXT, false);
		fitText(g, Component.translatable("screen.ak_trade_expansion.quest.reward", CoinItem.formatCopper(r.request().reward())).getString(),
				px, y + 73, PANEL_W, COLOR_TEXT, false);
		fitText(g, Component.translatable("screen.ak_trade_expansion.quest.cargo.deposit", CoinItem.formatCopper(t.deposit())).getString(),
				px, y + 83, PANEL_W, COLOR_TEXT, false);
		long minutes = 0;
		if (minecraft != null && minecraft.level != null) {
			long left = r.request().deadline() - MarketClock.now(minecraft.level);
			minutes = Math.max(0, (long) Math.ceil(left / (double) PriceModel.TICKS_PER_DAY * 20));
		}
		g.text(font, Component.translatable("screen.ak_trade_expansion.quest.time_left", minutes), px, y + 93, COLOR_TEXT, false);
		if (r.locked() && snapshot != null) {
			int needed = snapshot.reputation().hardQuestLevel();
			twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.locked", reputationName(needed)).getString(), px, y + 103, PANEL_W, COLOR_WARNING);
		} else if (r.request().taken() && !r.accepted()) {
			fitText(g, Component.translatable("screen.ak_trade_expansion.quest.cargo.carrying").getString(), px, y + 104, PANEL_W, COLOR_GRAY, false);
		}
	}

	private static final int COLOR_DEAL_BUY = 0xFF55FFFF;
	private static final int COLOR_DEAL_SELL = 0xFFFF88FF;

	/** I: nearby markets (with their deals, v0.24), or the goods of the chosen one. */
	private void extractBoard(GuiGraphicsExtractor g, int bx, int by, int mouseX, int mouseY) {
		if (board == null) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), bx + 4, by + 4, COLOR_WHITE);
			return;
		}
		BoardS2C.Entry entry = boardEntry();
		if (entry == null) {
			if (board.markets().isEmpty() && board.newsCount() == 0) {
				g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.board.none", board.radius()),
						bx + 4, by + 4, listW - 8, COLOR_WHITE, false);
				return;
			}
			BoardS2C.Entry hovered = null;
			int newsCount = board.newsCount();
			int eventCount = board.events().size();
			for (int row = 0; row < rows && scroll + row < newsCount + board.markets().size(); row++) {
				int rowY = by + row * ROW_H;
				boolean over = mouseX >= bx && mouseX < bx + listW && mouseY >= rowY && mouseY < rowY + ROW_H;
				if (scroll + row < newsCount) {
					if (scroll + row < eventCount) extractEventNews(g, board.events().get(scroll + row), bx, rowY, over, mouseX, mouseY);
					else extractNews(g, board.news().get(scroll + row - eventCount), bx, rowY, over, mouseX, mouseY);
					continue;
				}
				BoardS2C.Entry e = board.markets().get(scroll + row - newsCount);
				if (over) {
					hovered = e;
					g.fill(bx, rowY, bx + listW, rowY + ROW_H, 0xFF9B9B9B);
					if ((!e.trends().isEmpty() || e.route().isPresent()) && mouseX < bx + listW - SCROLLBAR_W) {
						List<Component> lines = new ArrayList<>();
						lines.add(e.title());
						e.route().ifPresent(r -> lines.add(routeLine(r)));
						for (MarketSnapshotS2C.TrendView t : e.trends()) lines.add(trendLine(t, false));
						g.setTooltipForNextFrame(font, wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
					}
				}
				// C-5 / C-6 (v1.06): a market on a trade route with this one: a signpost (road) or a rail (railway)
				int titleX = bx + 4;
				if (e.route().isPresent()) {
					g.item(new ItemStack(e.route().get().rail() ? net.minecraft.world.item.Items.RAIL
							: com.akf.tradeexpansion.registry.ModBlocks.SIGNPOST.asItem()), bx + 2, rowY + 1);
					titleX = bx + 20;
				}
				int y = rowY + 5;
				String where = Component.translatable("screen.ak_trade_expansion.board.where", direction(e.dx(), e.dz()),
						(int) Math.round(Math.sqrt((double) e.dx() * e.dx() + (double) e.dz() * e.dz()))).getString();
				int right = bx + listW - 8 - font.width(where);
				g.text(font, where, right, y, COLOR_GOLD);
				// Deal counts: cheaper to buy than here (cyan) / pays more than here (pink).
				long buyDeals = e.goods().stream().filter(gd -> gd.buyDeal() > 0).count();
				long sellDeals = e.goods().stream().filter(gd -> gd.sellDeal() > 0).count();
				int x = right - 4;
				if (sellDeals > 0) {
					String text = Component.translatable("screen.ak_trade_expansion.board.deal_sell_count", sellDeals).getString();
					x -= font.width(text);
					g.text(font, text, x, y, COLOR_DEAL_SELL);
					x -= 3;
				}
				if (buyDeals > 0) {
					String text = Component.translatable("screen.ak_trade_expansion.board.deal_buy_count", buyDeals).getString();
					x -= font.width(text);
					g.text(font, text, x, y, COLOR_DEAL_BUY);
					x -= 3;
				}
				g.text(font, font.plainSubstrByWidth(e.title().getString(), x - titleX), titleX, y, COLOR_WHITE);
			}
			extractDeals(g, hovered);
			return;
		}
		// The market's title in at most 2 lines: a third one would run into the legend below (long English titles such as
		// "... Village (Hamlet)"). What does not fit ends with "…".
		List<net.minecraft.util.FormattedCharSequence> titleLines = font.split(entry.title(), PANEL_W);
		for (int i = 0; i < Math.min(2, titleLines.size()); i++) {
			int lineY = topPos + 38 + i * font.lineHeight;
			if (i == 1 && titleLines.size() > 2) {
				StringBuilder first = new StringBuilder();
				titleLines.getFirst().accept((index, style, codePoint) -> {
					first.appendCodePoint(codePoint);
					return true;
				});
				String full = entry.title().getString();
				String rest = full.substring(Math.min(full.length(), first.length())).trim();
				g.text(font, font.plainSubstrByWidth(rest, PANEL_W - font.width("…")) + "…", leftPos + panelX, lineY, COLOR_TEXT, false);
			} else {
				g.text(font, titleLines.get(i), leftPos + panelX, lineY, COLOR_TEXT, false);
			}
		}
		extractBoardLegend(g, mouseX, mouseY);
		// Header line: goods / buy price (the player pays) / sell price (the player gets).
		g.fill(bx, by, bx + listW, by + BOARD_HEADER_H, COLOR_DARK);
		int headerY = by + 1;
		String buyHeader = Component.translatable("screen.ak_trade_expansion.board.header.buy").getString();
		String sellHeader = Component.translatable("screen.ak_trade_expansion.board.header.sell").getString();
		g.text(font, Component.translatable("screen.ak_trade_expansion.board.header.goods"), bx + 20, headerY, COLOR_WHITE);
		g.text(font, buyHeader, bx + 130 + wide - font.width(buyHeader), headerY, COLOR_GOLD);
		g.text(font, sellHeader, bx + listW - 8 - font.width(sellHeader), headerY, COLOR_GREEN);
		if (mouseX >= bx && mouseX < bx + listW && mouseY >= by && mouseY < by + BOARD_HEADER_H) {
			g.setTooltipForNextFrame(font, wrap(List.of(Component.translatable("screen.ak_trade_expansion.board.header.buy.tooltip"),
					Component.translatable("screen.ak_trade_expansion.board.header.sell.tooltip"))), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		List<BoardS2C.Good> goods = entry.goods();
		int goodsRows = (rows * ROW_H - BOARD_HEADER_H) / ROW_H;
		for (int row = 0; row < goodsRows && scroll + row < goods.size(); row++) {
			BoardS2C.Good good = goods.get(scroll + row);
			int y = by + BOARD_HEADER_H + row * ROW_H;
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(good.item()));
			g.item(stack, bx + 2, y + 1);
			fitText(g, stack.getHoverName().getString(), bx + 20, y + 5, 64 + wide, good.shortage() ? COLOR_ORANGE : COLOR_WHITE, true);
			String buy = good.buy() < 0 ? "-" : (good.buyDeal() > 0 ? "\u2193" : "") + CoinItem.formatCopper(good.buy());
			String sell = good.sell() < 0 ? "-" : (good.sellDeal() > 0 ? "\u2191" : "") + CoinItem.formatCopper(good.sell());
			g.text(font, buy, bx + 130 + wide - font.width(buy), y + 5, good.buyDeal() > 0 ? COLOR_DEAL_BUY : COLOR_GOLD);
			g.text(font, sell, bx + listW - 8 - font.width(sell), y + 5, good.sellDeal() > 0 ? COLOR_DEAL_SELL : COLOR_GREEN);
			if (mouseX >= bx && mouseX < bx + listW && mouseY >= y && mouseY < y + ROW_H && (good.buyDeal() > 0 || good.sellDeal() > 0)) {
				List<Component> lines = new ArrayList<>();
				lines.add(stack.getHoverName());
				if (good.buyDeal() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.board.deal_buy", good.buyDeal()));
				if (good.sellDeal() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.board.deal_sell", good.sellDeal()));
				g.setTooltipForNextFrame(font, wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
			}
		}
	}

	/** C-5 / C-6 (v1.06): the tooltip line of a market on a trade route with this one. */
	private static Component routeLine(BoardS2C.RouteView r) {
		if (!r.rail()) return Component.translatable("screen.ak_trade_expansion.board.route.road", r.percent()).withColor(COLOR_GREEN);
		return Component.translatable(r.fading() ? "screen.ak_trade_expansion.board.route.rail_fading" : "screen.ak_trade_expansion.board.route.rail",
				r.percent(), r.daysLeft()).withColor(r.fading() ? 0xFFFFFF55 : COLOR_GREEN);
	}

	/** Top of the board's legend and of the map button below it (relative to the panel). */
	private static final int BOARD_LEGEND_Y = 57;
	private static final int BOARD_MAP_BUTTON_Y = 104;

	/**
	 * The legend of the board's colors, in the lines above the map button: what does not fit (a narrow font, a long
	 * translation) ends with "…" and shows whole under the mouse.
	 */
	private void extractBoardLegend(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Component legend = Component.translatable("screen.ak_trade_expansion.board.columns");
		List<net.minecraft.util.FormattedCharSequence> lines = font.split(legend, PANEL_W);
		int maxLines = Math.max(1, (BOARD_MAP_BUTTON_Y - 2 - BOARD_LEGEND_Y) / font.lineHeight);
		int x = leftPos + panelX;
		int y = topPos + BOARD_LEGEND_Y;
		if (lines.size() <= maxLines) {
			for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), x, y + i * font.lineHeight, COLOR_DARK, false);
			return;
		}
		String rest = legend.getString();
		for (int i = 0; i < maxLines - 1; i++) {
			StringBuilder line = new StringBuilder();
			lines.get(i).accept((index, style, codePoint) -> {
				line.appendCodePoint(codePoint);
				return true;
			});
			g.text(font, lines.get(i), x, y + i * font.lineHeight, COLOR_DARK, false);
			int at = rest.indexOf(line.toString().strip());
			if (at >= 0) rest = rest.substring(at + line.toString().strip().length()).strip();
		}
		g.text(font, font.plainSubstrByWidth(rest, PANEL_W - font.width("…")) + "…", x, y + (maxLines - 1) * font.lineHeight, COLOR_DARK, false);
		if (mouseX >= x && mouseX < x + PANEL_W && mouseY >= y && mouseY < y + maxLines * font.lineHeight) {
			g.setTooltipForNextFrame(font, wrap(List.of(legend)), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	private static final int COLOR_NEWS_BG = 0xFF4A4A5A;

	/** V-5: one news row of the board (a market event, running or forecast). */
	private void extractEventNews(GuiGraphicsExtractor g, BoardS2C.EventNews n, int bx, int rowY, boolean over, int mouseX, int mouseY) {
		g.fill(bx, rowY, bx + listW, rowY + ROW_H, over ? 0xFF6A6A7A : COLOR_NEWS_BG);
		if (!n.items().isEmpty()) g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(n.items().getFirst())), bx + 2, rowY + 1);
		int y = rowY + 5;
		String where = n.dx() == 0 && n.dz() == 0 ? Component.translatable("screen.ak_trade_expansion.board.news.here").getString()
				: Component.translatable("screen.ak_trade_expansion.board.where", direction(n.dx(), n.dz()),
						(int) Math.round(Math.sqrt((double) n.dx() * n.dx() + (double) n.dz() * n.dz()))).getString();
		Component when = n.forecast() ? Component.translatable("screen.ak_trade_expansion.board.event.tomorrow") : daysLeftText(n.daysLeft());
		String right = where + " " + when.getString();
		int rx = bx + listW - 8 - font.width(right);
		g.text(font, right, rx, y, COLOR_GOLD);
		String key = "screen.ak_trade_expansion.board.event." + (n.forecast() ? "forecast." : "") + (n.raises() ? "up" : "down");
		Component text = Component.translatable(key, com.akf.tradeexpansion.data.MarketEvents.name(n.event()), n.goods());
		fitText(g, text.getString(), bx + 20, y, rx - bx - 24, n.raises() ? 0xFFFF8080 : 0xFF80FF80, true);
		if (over && mouseX < bx + listW - SCROLLBAR_W) {
			String eventKey = com.akf.tradeexpansion.data.MarketEvents.key(n.event());
			List<Component> lines = new ArrayList<>();
			lines.add(com.akf.tradeexpansion.data.MarketEvents.name(n.event()).copy().withColor(n.raises() ? COLOR_RED : COLOR_GREEN));
			lines.add(Component.translatable(eventKey + (n.forecast() ? ".forecast" : ".desc"), n.market()));
			lines.add(n.forecast() ? Component.translatable("screen.ak_trade_expansion.board.event.tooltip.forecast", n.daysLeft(), multiplier(n.multiplier()))
					: Component.translatable("screen.ak_trade_expansion.board.event.tooltip.multiplier", multiplier(n.multiplier()), daysLeftText(n.daysLeft())));
			lines.add(Component.translatable("screen.ak_trade_expansion.board.event.tooltip.ramp").withColor(COLOR_GRAY));
			if (n.felt()) lines.add(Component.translatable(n.forecast() ? "screen.ak_trade_expansion.board.event.felt_forecast"
					: "screen.ak_trade_expansion.board.event.felt").withColor(COLOR_GOLD));
			if (board.markets().stream().anyMatch(e -> e.id() == n.marketId())) {
				lines.add(Component.translatable("screen.ak_trade_expansion.board.news.open").withColor(COLOR_GRAY));
			}
			g.setTooltipForNextFrame(font, wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** O-5: one news row of the board (a rival campaign). */
	private void extractNews(GuiGraphicsExtractor g, BoardS2C.News n, int bx, int rowY, boolean over, int mouseX, int mouseY) {
		g.fill(bx, rowY, bx + listW, rowY + ROW_H, over ? 0xFF6A6A7A : COLOR_NEWS_BG);
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(n.item()));
		g.item(stack, bx + 2, rowY + 1);
		int y = rowY + 5;
		String where = n.dx() == 0 && n.dz() == 0 ? Component.translatable("screen.ak_trade_expansion.board.news.here").getString()
				: Component.translatable("screen.ak_trade_expansion.board.where", direction(n.dx(), n.dz()),
						(int) Math.round(Math.sqrt((double) n.dx() * n.dx() + (double) n.dz() * n.dz()))).getString();
		String right = where + " " + daysLeftText(n.daysLeft()).getString();
		int rx = bx + listW - 8 - font.width(right);
		g.text(font, right, rx, y, COLOR_GOLD);
		Component text = Component.translatable(n.buying() ? "screen.ak_trade_expansion.board.news.buying" : "screen.ak_trade_expansion.board.news.selling",
				com.akf.tradeexpansion.data.RivalGuilds.name(n.guild()), stack.getHoverName());
		fitText(g, text.getString(), bx + 20, y, rx - bx - 24, n.buying() ? 0xFFFF8080 : 0xFF80FF80, true);
		if (over && mouseX < bx + listW - SCROLLBAR_W) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.translatable(n.buying() ? "screen.ak_trade_expansion.board.news.tooltip.buying" : "screen.ak_trade_expansion.board.news.tooltip.selling",
					com.akf.tradeexpansion.data.RivalGuilds.name(n.guild()), n.market(), stack.getHoverName(), daysLeftText(n.daysLeft())));
			if (n.felt()) lines.add(Component.translatable("screen.ak_trade_expansion.board.news.felt").withColor(COLOR_GOLD));
			if (board.markets().stream().anyMatch(e -> e.id() == n.marketId())) {
				lines.add(Component.translatable("screen.ak_trade_expansion.board.news.open").withColor(COLOR_GRAY));
			}
			g.setTooltipForNextFrame(font, wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** I (v0.24): the best deals (2 each) of the market under the mouse, in the right panel. */
	private void extractDeals(GuiGraphicsExtractor g, BoardS2C.Entry entry) {
		int px = leftPos + panelX;
		int y = topPos + 38;
		if (entry == null) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.board.deal_hint"), px, y, PANEL_W, COLOR_DARK, false);
			return;
		}
		List<BoardS2C.Good> cheap = entry.goods().stream().filter(gd -> gd.buyDeal() > 0)
				.sorted(java.util.Comparator.comparingInt(BoardS2C.Good::buyDeal).reversed()).limit(2).toList();
		List<BoardS2C.Good> dear = entry.goods().stream().filter(gd -> gd.sellDeal() > 0)
				.sorted(java.util.Comparator.comparingInt(BoardS2C.Good::sellDeal).reversed()).limit(2).toList();
		if (cheap.isEmpty() && dear.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.board.deal_none"), px, y, PANEL_W, COLOR_DARK, false);
			return;
		}
		g.text(font, Component.translatable("screen.ak_trade_expansion.board.deal_buy_title"), px, y, 0xFF1F6F7F, false);
		y = extractDealLines(g, cheap, true, px, y + 10);
		g.text(font, Component.translatable("screen.ak_trade_expansion.board.deal_sell_title"), px, y + 2, 0xFF8F2F7F, false);
		extractDealLines(g, dear, false, px, y + 12);
	}

	private int extractDealLines(GuiGraphicsExtractor g, List<BoardS2C.Good> goods, boolean buy, int px, int y) {
		if (goods.isEmpty()) {
			g.text(font, "-", px + 2, y + 4, COLOR_DARK, false);
			return y + 16;
		}
		for (BoardS2C.Good good : goods) {
			g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(good.item())), px, y);
			String text = buy ? "-" + good.buyDeal() + "%" : "+" + good.sellDeal() + "%";
			g.text(font, text, px + 18, y + 4, buy ? 0xFF1F6F7F : 0xFF8F2F7F, false);
			y += 16;
		}
		return y;
	}

	private static String direction(int dx, int dz) {
		return Directions.of(dx, dz);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		// Title, then (M) the player's reputation right after it: "市場名（町）│ 評判：常連". The right end stays free for
		// buttons other mods add there; a long title shrinks so the reputation always shows.
		int room = imageWidth - 16 - TITLE_RIGHT_RESERVE;
		Player viewer = player();
		if (viewer != null && TradeExpansionConfig.get().client.balancePosition == TradeExpansionConfig.BalancePosition.TOP_RIGHT) {
			// The balance takes the right end of the title row: the title and the reputation stop before it.
			room = imageWidth - 16 - font.width(topRightBalance(viewer)) - 8;
		}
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
		if (!sellAllOpen && trendText != null && trendPosition == TradeExpansionConfig.TrendPosition.STATUS_ROW) {
			int tx = imageWidth - 8 - font.width(trendText);
			extractTrendLabel(g, trendText, tx, statusY, mx, my, mouseX, mouseY);
			statusRoom = tx - 8 - 6;
		}
		if (!sellAllOpen) g.text(font, font.plainSubstrByWidth(status.getString(), statusRoom), 8, statusY,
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
		super.extractRenderState(g);
		if (!tradeTab() || snapshot == null || sellAllOpen) return;
		int rx = leftPos + LIST_X;
		int ry = topPos + LIST_Y;
		if (mouseX < rx + 18 || mouseX >= rx + listW - SCROLLBAR_W || mouseY < ry || mouseY >= ry + rows * ROW_H) return;
		int index = scroll + (mouseY - ry) / ROW_H;
		List<GoodView> goods = visibleGoods();
		if (index >= goods.size()) return;
		List<Component> tooltip = rowTooltip(goods.get(index));
		if (tooltip.isEmpty()) {
			extractGraph(g, goods.get(index), mouseX + 10, mouseY + 6);
		} else if (mouseX - 10 - GRAPH_W >= 4) {
			// The tooltip is right of the cursor: the graph goes to the left.
			extractGraph(g, goods.get(index), mouseX - 10 - GRAPH_W, mouseY + 6);
		} else {
			// No room on the left (a small screen): below the tooltip, or above it when that does not fit (16-11).
			int lines = wrap(tooltip).size();
			int tipTop = tooltipY(mouseY) - 12 - 4;
			int tipBottom = tooltipY(mouseY) - 12 + lines * 10 + 2 + 4;
			int gy = tipBottom + 2 + GRAPH_H + 4 <= height ? tipBottom + 2 : Math.max(4, tipTop - 2 - GRAPH_H);
			extractGraph(g, goods.get(index), mouseX + 12, gy);
		}
	}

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
