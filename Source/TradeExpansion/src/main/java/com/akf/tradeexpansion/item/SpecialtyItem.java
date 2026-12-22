package com.akf.tradeexpansion.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/**
 * W-3: a regional specialty: an item made for trade, stocked only by the markets of its origin (the data pack's
 * {@code specialty} files decide where) and bought by the others for more the farther they are from it.
 */
public class SpecialtyItem extends Item {
	/** Every specialty item, in registration order. */
	public static final java.util.List<SpecialtyItem> ALL = new java.util.ArrayList<>();

	/** The key of where it comes from, e.g. {@code tooltip.ak_trade_expansion.specialty.origin.desert}. */
	private final String origin;

	public SpecialtyItem(Properties properties, String origin) {
		super(properties);
		this.origin = origin;
		ALL.add(this);
	}

	/** Tooltip lines (client side, see ItemTooltips). */
	public void addTooltip(ItemStack stack, Consumer<Component> lines) {
		lines.accept(Component.translatable("tooltip.ak_trade_expansion.specialty",
				Component.translatable("tooltip.ak_trade_expansion.specialty.origin." + origin)).withStyle(ChatFormatting.GOLD));
		// v1.40: the Nether's and the End's are worth most in the Overworld, not far from their origin
		boolean otherDimension = origin.equals("nether") || origin.equals("end");
		lines.accept(Component.translatable("tooltip.ak_trade_expansion.specialty.hint" + (otherDimension ? ".other_dimension" : ""))
				.withStyle(ChatFormatting.GRAY));
	}
}
