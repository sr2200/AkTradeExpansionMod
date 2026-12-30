package com.akf.tradeexpansion.development;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.core.FacilityLevelMath;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * The kind of a facility (design N-4): which effect it has. Each market can have one facility of each kind.
 * <p>
 * v0.98 (N-12): kinds are ids, not a fixed list. The 25 kinds of this mod are the constants below (their effects are in the
 * code); other mods and data packs add kinds with a facility definition whose {@code kind} is a namespaced id (e.g.
 * {@code ak_garden:florist}). Their effects come from the definition's {@code bonus} (N-12). A kind is saved by its
 * name: the path for this mod's kinds ({@code park}, as before), the full id for the others.
 * <p>
 * One instance per id ({@link #of}), so kinds can be compared with {@code ==}.
 */
public final class FacilityKind implements StringRepresentable {
	private static final Map<Identifier, FacilityKind> BY_ID = new LinkedHashMap<>();

	/** More request slots (J / J-2). */
	public static final FacilityKind QUEST_HALL = builtIn("quest_hall", 2, Perk.NONE, "quest");
	/** Higher stock cap and faster restocking (B-1). */
	public static final FacilityKind WAREHOUSE = builtIn("warehouse", 2, Perk.NONE, "town");
	/** Beds counted by D-4; villagers arrive when first completed. */
	public static final FacilityKind INN = builtIn("inn", 1, Perk.REPUTATION, "town");
	/** Bank tab regardless of the level, no card fee, higher interest cap (E-7 / E-8). */
	public static final FacilityKind BANK = builtIn("bank", 1, Perk.REPUTATION, "bank");
	/** Leisure (v0.50): more reputation gained at the market (M). */
	public static final FacilityKind FOUNTAIN = builtIn("fountain", 1, Perk.DEVELOPMENT, "town");
	/** Leisure (v0.50): more development points gained by the market (N-2). */
	public static final FacilityKind PARK = builtIn("park", 1, Perk.REPUTATION, "town");
	/** v0.51: prices recover faster at the market (B-3). */
	public static final FacilityKind CLOCK_TOWER = builtIn("clock_tower", 1, Perk.REPUTATION, "town");
	/** v0.51: fewer carrier accidents on trips from / to the market (Q), weaker rival guild pushes (O). */
	public static final FacilityKind WATCHTOWER = builtIn("watchtower", 2, Perk.NONE, "town");
	/** v0.51: the bulletin board reaches farther (I). */
	public static final FacilityKind TAVERN = builtIn("tavern", 1, Perk.REPUTATION, "town");
	/** v0.51: the market deals in more goods (D-4). */
	public static final FacilityKind MARKET_HALL = builtIn("market_hall", 1, Perk.DEVELOPMENT, "town");
	/** v0.51: higher transport request rewards (J-2) and faster carriers (Q) to / from the market; built at the water. */
	public static final FacilityKind HARBOR = builtIn("harbor", 2, Perk.NONE, "town");
	/** v0.51: trends in fashion raise prices more, trends out of fashion lower them less (P). */
	public static final FacilityKind THEATER = builtIn("theater", 1, Perk.REPUTATION, "town");
	/** v0.51: carriers hired here rest less after an accident and quit less often (Q). */
	public static final FacilityKind HOT_SPRING = builtIn("hot_spring", 2, Perk.NONE, "town");
	/** v0.51: every few days a festival day with more reputation and development points. */
	public static final FacilityKind FESTIVAL = builtIn("festival", 2, Perk.NONE, "town");
	/** Mint: copper and iron blocks are minted into more coins than by the recipe, on the exchange tab (E-2). */
	public static final FacilityKind MINT = builtIn("mint", 1, Perk.DEVELOPMENT, "exchange");
	/** v0.79: more trade routes for the market and a stronger link on its routes (C-5). */
	public static final FacilityKind STATION = builtIn("station", 2, Perk.NONE, "town");
	/** v0.79: one more of today's specials, sold without the special surcharge (D-5). */
	public static final FacilityKind APPRAISER = builtIn("appraiser", 1, Perk.REPUTATION, "town");
	/** v0.79: one more shortage slot and more development points for fulfilling one (K / K-2). */
	public static final FacilityKind WHOLESALER = builtIn("wholesaler", 2, Perk.NONE, "town");
	/** v0.79: clerks hired at the market sell faster (their sales move the price less) for a lower wage (Q-2). */
	public static final FacilityKind GUILD_HALL = builtIn("guild_hall", 2, Perk.NONE, "town");
	/** v0.79: reputation with the market fades more slowly (M). */
	public static final FacilityKind CHAPEL = builtIn("chapel", 1, Perk.DEVELOPMENT, "town");
	/** v0.79: the market's other facilities need fewer materials (N-2). */
	public static final FacilityKind TOWN_HALL = builtIn("town_hall", 1, Perk.REPUTATION, "town");
	/** v0.79: villagers near the market charge fewer coins (H). */
	public static final FacilityKind WORKSHOP = builtIn("workshop", 1, Perk.REPUTATION, "town");
	/** v0.79: the trade screen tells how many days shortages, trends and rival campaigns still last (outlook). */
	public static final FacilityKind SCHOOL = builtIn("school", 0, Perk.NONE, "town");
	/** AB-12 (v1.40): relics (pottery sherds, armor trim templates, music discs) can be donated to the market's museum. */
	public static final FacilityKind MUSEUM = builtIn("museum", 0, Perk.NONE, "town");
	/** AF-10 (v2.03): more trade points a day for companies with their headquarters at the market; its sign opens the company page. */
	public static final FacilityKind COMPANY_HALL = builtIn("company_hall", 1, Perk.REPUTATION, "company");

	/** The tabs of the trade screen the sign of another mod's facility can open ({@code MarketScreen} tab keys). */
	public static final List<String> TABS = List.of("town", "quest", "bank", "exchange");

	/** Saved by name: this mod's kinds by their path, other kinds by their full id. */
	public static final Codec<FacilityKind> CODEC = Codec.STRING.comapFlatMap(
			name -> {
				FacilityKind kind = byName(name);
				return kind != null ? DataResult.success(kind) : DataResult.error(() -> "Bad facility kind: " + name);
			},
			FacilityKind::getSerializedName);

	private final Identifier id;
	private final boolean builtIn;
	private volatile int effects;
	private volatile Perk perk;
	private volatile String tab;

	private FacilityKind(Identifier id, boolean builtIn, int effects, Perk perk, String tab) {
		this.id = id;
		this.builtIn = builtIn;
		this.effects = effects;
		this.perk = perk;
		this.tab = tab;
	}

	private static FacilityKind builtIn(String name, int effects, Perk perk, String tab) {
		FacilityKind kind = new FacilityKind(TradeExpansion.id(name), true, effects, perk, tab);
		BY_ID.put(kind.id, kind);
		return kind;
	}

	/**
	 * The kind with {@code id}. A kind of another mod that is not known yet is made with one effect, no side bonus and the
	 * development tab, until its definition is read ({@link #define}).
	 */
	public static synchronized FacilityKind of(Identifier id) {
		Objects.requireNonNull(id, "id");
		return BY_ID.computeIfAbsent(id, k -> new FacilityKind(k, false, 1, Perk.NONE, "town"));
	}

	/**
	 * The kind of a saved name: a bare name is one of this mod's kinds ({@code null} if there is no such kind); a namespaced
	 * id is that kind ({@code null} if it cannot be read).
	 */
	public static FacilityKind byName(String name) {
		if (name == null || name.isEmpty()) return null;
		if (name.indexOf(':') < 0) {
			synchronized (FacilityKind.class) {
				FacilityKind kind = BY_ID.get(TradeExpansion.id(name.toLowerCase(Locale.ROOT)));
				return kind != null && kind.builtIn ? kind : null;
			}
		}
		Identifier id = Identifier.tryParse(name);
		return id == null ? null : of(id);
	}

	/**
	 * N-12: sets what a kind of another mod does at the levels (from its definition, or from the trade screen's data on the
	 * client). This mod's kinds keep their own.
	 */
	public static FacilityKind define(Identifier id, int effects, Perk perk, String tab) {
		FacilityKind kind = of(id);
		if (!kind.builtIn) {
			kind.effects = Math.clamp(effects, 0, 2);
			kind.perk = perk == null ? Perk.NONE : perk;
			kind.tab = TABS.contains(tab) ? tab : "town";
		}
		return kind;
	}

	/** This mod's 25 kinds, in their order. */
	public static List<FacilityKind> builtIns() {
		synchronized (FacilityKind.class) {
			return BY_ID.values().stream().filter(k -> k.builtIn).toList();
		}
	}

	/** Every kind known now (this mod's, then the others in the order they became known). */
	public static synchronized List<FacilityKind> all() {
		return new ArrayList<>(BY_ID.values());
	}

	public Identifier id() {
		return id;
	}

	/** One of this mod's kinds (its effects are in the code). */
	public boolean isBuiltIn() {
		return builtIn;
	}

	/** N-11: a side bonus a direction can add at the market (× {@code 1 + development.upgradePerkBonus} per level above 1). */
	public enum Perk implements StringRepresentable {
		NONE("none"), REPUTATION("reputation"), DEVELOPMENT("development");

		public static final Codec<Perk> CODEC = StringRepresentable.fromEnum(Perk::values);
		private final String name;

		Perk(String name) {
			this.name = name;
		}

		@Override
		public String getSerializedName() {
			return name;
		}
	}

	/**
	 * N-11 (v0.86): how many of its effects grow with the level (0..2); with 2, direction a strengthens the first and b
	 * the second, with 1 direction a strengthens it and b adds {@link #perk()}.
	 */
	public int effects() {
		return effects;
	}

	/** The side bonus of direction b (with 0 effects: a gives more reputation, b more development points). */
	public Perk perk() {
		return perk;
	}

	/** N-11: how direction {@code branch} ({@code a} / {@code b}, empty before level 2) treats effect {@code effect}. */
	public FacilityLevelMath.Role role(String branch, int effect) {
		if (branch == null || branch.isEmpty() || effect >= effects) return FacilityLevelMath.Role.NEUTRAL;
		boolean a = branch.equals("a");
		boolean strong = effect == 0 ? a : !a;
		return strong ? FacilityLevelMath.Role.STRONG : FacilityLevelMath.Role.WEAK;
	}

	/** N-11: the side bonus direction {@code branch} adds, or {@link Perk#NONE}. */
	public Perk perk(String branch) {
		if (branch == null || branch.isEmpty()) return Perk.NONE;
		if (effects == 0) return branch.equals("a") ? Perk.REPUTATION : Perk.DEVELOPMENT;
		return effects == 1 && branch.equals("b") ? perk : Perk.NONE;
	}

	/** The saved name: the path for this mod's kinds, the full id for the others. */
	@Override
	public String getSerializedName() {
		return builtIn ? id.getPath() : id.toString();
	}

	/** Tab of the trade screen the facility's sign opens ({@code MarketScreen} tab keys). */
	public String tab() {
		return tab;
	}

	/** Look of the building's sign (block state {@code kind}): this mod's kinds have their own, the others a common one. */
	public FacilitySignLook signLook() {
		return builtIn ? FacilitySignLook.byName(id.getPath()) : FacilitySignLook.OTHER;
	}

	/** Language key of the name: {@code facility.<namespace>.<path>}; {@code .effect}, {@code .branch.a} and so on follow it. */
	public String translationKey() {
		return "facility." + id.getNamespace() + "." + id.getPath();
	}

	/** {@link #translationKey()} of a saved name (the trade screen gets kinds by name). */
	public static String translationKey(String name) {
		Identifier id = name.indexOf(':') < 0 ? TradeExpansion.id(name) : Identifier.tryParse(name);
		return id == null ? "facility.ak_trade_expansion.unknown" : "facility." + id.getNamespace() + "." + id.getPath();
	}

	@Override
	public String toString() {
		return getSerializedName();
	}
}
