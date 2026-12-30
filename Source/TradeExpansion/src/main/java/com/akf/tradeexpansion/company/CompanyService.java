package com.akf.tradeexpansion.company;

import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.company.CompanyData.Branch;
import com.akf.tradeexpansion.company.CompanyData.Company;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.development.MerchantCrest;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.CompanyRequestC2S;
import com.akf.tradeexpansion.network.CompanyRequestC2S.Action;
import com.akf.tradeexpansion.network.CompanyS2C;
import com.akf.tradeexpansion.notebook.Ledger;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.rival.RivalService;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * AF: a player's own company. It is founded at a village, opens branches at others and wins a share of the trade there
 * from the rival guilds, by what its owner trades and delivers (and, much less, by the owner's shop and employees).
 */
public final class CompanyService {
	public static final int MAX_NAME = 20;
	/** Most copper one deposit or withdrawal moves. */
	private static final long MAX_AMOUNT = 1_000_000_000_000L;

	private static int tickCounter;

	private CompanyService() {
	}

	private static TradeExpansionConfig.Company config() {
		return TradeExpansionConfig.get().company;
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++tickCounter % 20 == 0) update(server);
		});
		TradeExpansionEvents.STAFF_TRADE.register(t -> add(t.server(), t.owner(), t.marketId(), t.total() * CompanyMath.STAFF));
		TradeExpansionEvents.REQUEST_COMPLETED.register(r -> onRequest(r.player().level().getServer(), r.player().getUUID(), r.marketId(), r.reward()));
	}

	// ---- AF-4: trade points ----

	/** The player's own trade on the screen (or a line of "sell all"); {@code shortage}: the market was short of the goods before it. */
	public static void onTrade(ServerPlayer player, Market market, Identifier goodsId, long total, boolean buy, boolean shortage) {
		double weight = buy ? CompanyMath.BUY : shortage ? CompanyMath.SELL_SHORTAGE : CompanyMath.SELL;
		MinecraftServer server = player.level().getServer();
		Company company = buy ? null : CompanyData.get(server).find(player.getUUID());
		Branch branch = company == null ? null : company.branch(market.id());
		if (branch != null) weight *= CompanyRanks.policyMultiplier(branch, goodsId); // AF-8
		add(server, player.getUUID(), market.id(), total * weight);
	}

	/** A request was delivered at {@code market} (also by a waybill cart while the owner is away). */
	public static void onRequest(MinecraftServer server, UUID owner, long market, long reward) {
		add(server, owner, market, reward * CompanyMath.REQUEST);
	}

	/** The owner's shop shelf sold something at {@code market} ({@code null}: there is none around it). */
	public static void onShopSale(MinecraftServer server, UUID owner, Market market, long net) {
		if (market != null && owner != null) add(server, owner, market.id(), net * CompanyMath.SHOP);
	}

	/** A waybill cart sold goods at {@code market}: counts like an employee's trade. */
	public static void onFreightSale(MinecraftServer server, UUID owner, Market market, long total) {
		add(server, owner, market.id(), total * CompanyMath.STAFF);
	}

	private static void add(MinecraftServer server, UUID owner, long marketId, double points) {
		if (!config().enabled || points <= 0) return;
		CompanyData data = CompanyData.get(server);
		Company company = data.find(owner);
		Branch branch = company == null ? null : company.branch(marketId);
		Market market = branch == null ? null : MarketRegistry.get(server).get(marketId);
		if (market == null || branch.closed) return;
		long now = MarketClock.now(server.overworld());
		long day = RivalService.day(now);
		if (branch.day != day) {
			branch.day = day;
			branch.today = 0;
		}
		double counted = CompanyMath.accepted(points, branch.today, CompanyHall.dailyPoints(company, market));
		if (counted <= 0) return;
		branch.today += counted;
		addPoints(server, data, company, branch, market, counted, now);
	}

	/** Adds points as they are (no cap), and tells the owner of a new tier. */
	static void addPoints(MinecraftServer server, CompanyData data, Company company, Branch branch, Market market, double points, long now) {
		branch.points = branch.points(now, config().halfLifeDays) + points;
		branch.pointsTime = now;
		data.setDirty();
		double share = share(data, market, branch, now);
		int tier = CompanyMath.tier(share);
		if (tier <= branch.bestTier) return;
		branch.bestTier = tier;
		TradeExpansionConfig.logPlay("COMPANY SHARE {} @market#{} tier {} ({}%)", company.ownerName, market.id(), tier, percent(share));
		ServerPlayer player = server.getPlayerList().getPlayer(company.owner);
		if (player != null) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.company.tier", company.name, MarketNames.name(market),
					Component.translatable("company.ak_trade_expansion.tier." + tier), percent(share)).withStyle(ChatFormatting.GOLD));
		}
	}

	private static String percent(double share) {
		return String.format(Locale.ROOT, "%.1f", share * 100);
	}

	/** Everyone's points at {@code market} but those of {@code own}: the rival guilds and the other players' branches there. */
	private static double rest(CompanyData data, Market market, Branch own, long now) {
		double rest = CompanyMath.rivalPoints(market.level(), config().rivalStrength);
		for (Company c : data.all()) {
			Branch b = c.branch(market.id());
			if (b != null && b != own) rest += b.points(now, config().halfLifeDays);
		}
		return rest;
	}

	/** AF-4: the share of a branch at its market now. */
	public static double share(CompanyData data, Market market, Branch branch, long now) {
		return CompanyMath.share(branch.points(now, config().halfLifeDays), rest(data, market, branch, now));
	}

	// ---- AF-3: upkeep ----

	/** Drops the branches whose market is gone, and charges the owners in the game for the day. */
	public static void update(MinecraftServer server) {
		CompanyData data = CompanyData.get(server);
		if (data.all().isEmpty()) return;
		MarketRegistry registry = MarketRegistry.get(server);
		for (Company c : data.all()) dropGone(server, registry, data, c);
		CompanyMatches.update(server, registry, data); // AF-5
		if (!config().enabled) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Company c = data.find(player.getUUID());
			if (c == null) continue;
			charge(server, data, c, player);
			CompanyRanks.update(registry, data, c, player, MarketClock.now(server.overworld())); // AF-8
			CompanyHall.advancements(registry, c, player); // AF-10
		}
	}

	private static void dropGone(MinecraftServer server, MarketRegistry registry, CompanyData data, Company c) {
		for (Branch b : List.copyOf(c.branches)) {
			if (registry.get(b.market) != null) continue;
			c.branches.remove(b);
			long back = b.paid / 2;
			c.funds += back;
			if (c.headquarters == b.market) {
				c.headquarters = c.branches.isEmpty() ? -1 : c.branches.getFirst().market;
				if (!c.branches.isEmpty()) c.branches.getFirst().closed = false; // the headquarters has no upkeep
			}
			data.setDirty();
			CompanyHall.sync(server, c.owner); // AF-10: its records
			TradeExpansionConfig.logPlay("COMPANY GONE {} @market#{} refund={}", c.ownerName, b.market, CoinItem.formatCopper(back));
			ServerPlayer player = server.getPlayerList().getPlayer(c.owner);
			if (player != null) {
				player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.company.gone", c.name, CoinItem.formatCopper(back))
						.withStyle(ChatFormatting.YELLOW));
			}
		}
	}

	/** The upkeep of today, once, on a day its owner is in the game: the oldest branches first; those it cannot pay close. */
	private static void charge(MinecraftServer server, CompanyData data, Company c, ServerPlayer player) {
		long now = MarketClock.now(server.overworld());
		long today = RivalService.day(now);
		if (c.upkeepDay == today) return;
		boolean setBack = c.upkeepDay > today; // the clock was set back: nothing to pay again
		c.upkeepDay = today;
		data.setDirty();
		if (setBack) return;
		c.ownerName = player.getPlainTextName();
		long upkeep = config().branchUpkeep;
		c.lastUpkeep = 0;
		int closed = 0;
		for (Branch b : c.branches) {
			if (b.market == c.headquarters) {
				b.closed = false;
			} else if (c.funds >= upkeep) {
				c.funds -= upkeep;
				c.lastUpkeep += upkeep;
				b.closed = false;
			} else if (!b.closed) {
				b.closed = true;
				closed++;
			}
		}
		if (closed > 0) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.company.closed", c.name, closed).withStyle(ChatFormatting.YELLOW));
		}
		if (!TradeExpansionConfig.get().log.trades) return;
		StringBuilder sb = new StringBuilder();
		MarketRegistry registry = MarketRegistry.get(server);
		for (Branch b : c.branches) {
			Market m = registry.get(b.market);
			if (m == null) continue;
			sb.append(" #").append(b.market).append('=').append(percent(share(data, m, b, now))).append('%').append(b.closed ? "(closed)" : "");
		}
		TradeExpansionConfig.logPlay("COMPANY DAY {} {} upkeep={} funds={} shares{}", today, c.ownerName, CoinItem.formatCopper(c.lastUpkeep),
				CoinItem.formatCopper(c.funds), sb);
	}

	/** Opens closed branches again while the funds last (the day's upkeep of each). @return branches opened */
	private static int reopen(Company c) {
		long upkeep = config().branchUpkeep;
		int opened = 0;
		for (Branch b : c.branches) {
			if (!b.closed) continue;
			if (b.market != c.headquarters) {
				if (c.funds < upkeep) break;
				c.funds -= upkeep;
				c.lastUpkeep += upkeep;
			}
			b.closed = false;
			opened++;
		}
		return opened;
	}

	/** AF-3: employees {@code owner} may have more for the working branches besides the headquarters. */
	public static int extraStaff(MinecraftServer server, UUID owner) {
		if (!config().enabled || server == null) return 0;
		Company c = CompanyData.get(server).find(owner);
		return c == null ? 0 : extraStaff(c);
	}

	private static int extraStaff(Company c) {
		int open = (int) c.branches.stream().filter(b -> !b.closed && b.market != c.headquarters).count();
		return CompanyMath.extraStaff(open, config().branchesPerStaff);
	}

	private static long upkeep(Company c) {
		return config().branchUpkeep * c.branches.stream().filter(b -> !b.closed && b.market != c.headquarters).count();
	}

	/** T: the lines of the morning report: the upkeep of today and the branches closed. */
	public static List<Component> reportLines(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		CompanyData data = CompanyData.get(server);
		Company c = data.find(player.getUUID());
		if (!config().enabled || c == null) return List.of();
		List<Component> lines = new ArrayList<>();
		CompanyMatches.reportLine(server, c).ifPresent(lines::add); // AF-5
		long trends = CompanyRanks.trendsToChoose(server, data, c, MarketClock.now(server.overworld())); // AF-8
		if (trends > 0) lines.add(Component.translatable("notebook.ak_trade_expansion.report.company_trend", trends).withStyle(ChatFormatting.GOLD));
		if (c.others() == 0) return lines;
		charge(server, data, c, player); // the report may come before the second's update
		lines.add(Component.translatable("notebook.ak_trade_expansion.report.company", white(CoinItem.formatCopper(c.lastUpkeep)),
				white(CoinItem.formatCopper(c.funds))).withStyle(ChatFormatting.GRAY));
		long closed = c.branches.stream().filter(Branch::closed).count();
		if (closed > 0) {
			lines.add(Component.translatable("notebook.ak_trade_expansion.report.company_closed", closed).withStyle(ChatFormatting.YELLOW));
		}
		return lines;
	}

	private static Component white(String text) {
		return Component.literal(text).withStyle(ChatFormatting.WHITE);
	}

	// ---- AF-2 / AF-3: the company page ----

	private record Outcome(TradeResult result, long amount) {
		Outcome(TradeResult result) {
			this(result, 0);
		}
	}

	public static void handle(ServerPlayer player, CompanyRequestC2S request) {
		MinecraftServer server = player.level().getServer();
		Market market = MarketRegistry.get(server).get(request.marketId());
		if (request.action() == Action.LIST) {
			if (MarketMenu.open(player, market) != null) send(player, market);
			return;
		}
		boolean valid = request.amount() >= 0 && request.amount() <= MAX_AMOUNT;
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), market, valid);
		Outcome outcome = access != MarketMenu.Access.OK ? new Outcome(access.result()) : act(player, market, request);
		if (outcome.result() == TradeResult.SUCCESS) BankService.sendAccount(player);
		send(player, market, request.marketId(), request.action(), outcome.result(), outcome.amount());
	}

	private static Outcome act(ServerPlayer player, Market market, CompanyRequestC2S request) {
		MinecraftServer server = player.level().getServer();
		CompanyData data = CompanyData.get(server);
		Company c = data.find(player.getUUID());
		// Off: only the money can be taken back.
		if (!config().enabled && request.action() != Action.WITHDRAW && request.action() != Action.DISSOLVE) return new Outcome(TradeResult.NOT_AVAILABLE);
		if ((c == null) != (request.action() == Action.FOUND)) return new Outcome(TradeResult.NOT_AVAILABLE);
		boolean card = request.useCard();
		if (card && !BankService.hasValidCard(player)) return new Outcome(TradeResult.CARD_INVALID);
		return switch (request.action()) {
			case LIST -> new Outcome(TradeResult.NOT_AVAILABLE);
			case FOUND -> found(player, server, data, market, request);
			case OPEN -> open(player, server, data, c, market, card);
			case CLOSE -> close(player, data, c, market);
			case MOVE -> move(player, data, c, market, card);
			case DEPOSIT, WITHDRAW -> money(player, data, c, market, request);
			case RENAME -> {
				String name = name(request.name());
				if (name == null) yield new Outcome(TradeResult.COMPANY_NAME);
				c.name = name;
				data.setDirty();
				yield new Outcome(TradeResult.SUCCESS);
			}
			case CREST -> {
				MerchantCrest.Crest crest = crest(player, server);
				if (crest == null) yield new Outcome(TradeResult.COMPANY_NO_BANNER);
				c.crest = crest;
				data.setDirty();
				CompanyHall.changeCrest(server, c);
				yield new Outcome(TradeResult.SUCCESS);
			}
			case MATCH_ACCEPT -> new Outcome(CompanyMatches.accept(server, data, c, request.amount()), request.amount());
			case MATCH_DECLINE -> new Outcome(CompanyMatches.decline(server, data, c));
			case POLICY -> new Outcome(CompanyRanks.choosePolicy(player, data, c, market, request.name()));
			case TREND -> new Outcome(CompanyRanks.chooseTrend(player, data, c, market, request.name()));
			case STATUE -> {
				if (c.rank < CompanyMath.RANK_MAX) yield new Outcome(TradeResult.COMPANY_STATUE);
				long cost = config().statueCost;
				if (!Payments.pay(player, market, cost, card)) yield new Outcome(TradeResult.INSUFFICIENT_FUNDS);
				player.getInventory().placeItemBackInInventory(CompanyHall.statue(c, RivalService.day(MarketClock.now(server.overworld()))), Prediction.SERVER_ONLY);
				log(player, "STATUE", market, cost, c);
				yield new Outcome(TradeResult.SUCCESS, cost);
			}
			case DISSOLVE -> {
				long funds = c.funds;
				data.companies.remove(c.owner);
				data.setDirty();
				Payments.receive(player, funds, card);
				log(player, "DISSOLVE", market, funds, c);
				changed(server, c, TradeExpansionEvents.CompanyChange.DISSOLVED, market.id());
				yield new Outcome(TradeResult.SUCCESS, funds);
			}
		};
	}

	private static Outcome found(ServerPlayer player, MinecraftServer server, CompanyData data, Market market, CompanyRequestC2S request) {
		if (MerchantRanks.enabled() && MerchantRanks.rank(server, player.getUUID()) < MerchantRanks.PEDDLER) return new Outcome(TradeResult.COMPANY_RANK);
		TradeResult refused = refused(player, server, market);
		if (refused != null) return new Outcome(refused);
		String name = name(request.name());
		if (name == null) return new Outcome(TradeResult.COMPANY_NAME);
		long cost = config().foundingCost;
		if (!Payments.pay(player, market, cost, request.useCard())) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
		long now = MarketClock.now(server.overworld());
		Company c = new Company(player.getUUID(), player.getPlainTextName(), name, RivalService.day(now));
		c.crest = crest(player, server);
		c.branches.add(new Branch(market.id(), now, 0));
		c.headquarters = market.id();
		data.companies.put(c.owner, c);
		data.setDirty();
		log(player, "FOUND", market, cost, c);
		changed(server, c, TradeExpansionEvents.CompanyChange.FOUNDED, market.id());
		return new Outcome(TradeResult.SUCCESS, cost);
	}

	private static Outcome open(ServerPlayer player, MinecraftServer server, CompanyData data, Company c, Market market, boolean card) {
		if (c.branch(market.id()) != null) return new Outcome(TradeResult.NOT_AVAILABLE);
		TradeResult refused = refused(player, server, market);
		if (refused != null) return new Outcome(refused);
		if (c.branches.size() >= limit(server, c)) return new Outcome(TradeResult.COMPANY_LIMIT);
		long cost = nextCost(c);
		if (!Payments.pay(player, market, cost, card)) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
		c.branches.add(new Branch(market.id(), MarketClock.now(server.overworld()), cost));
		if (c.headquarters < 0) c.headquarters = market.id();
		data.setDirty();
		log(player, "OPEN", market, cost, c);
		changed(server, c, TradeExpansionEvents.CompanyChange.BRANCH_OPENED, market.id());
		return new Outcome(TradeResult.SUCCESS, cost);
	}

	private static Outcome close(ServerPlayer player, CompanyData data, Company c, Market market) {
		Branch b = c.branch(market.id());
		if (b == null || c.headquarters == market.id()) return new Outcome(TradeResult.NOT_AVAILABLE);
		c.branches.remove(b);
		CompanyMatches.onBranchClosed(player.level().getServer(), data, c, market.id()); // AF-5
		data.setDirty();
		log(player, "CLOSE", market, 0, c);
		changed(player.level().getServer(), c, TradeExpansionEvents.CompanyChange.BRANCH_CLOSED, market.id());
		return new Outcome(TradeResult.SUCCESS);
	}

	private static Outcome move(ServerPlayer player, CompanyData data, Company c, Market market, boolean card) {
		Branch b = c.branch(market.id());
		if (b == null || c.headquarters == market.id()) return new Outcome(TradeResult.NOT_AVAILABLE);
		long cost = config().moveCost;
		if (!Payments.pay(player, market, cost, card)) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
		c.headquarters = market.id();
		b.closed = false; // the headquarters has no upkeep
		data.setDirty();
		log(player, "MOVE", market, cost, c);
		changed(player.level().getServer(), c, TradeExpansionEvents.CompanyChange.HEADQUARTERS_MOVED, market.id());
		return new Outcome(TradeResult.SUCCESS, cost);
	}

	private static Outcome money(ServerPlayer player, CompanyData data, Company c, Market market, CompanyRequestC2S request) {
		// Only where the company has a branch (anywhere when it has none left).
		if (c.branch(market.id()) == null && !c.branches.isEmpty()) return new Outcome(TradeResult.COMPANY_NO_BRANCH);
		if (request.action() == Action.DEPOSIT) {
			long amount = request.amount();
			if (amount <= 0) return new Outcome(TradeResult.INVALID_REQUEST);
			if (!Payments.pay(player, market, amount, request.useCard())) return new Outcome(TradeResult.INSUFFICIENT_FUNDS);
			c.funds += amount;
			log(player, "DEPOSIT", market, amount, c);
			int opened = reopen(c);
			if (opened > 0) {
				TradeExpansionConfig.logPlay("COMPANY REOPEN {} branches={}", c.ownerName, opened);
				player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.company.reopened", c.name, opened).withStyle(ChatFormatting.GREEN));
			}
			data.setDirty();
			return new Outcome(TradeResult.SUCCESS, amount);
		}
		long amount = request.amount() == 0 ? c.funds : request.amount();
		if (amount <= 0 || amount > c.funds) return new Outcome(TradeResult.COMPANY_FUNDS);
		c.funds -= amount;
		data.setDirty();
		Payments.receive(player, amount, request.useCard());
		log(player, "WITHDRAW", market, amount, c);
		return new Outcome(TradeResult.SUCCESS, amount);
	}

	/** Why no branch can be opened at {@code market} by the player, or {@code null}. */
	private static TradeResult refused(ServerPlayer player, MinecraftServer server, Market market) {
		if (!placeAllowed(market)) return TradeResult.COMPANY_PLACE;
		return reputationEnough(player, market, MarketClock.now(server.overworld())) ? null : TradeResult.REPUTATION_TOO_LOW;
	}

	/** Not at a settlement that is no village yet (AD), nor at an expedition's camp (AB-24), which goes with its world. */
	private static boolean placeAllowed(Market market) {
		return !market.isCamp() && !market.isSettlement();
	}

	private static boolean reputationEnough(ServerPlayer player, Market market, long now) {
		return !TradeExpansionConfig.get().reputation.enabled || Reputation.level(market, player.getUUID(), now) >= config().minReputationLevel;
	}

	/** The next branch's cost; free when the company has no headquarters left. */
	private static long nextCost(Company c) {
		return c.headquarters < 0 ? 0 : CompanyMath.branchCost(config().branchCost, c.others());
	}

	private static int limit(MinecraftServer server, Company c) {
		return CompanyMath.branchLimit(MerchantRanks.enabled(), MerchantRanks.rank(server, c.owner), config().maxBranches);
	}

	private static String name(String raw) {
		String text = MarketNames.sanitize(raw);
		if (text == null) return null;
		return text.codePointCount(0, text.length()) <= MAX_NAME ? text : text.substring(0, text.offsetByCodePoints(0, MAX_NAME)).strip();
	}

	/** The banner in the main hand, else the crest of the player's buildings (N-14), else {@code null}. */
	private static MerchantCrest.Crest crest(ServerPlayer player, MinecraftServer server) {
		MerchantCrest.Crest held = MerchantCrest.Crest.of(player.getMainHandItem());
		if (held != null) return held;
		Ledger.Book book = Ledger.get(server).find(player.getUUID());
		return book == null ? null : book.crest();
	}

	private static void log(ServerPlayer player, String what, Market market, long amount, Company c) {
		TradeExpansionConfig.logPlay("{} COMPANY {} @market#{} amount={} funds={} branches={}", player.getPlainTextName(), what, market.id(),
				CoinItem.formatCopper(amount), CoinItem.formatCopper(c.funds), c.branches.size());
	}

	private static void changed(MinecraftServer server, Company c, TradeExpansionEvents.CompanyChange change, long market) {
		CompanyHall.sync(server, c.owner); // AF-10: its records
		TradeExpansionEvents.COMPANY_CHANGED.invoker().onCompanyChanged(new TradeExpansionEvents.CompanyChanged(server, c.owner, c.name, change, market));
	}

	// ---- views ----

	/** Sends the page for the market the player looks at (nothing to say about an action). */
	public static void send(ServerPlayer player, Market market) {
		send(player, market, market.id(), Action.LIST, TradeResult.SUCCESS, 0);
	}

	private static void send(ServerPlayer player, Market market, long marketId, Action action, TradeResult result, long amount) {
		MinecraftServer server = player.level().getServer();
		TradeExpansionConfig.Company cfg = config();
		CompanyData data = CompanyData.get(server);
		Company c = data.find(player.getUUID());
		long now = MarketClock.now(server.overworld());
		boolean ranked = !MerchantRanks.enabled() || MerchantRanks.rank(server, player.getUUID()) >= MerchantRanks.PEDDLER;
		CompanyS2C.Terms terms = new CompanyS2C.Terms(market != null && placeAllowed(market), market != null && reputationEnough(player, market, now), ranked,
				cfg.minReputationLevel, cfg.foundingCost, c == null ? 0 : nextCost(c), cfg.moveCost, cfg.branchUpkeep, cfg.branchesPerStaff, cfg.statueCost);
		ServerPlayNetworking.send(player, new CompanyS2C(marketId, cfg.enabled, action, result, amount, terms, view(server, player.getUUID()),
				market == null || !cfg.enabled || !placeAllowed(market) ? List.of() : shares(data, market, player.getUUID(), now),
				cfg.enabled ? CompanyRanks.choices(player.level(), data, c, market, now) : Optional.empty()));
	}

	/** The company of {@code owner} as they see it. */
	public static Optional<CompanyS2C.View> view(MinecraftServer server, UUID owner) {
		CompanyData data = CompanyData.get(server);
		Company c = data.find(owner);
		if (c == null) return Optional.empty();
		MarketRegistry registry = MarketRegistry.get(server);
		long now = MarketClock.now(server.overworld());
		long day = RivalService.day(now);
		List<CompanyS2C.BranchView> branches = new ArrayList<>();
		for (Branch b : c.branches) {
			Market m = registry.get(b.market);
			if (m == null) continue;
			double points = b.points(now, config().halfLifeDays), rest = rest(data, m, b, now), share = CompanyMath.share(points, rest);
			branches.add(new CompanyS2C.BranchView(b.market, MarketNames.name(m), b.market == c.headquarters, b.closed, (int) (share * 1000),
					CompanyMath.tier(share), Math.round(points), Math.round(b.today(day)), Math.round(CompanyHall.dailyPoints(c, m)), CompanyMath.toNextTier(points, rest), Optional.ofNullable(b.policy)));
		}
		branches.sort(Comparator.comparing((CompanyS2C.BranchView b) -> !b.headquarters())); // stable: the rest oldest first
		return Optional.of(new CompanyS2C.View(c.name, banner(c.crest), c.funds, limit(server, c), extraStaff(c), upkeep(c), branches, CompanyMatches.view(server, c),
				CompanyRanks.standing(registry, data, c, now)));
	}

	/** AF-4: who trades at {@code market}: the guilds by the goods it deals in, the player's company and the others known there. */
	private static List<CompanyS2C.Share> shares(CompanyData data, Market market, UUID viewer, long now) {
		List<CompanyS2C.Share> rows = new ArrayList<>();
		double rivals = CompanyMath.rivalPoints(market.level(), config().rivalStrength);
		double total = rivals;
		for (Company c : data.all()) {
			Branch b = c.branch(market.id());
			if (b != null) total += b.points(now, config().halfLifeDays);
		}
		if (total <= 0) return rows;
		List<Identifier> guilds = TradeExpansionConfig.get().rivals.enabled ? List.copyOf(RivalGuilds.all().keySet()) : List.of();
		int[] weights = new int[guilds.size()];
		for (int i = 0; i < weights.length; i++) {
			RivalGuilds.Guild guild = RivalGuilds.get(guilds.get(i));
			weights[i] = (int) market.goods().keySet().stream().filter(guild::dealsIn).count();
		}
		double[] parts = CompanyMath.split(rivals, weights);
		double listed = 0;
		for (int i = 0; i < parts.length; i++) {
			if (parts[i] <= 0) continue;
			listed += parts[i];
			rows.add(new CompanyS2C.Share(Optional.of(guilds.get(i)), RivalGuilds.name(guilds.get(i)), ItemStack.EMPTY, false, false,
					(int) (parts[i] / total * 1000), Math.round(parts[i])));
		}
		if (listed <= 0 && rivals > 0) { // the guilds are off, or none deals in its goods
			rows.add(new CompanyS2C.Share(Optional.empty(), Component.translatable("company.ak_trade_expansion.others"), ItemStack.EMPTY, false, false,
					(int) (rivals / total * 1000), Math.round(rivals)));
		}
		for (Company c : data.all()) {
			Branch b = c.branch(market.id());
			if (b == null) continue;
			boolean own = c.owner.equals(viewer);
			double points = b.points(now, config().halfLifeDays);
			if (!own && CompanyMath.tier(points / total) == 0) continue; // not known here yet
			rows.add(new CompanyS2C.Share(Optional.empty(), Component.literal(c.name), banner(c.crest), own, true, (int) (points / total * 1000),
					Math.round(points)));
		}
		rows.sort(Comparator.comparingLong(CompanyS2C.Share::points).reversed());
		return rows;
	}

	private static ItemStack banner(MerchantCrest.Crest crest) {
		return crest == null ? ItemStack.EMPTY : MerchantCrest.stack(crest);
	}
}
