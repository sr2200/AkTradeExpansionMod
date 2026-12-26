package com.akf.tradeexpansion.mixin;

import com.akf.tradeexpansion.adventure.RecoveryService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AB-25 (v1.75): around the drop of a dead player's inventory (not reached with keepInventory). */
@Mixin(value = Player.class, remap = false)
public abstract class PlayerMixin {
	@Inject(method = "dropEquipment", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;dropAll()V"))
	private void tradeExpansion$insured(ServerLevel level, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player) RecoveryService.beforeDrop(player, level);
	}

	@Inject(method = "dropEquipment", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;dropAll()V", shift = At.Shift.AFTER))
	private void tradeExpansion$dropped(ServerLevel level, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player) RecoveryService.afterDrop(player, level);
	}
}
