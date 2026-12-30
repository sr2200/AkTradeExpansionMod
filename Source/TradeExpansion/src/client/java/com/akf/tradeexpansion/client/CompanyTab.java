package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.company.CompanyService;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.CompanyRequestC2S;
import com.akf.tradeexpansion.network.CompanyRequestC2S.Action;
import com.akf.tradeexpansion.network.CompanyS2C;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

import static com.akf.tradeexpansion.client.MarketScreen.*;

/** The company page of the staff tab (design AF-6): founding, funds, branches and the shares of the trade at this market. */
final class CompanyTab {
	static final String K = "screen.ak_trade_expansion.company.";
	/** Ticks between requests while the page is shown (points change with trades and time). */
	private static final int REFRESH_TICKS = 100;
	private static final int COLOR_OWN = 0xFF5A5A3A;
	private static final int COLOR_HOVER = 0xFF9B9B9B;
	private static final int COLOR_BAR = 0xFF6F7F9F;
	private static final int COLOR_MATCH = 0xFF4A3A5A;
	private static final int COLOR_POLICY = 0xFF3A5A4A;
	private static final int COLOR_TREND = 0xFF5A4A2A;
	private static final int COLOR_PICKED = 0xFF6F6F9F;

	/** RENAME: the name box; CLOSE and DISSOLVE: asks once more; MATCH: the challenge of a guild or the match against it; POLICY and TREND (AF-8): a goods group is picked from the list; STATUE (AF-10): asks before buying one. */
	private enum Mode { PAGE, RENAME, CLOSE, DISSOLVE, MATCH, POLICY, TREND, STATUE }

	/** The rows before the list that open a page of their own. */
	private enum Top { MATCH, POLICY, TREND, STATUE }

	private final MarketScreen screen;
	private CompanyS2C data;
	/** The staff tab shows this page, not the employees. */
	private boolean shown;
	private Mode mode = Mode.PAGE;
	/** AF-8: the goods group picked on the POLICY or TREND page. */
	private Identifier picked;
	/** The list shows the player's branches, not the shares at this market. */
	private boolean branches;
	private boolean pending;
	private int refresh;
	private String typed = "";

	private EditBox nameBox;
	private Button switchButton;
	private Button confirmButton;
	private Button cancelButton;
	private Button depositSmallButton;
	private Button depositLargeButton;
	private Button withdrawButton;
	private Button withdrawAllButton;
	private Button openButton;
	private Button moveButton;
	private Button closeButton;
	private Button renameButton;
	private Button crestButton;
	private Button listButton;
	private Button dissolveButton;
	private Button declineButton;
	private Button backButton;

	CompanyTab(MarketScreen screen) {
		this.screen = screen;
	}

	void init(Consumer<AbstractWidget> add, int x, int y, int panelX) {
		int px = x + panelX;
		nameBox = new EditBox(screen.screenFont(), px, y + 50, PANEL_W, 14, Component.translatable(K + "name"));
		nameBox.setMaxLength(CompanyService.MAX_NAME);
		nameBox.setValue(typed);
		nameBox.setResponder(text -> typed = text);
		add.accept(nameBox);
		switchButton = button(add, Component.empty(), this::toggle, px, y + 137, PANEL_W);
		confirmButton = button(add, Component.empty(), this::confirm, px, y + 107, PANEL_W);
		cancelButton = button(add, Component.translatable("gui.cancel"), () -> mode(Mode.PAGE), px, y + 122, PANEL_W);
		depositSmallButton = button(add, Component.empty(), () -> send(Action.DEPOSIT, shift() ? 1_000 : 100), px, y + 62, 38);
		depositLargeButton = button(add, Component.empty(), () -> send(Action.DEPOSIT, shift() ? 10_000 : 1_000), px + 40, y + 62, 38);
		withdrawButton = button(add, Component.empty(), () -> send(Action.WITHDRAW, shift() ? 10_000 : 1_000), px, y + 77, 38);
		withdrawAllButton = button(add, Component.translatable(K + "withdraw_all"), () -> send(Action.WITHDRAW, 0), px + 40, y + 77, 38);
		openButton = button(add, Component.empty(), () -> send(Action.OPEN, 0), px, y + 92, PANEL_W);
		moveButton = button(add, Component.translatable(K + "move"), () -> send(Action.MOVE, 0), px, y + 92, 38);
		closeButton = button(add, Component.translatable(K + "close"), () -> mode(Mode.CLOSE), px + 40, y + 92, 38);
		renameButton = button(add, Component.translatable(K + "rename"), () -> mode(Mode.RENAME), px, y + 107, 38);
		crestButton = button(add, Component.translatable(K + "crest"), () -> send(Action.CREST, 0), px + 40, y + 107, 38);
		listButton = button(add, Component.empty(), () -> {
			branches = !branches;
			screen.resetScroll();
			screen.refreshButtons();
		}, px, y + 122, 38);
		dissolveButton = button(add, Component.translatable(K + "dissolve"), () -> mode(Mode.DISSOLVE), px + 40, y + 122, 38);
		declineButton = button(add, Component.translatable(K + "match.decline"), () -> send(Action.MATCH_DECLINE, 0), px, y + 122, 38);
		backButton = button(add, Component.translatable("gui.back"), () -> mode(Mode.PAGE), px + 40, y + 122, 38);
	}

	private static Button button(Consumer<AbstractWidget> add, Component text, Runnable action, int x, int y, int width) {
		Button b = FittedButton.create(text, w -> action.run(), x, y, width, 14);
		add.accept(b);
		return b;
	}

	private static boolean shift() {
		return Minecraft.getInstance().hasShiftDown();
	}

	// ---- state ----

	/** The staff tab was chosen: the employees first. */
	void reset() {
		shown = false;
		mode = Mode.PAGE;
	}

	/** Shows this page (the tab is the staff tab). */
	void show() {
		shown = true;
		mode = Mode.PAGE;
		refresh = 0;
		send(Action.LIST, 0);
	}

	private void toggle() {
		if (shown) shown = false;
		else show();
		screen.resetScroll();
		screen.refreshButtons();
	}

	boolean shown() {
		return shown;
	}

	CompanyS2C data() {
		return data;
	}

	/** There is a page: the server has companies on, or the player still has one. */
	boolean available() {
		return data != null && (data.enabled() || data.company().isPresent());
	}

	private Optional<CompanyS2C.View> company() {
		return data == null ? Optional.empty() : data.company();
	}

	private Optional<CompanyS2C.BranchView> here() {
		return company().flatMap(c -> c.branch(screen.marketId()));
	}

	private Optional<CompanyS2C.MatchView> match() {
		return company().flatMap(CompanyS2C.View::match);
	}

	/** AF-5: the page of the challenge or the match (from the board). */
	void showMatch() {
		if (match().isPresent()) mode(Mode.MATCH);
	}

	private Optional<CompanyS2C.Choices> choices() {
		return data == null ? Optional.empty() : data.choices();
	}

	/** AF-8: the goods groups of the page that asks for one. */
	private List<CompanyS2C.GroupView> groups() {
		return choices().map(c -> mode == Mode.TREND ? c.trends() : c.groups()).orElse(List.of());
	}

	private boolean picking() {
		return mode == Mode.POLICY || mode == Mode.TREND;
	}

	private Identifier policy() {
		return here().flatMap(CompanyS2C.BranchView::policy).orElse(null);
	}

	private static boolean ownList(Mode mode) {
		return mode == Mode.MATCH || mode == Mode.POLICY || mode == Mode.TREND;
	}

	private void mode(Mode newMode) {
		if (ownList(newMode) || ownList(mode)) screen.resetScroll();
		mode = newMode;
		picked = newMode == Mode.POLICY ? policy() : null;
		if (newMode == Mode.RENAME) nameBox.setValue(company().map(CompanyS2C.View::name).orElse(""));
		screen.refreshButtons();
	}

	private void send(Action action, long amount) {
		send(action, amount, nameBox == null ? typed : nameBox.getValue());
	}

	private void send(Action action, long amount, String name) {
		if (action != Action.LIST) {
			if (pending) return;
			pending = true;
		}
		ClientPlayNetworking.send(new CompanyRequestC2S(screen.marketId(), action, amount, name, screen.payingByCard()));
		if (action != Action.LIST) screen.refreshButtons();
	}

	private void confirm() {
		if (company().isEmpty()) {
			if (canFound()) send(Action.FOUND, 0);
			return;
		}
		switch (mode) {
			case RENAME -> {
				if (named()) send(Action.RENAME, 0);
			}
			case CLOSE -> send(Action.CLOSE, 0);
			case DISSOLVE -> send(Action.DISSOLVE, 0);
			case STATUE -> send(Action.STATUE, 0);
			case MATCH -> match().filter(m -> !m.accepted()).ifPresent(m -> send(Action.MATCH_ACCEPT, m.goal()));
			case POLICY, TREND -> {
				if (canPick()) send(mode == Mode.POLICY ? Action.POLICY : Action.TREND, 0, picked.toString());
			}
			case PAGE -> {
			}
		}
	}

	private boolean canPick() {
		if (picked == null || groups().stream().noneMatch(v -> v.group().equals(picked))) return false;
		return mode == Mode.TREND || !picked.equals(policy()) && choices().orElseThrow().policyDays() == 0;
	}

	private boolean named() {
		return !nameBox.getValue().isBlank();
	}

	private boolean canFound() {
		return data != null && data.enabled() && data.terms().place() && data.terms().reputation() && data.terms().rank() && named();
	}

	void onData(CompanyS2C fresh) {
		if (fresh.marketId() != screen.marketId()) return;
		data = fresh;
		if (fresh.action() != Action.LIST) {
			pending = false;
			if (fresh.result() == TradeResult.SUCCESS) {
				if (fresh.action() != Action.MATCH_ACCEPT) mode = Mode.PAGE;
				nameBox.setFocused(false);
				if (screen.getFocused() == nameBox) screen.setFocused(null);
				screen.status(Component.translatable(K + "done." + fresh.action().name().toLowerCase(Locale.ROOT), CoinItem.formatCopper(fresh.amount())), true);
			} else {
				screen.status(Component.translatable(fresh.result().translationKey()), false);
			}
		}
		if (mode == Mode.MATCH && match().isEmpty()) mode = Mode.PAGE;
		if (picking() && groups().isEmpty()) mode = Mode.PAGE;
		if (mode == Mode.CLOSE && here().filter(b -> !b.headquarters()).isEmpty()) mode = Mode.PAGE;
		screen.refreshButtons();
	}

	void tick(boolean tabShown) {
		if (tabShown && shown && ++refresh >= REFRESH_TICKS) {
			refresh = 0;
			if (!pending) send(Action.LIST, 0);
		}
	}

	/** @return the key was for the name box */
	boolean keyPressed(KeyEvent event) {
		if (nameBox == null || !nameBox.isFocused() || !nameBox.isVisible() || event.isEscape()) return false;
		if (event.isConfirmation()) {
			confirm();
			return true;
		}
		return nameBox.keyPressed(event) || nameBox.canConsumeInput(); // "E" must not close the screen
	}

	// ---- widgets ----

	/**
	 * @param tabShown   the staff tab is open and nothing covers it
	 * @param staffIdle  the staff page shows its list with nobody chosen (where the switch has its place)
	 * @param staffEmpty staff is off and the player has no employees: only this page is of use
	 */
	void updateButtons(boolean tabShown, boolean staffIdle, boolean staffEmpty) {
		if (nameBox == null) return;
		if (shown && data != null && !available()) shown = false;
		if (tabShown && !shown && staffEmpty && available()) shown = true;
		boolean page = tabShown && shown && data != null;
		switchButton.setVisible(tabShown && !staffEmpty && available() && (shown || staffIdle));
		switchButton.setMessage(Component.translatable(shown ? K + "to_staff" : K + "to_company"));
		Optional<CompanyS2C.View> company = company();
		boolean founding = page && company.isEmpty();
		boolean main = page && company.isPresent() && mode == Mode.PAGE;
		boolean asking = page && company.isPresent() && mode != Mode.PAGE;
		boolean on = page && data.enabled();
		nameBox.setVisible(founding || asking && mode == Mode.RENAME);
		boolean matching = asking && mode == Mode.MATCH;
		boolean offered = matching && match().filter(m -> !m.accepted()).isPresent();
		boolean picking = asking && picking();
		confirmButton.setVisible(founding || asking && !matching || offered);
		cancelButton.setVisible(asking && !matching && !picking);
		declineButton.setVisible(offered);
		backButton.setVisible(matching || picking);
		CompanyS2C.BranchView here = page ? here().orElse(null) : null;
		boolean money = main && (here != null || company.get().branches().isEmpty());
		depositSmallButton.setVisible(money && on);
		depositLargeButton.setVisible(money && on);
		withdrawButton.setVisible(money);
		withdrawAllButton.setVisible(money);
		openButton.setVisible(main && on && here == null);
		moveButton.setVisible(main && on && here != null && !here.headquarters());
		closeButton.setVisible(main && on && here != null && !here.headquarters());
		renameButton.setVisible(main && on);
		crestButton.setVisible(main && on);
		listButton.setVisible(main && on);
		dissolveButton.setVisible(main);
		if (!page) return;
		CompanyS2C.Terms terms = data.terms();
		if (founding) {
			confirmButton.setMessage(Component.translatable(K + "found", CoinItem.formatCopper(terms.foundingCost())));
			confirmButton.active = !pending && canFound();
			return;
		}
		if (matching) {
			CompanyS2C.MatchView m = match().orElseThrow();
			boolean paid = company.get().funds() >= m.fee();
			confirmButton.setMessage(Component.translatable(K + "match.accept", CoinItem.formatCopper(m.fee())));
			confirmButton.setTooltip(Tooltip.create(Component.translatable(paid ? K + "match.accept.tooltip" : TradeResult.COMPANY_FUNDS.translationKey())));
			confirmButton.active = !pending && paid;
			declineButton.setTooltip(Tooltip.create(Component.translatable(K + "match.decline.tooltip")));
			declineButton.active = !pending;
			return;
		}
		confirmButton.setTooltip(null);
		if (picking) {
			confirmButton.setMessage(Component.translatable(K + (mode == Mode.POLICY ? "policy.confirm" : "trend.confirm")));
			confirmButton.active = !pending && canPick();
			return;
		}
		if (asking) {
			confirmButton.setMessage(Component.translatable(K + switch (mode) {
				case CLOSE -> "close.confirm";
				case DISSOLVE -> "dissolve.confirm";
				case STATUE -> "statue.confirm";
				default -> "rename.confirm";
			}));
			confirmButton.active = !pending && (mode != Mode.RENAME || named());
			return;
		}
		CompanyS2C.View view = company.get();
		boolean big = shift();
		depositSmallButton.setMessage(Component.literal(big ? "+1,000c" : "+100c"));
		depositLargeButton.setMessage(Component.literal(big ? "+10,000c" : "+1,000c"));
		withdrawButton.setMessage(Component.literal(big ? "-10,000c" : "-1,000c"));
		Tooltip deposit = Tooltip.create(Component.translatable(K + "deposit.tooltip"));
		depositSmallButton.setTooltip(deposit);
		depositLargeButton.setTooltip(deposit);
		withdrawButton.setTooltip(Tooltip.create(Component.translatable(K + "withdraw.tooltip")));
		withdrawAllButton.setTooltip(Tooltip.create(Component.translatable(K + "withdraw_all.tooltip")));
		depositSmallButton.active = depositLargeButton.active = !pending;
		withdrawButton.active = !pending && view.funds() >= (big ? 10_000 : 1_000);
		withdrawAllButton.active = !pending && view.funds() > 0;
		Component blocker = openBlocker(view, terms);
		openButton.setMessage(Component.translatable(K + "open", CoinItem.formatCopper(terms.branchCost())));
		openButton.active = !pending && blocker == null;
		openButton.setTooltip(Tooltip.create(blocker != null ? blocker : Component.translatable(K + "open.tooltip", CoinItem.formatCopper(terms.upkeep()))));
		moveButton.active = closeButton.active = !pending;
		moveButton.setTooltip(Tooltip.create(Component.translatable(K + "move.tooltip", CoinItem.formatCopper(terms.moveCost()))));
		closeButton.setTooltip(Tooltip.create(Component.translatable(K + "close.tooltip")));
		renameButton.active = crestButton.active = dissolveButton.active = !pending;
		crestButton.setTooltip(Tooltip.create(Component.translatable(K + "crest.tooltip")));
		dissolveButton.setTooltip(Tooltip.create(Component.translatable(K + "dissolve.tooltip")));
		listButton.setMessage(Component.translatable(branches ? K + "list.shares" : K + "list.branches"));
	}

	private static Component openBlocker(CompanyS2C.View view, CompanyS2C.Terms terms) {
		if (!terms.place()) return Component.translatable(TradeResult.COMPANY_PLACE.translationKey());
		if (!terms.reputation()) return Component.translatable(K + "need.reputation", levelName(terms.minLevel()));
		return view.branches().size() >= view.limit() ? Component.translatable(TradeResult.COMPANY_LIMIT.translationKey()) : null;
	}

	// ---- drawing ----

	private boolean branchList() {
		return company().isPresent() && (branches || !data.enabled());
	}

	/** Rows of the list, its title line included. */
	int rowCount() {
		if (data == null || company().isEmpty()) return 0;
		if (mode == Mode.MATCH && match().isPresent()) return 3 + match().get().goods().size();
		if (picking()) return 1 + groups().size();
		return 1 + tops().size() + (branchList() ? company().get().branches().size() : data.shares().size());
	}

	/** The rows the list starts with: the challenge or match, the policy of the branch here and the trend to be chosen. */
	private List<Top> tops() {
		List<Top> list = new ArrayList<>();
		if (match().isPresent()) list.add(Top.MATCH);
		choices().ifPresent(c -> {
			if (!c.trends().isEmpty()) list.add(Top.TREND);
			if (!c.groups().isEmpty()) list.add(Top.POLICY);
		});
		if (data.enabled() && company().filter(c -> c.standing().rank() >= CompanyMath.RANK_MAX).isPresent()) list.add(Top.STATUE);
		return list;
	}

	/** 1 when the board starts with the challenge or the match. */
	private int matchRows() {
		return match().isPresent() ? 1 : 0;
	}

	/** @param index the row clicked, with the rows scrolled away; the title line stays at the top */
	void clickRow(int index) {
		int row = index - 1;
		if (data == null || row < screen.scroll) return;
		if (mode == Mode.PAGE && row < tops().size()) {
			switch (tops().get(row)) {
				case MATCH -> showMatch();
				case POLICY -> mode(Mode.POLICY);
				case TREND -> mode(Mode.TREND);
				case STATUE -> mode(Mode.STATUE);
			}
		} else if (picking() && row < groups().size()) {
			picked = groups().get(row).group();
			screen.refreshButtons();
		}
	}

	void extract(GuiGraphicsExtractor g, int lx, int ly, int listW, int rows, int scroll, int px, int y, int mouseX, int mouseY) {
		Font font = screen.screenFont();
		if (data == null) {
			g.text(font, Component.translatable("screen.ak_trade_expansion.loading"), lx + 4, ly + 4, COLOR_WHITE);
			return;
		}
		if (company().isEmpty()) {
			extractFounding(g, font, lx, ly, listW, rows, px, y);
			return;
		}
		CompanyS2C.View view = company().get();
		g.fill(lx, ly, lx + listW, ly + ROW_H, COLOR_DARK);
		if (mode == Mode.MATCH && view.match().isPresent()) {
			extractMatch(g, font, view, view.match().get(), lx, ly, listW, rows, scroll, px, y, mouseX, mouseY);
			return;
		}
		if (picking()) {
			extractGroups(g, font, lx, ly, listW, rows, scroll, px, y, mouseX, mouseY);
			return;
		}
		List<Top> tops = tops();
		int first = tops.size();
		for (int row = 0; row < rows - 1 && scroll + row < first; row++) {
			int ry = ly + (row + 1) * ROW_H;
			boolean over = mouseX >= lx && mouseX < lx + listW - SCROLLBAR_W && mouseY >= ry && mouseY < ry + ROW_H;
			extractTop(g, tops.get(scroll + row), lx, ry, listW, over);
			if (over) g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, topTooltip(tops.get(scroll + row))), Optional.empty(), mouseX, mouseY);
		}
		// AF-8: the company's rank at the end of the title line
		String rank = Component.translatable(K + "rank", rank(view.standing().rank())).getString();
		int titleW = listW - 14 - font.width(rank) - 6;
		g.text(font, rank, lx + listW - SCROLLBAR_W - 3 - font.width(rank), ly + 5, COLOR_GOLD);
		if (mouseX >= lx && mouseX < lx + listW && mouseY >= ly && mouseY < ly + ROW_H) {
			g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, rankTooltip(view.standing())), Optional.empty(), mouseX, mouseY);
		}
		if (branchList()) {
			screen.fit(g, Component.translatable(K + "title.branches", view.branches().size(), view.limit()).getString(), lx + 4, ly + 5, titleW, COLOR_WHITE, true);
			for (int row = Math.max(0, first - scroll); row < rows - 1 && scroll + row - first < view.branches().size(); row++) {
				extractBranch(g, font, view.branches().get(scroll + row - first), lx, ly + (row + 1) * ROW_H, listW, mouseX, mouseY);
			}
		} else {
			screen.fit(g, Component.translatable(K + "title.shares").getString(), lx + 4, ly + 5, titleW, COLOR_WHITE, true);
			for (int row = Math.max(0, first - scroll); row < rows - 1 && scroll + row - first < data.shares().size(); row++) {
				extractShare(g, font, scroll + row - first, lx, ly + (row + 1) * ROW_H, listW, mouseX, mouseY);
			}
			if (data.shares().isEmpty()) {
				StaffTab.wrapped(g, font, Component.translatable(TradeResult.COMPANY_PLACE.translationKey()), lx + 4, ly + (1 + first) * ROW_H + 4, listW - 14, 40, COLOR_WHITE);
			}
		}
		extractPanel(g, font, view, px, y);
	}

	// ---- AF-8: the rank, the policy and the next trend ----

	static Component rank(int rank) {
		return Component.translatable("company.ak_trade_expansion.rank." + rank);
	}

	/** What the next rank needs, and what it brings (also in the notebook). */
	static List<Component> rankTooltip(CompanyS2C.Standing s) {
		List<Component> tip = new ArrayList<>();
		tip.add(Component.translatable(K + "rank", rank(s.rank())).withStyle(ChatFormatting.GOLD));
		if (s.rank() >= CompanyMath.RANK_MAX) {
			tip.add(Component.translatable(K + "rank.top").withStyle(ChatFormatting.GRAY));
			return tip;
		}
		tip.add(Component.translatable(K + "rank.next", rank(s.rank() + 1)));
		int[] need = CompanyMath.rankNeeds(s.rank() + 1), have = {s.branches(), s.influential(), s.leading(), s.beaten()};
		String[] what = {"branches", "influential", "leading", "beaten"};
		for (int i = 0; i < need.length; i++) {
			if (need[i] <= 0) continue;
			boolean met = have[i] >= need[i];
			tip.add(Component.literal(met ? "○ " : "× ").append(Component.translatable(K + "rank." + what[i], have[i], need[i]))
					.withStyle(met ? ChatFormatting.GREEN : ChatFormatting.GRAY));
		}
		if (s.rank() + 1 == CompanyMath.RANK_POLICY) tip.add(Component.translatable(K + "rank.policy").withStyle(ChatFormatting.YELLOW));
		if (s.rank() + 1 == CompanyMath.RANK_HALL) tip.add(Component.translatable(K + "rank.hall").withStyle(ChatFormatting.YELLOW));
		if (s.rank() + 1 == CompanyMath.RANK_MAX) tip.add(Component.translatable(K + "rank.statue").withStyle(ChatFormatting.YELLOW));
		return tip;
	}

	private void extractTop(GuiGraphicsExtractor g, Top top, int lx, int ry, int listW, boolean over) {
		if (top == Top.MATCH) {
			extractMatchRow(g, lx, ry, listW, over);
			return;
		}
		if (top == Top.STATUE) {
			g.fill(lx, ry, lx + listW - SCROLLBAR_W, ry + ROW_H, over ? COLOR_HOVER : COLOR_OWN);
			g.item(new ItemStack(ModBlocks.COMPANY_STATUE), lx + 2, ry + 1);
			screen.fit(g, Component.translatable(K + "statue.row", CoinItem.formatCopper(data.terms().statueCost())).getString(), lx + 21, ry + 5,
					listW - SCROLLBAR_W - 25, COLOR_WHITE, true);
			return;
		}
		boolean trend = top == Top.TREND;
		g.fill(lx, ry, lx + listW - SCROLLBAR_W, ry + ROW_H, over ? COLOR_HOVER : trend ? COLOR_TREND : COLOR_POLICY);
		Identifier policy = policy();
		ItemStack icon = trend || policy == null ? ItemStack.EMPTY
				: choices().orElseThrow().groups().stream().filter(v -> v.group().equals(policy)).findFirst().map(CompanyS2C.GroupView::icon).orElse(ItemStack.EMPTY);
		g.item(icon.isEmpty() ? new ItemStack(trend ? Items.FIREWORK_ROCKET : Items.WRITABLE_BOOK) : icon, lx + 2, ry + 1);
		Component text = trend ? Component.translatable(K + "trend.row", choices().orElseThrow().trendDays())
				: policy == null ? Component.translatable(K + "policy.row.none") : Component.translatable(K + "policy.row", GoodsGroups.name(policy));
		screen.fit(g, text.getString(), lx + 21, ry + 5, listW - SCROLLBAR_W - 25, trend || policy == null ? COLOR_GOLD : COLOR_WHITE, true);
	}

	private List<Component> topTooltip(Top top) {
		if (top == Top.MATCH) return matchTooltip();
		List<Component> tip = new ArrayList<>();
		if (top == Top.STATUE) {
			tip.add(Component.translatable(K + "statue.rules"));
			tip.add(Component.translatable(K + "top.open").withStyle(ChatFormatting.DARK_GRAY));
			return tip;
		}
		CompanyS2C.Choices c = choices().orElseThrow();
		if (top == Top.TREND) {
			tip.add(Component.translatable(K + "trend.rules"));
		} else {
			tip.add(Component.translatable(K + "policy.rules"));
			if (c.policyDays() > 0) tip.add(Component.translatable(K + "policy.wait", c.policyDays()).withStyle(ChatFormatting.GRAY));
			c.nextTrend().ifPresent(g -> tip.add(Component.translatable(K + "trend.next", GoodsGroups.name(g), c.trendDays()).withStyle(ChatFormatting.GOLD)));
		}
		tip.add(Component.translatable(K + "top.open").withStyle(ChatFormatting.DARK_GRAY));
		return tip;
	}

	/** The page that asks for a goods group. */
	private void extractGroups(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int scroll, int px, int y, int mouseX, int mouseY) {
		boolean trend = mode == Mode.TREND;
		CompanyS2C.Choices c = choices().orElseThrow();
		screen.fit(g, Component.translatable(K + (trend ? "trend.title" : "policy.title")).getString(), lx + 4, ly + 5, listW - 14, COLOR_WHITE, true);
		List<CompanyS2C.GroupView> groups = groups();
		int right = lx + listW - SCROLLBAR_W;
		Identifier policy = trend ? null : policy();
		for (int row = 0; row < rows - 1 && scroll + row < groups.size(); row++) {
			CompanyS2C.GroupView v = groups.get(scroll + row);
			int ry = ly + (row + 1) * ROW_H;
			boolean over = mouseX >= lx && mouseX < right && mouseY >= ry && mouseY < ry + ROW_H;
			if (v.group().equals(picked)) g.fill(lx, ry, right, ry + ROW_H, COLOR_PICKED);
			else if (over) g.fill(lx, ry, right, ry + ROW_H, COLOR_HOVER);
			g.item(v.icon(), lx + 2, ry + 1);
			boolean current = v.group().equals(policy);
			String count = Component.translatable(K + (current ? "policy.current" : "group.goods"), v.goods()).getString();
			int w = font.width(count);
			g.text(font, count, right - 3 - w, ry + 5, current ? COLOR_GOLD : COLOR_WHITE);
			screen.fit(g, GoodsGroups.name(v.group()).getString(), lx + 21, ry + 5, right - 9 - w - lx - 21, COLOR_WHITE, true);
		}
		int days = trend ? c.trendDays() : c.policyDays();
		if (days > 0) screen.fit(g, Component.translatable(K + (trend ? "trend.days" : "policy.days"), days).getString(), px, y + 34, PANEL_W, trend ? COLOR_TEXT : COLOR_WARNING, false);
		StaffTab.wrapped(g, font, Component.translatable(K + (trend ? "trend.rules" : "policy.rules")), px, y + 45, PANEL_W, 60, COLOR_DARK);
	}

	// ---- AF-5: the challenge and the match ----

	/** One line on the challenge or the match (also on the board and in the notebook). */
	static Component matchText(CompanyS2C.MatchView m) {
		Component guild = RivalGuilds.name(m.guild());
		return m.accepted() ? Component.translatable(K + "match.row", guild, CoinItem.formatCopper(m.score()), CoinItem.formatCopper(m.goal()), m.daysLeft())
				: Component.translatable(K + "match.row.offer", guild, m.daysLeft());
	}

	static List<Component> matchTooltip(CompanyS2C.MatchView m) {
		List<Component> tip = new ArrayList<>();
		tip.add(Component.translatable(K + "match.title", RivalGuilds.name(m.guild()), m.marketName()).withStyle(ChatFormatting.GOLD));
		if (m.accepted()) {
			tip.add(Component.translatable(K + "match.own", CoinItem.formatCopper(m.score()), CoinItem.formatCopper(m.goal())));
			tip.add(Component.translatable(K + "match.rival", CoinItem.formatCopper(m.rival())).withStyle(ChatFormatting.GRAY));
			tip.add(Component.translatable(K + "match.left", m.daysLeft()).withStyle(ChatFormatting.GRAY));
		} else {
			tip.add(Component.translatable(K + "match.goal", m.days(), CoinItem.formatCopper(m.goal())));
			tip.add(Component.translatable(K + "match.answer", m.daysLeft()).withStyle(ChatFormatting.GRAY));
		}
		return tip;
	}

	private List<Component> matchTooltip() {
		List<Component> tip = matchTooltip(match().orElseThrow());
		tip.add(Component.translatable(K + "match.open").withStyle(ChatFormatting.DARK_GRAY));
		return tip;
	}

	private void extractMatchRow(GuiGraphicsExtractor g, int lx, int ry, int listW, boolean over) {
		g.fill(lx, ry, lx + listW - SCROLLBAR_W, ry + ROW_H, over ? COLOR_HOVER : COLOR_MATCH);
		g.item(new ItemStack(Items.GOAT_HORN), lx + 2, ry + 1);
		screen.fit(g, matchText(match().orElseThrow()).getString(), lx + 21, ry + 5, listW - SCROLLBAR_W - 25, COLOR_GOLD, true);
	}

	private void extractMatch(GuiGraphicsExtractor g, Font font, CompanyS2C.View view, CompanyS2C.MatchView m, int lx, int ly, int listW, int rows, int scroll,
			int px, int y, int mouseX, int mouseY) {
		screen.fit(g, Component.translatable(K + "match.title", RivalGuilds.name(m.guild()), m.marketName()).getString(), lx + 4, ly + 5, listW - 14, COLOR_WHITE, true);
		int right = lx + listW - SCROLLBAR_W;
		for (int row = 0; row < rows - 1 && scroll + row < 2 + m.goods().size(); row++) {
			int ry = ly + (row + 1) * ROW_H, index = scroll + row;
			if (index < 2) {
				long value = index == 0 ? m.score() : m.rival();
				Component text = m.accepted() ? Component.translatable(K + (index == 0 ? "match.own" : "match.rival"), CoinItem.formatCopper(value), CoinItem.formatCopper(m.goal()))
						: index == 0 ? Component.translatable(K + "match.goal", m.days(), CoinItem.formatCopper(m.goal()))
						: Component.translatable(K + "match.prize", CoinItem.formatCopper(m.fee()), CoinItem.formatCopper(m.fee() * 3));
				g.fill(lx, ry, right, ry + ROW_H, index == 0 ? COLOR_OWN : COLOR_MATCH);
				if (m.accepted()) {
					g.fill(lx, ry + ROW_H - 3, lx + (int) ((right - lx) * Math.clamp((double) value / m.goal(), 0, 1)), ry + ROW_H - 1, index == 0 ? COLOR_GOLD : COLOR_BAR);
				}
				screen.fit(g, text.getString(), lx + 4, ry + 4, right - lx - 8, index == 0 ? COLOR_GOLD : COLOR_WHITE, true);
				continue;
			}
			CompanyS2C.MatchGood good = m.goods().get(index - 2);
			boolean over = mouseX >= lx && mouseX < right && mouseY >= ry && mouseY < ry + ROW_H;
			if (over) g.fill(lx, ry, right, ry + ROW_H, COLOR_HOVER);
			g.item(good.stack(), lx + 2, ry + 1);
			String price = good.price() > 0 ? CoinItem.formatCopper(good.price()) : Component.translatable(K + "match.full").getString();
			int w = font.width(price);
			g.text(font, price, right - 3 - w, ry + 5, good.price() > 0 ? COLOR_WHITE : COLOR_ORANGE);
			screen.fit(g, good.stack().getHoverName().getString(), lx + 21, ry + 5, right - 9 - w - lx - 21, COLOR_WHITE, true);
			if (over) g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, List.of(good.stack().getHoverName(),
					Component.translatable(K + "match.good.tooltip").withStyle(ChatFormatting.GRAY))), Optional.empty(), mouseX, mouseY);
		}
		screen.fit(g, Component.translatable(m.accepted() ? K + "match.left" : K + "match.answer", m.daysLeft()).getString(), px, y + 34, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable(K + "funds", CoinItem.formatCopper(view.funds())).getString(), px, y + 44, PANEL_W, COLOR_TEXT, false);
		StaffTab.wrapped(g, font, Component.translatable(K + "match.rules"), px, y + 55, PANEL_W, m.accepted() ? 64 : 50, COLOR_DARK);
	}

	private void extractFounding(GuiGraphicsExtractor g, Font font, int lx, int ly, int listW, int rows, int px, int y) {
		CompanyS2C.Terms t = data.terms();
		int needs = ly + rows * ROW_H - 38;
		StaffTab.wrapped(g, font, Component.translatable(K + "about"), lx + 4, ly + 4, listW - 14, needs - ly - 6, COLOR_WHITE);
		need(g, t.rank(), Component.translatable(K + "need.rank"), lx, needs, listW);
		need(g, t.reputation(), Component.translatable(K + "need.reputation", levelName(t.minLevel())), lx, needs + 12, listW);
		need(g, t.place(), Component.translatable(K + "need.place"), lx, needs + 24, listW);
		screen.fit(g, Component.translatable(K + "name").getString(), px, y + 38, PANEL_W, COLOR_TEXT, false);
		StaffTab.wrapped(g, font, Component.translatable(K + "name.hint"), px, y + 68, PANEL_W, 36, COLOR_DARK);
	}

	private void need(GuiGraphicsExtractor g, boolean met, Component text, int lx, int y, int listW) {
		screen.fit(g, (met ? "○ " : "× ") + text.getString(), lx + 4, y, listW - 14, met ? COLOR_GREEN : COLOR_ORANGE, true);
	}

	private void extractPanel(GuiGraphicsExtractor g, Font font, CompanyS2C.View view, int px, int y) {
		if (mode == Mode.RENAME) {
			screen.fit(g, Component.translatable(K + "name").getString(), px, y + 38, PANEL_W, COLOR_TEXT, false);
			return;
		}
		if (mode != Mode.PAGE) {
			StaffTab.wrapped(g, font, mode == Mode.CLOSE ? Component.translatable(K + "close.ask")
					: mode == Mode.STATUE ? Component.translatable(K + "statue.ask", CoinItem.formatCopper(data.terms().statueCost()))
					: Component.translatable(K + "dissolve.ask", CoinItem.formatCopper(view.funds())), px, y + 38, PANEL_W, 66, mode == Mode.STATUE ? COLOR_TEXT : COLOR_WARNING);
			return;
		}
		int nx = px;
		if (!view.crest().isEmpty()) {
			g.item(view.crest(), px - 2, y + 33);
			nx += 15;
		}
		screen.fit(g, view.name(), nx, y + 34, px + PANEL_W - nx, COLOR_TEXT, false, 0.85f); // cut rather than unreadably small: the list has it whole
		screen.fit(g, Component.translatable(K + "funds", CoinItem.formatCopper(view.funds())).getString(), nx, y + 43, px + PANEL_W - nx, COLOR_TEXT, false);
		screen.fit(g, Component.translatable(K + "upkeep", CoinItem.formatCopper(view.upkeep())).getString(), px, y + 53, PANEL_W, COLOR_DARK, false);
		if (here().filter(CompanyS2C.BranchView::headquarters).isPresent()) {
			screen.fit(g, Component.translatable(K + "here.headquarters").getString(), px, y + 95, PANEL_W, COLOR_DARK, false);
		}
	}

	private static Component levelName(int level) {
		return Component.translatable("screen.ak_trade_expansion.reputation.level." + level);
	}

	private static String number(long value) {
		return String.format(Locale.ROOT, "%,d", value);
	}

	static String percent(int permille) {
		return String.format(Locale.ROOT, "%.1f%%", permille / 10.0);
	}

	static Component tier(int tier) {
		return Component.translatable("company.ak_trade_expansion.tier." + tier);
	}

	private void extractShare(GuiGraphicsExtractor g, Font font, int index, int lx, int ry, int listW, int mouseX, int mouseY) {
		CompanyS2C.Share s = data.shares().get(index);
		int right = lx + listW - SCROLLBAR_W;
		boolean over = mouseX >= lx && mouseX < right && mouseY >= ry && mouseY < ry + ROW_H;
		if (s.own()) g.fill(lx, ry, right, ry + ROW_H, COLOR_OWN);
		if (over) g.fill(lx, ry, right, ry + ROW_H, COLOR_HOVER);
		g.fill(lx, ry + ROW_H - 3, lx + (right - lx) * s.permille() / 1000, ry + ROW_H - 1, s.player() ? COLOR_GOLD : COLOR_BAR);
		String rank = String.valueOf(index + 1);
		g.text(font, rank, lx + 9 - font.width(rank) / 2, ry + 4, COLOR_WHITE);
		if (!s.crest().isEmpty()) g.item(s.crest(), lx + 17, ry);
		String share = percent(s.permille());
		int sw = font.width(share);
		g.text(font, share, right - 3 - sw, ry + 4, s.own() ? COLOR_GOLD : COLOR_WHITE);
		screen.fit(g, s.name().getString(), lx + 36, ry + 4, right - 9 - sw - lx - 36, s.own() ? COLOR_GOLD : COLOR_WHITE, true);
		if (!over) return;
		List<Component> tip = new ArrayList<>();
		tip.add(s.name());
		tip.add(Component.translatable(K + "tooltip.points", number(s.points())).withStyle(ChatFormatting.GRAY));
		if (s.own()) here().ifPresent(b -> branchLines(tip, b));
		g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tip), Optional.empty(), mouseX, mouseY);
	}

	/** What today's trade added, and what the next tier takes. */
	static void branchLines(List<Component> tip, CompanyS2C.BranchView b) {
		tip.add(Component.translatable(K + "tooltip.today", number(b.today()), number(b.cap())).withStyle(ChatFormatting.GRAY));
		if (b.missing() > 0) {
			tip.add(Component.translatable(K + "tooltip.next", tier(b.tier() + 1), number(b.missing())).withStyle(ChatFormatting.YELLOW));
		}
		b.policy().ifPresent(p -> tip.add(Component.translatable(K + "policy.row", GoodsGroups.name(p)).withStyle(ChatFormatting.AQUA))); // AF-8
		if (b.closed()) tip.add(Component.translatable(K + "tooltip.closed").withStyle(ChatFormatting.RED));
	}

	static ItemStack icon(CompanyS2C.BranchView b) {
		return new ItemStack(b.headquarters() ? Items.BELL : Items.BARREL);
	}

	static Component state(CompanyS2C.BranchView b) {
		return b.closed() ? Component.translatable(K + "closed") : tier(b.tier());
	}

	private void extractBranch(GuiGraphicsExtractor g, Font font, CompanyS2C.BranchView b, int lx, int ry, int listW, int mouseX, int mouseY) {
		int right = lx + listW - SCROLLBAR_W;
		boolean over = mouseX >= lx && mouseX < right && mouseY >= ry && mouseY < ry + ROW_H;
		if (b.market() == screen.marketId()) g.fill(lx, ry, right, ry + ROW_H, COLOR_OWN);
		if (over) g.fill(lx, ry, right, ry + ROW_H, COLOR_HOVER);
		g.item(icon(b), lx + 2, ry + 1);
		String text = state(b).getString() + " " + percent(b.permille());
		int tw = font.width(text);
		g.text(font, text, right - 3 - tw, ry + 5, b.closed() ? COLOR_RED : COLOR_GOLD);
		screen.fit(g, b.name().getString(), lx + 21, ry + 5, right - 9 - tw - lx - 21, COLOR_WHITE, true);
		if (!over) return;
		g.setTooltipForNextFrame(font, MarketScreen.wrapTooltip(font, screen.width, tooltip(b)), Optional.empty(), mouseX, mouseY);
	}

	static List<Component> tooltip(CompanyS2C.BranchView b) {
		List<Component> tip = new ArrayList<>();
		tip.add(b.name());
		tip.add(Component.translatable(b.headquarters() ? K + "headquarters" : K + "branch").withStyle(ChatFormatting.GOLD));
		tip.add(Component.translatable(K + "tooltip.points", number(b.points())).withStyle(ChatFormatting.GRAY));
		branchLines(tip, b);
		return tip;
	}

	// ---- the bulletin board's line ----

	/** The board's rows of this page: the challenge or match, then the shares at this market. */
	int boardRows() {
		return matchRows() + (boardLine() ? 1 : 0);
	}

	/** @return the row is the one of the challenge or match */
	boolean boardMatch(int row) {
		return row < matchRows();
	}

	List<Component> boardTooltip(int row) {
		return boardMatch(row) ? matchTooltip() : boardTooltip();
	}

	void extractBoardRow(GuiGraphicsExtractor g, int row, int bx, int rowY, int listW, boolean over, int background) {
		if (boardMatch(row)) {
			extractMatchRow(g, bx, rowY, listW + SCROLLBAR_W, over);
			return;
		}
		g.fill(bx, rowY, bx + listW, rowY + ROW_H, over ? 0xFF6A6A7A : background);
		g.item(boardIcon(), bx + 2, rowY + 1);
		screen.fit(g, boardText().getString(), bx + 20, rowY + 5, listW - 30, COLOR_GOLD, true);
	}

	/** The board has a line on the shares at this market: a player's company is known here. */
	private boolean boardLine() {
		return data != null && data.shares().stream().anyMatch(CompanyS2C.Share::player);
	}

	/** The leader at this market, and the place of the player's own company. */
	private Component boardText() {
		List<CompanyS2C.Share> shares = data.shares();
		CompanyS2C.Share first = shares.getFirst();
		for (int i = 1; i < shares.size(); i++) {
			if (shares.get(i).own()) {
				return Component.translatable(K + "board.own", first.name(), percent(first.permille()), i + 1, percent(shares.get(i).permille()));
			}
		}
		return Component.translatable(first.own() ? K + "board.leading" : K + "board", first.name(), percent(first.permille()));
	}

	private ItemStack boardIcon() {
		return data.shares().stream().filter(s -> s.player() && !s.crest().isEmpty()).findFirst().map(CompanyS2C.Share::crest).orElse(new ItemStack(Items.BELL));
	}

	private List<Component> boardTooltip() {
		List<Component> tip = new ArrayList<>();
		tip.add(Component.translatable(K + "title.shares").withStyle(ChatFormatting.GOLD));
		for (int i = 0; i < data.shares().size(); i++) {
			CompanyS2C.Share s = data.shares().get(i);
			tip.add(Component.translatable(K + "board.line", i + 1, s.name(), percent(s.permille())).withStyle(s.own() ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
		}
		tip.add(Component.translatable(K + "board.open").withStyle(ChatFormatting.DARK_GRAY));
		return tip;
	}
}
