package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.item.BankCardItem;
import com.akf.tradeexpansion.item.CargoCrateItem;
import com.akf.tradeexpansion.market.MarketClock;
import net.minecraft.client.Minecraft;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.item.EmeraldCoinItem;
import com.akf.tradeexpansion.item.LotteryTicketItem;
import com.akf.tradeexpansion.item.MerchantNotebookItem;
import com.akf.tradeexpansion.item.ScratchCardItem;
import com.akf.tradeexpansion.item.SpecialtyItem;
import com.akf.tradeexpansion.item.WalletItem;
import com.akf.tradeexpansion.item.WaybillItem;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Tooltips of the mod's items (design E-1), added through Fabric's ItemTooltipCallback instead of the deprecated
 * {@code Item.appendHoverText}. Lines go right below the item name.
 */
public final class ItemTooltips {
	private ItemTooltips() {
	}

	public static void init() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			List<Component> extra = new ArrayList<>();
			switch (stack.getItem()) {
				case CoinItem coin -> coin.addTooltip(stack, extra::add);
				case EmeraldCoinItem coin -> coin.addTooltip(stack, extra::add);
				case WalletItem wallet -> wallet.addTooltip(stack, extra::add);
				case MerchantNotebookItem notebook -> extra.add(Component.translatable(
						"tooltip.ak_trade_expansion.merchant_notebook").withStyle(net.minecraft.ChatFormatting.GRAY));
				case BankCardItem card -> card.addTooltip(stack, extra::add);
				case WaybillItem waybill -> waybill.addTooltip(stack, extra::add);
				case LotteryTicketItem ticket -> ticket.addTooltip(stack, extra::add);
				case ScratchCardItem card -> extra.add(Component.translatable(
						"tooltip.ak_trade_expansion.scratch_card").withStyle(net.minecraft.ChatFormatting.GRAY));
				case SpecialtyItem specialty -> specialty.addTooltip(stack, extra::add);
				case CargoCrateItem crate -> {
					Minecraft mc = Minecraft.getInstance();
					crate.addTooltip(stack, mc.level == null ? null : MarketClock.now(mc.level), extra::add);
				}
				default -> {
					if (stack.is(com.akf.tradeexpansion.registry.ModItems.SETTLEMENT_PERMIT)) { // AD (v1.54)
						extra.add(Component.translatable("tooltip.ak_trade_expansion.settlement_permit").withStyle(net.minecraft.ChatFormatting.GRAY));
					} else if (stack.is(com.akf.tradeexpansion.registry.ModItems.EXPEDITION_PERMIT)) { // AB-22 (v1.71)
						extra.add(Component.translatable("tooltip.ak_trade_expansion.expedition_permit").withStyle(net.minecraft.ChatFormatting.GRAY));
					} else if (stack.is(com.akf.tradeexpansion.registry.ModItems.EXPEDITION_INSURANCE)) { // AB-25 (v1.75)
						extra.add(Component.translatable("tooltip.ak_trade_expansion.expedition_insurance").withStyle(net.minecraft.ChatFormatting.GRAY));
					} else if (com.akf.tradeexpansion.registry.ModItems.ANTIQUES.contains(stack.getItem())) {
						// AB-15 (v1.45): the old people it is from, then where it sells
						String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
						extra.add(Component.translatable("tooltip.ak_trade_expansion." + path).withStyle(net.minecraft.ChatFormatting.GOLD));
						extra.add(Component.translatable("tooltip.ak_trade_expansion." + path + ".where").withStyle(net.minecraft.ChatFormatting.GRAY));
						extra.add(Component.translatable("tooltip.ak_trade_expansion.antique.set").withStyle(net.minecraft.ChatFormatting.GRAY)); // AB-21 (v1.65)
					} else if (stack.is(com.akf.tradeexpansion.registry.ModItems.ANCIENT_COIN)) {
						extra.add(Component.translatable("tooltip.ak_trade_expansion.ancient_coin").withStyle(net.minecraft.ChatFormatting.GRAY));
					}
				}
			}
			// AB-19 (v1.60): where a find came from
			com.akf.tradeexpansion.adventure.Provenance provenance = stack.get(com.akf.tradeexpansion.registry.ModDataComponents.PROVENANCE);
			if (provenance != null) {
				extra.add(Component.translatable("tooltip.ak_trade_expansion.provenance", com.akf.tradeexpansion.adventure.AdventureNames.structure(provenance.site()),
						provenance.day() + 1).withStyle(net.minecraft.ChatFormatting.GOLD));
				extra.add(Component.translatable("tooltip.ak_trade_expansion.provenance.where").withStyle(net.minecraft.ChatFormatting.GRAY));
			}
			if (extra.isEmpty()) return;
			lines.addAll(Math.min(1, lines.size()), extra);
		});
	}
}
