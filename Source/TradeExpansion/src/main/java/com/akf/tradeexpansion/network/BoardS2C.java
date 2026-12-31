package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Latest prices of nearby markets for the bulletin board (design I).
 *
 * @param marketId the market whose screen asked
 * @param radius   the radius actually used, in blocks ({@code board.radius} of the server, times the tavern's multiplier)
 */
public record BoardS2C(long marketId, int radius, List<Entry> markets, List<News> news, List<EventNews> events, List<MoveNews> moves,
		List<FeatNews> feats, List<LotView> lots) implements CustomPacketPayload {
	public static final Type<BoardS2C> TYPE = new Type<>(TradeExpansion.id("board"));

	/**
	 * @param buy / sell price per trading unit, or -1 when not available (sold out, not bought, ...)
	 * @param buyDeal  % cheaper to buy than at the current market (or the standard price when it does not deal in it), 0 = no deal
	 * @param sellDeal % more paid than at the current market (or the standard price), 0 = no deal
	 */
	public record Good(Identifier item, int unit, long buy, long sell, int stock, boolean shortage, int buyDeal, int sellDeal) {
		static final StreamCodec<RegistryFriendlyByteBuf, Good> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, Good::item,
				ByteBufCodecs.VAR_INT, Good::unit,
				ByteBufCodecs.VAR_LONG, Good::buy,
				ByteBufCodecs.VAR_LONG, Good::sell,
				ByteBufCodecs.VAR_INT, Good::stock,
				ByteBufCodecs.BOOL, Good::shortage,
				ByteBufCodecs.VAR_INT, Good::buyDeal,
				ByteBufCodecs.VAR_INT, Good::sellDeal,
				Good::new);
	}

	/**
	 * @param title  "name (level)" (C-4)
	 * @param dx / dz offset of the market center from the current market's center
	 * @param center  the market center (v0.34: for map waypoints)
	 * @param trends  P (v0.46): the market's trends
	 * @param route   C-5 / C-6 (v1.06): the trade route between this market and the current one, if any
	 */
	public record Entry(long id, Component title, int dx, int dz, net.minecraft.core.BlockPos center, List<Good> goods,
			List<MarketSnapshotS2C.TrendView> trends, java.util.Optional<RouteView> route) {
		static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, Entry::id,
				ComponentSerialization.STREAM_CODEC, Entry::title,
				ByteBufCodecs.VAR_INT, Entry::dx,
				ByteBufCodecs.VAR_INT, Entry::dz,
				net.minecraft.core.BlockPos.STREAM_CODEC, Entry::center,
				Good.CODEC.apply(ByteBufCodecs.list()), Entry::goods,
				MarketSnapshotS2C.TrendView.CODEC.apply(ByteBufCodecs.list()), Entry::trends,
				ByteBufCodecs.optional(RouteView.CODEC), Entry::route,
				Entry::new);
	}

	/**
	 * C-5 / C-6 (v1.06): a trade route with the current market.
	 *
	 * @param rail     a railway (else a road of signposts)
	 * @param percent  the least share of price changes passed along it, in %
	 * @param daysLeft railway: days until it is gone without another run (-1 for a road)
	 * @param fading   railway: weakening already (no run for route.railFadeDays)
	 */
	public record RouteView(boolean rail, int percent, int daysLeft, boolean fading) {
		static final StreamCodec<RegistryFriendlyByteBuf, RouteView> CODEC = StreamCodec.composite(
				ByteBufCodecs.BOOL, RouteView::rail,
				ByteBufCodecs.VAR_INT, RouteView::percent,
				ByteBufCodecs.VAR_INT, RouteView::daysLeft,
				ByteBufCodecs.BOOL, RouteView::fading,
				RouteView::new);
	}

	/**
	 * O-5 (v0.46): a running rival campaign.
	 *
	 * @param market   name of the center market
	 * @param marketId the center market (to open it on the board when it is listed)
	 * @param dx / dz  offset of the center market from the current market, 0 / 0 when it is the current market
	 * @param daysLeft days after today (0 = ends today)
	 * @param felt     prices of the current market are moved by it
	 */
	public record News(Identifier guild, boolean buying, Identifier item, Component market, long marketId, int dx, int dz, int daysLeft,
			boolean felt) {
		static final StreamCodec<RegistryFriendlyByteBuf, News> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, News::guild,
				ByteBufCodecs.BOOL, News::buying,
				Identifier.STREAM_CODEC, News::item,
				ComponentSerialization.STREAM_CODEC, News::market,
				ByteBufCodecs.VAR_LONG, News::marketId,
				ByteBufCodecs.VAR_INT, News::dx,
				ByteBufCodecs.VAR_INT, News::dz,
				ByteBufCodecs.VAR_INT, News::daysLeft,
				ByteBufCodecs.BOOL, News::felt,
				News::new);
	}

	/**
	 * V-5: a market event, running or forecast (starting tomorrow).
	 *
	 * @param items      icons: the items of its first goods (at most 3)
	 * @param goods      names of its goods ("小麦・パンなど")
	 * @param multiplier the multiplier of B at the center at full strength
	 * @param marketId   the center market (to open it on the board when it is listed)
	 * @param dx / dz    offset of the center from the current market, 0 / 0 when it is the current market
	 * @param daysLeft   days after today (0 = ends today); for a forecast its length in days
	 * @param felt       prices of the current market are (or will be) moved by it
	 */
	public record EventNews(Identifier event, boolean raises, boolean forecast, List<Identifier> items, Component goods, double multiplier,
			Component market, long marketId, int dx, int dz, int daysLeft, boolean felt) {
		static final StreamCodec<RegistryFriendlyByteBuf, EventNews> CODEC = new StreamCodec<>() {
			@Override
			public EventNews decode(RegistryFriendlyByteBuf buf) {
				return new EventNews(Identifier.STREAM_CODEC.decode(buf), buf.readBoolean(), buf.readBoolean(),
						Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
						buf.readDouble(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarLong(), buf.readVarInt(), buf.readVarInt(),
						buf.readVarInt(), buf.readBoolean());
			}

			@Override
			public void encode(RegistryFriendlyByteBuf buf, EventNews n) {
				Identifier.STREAM_CODEC.encode(buf, n.event());
				buf.writeBoolean(n.raises());
				buf.writeBoolean(n.forecast());
				Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, n.items());
				ComponentSerialization.STREAM_CODEC.encode(buf, n.goods());
				buf.writeDouble(n.multiplier());
				ComponentSerialization.STREAM_CODEC.encode(buf, n.market());
				buf.writeVarLong(n.marketId());
				buf.writeVarInt(n.dx());
				buf.writeVarInt(n.dz());
				buf.writeVarInt(n.daysLeft());
				buf.writeBoolean(n.felt());
			}
		};
	}

	/**
	 * Z-2 (v1.25): a named resident moved between two markets near the current one.
	 *
	 * @param name    the resident's name
	 * @param from    name of the market it left
	 * @param to      name of the market it moved to
	 * @param toId    the market it moved to (to open it on the board when it is listed)
	 * @param dx / dz offset of the market it moved to from the current market, 0 / 0 when it is the current market
	 * @param daysAgo days before today (0 = today)
	 */
	public record MoveNews(Component name, Component from, Component to, long toId, int dx, int dz, int daysAgo) {
		static final StreamCodec<RegistryFriendlyByteBuf, MoveNews> CODEC = StreamCodec.composite(
				ComponentSerialization.STREAM_CODEC, MoveNews::name,
				ComponentSerialization.STREAM_CODEC, MoveNews::from,
				ComponentSerialization.STREAM_CODEC, MoveNews::to,
				ByteBufCodecs.VAR_LONG, MoveNews::toId,
				ByteBufCodecs.VAR_INT, MoveNews::dx,
				ByteBufCodecs.VAR_INT, MoveNews::dz,
				ByteBufCodecs.VAR_INT, MoveNews::daysAgo,
				MoveNews::new);
	}

	/** The board without the feats of players (as before v1.35). */
	public BoardS2C(long marketId, int radius, List<Entry> markets, List<News> news, List<EventNews> events, List<MoveNews> moves) {
		this(marketId, radius, markets, news, events, moves, List.of(), List.of());
	}

	/** The board without auctions (as before v1.59). */
	public BoardS2C(long marketId, int radius, List<Entry> markets, List<News> news, List<EventNews> events, List<MoveNews> moves,
			List<FeatNews> feats) {
		this(marketId, radius, markets, news, events, moves, feats, List.of());
	}

	/**
	 * AE (v1.59): a lot up for auction at a market around (or its result, for a few days after it ended).
	 *
	 * @param marketId   the market of the lot
	 * @param item       the item
	 * @param name       its name (an enchanted book: "修繕の本")
	 * @param market     the market's name
	 * @param dx / dz    offset of the market from the current one, 0 / 0 when it is the current market
	 * @param bid        the highest bid (the opening bid while nobody bid)
	 * @param nextBid    the least next bid
	 * @param leader     {@link #NOBODY}, {@link #YOU}, {@link #PLAYER} or {@link #GUILD}
	 * @param leaderName the leading player's name (empty when not a player)
	 * @param guild      the rival guild bidding against the players
	 * @param daysLeft   mornings before the last one (0 = ends next morning); after it ended: days ago
	 * @param ended      the auction is over (the leader won)
	 * @param value      v1.84: what the item is worth
	 * @param guildMin   v1.84: the guild gives up somewhere between this and {@code guildMax} (its exact limit is not sent)
	 */
	public record LotView(long marketId, net.minecraft.world.item.ItemStack item, Component name, Component market, int dx, int dz, long bid,
			long nextBid, int leader, String leaderName, Identifier guild, int daysLeft, boolean ended, long value, long guildMin, long guildMax,
			boolean waiting) {
		public static final int NOBODY = 0;
		public static final int YOU = 1;
		public static final int PLAYER = 2;
		public static final int GUILD = 3;

		static final StreamCodec<RegistryFriendlyByteBuf, LotView> CODEC = new StreamCodec<>() {
			@Override
			public LotView decode(RegistryFriendlyByteBuf buf) {
				return new LotView(buf.readVarLong(), net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
						ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(),
						buf.readVarInt(), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readUtf(), Identifier.STREAM_CODEC.decode(buf),
						buf.readVarInt(), buf.readBoolean(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readBoolean());
			}

			@Override
			public void encode(RegistryFriendlyByteBuf buf, LotView v) {
				buf.writeVarLong(v.marketId());
				net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, v.item());
				ComponentSerialization.STREAM_CODEC.encode(buf, v.name());
				ComponentSerialization.STREAM_CODEC.encode(buf, v.market());
				buf.writeVarInt(v.dx());
				buf.writeVarInt(v.dz());
				buf.writeVarLong(v.bid());
				buf.writeVarLong(v.nextBid());
				buf.writeVarInt(v.leader());
				buf.writeUtf(v.leaderName());
				Identifier.STREAM_CODEC.encode(buf, v.guild());
				buf.writeVarInt(v.daysLeft());
				buf.writeBoolean(v.ended());
				buf.writeVarLong(v.value());
				buf.writeVarLong(v.guildMin());
				buf.writeVarLong(v.guildMax());
				buf.writeBoolean(v.waiting());
			}
		};
	}

	/**
	 * AB-5 (v1.35): one feat of a player for a market around (found its village, defended it from a raid, reported a
	 * bounty or an exploration, v1.36: filled a relief request). v1.36 also sends a market calling for relief
	 * ({@link #APPEAL}) and a rumour of a far market ({@link #RUMOR}) this way.
	 *
	 * @param kind      {@code Feat.Kind} ordinal, {@link #APPEAL} or {@link #RUMOR}
	 * @param player    the player's name (empty for an appeal or a rumour)
	 * @param structure BOUNTY / EXPLORE: the structure's name; RELIEF: the goods' name; SURVEY: the new land; APPEAL: the goods wanted; RUMOR:
	 *                  the goods said to be dear there; else empty
	 * @param market    the market's name (empty for a rumour: the village is not named)
	 * @param marketId  the market's id (-1 for a rumour)
	 * @param dx        x of the market minus x of this one (a rumour: rounded)
	 * @param daysAgo   days before today (0 = today); APPEAL: days left; RUMOR: 0
	 */
	public record FeatNews(int kind, String player, Component structure, Component market, long marketId, int dx, int dz, int daysAgo) {
		/** AB-7 (v1.36): a market around calls for relief. */
		public static final int APPEAL = 100;
		/** AB-8 (v1.36): a rumour of a far market that pays well for some goods. */
		public static final int RUMOR = 101;
		/** AB-9 (v1.42): the items the collectors want most this week ({@code structure}: their names, {@code daysAgo}: days left). */
		public static final int COLLECTOR = 102;

		static final StreamCodec<RegistryFriendlyByteBuf, FeatNews> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, FeatNews::kind,
				ByteBufCodecs.STRING_UTF8, FeatNews::player,
				ComponentSerialization.STREAM_CODEC, FeatNews::structure,
				ComponentSerialization.STREAM_CODEC, FeatNews::market,
				ByteBufCodecs.VAR_LONG, FeatNews::marketId,
				ByteBufCodecs.VAR_INT, FeatNews::dx,
				ByteBufCodecs.VAR_INT, FeatNews::dz,
				ByteBufCodecs.VAR_INT, FeatNews::daysAgo,
				FeatNews::new);
	}

	/**
	 * Rows of news on the board: the auctions first (AE, v1.59), then market events, the moves of residents (Z-2), the
	 * feats of players (AB-5), then the rival campaigns.
	 */
	public int newsCount() {
		return lots.size() + events.size() + moves.size() + feats.size() + news.size();
	}

	/** AE (v1.59): the lot of news row {@code index}, or {@code null}. */
	public LotView newsLot(int index) {
		return index >= 0 && index < lots.size() ? lots.get(index) : null;
	}

	/** The center market of news row {@code index} ({@link #newsCount}), or -1. */
	public long newsMarket(int index) {
		if (index < 0) return -1;
		if (index < lots.size()) return lots.get(index).marketId();
		index -= lots.size();
		if (index < events.size()) return events.get(index).marketId();
		index -= events.size();
		if (index < moves.size()) return moves.get(index).toId();
		index -= moves.size();
		if (index < feats.size()) return feats.get(index).marketId();
		index -= feats.size();
		return index < news.size() ? news.get(index).marketId() : -1;
	}

	/** Y (v1.32): the guild of news row {@code index} when it is a rival campaign, or {@code null}. */
	public Identifier newsGuild(int index) {
		int i = index - lots.size() - events.size() - moves.size() - feats.size();
		return i >= 0 && i < news.size() ? news.get(i).guild() : null;
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, BoardS2C> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, BoardS2C::marketId,
			ByteBufCodecs.VAR_INT, BoardS2C::radius,
			Entry.CODEC.apply(ByteBufCodecs.list()), BoardS2C::markets,
			News.CODEC.apply(ByteBufCodecs.list()), BoardS2C::news,
			EventNews.CODEC.apply(ByteBufCodecs.list()), BoardS2C::events,
			MoveNews.CODEC.apply(ByteBufCodecs.list()), BoardS2C::moves,
			FeatNews.CODEC.apply(ByteBufCodecs.list()), BoardS2C::feats,
			LotView.CODEC.apply(ByteBufCodecs.list()), BoardS2C::lots,
			BoardS2C::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
