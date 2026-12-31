package com.akf.tradeexpansion.notebook;

import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.adventure.SurveyData;
import com.akf.tradeexpansion.api.TradeExpansionEvents;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.LedgerMath;
import com.akf.tradeexpansion.core.MerchantMath;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.SurveyMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.Specialties;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.market.SettlementService;
import com.akf.tradeexpansion.market.SettlementSpots;
import com.akf.tradeexpansion.market.SpecialtyPrices;
import com.akf.tradeexpansion.network.NotebookRequestC2S;
import com.akf.tradeexpansion.network.NotebookS2C;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.staff.StaffService;
import com.akf.tradeexpansion.lottery.LotteryService;
import com.akf.tradeexpansion.stocks.StockService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The merchant's notebook and the morning report (design T, v0.81). Keeps each player's {@link Ledger}: trades at the
 * markets ({@link TradeExpansionEvents#TRADE}), delivered requests and what their staff made; in the morning (the day of
 * the overworld clock changed: sunrise, or waking up) tells each online player the takings of the days since their last
 * report. The notebook item shows the ledger and the prices of the markets the player last visited.
 */
public final class LedgerService {
	/** Goods shown for a day in the notebook. */
	public static final int TOP_GOODS = 5;

	/** How far a player may be from the lectern their notebook screen was opened from (blocks). */
	private static final double LECTERN_REACH = 8.0;

	private static int tickCounter;
	/** v0.85: the lectern each player's open notebook screen was opened from (not saved; gone when they use a notebook). */
	private static final Map<UUID, GlobalPos> LECTERNS = new HashMap<>();

	private LedgerService() {
	}

	private static TradeExpansionConfig.Notebook config() {
		return TradeExpansionConfig.get().notebook;
	}

	public static void register() {
		TradeExpansionEvents.TRADE.register(LedgerService::onTrade);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++tickCounter % 20 == 0) reportMornings(server);
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> useLectern(player, level, hit.getBlockPos()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LECTERNS.remove(handler.getPlayer().getUUID()));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(handler.getPlayer())); // W
	}

	/** W: the markets the player traded at before v1.09 count for the rank; the rank and encyclopedia advancements. */
	private static void onJoin(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Ledger ledger = Ledger.get(server);
		Ledger.Book book = ledger.find(player.getUUID());
		if (book == null) return;
		if (mergeMarkets(player, book)) ledger.setDirty();
		MerchantRanks.onJoin(player, ledger, book);
		Encyclopedia.award(player, book);
		shopAdvancements(player, book);
	}

	/** W-1: the markets of the "trade at N markets" advancements go into the ledger too. */
	private static boolean mergeMarkets(ServerPlayer player, Ledger.Book book) {
		return book.markets.addAll(player.getAttachedOrElse(TradeAdvancements.TRADED_MARKETS, List.of()));
	}

	/** AD-4: the markets the player knows: those of the price notes and those they traded at. */
	public static java.util.Set<Long> knownMarkets(ServerPlayer player) {
		java.util.Set<Long> known = new java.util.HashSet<>(player.getAttachedOrElse(TradeAdvancements.TRADED_MARKETS, List.of()));
		Ledger.Book book = Ledger.get(player.level().getServer()).find(player.getUUID());
		if (book != null) {
			known.addAll(book.markets);
			for (Ledger.PriceNote note : book.notes) known.add(note.market());
		}
		return known;
	}

	/** Today's day number: days of the overworld clock (day 0 starts at the first sunrise), so a day starts in the morning. */
	public static long today(MinecraftServer server) {
		return LedgerMath.dayOf(server.overworld().getOverworldClockTime(), PriceModel.TICKS_PER_DAY);
	}

	private static LedgerMath.Day page(MinecraftServer server, Ledger.Book book) {
		return book.day(today(server), config().keepDays);
	}

	// ---- recording ----

	/** A trade on the trade screen or "sell all": buying adds to what the goods cost the player, selling takes from it. */
	static void onTrade(TradeExpansionEvents.Trade trade) {
		MinecraftServer server = trade.player().level().getServer();
		Ledger ledger = Ledger.get(server);
		Ledger.Book book = ledger.book(trade.player().getUUID());
		LedgerMath.Day day = page(server, book);
		LedgerMath.Basis basis = book.basis(trade.goods());
		if (trade.buy()) {
			basis.add(trade.itemCount(), trade.total());
			day.bought(trade.total());
		} else {
			long cost = basis.take(trade.itemCount());
			day.sold(trade.goods().toString(), trade.itemCount(), trade.total(), cost);
		}
		// W: the lifetime figures of the rank, and the encyclopedia
		book.volume += trade.total();
		com.akf.tradeexpansion.market.Market at = com.akf.tradeexpansion.market.MarketRegistry.get(server).get(trade.marketId());
		if (at == null || !at.isCamp()) book.markets.add(trade.marketId()); // AB-24: a camp is no market to count
		mergeMarkets(trade.player(), book);
		Encyclopedia.record(trade.player(), book, trade.goods());
		if (!trade.buy()) specialtySold(trade.player(), server, trade.marketId(), trade.goods());
		if (!trade.buy()) frontierSupplied(trade.player(), server, trade.marketId(), trade.goods());
		ledger.setDirty();
		MerchantRanks.check(server, trade.player().getUUID(), ledger, book);
	}

	/** R (W-3): a specialty sold away from its origin, with its price multiplier for the distance. */
	private static void specialtySold(ServerPlayer player, MinecraftServer server, long marketId, Identifier goodsId) {
		if (!Specialties.isSpecialty(goodsId)) return;
		Market market = MarketRegistry.get(server).get(marketId);
		if (market == null || !SpecialtyPrices.buysOnly(market, goodsId)) return;
		double m = SpecialtyPrices.multiplier(market, goodsId);
		TradeAdvancements.event(player, TradeAdvancements.SPECIALTY_SOLD,
				Math.round(m * 100));
		if (SpecialtyPrices.fromOtherDimension(market, goodsId)) TradeAdvancements.event(player, TradeAdvancements.SPECIALTY_OTHER_DIMENSION, 1);
	}

	/** R (AB-11, v1.40): supplies sold at a frontier market for more. */
	private static void frontierSupplied(ServerPlayer player, MinecraftServer server, long marketId, Identifier goodsId) {
		Market market = MarketRegistry.get(server).get(marketId);
		if (market != null && com.akf.tradeexpansion.market.Frontier.raised(market, goodsId)) {
			TradeAdvancements.event(player, TradeAdvancements.FRONTIER_SUPPLIED, 1);
		}
	}

	/** J: a delivery request was fulfilled with {@code items} items of {@code goods} for {@code reward}. */
	public static void onRequestDelivered(ServerPlayer player, Identifier goods, int items, long reward) {
		MinecraftServer server = player.level().getServer();
		Ledger ledger = Ledger.get(server);
		Ledger.Book book = ledger.book(player.getUUID());
		long cost = goods == null ? 0 : book.basis(goods).take(items);
		page(server, book).quest(reward, cost);
		book.requests++; // W-1
		ledger.setDirty();
		MerchantRanks.check(server, player.getUUID(), ledger, book);
	}

	/**
	 * W-2 (v1.67): goods sold outside the trades (to the appraiser, AB-21, or ancient coins to the bank, AB-9) go into the
	 * encyclopedia; the ledger's figures stay as they are.
	 */
	public static void recordSeen(ServerPlayer player, java.util.Collection<Identifier> goods) {
		MinecraftServer server = player.level().getServer();
		Ledger ledger = Ledger.get(server);
		Ledger.Book book = ledger.book(player.getUUID());
		boolean added = false;
		for (Identifier id : goods) added |= Encyclopedia.record(player, book, id);
		if (!added) return;
		ledger.setDirty();
		MerchantRanks.check(server, player.getUUID(), ledger, book);
	}

	/**
	 * AB-7 (v1.36): {@code items} of {@code goods} delivered to a relief request for {@code reward}: income on today's page,
	 * but not a delivered request (that counts once, when the request is filled: {@link #onReliefFilled}).
	 */
	public static void onReliefDelivered(ServerPlayer player, Identifier goods, int items, long reward) {
		MinecraftServer server = player.level().getServer();
		Ledger ledger = Ledger.get(server);
		Ledger.Book book = ledger.book(player.getUUID());
		page(server, book).quest(reward, book.basis(goods).take(items));
		ledger.setDirty();
	}

	/** AB-7: a relief request was filled: one delivered request (W-1) for every player who delivered to it. */
	public static void onReliefFilled(MinecraftServer server, java.util.Collection<UUID> players) {
		Ledger ledger = Ledger.get(server);
		for (UUID uuid : players) {
			Ledger.Book book = ledger.book(uuid);
			book.requests++;
			MerchantRanks.check(server, uuid, ledger, book);
		}
		ledger.setDirty();
	}

	/** J-2: a transport request's cargo was delivered (the reward only; the deposit coming back is not income). */
	public static void onCargoDelivered(ServerPlayer player, long reward) {
		onRequestDelivered(player, null, 0, reward);
	}

	/**
	 * C-7: a cart with {@code owner}'s waybill sold {@code items} items of {@code goods} for {@code total} (after the fee)
	 * at a station. Recorded like a sale on the trade screen; the owner may be offline.
	 */
	public static void onFreightSale(MinecraftServer server, UUID owner, Identifier goods, int items, long total) {
		Ledger ledger = Ledger.get(server);
		Ledger.Book book = ledger.book(owner);
		long cost = book.basis(goods).take(items);
		page(server, book).sold(goods.toString(), items, total, cost);
		book.volume += total; // W-1
		ledger.setDirty();
		MerchantRanks.check(server, owner, ledger, book);
	}

	/** C-7: a cart with {@code owner}'s waybill delivered a cargo crate (the reward only). */
	public static void onFreightCargo(MinecraftServer server, UUID owner, long reward) {
		Ledger ledger = Ledger.get(server);
		Ledger.Book book = ledger.book(owner);
		page(server, book).quest(reward, 0);
		book.requests++; // W-1
		ledger.setDirty();
		MerchantRanks.check(server, owner, ledger, book);
	}

	/**
	 * AA (v1.31): {@code owner}'s shop shelf sold {@code items} items of {@code goods} (a goods id, or the item's id when
	 * it is not the market's goods) for {@code net} after the fee, to villager customers or (when {@code toPlayer})
	 * another player. Recorded like a sale on the trade screen (the day's sales and profit, the goods, the trade volume
	 * of the rank); the owner may be offline.
	 */
	public static void onShopSale(MinecraftServer server, UUID owner, Identifier goods, int items, long net, boolean toPlayer) {
		if (items <= 0) return;
		Ledger ledger = Ledger.get(server);
		Ledger.Book book = ledger.book(owner);
		long cost = book.basis(goods).take(items);
		page(server, book).sold(goods.toString(), items, net, cost);
		book.volume += net; // W-1
		book.shopTakings += net;
		if (toPlayer) book.shopCustomerItems += items;
		ledger.setDirty();
		MerchantRanks.check(server, owner, ledger, book);
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		if (player != null) shopAdvancements(player, book);
	}

	/** R (AA): the shop advancements from the ledger's totals (also on joining, for sales made while offline). */
	private static void shopAdvancements(ServerPlayer player, Ledger.Book book) {
		if (book.shopTakings > 0) TradeAdvancements.event(player, TradeAdvancements.SHOP_TAKINGS, book.shopTakings);
		if (book.shopCustomerItems > 0) TradeAdvancements.event(player, TradeAdvancements.SHOP_CUSTOMER, book.shopCustomerItems);
	}

	/**
	 * Q: the owner's staff made {@code amount}: a sale minus what the sold goods cost (positive), or a wage / commission
	 * paid (negative). Recorded while the owner is offline too.
	 */
	public static void onStaff(MinecraftServer server, UUID owner, long amount) {
		if (amount == 0) return;
		Ledger ledger = Ledger.get(server);
		page(server, ledger.book(owner)).staff(amount);
		ledger.setDirty();
	}

	/** A player opened the trade screen of {@code market}: the prices they see there go into the notebook. */
	public static void notePrices(ServerPlayer player, Market market, long now) {
		int keep = config().priceNotes;
		if (keep <= 0) return;
		UUID uuid = player.getUUID();
		List<Ledger.NotePrice> prices = new ArrayList<>();
		List<Identifier> ids = new ArrayList<>(market.goods().keySet());
		ids.sort(Comparator.comparing(Identifier::toString));
		for (Identifier goodsId : ids) {
			GoodState state = market.good(goodsId);
			GoodsDefinition def = GoodsCatalog.get(goodsId);
			if (state == null || def == null || (!def.buy() && !def.sell()) || !Reputation.canSee(market, uuid, goodsId, now)) continue;
			GoodParams p = Reputation.params(market, uuid, goodsId, now);
			if (p == null) continue;
			long buy = market.sells(goodsId, def) && PriceModel.canBuy(state) ? PriceModel.buyPrice(p, state.pressure()) : -1;
			long sell = def.sell() && PriceModel.canSell(p, state) ? PriceModel.sellPrice(p, state.pressure()) : -1;
			prices.add(new Ledger.NotePrice(goodsId, buy, sell));
		}
		Ledger ledger = Ledger.get(player.level().getServer());
		Ledger.Book book = ledger.book(uuid);
		book.notes.removeIf(n -> n.market() == market.id());
		book.notes.addFirst(new Ledger.PriceNote(market.id(), today(player.level().getServer()), prices));
		while (book.notes.size() > keep) book.notes.removeLast();
		ledger.setDirty();
	}

	// ---- the morning report ----

	private static void reportMornings(MinecraftServer server) {
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		if (players.isEmpty()) return;
		long today = today(server);
		Ledger ledger = Ledger.get(server);
		long stockMoves = com.akf.tradeexpansion.stocks.StockData.get(server).moves();
		for (ServerPlayer player : players) {
			Ledger.Book book = ledger.book(player.getUUID());
			if (book.reportedDay == today) continue;
			long last = book.reportedDay;
			long seenStockMoves = book.reportedStockMoves;
			book.reportedDay = today;
			book.reportedStockMoves = stockMoves;
			ledger.setDirty();
			// First time seen, or the clock was set back: nothing to report.
			if (last == Long.MIN_VALUE || last > today) continue;
			if (!config().dailyReport || book.reportOff) continue;
			long[] range = LedgerMath.reportRange(last, today, config().keepDays);
			LedgerMath.Day sum = new LedgerMath.Day(range[0]);
			for (LedgerMath.Day d : book.days.subMap(range[0], true, range[1], true).values()) sum.add(d);
			// v1.32 (Y) / v1.33 (X): the shares held and the draws of the tickets carried get lines too, and are worth a
			// report on a day without trading
			List<Component> notes = new ArrayList<>();
			Component stocks = StockService.reportLine(player, (int) (range[1] - range[0] + 1), seenStockMoves);
			if (stocks != null) notes.add(stocks);
			notes.addAll(LotteryService.reportLines(player, last, today));
			notes.addAll(com.akf.tradeexpansion.board.AuctionService.reportLines(player, last, today)); // AE (v1.59)
			notes.addAll(com.akf.tradeexpansion.company.CompanyService.reportLines(player)); // AF (v1.99)
			if (!sum.active() && notes.isEmpty()) continue;
			report(player, sum, range[0], range[1], notes).forEach(player::sendSystemMessage);
		}
	}

	/**
	 * The lines of a morning report covering the days {@code from}..{@code to} (0-based, shown from 1). The profit comes
	 * first on its own line; the other figures follow with grey labels and white values, one short line each so that
	 * they do not wrap in a default-width chat. {@code notes}: the lines on the shares held (v1.32) and on the draws of the
	 * lottery tickets carried (v1.33), shown after the trading (alone on a day without trading).
	 */
	public static List<Component> report(ServerPlayer player, LedgerMath.Day sum, long from, long to, List<Component> notes) {
		List<Component> lines = new ArrayList<>();
		lines.add((from >= to
				? Component.translatable("notebook.ak_trade_expansion.report.header", to + 1)
				: Component.translatable("notebook.ak_trade_expansion.report.header_days", from + 1, to + 1, to - from + 1))
				.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		if (!sum.active()) { // v1.32: only the shares moved, or a lottery was drawn
			lines.addAll(notes);
			return lines;
		}
		// Profit is not sales minus purchases (the cost of the goods sold is taken, plus requests and staff): say so on hover.
		lines.add(Component.translatable("notebook.ak_trade_expansion.report.profit", signed(sum.totalProfit()).withStyle(ChatFormatting.BOLD))
				.withStyle(style -> style.withColor(ChatFormatting.WHITE)
						.withHoverEvent(new HoverEvent.ShowText(Component.translatable("screen.ak_trade_expansion.notebook.profit.tooltip")))));
		lines.add(Component.translatable("notebook.ak_trade_expansion.report.totals", value(sum.sales()), value(sum.purchases()))
				.withStyle(ChatFormatting.GRAY));
		List<Component> extras = new ArrayList<>();
		if (sum.quests() != 0) extras.add(Component.translatable("notebook.ak_trade_expansion.report.quests", value(sum.quests())));
		if (sum.staff() != 0) extras.add(Component.translatable("notebook.ak_trade_expansion.report.staff", signed(sum.staff())));
		if (extras.size() == 2) {
			lines.add(Component.translatable("notebook.ak_trade_expansion.report.extras", extras.get(0), extras.get(1)).withStyle(ChatFormatting.GRAY));
		} else if (extras.size() == 1) {
			lines.add(Component.translatable("notebook.ak_trade_expansion.report.extras_one", extras.getFirst()).withStyle(ChatFormatting.GRAY));
		}
		List<LedgerMath.GoodsLine> top = LedgerMath.top(sum.goods(), 1);
		if (!top.isEmpty()) {
			LedgerMath.GoodsLine best = top.getFirst();
			MutableComponent name = goodsName(Identifier.parse(best.goods())).copy().withStyle(ChatFormatting.WHITE);
			lines.add(Component.translatable("notebook.ak_trade_expansion.report.best", name,
					Component.literal(String.valueOf(best.items())).withStyle(ChatFormatting.WHITE), signed(best.profit()))
					.withStyle(ChatFormatting.GRAY));
		}
		lines.addAll(notes);
		if (!player.getInventory().contains(new ItemStack(ModItems.MERCHANT_NOTEBOOK))) {
			lines.add(Component.translatable("notebook.ak_trade_expansion.report.hint").withStyle(ChatFormatting.DARK_GRAY));
		}
		return lines;
	}

	/** An amount in white, "1,234c". */
	private static MutableComponent value(long amount) {
		return Component.literal(CoinItem.formatCopper(amount)).withStyle(ChatFormatting.WHITE);
	}

	/** "+1,234c" / "-56c", green or red. */
	public static MutableComponent signed(long amount) {
		return Component.literal((amount >= 0 ? "+" : "-") + CoinItem.formatCopper(Math.abs(amount)))
				.withStyle(amount >= 0 ? ChatFormatting.GREEN : ChatFormatting.RED);
	}

	static Component goodsName(Identifier goodsId) {
		return item(goodsId).stack().getHoverName();
	}

	private static NotebookS2C.GoodsItem item(Identifier goodsId) {
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (def == null && BuiltInRegistries.ITEM.containsKey(goodsId)) {
			return new NotebookS2C.GoodsItem(goodsId, net.minecraft.core.component.DataComponentPatch.EMPTY); // AA: sold from a shop shelf
		}
		if (def == null) return new NotebookS2C.GoodsItem(BuiltInRegistries.ITEM.getKey(net.minecraft.world.item.Items.BARRIER), net.minecraft.core.component.DataComponentPatch.EMPTY);
		return new NotebookS2C.GoodsItem(def.item(), GoodsCatalog.patch(goodsId));
	}

	// ---- the notebook ----

	// ---- the notebook on a lectern (v0.85) ----

	/**
	 * Using a lectern with a notebook on it opens the user's own notebook (the ledger is the player's, not the item's)
	 * instead of the book screen. Runs before the lectern's own use; on the client the lectern's book is unknown, so the
	 * client passes and the server decides. As the lectern, not when sneaking with something in the hands.
	 */
	private static InteractionResult useLectern(Player player, Level level, BlockPos pos) {
		if (!(player instanceof ServerPlayer serverPlayer) || player.isSpectator()) return InteractionResult.PASS;
		if (player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) {
			return InteractionResult.PASS;
		}
		if (!notebookOnLectern(level, pos)) return InteractionResult.PASS;
		player.awardStat(Stats.INTERACT_WITH_LECTERN);
		send(serverPlayer, true, GlobalPos.of(level.dimension(), pos.immutable()));
		return InteractionResult.SUCCESS;
	}

	private static boolean notebookOnLectern(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof LecternBlock && state.getValue(LecternBlock.HAS_BOOK)
				&& level.getBlockEntity(pos) instanceof LecternBlockEntity lectern && lectern.getBook().is(ModItems.MERCHANT_NOTEBOOK);
	}

	/** The lectern the player's notebook screen was opened from, while the notebook is still on it and they are near it. */
	private static GlobalPos lecternInReach(ServerPlayer player) {
		GlobalPos at = LECTERNS.get(player.getUUID());
		if (at == null || !at.dimension().equals(player.level().dimension())) return null;
		if (!notebookOnLectern(player.level(), at.pos())) return null;
		if (player.distanceToSqr(Vec3.atCenterOf(at.pos())) > LECTERN_REACH * LECTERN_REACH) return null;
		return at;
	}

	/** The notebook screen's "Take from lectern" (as the lectern's "Take Book": only for players who may build). */
	private static void takeFromLectern(ServerPlayer player) {
		GlobalPos at = lecternInReach(player);
		if (at == null || !player.mayBuild()) return;
		Level level = player.level();
		BlockPos pos = at.pos();
		if (!(level.getBlockEntity(pos) instanceof LecternBlockEntity lectern)) return;
		ItemStack book = lectern.getBook().copy();
		lectern.setBook(ItemStack.EMPTY);
		LecternBlock.resetBookState(player, level, pos, level.getBlockState(pos), false);
		lectern.setChanged();
		LECTERNS.remove(player.getUUID());
		player.getInventory().placeItemBackInInventory(book, net.minecraft.util.Prediction.SERVER_ONLY);
	}

	/** Sends the player's notebook ({@code open}: and opens its screen, as from the notebook in their hand). */
	public static void send(ServerPlayer player, boolean open) {
		send(player, open, null);
	}

	/**
	 * Sends the player's notebook. {@code open}: and opens its screen, from {@code lectern} (null: the notebook in their
	 * hand). A refresh ({@code open} false) keeps where the screen was opened from.
	 */
	private static void send(ServerPlayer player, boolean open, GlobalPos lectern) {
		if (open) {
			if (lectern == null) LECTERNS.remove(player.getUUID());
			else LECTERNS.put(player.getUUID(), lectern);
		}
		boolean fromLectern = lecternInReach(player) != null;
		MinecraftServer server = player.level().getServer();
		Ledger ledger = Ledger.get(server);
		Ledger.Book book = ledger.find(player.getUUID());
		long today = today(server);
		List<NotebookS2C.DayView> days = new ArrayList<>();
		List<NotebookS2C.NoteView> notes = new ArrayList<>();
		if (book != null) {
			for (LedgerMath.Day d : book.days.values()) {
				if (d.day() > today || d.day() < today - config().keepDays || !d.active()) continue;
				List<NotebookS2C.GoodsView> top = new ArrayList<>();
				for (LedgerMath.GoodsLine g : LedgerMath.top(d.goods(), TOP_GOODS)) {
					top.add(new NotebookS2C.GoodsView(item(Identifier.parse(g.goods())), g.items(), g.sales(), g.profit()));
				}
				days.add(new NotebookS2C.DayView(d.day(), d.sales(), d.purchases(), d.profit(), d.quests(), d.staff(), d.trades(), top));
			}
			MarketRegistry registry = MarketRegistry.get(server);
			for (Ledger.PriceNote note : book.notes) {
				Market m = registry.get(note.market());
				if (m == null) continue; // the market is gone
				List<NotebookS2C.PriceView> prices = new ArrayList<>();
				for (Ledger.NotePrice p : note.prices()) {
					GoodsDefinition def = GoodsCatalog.get(p.goods());
					if (def == null) continue;
					prices.add(new NotebookS2C.PriceView(p.goods(), item(p.goods()), def.unit(), p.buy(), p.sell()));
				}
				BlockPos c = m.center();
				notes.add(new NotebookS2C.NoteView(m.id(), MarketNames.title(m), m.dimension().identifier(), c.getX(), c.getZ(), note.day(), prices));
			}
		}
		boolean reportOn = book == null || !book.reportOff;
		List<StaffS2C.View> staff = StaffService.views(server, MarketRegistry.get(server), null,
				player.getUUID()); // v0.83: the staff page
		if (book != null && mergeMarkets(player, book)) ledger.setDirty(); // W-1
		ServerPlayNetworking.send(player, new NotebookS2C(open, reportOn, config().dailyReport, today, days, notes, staff, fromLectern,
				rankView(book), encyclopedia(book), surveyView(player),
				com.akf.tradeexpansion.company.CompanyService.view(server, player.getUUID())));
	}

	/** AB-20 (v1.69): the map page: the land sold maps showed around the player. */
	private static NotebookS2C.SurveyView surveyView(ServerPlayer player) {
		boolean enabled = TradeExpansionConfig.get().adventure.surveyMaps;
		Identifier dimension = player.level().dimension().identifier();
		SurveyMath.ChunkSet sold = SurveyData.get(player.level().getServer()).sold(dimension.toString());
		int regionX = player.getBlockX() >> 4 >> SurveyMath.ChunkSet.REGION_BITS, regionZ = player.getBlockZ() >> 4 >> SurveyMath.ChunkSet.REGION_BITS;
		List<NotebookS2C.RegionView> regions = new ArrayList<>();
		if (enabled) {
			for (int z = regionZ - NotebookS2C.SurveyView.REACH_Z; z <= regionZ + NotebookS2C.SurveyView.REACH_Z; z++) {
				for (int x = regionX - NotebookS2C.SurveyView.REACH_X; x <= regionX + NotebookS2C.SurveyView.REACH_X; x++) {
					long[] bits = sold.regions().get(SurveyMath.key(x, z));
					if (bits != null) regions.add(new NotebookS2C.RegionView(x, z, bits.clone())); // the local player gets the packet itself
				}
			}
		}
		// AD-4: with a settlement permit, where to found a settlement
		List<NotebookS2C.SpotView> spots = !SettlementService.hasPermit(player) ? List.of()
				: SettlementSpots.suggest(player).stream().map(s -> new NotebookS2C.SpotView(s.x(), s.z(), s.reason())).toList();
		return new NotebookS2C.SurveyView(enabled, dimension, player.getBlockX(), player.getBlockZ(), enabled ? sold.size() : 0, regions, spots);
	}

	/** W-1: the rank page. */
	private static NotebookS2C.RankView rankView(Ledger.Book book) {
		MerchantMath.Progress done = MerchantRanks.progress(book);
		List<NotebookS2C.Figures> requirements = new ArrayList<>();
		List<Component> perks = new ArrayList<>();
		for (int r = 0; r < MerchantMath.RANKS; r++) {
			MerchantMath.Progress need = MerchantRanks.requirement(r);
			requirements.add(new NotebookS2C.Figures(need.volume(), need.requests(), need.markets(), need.goods()));
			perks.add(MerchantRanks.perk(r));
		}
		return new NotebookS2C.RankView(MerchantRanks.enabled(), book == null || !MerchantRanks.enabled() ? 0 : book.rank,
				new NotebookS2C.Figures(done.volume(), done.requests(), done.markets(), done.goods()), requirements, perks);
	}

	/** W-2: the encyclopedia page. */
	private static List<NotebookS2C.CategoryView> encyclopedia(Ledger.Book book) {
		Map<Identifier, List<Component>> hints = Encyclopedia.hints();
		List<NotebookS2C.CategoryView> list = new ArrayList<>();
		Encyclopedia.categories().forEach((category, members) -> {
			List<NotebookS2C.EntryView> entries = new ArrayList<>();
			for (Identifier goodsId : members) {
				entries.add(new NotebookS2C.EntryView(goodsId, item(goodsId), book != null && book.seen.contains(goodsId), hints.getOrDefault(goodsId, List.of())));
			}
			list.add(new NotebookS2C.CategoryView(category, Encyclopedia.categoryName(category), entries));
		});
		return list;
	}

	/** The notebook screen's switch for the morning report, and (v0.85) taking it from the lectern. */
	public static void handle(ServerPlayer player, NotebookRequestC2S request) {
		if (request.action() == NotebookRequestC2S.TAKE) {
			takeFromLectern(player);
			return;
		}
		if (!player.getInventory().contains(new ItemStack(ModItems.MERCHANT_NOTEBOOK)) && lecternInReach(player) == null) return;
		if (request.action() != NotebookRequestC2S.REPORT_ON && request.action() != NotebookRequestC2S.REPORT_OFF) return;
		Ledger ledger = Ledger.get(player.level().getServer());
		ledger.book(player.getUUID()).reportOff = request.action() == NotebookRequestC2S.REPORT_OFF;
		ledger.setDirty();
		send(player, false);
	}
}
