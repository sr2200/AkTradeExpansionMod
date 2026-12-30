package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * The player's company, and the shares of the trade at the market whose screen is open (design AF-6, F-2). Sent when a
 * market screen opens, while its company page is shown and after each action.
 *
 * @param enabled {@code company.enabled}: off, only the funds can be taken back
 * @param action  what this answers ({@code LIST}: nothing to say)
 * @param amount  copper moved by the action
 * @param company the player's company, if any
 * @param shares  who trades at this market, the largest share first
 */
public record CompanyS2C(long marketId, boolean enabled, CompanyRequestC2S.Action action, TradeResult result, long amount, Terms terms,
		Optional<View> company, List<Share> shares) implements CustomPacketPayload {
	public static final Type<CompanyS2C> TYPE = new Type<>(TradeExpansion.id("company"));

	/**
	 * What the player may do here.
	 *
	 * @param place      a branch can be at this market at all
	 * @param reputation the player's reputation here is enough
	 * @param rank       the player's merchant's rank is enough to found a company
	 * @param minLevel   the reputation level asked for
	 * @param branchCost what the next branch costs
	 */
	public record Terms(boolean place, boolean reputation, boolean rank, int minLevel, long foundingCost, long branchCost, long moveCost, long upkeep,
			int branchesPerStaff) {
		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(place);
			buf.writeBoolean(reputation);
			buf.writeBoolean(rank);
			buf.writeVarInt(minLevel);
			buf.writeVarLong(foundingCost);
			buf.writeVarLong(branchCost);
			buf.writeVarLong(moveCost);
			buf.writeVarLong(upkeep);
			buf.writeVarInt(branchesPerStaff);
		}

		private static Terms read(RegistryFriendlyByteBuf buf) {
			return new Terms(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readVarLong(), buf.readVarLong(),
					buf.readVarLong(), buf.readVarLong(), buf.readVarInt());
		}
	}

	/**
	 * A company as its owner sees it (also on the notebook's staff page).
	 *
	 * @param crest      a banner, or empty
	 * @param limit      branches allowed, the headquarters included
	 * @param extraStaff employees allowed more for its branches
	 * @param upkeep     copper a day for the branches that are open
	 * @param match      the match offered or going on
	 */
	public record View(String name, ItemStack crest, long funds, int limit, int extraStaff, long upkeep, List<BranchView> branches,
			Optional<MatchView> match) {
		public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.ofMember(View::write, View::read);

		public Optional<BranchView> branch(long market) {
			return branches.stream().filter(b -> b.market() == market).findFirst();
		}

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(name);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, crest);
			buf.writeVarLong(funds);
			buf.writeVarInt(limit);
			buf.writeVarInt(extraStaff);
			buf.writeVarLong(upkeep);
			BranchView.CODEC.apply(ByteBufCodecs.list()).encode(buf, branches);
			ByteBufCodecs.optional(MatchView.CODEC).encode(buf, match);
		}

		private static View read(RegistryFriendlyByteBuf buf) {
			return new View(buf.readUtf(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readVarLong(), buf.readVarInt(), buf.readVarInt(),
					buf.readVarLong(), BranchView.CODEC.apply(ByteBufCodecs.list()).decode(buf), ByteBufCodecs.optional(MatchView.CODEC).decode(buf));
		}
	}

	/**
	 * @param permille the share in 1/1000
	 * @param points   trade points now
	 * @param today    points made today, of at most {@code cap}
	 * @param missing  points missing for the next tier (0: the top one)
	 */
	public record BranchView(long market, Component name, boolean headquarters, boolean closed, int permille, int tier, long points, long today, long cap,
			long missing) {
		static final StreamCodec<RegistryFriendlyByteBuf, BranchView> CODEC = StreamCodec.ofMember(BranchView::write, BranchView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarLong(market);
			ComponentSerialization.STREAM_CODEC.encode(buf, name);
			buf.writeBoolean(headquarters);
			buf.writeBoolean(closed);
			buf.writeVarInt(permille);
			buf.writeVarInt(tier);
			buf.writeVarLong(points);
			buf.writeVarLong(today);
			buf.writeVarLong(cap);
			buf.writeVarLong(missing);
		}

		private static BranchView read(RegistryFriendlyByteBuf buf) {
			return new BranchView(buf.readVarLong(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(),
					buf.readVarInt(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong());
		}
	}

	/**
	 * AF-5: a guild's challenge or the match against it.
	 *
	 * @param accepted  the match is going on (else it is an offer)
	 * @param goal      copper to be sold to win
	 * @param score     sold so far, less what was bought of the guild's goods (may be negative)
	 * @param rival     what the guild has sold so far
	 * @param days      days the match lasts
	 * @param daysLeft  to answer, or of the match
	 * @param goods     the goods that count at that market, the best sellers first
	 */
	public record MatchView(Identifier guild, long market, Component marketName, boolean accepted, long goal, long fee, long score, long rival, int days,
			int daysLeft, List<MatchGood> goods) {
		static final StreamCodec<RegistryFriendlyByteBuf, MatchView> CODEC = StreamCodec.ofMember(MatchView::write, MatchView::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeIdentifier(guild);
			buf.writeVarLong(market);
			ComponentSerialization.STREAM_CODEC.encode(buf, marketName);
			buf.writeBoolean(accepted);
			buf.writeVarLong(goal);
			buf.writeVarLong(fee);
			buf.writeVarLong(score);
			buf.writeVarLong(rival);
			buf.writeVarInt(days);
			buf.writeVarInt(daysLeft);
			MatchGood.CODEC.apply(ByteBufCodecs.list()).encode(buf, goods);
		}

		private static MatchView read(RegistryFriendlyByteBuf buf) {
			return new MatchView(buf.readIdentifier(), buf.readVarLong(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readBoolean(), buf.readVarLong(),
					buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt(),
					MatchGood.CODEC.apply(ByteBufCodecs.list()).decode(buf));
		}
	}

	/** @param price what the market pays for the next one now (0: it takes no more for the moment) */
	public record MatchGood(ItemStack stack, long price) {
		static final StreamCodec<RegistryFriendlyByteBuf, MatchGood> CODEC = StreamCodec.composite(ItemStack.OPTIONAL_STREAM_CODEC, MatchGood::stack,
				ByteBufCodecs.VAR_LONG, MatchGood::price, MatchGood::new);
	}

	/**
	 * A line of the ranking at this market.
	 *
	 * @param guild  a rival guild ({@code null}: a player's company, or the other merchants together)
	 * @param own    the player's own company
	 * @param player a player's company
	 */
	public record Share(Optional<Identifier> guild, Component name, ItemStack crest, boolean own, boolean player, int permille, long points) {
		static final StreamCodec<RegistryFriendlyByteBuf, Share> CODEC = StreamCodec.ofMember(Share::write, Share::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeOptional(guild, Identifier.STREAM_CODEC);
			ComponentSerialization.STREAM_CODEC.encode(buf, name);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, crest);
			buf.writeBoolean(own);
			buf.writeBoolean(player);
			buf.writeVarInt(permille);
			buf.writeVarLong(points);
		}

		private static Share read(RegistryFriendlyByteBuf buf) {
			return new Share(buf.readOptional(Identifier.STREAM_CODEC), ComponentSerialization.STREAM_CODEC.decode(buf), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
					buf.readBoolean(), buf.readBoolean(), buf.readVarInt(), buf.readVarLong());
		}
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, CompanyS2C> CODEC = StreamCodec.ofMember(CompanyS2C::write, CompanyS2C::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarLong(marketId);
		buf.writeBoolean(enabled);
		buf.writeEnum(action);
		TradeResult.STREAM_CODEC.encode(buf, result);
		buf.writeVarLong(amount);
		terms.write(buf);
		ByteBufCodecs.optional(View.CODEC).encode(buf, company);
		Share.CODEC.apply(ByteBufCodecs.list()).encode(buf, shares);
	}

	private static CompanyS2C read(RegistryFriendlyByteBuf buf) {
		return new CompanyS2C(buf.readVarLong(), buf.readBoolean(), buf.readEnum(CompanyRequestC2S.Action.class), TradeResult.STREAM_CODEC.decode(buf),
				buf.readVarLong(), Terms.read(buf), ByteBufCodecs.optional(View.CODEC).decode(buf), Share.CODEC.apply(ByteBufCodecs.list()).decode(buf));
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
