package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.board.PriceLookupService;
import com.akf.tradeexpansion.company.CompanyData;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.network.AntiqueSellC2S;
import com.akf.tradeexpansion.network.AuctionBidC2S;
import com.akf.tradeexpansion.network.BankRequestC2S;
import com.akf.tradeexpansion.network.BoardRequestC2S;
import com.akf.tradeexpansion.network.CargoDeliverC2S;
import com.akf.tradeexpansion.network.CoachRideC2S;
import com.akf.tradeexpansion.network.CompanyRequestC2S;
import com.akf.tradeexpansion.network.DevelopmentRequestC2S;
import com.akf.tradeexpansion.network.ExchangeRequestC2S;
import com.akf.tradeexpansion.network.MapBuyC2S;
import com.akf.tradeexpansion.network.MapSellC2S;
import com.akf.tradeexpansion.network.MintRequestC2S;
import com.akf.tradeexpansion.network.NotebookRequestC2S;
import com.akf.tradeexpansion.network.ConfigSyncS2C;
import com.akf.tradeexpansion.network.PriceLookupC2S;
import com.akf.tradeexpansion.network.PriceLookupS2C;
import com.akf.tradeexpansion.network.QuestAcceptC2S;
import com.akf.tradeexpansion.network.QuestDeliverC2S;
import com.akf.tradeexpansion.network.RecoverC2S;
import com.akf.tradeexpansion.network.SellAllC2S;
import com.akf.tradeexpansion.network.ShopBuyC2S;
import com.akf.tradeexpansion.network.ShopRequestC2S;
import com.akf.tradeexpansion.network.StaffRequestC2S;
import com.akf.tradeexpansion.network.StockRequestC2S;
import com.akf.tradeexpansion.network.TradeRequestC2S;
import com.akf.tradeexpansion.network.VillagerPaymentC2S;
import com.akf.tradeexpansion.network.VillagerPricesS2C;
import com.akf.tradeexpansion.network.WalletWithdrawC2S;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.full;

/** Server cases of the packets' format and the administrators' commands (checklist 72). */
final class ServerAdminCases {
	private static final List<Class<? extends CustomPacketPayload>> REQUESTS = List.of(
			AntiqueSellC2S.class, AuctionBidC2S.class, BankRequestC2S.class, BoardRequestC2S.class, CargoDeliverC2S.class,
			CoachRideC2S.class, CompanyRequestC2S.class, DevelopmentRequestC2S.class, ExchangeRequestC2S.class, MapBuyC2S.class,
			MapSellC2S.class, MintRequestC2S.class, NotebookRequestC2S.class, PriceLookupC2S.class, QuestAcceptC2S.class,
			QuestDeliverC2S.class, com.akf.tradeexpansion.network.RailWorkC2S.class, RecoverC2S.class, SellAllC2S.class, ShopBuyC2S.class, ShopRequestC2S.class,
			StaffRequestC2S.class, StockRequestC2S.class, TradeRequestC2S.class, VillagerPaymentC2S.class, WalletWithdrawC2S.class);

	private ServerAdminCases() {
	}

	private static String key(String path) {
		return "command.ak_trade_expansion." + path;
	}

	/** Runs an administrator's command that must be refused with the message {@code key}. */
	private static void refused(ServerCtx c, net.minecraft.server.level.ServerPlayer player, String command, String key) {
		c.forget(player);
		c.commandShown(player, command);
		that(c.gotMessage(player, key), "/%s was not refused with %s: %s", command, key, c.messages(player));
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();

		// ---- 72-1 every request packet
		cases.add(full("request_packets", List.of("72-1"), ctx -> {
			for (Class<? extends CustomPacketPayload> type : REQUESTS) PacketCheck.roundTrip(ctx.server().registryAccess(), PacketCheck.sample(type));
			// The replies no mock player gets: they are sent on joining, or by a villager's own trade screen.
			PacketCheck.roundTrip(ctx.server().registryAccess(), ConfigSyncS2C.fromServer(ctx.server()));
			PacketCheck.roundTrip(ctx.server().registryAccess(), PriceLookupService.tradableItems());
			PacketCheck.roundTrip(ctx.server().registryAccess(), new VillagerPricesS2C(3, new long[]{5, 7}, new long[]{1, 2}, 900, true, false));
		}));

		// ---- 72-7 the prices on a recipe viewer's page (JEI / REI)
		cases.add(full("price_lookup", List.of("72-7"), ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
			Identifier good = c.tradableGood(market, 1, 1);
			Identifier item = BuiltInRegistries.ITEM.getKey(c.item(good));
			PriceLookupService.forget(player.getUUID());
			PriceLookupService.handle(player, new PriceLookupC2S(item));
			var replies = c.payloads(player, PriceLookupS2C.class);
			equal(1, replies.size(), "replies to a price lookup");
			var entry = replies.getFirst().markets().stream().filter(e -> e.id() == market.id()).findFirst().orElse(null);
			that(replies.getFirst().item().equals(item) && entry != null, "the market is not in %s", replies);
			equal(c.buyPrice(player, market, good), entry.buy(), "the buy price on the page");
			equal((long) Math.floor(market.good(good).stock()), entry.stock(), "the stock on the page");
			PriceLookupService.handle(player, new PriceLookupC2S(item));
			equal(1, c.payloads(player, PriceLookupS2C.class).size(), "replies when asked again in the same tick");
			PriceLookupService.forget(player.getUUID());
			PriceLookupService.handle(player, new PriceLookupC2S(Identifier.withDefaultNamespace("bedrock")));
			that(c.payloads(player, PriceLookupS2C.class).getLast().markets().isEmpty(), "bedrock has a price");
			that(PriceLookupService.tradableItems().items().contains(item), "%s is not listed as tradable", item);
		})));

		// ---- 72-3 money
		cases.add(full("money_commands", List.of("72-3"), ctx -> {
			var player = ctx.player(ctx.center());
			long start = ctx.balance(player);
			equal(1, ctx.commandResult(player, "aktradeex give 1000"), "give");
			equal(start + 1000, ctx.balance(player), "the money after give 1000");
			equal(1, ctx.commandResult(player, "aktradeex pay 300"), "pay");
			equal(start + 700, ctx.balance(player), "the money after pay 300");
			equal((int) (start + 700), ctx.commandResult(player, "aktradeex balance"), "balance");
			refused(ctx, player, "aktradeex pay " + (start + 701), key("insufficient_funds"));
			equal(start + 700, ctx.balance(player), "the money after a refused pay");

			String name = player.getPlainTextName();
			ctx.commandResult(player, "aktradeex bank set " + name + " 500");
			ctx.commandResult(player, "aktradeex bank add " + name + " 250");
			equal(750L, BankService.accounts(player).balance(player.getUUID()), "the account after set 500, add 250");
			ctx.commandResult(player, "aktradeex bank add " + name + " -1000");
			long balance = BankService.accounts(player).balance(player.getUUID());
			that(balance >= 0, "bank add took the account below zero: %d", balance);
			ctx.commandResult(player, "aktradeex bank set " + name + " 0");
		}));

		// ---- 72-4 market events and guild campaigns
		cases.add(full("event_and_rival_commands", List.of("72-4"), ctx -> {
			var alone = ctx.player(ctx.center().south(6)); // not where the stall is placed
			refused(ctx, alone, "aktradeex events start", key("no_market"));
			refused(ctx, alone, "aktradeex rivals start", key("no_market"));
			refused(ctx, alone, "aktradeex events start ak_trade_expansion:no_such_event", key("events.unknown"));
			ServerCases.withMarket(ctx, (c, player, market, stall) -> {
				c.registry().events().clear();
				c.registry().campaigns().clear();
				c.commandResult(player, "aktradeex events start");
				equal(1, c.registry().events().size(), "events after start");
				that(!market.eventMultipliers().isEmpty(), "the event does not move the market's prices");
				that(MarketEvents.get(c.registry().events().getFirst().event()) != null, "an unknown event started");
				equal(1, c.commandResult(player, "aktradeex events"), "listed events");
				equal(1, c.commandResult(player, "aktradeex events clear"), "cleared events");
				that(c.registry().events().isEmpty() && market.eventMultipliers().isEmpty(), "events clear left %s", market.eventMultipliers());

				c.commandResult(player, "aktradeex rivals start");
				equal(1, c.registry().campaigns().size(), "campaigns after start");
				equal(1, c.commandResult(player, "aktradeex rivals"), "listed campaigns");
				equal(1, c.commandResult(player, "aktradeex rivals clear"), "cleared campaigns");
				that(c.registry().campaigns().isEmpty(), "rivals clear left a campaign");
			});
		}));

		// ---- 72-5 the market itself
		cases.add(full("market_commands", List.of("72-5"), ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
			Identifier good = c.tradableGood(market, 1, 1);
			long normal = c.buyPrice(player, market, good);
			c.commandResult(player, "aktradeex market setx " + good + " -20");
			that(market.good(good).pressure() < -5, "X after setx -20: %s", market.good(good).pressure());
			that(c.buyPrice(player, market, good) > normal, "the price did not rise");
			market.good(good).setStock(0);
			c.commandResult(player, "aktradeex market reset");
			that(Math.abs(market.good(good).pressure()) < 0.01, "X after reset: %s", market.good(good).pressure());
			that(Math.abs(market.good(good).stock() - market.params(good).targetStock()) < 0.01, "stock after reset: %s", market.good(good).stock());
			refused(c, player, "aktradeex market setx ak_trade_expansion:no_such_good 5", key("not_traded"));
			refused(c, player, "aktradeex market reset 999999", key("no_market"));

			// The clock: info does not move it, advance does.
			long before = c.now();
			c.commandResult(player, "aktradeex clock");
			equal(before, c.now(), "the market clock after /aktradeex clock");
			c.commandResult(player, "aktradeex clock advance 1");
			equal(before + (long) PriceModel.TICKS_PER_DAY, c.now(), "the market clock after advance 1");
			MarketUpkeep.touch(c.level(), market);
		})));

		// ---- 72-6 the player's company
		cases.add(full("company_commands", List.of("72-6"), ctx -> {
			ctx.config(cfg -> {
				cfg.wallet.capacity = 1_000_000;
				cfg.company.matchChancePerDay = 0;
			});
			ServerChapterCases.markets(ctx, new int[]{0, 300}, (c, player, markets) -> {
				Market market = markets.getFirst();
				refused(c, player, "aktradeex company rank 3", key("company.none"));
				refused(c, player, "aktradeex company points 500", key("company.none"));
				refused(c, player, "aktradeex company challenge", key("company.no_challenge"));
				ServerCompanyCases.ready(c, player, markets);
				that(ServerCompanyCases.ask(c, player, market, CompanyRequestC2S.Action.FOUND, 0, "暁商会") == TradeResult.SUCCESS, "founding was refused");
				CompanyData.Company company = ServerCompanyCases.company(c, player);
				c.commandResult(player, "aktradeex company rank 3");
				equal(3, company.rank(), "the rank after company rank 3");
				c.commandResult(player, "aktradeex company points 500");
				double points = company.branch(market.id()).points(c.now(), 10);
				that(Math.abs(points - 500) < 1, "points after company points 500: %s", points);
				c.commandResult(player, "aktradeex company challenge");
				that(company.matches().current() != null, "company challenge started no contest");
			});
		}));

		return cases;
	}
}
