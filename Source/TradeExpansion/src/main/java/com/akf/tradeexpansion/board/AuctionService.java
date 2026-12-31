package com.akf.tradeexpansion.board;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.bank.BankAccounts;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AuctionMath;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.AuctionLot;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.AuctionBidC2S;
import com.akf.tradeexpansion.network.BoardRequestC2S;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * AE (v1.59): auctions on the bulletin board. A market of level {@code auction.minLevel} or higher puts a rare item up
 * with the chance {@code chancePerDay} a day; players bid on it from the board of any market that lists it, against a
 * rival guild that answers each morning up to a hidden limit. The lot ends on the morning {@code durationDays} after it
 * was put up (the guild answers once more first); the market keeps the item until the winning player opens its trading
 * post (v2.28), the result comes in the morning report. Bids are paid at once; an outbid player gets the money back into the account.
 */
public final class AuctionService {
	/** Days the result of a lot stays on the board after it ended. */
	public static final int NEWS_DAYS = 3;
	/** I (v2.31): a lot the guild took leaves the board's list after this many days (the market keeps it for the reports). */
	public static final int GUILD_NEWS_DAYS = 1;
	private static final int CHECK_INTERVAL = 20;

	/** Market id → the last day it was rolled for a new lot (not saved: the roll of a day is the same each time). */
	private static final Map<Long, Long> ROLLED = new HashMap<>();

	/** Players told that their inventory is full, while the trade screen stays open. */
	private static final Set<UUID> FULL = new HashSet<>();

	private AuctionService() {
	}

	private static TradeExpansionConfig.Auction config() {
		return TradeExpansionConfig.get().auction;
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_INTERVAL == 0) update(server);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ROLLED.clear();
			FULL.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> tellMissed(handler.getPlayer()));
		AuctionNotices.init();
	}

	/** Today on the market clock. */
	public static long today(MinecraftServer server) {
		return AdventureService.day(MarketClock.now(server.overworld()));
	}

	/** Puts lots up, lets the guild answer, ends lots and hands the items over (once a second). */
	public static void update(MinecraftServer server) {
		MarketRegistry registry = MarketRegistry.get(server);
		long today = today(server);
		boolean changed = false;
		for (Market market : List.copyOf(registry.all())) changed |= step(server, market, today);
		if (changed) registry.setDirty();
		handOver(server);
	}

	private static boolean step(MinecraftServer server, Market market, long today) {
		AuctionLot lot = market.auction();
		if (lot == null) return config().enabled && maybeOpen(server, market, today);
		if (!lot.ended()) {
			AuctionLot before = lot;
			if (lot.answeredDay() < today) lot = answer(server, market, lot, today);
			if (today >= lot.endDay()) lot = finish(server, market, lot);
			market.setAuction(lot);
			return !lot.equals(before);
		}
		if (!lot.delivered() && lot.bidder().isPresent()) keep(server, market, lot);
		if (today >= lot.endDay() + NEWS_DAYS) {
			market.setAuction(null);
			return true;
		}
		return false;
	}

	private static BankAccounts.Won won(Market market, AuctionLot lot) {
		return new BankAccounts.Won(market.id(), lot.item(), lot.endDay(), lot.bid());
	}

	/** The lot was won by a player: from now on the item waits in the player's name (also after the lot left the board). */
	private static void keep(MinecraftServer server, Market market, AuctionLot lot) {
		UUID player = lot.bidder().orElseThrow();
		BankAccounts accounts = BankAccounts.get(server);
		if (accounts.won(player).contains(won(market, lot))) return;
		accounts.addWon(player, won(market, lot));
		ServerPlayer online = server.getPlayerList().getPlayer(player);
		if (online == null) return; // told when joining
		Component item = name(server, lot.item());
		online.sendSystemMessage(Component.translatable("message.ak_trade_expansion.auction.won", item, MarketNames.name(market),
				CoinItem.formatCopper(lot.bid()), market.center().getX(), market.center().getZ()).withStyle(ChatFormatting.GOLD));
		AuctionNotices.add(online, market.id(), Component.translatable("message.ak_trade_expansion.auction.notice_won", item).withStyle(ChatFormatting.GOLD), 1);
	}

	/** Hands over what waits for the players who have the trade screen of the market open; with a full inventory it goes on waiting. */
	private static void handOver(MinecraftServer server) {
		BankAccounts accounts = BankAccounts.get(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!(player.containerMenu instanceof MarketMenu menu) || !player.isAlive()) {
				FULL.remove(player.getUUID());
				continue;
			}
			Market market = MarketRegistry.get(server).get(menu.marketId());
			if (market == null) continue;
			for (BankAccounts.Won won : accounts.won(player.getUUID())) {
				if (won.market() != market.id()) continue;
				ItemStack stack = stack(server.registryAccess(), won.item());
				if (stack.isEmpty()) continue; // its mod is gone: it waits
				Inventory inventory = player.getInventory();
				if (inventory.getFreeSlot() < 0 && inventory.getSlotWithRemainingSpace(stack) < 0) {
					if (FULL.add(player.getUUID())) {
						player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.auction.full", name(server, won.item()))
								.withStyle(ChatFormatting.YELLOW));
					}
					break;
				}
				if (!accounts.removeWon(player.getUUID(), won)) continue;
				inventory.placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
				AuctionLot lot = market.auction();
				if (lot != null && lot.ended() && !lot.delivered() && won(market, lot).equals(won)) {
					market.setAuction(lot.handedOver());
					MarketRegistry.get(server).setDirty();
				}
				AuctionNotices.drop(player, market.id());
				player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.auction.delivered", name(server, won.item()),
						MarketNames.name(market)).withStyle(ChatFormatting.GOLD));
				TradeExpansionConfig.logPlay("{} AUCTION FETCHED {} @market#{}", player.getPlainTextName(), won.item(), market.id());
			}
		}
	}

	/** Rolls once a day whether {@code market} puts a lot up. */
	private static boolean maybeOpen(MinecraftServer server, Market market, long today) {
		TradeExpansionConfig.Auction config = config();
		Long rolled = ROLLED.get(market.id());
		if (rolled != null && rolled == today) return false;
		ROLLED.put(market.id(), today);
		if (market.level() < config.minLevel || market.isSettlement() || market.isCamp()) return false;
		Random random = new Random(today * 0x9E3779B97F4A7C15L ^ market.id() * 0xC2B2AE3D27D4EB4FL ^ 0x41554354L);
		if (random.nextDouble() >= config.chancePerDay) return false;
		AuctionLot lot = create(server.registryAccess(), random, today);
		if (lot == null) return false;
		market.setAuction(lot);
		TradeExpansion.LOGGER.info("Market #{} puts {} up for auction until day {} (opening bid {})", market.id(), lot.item(), lot.endDay(),
				CoinItem.formatCopper(lot.bid()));
		return true;
	}

	/** A new lot: an item of {@code auction.items} that exists, and a rival guild; null when there is none. */
	public static AuctionLot create(HolderLookup.Provider access, Random random, long today) {
		TradeExpansionConfig.Auction config = config();
		List<AuctionMath.Spec> specs = new ArrayList<>();
		for (String entry : config.items) {
			AuctionMath.Spec spec = AuctionMath.parse(entry);
			if (spec != null && !stack(access, spec.key()).isEmpty()) specs.add(spec);
		}
		List<Identifier> guilds = new ArrayList<>(RivalGuilds.all().keySet());
		if (specs.isEmpty() || guilds.isEmpty()) return null;
		AuctionMath.Spec spec = specs.get(random.nextInt(specs.size()));
		Identifier guild = guilds.get(random.nextInt(guilds.size()));
		long limit = AuctionMath.rivalLimit(spec.value(), config.rivalMin, config.rivalMax, random.nextDouble());
		return AuctionLot.open(spec.key(), spec.value(), today, today + Math.max(1, config.durationDays),
				AuctionMath.startBid(spec.value(), config.startRatio), guild, limit);
	}

	/** The guild's answer on the morning {@code today}: it outbids a leading player while its limit allows. */
	private static AuctionLot answer(MinecraftServer server, Market market, AuctionLot lot, long today) {
		if (lot.bidder().isEmpty()) return lot.answered(today);
		long amount = AuctionMath.rivalAnswer(lot.limit(), lot.bid(), config().raise);
		if (amount < 0) return lot.answered(today);
		refund(server, market, lot, amount, today);
		return lot.withGuildBid(amount, today);
	}

	/**
	 * Pays the leading player's bid back into the account (outbid by {@code newBid}) and tells the player the time left
	 * and the next bid, or that the lot is lost when it was the last morning. A player who is away is told when joining.
	 */
	private static void refund(MinecraftServer server, Market market, AuctionLot lot, long newBid, long today) {
		UUID player = lot.bidder().orElse(null);
		if (player == null) return;
		BankService.accounts(server, player).add(player, lot.bid());
		boolean lost = today >= lot.endDay();
		int days = AuctionMath.daysLeft(lot.endDay(), today) + 1;
		TradeExpansionConfig.logPlay("{} OUTBID {} @market#{} {} by {} ({})", lot.bidderName(), lot.item(), market.id(), CoinItem.formatCopper(lot.bid()),
				CoinItem.formatCopper(newBid), lost ? "last morning" : days + " days left");
		ServerPlayer online = server.getPlayerList().getPlayer(player);
		if (online != null) {
			Component item = name(server, lot.item());
			Component place = MarketNames.name(market);
			String paid = CoinItem.formatCopper(lot.bid());
			online.sendSystemMessage((lost
					? Component.translatable("message.ak_trade_expansion.auction.outbid_last", item, place, paid, CoinItem.formatCopper(newBid))
					: Component.translatable("message.ak_trade_expansion.auction.outbid", item, place, paid, CoinItem.formatCopper(newBid), days,
							CoinItem.formatCopper(AuctionMath.nextBid(newBid, true, config().raise)))).withStyle(ChatFormatting.YELLOW));
			AuctionNotices.add(online, market.id(), lost ? lostNotice(item) : outbidNotice(item, newBid, days), 1);
			BankService.sendAccount(online);
		} else {
			BankAccounts.get(server).addOutbid(player, new BankAccounts.Outbid(market.id(), lot.item(), lot.endDay(), lot.bid()));
		}
	}

	/** The short text above the hotbar (v2.26). */
	private static Component outbidNotice(Component item, long bid, int days) {
		return Component.translatable("message.ak_trade_expansion.auction.notice", item,
				CoinItem.formatCopper(AuctionMath.nextBid(bid, true, config().raise)), days).withStyle(ChatFormatting.YELLOW);
	}

	private static Component lostNotice(Component item) {
		return Component.translatable("message.ak_trade_expansion.auction.notice_last", item).withStyle(ChatFormatting.YELLOW);
	}

	/** Tells a joining player what waits to be fetched, and the lots they were outbid on while away, as they stand now. */
	private static void tellMissed(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		long today = today(server);
		for (BankAccounts.Won won : BankAccounts.get(server).won(player.getUUID())) {
			Market market = MarketRegistry.get(server).get(won.market());
			if (market == null) continue;
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.auction.waiting", name(server, won.item()), MarketNames.name(market),
					market.center().getX(), market.center().getZ()).withStyle(ChatFormatting.GOLD));
		}
		for (BankAccounts.Outbid missed : BankAccounts.get(server).takeOutbid(player.getUUID())) {
			Market market = MarketRegistry.get(server).get(missed.market());
			if (market == null) continue; // deleted since: the money is in the account
			Component item = name(server, missed.item());
			Component place = MarketNames.name(market);
			String paid = CoinItem.formatCopper(missed.paid());
			AuctionLot lot = market.auction();
			boolean open = lot != null && !lot.ended() && lot.item().equals(missed.item()) && lot.endDay() == missed.endDay() && today < lot.endDay();
			if (open) {
				int days = AuctionMath.daysLeft(lot.endDay(), today) + 1;
				player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.auction.outbid_away", item, place, paid,
						CoinItem.formatCopper(lot.bid()), days, CoinItem.formatCopper(AuctionMath.nextBid(lot.bid(), true, config().raise)))
						.withStyle(ChatFormatting.YELLOW));
				AuctionNotices.add(player, market.id(), outbidNotice(item, lot.bid(), days), AuctionNotices.JOIN_WAIT);
			} else {
				player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.auction.outbid_away_last", item, place, paid)
						.withStyle(ChatFormatting.YELLOW));
				AuctionNotices.add(player, market.id(), lostNotice(item), AuctionNotices.JOIN_WAIT);
			}
		}
	}

	/** {@code market} is about to be deleted by a command: a bid on its lot goes back, and what was paid for items not fetched yet. */
	public static void onMarketDeleted(MinecraftServer server, Market market) {
		AuctionLot lot = market.auction();
		if (lot != null && !lot.delivered() && lot.bidder().isPresent()) {
			if (lot.ended()) keep(server, market, lot);
			else payBack(server, market, lot.bidder().get(), lot.item(), lot.bid());
			market.setAuction(null);
		}
		BankAccounts accounts = BankAccounts.get(server);
		for (UUID player : accounts.winnersAt(market.id())) {
			for (BankAccounts.Won won : accounts.won(player)) {
				if (won.market() == market.id() && accounts.removeWon(player, won)) payBack(server, market, player, won.item(), won.paid());
			}
		}
	}

	private static void payBack(MinecraftServer server, Market market, UUID player, String item, long paid) {
		BankService.accounts(server, player).add(player, paid);
		TradeExpansionConfig.logPlay("{} BID BACK {} @market#{} {} (the market was deleted)", player, item, market.id(), CoinItem.formatCopper(paid));
		ServerPlayer online = server.getPlayerList().getPlayer(player);
		if (online != null) BankService.sendAccount(online);
	}

	private static AuctionLot finish(MinecraftServer server, Market market, AuctionLot lot) {
		AuctionLot ended = lot.end();
		TradeExpansion.LOGGER.info("Auction of {} @market#{} ended: {} for {}", lot.item(), market.id(),
				lot.bidder().isPresent() ? lot.bidderName() : lot.guild().toString(), CoinItem.formatCopper(lot.bid()));
		if (ended.bidder().isPresent()) keep(server, market, ended);
		return ended;
	}

	/** "Bid" on the board: pays the bid and takes the lead (the money of the player outbid goes back to the account). */
	public static void bid(ServerPlayer player, AuctionBidC2S request) {
		MinecraftServer server = player.level().getServer();
		MarketRegistry registry = MarketRegistry.get(server);
		Market here = registry.get(request.marketId());
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), here, request.amount() > 0 && request.expectedBid() > 0);
		Market lotMarket = registry.get(request.lotMarket());
		AuctionLot lot = lotMarket == null ? null : lotMarket.auction();
		TradeExpansionConfig.Auction config = config();
		TradeResult result;
		if (access != MarketMenu.Access.OK) {
			result = access.result();
		} else if (lot == null || lot.ended() || today(server) >= lot.endDay() || !BoardService.reaches(here, lotMarket)) {
			result = TradeResult.NOT_AVAILABLE;
		} else if (lot.bid() != request.expectedBid()) {
			result = TradeResult.PRICE_CHANGED;
		} else if (lot.bidder().filter(player.getUUID()::equals).isPresent()) {
			result = TradeResult.AUCTION_LEADING;
		} else if (request.amount() < AuctionMath.nextBid(lot.bid(), lot.anyBid(), config.raise)
				|| request.amount() > AuctionMath.nextBid(lot.bid(), lot.anyBid(), config.raise) * 2) {
			result = TradeResult.INVALID_REQUEST;
		} else if (request.useCard() && !BankService.hasValidCard(player)) {
			result = TradeResult.CARD_INVALID;
		} else if (!Payments.canPay(player, here, request.amount(), request.useCard()) || !Payments.pay(player, here, request.amount(), request.useCard())) {
			result = TradeResult.INSUFFICIENT_FUNDS;
		} else {
			refund(server, lotMarket, lot, request.amount(), today(server));
			lotMarket.setAuction(lot.withPlayerBid(player.getUUID(), player.getPlainTextName(), request.amount()));
			AuctionNotices.drop(player, lotMarket.id());
			registry.setDirty();
			if (TradeExpansionConfig.get().log.trades) {
				TradeExpansion.LOGGER.info("{} BID {} @market#{} amount={}{}", player.getPlainTextName(), lot.item(), lotMarket.id(),
						CoinItem.formatCopper(request.amount()), request.useCard() ? " (card)" : "");
			}
			ServerPlayNetworking.send(player, new QuestResultS2C(TradeResult.SUCCESS, QuestResultS2C.Kind.BID, request.amount(), 0));
			BankService.sendAccount(player);
			BoardService.handle(player, new BoardRequestC2S(here.id()));
			return;
		}
		ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.BID, 0, 0));
		if (here != null && (result == TradeResult.PRICE_CHANGED || result == TradeResult.NOT_AVAILABLE)) {
			BoardService.handle(player, new BoardRequestC2S(here.id())); // the board shows the lots again
		}
	}

	/** The morning report's lines on the lots {@code player} bid on that ended since the last report. */
	public static List<Component> reportLines(ServerPlayer player, long lastReport, long reportDay) {
		MinecraftServer server = player.level().getServer();
		update(server);
		long today = today(server);
		long since = today - Math.max(1, reportDay - lastReport);
		List<Component> lines = new ArrayList<>();
		for (Market market : MarketRegistry.get(server).all()) {
			AuctionLot lot = market.auction();
			if (lot == null || !lot.ended() || lot.endDay() <= since || lot.endDay() > today || !lot.bidders().contains(player.getUUID())) continue;
			boolean won = lot.bidder().filter(player.getUUID()::equals).isPresent();
			Component winner = lot.bidder().isPresent() ? Component.literal(lot.bidderName()) : RivalGuilds.name(lot.guild());
			lines.add(won ? Component.translatable(lot.delivered() ? "notebook.ak_trade_expansion.report.auction.won" : "notebook.ak_trade_expansion.report.auction.won_waiting", name(server, lot.item()), MarketNames.name(market),
							CoinItem.formatCopper(lot.bid())).withStyle(ChatFormatting.GOLD)
					: Component.translatable("notebook.ak_trade_expansion.report.auction.lost", name(server, lot.item()), MarketNames.name(market),
							winner, CoinItem.formatCopper(lot.bid())).withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}

	/** The item of a lot's key ({@code namespace:item} or {@code namespace:item#namespace:enchantment}); empty when unknown. */
	public static ItemStack stack(HolderLookup.Provider access, String key) {
		int hash = key.indexOf('#');
		Identifier itemId = Identifier.tryParse(hash < 0 ? key : key.substring(0, hash));
		if (itemId == null || !BuiltInRegistries.ITEM.containsKey(itemId)) return ItemStack.EMPTY;
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(itemId));
		if (stack.isEmpty() || hash < 0) return stack;
		Identifier enchantmentId = Identifier.tryParse(key.substring(hash + 1));
		if (enchantmentId == null) return ItemStack.EMPTY;
		Optional<Holder.Reference<Enchantment>> enchantment = access.lookupOrThrow(Registries.ENCHANTMENT)
				.get(ResourceKey.create(Registries.ENCHANTMENT, enchantmentId));
		if (enchantment.isEmpty()) return ItemStack.EMPTY;
		int level = enchantment.get().value().getMaxLevel();
		if (stack.is(Items.ENCHANTED_BOOK)) return EnchantmentHelper.createBook(new EnchantmentInstance(enchantment.get(), level));
		stack.enchant(enchantment.get(), level);
		return stack;
	}

	/** The name of a lot's item. */
	public static Component name(MinecraftServer server, String key) {
		ItemStack stack = stack(server.registryAccess(), key);
		if (stack.isEmpty()) return Component.literal(key);
		if (stack.is(Items.ENCHANTED_BOOK)) {
			var enchantments = EnchantmentHelper.getEnchantmentsForCrafting(stack);
			for (var entry : enchantments.entrySet()) {
				return Component.translatable("message.ak_trade_expansion.auction.book", Enchantment.getFullname(entry.getKey(), entry.getIntValue()));
			}
		}
		return stack.getHoverName();
	}
}
