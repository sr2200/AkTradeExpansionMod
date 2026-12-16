package com.akf.tradeexpansion.mixin;

import com.akf.tradeexpansion.villager.VillagerCoins;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stage 14a (design H): choosing a coin trade in the list does not move emeralds into the payment slots (only the
 * non-emerald part of the cost), and the result is recomputed even when nothing was moved. v1.15: when the offer may be
 * paid with emeralds and the player carries enough of them, they are moved as in vanilla (and then pay instead of coins).
 */
@Mixin(value = MerchantMenu.class, remap = false)
public abstract class MerchantMenuMixin {
	@Shadow @Final private Merchant trader;
	@Shadow @Final private MerchantContainer tradeContainer;
	@Unique private int tradeExpansion$moving = -1;

	@Inject(method = "tryMoveItems", at = @At("HEAD"))
	private void tradeExpansion$remember(int index, CallbackInfo ci) {
		tradeExpansion$moving = index;
	}

	@Inject(method = "moveFromInventoryToPaymentSlot", at = @At("HEAD"), cancellable = true)
	private void tradeExpansion$skipEmeralds(int slot, ItemCost cost, CallbackInfo ci) {
		Player player = trader.getTradingPlayer();
		if (player == null || !VillagerCoins.active(player) || !VillagerCoins.isEmerald(cost)) return;
		int need = VillagerCoins.emeraldPrice(player, tradeExpansion$moving);
		if (need <= 0 || tradeExpansion$emeralds(player) + tradeContainer.getItem(slot).getCount() < need) ci.cancel();
	}

	/** Emeralds in the player's inventory (main, hotbar, armor and offhand are not payment material: main only). */
	@Unique
	private static int tradeExpansion$emeralds(Player player) {
		int n = 0;
		net.minecraft.world.entity.player.Inventory inventory = player.getInventory();
		for (int i = 0; i < net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE; i++) {
			net.minecraft.world.item.ItemStack stack = inventory.getItem(i);
			if (stack.is(net.minecraft.world.item.Items.EMERALD)) n += stack.getCount();
		}
		return n;
	}

	@Inject(method = "tryMoveItems", at = @At("TAIL"))
	private void tradeExpansion$refresh(int index, CallbackInfo ci) {
		Player player = trader.getTradingPlayer();
		if (player != null && VillagerCoins.active(player)) tradeContainer.updateSellItem();
	}
}
