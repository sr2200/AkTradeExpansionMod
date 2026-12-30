package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.TargetHistory;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * AB-2 (v2.06): the structures the adventure requests and the bought maps pointed to, and when
 * ({@code ak_trade_expansion:adventure_targets}). Each place is kept once, with the last time.
 */
public final class TargetData extends SavedData {
	private record Target(String dimension, Identifier structure, int x, int z, long time) {
		static final Codec<Target> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("dimension").forGetter(Target::dimension),
				Identifier.CODEC.fieldOf("structure").forGetter(Target::structure),
				Codec.INT.fieldOf("x").forGetter(Target::x),
				Codec.INT.fieldOf("z").forGetter(Target::z),
				Codec.LONG.fieldOf("time").forGetter(Target::time)
		).apply(i, Target::new));

		boolean of(String dimension, Identifier structure) {
			return this.dimension.equals(dimension) && this.structure.equals(structure);
		}
	}

	public static final Codec<TargetData> CODEC = Target.CODEC.listOf().optionalFieldOf("targets", List.of()).codec()
			.xmap(TargetData::new, data -> List.copyOf(data.targets));

	public static final SavedDataType<TargetData> TYPE = new SavedDataType<>(TradeExpansion.id("adventure_targets"), TargetData::new, CODEC, null);

	private final List<Target> targets = new ArrayList<>();

	private TargetData() {
	}

	private TargetData(List<Target> targets) {
		this.targets.addAll(targets);
	}

	public static TargetData get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	/** The earlier targets of {@code structure} in {@code dimension}. */
	public List<TargetHistory.Place> history(Identifier dimension, Identifier structure) {
		return targets.stream().filter(t -> t.of(dimension.toString(), structure))
				.map(t -> new TargetHistory.Place(t.x(), t.z(), t.time())).toList();
	}

	/** Notes that a request or a bought map points to {@code pos} since {@code now}. */
	public void add(Identifier dimension, Identifier structure, BlockPos pos, long now) {
		String d = dimension.toString();
		targets.removeIf(t -> t.of(d, structure) && t.x() == pos.getX() && t.z() == pos.getZ());
		targets.add(new Target(d, structure, pos.getX(), pos.getZ(), now));
		setDirty();
	}
}
