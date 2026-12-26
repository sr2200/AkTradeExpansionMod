package com.akf.tradeexpansion.item;

import com.akf.tradeexpansion.adventure.ExpeditionService;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * Expedition permit (design AB-22, v1.71): takes its holder to the resource world of AK Spare Earth (sneaking: the
 * resource Nether) with more time to stay; used there it lets them stay longer. Sold only where that mod is installed.
 */
public class ExpeditionPermitItem extends Item {
	private static final int COOLDOWN = 20;

	public ExpeditionPermitItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer serverPlayer) {
			player.getCooldowns().addCooldown(player.getItemInHand(hand), COOLDOWN);
			ExpeditionService.usePermit(serverPlayer, player.isShiftKeyDown() ? Expeditions.Kind.NETHER : Expeditions.Kind.OVERWORLD);
		}
		return InteractionResult.SUCCESS;
	}
}
