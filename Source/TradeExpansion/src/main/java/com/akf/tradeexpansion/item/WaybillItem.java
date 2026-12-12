package com.akf.tradeexpansion.item;

import com.akf.tradeexpansion.freight.Waybill;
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

import java.util.function.Consumer;

/**
 * Waybill (design C-7): put in a chest minecart, it makes the cart deliver the cargo crates it carries at their
 * destination's station and, with a destination written on it, sell its goods at that market's station. The proceeds go
 * to the bank account of the player whose name is on it.
 * <p>
 * Use: a blank waybill gets the player's name; Sneak + use on one's own waybill clears its destination. Using it on a
 * station block writes that market as the destination ({@link com.akf.tradeexpansion.block.StationBlock}).
 */
public class WaybillItem extends Item {
	public WaybillItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
		ItemStack stack = player.getItemInHand(hand);
		Waybill waybill = Waybill.of(stack);
		if (waybill == null) {
			stack.set(ModDataComponents.WAYBILL, Waybill.signed(player.getUUID(), player.getPlainTextName()));
			serverPlayer.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.waybill.signed"));
			return InteractionResult.SUCCESS;
		}
		if (!waybill.owner().equals(player.getUUID())) {
			serverPlayer.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.waybill.not_yours", waybill.ownerName())
					.withStyle(ChatFormatting.RED));
			return InteractionResult.FAIL;
		}
		if (player.isShiftKeyDown() && waybill.hasDestination()) {
			stack.set(ModDataComponents.WAYBILL, waybill.withoutDestination());
			serverPlayer.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.waybill.cleared"));
			return InteractionResult.SUCCESS;
		}
		serverPlayer.sendOverlayMessage(Component.translatable("message.ak_trade_expansion.waybill.hint").withStyle(ChatFormatting.GRAY));
		return InteractionResult.PASS;
	}

	/** Tooltip lines, added on the client through Fabric's ItemTooltipCallback. */
	public void addTooltip(ItemStack stack, Consumer<Component> tooltip) {
		Waybill waybill = Waybill.of(stack);
		if (waybill == null) {
			tooltip.accept(Component.translatable("tooltip.ak_trade_expansion.waybill.blank").withStyle(ChatFormatting.GRAY));
			return;
		}
		tooltip.accept(Component.translatable("tooltip.ak_trade_expansion.waybill.owner", waybill.ownerName()).withStyle(ChatFormatting.GOLD));
		if (waybill.hasDestination()) {
			tooltip.accept(Component.translatable("tooltip.ak_trade_expansion.waybill.destination",
					waybill.destinationName().orElse(Component.literal("#" + waybill.destination()))).withStyle(ChatFormatting.YELLOW));
		} else {
			tooltip.accept(Component.translatable("tooltip.ak_trade_expansion.waybill.no_destination").withStyle(ChatFormatting.GRAY));
		}
		tooltip.accept(Component.translatable("tooltip.ak_trade_expansion.waybill.usage").withStyle(ChatFormatting.DARK_GRAY));
	}
}
