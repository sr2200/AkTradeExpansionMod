package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Guild shares as the bank tab shows them (design Y-3, F-2). Sent when a market screen opens and after share trades.
 *
 * @param buying whether shares can be bought (selling is always possible)
 * @param shown  whether the bank tab shows the shares page (buying, or the player holds shares)
 * @param dividendRate v2.19 (Y-7): the dividend as a share of the guild's value (0: none), every {@code dividendDays} days
 * @param dividendIn   days until the next dividend
 */
public record StocksS2C(boolean buying, boolean shown, double fee, int maxShares, double dividendRate, int dividendDays, int dividendIn,
		List<Row> rows) implements CustomPacketPayload {
	public static final Type<StocksS2C> TYPE = new Type<>(TradeExpansion.id("stocks"));
	public static final StreamCodec<RegistryFriendlyByteBuf, StocksS2C> CODEC = StreamCodec.ofMember(StocksS2C::write, StocksS2C::read);

	/**
	 * One guild.
	 *
	 * @param known      the guild is in the data pack (unknown ones can only be sold)
	 * @param history    daily prices of the last days, oldest first
	 * @param cost       what the shares held cost in all
	 * @param item       the item of the good of the guild's running campaign, or {@code null}
	 * @param center     name of that campaign's center market
	 * @param daysLeft   days left of that campaign
	 * @param events     v1.24 (Y-4): market events moving the guild's shares
	 * @param volume     v1.24 (Y-5): copper traded in the guild's goods today (sales of event goods twice)
	 * @param usualVolume v1.24 (Y-5): the usual daily volume
	 * @param value      v2.19 (Y-2): what a share is worth, which the price goes back to
	 */
	public record Row(Identifier guild, boolean known, long price, long previous, List<Long> history, int shares, long cost,
			Identifier item, boolean campaignBuying, Component center, int daysLeft, List<EventLine> events, long volume, long usualVolume, long value) {
	}

	/**
	 * Y-4: a market event moving a guild's shares.
	 *
	 * @param event    the event definition's id (its name is {@code market_event.<ns>.<path>})
	 * @param up       it pushes the shares up
	 * @param forecast it starts tomorrow
	 * @param daysLeft days left after today
	 */
	public record EventLine(Identifier event, boolean up, boolean forecast, int daysLeft) {
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeBoolean(buying);
		buf.writeBoolean(shown);
		buf.writeDouble(fee);
		buf.writeVarInt(maxShares);
		buf.writeDouble(dividendRate);
		buf.writeVarInt(dividendDays);
		buf.writeVarInt(dividendIn);
		buf.writeVarInt(rows.size());
		for (Row r : rows) {
			buf.writeIdentifier(r.guild());
			buf.writeBoolean(r.known());
			buf.writeVarLong(r.price());
			buf.writeVarLong(r.previous());
			buf.writeVarInt(r.history().size());
			for (long p : r.history()) buf.writeVarLong(p);
			buf.writeVarInt(r.shares());
			buf.writeVarLong(r.cost());
			buf.writeBoolean(r.item() != null);
			if (r.item() != null) {
				buf.writeIdentifier(r.item());
				buf.writeBoolean(r.campaignBuying());
				ComponentSerialization.STREAM_CODEC.encode(buf, r.center());
				buf.writeVarInt(r.daysLeft());
			}
			buf.writeVarInt(r.events().size());
			for (EventLine e : r.events()) {
				buf.writeIdentifier(e.event());
				buf.writeBoolean(e.up());
				buf.writeBoolean(e.forecast());
				buf.writeVarInt(e.daysLeft());
			}
			buf.writeVarLong(r.volume());
			buf.writeVarLong(r.usualVolume());
			buf.writeVarLong(r.value());
		}
	}

	private static StocksS2C read(RegistryFriendlyByteBuf buf) {
		boolean buying = buf.readBoolean();
		boolean shown = buf.readBoolean();
		double fee = buf.readDouble();
		int maxShares = buf.readVarInt();
		double dividendRate = buf.readDouble();
		int dividendDays = buf.readVarInt();
		int dividendIn = buf.readVarInt();
		int n = buf.readVarInt();
		List<Row> rows = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			Identifier guild = buf.readIdentifier();
			boolean known = buf.readBoolean();
			long price = buf.readVarLong();
			long previous = buf.readVarLong();
			int h = buf.readVarInt();
			List<Long> history = new ArrayList<>();
			for (int k = 0; k < h; k++) history.add(buf.readVarLong());
			int shares = buf.readVarInt();
			long cost = buf.readVarLong();
			Identifier item = null;
			boolean campaignBuying = false;
			Component center = Component.empty();
			int daysLeft = 0;
			if (buf.readBoolean()) {
				item = buf.readIdentifier();
				campaignBuying = buf.readBoolean();
				center = ComponentSerialization.STREAM_CODEC.decode(buf);
				daysLeft = buf.readVarInt();
			}
			int ne = buf.readVarInt();
			List<EventLine> events = new ArrayList<>();
			for (int k = 0; k < ne; k++) events.add(new EventLine(buf.readIdentifier(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt()));
			long volume = buf.readVarLong();
			long usualVolume = buf.readVarLong();
			long value = buf.readVarLong();
			rows.add(new Row(guild, known, price, previous, history, shares, cost, item, campaignBuying, center, daysLeft, events, volume, usualVolume, value));
		}
		return new StocksS2C(buying, shown, fee, maxShares, dividendRate, dividendDays, dividendIn, rows);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
