package com.akf.tradeexpansion.mixin;

import com.akf.tradeexpansion.adventure.AdventureService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.raid.Raid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * AB-3 (v1.35): when a raid is won, each hero of the village gets the advancement "Hero of the Village" here; the market
 * near the raid thanks them too.
 */
@Mixin(value = Raid.class, remap = false)
public abstract class RaidMixin {
	@Shadow
	public abstract BlockPos getCenter();

	@ModifyArg(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/advancements/triggers/PlayerTrigger;trigger(Lnet/minecraft/server/level/ServerPlayer;)V"))
	private ServerPlayer tradeExpansion$raidWon(ServerPlayer hero) {
		AdventureService.onRaidWon(hero, getCenter());
		return hero;
	}
}
