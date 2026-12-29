package com.akf.tradeexpansion.mixin.client;

import com.akf.tradeexpansion.client.FittedButton;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.VillagerPaymentC2S;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.villager.VillagerCoins;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stage 14a (design H): shows the price of the chosen coin trade and the player's cash under the payment slots
 * (or, when the card pays, the card charge and the account balance; v1.15: when the emeralds in the payment slots pay,
 * how many). The
 * coin price of each trade in the list is drawn by {@link MerchantTradeButtonMixin} (26.4: the list is a scrolling
 * layout of buttons).
 */
@Mixin(value = MerchantScreen.class, remap = false)
public abstract class MerchantScreenMixin extends AbstractContainerScreen<MerchantMenu> {
	@Shadow private int selectedOfferIndex;

	private MerchantScreenMixin(MerchantMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
	}

	/** v1.94: "Pay: coins / card / emeralds" next to the inventory's label; it shows what pays now, a click changes it. */
	@Unique private FittedButton tradeExpansion$payment;
	@Unique private Component tradeExpansion$paymentTip = Component.empty();

	/** The offers arrived (or changed): the button is added once. The screen keeps its widgets when the window is resized. */
	@Inject(method = "tradesChanged", at = @At("TAIL"))
	private void tradeExpansion$addPaymentButton(CallbackInfo ci) {
		if (tradeExpansion$payment == null) {
			tradeExpansion$payment = FittedButton.create(Component.empty(), b -> tradeExpansion$switchPayment(), 0, 0, 101, 12);
			tradeExpansion$payment.setVisible(false);
		}
		if (!children().contains(tradeExpansion$payment)) addRenderableWidget(tradeExpansion$payment);
	}

	@Unique
	private void tradeExpansion$switchPayment() {
		Player player = minecraft == null ? null : minecraft.player;
		if (player == null || !VillagerCoins.active(player) || VillagerCoins.price(player, selectedOfferIndex) < 0) return;
		boolean emeralds = !VillagerCoins.usesEmeralds(player, selectedOfferIndex, menu.getSlot(0).getItem(), menu.getSlot(1).getItem());
		VillagerCoins.choosePayment(player, menu, selectedOfferIndex, emeralds);
		ClientPlayNetworking.send(new VillagerPaymentC2S(menu.containerId, selectedOfferIndex, emeralds));
	}

	@Inject(method = "extractContents", at = @At("TAIL"))
	private void tradeExpansion$coinPrice(GuiGraphicsExtractor g, CallbackInfo ci) {
		if (tradeExpansion$payment != null) tradeExpansion$payment.setVisible(false);
		Player player = minecraft == null ? null : minecraft.player;
		if (player == null || !VillagerCoins.active(player)) return;
		MerchantOffers offers = menu.getOffers();
		if (selectedOfferIndex < 0 || selectedOfferIndex >= offers.size()) return;
		long price = VillagerCoins.price(player, selectedOfferIndex);
		if (price < 0) return;
		long cash = WalletService.balance(player);
		ItemStack slotA = menu.getSlot(0).getItem();
		ItemStack slotB = menu.getSlot(1).getItem();
		boolean emeralds = VillagerCoins.usesEmeralds(player, selectedOfferIndex, slotA, slotB);
		int need = VillagerCoins.emeraldPrice(player, selectedOfferIndex);
		Component line;
		String method;
		ItemStack icon;
		int color = 0xFF404040;
		if (emeralds) {
			// v1.15: the emeralds in the payment slots pay instead of coins (red while too few)
			line = Component.translatable("screen.ak_trade_expansion.villager_price_emeralds", need);
			if (!VillagerCoins.paidWithEmeralds(player, selectedOfferIndex, slotA, slotB)) color = 0xFFA02020;
			method = "emeralds";
			icon = new ItemStack(Items.EMERALD);
		} else if (VillagerCoins.payment(player, price) == VillagerCoins.Payment.CARD) {
			// Cash is short but the card pays: the charge with the card fee, and the account balance.
			line = Component.translatable("screen.ak_trade_expansion.villager_price_card", CoinItem.formatCopper(VillagerCoins.cardCharge(player, price)),
					CoinItem.formatCopper(VillagerCoins.cardBalance(player)));
			method = "card";
			icon = new ItemStack(ModItems.BANK_CARD);
		} else {
			line = Component.translatable("screen.ak_trade_expansion.villager_price", CoinItem.formatCopper(price), CoinItem.formatCopper(cash));
			if (cash < price) color = 0xFFA02020;
			method = "coins";
			icon = new ItemStack(ModItems.GOLD_COIN);
		}
		// v1.94: the line starts at the inventory's left edge, with a small picture of what pays.
		g.pose().pushMatrix();
		g.pose().translate(leftPos + 107, topPos + 57.5f);
		g.pose().scale(0.5f, 0.5f);
		g.fakeItem(icon, 0, 0);
		g.pose().popMatrix();
		tradeExpansion$fitText(g, line.getString(), leftPos + 117, topPos + 58, imageWidth - 117 - 7, color);
		tradeExpansion$updatePaymentButton(player, price, need, emeralds, method, slotA);
	}

	@Unique
	private void tradeExpansion$updatePaymentButton(Player player, long price, int need, boolean emeralds, String method, ItemStack slotA) {
		FittedButton button = tradeExpansion$payment;
		if (button == null) return;
		button.setX(leftPos + 168);
		button.setY(topPos + 69);
		button.setVisible(true);
		button.active = emeralds || VillagerCoins.looseEmeraldsPay(player, need, slotA) || VillagerCoins.blocksPay(player, need, slotA);
		button.setMessage(Component.translatable("screen.ak_trade_expansion.villager_pay." + method));
		String tip = "tooltip.ak_trade_expansion.villager_pay.";
		Component text;
		if (emeralds) text = Component.translatable(tip + "to_coins", CoinItem.formatCopper(price));
		else if (need <= 0) text = Component.translatable(tip + "coins_only");
		else if (need > VillagerCoins.MAX_EMERALDS) text = Component.translatable(tip + "too_many", need);
		else if (button.active) text = Component.translatable(tip + "to_emeralds", need);
		else text = Component.translatable(tip + "too_few", need, VillagerCoins.emeraldsCarried(player));
		if (!text.equals(tradeExpansion$paymentTip)) {
			tradeExpansion$paymentTip = text;
			button.setTooltip(Tooltip.create(text));
		}
	}

	/** Draws the line, made smaller (down to 60%, then cut with "…") when it is wider than {@code maxWidth}: large balances. */
	@Unique
	private void tradeExpansion$fitText(GuiGraphicsExtractor g, String text, int x, int y, int maxWidth, int color) {
		int width = font.width(text);
		if (width <= maxWidth) {
			g.text(font, text, x, y, color, false);
			return;
		}
		float scale = Math.max(0.6f, maxWidth / (float) width);
		String shown = width * scale > maxWidth ? font.plainSubstrByWidth(text, (int) (maxWidth / scale) - font.width("…")) + "…" : text;
		g.pose().pushMatrix();
		g.pose().translate(x, y + font.lineHeight * (1 - scale) / 2);
		g.pose().scale(scale, scale);
		g.text(font, shown, 0, 0, color, false);
		g.pose().popMatrix();
	}
}
