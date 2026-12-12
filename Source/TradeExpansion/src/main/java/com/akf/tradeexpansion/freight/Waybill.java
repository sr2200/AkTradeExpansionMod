package com.akf.tradeexpansion.freight;

import com.akf.tradeexpansion.registry.ModDataComponents;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;
import java.util.UUID;

/**
 * What a signed waybill says (design C-7): whose it is (the proceeds go to their bank account) and, optionally, the
 * market where the cart sells its goods. A blank waybill has no component.
 *
 * @param destination market id, or {@link #NONE} (the cart only delivers cargo crates)
 */
public record Waybill(UUID owner, String ownerName, long destination, Optional<Component> destinationName) {
	public static final long NONE = -1;

	public static final Codec<Waybill> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Waybill::owner),
			Codec.STRING.fieldOf("owner_name").forGetter(Waybill::ownerName),
			Codec.LONG.optionalFieldOf("destination", NONE).forGetter(Waybill::destination),
			ComponentSerialization.CODEC.optionalFieldOf("destination_name").forGetter(Waybill::destinationName)
	).apply(i, Waybill::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, Waybill> STREAM_CODEC = StreamCodec.composite(
			UUIDUtil.STREAM_CODEC, Waybill::owner,
			net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8, Waybill::ownerName,
			net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, Waybill::destination,
			ComponentSerialization.OPTIONAL_STREAM_CODEC, Waybill::destinationName,
			Waybill::new);

	public static Waybill signed(UUID owner, String ownerName) {
		return new Waybill(owner, ownerName, NONE, Optional.empty());
	}

	public boolean hasDestination() {
		return destination != NONE;
	}

	public Waybill withDestination(long market, Component name) {
		return new Waybill(owner, ownerName, market, Optional.of(name));
	}

	public Waybill withoutDestination() {
		return new Waybill(owner, ownerName, NONE, Optional.empty());
	}

	public static Waybill of(ItemStack stack) {
		return stack.isEmpty() ? null : stack.get(ModDataComponents.WAYBILL);
	}

	/** The first signed waybill in the container (the cart's chest), or {@code null}. */
	public static Waybill find(Container container) {
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			Waybill waybill = of(container.getItem(slot));
			if (waybill != null) return waybill;
		}
		return null;
	}
}
