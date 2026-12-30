package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.development.Festival;
import com.akf.tradeexpansion.lottery.LotteryService;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.stocks.StockService;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Opens the trade screen of a market, from a stall (A-3) or a trader NPC (A-5). */
public final class MarketAccess {
	private MarketAccess() {
	}

	private static String formatMultiplier(double m) {
		return m == Math.rint(m) ? String.valueOf((long) m) : String.valueOf(m);
	}

	public static void open(ServerPlayer player, ServerLevel level, Market market, ExtendedMenuProvider<MarketMenu.OpenData> provider) {
		MarketRegistry registry = MarketRegistry.get(level.getServer());
		MarketFactory.ensureAutoGoods(level, market, registry.linkedTo(level.dimension())); // e.g. the emerald coin (v0.30)
		MarketFactory.ensureStaples(level, market, registry.linkedTo(level.dimension())); // v1.86: after a change of the settings
		if (market.frontier() == null && Frontier.check(level, market)) { // AB-11 (v1.40): a market from before, near a dangerous place
			MarketFactory.resize(level, market, registry.linkedTo(level.dimension())); // deals in the supplies too
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.frontier.found", MarketNames.name(market),
					Frontier.structureName(market.frontier())).withStyle(ChatFormatting.GOLD));
		}
		SettlementService.update(level, registry, market, MarketClock.now(level)); // AD (v1.54): a settlement with enough people becomes a market
		int resized = MarketFactory.resizeIfDue(level, market, registry.linkedTo(level.dimension()));
		if (resized != 0) {
			// D-4: tell the player the market has grown / shrunk.
			player.sendSystemMessage(Component.translatable(resized > 0 ? "message.ak_trade_expansion.market_grew" : "message.ak_trade_expansion.market_shrank",
					market.id(), MarketNames.levelName(market)).withStyle(resized > 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
		}
		registry.setDirty();

		player.openMenu(provider);
		long now = MarketUpkeep.visit(level, market);
		if (Festival.today(market, now)) { // v0.51 festival plaza
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.festival.today", MarketNames.name(market),
					formatMultiplier(Festival.festivalMultiplier(market))).withStyle(ChatFormatting.LIGHT_PURPLE));
		}
		com.akf.tradeexpansion.adventure.MapShop.prepare(level, market, now); // AB-14 (v1.44): the map shop's offers of the day
		ServerPlayNetworking.send(player, MarketSnapshotS2C.of(market, player, now));
		if (!market.isCamp()) LedgerService.notePrices(player, market, now); // T: price notes of the notebook
		BankService.sendAccount(player);
		LotteryService.send(player); // X: the bank tab's lottery
		StockService.send(player); // Y: the bank tab's shares
		com.akf.tradeexpansion.company.CompanyService.send(player, market); // AF: the staff tab's company page
		TradeAdvancements.checkMarket(player, market, now); // R: progress made before
		TradeAdvancements.checkWealth(player);
	}
}
