package com.akf.tradeexpansion.registry;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.freight.Waybill;
import com.akf.tradeexpansion.lottery.LotteryTicket;
import com.akf.tradeexpansion.quest.Cargo;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

/** Item data of the wallet, the bank card (design E-6 / E-8), the cargo crate (J-2) and the waybill (C-7). */
public final class ModDataComponents {
	/** Copper held by a wallet. */
	public static final DataComponentType<Long> WALLET_BALANCE = register("wallet_balance",
			DataComponentType.<Long>builder().persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG).build());

	/** Owner of a bank card; only the card with the account's current number works (re-issue invalidates old cards). */
	public record CardOwner(UUID uuid, String name, int number) {
		public static final Codec<CardOwner> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("uuid").forGetter(CardOwner::uuid),
				Codec.STRING.fieldOf("name").forGetter(CardOwner::name),
				Codec.INT.fieldOf("number").forGetter(CardOwner::number)
		).apply(i, CardOwner::new));
		public static final StreamCodec<ByteBuf, CardOwner> STREAM_CODEC = StreamCodec.composite(
				UUIDUtil.STREAM_CODEC, CardOwner::uuid,
				ByteBufCodecs.STRING_UTF8, CardOwner::name,
				ByteBufCodecs.VAR_INT, CardOwner::number,
				CardOwner::new);
	}

	public static final DataComponentType<CardOwner> CARD_OWNER = register("card_owner",
			DataComponentType.<CardOwner>builder().persistent(CardOwner.CODEC).networkSynchronized(CardOwner.STREAM_CODEC).build());

	/** J-2 (v0.35): what a cargo crate carries, and where to. */
	public static final DataComponentType<Cargo> CARGO = register("cargo",
			DataComponentType.<Cargo>builder().persistent(Cargo.CODEC).networkSynchronized(Cargo.STREAM_CODEC).build());

	/** AB-19 (v1.60): where a find from a ruin came from. */
	public static final DataComponentType<com.akf.tradeexpansion.adventure.Provenance> PROVENANCE = register("provenance",
			DataComponentType.<com.akf.tradeexpansion.adventure.Provenance>builder().persistent(com.akf.tradeexpansion.adventure.Provenance.CODEC)
					.networkSynchronized(com.akf.tradeexpansion.adventure.Provenance.STREAM_CODEC).build());

	/** C-7: whose a waybill is and where its cart sells. */
	public static final DataComponentType<Waybill> WAYBILL = register("waybill",
			DataComponentType.<Waybill>builder().persistent(Waybill.CODEC)
					.networkSynchronized(Waybill.STREAM_CODEC).build());

	/** X-2: the round and numbers of a lottery ticket. */
	public static final DataComponentType<LotteryTicket> LOTTERY_TICKET = register("lottery_ticket",
			DataComponentType.<LotteryTicket>builder().persistent(LotteryTicket.CODEC)
					.networkSynchronized(LotteryTicket.STREAM_CODEC).build());

	private ModDataComponents() {
	}

	private static <T> DataComponentType<T> register(String name, DataComponentType<T> type) {
		return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, TradeExpansion.id(name), type);
	}

	public static void init() {
	}
}
