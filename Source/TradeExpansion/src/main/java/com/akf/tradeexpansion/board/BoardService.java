package com.akf.tradeexpansion.board;

import com.akf.tradeexpansion.adventure.AdventureNames;
import com.akf.tradeexpansion.adventure.AdventureService;
import com.akf.tradeexpansion.adventure.Feat;
import com.akf.tradeexpansion.adventure.ReliefService;
import com.akf.tradeexpansion.adventure.RumorService;
import com.akf.tradeexpansion.quest.Request;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ReputationMath;
import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.event.EventService;
import com.akf.tradeexpansion.event.MarketEvent;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.market.Resident;
import com.akf.tradeexpansion.market.ResidentService;
import com.akf.tradeexpansion.market.TradeRoutes;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.BoardRequestC2S;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.rival.Campaign;
import com.akf.tradeexpansion.rival.RivalService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Bulletin board (design I): latest prices of the other markets within {@code board.radius}, with deals (v0.24): goods at
 * least {@code board.dealThreshold} cheaper to buy, or paid that much more, than at the current market. Markets on a
 * trade route with the current one (C-5 / C-6) are listed too, however far, with the route (v1.06).
 */
public final class BoardService {
	private BoardService() {
	}

	public static void handle(ServerPlayer player, BoardRequestC2S request) {
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Market here = registry.get(request.marketId());
		MarketMenu menu = MarketMenu.open(player, here);
		if (menu == null || !menu.stillValid(player)) {
			return;
		}
		TradeExpansionConfig.Board config = TradeExpansionConfig.get().board;
		double reach = reach(here);
		double radius = config.radius * reach;
		List<Market> nearby = new ArrayList<>(registry.within(here.dimension(), here.center(), radius).stream()
				.filter(m -> m != here && m.horizontalDistanceTo(here.center()) <= radius)
				.sorted(Comparator.comparingDouble(m -> m.horizontalDistanceTo(here.center())))
				.limit((long) Math.ceil(config.maxMarkets * reach))
				.toList());
		// C-5 / C-6 (v1.06): markets on a trade route with this one are always listed, however far
		for (Market partner : TradeRoutes.partners(registry, here)) {
			if (!nearby.contains(partner)) nearby.add(partner);
		}
		nearby.sort(Comparator.comparingDouble(m -> m.horizontalDistanceTo(here.center())));
		long now = MarketUpkeep.visit(player.level(), here); // O-3: a player looks at the board here
		java.util.UUID uuid = player.getUUID();
		double threshold = config.dealThreshold;
		List<BoardS2C.Entry> entries = new ArrayList<>();
		for (Market m : nearby) {
			MarketUpkeep.touch(player.level(), m); // latest prices (I)
			List<BoardS2C.Good> goods = new ArrayList<>();
			m.goods().forEach((goodsId, state) -> {
				if (!Reputation.canSee(m, uuid, goodsId, now)) return; // M: bonus specials
				GoodParams p = Reputation.params(m, uuid, goodsId, now); // M: prices as this player would get them
				GoodsDefinition def = GoodsCatalog.get(goodsId);
				if (p == null || def == null) return;
				// AB-13 (v1.41): as on the sell tab, a relic is listed only while the player carries one
				if (com.akf.tradeexpansion.data.GoodsGroups.contains(com.akf.tradeexpansion.data.GoodsGroups.RELICS, goodsId)
						&& com.akf.tradeexpansion.trade.InventoryUtil.count(player, com.akf.tradeexpansion.data.GoodsCatalog.match(goodsId), null) <= 0) return;
				goods.add(good(here, uuid, now, goodsId, def, p, state, m.shortages().containsKey(goodsId), threshold));
			});
			entries.add(new BoardS2C.Entry(m.id(), MarketNames.title(m), m.center().getX() - here.center().getX(),
					m.center().getZ() - here.center().getZ(), m.center(), goods, MarketSnapshotS2C.TrendView.of(m),
					TradeRoutes.view(registry, here, m, now)));
		}
		// O-5: rival guild news
		List<BoardS2C.News> news = new ArrayList<>();
		long today = RivalService.day(now);
		for (Campaign c : RivalService.news(registry, here, radius, now)) {
			Market center = registry.get(c.market());
			GoodsDefinition def = GoodsCatalog.get(c.goods());
			if (center == null || def == null) continue;
			boolean sameDimension = center.dimension().equals(here.dimension());
			news.add(new BoardS2C.News(c.guild(), c.buying(), def.item(), MarketNames.name(center), center.id(),
					sameDimension ? center.center().getX() - here.center().getX() : 0, sameDimension ? center.center().getZ() - here.center().getZ() : 0,
					c.daysLeft(today), here.good(c.goods()) != null && RivalService.weight(registry, here, c) > 0));
		}
		// V-5: market events (running and forecast)
		List<BoardS2C.EventNews> events = new ArrayList<>();
		long eventToday = EventService.day(now);
		for (MarketEvent e : EventService.news(registry, here, radius, now)) {
			Market center = registry.get(e.market());
			if (center == null) continue;
			boolean sameDimension = center.dimension().equals(here.dimension());
			boolean forecast = e.startDay() > eventToday;
			List<net.minecraft.resources.Identifier> items = new ArrayList<>();
			for (net.minecraft.resources.Identifier g : e.goods()) {
				GoodsDefinition def = GoodsCatalog.get(g);
				if (def != null && items.size() < 3) items.add(def.item());
			}
			events.add(new BoardS2C.EventNews(e.event(), e.raises(), forecast, items, EventService.goodsNames(e),
					e.multiplier(), MarketNames.name(center), center.id(),
					sameDimension ? center.center().getX() - here.center().getX() : 0, sameDimension ? center.center().getZ() - here.center().getZ() : 0,
					forecast ? e.days() : e.daysLeft(eventToday), EventService.felt(registry, here, e)));
		}
		// Z-2 (v1.25): residents who moved to or from a market within the radius lately, newest first
		List<BoardS2C.MoveNews> moves = new ArrayList<>();
		long residentDay = ResidentService.day(now);
		for (Market to : registry.all()) {
			if (!to.dimension().equals(here.dimension())) continue;
			for (Resident.Move move : to.moves()) {
				int daysAgo = (int) (residentDay - move.day());
				if (daysAgo < 0 || daysAgo >= ResidentMath.NEWS_DAYS) continue;
				Market from = registry.get(move.from());
				boolean near = to.horizontalDistanceTo(here.center()) <= radius || from != null && from.horizontalDistanceTo(here.center()) <= radius;
				if (!near) continue;
				moves.add(new BoardS2C.MoveNews(ResidentService.name(move.name()),
						from == null ? Component.translatable("message.ak_trade_expansion.resident.far_away") : MarketNames.name(from),
						MarketNames.name(to), to.id(), to.center().getX() - here.center().getX(), to.center().getZ() - here.center().getZ(), daysAgo));
			}
		}
		moves.sort(Comparator.comparingInt(BoardS2C.MoveNews::daysAgo));
		// AB-5 (v1.35): what players did for the markets within the radius lately, newest first
		List<BoardS2C.FeatNews> feats = new ArrayList<>();
		long featDay = AdventureService.day(now);
		for (Market m : registry.all()) {
			if (!m.dimension().equals(here.dimension()) || m.horizontalDistanceTo(here.center()) > radius) continue;
			for (Feat f : m.feats()) {
				int daysAgo = (int) (featDay - f.day());
				if (daysAgo < 0 || daysAgo >= AdventureService.NEWS_DAYS) continue;
				Component what = f.structure().map(id -> f.kind() == Feat.Kind.RELIEF ? ReliefService.goodsName(id)
						: f.kind() == Feat.Kind.WORK_GOAL ? com.akf.tradeexpansion.development.WorkGoalService.name(id)
						: f.kind() == Feat.Kind.SURVEY ? AdventureNames.land(f.amount(), id, m.dimension().identifier()) 
						: f.kind() == Feat.Kind.EXPEDITION ? Component.translatable("screen.ak_trade_expansion.board.feat.expedition.where", f.amount(), AdventureNames.structure(id))
						: AdventureNames.structure(id))
						.orElse(Component.empty());
				feats.add(new BoardS2C.FeatNews(f.kind().ordinal(), f.player(), what,
						MarketNames.name(m), m.id(), m.center().getX() - here.center().getX(), m.center().getZ() - here.center().getZ(), daysAgo));
			}
		}
		feats.sort(Comparator.comparingInt(BoardS2C.FeatNews::daysAgo));
		// AB-7 (v1.36): markets within the radius calling for relief come first
		List<BoardS2C.FeatNews> appeals = new ArrayList<>();
		for (Market m : registry.all()) {
			if (!m.dimension().equals(here.dimension()) || m.horizontalDistanceTo(here.center()) > radius) continue;
			List<Request> relief = ReliefService.requests(m).stream().filter(r -> r.deadline() >= now && r.left() > 0).toList();
			if (relief.isEmpty()) continue;
			long left = relief.stream().mapToLong(Request::deadline).max().orElse(now) - now;
			appeals.add(new BoardS2C.FeatNews(BoardS2C.FeatNews.APPEAL, "", ReliefService.join(relief.stream().map(r -> ReliefService.goodsName(r.goods())).toList()),
					MarketNames.name(m), m.id(), m.center().getX() - here.center().getX(), m.center().getZ() - here.center().getZ(),
					(int) Math.max(1, Math.ceil(left / (double) PriceModel.TICKS_PER_DAY))));
		}
		feats.addAll(0, appeals);
		// AB-9 (v1.42): the week's items of the collectors, after the calls for relief
		List<net.minecraft.world.item.Item> weekly = com.akf.tradeexpansion.adventure.CollectorRequests.weekly(player.level().getServer(), now);
		if (!weekly.isEmpty()) {
			feats.add(appeals.size(), new BoardS2C.FeatNews(BoardS2C.FeatNews.COLLECTOR, "",
					ReliefService.join(weekly.stream().map(com.akf.tradeexpansion.adventure.CollectorRequests::name).toList()),
					Component.empty(), -1, 0, 0, com.akf.tradeexpansion.adventure.CollectorRequests.daysLeft(now)));
		}
		feats.addAll(RumorService.rumors(player, registry, here, radius, now)); // AB-8 (v1.36)
		ServerPlayNetworking.send(player, new BoardS2C(here.id(), (int) Math.round(radius), entries, news, events, moves, feats,
				lots(player, registry, here)));
	}

	/** v0.51: a tavern hears from farther away (radius and number of markets); 1 without one. */
	private static double reach(Market here) {
		return here.hasFacility(FacilityKind.TAVERN)
				? FacilityEffects.raise(here, FacilityKind.TAVERN, 0, TradeExpansionConfig.get().development.tavernBoardMultiplier) : 1.0; // N-11
	}

	/** The radius of the board of {@code here} (blocks). */
	public static double radius(Market here) {
		return TradeExpansionConfig.get().board.radius * reach(here);
	}

	/** AE (v1.59): the board of {@code here} lists the auction of {@code other} (itself, or a market of its dimension within its radius). */
	public static boolean reaches(Market here, Market other) {
		if (here == null || other == null) return false;
		return here == other || other.dimension().equals(here.dimension()) && other.horizontalDistanceTo(here.center()) <= radius(here);
	}

	/** AE (v1.59): the lots up for auction (and the results of the last days) the board of {@code here} lists, nearest first. */
	private static List<BoardS2C.LotView> lots(ServerPlayer player, MarketRegistry registry, Market here) {
		long today = AuctionService.today(player.level().getServer());
		TradeExpansionConfig.Auction config = TradeExpansionConfig.get().auction;
		List<Market> markets = new ArrayList<>(registry.all().stream().filter(m -> m.auction() != null && reaches(here, m)).toList());
		markets.sort(Comparator.comparingDouble(m -> m.horizontalDistanceTo(here.center())));
		List<BoardS2C.LotView> lots = new ArrayList<>();
		for (Market m : markets) {
			com.akf.tradeexpansion.market.AuctionLot lot = m.auction();
			if (lot.ended() && lot.bidder().isEmpty() && today >= lot.endDay() + AuctionService.GUILD_NEWS_DAYS) continue;
			net.minecraft.world.item.ItemStack stack = AuctionService.stack(player.level().registryAccess(), lot.item());
			if (stack.isEmpty()) continue;
			int leader = lot.bidder().isPresent() ? (lot.bidder().get().equals(player.getUUID()) ? BoardS2C.LotView.YOU : BoardS2C.LotView.PLAYER)
					: lot.guildBid() || lot.ended() ? BoardS2C.LotView.GUILD : BoardS2C.LotView.NOBODY;
			int days = lot.ended() ? (int) Math.max(0, today - lot.endDay()) : com.akf.tradeexpansion.core.AuctionMath.daysLeft(lot.endDay(), today);
			lots.add(new BoardS2C.LotView(m.id(), stack, AuctionService.name(player.level().getServer(), lot.item()), MarketNames.name(m),
					m == here ? 0 : m.center().getX() - here.center().getX(), m == here ? 0 : m.center().getZ() - here.center().getZ(),
					lot.bid(), com.akf.tradeexpansion.core.AuctionMath.nextBid(lot.bid(), lot.anyBid(), config.raise), leader,
					lot.bidder().isPresent() ? lot.bidderName() : "", lot.guild(), days, lot.ended(), lot.value(),
					com.akf.tradeexpansion.core.AuctionMath.rivalLimit(lot.value(), config.rivalMin, config.rivalMax, 0),
					com.akf.tradeexpansion.core.AuctionMath.rivalLimit(lot.value(), config.rivalMin, config.rivalMax, 1),
					lot.ended() && !lot.delivered() && leader == BoardS2C.LotView.YOU));
		}
		return lots;
	}

	private static BoardS2C.Good good(Market here, java.util.UUID uuid, long now, net.minecraft.resources.Identifier goodsId, GoodsDefinition def, GoodParams p, GoodState state,
			boolean shortage, double threshold) {
		long buy = here.sells(goodsId, def) && PriceModel.canBuy(state) ? PriceModel.buyPrice(p, state.pressure()) : -1;
		long sell = def.sell() && PriceModel.canSell(p, state) ? PriceModel.sellPrice(p, state.pressure()) : -1;
		// I (v0.24): compared with the current market, or with the standard price when the current market does not deal in it.
		GoodParams refParams = Reputation.params(here, uuid, goodsId, now);
		GoodState refState = here.good(goodsId);
		if (refParams == null || refState == null) {
			// M: the player's reputation with this market applies to the reference price too
			refParams = ReputationMath.withBonus(def.params(1.0, 1.0, TradeExpansionConfig.get()),
					Reputation.priceBonus(Reputation.level(here, uuid, now)));
			refState = null;
		}
		double refX = refState == null ? 0 : refState.pressure();
		long refBuy = PriceModel.buyPrice(refParams, refX);
		long refSell = PriceModel.sellPrice(refParams, refX);
		int buyDeal = buy > 0 && refBuy > 0 && buy <= refBuy * (1 - threshold) ? (int) Math.round((1 - (double) buy / refBuy) * 100) : 0;
		int sellDeal = sell > 0 && refSell > 0 && sell >= refSell * (1 + threshold) ? (int) Math.round(((double) sell / refSell - 1) * 100) : 0;
		return new BoardS2C.Good(def.item(), def.unit(), buy, sell, (int) Math.floor(state.stock()), shortage, buyDeal, sellDeal);
	}
}
