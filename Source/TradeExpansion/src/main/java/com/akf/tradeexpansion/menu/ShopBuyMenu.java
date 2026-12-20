package com.akf.tradeexpansion.menu;

import com.akf.tradeexpansion.block.ShopShelfBlockEntity;
import com.akf.tradeexpansion.registry.ModMenus;
import com.akf.tradeexpansion.shop.ShopService;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Another player's screen of a shop shelf (design AA-4, v1.29): no shelf slots (the goods stay on the shelf until
 * bought); what is for sale travels as {@code ShopBuyS2C}, sent again whenever the shelf changes. The player inventory
 * is in the menu only so that it keeps syncing to the client while the screen is open (the cash shown, the bought
 * goods): its slots are hidden and cannot be clicked.
 */
public class ShopBuyMenu extends AbstractContainerMenu {
	private final BlockPos pos;
	private final ShopShelfBlockEntity shelf;
	private final Player viewer;
	private int sentVersion = Integer.MIN_VALUE;

	/** Client side. */
	public ShopBuyMenu(int containerId, Inventory inventory, ShopMenu.OpenData data) {
		this(containerId, inventory, data, null);
	}

	/** Server side with the shelf; {@code shelf == null} on the client. */
	public ShopBuyMenu(int containerId, Inventory inventory, ShopMenu.OpenData data, ShopShelfBlockEntity shelf) {
		super(ModMenus.SHOP_BUY, containerId);
		this.pos = data.pos();
		this.shelf = shelf;
		this.viewer = inventory.player;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			addSlot(new Slot(inventory, i, -10_000, -10_000, i < Inventory.getSelectionSize() ? Slot.Section.HOTBAR : Slot.Section.INVENTORY) {
				@Override
				public boolean isActive() {
					return false;
				}

				@Override
				public boolean mayPickup(Player player) {
					return false;
				}

				@Override
				public boolean mayPlace(ItemStack stack) {
					return false;
				}
			});
		}
	}

	/** Opens the buy screen of {@code shelf} for {@code player}. */
	public static void openFor(ServerPlayer player, ShopShelfBlockEntity shelf) {
		player.openMenu(new ExtendedMenuProvider<ShopMenu.OpenData>() {
			@Override
			public ShopMenu.OpenData getScreenOpeningData(ServerPlayer p) {
				return new ShopMenu.OpenData(shelf.getBlockPos());
			}

			@Override
			public Component getDisplayName() {
				return shelf.getDisplayName();
			}

			@Override
			public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player p) {
				return new ShopBuyMenu(containerId, inventory, new ShopMenu.OpenData(shelf.getBlockPos()), shelf);
			}
		});
	}

	public BlockPos pos() {
		return pos;
	}

	/** The shelf (server side only). */
	public ShopShelfBlockEntity shelf() {
		return shelf;
	}

	/** The buy menu of the shelf at {@code pos} the player has open, or null. */
	public static ShopBuyMenu open(Player player, BlockPos pos) {
		return player.containerMenu instanceof ShopBuyMenu menu && menu.pos.equals(pos) && menu.shelf != null ? menu : null;
	}

	/** The view was sent with the shelf as it is now (after a purchase, which sends its own view). */
	public void markSent() {
		if (shelf != null) sentVersion = shelf.version();
	}

	@Override
	public void broadcastChanges() {
		super.broadcastChanges();
		if (shelf != null && shelf.version() != sentVersion && shelf.getLevel() instanceof ServerLevel level
				&& viewer instanceof ServerPlayer player && player.containerMenu == this) {
			sentVersion = shelf.version();
			ShopService.sendBuyView(level, player, shelf, null, false);
		}
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		if (shelf == null) return true;
		return !shelf.isRemoved() && Container.stillValidBlockEntity(shelf, player) && !shelf.isOwner(player);
	}
}
