package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.development.FacilityKind;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AB-16 (v1.47): what a market pays more for when adventurers bring it back ("持ち帰りの得意品"). B of the goods of a
 * group is raised at markets in a certain place, for buying and selling alike (like the frontier's supplies, AB-11):
 * <ul>
 * <li>the Nether's goods (group {@code nether}) at an Overworld market with a lit Nether portal within
 * {@code adventure.haulPortalRadius} blocks of its center: {@code haulNetherMultiplier};</li>
 * <li>the relics (group {@code relics}, AB-13) at a market with a museum (AB-12): {@code haulRelicMultiplier};</li>
 * <li>the mob drops (group {@code mob_drops}) at a frontier market (AB-11): {@code haulMobMultiplier}, less than the
 * others (mobs can be hunted again and again, treasures are found once).</li>
 * </ul>
 * Whether a portal is near is looked up (point of interest) when the market is touched, at most once a day of the market
 * clock, and kept in memory only.
 */
public final class HaulDemand {
	/** Why a goods fetches more (0 = it does not); the numbers go to the client. */
	public enum Reason {
		NONE, PORTAL, MUSEUM, FRONTIER;

		public Component label() {
			return Component.translatable("screen.ak_trade_expansion.haul.reason." + name().toLowerCase(java.util.Locale.ROOT));
		}
	}

	public static final Identifier NETHER = Identifier.fromNamespaceAndPath("ak_trade_expansion", "nether");
	public static final Identifier MOB_DROPS = Identifier.fromNamespaceAndPath("ak_trade_expansion", "mob_drops");

	/** Market id to {day of the check, portal near}. */
	private static final Map<Long, long[]> PORTALS = new ConcurrentHashMap<>();

	private HaulDemand() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	/** Why {@code goodsId} fetches more at {@code market}, or {@link Reason#NONE}. */
	public static Reason reason(Market market, Identifier goodsId) {
		TradeExpansionConfig.Adventure c = config();
		if (!c.haul || goodsId == null || market.isCamp()) return Reason.NONE;
		if (c.haulNetherMultiplier > 1 && nearPortal(market) && GoodsGroups.contains(NETHER, goodsId)) return Reason.PORTAL;
		if (c.haulRelicMultiplier > 1 && market.hasFacility(FacilityKind.MUSEUM) && GoodsGroups.contains(GoodsGroups.RELICS, goodsId)) return Reason.MUSEUM;
		if (c.haulMobMultiplier > 1 && market.isFrontier() && c.frontier && GoodsGroups.contains(MOB_DROPS, goodsId)) return Reason.FRONTIER;
		return Reason.NONE;
	}

	/** Multiplier of B of {@code goodsId} at {@code market} (1 = none). */
	public static double multiplier(Market market, Identifier goodsId) {
		TradeExpansionConfig.Adventure c = config();
		return switch (reason(market, goodsId)) {
			case PORTAL -> c.haulNetherMultiplier;
			case MUSEUM -> c.haulRelicMultiplier;
			case FRONTIER -> c.haulMobMultiplier;
			case NONE -> 1.0;
		};
	}

	/** Whether a lit Nether portal was near the market at the last check (Overworld markets only). */
	public static boolean nearPortal(Market market) {
		long[] check = PORTALS.get(market.id());
		return check != null && check[1] != 0;
	}

	/**
	 * Looks for a lit Nether portal near an Overworld market, at most once a day of the market clock ({@code force}:
	 * now). Returns whether the answer changed (then the prices of the market changed).
	 */
	public static boolean check(ServerLevel level, Market market, long now, boolean force) {
		if (!config().haul || !market.dimension().equals(Level.OVERWORLD) || !level.dimension().equals(Level.OVERWORLD)) return false;
		long day = Math.floorDiv(now, com.akf.tradeexpansion.core.PriceModel.TICKS_PER_DAY);
		long[] old = PORTALS.get(market.id());
		if (!force && old != null && old[0] == day) return false;
		int radius = Math.max(0, config().haulPortalRadius);
		boolean near = radius > 0 && level.getPoiManager().findClosest(h -> h.value() == PoiTypes.NETHER_PORTAL.value(), market.center(), radius,
				PoiManager.Occupancy.ANY).isPresent();
		PORTALS.put(market.id(), new long[]{day, near ? 1 : 0});
		boolean changed = old == null ? near : (old[1] != 0) != near;
		if (changed) TradeExpansionConfig.logPlay("Market #{} {} a Nether portal near it", market.id(), near ? "has" : "no longer has");
		return changed;
	}

	public static void init() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s -> PORTALS.clear());
	}
}
