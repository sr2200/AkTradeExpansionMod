package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.railway.RailClearing;
import com.akf.tradeexpansion.railway.RailWorks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;
import java.util.Optional;

/**
 * C-9 (v2.27): laying a railway from a station.
 *
 * @param open         open the screen (false: refresh it when open)
 * @param destinations where a railway can go (empty while one is being laid)
 * @param rails        rails in the container beside the station, -1 without a container
 * @param blocks       blocks for bridges in it
 * @param stakes       the player's stakes in this dimension
 * @param work         the railway the player is laying
 * @param notice       what the last request did (empty: nothing to say)
 */
public record RailWorkS2C(boolean open, Component marketName, List<Destination> destinations, int rails, int powered, int torches, int blocks, int stakes,
		Optional<Progress> work, Component notice) implements CustomPacketPayload {
	public static final Type<RailWorkS2C> TYPE = new Type<>(TradeExpansion.id("rail_work"));

	/** A market with a station block: the offset and distance to it, and about what a railway there takes. */
	public record Destination(long id, Component name, int dx, int dz, int distance, int rails, int boosters) {
		static final StreamCodec<RegistryFriendlyByteBuf, Destination> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, Destination::id,
				ComponentSerialization.STREAM_CODEC, Destination::name,
				ByteBufCodecs.VAR_INT, Destination::dx,
				ByteBufCodecs.VAR_INT, Destination::dz,
				ByteBufCodecs.VAR_INT, Destination::distance,
				ByteBufCodecs.VAR_INT, Destination::rails,
				ByteBufCodecs.VAR_INT, Destination::boosters,
				Destination::new);
	}

	public record Progress(Component destination, RailWorks.State state, int laid, int total, BlockPos at, RailClearing.Allowed allowed) {
		static final StreamCodec<RegistryFriendlyByteBuf, Progress> CODEC = StreamCodec.composite(
				ComponentSerialization.STREAM_CODEC, Progress::destination,
				ByteBufCodecs.idMapper(i -> RailWorks.State.values()[Math.floorMod(i, RailWorks.State.values().length)], RailWorks.State::ordinal), Progress::state,
				ByteBufCodecs.VAR_INT, Progress::laid,
				ByteBufCodecs.VAR_INT, Progress::total,
				BlockPos.STREAM_CODEC, Progress::at,
				RailClearing.Allowed.STREAM_CODEC, Progress::allowed,
				Progress::new);
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, RailWorkS2C> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, RailWorkS2C::open,
			ComponentSerialization.STREAM_CODEC, RailWorkS2C::marketName,
			Destination.CODEC.apply(ByteBufCodecs.list()), RailWorkS2C::destinations,
			ByteBufCodecs.VAR_INT, RailWorkS2C::rails,
			ByteBufCodecs.VAR_INT, RailWorkS2C::powered,
			ByteBufCodecs.VAR_INT, RailWorkS2C::torches,
			ByteBufCodecs.VAR_INT, RailWorkS2C::blocks,
			ByteBufCodecs.VAR_INT, RailWorkS2C::stakes,
			ByteBufCodecs.optional(Progress.CODEC), RailWorkS2C::work,
			ComponentSerialization.STREAM_CODEC, RailWorkS2C::notice,
			RailWorkS2C::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
