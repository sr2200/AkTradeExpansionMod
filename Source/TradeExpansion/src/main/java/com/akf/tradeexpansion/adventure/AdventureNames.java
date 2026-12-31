package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.quest.Request;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** AB (v1.35): names and icons of the adventures, shared by the server and the client. */
public final class AdventureNames {
	private AdventureNames() {
	}

	/** The name of a structure ("砂漠のピラミッド"), or its id's path when the language has none. */
	public static Component structure(Identifier structure) {
		return Component.translatableWithFallback("adventure.ak_trade_expansion.structure." + structure.getNamespace() + "." + structure.getPath(), structure.getPath());
	}

	/** v1.69: the name of a dimension ("ネザー"), or its id when the language has none. */
	public static Component dimension(Identifier dimension) {
		return Component.translatableWithFallback("dimension.ak_trade_expansion." + dimension.getNamespace() + "." + dimension.getPath(), dimension.toString());
	}

	/** AB-22 (v2.25): how to get into a resource world without its gate: with an expedition permit (sneaking for the Nether's). */
	public static Component howToEnter(Identifier dimension) {
		return Component.translatable(dimension.getPath().endsWith("nether") ? "message.ak_trade_expansion.expedition.enter.nether"
				: "message.ak_trade_expansion.expedition.enter");
	}

	/** v1.69: the land of sold maps: "120チャンク", with the dimension when it is not the market's. */
	public static Component land(int chunks, Identifier dimension, Identifier marketDimension) {
		return dimension.equals(marketDimension) ? Component.translatable("screen.ak_trade_expansion.board.feat.survey.land", chunks)
				: Component.translatable("screen.ak_trade_expansion.board.feat.survey.land_in", dimension(dimension), chunks);
	}

	/** The item shown for an adventure request: a map (exploration) or a crossbow (bounty). */
	public static Identifier icon(Request.Adventure.Kind kind) {
		return Identifier.withDefaultNamespace(kind == Request.Adventure.Kind.BOUNTY ? "crossbow" : kind == Request.Adventure.Kind.ESCORT ? "lead" : "filled_map");
	}

	/** The item shown for an adventure request: its relic (AB-10), or as {@link #icon(Request.Adventure.Kind)}. */
	public static Identifier icon(Request.Adventure adventure) {
		return adventure.relic().orElseGet(() -> icon(adventure.kind()));
	}

	/** The name of a relic (AB-10): trim templates get their pattern, like the collector's requests. */
	public static Component relic(Identifier item) {
		return CollectorRequests.name(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(item));
	}

	/** What an adventure request asks: "砂漠のピラミッドを調べる" / "略奪者の前哨基地の退治" / "森の洋館から鍛冶型（ヴェックスの装飾）を持ち帰る". */
	public static Component title(Request request) {
		Request.Adventure adventure = request.adventure().orElseThrow();
		Request.Adventure.Kind kind = adventure.kind();
		if (kind == Request.Adventure.Kind.RELIC && adventure.relic().isPresent()) {
			return Component.translatable("screen.ak_trade_expansion.quest.adventure.relic", structure(request.goods()), relic(adventure.relic().get()),
					request.quantity());
		}
		if (kind == Request.Adventure.Kind.ESCORT) return Component.translatable("screen.ak_trade_expansion.quest.adventure.escort"); // AB-17
		if (kind == Request.Adventure.Kind.EXPEDITION && adventure.dimension().isPresent()) { // AB-22
			return Component.translatable("screen.ak_trade_expansion.quest.adventure.expedition", dimension(adventure.dimension().get()), structure(request.goods()));
		}
		return Component.translatable(kind == Request.Adventure.Kind.BOUNTY ? "screen.ak_trade_expansion.quest.adventure.bounty"
				: "screen.ak_trade_expansion.quest.adventure.explore", structure(request.goods()));
	}
}
