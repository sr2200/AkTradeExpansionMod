package com.akf.tradeexpansion.data;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads goods and market profiles from data packs on server start and {@code /reload} (design D-2).
 * Existing markets keep their goods; definitions (prices, tau, ...) take effect immediately.
 */
public final class DataReloadListener {
	private DataReloadListener() {
	}

	public static void init() {
		ResourceLoader loader = ResourceLoader.get(PackType.SERVER_DATA);
		loader.registerReloadListener(TradeExpansion.id("goods"), new Goods());
		loader.registerReloadListener(TradeExpansion.id("market_profiles"), new Profiles());
		loader.addListenerOrdering(TradeExpansion.id("goods"), TradeExpansion.id("market_profiles"));
		loader.registerReloadListener(TradeExpansion.id("market_profile_additions"), new ProfileAdditions()); // S-4
		loader.addListenerOrdering(TradeExpansion.id("market_profiles"), TradeExpansion.id("market_profile_additions"));
		loader.registerReloadListener(TradeExpansion.id("facilities"), new Facilities());
		// O-1 / O-2 (v0.46): goods groups need the goods (unknown ids are dropped), guilds need the groups.
		loader.registerReloadListener(TradeExpansion.id("goods_groups"), new Groups());
		loader.addListenerOrdering(TradeExpansion.id("goods"), TradeExpansion.id("goods_groups"));
		loader.registerReloadListener(TradeExpansion.id("rival_guilds"), new Guilds());
		loader.addListenerOrdering(TradeExpansion.id("goods_groups"), TradeExpansion.id("rival_guilds"));
		loader.registerReloadListener(TradeExpansion.id("rain_goods"), new Rain()); // U (v0.82)
		loader.addListenerOrdering(TradeExpansion.id("goods"), TradeExpansion.id("rain_goods"));
		loader.registerReloadListener(TradeExpansion.id("specialties"), new SpecialtyFiles()); // W-3: the goods and profiles must be loaded
		loader.addListenerOrdering(TradeExpansion.id("market_profile_additions"), TradeExpansion.id("specialties"));
		loader.registerReloadListener(TradeExpansion.id("market_events"), new Events()); // V: the goods and groups must be loaded
		loader.addListenerOrdering(TradeExpansion.id("goods_groups"), TradeExpansion.id("market_events"));
		loader.registerReloadListener(TradeExpansion.id("work_goals"), new Goals()); // AC-5 (v1.52): the goods must be loaded
		loader.addListenerOrdering(TradeExpansion.id("goods"), TradeExpansion.id("work_goals"));
	}

	/** AC-5 (v1.52): the villages' work goals (unknown goods are dropped, a material without item or tag is skipped). */
	private static final class Goals extends SimpleJsonResourceReloadListener<WorkGoals.Definition> {
		Goals() {
			super(WorkGoals.Definition.CODEC, FileToIdConverter.json("ak_trade_expansion/work_goal"));
		}

		@Override
		protected void apply(Map<Identifier, WorkGoals.Definition> loaded, ResourceManager manager, ProfilerFiller profiler) {
			Map<Identifier, WorkGoals.Definition> valid = new LinkedHashMap<>();
			loaded.forEach((id, def) -> {
				List<Identifier> goods = new ArrayList<>();
				for (Identifier g : def.goods()) {
					if (GoodsCatalog.get(g) == null) TradeExpansion.LOGGER.warn("Work goal {}: unknown goods {}, skipped", id, g);
					else if (!goods.contains(g)) goods.add(g);
				}
				List<FacilityDefinition.Wanted> materials = new ArrayList<>();
				for (FacilityDefinition.Wanted w : def.materials()) {
					if (w.item().isEmpty() == w.tag().isEmpty()) {
						TradeExpansion.LOGGER.warn("Work goal {}: each material needs either \"item\" or \"tag\", skipped", id);
					} else if (w.item().isPresent() && !BuiltInRegistries.ITEM.containsKey(w.item().get())) {
						TradeExpansion.LOGGER.warn("Work goal {}: unknown item {}, skipped", id, w.item().get());
					} else {
						materials.add(w);
					}
				}
				java.util.Optional<WorkGoals.Decor> decor = def.decor();
				if (decor.isPresent()) {
					String problem = com.akf.tradeexpansion.development.WorkSiteDecor.problem(decor.get());
					if (problem != null) {
						TradeExpansion.LOGGER.warn("Work goal {}: decor skipped: {}", id, problem);
						decor = java.util.Optional.empty();
					}
				}
				valid.put(id, new WorkGoals.Definition(def.order(), def.icon(), def.trait(), List.copyOf(goods), List.copyOf(materials), def.coins(), decor));
			});
			WorkGoals.replace(valid);
			TradeExpansion.LOGGER.info("Loaded {} work goals", valid.size());
		}
	}

	/** W-3: regional specialties (unknown goods are skipped, unknown profiles only warned about). */
	private static final class SpecialtyFiles extends SimpleJsonResourceReloadListener<Specialties> {
		SpecialtyFiles() {
			super(Specialties.CODEC, FileToIdConverter.json("ak_trade_expansion/specialty"));
		}

		@Override
		protected void apply(Map<Identifier, Specialties> loaded, ResourceManager manager, ProfilerFiller profiler) {
			Map<Identifier, Specialties> valid = new LinkedHashMap<>();
			loaded.keySet().stream().sorted().forEach(id -> {
				Specialties s = loaded.get(id);
				if (GoodsCatalog.get(s.goods()) == null) {
					TradeExpansion.LOGGER.warn("Specialty {}: unknown goods {}, skipped", id, s.goods());
					return;
				}
				s.origins().forEach(p -> {
					if (MarketProfiles.get(p) == null) TradeExpansion.LOGGER.warn("Specialty {}: unknown market profile {}", id, p);
				});
				valid.put(s.goods(), s);
			});
			Specialties.replace(valid);
			TradeExpansion.LOGGER.info("Loaded {} specialties", valid.size());
		}
	}

	/** V: market events (a definition whose multipliers are not on one side of 1 is skipped). */
	private static final class Events extends SimpleJsonResourceReloadListener<MarketEvents.Definition> {
		Events() {
			super(MarketEvents.Definition.CODEC, FileToIdConverter.json("ak_trade_expansion/market_event"));
		}

		@Override
		protected void apply(Map<Identifier, MarketEvents.Definition> loaded, ResourceManager manager, ProfilerFiller profiler) {
			Map<Identifier, MarketEvents.Definition> valid = new LinkedHashMap<>();
			loaded.forEach((id, def) -> {
				if (!def.valid()) {
					TradeExpansion.LOGGER.warn("Market event {}: min_multiplier / max_multiplier must both be below 1 or both above 1 (and min_days <= max_days), skipped", id);
					return;
				}
				def.goods().forEach(g -> {
					if (GoodsCatalog.get(g) == null) TradeExpansion.LOGGER.warn("Market event {}: unknown goods {}", id, g);
				});
				def.groups().forEach(g -> {
					if (GoodsGroups.get(g) == null) TradeExpansion.LOGGER.warn("Market event {}: unknown goods group {}", id, g);
				});
				valid.put(id, def);
			});
			MarketEvents.replace(valid);
			TradeExpansion.LOGGER.info("Loaded {} market events", valid.size());
		}
	}

	/** S-4: additions to the market profiles, applied after the profiles are loaded (files in id order). */
	private static final class ProfileAdditions extends SimpleJsonResourceReloadListener<MarketProfile.Addition> {
		ProfileAdditions() {
			super(MarketProfile.Addition.CODEC, FileToIdConverter.json("ak_trade_expansion/market_profile_addition"));
		}

		@Override
		protected void apply(Map<Identifier, MarketProfile.Addition> loaded, ResourceManager manager, ProfilerFiller profiler) {
			Map<Identifier, MarketProfile> profiles = new LinkedHashMap<>(MarketProfiles.all());
			loaded.keySet().stream().sorted().forEach(id -> {
				MarketProfile.Addition addition = loaded.get(id);
				addition.pools().forEach(pool -> pool.entries().forEach(e -> {
					if (GoodsCatalog.get(e.goods()) == null) TradeExpansion.LOGGER.warn("Market profile addition {}: unknown goods {}", id, e.goods());
				}));
				for (Identifier target : addition.profiles()) {
					MarketProfile profile = profiles.get(target);
					if (profile == null) TradeExpansion.LOGGER.warn("Market profile addition {}: unknown market profile {}, skipped", id, target);
					else profiles.put(target, profile.with(addition));
				}
			});
			MarketProfiles.replace(profiles);
			TradeExpansion.LOGGER.info("Loaded {} market profile additions", loaded.size());
		}
	}

	/** U (v0.82): goods that get cheaper in a rainy spell (all files together). */
	private static final class Rain extends SimpleJsonResourceReloadListener<GoodsGroups.Group> {
		Rain() {
			super(GoodsGroups.Group.CODEC, FileToIdConverter.json("ak_trade_expansion/rain_goods"));
		}

		@Override
		protected void apply(Map<Identifier, GoodsGroups.Group> loaded, ResourceManager manager, ProfilerFiller profiler) {
			java.util.Set<Identifier> goods = new java.util.LinkedHashSet<>();
			loaded.keySet().stream().sorted().forEach(id -> loaded.get(id).goods().forEach(g -> {
				if (GoodsCatalog.get(g) == null) TradeExpansion.LOGGER.warn("Rain goods {}: unknown goods {}, skipped", id, g);
				else goods.add(g);
			}));
			RainGoods.replace(goods);
			TradeExpansion.LOGGER.info("Loaded {} rain goods", goods.size());
		}
	}

	/** O-1: goods groups. */
	private static final class Groups extends SimpleJsonResourceReloadListener<GoodsGroups.Group> {
		Groups() {
			super(GoodsGroups.Group.CODEC, FileToIdConverter.json("ak_trade_expansion/goods_group"));
		}

		@Override
		protected void apply(Map<Identifier, GoodsGroups.Group> loaded, ResourceManager manager, ProfilerFiller profiler) {
			Map<Identifier, GoodsGroups.Group> valid = new LinkedHashMap<>();
			loaded.forEach((id, group) -> {
				List<Identifier> goods = new ArrayList<>();
				for (Identifier g : group.goods()) {
					if (GoodsCatalog.get(g) == null) TradeExpansion.LOGGER.warn("Goods group {}: unknown goods {}, skipped", id, g);
					else if (!goods.contains(g)) goods.add(g);
				}
				valid.put(id, new GoodsGroups.Group(List.copyOf(goods)));
			});
			GoodsGroups.replace(valid);
			TradeExpansion.LOGGER.info("Loaded {} goods groups", valid.size());
		}
	}

	/** O-2: rival guilds. */
	private static final class Guilds extends SimpleJsonResourceReloadListener<RivalGuilds.Guild> {
		Guilds() {
			super(RivalGuilds.Guild.CODEC, FileToIdConverter.json("ak_trade_expansion/rival_guild"));
		}

		@Override
		protected void apply(Map<Identifier, RivalGuilds.Guild> loaded, ResourceManager manager, ProfilerFiller profiler) {
			loaded.forEach((id, guild) -> guild.groups().forEach(g -> {
				if (GoodsGroups.get(g) == null) TradeExpansion.LOGGER.warn("Rival guild {}: unknown goods group {}", id, g);
			}));
			RivalGuilds.replace(loaded);
			TradeExpansion.LOGGER.info("Loaded {} rival guilds", loaded.size());
		}
	}

	/** N-4: facilities of the village development. */
	private static final class Facilities extends SimpleJsonResourceReloadListener<FacilityDefinition> {
		Facilities() {
			super(FacilityDefinition.CODEC, FileToIdConverter.json("ak_trade_expansion/facility"));
		}

		@Override
		protected void apply(Map<Identifier, FacilityDefinition> loaded, ResourceManager manager, ProfilerFiller profiler) {
			loaded.forEach((id, def) -> def.wanted().forEach(w -> {
				if (w.item().isEmpty() == w.tag().isEmpty()) {
					TradeExpansion.LOGGER.warn("Facility {}: each wanted entry needs either \"item\" or \"tag\"", id);
				} else if (w.item().isPresent() && !BuiltInRegistries.ITEM.containsKey(w.item().get())) {
					TradeExpansion.LOGGER.warn("Facility {}: unknown item {}", id, w.item().get());
				}
			}));
			FacilityCatalog.replace(loaded);
			TradeExpansion.LOGGER.info("Loaded {} facilities", FacilityCatalog.all().size());
		}
	}

	private static final class Goods extends SimpleJsonResourceReloadListener<GoodsDefinition> {
		Goods() {
			super(GoodsDefinition.CODEC, FileToIdConverter.json("ak_trade_expansion/goods"));
		}

		@Override
		protected void apply(Map<Identifier, GoodsDefinition> loaded, ResourceManager manager, ProfilerFiller profiler) {
			Map<Identifier, GoodsDefinition> valid = new LinkedHashMap<>();
			TradeExpansionConfig config = TradeExpansionConfig.get();
			loaded.forEach((id, def) -> {
				if (!BuiltInRegistries.ITEM.containsKey(def.item())) {
					TradeExpansion.LOGGER.warn("Goods {}: unknown item {}, skipped", id, def.item());
					return;
				}
				// B-6: warn when tau had to be raised so that a sell-then-buy round trip cannot profit.
				GoodParams raw = def.params(1.0, 1.0, config);
				double tau = def.elasticity().orElse(config.price.defaultElasticity);
				if (def.buy() && def.sell() && raw.elasticity() != tau) {
					TradeExpansion.LOGGER.warn("Goods {}: elasticity {} is exploitable with spread {}, using {}",
							id, tau, raw.spread(), raw.elasticity());
				}
				valid.put(id, def);
			});
			GoodsCatalog.replace(valid);
			TradeExpansion.LOGGER.info("Loaded {} goods", valid.size());
		}
	}

	private static final class Profiles extends SimpleJsonResourceReloadListener<MarketProfile> {
		Profiles() {
			super(MarketProfile.CODEC, FileToIdConverter.json("ak_trade_expansion/market_profile"));
		}

		@Override
		protected void apply(Map<Identifier, MarketProfile> loaded, ResourceManager manager, ProfilerFiller profiler) {
			loaded.forEach((id, profile) -> profile.pools().forEach(pool -> pool.entries().forEach(e -> {
				if (GoodsCatalog.get(e.goods()) == null) {
					TradeExpansion.LOGGER.warn("Market profile {}: unknown goods {}", id, e.goods());
				}
			})));
			MarketProfiles.replace(loaded);
			TradeExpansion.LOGGER.info("Loaded {} market profiles", loaded.size());
		}
	}
}
