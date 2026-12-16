package com.akf.tradeexpansion.mixin;

import com.akf.tradeexpansion.villager.VillagerCoins;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
 * v1.16: when loose emeralds cannot pay (too few, or more than a stack is asked), blocks of emerald are moved instead.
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
		ItemStack inSlot = tradeContainer.getItem(slot);
		if (need > 0 && need <= Items.EMERALD.getDefaultMaxStackSize()
				&& tradeExpansion$count(player, Items.EMERALD) + (inSlot.is(Items.EMERALD) ? inSlot.getCount() : 0) >= need) return; // vanilla moves them
		ci.cancel();
		if (need <= 0 || !(inSlot.isEmpty() || inSlot.is(Items.EMERALD_BLOCK))) return;
		int blocks = tradeExpansion$count(player, Items.EMERALD_BLOCK);
		if ((blocks + inSlot.getCount()) * VillagerCoins.EMERALDS_PER_BLOCK < need) return; // too few: coins pay
		// As vanilla does with emeralds, fill the slot up to a stack, so shift-clicking can buy again.
		Inventory inventory = player.getInventory();
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			ItemStack stack = inventory.getItem(i);
			ItemStack current = tradeContainer.getItem(slot);
			int room = Items.EMERALD_BLOCK.getDefaultMaxStackSize() - current.getCount();
			if (room <= 0) break;
			if (!stack.is(Items.EMERALD_BLOCK)) continue;
			ItemStack moved = stack.split(Math.min(room, stack.getCount()));
			if (current.isEmpty()) tradeContainer.setItem(slot, moved);
			else {
				current.grow(moved.getCount());
				tradeContainer.setItem(slot, current);
			}
		}
	}

	/** Count of {@code item} in the player's inventory (main only: hotbar included, armor and offhand not). */
	@Unique
	private static int tradeExpansion$count(Player player, Item item) {
		int n = 0;
		Inventory inventory = player.getInventory();
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.is(item)) n += stack.getCount();
		}
		return n;
	}

	@Inject(method = "tryMoveItems", at = @At("TAIL"))
	private void tradeExpansion$refresh(int index, CallbackInfo ci) {
		Player player = trader.getTradingPlayer();
		if (player != null && VillagerCoins.active(player)) tradeContainer.updateSellItem();
	}
}
