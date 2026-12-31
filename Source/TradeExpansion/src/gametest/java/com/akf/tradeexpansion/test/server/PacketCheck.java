package com.akf.tradeexpansion.test.server;

import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * The packets of the mod really can be written and read (F-2). The mock players of the server tests get packet objects
 * that nothing encodes, so a field added to only one of {@code write} and {@code read} would show up only in a real
 * client: each packet is written, read back and written again here, and must give the same bytes with none left over.
 */
final class PacketCheck {
	/** Simple class names of the packets checked in this run. */
	static final Set<String> SEEN = new TreeSet<>();

	private PacketCheck() {
	}

	static boolean ours(CustomPacketPayload payload) {
		return payload.type().id().getNamespace().equals("ak_trade_expansion");
	}

	static void roundTrip(RegistryAccess registries, CustomPacketPayload payload) {
		String name = payload.getClass().getSimpleName();
		StreamCodec<RegistryFriendlyByteBuf, CustomPacketPayload> codec = codec(payload);
		RegistryFriendlyByteBuf first = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
		RegistryFriendlyByteBuf second = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
		try {
			codec.encode(first, payload);
			byte[] bytes = ByteBufUtil.getBytes(first);
			CustomPacketPayload read;
			try {
				read = codec.decode(first);
			} catch (RuntimeException e) {
				throw new AutotestCheck.Failed(name + " cannot be read back: " + e + " (" + payload + ")");
			}
			AutotestCheck.that(first.readableBytes() == 0, "%s: %d of %d bytes are not read", name, first.readableBytes(), bytes.length);
			codec.encode(second, read);
			AutotestCheck.that(java.util.Arrays.equals(bytes, ByteBufUtil.getBytes(second)), "%s changes when read back: %s -> %s", name, payload, read);
			SEEN.add(name);
		} finally {
			first.release();
			second.release();
		}
	}

	@SuppressWarnings("unchecked")
	private static StreamCodec<RegistryFriendlyByteBuf, CustomPacketPayload> codec(CustomPacketPayload payload) {
		try {
			return (StreamCodec<RegistryFriendlyByteBuf, CustomPacketPayload>) payload.getClass().getField("CODEC").get(null);
		} catch (ReflectiveOperationException e) {
			throw new AutotestCheck.Failed(payload.getClass().getSimpleName() + " has no public CODEC");
		}
	}

	/** A packet with a different value in every field, so that two fields read in the wrong order show. */
	static CustomPacketPayload sample(Class<? extends CustomPacketPayload> type) throws ReflectiveOperationException {
		int[] next = {1};
		return (CustomPacketPayload) record(type, next);
	}

	private static Object record(Class<?> type, int[] next) throws ReflectiveOperationException {
		RecordComponent[] components = type.getRecordComponents();
		Class<?>[] types = new Class<?>[components.length];
		Object[] values = new Object[components.length];
		for (int i = 0; i < components.length; i++) {
			types[i] = components[i].getType();
			values[i] = value(components[i].getGenericType(), next);
		}
		var constructor = type.getDeclaredConstructor(types);
		constructor.setAccessible(true);
		return constructor.newInstance(values);
	}

	private static Object value(Type generic, int[] next) throws ReflectiveOperationException {
		int n = next[0]++;
		if (generic instanceof ParameterizedType p) {
			Object inner = value(p.getActualTypeArguments()[0], next);
			if (p.getRawType() == Optional.class) return Optional.of(inner);
			if (p.getRawType() == List.class) return List.of(inner, value(p.getActualTypeArguments()[0], next));
		}
		if (generic instanceof Class<?> type) {
			if (type == int.class || type == Integer.class) return n;
			if (type == long.class || type == Long.class) return 1000L + n;
			if (type == double.class || type == Double.class) return n + 0.5;
			if (type == boolean.class || type == Boolean.class) return n % 2 == 1;
			if (type == String.class) return "text" + n;
			if (type == Identifier.class) return Identifier.fromNamespaceAndPath("ak_trade_expansion", "sample" + n);
			if (type == BlockPos.class) return new BlockPos(n, n + 1, n + 2);
			if (type.isEnum()) return type.getEnumConstants()[type.getEnumConstants().length - 1];
			if (type.isRecord()) return record(type, next);
		}
		throw new AutotestCheck.Failed("no sample value for " + generic);
	}
}
