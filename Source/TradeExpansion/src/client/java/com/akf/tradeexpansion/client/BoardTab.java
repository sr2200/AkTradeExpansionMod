package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.client.map.MapWaypoints;
import com.akf.tradeexpansion.data.MarketEvents;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.network.BoardRequestC2S;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.registry.ModBlocks;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static com.akf.tradeexpansion.client.MarketScreen.*;
import static com.akf.tradeexpansion.client.MarketTooltips.*;

/**
 * The bulletin board tab of the trade screen (design I), in three views (v2.31): the nearby markets with their deals (or
 * the goods of a chosen market), the auctions (AE), and the news (rival guilds, market events, the players' feats…). Split out of {@link MarketScreen} (as
 * {@link StaffTab}). The list scrolls with the screen's {@code scroll}.
 */
final class BoardTab {
	/** Height of the header line above a market's goods. */
	private static final int BOARD_HEADER_H = 10;

	private final MarketScreen screen;
	/** I (v2.31): what the list shows; the buttons on its first row switch it. */
	private enum View { MARKETS, AUCTIONS, NEWS }

	private View view = View.MARKETS;
	private final Button[] viewButtons = new Button[View.values().length];
	/** The board from the server ({@code null} until received) and the market whose goods are shown ({@code -1} = market list). */
	private BoardS2C board;
	private long boardMarket = -1;
	/** I (v0.34): adds the market shown on the board to the map (JourneyMap) or writes its coordinates to the chat. */
	private Button mapButton;
	/** I (v0.40): adds the market of this screen itself to the map (the board's market list). */
	private Button mapHereButton;
	private Button boardBackButton;
	/** AE (v1.59): the market of the lot chosen on the list ({@code -1} = none), and its bid buttons. */
	private long selectedLot = -1;
	private Button bidButton;
	private Button bidMoreButton;

	BoardTab(MarketScreen screen) {
		this.screen = screen;
	}

	/** Adds the tab's buttons (the screen's {@code init}). */
	void init(Function<Button, Button> add, int x, int y, int panelX) {
		mapButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.board.map"), b -> addToMap())
				.bounds(x + panelX, y + BOARD_MAP_BUTTON_Y, PANEL_W, 14).build());
		mapHereButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.board.map.here"), b -> addHereToMap())
				.bounds(x + panelX, y + 139, PANEL_W, 14).build());
		int viewW = (screen.listW - SCROLLBAR_W - 2) / viewButtons.length;
		for (View v : View.values()) {
			viewButtons[v.ordinal()] = add.apply(FittedButton.create(Component.empty(), b -> show(v), x + LIST_X + 1 + v.ordinal() * viewW, y + LIST_Y + 1, viewW - 1, 15));
		}
		boardBackButton = add.apply(Button.builder(Component.translatable("screen.ak_trade_expansion.board.back"), b -> {
			boardMarket = -1;
			screen.scroll = 0;
			screen.refreshButtons();
		}).bounds(x + panelX, y + 122, PANEL_W, 16).build());
		bidButton = add.apply(FittedButton.create(Component.empty(), b -> bid(false), x + panelX, y + BID_BUTTON_Y, PANEL_W, 16));
		bidMoreButton = add.apply(FittedButton.create(Component.empty(), b -> bid(true), x + panelX, y + BID_BUTTON_Y + 17, PANEL_W, 16));
	}

	private void show(View newView) {
		view = newView;
		screen.scroll = 0;
		screen.refreshButtons();
	}

	/** Rows at the top of the list taken by the view buttons. */
	int headerRows() {
		return boardMarket < 0 ? 1 : 0;
	}

	/** The label of a view's button: its name, how many rows it has, and gold when something there waits for the player. */
	private Component viewLabel(View v) {
		Component name = Component.translatable("screen.ak_trade_expansion.board.view." + v.name().toLowerCase(java.util.Locale.ROOT));
		if (board == null || v == View.MARKETS) return name;
		int count = v == View.AUCTIONS ? board.lots().size() : matchRows() + newsRows().size();
		if (count == 0) return name;
		Component label = Component.translatable("screen.ak_trade_expansion.board.view.count", name, count);
		boolean waiting = v == View.AUCTIONS ? board.lots().stream().anyMatch(BoardS2C.LotView::waiting)
				: board.feats().stream().anyMatch(f -> f.kind() == BoardS2C.FeatNews.APPEAL);
		return waiting ? label.copy().withColor(COLOR_VIEW_WAITING) : label;
	}

	private static final int COLOR_VIEW_WAITING = 0xFFFFC040;

	/**
	 * The news in the order of the list: what asks for something or moves the prices first (calls for relief, market
	 * events, rival guilds, the collectors' items, rumours), then what happened in the villages (moves, feats).
	 */
	private List<Record> newsRows() {
		List<Record> rows = new ArrayList<>();
		if (board == null) return rows;
		for (int kind : new int[] {BoardS2C.FeatNews.APPEAL, -1, BoardS2C.FeatNews.COLLECTOR, BoardS2C.FeatNews.RUMOR}) {
			if (kind >= 0) {
				board.feats().stream().filter(f -> f.kind() == kind).forEach(rows::add);
			} else {
				rows.addAll(board.events());
				rows.addAll(board.news());
			}
		}
		rows.addAll(board.moves());
		board.feats().stream().filter(f -> f.kind() < BoardS2C.FeatNews.APPEAL).forEach(rows::add);
		return rows;
	}

	/** The market a news row is about, or -1. */
	private static long newsMarket(Record row) {
		return switch (row) {
			case BoardS2C.EventNews n -> n.marketId();
			case BoardS2C.News n -> n.marketId();
			case BoardS2C.MoveNews n -> n.toId();
			case BoardS2C.FeatNews n -> n.marketId();
			default -> -1;
		};
	}

	/** Top of the bid buttons (relative to the panel): under the lot's lines, above the map button of the list. */
	private static final int BID_BUTTON_Y = 104;
	/** A bolder bid: the least next bid times this. */
	private static final double BID_MORE = 1.25;

	/** AE (v1.59): the chosen lot, while the board still lists it. */
	private BoardS2C.LotView selectedLotView() {
		if (board == null || selectedLot < 0 || boardMarket >= 0 || view != View.AUCTIONS) return null;
		return board.lots().stream().filter(l -> l.marketId() == selectedLot).findFirst().orElse(null);
	}

	private static long bolderBid(BoardS2C.LotView lot) {
		return (long) Math.ceil(lot.nextBid() * BID_MORE);
	}

	/** AE (v1.59): bids the least next bid (or a bolder one) on the chosen lot. */
	private void bid(boolean more) {
		BoardS2C.LotView lot = selectedLotView();
		if (lot == null || screen.pending) return;
		screen.pending = true;
		ClientPlayNetworking.send(new com.akf.tradeexpansion.network.AuctionBidC2S(screen.marketId(), lot.marketId(), lot.bid(),
				more ? bolderBid(lot) : lot.nextBid(), screen.payingByCard()));
		screen.refreshButtons();
	}

	/** The tab was chosen: back to the market list, and asks the server for the board. */
	void open() {
		boardMarket = -1;
		view = View.MARKETS;
		selectedLot = -1;
		ClientPlayNetworking.send(new BoardRequestC2S(screen.marketId()));
	}

	void onBoard(BoardS2C newBoard) {
		board = newBoard;
	}

	/** Shows and enables the buttons; {@code visible}: the tab is open. */
	void updateButtons(boolean visible) {
		for (View v : View.values()) {
			Button b = viewButtons[v.ordinal()];
			b.setVisible(visible && board != null && boardMarket < 0);
			b.active = v != view;
			b.setMessage(viewLabel(v));
		}
		boardBackButton.setVisible(visible && boardMarket >= 0);
		boardBackButton.setMessage(Component.translatable(view == View.NEWS ? "screen.ak_trade_expansion.board.back.news" : "screen.ak_trade_expansion.board.back"));
		mapButton.setVisible(visible && boardMarket >= 0);
		mapButton.setMessage(Component.translatable(MapWaypoints.journeyMapReady() ? "screen.ak_trade_expansion.board.map.journeymap" : "screen.ak_trade_expansion.board.map"));
		mapHereButton.setVisible(visible && boardMarket < 0 && view == View.MARKETS && screen.snapshot() != null);
		mapHereButton.setMessage(Component.translatable(MapWaypoints.journeyMapReady() ? "screen.ak_trade_expansion.board.map.here.journeymap" : "screen.ak_trade_expansion.board.map.here"));
		BoardS2C.LotView lot = selectedLotView();
		boolean biddable = visible && lot != null && !lot.ended();
		bidButton.setVisible(biddable);
		bidMoreButton.setVisible(biddable);
		if (lot != null) {
			boolean canBid = !screen.pending && lot.leader() != BoardS2C.LotView.YOU;
			bidButton.active = canBid;
			bidMoreButton.active = canBid;
			bidButton.setMessage(Component.translatable("screen.ak_trade_expansion.board.auction.bid", CoinItem.formatCopper(lot.nextBid())));
			bidMoreButton.setMessage(Component.translatable("screen.ak_trade_expansion.board.auction.bid_more", CoinItem.formatCopper(bolderBid(lot))));
		}
	}

	/** Hides the buttons (the "sell all" box is open). */
	void hide() {
		for (Button b : viewButtons) b.setVisible(false);
		mapHereButton.setVisible(false);
		bidButton.setVisible(false);
		bidMoreButton.setVisible(false);
	}

	/** Number of rows of the list (for scrolling): the view buttons, or the header line of a market's goods, count as one more. */
	int rowCount() {
		if (board == null) return 0;
		if (boardEntry() != null) return boardEntry().goods().size() + 1;
		return 1 + switch (view) {
			case MARKETS -> board.markets().size();
			case AUCTIONS -> board.lots().size();
			case NEWS -> matchRows() + newsRows().size();
		};
	}

	/** AF-5: the player's challenge or match comes first in the news. */
	private int matchRows() {
		return screen.company().matchRows();
	}

	/**
	 * A click on row {@code index} (without the view buttons): a market opens its goods, a lot is chosen, a news row opens
	 * the market it is about when that is listed. Y (v1.32): a shift-click on a guild's news opens the shares of that
	 * guild on the bank tab.
	 */
	void clickRow(int index) {
		if (board == null || boardMarket >= 0 || index < 0) return;
		switch (view) {
			case MARKETS -> {
				if (index < board.markets().size()) openMarket(board.markets().get(index).id());
			}
			case AUCTIONS -> {
				if (index < board.lots().size()) selectedLot = board.lots().get(index).marketId();
			}
			case NEWS -> {
				if (index < matchRows()) {
					screen.openCompany();
					screen.company().showMatch();
					return;
				}
				List<Record> rows = newsRows();
				if (index - matchRows() >= rows.size()) return;
				Record row = rows.get(index - matchRows());
				if (row instanceof BoardS2C.News n && Minecraft.getInstance().hasShiftDown() && screen.openStocks(n.guild())) return;
				openMarket(newsMarket(row));
			}
		}
	}

	/** Shows the goods of a market, when the board lists it. */
	private void openMarket(long id) {
		if (id < 0 || board.markets().stream().noneMatch(e -> e.id() == id)) return;
		boardMarket = id;
		screen.scroll = 0;
	}

	private BoardS2C.Entry boardEntry() {
		if (board == null || boardMarket < 0) return null;
		return board.markets().stream().filter(e -> e.id() == boardMarket).findFirst().orElse(null);
	}

	/** I (v0.34): the selected board market as a JourneyMap waypoint, or its coordinates in the chat. */
	private void addToMap() {
		BoardS2C.Entry entry = boardEntry();
		if (entry == null || Minecraft.getInstance().level == null) return;
		boolean journeyMap = MapWaypoints.register(entry.id(), entry.title(), entry.center(), Minecraft.getInstance().level.dimension());
		screen.status(Component.translatable(journeyMap ? "screen.ak_trade_expansion.board.map.added" : "screen.ak_trade_expansion.board.map.chat",
				entry.title()), true);
	}

	/** I (v0.40): this market as a JourneyMap waypoint, or its coordinates in the chat. */
	private void addHereToMap() {
		if (screen.snapshot() == null || Minecraft.getInstance().level == null) return;
		boolean journeyMap = MapWaypoints.register(screen.marketId(), screen.getTitle(), screen.snapshot().center(), Minecraft.getInstance().level.dimension());
		screen.status(Component.translatable(journeyMap ? "screen.ak_trade_expansion.board.map.added" : "screen.ak_trade_expansion.board.map.chat",
				screen.getTitle()), true);
	}

	private static final int COLOR_DEAL_BUY = 0xFF55FFFF;
	private static final int COLOR_DEAL_SELL = 0xFFFF88FF;

	/** I: nearby markets (with their deals, v0.24), or the goods of the chosen one. */
	void extract(GuiGraphicsExtractor g, int bx, int by, int mouseX, int mouseY) {
		if (board == null) {
			g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.loading"), bx + 4, by + 4, COLOR_WHITE);
			return;
		}
		BoardS2C.Entry entry = boardEntry();
		if (entry == null) {
			extractView(g, bx, by, mouseX, mouseY);
			return;
		}
		// The market's title in at most 2 lines: a third one would run into the legend below (long English titles such as
		// "... Village (Hamlet)"). What does not fit ends with "…".
		List<net.minecraft.util.FormattedCharSequence> titleLines = screen.screenFont().split(entry.title(), PANEL_W);
		for (int i = 0; i < Math.min(2, titleLines.size()); i++) {
			int lineY = screen.top() + 38 + i * screen.screenFont().lineHeight;
			if (i == 1 && titleLines.size() > 2) {
				StringBuilder first = new StringBuilder();
				titleLines.getFirst().accept((index, style, codePoint) -> {
					first.appendCodePoint(codePoint);
					return true;
				});
				String full = entry.title().getString();
				String rest = full.substring(Math.min(full.length(), first.length())).trim();
				g.text(screen.screenFont(), screen.screenFont().plainSubstrByWidth(rest, PANEL_W - screen.screenFont().width("…")) + "…", screen.left() + screen.panelX, lineY, COLOR_TEXT, false);
			} else {
				g.text(screen.screenFont(), titleLines.get(i), screen.left() + screen.panelX, lineY, COLOR_TEXT, false);
			}
		}
		extractBoardLegend(g, mouseX, mouseY);
		// Header line: goods / buy price (the player pays) / sell price (the player gets).
		g.fill(bx, by, bx + screen.listW, by + BOARD_HEADER_H, COLOR_DARK);
		int headerY = by + 1;
		String buyHeader = Component.translatable("screen.ak_trade_expansion.board.header.buy").getString();
		String sellHeader = Component.translatable("screen.ak_trade_expansion.board.header.sell").getString();
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.board.header.goods"), bx + 20, headerY, COLOR_WHITE);
		g.text(screen.screenFont(), buyHeader, bx + 130 + screen.wide - screen.screenFont().width(buyHeader), headerY, COLOR_GOLD);
		g.text(screen.screenFont(), sellHeader, bx + screen.listW - 8 - screen.screenFont().width(sellHeader), headerY, COLOR_GREEN);
		if (mouseX >= bx && mouseX < bx + screen.listW && mouseY >= by && mouseY < by + BOARD_HEADER_H) {
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(Component.translatable("screen.ak_trade_expansion.board.header.buy.tooltip"),
					Component.translatable("screen.ak_trade_expansion.board.header.sell.tooltip"))), Optional.empty(), mouseX, tooltipY(mouseY));
		}
		List<BoardS2C.Good> goods = entry.goods();
		int goodsRows = (screen.rows * ROW_H - BOARD_HEADER_H) / ROW_H;
		for (int row = 0; row < goodsRows && screen.scroll + row < goods.size(); row++) {
			BoardS2C.Good good = goods.get(screen.scroll + row);
			int y = by + BOARD_HEADER_H + row * ROW_H;
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(good.item()));
			g.item(stack, bx + 2, y + 1);
			screen.fit(g, stack.getHoverName().getString(), bx + 20, y + 5, 64 + screen.wide, good.shortage() ? COLOR_ORANGE : COLOR_WHITE, true);
			String buy = good.buy() < 0 ? "-" : (good.buyDeal() > 0 ? "\u2193" : "") + CoinItem.formatCopper(good.buy());
			String sell = good.sell() < 0 ? "-" : (good.sellDeal() > 0 ? "\u2191" : "") + CoinItem.formatCopper(good.sell());
			g.text(screen.screenFont(), buy, bx + 130 + screen.wide - screen.screenFont().width(buy), y + 5, good.buyDeal() > 0 ? COLOR_DEAL_BUY : COLOR_GOLD);
			g.text(screen.screenFont(), sell, bx + screen.listW - 8 - screen.screenFont().width(sell), y + 5, good.sellDeal() > 0 ? COLOR_DEAL_SELL : COLOR_GREEN);
			if (mouseX >= bx && mouseX < bx + screen.listW && mouseY >= y && mouseY < y + ROW_H && (good.buyDeal() > 0 || good.sellDeal() > 0)) {
				List<Component> lines = new ArrayList<>();
				lines.add(stack.getHoverName());
				if (good.buyDeal() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.board.deal_buy", good.buyDeal()));
				if (good.sellDeal() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.board.deal_sell", good.sellDeal()));
				g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
			}
		}
	}

	/** I (v2.31): the rows of the chosen view, under its buttons, and the right panel. */
	private void extractView(GuiGraphicsExtractor g, int bx, int by, int mouseX, int mouseY) {
		int top = by + ROW_H;
		int count = rowCount() - 1;
		if (count == 0) {
			Component none = switch (view) {
				case MARKETS -> Component.translatable("screen.ak_trade_expansion.board.none", board.radius());
				case AUCTIONS -> Component.translatable("screen.ak_trade_expansion.board.none.auctions");
				case NEWS -> Component.translatable("screen.ak_trade_expansion.board.none.news");
			};
			g.textWithWordWrap(screen.screenFont(), none, bx + 4, top + 4, screen.listW - 8 - SCROLLBAR_W, COLOR_WHITE, false);
		}
		List<Record> news = view == View.NEWS ? newsRows() : List.of();
		BoardS2C.Entry hovered = null;
		for (int row = 0; row < screen.rows - 1 && screen.scroll + row < count; row++) {
			int index = screen.scroll + row;
			int rowY = top + row * ROW_H;
			boolean over = mouseX >= bx && mouseX < bx + screen.listW && mouseY >= rowY && mouseY < rowY + ROW_H;
			switch (view) {
				case MARKETS -> {
					if (over) hovered = board.markets().get(index);
					extractMarket(g, board.markets().get(index), bx, rowY, over, mouseX, mouseY);
				}
				case AUCTIONS -> extractLot(g, board.lots().get(index), bx, rowY, over, mouseX, mouseY);
				case NEWS -> {
					if (index < matchRows()) {
						screen.company().extractBoardRow(g, bx, rowY, screen.listW, over);
						if (over && mouseX < bx + screen.listW - SCROLLBAR_W) {
							g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(screen.company().matchTooltip()), Optional.empty(), mouseX, tooltipY(mouseY));
						}
						continue;
					}
					switch (news.get(index - matchRows())) {
						case BoardS2C.EventNews n -> extractEventNews(g, n, bx, rowY, over, mouseX, mouseY);
						case BoardS2C.News n -> extractNews(g, n, bx, rowY, over, mouseX, mouseY);
						case BoardS2C.MoveNews n -> extractMoveNews(g, n, bx, rowY, over, mouseX, mouseY);
						case BoardS2C.FeatNews n -> extractFeatNews(g, n, bx, rowY, over, mouseX, mouseY);
						default -> {
						}
					}
				}
			}
		}
		switch (view) {
			case MARKETS -> extractDeals(g, hovered);
			case AUCTIONS -> {
				if (selectedLotView() != null) extractLotPanel(g, selectedLotView());
				else if (count > 0) extractHint(g, "screen.ak_trade_expansion.board.auction.hint");
			}
			case NEWS -> {
				if (count > 0) extractHint(g, "screen.ak_trade_expansion.board.news.hint");
			}
		}
	}

	private void extractHint(GuiGraphicsExtractor g, String key) {
		g.textWithWordWrap(screen.screenFont(), Component.translatable(key), screen.left() + screen.panelX, screen.top() + 38, PANEL_W, COLOR_DARK, false);
	}

	/** One market of the list: its name, its deals, where it is; its trends and trade route in the tooltip. */
	private void extractMarket(GuiGraphicsExtractor g, BoardS2C.Entry e, int bx, int rowY, boolean over, int mouseX, int mouseY) {
		if (over) {
			g.fill(bx, rowY, bx + screen.listW, rowY + ROW_H, 0xFF9B9B9B);
			if ((!e.trends().isEmpty() || e.route().isPresent()) && mouseX < bx + screen.listW - SCROLLBAR_W) {
				List<Component> lines = new ArrayList<>();
				lines.add(e.title());
				e.route().ifPresent(r -> lines.add(routeLine(r)));
				for (MarketSnapshotS2C.TrendView t : e.trends()) lines.add(trendLine(t, false));
				g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
			}
		}
		// C-5 / C-6 (v1.06): a market on a trade route with this one: a signpost (road) or a rail (railway)
		int titleX = bx + 4;
		if (e.route().isPresent()) {
			g.item(new ItemStack(e.route().get().rail() ? net.minecraft.world.item.Items.RAIL
					: ModBlocks.SIGNPOST.asItem()), bx + 2, rowY + 1);
			titleX = bx + 20;
		}
		int y = rowY + 5;
		String where = Component.translatable("screen.ak_trade_expansion.board.where", direction(e.dx(), e.dz()),
				(int) Math.round(Math.sqrt((double) e.dx() * e.dx() + (double) e.dz() * e.dz()))).getString();
		int right = bx + screen.listW - 8 - screen.screenFont().width(where);
		g.text(screen.screenFont(), where, right, y, COLOR_GOLD);
		// Deal counts: cheaper to buy than here (cyan) / pays more than here (pink).
		long buyDeals = e.goods().stream().filter(gd -> gd.buyDeal() > 0).count();
		long sellDeals = e.goods().stream().filter(gd -> gd.sellDeal() > 0).count();
		int x = right - 4;
		if (sellDeals > 0) {
			String text = Component.translatable("screen.ak_trade_expansion.board.deal_sell_count", sellDeals).getString();
			x -= screen.screenFont().width(text);
			g.text(screen.screenFont(), text, x, y, COLOR_DEAL_SELL);
			x -= 3;
		}
		if (buyDeals > 0) {
			String text = Component.translatable("screen.ak_trade_expansion.board.deal_buy_count", buyDeals).getString();
			x -= screen.screenFont().width(text);
			g.text(screen.screenFont(), text, x, y, COLOR_DEAL_BUY);
			x -= 3;
		}
		screen.fit(g, e.title().getString(), titleX, y, x - titleX, COLOR_WHITE, true);
	}

	/** C-5 / C-6 (v1.06): the tooltip line of a market on a trade route with this one. */
	private static Component routeLine(BoardS2C.RouteView r) {
		if (!r.rail()) return Component.translatable("screen.ak_trade_expansion.board.route.road", r.percent()).withColor(COLOR_GREEN);
		return Component.translatable(r.fading() ? "screen.ak_trade_expansion.board.route.rail_fading" : "screen.ak_trade_expansion.board.route.rail",
				r.percent(), r.daysLeft()).withColor(r.fading() ? 0xFFFFFF55 : COLOR_GREEN);
	}

	/** Top of the board's legend and of the map button below it (relative to the panel). */
	private static final int BOARD_LEGEND_Y = 57;
	private static final int BOARD_MAP_BUTTON_Y = 104;

	/**
	 * The legend of the board's colors, in the lines above the map button: what does not fit (a narrow font, a long
	 * translation) ends with "…" and shows whole under the mouse.
	 */
	private void extractBoardLegend(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Component legend = Component.translatable("screen.ak_trade_expansion.board.columns");
		List<net.minecraft.util.FormattedCharSequence> lines = screen.screenFont().split(legend, PANEL_W);
		int maxLines = Math.max(1, (BOARD_MAP_BUTTON_Y - 2 - BOARD_LEGEND_Y) / screen.screenFont().lineHeight);
		int x = screen.left() + screen.panelX;
		int y = screen.top() + BOARD_LEGEND_Y;
		if (lines.size() <= maxLines) {
			for (int i = 0; i < lines.size(); i++) g.text(screen.screenFont(), lines.get(i), x, y + i * screen.screenFont().lineHeight, COLOR_DARK, false);
			return;
		}
		String rest = legend.getString();
		for (int i = 0; i < maxLines - 1; i++) {
			StringBuilder line = new StringBuilder();
			lines.get(i).accept((index, style, codePoint) -> {
				line.appendCodePoint(codePoint);
				return true;
			});
			g.text(screen.screenFont(), lines.get(i), x, y + i * screen.screenFont().lineHeight, COLOR_DARK, false);
			int at = rest.indexOf(line.toString().strip());
			if (at >= 0) rest = rest.substring(at + line.toString().strip().length()).strip();
		}
		g.text(screen.screenFont(), screen.screenFont().plainSubstrByWidth(rest, PANEL_W - screen.screenFont().width("…")) + "…", x, y + (maxLines - 1) * screen.screenFont().lineHeight, COLOR_DARK, false);
		if (mouseX >= x && mouseX < x + PANEL_W && mouseY >= y && mouseY < y + maxLines * screen.screenFont().lineHeight) {
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(List.of(legend)), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	private static final int COLOR_NEWS_BG = 0xFF4A4A5A;

	/** V-5: one news row of the board (a market event, running or forecast). */
	private void extractEventNews(GuiGraphicsExtractor g, BoardS2C.EventNews n, int bx, int rowY, boolean over, int mouseX, int mouseY) {
		g.fill(bx, rowY, bx + screen.listW, rowY + ROW_H, over ? 0xFF6A6A7A : COLOR_NEWS_BG);
		if (!n.items().isEmpty()) g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(n.items().getFirst())), bx + 2, rowY + 1);
		int y = rowY + 5;
		String where = n.dx() == 0 && n.dz() == 0 ? Component.translatable("screen.ak_trade_expansion.board.news.here").getString()
				: Component.translatable("screen.ak_trade_expansion.board.where", direction(n.dx(), n.dz()),
						(int) Math.round(Math.sqrt((double) n.dx() * n.dx() + (double) n.dz() * n.dz()))).getString();
		// A forecast says "forecast" in its headline and "from tomorrow" in its tooltip: the right keeps only where, so the
		// headline is not cut short.
		String right = n.forecast() ? where : where + " " + daysLeftText(n.daysLeft()).getString();
		int rx = bx + screen.listW - 8 - screen.screenFont().width(right);
		g.text(screen.screenFont(), right, rx, y, COLOR_GOLD);
		String key = "screen.ak_trade_expansion.board.event." + (n.forecast() ? "forecast." : "") + (n.raises() ? "up" : "down");
		Component text = Component.translatable(key, MarketEvents.name(n.event()), n.goods());
		screen.fit(g, text.getString(), bx + 20, y, rx - bx - 24, n.raises() ? 0xFFFF8080 : 0xFF80FF80, true);
		if (over && mouseX < bx + screen.listW - SCROLLBAR_W) {
			String eventKey = MarketEvents.key(n.event());
			List<Component> lines = new ArrayList<>();
			lines.add(MarketEvents.name(n.event()).copy().withColor(n.raises() ? COLOR_RED : COLOR_GREEN));
			lines.add(Component.translatable(eventKey + (n.forecast() ? ".forecast" : ".desc"), n.market()));
			lines.add(n.forecast() ? Component.translatable("screen.ak_trade_expansion.board.event.tooltip.forecast", n.daysLeft(), multiplier(n.multiplier()))
					: Component.translatable("screen.ak_trade_expansion.board.event.tooltip.multiplier", multiplier(n.multiplier()), daysLeftText(n.daysLeft())));
			lines.add(Component.translatable("screen.ak_trade_expansion.board.event.tooltip.ramp").withColor(COLOR_GRAY));
			if (n.felt()) lines.add(Component.translatable(n.forecast() ? "screen.ak_trade_expansion.board.event.felt_forecast"
					: "screen.ak_trade_expansion.board.event.felt").withColor(COLOR_GOLD));
			if (board.markets().stream().anyMatch(e -> e.id() == n.marketId())) {
				lines.add(Component.translatable("screen.ak_trade_expansion.board.news.open").withColor(COLOR_GRAY));
			}
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** Z-2 (v1.25): one news row of the board (a named resident moved between two markets). */
	private void extractMoveNews(GuiGraphicsExtractor g, BoardS2C.MoveNews n, int bx, int rowY, boolean over, int mouseX, int mouseY) {
		g.fill(bx, rowY, bx + screen.listW, rowY + ROW_H, over ? 0xFF6A6A7A : COLOR_NEWS_BG);
		g.item(new ItemStack(net.minecraft.world.item.Items.BED.white()), bx + 2, rowY + 1);
		int y = rowY + 5;
		String where = n.dx() == 0 && n.dz() == 0 ? Component.translatable("screen.ak_trade_expansion.board.news.here").getString()
				: Component.translatable("screen.ak_trade_expansion.board.where", direction(n.dx(), n.dz()),
						(int) Math.round(Math.sqrt((double) n.dx() * n.dx() + (double) n.dz() * n.dz()))).getString();
		Component when = n.daysAgo() <= 0 ? Component.translatable("screen.ak_trade_expansion.board.move.today")
				: Component.translatable("screen.ak_trade_expansion.board.move.days_ago", n.daysAgo());
		String right = where + " " + when.getString();
		int rx = bx + screen.listW - 8 - screen.screenFont().width(right);
		g.text(screen.screenFont(), right, rx, y, COLOR_GOLD);
		Component text = Component.translatable("screen.ak_trade_expansion.board.move", n.name(), n.to());
		screen.fit(g, text.getString(), bx + 20, y, rx - bx - 24, 0xFF80C0FF, true);
		if (over && mouseX < bx + screen.listW - SCROLLBAR_W) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.translatable("screen.ak_trade_expansion.board.move.tooltip", n.name(), n.from(), n.to(), when));
			lines.add(Component.translatable("screen.ak_trade_expansion.board.move.reason").withColor(COLOR_GRAY));
			if (board.markets().stream().anyMatch(e -> e.id() == n.toId())) {
				lines.add(Component.translatable("screen.ak_trade_expansion.board.news.open").withColor(COLOR_GRAY));
			}
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/**
	 * AB-5 (v1.35): icons of the feats ({@code Feat.Kind} order: discovery, raid, bounty, explore, v1.36 relief), then
	 * those of a call for relief and a rumour (v1.36).
	 */
	private static final net.minecraft.world.item.Item[] FEAT_ICONS = {net.minecraft.world.item.Items.COMPASS, net.minecraft.world.item.Items.SHIELD,
			net.minecraft.world.item.Items.CROSSBOW, net.minecraft.world.item.Items.FILLED_MAP, net.minecraft.world.item.Items.HAY_BLOCK,
			net.minecraft.world.item.Items.BELL, net.minecraft.world.item.Items.PAPER, com.akf.tradeexpansion.registry.ModItems.ANCIENT_COIN,
			net.minecraft.world.item.Items.IRON_HOE, net.minecraft.world.item.Items.LEAD,
			net.minecraft.world.item.Items.SPYGLASS, com.akf.tradeexpansion.registry.ModItems.EXPEDITION_PERMIT};
	private static final String[] FEAT_KEYS = {"discovery", "raid", "bounty", "explore", "relief", "appeal", "rumor", "collector", "work_goal", "escort", "survey", "expedition"};
	/** Index of FEAT_KEYS of a call for relief and a rumour. */
	private static final int FEAT_APPEAL = 5;
	private static final int FEAT_RUMOR = 6;
	/** AB-9 (v1.42): the collectors' items of the week. */
	private static final int FEAT_COLLECTOR = 7;
	/** AC-5 (v1.56): a work goal was finished ({@code Feat.Kind.WORK_GOAL}, after the kinds above in FEAT_KEYS). */
	private static final int FEAT_WORK_GOAL = 8;
	private static final int KIND_WORK_GOAL = 5;
	/** AB-17 (v1.58): a trader was escorted ({@code Feat.Kind.ESCORT}). */
	private static final int FEAT_ESCORT = 9;
	private static final int KIND_ESCORT = 6;
	/** AB-20 (v1.69): maps of new land were sold ({@code Feat.Kind.SURVEY}). */
	private static final int FEAT_SURVEY = 10;
	private static final int KIND_SURVEY = 7;
	/** AB-22 (v1.71): a find in a resource world of AK Spare Earth ({@code Feat.Kind.EXPEDITION}). */
	private static final int FEAT_EXPEDITION = 11;
	private static final int KIND_EXPEDITION = 8;
	private static final int COLOR_COLLECTOR = 0xFFE8C860;
	private static final int COLOR_APPEAL = 0xFFFFA060;
	private static final int COLOR_RUMOR = 0xFFC0C0C0;

	/** AB-5 (v1.35): one news row of the board (what a player did for a market). */
	private void extractFeatNews(GuiGraphicsExtractor g, BoardS2C.FeatNews n, int bx, int rowY, boolean over, int mouseX, int mouseY) {
		int kind = n.kind() == BoardS2C.FeatNews.APPEAL ? FEAT_APPEAL : n.kind() == BoardS2C.FeatNews.RUMOR ? FEAT_RUMOR
				: n.kind() == BoardS2C.FeatNews.COLLECTOR ? FEAT_COLLECTOR : n.kind() == KIND_WORK_GOAL ? FEAT_WORK_GOAL
				: n.kind() == KIND_ESCORT ? FEAT_ESCORT : n.kind() == KIND_SURVEY ? FEAT_SURVEY
				: n.kind() == KIND_EXPEDITION ? FEAT_EXPEDITION : Math.clamp(n.kind(), 0, FEAT_APPEAL - 1);
		g.fill(bx, rowY, bx + screen.listW, rowY + ROW_H, over ? 0xFF6A6A7A : COLOR_NEWS_BG);
		g.item(new ItemStack(FEAT_ICONS[kind]), bx + 2, rowY + 1);
		int y = rowY + 5;
		String where = n.dx() == 0 && n.dz() == 0 ? Component.translatable("screen.ak_trade_expansion.board.news.here").getString()
				: Component.translatable("screen.ak_trade_expansion.board.where", direction(n.dx(), n.dz()),
						(int) Math.round(Math.sqrt((double) n.dx() * n.dx() + (double) n.dz() * n.dz()))).getString();
		// AB-7 / AB-8 (v1.36): a call for relief tells the days left, a rumour only where
		Component when = kind == FEAT_RUMOR ? Component.empty()
				: kind == FEAT_APPEAL || kind == FEAT_COLLECTOR ? Component.translatable("screen.ak_trade_expansion.board.feat.days_left", n.daysAgo())
				: n.daysAgo() <= 0 ? Component.translatable("screen.ak_trade_expansion.board.move.today")
				: Component.translatable("screen.ak_trade_expansion.board.move.days_ago", n.daysAgo());
		// AB-9 (v1.42): the collectors' items are wanted everywhere: only the days left
		String right = kind == FEAT_RUMOR ? where : kind == FEAT_COLLECTOR ? when.getString() : where + " " + when.getString();
		int rx = bx + screen.listW - 8 - screen.screenFont().width(right);
		g.text(screen.screenFont(), right, rx, y, COLOR_GOLD);
		Component text = Component.translatable("screen.ak_trade_expansion.board.feat." + FEAT_KEYS[kind], n.player(), n.market(), n.structure());
		screen.fit(g, text.getString(), bx + 20, y, rx - bx - 24, kind == FEAT_APPEAL ? COLOR_APPEAL : kind == FEAT_RUMOR ? COLOR_RUMOR
				: kind == FEAT_COLLECTOR ? COLOR_COLLECTOR : 0xFFFFD27F, true);
		if (over && mouseX < bx + screen.listW - SCROLLBAR_W) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.translatable("screen.ak_trade_expansion.board.feat." + FEAT_KEYS[kind] + ".tooltip", n.player(), n.market(), n.structure(), when));
			if (board.markets().stream().anyMatch(e -> e.id() == n.marketId())) {
				lines.add(Component.translatable("screen.ak_trade_expansion.board.news.open").withColor(COLOR_GRAY));
			}
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	private static final int COLOR_LOT = 0xFFFFE08A;
	private static final int COLOR_LOT_YOURS = 0xFF80FF80;

	/** Who leads a lot: "あなた", the player, the guild or nobody yet. */
	private static Component leaderText(BoardS2C.LotView lot) {
		return switch (lot.leader()) {
			case BoardS2C.LotView.YOU -> Component.translatable("screen.ak_trade_expansion.board.auction.you");
			case BoardS2C.LotView.PLAYER -> Component.literal(lot.leaderName());
			case BoardS2C.LotView.GUILD -> RivalGuilds.name(lot.guild());
			default -> Component.translatable("screen.ak_trade_expansion.board.auction.nobody");
		};
	}

	/** AE (v1.59): one row of the board: a lot up for auction (or its result). */
	private void extractLot(GuiGraphicsExtractor g, BoardS2C.LotView lot, int bx, int rowY, boolean over, int mouseX, int mouseY) {
		boolean chosen = lot.marketId() == selectedLot;
		g.fill(bx, rowY, bx + screen.listW, rowY + ROW_H, over ? 0xFF6A6A7A : chosen ? 0xFF5A5A3A : COLOR_NEWS_BG);
		g.item(lot.item(), bx + 2, rowY + 1);
		int y = rowY + 5;
		String where = lot.dx() == 0 && lot.dz() == 0 ? Component.translatable("screen.ak_trade_expansion.board.news.here").getString()
				: Component.translatable("screen.ak_trade_expansion.board.where", direction(lot.dx(), lot.dz()),
						(int) Math.round(Math.sqrt((double) lot.dx() * lot.dx() + (double) lot.dz() * lot.dz()))).getString();
		Component when = lot.ended() ? Component.translatable(lot.waiting() ? "screen.ak_trade_expansion.board.auction.waiting" : "screen.ak_trade_expansion.board.auction.ended")
				: Component.translatable("screen.ak_trade_expansion.board.auction.days_left", lot.daysLeft() + 1);
		String right = where + " " + when.getString();
		int rx = bx + screen.listW - 8 - screen.screenFont().width(right);
		g.text(screen.screenFont(), right, rx, y, COLOR_GOLD);
		Component text = Component.translatable(lot.ended() ? "screen.ak_trade_expansion.board.auction.row_ended" : "screen.ak_trade_expansion.board.auction.row",
				lot.name(), CoinItem.formatCopper(lot.bid()));
		screen.fit(g, text.getString(), bx + 20, y, rx - bx - 24, lot.leader() == BoardS2C.LotView.YOU ? COLOR_LOT_YOURS : COLOR_LOT, true);
		if (over && mouseX < bx + screen.listW - SCROLLBAR_W) {
			List<Component> lines = new ArrayList<>();
			lines.add(lot.name().copy().withColor(COLOR_LOT));
			lines.add(Component.translatable("screen.ak_trade_expansion.board.auction.tooltip.market", lot.market()));
			lines.add(Component.translatable(lot.ended() ? "screen.ak_trade_expansion.board.auction.tooltip.won" : "screen.ak_trade_expansion.board.auction.tooltip.leader",
					leaderText(lot), CoinItem.formatCopper(lot.bid())));
			if (!lot.ended()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.board.auction.tooltip.worth", CoinItem.formatCopper(lot.value()), RivalGuilds.name(lot.guild()),
						CoinItem.formatCopper(lot.guildMin()), CoinItem.formatCopper(lot.guildMax())).withColor(COLOR_GOLD));
				lines.add(Component.translatable("screen.ak_trade_expansion.board.auction.tooltip.rules", RivalGuilds.name(lot.guild())).withColor(COLOR_GRAY));
				lines.add(Component.translatable("screen.ak_trade_expansion.board.auction.tooltip.choose").withColor(COLOR_GRAY));
			} else if (lot.waiting()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.board.auction.tooltip.fetch", lot.market()).withColor(COLOR_GOLD));
			}
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** AE (v1.59): the chosen lot in the right panel (the bid buttons are below it). */
	private void extractLotPanel(GuiGraphicsExtractor g, BoardS2C.LotView lot) {
		int px = screen.left() + screen.panelX;
		int y = screen.top() + 38;
		int line = screen.screenFont().lineHeight; // seven lines above the bid buttons
		screen.fit(g, lot.name().getString(), px, y, PANEL_W, 0xFF7F5F00, false);
		screen.fit(g, lot.market().getString(), px, y + line, PANEL_W, COLOR_DARK, false);
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.board.auction.panel.bid", CoinItem.formatCopper(lot.bid())).getString(),
				px, y + line * 2, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, Component.translatable(lot.ended() ? "screen.ak_trade_expansion.board.auction.panel.won" : "screen.ak_trade_expansion.board.auction.panel.leader",
				leaderText(lot)).getString(), px, y + line * 3, PANEL_W, lot.leader() == BoardS2C.LotView.YOU ? 0xFF1F7F1F : COLOR_TEXT, false);
		if (lot.waiting()) {
			screen.fit(g, Component.translatable("screen.ak_trade_expansion.board.auction.panel.fetch").getString(), px, y + line * 4, PANEL_W, COLOR_TEXT, false);
		}
		if (lot.ended()) return;
		screen.fit(g, Component.translatable("screen.ak_trade_expansion.board.auction.panel.worth", CoinItem.formatCopper(lot.value())).getString(),
				px, y + line * 4, PANEL_W, COLOR_TEXT, false);
		screen.fit(g, (lot.daysLeft() == 0 ? Component.translatable("screen.ak_trade_expansion.board.auction.panel.last")
				: Component.translatable("screen.ak_trade_expansion.board.auction.panel.days_left", lot.daysLeft() + 1)).getString(),
				px, y + line * 5, PANEL_W, COLOR_DARK, false);
		screen.fit(g, Component.translatable(screen.payingByCard() ? "screen.ak_trade_expansion.board.auction.panel.card"
				: "screen.ak_trade_expansion.board.auction.panel.cash").getString(), px, y + line * 6, PANEL_W, COLOR_DARK, false);
	}

	/** O-5: one news row of the board (a rival campaign). */
	private void extractNews(GuiGraphicsExtractor g, BoardS2C.News n, int bx, int rowY, boolean over, int mouseX, int mouseY) {
		g.fill(bx, rowY, bx + screen.listW, rowY + ROW_H, over ? 0xFF6A6A7A : COLOR_NEWS_BG);
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(n.item()));
		g.item(stack, bx + 2, rowY + 1);
		int y = rowY + 5;
		String where = n.dx() == 0 && n.dz() == 0 ? Component.translatable("screen.ak_trade_expansion.board.news.here").getString()
				: Component.translatable("screen.ak_trade_expansion.board.where", direction(n.dx(), n.dz()),
						(int) Math.round(Math.sqrt((double) n.dx() * n.dx() + (double) n.dz() * n.dz()))).getString();
		String right = where + " " + daysLeftText(n.daysLeft()).getString();
		int rx = bx + screen.listW - 8 - screen.screenFont().width(right);
		g.text(screen.screenFont(), right, rx, y, COLOR_GOLD);
		Component text = Component.translatable(n.buying() ? "screen.ak_trade_expansion.board.news.buying" : "screen.ak_trade_expansion.board.news.selling",
				RivalGuilds.name(n.guild()), stack.getHoverName());
		screen.fit(g, text.getString(), bx + 20, y, rx - bx - 24, n.buying() ? 0xFFFF8080 : 0xFF80FF80, true);
		if (over && mouseX < bx + screen.listW - SCROLLBAR_W) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.translatable(n.buying() ? "screen.ak_trade_expansion.board.news.tooltip.buying" : "screen.ak_trade_expansion.board.news.tooltip.selling",
					RivalGuilds.name(n.guild()), n.market(), stack.getHoverName(), daysLeftText(n.daysLeft())));
			if (n.felt()) lines.add(Component.translatable("screen.ak_trade_expansion.board.news.felt").withColor(COLOR_GOLD));
			if (board.markets().stream().anyMatch(e -> e.id() == n.marketId())) {
				lines.add(Component.translatable("screen.ak_trade_expansion.board.news.open").withColor(COLOR_GRAY));
			}
			if (screen.stocksReachable()) lines.add(Component.translatable("screen.ak_trade_expansion.board.news.stocks").withColor(COLOR_GRAY));
			g.setTooltipForNextFrame(screen.screenFont(), screen.wrap(lines), Optional.empty(), mouseX, tooltipY(mouseY));
		}
	}

	/** I (v0.24): the best deals (2 each) of the market under the mouse, in the right panel. */
	private void extractDeals(GuiGraphicsExtractor g, BoardS2C.Entry entry) {
		int px = screen.left() + screen.panelX;
		int y = screen.top() + 38;
		if (entry == null) {
			g.textWithWordWrap(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.board.deal_hint"), px, y, PANEL_W, COLOR_DARK, false);
			return;
		}
		List<BoardS2C.Good> cheap = entry.goods().stream().filter(gd -> gd.buyDeal() > 0)
				.sorted(java.util.Comparator.comparingInt(BoardS2C.Good::buyDeal).reversed()).limit(2).toList();
		List<BoardS2C.Good> dear = entry.goods().stream().filter(gd -> gd.sellDeal() > 0)
				.sorted(java.util.Comparator.comparingInt(BoardS2C.Good::sellDeal).reversed()).limit(2).toList();
		if (cheap.isEmpty() && dear.isEmpty()) {
			g.textWithWordWrap(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.board.deal_none"), px, y, PANEL_W, COLOR_DARK, false);
			return;
		}
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.board.deal_buy_title"), px, y, 0xFF1F6F7F, false);
		y = extractDealLines(g, cheap, true, px, y + 10);
		g.text(screen.screenFont(), Component.translatable("screen.ak_trade_expansion.board.deal_sell_title"), px, y + 2, 0xFF8F2F7F, false);
		extractDealLines(g, dear, false, px, y + 12);
	}

	private int extractDealLines(GuiGraphicsExtractor g, List<BoardS2C.Good> goods, boolean buy, int px, int y) {
		if (goods.isEmpty()) {
			g.text(screen.screenFont(), "-", px + 2, y + 4, COLOR_DARK, false);
			return y + 16;
		}
		for (BoardS2C.Good good : goods) {
			g.item(new ItemStack(BuiltInRegistries.ITEM.getValue(good.item())), px, y);
			String text = buy ? "-" + good.buyDeal() + "%" : "+" + good.sellDeal() + "%";
			g.text(screen.screenFont(), text, px + 18, y + 4, buy ? 0xFF1F6F7F : 0xFF8F2F7F, false);
			y += 16;
		}
		return y;
	}
}
