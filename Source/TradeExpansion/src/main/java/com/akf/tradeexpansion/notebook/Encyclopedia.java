package com.akf.tradeexpansion.notebook;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.data.GoodsGroups;
import com.akf.tradeexpansion.data.MarketProfile;
import com.akf.tradeexpansion.data.MarketProfiles;
import com.akf.tradeexpansion.data.Specialties;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * W-2: the goods encyclopedia in the merchant's notebook. Every goods a player buys or sells on a trade screen is recorded
 * in their {@link Ledger}. The goods are shown by category: the goods groups (O-1, in id order; a goods in several groups
 * is in each), then the goods in no group. Completing a category, and the whole encyclopedia, are advancements.
 */
public final class Encyclopedia {
	/** The category of the goods in no group. */
	public static final Identifier OTHER = TradeExpansion.id("other");
	/** Market profiles named in a hint at most (then "and others"). */
	private static final int HINT_PROFILES = 3;

	private Encyclopedia() {
	}

	/**
	 * The goods the encyclopedia lists: every goods that can be bought or sold, in catalog order. Not the relics (AB-13),
	 * which the museum collects.
	 */
	public static List<Identifier> goods() {
		List<Identifier> list = new ArrayList<>();
		GoodsCatalog.all().forEach((id, def) -> {
			if ((def.buy() || def.sell()) && !GoodsGroups.contains(GoodsGroups.RELICS, id)) list.add(id);
		});
		return list;
	}

	/** Category → its goods (only categories with goods; {@link #OTHER} last). */
	public static Map<Identifier, List<Identifier>> categories() {
		List<Identifier> goods = goods();
		Set<Identifier> counted = new LinkedHashSet<>(goods);
		Map<Identifier, List<Identifier>> map = new LinkedHashMap<>();
		GoodsGroups.all().forEach((group, g) -> {
			List<Identifier> members = g.goods().stream().filter(counted::contains).toList();
			if (!members.isEmpty()) map.put(group, members);
		});
		List<Identifier> other = goods.stream().filter(id -> GoodsGroups.groupsOf(id).isEmpty()).toList();
		if (!other.isEmpty()) map.put(OTHER, other);
		return map;
	}

	public static Component categoryName(Identifier category) {
		return OTHER.equals(category) ? Component.translatable("screen.ak_trade_expansion.notebook.encyclopedia.other") : GoodsGroups.name(category);
	}

	/** Goods of the encyclopedia the player has recorded. */
	public static int count(Ledger.Book book) {
		if (book == null) return 0;
		int n = 0;
		for (Identifier id : goods()) {
			if (book.seen.contains(id)) n++;
		}
		return n;
	}

	/** Categories whose every goods the player has recorded. */
	public static int completedCategories(Ledger.Book book) {
		if (book == null) return 0;
		int n = 0;
		for (List<Identifier> members : categories().values()) {
			if (book.seen.containsAll(members)) n++;
		}
		return n;
	}

	/**
	 * Records a goods the player traded. A new one is told in the chat; a category it completes, and the whole
	 * encyclopedia, too (with their advancements).
	 *
	 * @return whether it was new
	 */
	static boolean record(ServerPlayer player, Ledger.Book book, Identifier goodsId) {
		GoodsDefinition def = GoodsCatalog.get(goodsId);
		if (def == null || !goods().contains(goodsId) || !book.seen.add(goodsId)) return false;
		int total = goods().size();
		int count = count(book);
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.encyclopedia.recorded",
				LedgerService.goodsName(goodsId), count, total).withStyle(ChatFormatting.GRAY));
		categories().forEach((category, members) -> {
			if (members.contains(goodsId) && book.seen.containsAll(members)) {
				player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.encyclopedia.category", categoryName(category))
						.withStyle(ChatFormatting.GOLD));
			}
		});
		if (count >= total) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.encyclopedia.complete").withStyle(ChatFormatting.GOLD));
		}
		award(player, book);
		return true;
	}

	/** R: the encyclopedia's advancements (also on joining, for what was recorded before). */
	static void award(ServerPlayer player, Ledger.Book book) {
		if (book == null) return;
		int count = count(book);
		TradeAdvancements.event(player, TradeAdvancements.ENCYCLOPEDIA, count);
		TradeAdvancements.event(player, TradeAdvancements.ENCYCLOPEDIA_CATEGORIES, completedCategories(book));
		if (count > 0 && count >= goods().size()) TradeAdvancements.event(player, TradeAdvancements.ENCYCLOPEDIA_COMPLETE);
	}

	/**
	 * Where a goods is stocked, for the hint of the encyclopedia: the market profiles that list it ({@code always} or a
	 * pool), the origins of a specialty, or "every market" for an {@code auto_add} goods.
	 */
	public static Map<Identifier, List<Component>> hints() {
		Map<Identifier, List<Identifier>> profiles = new LinkedHashMap<>();
		MarketProfiles.all().forEach((profileId, profile) -> {
			for (Identifier g : profile.always()) add(profiles, g, profileId);
			for (MarketProfile.Pool pool : profile.pools()) {
				for (MarketProfile.Entry e : pool.entries()) add(profiles, e.goods(), profileId);
			}
		});
		Map<Identifier, List<Component>> hints = new LinkedHashMap<>();
		for (Identifier goodsId : goods()) {
			Specialties specialty = Specialties.get(goodsId);
			List<Identifier> where = specialty != null ? specialty.origins() : profiles.getOrDefault(goodsId, List.of());
			List<Component> names = new ArrayList<>();
			if (where.isEmpty()) {
				GoodsDefinition def = GoodsCatalog.get(goodsId);
				if (def != null && def.autoAdd().isPresent()) names.add(Component.translatable("screen.ak_trade_expansion.notebook.encyclopedia.everywhere"));
			}
			for (int i = 0; i < where.size() && i < HINT_PROFILES; i++) names.add(profileName(where.get(i)));
			if (where.size() > HINT_PROFILES) names.add(Component.translatable("screen.ak_trade_expansion.notebook.encyclopedia.others", where.size() - HINT_PROFILES));
			hints.put(goodsId, names);
		}
		return hints;
	}

	private static void add(Map<Identifier, List<Identifier>> map, Identifier goods, Identifier profile) {
		List<Identifier> list = map.computeIfAbsent(goods, k -> new ArrayList<>());
		if (!list.contains(profile)) list.add(profile);
	}

	private static Component profileName(Identifier profileId) {
		MarketProfile profile = MarketProfiles.get(profileId);
		return profile != null && profile.displayName().isPresent() ? profile.displayName().get() : Component.literal(profileId.toString());
	}
}
