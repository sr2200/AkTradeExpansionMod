package com.akf.tradeexpansion.item;

import com.akf.tradeexpansion.lottery.LotteryService;
import com.akf.tradeexpansion.lottery.LotteryTicket;
import com.akf.tradeexpansion.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Consumer;

/**
 * Lottery ticket (design X-2): a round and its numbers, bought on the bank tab. Used after the draw, it pays its prizes
 * and is used up; before the draw it tells the days left.
 */
public class LotteryTicketItem extends Item {
	/** Numbers per tooltip line. */
	private static final int PER_LINE = 5;

	public LotteryTicketItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer serverPlayer) {
			return LotteryService.cash(serverPlayer, player.getItemInHand(hand)) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
		}
		return InteractionResult.SUCCESS;
	}

	/** Tooltip lines, added on the client through Fabric's ItemTooltipCallback. */
	public void addTooltip(ItemStack stack, Consumer<Component> tooltip) {
		LotteryTicket ticket = stack.get(ModDataComponents.LOTTERY_TICKET);
		if (ticket == null) {
			tooltip.accept(Component.translatable("tooltip.ak_trade_expansion.lottery_ticket.blank").withStyle(ChatFormatting.GRAY));
			return;
		}
		tooltip.accept(Component.translatable("tooltip.ak_trade_expansion.lottery_ticket.round", ticket.round()).withStyle(ChatFormatting.GOLD));
		List<Integer> numbers = ticket.numbers();
		for (int i = 0; i < numbers.size(); i += PER_LINE) {
			StringBuilder line = new StringBuilder();
			for (int k = i; k < Math.min(numbers.size(), i + PER_LINE); k++) {
				if (k > i) line.append("  ");
				line.append(LotteryTicket.format(numbers.get(k)));
			}
			tooltip.accept(Component.literal(line.toString()).withStyle(ChatFormatting.YELLOW));
		}
		tooltip.accept(Component.translatable("tooltip.ak_trade_expansion.lottery_ticket.usage").withStyle(ChatFormatting.GRAY));
	}
}
