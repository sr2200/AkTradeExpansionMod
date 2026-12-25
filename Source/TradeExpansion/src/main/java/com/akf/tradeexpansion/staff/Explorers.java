package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.adventure.AdventureNames;
import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.adventure.Provenance;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.ExplorerMath;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.registry.ModDataComponents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Q-7 (v1.61): the sites explorers go to ({@code staff.explorerSites}) and what an expedition brings back. The rest of
 * the explorer's work (setting out, coming back, its purse) is in {@link StaffService}.
 */
public final class Explorers {
	private Explorers() {
	}

	/** Foods an explorer does not take along (they make one ill). */
	private static final Set<Item> NOT_PROVISIONS = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO, Items.PUFFERFISH,
			Items.SUSPICIOUS_STEW, Items.CHICKEN);

	/** Foods too good for a journey: an explorer does not take them from its owner (v1.68). */
	private static final Set<Item> PRECIOUS_FOOD = Set.of(Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_CARROT, Items.CHORUS_FRUIT);

	/** Every valid entry of {@code staff.explorerSites}, in their order (the first of a site wins). */
	public static List<ExplorerMath.Site> sites() {
		List<ExplorerMath.Site> list = new ArrayList<>();
		for (String entry : TradeExpansionConfig.get().staff.explorerSites) {
			ExplorerMath.Site s = ExplorerMath.parse(entry);
			if (s != null && list.stream().noneMatch(o -> o.site().equals(s.site()))) list.add(s);
		}
		return list;
	}

	/** The site {@code id} explorers may go to, or {@code null}. */
	public static ExplorerMath.Site site(Identifier id) {
		if (id == null) return null;
		String key = id.toString();
		for (ExplorerMath.Site s : sites()) if (s.site().equals(key)) return s;
		return null;
	}

	/** The site's name ("砂漠のピラミッド"). */
	public static Component name(Identifier site) {
		return AdventureNames.structure(site);
	}

	/** The item shown for the site (a map when its icon is unknown). */
	public static Identifier icon(ExplorerMath.Site site) {
		Identifier id = site == null ? null : Identifier.tryParse(site.icon());
		return id == null ? Identifier.withDefaultNamespace("map") : id;
	}

	/** Food an explorer may buy as provisions. */
	static boolean provision(Item item) {
		return item.components().has(DataComponents.FOOD) && !NOT_PROVISIONS.contains(item);
	}

	/** v1.68: food an explorer takes from its owner: provisions that are not precious, named or otherwise special. */
	public static boolean depositable(ItemStack stack) {
		return !stack.isEmpty() && provision(stack.getItem()) && !PRECIOUS_FOOD.contains(stack.getItem()) && stack.getComponentsPatch().isEmpty();
	}

	/** v1.68: food in the player's inventory an explorer would take. */
	public static int foodHeld(Player player) {
		int n = 0;
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (depositable(stack)) n += stack.getCount();
		}
		return n;
	}

	/** v1.68: takes up to {@code max} food items from the player into {@code into}, the hotbar last. @return items taken */
	static int takeFood(Player player, List<ItemStack> into, int max) {
		Inventory inventory = player.getInventory();
		int taken = 0;
		int hotbar = Inventory.getSelectionSize();
		for (int i = 0; i < Inventory.INVENTORY_SIZE && taken < max; i++) {
			ItemStack stack = inventory.getItem((i + hotbar) % Inventory.INVENTORY_SIZE);
			if (!depositable(stack)) continue;
			ItemStack part = stack.split(Math.min(stack.getCount(), max - taken));
			taken += merge(into, List.of(part));
		}
		if (taken > 0) inventory.setChanged();
		return taken;
	}

	/** v1.68: eats {@code items} items of {@code food}, what was left first going first. */
	static void eat(List<ItemStack> food, int items) {
		for (var it = food.iterator(); it.hasNext() && items > 0; ) {
			ItemStack stack = it.next();
			int n = Math.min(items, stack.getCount());
			stack.shrink(n);
			items -= n;
			if (stack.isEmpty()) it.remove();
		}
	}

	/** v1.68: how much less {@code e} fails than a new explorer, from its successful expeditions. */
	static double skill(Employee e) {
		TradeExpansionConfig.Staff c = TradeExpansionConfig.get().staff;
		return e.role() != Employee.Role.EXPLORER ? 0 : ExplorerMath.skill(e.trips - e.lost, c.explorerSkillPerSuccess, c.explorerSkillMax);
	}

	/**
	 * Rolls the site's loot table {@code site.rolls()} times. Relics (the item tag {@code relics}) get their provenance
	 * (AB-19): the site, {@code findDay} and the {@code place} found near the market (v1.68), or without
	 * one a place {@code distance} blocks from the home market in a random direction.
	 */
	static List<ItemStack> roll(ServerLevel level, Market home, ExplorerMath.Site site, Random random, long findDay, double distance,
			ExplorerSites.Place place) {
		Identifier tableId = Identifier.tryParse(site.lootTable());
		Identifier siteId = Identifier.tryParse(site.site());
		if (tableId == null || siteId == null) return List.of();
		LootTable table = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, tableId));
		if (table == LootTable.EMPTY) return List.of();
		LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(home.center()))
				.create(LootContextParamSets.CHEST);
		List<ItemStack> found = new ArrayList<>();
		for (int i = 0; i < site.rolls(); i++) {
			for (ItemStack stack : table.getRandomItems(params, random.nextLong())) if (!stack.isEmpty()) found.add(stack);
		}
		double angle = random.nextDouble() * Math.PI * 2;
		int x = (int) Math.round(home.center().getX() + Math.cos(angle) * distance);
		int z = (int) Math.round(home.center().getZ() + Math.sin(angle) * distance);
		Provenance provenance = place == null ? new Provenance(siteId, findDay, home.dimension(), x, z)
				: new Provenance(siteId, findDay, place.dimension(), place.pos().getX(), place.pos().getZ());
		boolean marking = TradeExpansionConfig.get().adventure.provenance;
		for (ItemStack stack : found) {
			if (stack.is(GoodsGroups.RELIC_ITEMS)) {
				if (marking) stack.set(ModDataComponents.PROVENANCE, provenance);
				else stack.remove(ModDataComponents.PROVENANCE);
			}
		}
		return found;
	}

	/** The adventure day (AB-2) of a market-clock time. */
	static long day(long time) {
		return AdventureService.day(time);
	}

	/** Puts {@code stacks} into {@code into}, filling stacks of the same item first. @return items added */
	static int merge(List<ItemStack> into, List<ItemStack> stacks) {
		int items = 0;
		for (ItemStack stack : stacks) {
			ItemStack rest = stack.copy();
			items += rest.getCount();
			for (ItemStack held : into) {
				if (rest.isEmpty()) break;
				if (!ItemStack.isSameItemSameComponents(held, rest)) continue;
				int move = Math.min(rest.getCount(), held.getMaxStackSize() - held.getCount());
				if (move <= 0) continue;
				held.grow(move);
				rest.shrink(move);
			}
			if (!rest.isEmpty()) into.add(rest);
		}
		return items;
	}
}
