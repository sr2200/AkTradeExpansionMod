package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.menu.ShopBuyMenu;
import com.akf.tradeexpansion.network.ShopBuyC2S;
import com.akf.tradeexpansion.network.ShopBuyS2C;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Another player's shop shelf (design AA-4): the goods for sale on the left (price and stock), and on the right the
 * selected goods with "buy 1", "buy a stack (or all there is)" and a quantity to type, the total and the payment (cash or
 * card, like the trade screen).
 */
public class ShopBuyScreen extends AbstractContainerScreen<ShopBuyMenu> {
	private static final String KEY = "screen.ak_trade_expansion.shop_buy.";
	private static final int WIDTH = 304;
	private static final int HEIGHT = 186;
	private static final int LIST_W = 170;
	private static final int ROW_Y = 18;
	private static final int ROW_H = 18;
	private static final int PANEL_X = LIST_W;
	private static final int PANEL_W = WIDTH - LIST_W;
	private static final int COLOR_BG = 0xFFC6C6C6;
	private static final int COLOR_DARK = 0xFF373737;
	private static final int COLOR_ROW = 0xFFB0B0B0;
	private static final int COLOR_ROW_SELECTED = 0xFFFFE680;
	private static final int COLOR_PANEL = 0xFF2B2B2B;
	private static final int COLOR_TEXT = 0xFFFFFFFF;
	private static final int COLOR_MUTED = 0xFFA0A0A0;
	private static final int COLOR_TITLE = 0xFFFFD700;
	private static final int COLOR_GOOD = 0xFF80E080;
	private static final int COLOR_WARN = 0xFFFF7060;
	private static final int COLOR_LABEL = 0xFF404040;
	private static final float MIN_TEXT_SCALE = 0.6f;

	/** A view that came before the screen opened. */
	private static ShopBuyS2C pending;

	private ShopBuyS2C data;
	/** The selected shelf slot, or -1. */
	private int selected = -1;
	private boolean payByCard;
	private Component status;
	private boolean statusOk;
	private EditBox qtyBox;
	private Button oneButton;
	private Button stackButton;
	private Button buyButton;
	private Button payButton;

	public ShopBuyScreen(ShopBuyMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, WIDTH, HEIGHT);
		if (pending != null && pending.pos().equals(menu.pos())) update(pending);
		pending = null;
	}

	/** A view of the shelf from the server ({@code ShopBuyS2C}). */
	public static void receive(ShopBuyS2C view) {
		if (Minecraft.getInstance().gui.screen() instanceof ShopBuyScreen screen && screen.menu.pos().equals(view.pos())) {
			screen.update(view);
		} else {
			pending = view;
		}
	}

	private void update(ShopBuyS2C view) {
		data = view;
		if (!view.message().getString().isEmpty()) {
			status = view.message();
			statusOk = view.ok();
		}
		if (offer() == null) selected = view.offers().isEmpty() ? -1 : view.offers().getFirst().slot();
		refresh();
	}

	@Override
	protected void init() {
		super.init();
		int x = leftPos + PANEL_X + 4;
		int w = PANEL_W - 8;
		oneButton = addRenderableWidget(FittedButton.create(Component.translatable(KEY + "one"), b -> buy(1), x, topPos + 44, w, 16));
		stackButton = addRenderableWidget(FittedButton.create(Component.empty(), b -> buy(stackQty()), x, topPos + 62, w, 16));
		qtyBox = addRenderableWidget(new EditBox(font, x, topPos + 81, 40, 14, Component.translatable(KEY + "qty")));
		qtyBox.setMaxLength(4);
		qtyBox.setValue("1");
		qtyBox.setResponder(text -> {
			String digits = text.replaceAll("[^0-9]", "");
			if (!digits.equals(text)) qtyBox.setValue(digits);
		});
		buyButton = addRenderableWidget(FittedButton.create(Component.translatable(KEY + "buy"), b -> buy(typedQty()), x + 62, topPos + 80, w - 62, 16));
		payButton = addRenderableWidget(FittedButton.create(Component.empty(), b -> {
			payByCard = !payByCard;
			refresh();
		}, x, topPos + 122, w, 16));
		refresh();
	}

	private ShopBuyS2C.Offer offer() {
		if (data == null) return null;
		for (ShopBuyS2C.Offer o : data.offers()) if (o.slot() == selected) return o;
		return null;
	}

	private boolean useCard() {
		return payByCard && data != null && data.card();
	}

	/** "Buy a stack": a stack of the goods, or all there is when fewer. */
	private int stackQty() {
		ShopBuyS2C.Offer o = offer();
		return o == null ? 0 : Math.min(o.stack().getCount(), o.stack().getMaxStackSize());
	}

	/** The typed quantity, or 0 when it is not a number. */
	private int typedQty() {
		try {
			return Integer.parseInt(qtyBox.getValue());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private Player player() {
		return Minecraft.getInstance().player;
	}

	/** What paying {@code total} takes the chosen way (with the card fee). */
	private long charge(long total) {
		return useCard() ? data.cardCharge(total) : total;
	}

	private long funds() {
		Player player = player();
		if (data == null || player == null) return 0;
		return useCard() ? data.bankBalance() : WalletService.balance(player);
	}

	private void refresh() {
		if (oneButton == null) return;
		ShopBuyS2C.Offer o = offer();
		boolean open = data != null && data.enabled() && o != null;
		int stock = o == null ? 0 : o.stack().getCount();
		oneButton.active = open;
		stackButton.active = open;
		stackButton.setMessage(Component.translatable(KEY + "stack", stackQty()));
		int typed = typedQty();
		buyButton.active = open && typed >= 1 && typed <= stock;
		qtyBox.active = open;
		qtyBox.setEditable(open);
		payButton.setVisible(data != null && data.card());
		payButton.setMessage(Component.translatable(useCard() ? "screen.ak_trade_expansion.pay.card" : "screen.ak_trade_expansion.pay.cash"));
	}

	private void buy(int qty) {
		ShopBuyS2C.Offer o = offer();
		if (o == null || qty < 1 || qty > o.stack().getCount()) return;
		status = null;
		ClientPlayNetworking.send(new ShopBuyC2S(menu.pos(), o.slot(), BuiltInRegistries.ITEM.getKey(o.stack().getItem()), qty, o.price(), useCard()));
		qtyBox.setFocused(false);
		setFocused(null);
	}

	/** The list row under the mouse (index into the offers), or -1. */
	private int rowAt(double mouseX, double mouseY) {
		if (data == null) return -1;
		int rx = (int) mouseX - leftPos;
		int ry = (int) mouseY - topPos - ROW_Y;
		if (rx < 4 || rx >= LIST_W - 4 || ry < 0) return -1;
		int row = ry / ROW_H;
		return row < data.offers().size() ? row : -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int row = rowAt(event.x(), event.y());
		if (row >= 0) {
			selected = data.offers().get(row).slot();
			qtyBox.setFocused(false);
			refresh();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (qtyBox != null && qtyBox.isFocused()) {
			if (event.isEscape()) {
				onClose();
				return true;
			}
			if (event.isConfirmation()) {
				buy(typedQty());
				return true;
			}
			// Typing a quantity must not close the screen ("E").
			return qtyBox.keyPressed(event) || qtyBox.canConsumeInput() && !CompanyTab.leavesBox(event) || super.keyPressed(event);
		}
		return super.keyPressed(event);
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		refresh(); // the typed quantity and the money in the inventory change what the buttons may do
	}

	// ---- rendering ----

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		super.extractBackground(g);
		int x = leftPos;
		int y = topPos;
		g.fill(x, y, x + LIST_W, y + imageHeight, COLOR_BG);
		g.outline(x, y, LIST_W, imageHeight, COLOR_DARK);
		g.fill(x + PANEL_X, y, x + imageWidth, y + imageHeight, COLOR_PANEL);
		g.outline(x + PANEL_X, y, PANEL_W, imageHeight, COLOR_DARK);
		if (data == null) return;
		List<ShopBuyS2C.Offer> offers = data.offers();
		for (int i = 0; i < offers.size(); i++) {
			int ry = y + ROW_Y + i * ROW_H;
			g.fill(x + 4, ry, x + LIST_W - 4, ry + ROW_H - 1, offers.get(i).slot() == selected ? COLOR_ROW_SELECTED : COLOR_ROW);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		super.extractRenderState(g);
		int row = rowAt(mouseX, mouseY);
		if (row >= 0) g.setTooltipForNextFrame(font, data.offers().get(row).stack(), mouseX, mouseY);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g) {
		fitText(g, title.getString(), 8, 6, LIST_W - 16, COLOR_LABEL);
		int x = PANEL_X + 4;
		int w = PANEL_W - 8;
		if (data == null) {
			fitText(g, Component.translatable("screen.ak_trade_expansion.shop.loading").getString(), x, 6, w, COLOR_MUTED);
			return;
		}
		List<ShopBuyS2C.Offer> offers = data.offers();
		if (offers.isEmpty()) {
			g.textWithWordWrap(font, Component.translatable(KEY + "empty"), 8, ROW_Y + 4, LIST_W - 16, COLOR_LABEL, false);
		}
		for (int i = 0; i < offers.size(); i++) {
			ShopBuyS2C.Offer o = offers.get(i);
			int ry = ROW_Y + i * ROW_H;
			g.item(o.stack(), 6, ry);
			fitText(g, o.stack().getHoverName().getString(), 25, ry + 5, 74, COLOR_LABEL);
			fitText(g, Component.translatable(KEY + "row", CoinItem.formatCopper(o.price()), o.stack().getCount()).getString(), 102, ry + 5,
					LIST_W - 4 - 102 - 2, COLOR_LABEL);
		}

		if (!data.enabled()) {
			g.textWithWordWrap(font, Component.translatable("screen.ak_trade_expansion.shop.disabled"), x, 6, w, COLOR_WARN, false);
		}
		ShopBuyS2C.Offer o = offer();
		if (o != null && data.enabled()) {
			fitText(g, o.stack().getHoverName().getString(), x, 6, w, COLOR_TEXT);
			fitText(g, Component.translatable(KEY + "price", CoinItem.formatCopper(o.price())).getString(), x, 18, w, COLOR_TITLE);
			fitText(g, Component.translatable(KEY + "stock", o.stack().getCount()).getString(), x, 30, w, COLOR_MUTED);
			fitText(g, Component.translatable(KEY + "qty_unit").getString(), x + 43, 84, 18, COLOR_TEXT);
			int typed = typedQty();
			if (typed >= 1 && typed <= o.stack().getCount()) {
				long charge = charge(typed * o.price());
				fitText(g, Component.translatable(useCard() ? KEY + "total.card" : KEY + "total", CoinItem.formatCopper(charge)).getString(),
						x, 99, w, charge <= funds() ? COLOR_TEXT : COLOR_WARN);
			} else {
				fitText(g, Component.translatable(KEY + "qty_range", o.stack().getCount()).getString(), x, 99, w, COLOR_WARN);
			}
			fitText(g, Component.translatable(useCard() ? KEY + "funds.card" : KEY + "funds", CoinItem.formatCopper(funds())).getString(),
					x, 110, w, COLOR_MUTED);
		}
		if (status != null) {
			g.textWithWordWrap(font, status, x, 144, w, statusOk ? COLOR_GOOD : COLOR_WARN, false);
		}
	}

	private void fitText(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color) {
		int width = font.width(text);
		if (width <= maxWidth) {
			g.text(font, text, x, y, color, false);
			return;
		}
		float scale = Math.max(MIN_TEXT_SCALE, maxWidth / (float) width);
		String shown = text;
		if (width * scale > maxWidth) {
			int room = (int) (maxWidth / scale) - font.width("…");
			shown = font.plainSubstrByWidth(text, Math.max(0, room)) + "…";
		}
		g.pose().pushMatrix();
		g.pose().translate(x, y + font.lineHeight * (1 - scale) / 2);
		g.pose().scale(scale, scale);
		g.text(font, shown, 0, 0, color, false);
		g.pose().popMatrix();
	}
}
