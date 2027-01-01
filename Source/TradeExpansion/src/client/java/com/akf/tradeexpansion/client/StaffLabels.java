package com.akf.tradeexpansion.client;

import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.core.StaffMath;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.network.MarketSnapshotS2C.GoodView;
import com.akf.tradeexpansion.network.StaffS2C;
import com.akf.tradeexpansion.staff.Employee;
import com.akf.tradeexpansion.staff.Explorers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Words and colors of the staff tab that need no screen: an employee's name, status, skill and tooltip (also the
 * merchant's notebook), roles and phases, and small helpers for drawing. Split out of {@link StaffTab}.
 */
final class StaffLabels {
	static final int PANEL_W = 78;
	static final int ROW_H = 18;
	static final int LINE_H = 10;
	static final int SCROLLBAR_W = 6; // as MarketScreen's
	static final int COLOR_TEXT = 0xFF404040;
	static final int COLOR_DARK = 0xFF555555;
	static final int COLOR_WHITE = 0xFFFFFFFF;
	static final int COLOR_GRAY = 0xFFA0A0A0;
	static final int COLOR_RED = 0xFFFF5555;
	static final int COLOR_GREEN = 0xFF55FF55;
	static final int COLOR_GOLD = 0xFFFFD700;
	static final int COLOR_ORANGE = 0xFFFFAA33;
	static final int COLOR_WARNING = 0xFFA02020;
	static final int COLOR_OK = 0xFF207020;
	static final int COLOR_SELECTED = 0xFF6F6F9F;
	static final int COLOR_HOVER = 0xFF9B9B9B;
	/** Roles and phases / statuses by ordinal (as {@code Employee}). */
	static final int CARRIER = 0;
	static final int CLERK = 1;
	/** v1.61 (Q-7). */
	static final int EXPLORER = 2;
	static final String[] STATUSES = {"working", "wait_price", "wait_stock", "wait_funds", "wait_sell", "not_dealt", "unpaid", "paused",
			"sold_out", "resting", "quit", "home_gone", "no_margin", "market_busy", "wait_special", "finds_full", "no_site", "wait_shares"};
	static final int PHASE_HOME = 0;
	static final int PHASE_OUTBOUND = 1;
	static final int PHASE_AWAY = 2;
	static final int PHASE_RETURNING = 3;
	static final int PHASE_QUIT = 4;

	static Component guildName(Identifier guild) {
		return RivalGuilds.get(guild) == null ? Component.literal(guild.toString()) : RivalGuilds.name(guild);
	}

	static Component goodsName(StaffS2C.View v, ItemStack stack) {
		if (v.role() == EXPLORER) return v.destinationName(); // v1.61: the site
		return v.auto() ? Component.translatable("staff.ak_trade_expansion.auto") : stack.getHoverName();
	}

	static Component siteName(Identifier site) {
		return Explorers.name(site);
	}

	static boolean shift() {
		return Minecraft.getInstance().hasShiftDown();
	}

	record StatusText(String text, int color) {
	}

	/** Short status of a row: where the employee is or what it waits for, with the minutes left when travelling. */
	static StatusText statusText(StaffS2C.View v) {
		String status = STATUSES[Math.clamp(v.status(), 0, STATUSES.length - 1)];
		String key = "screen.ak_trade_expansion.staff.status." + status;
		int minutes = minutesUntil(v.nextTime());
		return switch (status) {
			case "quit", "home_gone", "unpaid", "wait_funds", "not_dealt", "finds_full", "no_site" -> new StatusText(Component.translatable(key).getString(), COLOR_RED);
			case "paused", "sold_out" -> new StatusText(Component.translatable(key).getString(), COLOR_GRAY);
			case "resting" -> new StatusText(Component.translatable(key, minutes).getString(), COLOR_ORANGE);
			case "working" -> switch (v.phase()) {
				case PHASE_OUTBOUND -> new StatusText(Component.translatable(v.role() == EXPLORER ? "screen.ak_trade_expansion.staff.phase.exploring"
						: "screen.ak_trade_expansion.staff.phase.outbound", minutes).getString(), COLOR_GOLD);
				case PHASE_RETURNING -> new StatusText(Component.translatable("screen.ak_trade_expansion.staff.phase.returning", minutes).getString(), COLOR_GOLD);
				case PHASE_AWAY -> new StatusText(Component.translatable("screen.ak_trade_expansion.staff.phase.away").getString(), COLOR_GREEN);
				default -> new StatusText(Component.translatable(v.role() == CARRIER ? "screen.ak_trade_expansion.staff.phase.home.carrier"
						: v.role() == EXPLORER ? "screen.ak_trade_expansion.staff.phase.home.explorer"
						: "screen.ak_trade_expansion.staff.phase.home.clerk").getString(), COLOR_GREEN);
			};
			default -> new StatusText(Component.translatable(key).getString(), COLOR_ORANGE);
		};
	}

	/** v0.83: "Market B" or, for a carrier choosing it every trip, "every trip (now Market B)". */
	static Component destinationLabel(StaffS2C.View v) {
		return v.roam() ? Component.translatable("screen.ak_trade_expansion.staff.roam.label", v.destinationName()) : v.destinationName();
	}

	/** The tooltip of an employee's row (also the merchant's notebook, v0.83). */
	static List<Component> tooltip(StaffS2C.View v) {
		List<Component> lines = new ArrayList<>();
		ItemStack stack = stack(v.item());
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.title", titledName(v), goodsName(v, stack)));
		String status = STATUSES[Math.clamp(v.status(), 0, STATUSES.length - 1)];
		boolean expedition = status.equals("no_site") && Explorers.expeditionKind(v.goods()) != null; // AB-26 (v1.76)
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.hint." + status + (expedition ? ".expedition" : "")).withStyle(ChatFormatting.GRAY));
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.home", v.homeName()));
		if (v.role() == EXPLORER) { // v1.61: what it did and spent; what its finds are worth is not known
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.explorer", v.trips(), v.lost(), v.sold(), v.stock()));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.explorer.costs", CoinItem.formatCopper(v.wages()),
					CoinItem.formatCopper(v.spent())));
			if (v.skill() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.explorer.skill", percent(v.skill()))); // v1.68
			if (v.food() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.explorer.food", v.food()));
			if (!v.log().isEmpty()) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.log").withStyle(ChatFormatting.GOLD));
				for (int i = 0; i < Math.min(6, v.log().size()); i++) lines.add(Component.literal("・").append(v.log().get(i)).withStyle(ChatFormatting.GRAY));
			}
			return lines;
		}
		lines.addAll(skillLines(v)); // AF-9
		if (v.role() == CARRIER) {
			lines.add(v.auto()
					? Component.translatable("screen.ak_trade_expansion.staff.tooltip.route.auto", destinationLabel(v), v.distance(), v.quantity(), v.kinds())
					: Component.translatable("screen.ak_trade_expansion.staff.tooltip.route", destinationLabel(v), v.distance(),
					v.quantity() * v.unit(), CoinItem.formatCopper(v.buyLimit()), CoinItem.formatCopper(v.sellLimit())));
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.carrier_totals", v.trips(), CoinItem.formatCopper(v.earned()),
					CoinItem.formatCopper(v.spent()), CoinItem.formatCopper(v.lost())));
			if (v.boughtItems() > 0) lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.kept", v.boughtItems())); // v1.83
		} else {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.clerk", CoinItem.formatCopper(v.sellLimit()), v.sold() * v.unit(),
					CoinItem.formatCopper(v.earned())));
			for (StaffS2C.OrderView o : v.orders()) { // v1.11
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.order", stack(o.item()).getHoverName(), o.remaining(),
						CoinItem.formatCopper(o.maxPrice())));
			}
			for (StaffS2C.ShareOrderView o : v.shareOrders()) { // Y-6
				lines.add(Component.translatable(o.sell() ? "screen.ak_trade_expansion.staff.tooltip.shares.sell" : "screen.ak_trade_expansion.staff.tooltip.shares.buy",
						guildName(o.guild()), o.remaining(), CoinItem.formatCopper(o.limit()), CoinItem.formatCopper(o.price())));
			}
			if (v.boughtItems() > 0 || v.spent() > 0) {
				lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.bought", v.boughtItems(), CoinItem.formatCopper(v.spent())));
			}
		}
		// v0.83: a clerk is paid a share of its sales too (a daily wage only when set)
		lines.add(v.wage() <= 0
				? Component.translatable(v.role() == CARRIER ? "screen.ak_trade_expansion.staff.tooltip.commission" : "screen.ak_trade_expansion.staff.tooltip.commission.clerk",
				percent(v.commission()), CoinItem.formatCopper(v.wages()))
				: Component.translatable("screen.ak_trade_expansion.staff.tooltip.wages", CoinItem.formatCopper(v.wage()), CoinItem.formatCopper(v.wages())));
		// v1.11: what a clerk paid for its orders is not a loss (the goods are its owner's); it is shown on its own line
		long profit = v.earned() - (v.role() == CARRIER ? v.spent() : 0) - v.wages();
		lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.profit", (profit < 0 ? "-" : "") + CoinItem.formatCopper(Math.abs(profit)))
				.withStyle(profit >= 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
		if (!v.log().isEmpty()) {
			lines.add(Component.translatable("screen.ak_trade_expansion.staff.tooltip.log").withStyle(ChatFormatting.GOLD));
			for (int i = 0; i < Math.min(6, v.log().size()); i++) lines.add(Component.literal("・").append(v.log().get(i)).withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}

	/** AF-9: how skilled a carrier or clerk is, what that brings, and what the next step needs. */
	static List<Component> skillLines(StaffS2C.View v) {
		boolean carrier = v.role() == CARRIER;
		String key = "screen.ak_trade_expansion.staff.tooltip.level";
		List<Component> lines = new ArrayList<>();
		double gain = 1 - (carrier ? StaffMath.carrierPace(v.level()) : StaffMath.clerkShare(v.level()));
		lines.add(v.level() <= 0 ? Component.translatable(key, v.level(), StaffMath.SKILL_MAX)
				: Component.translatable(key + (carrier ? ".carrier" : ".clerk"), v.level(), StaffMath.SKILL_MAX, percent(gain)));
		long next = carrier ? StaffMath.carrierToNext(v.trips()) : StaffMath.clerkToNext(v.earned());
		if (next > 0) {
			lines.add(Component.translatable(key + (carrier ? ".next.carrier" : ".next.clerk"), carrier ? next : CoinItem.formatCopper(next))
					.withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}

	/**
	 * Draws {@code text} wrapped within {@code width} × {@code height}: shrunk (down to 60%) when the lines do not fit,
	 * and only then cut with "…".
	 */
	static void wrapped(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int width, int height, int color) {
		float scale = 1.0f;
		List<FormattedCharSequence> lines = font.split(text, width);
		while (lines.size() * font.lineHeight * scale > height && scale > 0.6f) {
			scale -= 0.05f;
			lines = font.split(text, (int) (width / scale));
		}
		int maxLines = Math.max(1, (int) (height / (font.lineHeight * scale)));
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		for (int i = 0; i < Math.min(maxLines, lines.size()); i++) {
			FormattedCharSequence line = lines.get(i);
			if (i == maxLines - 1 && lines.size() > maxLines) {
				StringBuilder sb = new StringBuilder();
				line.accept((index, style, codePoint) -> {
					sb.appendCodePoint(codePoint);
					return true;
				});
				String cut = font.plainSubstrByWidth(sb.toString(), (int) (width / scale) - font.width("…")) + "…";
				g.text(font, cut, 0, i * font.lineHeight, color, false);
			} else {
				g.text(font, line, 0, i * font.lineHeight, color, false);
			}
		}
		g.pose().popMatrix();
	}

	/** The panel's line of what an employee holds; {@code full} (or {@code null}) is its tooltip when the line is a short form. */
	record CargoText(Component line, Component full) {
	}

	/** What {@code v} holds, short enough for the narrow panel not to shrink it: only one count when the other is 0. */
	static CargoText cargoText(StaffS2C.View v) {
		int stock = v.stock() * v.unit();
		if (v.role() == EXPLORER) { // v1.61: its finds
			return v.food() > 0 ? cargoText("finds.food", v.stock(), v.food()) // v1.68
					: new CargoText(Component.translatable("screen.ak_trade_expansion.staff.finds", v.stock()), null);
		}
		if (v.role() == CARRIER && v.returnItems() > 0) return cargoText("cargo.return", stock, v.returnItems()); // v0.54: with return cargo
		if (v.boughtItems() > 0) { // v1.83: return cargo kept for its owner; v1.11: goods a clerk bought for its orders
			return cargoText(v.role() == CARRIER ? "cargo.kept" : "stock.bought", stock, v.boughtItems());
		}
		return new CargoText(Component.translatable(v.role() == CARRIER ? "screen.ak_trade_expansion.staff.cargo" : "screen.ak_trade_expansion.staff.stock", stock), null);
	}

	static CargoText cargoText(String kind, int stock, int other) {
		String key = "screen.ak_trade_expansion.staff." + kind;
		return new CargoText(stock > 0 ? Component.translatable(key + ".short", stock, other) : Component.translatable(key + ".only", other),
				Component.translatable(key, stock, other));
	}

	static int unit(GoodView view) {
		return view == null ? 1 : view.unit();
	}

	static ItemStack stack(Identifier item) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(item));
	}

	/** AF-9: its name alone (the narrow right panel: the list beside it says what it does). */
	static Component personName(StaffS2C.View v) {
		return Component.translatable(ResidentMath.nameKey(v.name()));
	}

	/** AF-9: "carrier Hanna". */
	static Component titledName(StaffS2C.View v) {
		return Component.translatable("staff.ak_trade_expansion.named", role(v.role()), personName(v));
	}

	static Component role(int role) {
		return Component.translatable("staff.ak_trade_expansion.role." + switch (role) {
			case CARRIER -> "carrier";
			case EXPLORER -> "explorer";
			default -> "clerk";
		});
	}

	/** "2" or "2.5" (days). */
	static String days(double days) {
		return days == Math.rint(days) ? String.valueOf((long) days) : String.format(Locale.ROOT, "%.1f", days);
	}

	static Component reputationName(int level) {
		return Component.translatable("screen.ak_trade_expansion.reputation.level." + Math.clamp(level, 0, 5));
	}

	static int minutes(long ticks) {
		return (int) Math.max(1, Math.ceil(ticks / (double) PriceModel.TICKS_PER_DAY * 20));
	}

	static int minutesUntil(long time) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return 0;
		long left = time - MarketClock.now(mc.level);
		return left <= 0 ? 0 : minutes(left);
	}

	static String percent(double rate) {
		double value = Math.round(rate * 1000) / 10.0;
		return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
	}
}
