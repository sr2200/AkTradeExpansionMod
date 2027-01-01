package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.ConfigManager;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.menu.MarketLayout;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.mixin.client.AbstractContainerScreenAccessor;
import com.akf.tradeexpansion.network.AccountS2C;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.DevelopmentResultS2C;
import com.akf.tradeexpansion.network.ExchangeResultS2C;
import com.akf.tradeexpansion.network.LotteryS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.MintResultS2C;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.network.TradeResultS2C;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static com.akf.tradeexpansion.client.MarketTooltips.*;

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
	static final int COLOR_WARNING = 0xFFA02020;
	/**
	 * A-4 (v1.56): the "?" (help) button; v1.64: in the bottom right corner, right of the hotbar (free whatever
	 * client.balancePosition is: the balance column ends above the hotbar), so it does not look like the sell slot's;
	 * right of the sell slot (v1.56) when the screen is too narrow. The top right of the title row is where other mods
	 * add their buttons (it was there in v1.55).
	 */
	static final int HELP_SIZE = 12;
	static final int SCROLLBAR_W = 6;
	private static final int COLOR_SCROLL_TRACK = 0xFF2B2B2B;
	private static final int COLOR_SCROLL_THUMB = 0xFFC6C6C6;
	/** "Sell all" confirmation: over the list and the right panel (A-4, v0.32). */
	static final int SELL_ALL_X = 8;
	static final int SELL_ALL_Y = 18;

	enum Tab {
		BUY("buy"), SELL("sell"), BANK("bank"), BOARD("board"), QUEST("quest"), EXCHANGE("exchange"), TOWN("town"), STAFF("staff"), COMPANY("company");

		final String key;

		Tab(String key) {
			this.key = key;
		}
	}

	MarketSnapshotS2C snapshot;
	Tab tab = Tab.BUY;
	int scroll;
	boolean pending;
	Component status = Component.empty();
	int statusColor = COLOR_TEXT;
	/** Latest bank balance / card validity from the server (E-7 / E-8); {@code null} until received. */
	AccountS2C account;
	private boolean payByCard = true;
	/** Sell slot (A-4 操作2): last item seen there, to auto-select its good once. */
	private ItemStack lastSellSlot = ItemStack.EMPTY;

	private final Map<Tab, Button> tabButtons = new HashMap<>();
	private Button paymentButton;

	/** Which scrollbar thumb is being dragged (A-4, v0.33.1). */
	enum Drag { NONE, LIST, SELL_ALL }

	Drag dragging = Drag.NONE;
	private double dragOffset;
	/** A-4: the buy and sell tabs (first of the tabs: the tests look a field up in this order). */
	final TradeTab tradeTab = new TradeTab(this);
	final ExchangeTab exchangeTab = new ExchangeTab(this);
	/** A-4 (v0.32): the "sell all" confirmation. */
	final SellAllBox sellAllBox = new SellAllBox(this);
	final MarketTooltips tooltips = new MarketTooltips(this);
	private final MarketTitleRow titleRow = new MarketTitleRow(this);
	/** Q (v0.48): the staff tab (its own widgets and drawing). */
	private final StaffTab staffTab = new StaffTab(this);
	/** AF (v1.99; v2.04: a tab of its own). */
	private final CompanyTab companyTab = new CompanyTab(this);
	private final TownTab townTab = new TownTab(this);
	private final BankTab bankTab = new BankTab(this);
	private final BoardTab boardTab = new BoardTab(this);
	private final QuestTab questTab = new QuestTab(this);
	/** A-4 (v1.55): the "how to play" help, over the list and the right panel. */
	final HelpPanel help = new HelpPanel(this, c -> !(c.id().equals("town") && snapshot != null && !townAvailable())
			&& !(c.id().equals("staff") && snapshot != null && !staffAvailable()) && !(c.id().equals("company") && !companyAvailable()));
	private Button helpButton;
	/** Visibility of the screen's other widgets when the help opened, given back when it closes. */
	private final Map<net.minecraft.client.gui.components.AbstractWidget, Boolean> hiddenByHelp = new HashMap<>();

	/**
	 * A-4 (v0.33): sizes from the layout the menu was made with (fits the window when the screen opened). v0.77: made
	 * smaller when the window no longer fits it ({@link #fitWindow}).
	 */
	MarketLayout layout;
	int listW;
	int rows;
	int panelX;
	/** Extra width of the list over the base 200: added to the name columns. */
	int wide;

	public MarketScreen(MarketMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, menu.layout().width(), menu.layout().height());
		applyLayout(menu.layout());
		this.snapshot = ClientMarketCache.get(menu.marketId());
		if (snapshot != null) tradeTab.recordBaseline(snapshot);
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
		sellAllBox.applyLayout(l);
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

		tradeTab.init(b -> addRenderableWidget(b), x, y, panelX);
		exchangeTab.init(b -> addRenderableWidget(b), x, y, panelX); // E-3, N-4
		townTab.init(b -> addRenderableWidget(b), x, y, panelX); // N-6
		sellAllBox.init(b -> addRenderableWidget(b), x, y, panelX);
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
		help.init(b -> addRenderableWidget(b), x + SELL_ALL_X, y + SELL_ALL_Y, sellAllBox.sellAllW, sellAllBox.sellAllH);
		updateButtons();
	}

	// ---- help (A-4, v1.55) ----

	private void openHelp() {
		if (help.isOpen() || sellAllBox.isOpen()) return;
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
	static void saveClientSettings(Consumer<TradeExpansionConfig.Client> change) {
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

	int imageW() {
		return imageWidth;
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
		tradeTab.recordBaseline(newSnapshot);
		sellAllBox.reprice(); // latest prices while the confirmation is open
		updateButtons();
	}

	public void onResult(TradeResultS2C result) {
		pending = false;
		if (sellAllBox.onResult(result)) {
			updateButtons();
			return;
		}
		if (result.result() == TradeResult.SUCCESS) {
			GoodView view = tradeTab.selectedView();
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

	boolean tradeTab() {
		return tab == Tab.BUY || tab == Tab.SELL;
	}

	private boolean bankAvailable() {
		return snapshot != null && (snapshot.level() >= TradeExpansionConfig.get().bank.minMarketLevel || snapshot.development().bank()); // N-4
	}

	/** Card payment is used when chosen and a valid card is carried (E-8). */
	boolean useCard() {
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
		tradeTab.reset();
		questTab.reset();
		townTab.reset();
		if (newTab == Tab.BOARD) boardTab.open();
		if (newTab == Tab.STAFF) {
			staffOpened = true;
			staffTab.open();
		}
		if (newTab == Tab.COMPANY) companyTab.open();
		updateButtons();
	}

	public void onMintResult(MintResultS2C result) {
		boolean ok = result.result() == TradeResult.SUCCESS;
		setStatus(ok ? Component.translatable("screen.ak_trade_expansion.mint.done", CoinItem.formatCopper(result.value()))
				: Component.translatable(result.result().translationKey()), ok);
	}

	/** Number of rows of the current list (for scrolling). */
	private int rowCount() {
		return switch (tab) {
			case BUY, SELL -> tradeTab.visibleGoods().size();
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

	void updateButtons() {
		if (tradeTab.confirmButton == null) return;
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
		tradeTab.updateButtons(tradeTab());
		bankTab.updateButtons(tab == Tab.BANK);
		exchangeTab.updateButtons(tab == Tab.EXCHANGE);
		townTab.updateButtons(tab == Tab.TOWN);

		questTab.updateButtons(tab == Tab.QUEST);
		boardTab.updateButtons(tab == Tab.BOARD);
		sellAllBox.updateButtons(tab == Tab.SELL);
		if (sellAllBox.isOpen()) {
			// The confirmation covers the list and the right panel: only its own buttons work.
			tradeTab.hide();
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
		companyTab.updateButtons(tab == Tab.COMPANY && !sellAllBox.isOpen()); // AF
		staffTab.updateButtons(tab == Tab.STAFF && !sellAllBox.isOpen());
		if (helpButton != null) helpButton.setVisible(!sellAllBox.isOpen() && !help.isOpen());
		help.updateButtons();
		if (help.isOpen()) {
			// The help covers the list and the right panel: only its own button works (the inventory still does).
			for (var child : children()) {
				if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && !help.widgets().contains(widget)) widget.setVisible(false);
			}
		}
	}

	// ---- sell all (A-4, v0.32) ----

	@Override
	protected void containerTick() {
		super.containerTick();
		tradeTab.tick();
		autoSelectFromSellSlot();
		staffTab.tick(tab == Tab.STAFF);
		companyTab.tick(tab == Tab.COMPANY);
		sellAllBox.tick();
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
			if (view.sell() && tradeTab.sellMatch(view).accepts(inSlot)) {
				if (tab != Tab.SELL) setTab(Tab.SELL);
				tradeTab.choose(view.goods(), Math.clamp(PriceModel.units(inSlot.getCount(), view.unit()), 1, TradeExpansionConfig.get().trade.maxPerTransaction));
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
		int sellScroll = clickScrollbar(sellAllBox.sellAllScrollbar(), sellAllBox.sellAllScroll, event.x(), event.y(), true);
		if (sellScroll >= 0) {
			sellAllBox.sellAllScroll = sellScroll;
			return true;
		}
		if (sellAllBox.isOpen()) {
			if (sellAllBox.click(event.x(), event.y())) return true;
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
				case BUY, SELL -> tradeTab.clickRow(index);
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
		if (sellAllBox.isOpen()) {
			sellAllBox.scroll(scrollY);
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
			case EXCHANGE -> exchangeTab.extract(g, lx, ly);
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
				tradeTab.extract(g, lx, ly, x + panelX, y, mouseX, mouseY);
			}
		}
		extractScrollbar(g, listScrollbar(), scroll, dragging == Drag.LIST);
		if (sellAllBox.isOpen()) sellAllBox.extractSellAll(g, mouseX, mouseY);
	}

	/** The item in the sell slot is a good of this market that it does not take right now (stock at Scap). */
	private boolean sellSlotNotBuying() {
		ItemStack inSlot = menu.sellSlotItem();
		if (inSlot.isEmpty() || snapshot == null) return false;
		for (GoodView view : snapshot.goods()) {
			if (view.sell() && tradeTab.sellMatch(view).accepts(inSlot)) {
				return PriceModel.sellCapacity(view.params(), currentState(view)) < 1;
			}
		}
		return false;
	}

	// ---- scrollbars (A-4, v0.33.1) ----

	/** Scrollable area: where its bar is (screen coordinates) and how far it can scroll. */
	record Scrollbar(int x, int y, int h, int total, int visible) {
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
		if (tab == Tab.STAFF && staffTab.summaryOverflows() && !sellAllBox.isOpen()) { // v0.77: the hiring setup page, by line
			return new Scrollbar(leftPos + LIST_X + listW - SCROLLBAR_W, topPos + LIST_Y, rows * ROW_H, staffTab.summaryTotal(), staffTab.summaryVisible());
		}
		if (!(tradeTab() || tab == Tab.QUEST || tab == Tab.BOARD || tab == Tab.COMPANY || tab == Tab.STAFF && staffTab.scrollable()) || sellAllBox.isOpen()) return null;
		return new Scrollbar(leftPos + LIST_X + listW - SCROLLBAR_W, topPos + LIST_Y, rows * ROW_H, rowCount(), rows);
	}

	/** Track always; the thumb only when there is more than fits. */
	static void extractScrollbar(GuiGraphicsExtractor g, Scrollbar bar, int scrollPos, boolean active) {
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
		if (dragging == Drag.SELL_ALL && sellAllBox.sellAllScrollbar() != null) {
			sellAllBox.sellAllScroll = sellAllBox.sellAllScrollbar().scrollAt(event.y() - dragOffset);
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

	/**
	 * Draws {@code text} within {@code maxWidth}: as is when it fits, otherwise shrunk (down to {@link #MIN_TEXT_SCALE},
	 * vertically centered on the normal line), and cut with "…" only when even that is too wide.
	 */
	void fit(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color, boolean shadow) {
		fit(g, text, x, y, maxWidth, color, shadow, MIN_TEXT_SCALE);
	}

	/** As {@link #fit}, but shrunk down to {@code minScale} before it is cut. */
	void fit(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color, boolean shadow, float minScale) {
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

	static String direction(int dx, int dz) {
		return Directions.of(dx, dz);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g) {
		titleRow.extractTitleRow(g);
	}

	/** Price graph of the hovered good (A-4, Q17), drawn above everything else. */
	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		tradeTab.startFrame();
		super.extractRenderState(g);
		tradeTab.extractHoverGraph(g, mouseX, mouseY);
	}
}
