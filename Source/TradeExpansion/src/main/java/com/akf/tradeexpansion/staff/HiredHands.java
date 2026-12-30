package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.block.MarketStallBlock;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.development.SiteFinder;
import com.akf.tradeexpansion.entity.HiredHandEntity;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Employees as villagers at their home market (design Q-6, v0.83, {@code staff.showEmployees}). Every few seconds each
 * employee that should be seen there (a clerk; a carrier at home; not one that quit) gets a {@link HiredHandEntity} near
 * the market's center when that place is loaded, and villagers no longer wanted go away (a carrier that left on a
 * trip, a dismissed employee). The villagers are not saved: a loaded chunk gets them again.
 */
public final class HiredHands {
	/** Employee id → its villager (only while it exists). */
	private static final Map<Integer, HiredHandEntity> SHOWN = new HashMap<>();
	/** v1.12: employee id → the place its owner chose when its villager was placed ({@code null} = the automatic place). */
	private static final Map<Integer, BlockPos> PLACED_FOR = new HashMap<>();
	/** Distance from the market's center of the ring the villagers stand on, and the height searched for a floor. */
	private static final int RING = 4;
	private static final int SEARCH_UP = 3;
	private static final int SEARCH_DOWN = 5;
	/** v2.09: how far under the feet a room is looked for (a roof within SEARCH_UP has its floor by then), and the blocks kept free on every side of a stall. */
	private static final int ROOM_BELOW = 5;
	private static final int STALL_ROOM = 2;
	/** v2.09: how far over the feet a ceiling is looked for. */
	private static final int CEILING = 6;

	private HiredHands() {
	}

	/** Should employee {@code e} stand at its home market now? */
	static boolean shouldShow(Employee e) {
		TradeExpansionConfig.Staff c = TradeExpansionConfig.get().staff;
		if (!c.enabled || !c.showEmployees || e.quit() || e.hidden) return false; // v1.12: hidden by its owner
		return e.role == Employee.Role.CLERK || e.phase == Employee.Phase.HOME;
	}

	/** {@code hand} is the villager placed for its employee and still wanted (it removes itself otherwise). */
	public static boolean wanted(HiredHandEntity hand) {
		return SHOWN.get(hand.employeeId()) == hand;
	}

	/** Places and removes the villagers (from the staff update, every few seconds). */
	public static void update(MinecraftServer server, MarketRegistry registry) {
		Map<Integer, Employee> byId = new HashMap<>();
		for (Employee e : registry.employees()) byId.put(e.id, e);
		// Villagers no longer wanted (or gone with their chunk) are forgotten.
		for (Iterator<Map.Entry<Integer, HiredHandEntity>> it = SHOWN.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Integer, HiredHandEntity> entry = it.next();
			HiredHandEntity hand = entry.getValue();
			Employee e = byId.get(entry.getKey());
			if (hand.isRemoved()) {
				it.remove();
				PLACED_FOR.remove(entry.getKey());
			} else if (e == null || !shouldShow(e) || registry.get(e.home) == null) {
				if (e != null && inUse(server, hand)) continue; // its owner is looking at the staff tab it opened: a little later
				it.remove();
				PLACED_FOR.remove(entry.getKey());
				hand.discard();
			} else {
				hand.setCustomName(name(e)); // the goods may have changed
				// v1.12: its owner chose another place, or its place was blocked / is free again
				if (!java.util.Objects.equals(PLACED_FOR.get(e.id), e.stand) || e.stand != null && placeChanged(registry, e, hand)) move(server, registry, e, hand);
			}
		}
		for (Employee e : registry.employees()) {
			if (SHOWN.containsKey(e.id) || !shouldShow(e)) continue;
			Market home = registry.get(e.home);
			if (home == null) continue;
			ServerLevel level = server.getLevel(home.dimension());
			if (level == null || !level.isPositionEntityTicking(home.center())) continue;
			BlockPos pos = place(level, home, e);
			if (pos == null) continue;
			HiredHandEntity hand = ModEntities.HIRED_HAND.create(level, EntitySpawnReason.TRIGGERED);
			if (hand == null) continue;
			hand.bind(e.id, home.id(), e.owner, e.role.ordinal()); // carrier 0, clerk 1, explorer 2 (v1.61)
			hand.setCustomName(name(e));
			hand.setCustomNameVisible(true);
			float yaw = (float) Math.toDegrees(Math.atan2(home.center().getX() - (pos.getX() + 0.5), (pos.getZ() + 0.5) - home.center().getZ()));
			hand.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0f);
			hand.setYHeadRot(yaw);
			SHOWN.put(e.id, hand); // before adding: its first tick asks wanted()
			PLACED_FOR.put(e.id, e.stand);
			if (!level.addFreshEntity(hand)) {
				SHOWN.remove(e.id);
				PLACED_FOR.remove(e.id);
			}
		}
	}

	/**
	 * v1.12: where employee {@code e} stands at {@code home}: the place its owner chose while one can still stand there,
	 * otherwise the automatic place on the ring.
	 */
	private static BlockPos place(ServerLevel level, Market home, Employee e) {
		if (e.stand != null && level.isLoaded(e.stand) && standable(level, e.stand)) return e.stand;
		return standingPlace(level, home.center(), e.id);
	}

	/** v1.12: an employee with a chosen place should now stand elsewhere (the place was blocked, or is free again). */
	private static boolean placeChanged(MarketRegistry registry, Employee e, HiredHandEntity hand) {
		if (!(hand.level() instanceof ServerLevel level) || !level.isLoaded(e.stand)) return false;
		boolean there = hand.blockPosition().equals(e.stand);
		return there != standable(level, e.stand);
	}

	/** v1.12: moves an employee's villager to its (new) place, facing the market's center. */
	private static void move(MinecraftServer server, MarketRegistry registry, Employee e, HiredHandEntity hand) {
		Market home = registry.get(e.home);
		if (home == null || !(hand.level() instanceof ServerLevel level)) return;
		BlockPos pos = place(level, home, e);
		PLACED_FOR.put(e.id, e.stand);
		if (pos == null) return;
		float yaw = (float) Math.toDegrees(Math.atan2(home.center().getX() - (pos.getX() + 0.5), (pos.getZ() + 0.5) - home.center().getZ()));
		hand.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0f);
		hand.setYHeadRot(yaw);
	}

	/**
	 * v1.12: an employee hired at {@code market} may be told to stand at {@code pos}: in the market's dimension, within
	 * {@code market.levelRadius} of its center (horizontally), on a sturdy floor with two free blocks, not in water.
	 */
	public static boolean canStand(net.minecraft.world.level.Level level, Market market, BlockPos pos) {
		if (!(level instanceof ServerLevel server) || !level.dimension().equals(market.dimension())) return false;
		double dx = pos.getX() + 0.5 - (market.center().getX() + 0.5);
		double dz = pos.getZ() + 0.5 - (market.center().getZ() + 0.5);
		int radius = TradeExpansionConfig.get().market.levelRadius;
		if (dx * dx + dz * dz > (double) radius * radius) return false;
		return standable(server, pos);
	}

	/** Some player has the trade screen open that was opened by talking to {@code hand}. */
	private static boolean inUse(MinecraftServer server, HiredHandEntity hand) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.containerMenu instanceof MarketMenu menu && menu.marketId() == hand.marketId() && menu.stallPos().equals(hand.blockPosition())) {
				return true;
			}
		}
		return false;
	}

	/** "Alex's carrier Hanna (iron ingot)" (AF-9: with its name). */
	static Component name(Employee e) {
		return Component.translatable("entity.ak_trade_expansion.hired_hand.name", e.ownerName, StaffService.roleName(e.role), StaffService.itemName(e.goods),
				StaffService.personName(e));
	}

	/**
	 * Where employee {@code id} stands: on a ring around {@code center} (each employee at its own angle, then the next
	 * ones), on a sturdy floor with two free blocks above, not in water. v2.09: natural ground in the open first, then any
	 * floor in the open about as high as the center, both away from the stalls; otherwise any place, as before. v2.10: not
	 * where or right beside where another employee stands, unless there is no other place.
	 * {@code null} when there is no such place.
	 */
	static BlockPos standingPlace(ServerLevel level, BlockPos center, int id) {
		BlockPos pos = standingPlace(level, center, id, p -> level.getBlockState(p.below()).is(SiteFinder.GROUND) && free(level, p, id) && inTheOpen(level, p));
		if (pos == null) pos = standingPlace(level, center, id, p -> Math.abs(p.getY() - center.getY()) <= 1 && free(level, p, id) && inTheOpen(level, p));
		if (pos == null) pos = standingPlace(level, center, id, p -> free(level, p, id));
		return pos != null ? pos : standingPlace(level, center, id, p -> true);
	}

	/** v2.10: no other employee than {@code id} stands at {@code pos} or on a block next to it. */
	private static boolean free(ServerLevel level, BlockPos pos, int id) {
		for (Map.Entry<Integer, HiredHandEntity> entry : SHOWN.entrySet()) {
			HiredHandEntity hand = entry.getValue();
			if (entry.getKey() == id || hand.isRemoved() || hand.level() != level) continue;
			BlockPos there = hand.blockPosition();
			if (Math.abs(there.getX() - pos.getX()) <= 1 && Math.abs(there.getZ() - pos.getZ()) <= 1 && Math.abs(there.getY() - pos.getY()) <= 2) return false;
		}
		return true;
	}

	/** v2.09: not in a building or on its roof (nothing but leaves close above, no room below), and not right beside a stall. */
	private static boolean inTheOpen(ServerLevel level, BlockPos pos) {
		for (int up = 2; up <= CEILING; up++) { // not the sky: the Nether has none
			BlockPos p = pos.above(up);
			BlockState state = level.getBlockState(p);
			if (!state.is(BlockTags.LEAVES) && !state.getCollisionShape(level, p).isEmpty()) return false;
		}
		int air = 0;
		for (int down = 2; down <= ROOM_BELOW; down++) {
			BlockPos p = pos.below(down);
			boolean empty = level.getBlockState(p).getCollisionShape(level, p).isEmpty();
			if (!empty && air >= 2) return false; // a floor, room to stand over it and then the block stood on: a roof
			air = empty ? air + 1 : 0;
		}
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-STALL_ROOM, -1, -STALL_ROOM), pos.offset(STALL_ROOM, 1, STALL_ROOM))) {
			if (level.getBlockState(p).getBlock() instanceof MarketStallBlock) return false;
		}
		return true;
	}

	private static BlockPos standingPlace(ServerLevel level, BlockPos center, int id, Predicate<BlockPos> wanted) {
		int start = Math.floorMod(id * 3, 8);
		for (int radius = RING; radius <= RING + 2; radius++) {
			for (int k = 0; k < 8; k++) {
				double angle = Math.PI * 2 * ((start + k) % 8) / 8.0;
				int x = center.getX() + (int) Math.round(Math.cos(angle) * radius);
				int z = center.getZ() + (int) Math.round(Math.sin(angle) * radius);
				for (int dy = SEARCH_UP; dy >= -SEARCH_DOWN; dy--) {
					BlockPos pos = new BlockPos(x, center.getY() + dy, z);
					if (standable(level, pos) && wanted.test(pos)) return pos;
				}
			}
		}
		return null;
	}

	private static boolean standable(ServerLevel level, BlockPos pos) {
		BlockPos below = pos.below();
		BlockState floor = level.getBlockState(below);
		if (!floor.isFaceSturdy(level, below, Direction.UP)) return false;
		for (BlockPos p : new BlockPos[] {pos, pos.above()}) {
			BlockState state = level.getBlockState(p);
			if (!state.getCollisionShape(level, p).isEmpty() || !state.getFluidState().isEmpty()) return false;
		}
		return true;
	}

	/** Removes every villager (the server stops). */
	public static void clear() {
		SHOWN.clear();
		PLACED_FOR.clear();
	}
}
