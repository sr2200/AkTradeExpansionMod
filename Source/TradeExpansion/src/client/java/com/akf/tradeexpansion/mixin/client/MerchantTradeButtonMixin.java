package com.akf.tradeexpansion.mixin.client;

import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.villager.VillagerCoins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Stage 14a (design H): shows the coin price over the emerald cost of each coin trade in the villager's list. Since
 * 26.4 each trade is a button in a scrolling layout; drawing at the end of the button's own contents keeps the price
 * on its row when the list scrolls, and clipped with it.
 */
@Mixin(targets = "net.minecraft.client.gui.screens.inventory.MerchantScreen$TradeOfferButton", remap = false)
public abstract class MerchantTradeButtonMixin {
	@Shadow @Final private MerchantOffer offer;

	@Inject(method = "extractContents", at = @At("TAIL"))
	private void tradeExpansion$coinPrice(GuiGraphicsExtractor g, CallbackInfo ci) {
		Minecraft minecraft = Minecraft.getInstance();
		Player player = minecraft.player;
		if (player == null || !(player.containerMenu instanceof MerchantMenu menu) || !VillagerCoins.active(player)) return;
		int index = menu.getOffers().indexOf(offer);
		if (index < 0) return;
		long price = VillagerCoins.price(player, index);
		if (price < 0) return;
		AbstractWidget button = (AbstractWidget) (Object) this;
		// Over the first cost (vanilla draws it at x + 5, y + 1), on its lower half.
		int x = button.getX() + 5;
		int y = button.getY() + 1;
		Font font = minecraft.font;
		String text = tradeExpansion$short(price);
		int w = font.width(text);
		g.fill(x - 1, y + 8, x + w + 1, y + 17, 0xE0202020);
		g.text(font, text, x, y + 9, 0xFFFFD700);
		int emeralds = VillagerCoins.emeraldPrice(player, index);
		if (emeralds > 0) {
			// v1.94: a small emerald next to the cost: this trade can also be paid with emeralds
			g.fill(x + 17, y - 1, x + 27, y + 8, 0xE0202020);
			g.pose().pushMatrix();
			g.pose().translate(x + 18, y - 0.5f);
			g.pose().scale(0.5f, 0.5f);
			g.fakeItem(new ItemStack(Items.EMERALD), 0, 0);
			g.pose().popMatrix();
		}
		if (button.isHovered() && g.mouseX() < x + 28) {
			// Instead of the emerald's own tooltip: both prices.
			List<FormattedCharSequence> lines = List.of(
					Component.translatable("tooltip.ak_trade_expansion.villager_pay.coins", CoinItem.formatCopper(price)).getVisualOrderText(),
					(emeralds > 0 ? Component.translatable("tooltip.ak_trade_expansion.villager_pay.emeralds", emeralds)
							: Component.translatable("tooltip.ak_trade_expansion.villager_pay.coins_only")).getVisualOrderText());
			g.setTooltipForNextFrame(font, lines, DefaultTooltipPositioner.INSTANCE, g.mouseX(), g.mouseY(), true);
		}
	}

	/** "150c", "1.9kc": fits over a 16 px item icon and the gap next to it. */
	private static String tradeExpansion$short(long copper) {
		if (copper < 10_000) return CoinItem.formatCopper(copper);
		return copper < 1_000_000 ? String.format(java.util.Locale.ROOT, "%.1fkc", copper / 1000.0) : String.format(java.util.Locale.ROOT, "%.1fMc", copper / 1_000_000.0);
	}
}
