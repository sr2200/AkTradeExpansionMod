package com.akf.tradeexpansion.block;

import com.akf.tradeexpansion.core.CoinMath;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.menu.ShopMenu;
import com.akf.tradeexpansion.registry.ModBlockEntities;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.shop.ShopListing;
import com.akf.tradeexpansion.shop.ShopService;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The shop shelf (design AA): nine slots of goods with a price each, the owner, and the takings. Villager customers
 * buy from it over time ({@link ShopService#update}). The block entity is not a {@link Container} itself, so hoppers
 * cannot take the goods or put things in.
 */
public class ShopShelfBlockEntity extends BlockEntity implements ExtendedMenuProvider<ShopMenu.OpenData> {
	public static final int SLOTS = 9;
	/** Update interval while loaded (ticks): the customers' purchases are worked out lazily, this only keeps them flowing. */
	public static final int TICK_INTERVAL = 600;

	private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
	private final ShopListing[] listings = new ShopListing[SLOTS];
	private final Container container = new ShelfContainer();
	private UUID owner;
	private String ownerName = "";
	/** Takings waiting to be collected (copper, after the fee). */
	private long till;
	/** Market clock time of the last update; -1 = not yet. */
	private long lastUpdate = -1;
	/** Sold since the owner last opened the shelf (AA-2: told when they open it). */
	private long unseenItems;
	private long unseenTakings;
	/** Bumped on every change: open screens resend their view (not saved). */
	private int version;

	public ShopShelfBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.SHOP_SHELF, pos, state);
		for (int i = 0; i < SLOTS; i++) listings[i] = new ShopListing();
	}

	public Container container() {
		return container;
	}

	public ShopListing listing(int slot) {
		return listings[slot];
	}

	public UUID owner() {
		return owner;
	}

	public String ownerName() {
		return ownerName;
	}

	public boolean isOwner(Player player) {
		return owner != null && owner.equals(player.getUUID());
	}

	public void setOwner(Player player) {
		setOwner(player.getUUID(), player.getPlainTextName());
	}

	public void setOwner(UUID id, String name) {
		owner = id;
		ownerName = name;
		changed();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
	}

	public long till() {
		return till;
	}

	public void addTill(long amount) {
		till += amount;
		changed();
	}

	/** Takes the takings out (to give them to the owner). */
	public long takeTill() {
		long amount = till;
		till = 0;
		changed();
		return amount;
	}

	public long lastUpdate() {
		return lastUpdate;
	}

	public void setLastUpdate(long time) {
		lastUpdate = time;
		setChanged();
	}

	public void addUnseen(long items, long takings) {
		unseenItems += items;
		unseenTakings += takings;
	}

	public long unseenItems() {
		return unseenItems;
	}

	public long unseenTakings() {
		return unseenTakings;
	}

	public void clearUnseen() {
		unseenItems = 0;
		unseenTakings = 0;
		setChanged();
	}

	public int version() {
		return version;
	}

	/** Saves and lets open screens know. */
	public void changed() {
		version++;
		setChanged();
	}

	public static void serverTick(Level level, BlockPos pos, BlockState state, ShopShelfBlockEntity shelf) {
		if (level instanceof ServerLevel serverLevel && (level.getGameTime() + pos.asLong()) % TICK_INTERVAL == 0) {
			ShopService.update(serverLevel, shelf, true);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		items.clear();
		ContainerHelper.loadAllItems(input, items);
		List<ShopListing> saved = input.read("listings", ShopListing.CODEC.listOf()).orElse(List.of());
		for (int i = 0; i < SLOTS; i++) listings[i] = i < saved.size() ? saved.get(i) : new ShopListing();
		owner = input.read("owner", UUIDUtil.CODEC).orElse(null);
		ownerName = input.getStringOr("owner_name", "");
		till = input.getLongOr("till", 0L);
		lastUpdate = input.getLongOr("last_update", -1L);
		unseenItems = input.getLongOr("unseen_items", 0L);
		unseenTakings = input.getLongOr("unseen_takings", 0L);
		version++;
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		ContainerHelper.saveAllItems(output, items);
		output.store("listings", ShopListing.CODEC.listOf(), new ArrayList<>(List.of(listings)));
		if (owner != null) output.store("owner", UUIDUtil.CODEC, owner);
		output.putString("owner_name", ownerName);
		output.putLong("till", till);
		output.putLong("last_update", lastUpdate);
		output.putLong("unseen_items", unseenItems);
		output.putLong("unseen_takings", unseenTakings);
	}

	/** The owner travels to the client: only the owner may break the shelf (the client predicts the breaking). */
	@Override
	public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
		CompoundTag tag = new CompoundTag();
		if (owner != null) tag.store("owner", UUIDUtil.CODEC, owner);
		tag.putString("owner_name", ownerName);
		return tag;
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	/** AA-1: the goods and the takings (as coins) drop when the shelf is broken. */
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);
		if (level == null || level.isClientSide()) return;
		Containers.dropContents(level, pos, items);
		long[] coins = CoinMath.decompose(till, CoinType.valueTable());
		for (int i = 0; i < coins.length; i++) {
			long remaining = coins[i];
			while (remaining > 0) {
				int n = (int) Math.min(remaining, 64);
				Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
						new ItemStack(ModItems.coin(CoinType.values()[i]), n));
				remaining -= n;
			}
		}
		till = 0;
	}

	@Override
	public Component getDisplayName() {
		return ownerName.isEmpty() ? Component.translatable("block.ak_trade_expansion.shop_shelf")
				: Component.translatable("container.ak_trade_expansion.shop_shelf", ownerName);
	}

	@Override
	public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
		return new ShopMenu(containerId, inventory, new ShopMenu.OpenData(worldPosition), this);
	}

	@Override
	public ShopMenu.OpenData getScreenOpeningData(ServerPlayer player) {
		return new ShopMenu.OpenData(worldPosition);
	}

	/** The goods slots, as the menu sees them. */
	private final class ShelfContainer implements Container {
		@Override
		public int getContainerSize() {
			return SLOTS;
		}

		@Override
		public boolean isEmpty() {
			return items.stream().allMatch(ItemStack::isEmpty);
		}

		@Override
		public ItemStack getItem(int slot) {
			return items.get(slot);
		}

		@Override
		public ItemStack removeItem(int slot, int count) {
			ItemStack taken = ContainerHelper.removeItem(items, slot, count);
			if (!taken.isEmpty()) setChanged();
			return taken;
		}

		@Override
		public ItemStack removeItemNoUpdate(int slot) {
			return ContainerHelper.takeItem(items, slot);
		}

		@Override
		public void setItem(int slot, ItemStack stack) {
			items.set(slot, stack);
			stack.limitSize(getMaxStackSize(stack));
			setChanged();
		}

		@Override
		public void setChanged() {
			changed();
		}

		@Override
		public boolean stillValid(Player player) {
			return Container.stillValidBlockEntity(ShopShelfBlockEntity.this, player) && isOwner(player);
		}

		@Override
		public void clearContent() {
			items.clear();
			changed();
		}
	}
}
