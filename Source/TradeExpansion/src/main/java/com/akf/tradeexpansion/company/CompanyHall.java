package com.akf.tradeexpansion.company;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.adventure.Museum;
import com.akf.tradeexpansion.company.CompanyData.Branch;
import com.akf.tradeexpansion.company.CompanyData.Company;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.development.MerchantCrest;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.mixin.ItemFrameAccessor;
import com.akf.tradeexpansion.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * AF-10 (v2.03): the hall of a company at its headquarters (the building "company_hall"): it raises the day's trade points
 * there, wears the company's crest and shows its records in item frames. Also the statue of a company of the top rank.
 */
public final class CompanyHall {
	/** Tag of the hall's item frames (entity tag, saved with the frame). */
	public static final String FRAME_TAG = "ak_trade_expansion.company_hall";
	/** What stands for a beaten guild in its frame; guilds of data packs get a goat horn. */
	private static final Map<Identifier, Item> TROPHIES = Map.of(
			TradeExpansion.id("blossom"), Items.PEONY, TradeExpansion.id("harvest"), Items.HAY_BLOCK, TradeExpansion.id("hunter"), Items.BOW,
			TradeExpansion.id("iron_hammer"), Items.IRON_PICKAXE, TradeExpansion.id("mason"), Items.BRICKS, TradeExpansion.id("timber"), Items.IRON_AXE,
			TradeExpansion.id("twilight"), Items.BLAZE_ROD, TradeExpansion.id("void"), Items.ENDER_EYE);

	private CompanyHall() {
	}

	private static TradeExpansionConfig.Company config() {
		return TradeExpansionConfig.get().company;
	}

	// ---- building it ----

	/** The player may build (or raise) the hall at {@code market}: a company of the third rank with its headquarters there. */
	public static boolean allowed(MinecraftServer server, UUID player, Market market) {
		Company c = CompanyData.get(server).find(player);
		return config().enabled && c != null && c.rank >= CompanyMath.RANK_HALL && c.headquarters == market.id();
	}

	/** The crest of the player's company. */
	public static Optional<MerchantCrest.Crest> crest(MinecraftServer server, UUID player) {
		Company c = CompanyData.get(server).find(player);
		return c == null ? Optional.empty() : Optional.ofNullable(c.crest);
	}

	public static void completed(ServerLevel level, Market market, Facility facility) {
		if (facility.kind() != FacilityKind.COMPANY_HALL) return;
		syncFrames(level, facility);
		TradeExpansionConfig.logPlay("COMPANY HALL {} @market#{} lv={}", facility.builderName(), market.id(), facility.level());
	}

	// ---- the effect ----

	/** Most trade points a day of the branch at {@code market}. */
	static double dailyPoints(Company c, Market market) {
		double points = config().dailyPoints;
		if (market.id() != c.headquarters || c.rank < CompanyMath.RANK_HALL || FacilityEffects.built(market, FacilityKind.COMPANY_HALL) == null) return points;
		return points * FacilityEffects.raise(market, FacilityKind.COMPANY_HALL, 0, config().hallDailyMultiplier);
	}

	/** R: every second while the owner plays (progress made while the advancements could not see it counts too). */
	static void advancements(MarketRegistry registry, Company c, ServerPlayer player) {
		TradeAdvancements.event(player, TradeAdvancements.COMPANY_RANK, c.rank);
		if (!c.matches.beaten.isEmpty()) {
			TradeAdvancements.event(player, TradeAdvancements.COMPANY_BEATEN, c.matches.beaten.size());
			Set<Identifier> guilds = RivalGuilds.all().keySet();
			if (!guilds.isEmpty() && c.matches.beaten.containsAll(guilds)) TradeAdvancements.event(player, TradeAdvancements.COMPANY_ALL_BEATEN);
		}
		Facility hall = FacilityEffects.built(registry.get(c.headquarters), FacilityKind.COMPANY_HALL);
		if (hall != null && c.owner.equals(hall.builder())) TradeAdvancements.event(player, TradeAdvancements.COMPANY_HALL);
	}

	// ---- the records ----

	/** The company has another crest: also on the halls its owner built. */
	static void changeCrest(MinecraftServer server, Company c) {
		for (Market market : MarketRegistry.get(server).all()) {
			Facility hall = FacilityEffects.built(market, FacilityKind.COMPANY_HALL);
			ServerLevel level = server.getLevel(market.dimension());
			if (hall == null || level == null || !c.owner.equals(hall.builder())) continue;
			hall.setCrest(c.crest);
			MarketRegistry.get(server).setDirty();
			if (loaded(level, hall.box())) MerchantCrest.apply(level, hall);
		}
	}

	/** The records of {@code owner}'s company changed: the frames in the halls its owner built (those not loaded when their sign is used). */
	static void sync(MinecraftServer server, UUID owner) {
		for (Market market : MarketRegistry.get(server).all()) {
			Facility hall = FacilityEffects.built(market, FacilityKind.COMPANY_HALL);
			ServerLevel level = server.getLevel(market.dimension());
			if (hall != null && level != null && owner.equals(hall.builder())) syncFrames(level, hall);
		}
	}

	private static boolean loaded(ServerLevel level, BoundingBox box) {
		return level.hasChunksAt(box.minX(), box.minZ(), box.maxX(), box.maxZ());
	}

	/** One item for each beaten guild, then one for each branch, the headquarters first; their names tell what they are. */
	private static List<ItemStack> records(MinecraftServer server, Company c) {
		List<ItemStack> out = new ArrayList<>();
		if (c == null) return out;
		for (Identifier guild : c.matches.beaten) {
			out.add(named(TROPHIES.getOrDefault(guild, Items.GOAT_HORN),
					Component.translatable("company.ak_trade_expansion.hall.beaten", RivalGuilds.name(guild))));
		}
		MarketRegistry registry = MarketRegistry.get(server);
		List<Branch> branches = new ArrayList<>(c.branches);
		branches.sort(java.util.Comparator.comparing((Branch b) -> b.market != c.headquarters)); // stable: the rest oldest first
		for (Branch b : branches) {
			Market m = registry.get(b.market);
			if (m == null) continue;
			out.add(named(b.market == c.headquarters ? Items.BELL : ModBlocks.MARKET_STALL.asItem(),
					Component.translatable("company.ak_trade_expansion.hall." + (b.market == c.headquarters ? "headquarters" : "branch"), MarketNames.name(m))));
		}
		return out;
	}

	private static ItemStack named(Item item, Component name) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_NAME, name.copy().withStyle(style -> style.withItalic(false)));
		return stack;
	}

	/**
	 * Hangs the records of the builder's company in fixed item frames on the inner walls, as many as there is room for.
	 * Nothing changes when they hang there already.
	 */
	public static void syncFrames(ServerLevel level, Facility facility) {
		if (facility.kind() != FacilityKind.COMPANY_HALL || !facility.complete() || facility.box() == null || !loaded(level, facility.box())) return;
		MinecraftServer server = level.getServer();
		List<ItemStack> records = records(server, facility.builder() == null ? null : CompanyData.get(server).find(facility.builder()));
		List<ItemFrame> frames = frames(level, facility.box());
		List<ItemStack> missing = new ArrayList<>(records);
		boolean same = true;
		for (ItemFrame frame : frames) {
			int at = -1;
			for (int i = 0; i < missing.size() && at < 0; i++) if (ItemStack.isSameItemSameComponents(missing.get(i), frame.getItem())) at = i;
			if (at < 0 || !Museum.slot(level, facility.box(), frame.getPos(), frame.getDirection())) same = false;
			else missing.remove(at);
		}
		List<Map.Entry<BlockPos, Direction>> slots;
		if (same) {
			if (missing.isEmpty()) return;
			slots = Museum.slots(level, facility.box(), new java.util.HashSet<>(frames.stream().map(ItemFrame::getPos).toList()));
		} else {
			frames.forEach(ItemFrame::discard);
			missing = records;
			slots = Museum.slots(level, facility.box(), Set.of());
		}
		for (int i = 0; i < Math.min(slots.size(), missing.size()); i++) {
			ItemFrame frame = new ItemFrame(level, slots.get(i).getKey(), slots.get(i).getValue());
			frame.setItem(missing.get(i), false);
			((ItemFrameAccessor) frame).tradeExpansion$setFixed(true);
			frame.setPermanentlyInvulnerable(true);
			frame.addTag(FRAME_TAG);
			level.addFreshEntity(frame);
		}
	}

	public static void removeFrames(ServerLevel level, Facility facility) {
		if (facility.kind() == FacilityKind.COMPANY_HALL && facility.box() != null) frames(level, facility.box()).forEach(ItemFrame::discard);
	}

	/** The hall's frames in {@code box}. */
	public static List<ItemFrame> frames(ServerLevel level, BoundingBox box) {
		return level.getEntitiesOfClass(ItemFrame.class, AABB.of(box).inflate(1), f -> !f.isRemoved() && f.entityTags().contains(FRAME_TAG));
	}

	/** One line on the builder's company, when the sign is used. */
	public static Optional<Component> record(MinecraftServer server, Facility facility) {
		Company c = facility.builder() == null ? null : CompanyData.get(server).find(facility.builder());
		if (c == null) return Optional.empty();
		MutableComponent rank = Component.translatable("company.ak_trade_expansion.rank." + c.rank);
		return Optional.of(Component.translatable("message.ak_trade_expansion.company.hall.record", c.name, rank, c.matches.beaten.size(),
				RivalGuilds.all().size(), c.branches.size()).withStyle(ChatFormatting.GRAY));
	}

	// ---- the statue ----

	/** The statue as an item, with the company's name and who had it made when. */
	static ItemStack statue(Company c, long day) {
		ItemStack stack = named(ModBlocks.COMPANY_STATUE.asItem(), Component.translatable("company.ak_trade_expansion.statue", c.name));
		stack.set(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("company.ak_trade_expansion.statue.lore", c.ownerName, day).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)))));
		return stack;
	}
}
