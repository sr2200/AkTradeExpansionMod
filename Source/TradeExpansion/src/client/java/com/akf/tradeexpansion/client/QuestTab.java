package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.adventure.AdventureNames;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.network.AntiqueAppraisalS2C;
import com.akf.tradeexpansion.network.AntiqueSellC2S;
import com.akf.tradeexpansion.network.CargoDeliverC2S;
import com.akf.tradeexpansion.network.MapAppraisalS2C;
import com.akf.tradeexpansion.network.MapBuyC2S;
import com.akf.tradeexpansion.network.MapSellC2S;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.MapOfferView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.RequestView;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.TransportView;
import com.akf.tradeexpansion.network.QuestAcceptC2S;
import com.akf.tradeexpansion.network.QuestDeliverC2S;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.quest.Cargo;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.quest.RequestProviders;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static com.akf.tradeexpansion.client.MarketScreen.*;
import static com.akf.tradeexpansion.client.MarketTooltips.*;

/**
 * The request tab of the trade screen (design J): the requests of the market with the selected one in the right
 * panel, accepting (M), delivering, and the cargo crates of transport requests (J-2). Split out of
 * {@link MarketScreen} (as {@link StaffTab}). The list scrolls with the screen's {@code scroll}.
 */
final class QuestTab {
	private final MarketScreen screen;
	/** The selected request id. */
	private int selectedRequest = -1;
	private Button deliverButton;
	private Button acceptButton;
	/** AB-2 (v1.42): report an exploration with its extra items (in the accept button's place, which a done request no longer needs). */
	private Button bonusButton;
	/** J-2 (v0.35): delivers the cargo crates for this market. */
	private Button cargoButton;
	/** AB-14 (v1.44): the selected map of the map shop (null: none; a request may be selected instead). */
	private Identifier selectedMap;
	/** AB-14: buys the selected map (in the deliver button's place). */
	private Button buyMapButton;
	/** AB-20 (v1.62): the surveyed maps row is selected. */
	private boolean selectedSurvey;
	/** AB-20: the last appraisal of the player's maps (null: none asked yet / waiting). */
	private MapAppraisalS2C appraisal;
	/** AB-20: sells the surveyed maps (in the deliver button's place). */
	private Button sellMapsButton;
	/** AB-21 (v1.65): the appraiser's row is selected. */
	private boolean selectedAntiques;
	/** AB-21: the last appraisal of the player's antiques (null: none asked yet / waiting). */
	private AntiqueAppraisalS2C antiqueAppraisal;
	/** AB-21: sells the antiques (in the deliver button's place). */
	private Button sellAntiquesButton;
	/** AB-25 (v1.75): the row of the things lost in a resource world is selected. */
	private boolean selectedRecovery;
	/** AB-25: receives them, or has them fetched (in the deliver button's place). */
	private Button recoverButton;

	QuestTab(MarketScreen screen) {
		this.screen = screen;
	}

	/** Adds the tab's buttons (the screen's {@code init}). */
	void init(Function<Button, Button> add, int x, int y, int panelX) {
		deliverButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.quest.deliver"), b -> deliver())
				.bounds(x + panelX, y + 122, PANEL_W, 16).build());
		// M (v0.29): accepting a request gives more reputation when delivered, and costs some if it expires.
		acceptButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.quest.accept"), b -> accept())
				.bounds(x + panelX, y + 102, PANEL_W, 14).build());
		cargoButton = add.apply(Button.builder(Component.empty(), b -> deliverCargo())
				.bounds(x + panelX, y + 139, PANEL_W, 14).build());
		bonusButton = add.apply(Button.builder(Component.empty(), b -> deliver(true))
				.bounds(x + panelX, y + 102, PANEL_W, 14).build());
		buyMapButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.quest.map.buy"), b -> buyMap())
				.bounds(x + panelX, y + 122, PANEL_W, 16).build());
		sellMapsButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.quest.survey.sell"), b -> sellMaps())
				.bounds(x + panelX, y + 122, PANEL_W, 16).build());
		sellAntiquesButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.quest.antiques.sell"), b -> sellAntiques())
				.bounds(x + panelX, y + 122, PANEL_W, 16)
				.tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.ak_trade_expansion.quest.antiques.hint"))).build());
		recoverButton = add.apply(Button.builder(Component.empty(), b -> recover())
				.bounds(x + panelX, y + 122, PANEL_W, 16).build());
	}

	/** Another tab was chosen: no request selected. */
	void reset() {
		selectedRequest = -1;
		selectedMap = null;
		selectedSurvey = false;
		selectedAntiques = false;
		selectedRecovery = false;
	}

	/** Shows and enables the buttons; {@code visible}: the tab is open. */
	void updateButtons(boolean visible) {
	RequestView r = selectedRequestView();
	Player player = screen.player();
	boolean transport = r != null && r.transport().isPresent();
	boolean adventure = r != null && r.request().isAdventure(); // AB-2 (v1.35): report instead of deliver
	boolean escort = r != null && r.request().isEscort(); // AB-17 (v1.58): it ends by itself when the trader arrives
	deliverButton.setVisible(visible && !transport && !escort);
	deliverButton.setMessage(Component.translatable(adventure ? "screen.ak_trade_expansion.quest.adventure.report" : "screen.ak_trade_expansion.quest.deliver"));
	boolean relief = r != null && r.request().isRelief(); // AB-7 (v1.36): any number up to what is still wanted
	deliverButton.active = !screen.pending && r != null && player != null && !r.locked()
			&& (adventure ? doneByMe(r, player) : InventoryUtil.count(player, requestMatch(r), screen.sellSlot()) >= (relief ? 1 : r.request().quantity()));
	// J-2: on a transport request the button takes the cargo crate (unless another player already took it).
	Request.Adventure.Bonus bonus = r == null ? null : r.request().adventure().flatMap(Request.Adventure::bonus).orElse(null);
	boolean bonusReport = bonus != null && player != null && doneByMe(r, player); // v1.42
	acceptButton.setVisible(visible && r != null && !r.locked() && !relief && !bonusReport
			&& (transport ? !r.request().taken() || r.accepted() : escort ? !r.request().escortTaken() || r.accepted()
					: adventure || screen.snapshot() != null && screen.snapshot().reputation().enabled()));
	bonusButton.setVisible(visible && bonusReport);
	if (bonusReport) {
		bonusButton.active = !screen.pending && bonusHeld(r, player) >= bonus.quantity();
		bonusButton.setMessage(Component.translatable("screen.ak_trade_expansion.quest.adventure.bonus.report"));
		bonusButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(
				"screen.ak_trade_expansion.quest.adventure.bonus.report.tooltip", bonusName(bonus), bonus.quantity(), CoinItem.formatCopper(bonus.reward()))));
	}
	acceptButton.active = r != null && !r.accepted() && !screen.pending;
	// The panel of an exploration with an extra has no room for what to do next
	acceptButton.setTooltip(bonus == null ? null : net.minecraft.client.gui.components.Tooltip.create(Component.translatable(
			r.accepted() ? "screen.ak_trade_expansion.quest.adventure.go" : "screen.ak_trade_expansion.quest.adventure.hint.explore")));
	acceptButton.setMessage(Component.translatable(transport
			? (r.accepted() ? "screen.ak_trade_expansion.quest.cargo.took" : "screen.ak_trade_expansion.quest.cargo.take")
			: (r != null && r.accepted() ? "screen.ak_trade_expansion.quest.accepted" : "screen.ak_trade_expansion.quest.accept")));
	int crates = player == null ? 0 : Cargo.slotsFor(player, screen.marketId()).size();
	cargoButton.setVisible(visible && crates > 0);
	cargoButton.active = !screen.pending;
	cargoButton.setMessage(Component.translatable("screen.ak_trade_expansion.quest.cargo.deliver", crates));
	MapOfferView map = selectedMapView(); // AB-14 (v1.44)
	buyMapButton.setVisible(visible && map != null);
	buyMapButton.active = !screen.pending && map != null;
	if (map != null) deliverButton.setVisible(false);
	boolean survey = surveySelected(); // AB-20 (v1.62)
	sellMapsButton.setVisible(visible && survey);
	if (survey) sellMapsButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(surveyHint(screen.snapshot().survey().get())));
	sellMapsButton.active = !screen.pending && survey && appraisal != null && appraisal.maps() > 0;
	if (survey) deliverButton.setVisible(false);
	boolean antiques = antiquesSelected(); // AB-21 (v1.65)
	sellAntiquesButton.setVisible(visible && antiques);
	sellAntiquesButton.active = !screen.pending && antiques && antiqueAppraisal != null && antiqueAppraisal.items() > 0;
	if (antiques) deliverButton.setVisible(false);
	com.akf.tradeexpansion.network.MarketSnapshotS2C.RecoveryView recovery = recoverySelected(); // AB-25 (v1.75)
	recoverButton.setVisible(visible && recovery != null);
	recoverButton.active = !screen.pending && recovery != null && !recovery.searching();
	if (recovery != null) {
		deliverButton.setVisible(false);
		recoverButton.setMessage(Component.translatable(recovery.kept() ? "screen.ak_trade_expansion.quest.recovery.receive" : "screen.ak_trade_expansion.quest.recovery.fetch"));
		recoverButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(recovery.kept() ? "screen.ak_trade_expansion.quest.recovery.receive.hint" : "screen.ak_trade_expansion.quest.recovery.fetch.hint")));
	}
	}

	/** AB-20 (v1.62): rows of the list: the requests, the map shop, the surveyed maps row when the market buys maps and (AB-21, v1.65) the appraiser's row. */
	int rowCount() {
		if (screen.snapshot() == null) return 0;
		return recoveryRow() + (screen.snapshot().recovery().isPresent() ? 1 : 0);
	}

	/** AB-25 (v1.75): the index of the row of the player's lost things (the last one, when there are any). */
	private int recoveryRow() {
		return antiqueRow() + (screen.snapshot().antiques().isPresent() ? 1 : 0);
	}

	/** AB-25: the player's lost things while their row is selected, or null. */
	private com.akf.tradeexpansion.network.MarketSnapshotS2C.RecoveryView recoverySelected() {
		return selectedRecovery && screen.snapshot() != null ? screen.snapshot().recovery().orElse(null) : null;
	}

	/** AB-25: receives the kept things for the fee shown, or has the others fetched. */
	private void recover() {
		var view = recoverySelected();
		if (view == null || view.searching() || screen.pending) return;
		screen.pending = true;
		ClientPlayNetworking.send(new com.akf.tradeexpansion.network.RecoverC2S(screen.marketId(), view.kept(), view.fee(), screen.payingByCard()));
		screen.refreshButtons();
	}

	/** AB-21 (v1.65): the index of the appraiser's row (when the village has an appraiser). */
	private int antiqueRow() {
		return screen.snapshot().requests().size() + screen.snapshot().maps().size() + (screen.snapshot().survey().isPresent() ? 1 : 0);
	}

	/** AB-21: the appraiser's row is selected and the village still has one. */
	private boolean antiquesSelected() {
		return selectedAntiques && screen.snapshot() != null && screen.snapshot().antiques().isPresent();
	}

	/** AB-21: what the player's antiques are worth here. */
	void onAntiqueAppraisal(AntiqueAppraisalS2C payload) {
		if (payload.marketId() == screen.marketId()) antiqueAppraisal = payload;
	}

	/** AB-21: sells the antiques for the appraised total. */
	private void sellAntiques() {
		if (antiqueAppraisal == null || antiqueAppraisal.items() <= 0 || screen.pending) return;
		screen.pending = true;
		ClientPlayNetworking.send(new AntiqueSellC2S(screen.marketId(), true, antiqueAppraisal.price(), screen.payingByCard()));
		screen.refreshButtons();
	}

	/** AB-20: the surveyed maps row is selected and the market still buys maps. */
	private boolean surveySelected() {
		return selectedSurvey && screen.snapshot() != null && screen.snapshot().survey().isPresent();
	}

	/** AB-20: what the player's maps are worth here. */
	void onAppraisal(MapAppraisalS2C payload) {
		if (payload.marketId() == screen.marketId()) appraisal = payload;
	}

	/** AB-20: asks what the player's maps are worth (the row was selected). */
	private void appraise() {
		appraisal = null;
		ClientPlayNetworking.send(new MapSellC2S(screen.marketId(), false, 0, screen.payingByCard()));
	}

	/** AB-20: sells the maps for the appraised total. */
	private void sellMaps() {
		if (appraisal == null || appraisal.maps() <= 0 || screen.pending) return;
		screen.pending = true;
		ClientPlayNetworking.send(new MapSellC2S(screen.marketId(), true, appraisal.price(), screen.payingByCard()));
		screen.refreshButtons();
	}

	/** A click on row {@code index} of the list selects that request. */
	void clickRow(int index) {
		if (screen.snapshot() == null) return;
		int requests = screen.snapshot().requests().size();
		if (index < rowCount()) {
			selectedAntiques = false;
			selectedRecovery = false;
		}
		if (index < requests) {
			selectedRequest = screen.snapshot().requests().get(index).request().id();
			selectedMap = null;
			selectedSurvey = false;
		} else if (index - requests < screen.snapshot().maps().size()) { // AB-14 (v1.44): a map of the map shop
			selectedMap = screen.snapshot().maps().get(index - requests).structure();
			selectedRequest = -1;
			selectedSurvey = false;
		} else if (index - requests == screen.snapshot().maps().size() && screen.snapshot().survey().isPresent()) { // AB-20 (v1.62)
			selectedSurvey = true;
			selectedMap = null;
			selectedRequest = -1;
			appraise();
		} else if (index == antiqueRow() && screen.snapshot().antiques().isPresent()) { // AB-21 (v1.65)
			selectedAntiques = true;
			selectedSurvey = false;
			selectedMap = null;
			selectedRequest = -1;
			antiqueAppraisal = null;
			ClientPlayNetworking.send(new AntiqueSellC2S(screen.marketId(), false, 0, screen.payingByCard()));
		} else if (index == recoveryRow() && screen.snapshot().recovery().isPresent()) { // AB-25 (v1.75)
			selectedRecovery = true;
			selectedSurvey = false;
			selectedMap = null;
			selectedRequest = -1;
		}
	}

	/** Draws the list and the right panel. */
	void extract(GuiGraphicsExtractor g, int lx, int ly, int px, int y, int mouseX, int mouseY) {
		extractList(g, lx, ly, mouseX, mouseY);
		extractRequestPanel(g, px, y, mouseX, mouseY);
	}

	/** J: the outcome of a delivery or a cargo crate. */
	void onResult(QuestResultS2C result) {
		if (result.result() == TradeResult.SUCCESS) {
			String amount = CoinItem.formatCopper(result.amount());
			screen.status(switch (result.kind()) {
				case DELIVER -> Component.translatable("screen.ak_trade_expansion.quest.delivered", amount);
				case REPORT -> Component.translatable("screen.ak_trade_expansion.quest.adventure.reported", amount);
				case RELIEF -> Component.translatable("screen.ak_trade_expansion.quest.relief.delivered", result.count(), amount);
				case TAKE_CARGO -> Component.translatable("screen.ak_trade_expansion.quest.cargo.taken", amount);
				case DELIVER_CARGO -> Component.translatable("screen.ak_trade_expansion.quest.cargo.delivered", result.count(), amount);
				case BUY_MAP -> Component.translatable("screen.ak_trade_expansion.quest.map.bought", amount);
				case BID -> Component.translatable("screen.ak_trade_expansion.board.auction.bid_done", amount); // AE (v1.59)
				case SELL_MAP -> Component.translatable("screen.ak_trade_expansion.quest.survey.sold", result.count(), amount); // AB-20 (v1.62)
				case SELL_ANTIQUES -> Component.translatable("screen.ak_trade_expansion.quest.antiques.sold", result.count(), amount); // AB-21 (v1.65)
				case RECOVER -> result.count() == 0 ? Component.translatable("screen.ak_trade_expansion.quest.recovery.sent") // AB-25 (v1.75)
						: Component.translatable("screen.ak_trade_expansion.quest.recovery.received", result.count(), amount);
			}, true);
			if (result.kind() == QuestResultS2C.Kind.DELIVER || result.kind() == QuestResultS2C.Kind.REPORT) selectedRequest = -1;
			if (result.kind() == QuestResultS2C.Kind.BUY_MAP) selectedMap = null;
		} else {
			screen.status(Component.translatable(result.result().translationKey()), false);
		}
	}

	/** AB-14 (v1.44): the selected map, while the market still sells it. */
	private MapOfferView selectedMapView() {
		if (screen.snapshot() == null || selectedMap == null) return null;
		for (MapOfferView m : screen.snapshot().maps()) {
			if (m.structure().equals(selectedMap)) return m;
		}
		return null;
	}

	/** AB-14: buys the selected map for the price shown. */
	private void buyMap() {
		MapOfferView m = selectedMapView();
		if (m == null || screen.pending) return;
		screen.pending = true;
		ClientPlayNetworking.send(new MapBuyC2S(screen.marketId(), m.structure(), m.price(), screen.payingByCard()));
		screen.refreshButtons();
	}

	private RequestView selectedRequestView() {
		if (screen.snapshot() == null) return null;
		for (RequestView r : screen.snapshot().requests()) {
			if (r.request().id() == selectedRequest) return r;
		}
		return null;
	}

	private void accept() {
		RequestView r = selectedRequestView();
		if (r == null || r.accepted() || screen.pending) return;
		// J-2: taking a cargo crate is answered with a result; plain accepting is not.
		if (r.transport().isPresent()) screen.pending = true;
		ClientPlayNetworking.send(new QuestAcceptC2S(screen.marketId(), r.request().id(), screen.payingByCard()));
		screen.refreshButtons();
	}

	/** J-2: delivers every cargo crate for this market. */
	private void deliverCargo() {
		if (screen.pending) return;
		screen.pending = true;
		ClientPlayNetworking.send(new CargoDeliverC2S(screen.marketId(), screen.payingByCard()));
		screen.refreshButtons();
	}

	private void deliver() {
		deliver(false);
	}

	/** @param withBonus AB-2 (v1.42): report an exploration with its extra items */
	private void deliver(boolean withBonus) {
		RequestView r = selectedRequestView();
		if (r == null || screen.pending) return;
		screen.pending = true;
		ClientPlayNetworking.send(new QuestDeliverC2S(screen.marketId(), r.request().id(), screen.payingByCard(), withBonus));
		screen.refreshButtons();
	}

	/** AB-2 (v1.42): the extra items of an exploration the viewing player holds. */
	private int bonusHeld(RequestView r, Player player) {
		// v1.63: like the server, only those found at the request's ruin (the player stands at the market, in its dimension)
		return InventoryUtil.count(player, com.akf.tradeexpansion.adventure.AdventureRelics.bonusMatch(r.request(), player.level().dimension()), screen.sellSlot());
	}

	private static Component bonusName(Request.Adventure.Bonus bonus) {
		return com.akf.tradeexpansion.adventure.CollectorRequests.name(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(bonus.item()));
	}

	/** J: request list. */
	private void extractList(GuiGraphicsExtractor g, int rx, int ry, int mouseX, int mouseY) {
		if (screen.snapshot() == null || rowCount() == 0) {
			g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.quest.none"), rx + 4, ry + 4, COLOR_WHITE);
			return;
		}
		List<RequestView> requests = screen.snapshot().requests();
		extractMapRows(g, rx, ry, requests.size());
		extractSurveyRow(g, rx, ry, requests.size() + screen.snapshot().maps().size());
		extractAntiqueRow(g, rx, ry, antiqueRow());
		extractRecoveryRow(g, rx, ry, recoveryRow());
		for (int row = 0; row < screen.rows && screen.scroll + row < requests.size(); row++) {
			RequestView r = requests.get(screen.scroll + row);
			int y = ry + row * ROW_H;
			if (r.request().id() == selectedRequest) g.fill(rx, y, rx + screen.listW, y + ROW_H, 0xFF6F6F9F);
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(r.item()));
			g.item(stack, rx + 2, y + 1);
			String label = r.request().isAdventure() ? requestName(r, stack)
					: r.request().isRelief() ? Component.translatable("screen.ak_trade_expansion.quest.relief", requestName(r, stack) + " ×" + r.request().left()).getString()
					: requestName(r, stack) + " ×" + r.request().quantity();
			if (r.request().resident().isPresent()) { // Z-3 (v1.25): a named resident's own favour
				label = Component.translatable("screen.ak_trade_expansion.quest.resident", Component.translatable(
						ResidentMath.nameKey(r.request().resident().get().name())), label).getString();
			}
			if (r.request().isOrder()) label = Component.translatable("screen.ak_trade_expansion.quest.order", label).getString(); // AF-8
			if (r.transport().isPresent()) label += " → " + r.transport().get().destinationName().getString(); // J-2
			if (r.escort().isPresent()) label += " → " + r.escort().get().destinationName().getString(); // AB-17
			boolean othersCargo = (r.request().taken() || r.request().escortTaken()) && !r.accepted(); // J-2 / AB-17: another player has it
			String reward = othersCargo ? Component.translatable("screen.ak_trade_expansion.quest.cargo.carrying").getString()
					: CoinItem.formatCopper(r.request().reward());
			int rewardX = rx + screen.listW - 8 - screen.screenFont().width(reward);
			g.text(screen.screenFont(), reward, rewardX, y + 5, othersCargo ? COLOR_GRAY : COLOR_GOLD);
			// Stars and ✔ stay left of the reward, so that a large reward ("25,200c") does not run into them.
			String stars = "★".repeat(r.request().difficulty());
			int starsX = Math.min(rx + 132 + screen.wide, rewardX - 3 - screen.screenFont().width(stars));
			g.text(screen.screenFont(), stars, starsX, y + 5, r.locked() ? COLOR_GRAY : COLOR_GOLD);
			if (r.accepted()) g.text(screen.screenFont(), "✔", starsX - 8, y + 5, doneByMe(r, screen.player()) ? COLOR_GOLD : COLOR_GREEN);
			// V-6 (v1.06): a request for a good a market event makes short is orange, with the event under the mouse
			int labelColor = othersCargo ? COLOR_GRAY : r.request().event().isPresent() ? COLOR_ORANGE
					: r.request().isOrder() ? COLOR_ORDER : r.request().resident().isPresent() ? COLOR_RESIDENT : r.request().isAdventure() ? COLOR_ADVENTURE
					: r.request().isRelief() ? COLOR_RELIEF : COLOR_WHITE;
			screen.fit(g, label, rx + 20, y + 5, Math.min(100 + screen.wide, starsX - 8 - 4 - (rx + 20)), labelColor, true);
			if (mouseX >= rx + 2 && mouseX < rx + 18 && mouseY >= y && mouseY < y + ROW_H) {
				if (r.request().isCustom()) g.setTooltipForNextFrame(screen.screenFont(), r.request().custom().get().title(), mouseX, mouseY);
				else if (r.request().isAdventure()) g.setTooltipForNextFrame(screen.screenFont(), AdventureNames.title(r.request()), mouseX, mouseY);
				else g.setTooltipForNextFrame(screen.screenFont(), stack, mouseX, mouseY);
			} else if (r.request().event().isPresent() && mouseX >= rx + 18 && mouseX < rx + screen.listW - SCROLLBAR_W && mouseY >= y && mouseY < y + ROW_H) {
				g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(requestEventLine(r.request()))), Optional.empty(), mouseX, tooltipY(mouseY));
			}
		}
	}

	/** AB-14 (v1.44): the maps of the map shop, in the rows after the {@code requests} requests. */
	private void extractMapRows(GuiGraphicsExtractor g, int rx, int ry, int requests) {
		List<MapOfferView> maps = screen.snapshot().maps();
		ItemStack icon = new ItemStack(net.minecraft.world.item.Items.MAP);
		for (int i = 0; i < maps.size(); i++) {
			int row = requests + i - screen.scroll;
			if (row < 0 || row >= screen.rows) continue;
			MapOfferView m = maps.get(i);
			int y = ry + row * ROW_H;
			if (m.structure().equals(selectedMap)) g.fill(rx, y, rx + screen.listW, y + ROW_H, 0xFF6F6F9F);
			g.item(icon, rx + 2, y + 1);
			String price = CoinItem.formatCopper(m.price());
			int priceX = rx + screen.listW - 8 - screen.screenFont().width(price);
			g.text(screen.screenFont(), price, priceX, y + 5, COLOR_GOLD);
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.map", AdventureNames.structure(m.structure())).getString(),
					rx + 20, y + 5, priceX - 8 - (rx + 20), COLOR_MAP, true);
		}
	}

	/** AB-20 (v1.62): the surveyed maps row, at row {@code index} (after the map shop). */
	private void extractSurveyRow(GuiGraphicsExtractor g, int rx, int ry, int index) {
		if (screen.snapshot().survey().isEmpty()) return;
		int row = index - screen.scroll;
		if (row < 0 || row >= screen.rows) return;
		int y = ry + row * ROW_H;
		if (surveySelected()) g.fill(rx, y, rx + screen.listW, y + ROW_H, 0xFF6F6F9F);
		g.item(new ItemStack(net.minecraft.world.item.Items.FILLED_MAP), rx + 2, y + 1);
		int right = rx + screen.listW - 8;
		if (surveySelected() && appraisal != null && appraisal.price() > 0) {
			String price = CoinItem.formatCopper(appraisal.price());
			right -= screen.screenFont().width(price);
			g.text(screen.screenFont(), price, right, y + 5, COLOR_GOLD);
			right -= 8;
		}
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.survey").getString(), rx + 20, y + 5, right - (rx + 20), COLOR_MAP, true);
	}

	/** AB-20: what is bought, and (v1.69) how much more far land and the other dimensions pay. */
	private static Component surveyHint(com.akf.tradeexpansion.network.MarketSnapshotS2C.SurveyView view) {
		net.minecraft.network.chat.MutableComponent hint = Component.translatable("screen.ak_trade_expansion.quest.survey.hint");
		if (view.distancePerThousand() > 0 && view.distanceMax() > 1) {
			hint.append("\n").append(Component.translatable("screen.ak_trade_expansion.quest.survey.hint.distance",
					Math.round(view.distancePerThousand() * 100), multiplier(view.distanceMax())));
		}
		if (view.nether() != 1 || view.end() != 1) {
			hint.append("\n").append(Component.translatable("screen.ak_trade_expansion.quest.survey.hint.dimension", multiplier(view.nether()), multiplier(view.end())));
		}
		return hint;
	}

	/** AB-20: the prices, the appraisal of the player's maps and what is bought. */
	private void extractSurveyPanel(GuiGraphicsExtractor g, int px, int y) {
		com.akf.tradeexpansion.network.MarketSnapshotS2C.SurveyView view = screen.snapshot().survey().get();
		g.item(new ItemStack(net.minecraft.world.item.Items.FILLED_MAP), px, y + 36);
		twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.survey").getString(), px + 18, y + 36, PANEL_W - 18, COLOR_TEXT);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.survey.rate", CoinItem.formatCopper(Math.round(view.perChunk() * 100))).getString(),
				px, y + 56, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.survey.max", CoinItem.formatCopper(Math.round(view.maxPerMap()))).getString(),
				px, y + 65, PANEL_W, COLOR_PANEL_NOTE, false);
		if (appraisal == null || appraisal.maps() == 0) {
			Component line = Component.translatable(appraisal == null ? "screen.ak_trade_expansion.quest.survey.appraising" : "screen.ak_trade_expansion.quest.survey.none");
			g.textWithWordWrap(screen.screenFont(), line, px, y + 78, PANEL_W, COLOR_PANEL_NOTE, false);
			return;
		}
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.survey.maps", appraisal.maps()).getString(), px, y + 78, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.survey.chunks", appraisal.chunks()).getString(), px, y + 87, PANEL_W, COLOR_TEXT, false);
		String times = multiplier(appraisal.multiplier());
		boolean far = !times.equals("1"); // v1.69: the distance and the dimension
		if (far) screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.survey.far", times).getString(), px, y + 96, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.survey.price", CoinItem.formatCopper(appraisal.price())).getString(),
				px, y + (far ? 108 : 99), PANEL_W, COLOR_PANEL_GOLD, false);
	}

	/** AB-21 (v1.65): the appraiser's row, at row {@code index} (after the surveyed maps). */
	private void extractAntiqueRow(GuiGraphicsExtractor g, int rx, int ry, int index) {
		if (screen.snapshot().antiques().isEmpty()) return;
		int row = index - screen.scroll;
		if (row < 0 || row >= screen.rows) return;
		int y = ry + row * ROW_H;
		if (antiquesSelected()) g.fill(rx, y, rx + screen.listW, y + ROW_H, 0xFF6F6F9F);
		g.item(new ItemStack(com.akf.tradeexpansion.registry.ModItems.ANTIQUE_GOBLET), rx + 2, y + 1);
		int right = rx + screen.listW - 8;
		if (antiquesSelected() && antiqueAppraisal != null && antiqueAppraisal.price() > 0) {
			String price = CoinItem.formatCopper(antiqueAppraisal.price());
			right -= screen.screenFont().width(price);
			g.text(screen.screenFont(), price, right, y + 5, COLOR_GOLD);
			right -= 8;
		}
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.antiques").getString(), rx + 20, y + 5, right - (rx + 20), COLOR_MAP, true);
	}

	/** AB-21: what the appraiser pays, the appraisal of the player's antiques and how many are still bought today. */
	private void extractAntiquePanel(GuiGraphicsExtractor g, int px, int y) {
		com.akf.tradeexpansion.network.MarketSnapshotS2C.AntiqueView view = screen.snapshot().antiques().get();
		g.item(new ItemStack(com.akf.tradeexpansion.registry.ModItems.ANTIQUE_GOBLET), px, y + 36);
		twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.antiques").getString(), px + 18, y + 36, PANEL_W - 18, COLOR_TEXT);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.antiques.set", multiplier(view.set())).getString(), px, y + 56, PANEL_W, COLOR_TEXT, false);
		if (antiqueAppraisal == null) {
			g.textWithWordWrap(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.quest.antiques.appraising"), px, y + 78, PANEL_W, COLOR_PANEL_NOTE, false);
			return;
		}
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.antiques.left", antiqueAppraisal.left()).getString(), px, y + 65, PANEL_W, COLOR_PANEL_NOTE, false);
		if (antiqueAppraisal.items() == 0) {
			g.textWithWordWrap(screen.screenFont(), Component.translatable(antiqueAppraisal.left() == 0 ? "screen.ak_trade_expansion.quest.antiques.full"
					: "screen.ak_trade_expansion.quest.antiques.none"), px, y + 78, PANEL_W, COLOR_PANEL_NOTE, false);
			return;
		}
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.antiques.items", antiqueAppraisal.items()).getString(), px, y + 78, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.antiques.sets", antiqueAppraisal.sets()).getString(), px, y + 87, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.survey.price", CoinItem.formatCopper(antiqueAppraisal.price())).getString(),
				px, y + 99, PANEL_W, COLOR_PANEL_GOLD, false);
	}

	/** AB-25 (v1.75): the row of the player's lost things, at row {@code index}. */
	private void extractRecoveryRow(GuiGraphicsExtractor g, int rx, int ry, int index) {
		var view = screen.snapshot().recovery().orElse(null);
		int row = index - screen.scroll;
		if (view == null || row < 0 || row >= screen.rows) return;
		int y = ry + row * ROW_H;
		if (selectedRecovery) g.fill(rx, y, rx + screen.listW, y + ROW_H, 0xFF6F6F9F);
		g.item(new ItemStack(net.minecraft.world.item.Items.BUNDLE.asItem()), rx + 2, y + 1);
		String fee = CoinItem.formatCopper(view.fee());
		int right = rx + screen.listW - 8 - screen.screenFont().width(fee);
		g.text(screen.screenFont(), fee, right, y + 5, COLOR_GOLD);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.recovery", view.items()).getString(), rx + 20, y + 5, right - 8 - (rx + 20), COLOR_MAP, true);
	}

	/** AB-25: where the lost things are, the fee and the first few of them. */
	private void extractRecoveryPanel(GuiGraphicsExtractor g, int px, int y, com.akf.tradeexpansion.network.MarketSnapshotS2C.RecoveryView view) {
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.recovery", view.items()).getString(), px, y + 38, PANEL_W, COLOR_TEXT, false);
		for (int i = 0; i < view.preview().size() && i * 16 + 16 <= PANEL_W; i++) g.item(view.preview().get(i), px + i * 16, y + 49);
		Component state = Component.translatable(view.kept() ? "screen.ak_trade_expansion.quest.recovery.kept" : view.searching() ? "screen.ak_trade_expansion.quest.recovery.searching" : "screen.ak_trade_expansion.quest.recovery.lying");
		int line = y + 69;
		for (var part : screen.screenFont().split(state, PANEL_W)) {
			g.text(screen.screenFont(), part, px, line, COLOR_TEXT, false);
			line += 9;
		}
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.recovery.fee", CoinItem.formatCopper(view.fee())).getString(), px, y + 110, PANEL_W, COLOR_TEXT, false);
	}

	/** "1.5", "2": a multiplier without needless zeros. */
	private static String multiplier(double value) {
		return java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
	}

	/** AB-14 (v1.44): a map of the map shop. */
	private static final int COLOR_MAP = 0xFFB8E0FF;

	/** AB-2 (v1.35): a bounty or exploration request. */
	private static final int COLOR_ADVENTURE = 0xFFFFD27F;

	/** AB-2: whether the viewing player did the adventure (and may report it). AB-10: a relic request accepted, with the relics held. */
	private boolean doneByMe(RequestView r, Player player) {
		if (player == null || r.request().adventure().isEmpty()) return false;
		if (r.request().adventure().get().kind() == Request.Adventure.Kind.RELIC) {
			return r.accepted() && relicsHeld(r, player) >= r.request().quantity();
		}
		return r.request().adventure().get().done().contains(player.getUUID());
	}

	/** AB-10 (v1.38): relics of the request the viewing player holds. */
	private int relicsHeld(RequestView r, Player player) {
		return InventoryUtil.count(player, com.akf.tradeexpansion.adventure.AdventureRelics.match(r.request(), player.level().dimension()), screen.sellSlot());
	}

	/** AB-7 (v1.36): a relief request. */
	private static final int COLOR_RELIEF = 0xFF9FE09F;

	/** Z-3 (v1.25): a request a named resident asked as a favour. */
	private static final int COLOR_RESIDENT = 0xFFFF9FE0;

	/** AF-8 (v2.01): an order to the player's company. */
	private static final int COLOR_ORDER = 0xFFFFE680;

	/** V-6 (v1.06): "【鉱山の事故】で品不足": the market event a request was posted for. */
	private static Component requestEventLine(Request request) {
		return Component.translatable("screen.ak_trade_expansion.quest.event",
				request.event().map(MarketEvents::name).orElse(Component.empty())).withColor(COLOR_ORANGE);
	}

	/** The name of what a request asks for: the item, or the title of another mod's request kind (S-8). */
	private static String requestName(RequestView r, ItemStack stack) {
		if (r.request().isAdventure()) return AdventureNames.title(r.request()).getString(); // AB-2
		return r.request().isCustom() ? r.request().custom().get().title().getString() : stack.getHoverName().getString();
	}

	/** Which items count for the request: the plain item, or what another mod's request kind accepts (S-8). */
	private static InventoryUtil.Match requestMatch(RequestView r) {
		return r.request().isCustom() ? RequestProviders.match(r.request())
				: InventoryUtil.Match.plain(BuiltInRegistries.ITEM.getValue(r.item()));
	}

	private void extractRequestPanel(GuiGraphicsExtractor g, int px, int y, int mouseX, int mouseY) {
		MapOfferView map = selectedMapView();
		if (map != null) {
			extractMapPanel(g, px, y, map);
			return;
		}
		if (surveySelected()) { // AB-20 (v1.62)
			extractSurveyPanel(g, px, y);
			return;
		}
		if (antiquesSelected()) { // AB-21 (v1.65)
			extractAntiquePanel(g, px, y);
			return;
		}
		var recovery = recoverySelected(); // AB-25 (v1.75)
		if (recovery != null) {
			extractRecoveryPanel(g, px, y, recovery);
			return;
		}
		RequestView r = selectedRequestView();
		if (r == null) {
			g.textWithWordWrap(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.quest.select"), px, y + 38, PANEL_W, COLOR_TEXT, false);
			return;
		}
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(r.item()));
		g.item(stack, px, y + 36);
		if (r.request().isCustom()) { // S-8: what another mod's kind wants, next to its icon
			String title = r.request().custom().get().title().getString() + " ×" + r.request().quantity();
			if (r.request().resident().isPresent() || r.request().event().isPresent()) screen.fit(g, title, px + 18, y + 40, PANEL_W - 18, COLOR_TEXT, false);
			else customTitle(g, title, px, y);
		} else if (!r.request().isAdventure()) { // AB-2: the panel shows what to do instead
			g.text(screen.screenFont(), "×" + r.request().left(), px + 18, y + 40, COLOR_TEXT, false); // AB-7: what is still wanted
		}
		if (r.request().resident().isPresent()) { // Z-3 (v1.25)
			// Short on the panel; what a favour does is in the tooltip (the long line was shrunk unreadable at 854x480).
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.resident.panel",
					Component.translatable(ResidentMath.nameKey(r.request().resident().get().name()))).getString(), px, y + 50, PANEL_W, 0xFF9F3080, false);
			if (mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 49 && mouseY < y + 59) {
				g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(Component.translatable("screen.ak_trade_expansion.quest.resident.panel.tooltip"))),
						Optional.empty(), mouseX, tooltipY(mouseY));
			}
		}
		if (r.request().isOrder()) { // AF-8 (v2.01)
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.order.panel").getString(), px, y + 50, PANEL_W, 0xFF806000, false);
			if (mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 49 && mouseY < y + 59) {
				g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(Component.translatable("screen.ak_trade_expansion.quest.order.panel.tooltip"))),
						Optional.empty(), mouseX, tooltipY(mouseY));
			}
		}
		if (r.request().event().isPresent()) { // V-6 (v1.06)
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.event", MarketEvents.name(r.request().event().get())).getString(),
					px, y + 50, PANEL_W, 0xFFA05000, false);
		}
		if (r.transport().isPresent()) {
			extractTransportPanel(g, px, y, r, r.transport().get());
			return;
		}
		if (r.request().isAdventure()) {
			extractAdventurePanel(g, px, y, r, r.request().adventure().get(), mouseX, mouseY);
			return;
		}
		if (r.request().isRelief()) {
			extractReliefPanel(g, px, y, r, r.request().relief().get());
			return;
		}
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.quest.reward", CoinItem.formatCopper(r.request().reward())), px, y + 60, COLOR_TEXT, false);
		long minutes = 0;
		if (Minecraft.getInstance() != null && Minecraft.getInstance().level != null) {
			long left = r.request().deadline() - MarketClock.now(Minecraft.getInstance().level);
			minutes = Math.max(0, (long) Math.ceil(left / (double) PriceModel.TICKS_PER_DAY * 20));
		}
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.time_left", minutes).getString(), px, y + 72, PANEL_W, COLOR_TEXT, false);
		Player player = screen.player();
		int held = player == null ? 0 : InventoryUtil.count(player, requestMatch(r), screen.sellSlot());
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.quest.held", held), px, y + 84, held >= r.request().quantity() ? 0xFF207020 : 0xFFA02020, false);
		if (r.locked() && screen.snapshot() != null) {
			// M: 3-star requests need reputation.hardQuestLevel.
			int needed = screen.snapshot().reputation().hardQuestLevel();
			twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.locked", reputationName(needed)).getString(), px, y + 103, PANEL_W, COLOR_WARNING);
		}
	}

	/** AB-14 (v1.44): the structure the map shows, where it is (direction and distance from the market), the price and what the map is. */
	private void extractMapPanel(GuiGraphicsExtractor g, int px, int y, MapOfferView m) {
		g.item(new ItemStack(net.minecraft.world.item.Items.FILLED_MAP), px, y + 36);
		twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.map", AdventureNames.structure(m.structure())).getString(),
				px + 18, y + 36, PANEL_W - 18, COLOR_TEXT);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.cargo.where", direction(m.dx(), m.dz()), m.distance()).getString(),
				px, y + 56, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.map.price", CoinItem.formatCopper(m.price())).getString(),
				px, y + 66, PANEL_W, COLOR_TEXT, false);
		g.textWithWordWrap(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.quest.map.hint"), px, y + 78, PANEL_W, COLOR_PANEL_NOTE, false);
	}

	/**
	 * S-8: the title of another mod's (or a collector's) request: beside the icon on one line, or on up to three lines
	 * (the third under the icon, over the whole panel): "収集家：／鍛冶型（海洋／風の装飾） ×1".
	 */
	private void customTitle(GuiGraphicsExtractor g, String title, int px, int y) {
		int room = PANEL_W - 18;
		if (screen.screenFont().width(title) <= room) {
			g.text(screen.screenFont(), title, px + 18, y + 40, COLOR_TEXT, false);
			return;
		}
		String rest = title;
		for (int line = 0; line < 2 && !rest.isEmpty(); line++) {
			String part = firstLine(rest, room);
			g.text(screen.screenFont(), part.stripTrailing(), px + 18, y + 33 + line * 9, COLOR_TEXT, false);
			rest = rest.substring(part.length()).stripLeading();
		}
		if (!rest.isEmpty()) screen.fit(g, rest, px, y + 51, PANEL_W, COLOR_TEXT, false, LAST_LINE_SCALE);
	}

	/** The last line may be a little smaller than elsewhere: "(Wayfinder Armor Trim) 0/1" lost its count at 0.6. */
	private static final float LAST_LINE_SCALE = 0.54f;

	/** As much of {@code text} as fits, up to a space, a closing bracket or a colon when one is near the end. */
	private String firstLine(String text, int maxWidth) {
		String first = screen.screenFont().plainSubstrByWidth(text, maxWidth);
		if (first.length() == text.length()) return first;
		int cut = Math.max(Math.max(first.lastIndexOf('」'), first.lastIndexOf(' ')), first.lastIndexOf('：'));
		return cut > first.length() / 2 ? first.substring(0, cut + 1) : first;
	}

	/** Wraps text onto up to two lines (the second is shrunk if still too long), instead of shrinking it all onto one. */
	private void twoLineText(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color) {
		if (screen.screenFont().width(text) <= maxWidth) {
			g.text(screen.screenFont(), text, x, y, color, false);
			return;
		}
		String first = firstLine(text, maxWidth);
		g.text(screen.screenFont(), first.stripTrailing(), x, y, color, false);
		screen.fit(g, text.substring(first.length()).stripLeading(), x, y + 9, maxWidth, color, false, LAST_LINE_SCALE);
	}

	/**
	 * AB-2 (v1.35): what to do, where (direction and distance from the market), reward, time left, and how far the
	 * viewing player got (raiders defeated, done).
	 */
	private void extractAdventurePanel(GuiGraphicsExtractor g, int px, int y, RequestView r, Request.Adventure a, int mouseX, int mouseY) {
		// The line below says which resource world: the long name was cut here (854x480 in English).
		String title = (a.kind() == Request.Adventure.Kind.EXPEDITION && a.dimension().isPresent()
				? AdventureNames.structure(r.request().goods())
				: AdventureNames.title(r.request())).getString();
		if (r.escort().isPresent()) title += " → " + r.escort().get().destinationName().getString(); // AB-17
		twoLineText(g, title, px + 18, y + 36, PANEL_W - 18, COLOR_TEXT);
		Player player = screen.player();
		Request.Adventure.Bonus bonus = a.bonus().orElse(null);
		if (bonus != null && doneByMe(r, player)) { // where it was does not matter any more; the extra takes the lines below
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.adventure.done").getString(), px, y + 56, PANEL_W, 0xFF207020, false);
		} else if (a.dimension().isPresent()) { // AB-22 (v1.71): somewhere in a resource world
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.adventure.expedition.where", AdventureNames.dimension(a.dimension().get()))
					.getString(), px, y + 56, PANEL_W, COLOR_TEXT, false);
		} else if (screen.snapshot() != null) {
			int dx = a.target().getX() - screen.snapshot().center().getX();
			int dz = a.target().getZ() - screen.snapshot().center().getZ();
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.cargo.where", direction(dx, dz),
					(int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz))).getString(), px, y + 56, PANEL_W, COLOR_TEXT, false);
		}
		String reward = CoinItem.formatCopper(r.request().reward());
		screen.fit(g, (bonus == null ? Component.translatable("screen.ak_trade_expansion.quest.reward", reward)
				: Component.translatable("screen.ak_trade_expansion.quest.adventure.bonus.reward", reward, CoinItem.formatCopper(bonus.reward()))).getString(),
				px, y + 65, PANEL_W, COLOR_TEXT, false);
		long minutes = 0;
		if (Minecraft.getInstance() != null && Minecraft.getInstance().level != null) {
			long left = r.request().deadline() - MarketClock.now(Minecraft.getInstance().level);
			minutes = Math.max(0, (long) Math.ceil(left / (double) PriceModel.TICKS_PER_DAY * 20));
		}
		// Adventures last days, so the minutes have three digits: shrink to the panel rather than run past it.
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.time_left", minutes).getString(), px, y + 74, PANEL_W, COLOR_TEXT, false);
		if (bonus != null) { // v1.42 (two lines since v1.96: one line cut long names): what to bring and how many are in hand
			twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.adventure.bonus", bonusName(bonus),
					player == null ? 0 : bonusHeld(r, player), bonus.quantity()).getString(), px, y + 83, PANEL_W, 0xFF8A5A00);
			if (mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 83 && mouseY < y + 101) {
				g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(Component.translatable("screen.ak_trade_expansion.quest.adventure.bonus.report.tooltip",
						bonusName(bonus), bonus.quantity(), CoinItem.formatCopper(bonus.reward())))), Optional.empty(), mouseX, tooltipY(mouseY));
			}
		} else if (a.kind() == Request.Adventure.Kind.ESCORT) { // AB-17 (v1.58)
			String key = r.accepted() ? "screen.ak_trade_expansion.quest.adventure.escort.go"
					: r.request().escortTaken() ? "screen.ak_trade_expansion.quest.adventure.escort.taken" : "screen.ak_trade_expansion.quest.adventure.hint.escort";
			twoLineText(g, Component.translatable(key).getString(), px, y + 84, PANEL_W, r.accepted() ? 0xFFA02020 : COLOR_PANEL_NOTE);
		} else if (doneByMe(r, player)) {
			twoLineText(g, Component.translatable(a.kind() == Request.Adventure.Kind.RELIC ? "screen.ak_trade_expansion.quest.adventure.relic_done"
					: "screen.ak_trade_expansion.quest.adventure.done").getString(), px, y + 84, PANEL_W, 0xFF207020);
		} else if (!r.accepted()) {
			twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.adventure.hint." + a.kind().getSerializedName(),
					r.request().quantity()).getString(), px, y + 84, PANEL_W, COLOR_PANEL_NOTE);
		} else if (a.kind() == Request.Adventure.Kind.RELIC && player != null) { // AB-10: how many relics are in hand
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.adventure.relics", relicsHeld(r, player), r.request().quantity())
					.getString(), px, y + 84, PANEL_W, 0xFFA02020, false);
		} else if (a.kind() == Request.Adventure.Kind.BOUNTY && player != null) {
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.adventure.kills", a.killsOf(player.getUUID()), r.request().quantity())
					.getString(), px, y + 84, PANEL_W, 0xFFA02020, false);
		} else {
			twoLineText(g, Component.translatable(a.kind() == Request.Adventure.Kind.EXPEDITION ? "screen.ak_trade_expansion.quest.adventure.expedition.go"
					: "screen.ak_trade_expansion.quest.adventure.go").getString(), px, y + 84, PANEL_W, 0xFFA02020);
		}
		// AB-22 (v2.25): how to get there without the resource world's costly gate
		if (a.dimension().isPresent() && bonus == null && !doneByMe(r, player) && mouseX >= px && mouseX < px + PANEL_W && mouseY >= y + 84 && mouseY < y + 102) {
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(AdventureNames.howToEnter(a.dimension().get()))), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/**
	 * AB-7 (v1.36): the village calls for relief; units gathered from everybody and from the viewing player, the reward of
	 * one unit, time left and units held. The accept button is hidden, so the lines go down to it.
	 */
	private void extractReliefPanel(GuiGraphicsExtractor g, int px, int y, RequestView r, Request.Relief relief) {
		twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.relief.panel").getString(), px, y + 52, PANEL_W, 0xFF207020);
		Player player = screen.player();
		int quantity = r.request().quantity();
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.relief.gathered", quantity - r.request().left(), quantity).getString(),
				px, y + 72, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.relief.mine", player == null ? 0 : relief.of(player.getUUID())).getString(),
				px, y + 81, PANEL_W, COLOR_TEXT, false);
		long perUnit = (long) Math.ceil(r.request().reward() / (double) Math.max(1, quantity) - 1e-9);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.relief.reward", CoinItem.formatCopper(perUnit)).getString(),
				px, y + 90, PANEL_W, COLOR_TEXT, false);
		long minutes = 0;
		if (Minecraft.getInstance() != null && Minecraft.getInstance().level != null) {
			long left = r.request().deadline() - MarketClock.now(Minecraft.getInstance().level);
			minutes = Math.max(0, (long) Math.ceil(left / (double) PriceModel.TICKS_PER_DAY * 20));
		}
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.time_left", minutes).getString(), px, y + 99, PANEL_W, COLOR_TEXT, false);
		int held = player == null ? 0 : InventoryUtil.count(player, requestMatch(r), screen.sellSlot());
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.held", held).getString(), px, y + 108, PANEL_W,
				held > 0 ? 0xFF207020 : 0xFFA02020, false);
	}

	/** J-2 (v0.35): destination, direction / distance, reward, deposit and time left of a transport request. */
	private void extractTransportPanel(GuiGraphicsExtractor g, int px, int y, RequestView r, TransportView t) {
		screen.fit(g, "→ " + t.destinationName().getString(), px, y + 53, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.cargo.where", direction(t.dx(), t.dz()), t.distance()).getString(),
				px, y + 63, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.reward", CoinItem.formatCopper(r.request().reward())).getString(),
				px, y + 73, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.cargo.deposit", CoinItem.formatCopper(t.deposit())).getString(),
				px, y + 83, PANEL_W, COLOR_TEXT, false);
		long minutes = 0;
		if (Minecraft.getInstance() != null && Minecraft.getInstance().level != null) {
			long left = r.request().deadline() - MarketClock.now(Minecraft.getInstance().level);
			minutes = Math.max(0, (long) Math.ceil(left / (double) PriceModel.TICKS_PER_DAY * 20));
		}
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.time_left", minutes).getString(), px, y + 93, PANEL_W, COLOR_TEXT, false);
		if (r.locked() && screen.snapshot() != null) {
			int needed = screen.snapshot().reputation().hardQuestLevel();
			twoLineText(g, Component.translatable("screen.ak_trade_expansion.quest.locked", reputationName(needed)).getString(), px, y + 103, PANEL_W, COLOR_WARNING);
		} else if (r.request().taken() && !r.accepted()) {
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.quest.cargo.carrying").getString(), px, y + 104, PANEL_W, COLOR_PANEL_NOTE, false);
		}
	}
}
