package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * AA-4 (v1.29): another player's view of a shop shelf: what is for sale, and how they can pay. Sent when the buy screen
 * opens, whenever the shelf changes, and after a purchase (then with {@code message}).
 *
 * @param enabled     {@code shop.enabled}: nothing can be bought when off
 * @param card        the player carries a valid card (E-8)
 * @param bankBalance the player's bank balance (for the card payment)
 * @param cardFee     the card fee rate here (0 at a market with a bank building, N-4)
 * @param message     the result of the last purchase, or empty
 * @param ok          {@code message} tells of a purchase (else a refusal)
 */
public record ShopBuyS2C(BlockPos pos, boolean enabled, boolean card, long bankBalance, double cardFee, List<Offer> offers,
		Component message, boolean ok) implements CustomPacketPayload {
	public static final Type<ShopBuyS2C> TYPE = new Type<>(TradeExpansion.id("shop_buy"));

	/**
	 * One slot for sale.
	 *
	 * @param slot  the shelf slot (0-8)
	 * @param stack the goods; its count is the stock
	 * @param price per item (copper)
	 */
	public record Offer(int slot, ItemStack stack, long price) {
		static final StreamCodec<RegistryFriendlyByteBuf, Offer> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Offer::slot,
				ItemStack.STREAM_CODEC, Offer::stack,
				ByteBufCodecs.VAR_LONG, Offer::price,
				Offer::new);
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, ShopBuyS2C> CODEC = StreamCodec.ofMember(ShopBuyS2C::write, ShopBuyS2C::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeBlockPos(pos);
		buf.writeBoolean(enabled);
		buf.writeBoolean(card);
		buf.writeVarLong(bankBalance);
		buf.writeDouble(cardFee);
		Offer.CODEC.apply(ByteBufCodecs.list()).encode(buf, offers);
		ComponentSerialization.STREAM_CODEC.encode(buf, message);
		buf.writeBoolean(ok);
	}

	private static ShopBuyS2C read(RegistryFriendlyByteBuf buf) {
		return new ShopBuyS2C(buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(), buf.readVarLong(), buf.readDouble(),
				Offer.CODEC.apply(ByteBufCodecs.list()).decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readBoolean());
	}

	/** The card charge of {@code amount} (with the fee), as the server's {@code Payments} takes it. */
	public long cardCharge(long amount) {
		return amount + (long) Math.ceil(amount * cardFee);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
