package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** AB-25 (v1.75): what players lost by dying in the resource worlds, lying there or kept by the recovery man. */
public final class RecoveryData extends SavedData {
	/** Claims to things lying around one player may have (the oldest is forgotten; the things stay where they are). */
	private static final int MAX_LOST = 3;

	/**
	 * The things of one death.
	 *
	 * @param kept     the recovery man has {@code items}; else they lie around {@code pos} as the item entities {@code entities}
	 * @param items    the things (while they lie there: as they were dropped)
	 * @param fee      copper to pay for them (0 when insured)
	 */
	public record Claim(long id, UUID player, ResourceKey<Level> dimension, long generation, BlockPos pos, boolean kept, List<UUID> entities,
			List<ItemStack> items, long fee) {
		static final Codec<Claim> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("id").forGetter(Claim::id),
				UUIDUtil.CODEC.fieldOf("player").forGetter(Claim::player),
				Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Claim::dimension),
				Codec.LONG.fieldOf("generation").forGetter(Claim::generation),
				BlockPos.CODEC.fieldOf("pos").forGetter(Claim::pos),
				Codec.BOOL.fieldOf("kept").forGetter(Claim::kept),
				UUIDUtil.CODEC.listOf().optionalFieldOf("entities", List.of()).forGetter(Claim::entities),
				ItemStack.CODEC.listOf().fieldOf("items").forGetter(Claim::items),
				Codec.LONG.fieldOf("fee").forGetter(Claim::fee)
		).apply(i, Claim::new));

		public int count() {
			return items.stream().mapToInt(ItemStack::getCount).sum();
		}
	}

	public static final Codec<RecoveryData> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.optionalFieldOf("next_id", 1L).forGetter(d -> d.nextId),
			Claim.CODEC.listOf().optionalFieldOf("claims", List.of()).forGetter(d -> List.copyOf(d.claims))
	).apply(i, RecoveryData::new));

	public static final SavedDataType<RecoveryData> TYPE = new SavedDataType<>(TradeExpansion.id("recoveries"), RecoveryData::new, CODEC, null);

	private long nextId = 1;
	private final List<Claim> claims = new ArrayList<>();

	public RecoveryData() {
	}

	private RecoveryData(long nextId, List<Claim> claims) {
		this.nextId = nextId;
		this.claims.addAll(claims);
	}

	public static RecoveryData get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	/** Every claim, oldest first. */
	public List<Claim> all() {
		return List.copyOf(claims);
	}

	public List<Claim> of(UUID player, boolean kept) {
		return claims.stream().filter(c -> c.player().equals(player) && c.kept() == kept).toList();
	}

	public Claim add(UUID player, ResourceKey<Level> dimension, long generation, BlockPos pos, boolean kept, List<UUID> entities, List<ItemStack> items, long fee) {
		Claim claim = new Claim(nextId++, player, dimension, generation, pos.immutable(), kept, List.copyOf(entities), List.copyOf(items), fee);
		claims.add(claim);
		if (!kept) {
			List<Claim> lost = of(player, false);
			for (int i = 0; i < lost.size() - MAX_LOST; i++) claims.remove(lost.get(i));
		}
		setDirty();
		return claim;
	}

	public void remove(long id) {
		if (claims.removeIf(c -> c.id() == id)) setDirty();
	}

	/** Forgets everything (the in-game tests). */
	public void clear() {
		claims.clear();
		setDirty();
	}
}
