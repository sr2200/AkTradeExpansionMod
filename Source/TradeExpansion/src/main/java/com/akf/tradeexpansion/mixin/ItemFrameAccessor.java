package com.akf.tradeexpansion.mixin;

import net.minecraft.world.entity.decoration.ItemFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * AB-12 (v1.46): the museum's frames are fixed (players cannot take the exhibit out, turn it or break the frame, and a
 * fixed frame drops nothing), as a frame with {@code Fixed: 1}.
 */
@Mixin(value = ItemFrame.class, remap = false)
public interface ItemFrameAccessor {
	@Accessor("fixed")
	void tradeExpansion$setFixed(boolean fixed);

	@Accessor("fixed")
	boolean tradeExpansion$isFixed();
}
