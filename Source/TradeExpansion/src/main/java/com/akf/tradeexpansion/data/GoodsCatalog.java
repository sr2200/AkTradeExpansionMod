package com.akf.tradeexpansion.data;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.GoodsOverride;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.trade.InventoryUtil;
import com.akf.tradeexpansion.trade.ItemValuations;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Goods definitions loaded from {@code data/<ns>/ak_trade_expansion/goods/*.json} (design D-2), keyed by goods id
 * (the file id, e.g. {@code ak_trade_expansion:bread}). Replaced on every data pack (re)load.
 */
public final class GoodsCatalog {
	/** As loaded from the data packs. */
	private static Map<Identifier, GoodsDefinition> loaded = Map.of();
	/** {@link #loaded} with the config file's {@code goods} values applied (D-2 / G). */
	private static Map<Identifier, GoodsDefinition> goods = Map.of();
	/** {@code components} decoded with the server registries; filled lazily, cleared on reload. */
	private static final Map<Identifier, DataComponentPatch> PATCHES = new ConcurrentHashMap<>();
	/** Registries of the running server, set on start (components need them to decode). */
	private static volatile HolderLookup.Provider registries;

	private GoodsCatalog() {
	}

	public static GoodsDefinition get(Identifier goodsId) {
		return goods.get(goodsId);
	}

	public static Map<Identifier, GoodsDefinition> all() {
		return goods;
	}

	/** Whether the good was added by the config file (v0.27) rather than a data pack. */
	public static boolean fromConfig(Identifier goodsId) {
		return goods.containsKey(goodsId) && !loaded.containsKey(goodsId);
	}

	/** The data pack's definition without the config file's values, or {@code null}. */
	public static GoodsDefinition loaded(Identifier goodsId) {
		return loaded.get(goodsId);
	}

	static void replace(Map<Identifier, GoodsDefinition> definitions) {
		loaded = Collections.unmodifiableMap(new LinkedHashMap<>(definitions));
		applyOverrides();
		PATCHES.clear();
	}

	/** Re-applies {@code goods} of the config file (on data pack load and on every config change). */
	public static void applyOverrides() {
		Map<String, GoodsOverride> overrides = TradeExpansionConfig.get().goods;
		Map<Identifier, GoodsDefinition> result = new LinkedHashMap<>();
		loaded.forEach((id, def) -> {
			GoodsOverride o = overrides.get(id.toString());
			result.put(id, o == null ? def : def.with(o));
		});
		// v0.27: goods added by the config file (item + base_price, not in the data packs). Unknown items are skipped.
		overrides.forEach((key, o) -> {
			Identifier id = Identifier.tryParse(key);
			Identifier item = o.item().map(Identifier::tryParse).orElse(null);
			if (id == null || result.containsKey(id) || !o.addsGood() || item == null) return;
			if (!BuiltInRegistries.ITEM.containsKey(item)) {
				TradeExpansion.LOGGER.warn("goods.{}: unknown item {}, not added", key, item);
				return;
			}
			result.put(id, GoodsDefinition.fromConfig(item, o));
		});
		goods = Collections.unmodifiableMap(result);
	}

	public static void setRegistries(HolderLookup.Provider provider) {
		registries = provider;
		PATCHES.clear();
	}

	public static DataComponentPatch patch(Identifier goodsId) {
		return registries == null ? DataComponentPatch.EMPTY : patch(goodsId, registries);
	}

	public static InventoryUtil.Match match(Identifier goodsId) {
		GoodsDefinition def = goods.get(goodsId);
		Item item = BuiltInRegistries.ITEM.getValue(def.item());
		return new InventoryUtil.Match(item, patch(goodsId), def.acceptsDamaged() && def.unit() == 1,
				def.unit() == 1 ? ItemValuations.get(goodsId) : null, java.util.List.of()); // S-7
	}

	/** The components a stack of this good must have (D-2); empty for plain goods or when the JSON is invalid. */
	public static DataComponentPatch patch(Identifier goodsId, HolderLookup.Provider provider) {
		GoodsDefinition def = goods.get(goodsId);
		if (def == null || def.components().isEmpty()) return DataComponentPatch.EMPTY;
		return PATCHES.computeIfAbsent(goodsId, id -> {
			JsonElement json = def.components().get().convert(JsonOps.INSTANCE).getValue();
			return DataComponentPatch.CODEC.parse(provider.createSerializationContext(JsonOps.INSTANCE), json)
					.resultOrPartial(error -> TradeExpansion.LOGGER.warn("Goods {}: invalid components: {}", id, error))
					.orElse(DataComponentPatch.EMPTY);
		});
	}
}
