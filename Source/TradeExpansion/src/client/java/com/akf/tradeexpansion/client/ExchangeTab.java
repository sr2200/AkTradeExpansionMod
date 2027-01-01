package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.DevelopmentMath;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.ExchangeRequestC2S;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.MintRequestC2S;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.trade.InventoryUtil;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static com.akf.tradeexpansion.client.MarketScreen.*;

/**
 * The exchange tab of the trade screen: coins into other coins (design E-3) and the mint of a market that has one (N-4).
 * Split out of {@link MarketScreen} (as {@link StaffTab}).
 */
final class ExchangeTab {
	private final MarketScreen screen;
	/** N-4 mint panel (exchange tab): top of its title and the height of one metal (icon and text, then the buttons). */
	static final int MINT_Y = 36;
	static final int MINT_ROW_H = 38;
	private static final int MINT_MAX_BATCHES = 64;
	final List<Button> exchangeWidgets = new ArrayList<>();
	/** N-4 mint: per metal of the snapshot's MintView, "9 blocks" and "all" (exchange tab, right panel). */
	final List<Button[]> mintButtons = new ArrayList<>();

	ExchangeTab(MarketScreen screen) {
		this.screen = screen;
	}

	/** Adds the tab's buttons (the screen's {@code init}). */
	void init(Function<Button, Button> add, int x, int y, int panelX) {
		exchangeWidgets.clear();
		mintButtons.clear();
		// Exchange tab (E-3): per tier above copper, break one tier down or make it from the tier below.
		CoinType[] coins = CoinType.values();
		for (int t = 1; t < coins.length; t++) {
			int tier = t;
			int ry = y + LIST_Y + 2 + (t - 1) * 26;
			exchangeWidgets.add(add.apply(Button.builder(Component.literal("↓1"), b -> exchange(tier, false, 1)).bounds(x + LIST_X + 112, ry, 20, 14).build()));
			exchangeWidgets.add(add.apply(Button.builder(Component.literal("↓10"), b -> exchange(tier, false, 10)).bounds(x + LIST_X + 133, ry, 20, 14).build()));
			exchangeWidgets.add(add.apply(Button.builder(Component.literal("↑1"), b -> exchange(tier, true, 1)).bounds(x + LIST_X + 156, ry, 20, 14).build()));
			exchangeWidgets.add(add.apply(Button.builder(Component.literal("↑10"), b -> exchange(tier, true, 10)).bounds(x + LIST_X + 177, ry, 20, 14).build()));
		}

		// N-4 mint: two metals (copper and iron blocks), each with "9 blocks" and "all" in the right panel.
		for (int i = 0; i < 2; i++) {
			int metal = i;
			int by = y + MINT_Y + 14 + i * MINT_ROW_H + 19;
			Button one = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.mint.one"), b -> mint(metal, 1))
					.bounds(x + panelX, by, 30, 14).build());
			Button all = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.mint.all"), b -> mint(metal, -1))
					.bounds(x + panelX + 32, by, PANEL_W - 32, 14).build());
			mintButtons.add(new Button[] {one, all});
		}
	}

	void updateButtons(boolean shown) {
		for (Button b : exchangeWidgets) b.setVisible(shown);
		updateMintButtons();
	}

	/** N-4: mint {@code batches} times 9 blocks of {@code metal} (-1 = as many as held, at most 64 times). */
	void mint(int metal, int batches) {
		MarketSnapshotS2C.MintOption option = mintOption(metal);
		if (option == null) return;
		int n = batches < 0 ? DevelopmentMath.mintBatches(mintHeld(option), MINT_MAX_BATCHES) : batches;
		if (n <= 0) return;
		ClientPlayNetworking.send(new MintRequestC2S(screen.marketId(), metal, n));
	}

	private MarketSnapshotS2C.MintOption mintOption(int metal) {
		if (screen.snapshot == null || !screen.snapshot.mint().built() || metal >= screen.snapshot.mint().options().size()) return null;
		return screen.snapshot.mint().options().get(metal);
	}

	/** Blocks of the option's metal in the inventory (the server takes them from there, not from the sell slot). */
	private long mintHeld(MarketSnapshotS2C.MintOption option) {
		Player player = screen.player();
		return player == null ? 0 : InventoryUtil.countPlain(player, BuiltInRegistries.ITEM.getValue(option.block()));
	}

	/** Shows the mint buttons on the exchange tab of a market with a mint; enabled when a minting is possible. */
	void updateMintButtons() {
		for (int i = 0; i < mintButtons.size(); i++) {
			MarketSnapshotS2C.MintOption option = screen.tab == Tab.EXCHANGE && !screen.sellAllBox.sellAllOpen ? mintOption(i) : null;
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
	void exchange(int tier, boolean up, int count) {
		ClientPlayNetworking.send(new ExchangeRequestC2S(screen.marketId(), up ? tier - 1 : tier, up, count));
	}

	/** E-3: loose coins per tier and the exchange buttons. */
	void extract(GuiGraphicsExtractor g, int ex, int ey) {
		Font font = screen.screenFont();
		Player player = screen.player();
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
		g.text(font, Component.translatable("screen.ak_trade_expansion.exchange.help", Math.round(fee * 100)), ex + 4, ey + screen.rows * ROW_H - 10, COLOR_GRAY);
		extractMint(g, screen.left() + screen.panelX, screen.top());
	}

	/** N-4: the mint in the right panel of the exchange tab: per metal its block, how many are held and what 9 are worth. */
	private void extractMint(GuiGraphicsExtractor g, int px, int y) {
		Font font = screen.screenFont();
		updateMintButtons(); // the held blocks change while the screen is open
		if (screen.snapshot == null || !screen.snapshot.mint().built()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.mint.none"), px, y + MINT_Y, PANEL_W, COLOR_PANEL_NOTE, false);
			return;
		}
		g.text(font, Component.translatable("screen.ak_trade_expansion.mint.title"), px, y + MINT_Y, COLOR_TEXT, false);
		List<MarketSnapshotS2C.MintOption> options = screen.snapshot.mint().options();
		for (int i = 0; i < options.size() && i < mintButtons.size(); i++) {
			MarketSnapshotS2C.MintOption option = options.get(i);
			int ry = y + MINT_Y + 14 + i * MINT_ROW_H;
			g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(option.block())), px, ry);
			screen.fit(g, "×" + mintHeld(option), px + 18, ry, PANEL_W - 18, COLOR_TEXT, false);
			Component value = option.enabled()
					? Component.translatable("screen.ak_trade_expansion.mint.value", DevelopmentMath.MINT_BATCH, CoinItem.formatCopper(option.value()))
					: Component.translatable("screen.ak_trade_expansion.mint.disabled");
			screen.fit(g, value.getString(), px + 18, ry + 9, PANEL_W - 18, option.enabled() ? COLOR_PANEL_NOTE : COLOR_PANEL_WARN, false);
		}
	}
}
