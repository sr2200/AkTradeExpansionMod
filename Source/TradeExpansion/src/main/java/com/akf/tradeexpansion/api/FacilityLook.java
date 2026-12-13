package com.akf.tradeexpansion.api;

import com.akf.tradeexpansion.development.FacilityLooks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.Optional;

/**
 * Another look for the village buildings (design N-13, v1.13): a player who holds an item this look accepts (e.g. an
 * AK Evolving Blueprints blueprint) when pressing "build" in the development tab gets the building in the item's look
 * instead of the bundled structure. The building keeps its kind, cost, materials and effects; only its blocks change.
 * <p>
 * The look is saved with the building as {@link #save the data} it returns, so the item is not needed afterwards (it is
 * not used up). Raising the building to level 2 / 3 (N-11) keeps the look. Rebuilding a destroyed one keeps it too,
 * unless the player holds another accepted item.
 * <p>
 * Register in common code ({@code ModInitializer}): the client asks {@link #accepts} to show the hint on the build
 * button. Everything else is called on the server only.
 */
public interface FacilityLook {
	/** Quick check, without side effects: the stack is an item of this look. Called on the server and the client. */
	boolean accepts(ItemStack stack);

	/**
	 * Server: why the stack cannot be used for the building {@code facilityKind} at {@code market} (e.g. the market lacks
	 * a building the look needs), or empty when it can.
	 */
	default Optional<Component> refuse(MinecraftServer server, TradeExpansionApi.MarketInfo market, Identifier facilityKind, ItemStack stack) {
		return Optional.empty();
	}

	/** Server: what to keep with the building to make the look again later, or empty when the stack does not make one. */
	Optional<CompoundTag> save(ItemStack stack);

	/**
	 * Server: the structure of the saved look, or empty when it cannot be made any more (its data was removed). It faces
	 * north like the bundled buildings: the front is the {@code z = 0} side with the door at {@code x = width / 2}. A
	 * {@code ak_trade_expansion:facility_sign} in it becomes the building's sign; without one, a sign is put up inside, at
	 * the front. Answers are kept for a while, so return the same structure for the same data.
	 */
	Optional<StructureTemplate> template(MinecraftServer server, CompoundTag data);

	/** Registers (or replaces) the look {@code id}. */
	static void register(Identifier id, FacilityLook look) {
		FacilityLooks.register(id, look);
	}
}
