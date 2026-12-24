package com.akf.tradeexpansion.trade;

import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.api.ItemValuation;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Main-inventory helpers shared by the server (trade) and the client (preview / max quantity).
 * The optional {@code extra} container is the sell slot of the trade screen (A-4 操作2); it is used before the inventory.
 */
public final class InventoryUtil {
	private InventoryUtil() {
	}

	/**
	 * Which stacks count as a good (D-2): the item with exactly {@code patch} (empty = plain items only), and with
	 * {@code acceptDamaged} also plain items whose only difference is damage (A-4 reduced-price buying).
	 * With a {@code valuation} (S-7, v0.93) also the stacks it prices, except those that {@code others} (the market's
	 * other goods) match: those are sold as that goods. With {@code only} (v1.63) a stack counts only when it passes it
	 * too (AB-10: a relic found at the request's ruin).
	 */
	public record Match(Item item, DataComponentPatch patch, boolean acceptDamaged, ItemValuation valuation, List<Match> others,
			java.util.function.Predicate<ItemStack> only) {
		public Match {
			others = others == null ? List.of() : List.copyOf(others);
		}

		public Match(Item item, DataComponentPatch patch, boolean acceptDamaged, ItemValuation valuation, List<Match> others) {
			this(item, patch, acceptDamaged, valuation, others, null);
		}

		public Match(Item item, DataComponentPatch patch, boolean acceptDamaged) {
			this(item, patch, acceptDamaged, null, List.of());
		}

		public static Match plain(Item item) {
			return new Match(item, DataComponentPatch.EMPTY, false);
		}

		/** This match with the market's other goods that come first (S-7); unchanged without a valuation. */
		public Match withOthers(List<Match> others) {
			return valuation == null ? this : new Match(item, patch, acceptDamaged, valuation, others, only);
		}

		/** Price ratio of one item of {@code stack}: 1 exact, &lt; 1 damaged (A-4), the valuation's (S-7), or -1 if it does not count. */
		public double ratio(ItemStack stack) {
			if (only != null && !stack.isEmpty() && !only.test(stack)) return -1;
			if (exact(stack)) return 1.0;
			double damaged = damagedRatio(stack);
			if (damaged >= 0) return damaged;
			if (valuation == null || stack.isEmpty()) return -1;
			for (Match other : others) {
				if (other.exact(stack) || other.damagedRatio(stack) >= 0) return -1;
			}
			return ItemValuations.ratio(valuation, stack);
		}

		/** The stack counts as this good. */
		public boolean accepts(ItemStack stack) {
			return ratio(stack) >= 0;
		}

		public boolean exact(ItemStack stack) {
			return stack.is(item) && withoutProvenance(stack.getComponentsPatch()).equals(patch) && (only == null || only.test(stack));
		}

		/** Remaining durability ratio of a damaged-only stack, or -1 if it does not qualify. */
		public double damagedRatio(ItemStack stack) {
			if (only != null && !only.test(stack)) return -1;
			if (!acceptDamaged || !patch.isEmpty() || !stack.is(item) || !stack.isDamageableItem()) return -1;
			DataComponentPatch p = withoutProvenance(stack.getComponentsPatch());
			if (p.isEmpty() || !p.forget(t -> t == DataComponents.DAMAGE).isEmpty()) return -1;
			return Math.max(0, 1.0 - stack.getDamageValue() / (double) stack.getMaxDamage());
		}
	}

	/** AB-19 (v1.60): where a find came from does not make it another good. */
	static DataComponentPatch withoutProvenance(DataComponentPatch patch) {
		return patch.isEmpty() ? patch : patch.forget(t -> t == com.akf.tradeexpansion.registry.ModDataComponents.PROVENANCE);
	}

	public static int countPlain(Player player, Item item) {
		return count(player, Match.plain(item), null);
	}

	public static void removePlain(Player player, Item item, int qty) {
		remove(player, Match.plain(item), null, qty);
	}

	/** @param skipHotbar leave out the 9 hotbar slots ("sell all", A-4 v0.32) */
	private static List<ItemStack> stacks(Player player, Container extra, boolean skipHotbar) {
		List<ItemStack> list = new ArrayList<>();
		if (extra != null) {
			for (int i = 0; i < extra.getContainerSize(); i++) list.add(extra.getItem(i));
		}
		Inventory inventory = player.getInventory();
		for (int slot = skipHotbar ? Inventory.getSelectionSize() : 0; slot < Inventory.INVENTORY_SIZE; slot++) list.add(inventory.getItem(slot));
		return list;
	}

	/** Exact matches plus (if accepted) damaged-only items. */
	public static int count(Player player, Match match, Container extra) {
		return count(player, match, extra, false);
	}

	public static int count(Player player, Match match, Container extra, boolean skipHotbar) {
		int count = 0;
		for (ItemStack stack : stacks(player, extra, skipHotbar)) {
			if (match.accepts(stack)) count += stack.getCount();
		}
		return count;
	}

	/** One entry per item in selling order, with its price ratio (1.0 = exact). */
	private record Unit(ItemStack stack, double ratio) {
	}

	/** Every item by ratio, highest first (stable): valued S-7 (ratio > 1), then exact (1.0), then damaged A-4 (< 1). */
	private static List<Unit> sellOrder(Player player, Match match, Container extra, boolean skipHotbar) {
		List<Unit> exact = new ArrayList<>();
		List<Unit> rest = new ArrayList<>();
		for (ItemStack stack : stacks(player, extra, skipHotbar)) {
			if (match.exact(stack)) {
				for (int i = 0; i < stack.getCount(); i++) exact.add(new Unit(stack, 1.0));
			} else {
				double ratio = match.ratio(stack);
				if (ratio >= 0) for (int i = 0; i < stack.getCount(); i++) rest.add(new Unit(stack, ratio));
			}
		}
		exact.addAll(rest);
		// Best price first (stable): valued items (S-7, ratio > 1) before exact ones, damaged ones (ratio < 1) after.
		exact.sort(Comparator.comparingDouble(Unit::ratio).reversed());
		return exact;
	}

	/** Price ratios of the first {@code qty} items that would be sold, or {@code null} if there are fewer. */
	public static double[] sellRatios(Player player, Match match, Container extra, int qty) {
		return sellRatios(player, match, extra, qty, false);
	}

	public static double[] sellRatios(Player player, Match match, Container extra, int qty, boolean skipHotbar) {
		List<Unit> order = sellOrder(player, match, extra, skipHotbar);
		if (order.size() < qty) return null;
		double[] ratios = new double[qty];
		for (int i = 0; i < qty; i++) ratios[i] = order.get(i).ratio();
		return ratios;
	}

	/** AB-19 (v1.60): the stacks of the first {@code qty} items that would be sold, one entry per item (fewer if there are fewer). */
	public static List<ItemStack> soldStacks(Player player, Match match, Container extra, int qty, boolean skipHotbar) {
		List<Unit> order = sellOrder(player, match, extra, skipHotbar);
		List<ItemStack> stacks = new ArrayList<>();
		for (int i = 0; i < qty && i < order.size(); i++) stacks.add(order.get(i).stack());
		return stacks;
	}

	/** Removes {@code qty} items in selling order (exact first, then the best damaged ones). */
	public static void remove(Player player, Match match, Container extra, int qty) {
		remove(player, match, extra, qty, false);
	}

	public static void remove(Player player, Match match, Container extra, int qty, boolean skipHotbar) {
		List<Unit> order = sellOrder(player, match, extra, skipHotbar);
		for (int i = 0; i < qty && i < order.size(); i++) order.get(i).stack().shrink(1);
		player.getInventory().setChanged();
		if (extra != null) extra.setChanged();
	}

	public static int freeSpaceFor(Player player, Item item) {
		return freeSpaceFor(player, item, true);
	}

	/** @param coinSlotsFree count coin slots as empty (cash payments collect the coins first; card payments do not, E-8) */
	public static int freeSpaceFor(Player player, Item item, boolean coinSlotsFree) {
		return freeSpaceFor(player, Match.plain(item), coinSlotsFree);
	}

	/**
	 * How many items of {@code match} (with its components) fit in the main inventory. Coin slots count as empty because
	 * the coins are collected before the goods are handed over (E-3).
	 */
	public static int freeSpaceFor(Player player, Match match, boolean coinSlotsFree) {
		Inventory inventory = player.getInventory();
		int maxStack = new ItemStack(match.item()).getMaxStackSize();
		int space = 0;
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.isEmpty() || (coinSlotsFree && stack.getItem() instanceof CoinItem)) {
				space += maxStack;
			} else if (match.exact(stack)) {
				space += Math.max(0, maxStack - stack.getCount());
			}
		}
		return space;
	}

	public static void give(Player player, Item item, int qty) {
		give(player, Match.plain(item), qty);
	}

	/** Gives {@code qty} items with the good's components; what does not fit is dropped. */
	public static void give(Player player, Match match, int qty) {
		Inventory inventory = player.getInventory();
		int maxStack = new ItemStack(match.item()).getMaxStackSize();
		int remaining = qty;
		while (remaining > 0) {
			int n = Math.min(remaining, maxStack);
			inventory.placeItemBackInInventory(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.wrapAsHolder(match.item()), n, match.patch()), Prediction.SERVER_ONLY);
			remaining -= n;
		}
		inventory.setChanged();
	}
}
