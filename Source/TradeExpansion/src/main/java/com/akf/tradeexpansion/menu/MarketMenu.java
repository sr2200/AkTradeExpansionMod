package com.akf.tradeexpansion.menu;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import com.akf.tradeexpansion.entity.TraderEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Container of the trade screen: the player inventory plus one sell slot (A-4 操作2). Items put into the sell slot
 * are sold before the inventory and go back to the player when the screen closes. The market data travels as
 * {@code MarketSnapshotS2C} packets.
 */
public class MarketMenu extends AbstractContainerMenu {
	/**
	 * Layout of the screen on the client (A-4, v0.33): set by the client to fit the window when the menu is created. The
	 * server keeps the default; slot coordinates are only used for drawing and clicks on the client.
	 */
	public static volatile java.util.function.Supplier<MarketLayout> clientLayout = () -> MarketLayout.DEFAULT;

	/**
	 * Sent to the client when the menu opens (Extended Menu Type).
	 *
	 * @param traderId entity id of the trader NPC the screen was opened from (A-5), or {@code -1} for a stall
	 * @param tab      tab to show first (N-4, v0.38: a facility's sign opens its tab), empty for the buy tab
	 */
	public record OpenData(long marketId, BlockPos stallPos, int traderId, String tab) {
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenData> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, OpenData::marketId,
				BlockPos.STREAM_CODEC, OpenData::stallPos,
				ByteBufCodecs.VAR_INT, OpenData::traderId,
				ByteBufCodecs.STRING_UTF8, OpenData::tab,
				OpenData::new);

		public OpenData(long marketId, BlockPos stallPos) {
			this(marketId, stallPos, -1, "");
		}

		public OpenData(long marketId, BlockPos stallPos, int traderId) {
			this(marketId, stallPos, traderId, "");
		}
	}

	/**
	 * v0.83: {@code traderId} of a screen opened by talking to an employee at its home market (Q-6): the screen stays valid
	 * near {@code stallPos} (where it stood), also after a carrier left on a trip.
	 */
	public static final int HIRED_HAND = -2;

	private final long marketId;
	private final BlockPos stallPos;
	private final int traderId;
	private final String initialTab;
	private final SimpleContainer sellSlot = new SimpleContainer(1);
	private final int sellSlotIndex;
	private MarketLayout layout;

	public MarketMenu(int containerId, Inventory inventory, OpenData data) {
		super(ModMenus.MARKET, containerId);
		this.marketId = data.marketId();
		this.stallPos = data.stallPos();
		this.traderId = data.traderId();
		this.initialTab = data.tab();
		this.layout = inventory.player.level().isClientSide() ? clientLayout.get() : MarketLayout.DEFAULT;
		this.sellSlotIndex = slots.size();
		addSlot(new Slot(sellSlot, 0, layout.sellSlotX(), layout.sellSlotY(), Slot.Section.CONTAINER) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				// Coins are money, not goods (E-1). The emerald coin is not a CoinItem, so it can be sold from here (E-5).
				return !(stack.getItem() instanceof CoinItem);
			}
		});
		addStandardInventorySlots(inventory, layout.inventoryX(), layout.inventoryY());
	}

	/** Screen size and slot positions (A-4, v0.33). */
	public MarketLayout layout() {
		return layout;
	}

	/**
	 * A-4 (v0.77, client): moves the sell slot and the player inventory to {@code fitted} when the trade screen is made
	 * smaller for a smaller window. Only the client looks at slot positions.
	 */
	public void relayout(MarketLayout fitted) {
		int invDx = fitted.inventoryX() - layout.inventoryX(), invDy = fitted.inventoryY() - layout.inventoryY();
		int sellDx = fitted.sellSlotX() - layout.sellSlotX(), sellDy = fitted.sellSlotY() - layout.sellSlotY();
		for (int i = 0; i < slots.size(); i++) {
			Slot slot = slots.get(i);
			boolean sell = i == sellSlotIndex;
			com.akf.tradeexpansion.mixin.SlotAccessor moved = (com.akf.tradeexpansion.mixin.SlotAccessor) slot;
			moved.tradeExpansion$setX(slot.x + (sell ? sellDx : invDx));
			moved.tradeExpansion$setY(slot.y + (sell ? sellDy : invDy));
		}
		layout = fitted;
	}

	public long marketId() {
		return marketId;
	}

	/**
	 * A-4 (v0.77): the player's trade screen still shows market {@code marketId}, which no longer exists
	 * ({@code market == null}, deleted with {@code market delete}): the request gets {@code MARKET_GONE}, not {@code INVALID_REQUEST}.
	 */
	public static boolean gone(Player player, long marketId, Object market) {
		return market == null && player.containerMenu instanceof MarketMenu menu && menu.marketId() == marketId;
	}

	/** The trade screen the player has open, if it shows {@code market}; otherwise (or when {@code market} is null) null. */
	public static MarketMenu open(Player player, com.akf.tradeexpansion.market.Market market) {
		return market != null && player.containerMenu instanceof MarketMenu menu
				&& menu.marketId() == market.id() ? menu : null;
	}

	/** The player is in creative mode and {@code trade.allowCreative} is off: requests that change things are refused. */
	public static boolean creativeBlocked(Player player) {
		return player.isCreative() && !TradeExpansionConfig.get().trade.allowCreative;
	}

	/** The checks every request of the trade screen makes first, in this order ({@link #access}). */
	public enum Access {
		OK, MARKET_GONE, INVALID_REQUEST, TOO_FAR, CREATIVE_NOT_ALLOWED;

		/** The result code of a refusal ({@code SUCCESS} for {@link #OK}). */
		public com.akf.tradeexpansion.trade.TradeResult result() {
			return switch (this) {
				case OK -> com.akf.tradeexpansion.trade.TradeResult.SUCCESS;
				case MARKET_GONE -> com.akf.tradeexpansion.trade.TradeResult.MARKET_GONE;
				case INVALID_REQUEST -> com.akf.tradeexpansion.trade.TradeResult.INVALID_REQUEST;
				case TOO_FAR -> com.akf.tradeexpansion.trade.TradeResult.TOO_FAR;
				case CREATIVE_NOT_ALLOWED -> com.akf.tradeexpansion.trade.TradeResult.CREATIVE_NOT_ALLOWED;
			};
		}
	}

	/**
	 * F-2: the shared checks of a request from the trade screen. The market was deleted while the screen was open
	 * ({@link #gone}); the screen is not that market's or the request's own values are bad ({@code valid} false); the
	 * player walked away ({@link #stillValid}); creative mode is not allowed ({@link #creativeBlocked}).
	 *
	 * @param market the market of {@code marketId} (null when there is none)
	 * @param valid  the request's own values are in range
	 */
	public static Access access(Player player, long marketId, com.akf.tradeexpansion.market.Market market, boolean valid) {
		if (gone(player, marketId, market)) return Access.MARKET_GONE;
		MarketMenu menu = open(player, market);
		if (menu == null || !valid) return Access.INVALID_REQUEST;
		if (!menu.stillValid(player)) return Access.TOO_FAR;
		if (creativeBlocked(player)) return Access.CREATIVE_NOT_ALLOWED;
		return Access.OK;
	}

	public BlockPos stallPos() {
		return stallPos;
	}

	/** N-4: tab key to open first, empty for the default. */
	public String initialTab() {
		return initialTab;
	}

	/** The sell slot container (A-4 操作2), used before the inventory when selling. */
	public Container sellSlot() {
		return sellSlot;
	}

	public ItemStack sellSlotItem() {
		return sellSlot.getItem(0);
	}

	/** Shift-click moves between the sell slot and the inventory. */
	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = slots.get(index);
		if (!slot.hasItem()) return ItemStack.EMPTY;
		ItemStack stack = slot.getItem();
		ItemStack copy = stack.copy();
		if (index == sellSlotIndex) {
			if (!moveItemStackTo(stack, sellSlotIndex + 1, slots.size(), true)) return ItemStack.EMPTY;
		} else if (!slots.get(sellSlotIndex).mayPlace(stack) || !moveItemStackTo(stack, sellSlotIndex, sellSlotIndex + 1, false)) {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
		else slot.setChanged();
		return copy;
	}

	/** Items left in the sell slot go back to the player (dropped if the inventory is full). */
	@Override
	public void removed(Player player) {
		super.removed(player);
		clearContainer(player, sellSlot);
	}

	/** Closes automatically when the stall (or trader, A-5) is gone or the player walks away (A-3, F-2). */
	@Override
	public boolean stillValid(Player player) {
		double max = TradeExpansionConfig.get().trade.maxDistance;
		if (traderId == HIRED_HAND) return player.distanceToSqr(Vec3.atCenterOf(stallPos)) <= max * max;
		if (traderId >= 0) {
			Entity trader = player.level().getEntity(traderId);
			return trader instanceof TraderEntity && trader.isAlive() && player.distanceToSqr(trader) <= max * max;
		}
		// N-4: a facility's sign opens the screen like a stall.
		return (player.level().getBlockState(stallPos).is(ModBlocks.MARKET_STALL) || player.level().getBlockState(stallPos).is(ModBlocks.FACILITY_SIGN))
				&& player.distanceToSqr(Vec3.atCenterOf(stallPos)) <= max * max;
	}
}
