package com.akf.tradeexpansion.staff;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.akf.tradeexpansion.staff.StaffService.config;

/** The names of employees and the lines of their logs and messages. */
final class StaffText {
	private StaffText() {
	}

	static void log(Employee e, long now, String key, Identifier item, long market, long... values) {
		List<Long> list = new ArrayList<>(values.length);
		for (long v : values) list.add(v);
		e.addLog(new Employee.LogEntry(now, key, Optional.ofNullable(item), market, list));
	}

	/** Tells the owner in the chat when online ({@code staff.notifyChat}). */
	static void tellOwner(MinecraftServer server, Employee e, Component line) {
		if (!config().notifyChat) return;
		ServerPlayer owner = server.getPlayerList().getPlayer(e.owner);
		if (owner == null) return;
		owner.sendSystemMessage(Component.translatable("staff.ak_trade_expansion.chat", titledName(e), line).withStyle(ChatFormatting.GOLD));
	}

	/** AF-9: its name. */
	static Component personName(Employee e) {
		return Component.translatable(com.akf.tradeexpansion.core.ResidentMath.nameKey(e.name));
	}

	/** AF-9: "carrier Hanna". */
	static Component titledName(Employee e) {
		return Component.translatable("staff.ak_trade_expansion.named", roleName(e.role), personName(e));
	}

	static Component roleName(Employee.Role role) {
		return Component.translatable("staff.ak_trade_expansion.role." + role.name().toLowerCase(java.util.Locale.ROOT));
	}

	static Component itemName(Identifier goodsId) {
		if (Employee.AUTO.equals(goodsId)) return Component.translatable("staff.ak_trade_expansion.auto");
		GoodsDefinition def = goodsId == null ? null : GoodsCatalog.get(goodsId);
		if (def == null && goodsId != null && !goodsId.getNamespace().equals(TradeExpansion.MOD_ID)) return Explorers.name(goodsId); // v1.61: a site
		if (def == null) return Component.literal(goodsId == null ? "?" : goodsId.toString());
		return new ItemStack(BuiltInRegistries.ITEM.getValue(def.item())).getHoverName();
	}

	static Component marketName(MarketRegistry registry, long id) {
		Market m = registry.get(id);
		return m == null ? Component.translatable("staff.ak_trade_expansion.market_gone") : MarketNames.name(m);
	}

	/** The text of a log line: {@code staff.ak_trade_expansion.log.<key>} with the item, the market and the values. */
	static Component describe(MarketRegistry registry, Employee e, Employee.LogEntry entry) {
		List<Long> v = entry.values();
		String key = "staff.ak_trade_expansion.log." + entry.key();
		Component item = itemName(entry.item().orElse(e.goods));
		Component market = marketName(registry, entry.market());
		return switch (entry.key()) {
			case "bought" -> Component.translatable(key, item, v.get(0), coins(v.get(1)), market);
			case "sold" -> Component.translatable(key, market, item, v.get(0), coins(v.get(1)), coins(v.get(1) - v.get(2)));
			case "clerk_sold" -> Component.translatable(key, item, v.get(0), coins(v.get(1)));
			case "clerk_bought" -> Component.translatable(key, item, v.get(0), coins(v.get(1)), v.get(2));
			case "clerk_order_done" -> Component.translatable(key, item, v.get(0), coins(v.get(1)));
			case "clerk_shares_bought" -> Component.translatable(v.get(2) > 0 ? key : key + ".done", guildName(entry.item()), v.get(0), coins(v.get(1)), v.get(2)); // Y-6
			case "clerk_shares_sold" -> Component.translatable(v.get(3) > 0 ? key : key + ".done", guildName(entry.item()), v.get(0), coins(v.get(1)),
					(v.get(2) >= 0 ? "+" : "") + coins(v.get(2)), v.get(3));
			case "accident" -> Component.translatable(key, item, v.get(0), coins(v.get(1)));
			case "leftover" -> Component.translatable(key, market, item, v.get(0));
			case "returned" -> Component.translatable(key, v.get(0), coins(v.get(1)), coins(v.get(2)));
			case "unpaid" -> Component.translatable(key, coins(v.get(0)));
			case "hired" -> Component.translatable(key, coins(v.get(0)));
			case "skill_carrier", "skill_clerk" -> Component.translatable(key, v.get(0), tenths(v.get(1))); // AF-9
			case "changed" -> entry.market() >= 0 ? Component.translatable(key, item, market) : Component.translatable(key + ".clerk", item);
			case "bought_mix" -> Component.translatable(key, v.get(0), v.get(1), coins(v.get(2)), market);
			case "bought_return" -> Component.translatable(key, market, v.get(0), v.get(1), coins(v.get(2)));
			case "sold_mix" -> Component.translatable(key, market, v.get(0), v.get(1), coins(v.get(2)), coins(v.get(2) - v.get(3)));
			case "accident_mix" -> Component.translatable(key, v.get(0), coins(v.get(1)));
			case "kept_return" -> Component.translatable(key, market, v.get(0), v.get(1));
			case "leftover_mix" -> Component.translatable(key, market, v.get(0));
			case "clerk_sold_out", "destination_gone" -> Component.translatable(key, item);
			case "departed_empty", "roam_chose" -> Component.translatable(key, market);
			case "no_margin_long" -> Component.translatable(key, item, market);
			case "explore_departed" -> Component.translatable(key, item, v.get(0), coins(v.get(1)), coins(v.get(2))); // v1.61
			case "explore_departed_own" -> Component.translatable(key, item, v.get(0), v.get(1), coins(v.get(2)), coins(v.get(3))); // v1.68
			case "explore_found" -> Component.translatable(key, item, v.get(0), v.get(1));
			case "explore_failed", "explore_empty", "explore_changed", "explore_world_gone" -> Component.translatable(key, item);
			default -> Component.translatable(key);
		};
	}

	private static Component guildName(Optional<Identifier> guild) {
		if (guild.isEmpty()) return Component.literal("?");
		return RivalGuilds.get(guild.get()) == null ? Component.literal(guild.get().toString()) : RivalGuilds.name(guild.get());
	}

	/** A percentage given in tenths: 96 → "9.6", 100 → "10". */
	private static String tenths(long value) {
		return value % 10 == 0 ? String.valueOf(value / 10) : value / 10 + "." + value % 10;
	}

	private static String coins(long amount) {
		return amount < 0 ? "-" + CoinItem.formatCopper(-amount) : CoinItem.formatCopper(amount);
	}
}
