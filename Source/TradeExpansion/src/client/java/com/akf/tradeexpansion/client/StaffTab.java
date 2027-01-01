package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StaffS2C;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

import static com.akf.tradeexpansion.client.StaffLabels.*;

/**
 * The staff tab of the trade screen (design Q, v0.48): the player's employees (all markets), hiring a carrier (good →
 * destination → settings) or a clerk (good → settings), and the selected employee's purse, goods and settings.
 * All changes are made by the server ({@link StaffRequestC2S}); the list is asked for again every few seconds.
 */
final class StaffTab {
	/** Ticks between list requests while the tab is open. */
	private static final int REFRESH_TICKS = 100;
	/** v1.68: while the server looks for the sites near this market. */
	private static final int SEARCH_REFRESH_TICKS = 15;

	/**
	 * v1.11: ORDERS (a clerk's orders), PICK_ORDER (a good to order), ORDER_SETUP (its count and highest price).
	 * Y-6 (v1.77): PICK_SHARE (a guild), SHARE_SETUP (shares and the price waited for).
	 */
	enum Mode { LIST, PICK_GOODS, PICK_DESTINATION, SETUP, ORDERS, PICK_ORDER, ORDER_SETUP, PICK_SHARE, SHARE_SETUP, FIGURE }

	final MarketScreen screen;
	StaffS2C data;
	Mode mode = Mode.LIST;
	/** Selected employee id on the list, or -1. */
	private int selected = -1;
	/** Hiring: carrier (true) or clerk; the good and the destination chosen so far. Editing: {@link #editing} &gt;= 0. */
	boolean hiringCarrier;
	/** v1.61: hiring (or changing) an explorer: {@link #goods} is the site. */
	boolean hiringExplorer;
	Identifier goods;
	StaffS2C.Destination destination;
	int editing = -1;
	/** v0.48.3: the employee whose good / destination is being chosen again, or -1 (a new hire). */
	int changing = -1;
	/** Destinations of {@link #destinationGoods} from the server ({@code null} while asked for). */
	List<StaffS2C.Destination> destinations;
	private Identifier destinationGoods;
	/** v0.48.1: recommendations of every good here ({@code null} while asked for). */
	List<StaffS2C.CarrierHint> carrierHints;
	private List<StaffS2C.ClerkHint> clerkHints;
	/** Setup values: units per trip (carrier) or left with the clerk, highest buy price, lowest sell price. */
	int quantity;
	long buyLimit;
	long sellLimit;
	private int refresh;
	private boolean pending;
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
	private final StaffOrders orderPages;
	private final StaffPickLists pickLists;
	final StaffSummary summary;
	/** v1.12: the employee whose villager is shown on the FIGURE page, or -1. */
	private int figureId = -1;

	StaffTab(MarketScreen screen) {
		this.screen = screen;
		this.orderPages = new StaffOrders(screen, this);
		this.pickLists = new StaffPickLists(screen, this);
		this.summary = new StaffSummary(screen, this);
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
		ordersButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.orders"), b -> orderPages.openOrders(), px + 40, y + 140, 38, 14));
		figureButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.figure"), b -> openFigure(), px + PANEL_W - 16, y + 33, 16, 14));
		hideButton = add.apply(Button.builder(Component.empty(), b -> sendFigure(StaffRequestC2S.Action.HIDE, figureView() != null && !figureView().hidden() ? 1 : 0))
				.bounds(px, y + 60, PANEL_W, 14).build());
		standButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.staff.figure.stand"), b -> sendFigure(StaffRequestC2S.Action.STAND, 1))
				.bounds(px, y + 78, PANEL_W, 14).build());
		standAutoButton = add.apply(FittedButton.create(Component.translatable("screen.ak_trade_expansion.staff.figure.auto"),
				b -> sendFigure(StaffRequestC2S.Action.STAND, 0), px, y + 96, PANEL_W, 14));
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
			boolean orders = home && !quit && view.role() == CLERK && (data.info().clerkOrders() > 0 || data.info().shareOrders() > 0 || StaffOrders.orderCount(view) > 0);
			ordersButton.setVisible(orders);
			ordersButton.active = !pending;
			ordersButton.setMessage(StaffOrders.orderCount(view) == 0 ? Component.translatable("screen.ak_trade_expansion.staff.orders")
					: Component.translatable("screen.ak_trade_expansion.staff.orders.count", StaffOrders.orderCount(view)));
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
		boolean setup = shown && (mode == Mode.SETUP || orderPages.setupOrder());
		confirmButton.setVisible(setup);
		for (int row = 0; row < spinners.length; row++) {
			boolean visible = setup && spinnerShown(row);
			spinners[row][0].setVisible(visible);
			spinners[row][1].setVisible(visible);
		}
		if (setup && data != null && orderPages.setupOrder()) { // v1.11
			confirmButton.setMessage(Component.translatable(quantity <= 0 ? "screen.ak_trade_expansion.staff.order.cancel"
					: orderPages.orderExists ? "screen.ak_trade_expansion.staff.apply" : "screen.ak_trade_expansion.staff.order.confirm"));
			confirmButton.active = !pending && goods != null && (quantity > 0 || orderPages.orderExists);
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
		if (newData.orders()) orderPages.orderGoods = newData.orderGoods();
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
		if (orderPages.orderMode() && orderPages.orderView() == null) { // the clerk was let go
			mode = Mode.LIST;
			orderPages.orderClerk = -1;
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

	StaffS2C.CarrierHint carrierHint(Identifier goodsId) {
		if (carrierHints == null) return null;
		for (StaffS2C.CarrierHint h : carrierHints) if (h.goods().equals(goodsId)) return h;
		return null;
	}

	StaffS2C.ClerkHint clerkHint(Identifier goodsId) {
		if (clerkHints == null) return null;
		for (StaffS2C.ClerkHint h : clerkHints) if (h.goods().equals(goodsId)) return h;
		return null;
	}

	/** Destinations, the most profitable first (then the nearest). */
	List<StaffS2C.Destination> sortedDestinations() {
		if (destinations == null || !goodsMatch()) return List.of();
		List<StaffS2C.Destination> list = new ArrayList<>(destinations);
		// v0.83: "choose every trip" first, then the most profitable
		list.sort(java.util.Comparator.comparing((StaffS2C.Destination d) -> !roam(d)).thenComparingLong((StaffS2C.Destination d) -> -totalProfit(d))
				.thenComparingInt(StaffS2C.Destination::distance));
		return list;
	}

	/** v0.83: the row of a carrier choosing its destination every trip. */
	static boolean roam(StaffS2C.Destination d) {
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
	static long totalProfit(StaffS2C.Destination d) {
		return (d.units() > 0 ? Math.max(0, d.profit()) : 0) + (d.returnItems() > 0 ? Math.max(0, d.returnProfit()) : 0);
	}

	/** The destination entry of the carrier being set up (a new hire's choice, or the edited carrier's destination). */
	StaffS2C.Destination setupDestination() {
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

	StaffS2C.View changedView() {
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
			case ORDER_SETUP -> orderPages.orderExists ? Mode.ORDERS : Mode.PICK_ORDER; // v1.11
			case PICK_ORDER, PICK_SHARE -> Mode.ORDERS;
			case SHARE_SETUP -> orderPages.orderExists ? Mode.ORDERS : Mode.PICK_SHARE; // Y-6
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
			if (goods == null || orderPages.orderView() == null) return;
			request = new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.ORDER, orderPages.orderClerk, goods, -1, quantity, buyLimit, 0, 0,
					screen.payingByCard());
		} else if (mode == Mode.SHARE_SETUP) { // Y-6
			if (goods == null || orderPages.orderView() == null) return;
			request = new StaffRequestC2S(screen.marketId(), StaffRequestC2S.Action.ORDER_SHARES, orderPages.orderClerk, goods, -1, quantity, buyLimit, 0,
					orderPages.shareSell ? 1 : 0, false);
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
		if (orderPages.setupOrder()) return row < 2; // v1.11: items to buy, highest price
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
		if (orderPages.setupOrder()) { // v1.11
			int most = mode == Mode.ORDER_SETUP ? data.info().clerkCapacity() : screen.stocks() == null ? 1 : screen.stocks().maxShares();
			if (row == 0) quantity = Math.clamp(quantity + direction * (large ? 10 : 1), orderPages.orderExists ? 0 : 1, Math.max(1, most));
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
			case ORDERS -> orderPages.orderRows().size();
			case PICK_SHARE -> orderPages.pickableShares().size();
			case PICK_ORDER -> orderPages.pickableOrders().size();
		};
	}

	/** The list scrolls (and its rows are clicked) on every mode but the setup (a page of text, see {@link #summaryOverflows}). */
	boolean scrollable() {
		return mode != Mode.SETUP && !orderPages.setupOrder() && mode != Mode.FIGURE;
	}

	/** v0.77: wrapped lines of the setup page and how many fit in the list, as last drawn (the page scrolls by line). */
	private int summaryTotal;
	private int summaryVisible = 1;

	/** v0.77: the setup page is longer than the list, so it scrolls by line (mouse wheel and scrollbar). */
	boolean summaryOverflows() {
		return (mode == Mode.SETUP || orderPages.setupOrder() || mode == Mode.FIGURE) && data != null && summaryTotal > summaryVisible;
	}

	int summaryTotal() {
		return summaryTotal;
	}

	int summaryVisible() {
		return summaryVisible;
	}

	boolean goodsMatch() {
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
			case ORDERS -> orderPages.clickOrder(index);
			case PICK_SHARE -> orderPages.pickShare(index); // Y-6
			case PICK_ORDER -> orderPages.pickOrder(index);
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

	// ---- Y-6 (v1.77): a clerk's orders of guild shares ----

	List<GoodView> pickableGoods() {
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

	GoodView goodView(Identifier goodsId) {
		MarketSnapshotS2C snapshot = screen.snapshot();
		if (snapshot == null || goodsId == null) return null;
		for (GoodView view : snapshot.goods()) if (view.goods().equals(goodsId)) return view;
		return null;
	}

	private long buyPriceHere(GoodView view) {
		return PriceModel.buyPrice(view.params(), screen.currentState(view).pressure());
	}

	long sellPriceHere(GoodView view) {
		return PriceModel.sellPrice(view.params(), screen.currentState(view).pressure());
	}

	/** Plain items of the good the player carries (inventory and sell slot), in trading units. */
	int heldUnits(Identifier goodsId) {
		GoodView view = goodView(goodsId);
		Player player = Minecraft.getInstance().player;
		if (view == null || player == null) return 0;
		InventoryUtil.Match plain = new InventoryUtil.Match(BuiltInRegistries.ITEM.getValue(view.item()), view.patch(), false);
		return PriceModel.units(InventoryUtil.count(player, plain, screen.sellSlot()), view.unit());
	}

	StaffS2C.View selectedView() {
		if (data == null || selected < 0) return null;
		for (StaffS2C.View v : data.staff()) if (v.id() == selected) return v;
		return null;
	}

	/** v0.48.1: the carrier being set up chooses its goods itself (おまかせ). */
	boolean auto() {
		return hiringCarrier && Employee.AUTO.equals(goods);
	}

	/** Pick-goods rows: a carrier's first row is おまかせ. */
	int autoRows() {
		return hiringCarrier ? 1 : 0;
	}

	/** v1.61: the site {@code id} of the list, or {@code null}. */
	StaffS2C.Site site(Identifier id) {
		if (data == null || id == null) return null;
		for (StaffS2C.Site s : data.sites()) if (s.site().equals(id)) return s;
		return null;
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
				if (hiringExplorer) pickLists.extractSites(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY); // v1.61
				else pickLists.extractGoodsList(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				g.textWithWordWrap(font, Component.translatable(hiringExplorer ? "screen.ak_trade_expansion.staff.pick_goods.explorer"
						: hiringCarrier ? "screen.ak_trade_expansion.staff.pick_goods.carrier"
						: "screen.ak_trade_expansion.staff.pick_goods.clerk"), px, y + 38, PANEL_W, COLOR_TEXT, false);
			}
			case PICK_DESTINATION -> {
				pickLists.extractDestinations(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				pickLists.extractGoodsHeader(g, font, px, y);
				g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.staff.pick_destination"), px, y + 56, PANEL_W, COLOR_TEXT, false);
			}
			case SETUP -> {
				summary.extractSummary(g, font, lx, ly, listW, rows, scroll);
				extractSetupPanel(g, font, px, y);
			}
			case ORDERS -> {
				orderPages.extractOrders(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				orderPages.extractOrderPanel(g, font, px, y);
			}
			case PICK_ORDER -> {
				orderPages.extractOrderGoods(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				orderPages.extractOrderPanel(g, font, px, y);
			}
			case PICK_SHARE -> { // Y-6
				orderPages.extractShareGuilds(g, font, lx, ly, listW, rows, scroll, mouseX, mouseY);
				orderPages.extractOrderPanel(g, font, px, y);
			}
			case SHARE_SETUP -> {
				extractPage(g, font, orderPages.shareSummary(), lx, ly, listW, rows, scroll);
				extractSetupPanel(g, font, px, y);
			}
			case ORDER_SETUP -> {
				extractPage(g, font, orderPages.orderSummary(), lx, ly, listW, rows, scroll);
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

	/** A page of text in the list area, scrolled by line when it is longer (v0.77). */
	void extractPage(GuiGraphicsExtractor g, Font font, List<Component> lines, int lx, int ly, int listW, int rows, int scroll) {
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

	private void extractSetupPanel(GuiGraphicsExtractor g, Font font, int px, int y) {
		for (int row = 0; row < spinners.length; row++) {
			if (!spinnerShown(row)) continue;
			int slot = spinnerSlot(row);
			// Move the row's buttons to its slot (rows that are not shown leave no gap).
			int by = y + 45 + slot * 26;
			spinners[row][0].setY(by);
			spinners[row][1].setY(by);
			String label = switch (row) {
				case 0 -> Component.translatable(mode == Mode.SHARE_SETUP ? (orderPages.shareSell ? "screen.ak_trade_expansion.staff.setup.share_count.sell"
						: "screen.ak_trade_expansion.staff.setup.share_count.buy") : mode == Mode.ORDER_SETUP ? "screen.ak_trade_expansion.staff.setup.order_count"
						: hiringCarrier ? "screen.ak_trade_expansion.staff.setup.quantity" : "screen.ak_trade_expansion.staff.setup.deposit").getString();
				case 1 -> Component.translatable(mode == Mode.SHARE_SETUP ? (orderPages.shareSell ? "screen.ak_trade_expansion.staff.setup.share_price.sell"
						: "screen.ak_trade_expansion.staff.setup.share_price.buy") : mode == Mode.ORDER_SETUP ? "screen.ak_trade_expansion.staff.setup.order_limit"
						: "screen.ak_trade_expansion.staff.setup.buy_limit").getString();
				default -> Component.translatable("screen.ak_trade_expansion.staff.setup.sell_limit").getString();
			};
			screen.fit(g, label, px, by - 9, PANEL_W, COLOR_TEXT, false);
			GoodView view = orderPages.setupOrder() ? null : goodView(goods); // v1.11: specials are traded one at a time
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

	// ---- v1.61 (Q-7): the explorer ----

	/** v1.68: food the player carries that an explorer takes. */
	private static int heldFood() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? 0 : Explorers.foodHeld(mc.player);
	}
}
