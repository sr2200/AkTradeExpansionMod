package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.ProvenanceMath;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.registry.ModDataComponents;
import com.akf.tradeexpansion.trade.InventoryUtil;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * AB-19 (v1.60): the provenance of finds. A relic (the item tag {@code ak_trade_expansion:relics}) from the chest, vault
 * or suspicious block of a structure gets where it was found ({@link Provenance}); sold far from there it brings
 * {@code adventure.provenancePerThousand} more for each 1,000 blocks, at most {@code provenanceMax} times the price
 * (paid on top of the sale, which the screen previews without it). Items bought or made never have one.
 * <p>
 * v1.82: off by default, since finds with different records do not stack. While it is off, the records already on items
 * are removed from what players carry and from the containers they open ({@link #clear}).
 */
public final class ProvenanceService {
	private static final int CLEAR_INTERVAL = 10;

	private ProvenanceService() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (config().provenance || server.getTickCount() % CLEAR_INTERVAL != 0) return;
			for (ServerPlayer player : server.getPlayerList().getPlayers()) clear(player);
		});
	}

	/** v1.82: removes the records from the items {@code player} carries and from the container on their screen, so that they stack. */
	public static void clear(ServerPlayer player) {
		Container inventory = player.getInventory();
		boolean changed = false;
		for (int i = 0; i < inventory.getContainerSize(); i++) changed |= clear(inventory.getItem(i));
		if (changed) inventory.setChanged();
		clear(player.containerMenu.getCarried());
		for (Slot slot : player.containerMenu.slots) {
			if (clear(slot.getItem())) slot.setChanged();
		}
	}

	private static boolean clear(ItemStack stack) {
		return !stack.isEmpty() && stack.remove(ModDataComponents.PROVENANCE) != null;
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	/** The loot of table {@code path} (namespace minecraft) was rolled: marks its relics with the structure at its origin. */
	public static void mark(String path, LootContext context, List<ItemStack> drops) {
		if (!config().provenance || !(path.startsWith("chests/") || path.startsWith("archaeology/"))) return;
		if (drops.stream().noneMatch(s -> s.is(GoodsGroups.RELIC_ITEMS))) return;
		ServerLevel level = context.getLevel();
		if (level == null || !level.getServer().isSameThread()) return; // not while chunks generate
		Vec3 origin = context.getOptional(LootContextParams.ORIGIN);
		if (origin == null) return;
		Provenance provenance = at(level, BlockPos.containing(origin));
		if (provenance == null) return;
		for (ItemStack stack : drops) {
			if (stack.is(GoodsGroups.RELIC_ITEMS)) stack.set(ModDataComponents.PROVENANCE, provenance);
		}
	}

	/** The provenance of a find at {@code pos}: the structure with a piece there, or {@code null} outside every structure. */
	public static Provenance at(ServerLevel level, BlockPos pos) {
		StructureStart start = level.structureManager().getStructureWithPieceAt(pos, h -> true);
		if (start == null || start.getStructure() == null || start.getPieces().isEmpty()) return null;
		Identifier site = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
		if (site == null) return null;
		return new Provenance(site, AdventureService.day(MarketClock.now(level)), level.dimension(), pos.getX(), pos.getZ());
	}

	/** The price multiplier of {@code provenance} sold at {@code market}. */
	public static double multiplier(Provenance provenance, Market market) {
		TradeExpansionConfig.Adventure config = config();
		if (!config.provenance || provenance == null) return 1.0;
		double distance = provenance.distanceTo(market.dimension(), market.center().getX(), market.center().getZ());
		return ProvenanceMath.multiplier(distance, config.provenancePerThousand, config.provenanceMax);
	}

	/**
	 * The extra for the finds among the first {@code itemCount} items a sale of {@code total} takes (call before the
	 * items are taken): each find brings the average price of an item times (its multiplier − 1).
	 */
	public static long extra(ServerPlayer player, Market market, InventoryUtil.Match match, Container sellSlot, int itemCount, long total,
			boolean skipHotbar) {
		if (!config().provenance || itemCount <= 0 || total <= 0) return 0;
		double unitPrice = total / (double) itemCount;
		long extra = 0;
		for (ItemStack stack : InventoryUtil.soldStacks(player, match, sellSlot, itemCount, skipHotbar)) {
			Provenance provenance = stack.get(ModDataComponents.PROVENANCE);
			if (provenance != null) extra += ProvenanceMath.extra(unitPrice, multiplier(provenance, market), 1);
		}
		return extra;
	}

	/** Tells the player the extra paid for the finds. */
	public static void tell(ServerPlayer player, long extra) {
		if (extra <= 0) return;
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.provenance.extra", CoinItem.formatCopper(extra))
				.withStyle(ChatFormatting.GOLD));
	}
}
