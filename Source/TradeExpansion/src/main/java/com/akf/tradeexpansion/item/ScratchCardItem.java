package com.akf.tradeexpansion.item;

import com.akf.tradeexpansion.lottery.LotteryService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Scratch card (design X-3): used, it is scratched at once; sneaking scratches every card in the hand. */
public class ScratchCardItem extends Item {
	public ScratchCardItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer serverPlayer) LotteryService.scratch(serverPlayer, player.getItemInHand(hand), player.isShiftKeyDown());
		return InteractionResult.SUCCESS;
	}
}
