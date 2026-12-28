package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.notebook.Ledger;
import com.akf.tradeexpansion.quest.DemandService;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * AB-8 (v1.36): rumours on the boards: far markets (beyond the board's radius) the player never traded at, that are short
 * of some goods (K), are told as "a village far to the northwest pays well for leather". Going there, the goods really
 * sell dear (while the shortage lasts).
 */
public final class RumorService {
	/** The rumours written to the log today ({@link #log}): the board asks for them again and again. */
	private static final Set<String> LOGGED = new HashSet<>();
	private static long loggedDay = Long.MIN_VALUE;

	private RumorService() {
	}

	/** One line per player, market and day; whether the player got there in time is worked out from the lines after it. */
	private static void log(ServerPlayer player, Market here, Market there, Identifier goods, double distance, long now) {
		long day = AdventureService.day(now);
		if (day != loggedDay) LOGGED.clear();
		loggedDay = day;
		if (!LOGGED.add(player.getUUID() + "/" + there.id() + "/" + goods)) return;
		TradeExpansionConfig.logPlay("{} RUMOR {} @market#{} told at market#{} ({} blocks, {} days left)", player.getPlainTextName(), goods, there.id(),
				here.id(), Math.round(distance), DemandService.daysLeft(there, now));
	}

	/**
	 * AB-8: rumours for {@code player} on the board of {@code here} whose radius is {@code radius}: at most
	 * {@code adventure.rumorCount}, from different markets, the same all day for the player.
	 */
	public static List<BoardS2C.FeatNews> rumors(ServerPlayer player, MarketRegistry registry, Market here, double radius, long now) {
		TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
		if (!config.rumors || config.rumorCount <= 0 || config.rumorRadius <= radius) return List.of();
		Ledger.Book book = Ledger.get(player.level().getServer()).book(player.getUUID());
		List<Market> far = new ArrayList<>();
		for (Market m : registry.within(here.dimension(), here.center(), config.rumorRadius)) {
			double distance = m.horizontalDistanceTo(here.center());
			if (m == here || distance <= radius || distance > config.rumorRadius || book.tradedAt(m.id())) continue;
			far.add(m);
		}
		far.sort(Comparator.comparingLong(Market::id)); // a stable order before the shuffle of the day
		Random random = new Random(AdventureService.day(now) * 0x9E3779B97F4A7C15L ^ player.getUUID().getLeastSignificantBits() ^ here.id());
		Collections.shuffle(far, random);
		List<BoardS2C.FeatNews> list = new ArrayList<>();
		for (Market m : far) {
			if (list.size() >= config.rumorCount) break;
			MarketUpkeep.touch(player.level(), m); // its shortages of today (K)
			List<Identifier> short_ = new ArrayList<>(m.shortages().keySet());
			if (short_.isEmpty()) continue;
			short_.sort(Comparator.comparing(Identifier::toString));
			Identifier goods = short_.get(random.nextInt(short_.size()));
			double dx = m.center().getX() - here.center().getX();
			double dz = m.center().getZ() - here.center().getZ();
			double distance = Math.sqrt(dx * dx + dz * dz);
			log(player, here, m, goods, distance, now);
			// The distance is told roughly (to 100 blocks); the direction stays right.
			double scale = AdventureMath.rumorDistance(distance) / Math.max(1, distance);
			list.add(new BoardS2C.FeatNews(BoardS2C.FeatNews.RUMOR, "", ReliefService.goodsName(goods), Component.empty(), -1,
					(int) Math.round(dx * scale), (int) Math.round(dz * scale), 0));
		}
		return list;
	}
}
