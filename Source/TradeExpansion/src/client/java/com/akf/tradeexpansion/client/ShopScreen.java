package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.block.ShopShelfBlockEntity;
import com.akf.tradeexpansion.core.ShopMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.menu.ShopMenu;
import com.akf.tradeexpansion.network.ShopRequestC2S;
import com.akf.tradeexpansion.network.ShopS2C;
import com.akf.tradeexpansion.shop.ShopService;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/**
 * The shop shelf (design AA-3): nine goods slots on the left, and on the right the selected slot's market price, its
 * price, the three suggested prices with the sales they can expect, "follow the market", and the takings. The numbers
 * come from {@link ShopS2C} and {@link ShopMath}, like the server works them out.
 */
public class ShopScreen extends AbstractContainerScreen<ShopMenu> {
	private static final String KEY = "screen.ak_trade_expansion.shop.";
	private static final int WIDTH = 344;
	private static final int HEIGHT = 178;
	private static final int PANEL_X = 180;
	private static final int PANEL_W = 158;
	private static final int COLOR_BG = 0xFFC6C6C6;
	private static final int COLOR_DARK = 0xFF373737;
	private static final int COLOR_LIGHT = 0xFFFFFFFF;
	private static final int COLOR_SLOT = 0xFF8B8B8B;
	private static final int COLOR_PANEL = 0xFF2B2B2B;
	private static final int COLOR_TEXT = 0xFFFFFFFF;
	private static final int COLOR_MUTED = 0xFFA0A0A0;
	private static final int COLOR_TITLE = 0xFFFFD700;
	private static final int COLOR_GOOD = 0xFF80E080;
	private static final int COLOR_WARN = 0xFFFF7060;
	private static final int COLOR_SELECT = 0xFFFFD700;
	private static final int COLOR_LABEL = 0xFF404040;
	private static final float MIN_TEXT_SCALE = 0.6f;

	/** A view that came before the screen opened. */
	private static ShopS2C pending;

	private ShopS2C data;
	private int selected;
	private EditBox priceBox;
	private Button setButton;
	private final Button[] tierButtons = new Button[ShopMath.Tier.values().length];
	private Button followButton;
	private Button collectButton;
	/** The price box was filled for this slot / price (refilled when either changes and it is not being edited). */
	private int filledSlot = -1;
	private long filledPrice = -1;

	public ShopScreen(ShopMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, WIDTH, HEIGHT);
		inventoryLabelX = ShopMenu.INVENTORY_X;
		inventoryLabelY = ShopMenu.INVENTORY_Y - 11;
		if (pending != null && pending.pos().equals(menu.pos())) data = pending;
		pending = null;
	}

	/** A view of the shelf from the server ({@code ShopS2C}). */
	public static void receive(ShopS2C view) {
		if (net.minecraft.client.Minecraft.getInstance().gui.screen() instanceof ShopScreen screen && screen.menu.pos().equals(view.pos())) {
			screen.update(view);
		} else {
			pending = view;
		}
	}

	private void update(ShopS2C view) {
		data = view;
		refresh();
	}

	@Override
	protected void init() {
		super.init();
		int x = leftPos + PANEL_X + 4;
		int w = PANEL_W - 8;
		priceBox = addRenderableWidget(new EditBox(font, x + 34, topPos + 46, 60, 14, Component.translatable(KEY + "price")));
		priceBox.setMaxLength(10);
		priceBox.setResponder(text -> {
			String digits = text.replaceAll("[^0-9]", "");
			if (!digits.equals(text)) priceBox.setValue(digits);
		});
		setButton = addRenderableWidget(FittedButton.create(Component.translatable(KEY + "set"), b -> submitPrice(), x + 98, topPos + 45, w - 98, 16));
		ShopMath.Tier[] tiers = ShopMath.Tier.values();
		for (int i = 0; i < tiers.length; i++) {
			ShopMath.Tier tier = tiers[i];
			tierButtons[i] = addRenderableWidget(FittedButton.create(Component.empty(), b -> chooseTier(tier), x, topPos + 62 + i * 17, w, 16));
			tierButtons[i].setTooltip(Tooltip.create(Component.translatable(KEY + "tier." + tier.name().toLowerCase(Locale.ROOT) + ".desc",
					Math.round(tier.ratio() * 100))));
		}
		followButton = addRenderableWidget(FittedButton.create(Component.empty(), b -> toggleFollow(), x, topPos + 115, w, 16));
		followButton.setTooltip(Tooltip.create(Component.translatable(KEY + "follow.desc")));
		collectButton = addRenderableWidget(FittedButton.create(Component.translatable(KEY + "collect"),
				b -> ClientPlayNetworking.send(ShopRequestC2S.collect(menu.pos())), leftPos + PANEL_X + PANEL_W - 62, topPos + HEIGHT - 20, 58, 16));
		filledSlot = -1;
		refresh();
	}

	private ShopS2C.Entry entry() {
		return data == null || selected >= data.entries().size() ? null : data.entries().get(selected);
	}

	private ItemStack selectedStack() {
		return menu.slots.get(selected).getItem();
	}

	/** Customers' factor of the selected slot: the market level, slower for goods the market does not deal in. */
	private double factor(ShopS2C.Entry e) {
		if (data == null || !data.inMarket() || !data.enabled()) return 0;
		return ShopMath.levelFactor(data.level()) * (e.listed() ? 1.0 : ShopMath.UNLISTED_FACTOR);
	}

	private double perDay(ShopS2C.Entry e, long price) {
		return ShopMath.itemsPerDay(price, e.reference(), data.budget(), factor(e), data.maxRatio());
	}

	/** Updates the buttons and the price box to the view and the selection. */
	private void refresh() {
		if (priceBox == null) return;
		ShopS2C.Entry e = entry();
		boolean hasItem = !selectedStack().isEmpty();
		boolean known = e != null && e.reference() > 0;
		priceBox.active = hasItem && e != null;
		priceBox.setEditable(hasItem && e != null);
		setButton.active = hasItem && e != null;
		ShopMath.Tier[] tiers = ShopMath.Tier.values();
		for (int i = 0; i < tiers.length; i++) {
			Button b = tierButtons[i];
			b.active = hasItem && known;
			if (known) {
				long price = ShopMath.tierPrice(e.reference(), tiers[i]);
				b.setMessage(Component.translatable(KEY + "tier", Component.translatable(KEY + "tier." + tiers[i].name().toLowerCase(Locale.ROOT)),
						CoinItem.formatCopper(price), perDayText(perDay(e, price))));
			} else {
				b.setMessage(Component.translatable(KEY + "tier." + tiers[i].name().toLowerCase(Locale.ROOT)));
			}
		}
		followButton.active = hasItem && known;
		followButton.setMessage(Component.translatable(KEY + (e != null && e.follow() ? "follow.on" : "follow.off")));
		collectButton.active = data != null && data.till() > 0;
		if (e != null && !priceBox.isFocused() && (filledSlot != selected || filledPrice != e.price())) {
			priceBox.setValue(e.price() > 0 ? Long.toString(e.price()) : "");
			filledSlot = selected;
			filledPrice = e.price();
		}
	}

	private static String perDayText(double perDay) {
		if (perDay <= 0) return "0";
		return perDay >= 10 ? Long.toString(Math.round(perDay)) : String.format(Locale.ROOT, "%.1f", perDay);
	}

	private void submitPrice() {
		ShopS2C.Entry e = entry();
		if (e == null || selectedStack().isEmpty()) return;
		long price;
		try {
			price = Long.parseLong(priceBox.getValue());
		} catch (NumberFormatException ex) {
			return;
		}
		if (price < 1 || price > ShopService.MAX_PRICE) return;
		send(price, e.follow());
		priceBox.setFocused(false);
		setFocused(null);
	}

	private void chooseTier(ShopMath.Tier tier) {
		ShopS2C.Entry e = entry();
		if (e == null || e.reference() <= 0) return;
		send(ShopMath.tierPrice(e.reference(), tier), e.follow());
	}

	private void toggleFollow() {
		ShopS2C.Entry e = entry();
		if (e == null || e.reference() <= 0) return;
		long price = e.price() > 0 ? e.price() : ShopMath.tierPrice(e.reference(), ShopMath.Tier.NORMAL);
		send(price, !e.follow());
	}

	private void send(long price, boolean follow) {
		ClientPlayNetworking.send(ShopRequestC2S.setPrice(menu.pos(), selected, price, follow));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		SlotWidget hovered = getHoveredSlot();
		if (hovered != null) {
			int index = menu.slots.indexOf(hovered.slot());
			if (index >= 0 && index < ShopShelfBlockEntity.SLOTS && index != selected) {
				selected = index;
				priceBox.setFocused(false);
				filledSlot = -1;
				refresh();
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (priceBox != null && priceBox.isFocused()) {
			if (event.isEscape()) {
				onClose();
				return true;
			}
			if (event.isConfirmation()) {
				submitPrice();
				return true;
			}
			// Typing a price must not close the screen ("E") or move items (number keys).
			return priceBox.keyPressed(event) || priceBox.canConsumeInput() && !CompanyTab.leavesBox(event) || super.keyPressed(event);
		}
		return super.keyPressed(event);
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		refresh(); // items moved in the slots change what the buttons may do
	}

	// ---- rendering ----

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		super.extractBackground(g);
		int x = leftPos;
		int y = topPos;
		g.fill(x, y, x + PANEL_X, y + imageHeight, COLOR_BG);
		g.outline(x, y, PANEL_X, imageHeight, COLOR_DARK);
		g.fill(x + PANEL_X, y, x + imageWidth, y + imageHeight, COLOR_PANEL);
		g.outline(x + PANEL_X, y, imageWidth - PANEL_X, imageHeight, COLOR_DARK);
		for (int i = 0; i < menu.slots.size(); i++) {
			Slot slot = menu.slots.get(i);
			int sx = x + slot.x;
			int sy = y + slot.y;
			boolean chosen = i == selected;
			g.fill(sx - 1, sy - 1, sx + 17, sy + 17, chosen ? COLOR_SELECT : COLOR_DARK);
			g.fill(sx, sy, sx + 17, sy + 17, chosen ? COLOR_SELECT : COLOR_LIGHT);
			g.fill(sx, sy, sx + 16, sy + 16, COLOR_SLOT);
		}
	}

	/** v1.86: the line of the market price is short; what it means is told here. */
	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		ShopS2C.Entry e = entry();
		if (data == null || e == null || selectedStack().isEmpty() || e.reference() > 0 && e.listed()) return;
		int mouseX = g.mouseX();
		int mouseY = g.mouseY();
		int x = leftPos + PANEL_X + 4;
		if (mouseX < x || mouseX >= x + PANEL_W - 8 || mouseY < topPos + 33 || mouseY >= topPos + 44) return;
		Component text = Component.translatable(KEY + (e.reference() > 0 ? "reference.unlisted.desc" : "reference.unknown.desc"));
		g.setTooltipForNextFrame(font, font.split(text, 200), mouseX, mouseY);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g) {
		fitText(g, title.getString(), titleLabelX, titleLabelY, PANEL_X - 16, COLOR_LABEL);
		g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, COLOR_LABEL, false);
		if (data != null) {
			// Under the goods: the price of each priced slot is in its tooltip; here the hint to select a slot.
			fitText(g, Component.translatable(KEY + "select_hint").getString(), 8, ShopMenu.GRID_Y + 56, PANEL_X - 16, COLOR_LABEL);
		}

		int x = PANEL_X + 4;
		int w = PANEL_W - 8;
		if (data == null) {
			fitText(g, Component.translatable(KEY + "loading").getString(), x, 6, w, COLOR_MUTED);
			return;
		}
		// Market line: where the customers come from.
		Component market;
		int marketColor = COLOR_GOOD;
		if (!data.enabled()) {
			market = Component.translatable(KEY + "disabled");
			marketColor = COLOR_WARN;
		} else if (!data.inMarket()) {
			market = Component.translatable(KEY + "outside");
			marketColor = COLOR_WARN;
		} else {
			market = Component.translatable(KEY + "market", data.marketName(), String.format(Locale.ROOT, "%.2f", ShopMath.levelFactor(data.level())));
		}
		fitText(g, market.getString(), x, 6, w, marketColor);
		g.fill(x, 17, x + w, 18, COLOR_MUTED);

		ShopS2C.Entry e = entry();
		ItemStack stack = selectedStack();
		if (stack.isEmpty() || e == null) {
			g.textWithWordWrap(font, Component.translatable(KEY + "empty"), x, 22, w, COLOR_MUTED, false);
		} else {
			fitText(g, Component.translatable(KEY + "item", stack.getHoverName(), stack.getCount()).getString(), x, 22, w, COLOR_TEXT);
			Component ref;
			int refColor = COLOR_TITLE;
			if (e.reference() <= 0) {
				ref = Component.translatable(KEY + "reference.unknown");
				refColor = COLOR_WARN;
			} else {
				ref = Component.translatable(e.listed() ? KEY + "reference" : KEY + "reference.unlisted", CoinItem.formatCopper(Math.round(e.reference())));
			}
			fitText(g, ref.getString(), x, 34, w, refColor);
			fitText(g, Component.translatable(KEY + "price").getString(), x, 49, 32, COLOR_TEXT);
			// Expected sales at the current price.
			Component expect;
			int expectColor = COLOR_TEXT;
			if (e.price() <= 0) {
				expect = Component.translatable(KEY + "expect.unpriced");
				expectColor = COLOR_MUTED;
			} else if (e.reference() > 0 && e.price() >= e.reference() * data.maxRatio()) {
				expect = Component.translatable(KEY + "expect.too_high");
				expectColor = COLOR_WARN;
			} else {
				double perDay = perDay(e, e.price());
				long net = ShopMath.net(Math.round(perDay * e.price()), data.feeRate());
				expect = Component.translatable(KEY + "expect", perDayText(perDay), CoinItem.formatCopper(net));
			}
			fitText(g, expect.getString(), x, 134, w, expectColor);
			fitText(g, Component.translatable(KEY + "sold", e.sold(), Math.round(data.feeRate() * 100)).getString(), x, 144, w, COLOR_MUTED);
		}
		g.fill(x, HEIGHT - 23, x + w, HEIGHT - 22, COLOR_MUTED);
		fitText(g, Component.translatable(KEY + "till", CoinItem.formatCopper(data.till())).getString(), x, HEIGHT - 16, w - 64, COLOR_TITLE);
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
