package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.board.AuctionNotices;
import com.akf.tradeexpansion.board.AuctionService;
import com.akf.tradeexpansion.board.BoardService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AuctionMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.AuctionLot;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.network.AuctionBidC2S;
import com.akf.tradeexpansion.network.BoardRequestC2S;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.trade.TradeResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** AE (v1.59): auctions on the bulletin board (checklist chapter 67). */
final class ServerAuctionCases {
	private ServerAuctionCases() {
	}

	private static void days(ServerCtx c, int days) {
		c.registry().addClockOffset(days * (long) PriceModel.TICKS_PER_DAY);
	}

	private static long bank(ServerCtx c, ServerPlayer player) {
		return BankService.accounts(c.server(), player.getUUID()).balance(player.getUUID());
	}

	private static void steps(ServerCtx c, int steps) {
		for (int i = 0; i < steps; i++) AuctionNotices.step(c.server());
	}

	/** The keys of the auction notices sent above the hotbar since the last {@code forget}. */
	private static List<String> overlays(ServerCtx c, ServerPlayer player) {
		return c.sent(player).stream()
				.map(p -> p instanceof net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket t ? t.text()
						: p instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket s && s.overlay() ? s.content() : null)
				.filter(t -> t != null && t.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents)
				.map(t -> ((net.minecraft.network.chat.contents.TranslatableContents) t.getContents()).getKey())
				.filter(k -> k.startsWith("message.ak_trade_expansion.auction.notice")).toList();
	}

	private static long bells(ServerCtx c, ServerPlayer player) {
		return c.sent(player).stream().filter(p -> p instanceof net.minecraft.network.protocol.game.ClientboundSoundPacket s
				&& s.getSound().value() == net.minecraft.sounds.SoundEvents.BELL_BLOCK).count();
	}

	private static BoardS2C board(ServerCtx c, ServerPlayer player, Market here) {
		c.forget(player);
		BoardService.handle(player, new BoardRequestC2S(here.id()));
		List<BoardS2C> boards = c.payloads(player, BoardS2C.class);
		that(!boards.isEmpty(), "no board was sent");
		return boards.getLast();
	}

	private static BoardS2C.LotView lot(BoardS2C board, Market market) {
		return board.lots().stream().filter(l -> l.marketId() == market.id()).findFirst().orElse(null);
	}

	private static TradeResult bid(ServerCtx c, ServerPlayer player, Market here, Market lotMarket, long expected, long amount) {
		c.forget(player);
		AuctionService.bid(player, new AuctionBidC2S(here.id(), lotMarket.id(), expected, amount, false));
		return ServerChapterCases.questResult(c, player);
	}

	private static void result(TradeResult expected, TradeResult actual, String what) {
		that(expected == actual, "%s: %s", what, actual);
	}

	private static boolean hasKey(List<Component> lines, String key) {
		return lines.stream().anyMatch(l -> l.getContents() instanceof TranslatableContents t && t.getKey().equals(key));
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("auction", List.of("67-14", "67-1", "67-2", "67-3", "67-4", "67-5", "67-6", "67-9", "67-10", "67-11"),
				"設定 auction.chancePerDay を 1 にすると、レベルが足りない市場は競りを出さず、足りる市場は次の日に始めの値・締め切り・商会の付いた競りを出すこと。"
						+ "掲示板に半径の中の競りが出て、入札するとお金が減って自分が最高になり、ほかの人に上回られると口座に戻ってチャットが出ること。"
						+ "自分が最高の時・値段が変わった時・お金が足りない時・半径の外の競りは断られること。毎朝商会が上限まで値を上げ、上限を越えると上げないこと。"
						+ "締め切りの朝に終わり、落とした人がその市場の交易所を開くと品を受け取れて（ほかの市場では受け取れない。荷物がいっぱいなら待つ。掲示板から消えた後も受け取れる）、日報に結果が出て、3日たつと消えること。だれも入札しないと商会が落とすこと。保存し直しても残ること。"
						+ "掲示板に値打ちと商会が競ってくる幅が届くこと。上回られたチャットに今の値・残りの日・次の最低額が出て、締め切りの朝なら落とせなかったと出ること。"
						+ "死亡画面の間は品を渡さないこと。市場が消える時は、入札とまだ受け取っていない品の代金が口座に戻ること"
						+ "（画面のボタン・本当の何日もの遊びは見ていない）",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0, 300}, (c, player, m) -> {
					Market a = m.get(0);
					Market b = m.get(1);
					// 67-1: put up once a day by markets of the level
					a.setAuction(null);
					c.config(cfg -> {
						cfg.auction.enabled = true;
						cfg.auction.chancePerDay = 1;
						cfg.auction.minLevel = a.level() + 1;
					});
					days(c, 1);
					AuctionService.update(c.server());
					that(a.auction() == null, "a market below auction.minLevel put a lot up: %s", a.auction());
					c.config(cfg -> cfg.auction.minLevel = 1);
					AuctionService.update(c.server());
					that(a.auction() == null, "a second roll on the same day");
					days(c, 1);
					long today = AuctionService.today(c.server());
					AuctionService.update(c.server());
					AuctionLot opened = a.auction();
					that(opened != null, "no lot was put up with chancePerDay 1");
					TradeExpansionConfig.Auction config = TradeExpansionConfig.get().auction;
					equal(AuctionMath.startBid(opened.value(), config.startRatio), opened.bid(), "opening bid");
					equal(today + config.durationDays, opened.endDay(), "last morning");
					that(RivalGuilds.all().containsKey(opened.guild()), "guild %s", opened.guild());
					that(opened.limit() >= Math.round(opened.value() * config.rivalMin) && opened.limit() <= Math.round(opened.value() * config.rivalMax),
							"guild's limit %s for value %s", opened.limit(), opened.value());
					that(!AuctionService.stack(c.server().registryAccess(), opened.item()).isEmpty(), "unknown item %s", opened.item());
					c.config(cfg -> cfg.auction.chancePerDay = 0);

					// a known lot: elytra, opening bid 3000, the guild pays up to 4000
					Identifier guild = RivalGuilds.all().keySet().iterator().next();
					a.setAuction(AuctionLot.open("minecraft:elytra", 6000, today, today + 3, 3000, guild, 4000));
					b.setAuction(AuctionLot.open("minecraft:enchanted_book#minecraft:mending", 1500, today, today + 3, 750, guild, 1000));
					// 67-2: the board lists the lots within its radius (this market's too)
					BoardS2C board = board(c, player, a);
					BoardS2C.LotView view = lot(board, a);
					that(view != null && lot(board, b) != null, "lots on the board: %s", board.lots());
					that(view.item().is(Items.ELYTRA), "item %s", view.item());
					equal(3000L, view.bid(), "bid shown");
					equal(3000L, view.nextBid(), "next bid shown");
					equal(BoardS2C.LotView.NOBODY, view.leader(), "leader shown");
					equal(2, view.daysLeft(), "days left shown");
					// 67-9: the worth and the range of the guild's limit (not the limit itself)
					equal(6000L, view.value(), "worth shown");
					equal(Math.round(6000 * config.rivalMin), view.guildMin(), "the least the guild pays");
					equal(Math.round(6000 * config.rivalMax), view.guildMax(), "the most the guild pays");
					that(lot(board, b).item().is(Items.ENCHANTED_BOOK) && lot(board, b).name().getString().contains(
							Component.translatable("enchantment.minecraft.mending").getString()), "the book: %s", lot(board, b).name().getString());
					equal(a.id(), board.lots().getFirst().marketId(), "the first lot listed is the nearest lot");

					// 67-3: bids
					ServerPlayer other = c.player(player.blockPosition());
					ServerChapterCases.openAt(c, other, m, 0);
					c.emptyInventory(player);
					c.emptyInventory(other);
					long bankBefore = bank(c, player);
					result(TradeResult.INSUFFICIENT_FUNDS, bid(c, player, a, a, 3000, 3000), "bid without money");
					c.giveMoney(player, 10_000);
					c.giveMoney(other, 10_000);
					result(TradeResult.INVALID_REQUEST, bid(c, player, a, a, 3000, 2999), "bid under the opening bid");
					result(TradeResult.SUCCESS, bid(c, player, a, a, 3000, 3000), "first bid");
					equal(7_000L, c.balance(player), "money after the bid");
					view = lot(board(c, player, a), a);
					equal(BoardS2C.LotView.YOU, view.leader(), "leader after the bid");
					equal(3300L, view.nextBid(), "next bid after the bid");
					result(TradeResult.AUCTION_LEADING, bid(c, player, a, a, 3000, 3300), "bid on one's own lead");
					result(TradeResult.PRICE_CHANGED, bid(c, other, a, a, 2000, 3300), "bid on an old price");
					result(TradeResult.SUCCESS, bid(c, other, a, a, 3000, 3300), "the other player's bid");
					equal(bankBefore + 3000, bank(c, player), "the outbid player's account");
					that(c.gotMessage(player, "message.ak_trade_expansion.auction.outbid"), "no outbid message: %s", c.messages(player));
					// 67-10: the message tells the new bid, the days left and the next bid
					List<String> told = c.messageArgs(player, "message.ak_trade_expansion.auction.outbid").subList(2, 6);
					that(List.of(CoinItem.formatCopper(3000), CoinItem.formatCopper(3300), "3", CoinItem.formatCopper(3630)).equals(told), "outbid by a player: %s", told);
					equal(BoardS2C.LotView.PLAYER, lot(board(c, player, a), a).leader(), "leader seen by the outbid player");
					// beyond the board's radius
					c.config(cfg -> cfg.board.radius = 100);
					result(TradeResult.NOT_AVAILABLE, bid(c, player, a, b, 750, 750), "bid on a lot beyond the radius");
					that(lot(board(c, player, a), b) == null, "a lot beyond the radius is listed");
					c.config(cfg -> cfg.board.radius = new TradeExpansionConfig.Board().radius);

					// 67-4: the guild answers each morning up to its limit
					long otherBank = bank(c, other);
					days(c, 1);
					AuctionService.update(c.server());
					that(a.auction().guildBid() && a.auction().bidder().isEmpty(), "the guild did not answer: %s", a.auction());
					equal(3630L, a.auction().bid(), "the guild's bid");
					told = c.messageArgs(other, "message.ak_trade_expansion.auction.outbid").subList(2, 6);
					that(List.of(CoinItem.formatCopper(3300), CoinItem.formatCopper(3630), "2", CoinItem.formatCopper(3993)).equals(told), "outbid by the guild: %s", told);
					equal(otherBank + 3300, bank(c, other), "account of the player the guild outbid");
					equal(BoardS2C.LotView.GUILD, lot(board(c, player, a), a).leader(), "leader after the guild's bid");
					result(TradeResult.SUCCESS, bid(c, player, a, a, 3630, 3993), "bid over the guild");
					days(c, 1);
					AuctionService.update(c.server());
					that(a.auction().bidder().filter(player.getUUID()::equals).isPresent(), "the guild went over its limit: %s", a.auction());

					// 67-5: the last morning ends it; the winner gets the item and the report tells
					player.closeContainer();
					days(c, 1);
					AuctionService.update(c.server());
					that(a.auction().ended(), "the lot did not end on its last morning: %s", a.auction());
					that(c.gotMessage(player, "message.ak_trade_expansion.auction.won"), "not told that the lot is won: %s", c.messages(player));
					// 67-14: only the market that held the auction hands it over
					ServerChapterCases.openAt(c, player, m, 1);
					AuctionService.update(c.server());
					that(!a.auction().delivered() && c.count(player, Items.ELYTRA) == 0, "handed over at another market: %s", a.auction());
					that(lot(board(c, player, b), a).waiting(), "the board does not say that it waits");
					that(hasKey(AuctionService.reportLines(player, LedgerService.today(c.server()) - 1, LedgerService.today(c.server())),
							"notebook.ak_trade_expansion.report.auction.won_waiting"), "no 'collect it' line in the report");
					ServerPlayer back = c.rejoin(player);
					that(c.gotMessage(back, "message.ak_trade_expansion.auction.waiting"), "not told at joining: %s", c.messages(back));
					player = back;
					// a full inventory: it goes on waiting, told once
					ServerChapterCases.openAt(c, player, m, 0);
					for (int slot = 0; slot < 36; slot++) if (player.getInventory().getItem(slot).isEmpty()) player.getInventory().setItem(slot, new net.minecraft.world.item.ItemStack(Items.DIRT, 64));
					c.forget(player);
					AuctionService.update(c.server());
					AuctionService.update(c.server());
					that(!a.auction().delivered() && c.count(player, Items.ELYTRA) == 0, "handed over into a full inventory: %s", a.auction());
					equal(1L, c.messages(player).stream().filter(t -> t.contains("auction.full")).count(), "messages of the full inventory");
					for (int slot = 0; slot < 36; slot++) if (player.getInventory().getItem(slot).is(Items.DIRT)) player.getInventory().setItem(slot, net.minecraft.world.item.ItemStack.EMPTY);
					float health = player.getHealth();
					player.setHealth(0); // on the death screen it would be lost with the old inventory
					AuctionService.update(c.server());
					that(!a.auction().delivered() && c.count(player, Items.ELYTRA) == 0, "handed over to a dead player: %s", a.auction());
					player.setHealth(health);
					AuctionService.update(c.server());
					AuctionService.update(c.server());
					that(a.auction().delivered() && c.count(player, Items.ELYTRA) == 1, "the elytra was not handed over: %s", a.auction());
					that(c.gotMessage(player, "message.ak_trade_expansion.auction.delivered"), "no message of the delivery: %s", c.messages(player));
					long reportDay = LedgerService.today(c.server());
					that(hasKey(AuctionService.reportLines(player, reportDay - 1, reportDay), "notebook.ak_trade_expansion.report.auction.won"),
							"no 'won' line in the report");
					that(hasKey(AuctionService.reportLines(other, reportDay - 1, reportDay), "notebook.ak_trade_expansion.report.auction.lost"),
							"no 'lost' line in the other player's report");
					view = lot(board(c, player, a), a);
					that(view != null && view.ended() && view.leader() == BoardS2C.LotView.YOU, "the result on the board: %s", view);
					// saved and loaded again
					var ops = RegistryOps.create(JsonOps.INSTANCE, c.server().registryAccess());
					Market copy = Market.CODEC.parse(ops, Market.CODEC.encodeStart(ops, a).getOrThrow()).getOrThrow();
					that(a.auction().equals(copy.auction()), "the lot after saving: %s", copy.auction());

					// 67-6: gone after a few days; nobody bid: the guild takes it
					days(c, AuctionService.NEWS_DAYS);
					AuctionService.update(c.server());
					that(a.auction() == null, "the result stayed: %s", a.auction());
					long now = AuctionService.today(c.server());
					a.setAuction(AuctionLot.open("minecraft:totem_of_undying", 1800, now - 3, now, 900, guild, 1500));
					AuctionService.update(c.server());
					that(a.auction().ended() && a.auction().bidder().isEmpty() && a.auction().delivered(), "the guild did not take the unbid lot: %s", a.auction());
					equal(BoardS2C.LotView.GUILD, lot(board(c, player, a), a).leader(), "winner of the unbid lot");
					// v2.31: the guild's lot leaves the list after a day; the market keeps it for the reports
					days(c, AuctionService.GUILD_NEWS_DAYS);
					AuctionService.update(c.server());
					that(a.auction() != null && lot(board(c, player, a), a) == null, "the guild's lot is still listed: %s", a.auction());
					now = AuctionService.today(c.server());
					// 67-10: outbid on the last morning: the lot is lost, no next bid
					a.setAuction(AuctionLot.open("minecraft:totem_of_undying", 1800, now - 3, now, 900, guild, 1500)
							.withPlayerBid(player.getUUID(), player.getPlainTextName(), 1000));
					AuctionService.update(c.server());
					that(a.auction().ended() && a.auction().guildBid(), "the guild did not answer on the last morning: %s", a.auction());
					told = c.messageArgs(player, "message.ak_trade_expansion.auction.outbid_last");
					that(told != null, "no message of the lost lot: %s", c.messages(player));
					that(List.of(CoinItem.formatCopper(1000), CoinItem.formatCopper(1100)).equals(told.subList(2, 4)), "lost on the last morning: %s", told);
					// a market deleted by a command: the bid goes back
					long before = bank(c, player);
					a.setAuction(AuctionLot.open("minecraft:totem_of_undying", 1800, now, now + 3, 900, guild, 1500)
							.withPlayerBid(player.getUUID(), player.getPlainTextName(), 1000));
					AuctionService.onMarketDeleted(c.server(), a);
					that(a.auction() == null, "the lot of a deleted market stayed: %s", a.auction());
					equal(before + 1000, bank(c, player), "the bid at a deleted market");
					// 67-14: not fetched: the lot leaves the board, the item goes on waiting; the market deleted: paid back
					player.closeContainer();
					a.setAuction(AuctionLot.open("minecraft:totem_of_undying", 1800, now - 3, now, 900, guild, 1500)
							.withPlayerBid(player.getUUID(), player.getPlainTextName(), 1500));
					AuctionService.update(c.server());
					days(c, AuctionService.NEWS_DAYS);
					AuctionService.update(c.server());
					that(a.auction() == null, "a lot not fetched stays on the board: %s", a.auction());
					equal(1L, com.akf.tradeexpansion.bank.BankAccounts.get(c.server()).won(player.getUUID()).size(), "items waiting");
					before = bank(c, player); // with the interest of these days
					AuctionService.onMarketDeleted(c.server(), a);
					equal(before + 1500, bank(c, player), "what was paid for an item at a deleted market");
					equal(0L, com.akf.tradeexpansion.bank.BankAccounts.get(c.server()).won(player.getUUID()).size(), "items waiting after the market was deleted");
					// fetched after the lot left the board
					com.akf.tradeexpansion.bank.BankAccounts.get(c.server()).addWon(player.getUUID(), new com.akf.tradeexpansion.bank.BankAccounts.Won(a.id(), "minecraft:totem_of_undying", now, 1500));
					int totems = c.count(player, Items.TOTEM_OF_UNDYING);
					ServerChapterCases.openAt(c, player, m, 0);
					AuctionService.update(c.server());
					AuctionService.update(c.server());
					equal(totems + 1, c.count(player, Items.TOTEM_OF_UNDYING), "totems after fetching");
					b.setAuction(null);
				})));
		cases.add(partial("auction_notice", List.of("67-12", "67-13"),
				"上回られた時に、アクションバーに短い文が18回（約20秒）続けて届き、鐘の音が初めの1回だけ鳴ること。寝ている間と交易画面を開いている間は出ず、その後に出ること。もう一度入札すると出なくなること。締め切りの朝は落とせなかった文になること。いない間に上回られると、次に入った時にチャットとアクションバーに出て、その次は出ないこと。いない間に終わった競りは落とせなかった文になること",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0}, (c, player, m) -> {
					c.config(cfg -> cfg.auction.chancePerDay = 0);
					Market a = m.get(0);
					long today = AuctionService.today(c.server());
					Identifier guild = RivalGuilds.all().keySet().iterator().next();
					AuctionLot elytra = AuctionLot.open("minecraft:elytra", 6000, today - 1, today + 2, 3000, guild, 9000);
					AuctionLot last = AuctionLot.open("minecraft:totem_of_undying", 1800, today - 3, today, 900, guild, 1500);
					String notice = "message.ak_trade_expansion.auction.notice";

					ServerChapterCases.openAt(c, player, m, 0);
					a.setAuction(elytra.withPlayerBid(player.getUUID(), player.getPlainTextName(), 3000));
					c.forget(player);
					AuctionService.update(c.server());
					steps(c, 4);
					that(overlays(c, player).isEmpty(), "shown behind the trade screen");
					player.closeContainer();
					player.setSleepingPos(player.blockPosition()); // startSleeping needs a bed
					steps(c, 4);
					that(overlays(c, player).isEmpty(), "shown to a sleeping player");
					player.clearSleepingPos();
					steps(c, AuctionNotices.TIMES + 4);
					that(java.util.Collections.nCopies(AuctionNotices.TIMES, notice).equals(overlays(c, player)), "shown after the screen was closed" + ": %s", overlays(c, player));
					equal(1L, bells(c, player), "bells");

					// bidding again takes the notice away
					a.setAuction(elytra.withPlayerBid(player.getUUID(), player.getPlainTextName(), 3000));
					AuctionService.update(c.server());
					c.giveMoney(player, 10_000);
					ServerChapterCases.openAt(c, player, m, 0);
					result(TradeResult.SUCCESS, bid(c, player, a, a, 3300, 3630), "bid again");
					player.closeContainer();
					c.forget(player);
					steps(c, 4);
					that(overlays(c, player).isEmpty(), "shown after bidding again");

					// the last morning
					a.setAuction(last.withPlayerBid(player.getUUID(), player.getPlainTextName(), 1000));
					AuctionService.update(c.server());
					steps(c, 3);
					that(overlays(c, player).contains(notice + "_last"), "notice of the last morning: %s", overlays(c, player));

					// away: told once at the next join, also when the lot ended meanwhile
					for (boolean over : new boolean[] {false, true}) {
						a.setAuction((over ? last : elytra).withPlayerBid(player.getUUID(), player.getPlainTextName(), over ? 1000 : 3000));
						var back = c.leave(player);
						AuctionService.update(c.server());
						player = back.get();
						String key = "message.ak_trade_expansion.auction.outbid_away" + (over ? "_last" : "");
						that(c.gotMessage(player, key), "not told at joining (over=%s): %s", over, c.messages(player));
						that(CoinItem.formatCopper(over ? 1000 : 3000).equals(c.messageArgs(player, key).get(2)), "bid given back: %s", c.messageArgs(player, key));
						steps(c, 10);
						that(overlays(c, player).contains(over ? notice + "_last" : notice), "no notice after joining (over=%s): %s", over, overlays(c, player));
						player = c.rejoin(player);
						that(!c.gotMessage(player, key), "told twice (over=%s)", over);
					}
					a.setAuction(null);
				})));
		return cases;
	}
}
