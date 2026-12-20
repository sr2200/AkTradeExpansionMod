package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * AA-3 (v1.28): the shop shelf's view for its screen. Like the market snapshot it carries what the prices are worked out
 * from (the market price of each item, the market level and the settings), and the client computes the suggested prices
 * and the expected sales with the same {@code ShopMath}.
 *
 * @param inMarket the shelf is inside a market (customers come); {@code marketName} is then its name
 * @param level    the market's level (1-5)
 * @param till     takings to collect (copper)
 */
public record ShopS2C(BlockPos pos, boolean enabled, boolean inMarket, Component marketName, int level, double budget, double feeRate,
		double maxRatio, long till, List<Entry> entries) implements CustomPacketPayload {
	public static final Type<ShopS2C> TYPE = new Type<>(TradeExpansion.id("shop"));

	/**
	 * One slot.
	 *
	 * @param price     per item (copper), 0 = not priced
	 * @param follow    the price follows the market ({@code ratio} times the market price)
	 * @param reference the market price of one item, 0 = unknown (customers do not buy it)
	 * @param listed    the market deals in the goods ({@code false}: priced from its base price or an estimate, sells slower)
	 * @param sold      items sold from the slot so far
	 */
	public record Entry(long price, boolean follow, double ratio, double reference, boolean listed, long sold) {
		static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, Entry::price,
				ByteBufCodecs.BOOL, Entry::follow,
				ByteBufCodecs.DOUBLE, Entry::ratio,
				ByteBufCodecs.DOUBLE, Entry::reference,
				ByteBufCodecs.BOOL, Entry::listed,
				ByteBufCodecs.VAR_LONG, Entry::sold,
				Entry::new);
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, ShopS2C> CODEC = StreamCodec.ofMember(ShopS2C::write, ShopS2C::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeBlockPos(pos);
		buf.writeBoolean(enabled);
		buf.writeBoolean(inMarket);
		ComponentSerialization.STREAM_CODEC.encode(buf, marketName);
		buf.writeVarInt(level);
		buf.writeDouble(budget);
		buf.writeDouble(feeRate);
		buf.writeDouble(maxRatio);
		buf.writeVarLong(till);
		Entry.CODEC.apply(ByteBufCodecs.list()).encode(buf, entries);
	}

	private static ShopS2C read(RegistryFriendlyByteBuf buf) {
		return new ShopS2C(buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(), ComponentSerialization.STREAM_CODEC.decode(buf),
				buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readVarLong(),
				Entry.CODEC.apply(ByteBufCodecs.list()).decode(buf));
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
