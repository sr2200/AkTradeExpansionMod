package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.ExplorerMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.core.StockMath;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.network.StocksS2C;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.staff.Explorers;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The staff tab of the trade screen (design Q, v0.48): the player's employees (all markets), hiring a carrier (good →
 * destination → settings) or a clerk (good → settings), and the selected employee's purse, goods and settings.
 * All changes are made by the server ({@link StaffRequestC2S}); the list is asked for again every few seconds.
 */
final class StaffTab {
	private static final int PANEL_W = 78;
	private static final int ROW_H = 18;
	private static final int LINE_H = 10;
	private static final int SCROLLBAR_W = 6; // as MarketScreen's
	private static final int COLOR_TEXT = 0xFF404040;
	private static final int COLOR_DARK = 0xFF555555;
	private static final int COLOR_WHITE = 0xFFFFFFFF;
	private static final int COLOR_GRAY = 0xFFA0A0A0;
	private static final int COLOR_RED = 0xFFFF5555;
	private static final int COLOR_GREEN = 0xFF55FF55;
	private static final int COLOR_GOLD = 0xFFFFD700;
	private static final int COLOR_ORANGE = 0xFFFFAA33;
	private static final int COLOR_WARNING = 0xFFA02020;
	private static final int COLOR_OK = 0xFF207020;
	private static final int COLOR_SELECTED = 0xFF6F6F9F;
	private static final int COLOR_HOVER = 0xFF9B9B9B;
	/** Ticks between list requests while the tab is open. */
	private static final int REFRESH_TICKS = 100;
	/** v1.68: while the server looks for the sites near this market. */
	private static final int SEARCH_REFRESH_TICKS = 15;

	/** Roles and phases / statuses by ordinal (as {@code Employee}). */
	private static final int CARRIER = 0;
	private static final int CLERK = 1;
	/** v1.61 (Q-7). */
	private static final int EXPLORER = 2;
	private static final String[] STATUSES = {"working", "wait_price", "wait_stock", "wait_funds", "wait_sell", "not_dealt", "unpaid", "paused",
			"sold_out", "resting", "quit", "home_gone", "no_margin", "market_busy", "wait_special", "finds_full", "no_site", "wait_shares"};
	private static final int PHASE_HOME = 0;
	private static final int PHASE_OUTBOUND = 1;
	private static final int PHASE_AWAY = 2;
	private static final int PHASE_RETURNING = 3;
	private static final int PHASE_QUIT = 4;

	/**
	 * v1.11: ORDERS (a clerk's orders), PICK_ORDER (a good to order), ORDER_SETUP (its count and highest price).
	 * Y-6 (v1.77): PICK_SHARE (a guild), SHARE_SETUP (shares and the price waited for).
	 */
	private enum Mode { LIST, PICK_GOODS, PICK_DESTINATION, SETUP, ORDERS, PICK_ORDER, ORDER_SETUP, PICK_SHARE, SHARE_SETUP, FIGURE }

	private final MarketScreen screen;
	private StaffS2C data;
	private Mode mode = Mode.LIST;
	/** Selected employee id on the list, or -1. */
	private int selected = -1;
	/** Hiring: carrier (true) or clerk; the good and the destination chosen so far. Editing: {@link #editing} &gt;= 0. */
	private boolean hiringCarrier;
	/** v1.61: hiring (or changing) an explorer: {@link #goods} is the site. */
	private boolean hiringExplorer;
	private Identifier goods;
	private StaffS2C.Destination destination;
	private int editing = -1;
	/** v0.48.3: the employee whose good / destination is being chosen again, or -1 (a new hire). */
	private int changing = -1;
	/** Destinations of {@link #destinationGoods} from the server ({@code null} while asked for). */
	private List<StaffS2C.Destination> destinations;
	private Identifier destinationGoods;
	/** v0.48.1: recommendations of every good here ({@code null} while asked for). */
	private List<StaffS2C.CarrierHint> carrierHints;
	private List<StaffS2C.ClerkHint> clerkHints;
	/** Setup values: units per trip (carrier) or left with the clerk, highest buy price, lowest sell price. */
	private int quantity;
	private long buyLimit;
	private long sellLimit;
	private int refresh;
	private boolean pending;
	/** v1.11: the clerk whose orders are shown, and the goods it could be given orders for ({@code null} while asked for). */
	private int orderClerk = -1;
	private List<StaffS2C.OrderGood> orderGoods;
	/** v1.11: the order being set up is one the clerk has (changed or cancelled), not a new one. */
	private boolean orderExists;
	/** Y-6 (v1.77): the share order being set up sells ({@link #goods} is the guild, {@link #buyLimit} the price waited for). */
	private boolean shareSell;

	private final List<Button> listButtons = new ArrayList<>();
	private Button hireCarrierButton;
	private Button hireClerkButton;
	private Button hireExplorerButton;
	private Button depositSmallButton;
	private Button depositLargeButton;
	private Button withdrawButton;
	private Button configureButton;
	private Button depositItemsButton;
	private Button withdrawItemsButton;
	private Button pauseButton;
	private Button changeButton;
	/** v0.83: a carrier of one good becomes おまかせ (same destination and load). */
	private Button autoButton;
	private Button dismissButton;
	/** v1.11: a clerk's orders of today's specials. */
	private Button ordersButton;
	private Button backButton;
	private Button confirmButton;
	/** Setup spinners: [row][0 = minus, 1 = plus]. */
	private final Button[][] spinners = new Button[3][2];
	/** v1.12 (Q-6): the small button by the employee's name that opens the page of its villager, and that page's buttons. */
	private Button figureButton;
	private Button hideButton;
	private Button standButton;
	private Button standAutoButton;
	/** v1.12: the employee whose villager is shown on the FIGURE page, or -1. */
	private int figureId = -1;

	StaffTab(MarketScreen screen) {
		this.screen = screen;
	}

	// ---- widgets ----

	void init(UnaryOperator<Button> add, int x, int y, int panelX) {
		listButtons.clear();
		int px = x + panelX;
		hireCarrierButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.staff.hire.carrier"), b -> startHire(CARRIER))
				.bounds(px, y + 90, PANEL_W, 14).build());
		hireClerkButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.staff.hire.clerk"), b -> startHire(CLERK))
				.bounds(px, y + 106, PANEL_W, 14).build());
		hireExplorerButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.staff.hire.explorer"), b -> startHire(EXPLORER))
				.bounds(px, y + 122, PANEL_W, 14).build());
		depositSmallButton = add.apply(FittedButton.create(Component.literal("+100c"), b -> deposit(100), px, y + 80, 38, 14));
		depositLargeButton = add.apply(FittedButton.create(Component.literal("+1,000c"), b -> deposit(1000), px + 40, y + 80, 38, 14));
		withdrawButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.withdraw"), b -> send(StaffRequestC2S.Action.WITHDRAW_MONEY, 0), px, y + 95, 38, 14));
		configureButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.configure"), b -> startEdit(), px + 40, y + 95, 38, 14));
		depositItemsButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.deposit_items"), b -> depositItems(), px, y + 110, 38, 14));
		withdrawItemsButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.withdraw_items"), b -> send(StaffRequestC2S.Action.WITHDRAW_ITEMS, 0), px + 40, y + 110, 38, 14));
		pauseButton = add.apply(FittedButton.create(Component.empty(), b -> send(StaffRequestC2S.Action.PAUSE, 0), px, y + 125, 38, 14));
		changeButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.change"), b -> startChange(), px + 40, y + 125, 38, 14));
		autoButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.to_auto"), b -> switchToAuto(), px, y + 110, 38, 14));
		// Fitted: next to "orders" it is only 38 px wide ("解雇する" needs 36 + 4)
		dismissButton = add.apply(FittedButton.create(Component.empty(), b -> send(StaffRequestC2S.Action.DISMISS, 0), px, y + 140, PANEL_W, 14));
		ordersButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.orders"), b -> openOrders(), px + 40, y + 140, 38, 14));
		figureButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.figure"), b -> openFigure(), px + PANEL_W - 16, y + 33, 16, 14));
		hideButton = add.apply(Button.builder(Component.empty(), b -> sendFigure(StaffRequestC2S.Action.HIDE, figureView() != null && !figureView().hidden() ? 1 : 0))
				.bounds(px, y + 60, PANEL_W, 14).build());
		standButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.staff.figure.stand"), b -> sendFigure(StaffRequestC2S.Action.STAND, 1))
				.bounds(px, y + 78, PANEL_W, 14).build());
		standAutoButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.staff.figure.auto"), b -> sendFigure(StaffRequestC2S.Action.STAND, 0))
				.bounds(px, y + 96, PANEL_W, 14).build());
		backButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.staff.back"), b -> back())
				.bounds(px, y + 137, PANEL_W, 14).build());
		confirmButton = add.apply(Button.builder(Component.empty(), b -> confirm()).bounds(px, y + 121, PANEL_W, 14).build());
		for (int row = 0; row < spinners.length; row++) {
			int r = row;
			spinners[row][0] = add.apply(Button.builder(Component.literal("-"), b -> spin(r, -1)).bounds(px, y + 45 + row * 26, 14, 14).build());
			spinners[row][1] = add.apply(Button.builder(Component.literal("+"), b -> spin(r, 1)).bounds(px + 64, y + 45 + row * 26, 14, 14).build());
		}
		listButtons.addAll(List.of(depositSmallButton, depositLargeButton, withdrawButton, configureButton, depositItemsButton, withdrawItemsButton,
				pauseButton, changeButton, autoButton, dismissButton, ordersButton, figureButton));
	}

	/** v1.91: with a carrier hired already, also that another one earns more from a village away from it (design Q-5). */
	private Component carrierTooltip() {
		MutableComponent text = Component.translatable("screen.ak_trade_expansion.staff.hire.carrier.tooltip",
				CoinItem.formatCopper(data.info().carrierFee()), percent(data.info().commission()));
		if (data.staff().stream().anyMatch(v -> v.role() == CARRIER && v.phase() != PHASE_QUIT)) {
			text.append("\n").append(Component.translatable("screen.ak_trade_expansion.staff.hire.carrier.second"));
		}
		return text;
	}

	void updateButtons(boolean shown) {
		if (confirmButton == null) return;
		StaffS2C.View view = shown && mode == Mode.LIST ? selectedView() : null;
		boolean list = shown && mode == Mode.LIST;
		boolean canHire = data != null && data.info().enabled() && hireBlocker() == null;
		hireCarrierButton.setVisible(list && view == null);
		hireClerkButton.setVisible(list && view == null);
		hireExplorerButton.setVisible(list && view == null);
		hireCarrierButton.active = canHire && !pending && data != null && !data.carrierGoods().isEmpty();
		hireClerkButton.active = canHire && !pending && data != null && !data.clerkGoods().isEmpty();
		hireExplorerButton.active = canHire && !pending && data != null && !data.sites().isEmpty();
		if (data != null) {
			Component blocker = hireBlocker();
			hireCarrierButton.setTooltip(Tooltip.create(blocker != null ? blocker : carrierTooltip()));
			hireClerkButton.setTooltip(Tooltip.create(blocker != null ? blocker : Component.translatable("screen.ak_trade_expansion.staff.hire.clerk.tooltip",
					CoinItem.formatCopper(data.info().clerkFee()), percent(data.info().clerkCommission()))));
			hireExplorerButton.setTooltip(Tooltip.create(blocker != null ? blocker : Component.translatable("screen.ak_trade_expansion.staff.hire.explorer.tooltip",
					CoinItem.formatCopper(data.info().explorerFee()))));
		}
		for (Button b : listButtons) b.setVisible(false);
		if (view != null) {
			boolean quit = view.phase() == PHASE_QUIT;
			boolean home = view.atHome();
			boolean carrier = view.role() == CARRIER;
			boolean explorer = view.role() == EXPLORER; // v1.61
			boolean carrierHome = view.role() == CLERK || view.phase() == PHASE_HOME || quit; // a carrier or explorer at home
			depositSmallButton.setVisible(home && !quit);
			depositLargeButton.setVisible(home && !quit);
			withdrawButton.setVisible(home);
			configureButton.setVisible(home && !quit && !explorer);
			depositItemsButton.setVisible(home && !quit && (view.role() == CLERK || explorer && data.info().explorerMaxFood() > 0));
			withdrawItemsButton.setVisible(home && (view.role() == CLERK || view.stock() > 0 || view.returnItems() > 0 || view.boughtItems() > 0 || view.food() > 0));
			pauseButton.setVisible(!quit);
			changeButton.setVisible(home && !quit);
			changeButton.active = !pending && carrierHome;
			autoButton.setVisible(home && !quit && carrier && !view.auto()); // v0.83 (the clerk's "deposit" place)
			autoButton.active = !pending && carrierHome;
			autoButton.setTooltip(Tooltip.create(Component.translatable(carrierHome ? "screen.ak_trade_expansion.staff.to_auto.tooltip"
					: "trade.ak_trade_expansion.result.staff_away")));
			changeButton.setTooltip(Tooltip.create(Component.translatable(carrierHome ? "screen.ak_trade_expansion.staff.change.tooltip"
					: "trade.ak_trade_expansion.result.staff_away")));
			dismissButton.setVisible(home);
			figureButton.setVisible(home && !quit); // v1.12
			figureButton.active = !pending;
			figureButton.setTooltip(Tooltip.create(Component.translatable("screen.ak_trade_expansion.staff.figure.tooltip")));
			// v1.11: a clerk's orders share the row with "dismiss"
			boolean orders = home && !quit && view.role() == CLERK && (data.info().clerkOrders() > 0 || data.info().shareOrders() > 0 || orderCount(view) > 0);
			ordersButton.setVisible(orders);
			ordersButton.active = !pending;
			ordersButton.setMessage(orderCount(view) == 0 ? Component.translatable("screen.ak_trade_expansion.staff.orders")
					: Component.translatable("screen.ak_trade_expansion.staff.orders.count", orderCount(view)));
			ordersButton.setTooltip(Tooltip.create(Component.translatable(data.info().shareOrders() > 0 ? "screen.ak_trade_expansion.staff.orders.tooltip.shares"
					: "screen.ak_trade_expansion.staff.orders.tooltip")));
			dismissButton.setWidth(orders ? 38 : PANEL_W);
			withdrawButton.active = !pending && view.purse() > 0;
			withdrawItemsButton.active = !pending && (view.stock() > 0 || view.returnItems() > 0 || view.boughtItems() > 0 || view.food() > 0) && carrierHome;
			depositItemsButton.active = !pending && (explorer ? view.food() < data.info().explorerMaxFood() && heldFood() > 0 : heldUnits(view.goods()) > 0);
			depositItemsButton.setMessage(Component.translatable(explorer ? "screen.ak_trade_expansion.staff.deposit_food" : "screen.ak_trade_expansion.staff.deposit_items"));
			depositSmallButton.active = depositLargeButton.active = configureButton.active = pauseButton.active = !pending;
			dismissButton.active = !pending && carrierHome;
			boolean shift = shift();
			depositSmallButton.setMessage(Component.literal(shift ? "+1,000c" : "+100c"));
			depositLargeButton.setMessage(Component.literal(shift ? "+10,000c" : "+1,000c"));
			Tooltip depositTip = Tooltip.create(Component.translatable("screen.ak_trade_expansion.staff.deposit.tooltip"));
			depositSmallButton.setTooltip(depositTip);
			depositLargeButton.setTooltip(depositTip);
			withdrawButton.setTooltip(Tooltip.create(Component.translatable("screen.ak_trade_expansion.staff.withdraw.tooltip")));
			depositItemsButton.setTooltip(Tooltip.create(Component.translatable("screen.ak_trade_expansion.staff.deposit_items.tooltip",
					heldUnits(view.goods()) * view.unit())));
			withdrawItemsButton.setTooltip(Tooltip.create(Component.translatable(carrierHome ? "screen.ak_trade_expansion.staff.withdraw_items.tooltip"
					: "trade.ak_trade_expansion.result.staff_away")));
			pauseButton.setMessage(Component.translatable(view.paused() ? "screen.ak_trade_expansion.staff.resume" : "screen.ak_trade_expansion.staff.pause"));
			pauseButton.setTooltip(Tooltip.create(Component.translatable(carrier ? "screen.ak_trade_expansion.staff.pause.carrier.tooltip"
					: explorer ? "screen.ak_trade_expansion.staff.pause.explorer.tooltip" : "screen.ak_trade_expansion.staff.pause.clerk.tooltip")));
			if (explorer) {
				withdrawItemsButton.setTooltip(Tooltip.create(Component.translatable(carrierHome ? "screen.ak_trade_expansion.staff.withdraw_finds.tooltip"
						: "trade.ak_trade_expansion.result.staff_away")));
				if (carrierHome && view.stock() <= 0) { // v1.68: without finds, the food comes back
					withdrawItemsButton.setTooltip(Tooltip.create(Component.translatable("screen.ak_trade_expansion.staff.withdraw_food.tooltip")));
				}
				depositItemsButton.setTooltip(Tooltip.create(Component.translatable("screen.ak_trade_expansion.staff.deposit_food.tooltip", tripFood(view), view.food(),
						data.info().explorerMaxFood(), heldFood())));
			}
			dismissButton.setMessage(Component.translatable(quit ? "screen.ak_trade_expansion.staff.settle" : "screen.ak_trade_expansion.staff.dismiss"));
			dismissButton.setTooltip(Tooltip.create(Component.translatable(!carrierHome ? "trade.ak_trade_expansion.result.staff_away"
					: quit ? "screen.ak_trade_expansion.staff.settle.tooltip" : "screen.ak_trade_expansion.staff.dismiss.tooltip")));
		}
		backButton.setVisible(shown && mode != Mode.LIST);
		backButton.active = true;
		// v1.12 (Q-6): the villager's page
		StaffS2C.View figure = shown && mode == Mode.FIGURE ? figureView() : null;
		hideButton.setVisible(figure != null);
		standButton.setVisible(figure != null);
		standAutoButton.setVisible(figure != null);
		if (figure != null) {
			hideButton.setMessage(Component.translatable(figure.hidden() ? "screen.ak_trade_expansion.staff.figure.show" : "screen.ak_trade_expansion.staff.figure.hide"));
			hideButton.active = standButton.active = !pending;
			standAutoButton.active = !pending && figure.stand().isPresent();
			standButton.setTooltip(Tooltip.create(Component.translatable("screen.ak_trade_expansion.staff.figure.stand.tooltip")));
			standAutoButton.setTooltip(Tooltip.create(Component.translatable("screen.ak_trade_expansion.staff.figure.auto.tooltip")));
		}
		boolean setup = shown && (mode == Mode.SETUP || setupOrder());
		confirmButton.setVisible(setup);
		for (int row = 0; row < spinners.length; row++) {
			boolean visible = setup && spinnerShown(row);
			spinners[row][0].setVisible(visible);
			spinners[row][1].setVisible(visible);
		}
		if (setup && data != null && setupOrder()) { // v1.11
			confirmButton.setMessage(Component.translatable(quantity <= 0 ? "screen.ak_trade_expansion.staff.order.cancel"
					: orderExists ? "screen.ak_trade_expansion.staff.apply" : "screen.ak_trade_expansion.staff.order.confirm"));
			confirmButton.active = !pending && goods != null && (quantity > 0 || orderExists);
		} else if (setup && data != null) {
			confirmButton.setMessage(editing >= 0 || changing >= 0 ? Component.translatable("screen.ak_trade_expansion.staff.apply")
					: Component.translatable("screen.ak_trade_expansion.staff.confirm",
					CoinItem.formatCopper(hiringExplorer ? data.info().explorerFee() : hiringCarrier ? data.info().carrierFee() : data.info().clerkFee())));
			// v1.11: a clerk may be hired with nothing left with it yet (for orders only)
			confirmButton.active = !pending && (hiringCarrier || hiringExplorer || editing >= 0
					|| (changing >= 0 ? quantity <= availableUnits(goods) : quantity <= heldUnits(goods)));
		}
	}

	/** Why hiring is not possible here now, or {@code null}. */
	private Component hireBlocker() {
		if (data == null) return null;
		StaffS2C.Info info = data.info();
		if (!info.enabled()) return Component.translatable("screen.ak_trade_expansion.staff.disabled");
		long hired = data.staff().stream().filter(v -> v.phase() != PHASE_QUIT).count();
		if (hired >= info.maxPerPlayer()) return Component.translatable("trade.ak_trade_expansion.result.staff_limit");
		if (info.reputation() && info.level() < info.minLevel()) {
			return Component.translatable("screen.ak_trade_expansion.staff.reason.reputation", reputationName(info.minLevel()));
		}
		return null;
	}

	/** The list with nobody chosen (AF: where the switch to the company page has its place). */
	boolean idle() {
		return mode == Mode.LIST && selectedView() == null;
	}

	/** AF: staff is off and the player has nobody left: this page is of no use. */
	boolean useless() {
		return data != null && !data.info().enabled() && data.staff().isEmpty();
	}

	// ---- packets and actions ----

	void open() {
		open(-1);
	}

	/** v0.83: opened by talking to employee {@code preselect} at its home market (-1: none selected). */
	void open(int preselect) {
		mode = Mode.LIST;
		selected = preselect;
		editing = -1;
		changing = -1;
		refresh = 0;
		requestList();
	}

	private void requestList() {
		// v1.68: quantity 1 while the sites are looked at: the server then searches for those near this market
		ClientPlayNetworking.send(new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.LIST, -1, TradeExpansion.id("none"), -1,
				pickingSite() ? 1 : 0, 0, 0, 0, false));
	}

	private boolean pickingSite() {
		return hiringExplorer && mode == Mode.PICK_GOODS;
	}

	/** v1.68: the sites are looked at and some were not searched for yet (asked for again soon). */
	private boolean searchingSites() {
		return pickingSite() && data != null && data.sites().stream().anyMatch(s -> s.distance() == StaffS2C.Site.SEARCHING);
	}

	void tick(boolean shown) {
		if (!shown) return;
		if (++refresh >= (searchingSites() ? SEARCH_REFRESH_TICKS : REFRESH_TICKS)) {
			refresh = 0;
			if (!pending) requestList();
		}
	}

	void onData(StaffS2C newData) {
		if (newData.marketId() != screen.marketId()) return;
		data = newData;
		if (newData.destinationGoods().isPresent()) {
			destinationGoods = newData.destinationGoods().get();
			destinations = newData.destinations();
		}
		if (newData.hints()) {
			carrierHints = newData.carrierHints();
			clerkHints = newData.clerkHints();
		}
		if (newData.orders()) orderGoods = newData.orderGoods();
		if (newData.action() >= 0) {
			pending = false;
			StaffRequestC2S.Action action = StaffRequestC2S.Action.values()[newData.action()];
			TradeResult result = newData.result().orElse(TradeResult.SUCCESS);
			if (result == TradeResult.SUCCESS) {
				String amount = CoinItem.formatCopper(newData.amount());
				screen.status(switch (action) {
					case HIRE_CARRIER, HIRE_CLERK, HIRE_EXPLORER -> Component.translatable("screen.ak_trade_expansion.staff.done.hired", amount);
					case DEPOSIT_MONEY -> Component.translatable("screen.ak_trade_expansion.staff.done.deposit", amount);
					case WITHDRAW_MONEY -> Component.translatable("screen.ak_trade_expansion.staff.done.withdraw", amount);
					case DEPOSIT_ITEMS -> Component.translatable("screen.ak_trade_expansion.staff.done.deposit_items", newData.amount());
					case WITHDRAW_ITEMS -> Component.translatable("screen.ak_trade_expansion.staff.done.withdraw_items", newData.amount());
					case DISMISS -> Component.translatable("screen.ak_trade_expansion.staff.done.dismiss", amount);
					case CONFIGURE -> Component.translatable("screen.ak_trade_expansion.staff.done.configure");
					case CHANGE -> Component.translatable("screen.ak_trade_expansion.staff.done.change", newData.amount());
					case HIDE -> Component.translatable(newData.amount() > 0 ? "screen.ak_trade_expansion.staff.done.hide" : "screen.ak_trade_expansion.staff.done.show");
					case STAND -> Component.translatable(newData.amount() > 0 ? "screen.ak_trade_expansion.staff.done.stand" : "screen.ak_trade_expansion.staff.done.stand_auto");
					case ORDER, ORDER_SHARES -> Component.translatable(newData.amount() > 0 ? "screen.ak_trade_expansion.staff.done.order"
							: "screen.ak_trade_expansion.staff.done.order_cancel");
					default -> Component.translatable("screen.ak_trade_expansion.staff.done.other");
				}, true);
				if (action == StaffRequestC2S.Action.HIRE_CARRIER || action == StaffRequestC2S.Action.HIRE_CLERK || action == StaffRequestC2S.Action.HIRE_EXPLORER
						|| action == StaffRequestC2S.Action.CONFIGURE
						|| action == StaffRequestC2S.Action.CHANGE) {
					mode = Mode.LIST;
					editing = -1;
					changing = -1;
					selected = newData.subject();
				}
				if (action == StaffRequestC2S.Action.DISMISS) selected = -1;
				if (action == StaffRequestC2S.Action.ORDER || action == StaffRequestC2S.Action.ORDER_SHARES) { // v1.11: back to the clerk's orders
					mode = Mode.ORDERS;
					selected = newData.subject();
					screen.resetScroll();
				}
			} else {
				screen.status(Component.translatable(result.translationKey()), false);
			}
		}
		if (selectedView() == null) selected = -1;
		if (mode == Mode.FIGURE && figureView() == null) { // v1.12: the employee was let go
			mode = Mode.LIST;
			figureId = -1;
		}
		if (orderMode() && orderView() == null) { // the clerk was let go
			mode = Mode.LIST;
			orderClerk = -1;
		}
		screen.refreshButtons();
	}

	private void send(StaffRequestC2S.Action action, long amount) {
		StaffS2C.View view = selectedView();
		if (view == null || pending) return;
		pending = true;
		ClientPlayNetworking.send(new StaffRequestC2S(screen.marketId(), action, view.id(), view.goods(), view.destination(), view.quantity(),
				view.buyLimit(), view.sellLimit(), amount, screen.payingByCard()));
		screen.refreshButtons();
	}

	/** The clerk's goods, or (v1.68) an explorer's food: enough for one expedition, with Shift as much as it takes. */
	private void depositItems() {
		StaffS2C.View view = selectedView();
		if (view == null || view.role() != EXPLORER) {
			send(StaffRequestC2S.Action.DEPOSIT_ITEMS, 0);
			return;
		}
		if (pending) return;
		pending = true;
		ClientPlayNetworking.send(new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.DEPOSIT_ITEMS, view.id(), view.goods(), -1,
				shift() ? data.info().explorerMaxFood() : tripFood(view), 0, 0, 0, screen.payingByCard()));
		screen.refreshButtons();
	}

	/** v1.68: food items the explorer's next expedition needs (at least 1). */
	private int tripFood(StaffS2C.View view) {
		StaffS2C.Site s = site(view.goods());
		return Math.max(1, s == null ? data.info().explorerProvisionsPerDay() : s.provisions());
	}

	private void deposit(long amount) {
		send(StaffRequestC2S.Action.DEPOSIT_MONEY, shift() ? amount * 10 : amount);
	}

	private void startHire(int role) {
		hiringCarrier = role == CARRIER;
		hiringExplorer = role == EXPLORER;
		editing = -1;
		changing = -1;
		goods = null;
		destination = null;
		mode = Mode.PICK_GOODS;
		if (hiringExplorer) requestList(); // v1.61: the sites come with every list
		else requestHints();
		screen.resetScroll();
		screen.refreshButtons();
	}

	/** v0.48.1: asks for the recommendations of every good (they change with the prices). */
	private void requestHints() {
		carrierHints = null;
		clerkHints = null;
		ClientPlayNetworking.send(StaffRequestC2S.simple(screen.marketId(), StaffRequestC2S.Action.GOODS, -1));
	}

	private void requestDestinations(Identifier goodsId) {
		destinations = null;
		destinationGoods = null;
		ClientPlayNetworking.send(new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.DESTINATIONS, -1, goodsId, -1, 0, 0, 0, 0, false));
	}

	private StaffS2C.CarrierHint carrierHint(Identifier goodsId) {
		if (carrierHints == null) return null;
		for (StaffS2C.CarrierHint h : carrierHints) if (h.goods().equals(goodsId)) return h;
		return null;
	}

	private StaffS2C.ClerkHint clerkHint(Identifier goodsId) {
		if (clerkHints == null) return null;
		for (StaffS2C.ClerkHint h : clerkHints) if (h.goods().equals(goodsId)) return h;
		return null;
	}

	/** Destinations, the most profitable first (then the nearest). */
	private List<StaffS2C.Destination> sortedDestinations() {
		if (destinations == null || !goodsMatch()) return List.of();
		List<StaffS2C.Destination> list = new ArrayList<>(destinations);
		// v0.83: "choose every trip" first, then the most profitable
		list.sort(java.util.Comparator.comparing((StaffS2C.Destination d) -> !roam(d)).thenComparingLong((StaffS2C.Destination d) -> -totalProfit(d))
				.thenComparingInt(StaffS2C.Destination::distance));
		return list;
	}

	/** v0.83: the row of a carrier choosing its destination every trip. */
	private static boolean roam(StaffS2C.Destination d) {
		return d.id() == Employee.ROAM;
	}

	/** v0.83: a carrier of one good becomes おまかせ: same destination (or choosing it every trip) and the same load. */
	private void switchToAuto() {
		StaffS2C.View view = selectedView();
		if (view == null || pending) return;
		pending = true;
		ClientPlayNetworking.send(new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.CHANGE, view.id(), Employee.AUTO,
				view.roam() ? Employee.ROAM : view.destination(), view.quantity(), 1, 1, 0, screen.payingByCard()));
		screen.refreshButtons();
	}

	/** v0.54: what a round trip there should bring: the goods taken there and the return cargo. */
	private static long totalProfit(StaffS2C.Destination d) {
		return (d.units() > 0 ? Math.max(0, d.profit()) : 0) + (d.returnItems() > 0 ? Math.max(0, d.returnProfit()) : 0);
	}

	/** The destination entry of the carrier being set up (a new hire's choice, or the edited carrier's destination). */
	private StaffS2C.Destination setupDestination() {
		if (destination != null) return destination;
		StaffS2C.View edited = editedView();
		if (edited == null || destinations == null || !goodsMatch()) return null;
		long id = edited.roam() ? Employee.ROAM : edited.destination(); // v0.83
		for (StaffS2C.Destination d : destinations) if (d.id() == id) return d;
		return null;
	}

	private StaffS2C.View editedView() {
		if (editing < 0 || data == null) return null;
		for (StaffS2C.View v : data.staff()) if (v.id() == editing) return v;
		return null;
	}

	/** v0.48.3: chooses the selected employee's good (and destination) again, like hiring. */
	private void startChange() {
		StaffS2C.View view = selectedView();
		if (view == null) return;
		changing = view.id();
		editing = -1;
		hiringCarrier = view.role() == CARRIER;
		hiringExplorer = view.role() == EXPLORER;
		goods = null;
		destination = null;
		mode = Mode.PICK_GOODS;
		if (hiringExplorer) requestList();
		else requestHints();
		screen.resetScroll();
		screen.refreshButtons();
	}

	private StaffS2C.View changedView() {
		if (changing < 0 || data == null) return null;
		for (StaffS2C.View v : data.staff()) if (v.id() == changing) return v;
		return null;
	}

	/** Units of the new good a clerk could be given: what the player carries, plus its present goods when they are the same. */
	private int availableUnits(Identifier goodsId) {
		int held = heldUnits(goodsId);
		StaffS2C.View old = changedView();
		if (old != null && goodsId != null && goodsId.equals(old.goods())) held += old.stock();
		return held;
	}

	private void startEdit() {
		StaffS2C.View view = selectedView();
		if (view == null) return;
		editing = view.id();
		hiringCarrier = view.role() == CARRIER;
		hiringExplorer = false; // explorers have no settings
		goods = view.goods();
		destination = null;
		quantity = view.quantity();
		buyLimit = view.buyLimit();
		sellLimit = view.sellLimit();
		mode = Mode.SETUP;
		// v0.48.1: today's recommendation for comparison
		if (hiringCarrier) requestDestinations(goods);
		else requestHints();
		screen.refreshButtons();
	}

	private void back() {
		mode = switch (mode) {
			case SETUP -> editing >= 0 ? Mode.LIST : hiringCarrier ? Mode.PICK_DESTINATION : Mode.PICK_GOODS;
			case PICK_DESTINATION -> Mode.PICK_GOODS;
			case ORDER_SETUP -> orderExists ? Mode.ORDERS : Mode.PICK_ORDER; // v1.11
			case PICK_ORDER, PICK_SHARE -> Mode.ORDERS;
			case SHARE_SETUP -> orderExists ? Mode.ORDERS : Mode.PICK_SHARE; // Y-6
			case FIGURE -> { // v1.12: back to the employee
				selected = figureId;
				yield Mode.LIST;
			}
			default -> Mode.LIST;
		};
		if (mode == Mode.LIST) {
			editing = -1;
			changing = -1;
		}
		screen.resetScroll();
		screen.refreshButtons();
	}

	private void confirm() {
		if (pending || data == null) return;
		StaffRequestC2S request;
		if (mode == Mode.ORDER_SETUP) { // v1.11
			if (goods == null || orderView() == null) return;
			request = new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.ORDER, orderClerk, goods, -1, quantity, buyLimit, 0, 0,
					screen.payingByCard());
		} else if (mode == Mode.SHARE_SETUP) { // Y-6
			if (goods == null || orderView() == null) return;
			request = new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.ORDER_SHARES, orderClerk, goods, -1, quantity, buyLimit, 0,
					shareSell ? 1 : 0, false);
		} else if (hiringExplorer) { // v1.61
			if (goods == null) return;
			request = new StaffRequestC2S(screen.marketId(), changing >= 0 ? StaffRequestC2S.Action.CHANGE : StaffRequestC2S.Action.HIRE_EXPLORER,
					changing, goods, -1, 0, 0, 0, 0, screen.payingByCard());
		} else if (changing >= 0) {
			if (goods == null || hiringCarrier && destination == null) return;
			request = new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.CHANGE, changing, goods, hiringCarrier ? destination.id() : -1, quantity,
					buyLimit, sellLimit, 0, screen.payingByCard());
		} else if (editing >= 0) {
			StaffS2C.View view = data.staff().stream().filter(v -> v.id() == editing).findFirst().orElse(null);
			if (view == null) return;
			request = new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.CONFIGURE, editing, view.goods(), view.destination(), quantity,
					buyLimit, sellLimit, 0, screen.payingByCard());
		} else if (hiringCarrier) {
			if (goods == null || destination == null) return;
			request = new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.HIRE_CARRIER, -1, goods, destination.id(), quantity, buyLimit,
					sellLimit, 0, screen.payingByCard());
		} else {
			if (goods == null) return;
			request = new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.HIRE_CLERK, -1, goods, -1, quantity, 0, sellLimit, 0,
					screen.payingByCard());
		}
		pending = true;
		ClientPlayNetworking.send(request);
		screen.refreshButtons();
	}

	/** Setup rows: 0 = units (carrier per trip / clerk to leave, not when editing a clerk), 1 = buy limit (carrier), 2 = sell limit. */
	private boolean spinnerShown(int row) {
		if (setupOrder()) return row < 2; // v1.11: items to buy, highest price
		if (hiringExplorer) return false; // v1.61: nothing to set
		return switch (row) {
			case 0 -> hiringCarrier || editing < 0;
			case 1 -> hiringCarrier && !auto();
			default -> !auto();
		};
	}

	/** The setup row's on-screen position (rows that are not shown leave no gap). */
	private int spinnerSlot(int row) {
		int slot = 0;
		for (int r = 0; r < row; r++) if (spinnerShown(r)) slot++;
		return slot;
	}

	private void spin(int row, int direction) {
		boolean large = shift();
		if (setupOrder()) { // v1.11
			int most = mode == Mode.ORDER_SETUP ? data.info().clerkCapacity() : screen.stocks() == null ? 1 : screen.stocks().maxShares();
			if (row == 0) quantity = Math.clamp(quantity + direction * (large ? 10 : 1), orderExists ? 0 : 1, Math.max(1, most));
			else buyLimit = Math.max(1, buyLimit + direction * StaffMath.priceStep(buyLimit, large));
			screen.refreshButtons();
			return;
		}
		switch (row) {
			case 0 -> {
				int min = !hiringCarrier ? 0 : 1; // v1.11: a new clerk may start with nothing (orders only)
				int held = changing >= 0 ? availableUnits(goods) : heldUnits(goods);
				int max = hiringCarrier ? data.info().carrierCapacity() : Math.min(data.info().clerkCapacity(), Math.max(min, held));
				int step = large ? 10 : 1;
				quantity = Math.clamp(quantity + direction * step, min, Math.max(min, max));
			}
			case 1 -> buyLimit = Math.max(1, buyLimit + direction * StaffMath.priceStep(buyLimit, large));
			default -> sellLimit = Math.max(1, sellLimit + direction * StaffMath.priceStep(sellLimit, large));
		}
		screen.refreshButtons();
	}

	// ---- list ----

	int rowCount() {
		return switch (mode) {
			case LIST -> data == null ? 0 : data.staff().size();
			case PICK_GOODS -> hiringExplorer ? (data == null ? 0 : data.sites().size()) : pickableGoods().size() + autoRows();
			case PICK_DESTINATION -> sortedDestinations().size();
			case SETUP, ORDER_SETUP, SHARE_SETUP, FIGURE -> 0;
			case ORDERS -> orderRows().size();
			case PICK_SHARE -> pickableShares().size();
			case PICK_ORDER -> pickableOrders().size();
		};
	}

	/** The list scrolls (and its rows are clicked) on every mode but the setup (a page of text, see {@link #summaryOverflows}). */
	boolean scrollable() {
		return mode != Mode.SETUP && !setupOrder() && mode != Mode.FIGURE;
	}

	/** v0.77: wrapped lines of the setup page and how many fit in the list, as last drawn (the page scrolls by line). */
	private int summaryTotal;
	private int summaryVisible = 1;

	/** v0.77: the setup page is longer than the list, so it scrolls by line (mouse wheel and scrollbar). */
	boolean summaryOverflows() {
		return (mode == Mode.SETUP || setupOrder() || mode == Mode.FIGURE) && data != null && summaryTotal > summaryVisible;
	}

	int summaryTotal() {
		return summaryTotal;
	}

	int summaryVisible() {
		return summaryVisible;
	}

	private boolean goodsMatch() {
		return goods != null && goods.equals(destinationGoods);
	}

	void clickRow(int index) {
		switch (mode) {
			case LIST -> {
				if (data != null && index < data.staff().size()) {
					int id = data.staff().get(index).id();
					selected = id == selected ? -1 : id;
				}
			}
			case PICK_GOODS -> {
				if (hiringExplorer) { // v1.61: a site
					if (data == null || index >= data.sites().size()) return;
					if (!data.sites().get(index).reachable()) return; // v1.68: not near this market, or not searched for yet
					goods = data.sites().get(index).site();
					mode = Mode.SETUP;
					screen.resetScroll();
					screen.refreshButtons();
					return;
				}
				if (hiringCarrier && index == 0) {
					goods = Employee.AUTO; // v0.48.1: おまかせ
					mode = Mode.PICK_DESTINATION;
					requestDestinations(goods);
					screen.resetScroll();
					screen.refreshButtons();
					return;
				}
				index -= autoRows();
				List<GoodView> list = pickableGoods();
				if (index >= list.size()) return;
				GoodView view = list.get(index);
				goods = view.goods();
				if (hiringCarrier) {
					mode = Mode.PICK_DESTINATION;
					requestDestinations(goods);
				} else {
					int available = changing >= 0 ? availableUnits(goods) : heldUnits(goods);
					quantity = Math.max(0, Math.min(data.info().clerkCapacity(), available)); // v1.11: 0 = orders only
					// v0.48.1: the recommended lowest price (85% of the sell price now)
					StaffS2C.ClerkHint hint = clerkHint(goods);
					sellLimit = hint != null ? hint.limit() : Math.max(1, (long) Math.floor(sellPriceHere(view) * 0.85));
					mode = Mode.SETUP;
				}
				screen.resetScroll();
			}
			case PICK_DESTINATION -> {
				List<StaffS2C.Destination> list = sortedDestinations();
				if (index >= list.size()) return;
				destination = list.get(index);
				// v0.48.1: the recommendation of this trip (the carrier still buys only what should sell for more)
				quantity = data.info().carrierCapacity();
				if (auto()) {
					buyLimit = 1;
					sellLimit = 1;
					mode = Mode.SETUP;
					screen.resetScroll();
					break;
				}
				buyLimit = destination.units() > 0 ? Math.max(1, (long) Math.ceil(destination.buyLimit() * 1.05)) : Math.max(1, destination.buyPrice());
				sellLimit = Math.max(1, destination.sellLimit());
				mode = Mode.SETUP;
				screen.resetScroll();
			}
			case ORDERS -> clickOrder(index);
			case PICK_SHARE -> { // Y-6
				List<StocksS2C.Row> list = pickableShares();
				if (index >= list.size()) return;
				StocksS2C.Row row = list.get(index);
				goods = row.guild();
				orderExists = false;
				quantity = shareSell ? Math.max(1, row.shares()) : DEFAULT_SHARES;
				// a little better than today's price: cheaper to buy, dearer to sell
				buyLimit = shareSell ? (row.price() * 11 + 9) / 10 : Math.max(1, row.price() * 9 / 10);
				mode = Mode.SHARE_SETUP;
				screen.resetScroll();
			}
			case PICK_ORDER -> {
				List<StaffS2C.OrderGood> list = pickableOrders();
				if (index >= list.size()) return;
				StaffS2C.OrderGood o = list.get(index);
				goods = o.goods();
				orderExists = false;
				quantity = DEFAULT_ORDER;
				buyLimit = Math.max(1, Math.max(o.estimate(), o.price()));
				mode = Mode.ORDER_SETUP;
				screen.resetScroll();
			}
			default -> {
			}
		}
		screen.refreshButtons();
	}

	// ---- v1.12 (Q-6): the employee's villager at its home market ----

	private void openFigure() {
		StaffS2C.View view = selectedView();
		if (view == null) return;
		figureId = view.id();
		mode = Mode.FIGURE;
		screen.resetScroll();
		screen.refreshButtons();
	}

	private StaffS2C.View figureView() {
		if (figureId < 0 || data == null) return null;
		for (StaffS2C.View v : data.staff()) if (v.id() == figureId) return v;
		return null;
	}

	private void sendFigure(StaffRequestC2S.Action action, long amount) {
		StaffS2C.View view = figureView();
		if (view == null || pending) return;
		pending = true;
		ClientPlayNetworking.send(new StaffRequestC2S(screen.marketId(), action, view.id(), view.goods(), view.destination(), view.quantity(),
				view.buyLimit(), view.sellLimit(), amount, false));
		screen.refreshButtons();
	}

	/** The villager's page: shown or hidden, where it stands, and how to choose the place. */
	private List<Component> figureLines() {
		List<Component> lines = new ArrayList<>();
		StaffS2C.View v = figureView();
		if (v == null) return lines;
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.figure.title").withColor(COLOR_GOLD));
		lines.add(Component.translatable(v.hidden() ? "screen.ak_trade_expansion.staff.figure.state.hidden" : "screen.ak_trade_expansion.staff.figure.state.shown"));
		if (v.stand().isPresent()) {
			net.minecraft.core.BlockPos p = v.stand().get();
			Player player = Minecraft.getInstance().player;
			int far = player == null ? 0 : (int) Math.round(Math.sqrt(player.distanceToSqr(p.getX() + 0.5, p.getY(), p.getZ() + 0.5)));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.figure.place", p.getX(), p.getY(), p.getZ(), far));
		} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.figure.place.auto"));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.figure.how").withStyle(ChatFormatting.GRAY));
		if (v.role() == CARRIER) lines.add(Component.translatable("screen.ak_trade_expansion.staff.figure.carrier").withStyle(ChatFormatting.GRAY));
		return lines;
	}

	// ---- v1.11: a clerk's orders of today's specials ----

	/** Items a new order asks for at first. */
	private static final int DEFAULT_ORDER = 16;

	/** Y-6: shares a new order buys at first. */
	private static final int DEFAULT_SHARES = 10;

	private boolean orderMode() {
		return mode == Mode.ORDERS || mode == Mode.PICK_ORDER || mode == Mode.PICK_SHARE || setupOrder();
	}

	/** An order (of goods or of shares) is being set up. */
	private boolean setupOrder() {
		return mode == Mode.ORDER_SETUP || mode == Mode.SHARE_SETUP;
	}

	private static int orderCount(StaffS2C.View v) {
		return v.orders().size() + v.shareOrders().size();
	}

	private void openOrders() {
		StaffS2C.View view = selectedView();
		if (view == null) return;
		orderClerk = view.id();
		mode = Mode.ORDERS;
		requestOrderGoods(); // Y-6: also today's share prices
		screen.resetScroll();
		screen.refreshButtons();
	}

	private StaffS2C.View orderView() {
		if (orderClerk < 0 || data == null) return null;
		for (StaffS2C.View v : data.staff()) if (v.id() == orderClerk) return v;
		return null;
	}

	/** The clerk may take one more order. */
	private boolean canAddOrder(StaffS2C.View v) {
		return v != null && data != null && v.orders().size() < data.info().clerkOrders();
	}

	/** Y-6: the clerk may take one more share order. */
	private boolean canAddShareOrder(StaffS2C.View v) {
		return v != null && data != null && v.shareOrders().size() < data.info().shareOrders();
	}

	private enum OrderRow { GOODS, ADD_GOODS, SHARES, ADD_BUY, ADD_SELL }

	/** A row of the orders list; {@code index} is the order of a GOODS / SHARES row. */
	private record Row(OrderRow kind, int index) {
	}

	/** Rows of the orders list: the orders, then "add an order" while there is room; the same for the share orders (Y-6). */
	private List<Row> orderRows() {
		StaffS2C.View v = orderView();
		List<Row> list = new ArrayList<>();
		if (v == null) return list;
		for (int i = 0; i < v.orders().size(); i++) list.add(new Row(OrderRow.GOODS, i));
		if (canAddOrder(v)) list.add(new Row(OrderRow.ADD_GOODS, 0));
		for (int i = 0; i < v.shareOrders().size(); i++) list.add(new Row(OrderRow.SHARES, i));
		if (canAddShareOrder(v)) {
			list.add(new Row(OrderRow.ADD_BUY, 0));
			list.add(new Row(OrderRow.ADD_SELL, 0));
		}
		return list;
	}

	private void clickOrder(int index) {
		StaffS2C.View v = orderView();
		List<Row> list = orderRows();
		if (v == null || index >= list.size()) return;
		Row row = list.get(index);
		switch (row.kind()) {
			case GOODS -> {
				StaffS2C.OrderView o = v.orders().get(row.index());
				goods = o.goods();
				orderExists = true;
				quantity = o.remaining();
				buyLimit = o.maxPrice();
				mode = Mode.ORDER_SETUP;
			}
			case ADD_GOODS -> mode = Mode.PICK_ORDER;
			case SHARES -> { // Y-6
				StaffS2C.ShareOrderView o = v.shareOrders().get(row.index());
				goods = o.guild();
				shareSell = o.sell();
				orderExists = true;
				quantity = o.remaining();
				buyLimit = o.limit();
				mode = Mode.SHARE_SETUP;
			}
			case ADD_BUY, ADD_SELL -> {
				shareSell = row.kind() == OrderRow.ADD_SELL;
				mode = Mode.PICK_SHARE;
			}
		}
		requestOrderGoods(); // the guide price, today's share prices
		screen.resetScroll();
	}

	private void requestOrderGoods() {
		orderGoods = null;
		ClientPlayNetworking.send(StaffRequestC2S.simple(screen.marketId(), StaffRequestC2S.Action.ORDER_GOODS, -1));
	}

	/** Goods that may be ordered and are not yet: today's specials here first, then by name. */
	private List<StaffS2C.OrderGood> pickableOrders() {
		StaffS2C.View v = orderView();
		if (orderGoods == null || v == null) return List.of();
		List<StaffS2C.OrderGood> list = new ArrayList<>();
		for (StaffS2C.OrderGood o : orderGoods) {
			if (v.orders().stream().noneMatch(x -> x.goods().equals(o.goods()))) list.add(o);
		}
		list.sort(java.util.Comparator.comparing((StaffS2C.OrderGood o) -> o.price() < 0).thenComparing(o -> stack(o.item()).getHoverName().getString()));
		return list;
	}

	private StaffS2C.OrderGood orderGood(Identifier goodsId) {
		if (orderGoods == null || goodsId == null) return null;
		for (StaffS2C.OrderGood o : orderGoods) if (o.goods().equals(goodsId)) return o;
		return null;
	}

	private void extractOrders(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		StaffS2C.View v = orderView();
		if (v == null) return;
		List<Row> list = orderRows();
		int total = list.size();
		if (total == 0) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.orders.none"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		for (int row = 0; row < rows && scroll + row < total; row++) {
			int index = scroll + row;
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			Row kind = list.get(index);
			if (kind.kind() == OrderRow.SHARES) {
				extractShareOrder(g, font, v.shareOrders().get(kind.index()), lx, ry, listW, over, mouseX, mouseY);
				continue;
			}
			if (kind.kind() != OrderRow.GOODS) { // "add an order"
				g.fill(lx, ry, lx + listW, ry + ROW_H, over ? COLOR_HOVER : 0xFF7A8A6A);
				screen.fit(g, Component.translatable(switch (kind.kind()) {
					case ADD_BUY -> "screen.ak_trade_expansion.staff.shares.add_buy";
					case ADD_SELL -> "screen.ak_trade_expansion.staff.shares.add_sell";
					default -> data.info().shareOrders() > 0 || !v.shareOrders().isEmpty() ? "screen.ak_trade_expansion.staff.orders.add.goods"
							: "screen.ak_trade_expansion.staff.orders.add";
				}).getString(), lx + 20, ry + 5, listW - 34, COLOR_GOLD, true);
				continue;
			}
			StaffS2C.OrderView o = v.orders().get(kind.index());
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			ItemStack stack = stack(o.item());
			g.item(stack, lx + 2, ry + 1);
			String right = Component.translatable("screen.ak_trade_expansion.staff.orders.row", o.remaining(), CoinItem.formatCopper(o.maxPrice())).getString();
			int color = COLOR_GOLD;
			if (o.price() >= 0) { // today's special here
				color = o.price() <= o.maxPrice() ? COLOR_GREEN : COLOR_ORANGE;
				right = Component.translatable("screen.ak_trade_expansion.staff.orders.today", CoinItem.formatCopper(o.price())).getString() + "  " + right;
			}
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, color);
			screen.fit(g, stack.getHoverName().getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_WHITE, true);
			if (over) {
				List<Component> tip = new ArrayList<>();
				tip.add(stack.getHoverName());
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.row.tooltip", o.remaining(), CoinItem.formatCopper(o.maxPrice()))
						.withStyle(ChatFormatting.GRAY));
				if (o.price() >= 0) {
					tip.add(Component.translatable(o.price() <= o.maxPrice() ? "screen.ak_trade_expansion.staff.orders.today.tooltip"
							: "screen.ak_trade_expansion.staff.orders.today.dear", CoinItem.formatCopper(o.price()), o.stock()).withColor(color));
				}
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.edit").withStyle(ChatFormatting.GRAY));
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	private void extractOrderGoods(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		if (orderGoods == null) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), lx + 4, ly + 4, COLOR_WHITE);
			return;
		}
		List<StaffS2C.OrderGood> list = pickableOrders();
		if (list.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.orders.no_goods"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		for (int row = 0; row < rows && scroll + row < list.size(); row++) {
			StaffS2C.OrderGood o = list.get(scroll + row);
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			ItemStack stack = stack(o.item());
			g.item(stack, lx + 2, ry + 1);
			boolean today = o.price() >= 0;
			String right = today ? Component.translatable("screen.ak_trade_expansion.staff.orders.today", CoinItem.formatCopper(o.price())).getString()
					: Component.translatable("screen.ak_trade_expansion.staff.orders.estimate", CoinItem.formatCopper(o.estimate())).getString();
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, today ? COLOR_GREEN : COLOR_GRAY);
			screen.fit(g, stack.getHoverName().getString(), lx + 20, ry + 5, listW - 34 - rw, today ? 0xFF55FFFF : COLOR_WHITE, true);
			if (over && mouseX < lx + 18) g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
			else if (over) {
				List<Component> tip = new ArrayList<>();
				tip.add(stack.getHoverName());
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.estimate.tooltip", CoinItem.formatCopper(o.estimate()))
						.withStyle(ChatFormatting.GRAY));
				if (today) tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.today.now", CoinItem.formatCopper(o.price())).withColor(COLOR_GREEN));
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	// ---- Y-6 (v1.77): a clerk's orders of guild shares ----

	private static Component guildName(Identifier guild) {
		return RivalGuilds.get(guild) == null ? Component.literal(guild.toString()) : RivalGuilds.name(guild);
	}

	/** Guilds that shares may be ordered of and that the clerk has no order of this side for: when selling, those held first. */
	private List<StocksS2C.Row> pickableShares() {
		StaffS2C.View v = orderView();
		StocksS2C stocks = screen.stocks();
		if (v == null || stocks == null) return List.of();
		List<StocksS2C.Row> list = new ArrayList<>();
		for (StocksS2C.Row row : stocks.rows()) {
			if (row.known() && v.shareOrders().stream().noneMatch(o -> o.sell() == shareSell && o.guild().equals(row.guild()))) list.add(row);
		}
		if (shareSell) list.sort(java.util.Comparator.comparing((StocksS2C.Row r) -> r.shares() <= 0));
		return list;
	}

	private void extractShareOrder(GuiGraphicsExtractor g, Font font, StaffS2C.ShareOrderView o, int lx, int ry, int listW, boolean over, int mouseX, int mouseY) {
		if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
		g.item(new ItemStack(Items.PAPER), lx + 2, ry + 1);
		String limit = CoinItem.formatCopper(o.limit());
		String right = Component.translatable("screen.ak_trade_expansion.staff.shares.now", CoinItem.formatCopper(o.price())).getString() + "  "
				+ Component.translatable(o.sell() ? "screen.ak_trade_expansion.staff.shares.row.sell" : "screen.ak_trade_expansion.staff.shares.row.buy", o.remaining(), limit).getString();
		int rw = font.width(right);
		g.text(font, right, lx + listW - 9 - rw, ry + 5, o.met() ? COLOR_GREEN : COLOR_GOLD);
		Component name = guildName(o.guild());
		screen.fit(g, name.getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_WHITE, true);
		if (!over) return;
		List<Component> tip = new ArrayList<>();
		tip.add(name);
		tip.add(Component.translatable(o.sell() ? "screen.ak_trade_expansion.staff.shares.row.sell.tooltip" : "screen.ak_trade_expansion.staff.shares.row.buy.tooltip",
				o.remaining(), limit).withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable("screen.ak_trade_expansion.staff.shares.held", CoinItem.formatCopper(o.price()), o.held()).withStyle(ChatFormatting.GRAY));
		tip.add(Component.translatable("screen.ak_trade_expansion.staff.orders.edit").withStyle(ChatFormatting.GRAY));
		g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
	}

	private void extractShareGuilds(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		if (screen.stocks() == null) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), lx + 4, ly + 4, COLOR_WHITE);
			return;
		}
		List<StocksS2C.Row> list = pickableShares();
		if (list.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.shares.no_guilds"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		for (int row = 0; row < rows && scroll + row < list.size(); row++) {
			StocksS2C.Row r = list.get(scroll + row);
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			g.item(new ItemStack(Items.PAPER), lx + 2, ry + 1);
			String right = Component.translatable("screen.ak_trade_expansion.staff.shares.pick.row", CoinItem.formatCopper(r.price()), r.shares()).getString();
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, r.shares() > 0 ? COLOR_GREEN : COLOR_GOLD);
			screen.fit(g, guildName(r.guild()).getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_WHITE, true);
			if (over) {
				List<Component> tip = new ArrayList<>();
				tip.add(guildName(r.guild()));
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.shares.held", CoinItem.formatCopper(r.price()), r.shares()).withStyle(ChatFormatting.GRAY));
				tip.add(averageCost(r));
				tip.removeIf(java.util.Objects::isNull);
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	/** What the shares held cost each (the fee included), or {@code null} without any. */
	private static Component averageCost(StocksS2C.Row r) {
		if (r == null || r.shares() <= 0) return null;
		return Component.translatable("screen.ak_trade_expansion.staff.shares.cost", CoinItem.formatCopper(Math.round(r.cost() / (double) r.shares())))
				.withStyle(ChatFormatting.GRAY);
	}

	/** The share order setup page: what the clerk will do, today's price, and the money at the price waited for. */
	private List<Component> shareSummary() {
		List<Component> lines = new ArrayList<>();
		StocksS2C stocks = screen.stocks();
		StocksS2C.Row row = stocks == null ? null : stocks.rows().stream().filter(r -> r.guild().equals(goods)).findFirst().orElse(null);
		String name = guildName(goods).getString();
		if (quantity <= 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.cancel", name).withColor(COLOR_GOLD));
			return lines;
		}
		String limit = CoinItem.formatCopper(buyLimit);
		lines.add(Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.summary.sell" : "screen.ak_trade_expansion.staff.shares.summary.buy",
				name, limit, quantity).withColor(COLOR_GOLD));
		if (row != null) {
			boolean met = shareSell ? row.price() >= buyLimit : row.price() <= buyLimit;
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.shares.held", CoinItem.formatCopper(row.price()), row.shares()));
			if (met && (!shareSell || row.shares() > 0)) {
				lines.add(Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.summary.sell_now" : "screen.ak_trade_expansion.staff.shares.summary.buy_now")
						.withColor(COLOR_GREEN));
			}
			if (shareSell && row.shares() < quantity) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.shares.summary.few", row.shares()).withColor(COLOR_ORANGE));
			}
			if (!shareSell && row.shares() + quantity > stocks.maxShares()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.shares.summary.limit", stocks.maxShares()).withColor(COLOR_ORANGE));
			}
			if (shareSell && row.shares() > 0) lines.add(averageCost(row));
		}
		if (stocks != null) {
			long amount = buyLimit * quantity;
			long fee = StockMath.fee(amount, stocks.fee());
			long pay = StaffMath.commission(amount, data.info().shareCommission());
			lines.add(Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.summary.proceeds" : "screen.ak_trade_expansion.staff.shares.summary.price",
					quantity, limit, CoinItem.formatCopper(fee), CoinItem.formatCopper(pay), CoinItem.formatCopper(shareSell ? Math.max(0, amount - fee - pay) : amount + fee + pay)));
		}
		lines.add(Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.summary.sell_note" : "screen.ak_trade_expansion.staff.shares.summary.buy_note")
				.withStyle(ChatFormatting.GRAY));
		return lines;
	}

	/** The right panel of the orders pages: its orders out of how many, its purse, and what orders do. */
	private void extractOrderPanel(GuiGraphicsExtractor g, Font font, int px, int y) {
		StaffS2C.View v = orderView();
		if (v == null) return;
		boolean shares = data.info().shareOrders() > 0; // Y-6
		screen.fit(g, (shares ? Component.translatable("screen.ak_trade_expansion.staff.orders.title.shares", v.orders().size(), data.info().clerkOrders(),
				v.shareOrders().size(), data.info().shareOrders())
				: Component.translatable("screen.ak_trade_expansion.staff.orders.title", v.orders().size(), data.info().clerkOrders())).getString(),
				px, y + 36, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.staff.purse", CoinItem.formatCopper(v.purse())).getString(), px, y + 46, PANEL_W,
				COLOR_TEXT, false);
		Component text = mode == Mode.PICK_SHARE
				? Component.translatable(shareSell ? "screen.ak_trade_expansion.staff.shares.pick.sell" : "screen.ak_trade_expansion.staff.shares.pick.buy")
				: mode == Mode.PICK_ORDER ? Component.translatable("screen.ak_trade_expansion.staff.orders.pick")
				: shares ? Component.translatable("screen.ak_trade_expansion.staff.orders.hint.shares", percent(v.commission()), percent(data.info().shareCommission()))
				: Component.translatable("screen.ak_trade_expansion.staff.orders.hint", percent(v.commission()));
		// Up to the back button (y + 137).
		wrapped(g, font, text, px, y + 58, PANEL_W, 77, COLOR_DARK);
	}

	/** The order setup page: what the clerk will do, today's price and the guide price. */
	private List<Component> orderSummary() {
		List<Component> lines = new ArrayList<>();
		StaffS2C.OrderGood good = orderGood(goods);
		ItemStack stack = good != null ? stack(good.item()) : orderItem();
		Component item = stack.getHoverName();
		if (quantity <= 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.cancel", item).withColor(COLOR_GOLD));
			return lines;
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary", item, CoinItem.formatCopper(buyLimit), quantity).withColor(COLOR_GOLD));
		if (good != null && good.price() >= 0) {
			boolean cheap = good.price() <= buyLimit;
			lines.add(Component.translatable(cheap ? "screen.ak_trade_expansion.staff.order.summary.today" : "screen.ak_trade_expansion.staff.order.summary.today_dear",
					CoinItem.formatCopper(good.price())).withColor(cheap ? COLOR_GREEN : COLOR_ORANGE));
		}
		if (good != null) lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.estimate", CoinItem.formatCopper(good.estimate())));
		StaffS2C.View clerk = orderView(); // AF-9: its own share (less for a skilled one)
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.pay", percent(clerk != null ? clerk.commission() : data.info().clerkCommission())));
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.order.summary.take").withStyle(ChatFormatting.GRAY));
		return lines;
	}

	/** The icon of the good of the order being changed (from the clerk's orders, before the goods list arrives). */
	private ItemStack orderItem() {
		StaffS2C.View v = orderView();
		if (v != null) for (StaffS2C.OrderView o : v.orders()) if (o.goods().equals(goods)) return stack(o.item());
		return ItemStack.EMPTY;
	}

	private List<GoodView> pickableGoods() {
		List<GoodView> list = new ArrayList<>();
		MarketSnapshotS2C snapshot = screen.snapshot();
		if (snapshot == null || data == null) return list;
		List<Identifier> allowed = hiringCarrier ? data.carrierGoods() : data.clerkGoods();
		for (GoodView view : snapshot.goods()) {
			if (allowed.contains(view.goods())) list.add(view);
		}
		// v0.48.1: the most promising first (carrier: expected profit; clerk: goods you carry, then the sales of a day)
		if (hiringCarrier && carrierHints != null) {
			list.sort(java.util.Comparator.comparingLong(v -> {
				StaffS2C.CarrierHint h = carrierHint(v.goods());
				return h == null ? 0 : -h.profit();
			}));
		} else if (!hiringCarrier && clerkHints != null) {
			list.sort(java.util.Comparator.comparing((GoodView v) -> heldUnits(v.goods()) <= 0).thenComparingLong(v -> {
				StaffS2C.ClerkHint h = clerkHint(v.goods());
				return h == null ? 0 : -h.revenue();
			}));
		}
		return list;
	}

	private GoodView goodView(Identifier goodsId) {
		MarketSnapshotS2C snapshot = screen.snapshot();
		if (snapshot == null || goodsId == null) return null;
		for (GoodView view : snapshot.goods()) if (view.goods().equals(goodsId)) return view;
		return null;
	}

	private long buyPriceHere(GoodView view) {
		return PriceModel.buyPrice(view.params(), screen.currentState(view).pressure());
	}

	private long sellPriceHere(GoodView view) {
		return PriceModel.sellPrice(view.params(), screen.currentState(view).pressure());
	}

	/** Plain items of the good the player carries (inventory and sell slot), in trading units. */
	private int heldUnits(Identifier goodsId) {
		GoodView view = goodView(goodsId);
		Player player = Minecraft.getInstance().player;
		if (view == null || player == null) return 0;
		InventoryUtil.Match plain = new InventoryUtil.Match(BuiltInRegistries.ITEM.getValue(view.item()), view.patch(), false);
		return PriceModel.units(InventoryUtil.count(player, plain, screen.sellSlot()), view.unit());
	}

	private StaffS2C.View selectedView() {
		if (data == null || selected < 0) return null;
		for (StaffS2C.View v : data.staff()) if (v.id() == selected) return v;
		return null;
	}

	/** v0.48.1: the carrier being set up chooses its goods itself (おまかせ). */
	private boolean auto() {
		return hiringCarrier && Employee.AUTO.equals(goods);
	}

	/** Pick-goods rows: a carrier's first row is おまかせ. */
	private int autoRows() {
		return hiringCarrier ? 1 : 0;
	}

	static Component goodsName(StaffS2C.View v, ItemStack stack) {
		if (v.role() == EXPLORER) return v.destinationName(); // v1.61: the site
		return v.auto() ? Component.translatable("staff.ak_trade_expansion.auto") : stack.getHoverName();
	}

	/** v1.61: the site {@code id} of the list, or {@code null}. */
	private StaffS2C.Site site(Identifier id) {
		if (data == null || id == null) return null;
		for (StaffS2C.Site s : data.sites()) if (s.site().equals(id)) return s;
		return null;
	}

	private static Component siteName(Identifier site) {
		return Explorers.name(site);
	}

	private static boolean shift() {
		return Minecraft.getInstance().hasShiftDown();
	}

	// ---- drawing ----

	void extract(GuiGraphicsExtractor g, int lx, int ly, int listW, int rows, int scroll, int px, int y, int mouseX, int mouseY) {
		Font font = screen.screenFont();
		if (data == null) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), lx + 4, ly + 4, COLOR_WHITE);
			return;
		}
		switch (mode) {
			case LIST -> {
				extractStaffList(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				StaffS2C.View view = selectedView();
				if (view == null) extractHirePanel(g, font, px, y);
				else extractEmployeePanel(g, font, view, px, y, mouseX, mouseY);
			}
			case PICK_GOODS -> {
				if (hiringExplorer) extractSites(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY); // v1.61
				else extractGoodsList(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				g.textWithWordWrap(font, Component.translatable(hiringExplorer ? "screen.ak_trade_expansion.staff.pick_goods.explorer"
						: hiringCarrier ? "screen.ak_trade_expansion.staff.pick_goods.carrier"
						: "screen.ak_trade_expansion.staff.pick_goods.clerk"), px, y + 38, PANEL_W, COLOR_TEXT, false);
			}
			case PICK_DESTINATION -> {
				extractDestinations(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				extractGoodsHeader(g, font, px, y);
				g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.pick_destination"), px, y + 56, PANEL_W, COLOR_TEXT, false);
			}
			case SETUP -> {
				extractSummary(g, font, lx, ly, listW, rows, scroll);
				extractSetupPanel(g, font, px, y);
			}
			case ORDERS -> {
				extractOrders(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				extractOrderPanel(g, font, px, y);
			}
			case PICK_ORDER -> {
				extractOrderGoods(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				extractOrderPanel(g, font, px, y);
			}
			case PICK_SHARE -> { // Y-6
				extractShareGuilds(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				extractOrderPanel(g, font, px, y);
			}
			case SHARE_SETUP -> {
				extractPage(g, font, shareSummary(), lx, ly, listW, rows, scroll);
				extractSetupPanel(g, font, px, y);
			}
			case ORDER_SETUP -> {
				extractPage(g, font, orderSummary(), lx, ly, listW, rows, scroll);
				extractSetupPanel(g, font, px, y);
			}
			case FIGURE -> {
				extractPage(g, font, figureLines(), lx, ly, listW, rows, scroll);
				StaffS2C.View v = figureView();
				if (v != null) {
					ItemStack stack = stack(v.item());
					g.item(stack, px, y + 34);
					screen.fit(g, personName(v).getString(), px + 18, y + 34, PANEL_W - 18, COLOR_TEXT, false);
					screen.fit(g, goodsName(v, stack).getString(), px + 18, y + 43, PANEL_W - 18, COLOR_DARK, false);
				}
			}
		}
	}

	private void extractStaffList(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		List<StaffS2C.View> staff = data.staff();
		if (staff.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.none"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		StaffS2C.View hovered = null;
		for (int row = 0; row < rows && scroll + row < staff.size(); row++) {
			StaffS2C.View v = staff.get(scroll + row);
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			if (v.id() == selected) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_SELECTED);
			else if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			if (over) hovered = v;
			ItemStack stack = stack(v.item());
			g.item(stack, lx + 2, ry + 1);
			StatusText status = statusText(v);
			int statusWidth = font.width(status.text());
			g.text(font, status.text(), lx + listW - 9 - statusWidth, ry + 5, status.color());
			String label = titledName(v).getString() + "：" + goodsName(v, stack).getString()
					+ (v.role() == CARRIER ? " → " + destinationLabel(v).getString() : "");
			if (!v.atHome()) label += " ＠" + v.homeName().getString();
			screen.fit(g, label, lx + 20, ry + 5, listW - 34 - statusWidth, v.phase() == PHASE_QUIT ? COLOR_GRAY : COLOR_WHITE, true);
		}
		if (hovered != null) g.setTooltipForNextFrame(screen.screenFont(), MarketScreen.wrapTooltip(screen.screenFont(), screen.width, tooltip(hovered)), Optional.empty(), mouseX, mouseY);
	}

	record StatusText(String text, int color) {
	}

	/** Short status of a row: where the employee is or what it waits for, with the minutes left when travelling. */
	static StatusText statusText(StaffS2C.View v) {
		String status = STATUSES[Math.clamp(v.status(), 0, STATUSES.length - 1)];
		String key = "screen.ak_trade_expansion.staff.status." + status;
		int minutes = minutesUntil(v.nextTime());
		return switch (status) {
			case "quit", "home_gone", "unpaid", "wait_funds", "not_dealt", "finds_full", "no_site" -> new StatusText(Component.translatable(key).getString(), COLOR_RED);
			case "paused", "sold_out" -> new StatusText(Component.translatable(key).getString(), COLOR_GRAY);
			case "resting" -> new StatusText(Component.translatable(key, minutes).getString(), COLOR_ORANGE);
			case "working" -> switch (v.phase()) {
				case PHASE_OUTBOUND -> new StatusText(Component.translatable(v.role() == EXPLORER ? "screen.ak_trade_expansion.staff.phase.exploring"
						: "screen.ak_trade_expansion.staff.phase.outbound", minutes).getString(), COLOR_GOLD);
				case PHASE_RETURNING -> new StatusText(Component.translatable("screen.ak_trade_expansion.staff.phase.returning", minutes).getString(), COLOR_GOLD);
				case PHASE_AWAY -> new StatusText(Component.translatable("screen.ak_trade_expansion.staff.phase.away").getString(), COLOR_GREEN);
				default -> new StatusText(Component.translatable(v.role() == CARRIER ? "screen.ak_trade_expansion.staff.phase.home.carrier"
						: v.role() == EXPLORER ? "screen.ak_trade_expansion.staff.phase.home.explorer"
						: "screen.ak_trade_expansion.staff.phase.home.clerk").getString(), COLOR_GREEN);
			};
			default -> new StatusText(Component.translatable(key).getString(), COLOR_ORANGE);
		};
	}

	/** v0.83: "Market B" or, for a carrier choosing it every trip, "every trip (now Market B)". */
	static Component destinationLabel(StaffS2C.View v) {
		return v.roam() ? Component.translatable("screen.ak_trade_expansion.staff.roam.label", v.destinationName()) : v.destinationName();
	}

	/** The tooltip of an employee's row (also the merchant's notebook, v0.83). */
	static List<Component> tooltip(StaffS2C.View v) {
		List<Component> lines = new ArrayList<>();
		ItemStack stack = stack(v.item());
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.title", titledName(v), goodsName(v, stack)));
		String status = STATUSES[Math.clamp(v.status(), 0, STATUSES.length - 1)];
		boolean expedition = status.equals("no_site") && Explorers.expeditionKind(v.goods()) != null; // AB-26 (v1.76)
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.hint." + status + (expedition ? ".expedition" : "")).withStyle(ChatFormatting.GRAY));
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.home", v.homeName()));
		if (v.role() == EXPLORER) { // v1.61: what it did and spent; what its finds are worth is not known
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.explorer", v.trips(), v.lost(), v.sold(), v.stock()));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.explorer.costs", CoinItem.formatCopper(v.wages()),
					CoinItem.formatCopper(v.spent())));
			if (v.skill() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.explorer.skill", percent(v.skill()))); // v1.68
			if (v.food() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.explorer.food", v.food()));
			if (!v.log().isEmpty()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.log").withStyle(ChatFormatting.GOLD));
				for (int i = 0; i < Math.min(6, v.log().size()); i++) lines.add(Component.literal("・").append(v.log().get(i)).withStyle(ChatFormatting.GRAY));
			}
			return lines;
		}
		lines.addAll(skillLines(v)); // AF-9
		if (v.role() == CARRIER) {
			lines.add(v.auto()
					? Component.translatable("screen.ak_trade_expansion.staff.tooltip.route.auto", destinationLabel(v), v.distance(), v.quantity(), v.kinds())
					: Component.translatable("screen.ak_trade_expansion.staff.tooltip.route", destinationLabel(v), v.distance(),
					v.quantity() * v.unit(), CoinItem.formatCopper(v.buyLimit()), CoinItem.formatCopper(v.sellLimit())));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.carrier_totals", v.trips(), CoinItem.formatCopper(v.earned()),
					CoinItem.formatCopper(v.spent()), CoinItem.formatCopper(v.lost())));
			if (v.boughtItems() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.kept", v.boughtItems())); // v1.83
		} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.clerk", CoinItem.formatCopper(v.sellLimit()), v.sold() * v.unit(),
					CoinItem.formatCopper(v.earned())));
			for (StaffS2C.OrderView o : v.orders()) { // v1.11
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.order", stack(o.item()).getHoverName(), o.remaining(),
						CoinItem.formatCopper(o.maxPrice())));
			}
			for (StaffS2C.ShareOrderView o : v.shareOrders()) { // Y-6
				lines.add(Component.translatable(o.sell() ? "screen.ak_trade_expansion.staff.tooltip.shares.sell" : "screen.ak_trade_expansion.staff.tooltip.shares.buy",
						guildName(o.guild()), o.remaining(), CoinItem.formatCopper(o.limit()), CoinItem.formatCopper(o.price())));
			}
			if (v.boughtItems() > 0 || v.spent() > 0) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.bought", v.boughtItems(), CoinItem.formatCopper(v.spent())));
			}
		}
		// v0.83: a clerk is paid a share of its sales too (a daily wage only when set)
		lines.add(v.wage() <= 0
				? Component.translatable(v.role() == CARRIER ? "screen.ak_trade_expansion.staff.tooltip.commission" : "screen.ak_trade_expansion.staff.tooltip.commission.clerk",
				percent(v.commission()), CoinItem.formatCopper(v.wages()))
				: Component.translatable("screen.ak_trade_expansion.staff.tooltip.wages", CoinItem.formatCopper(v.wage()), CoinItem.formatCopper(v.wages())));
		// v1.11: what a clerk paid for its orders is not a loss (the goods are its owner's); it is shown on its own line
		long profit = v.earned() - (v.role() == CARRIER ? v.spent() : 0) - v.wages();
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.profit", (profit < 0 ? "-" : "") + CoinItem.formatCopper(Math.abs(profit)))
				.withStyle(profit >= 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
		if (!v.log().isEmpty()) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.log").withStyle(ChatFormatting.GOLD));
			for (int i = 0; i < Math.min(6, v.log().size()); i++) lines.add(Component.literal("・").append(v.log().get(i)).withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}

	/** AF-9: how skilled a carrier or clerk is, what that brings, and what the next step needs. */
	private static List<Component> skillLines(StaffS2C.View v) {
		boolean carrier = v.role() == CARRIER;
		String key = "screen.ak_trade_expansion.staff.tooltip.level";
		List<Component> lines = new ArrayList<>();
		double gain = 1 - (carrier ? StaffMath.carrierPace(v.level()) : StaffMath.clerkShare(v.level()));
		lines.add(v.level() <= 0 ? Component.translatable(key, v.level(), StaffMath.SKILL_MAX)
				: Component.translatable(key + (carrier ? ".carrier" : ".clerk"), v.level(), StaffMath.SKILL_MAX, percent(gain)));
		long next = carrier ? StaffMath.carrierToNext(v.trips()) : StaffMath.clerkToNext(v.earned());
		if (next > 0) {
			lines.add(Component.translatable(key + (carrier ? ".next.carrier" : ".next.clerk"), carrier ? next : CoinItem.formatCopper(next))
					.withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}

	private void extractHirePanel(GuiGraphicsExtractor g, Font font, int px, int y) {
		StaffS2C.Info info = data.info();
		long hired = data.staff().stream().filter(v -> v.phase() != PHASE_QUIT).count();
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.staff.count", hired, info.maxPerPlayer()).getString(), px, y + 38, PANEL_W,
				COLOR_TEXT, false);
		Component blocker = hireBlocker();
		Component text = blocker != null ? blocker : Component.translatable("screen.ak_trade_expansion.staff.hire_hint");
		// Up to the hire buttons (y + 90; v1.61: three of them).
		wrapped(g, font, text, px, y + 50, PANEL_W, 38, blocker != null ? COLOR_WARNING : COLOR_DARK);
	}

	/**
	 * Draws {@code text} wrapped within {@code width} × {@code height}: shrunk (down to 60%) when the lines do not fit,
	 * and only then cut with "…".
	 */
	static void wrapped(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int width, int height, int color) {
		float scale = 1.0f;
		List<FormattedCharSequence> lines = font.split(text, width);
		while (lines.size() * font.lineHeight * scale > height && scale > 0.6f) {
			scale -= 0.05f;
			lines = font.split(text, (int) (width / scale));
		}
		int maxLines = Math.max(1, (int) (height / (font.lineHeight * scale)));
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		for (int i = 0; i < Math.min(maxLines, lines.size()); i++) {
			FormattedCharSequence line = lines.get(i);
			if (i == maxLines - 1 && lines.size() > maxLines) {
				StringBuilder sb = new StringBuilder();
				line.accept((index, style, codePoint) -> {
					sb.appendCodePoint(codePoint);
					return true;
				});
				String cut = font.plainSubstrByWidth(sb.toString(), (int) (width / scale) - font.width("…")) + "…";
				g.text(font, cut, 0, i * font.lineHeight, color, false);
			} else {
				g.text(font, line, 0, i * font.lineHeight, color, false);
			}
		}
		g.pose().popMatrix();
	}

	/** The panel's line of what an employee holds; {@code full} (or {@code null}) is its tooltip when the line is a short form. */
	private record CargoText(Component line, Component full) {
	}

	/** What {@code v} holds, short enough for the narrow panel not to shrink it: only one count when the other is 0. */
	private static CargoText cargoText(StaffS2C.View v) {
		int stock = v.stock() * v.unit();
		if (v.role() == EXPLORER) { // v1.61: its finds
			return v.food() > 0 ? cargoText("finds.food", v.stock(), v.food()) // v1.68
					: new CargoText(Component.translatable("screen.ak_trade_expansion.staff.finds", v.stock()), null);
		}
		if (v.role() == CARRIER && v.returnItems() > 0) return cargoText("cargo.return", stock, v.returnItems()); // v0.54: with return cargo
		if (v.boughtItems() > 0) { // v1.83: return cargo kept for its owner; v1.11: goods a clerk bought for its orders
			return cargoText(v.role() == CARRIER ? "cargo.kept" : "stock.bought", stock, v.boughtItems());
		}
		return new CargoText(Component.translatable(v.role() == CARRIER ? "screen.ak_trade_expansion.staff.cargo" : "screen.ak_trade_expansion.staff.stock", stock), null);
	}

	private static CargoText cargoText(String kind, int stock, int other) {
		String key = "screen.ak_trade_expansion.staff." + kind;
		return new CargoText(stock > 0 ? Component.translatable(key + ".short", stock, other) : Component.translatable(key + ".only", other),
				Component.translatable(key, stock, other));
	}

	private void extractEmployeePanel(GuiGraphicsExtractor g, Font font, StaffS2C.View v, int px, int y, int mouseX, int mouseY) {
		ItemStack stack = stack(v.item());
		g.item(stack, px, y + 34);
		int nameW = PANEL_W - 18 - (figureButton != null && figureButton.isVisible() ? 18 : 0); // v1.12: room for the villager's button
		screen.fit(g, personName(v).getString(), px + 18, y + 34, nameW, COLOR_TEXT, false);
		screen.fit(g, goodsName(v, stack).getString(), px + 18, y + 43, nameW, COLOR_DARK, false);
		StatusText status = statusText(v);
		screen.fit(g, status.text(), px, y + 53, PANEL_W, status.color() == COLOR_RED ? COLOR_WARNING : status.color() == COLOR_GREEN ? COLOR_OK
				: status.color() == COLOR_GRAY ? COLOR_DARK : 0xFF906010, false);
		// The purse and the goods on lines of their own (one line was too narrow for both).
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.staff.purse", CoinItem.formatCopper(v.purse())).getString(), px, y + 62, PANEL_W,
				COLOR_TEXT, false);
		CargoText cargo = cargoText(v);
		screen.fit(g, cargo.line().getString(), px, y + 71, PANEL_W, COLOR_TEXT, false);
		if (cargo.full() != null && mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 70 && mouseY < y + 80) {
			g.setTooltipForNextFrame(font, font.split(cargo.full(), 200), mouseX, mouseY);
		}
		if (!v.atHome() && v.phase() != PHASE_QUIT) {
			// Up to the pause button (y + 125).
			wrapped(g, font, Component.translatable("screen.ak_trade_expansion.staff.not_home", v.homeName()), px, y + 82, PANEL_W, 42, COLOR_DARK);
		} else if (!v.atHome()) {
			// No buttons below: room down to the bottom of the panel.
			wrapped(g, font, Component.translatable("screen.ak_trade_expansion.staff.quit_not_home", v.homeName()), px, y + 82, PANEL_W, 72, COLOR_WARNING);
		}
		// Quit at home: the money buttons take the space; "Settle" explains itself in its tooltip.
	}

	private void extractGoodsHeader(GuiGraphicsExtractor g, Font font, int px, int y) {
		GoodView view = goodView(goods);
		if (view == null) return;
		ItemStack stack = view.displayStack();
		g.item(stack, px, y + 36);
		screen.fit(g, stack.getHoverName().getString(), px + 18, y + 40, PANEL_W - 18, COLOR_TEXT, false);
	}

	private void extractGoodsList(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		List<GoodView> list = pickableGoods();
		if (list.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.no_goods"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		int extra = autoRows();
		for (int row = 0; row < rows && scroll + row < list.size() + extra; row++) {
			int ry = ly + row * ROW_H;
			if (scroll + row < extra) {
				extractAutoRow(g, font, lx, ry, listW, mouseX, mouseY);
				continue;
			}
			GoodView view = list.get(scroll + row - extra);
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			ItemStack stack = view.displayStack();
			g.item(stack, lx + 2, ry + 1);
			String right;
			int color = COLOR_GOLD;
			List<Component> tip = new ArrayList<>();
			if (hiringCarrier) {
				StaffS2C.CarrierHint h = carrierHint(view.goods());
				if (h == null) {
					right = carrierHints == null ? "…" : Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
					color = COLOR_GRAY;
				} else if (h.units() > 0 && h.profit() > 0) {
					right = Component.translatable("screen.ak_trade_expansion.staff.hint.profit", CoinItem.formatCopper(h.profit())).getString();
					color = COLOR_GREEN;
					tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.carrier", h.destinationName(), h.units() * view.unit(),
							CoinItem.formatCopper(h.profit())));
				} else {
					right = Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
					color = COLOR_GRAY;
					tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.carrier.none"));
				}
			} else {
				StaffS2C.ClerkHint h = clerkHint(view.goods());
				int held = heldUnits(view.goods()) * view.unit();
				right = h == null ? Component.translatable("screen.ak_trade_expansion.staff.price.sell_held", CoinItem.formatCopper(sellPriceHere(view)), held).getString()
						: Component.translatable("screen.ak_trade_expansion.staff.hint.clerk.row", CoinItem.formatCopper(h.revenue()), held).getString();
				color = held > 0 ? COLOR_GOLD : COLOR_GRAY;
				if (h != null) {
					tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.clerk", CoinItem.formatCopper(h.limit()), h.items(),
							CoinItem.formatCopper(h.revenue())));
				}
			}
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, color);
			screen.fit(g, stack.getHoverName().getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_WHITE, true);
			if (over && mouseX < lx + 18) g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
			else if (over && !tip.isEmpty()) {
				tip.addFirst(stack.getHoverName());
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	/** v0.48.1: the おまかせ row of a carrier's goods list (chest icon, the best expected profit of all goods together). */
	private void extractAutoRow(GuiGraphicsExtractor g, Font font, int lx, int ry, int listW, int mouseX, int mouseY) {
		boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
		g.fill(lx, ry, lx + listW, ry + ROW_H, over ? COLOR_HOVER : 0xFF7A8A6A);
		g.item(new ItemStack(net.minecraft.world.item.Items.CHEST), lx + 2, ry + 1);
		StaffS2C.CarrierHint h = carrierHint(Employee.AUTO);
		String right;
		int color;
		if (h == null) {
			right = carrierHints == null ? "…" : Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
			color = COLOR_GRAY;
		} else if (h.profit() > 0) {
			right = Component.translatable("screen.ak_trade_expansion.staff.hint.profit", CoinItem.formatCopper(h.profit())).getString();
			color = COLOR_GREEN;
		} else {
			right = Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
			color = COLOR_GRAY;
		}
		int rw = font.width(right);
		g.text(font, right, lx + listW - 9 - rw, ry + 5, color);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.staff.auto.row").getString(), lx + 20, ry + 5, listW - 34 - rw, COLOR_GOLD, true);
		if (over) {
			List<Component> tip = new ArrayList<>();
			tip.add(Component.translatable("screen.ak_trade_expansion.staff.auto.row"));
			tip.add(Component.translatable("screen.ak_trade_expansion.staff.auto.tooltip").withStyle(ChatFormatting.GRAY));
			if (h != null && h.profit() > 0) {
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.auto", h.destinationName(), h.units(), CoinItem.formatCopper(h.profit()))
						.withColor(COLOR_GREEN));
			} else if (h != null) {
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.hint.carrier.none").withStyle(ChatFormatting.GRAY));
			}
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
		}
	}

	private void extractDestinations(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		if (destinations == null || !goodsMatch()) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), lx + 4, ly + 4, COLOR_WHITE);
			return;
		}
		List<StaffS2C.Destination> sorted = sortedDestinations();
		if (sorted.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.no_destinations", (long) data.info().maxDistance()),
					lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		GoodView here = goodView(goods);
		int unit = unit(here);
		for (int row = 0; row < rows && scroll + row < sorted.size(); row++) {
			StaffS2C.Destination d = sorted.get(scroll + row);
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			String price;
			int color;
			if (d.sellPrice() < 0) {
				price = Component.translatable("screen.ak_trade_expansion.not_buying").getString();
				color = COLOR_RED;
			} else if (totalProfit(d) > 0) {
				price = Component.translatable("screen.ak_trade_expansion.staff.hint.profit", CoinItem.formatCopper(totalProfit(d))).getString();
				color = COLOR_GREEN;
			} else {
				price = Component.translatable("screen.ak_trade_expansion.staff.hint.none").getString();
				color = COLOR_GRAY;
			}
			int pw = font.width(price);
			g.text(font, price, lx + listW - 9 - pw, ry + 5, color);
			String where = roam(d) ? "" : Directions.of(d.dx(), d.dz()) + " " + d.distance() + "m";
			int ww = font.width(where);
			g.text(font, where, lx + listW - 15 - pw - ww, ry + 5, COLOR_GRAY);
			screen.fit(g, d.name().getString(), lx + 4, ry + 5, listW - 24 - pw - ww, COLOR_WHITE, true);
			if (over) {
				List<Component> lines = new ArrayList<>();
				lines.add(d.name());
				if (roam(d)) lines.add(Component.translatable("screen.ak_trade_expansion.staff.roam.tooltip", data.info().roamChoices()).withStyle(ChatFormatting.GRAY));
				if (auto()) {
					lines.add(autoLine(d));
				} else {
					lines.add(Component.translatable("screen.ak_trade_expansion.staff.destination.tooltip", CoinItem.formatCopper(Math.max(0, d.buyPrice())),
							d.sellPrice() < 0 ? Component.translatable("screen.ak_trade_expansion.not_buying").getString() : CoinItem.formatCopper(d.sellPrice()))
							.withStyle(ChatFormatting.GRAY));
					lines.add(recommendLine(d, unit));
					d.outlook().ifPresent(o -> lines.addAll(outlookLines(o))); // v0.79 school
				}
				Component back = returnLine(d);
				if (back != null) lines.add(back);
				lines.add(travelLine(d.distance(), d.travelMultiplier(), d.accidentMultiplier()).withStyle(ChatFormatting.GRAY));
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, lines), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	/**
	 * "片道 約 6分・事故の確率 7%", with the harbor and watchtower multipliers the server worked out for that route
	 * (the same as the trip itself).
	 */
	private net.minecraft.network.chat.MutableComponent travelLine(int distance, double travelMultiplier, double accidentMultiplier) {
		StaffS2C.Info info = data.info();
		StaffS2C.View working = changedView(); // AF-9: a carrier hired already may be faster
		if (working == null && editing >= 0) working = data.staff().stream().filter(v -> v.id() == editing).findFirst().orElse(null);
		double pace = working == null ? 1 : StaffMath.carrierPace(working.level());
		long ticks = StaffMath.travelTicks(distance, info.blocksPerDay(), travelMultiplier * pace);
		double chance = StaffMath.accidentChance(distance, info.accidentBase(), info.accidentPerThousand(), info.accidentMax()) * accidentMultiplier;
		return Component.translatable("screen.ak_trade_expansion.staff.travel", minutes(ticks), percent(chance));
	}

	/** The setup page: what the employee will do and what it costs. */
	private void extractSummary(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll) {
		List<Component> lines = new ArrayList<>();
		StaffS2C.Info info = data.info();
		GoodView view = goodView(goods);
		Component item = view == null ? Component.literal(String.valueOf(goods)) : view.displayStack().getHoverName();
		StaffS2C.View edited = editing < 0 ? null : data.staff().stream().filter(v -> v.id() == editing).findFirst().orElse(null);
		if (hiringExplorer) { // v1.61
			extractPage(g, font, explorerSummary(), lx, ly, listW, rows, scroll);
			return;
		}
		if (hiringCarrier) {
			Component to = destination != null ? destination.name() : edited != null ? edited.destinationName() : Component.empty();
			int distance = destination != null ? destination.distance() : edited != null ? edited.distance() : 0;
			double travelMultiplier = destination != null ? destination.travelMultiplier() : edited != null ? edited.travelMultiplier() : 1.0;
			double accidentMultiplier = destination != null ? destination.accidentMultiplier() : edited != null ? edited.accidentMultiplier() : 1.0;
			StaffS2C.Destination d = setupDestination();
			boolean roaming = d != null ? roam(d) : edited != null && edited.roam(); // v0.83
			// v0.54: the return cargo's expected profit right after the trip's own (the explanations below are long; on
			// small screens the page scrolls and its first lines are seen first).
			Component back = info.backhaul() && d != null ? returnLine(d) : null;
			if (auto()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.auto", to).withColor(COLOR_GOLD));
				lines.add(travelLine(distance, travelMultiplier, accidentMultiplier));
				if (d != null) lines.add(autoLine(d));
				if (back != null) lines.add(back);
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.auto.how", quantity));
				if (roaming) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.roam", info.roamChoices()));
			} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier", item, to).withColor(COLOR_GOLD));
			lines.add(travelLine(distance, travelMultiplier, accidentMultiplier));
			if (d != null) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.prices", CoinItem.formatCopper(Math.max(0, d.buyPrice())),
						d.sellPrice() < 0 ? Component.translatable("screen.ak_trade_expansion.not_buying").getString() : CoinItem.formatCopper(d.sellPrice())));
				lines.add(recommendLine(d, unit(view)));
				d.outlook().ifPresent(o -> lines.addAll(outlookLines(o))); // v0.79 school
				if (back != null) lines.add(back);
			}
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier.how", quantity * unit(view), CoinItem.formatCopper(buyLimit),
					CoinItem.formatCopper(sellLimit)));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier.auto"));
			if (roaming) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.roam", info.roamChoices()));
			}
			if (info.backhaul()) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.return")); // v0.54: return cargo
			// v1.81: with no wait the leftovers are brought back, otherwise they go at any price after it
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier.wait" + (info.maxWaitDays() > 0 ? ".clear" : ""),
					minutes(Math.round(info.maxWaitDays() * PriceModel.TICKS_PER_DAY))));
			lines.add(info.quitChance() > 0 ? Component.translatable("screen.ak_trade_expansion.staff.summary.accident.quit", percent(info.quitChance()))
					: Component.translatable("screen.ak_trade_expansion.staff.summary.accident"));
			// v0.83: after the explanations (on small screens the first lines are seen first)
			if (!auto()) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.carrier.one").withStyle(ChatFormatting.GRAY));
		} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.clerk", item).withColor(COLOR_GOLD));
			if (view != null) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.clerk.price", CoinItem.formatCopper(sellPriceHere(view))));
			}
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.clerk.how", CoinItem.formatCopper(sellLimit)));
			StaffS2C.ClerkHint hint = clerkHint(goods);
			if (hint != null) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.hint.clerk", CoinItem.formatCopper(hint.limit()), hint.items(),
						CoinItem.formatCopper(hint.revenue())).withColor(COLOR_GREEN));
			}
			if (editing < 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.clerk.held", heldUnits(goods) * unit(view)));
		}
		StaffS2C.View old = changedView();
		if (old != null && (old.stock() > 0 || old.returnItems() > 0)) {
			// Right after the first line: on small screens the page scrolls, and the first lines are seen first.
			lines.add(Math.min(1, lines.size()), Component.translatable("screen.ak_trade_expansion.staff.summary.change", old.stock() * (old.auto() ? 1 : old.unit()) + old.returnItems())
					.withColor(COLOR_GOLD));
		}
		if (editing < 0 && changing < 0) {
			lines.add(hiringCarrier
					? Component.translatable("screen.ak_trade_expansion.staff.summary.cost.carrier", CoinItem.formatCopper(info.carrierFee()), percent(info.commission()))
					: Component.translatable("screen.ak_trade_expansion.staff.summary.cost", CoinItem.formatCopper(info.clerkFee()), percent(info.clerkCommission())));
		if (!hiringCarrier && info.clerkWage() > 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.cost.clerk_wage", CoinItem.formatCopper(info.clerkWage())));
		}
			if (hiringCarrier && info.carrierWage() > 0) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.cost.carrier_wage", CoinItem.formatCopper(info.carrierWage())));
			}
			lines.add(hiringCarrier // AF-9
					? Component.translatable("screen.ak_trade_expansion.staff.summary.skill.carrier", percent(1 - StaffMath.carrierPace(StaffMath.SKILL_MAX)))
					: Component.translatable("screen.ak_trade_expansion.staff.summary.skill.clerk", percent(1 - StaffMath.clerkShare(StaffMath.SKILL_MAX))));
			lines.add(Component.translatable(hiringCarrier ? "screen.ak_trade_expansion.staff.summary.purse.carrier"
					: "screen.ak_trade_expansion.staff.summary.purse.clerk").withStyle(ChatFormatting.GRAY));
		}
		extractPage(g, font, lines, lx, ly, listW, rows, scroll);
	}

	/** A page of text in the list area, scrolled by line when it is longer (v0.77). */
	private void extractPage(GuiGraphicsExtractor g, Font font, List<Component> lines, int lx, int ly, int listW, int rows, int scroll) {
		int top = ly + 3;
		int bottom = ly + rows * ROW_H - 2;
		int visible = Math.max(1, (bottom - top) / LINE_H);
		List<FormattedCharSequence> parts = wrap(font, lines, listW - 8);
		if (parts.size() > visible) parts = wrap(font, lines, listW - 8 - SCROLLBAR_W); // v0.77: room for the scrollbar
		summaryTotal = parts.size();
		summaryVisible = visible;
		int first = Math.clamp(scroll, 0, Math.max(0, parts.size() - visible));
		for (int i = first; i < parts.size() && i < first + visible; i++) {
			g.text(font, parts.get(i), lx + 4, top + (i - first) * LINE_H, COLOR_WHITE);
		}
	}

	private static List<FormattedCharSequence> wrap(Font font, List<Component> lines, int width) {
		List<FormattedCharSequence> parts = new ArrayList<>();
		for (Component line : lines) parts.addAll(font.split(line, width));
		return parts;
	}

	/** v0.48.1: "今なら1往復 約40個（5種類）・見込み +60c" of an automatic carrier. */
	private static Component autoLine(StaffS2C.Destination d) {
		if (d.units() <= 0 || d.profit() <= 0) return Component.translatable("screen.ak_trade_expansion.staff.hint.carrier.none").withColor(COLOR_GRAY);
		return Component.translatable("screen.ak_trade_expansion.staff.hint.auto.trip", d.units(), d.kinds(), CoinItem.formatCopper(d.profit())).withColor(COLOR_GREEN);
	}

	/** v0.54: "帰り荷：今なら 約30個（4種類）・見込み +25c", or null when there is none now. */
	private static Component returnLine(StaffS2C.Destination d) {
		if (d.returnItems() <= 0 || d.returnProfit() <= 0) return null;
		return Component.translatable("screen.ak_trade_expansion.staff.hint.return", d.returnItems(), d.returnKinds(), CoinItem.formatCopper(d.returnProfit()))
				.withColor(COLOR_GREEN);
	}

	/**
	 * v0.79 school: what moves the price at the destination and how long it lasts, e.g. "学舎の見立て：品不足 ×1.80（あと2日）",
	 * so the player knows whether the price there will still be high when the carrier arrives.
	 */
	private static List<Component> outlookLines(StaffS2C.Outlook o) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.outlook").withColor(COLOR_GOLD));
		if (o.shortage() != 1.0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.outlook.shortage", String.format(java.util.Locale.ROOT, "×%.2f", o.shortage()),
					o.shortageDays()).withStyle(ChatFormatting.GRAY));
		}
		if (o.trend() != 1.0) {
			lines.add(Component.translatable(o.trend() > 1 ? "screen.ak_trade_expansion.staff.outlook.trend_up" : "screen.ak_trade_expansion.staff.outlook.trend_down",
					String.format(java.util.Locale.ROOT, "×%.2f", o.trend()), o.trendDays()).withStyle(ChatFormatting.GRAY));
		}
		o.rivalGuild().ifPresent(g -> lines.add(Component.translatable(o.rivalBuying() ? "screen.ak_trade_expansion.staff.outlook.rival_buying"
				: "screen.ak_trade_expansion.staff.outlook.rival_selling", RivalGuilds.name(g),
				o.rivalDays() <= 0 ? Component.translatable("screen.ak_trade_expansion.rival.today")
						: Component.translatable("screen.ak_trade_expansion.rival.days_left", o.rivalDays())).withStyle(ChatFormatting.GRAY)));
		o.event().ifPresent(e -> lines.add(Component.translatable("screen.ak_trade_expansion.staff.outlook.event", // V-5
				MarketEvents.name(e.event()), String.format(java.util.Locale.ROOT, "×%.2f", e.multiplier()),
				e.daysLeft() <= 0 ? Component.translatable("screen.ak_trade_expansion.rival.today")
						: Component.translatable("screen.ak_trade_expansion.rival.days_left", e.daysLeft())).withStyle(ChatFormatting.GRAY)));
		return lines;
	}

	/** v0.48.1: "おすすめ：上限 66c・下限 70c、今なら1往復 約12個・見込み +45c". */
	private static Component recommendLine(StaffS2C.Destination d, int unit) {
		if (d.units() <= 0 || d.profit() <= 0) return Component.translatable("screen.ak_trade_expansion.staff.hint.carrier.none").withColor(COLOR_GRAY);
		return Component.translatable("screen.ak_trade_expansion.staff.hint.recommend", CoinItem.formatCopper((long) Math.ceil(d.buyLimit() * 1.05)),
				CoinItem.formatCopper(d.sellLimit()), d.units() * unit, CoinItem.formatCopper(d.profit())).withColor(COLOR_GREEN);
	}

	private static int unit(GoodView view) {
		return view == null ? 1 : view.unit();
	}

	private void extractSetupPanel(GuiGraphicsExtractor g, Font font, int px, int y) {
		for (int row = 0; row < spinners.length; row++) {
			if (!spinnerShown(row)) continue;
			int slot = spinnerSlot(row);
			// Move the row's buttons to its slot (rows that are not shown leave no gap).
			int by = y + 45 + slot * 26;
			spinners[row][0].setY(by);
			spinners[row][1].setY(by);
			String label = switch (row) {
				case 0 -> Component.translatable(mode == Mode.SHARE_SETUP ? (shareSell ? "screen.ak_trade_expansion.staff.setup.share_count.sell"
						: "screen.ak_trade_expansion.staff.setup.share_count.buy") : mode == Mode.ORDER_SETUP ? "screen.ak_trade_expansion.staff.setup.order_count"
						: hiringCarrier ? "screen.ak_trade_expansion.staff.setup.quantity" : "screen.ak_trade_expansion.staff.setup.deposit").getString();
				case 1 -> Component.translatable(mode == Mode.SHARE_SETUP ? (shareSell ? "screen.ak_trade_expansion.staff.setup.share_price.sell"
						: "screen.ak_trade_expansion.staff.setup.share_price.buy") : mode == Mode.ORDER_SETUP ? "screen.ak_trade_expansion.staff.setup.order_limit"
						: "screen.ak_trade_expansion.staff.setup.buy_limit").getString();
				default -> Component.translatable("screen.ak_trade_expansion.staff.setup.sell_limit").getString();
			};
			screen.fit(g, label, px, by - 9, PANEL_W, COLOR_TEXT, false);
			GoodView view = setupOrder() ? null : goodView(goods); // v1.11: specials are traded one at a time
			String value = switch (row) {
				case 0 -> "×" + quantity * unit(view);
				case 1 -> CoinItem.formatCopper(buyLimit);
				default -> CoinItem.formatCopper(sellLimit);
			};
			int vw = Math.min(font.width(value), 48);
			screen.fit(g, value, px + 39 - vw / 2, by + 3, 48, COLOR_TEXT, false);
		}
		g.text(font, Component.translatable("screen.ak_trade_expansion.staff.setup.shift"), px, y + 112, COLOR_DARK, false);
	}

	// ---- helpers ----

	private static ItemStack stack(Identifier item) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(item));
	}

	/** AF-9: its name alone (the narrow right panel: the list beside it says what it does). */
	private static Component personName(StaffS2C.View v) {
		return Component.translatable(ResidentMath.nameKey(v.name()));
	}

	/** AF-9: "carrier Hanna". */
	static Component titledName(StaffS2C.View v) {
		return Component.translatable("staff.ak_trade_expansion.named", role(v.role()), personName(v));
	}

	static Component role(int role) {
		return Component.translatable("staff.ak_trade_expansion.role." + switch (role) {
			case CARRIER -> "carrier";
			case EXPLORER -> "explorer";
			default -> "clerk";
		});
	}

	// ---- v1.61 (Q-7): the explorer ----

	/** The sites an explorer may go to: name, days and chance of success. */
	private void extractSites(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int mouseX, int mouseY) {
		List<StaffS2C.Site> sites = data.sites();
		if (sites.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.no_sites"), lx + 4, ly + 4, listW - 12, COLOR_WHITE, false);
			return;
		}
		StaffS2C.View old = changedView();
		for (int row = 0; row < rows && scroll + row < sites.size(); row++) {
			StaffS2C.Site s = sites.get(scroll + row);
			int ry = ly + row * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - 6 && mouseY >= ry && mouseY < ry + ROW_H;
			boolean current = old != null && s.site().equals(old.goods());
			if (current) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_SELECTED);
			else if (over) g.fill(lx, ry, lx + listW, ry + ROW_H, COLOR_HOVER);
			g.item(stack(s.icon()), lx + 2, ry + 1);
			double success = successOf(s, old);
			String right = (s.reachable() ? Component.translatable("screen.ak_trade_expansion.staff.site.row", days(s.days()), percent(success))
					: Component.translatable(s.distance() == StaffS2C.Site.SEARCHING ? "screen.ak_trade_expansion.staff.site.searching" : "screen.ak_trade_expansion.staff.site.not_near")).getString(); // v1.68
			int rw = font.width(right);
			g.text(font, right, lx + listW - 9 - rw, ry + 5, !s.reachable() ? COLOR_GRAY : success >= 0.75 ? COLOR_GREEN : success >= 0.6 ? COLOR_GOLD : COLOR_ORANGE);
			screen.fit(g, siteName(s.site()).getString(), lx + 20, ry + 5, listW - 34 - rw, s.reachable() ? COLOR_WHITE : COLOR_GRAY, true);
			if (over) {
				List<Component> tip = new ArrayList<>();
				tip.add(siteName(s.site()));
				tip.add(Component.translatable("screen.ak_trade_expansion.staff.site.tooltip", days(s.days()), percent(success), s.rolls(),
						CoinItem.formatCopper(s.fee()), s.provisions()).withStyle(ChatFormatting.GRAY));
				if (s.distance() >= 0) tip.add(Component.translatable(distanceKey(s), String.format("%,d", s.distance())).withStyle(ChatFormatting.GRAY)); // v1.68
				else if (!s.reachable()) {
					tip.add(Component.translatable(s.distance() == StaffS2C.Site.SEARCHING ? "screen.ak_trade_expansion.staff.site.searching.tooltip" : "screen.ak_trade_expansion.staff.site.not_near.tooltip")
							.withStyle(ChatFormatting.RED));
				}
				if (s.minutesLeft() > 0) tip.add(worldEnds(s).withStyle(ChatFormatting.YELLOW)); // AB-26 (v1.76)
				g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
			}
		}
	}

	private static String distanceKey(StaffS2C.Site s) {
		return Explorers.expeditionKind(s.site()) != null ? "screen.ak_trade_expansion.staff.site.distance.expedition" : "screen.ak_trade_expansion.staff.site.distance";
	}

	/** AB-26 (v1.76): "the resource world is made anew in 5 h 20 min" (real time). */
	private static net.minecraft.network.chat.MutableComponent worldEnds(StaffS2C.Site s) {
		return Component.translatable("screen.ak_trade_expansion.staff.site.world_ends", s.minutesLeft() / 60, s.minutesLeft() % 60);
	}

	/** v1.68: the chance of success at {@code s} for {@code explorer} (its experience counts), or for a new one ({@code null}). */
	private static double successOf(StaffS2C.Site s, StaffS2C.View explorer) {
		return explorer == null ? s.success() : ExplorerMath.skilledSuccess(s.success(), explorer.skill());
	}

	/** v1.68: food the player carries that an explorer takes. */
	private static int heldFood() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? 0 : Explorers.foodHeld(mc.player);
	}

	/** The explanation of the explorer being hired (or sent to another site). */
	private List<Component> explorerSummary() {
		List<Component> lines = new ArrayList<>();
		StaffS2C.Info info = data.info();
		StaffS2C.Site s = site(goods);
		if (s == null) return lines;
		String name = siteName(s.site()).getString(); // plain text: a component argument made the line wrap at its end
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer", name).withColor(COLOR_GOLD));
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.trip", days(s.days()),
				minutes(Math.round(s.days() * PriceModel.TICKS_PER_DAY)), percent(successOf(s, changedView()))));
		if (s.distance() >= 0) lines.add(Component.translatable(distanceKey(s), String.format("%,d", s.distance()))); // v1.68
		if (Explorers.expeditionKind(s.site()) != null) { // AB-26 (v1.76)
			if (s.minutesLeft() > 0) lines.add(worldEnds(s));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.expedition").withStyle(ChatFormatting.YELLOW));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.cost", CoinItem.formatCopper(s.fee()), s.provisions()));
		if (info.explorerMaxFood() > 0 && s.provisions() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.food")); // v1.68
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.found", name, s.rolls()));
		lines.add(info.quitChance() > 0
				? Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.fail.quit", days(info.explorerRestDays()), percent(info.quitChance()))
				: Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.fail", days(info.explorerRestDays())));
		if (info.explorerSkillPerSuccess() > 0 && info.explorerSkillMax() > 0) { // v1.68
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.skill", percent(info.explorerSkillPerSuccess()), percent(info.explorerSkillMax())));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.explorer.finds", info.explorerMaxFinds()));
		if (changing < 0) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.cost.explorer", CoinItem.formatCopper(info.explorerFee())));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.summary.purse.explorer").withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}

	/** "2" or "2.5" (days). */
	private static String days(double days) {
		return days == Math.rint(days) ? String.valueOf((long) days) : String.format(Locale.ROOT, "%.1f", days);
	}

	private static Component reputationName(int level) {
		return Component.translatable("screen.ak_trade_expansion.reputation.level." + Math.clamp(level, 0, 5));
	}

	private static int minutes(long ticks) {
		return (int) Math.max(1, Math.ceil(ticks / (double) PriceModel.TICKS_PER_DAY * 20));
	}

	private static int minutesUntil(long time) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return 0;
		long left = time - MarketClock.now(mc.level);
		return left <= 0 ? 0 : minutes(left);
	}

	static String percent(double rate) {
		double value = Math.round(rate * 1000) / 10.0;
		return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
	}
}
