package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.stocks.StockData;
import com.akf.tradeexpansion.stocks.StockService;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.notebook.LedgerService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import static com.akf.tradeexpansion.staff.CarrierWork.learned;
import static com.akf.tradeexpansion.staff.StaffService.Changes;
import static com.akf.tradeexpansion.staff.StaffService.commissionRate;
import static com.akf.tradeexpansion.staff.StaffService.setStatus;
import static com.akf.tradeexpansion.staff.StaffService.shareCommission;
import static com.akf.tradeexpansion.staff.StaffService.takesOrders;
import static com.akf.tradeexpansion.staff.StaffService.takesShares;
import static com.akf.tradeexpansion.staff.StaffText.describe;
import static com.akf.tradeexpansion.staff.StaffText.log;
import static com.akf.tradeexpansion.staff.StaffText.tellOwner;
import static com.akf.tradeexpansion.staff.StaffTrading.Deal;
import static com.akf.tradeexpansion.staff.StaffTrading.addLine;
import static com.akf.tradeexpansion.staff.StaffTrading.countDaily;
import static com.akf.tradeexpansion.staff.StaffTrading.dailyRoom;
import static com.akf.tradeexpansion.staff.StaffTrading.logTrade;
import static com.akf.tradeexpansion.staff.StaffTrading.sell;
import static com.akf.tradeexpansion.staff.StaffTrading.traded;

/** The work of a clerk at its home market: goods and shares sold or bought by its orders (design Q). */
final class ClerkWork {
	private ClerkWork() {
	}

	/** A clerk looks at the price this often (0.05 days = 1 minute). */
	static final long CLERK_CHECK_TICKS = 1200;

	static void clerkStep(MinecraftServer server, MarketRegistry registry, Employee e, Market home, long now, Changes changes) {
		Employee.Status ordered = takesOrders(e) ? buyOrders(server, registry, home, e, now, changes) : null; // v1.11
		if (takesShares(e)) ordered = both(ordered, tradeShares(server, registry, home, e, now)); // Y-6
		if (e.stock <= 0) { // only orders to look after (it told its owner when its goods sold out)
			setStatus(server, e, ordered == null ? Employee.Status.SOLD_OUT : ordered, now, changes);
			e.nextTime = now + CLERK_CHECK_TICKS;
			return;
		}
		Deal deal = sell(server, registry, home, e, e.stock, now, changes);
		if (deal.units() > 0) {
			// v0.83: the clerk's pay is a share of what it sold (StaffMath.commission rounds down)
			long commission = StaffMath.commission(deal.total(), commissionRate(e, home));
			int skill = e.skill();
			e.stock -= deal.units();
			e.purse += deal.total() - commission;
			e.earned += deal.total();
			e.wages += commission;
			e.sold += deal.units();
			LedgerService.onStaff(server, e.owner, deal.total() - commission); // T: the goods were left with it
			logSale(e, now, deal);
			learned(server, registry, e, home, skill, now); // AF-9
		}
		if (e.stock <= 0) {
			log(e, now, "clerk_sold_out", e.goods, -1);
			tellOwner(server, e, describe(registry, e, e.log.getLast()));
			setStatus(server, e, takesOrders(e) ? Employee.Status.WAIT_SPECIAL
					: takesShares(e) ? Employee.Status.WAIT_SHARES : Employee.Status.SOLD_OUT, now, changes);
		} else {
			setStatus(server, e, deal.units() > 0 || ordered == Employee.Status.WORKING ? Employee.Status.WORKING : deal.reason(), now, changes);
		}
		e.nextTime = now + CLERK_CHECK_TICKS;
	}

	/**
	 * v1.11: a clerk buys the goods of its orders that are today's specials at its home market (and that its owner may
	 * see, M): one unit after another while the price is at most the order's limit, paying the price and its share
	 * ({@link StaffService#clerkCommission}) from its purse. The goods wait with it for its owner. Finished orders are removed.
	 *
	 * @return WORKING when it bought something, otherwise what it waits for (WAIT_SPECIAL, WAIT_PRICE, WAIT_FUNDS, MARKET_BUSY)
	 */
	private static Employee.Status buyOrders(MinecraftServer server, MarketRegistry registry, Market home, Employee e, long now, Changes changes) {
		ServerLevel level = server.getLevel(home.dimension());
		if (level == null) return Employee.Status.NOT_DEALT;
		MarketUpkeep.touch(level, home); // today's specials are chosen when the day changes
		Employee.Status result = Employee.Status.WAIT_SPECIAL;
		double rate = commissionRate(e, home);
		for (Employee.Order o : e.orders) {
			if (o.remaining <= 0) continue;
			GoodsDefinition def = GoodsCatalog.get(o.goods);
			if (def == null || !home.isSpecial(o.goods) || home.good(o.goods) == null || !home.sells(o.goods, def)
					|| !Reputation.canSee(home, e.owner, o.goods, now)) {
				continue;
			}
			int room = dailyRoom(home, now);
			if (room <= 0) {
				if (result != Employee.Status.WORKING) result = Employee.Status.MARKET_BUSY;
				break;
			}
			GoodState state = home.good(o.goods);
			GoodParams p = home.params(o.goods);
			int unit = Math.max(1, def.unit());
			int max = Math.min(Math.min(PriceModel.units(o.remaining, unit), room), (int) Math.floor(state.stock()));
			if (max <= 0) continue; // sold out today
			StaffMath.SellPlan plan = StaffMath.planOrder(p, state.pressure(), max, o.maxPrice, e.purse, rate);
			if (plan.units() <= 0) {
				if (result == Employee.Status.WAIT_SPECIAL) {
					result = PriceModel.buyPrice(p, state.pressure()) > o.maxPrice ? Employee.Status.WAIT_PRICE : Employee.Status.WAIT_FUNDS;
				}
				continue;
			}
			int n = plan.units();
			long commission = StaffMath.commission(plan.total(), rate);
			PriceModel.applyBuy(p, state, n);
			state.setLastTradeGameTime(now);
			traded(registry, home, o.goods, -n, now, changes);
			countDaily(home, n, now);
			e.purse -= plan.total() + commission;
			e.spent += plan.total();
			e.wages += commission;
			LedgerService.onStaff(server, e.owner, -commission); // T: the goods are its owner's
			addLine(e.bought, o.goods, n, plan.total());
			o.remaining = Math.max(0, o.remaining - n * unit);
			logTrade(server, e, o.goods, true, def, n, home, plan.total());
			if (o.remaining > 0) log(e, now, "clerk_bought", o.goods, -1, (long) n * unit, plan.total() + commission, o.remaining);
			else log(e, now, "clerk_order_done", o.goods, -1, (long) n * unit, plan.total() + commission);
			tellOwner(server, e, describe(registry, e, e.log.getLast()));
			result = Employee.Status.WORKING;
		}
		e.orders.removeIf(o -> o.remaining <= 0);
		return result;
	}

	/** What a clerk with both kinds of orders shows: it did something, or what keeps one of them from being filled. */
	private static Employee.Status both(Employee.Status goods, Employee.Status shares) {
		if (goods == null || shares == Employee.Status.WORKING) return shares;
		return goods == Employee.Status.WAIT_SPECIAL && shares != Employee.Status.WAIT_SHARES ? shares : goods;
	}

	/**
	 * Y-6 (v1.77): a clerk buys and sells guild shares for its owner as its share orders say, at today's price. Its purse
	 * pays and takes the money (with the fee, and its pay {@link StaffService#shareCommission}). Its home market needs a bank. Filled
	 * orders are removed.
	 *
	 * @return WORKING when it traded, WAIT_FUNDS when only its purse kept it from buying, otherwise WAIT_SHARES
	 */
	private static Employee.Status tradeShares(MinecraftServer server, MarketRegistry registry, Market home, Employee e, long now) {
		Employee.Status result = Employee.Status.WAIT_SHARES;
		if (!BankService.hasBank(home)) return result;
		StockData data = StockData.get(server);
		double rate = shareCommission(home);
		for (Employee.ShareOrder o : e.shareOrders) {
			if (!o.met(StockService.price(data, o.guild))) continue;
			StockService.ClerkTrade t = o.sell ? StockService.clerkSell(server, e.owner, e.ownerName, home, o.guild, o.remaining, rate)
					: StockService.clerkBuy(server, e.owner, e.ownerName, home, o.guild, o.remaining, e.purse, rate);
			if (t.shares() <= 0) {
				if (t.purseShort() && result == Employee.Status.WAIT_SHARES) result = Employee.Status.WAIT_FUNDS;
				continue;
			}
			e.purse += o.sell ? t.money() : -t.money();
			e.wages += t.pay();
			LedgerService.onStaff(server, e.owner, -t.pay()); // T: the shares themselves are not in the ledger (Y-3)
			o.remaining -= t.shares();
			if (o.sell) log(e, now, "clerk_shares_sold", o.guild, -1, t.shares(), t.money(), t.gain(), o.remaining);
			else log(e, now, "clerk_shares_bought", o.guild, -1, t.shares(), t.money(), o.remaining);
			tellOwner(server, e, describe(registry, e, e.log.getLast()));
			result = Employee.Status.WORKING;
		}
		e.shareOrders.removeIf(o -> o.remaining <= 0);
		return result;
	}

	/** A clerk sells a little at a time: sales of one day are kept on one log line. */
	private static void logSale(Employee e, long now, Deal deal) {
		long day = Math.floorDiv(now, PriceModel.TICKS_PER_DAY);
		Employee.LogEntry last = e.log.isEmpty() ? null : e.log.getLast();
		if (last != null && last.key().equals("clerk_sold") && Math.floorDiv(last.time(), PriceModel.TICKS_PER_DAY) == day) {
			e.log.removeLast();
			log(e, now, "clerk_sold", e.goods, -1, last.values().get(0) + deal.items(), last.values().get(1) + deal.total());
		} else {
			log(e, now, "clerk_sold", e.goods, -1, deal.items(), deal.total());
		}
	}
}
