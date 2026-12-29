package com.akf.tradeexpansion.mixin.client;

import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.villager.VillagerCoins;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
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

	@Inject(method = "extractContents", at = @At("TAIL"))
	private void tradeExpansion$coinPrice(GuiGraphicsExtractor g, CallbackInfo ci) {
		Player player = minecraft == null ? null : minecraft.player;
		if (player == null || !VillagerCoins.active(player)) return;
		MerchantOffers offers = menu.getOffers();
		if (selectedOfferIndex < 0 || selectedOfferIndex >= offers.size()) return;
		long price = VillagerCoins.price(player, selectedOfferIndex);
		if (price < 0) return;
		long cash = WalletService.balance(player);
		Component line;
		int color = 0xFF404040;
		if (VillagerCoins.usesEmeralds(player, selectedOfferIndex, menu.getSlot(0).getItem(), menu.getSlot(1).getItem())) {
			// v1.15: the emeralds in the payment slots pay instead of coins (red while too few)
			line = Component.translatable("screen.ak_trade_expansion.villager_price_emeralds", VillagerCoins.emeraldPrice(player, selectedOfferIndex));
			if (!VillagerCoins.paidWithEmeralds(player, selectedOfferIndex, menu.getSlot(0).getItem(), menu.getSlot(1).getItem())) color = 0xFFA02020;
		} else if (VillagerCoins.payment(player, price) == VillagerCoins.Payment.CARD) {
			// Cash is short but the card pays: the charge with the card fee, and the account balance.
			line = Component.translatable("screen.ak_trade_expansion.villager_price_card", CoinItem.formatCopper(VillagerCoins.cardCharge(player, price)),
					CoinItem.formatCopper(VillagerCoins.cardBalance(player)));
		} else {
			line = Component.translatable("screen.ak_trade_expansion.villager_price", CoinItem.formatCopper(price), CoinItem.formatCopper(cash));
			if (cash < price) color = 0xFFA02020;
		}
		tradeExpansion$fitText(g, line.getString(), leftPos + 136, topPos + 58, imageWidth - 136 - 7, color);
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
