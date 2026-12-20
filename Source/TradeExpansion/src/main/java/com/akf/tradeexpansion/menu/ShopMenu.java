package com.akf.tradeexpansion.menu;

import com.akf.tradeexpansion.block.ShopShelfBlockEntity;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.registry.ModMenus;
import com.akf.tradeexpansion.shop.ShopService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The shop shelf's screen (design AA-3): its nine goods slots and the player inventory. Prices, the market prices and
 * the takings travel as {@code ShopS2C}, sent again whenever the shelf changes.
 */
public class ShopMenu extends AbstractContainerMenu {
	/** Slot positions (the client screen draws around them). */
	public static final int GRID_X = 62;
	public static final int GRID_Y = 20;
	public static final int INVENTORY_X = 8;
	public static final int INVENTORY_Y = 96;

	public record OpenData(BlockPos pos) {
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenData> STREAM_CODEC =
				BlockPos.STREAM_CODEC.<RegistryFriendlyByteBuf>cast().map(OpenData::new, OpenData::pos);
	}

	private final BlockPos pos;
	private final ShopShelfBlockEntity shelf;
	private final Container goods;
	private final Player viewer;
	private int sentVersion = Integer.MIN_VALUE;

	/** Client side. */
	public ShopMenu(int containerId, Inventory inventory, OpenData data) {
		this(containerId, inventory, data, null);
	}

	/** Server side with the shelf; {@code shelf == null} on the client. */
	public ShopMenu(int containerId, Inventory inventory, OpenData data, ShopShelfBlockEntity shelf) {
		super(ModMenus.SHOP, containerId);
		this.pos = data.pos();
		this.shelf = shelf;
		this.viewer = inventory.player;
		this.goods = shelf != null ? shelf.container() : new SimpleContainer(ShopShelfBlockEntity.SLOTS);
		for (int i = 0; i < ShopShelfBlockEntity.SLOTS; i++) {
			addSlot(new Slot(goods, i, GRID_X + (i % 3) * 18, GRID_Y + (i / 3) * 18, Slot.Section.CONTAINER) {
				@Override
				public boolean mayPlace(ItemStack stack) {
					return !(stack.getItem() instanceof CoinItem); // coins are money, not goods (E-1)
				}
			});
		}
		addStandardInventorySlots(inventory, INVENTORY_X, INVENTORY_Y);
	}

	public BlockPos pos() {
		return pos;
	}

	/** The shelf (server side only). */
	public ShopShelfBlockEntity shelf() {
		return shelf;
	}

	/** The menu of the shelf at {@code pos} the player has open, or null. */
	public static ShopMenu open(Player player, BlockPos pos) {
		return player.containerMenu instanceof ShopMenu menu && menu.pos.equals(pos) && menu.shelf != null ? menu : null;
	}

	@Override
	public void broadcastChanges() {
		super.broadcastChanges();
		// AA-3: a new view whenever the shelf changed (goods put in or taken out, prices, sales).
		if (shelf != null && shelf.version() != sentVersion && shelf.getLevel() instanceof ServerLevel level
				&& viewer instanceof ServerPlayer player && player.containerMenu == this) {
			ShopService.prepare(level, shelf); // may change prices (and the version) of newly stocked goods
			sentVersion = shelf.version();
			ShopService.sendView(level, player, shelf);
		}
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = slots.get(index);
		if (!slot.hasItem()) return ItemStack.EMPTY;
		ItemStack stack = slot.getItem();
		ItemStack copy = stack.copy();
		int shelfSlots = ShopShelfBlockEntity.SLOTS;
		if (index < shelfSlots) {
			if (!moveItemStackTo(stack, shelfSlots, slots.size(), true)) return ItemStack.EMPTY;
		} else if (!moveItemStackTo(stack, 0, shelfSlots, false)) {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
		else slot.setChanged();
		return copy;
	}

	@Override
	public boolean stillValid(Player player) {
		if (shelf == null) return true;
		return !shelf.isRemoved() && goods.stillValid(player);
	}
}
