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

	/** The item shown for an adventure request: a map (exploration) or a crossbow (bounty). */
	public static Identifier icon(Request.Adventure.Kind kind) {
		return Identifier.withDefaultNamespace(kind == Request.Adventure.Kind.BOUNTY ? "crossbow" : "filled_map");
	}

	/** What an adventure request asks: "砂漠のピラミッドを調べる" / "略奪者の前哨基地の退治". */
	public static Component title(Request request) {
		Request.Adventure.Kind kind = request.adventure().orElseThrow().kind();
		return Component.translatable(kind == Request.Adventure.Kind.BOUNTY ? "screen.ak_trade_expansion.quest.adventure.bounty"
				: "screen.ak_trade_expansion.quest.adventure.explore", structure(request.goods()));
	}
}
