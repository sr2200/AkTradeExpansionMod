package com.akf.tradeexpansion.development;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.advancement.TradeAdvancements;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.data.FacilityCatalog;
import com.akf.tradeexpansion.data.FacilityDefinition;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.mixin.StructureTemplateAccessor;
import com.akf.tradeexpansion.notebook.Ledger;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.TagValueInput;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * N-14 (v1.34): the merchant's crest. A player right-clicks the sign of a building they built with a banner: the banners
 * of that building's look become that banner (its colour and patterns), and the buildings they build from then on get it
 * too. The same banner again takes it down. Only a look: no effect.
 */
public final class MerchantCrest {
	/** A banner: its base colour and its patterns. Saved with the building and in the player's ledger. */
	public record Crest(DyeColor base, BannerPatternLayers patterns) {
		public static final Codec<Crest> CODEC = RecordCodecBuilder.create(i -> i.group(
				DyeColor.CODEC.fieldOf("base").forGetter(Crest::base),
				BannerPatternLayers.CODEC.optionalFieldOf("patterns", BannerPatternLayers.EMPTY).forGetter(Crest::patterns)
		).apply(i, Crest::new));

		/** The crest of a banner item, or {@code null} for another item. */
		public static Crest of(ItemStack stack) {
			if (!(stack.getItem() instanceof BannerItem banner)) return null;
			return new Crest(banner.getColor(), stack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY));
		}
	}

	private static final Map<DyeColor, Block> STANDING = new EnumMap<>(DyeColor.class);
	private static final Map<DyeColor, Block> WALL = new EnumMap<>(DyeColor.class);

	private MerchantCrest() {
	}

	private static Block block(DyeColor colour, boolean wall) {
		if (STANDING.isEmpty()) {
			for (Block b : BuiltInRegistries.BLOCK) {
				if (b instanceof WallBannerBlock w) WALL.put(w.getColor(), b);
				else if (b instanceof BannerBlock s) STANDING.put(s.getColor(), b);
			}
		}
		return (wall ? WALL : STANDING).get(colour);
	}

	/** The crest as a banner item. */
	public static ItemStack stack(Crest crest) {
		ItemStack stack = new ItemStack(block(crest.base(), false).asItem());
		if (!crest.patterns().equals(BannerPatternLayers.EMPTY)) stack.set(DataComponents.BANNER_PATTERNS, crest.patterns());
		return stack;
	}

	/**
	 * The sign of {@code facility} was right-clicked with a banner: puts the crest up (or, when it is already this crest,
	 * takes it down). Only the player who built the building may (anyone for a building saved before v1.34, who then
	 * counts as its builder).
	 */
	public static void stamp(ServerPlayer player, ServerLevel level, Market market, Facility facility, ItemStack stack) {
		Crest crest = Crest.of(stack);
		if (crest == null) return;
		Component name = FacilityBuilder.name(facility.kind());
		if (facility.builder() != null && !facility.builder().equals(player.getUUID())) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.crest.not_builder", name, facility.builderName())
					.withStyle(ChatFormatting.YELLOW));
			return;
		}
		if (facility.builder() == null) facility.setBuilder(player.getUUID(), player.getPlainTextName());
		Ledger ledger = Ledger.get(level.getServer());
		Ledger.Book book = ledger.book(player.getUUID());
		boolean down = crest.equals(facility.crest());
		facility.setCrest(down ? null : crest);
		book.setCrest(down ? null : crest);
		ledger.setDirty();
		MarketRegistry.get(level.getServer()).setDirty();
		int banners = facility.complete() ? apply(level, facility) : 0;
		TradeExpansion.LOGGER.info("{} {} the merchant's crest on {} of market #{} ({} banners)", player.getPlainTextName(), down ? "took down" : "put up",
				facility.id(), market.id(), banners);
		if (down) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.crest.removed", name));
			return;
		}
		player.sendSystemMessage(Component.translatable(banners > 0 ? "message.ak_trade_expansion.crest.raised" : "message.ak_trade_expansion.crest.raised_later",
				name, banners).withStyle(ChatFormatting.GREEN));
		TradeAdvancements.event(player, TradeAdvancements.CREST_RAISED);
	}

	/** The building's crest on the banners of its look as it stands now (or their own look when it has none). @return banners changed */
	public static int apply(ServerLevel level, Facility facility) {
		FacilityDefinition def = FacilityCatalog.get(facility.id());
		StructureTemplate template = def == null ? null : FacilityBuilder.template(level.getServer(), def, facility).orElse(null);
		return template == null ? 0 : apply(level, facility, template);
	}

	/**
	 * Puts the building's crest on every place where {@code template} (its look, placed at the building) has a banner and
	 * the world still has one (a banner a player broke is not put back); without a crest, the look's own banner goes back.
	 * Banners a player put elsewhere in the building are left as they are.
	 *
	 * @return banners changed
	 */
	public static int apply(ServerLevel level, Facility facility, StructureTemplate template) {
		List<StructureTemplate.Palette> palettes = ((StructureTemplateAccessor) template).tradeExpansion$palettes();
		if (palettes.isEmpty()) return 0;
		Crest crest = facility.crest();
		StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(facility.rotation());
		int changed = 0;
		for (StructureTemplate.StructureBlockInfo info : palettes.getFirst().blocks()) {
			if (!(info.state().getBlock() instanceof AbstractBannerBlock)) continue;
			BlockPos pos = StructureTemplate.calculateRelativePosition(settings, info.pos()).offset(facility.origin());
			BlockState current = level.getBlockState(pos);
			if (!(current.getBlock() instanceof AbstractBannerBlock)) continue;
			BlockState original = info.state().mirror(settings.getMirror()).rotate(settings.getRotation());
			BlockState want = original;
			if (crest != null) {
				Block b = block(crest.base(), original.getBlock() instanceof WallBannerBlock);
				if (b == null) continue;
				want = b.defaultBlockState();
				if (b instanceof WallBannerBlock) want = want.setValue(WallBannerBlock.FACING, original.getValue(WallBannerBlock.FACING));
				else want = want.setValue(BannerBlock.ROTATION, original.getValue(BannerBlock.ROTATION));
			}
			if (current.equals(want) && level.getBlockEntity(pos) instanceof BannerBlockEntity be
					&& be.getPatterns().equals(crest != null ? crest.patterns() : patternsOf(level, info.nbt()))) {
				continue;
			}
			// a fresh block entity; no neighbour updates (the banner hangs where the look's banner hung)
			int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags | Block.UPDATE_SUPPRESS_DROPS);
			level.setBlock(pos, want, flags);
			BlockEntity be = level.getBlockEntity(pos);
			if (be instanceof BannerBlockEntity banner) {
				if (crest != null) {
					ItemStack stack = new ItemStack(want.getBlock().asItem());
					stack.set(DataComponents.BANNER_PATTERNS, crest.patterns());
					banner.applyComponentsFromItemStack(stack);
				} else if (info.nbt() != null) {
					banner.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), info.nbt()));
				}
				banner.setChanged();
				level.sendBlockUpdated(pos, want, want, Block.UPDATE_ALL);
			}
			changed++;
		}
		return changed;
	}

	private static BannerPatternLayers patternsOf(ServerLevel level, CompoundTag nbt) {
		if (nbt == null) return BannerPatternLayers.EMPTY;
		return TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), nbt)
				.read("patterns", BannerPatternLayers.CODEC).orElse(BannerPatternLayers.EMPTY);
	}
}
