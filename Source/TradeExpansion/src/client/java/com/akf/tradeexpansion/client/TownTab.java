package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.block.MarketStallBlockEntity;
import com.akf.tradeexpansion.core.FacilityLevelMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.development.FacilityLooks;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.network.DevelopmentRequestC2S;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

import static com.akf.tradeexpansion.client.MarketScreen.*;
import static com.akf.tradeexpansion.client.MarketTooltips.*;

/**
 * The development tab of the trade screen (design N-6): the village's points and level, one row per facility, the
 * contributors; in the right panel the coin donations and the stake, or the selected facility with its materials and
 * its build / raise / donate buttons. Split out of {@link MarketScreen} (as {@link StaffTab}).
 */
final class TownTab {
	private static final long[] DONATIONS = {100, 1_000, 10_000};

	private final MarketScreen screen;
	/** First facility row shown (v0.51: more buildings than rows). */
	private int townScroll;
	/** N-6 (v0.38): selected facility id, or {@code null}. */
	private String selectedFacility;
	/** N (v0.36): coin donations, shown while no facility is selected. */
	private final List<Button> townWidgets = new ArrayList<>();
	private Button buildButton;
	private Button markerButton;
	private Button donateItemsButton;
	private Button branchAButton;
	private Button branchBButton;
	/** Z-4 (v1.26): the left list shows the named residents instead of the buildings. */
	private boolean residentsMode;
	private int residentScroll;
	/** Z-4: index of the selected resident, or -1. */
	private int selectedResident = -1;
	private Button residentsButton;
	/** AC-5 (v1.52): the left list shows the village's work goal instead of the buildings. */
	private boolean goalMode;
	private Button goalButton;
	/** AC-5: 100c, 1,000c and what is left. */
	private final List<Button> goalCoinButtons = new ArrayList<>();
	private Button goalItemsButton;
	private static final long[] GOAL_COINS = {100, 1_000};

	TownTab(MarketScreen screen) {
		this.screen = screen;
	}

	/** Adds the tab's buttons (the screen's {@code init}). */
	void init(Function<Button, Button> add, int x, int y, int panelX) {
		townWidgets.clear();
		for (int i = 0; i < DONATIONS.length; i++) {
			long amount = DONATIONS[i];
			townWidgets.add(add.apply(Button.builder(Component.literal(CoinItem.formatCopper(amount)), b -> donate(amount))
					.bounds(x + panelX, y + 50 + i * 16, PANEL_W, 14).build()));
		}
		markerButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.town.marker"),
				b -> townRequest(DevelopmentRequestC2S.Action.MARKER, "")).bounds(x + panelX, y + 104, PANEL_W, 14).build());
		buildButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.town.build"),
				b -> buildOrRaise()).bounds(x + panelX, y + 122, PANEL_W, 16).build());
		donateItemsButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.town.donate_items"),
				b -> townRequest(DevelopmentRequestC2S.Action.DONATE_ITEMS, selectedFacility)).bounds(x + panelX, y + 139, PANEL_W, 14).build());
		// N-11 (v0.86): raising a building to level 2 chooses one of two directions; to level 3 uses the build button
		int half = (PANEL_W - 2) / 2;
		branchAButton = add.apply(FittedButton.createWrapping(Component.empty(), b -> upgradeRequest(0), x + panelX, y + 122, half, 16));
		branchBButton = add.apply(FittedButton.createWrapping(Component.empty(), b -> upgradeRequest(1), x + panelX + PANEL_W - half, y + 122, half, 16));
		// Z-4: where the build button is, while no building is selected
		residentsButton = add.apply(FittedButton.createWrapping(Component.empty(), b -> toggleResidents(), x + panelX, y + 122, PANEL_W, 16));
		// AC-5 (v1.52): the work goal: its button under the residents', and in its mode the coins and the materials
		goalCoinButtons.clear();
		for (int i = 0; i < 3; i++) {
			int index = i;
			goalCoinButtons.add(add.apply(FittedButton.create(Component.empty(), b -> goalCoins(index), x + panelX, y + 50 + i * 16, PANEL_W, 14)));
		}
		goalItemsButton = add.apply(FittedButton.create(Component.empty(), b -> townRequest(DevelopmentRequestC2S.Action.GOAL_ITEMS, ""), x + panelX, y + 104, PANEL_W, 14));
		goalButton = add.apply(FittedButton.createWrapping(Component.empty(), b -> toggleGoal(), x + panelX, y + 139, PANEL_W, 14));
	}

	/** AC-5: between the buildings and the work goal. */
	private void toggleGoal() {
		goalMode = !goalMode;
		residentsMode = false;
		selectedFacility = null;
		screen.refreshButtons();
	}

	private Optional<MarketSnapshotS2C.GoalView> goal() {
		return screen.snapshot() == null ? Optional.empty() : screen.snapshot().development().goal();
	}

	/** AC-5: copper the goal still needs. */
	private static long coinsLeft(MarketSnapshotS2C.GoalView goal) {
		return Math.max(0, goal.coins() - goal.coinsGiven());
	}

	private void goalCoins(int index) {
		Optional<MarketSnapshotS2C.GoalView> goal = goal();
		if (screen.pending || goal.isEmpty()) return;
		long left = coinsLeft(goal.get());
		long amount = index < GOAL_COINS.length ? Math.min(GOAL_COINS[index], left) : left;
		if (amount <= 0) return;
		screen.pending = true;
		ClientPlayNetworking.send(new DevelopmentRequestC2S(screen.marketId(), DevelopmentRequestC2S.Action.GOAL_COINS, amount, "", screen.payingByCard()));
		screen.refreshButtons();
	}

	/** AC-5: materials of the goal the player carries, up to what it still needs. */
	private int goalDonatable(MarketSnapshotS2C.GoalView goal) {
		Player player = screen.player();
		if (player == null) return 0;
		int total = 0;
		for (MarketSnapshotS2C.WantedView w : goal.materials()) total += Math.min(held(w, player), Math.max(0, w.required() - w.donated()));
		return total;
	}

	private int held(MarketSnapshotS2C.WantedView w, Player player) {
		int held = 0;
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) held += wantedCount(w, player.getInventory().getItem(slot));
		return held + wantedCount(w, screen.sellSlotItem());
	}

	/** Z-4: between the buildings and the residents. */
	private void toggleResidents() {
		residentsMode = !residentsMode;
		selectedResident = -1;
		residentScroll = 0;
		selectedFacility = null;
		screen.refreshButtons();
	}

	private MarketSnapshotS2C.ResidentsView residents() {
		return screen.snapshot() == null ? MarketSnapshotS2C.ResidentsView.OFF : screen.snapshot().development().residents();
	}

	/** Z-4: residents living here (not the ones on their way). */
	private static int living(MarketSnapshotS2C.ResidentsView view) {
		int n = 0;
		for (MarketSnapshotS2C.ResidentView r : view.list()) if (r.state() != MarketSnapshotS2C.ResidentView.ARRIVING) n++;
		return n;
	}

	/** Another tab was chosen: back to the donations and the top of the list. */
	void reset() {
		selectedFacility = null;
		townScroll = 0;
		residentsMode = false;
		residentScroll = 0;
		selectedResident = -1;
		goalMode = false;
	}

	/** Hides every button of the tab (the "sell all" box is open). */
	void hide() {
		for (Button b : townWidgets) b.setVisible(false);
		buildButton.setVisible(false);
		branchAButton.setVisible(false);
		branchBButton.setVisible(false);
		donateItemsButton.setVisible(false);
		markerButton.setVisible(false);
		residentsButton.setVisible(false);
		goalButton.setVisible(false);
		goalItemsButton.setVisible(false);
		for (Button b : goalCoinButtons) b.setVisible(false);
	}

	/** Shows and enables the buttons; {@code visible}: the tab is open. */
	void updateButtons(boolean visible) {
		MarketSnapshotS2C.ResidentsView view = residents();
		if (!view.enabled()) residentsMode = false;
		Optional<MarketSnapshotS2C.GoalView> goal = goal();
		if (goal.isEmpty()) goalMode = false;
		MarketSnapshotS2C.FacilityView facility = visible && !residentsMode && !goalMode ? selectedFacilityView() : null;
		for (Button b : townWidgets) {
			b.setVisible(visible && facility == null && !residentsMode && !goalMode);
			b.active = !screen.pending;
		}
		markerButton.setVisible(visible && facility == null && !residentsMode && !goalMode);
		residentsButton.setVisible(visible && facility == null && view.enabled() && !goalMode);
		// AC-5 (v1.52): the work goal
		goalButton.setVisible(visible && facility == null && !residentsMode && goal.isPresent());
		goalButton.setMessage(goalMode ? Component.translatable("screen.ak_trade_expansion.town.goal.back")
				: goal.map(gv -> Component.translatable("screen.ak_trade_expansion.town.goal.button", goalName(gv.id()))).orElse(Component.empty()));
		goalButton.active = true;
		long left = goal.map(TownTab::coinsLeft).orElse(0L);
		for (int i = 0; i < goalCoinButtons.size(); i++) {
			Button b = goalCoinButtons.get(i);
			b.setVisible(visible && goalMode);
			long amount = i < GOAL_COINS.length ? GOAL_COINS[i] : left;
			b.setMessage(i < GOAL_COINS.length ? Component.literal(CoinItem.formatCopper(amount))
					: Component.translatable("screen.ak_trade_expansion.town.goal.coins_rest", CoinItem.formatCopper(left)));
			b.active = !screen.pending && left > 0;
		}
		int donatableGoal = goal.map(this::goalDonatable).orElse(0);
		goalItemsButton.setVisible(visible && goalMode);
		goalItemsButton.setMessage(Component.translatable("screen.ak_trade_expansion.town.goal.give_items", donatableGoal));
		goalItemsButton.active = !screen.pending && donatableGoal > 0;
		residentsButton.setMessage(residentsMode ? Component.translatable("screen.ak_trade_expansion.town.residents.back")
				: Component.translatable("screen.ak_trade_expansion.town.residents", living(view)));
		markerButton.active = !screen.pending;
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
			MarketSnapshotS2C.DevelopmentView d = screen.snapshot().development();
			Component reason = buildReason(d, facility);
			buildButton.active = !screen.pending && reason == null;
			buildButton.setTooltip(reason == null ? null : net.minecraft.client.gui.components.Tooltip.create(reason));
			if (open && reason == null) buildButton.setTooltip(lookTooltip()); // N-13 (v1.13): a blueprint in hand
			if (raise && !choose) {
				List<Component> lines = new ArrayList<>(strengthLines(facility, facility.level() + 1, facility.branch()));
				if (facility.level() + 1 == FacilityLevelMath.MAX_LEVEL && facility.tallLook()) {
					lines.add(Component.translatable("screen.ak_trade_expansion.town.upgrade.tall").withStyle(net.minecraft.ChatFormatting.GRAY));
				}
				if (reason != null) lines.add(reason.copy().withStyle(net.minecraft.ChatFormatting.RED));
				buildButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(joinLines(lines)));
			}
			for (int b = 0; b < 2 && choose; b++) {
				String branch = b == 0 ? "a" : "b";
				Button button = b == 0 ? branchAButton : branchBButton;
				button.setMessage(Component.translatable(facility.translationKey() + ".branch." + branch));
				button.active = !screen.pending && reason == null;
				button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(joinLines(branchLines(facility, branch, reason))));
			}
			int donatable = donatable(facility);
			donateItemsButton.active = !screen.pending && donatable > 0;
			donateItemsButton.setMessage(Component.translatable("screen.ak_trade_expansion.town.donate_items", donatable));
		}
	}

	/** A click on the facility list (screen coordinates relative to the screen's corner): selects or unselects a row. */
	boolean click(double mx, double my) {
		if (goalMode) return false; // AC-5: the goal's rows are not chosen
		if (residentsMode) return residentClick(mx, my);
		if (screen.snapshot() == null || mx < LIST_X || mx >= LIST_X + screen.listW || my < LIST_Y + TOWN_HEADER_H) return false;
		List<MarketSnapshotS2C.FacilityView> facilities = screen.snapshot().development().facilities();
		int row = (int) ((my - LIST_Y - TOWN_HEADER_H) / townRowH(facilities.size()));
		int index = row + townScroll;
		if (row >= townVisible(facilities.size()) || index >= facilities.size()) return false;
		String id = facilities.get(index).id();
		selectedFacility = id.equals(selectedFacility) ? null : id; // a second click goes back to the donations
		screen.refreshButtons();
		return true;
	}

	/** The mouse wheel over the facility list; false when the list does not scroll. */
	boolean scroll(double scrollY) {
		if (screen.snapshot() == null || goalMode) return false;
		if (residentsMode) {
			int count = residents().list().size();
			int max = Math.max(0, count - townVisible(count));
			if (max <= 0) return false;
			residentScroll = Math.clamp(residentScroll - (int) Math.signum(scrollY), 0, max);
			return true;
		}
		int count = screen.snapshot().development().facilities().size();
		int maxTown = Math.max(0, count - townVisible(count));
		if (maxTown <= 0) return false;
		townScroll = Math.clamp(townScroll - (int) Math.signum(scrollY), 0, maxTown);
		return true;
	}

	private void townRequest(DevelopmentRequestC2S.Action action, String facility) {
		if (screen.pending || facility == null) return;
		screen.pending = true;
		ClientPlayNetworking.send(new DevelopmentRequestC2S(screen.marketId(), action, 0, facility, screen.payingByCard()));
		screen.refreshButtons();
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
		if (screen.pending || selectedFacility == null) return;
		screen.pending = true;
		ClientPlayNetworking.send(new DevelopmentRequestC2S(screen.marketId(), DevelopmentRequestC2S.Action.UPGRADE, branch, selectedFacility, screen.payingByCard()));
		screen.refreshButtons();
	}

	/** N-13 (v1.13): the build button tells which look the held item gives, or how to give one (when a mod has looks). */
	private net.minecraft.client.gui.components.Tooltip lookTooltip() {
		if (Minecraft.getInstance().player == null || !FacilityLooks.any()) return null;
		net.minecraft.world.item.ItemStack held = Minecraft.getInstance().player.getMainHandItem();
		if (FacilityLooks.accepts(held)) {
			return net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.town.build.look", held.getHoverName()));
		}
		return net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.town.build.look_hint")
				.withStyle(net.minecraft.ChatFormatting.GRAY));
	}

	/** N-11: the selected building can be raised now (the levels are on and it is completed, below the top, not being raised). */
	private boolean raisable(MarketSnapshotS2C.FacilityView f) {
		return f != null && screen.snapshot() != null && screen.snapshot().development().levels().enabled() && f.upgradeable() && f.facilityKind() != null;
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
		FacilityKind kind = f.facilityKind();
		if (kind == null || screen.snapshot() == null) return lines;
		MarketSnapshotS2C.DevelopmentView.Levels levels = screen.snapshot().development().levels();
		for (int i = 0; i < kind.effects(); i++) {
			long percent = Math.round(levels.strength(kind, level, branch, i) * 100);
			lines.add(Component.translatable("screen.ak_trade_expansion.town.strength",
					Component.translatable(f.translationKey() + ".effect." + i), percent).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		FacilityKind.Perk perk = kind.perk(branch);
		if (perk != FacilityKind.Perk.NONE) {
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
		if (screen.snapshot() == null || selectedFacility == null) return null;
		for (MarketSnapshotS2C.FacilityView f : screen.snapshot().development().facilities()) {
			if (f.id().equals(selectedFacility)) return f;
		}
		return null;
	}

	/** Wanted materials of a facility the player carries (inventory and sell slot), up to what it still wants. */
	private int donatable(MarketSnapshotS2C.FacilityView f) {
		Player player = screen.player();
		if (player == null) return 0;
		int total = 0;
		for (MarketSnapshotS2C.WantedView w : f.wanted()) {
			int held = 0;
			for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) held += wantedCount(w, player.getInventory().getItem(slot));
			held += wantedCount(w, screen.sellSlotItem());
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
		if (screen.pending) return;
		screen.pending = true;
		ClientPlayNetworking.send(new DevelopmentRequestC2S(screen.marketId(), DevelopmentRequestC2S.Action.DONATE_COINS, amount, "", screen.payingByCard()));
		screen.refreshButtons();
	}

	/** Height of the development tab's header line (points and level). */
	static final int TOWN_HEADER_H = 10;
	/** Height kept under the facility list for the contributors line. */
	private static final int TOWN_FOOTER_H = 14;

	/** Height of a facility row: smaller than the goods rows when they would not all fit (six buildings at the base size). */
	int townRowH(int count) {
		int room = screen.rows * ROW_H - TOWN_HEADER_H - TOWN_FOOTER_H;
		return count <= 0 ? ROW_H : Math.clamp(room / count, 12, ROW_H);
	}

	/** Facility rows that fit; the rest is reached with the mouse wheel. */
	int townVisible(int count) {
		return Math.max(1, (screen.rows * ROW_H - TOWN_HEADER_H - TOWN_FOOTER_H) / townRowH(count));
	}

	/**
	 * N-6: header (points, level breakdown), one row per facility, the contributors; in the right panel the coin
	 * donations and the stake, or the selected facility with its materials and buttons.
	 */
	void extract(GuiGraphicsExtractor g, int tx, int ty, int px, int y, int mouseX, int mouseY) {
		if (screen.snapshot() == null) return;
		if (residentsMode) {
			extractResidents(g, tx, ty, px, y, mouseX, mouseY);
			return;
		}
		if (goalMode && goal().isPresent()) {
			extractGoal(g, goal().get(), tx, ty, px, y, mouseX, mouseY);
			return;
		}
		MarketSnapshotS2C.DevelopmentView d = screen.snapshot().development();
		g.fill(tx, ty, tx + screen.listW, ty + TOWN_HEADER_H, COLOR_DARK);
		Component pointsText = Component.translatable("screen.ak_trade_expansion.town.points", points(d.points()));
		g.text(screen.screenFont(), pointsText, tx + 4, ty + 1, COLOR_GOLD);
		String level = Component.translatable("screen.ak_trade_expansion.town.level", screen.snapshot().settlement().isPresent() // AD (v1.54)
				? Component.translatable("market_level.ak_trade_expansion.settlement") : MarketStallBlockEntity.levelName(screen.snapshot().level()), screen.snapshot().level()).getString();
		int levelX = tx + screen.listW - 4 - screen.screenFont().width(level);
		g.text(screen.screenFont(), level, levelX, ty + 1, COLOR_WHITE);
		// K-2 (v0.78): the village's vigor, between the points and the level when it fits (always in the tooltip)
		String vigor = Component.translatable("screen.ak_trade_expansion.town.vigor", (long) Math.floor(d.vigor())).getString();
		int vigorX = tx + 4 + screen.screenFont().width(pointsText) + 8;
		if (vigorX + screen.screenFont().width(vigor) <= levelX - 6) g.text(screen.screenFont(), vigor, vigorX, ty + 1, vigorColor(d.vigor()));
		boolean overHeader = mouseX >= tx && mouseX < tx + screen.listW && mouseY >= ty && mouseY < ty + TOWN_HEADER_H;

		List<MarketSnapshotS2C.FacilityView> facilities = d.facilities();
		if (facilities.isEmpty()) {
			g.textWithWordWrap(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.town.no_facilities"), tx + 4, ty + TOWN_HEADER_H + 4, screen.listW - 8, COLOR_WHITE, false);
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
			g.fill(tx + screen.listW - 3, ty + TOWN_HEADER_H, tx + screen.listW, ty + TOWN_HEADER_H + barH, COLOR_DARK);
			g.fill(tx + screen.listW - 3, knobY, tx + screen.listW, knobY + knobH, COLOR_LIGHT);
		}
		for (int i = townScroll; i < facilities.size() && i < townScroll + visible; i++) {
			MarketSnapshotS2C.FacilityView f = facilities.get(i);
			int rowY = ty + TOWN_HEADER_H + (i - townScroll) * rowH;
			boolean over = mouseX >= tx && mouseX < tx + screen.listW && mouseY >= rowY && mouseY < rowY + rowH;
			if (f.id().equals(selectedFacility)) g.fill(tx, rowY, tx + screen.listW, rowY + rowH, 0xFF6F6F9F);
			else if (over) g.fill(tx, rowY, tx + screen.listW, rowY + rowH, 0xFF9B9B9B);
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
			g.text(screen.screenFont(), status, tx + screen.listW - 6 - screen.screenFont().width(status), rowY + textDy, color);
			screen.fit(g, facilityName(f).getString(), tx + 20, rowY + textDy, screen.listW - 32 - screen.screenFont().width(status), COLOR_WHITE, true);
		}
		// Contributors: the first one and the player; the top five on hover.
		int bottom = ty + screen.rows * ROW_H;
		List<MarketSnapshotS2C.ContributorView> top = d.top();
		String first = top.isEmpty() ? Component.translatable("screen.ak_trade_expansion.town.contributors.none").getString()
				: "1. " + top.getFirst().name() + " " + points(top.getFirst().points());
		String mine = Component.translatable("screen.ak_trade_expansion.town.mine", points(d.mine())).getString();
		g.text(screen.screenFont(), mine, tx + screen.listW - 4 - screen.screenFont().width(mine), bottom - 10, COLOR_WHITE);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.town.contributors").getString() + " " + first, tx + 4, bottom - 10,
				screen.listW - 16 - screen.screenFont().width(mine), COLOR_GRAY, true);
		boolean overContributors = mouseX >= tx && mouseX < tx + screen.listW && mouseY >= bottom - 12 && mouseY < bottom;

		MarketSnapshotS2C.FacilityView facility = selectedFacilityView();
		if (facility == null) {
			g.textWithWordWrap(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.town.donate"), px, y + 38, PANEL_W, COLOR_TEXT, false);
		} else {
			extractFacilityPanel(g, facility, px, y, mouseX, mouseY);
		}

		if (hovered != null) g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(facilityTooltip(hovered)), Optional.empty(), mouseX, tooltipY(mouseY));
		else if (overHeader) g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(levelTooltip(d)), Optional.empty(), mouseX, tooltipY(mouseY));
		else if (overContributors) g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(contributorsTooltip(d)), Optional.empty(), mouseX, tooltipY(mouseY));
	}

	/** N-6: the selected facility: name, effect, cost, wanted materials (still wanted / required). */
	private void extractFacilityPanel(GuiGraphicsExtractor g, MarketSnapshotS2C.FacilityView f, int px, int y, int mouseX, int mouseY) {
		g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(f.icon())), px, y + 36);
		// v0.58: the size (width x depth x height) under the name, beside the icon; the full wording on hover.
		// A name too long for one line takes both lines instead, and the size is shown only on hover.
		String size = f.size().getX() > 0 ? Component.translatable("screen.ak_trade_expansion.town.size.short", f.size().getX(), f.size().getZ(), f.size().getY()).getString() : "";
		// N-11 (v0.86): the level of a built (or destroyed, rebuilt at it) building before the size
		boolean levels = screen.snapshot() != null && screen.snapshot().development().levels().enabled();
		if (levels && f.state() != MarketSnapshotS2C.FacilityView.NONE && f.level() > 1) {
			size = Component.translatable("screen.ak_trade_expansion.town.level_short", f.level()).getString() + (size.isEmpty() ? "" : " " + size);
		}
		String name = facilityName(f).getString();
		int nx = px + 18;
		int nameW = PANEL_W - 18;
		if (screen.screenFont().width(name) <= nameW) {
			if (size.isEmpty()) {
				g.text(screen.screenFont(), name, nx, y + 40, COLOR_TEXT, false);
			} else {
				g.text(screen.screenFont(), name, nx, y + 36, COLOR_TEXT, false);
				screen.fit(g, size, nx, y + 45, nameW, COLOR_DARK, false);
			}
		} else {
			List<FormattedCharSequence> nameLines = screen.screenFont().split(Component.literal(name), nameW);
			if (nameLines.size() <= 2) {
				for (int i = 0; i < nameLines.size(); i++) g.text(screen.screenFont(), nameLines.get(i), nx, y + 36 + i * 9, COLOR_TEXT, false);
			} else {
				screen.fit(g, name, nx, y + 40, nameW, COLOR_TEXT, false);
			}
		}
		if (!size.isEmpty() && mouseX >= nx && mouseX < px + PANEL_W && mouseY >= y + 36 && mouseY < y + 54) {
			List<Component> lines = new ArrayList<>();
			if (levels && f.state() != MarketSnapshotS2C.FacilityView.NONE) {
				lines.add(levelName(f));
				if (f.state() == MarketSnapshotS2C.FacilityView.COMPLETE) lines.addAll(strengthLines(f, f.level(), f.branch()));
			}
			if (f.size().getX() > 0) lines.add(sizeLine(f));
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		// The effect: three lines above the cost (y + 83); while building there is no cost, materials or button, so down
		// to where the lower button ends (y + 153). A longer one ends its last line with "…" and is shown whole on hover.
		Component effectText = Component.translatable(f.translationKey() + ".effect");
		int maxLines = f.state() == MarketSnapshotS2C.FacilityView.CONSTRUCTING ? 11 : 3;
		List<FormattedCharSequence> effect = screen.screenFont().split(effectText, PANEL_W);
		boolean cut = effect.size() > maxLines;
		int shownLines = Math.min(maxLines, effect.size());
		for (int i = 0; i < shownLines; i++) {
			if (cut && i == shownLines - 1) {
				List<FormattedText> parts = screen.screenFont().getSplitter().splitLines(effectText, PANEL_W, Style.EMPTY);
				StringBuilder rest = new StringBuilder();
				for (int j = i; j < parts.size(); j++) parts.get(j).visitUnbounded((style, s) -> {
					rest.append(s);
					return Optional.empty();
				}, Style.EMPTY);
				String last = screen.screenFont().plainSubstrByWidth(rest.toString(), PANEL_W - screen.screenFont().width("…")) + "…";
				g.text(screen.screenFont(), last, px, y + 54 + i * 9, COLOR_DARK, false);
			} else {
				g.text(screen.screenFont(), effect.get(i), px, y + 54 + i * 9, COLOR_DARK, false);
			}
		}
		if (cut && mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 54 && mouseY < y + 54 + shownLines * 9) {
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(effectText)), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		if (f.state() == MarketSnapshotS2C.FacilityView.CONSTRUCTING) return;
		if (f.state() == MarketSnapshotS2C.FacilityView.COMPLETE) {
			// N-11 (v0.86): a raise under way, the top level, or what the next level costs (its materials below, as for building)
			if (!levels) return;
			if (f.upgrading()) {
				screen.fit(g, Component.translatable("screen.ak_trade_expansion.town.upgrading", f.level() + 1, minutesUntil(f.due())).getString(), px, y + 83,
						PANEL_W, COLOR_TEXT, false);
				return;
			}
			if (f.level() >= FacilityLevelMath.MAX_LEVEL) {
				screen.fit(g, Component.translatable("screen.ak_trade_expansion.town.max_level").getString(), px, y + 83, PANEL_W, COLOR_TEXT, false);
				return;
			}
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.town.upgrade_cost", f.level() + 1, points(f.cost())).getString(), px, y + 83,
					PANEL_W, COLOR_TEXT, false);
		} else {
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.town.cost", points(f.cost())).getString(), px, y + 83, PANEL_W, COLOR_TEXT, false);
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
				g.text(screen.screenFont(), text, ix + 17 - screen.screenFont().width(text) / 2, y + 112, color, false);
			} else {
				// Squeezed: the number centred under its icon, made smaller so neighbours keep a gap.
				float scale = Math.min(1f, (step - 6f) / Math.max(1, screen.screenFont().width(text)));
				g.pose().pushMatrix();
				g.pose().translate(ix + 8 - screen.screenFont().width(text) * scale / 2, y + 112 + screen.screenFont().lineHeight * (1 - scale) / 2);
				g.pose().scale(scale, scale);
				g.text(screen.screenFont(), text, 0, 0, color, false);
				g.pose().popMatrix();
			}
			int hoverW = Math.min(16, step);
			if (mouseX >= ix && mouseX < ix + hoverW && mouseY >= y + 94 && mouseY < y + 110) {
				List<Component> lines = new ArrayList<>();
				lines.add(w.tag().isEmpty() ? stack.getHoverName() : Component.translatable("screen.ak_trade_expansion.town.wanted.tag", stack.getHoverName()));
				lines.add(Component.translatable("screen.ak_trade_expansion.town.wanted.count", w.donated(), w.required()));
				g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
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
		if (Minecraft.getInstance().level == null) return 0;
		return minutes(Math.max(0, time - MarketClock.now(Minecraft.getInstance().level)) / (double) PriceModel.TICKS_PER_DAY);
	}

	private List<Component> facilityTooltip(MarketSnapshotS2C.FacilityView f) {
		List<Component> lines = new ArrayList<>();
		lines.add(facilityName(f));
		lines.add(Component.translatable(f.translationKey() + ".effect").withStyle(net.minecraft.ChatFormatting.GRAY));
		if (screen.snapshot() != null && screen.snapshot().development().levels().enabled() && f.state() == MarketSnapshotS2C.FacilityView.COMPLETE) { // N-11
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
		lines.add(Component.translatable("screen.ak_trade_expansion.town.level.measured", MarketStallBlockEntity.levelName(d.measuredLevel()), d.measuredLevel()));
		lines.add(Component.translatable("screen.ak_trade_expansion.town.level.bonus", d.bonus()));
		lines.add(Component.translatable("screen.ak_trade_expansion.town.level.total", MarketStallBlockEntity.levelName(screen.snapshot().level()), screen.snapshot().level()));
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

	// ---- AC-5 (v1.52): the work goal ----

	static Component goalName(Identifier id) {
		return Component.translatable("work_goal." + id.getNamespace() + "." + id.getPath());
	}

	/** What the goal is and what the finished site does (its goods by name). */
	private List<Component> goalTooltip(MarketSnapshotS2C.GoalView goal, List<MarketSnapshotS2C.SiteView> sites) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("screen.ak_trade_expansion.town.goal.title", goalName(goal.id()), goal.level()).withStyle(net.minecraft.ChatFormatting.GOLD));
		lines.add(Component.translatable("work_goal." + goal.id().getNamespace() + "." + goal.id().getPath() + ".desc"));
		List<String> names = new ArrayList<>();
		for (Identifier g : goal.goods()) {
			Identifier item = itemOf(g);
			names.add(item == null ? g.getPath() : new ItemStack(BuiltInRegistries.ITEM.getValue(item)).getHoverName().getString());
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.town.goal.effect", String.join("・", names)).withStyle(net.minecraft.ChatFormatting.GREEN));
		if (goal.daysLeft() >= 0) lines.add(Component.translatable("screen.ak_trade_expansion.town.goal.days_left", goal.daysLeft()).withStyle(net.minecraft.ChatFormatting.GRAY));
		if (!sites.isEmpty()) lines.add(sitesLine(sites).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
		return lines;
	}

	/** The item of a good: from the market's goods, else the vanilla item of the same name (null when there is none). */
	private Identifier itemOf(Identifier goodsId) {
		for (MarketSnapshotS2C.GoodView v : screen.snapshot().goods()) if (v.goods().equals(goodsId)) return v.item();
		Identifier vanilla = Identifier.withDefaultNamespace(goodsId.getPath());
		return BuiltInRegistries.ITEM.containsKey(vanilla) ? vanilla : null;
	}

	private static Component sitesLine(List<MarketSnapshotS2C.SiteView> sites) {
		List<String> parts = new ArrayList<>();
		for (MarketSnapshotS2C.SiteView s : sites) parts.add(Component.translatable("screen.ak_trade_expansion.town.goal.site", goalName(s.id()), s.level()).getString());
		return Component.translatable("screen.ak_trade_expansion.town.goal.sites", String.join("・", parts));
	}

	/** Header (the goal and the level it builds to), one row per material and one for the coins, the sites; the panel's name. */
	private void extractGoal(GuiGraphicsExtractor g, MarketSnapshotS2C.GoalView goal, int tx, int ty, int px, int y, int mouseX, int mouseY) {
		List<MarketSnapshotS2C.SiteView> sites = screen.snapshot().development().sites();
		g.fill(tx, ty, tx + screen.listW, ty + TOWN_HEADER_H, COLOR_DARK);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.town.goal.title", goalName(goal.id()), goal.level()).getString(), tx + 4, ty + 1,
				screen.listW - 8, COLOR_GOLD, true);
		boolean overHeader = mouseX >= tx && mouseX < tx + screen.listW && mouseY >= ty && mouseY < ty + TOWN_HEADER_H;
		Player player = screen.player();
		Component hoveredRow = null;
		int rows = goal.materials().size() + 1;
		int rowH = townRowH(rows);
		float iconScale = Math.min(1f, (rowH - 2) / 16f);
		int textDy = (rowH - 8) / 2;
		for (int i = 0; i < rows; i++) {
			int rowY = ty + TOWN_HEADER_H + i * rowH;
			boolean over = mouseX >= tx && mouseX < tx + screen.listW && mouseY >= rowY && mouseY < rowY + rowH;
			if (over) g.fill(tx, rowY, tx + screen.listW, rowY + rowH, 0xFF9B9B9B);
			ItemStack icon;
			Component name;
			String status;
			boolean done;
			if (i < goal.materials().size()) {
				MarketSnapshotS2C.WantedView w = goal.materials().get(i);
				icon = new ItemStack(BuiltInRegistries.ITEM.getValue(w.item()));
				name = icon.getHoverName();
				if (!w.tag().isEmpty()) name = Component.translatable("screen.ak_trade_expansion.town.wanted.tag", name);
				status = Math.min(w.donated(), w.required()) + " / " + w.required();
				done = w.donated() >= w.required();
				if (over) hoveredRow = Component.translatable("screen.ak_trade_expansion.town.goal.held", name, player == null ? 0 : held(w, player),
						Math.max(0, w.required() - w.donated()));
			} else {
				icon = new ItemStack(com.akf.tradeexpansion.registry.ModItems.GOLD_COIN);
				name = Component.translatable("screen.ak_trade_expansion.town.goal.coins");
				status = CoinItem.formatCopper(Math.min(goal.coinsGiven(), goal.coins())) + " / " + CoinItem.formatCopper(goal.coins());
				done = goal.coinsGiven() >= goal.coins();
			}
			g.pose().pushMatrix();
			g.pose().translate(tx + 2 + (16 - 16 * iconScale) / 2, rowY + (rowH - 16 * iconScale) / 2);
			g.pose().scale(iconScale, iconScale);
			g.item(icon, 0, 0);
			g.pose().popMatrix();
			g.text(screen.screenFont(), status, tx + screen.listW - 6 - screen.screenFont().width(status), rowY + textDy, done ? COLOR_GREEN : COLOR_WHITE);
			screen.fit(g, name.getString(), tx + 20, rowY + textDy, screen.listW - 32 - screen.screenFont().width(status), COLOR_WHITE, true);
		}
		int bottom = ty + screen.rows * ROW_H;
		String footer = goal.daysLeft() >= 0 ? Component.translatable("screen.ak_trade_expansion.town.goal.days_left", goal.daysLeft()).getString()
				: sites.isEmpty() ? Component.translatable("screen.ak_trade_expansion.town.goal.no_sites").getString() : sitesLine(sites).getString();
		screen.fit(g, footer, tx + 4, bottom - 10, screen.listW - 8, COLOR_GRAY, true);
		boolean overFooter = mouseX >= tx && mouseX < tx + screen.listW && mouseY >= bottom - 12 && mouseY < bottom;

		// the panel: the goal's icon and name over the buttons, what the player gave between them
		g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(goal.icon())), px, y + 32);
		screen.fit(g, goalName(goal.id()).getString(), px + 18, y + 36, PANEL_W - 18, COLOR_TEXT, false);
		boolean overName = mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 30 && mouseY < y + 48;
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.town.goal.mine", CoinItem.formatCopper((long) Math.floor(goal.mine()))).getString(),
				px, y + 124, PANEL_W, COLOR_DARK, false);

		if (hoveredRow != null) g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(hoveredRow)), Optional.empty(), mouseX, tooltipY(mouseY));
		else if (overHeader || overName || overFooter) {
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(goalTooltip(goal, sites)), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	// ---- Z-4 (v1.26): the residents list ----

	/** Friendship text on the light right panel. */
	private static final int COLOR_FRIEND_DARK = 0xFF9A2C7C;
	/** Friendship text on the dark list. */
	private static final int COLOR_FRIEND = 0xFFFF9FE0;

	/** A click on the residents list: selects or unselects a row. */
	private boolean residentClick(double mx, double my) {
		if (screen.snapshot() == null || mx < LIST_X || mx >= LIST_X + screen.listW || my < LIST_Y + TOWN_HEADER_H) return false;
		List<MarketSnapshotS2C.ResidentView> list = residents().list();
		int row = (int) ((my - LIST_Y - TOWN_HEADER_H) / townRowH(list.size()));
		int index = row + residentScroll;
		if (row >= townVisible(list.size()) || index >= list.size()) return false;
		selectedResident = index == selectedResident ? -1 : index;
		screen.refreshButtons();
		return true;
	}

	/** Header (how many live here, how many are on their way), one row per resident, a hint; the selected one in the panel. */
	private void extractResidents(GuiGraphicsExtractor g, int tx, int ty, int px, int y, int mouseX, int mouseY) {
		MarketSnapshotS2C.ResidentsView view = residents();
		List<MarketSnapshotS2C.ResidentView> list = view.list();
		g.fill(tx, ty, tx + screen.listW, ty + TOWN_HEADER_H, COLOR_DARK);
		int living = living(view);
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.town.residents.header", living), tx + 4, ty + 1, COLOR_GOLD);
		if (list.size() > living) {
			String arriving = Component.translatable("screen.ak_trade_expansion.town.residents.arriving_count", list.size() - living).getString();
			g.text(screen.screenFont(), arriving, tx + screen.listW - 4 - screen.screenFont().width(arriving), ty + 1, COLOR_GRAY);
		}
		if (list.isEmpty()) {
			g.textWithWordWrap(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.town.residents.none"), tx + 4, ty + TOWN_HEADER_H + 4,
					screen.listW - 8, COLOR_WHITE, false);
		}
		if (selectedResident >= list.size()) selectedResident = -1;
		int rowH = townRowH(list.size());
		float iconScale = Math.min(1f, (rowH - 2) / 16f);
		int textDy = (rowH - 8) / 2;
		int visible = townVisible(list.size());
		residentScroll = Math.clamp(residentScroll, 0, Math.max(0, list.size() - visible));
		if (list.size() > visible) { // scroll bar
			int barH = visible * rowH;
			int knobH = Math.max(6, barH * visible / list.size());
			int knobY = ty + TOWN_HEADER_H + (barH - knobH) * residentScroll / (list.size() - visible);
			g.fill(tx + screen.listW - 3, ty + TOWN_HEADER_H, tx + screen.listW, ty + TOWN_HEADER_H + barH, COLOR_DARK);
			g.fill(tx + screen.listW - 3, knobY, tx + screen.listW, knobY + knobH, COLOR_LIGHT);
		}
		MarketSnapshotS2C.ResidentView hovered = null;
		for (int i = residentScroll; i < list.size() && i < residentScroll + visible; i++) {
			MarketSnapshotS2C.ResidentView r = list.get(i);
			int rowY = ty + TOWN_HEADER_H + (i - residentScroll) * rowH;
			boolean over = mouseX >= tx && mouseX < tx + screen.listW && mouseY >= rowY && mouseY < rowY + rowH;
			if (i == selectedResident) g.fill(tx, rowY, tx + screen.listW, rowY + rowH, 0xFF6F6F9F);
			else if (over) g.fill(tx, rowY, tx + screen.listW, rowY + rowH, 0xFF9B9B9B);
			if (over) hovered = r;
			if (r.favorite().isPresent()) {
				g.pose().pushMatrix();
				g.pose().translate(tx + 2 + (16 - 16 * iconScale) / 2, rowY + (rowH - 16 * iconScale) / 2);
				g.pose().scale(iconScale, iconScale);
				g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(r.favorite().get())), 0, 0);
				g.pose().popMatrix();
			}
			boolean arriving = r.state() == MarketSnapshotS2C.ResidentView.ARRIVING;
			int level = ResidentMath.friendshipLevel(r.points());
			String status;
			int color;
			if (arriving) {
				status = Component.translatable("screen.ak_trade_expansion.town.residents.state.3").getString();
				color = COLOR_ORANGE;
			} else if (view.friendship() && level > 0) {
				status = Component.translatable("resident.ak_trade_expansion.friendship." + level).getString();
				color = COLOR_FRIEND;
			} else {
				status = Component.translatable("screen.ak_trade_expansion.town.residents.state." + r.state()).getString();
				color = COLOR_GRAY;
			}
			if (r.favour()) status = "! " + status;
			g.text(screen.screenFont(), status, tx + screen.listW - 6 - screen.screenFont().width(status), rowY + textDy, r.favour() ? COLOR_GOLD : color);
			screen.fit(g, residentName(r).getString(), tx + 20, rowY + textDy, screen.listW - 32 - screen.screenFont().width(status),
					arriving ? COLOR_GRAY : COLOR_WHITE, true);
		}
		int bottom = ty + screen.rows * ROW_H;
		screen.fit(g, Component.translatable(view.friendship() ? "screen.ak_trade_expansion.town.residents.footer"
				: "screen.ak_trade_expansion.town.residents.footer.names").getString(), tx + 4, bottom - 10, screen.listW - 8, COLOR_GRAY, true);

		MarketSnapshotS2C.ResidentView selected = selectedResident >= 0 ? list.get(selectedResident) : null;
		if (selected == null) {
			g.textWithWordWrap(screen.screenFont(), Component.translatable(view.friendship() ? "screen.ak_trade_expansion.town.residents.hint"
					: "screen.ak_trade_expansion.town.residents.hint.names"), px, y + 38, PANEL_W, COLOR_TEXT, false);
		} else {
			extractResidentPanel(g, view, selected, px, y, mouseX, mouseY);
		}
		if (hovered != null) g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(residentTooltip(view, hovered)), Optional.empty(), mouseX, tooltipY(mouseY));
	}

	/** The selected resident: name, why it came, since when, whether it stays, its favourite, the friendship. */
	private void extractResidentPanel(GuiGraphicsExtractor g, MarketSnapshotS2C.ResidentsView view, MarketSnapshotS2C.ResidentView r, int px, int y,
			int mouseX, int mouseY) {
		screen.fit(g, residentName(r).getString(), px, y + 36, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, causeLine(r).getString(), px, y + 46, PANEL_W, COLOR_DARK, false);
		screen.fit(g, (r.state() == MarketSnapshotS2C.ResidentView.ARRIVING ? daysLine(r) : stayLine(r, true)).getString(), px, y + 55, PANEL_W, COLOR_DARK, false);
		if (mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 46 && mouseY < y + 64) {
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(causeLine(r), daysLine(r), stayLine(r, false))), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		if (!view.friendship()) return;
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.town.residents.favorite"), px, y + 67, COLOR_DARK, false);
		if (r.favorite().isPresent()) {
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(r.favorite().get()));
			g.item(stack, px, y + 76);
			screen.fit(g, stack.getHoverName().getString(), px + 18, y + 80, PANEL_W - 18, COLOR_TEXT, false);
			if (mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 76 && mouseY < y + 92) {
				g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(stack.getHoverName())), Optional.empty(), mouseX, tooltipY(mouseY));
			}
		}
		int level = ResidentMath.friendshipLevel(r.points());
		String friendship = Component.translatable("resident.ak_trade_expansion.friendship." + level).getString();
		String points = level >= ResidentMath.FRIENDSHIP_MAX ? String.valueOf((long) Math.floor(r.points()))
				: (long) Math.floor(r.points()) + "/" + (long) Math.ceil(ResidentMath.FRIENDSHIP_THRESHOLDS[level]);
		g.text(screen.screenFont(), points, px + PANEL_W - screen.screenFont().width(points), y + 95, COLOR_DARK, false);
		screen.fit(g, friendship, px, y + 95, PANEL_W - screen.screenFont().width(points) - 4, COLOR_FRIEND_DARK, false);
		// progress to the next level
		double low = level == 0 ? 0 : ResidentMath.FRIENDSHIP_THRESHOLDS[level - 1];
		double high = level >= ResidentMath.FRIENDSHIP_MAX ? low : ResidentMath.FRIENDSHIP_THRESHOLDS[level];
		double share = high <= low ? 1 : Math.clamp((r.points() - low) / (high - low), 0, 1);
		g.fill(px, y + 105, px + PANEL_W, y + 108, 0xFF8B8B8B);
		g.fill(px, y + 105, px + (int) Math.round(PANEL_W * share), y + 108, COLOR_FRIEND_DARK);
		if (r.state() != MarketSnapshotS2C.ResidentView.ARRIVING) {
			screen.fit(g, Component.translatable(r.giftedToday() ? "screen.ak_trade_expansion.town.residents.gifted.short"
					: "screen.ak_trade_expansion.town.residents.can_gift.short").getString(), px, y + 111, PANEL_W, COLOR_DARK, false);
		}
		if (mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 94 && mouseY < y + 120) {
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(friendshipLines(r)), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	private static Component residentName(MarketSnapshotS2C.ResidentView r) {
		return Component.translatable(ResidentMath.nameKey(r.name()));
	}

	/** "Came to the inn", "Moved from (village)", "On the way from (village)". */
	private static Component causeLine(MarketSnapshotS2C.ResidentView r) {
		String key = "screen.ak_trade_expansion.town.residents.cause." + r.state();
		if (r.state() == MarketSnapshotS2C.ResidentView.MOVED || r.state() == MarketSnapshotS2C.ResidentView.ARRIVING) {
			return Component.translatable(key, r.from().orElse(Component.translatable("message.ak_trade_expansion.resident.far_away")));
		}
		return Component.translatable(key);
	}

	private static Component daysLine(MarketSnapshotS2C.ResidentView r) {
		if (r.state() == MarketSnapshotS2C.ResidentView.ARRIVING) return Component.translatable("screen.ak_trade_expansion.town.residents.days.arriving");
		return r.days() == 0 ? Component.translatable("screen.ak_trade_expansion.town.residents.days.today")
				: Component.translatable("screen.ak_trade_expansion.town.residents.days", r.days());
	}

	/** Whether it stays (it has traded) or may move away. */
	private static Component stayLine(MarketSnapshotS2C.ResidentView r, boolean shortForm) {
		String key = "screen.ak_trade_expansion.town.residents." + (r.settled() ? "settled" : "unsettled") + (shortForm ? ".short" : "");
		return Component.translatable(key);
	}

	private static List<Component> friendshipLines(MarketSnapshotS2C.ResidentView r) {
		List<Component> lines = new ArrayList<>();
		int level = ResidentMath.friendshipLevel(r.points());
		Component name = Component.translatable("resident.ak_trade_expansion.friendship." + level);
		long points = (long) Math.floor(r.points());
		lines.add(level >= ResidentMath.FRIENDSHIP_MAX ? Component.translatable("screen.ak_trade_expansion.town.residents.friendship.max", name, points)
				: Component.translatable("screen.ak_trade_expansion.town.residents.friendship", name, points, (long) Math.ceil(ResidentMath.FRIENDSHIP_THRESHOLDS[level])));
		if (r.state() != MarketSnapshotS2C.ResidentView.ARRIVING) {
			lines.add(Component.translatable(r.giftedToday() ? "screen.ak_trade_expansion.town.residents.gifted" : "screen.ak_trade_expansion.town.residents.can_gift")
					.withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.town.residents.friendship.how").withStyle(net.minecraft.ChatFormatting.GRAY));
		return lines;
	}

	private static List<Component> residentTooltip(MarketSnapshotS2C.ResidentsView view, MarketSnapshotS2C.ResidentView r) {
		List<Component> lines = new ArrayList<>();
		lines.add(residentName(r));
		lines.add(causeLine(r).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
		lines.add(daysLine(r).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
		boolean arriving = r.state() == MarketSnapshotS2C.ResidentView.ARRIVING;
		if (!arriving) lines.add(stayLine(r, false).copy().withStyle(r.settled() ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GRAY));
		if (view.friendship()) {
			if (r.favorite().isPresent()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.town.residents.favorite.line",
						new ItemStack(BuiltInRegistries.ITEM.getValue(r.favorite().get())).getHoverName()).withColor(COLOR_FRIEND));
			}
			lines.addAll(friendshipLines(r).subList(0, arriving ? 1 : 2));
			if (r.favour()) lines.add(Component.translatable("screen.ak_trade_expansion.town.residents.favour").withStyle(net.minecraft.ChatFormatting.GOLD));
		}
		if (!arriving) {
			lines.add(r.nearby()
					? Component.translatable("screen.ak_trade_expansion.town.residents.where", Directions.of(r.dx(), r.dz()),
							Math.round(Math.sqrt((double) r.dx() * r.dx() + (double) r.dz() * r.dz()))).withStyle(net.minecraft.ChatFormatting.AQUA)
					: Component.translatable("screen.ak_trade_expansion.town.residents.away").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
		}
		lines.add(Component.translatable("screen.ak_trade_expansion.town.select_hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
		return lines;
	}
}
