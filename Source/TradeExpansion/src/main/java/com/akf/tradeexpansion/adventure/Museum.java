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
import java.util.Map;
import java.util.Set;

/**
 * AB-12 (v1.40): the museum. A player right-clicks the sign of a market's completed museum with a relic (a pottery sherd,
 * an armor trim template or a music disc that is not goods): the museum takes it and shows it, one of each item. Each new
 * exhibit puts {@code adventure.museumDevelopment} development points into the market for the donor and gives
 * {@code adventure.museumReputation} reputation; the exhibit that completes a section gives
 * {@code adventure.museumCollectionMultiplier} times as much. Right-clicking the sign otherwise opens the town tab and
 * tells how far each section is.
 * <p>
 * v1.46: two more sections (the ancient coin and the antiques, AB-15; the other relics of AB-13), the exhibits hang in
 * fixed item frames on the walls of the museum, and the more exhibits, the more reputation the market gives (its fame).
 */
public final class Museum {
	/** Entity tag of the museum's item frames. */
	public static final String FRAME_TAG = "ak_trade_expansion.museum";

	/**
	 * The sections of a museum: the relics of an item tag. v1.46: ANTIQUES also takes the ancient coin, OTHER_RELICS the
	 * relics (AB-13) of none of the other sections.
	 */
	public enum Section {
		SHERDS("sherds", "minecraft:decorated_pot_sherds"),
		TRIMS("trims", "ak_trade_expansion:trim_templates"),
		DISCS("discs", "c:music_discs"),
		ANTIQUES("antiques", "ak_trade_expansion:antiques"),
		OTHER_RELICS("other_relics", "ak_trade_expansion:relics");

		private final String name;
		private final TagKey<Item> tag;

		Section(String name, String tag) {
			this.name = name;
			this.tag = TagKey.create(Registries.ITEM, Identifier.parse(tag));
		}

		/** Whether {@code stack} belongs to this section (by its tags; OTHER_RELICS: a relic of no other section). */
		boolean holds(ItemStack stack) {
			if (this == ANTIQUES && stack.is(com.akf.tradeexpansion.registry.ModItems.ANCIENT_COIN)) return true;
			if (!stack.is(tag)) return false;
			if (this != OTHER_RELICS) return true;
			for (Section s : values()) {
				if (s != OTHER_RELICS && s.holds(stack)) return false;
			}
			return true;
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
			if (this == ANTIQUES) out.add(BuiltInRegistries.ITEM.getKey(com.akf.tradeexpansion.registry.ModItems.ANCIENT_COIN).toString());
			for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
				Identifier id = BuiltInRegistries.ITEM.getKey(h.value());
				if (!goods.contains(id) && holds(new ItemStack(h.value())) && !out.contains(id.toString())) out.add(id.toString());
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
			if (s.holds(stack) && s.items().contains(id)) return s;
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
		syncFrames(level, market, facility); // v1.46: the new exhibit on the wall
		TradeExpansion.LOGGER.info("{} donated {} to the museum of market #{} ({} {}/{})", player.getPlainTextName(), id, market.id(),
				section.serializedName(), shown, total);
		return true;
	}

	/**
	 * v1.46: reputation gains at {@code market} × this: 1 + {@code adventure.museumFamePerExhibit} × exhibits, at most
	 * 1 + {@code museumFameMax}. 1 without a completed museum.
	 */
	public static double fameMultiplier(Market market) {
		if (market.museum().isEmpty() || !market.hasFacility(FacilityKind.MUSEUM)) return 1.0;
		TradeExpansionConfig.Adventure config = TradeExpansionConfig.get().adventure;
		return 1.0 + com.akf.tradeexpansion.core.AdventureMath.museumFame(market.museum().size(), config.museumFamePerExhibit, config.museumFameMax);
	}

	/**
	 * v1.46: hangs the exhibits in fixed item frames on the inner walls of the museum, one frame each, in the order they
	 * were given, as long as there are free places (eye level first). Frames whose item is no exhibit (any more), shown
	 * twice, or whose wall is gone are taken down (a fixed frame drops nothing). Safe to call again: frames in place stay.
	 */
	public static void syncFrames(ServerLevel level, Market market, Facility facility) {
		if (facility.kind() != FacilityKind.MUSEUM || !facility.complete()) return;
		net.minecraft.world.level.levelgen.structure.BoundingBox box = facility.box();
		if (!level.isLoaded(new BlockPos(box.minX(), box.minY(), box.minZ())) || !level.isLoaded(new BlockPos(box.maxX(), box.maxY(), box.maxZ()))) return;
		Set<String> exhibits = new HashSet<>(market.museum());
		Set<String> framed = new HashSet<>();
		Set<BlockPos> taken = new HashSet<>();
		for (net.minecraft.world.entity.decoration.ItemFrame frame : frames(level, box)) {
			String id = BuiltInRegistries.ITEM.getKey(frame.getItem().getItem()).toString();
			if (!exhibits.contains(id) || framed.contains(id) || !slot(level, box, frame.getPos(), frame.getDirection())) {
				frame.discard();
				continue;
			}
			framed.add(id);
			taken.add(frame.getPos());
		}
		List<Map.Entry<BlockPos, net.minecraft.core.Direction>> slots = slots(level, box, taken);
		int next = 0;
		for (String id : market.museum()) {
			if (framed.contains(id)) continue;
			if (next >= slots.size()) break;
			Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
			if (item == net.minecraft.world.item.Items.AIR) continue;
			Map.Entry<BlockPos, net.minecraft.core.Direction> slot = slots.get(next++);
			net.minecraft.world.entity.decoration.ItemFrame frame = new net.minecraft.world.entity.decoration.ItemFrame(level, slot.getKey(), slot.getValue());
			frame.setItem(new ItemStack(item), false);
			((com.akf.tradeexpansion.mixin.ItemFrameAccessor) frame).tradeExpansion$setFixed(true);
			frame.setPermanentlyInvulnerable(true);
			frame.addTag(FRAME_TAG);
			level.addFreshEntity(frame);
			framed.add(id);
		}
	}

	/** A block of the building above {@code pos} (the light is not yet worked out right after the building is placed). */
	private static boolean roofed(ServerLevel level, net.minecraft.world.level.levelgen.structure.BoundingBox box, BlockPos pos) {
		for (int y = pos.getY() + 1; y <= box.maxY(); y++) {
			if (!level.getBlockState(new BlockPos(pos.getX(), y, pos.getZ())).isAir()) return true;
		}
		return false;
	}

	/** v1.46: takes down the frames of a museum (it was destroyed). */
	public static void removeFrames(ServerLevel level, Facility facility) {
		if (facility.kind() != FacilityKind.MUSEUM || facility.box() == null) return;
		frames(level, facility.box()).forEach(net.minecraft.world.entity.Entity::discard);
	}

	/** The museum's frames in and around {@code box}. */
	public static List<net.minecraft.world.entity.decoration.ItemFrame> frames(ServerLevel level, net.minecraft.world.level.levelgen.structure.BoundingBox box) {
		return level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ItemFrame.class, net.minecraft.world.phys.AABB.of(box).inflate(1),
				f -> f.entityTags().contains(FRAME_TAG));
	}

	/** Free places for a frame: eye level (2 above the floor) first, then one higher; in a stable order. */
	private static List<Map.Entry<BlockPos, net.minecraft.core.Direction>> slots(ServerLevel level, net.minecraft.world.level.levelgen.structure.BoundingBox box, Set<BlockPos> taken) {
		List<Map.Entry<BlockPos, net.minecraft.core.Direction>> out = new ArrayList<>();
		for (int dy = 2; dy <= 3; dy++) {
			int y = box.minY() + dy;
			if (y > box.maxY()) break;
			for (int z = box.minZ() + 1; z < box.maxZ(); z++) {
				for (int x = box.minX() + 1; x < box.maxX(); x++) {
					BlockPos pos = new BlockPos(x, y, z);
					if (taken.contains(pos) || !level.getEntitiesOfClass(net.minecraft.world.entity.decoration.HangingEntity.class,
							new net.minecraft.world.phys.AABB(pos)).isEmpty()) continue; // a frame or painting of a player
					for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
						if (slot(level, box, pos, d)) {
							out.add(Map.entry(pos, d));
							break;
						}
					}
				}
			}
		}
		return out;
	}

	/**
	 * A frame at {@code pos} facing {@code facing} hangs on an inner wall of the museum: the place is empty and under a
	 * roof, and the block behind is a sturdy wall of the building that is no glass (nor a bookshelf or a block entity).
	 */
	public static boolean slot(ServerLevel level, net.minecraft.world.level.levelgen.structure.BoundingBox box, BlockPos pos, net.minecraft.core.Direction facing) {
		if (!facing.getAxis().isHorizontal() || !box.isInside(pos)) return false;
		if (!level.getBlockState(pos).isAir() || !roofed(level, box, pos)) return false;
		BlockPos wall = pos.relative(facing.getOpposite());
		if (!box.isInside(wall)) return false;
		net.minecraft.world.level.block.state.BlockState state = level.getBlockState(wall);
		return state.isFaceSturdy(level, wall, facing) && !state.is(net.minecraft.tags.BlockTags.IMPERMEABLE)
				&& !(state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock) && !state.is(net.minecraft.world.level.block.Blocks.BOOKSHELF);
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
		MutableComponent out = Component.translatable("message.ak_trade_expansion.museum.progress", list);
		double fame = fameMultiplier(market) - 1;
		if (fame > 0) out.append(Component.translatable("message.ak_trade_expansion.museum.fame", Math.round(fame * 100))); // v1.46
		return out.withStyle(ChatFormatting.GRAY);
	}
}
