package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The staff tab (design Q, v0.48): what hiring costs here, every employee of the player, and (after DESTINATIONS) the
 * markets a carrier could take a good to.
 *
 * @param action  the request answered (its ordinal), or -1 for a plain list
 * @param result  outcome of {@code action}, or empty for a plain list
 * @param subject the employee the action was about (a new hire's id), or -1
 * @param carrierGoods goods a carrier hired here may take (this market sells them)
 * @param clerkGoods   goods a clerk hired here may sell (this market buys them)
 * @param hints        v0.48.1 (GOODS): the recommendations below were worked out
 * @param carrierHints for each carrier good, the best destination and the expected profit of a round trip now
 * @param clerkHints   for each clerk good, the recommended lowest price and what a clerk would sell in a day
 * @param orders       v1.11 (ORDER_GOODS): {@code orderGoods} below were worked out
 * @param orderGoods   goods a clerk here could be given orders for
 * @param sites        v1.61: the sites an explorer hired here may go to
 */
public record StaffS2C(long marketId, int action, Optional<TradeResult> result, long amount, int subject, Info info, List<View> staff,
		List<Identifier> carrierGoods, List<Identifier> clerkGoods, Optional<Identifier> destinationGoods, List<Destination> destinations,
		boolean hints, List<CarrierHint> carrierHints, List<ClerkHint> clerkHints, boolean orders, List<OrderGood> orderGoods,
		List<Site> sites) implements CustomPacketPayload {
	public static final Type<StaffS2C> TYPE = new Type<>(TradeExpansion.id("staff"));
	public static final StreamCodec<RegistryFriendlyByteBuf, StaffS2C> CODEC = StreamCodec.ofMember(StaffS2C::write, StaffS2C::read);

	/**
	 * @param level the player's reputation level here (M)
	 * @param shareOrders     Y-6 (v1.77): share orders a clerk of this market takes (0: none here)
	 * @param shareCommission Y-6: its pay for them, as a share of the price
	 */
	public record Info(boolean enabled, int maxPerPlayer, int minLevel, int level, boolean reputation, long carrierFee, long clerkFee,
			long carrierWage, long clerkWage, int carrierCapacity, int clerkCapacity, double blocksPerDay, double accidentBase,
			double accidentPerThousand, double accidentMax, double quitChance, double maxWaitDays, double maxDistance, double commission,
			boolean backhaul, double clerkCommission, int roamChoices, int clerkOrders, long explorerFee, int explorerProvisionsPerDay,
			double explorerRestDays, int explorerMaxFinds, int explorerMaxFood, double explorerSkillPerSuccess, double explorerSkillMax,
			int shareOrders, double shareCommission) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(enabled);
			buf.writeVarInt(maxPerPlayer);
			buf.writeVarInt(minLevel);
			buf.writeVarInt(level);
			buf.writeBoolean(reputation);
			buf.writeVarLong(carrierFee);
			buf.writeVarLong(clerkFee);
			buf.writeVarLong(carrierWage);
			buf.writeVarLong(clerkWage);
			buf.writeVarInt(carrierCapacity);
			buf.writeVarInt(clerkCapacity);
			buf.writeDouble(blocksPerDay);
			buf.writeDouble(accidentBase);
			buf.writeDouble(accidentPerThousand);
			buf.writeDouble(accidentMax);
			buf.writeDouble(quitChance);
			buf.writeDouble(maxWaitDays);
			buf.writeDouble(maxDistance);
			buf.writeDouble(commission);
			buf.writeBoolean(backhaul);
			buf.writeDouble(clerkCommission);
			buf.writeVarInt(roamChoices);
			buf.writeVarInt(clerkOrders);
			buf.writeVarLong(explorerFee);
			buf.writeVarInt(explorerProvisionsPerDay);
			buf.writeDouble(explorerRestDays);
			buf.writeVarInt(explorerMaxFinds);
			buf.writeVarInt(explorerMaxFood);
			buf.writeDouble(explorerSkillPerSuccess);
			buf.writeDouble(explorerSkillMax);
			buf.writeVarInt(shareOrders);
			buf.writeDouble(shareCommission);
		}

		static Info read(RegistryFriendlyByteBuf buf) {
			return new Info(buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readVarLong(),
					buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(),
					buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean(),
					buf.readDouble(), buf.readVarInt(), buf.readVarInt(), buf.readVarLong(), buf.readVarInt(), buf.readDouble(), buf.readVarInt(),
					buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readVarInt(), buf.readDouble());
		}
	}

	/**
	 * v1.61 (Q-7): a site explorers may go to.
	 *
	 * @param site       the structure id (its name on the screen)
	 * @param icon       the item shown for it
	 * @param rolls      times its loot table is rolled on a successful expedition
	 * @param days       days one expedition takes
	 * @param success    chance that an expedition succeeds
	 * @param fee        the explorer's pay for one expedition
	 * @param provisions food items eaten on one expedition
	 * @param distance   v1.68: blocks to the nearest one, or {@link #ANYWHERE}, {@link #NOT_NEAR}, {@link #SEARCHING}; in a resource world: from its entry
	 * @param minutesLeft AB-26 (v1.76): real minutes until the resource world is made anew (0: not one, or not known)
	 */
	public record Site(Identifier site, Identifier icon, int rolls, double days, double success, long fee, int provisions, int distance, int minutesLeft) {
		/** Explorers go there from every market ({@code staff.explorerNearby} off). */
		public static final int ANYWHERE = -1;
		/** None within {@code staff.explorerSearchRadius}. */
		public static final int NOT_NEAR = -2;
		/** Not looked for yet. */
		public static final int SEARCHING = -3;

		/** An explorer can be sent there (while searching, not yet). */
		public boolean reachable() {
			return distance >= ANYWHERE;
		}

		public static final StreamCodec<RegistryFriendlyByteBuf, Site> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, Site::site,
				Identifier.STREAM_CODEC, Site::icon,
				ByteBufCodecs.VAR_INT, Site::rolls,
				ByteBufCodecs.DOUBLE, Site::days,
				ByteBufCodecs.DOUBLE, Site::success,
				ByteBufCodecs.VAR_LONG, Site::fee,
				ByteBufCodecs.VAR_INT, Site::provisions,
				ByteBufCodecs.VAR_INT, Site::distance,
				ByteBufCodecs.VAR_INT, Site::minutesLeft,
				Site::new);
	}

	/**
	 * One employee as its owner sees it.
	 *
	 * @param role     {@code Employee.Role} ordinal
	 * @param atHome   the screen is the employee's home market (or the home is gone): money, goods and settings can be changed
	 * @param distance carrier: blocks to the destination
	 * @param phase    {@code Employee.Phase} ordinal
	 * @param status   {@code Employee.Status} ordinal
	 * @param log      newest first
	 * @param auto     v0.48.1: a carrier choosing its goods (stock is then in items, unit 1)
	 * @param kinds    an automatic carrier: kinds of goods carried
	 * @param returnItems v0.54: items of the return cargo carried
	 * @param travelMultiplier   multiplier of the travel time to the destination (a harbor at either end, 1 = none)
	 * @param accidentMultiplier multiplier of the accident chance on that trip (a watchtower at either end, 1 = none)
	 * @param roam       v0.83: a carrier choosing its destination every trip ({@code destination} is the present one)
	 * @param commission v0.83: the pay share (carrier: of a round trip's profit; clerk: of its sales)
	 * @param orders     v1.11: a clerk's orders of today's specials
	 * @param boughtItems v1.11: items a clerk bought for its orders, waiting to be taken
	 * @param hidden     v1.12: its owner hid its villager at the home market (Q-6)
	 * @param stand      v1.12: where its villager stands (chosen by its owner), or empty for the automatic place
	 * @param food       v1.68: food items left with an explorer
	 * @param skill      v1.68: how much less an explorer fails than a new one (0–1)
	 * @param shareOrders Y-6 (v1.77): a clerk's orders of guild shares
	 * @param name       AF-9 (v2.02): index of its name ({@code ResidentMath.nameKey})
	 * @param level      AF-9: how skilled a carrier or clerk is (0 .. {@code StaffMath.SKILL_MAX}); {@code commission} counts it,
	 *                   {@code travelMultiplier} does not
	 */
	public record View(int id, int role, long home, Component homeName, boolean atHome, Identifier goods, Identifier item, int unit,
			long destination, Component destinationName, int distance, int quantity, long buyLimit, long sellLimit, long purse, int stock,
			int phase, boolean paused, int status, long phaseStart, long nextTime, long wage, long earned, long spent, long wages, long lost,
			int trips, int sold, List<Component> log, boolean auto, int kinds, int returnItems, double travelMultiplier,
			double accidentMultiplier, boolean roam, double commission, List<OrderView> orders, int boughtItems, boolean hidden,
			Optional<net.minecraft.core.BlockPos> stand, int food, double skill, List<ShareOrderView> shareOrders, int name, int level) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(id);
			buf.writeVarInt(role);
			buf.writeVarLong(home);
			ComponentSerialization.STREAM_CODEC.encode(buf, homeName);
			buf.writeBoolean(atHome);
			Identifier.STREAM_CODEC.encode(buf, goods);
			Identifier.STREAM_CODEC.encode(buf, item);
			buf.writeVarInt(unit);
			buf.writeLong(destination);
			ComponentSerialization.STREAM_CODEC.encode(buf, destinationName);
			buf.writeVarInt(distance);
			buf.writeVarInt(quantity);
			buf.writeVarLong(buyLimit);
			buf.writeVarLong(sellLimit);
			buf.writeVarLong(purse);
			buf.writeVarInt(stock);
			buf.writeVarInt(phase);
			buf.writeBoolean(paused);
			buf.writeVarInt(status);
			buf.writeLong(phaseStart);
			buf.writeLong(nextTime);
			buf.writeVarLong(wage);
			buf.writeVarLong(earned);
			buf.writeVarLong(spent);
			buf.writeVarLong(wages);
			buf.writeVarLong(lost);
			buf.writeVarInt(trips);
			buf.writeVarInt(sold);
			buf.writeVarInt(log.size());
			for (Component line : log) ComponentSerialization.STREAM_CODEC.encode(buf, line);
			buf.writeBoolean(auto);
			buf.writeVarInt(kinds);
			buf.writeVarInt(returnItems);
			buf.writeDouble(travelMultiplier);
			buf.writeDouble(accidentMultiplier);
			buf.writeBoolean(roam);
			buf.writeDouble(commission);
			buf.writeVarInt(orders.size());
			for (OrderView o : orders) OrderView.CODEC.encode(buf, o);
			buf.writeVarInt(boughtItems);
			buf.writeBoolean(hidden);
			ByteBufCodecs.optional(net.minecraft.core.BlockPos.STREAM_CODEC).encode(buf, stand);
			buf.writeVarInt(food);
			buf.writeDouble(skill);
			buf.writeVarInt(shareOrders.size());
			for (ShareOrderView o : shareOrders) ShareOrderView.CODEC.encode(buf, o);
			buf.writeVarInt(name);
			buf.writeVarInt(level);
		}

		static View read(RegistryFriendlyByteBuf buf) {
			int id = buf.readVarInt();
			int role = buf.readVarInt();
			long home = buf.readVarLong();
			Component homeName = ComponentSerialization.STREAM_CODEC.decode(buf);
			boolean atHome = buf.readBoolean();
			Identifier goods = Identifier.STREAM_CODEC.decode(buf);
			Identifier item = Identifier.STREAM_CODEC.decode(buf);
			int unit = buf.readVarInt();
			long destination = buf.readLong();
			Component destinationName = ComponentSerialization.STREAM_CODEC.decode(buf);
			int distance = buf.readVarInt();
			int quantity = buf.readVarInt();
			long buyLimit = buf.readVarLong();
			long sellLimit = buf.readVarLong();
			long purse = buf.readVarLong();
			int stock = buf.readVarInt();
			int phase = buf.readVarInt();
			boolean paused = buf.readBoolean();
			int status = buf.readVarInt();
			long phaseStart = buf.readLong();
			long nextTime = buf.readLong();
			long wage = buf.readVarLong();
			long earned = buf.readVarLong();
			long spent = buf.readVarLong();
			long wages = buf.readVarLong();
			long lost = buf.readVarLong();
			int trips = buf.readVarInt();
			int sold = buf.readVarInt();
			int n = buf.readVarInt();
			List<Component> log = new ArrayList<>(n);
			for (int i = 0; i < n; i++) log.add(ComponentSerialization.STREAM_CODEC.decode(buf));
			return new View(id, role, home, homeName, atHome, goods, item, unit, destination, destinationName, distance, quantity, buyLimit,
					sellLimit, purse, stock, phase, paused, status, phaseStart, nextTime, wage, earned, spent, wages, lost, trips, sold, log, buf.readBoolean(),
					buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readBoolean(), buf.readDouble(), readOrders(buf),
					buf.readVarInt(), buf.readBoolean(), ByteBufCodecs.optional(net.minecraft.core.BlockPos.STREAM_CODEC).decode(buf),
					buf.readVarInt(), buf.readDouble(), readShareOrders(buf), buf.readVarInt(), buf.readVarInt());
		}

		private static List<ShareOrderView> readShareOrders(RegistryFriendlyByteBuf buf) {
			int n = buf.readVarInt();
			List<ShareOrderView> orders = new ArrayList<>(n);
			for (int i = 0; i < n; i++) orders.add(ShareOrderView.CODEC.decode(buf));
			return orders;
		}

		private static List<OrderView> readOrders(RegistryFriendlyByteBuf buf) {
			int n = buf.readVarInt();
			List<OrderView> orders = new ArrayList<>(n);
			for (int i = 0; i < n; i++) orders.add(OrderView.CODEC.decode(buf));
			return orders;
		}
	}

	/**
	 * v1.11: one order of a clerk.
	 *
	 * @param remaining items still to buy
	 * @param price     today's unit price of the good here when it is today's special (and its owner sees it), or -1
	 * @param stock     items of it on sale here today (when {@code price} is not -1)
	 */
	public record OrderView(Identifier goods, Identifier item, long maxPrice, int remaining, long price, int stock) {
		public static final StreamCodec<RegistryFriendlyByteBuf, OrderView> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, OrderView::goods,
				Identifier.STREAM_CODEC, OrderView::item,
				ByteBufCodecs.VAR_LONG, OrderView::maxPrice,
				ByteBufCodecs.VAR_INT, OrderView::remaining,
				ByteBufCodecs.LONG, OrderView::price,
				ByteBufCodecs.VAR_INT, OrderView::stock,
				OrderView::new);
	}

	/**
	 * Y-6 (v1.77): one share order of a clerk.
	 *
	 * @param sell      sells at {@code limit} or more (otherwise: buys at {@code limit} or less)
	 * @param remaining shares still to buy or sell
	 * @param price     today's share price
	 * @param held      shares its owner holds
	 */
	public record ShareOrderView(Identifier guild, boolean sell, long limit, int remaining, long price, int held) {
		public static final StreamCodec<RegistryFriendlyByteBuf, ShareOrderView> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, ShareOrderView::guild,
				ByteBufCodecs.BOOL, ShareOrderView::sell,
				ByteBufCodecs.VAR_LONG, ShareOrderView::limit,
				ByteBufCodecs.VAR_INT, ShareOrderView::remaining,
				ByteBufCodecs.VAR_LONG, ShareOrderView::price,
				ByteBufCodecs.VAR_INT, ShareOrderView::held,
				ShareOrderView::new);

		/** Today's price is one the order waits for. */
		public boolean met() {
			return sell ? price >= limit : price <= limit;
		}
	}

	/**
	 * v1.11: a good a clerk could be given an order for here: it may become today's special here.
	 *
	 * @param estimate the unit price as a special here at an even market (a guide for the highest price)
	 * @param price    today's unit price when it is today's special here now (and the player sees it), or -1
	 */
	public record OrderGood(Identifier goods, Identifier item, long estimate, long price) {
		public static final StreamCodec<RegistryFriendlyByteBuf, OrderGood> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, OrderGood::goods,
				Identifier.STREAM_CODEC, OrderGood::item,
				ByteBufCodecs.VAR_LONG, OrderGood::estimate,
				ByteBufCodecs.LONG, OrderGood::price,
				OrderGood::new);
	}

	/**
	 * A market a carrier could sell the good at.
	 *
	 * @param dx        offset from this market (Overworld blocks; Nether coordinates ×8), for the direction
	 * @param buyPrice  v0.48.1: a carrier's unit price here now (wholesale)
	 * @param sellPrice the carrier's unit price paid there now, or -1 when it takes none now (stock full)
	 * @param units     v0.48.1: units a carrier would take there now (0 = no profit now)
	 * @param profit    expected profit of the goods taken there, after the commission and the accident risk
	 * @param buyLimit  recommended highest buy price (the dearest unit of that trip)
	 * @param sellLimit recommended lowest sell price (what a unit of that trip costs)
	 * @param kinds     kinds of goods of that trip (an automatic carrier, {@code Employee.AUTO}; otherwise 1)
	 * @param returnItems  v0.54: items of the return cargo it would bring back now (0 = none, or {@code staff.carrierBackhaul} off)
	 * @param returnKinds  kinds of goods of that return cargo
	 * @param returnProfit expected profit of that return cargo (after the commission and the accident risk)
	 * @param travelMultiplier   multiplier of the travel time (a harbor at either end, 1 = none)
	 * @param accidentMultiplier multiplier of the accident chance (a watchtower at either end, 1 = none)
	 * @param outlook            v0.79: with a school at home, what moves the price of the good there and for how long
	 */
	public record Destination(long id, Component name, int dx, int dz, int distance, long buyPrice, long sellPrice, int units, long profit,
			long buyLimit, long sellLimit, int kinds, int returnItems, int returnKinds, long returnProfit, double travelMultiplier,
			double accidentMultiplier, Optional<Outlook> outlook) {
		/** v0.83: the same figures under another id and name (the row "choose every trip"). */
		public Destination withId(long id, Component name) {
			return new Destination(id, name, dx, dz, distance, buyPrice, sellPrice, units, profit, buyLimit, sellLimit, kinds, returnItems,
					returnKinds, returnProfit, travelMultiplier, accidentMultiplier, outlook);
		}

		/** v0.83: the same row with no profit now. */
		public Destination withoutProfit() {
			return new Destination(id, name, dx, dz, distance, buyPrice, sellPrice, 0, 0, buyLimit, sellLimit, kinds, 0, 0, 0, travelMultiplier,
					accidentMultiplier, Optional.empty());
		}

		public Destination withOutlook(Optional<Outlook> outlook) {
			return new Destination(id, name, dx, dz, distance, buyPrice, sellPrice, units, profit, buyLimit, sellLimit, kinds, returnItems,
					returnKinds, returnProfit, travelMultiplier, accidentMultiplier, outlook);
		}

		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarLong(id);
			ComponentSerialization.STREAM_CODEC.encode(buf, name);
			buf.writeVarInt(dx);
			buf.writeVarInt(dz);
			buf.writeVarInt(distance);
			buf.writeLong(buyPrice);
			buf.writeLong(sellPrice);
			buf.writeVarInt(units);
			buf.writeLong(profit);
			buf.writeVarLong(buyLimit);
			buf.writeVarLong(sellLimit);
			buf.writeVarInt(kinds);
			buf.writeVarInt(returnItems);
			buf.writeVarInt(returnKinds);
			buf.writeLong(returnProfit);
			buf.writeDouble(travelMultiplier);
			buf.writeDouble(accidentMultiplier);
			ByteBufCodecs.optional(Outlook.CODEC).encode(buf, outlook);
		}

		static Destination read(RegistryFriendlyByteBuf buf) {
			return new Destination(buf.readVarLong(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(),
					buf.readVarInt(), buf.readLong(), buf.readLong(), buf.readVarInt(), buf.readLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(),
					buf.readVarInt(), buf.readVarInt(), buf.readLong(), buf.readDouble(), buf.readDouble(), ByteBufCodecs.optional(Outlook.CODEC).decode(buf));
		}
	}

	/**
	 * v0.79 school: the outlook of a good at a destination: its shortage (multiplier of B, 1 = none) and the days it lasts,
	 * its trends (product of the multipliers, 1 = none) and their days, the rival campaign felt most on it there, and
	 * the market event felt most on it there (V-5).
	 *
	 * @param rivalDays days after today (0 = ends today, as the goods rows)
	 * @param event     the market event: its multiplier of B there and its days after today (0 = ends today)
	 */
	public record Outlook(double shortage, int shortageDays, double trend, int trendDays, Optional<Identifier> rivalGuild, boolean rivalBuying,
			int rivalDays, Optional<MarketSnapshotS2C.EventView> event) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Outlook> CODEC = StreamCodec.composite(
				ByteBufCodecs.DOUBLE, Outlook::shortage,
				ByteBufCodecs.VAR_INT, Outlook::shortageDays,
				ByteBufCodecs.DOUBLE, Outlook::trend,
				ByteBufCodecs.VAR_INT, Outlook::trendDays,
				ByteBufCodecs.optional(Identifier.STREAM_CODEC), Outlook::rivalGuild,
				ByteBufCodecs.BOOL, Outlook::rivalBuying,
				ByteBufCodecs.VAR_INT, Outlook::rivalDays,
				ByteBufCodecs.optional(MarketSnapshotS2C.EventView.CODEC), Outlook::event,
				Outlook::new);

		/** Nothing moves the price there (no line is shown). */
		public boolean empty() {
			return shortage == 1.0 && trend == 1.0 && rivalGuild.isEmpty() && event.isEmpty();
		}
	}

	/** v0.48.1: the best destination of a carrier good now (units 0 = no profit anywhere now). */
	public record CarrierHint(Identifier goods, long destination, Component destinationName, int units, long profit) {
		void write(RegistryFriendlyByteBuf buf) {
			Identifier.STREAM_CODEC.encode(buf, goods);
			buf.writeLong(destination);
			ComponentSerialization.STREAM_CODEC.encode(buf, destinationName);
			buf.writeVarInt(units);
			buf.writeLong(profit);
		}

		static CarrierHint read(RegistryFriendlyByteBuf buf) {
			return new CarrierHint(Identifier.STREAM_CODEC.decode(buf), buf.readLong(), ComponentSerialization.STREAM_CODEC.decode(buf),
					buf.readVarInt(), buf.readLong());
		}
	}

	/**
	 * v0.48.1: a clerk good: the recommended lowest price and what a clerk would sell at it in one day from now.
	 *
	 * @param items   items sold in a day (with enough goods left with it)
	 * @param revenue coins of those sales
	 */
	public record ClerkHint(Identifier goods, long limit, int items, long revenue) {
		void write(RegistryFriendlyByteBuf buf) {
			Identifier.STREAM_CODEC.encode(buf, goods);
			buf.writeVarLong(limit);
			buf.writeVarInt(items);
			buf.writeVarLong(revenue);
		}

		static ClerkHint read(RegistryFriendlyByteBuf buf) {
			return new ClerkHint(Identifier.STREAM_CODEC.decode(buf), buf.readVarLong(), buf.readVarInt(), buf.readVarLong());
		}
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarLong(marketId);
		buf.writeVarInt(action);
		buf.writeVarInt(result.map(r -> r.ordinal() + 1).orElse(0));
		buf.writeLong(amount);
		buf.writeVarInt(subject);
		info.write(buf);
		buf.writeVarInt(staff.size());
		for (View v : staff) v.write(buf);
		writeIds(buf, carrierGoods);
		writeIds(buf, clerkGoods);
		buf.writeBoolean(destinationGoods.isPresent());
		destinationGoods.ifPresent(id -> Identifier.STREAM_CODEC.encode(buf, id));
		buf.writeVarInt(destinations.size());
		for (Destination d : destinations) d.write(buf);
		buf.writeBoolean(hints);
		buf.writeVarInt(carrierHints.size());
		for (CarrierHint h : carrierHints) h.write(buf);
		buf.writeVarInt(clerkHints.size());
		for (ClerkHint h : clerkHints) h.write(buf);
		buf.writeBoolean(orders);
		buf.writeVarInt(orderGoods.size());
		for (OrderGood o : orderGoods) OrderGood.CODEC.encode(buf, o);
		buf.writeVarInt(sites.size());
		for (Site s : sites) Site.CODEC.encode(buf, s);
	}

	private static StaffS2C read(RegistryFriendlyByteBuf buf) {
		long marketId = buf.readVarLong();
		int action = buf.readVarInt();
		int result = buf.readVarInt();
		long amount = buf.readLong();
		int subject = buf.readVarInt();
		Info info = Info.read(buf);
		int n = buf.readVarInt();
		List<View> staff = new ArrayList<>(n);
		for (int i = 0; i < n; i++) staff.add(View.read(buf));
		List<Identifier> carrierGoods = readIds(buf);
		List<Identifier> clerkGoods = readIds(buf);
		Optional<Identifier> goods = buf.readBoolean() ? Optional.of(Identifier.STREAM_CODEC.decode(buf)) : Optional.empty();
		int m = buf.readVarInt();
		List<Destination> destinations = new ArrayList<>(m);
		for (int i = 0; i < m; i++) destinations.add(Destination.read(buf));
		boolean hints = buf.readBoolean();
		int hc = buf.readVarInt();
		List<CarrierHint> carrierHints = new ArrayList<>(hc);
		for (int i = 0; i < hc; i++) carrierHints.add(CarrierHint.read(buf));
		int hk = buf.readVarInt();
		List<ClerkHint> clerkHints = new ArrayList<>(hk);
		for (int i = 0; i < hk; i++) clerkHints.add(ClerkHint.read(buf));
		boolean orders = buf.readBoolean();
		int no = buf.readVarInt();
		List<OrderGood> orderGoods = new ArrayList<>(no);
		for (int i = 0; i < no; i++) orderGoods.add(OrderGood.CODEC.decode(buf));
		int ns = buf.readVarInt();
		List<Site> sites = new ArrayList<>(ns);
		for (int i = 0; i < ns; i++) sites.add(Site.CODEC.decode(buf));
		TradeResult[] results = TradeResult.values();
		Optional<TradeResult> r = result <= 0 || result > results.length ? Optional.empty() : Optional.of(results[result - 1]);
		return new StaffS2C(marketId, action, r, amount, subject, info, staff, carrierGoods, clerkGoods, goods, destinations, hints, carrierHints, clerkHints,
				orders, orderGoods, sites);
	}

	private static void writeIds(RegistryFriendlyByteBuf buf, List<Identifier> ids) {
		buf.writeVarInt(ids.size());
		for (Identifier id : ids) Identifier.STREAM_CODEC.encode(buf, id);
	}

	private static List<Identifier> readIds(RegistryFriendlyByteBuf buf) {
		int n = buf.readVarInt();
		List<Identifier> ids = new ArrayList<>(n);
		for (int i = 0; i < n; i++) ids.add(Identifier.STREAM_CODEC.decode(buf));
		return ids;
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
