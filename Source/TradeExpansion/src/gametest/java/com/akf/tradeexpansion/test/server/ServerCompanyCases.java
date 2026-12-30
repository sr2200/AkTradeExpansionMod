package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.company.CompanyData;
import com.akf.tradeexpansion.company.CompanyService;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.network.CompanyRequestC2S;
import com.akf.tradeexpansion.network.CompanyRequestC2S.Action;
import com.akf.tradeexpansion.network.CompanyS2C;
import com.akf.tradeexpansion.notebook.Ledger;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.network.NotebookS2C;
import com.akf.tradeexpansion.staff.StaffService;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** Server cases of chapter 71 (a player's own company, design AF). */
final class ServerCompanyCases {
	private ServerCompanyCases() {
	}

	private static final int[] TWO = {0, 300};
	private static final int[] THREE = {0, 300, 600};
	private static final List<TradeExpansionEvents.CompanyChanged> CHANGES = new ArrayList<>();
	private static boolean listening;

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("company_found", List.of("71-2", "71-3", "71-4", "71-7", "71-8"),
				"位が見習い・評判が足りない・名前が空・お金が足りない時は創業を断られて何も減らず、条件がそろうと 5,000c で創業でき、2つ目は作れず、"
						+ "手に持った旗が紋になり、2つ目の村の支店は 2,000c、行商人は本店を入れて2つまで、大商人なら3つ目が 4,000c で出せ、"
						+ "資金の出し入れは支店のある村でだけでき、持っている額より多くは出せず、本店を移す（2,000c）・支店を閉める・名前を変える・"
						+ "たたむと資金が戻り、創業・支店・移転・閉鎖・たたむで API のイベントが来て、保存データを書き出して読み直しても残ること",
				ctx -> {
					ctx.config(cfg -> cfg.wallet.capacity = 1_000_000);
					ServerChapterCases.markets(ctx, THREE, ServerCompanyCases::found);
				}));
		cases.add(partial("company_share", List.of("71-6", "71-9"),
				"本店の村で売る（1c で1点）・買う（0.5点）・品不足の品を売る（2点）・依頼（2点）・店の棚（0.25点）で商い点が増え、支店の無い村では増えず、"
						+ "1日 2,000 点で止まって次の日にまた増え、10日で半分になり、勢力が 10%・30%・50% になると一度だけ知らせが出て、"
						+ "村の順位に商会と8つの商会（扱う品のある所）が割合の大きい順に出て合計が 100% になり、ほかの人の商会は 10% から載り、"
						+ "手帳に商会のページが届くこと（雇い人とトロッコの点は見ていない）",
				ctx -> {
					ctx.config(cfg -> cfg.wallet.capacity = 1_000_000);
					ServerChapterCases.markets(ctx, TWO, ServerCompanyCases::share);
				}));
		cases.add(partial("company_upkeep", List.of("71-5", "71-7", "71-8", "71-9"),
				"1日ごとに本店以外の支店1つにつき 80c が資金から引かれ（同じ日には一度だけ）、足りないと「休業」の知らせが出て点が増えず、雇い人の枠も戻り、"
						+ "資金を入れると今日の分を払って再開し、朝の日報の行に維持費と休業の数が出て、company.enabled を OFF にすると維持費も点も止まるが"
						+ "資金は引き出せ、市場が消えると費用の半分が資金に戻って支店が消え、本店の市場なら残った支店が本店になること",
				ctx -> {
					ctx.config(cfg -> cfg.wallet.capacity = 1_000_000);
					ServerChapterCases.markets(ctx, THREE, ServerCompanyCases::upkeep);
				}));
		return cases;
	}

	private static void same(Object expected, Object actual, String what) {
		that(expected.equals(actual), "%s: expected %s but was %s", what, expected, actual);
	}

	private static TradeResult ask(ServerCtx c, ServerPlayer player, Market market, Action action, long amount, String name) {
		c.forget(player);
		CompanyService.handle(player, new CompanyRequestC2S(market.id(), action, amount, name, false));
		return page(c, player).result();
	}

	private static TradeResult ask(ServerCtx c, ServerPlayer player, Market market, Action action) {
		return ask(c, player, market, action, 0, "");
	}

	private static CompanyS2C page(ServerCtx c, ServerPlayer player) {
		List<CompanyS2C> sent = c.payloads(player, CompanyS2C.class);
		that(!sent.isEmpty(), "no company page was sent");
		return sent.getLast();
	}

	private static void rank(ServerCtx c, ServerPlayer player, int rank) {
		try {
			var field = Ledger.Book.class.getDeclaredField("rank");
			field.setAccessible(true);
			field.set(Ledger.get(c.server()).book(player.getUUID()), rank);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot set the rank", e);
		}
	}

	private static CompanyData.Company company(ServerCtx c, ServerPlayer player) {
		return CompanyData.get(c.server()).find(player.getUUID());
	}

	/** The player has good standing at every market, the money, and gives the company up after the case. */
	private static void ready(ServerCtx c, ServerPlayer player, List<Market> markets) {
		if (!listening) {
			listening = true;
			TradeExpansionEvents.COMPANY_CHANGED.register(CHANGES::add);
		}
		CHANGES.clear();
		for (int i = markets.size() - 1; i >= 0; i--) {
			ServerChapterCases.openAt(c, player, markets, i);
			c.command(player, "aktradeex reputation set 400");
		}
		rank(c, player, MerchantRanks.GREAT);
		c.emptyInventory(player);
		c.giveMoney(player, 100_000);
		c.atCleanUp(() -> CompanyData.get(c.server()).all().removeIf(co -> co.owner().equals(player.getUUID())));
		ServerChapterCases.openAt(c, player, markets, 0);
	}

	private static void found(ServerCtx c, ServerPlayer player, List<Market> markets) {
		ready(c, player, markets);
		Market a = markets.get(0), b = markets.get(1), third = markets.get(2);
		rank(c, player, 0);
		same(TradeResult.COMPANY_RANK, ask(c, player, a, Action.FOUND, 0, "暁商会"), "founding as an apprentice");
		rank(c, player, MerchantRanks.PEDDLER);
		c.command(player, "aktradeex reputation set 0");
		same(TradeResult.REPUTATION_TOO_LOW, ask(c, player, a, Action.FOUND, 0, "暁商会"), "founding without a reputation");
		c.command(player, "aktradeex reputation set 400");
		same(TradeResult.COMPANY_NAME, ask(c, player, a, Action.FOUND, 0, "  "), "founding without a name");
		equal(100_000L, c.balance(player), "money after refusals");
		c.emptyInventory(player);
		c.giveMoney(player, 4_999);
		same(TradeResult.INSUFFICIENT_FUNDS, ask(c, player, a, Action.FOUND, 0, "暁商会"), "founding with 4,999c");
		that(company(c, player) == null, "a company without paying");
		c.emptyInventory(player);
		c.giveMoney(player, 100_000);
		// A banner in the hand becomes the crest
		int hand = player.getInventory().getFreeSlot();
		player.getInventory().setItem(hand, new ItemStack(Items.BANNER.red()));
		player.getInventory().setSelectedSlot(Math.min(hand, 8));
		same(TradeResult.SUCCESS, ask(c, player, a, Action.FOUND, 0, " 暁商会 "), "founding");
		CompanyS2C page = page(c, player);
		equal(95_000L, c.balance(player), "money after founding");
		CompanyS2C.View view = page.company().orElseThrow();
		same("暁商会", view.name(), "the name");
		that(view.crest().is(Items.BANNER.red()), "the crest: %s", view.crest());
		that(view.branches().size() == 1 && view.branches().getFirst().headquarters() && view.upkeep() == 0, "the branches: %s", view.branches());
		same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.FOUND, 0, "二つ目"), "a second company");
		same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.OPEN), "a branch where the headquarters is");
		same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.CLOSE), "closing the headquarters");
		same(TradeResult.INVALID_REQUEST, ask(c, player, b, Action.OPEN), "a branch at a market that is not open");

		// 71-3: branches
		ServerChapterCases.openAt(c, player, markets, 1);
		same(TradeResult.COMPANY_NO_BRANCH, ask(c, player, b, Action.DEPOSIT, 100, ""), "funds where there is no branch");
		equal(2_000L, page(c, player).terms().branchCost(), "the first branch's cost");
		same(TradeResult.SUCCESS, ask(c, player, b, Action.OPEN), "the first branch");
		equal(93_000L, c.balance(player), "money after a branch");
		ServerChapterCases.openAt(c, player, markets, 2);
		same(TradeResult.COMPANY_LIMIT, ask(c, player, third, Action.OPEN), "a third branch of a peddler");
		rank(c, player, MerchantRanks.GREAT);
		same(TradeResult.SUCCESS, ask(c, player, third, Action.OPEN), "a third branch of a great merchant");
		equal(89_000L, c.balance(player), "money after the second branch");

		// 71-4: funds
		same(TradeResult.INVALID_REQUEST, ask(c, player, third, Action.DEPOSIT, -5, ""), "a negative amount");
		same(TradeResult.INVALID_REQUEST, ask(c, player, third, Action.DEPOSIT, 0, ""), "nothing to put in");
		same(TradeResult.INSUFFICIENT_FUNDS, ask(c, player, third, Action.DEPOSIT, 500_000, ""), "more than the player has");
		same(TradeResult.SUCCESS, ask(c, player, third, Action.DEPOSIT, 1_500, ""), "1,500c into the funds");
		same(TradeResult.COMPANY_FUNDS, ask(c, player, third, Action.WITHDRAW, 1_501, ""), "more than the funds");
		same(TradeResult.SUCCESS, ask(c, player, third, Action.WITHDRAW, 500, ""), "500c out of the funds");
		equal(1_000L, company(c, player).funds(), "funds");
		equal(88_000L, c.balance(player), "money after the funds");

		// 71-7: move, close, rename, give up
		same(TradeResult.SUCCESS, ask(c, player, third, Action.MOVE), "moving the headquarters");
		equal(third.id(), company(c, player).headquarters(), "the headquarters");
		equal(86_000L, c.balance(player), "money after moving");
		same(TradeResult.SUCCESS, ask(c, player, third, Action.RENAME, 0, "あ".repeat(30)), "renaming");
		equal(CompanyService.MAX_NAME, company(c, player).name().length(), "length of a long name");
		ServerChapterCases.openAt(c, player, markets, 0);
		same(TradeResult.SUCCESS, ask(c, player, a, Action.CLOSE), "closing the old headquarters");
		equal(2, company(c, player).branches().size(), "branches after closing one");

		Tag saved = CompanyData.CODEC.encodeStart(c.server().registryAccess().createSerializationContext(NbtOps.INSTANCE), CompanyData.get(c.server())).getOrThrow();
		CompanyData.Company again = CompanyData.CODEC.parse(c.server().registryAccess().createSerializationContext(NbtOps.INSTANCE), saved).getOrThrow()
				.find(player.getUUID());
		that(again.funds() == 1_000 && again.headquarters() == third.id() && again.branches().size() == 2 && again.crest().equals(company(c, player).crest()),
				"after saving and loading: %s", again);

		same(TradeResult.SUCCESS, ask(c, player, a, Action.DISSOLVE), "giving up");
		that(company(c, player) == null && page(c, player).company().isEmpty(), "the company is still there");
		equal(87_000L, c.balance(player), "money after giving up");
		same(List.of("FOUNDED", "BRANCH_OPENED", "BRANCH_OPENED", "HEADQUARTERS_MOVED", "BRANCH_CLOSED", "DISSOLVED"),
				CHANGES.stream().map(e -> e.change().name()).toList(), "API events");
	}

	private static double points(ServerCtx c, ServerPlayer player, Market market) {
		return company(c, player).branch(market.id()).points(MarketClock.now(c.level()), 10);
	}

	private static void near(double expected, double actual, String what) {
		that(Math.abs(expected - actual) < 0.5, "%s: %.2f, not %.2f", what, actual, expected);
	}

	private static void share(ServerCtx c, ServerPlayer player, List<Market> markets) {
		ready(c, player, markets);
		Market a = markets.get(0), b = markets.get(1);
		same(TradeResult.SUCCESS, ask(c, player, a, Action.FOUND, 0, "暁商会"), "founding");
		long today = MarketClock.now(c.level()) / PriceModel.TICKS_PER_DAY;

		// Bought and sold on the screen
		Identifier good = c.tradableGood(a, 2, 2);
		long bought = c.trade(player, a, good, true, 2);
		near(bought * 0.5, points(c, player, a), "points of buying for " + bought);
		double before = points(c, player, a);
		a.shortages().remove(good);
		long sold = c.trade(player, a, good, false, 1);
		near(before + sold, points(c, player, a), "points of selling for " + sold);
		before = points(c, player, a);
		CompanyService.onTrade(player, a, 40, false, true);
		near(before + 80, points(c, player, a), "a shortage sale of 40c");
		CompanyService.onRequest(c.server(), player.getUUID(), a.id(), 50);
		near(before + 180, points(c, player, a), "a request of 50c");
		CompanyService.onShopSale(c.server(), player.getUUID(), a, 100);
		near(before + 205, points(c, player, a), "a shop sale of 100c");
		CompanyService.onTrade(player, b, 1_000, false, false); // no branch there
		equal(1, company(c, player).branches().size(), "branches");

		// At most 2,000 a day
		c.forget(player);
		CompanyService.onTrade(player, a, 50_000, false, false);
		near(2_000, points(c, player, a), "points after a huge sale");
		int level = a.level();
		double rest = CompanyMath.rivalPoints(level, 1);
		int tier = CompanyMath.tier(2_000 / (2_000 + rest));
		that(tier > 0 && c.gotMessage(player, "message.ak_trade_expansion.company.tier"), "no message about tier %d", tier);
		c.forget(player);
		CompanyService.onTrade(player, a, 50_000, false, false);
		near(2_000, points(c, player, a), "points after another one");
		that(!c.gotMessage(player, "message.ak_trade_expansion.company.tier"), "told of the tier twice");

		// Half after ten days, and the next day's points count again
		c.registry().addClockOffset(10L * PriceModel.TICKS_PER_DAY);
		near(1_000, points(c, player, a), "points after ten days");
		CompanyService.onTrade(player, a, 600, false, false);
		near(1_600, points(c, player, a), "points of another day");
		that(MarketClock.now(c.level()) / PriceModel.TICKS_PER_DAY == today + 10, "the clock");

		// The ranking
		ServerChapterCases.openAt(c, player, markets, 0);
		CompanyS2C page = page(c, player);
		CompanyS2C.Share own = page.shares().stream().filter(CompanyS2C.Share::own).findFirst().orElseThrow();
		near(1_600, own.points(), "own points on the page");
		equal((int) (1_600 / (1_600 + CompanyMath.rivalPoints(a.level(), 1)) * 1000), own.permille(), "own share");
		int sum = page.shares().stream().mapToInt(CompanyS2C.Share::permille).sum();
		that(sum <= 1000 && sum >= 1000 - page.shares().size(), "the shares add up to %d", sum);
		for (int i = 1; i < page.shares().size(); i++) that(page.shares().get(i - 1).points() >= page.shares().get(i).points(), "not sorted: %s", page.shares());
		that(page.shares().stream().anyMatch(s -> s.guild().isPresent()), "no guild in the ranking");

		// Another player's company: only from 10%
		ServerPlayer other = c.player(player.blockPosition());
		c.atCleanUp(() -> CompanyData.get(c.server()).all().removeIf(co -> co.owner().equals(other.getUUID())));
		if (!other.getUUID().equals(player.getUUID())) {
			c.openStall(other, a.stalls().iterator().next());
			c.command(other, "aktradeex reputation set 400");
			rank(c, other, MerchantRanks.PEDDLER);
			c.giveMoney(other, 6_000);
			same(TradeResult.SUCCESS, ask(c, other, a, Action.FOUND, 0, "宵商会"), "another player's company");
			ask(c, player, a, Action.LIST);
			that(page(c, player).shares().stream().noneMatch(s -> s.name().getString().equals("宵商会")), "a company nobody knows is listed");
			CompanyData.get(c.server()).find(other.getUUID()).branch(a.id()).setPoints(5_000, MarketClock.now(c.level()));
			ask(c, player, a, Action.LIST);
			that(page(c, player).shares().stream().anyMatch(s -> s.name().getString().equals("宵商会") && s.player() && !s.own()), "the other company is missing");
		}

		c.forget(player);
		LedgerService.send(player, true);
		CompanyS2C.View view = c.payloads(player, NotebookS2C.class).getLast().company().orElseThrow();
		same("暁商会", view.name(), "the notebook's company");
	}

	private static void nextDay(ServerCtx c, ServerPlayer player) {
		c.registry().addClockOffset(PriceModel.TICKS_PER_DAY);
		c.forget(player);
		CompanyService.update(c.server());
	}

	private static void upkeep(ServerCtx c, ServerPlayer player, List<Market> markets) {
		ready(c, player, markets);
		Market a = markets.get(0), b = markets.get(1), third = markets.get(2);
		int staff = StaffService.maxPerPlayer(c.server(), player.getUUID());
		same(TradeResult.SUCCESS, ask(c, player, a, Action.FOUND, 0, "暁商会"), "founding");
		for (int i = 1; i <= 2; i++) {
			ServerChapterCases.openAt(c, player, markets, i);
			same(TradeResult.SUCCESS, ask(c, player, markets.get(i), Action.OPEN), "branch " + i);
		}
		equal(staff + 1, StaffService.maxPerPlayer(c.server(), player.getUUID()), "staff limit with two branches");
		equal(160L, page(c, player).company().orElseThrow().upkeep(), "the upkeep of two branches");
		same(TradeResult.SUCCESS, ask(c, player, third, Action.DEPOSIT, 250, ""), "funds");
		CompanyData.Company co = company(c, player);
		CompanyService.update(c.server());
		equal(250L, co.funds(), "funds on the day of founding");
		nextDay(c, player);
		equal(90L, co.funds(), "funds after a day");
		CompanyService.update(c.server());
		equal(90L, co.funds(), "charged twice on one day");
		equal(1, CompanyService.reportLines(player).size(), "report lines");

		// Only one of the two can be paid: the younger closes
		nextDay(c, player);
		equal(10L, co.funds(), "funds after two days");
		that(!co.branch(b.id()).closed() && co.branch(third.id()).closed() && !co.branch(a.id()).closed(), "the wrong branch closed");
		that(c.gotMessage(player, "message.ak_trade_expansion.company.closed"), "no message about the closed branch");
		equal(staff, StaffService.maxPerPlayer(c.server(), player.getUUID()), "staff limit with a closed branch");
		equal(2, CompanyService.reportLines(player).size(), "report lines with a closed branch");
		CompanyService.onTrade(player, third, 100, false, false);
		near(0, points(c, player, third), "points of a closed branch");
		same(TradeResult.SUCCESS, ask(c, player, third, Action.DEPOSIT, 100, ""), "more funds");
		that(!co.branch(third.id()).closed() && co.funds() == 30, "not open again: funds %d", co.funds());
		that(c.gotMessage(player, "message.ak_trade_expansion.company.reopened"), "no message about opening again");
		CompanyService.onTrade(player, third, 100, false, false);
		near(100, points(c, player, third), "points after opening again");

		// 71-8: off
		c.config(cfg -> cfg.company.enabled = false);
		nextDay(c, player);
		equal(30L, co.funds(), "upkeep while off");
		CompanyService.onTrade(player, a, 100, false, false);
		near(0, points(c, player, a), "points while off");
		same(TradeResult.NOT_AVAILABLE, ask(c, player, third, Action.DEPOSIT, 100, ""), "putting in while off");
		same(TradeResult.SUCCESS, ask(c, player, third, Action.WITHDRAW), "taking everything out while off");
		equal(0L, co.funds(), "funds after taking everything");
		c.config(cfg -> cfg.company.enabled = true);

		// 71-7: markets gone: the branch of 4,000c, then the headquarters
		c.registry().remove(third.id());
		c.forget(player);
		CompanyService.update(c.server());
		that(co.branch(third.id()) == null && c.gotMessage(player, "message.ak_trade_expansion.company.gone"), "the branch outlived its market");
		equal(2_000L - (co.branch(b.id()).closed() ? 0 : 80), co.funds(), "half of 4,000c came back (and a day's upkeep was paid)");
		c.registry().remove(a.id());
		CompanyService.update(c.server());
		equal(b.id(), co.headquarters(), "the headquarters after its market was gone");
	}
}
