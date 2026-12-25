package com.akf.tradeexpansion.item;

import com.akf.tradeexpansion.market.SettlementSpots;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * Settlement permit (design AD, v1.54): a stall placed where nobody lives founds a settlement with it. Using it tells
 * where a settlement would do well (AD-4); the permit is not used up by that.
 */
public class SettlementPermitItem extends Item {
	private static final int COOLDOWN = 20;

	public SettlementPermitItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer serverPlayer) {
			SettlementSpots.describe(serverPlayer).forEach(serverPlayer::sendSystemMessage);
			player.getCooldowns().addCooldown(player.getItemInHand(hand), COOLDOWN);
		}
		return InteractionResult.SUCCESS;
	}
}
