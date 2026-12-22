package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.development.Development;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.menu.MarketMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * AB-12 (v1.40): the museum. A player right-clicks the sign of a market's completed museum with a relic (a pottery sherd,
 * an armor trim template or a music disc that is not goods): the museum takes it and shows it, one of each item. Each new
 * exhibit puts {@code adventure.museumDevelopment} development points into the market for the donor and gives
 * {@code adventure.museumReputation} reputation; the exhibit that completes a section gives
 * {@code adventure.museumCollectionMultiplier} times as much. Right-clicking the sign otherwise opens the town tab and
 * tells how far each section is.
 */
public final class Museum {
	/** The sections of a museum: the relics of an item tag. */
	public enum Section {
		SHERDS("sherds", "minecraft:decorated_pot_sherds"),
		TRIMS("trims", "ak_trade_expansion:trim_templates"),
		DISCS("discs", "c:music_discs");

		private final String name;
		private final TagKey<Item> tag;

		Section(String name, String tag) {
			this.name = name;
			this.tag = TagKey.create(Registries.ITEM, Identifier.parse(tag));
		}

		public String serializedName() {
			return name;
		}

		public Component label() {
			return Component.translatable("museum.ak_trade_expansion.section." + name);
		}

		/** The items of this section that are not goods (as the collector's, AB-9), by id. */
		public List<String> items() {
			Set<Identifier> goods = goodsItems();
			List<String> out = new ArrayList<>();
			for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
				Identifier id = BuiltInRegistries.ITEM.getKey(h.value());
				if (!goods.contains(id)) out.add(id.toString());
			}
			return out;
		}
	}

	private Museum() {
	}

	private static Set<Identifier> goodsItems() {
		Set<Identifier> out = new HashSet<>();
		for (GoodsDefinition def : GoodsCatalog.all().values()) {
			if (def.autoAdd().isEmpty()) out.add(def.item());
		}
		return out;
	}

	/** The section of a relic, or {@code null} when the item is no relic (or it is goods). */
	public static Section sectionOf(ItemStack stack) {
		if (stack.isEmpty()) return null;
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		for (Section s : Section.values()) {
			if (stack.is(s.tag) && s.items().contains(id)) return s;
		}
		return null;
	}

	/** Exhibits of {@code section} in the market's museum. */
	public static int shown(Market market, Section section) {
		List<String> items = section.items();
		return (int) market.museum().stream().filter(items::contains).count();
	}

	/**
	 * The sign of a completed museum was right-clicked with {@code stack}.
	 *
	 * @return {@code false} when the item is no relic (the sign then opens as with an empty hand)
	 */
	public static boolean donate(ServerPlayer player, ServerLevel level, Market market, Facility facility, BlockPos pos, ItemStack stack) {
		if (facility.kind() != FacilityKind.MUSEUM || facility.state() == Facility.State.CONSTRUCTING) return false;
		Section section = sectionOf(stack);
		if (section == null) return false;
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		Component name = CollectorRequests.name(stack.getItem());
		if (market.museum().contains(id)) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.museum.already", name).withStyle(ChatFormatting.YELLOW));
			player.sendSystemMessage(progress(market));
			return true;
		}
		boolean creative = MarketMenu.creativeBlocked(player);
		if (!player.getAbilities().instabuild) stack.shrink(1);
		market.museum().add(id);
		int shown = shown(market, section);
		int total = section.items().size();
		boolean complete = shown >= total;
		TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
		double multiplier = complete ? Math.max(1, config.museumCollectionMultiplier) : 1;
		long now = MarketClock.now(level);
		double points = 0;
		double reputation = 0;
		if (!creative) {
			if (config.museumDevelopment > 0 && Development.enabled(market)) points = Development.add(market, player, config.museumDevelopment * multiplier, now);
			reputation = Math.max(0, config.museumReputation) * multiplier;
			if (reputation > 0) Reputation.add(market, player.getUUID(), reputation, now);
		}
		MarketRegistry.get(level.getServer()).setDirty();
		level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1.0f, 1.0f);
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.museum.donated", name, section.label(), shown, total,
				Math.round(points), Math.round(reputation)).withStyle(ChatFormatting.GREEN));
		TradeAdvancements.event(player, TradeAdvancements.MUSEUM_DONATED, market.museum().size());
		if (complete) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.museum.complete", section.label()).withStyle(ChatFormatting.GOLD));
			TradeAdvancements.event(player, TradeAdvancements.MUSEUM_COLLECTION, 1);
		}
		TradeExpansion.LOGGER.info("{} donated {} to the museum of market #{} ({} {}/{})", player.getPlainTextName(), id, market.id(),
				section.serializedName(), shown, total);
		return true;
	}

	/** "博物館の展示：土器の破片 5/23・鍛冶型 2/18・レコード 0/19" (gray). */
	public static Component progress(Market market) {
		MutableComponent list = Component.empty();
		Section[] sections = Section.values();
		for (int i = 0; i < sections.length; i++) {
			if (i > 0) list.append(Component.translatable("message.ak_trade_expansion.museum.separator"));
			list.append(Component.translatable("message.ak_trade_expansion.museum.section", sections[i].label(),
					shown(market, sections[i]), sections[i].items().size()));
		}
		return Component.translatable("message.ak_trade_expansion.museum.progress", list).withStyle(ChatFormatting.GRAY);
	}
}
