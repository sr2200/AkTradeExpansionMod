package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.company.CompanyData;
import com.akf.tradeexpansion.company.CompanyMatches;
import com.akf.tradeexpansion.company.CompanyService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.rival.RivalService;
import com.akf.tradeexpansion.network.CompanyRequestC2S;
import com.akf.tradeexpansion.network.CompanyRequestC2S.Action;
import com.akf.tradeexpansion.network.CompanyS2C;
import com.akf.tradeexpansion.notebook.Ledger;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.network.NotebookS2C;
import com.akf.tradeexpansion.staff.StaffRequests;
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
	private static final List<TradeExpansionEvents.CompanyMatchEnded> MATCHES = new ArrayList<>();
	private static boolean matchListening;

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("company_found", List.of("71-2", "71-3", "71-4", "71-7", "71-8"),
				"位が見習い・評判が足りない・名前が空・お金が足りない時は創業を断られて何も減らず、条件がそろうと 5,000c で創業でき、2つ目は作れず、"
						+ "手に持った旗が紋になり、2つ目の村の支店は 2,000c、行商人は本店を入れて2つまで、大商人なら3つ目が 4,000c で出せ、"
						+ "資金の出し入れは支店のある村でだけでき、持っている額より多くは出せず、本店を移す（2,000c）・支店を閉める・名前を変える・"
						+ "たたむと資金が戻り、創業・支店・移転・閉鎖・たたむで API のイベントが来て、保存データを書き出して読み直しても残ること",
				ctx -> {
					ctx.config(cfg -> {
						cfg.wallet.capacity = 1_000_000;
						cfg.company.matchChancePerDay = 0; // 71-11 has its own case
					});
					ServerChapterCases.markets(ctx, THREE, ServerCompanyCases::found);
				}));
		cases.add(partial("company_share", List.of("71-6", "71-9"),
				"本店の村で売る（1c で1点）・買う（0.5点）・品不足の品を売る（2点）・依頼（2点）・店の棚（0.25点）で商い点が増え、支店の無い村では増えず、"
						+ "1日 2,000 点で止まって次の日にまた増え、10日で半分になり、勢力が 10%・30%・50% になると一度だけ知らせが出て、"
						+ "村の順位に商会と8つの商会（扱う品のある所）が割合の大きい順に出て合計が 100% になり、ほかの人の商会は 10% から載り、"
						+ "手帳に商会のページが届くこと（雇い人とトロッコの点は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.wallet.capacity = 1_000_000;
						cfg.company.matchChancePerDay = 0; // 71-11 has its own case
					});
					ServerChapterCases.markets(ctx, TWO, ServerCompanyCases::share);
				}));
		cases.add(partial("company_upkeep", List.of("71-5", "71-7", "71-8", "71-9"),
				"1日ごとに本店以外の支店1つにつき 80c が資金から引かれ（同じ日には一度だけ）、足りないと「休業」の知らせが出て点が増えず、雇い人の枠も戻り、"
						+ "資金を入れると今日の分を払って再開し、朝の日報の行に維持費と休業の数が出て、company.enabled を OFF にすると維持費も点も止まるが"
						+ "資金は引き出せ、市場が消えると費用の半分が資金に戻って支店が消え、本店の市場なら残った支店が本店になること",
				ctx -> {
					ctx.config(cfg -> {
						cfg.wallet.capacity = 1_000_000;
						cfg.company.matchChancePerDay = 0; // 71-11 has its own case
					});
					ServerChapterCases.markets(ctx, THREE, ServerCompanyCases::upkeep);
				}));
		cases.add(partial("company_match", List.of("71-11", "71-12", "71-13", "71-14", "71-15", "71-16"),
				"確率1の時、訪れた支店の村で商会が勝負を挑み（目標が company.matchMinGoal より低い勝負は挑まれない）、断ると何も減らず7日は挑まれないこと。まだ勝っていない商会が先に挑み、全部に勝った後もまた挑んでくること。集めにくい品（ファントムの皮膜）があっても目標が少ししか上がらないこと。資金が足りない・目標の違う古い画面の要求では受けられず、受けると参加費だけ資金が減ること。"
						+ "相手の品の売りが足され、買いは引かれ、ほかの品・ほかの村は数えず、受ける前の買い占めも引かれること。目標に届くと参加費の3倍と 1,000点が入り、その商会は7日間その村で動きを始めず、"
						+ "次の流行でその品が人気になること。7日で届かないと負けになり、不人気になること。市場が消える・OFF にすると参加費が戻ること（本人がいない時の知らせは見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.wallet.capacity = 1_000_000;
						cfg.company.matchChancePerDay = 0;
						cfg.company.branchUpkeep = 0;
					});
					ServerChapterCases.markets(ctx, TWO, ServerCompanyCases::match);
				}));
		cases.add(partial("company_rank", List.of("71-19", "71-20", "71-21", "71-22"),
				"支店2・「有力」の村1・勝った商会1で格が「中堅」に上がって知らせが出て、勢力が減っても下がらないこと。中堅になる前は方針を選べず、"
						+ "選ぶとその品を自分で売った点だけ1.5倍になり（買いとほかの品は同じ）、5日は変えられないこと。「有力」の村だけに次の依頼の補充で注文が1件来て、"
						+ "ふつうの依頼の数を減らさず、方針の品で、村が売っていない品だけで、ほかの人には見えず届けられず、持ち主が届けると報酬が入り、支店を閉めると消えること。注文の報酬は 2,000c までで、高い品は数が減ること。"
						+ "「筆頭」の村で次の流行を2つから選べ、1回だけで、次の期間にその品が人気になること",
				ctx -> {
					ctx.config(cfg -> {
						cfg.wallet.capacity = 1_000_000;
						cfg.company.matchChancePerDay = 0;
						cfg.company.branchUpkeep = 0;
					});
					ServerChapterCases.markets(ctx, THREE, ServerCompanyCases::ranks);
				}));
		cases.add(partial("company_hall", List.of("71-29", "71-30", "71-31", "71-32", "71-33"),
				"「商会の本店」は、商会が無い・格が中堅・この村が本店でない時は断られて建たず、本店の村で格が大手なら建ち、商会の紋の旗が掛かり、勝った商会と支店の品が名前つきの額縁に出ること。"
						+ "本店の1日の商い点の上限が 2,000 から 3,000 に増えること。勝負に勝つと額縁が増え、紋を変えると建物の旗も変わり、看板を使うと記録の1行が出て商会のページが開き、たたむと額縁が無くなること。"
						+ "記念像は格が大手では断られ、地域一番なら 50,000c で名前つきの像が手に入り、置いて右クリックすると名前が出て、壊すと同じ名前と説明の像が戻ること。進捗5つが取れること。"
						+ "company.enabled を OFF にすると、建てていない本店は一覧に出ないこと（見た目と、ほかの人の商会への効果は見ていない）",
				ctx -> {
					ctx.config(cfg -> {
						cfg.wallet.capacity = 1_000_000;
						cfg.company.matchChancePerDay = 0;
						cfg.company.branchUpkeep = 0;
					});
					ServerDevelopmentCases.town(ctx, ServerCompanyCases::hall);
				}));
		return cases;
	}

	private static List<String> framed(ServerCtx c, com.akf.tradeexpansion.development.Facility f) {
		return com.akf.tradeexpansion.company.CompanyHall.frames(c.level(), f.box()).stream()
				.map(frame -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(frame.getItem().getItem()).getPath()).sorted().toList();
	}

	/** Banners of the colour in the building's box. */
	private static int banners(ServerCtx c, com.akf.tradeexpansion.development.Facility f, net.minecraft.world.item.DyeColor colour) {
		var box = f.box();
		int n = 0;
		for (var p : net.minecraft.core.BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (c.level().getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.AbstractBannerBlock b && b.getColor() == colour) n++;
		}
		return n;
	}

	private static void hold(ServerPlayer player, ItemStack stack) {
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
	}

	/** AF-10: the hall at the headquarters and the statue. */
	private static void hall(ServerCtx c, ServerPlayer player, Market market, net.minecraft.core.BlockPos stall) {
		Identifier id = com.akf.tradeexpansion.TradeExpansion.id("company_hall");
		c.atCleanUp(() -> CompanyData.get(c.server()).all().removeIf(co -> co.owner().equals(player.getUUID())));
		ServerDevelopmentCases.builder(c, player, market);
		c.command(player, "aktradeex reputation set 400");
		rank(c, player, MerchantRanks.GREAT);
		c.emptyInventory(player);
		c.giveMoney(player, 200_000);

		// 71-29: who may build it
		same(TradeResult.COMPANY_HALL, ServerDevelopmentCases.build(c, player, market, id), "building without a company");
		hold(player, new ItemStack(Items.BANNER.red()));
		ServerAdvancementCases.notYet(c, player, "company_founded");
		same(TradeResult.SUCCESS, ask(c, player, market, Action.FOUND, 0, "暁商会"), "founding");
		CompanyData.Company co = company(c, player);
		days(c, player, 0);
		ServerAdvancementCases.done(c, player, "company_founded", "after founding");
		com.akf.tradeexpansion.company.CompanyRanks.set(player, 2);
		same(TradeResult.COMPANY_HALL, ServerDevelopmentCases.build(c, player, market, id), "building at the second rank");
		com.akf.tradeexpansion.company.CompanyRanks.set(player, 3);
		long headquarters = co.headquarters();
		field(co, "headquarters", headquarters + 1_000_000);
		same(TradeResult.COMPANY_HALL, ServerDevelopmentCases.build(c, player, market, id), "building away from the headquarters");
		field(co, "headquarters", headquarters);
		c.config(cfg -> cfg.company.enabled = false);
		that(ServerDevelopmentCases.view(c, player, stall).facilities().stream().noneMatch(f -> f.id().equals(id.toString())), "the hall is listed with companies off");
		c.config(cfg -> cfg.company.enabled = true);
		that(ServerDevelopmentCases.view(c, player, stall).facilities().stream().anyMatch(f -> f.id().equals(id.toString())), "the hall is not listed");

		// 71-31: the most points a day before and after
		CompanyData.Branch branch = co.branch(market.id());
		co.matches().beaten().add(com.akf.tradeexpansion.TradeExpansion.id("harvest"));
		days(c, player, 1);
		CompanyService.onTrade(player, market, market.goods().keySet().iterator().next(), 100_000, false, false);
		near(2_000, branch.today(com.akf.tradeexpansion.rival.RivalService.day(MarketClock.now(c.level()))), "points of a day without the hall");
		ServerAdvancementCases.notYet(c, player, "company_hall");
		ServerDevelopmentCases.buildAndComplete(c, player, market, id);
		var f = market.facilities().get(id);
		CompanyService.onTrade(player, market, market.goods().keySet().iterator().next(), 100_000, false, false);
		near(3_000, branch.today(com.akf.tradeexpansion.rival.RivalService.day(MarketClock.now(c.level()))), "points of a day with the hall");
		ask(c, player, market, Action.LIST);
		equal(3_000L, page(c, player).company().orElseThrow().branches().getFirst().cap(), "the limit on the page");
		days(c, player, 0);
		ServerAdvancementCases.done(c, player, "company_hall", "after building the hall");

		// 71-30: the crest and the records
		that(banners(c, f, net.minecraft.world.item.DyeColor.RED) >= 3, "%d banners of the company", banners(c, f, net.minecraft.world.item.DyeColor.RED));
		same(List.of("bell", "hay_block"), framed(c, f), "the frames");
		for (var frame : com.akf.tradeexpansion.company.CompanyHall.frames(c.level(), f.box())) {
			that(frame.getItem().has(net.minecraft.core.component.DataComponents.CUSTOM_NAME), "%s has no name", frame.getItem());
		}
		same(TradeResult.SUCCESS, ask(c, player, market, Action.DEPOSIT, 10_000, ""), "funds");
		CompanyData.Match m = challenge(c, player, market);
		if (m.guild().getPath().equals("harvest")) co.matches().beaten().clear();
		same(TradeResult.SUCCESS, ask(c, player, market, Action.MATCH_ACCEPT, m.goal(), ""), "accepting");
		RivalGuilds.Guild guild = RivalGuilds.get(m.guild());
		CompanyMatches.onTrade(player, market, market.goods().keySet().stream().filter(guild::dealsIn).findFirst().orElseThrow(), m.goal(), false, MarketClock.now(c.level()));
		days(c, player, 0);
		that(co.matches().beaten().contains(m.guild()), "the match was not won");
		equal(1 + co.matches().beaten().size(), framed(c, f).size(), "frames after winning");
		ServerAdvancementCases.done(c, player, "company_match_won", "after winning");
		hold(player, new ItemStack(Items.BANNER.blue()));
		same(TradeResult.SUCCESS, ask(c, player, market, Action.CREST), "another crest");
		that(banners(c, f, net.minecraft.world.item.DyeColor.BLUE) >= 3 && banners(c, f, net.minecraft.world.item.DyeColor.RED) == 0, "the hall kept the old crest");
		hold(player, ItemStack.EMPTY);
		player.closeContainer();
		com.akf.tradeexpansion.company.CompanyHall.frames(c.level(), f.box()).getFirst().discard(); // a lost frame comes back
		c.forget(player);
		player.teleportTo(f.core().getX() + 0.5, f.core().getY(), f.core().getZ() + 0.5);
		c.click(player, f.core(), net.minecraft.core.Direction.UP);
		that(c.gotMessage(player, "message.ak_trade_expansion.company.hall.record"), "the sign tells nothing: %s", c.messages(player));
		that(player.containerMenu instanceof com.akf.tradeexpansion.menu.MarketMenu menu && menu.initialTab().equals("company"), "the sign did not open the company page");
		equal(1 + co.matches().beaten().size(), framed(c, f).size(), "frames after using the sign");
		player.closeContainer();

		// 71-32: the statue
		same(TradeResult.COMPANY_STATUE, askAt(c, player, market, Action.STATUE), "a statue at the third rank");
		com.akf.tradeexpansion.company.CompanyRanks.set(player, 4);
		co.matches().beaten().clear();
		co.matches().beaten().addAll(RivalGuilds.all().keySet());
		days(c, player, 0);
		ServerAdvancementCases.done(c, player, "company_top", "at the top rank");
		ServerAdvancementCases.done(c, player, "company_all_beaten", "after beating every guild");
		long money = c.balance(player);
		same(TradeResult.SUCCESS, askAt(c, player, market, Action.STATUE), "a statue");
		equal(50_000L, money - c.balance(player), "price of the statue");
		var item = com.akf.tradeexpansion.registry.ModBlocks.COMPANY_STATUE.asItem();
		ItemStack statue = player.getInventory().getNonEquipmentItems().stream().filter(s -> s.is(item)).findFirst().orElseThrow().copy();
		that(statue.getHoverName().getString().contains("暁商会") || statue.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME), "the statue has no name");
		c.emptyInventory(player);
		player.closeContainer();
		var at = stall.offset(3, 0, 3);
		hold(player, statue.copy());
		player.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 2.5);
		c.click(player, at.below(), net.minecraft.core.Direction.UP);
		that(c.level().getBlockState(at).is(com.akf.tradeexpansion.registry.ModBlocks.COMPANY_STATUE), "the statue was not placed: %s", c.level().getBlockState(at));
		hold(player, ItemStack.EMPTY);
		c.forget(player);
		c.click(player, at, net.minecraft.core.Direction.SOUTH);
		that(c.gotMessage(player, "company.ak_trade_expansion.statue"), "the statue tells nothing: %s", c.messages(player));
		hold(player, new ItemStack(Items.IRON_PICKAXE));
		that(ServerDevelopmentCases.breakBlock(player, at), "the statue does not break");
		var dropped = c.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(3));
		List<ItemStack> drops = dropped.stream().map(net.minecraft.world.entity.item.ItemEntity::getItem).map(ItemStack::copy).toList();
		dropped.forEach(net.minecraft.world.entity.Entity::discard);
		that(drops.size() == 1 && ItemStack.isSameItemSameComponents(drops.getFirst(), statue), "broken, it gives %s, not %s", drops, statue);

		same(TradeResult.SUCCESS, askAt(c, player, market, Action.DISSOLVE), "giving it up");
		equal(0, framed(c, f).size(), "frames without a company");
	}

	private static TradeResult askAt(ServerCtx c, ServerPlayer player, Market market, Action action) {
		ServerDevelopmentCases.ensureOpen(c, player, market);
		return ask(c, player, market, action);
	}

	private static void field(Object of, String name, Object value) {
		try {
			var field = of.getClass().getDeclaredField(name);
			field.setAccessible(true);
			field.set(of, value);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot set " + name, e);
		}
	}

	private static com.akf.tradeexpansion.quest.Request order(Market market) {
		return market.requests().stream().filter(com.akf.tradeexpansion.quest.Request::isOrder).findFirst().orElse(null);
	}

	private static TradeResult deliver(ServerCtx c, ServerPlayer player, Market market, int id) {
		c.forget(player);
		com.akf.tradeexpansion.quest.QuestService.deliver(player, new com.akf.tradeexpansion.network.QuestDeliverC2S(market.id(), id, false, false));
		return c.payloads(player, com.akf.tradeexpansion.network.QuestResultS2C.class).getLast().result();
	}

	private static void ranks(ServerCtx c, ServerPlayer player, List<Market> markets) {
		ready(c, player, markets);
		Market a = markets.get(0), b = markets.get(1);
		same(TradeResult.SUCCESS, ask(c, player, a, Action.FOUND, 0, "暁商会"), "founding");
		CompanyData.Company co = company(c, player);
		Identifier guild = RivalGuilds.all().keySet().iterator().next();

		// 71-19: the rank
		String group = com.akf.tradeexpansion.quest.TrendService.candidates(a, 1).stream().filter(g -> a.goods().keySet().stream().anyMatch(id -> regular(id)
				&& !com.akf.tradeexpansion.data.GoodsGroups.contains(g, id))).findFirst().orElseThrow().toString();
		same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.POLICY, 0, group), "a policy at the first rank");
		that(page(c, player).choices().orElseThrow().groups().isEmpty(), "groups to choose at the first rank");
		ServerChapterCases.openAt(c, player, markets, 1);
		same(TradeResult.SUCCESS, ask(c, player, b, Action.OPEN), "a branch");
		co.matches().beaten().add(guild);
		days(c, player, 0);
		equal(1, co.rank(), "rank without an influential village");
		co.branch(a.id()).setPoints(CompanyMath.rivalPoints(a.level(), 1) * 0.45, MarketClock.now(c.level())); // 31%
		days(c, player, 0);
		that(co.rank() == 2 && c.gotMessage(player, "message.ak_trade_expansion.company.rank"), "not of the second rank: %d", co.rank());
		co.branch(a.id()).setPoints(0, MarketClock.now(c.level()));
		days(c, player, 0);
		equal(2, co.rank(), "rank after losing the village");
		that(!c.gotMessage(player, "message.ak_trade_expansion.company.rank"), "told of the rank twice");

		// 71-20: the policy
		ServerChapterCases.openAt(c, player, markets, 0);
		same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.POLICY, 0, "ak_trade_expansion:nothing"), "a group that does not exist");
		same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.POLICY, 0, "No Such:ID"), "no id at all");
		same(TradeResult.SUCCESS, ask(c, player, a, Action.POLICY, 0, group), "the policy");
		Identifier policy = co.branch(a.id()).policy();
		same(group, policy.toString(), "the branch's policy");
		equal(5, page(c, player).choices().orElseThrow().policyDays(), "days until it can be changed");
		Identifier theirs = a.goods().keySet().stream().filter(id -> com.akf.tradeexpansion.data.GoodsGroups.contains(policy, id)).findFirst().orElseThrow();
		Identifier other = a.goods().keySet().stream().filter(id -> !com.akf.tradeexpansion.data.GoodsGroups.contains(policy, id)).findFirst().orElseThrow();
		CompanyService.onTrade(player, a, theirs, 100, false, false);
		near(150, points(c, player, a), "points of selling its goods");
		CompanyService.onTrade(player, a, other, 100, false, false);
		near(250, points(c, player, a), "points of selling others");
		CompanyService.onTrade(player, a, theirs, 100, true, false);
		near(300, points(c, player, a), "points of buying its goods");
		String second = com.akf.tradeexpansion.quest.TrendService.candidates(a, 1).stream().map(Identifier::toString).filter(g -> !g.equals(group)).findFirst().orElse(null);
		if (second != null) same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.POLICY, 0, second), "another policy the same day");

		// 71-21: orders, only where the company is influential
		co.branch(a.id()).setPoints(10, MarketClock.now(c.level()));
		c.registry().addClockOffset(PriceModel.TICKS_PER_DAY);
		MarketUpkeep.touch(c.level(), a);
		that(order(a) == null, "an order where the company is not influential");
		co.branch(a.id()).setPoints(CompanyMath.rivalPoints(a.level(), 1) * 0.6, MarketClock.now(c.level()));
		c.registry().addClockOffset(PriceModel.TICKS_PER_DAY);
		MarketUpkeep.touch(c.level(), a);
		var order = order(a);
		that(order != null, "no order for the policy %s", group);
		equal(1L, a.requests().stream().filter(com.akf.tradeexpansion.quest.Request::isOrder).count(), "orders");
		equal((long) TradeExpansionConfig.get().quest.maxPerMarket, a.requests().stream().filter(r -> !r.isTransport() && !r.isAdventure() && !r.isRelief() && !r.isOrder()).count(),
				"other requests");
		var def = com.akf.tradeexpansion.data.GoodsCatalog.get(order.goods());
		that(com.akf.tradeexpansion.data.GoodsGroups.contains(policy, order.goods()) && (a.good(order.goods()) == null || !def.buy()), "ordered: %s", order.goods());
		checkOrder(order);
		// v2.39: whatever is ordered, it pays at most so much, and what is too dear for that is not ordered at all
		for (Identifier any : com.akf.tradeexpansion.data.GoodsGroups.all().keySet()) {
			for (int seed = 0; seed < 100; seed++) {
				var o = com.akf.tradeexpansion.quest.QuestService.createOrder(c.registry(), a, any, player.getUUID(), new java.util.Random(seed), MarketClock.now(c.level()));
				if (o == null) continue;
				checkOrder(o);
				that(!o.goods().getPath().equals("diamond_chestplate"), "a diamond chestplate ordered");
			}
		}
		ServerPlayer stranger = c.player(player.blockPosition());
		if (!stranger.getUUID().equals(player.getUUID())) {
			c.openStall(stranger, a.stalls().iterator().next());
			that(c.lastSnapshot(stranger).requests().stream().noneMatch(r -> r.request().isOrder()), "somebody else sees the order");
			same(TradeResult.NOT_AVAILABLE, deliver(c, stranger, a, order.id()), "somebody else delivering");
		}
		ServerChapterCases.openAt(c, player, markets, 0);
		that(c.lastSnapshot(player).requests().stream().anyMatch(r -> r.request().isOrder() && !r.locked()), "the owner does not see the order");
		same(TradeResult.INSUFFICIENT_ITEMS, deliver(c, player, a, order.id()), "delivering nothing");
		c.emptyInventory(player);
		int max = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(def.item())).getMaxStackSize();
		int left = Math.min(order.quantity(), 30 * max);
		if (left == order.quantity()) {
			while (left > 0) {
				player.getInventory().add(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(def.item()), Math.min(left, max)));
				left -= max;
			}
			same(TradeResult.SUCCESS, deliver(c, player, a, order.id()), "delivering the order");
			that(c.balance(player) >= order.reward() && order(a) == null, "paid %d for %d", c.balance(player), order.reward());
			MarketUpkeep.touch(c.level(), a);
			that(order(a) == null, "another order the same day");
		}

		// 71-22: the next trend
		co.branch(a.id()).setPoints(CompanyMath.rivalPoints(a.level(), 1) * 0.9, MarketClock.now(c.level()));
		ask(c, player, a, Action.LIST);
		that(page(c, player).choices().orElseThrow().trends().isEmpty(), "a trend to choose below half of the trade");
		co.branch(a.id()).setPoints(CompanyMath.rivalPoints(a.level(), 1) * 3, MarketClock.now(c.level()));
		ask(c, player, a, Action.LIST);
		var choices = page(c, player).choices().orElseThrow();
		int possible = com.akf.tradeexpansion.quest.TrendService.candidates(a, TradeExpansionConfig.get().trend.minGoods).size();
		that(choices.trends().size() == Math.min(2, Math.max(0, possible - 1)), "%d trends to choose of %d", choices.trends().size(), possible);
		if (!choices.trends().isEmpty()) {
			equal(2, CompanyService.reportLines(player).size(), "report lines: the upkeep and a trend to choose");
			Identifier next = choices.trends().getLast().group();
			same(TradeResult.SUCCESS, ask(c, player, a, Action.TREND, 0, next.toString()), "the next trend");
			that(page(c, player).choices().orElseThrow().trends().isEmpty() && page(c, player).choices().orElseThrow().nextTrend().filter(next::equals).isPresent(),
					"the page after choosing: %s", page(c, player).choices());
			same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.TREND, 0, choices.trends().getFirst().group().toString()), "choosing twice");
			c.registry().addClockOffset((long) (TradeExpansionConfig.get().trend.durationDays * PriceModel.TICKS_PER_DAY));
			MarketUpkeep.touch(c.level(), a);
			that(a.trends().getOrDefault(next, 1.0) > 1, "%s is not in fashion: %s", next, a.trends());
		}

		// The order goes with the branch
		c.giveMoney(player, 10_000);
		c.config(cfg -> cfg.company.halfLifeDays = 0);
		if (second != null) {
			ServerChapterCases.openAt(c, player, markets, 0);
			same(TradeResult.SUCCESS, ask(c, player, a, Action.POLICY, 0, second), "another policy after five days");
			c.registry().addClockOffset(PriceModel.TICKS_PER_DAY);
			MarketUpkeep.touch(c.level(), a);
		}
		ServerChapterCases.openAt(c, player, markets, 1);
		same(TradeResult.SUCCESS, ask(c, player, b, Action.MOVE), "moving the headquarters");
		ServerChapterCases.openAt(c, player, markets, 0);
		same(TradeResult.SUCCESS, ask(c, player, a, Action.CLOSE), "closing the branch");
		MarketUpkeep.touch(c.level(), a);
		that(order(a) == null, "the order is still there without the branch");
	}

	private static boolean regular(Identifier id) {
		var def = com.akf.tradeexpansion.data.GoodsCatalog.get(id);
		return def != null && def.autoAdd().isEmpty();
	}

	private static void same(Object expected, Object actual, String what) {
		that(expected.equals(actual), "%s: expected %s but was %s", what, expected, actual);
	}

	static TradeResult ask(ServerCtx c, ServerPlayer player, Market market, Action action, long amount, String name) {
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

	static CompanyData.Company company(ServerCtx c, ServerPlayer player) {
		return CompanyData.get(c.server()).find(player.getUUID());
	}

	/** The player has good standing at every market, the money, and gives the company up after the case. */
	static void ready(ServerCtx c, ServerPlayer player, List<Market> markets) {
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
		CompanyService.onTrade(player, a, null, 40, false, true);
		near(before + 80, points(c, player, a), "a shortage sale of 40c");
		CompanyService.onRequest(c.server(), player.getUUID(), a.id(), 50);
		near(before + 180, points(c, player, a), "a request of 50c");
		CompanyService.onShopSale(c.server(), player.getUUID(), a, 100);
		near(before + 205, points(c, player, a), "a shop sale of 100c");
		CompanyService.onTrade(player, b, null, 1_000, false, false); // no branch there
		equal(1, company(c, player).branches().size(), "branches");

		// At most 2,000 a day
		c.forget(player);
		CompanyService.onTrade(player, a, null, 50_000, false, false);
		near(2_000, points(c, player, a), "points after a huge sale");
		int level = a.level();
		double rest = CompanyMath.rivalPoints(level, 1);
		int tier = CompanyMath.tier(2_000 / (2_000 + rest));
		that(tier > 0 && c.gotMessage(player, "message.ak_trade_expansion.company.tier"), "no message about tier %d", tier);
		c.forget(player);
		CompanyService.onTrade(player, a, null, 50_000, false, false);
		near(2_000, points(c, player, a), "points after another one");
		that(!c.gotMessage(player, "message.ak_trade_expansion.company.tier"), "told of the tier twice");

		// Half after ten days, and the next day's points count again
		c.registry().addClockOffset(10L * PriceModel.TICKS_PER_DAY);
		near(1_000, points(c, player, a), "points after ten days");
		CompanyService.onTrade(player, a, null, 600, false, false);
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

	private static void days(ServerCtx c, ServerPlayer player, int days) {
		c.registry().addClockOffset(days * PriceModel.TICKS_PER_DAY);
		c.forget(player);
		CompanyService.update(c.server());
	}

	private static boolean told(ServerCtx c, ServerPlayer player, String what) {
		return c.gotMessage(player, "message.ak_trade_expansion.company.match." + what);
	}

	/** A guild's challenge at the market, the first guild that can. */
	private static CompanyData.Match challenge(ServerCtx c, ServerPlayer player, Market market) {
		c.forget(player);
		that(CompanyMatches.challenge(player, market, null) == null && told(c, player, "offer"), "no guild challenges the company");
		return company(c, player).matches().current();
	}

	private static void match(ServerCtx c, ServerPlayer player, List<Market> markets) {
		ready(c, player, markets);
		if (!matchListening) {
			matchListening = true;
			TradeExpansionEvents.COMPANY_MATCH_ENDED.register(MATCHES::add);
		}
		MATCHES.clear();
		Market a = markets.get(0), b = markets.get(1);
		same(TradeResult.SUCCESS, ask(c, player, a, Action.FOUND, 0, "暁商会"), "founding");
		same(TradeResult.SUCCESS, ask(c, player, a, Action.DEPOSIT, 100, ""), "funds");
		CompanyData.Company co = company(c, player);

		// 71-11: a challenge of its own, turned down, and none for a week
		days(c, player, 1);
		that(co.matches().current() == null, "a challenge with a chance of 0");
		c.config(cfg -> {
			cfg.company.matchChancePerDay = 1;
			cfg.company.matchMinGoal = 1_000_000_000L;
		});
		a.setLastVisit(MarketClock.now(c.level()));
		days(c, player, 1);
		that(co.matches().current() == null, "a challenge with a goal below company.matchMinGoal");
		c.config(cfg -> cfg.company.matchMinGoal = 500);
		co.matches().beaten().addAll(RivalGuilds.all().keySet()); // all beaten: they come again
		a.setLastVisit(MarketClock.now(c.level()));
		days(c, player, 1);
		CompanyData.Match offer = co.matches().current();
		that(offer != null && offer.market() == a.id() && !offer.accepted() && told(c, player, "offer"), "no challenge at the village visited");
		that(offer.goal() >= 500 && offer.fee() <= offer.goal() / 2 && offer.fee() <= 500L * a.level(), "goal %d, fee %d", offer.goal(), offer.fee());
		same(TradeResult.SUCCESS, ask(c, player, a, Action.MATCH_DECLINE), "turning it down");
		equal(100L, co.funds(), "funds after turning it down");
		co.matches().beaten().remove(offer.guild()); // v2.35: the only one left comes first
		a.setLastVisit(MarketClock.now(c.level()));
		days(c, player, 6);
		that(co.matches().current() == null, "another challenge within a week");
		a.setLastVisit(MarketClock.now(c.level()));
		days(c, player, 1);
		that(co.matches().current() != null, "no challenge after a week");
		that(offer.guild().equals(co.matches().current().guild()), "%s came before the guild not beaten yet", co.matches().current().guild());
		co.matches().beaten().clear();
		c.config(cfg -> cfg.company.matchChancePerDay = 0);
		days(c, player, 3);
		that(co.matches().current() == null && told(c, player, "expired"), "the offer did not run out");

		// v2.37: a good hard to get raises the goal only a little
		Identifier hunter = Identifier.parse("ak_trade_expansion:hunter"), membrane = Identifier.parse("ak_trade_expansion:phantom_membrane");
		List<Identifier> added = new ArrayList<>();
		for (String good : List.of("leather", "gunpowder", "string")) {
			Identifier id = Identifier.parse("ak_trade_expansion:" + good);
			if (a.goods().containsKey(id)) continue;
			a.addGood(id, new GoodState(1.0, 0, GoodsCatalog.get(id).targetStock(), MarketClock.now(c.level())));
			added.add(id);
		}
		boolean had = a.goods().containsKey(membrane);
		if (had) a.removeGood(membrane);
		that(CompanyMatches.challenge(player, a, hunter) == null, "the hunters do not challenge the company");
		long goal = co.matches().current().goal();
		a.addGood(membrane, new GoodState(1.0, 0, GoodsCatalog.get(membrane).targetStock(), MarketClock.now(c.level())));
		that(CompanyMatches.challenge(player, a, hunter) == null, "the hunters do not challenge the company again");
		long more = co.matches().current().goal();
		that(more > goal && more < goal * 1.3, "the goal went from %d to %d with phantom membranes at the market", goal, more);
		if (!had) a.removeGood(membrane);
		added.forEach(a::removeGood);

		// 71-12: accepting
		ServerChapterCases.openAt(c, player, markets, 0);
		CompanyData.Match m = challenge(c, player, a);
		RivalGuilds.Guild guild = RivalGuilds.get(m.guild());
		Identifier theirs = a.goods().keySet().stream().filter(guild::dealsIn).findFirst().orElseThrow();
		Identifier other = a.goods().keySet().stream().filter(g -> !guild.dealsIn(g)).findFirst().orElseThrow();
		long now = MarketClock.now(c.level());
		CompanyMatches.onTrade(player, a, theirs, 30, true, now); // bought up before saying yes
		CompanyMatches.onTrade(player, a, theirs, 50, false, now);
		equal(0L, m.score(), "sales before accepting");
		CompanyMatches.onTrade(player, a, theirs, 30, true, now);
		equal(-30L, m.score(), "bought before accepting");
		same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.MATCH_ACCEPT, m.goal() + 1, ""), "accepting another goal");
		same(TradeResult.SUCCESS, ask(c, player, a, Action.WITHDRAW), "taking the funds out");
		if (m.fee() > 0) same(TradeResult.COMPANY_FUNDS, ask(c, player, a, Action.MATCH_ACCEPT, m.goal(), ""), "accepting without funds");
		same(TradeResult.SUCCESS, ask(c, player, a, Action.DEPOSIT, 10_000, ""), "funds");
		same(TradeResult.SUCCESS, ask(c, player, a, Action.MATCH_ACCEPT, m.goal(), ""), "accepting");
		equal(10_000L - m.fee(), co.funds(), "funds after the fee");
		same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.MATCH_ACCEPT, m.goal(), ""), "accepting twice");
		same(TradeResult.NOT_AVAILABLE, ask(c, player, a, Action.MATCH_DECLINE), "turning down an accepted match");
		CompanyS2C.MatchView view = page(c, player).company().orElseThrow().match().orElseThrow();
		that(view.accepted() && view.daysLeft() == 7 && view.rival() == 0 && view.goods().size() >= 3, "the page's match: %s", view);

		// 71-13: what counts
		CompanyMatches.onTrade(player, a, theirs, 5, false, now);
		CompanyMatches.onTrade(player, a, other, 1_000_000, false, now);
		CompanyMatches.onTrade(player, b, theirs, 1_000_000, false, now);
		equal(-25L, m.score(), "score after a sale, other goods and another market");
		ItemStack one = view.goods().getFirst().stack();
		Identifier screen = a.goods().keySet().stream().filter(guild::dealsIn).filter(g -> com.akf.tradeexpansion.data.GoodsCatalog.get(g).buy() && a.good(g).stock() >= 2)
				.findFirst().orElse(null);
		that(!one.isEmpty(), "an empty good on the page");
		if (screen != null) {
			long paid = c.trade(player, a, screen, true, 1);
			equal(-25L - paid, m.score(), "score after buying on the screen");
			long got = c.trade(player, a, screen, false, 1);
			equal(-25L - paid + got, m.score(), "score after selling on the screen");
		}
		days(c, player, 3);
		ask(c, player, a, Action.LIST);
		view = page(c, player).company().orElseThrow().match().orElseThrow();
		equal(m.goal() * 3 / 7, view.rival(), "the guild's sales after three days");
		equal(4, view.daysLeft(), "days left");
		equal(1, CompanyService.reportLines(player).size(), "report lines");

		// 71-14: won
		long funds = co.funds();
		co.branch(a.id()).setPoints(0, MarketClock.now(c.level()));
		c.forget(player);
		CompanyMatches.onTrade(player, a, theirs, m.goal() - m.score() - 1, false, MarketClock.now(c.level()));
		that(co.matches().current() == m, "won with 1c missing");
		CompanyMatches.onTrade(player, a, theirs, 1, false, MarketClock.now(c.level()));
		that(co.matches().current() == null && told(c, player, "won") && co.matches().won() == 1, "not won");
		same(List.of(m.guild()), co.matches().beaten(), "guilds beaten");
		equal(funds + 3 * m.fee(), co.funds(), "funds after winning");
		near(1_000, points(c, player, a), "points for winning");
		long today = MarketClock.now(c.level()) / PriceModel.TICKS_PER_DAY;
		that(CompanyMatches.truced(c.server(), a.id(), today).contains(m.guild()) && CompanyMatches.truced(c.server(), b.id(), today).isEmpty(), "no truce");
		c.config(cfg -> cfg.rivals.maxActive = 100);
		c.registry().campaigns().clear();
		for (int i = 0; i < 40; i++) {
			var campaign = RivalService.startNow(c.level(), c.registry(), a, MarketClock.now(c.level()) + i);
			that(campaign == null || !campaign.guild().equals(m.guild()), "the beaten guild started a campaign");
			c.registry().campaigns().clear();
		}
		trend(c, a, guild, true);
		that(CompanyMatches.truced(c.server(), a.id(), today + 7).isEmpty(), "a truce without an end");

		// 71-15: lost
		ServerChapterCases.openAt(c, player, markets, 0);
		m = challenge(c, player, a);
		same(TradeResult.SUCCESS, ask(c, player, a, Action.MATCH_ACCEPT, m.goal(), ""), "accepting again");
		funds = co.funds();
		days(c, player, 7);
		that(co.matches().current() == null && told(c, player, "lost") && co.matches().lost() == 1, "not lost");
		equal(funds, co.funds(), "funds after losing");
		trend(c, a, RivalGuilds.get(m.guild()), false);
		same(List.of(true, false), MATCHES.stream().filter(e -> e.owner().equals(player.getUUID())).map(TradeExpansionEvents.CompanyMatchEnded::won).toList(), "API events");

		// 71-16: called off
		ServerChapterCases.openAt(c, player, markets, 0);
		m = challenge(c, player, a);
		same(TradeResult.SUCCESS, ask(c, player, a, Action.MATCH_ACCEPT, m.goal(), ""), "accepting a third time");
		c.config(cfg -> cfg.company.enabled = false);
		days(c, player, 0);
		that(co.matches().current() == null && told(c, player, "cancelled"), "not called off");
		equal(funds, co.funds(), "funds after it was called off");
		c.config(cfg -> cfg.company.enabled = true);
		ServerChapterCases.openAt(c, player, markets, 1);
		same(TradeResult.SUCCESS, ask(c, player, b, Action.OPEN), "a branch");
		m = challenge(c, player, b);
		same(TradeResult.SUCCESS, ask(c, player, b, Action.MATCH_ACCEPT, m.goal(), ""), "accepting at the branch");
		c.registry().remove(b.id());
		days(c, player, 0);
		that(co.matches().current() == null && told(c, player, "cancelled"), "not called off without its market");
		equal(funds + 1_000, co.funds(), "funds with the fee and half the branch back");
	}

	/** At the next trends of the market a group of the guild is in fashion, or out of it (if the market has enough of its goods). */
	private static void trend(ServerCtx c, Market market, RivalGuilds.Guild guild, boolean popular) {
		c.registry().addClockOffset((long) (TradeExpansionConfig.get().trend.durationDays * PriceModel.TICKS_PER_DAY));
		MarketUpkeep.touch(c.level(), market);
		var goods = market.goods().keySet().stream().filter(guild::dealsIn).filter(g -> com.akf.tradeexpansion.data.GoodsCatalog.get(g).autoAdd().isEmpty()).toList();
		boolean enough = guild.groups().stream().anyMatch(g -> goods.stream().filter(id -> com.akf.tradeexpansion.data.GoodsGroups.contains(g, id)).count() >= 3);
		if (!enough) return;
		that(market.trends().entrySet().stream().anyMatch(e -> guild.groups().contains(e.getKey()) && e.getValue() > 1 == popular),
				"the guild's goods are not %s fashion: %s", popular ? "in" : "out of", market.trends());
		equal(1L, market.trends().values().stream().filter(v -> v > 1).count(), "groups in fashion");
	}

	private static void nextDay(ServerCtx c, ServerPlayer player) {
		c.registry().addClockOffset(PriceModel.TICKS_PER_DAY);
		c.forget(player);
		CompanyService.update(c.server());
	}

	private static void upkeep(ServerCtx c, ServerPlayer player, List<Market> markets) {
		ready(c, player, markets);
		Market a = markets.get(0), b = markets.get(1), third = markets.get(2);
		int staff = StaffRequests.maxPerPlayer(c.server(), player.getUUID());
		same(TradeResult.SUCCESS, ask(c, player, a, Action.FOUND, 0, "暁商会"), "founding");
		for (int i = 1; i <= 2; i++) {
			ServerChapterCases.openAt(c, player, markets, i);
			same(TradeResult.SUCCESS, ask(c, player, markets.get(i), Action.OPEN), "branch " + i);
		}
		equal(staff + 1, StaffRequests.maxPerPlayer(c.server(), player.getUUID()), "staff limit with two branches");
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
		equal(staff, StaffRequests.maxPerPlayer(c.server(), player.getUUID()), "staff limit with a closed branch");
		equal(2, CompanyService.reportLines(player).size(), "report lines with a closed branch");
		CompanyService.onTrade(player, third, null, 100, false, false);
		near(0, points(c, player, third), "points of a closed branch");
		same(TradeResult.SUCCESS, ask(c, player, third, Action.DEPOSIT, 100, ""), "more funds");
		that(!co.branch(third.id()).closed() && co.funds() == 30, "not open again: funds %d", co.funds());
		that(c.gotMessage(player, "message.ak_trade_expansion.company.reopened"), "no message about opening again");
		CompanyService.onTrade(player, third, null, 100, false, false);
		near(100, points(c, player, third), "points after opening again");

		// 71-8: off
		c.config(cfg -> cfg.company.enabled = false);
		nextDay(c, player);
		equal(30L, co.funds(), "upkeep while off");
		CompanyService.onTrade(player, a, null, 100, false, false);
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
		field(co.branch(b.id()), "closed", true);
		CompanyService.update(c.server());
		equal(b.id(), co.headquarters(), "the headquarters after its market was gone");
		that(!co.branch(b.id()).closed(), "the new headquarters stayed closed");
	}

	/** AF-8: as many as usual, or (v2.39) as many as the highest reward pays for. */
	private static void checkOrder(com.akf.tradeexpansion.quest.Request order) {
		double target = GoodsCatalog.get(order.goods()).targetStock(), each = order.reward() / (double) order.quantity();
		that(order.reward() <= CompanyMath.ORDER_MAX_REWARD, "%s x%d pays %d", order.goods(), order.quantity(), order.reward());
		that(order.quantity() >= 1 && order.quantity() <= Math.max(1, Math.round(target * 1.5)), "ordered %s x%d", order.goods(), order.quantity());
		that(order.quantity() >= Math.round(target) || each * (order.quantity() + 1) > CompanyMath.ORDER_MAX_REWARD - 2, "only %s x%d for %d",
				order.goods(), order.quantity(), order.reward());
	}
}
