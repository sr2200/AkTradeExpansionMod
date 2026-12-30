package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.SurveyMath;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * T (v0.81): the merchant's notebook of the player: the takings of the last days and the price notes.
 *
 * @param open          open the notebook screen (false: refresh it when open)
 * @param reportOn      the player gets the morning report (their own switch)
 * @param reportEnabled the server sends morning reports ({@code notebook.dailyReport})
 * @param today         today's day number (overworld clock)
 * @param days          the days with takings, oldest first (today last when anything happened)
 * @param notes         price notes, newest first
 * @param staff         v0.83: the player's employees, as on the staff tab (nothing can be changed from the notebook)
 * @param lectern       v0.85: opened from a notebook on a lectern (the screen offers to take it)
 * @param rank          W-1: the player's merchant's rank and what it takes to rise
 * @param encyclopedia  W-2: the goods encyclopedia by category
 * @param survey        AB-20 (v1.69): the land sold maps showed, around the player
 * @param company       AF (v1.99): the player's company, on a page of its own
 */
public record NotebookS2C(boolean open, boolean reportOn, boolean reportEnabled, long today, List<DayView> days, List<NoteView> notes,
		List<StaffS2C.View> staff, boolean lectern, RankView rank, List<CategoryView> encyclopedia, SurveyView survey,
		java.util.Optional<CompanyS2C.View> company)
		implements CustomPacketPayload {
	public static final Type<NotebookS2C> TYPE = new Type<>(TradeExpansion.id("notebook"));

	/** An item of a goods (with the goods' components, e.g. an enchanted book). */
	public record GoodsItem(Identifier item, DataComponentPatch patch) {
		static final StreamCodec<RegistryFriendlyByteBuf, GoodsItem> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, GoodsItem::item,
				DataComponentPatch.STREAM_CODEC, GoodsItem::patch,
				GoodsItem::new);

		public ItemStack stack() {
			return new ItemStack(BuiltInRegistries.ITEM.wrapAsHolder(BuiltInRegistries.ITEM.getValue(item)), 1, patch);
		}
	}

	/** A goods on a day's list. */
	public record GoodsView(GoodsItem item, long items, long sales, long profit) {
		static final StreamCodec<RegistryFriendlyByteBuf, GoodsView> CODEC = StreamCodec.ofMember(GoodsView::write, GoodsView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			GoodsItem.CODEC.encode(buf, item);
			buf.writeVarLong(items);
			buf.writeVarLong(sales);
			buf.writeLong(profit);
		}

		private static GoodsView read(RegistryFriendlyByteBuf buf) {
			return new GoodsView(GoodsItem.CODEC.decode(buf), buf.readVarLong(), buf.readVarLong(), buf.readLong());
		}
	}

	/**
	 * AB-20 (v1.69): the land sold surveyed maps showed, in the player's dimension.
	 *
	 * @param enabled   markets buy surveyed maps
	 * @param dimension the dimension shown
	 * @param x         the block the map is centered on (the player)
	 * @param total     chunks sold in the whole dimension
	 * @param regions   the regions of 32 x 32 chunks around the center with sold land
	 * @param spots     AD-4: where to found a settlement (only for a player with a permit), best first
	 */
	public record SurveyView(boolean enabled, Identifier dimension, int x, int z, int total, List<RegionView> regions, List<SpotView> spots) {
		/** Regions sent on each side of the center's one: enough for the notebook's page at a pixel per chunk. */
		public static final int REACH_X = 6;
		public static final int REACH_Z = 3;

		static final StreamCodec<RegistryFriendlyByteBuf, SurveyView> CODEC = StreamCodec.ofMember(SurveyView::write, SurveyView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(enabled);
			Identifier.STREAM_CODEC.encode(buf, dimension);
			buf.writeVarInt(x);
			buf.writeVarInt(z);
			buf.writeVarInt(total);
			RegionView.CODEC.apply(ByteBufCodecs.list()).encode(buf, regions);
			SpotView.CODEC.apply(ByteBufCodecs.list()).encode(buf, spots);
		}

		private static SurveyView read(RegistryFriendlyByteBuf buf) {
			return new SurveyView(buf.readBoolean(), Identifier.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
					RegionView.CODEC.apply(ByteBufCodecs.list()).decode(buf), SpotView.CODEC.apply(ByteBufCodecs.list()).decode(buf));
		}
	}

	/** AD-4: a place suggested for a settlement and why. */
	public record SpotView(int x, int z, Component reason) {
		static final StreamCodec<RegistryFriendlyByteBuf, SpotView> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, SpotView::x,
				ByteBufCodecs.VAR_INT, SpotView::z,
				ComponentSerialization.STREAM_CODEC, SpotView::reason,
				SpotView::new);
	}

	/** A region of {@code SurveyMath.ChunkSet}: its coordinates and bits. */
	public record RegionView(int x, int z, long[] bits) {
		static final StreamCodec<RegistryFriendlyByteBuf, RegionView> CODEC = StreamCodec.ofMember(RegionView::write, RegionView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(x);
			buf.writeVarInt(z);
			for (int i = 0; i < SurveyMath.ChunkSet.WORDS; i++) buf.writeLong(bits[i]);
		}

		private static RegionView read(RegistryFriendlyByteBuf buf) {
			int x = buf.readVarInt(), z = buf.readVarInt();
			long[] bits = new long[SurveyMath.ChunkSet.WORDS];
			for (int i = 0; i < bits.length; i++) bits[i] = buf.readLong();
			return new RegionView(x, z, bits);
		}
	}

	/** One day: see {@code LedgerMath.Day}. {@code top}: the most profitable goods, best first. */
	public record DayView(long day, long sales, long purchases, long profit, long quests, long staff, int trades, List<GoodsView> top) {
		static final StreamCodec<RegistryFriendlyByteBuf, DayView> CODEC = StreamCodec.ofMember(DayView::write, DayView::read);

		public long totalProfit() {
			return profit + staff;
		}

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeLong(day);
			buf.writeVarLong(sales);
			buf.writeVarLong(purchases);
			buf.writeLong(profit);
			buf.writeVarLong(quests);
			buf.writeLong(staff);
			buf.writeVarInt(trades);
			GoodsView.CODEC.apply(ByteBufCodecs.list()).encode(buf, top);
		}

		private static DayView read(RegistryFriendlyByteBuf buf) {
			return new DayView(buf.readLong(), buf.readVarLong(), buf.readVarLong(), buf.readLong(), buf.readVarLong(), buf.readLong(),
					buf.readVarInt(), GoodsView.CODEC.apply(ByteBufCodecs.list()).decode(buf));
		}
	}

	/** A price on a note: per trading unit, -1 when the market did not sell / buy it then. */
	public record PriceView(Identifier goods, GoodsItem item, int unit, long buy, long sell) {
		static final StreamCodec<RegistryFriendlyByteBuf, PriceView> CODEC = StreamCodec.ofMember(PriceView::write, PriceView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			Identifier.STREAM_CODEC.encode(buf, goods);
			GoodsItem.CODEC.encode(buf, item);
			buf.writeVarInt(unit);
			buf.writeLong(buy);
			buf.writeLong(sell);
		}

		private static PriceView read(RegistryFriendlyByteBuf buf) {
			return new PriceView(Identifier.STREAM_CODEC.decode(buf), GoodsItem.CODEC.decode(buf), buf.readVarInt(), buf.readLong(), buf.readLong());
		}
	}

	/**
	 * The prices of a market as the player saw them on {@code day}.
	 *
	 * @param title     "name (level)" now (C-4)
	 * @param dimension the market's dimension
	 * @param x / z     the market's center
	 */
	public record NoteView(long market, Component title, Identifier dimension, int x, int z, long day, List<PriceView> prices) {
		static final StreamCodec<RegistryFriendlyByteBuf, NoteView> CODEC = StreamCodec.ofMember(NoteView::write, NoteView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarLong(market);
			ComponentSerialization.STREAM_CODEC.encode(buf, title);
			Identifier.STREAM_CODEC.encode(buf, dimension);
			buf.writeVarInt(x);
			buf.writeVarInt(z);
			buf.writeLong(day);
			PriceView.CODEC.apply(ByteBufCodecs.list()).encode(buf, prices);
		}

		private static NoteView read(RegistryFriendlyByteBuf buf) {
			return new NoteView(buf.readVarLong(), ComponentSerialization.STREAM_CODEC.decode(buf), Identifier.STREAM_CODEC.decode(buf),
					buf.readVarInt(), buf.readVarInt(), buf.readLong(), PriceView.CODEC.apply(ByteBufCodecs.list()).decode(buf));
		}
	}

	/** W-1: figures of one rank's requirements, or of what the player has done. */
	public record Figures(long volume, long requests, long markets, long goods) {
		static final StreamCodec<RegistryFriendlyByteBuf, Figures> CODEC = StreamCodec.ofMember(Figures::write, Figures::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarLong(volume);
			buf.writeVarLong(requests);
			buf.writeVarLong(markets);
			buf.writeVarLong(goods);
		}

		private static Figures read(RegistryFriendlyByteBuf buf) {
			return new Figures(buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong());
		}
	}

	/**
	 * W-1: the merchant's rank.
	 *
	 * @param enabled      ranks are on ({@code merchant.ranks})
	 * @param rank         0 apprentice .. 4 great merchant
	 * @param done         what the player has done
	 * @param requirements the requirements of each rank (index = rank)
	 * @param perks        what each rank adds (index = rank), with the values of the settings
	 */
	public record RankView(boolean enabled, int rank, Figures done, List<Figures> requirements, List<Component> perks) {
		static final StreamCodec<RegistryFriendlyByteBuf, RankView> CODEC = StreamCodec.ofMember(RankView::write, RankView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(enabled);
			buf.writeVarInt(rank);
			Figures.CODEC.encode(buf, done);
			Figures.CODEC.apply(ByteBufCodecs.list()).encode(buf, requirements);
			ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, perks);
		}

		private static RankView read(RegistryFriendlyByteBuf buf) {
			return new RankView(buf.readBoolean(), buf.readVarInt(), Figures.CODEC.decode(buf), Figures.CODEC.apply(ByteBufCodecs.list()).decode(buf),
					ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf));
		}
	}

	/** W-2: a goods of the encyclopedia: recorded or not, and where it is stocked (the hint). */
	public record EntryView(Identifier goods, GoodsItem item, boolean known, List<Component> where) {
		static final StreamCodec<RegistryFriendlyByteBuf, EntryView> CODEC = StreamCodec.ofMember(EntryView::write, EntryView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			Identifier.STREAM_CODEC.encode(buf, goods);
			GoodsItem.CODEC.encode(buf, item);
			buf.writeBoolean(known);
			ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, where);
		}

		private static EntryView read(RegistryFriendlyByteBuf buf) {
			return new EntryView(Identifier.STREAM_CODEC.decode(buf), GoodsItem.CODEC.decode(buf), buf.readBoolean(),
					ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf));
		}
	}

	/** W-2: a category of the encyclopedia (a goods group, or the goods in none). */
	public record CategoryView(Identifier id, Component name, List<EntryView> entries) {
		static final StreamCodec<RegistryFriendlyByteBuf, CategoryView> CODEC = StreamCodec.ofMember(CategoryView::write, CategoryView::read);

		public long known() {
			return entries.stream().filter(EntryView::known).count();
		}

		private void write(RegistryFriendlyByteBuf buf) {
			Identifier.STREAM_CODEC.encode(buf, id);
			ComponentSerialization.STREAM_CODEC.encode(buf, name);
			EntryView.CODEC.apply(ByteBufCodecs.list()).encode(buf, entries);
		}

		private static CategoryView read(RegistryFriendlyByteBuf buf) {
			return new CategoryView(Identifier.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
					EntryView.CODEC.apply(ByteBufCodecs.list()).decode(buf));
		}
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, NotebookS2C> CODEC = StreamCodec.ofMember(NotebookS2C::write, NotebookS2C::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeBoolean(open);
		buf.writeBoolean(reportOn);
		buf.writeBoolean(reportEnabled);
		buf.writeLong(today);
		DayView.CODEC.apply(ByteBufCodecs.list()).encode(buf, days);
		NoteView.CODEC.apply(ByteBufCodecs.list()).encode(buf, notes);
		buf.writeVarInt(staff.size());
		for (StaffS2C.View v : staff) v.write(buf);
		buf.writeBoolean(lectern);
		RankView.CODEC.encode(buf, rank);
		CategoryView.CODEC.apply(ByteBufCodecs.list()).encode(buf, encyclopedia);
		SurveyView.CODEC.encode(buf, survey);
		ByteBufCodecs.optional(CompanyS2C.View.CODEC).encode(buf, company);
	}

	private static NotebookS2C read(RegistryFriendlyByteBuf buf) {
		boolean open = buf.readBoolean();
		boolean reportOn = buf.readBoolean();
		boolean reportEnabled = buf.readBoolean();
		long today = buf.readLong();
		List<DayView> days = DayView.CODEC.apply(ByteBufCodecs.list()).decode(buf);
		List<NoteView> notes = NoteView.CODEC.apply(ByteBufCodecs.list()).decode(buf);
		int n = buf.readVarInt();
		List<StaffS2C.View> staff = new java.util.ArrayList<>(n);
		for (int i = 0; i < n; i++) staff.add(StaffS2C.View.read(buf));
		boolean lectern = buf.readBoolean();
		RankView rank = RankView.CODEC.decode(buf);
		List<CategoryView> encyclopedia = CategoryView.CODEC.apply(ByteBufCodecs.list()).decode(buf);
		return new NotebookS2C(open, reportOn, reportEnabled, today, days, notes, staff, lectern, rank, encyclopedia,
				SurveyView.CODEC.decode(buf), ByteBufCodecs.optional(CompanyS2C.View.CODEC).decode(buf));
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
