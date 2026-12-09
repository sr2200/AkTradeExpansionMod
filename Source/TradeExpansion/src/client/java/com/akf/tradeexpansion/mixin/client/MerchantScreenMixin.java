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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stage 14a (design H): shows the price of the chosen coin trade and the player's cash under the payment slots. The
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
		Component line = Component.translatable("screen.ak_trade_expansion.villager_price", CoinItem.formatCopper(price), CoinItem.formatCopper(cash));
		g.text(font, line, leftPos + 136, topPos + 58, cash >= price ? 0xFF404040 : 0xFFA02020, false);
	}
}
