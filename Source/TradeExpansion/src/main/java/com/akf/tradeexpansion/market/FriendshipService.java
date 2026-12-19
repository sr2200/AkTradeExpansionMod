package com.akf.tradeexpansion.market;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ResidentMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.quest.QuestService;
import com.akf.tradeexpansion.quest.Request;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Z-3 (v1.25): friends among the named residents. Sneaking and right-clicking a resident tells its favourite goods and
 * the friendship; holding the favourite gives one (one a day counts). Friends get thanks (coins) on each new level,
 * lower coin prices from the resident, a price bonus at its market and, from level 2, favours to do (requests).
 */
public final class FriendshipService {
	private FriendshipService() {
	}

	private static TradeExpansionConfig.Residents config() {
		return TradeExpansionConfig.get().residents;
	}

	public static boolean enabled() {
		return config().enabled && config().friendship;
	}

	public static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !(entity instanceof Villager villager) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			// The client does not know the residents: a villager with a resident's name is one (the server checks again).
			if (level.isClientSide()) return looksLikeResident(villager) ? InteractionResult.SUCCESS : InteractionResult.PASS;
			return player instanceof ServerPlayer sp ? interact(sp, villager) : InteractionResult.PASS;
		});
	}

	private static boolean looksLikeResident(Villager villager) {
		return villager.getCustomName() != null && villager.getCustomName().getContents() instanceof TranslatableContents t
				&& t.getKey().startsWith("resident.ak_trade_expansion.name.");
	}

	/** Where a resident lives. */
	public record Found(Market market, int index, Resident resident) {
	}

	/** The resident whose villager is {@code entity}, or {@code null}. */
	public static Found find(MarketRegistry registry, UUID entity) {
		for (Market m : registry.all()) {
			List<Resident> residents = m.residents();
			for (int i = 0; i < residents.size(); i++) {
				if (residents.get(i).entity().equals(entity)) return new Found(m, i, residents.get(i));
			}
		}
		return null;
	}

	/** Goods a resident may like: cheap single items without components, in a stable order. */
	private static List<Identifier> favoriteCandidates() {
		List<Identifier> list = new ArrayList<>();
		for (Map.Entry<Identifier, GoodsDefinition> e : GoodsCatalog.all().entrySet()) {
			GoodsDefinition def = e.getValue();
			if (def.unit() == 1 && def.components().isEmpty() && def.basePrice() >= ResidentMath.FAVORITE_MIN_PRICE
					&& def.basePrice() <= ResidentMath.FAVORITE_MAX_PRICE) list.add(e.getKey());
		}
		list.sort(Identifier::compareTo);
		return list;
	}

	/** A favourite for a newcomer, or {@code null} when no goods fit. */
	public static Identifier pickFavorite(Random random) {
		List<Identifier> list = favoriteCandidates();
		return list.isEmpty() ? null : list.get(random.nextInt(list.size()));
	}

	/**
	 * Z-4: the resident's favourite goods without saving it: the one it has, or the one {@link #withFavorite} will choose
	 * (from its id); {@code null} when no goods fit.
	 */
	public static Identifier favoriteOf(Resident r) {
		if (r.favorite().isPresent() && GoodsCatalog.get(r.favorite().get()) != null) return r.favorite().get();
		return pickFavorite(new Random(r.id().getMostSignificantBits() ^ r.id().getLeastSignificantBits()));
	}

	/** The resident's favourite: chosen now (from its id) and kept if it has none yet or it is no longer a good. */
	public static Resident withFavorite(MarketRegistry registry, Found found) {
		Resident r = found.resident();
		if (r.favorite().isPresent() && GoodsCatalog.get(r.favorite().get()) != null) return r;
		Identifier goods = favoriteOf(r);
		if (goods == null) return r;
		Resident updated = r.withFavorite(goods);
		found.market().residents().set(found.index(), updated);
		registry.setDirty();
		return updated;
	}

	/** A player's friendship points with a resident now (faded since they were last updated). */
	public static double points(Resident resident, UUID player, long now) {
		Resident.Bond b = resident.bond(player);
		if (b == null) return 0;
		return ResidentMath.fade(b.points(), Math.max(0, now - b.since()) / (double) PriceModel.TICKS_PER_DAY, config().friendshipHalfLifeDays);
	}

	public static int level(Resident resident, UUID player, long now) {
		return enabled() ? ResidentMath.friendshipLevel(points(resident, player, now)) : 0;
	}

	/** Z-3: the best friendship level {@code player} has with a resident of {@code market}. */
	public static int bestLevel(Market market, UUID player, long now) {
		if (!enabled()) return 0;
		int best = 0;
		for (Resident r : market.residents()) best = Math.max(best, level(r, player, now));
		return best;
	}

	/** Z-3: the price bonus at {@code market} from friendships with its residents (added to the reputation's). */
	public static double stallBonus(Market market, UUID player, long now) {
		return market.residents().isEmpty() ? 0 : bestLevel(market, player, now) * config().stallBonusPerLevel;
	}

	/** Z-3: the multiplier of a resident's own coin prices for {@code player} (1 when it is not a resident). */
	public static double tradeMultiplier(MarketRegistry registry, UUID entity, UUID player, long now) {
		if (!enabled()) return 1.0;
		Found found = find(registry, entity);
		return found == null ? 1.0 : ResidentMath.tradeMultiplier(level(found.resident(), player, now), config().tradeDiscountPerLevel);
	}

	private static Component levelName(int level) {
		return Component.translatable("resident.ak_trade_expansion.friendship." + level);
	}

	private static Component goodsName(Identifier goods) {
		GoodsDefinition def = GoodsCatalog.get(goods);
		return def == null ? Component.literal(goods.toString()) : new ItemStack(BuiltInRegistries.ITEM.getValue(def.item())).getHoverName();
	}

	/** Sneaking right-click on a villager (server). */
	public static InteractionResult interact(ServerPlayer player, Villager villager) {
		if (!enabled()) return InteractionResult.PASS;
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		Found found = find(registry, villager.getUUID());
		if (found == null) return InteractionResult.PASS;
		Resident resident = withFavorite(registry, found);
		long now = MarketClock.now(player.level());
		long today = ResidentService.day(now);
		Component name = ResidentService.name(resident.name());
		double points = points(resident, player.getUUID(), now);
		int level = ResidentMath.friendshipLevel(points);
		ItemStack held = player.getMainHandItem();
		Identifier favorite = resident.favorite().orElse(null);
		Component likes = favorite == null ? Component.literal("-") : goodsName(favorite);
		if (held.isEmpty() || favorite == null) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.friendship.info", name, likes, levelName(level),
					(long) Math.floor(points), level >= ResidentMath.FRIENDSHIP_MAX ? "-" : String.valueOf((long) Math.ceil(ResidentMath.FRIENDSHIP_THRESHOLDS[level])))
					.withStyle(ChatFormatting.AQUA));
			return InteractionResult.SUCCESS;
		}
		if (!isFavorite(held, favorite)) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.friendship.not_favorite", name, held.getHoverName(), likes)
					.withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS;
		}
		Resident.Bond bond = resident.bond(player.getUUID());
		if (bond != null && bond.giftDay() == today) {
			player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.friendship.already", name).withStyle(ChatFormatting.GRAY));
			return InteractionResult.SUCCESS;
		}
		if (!player.getAbilities().instabuild) held.shrink(1);
		double after = points + config().giftPoints;
		int rewarded = bond == null ? 0 : bond.rewarded();
		resident = resident.withBond(new Resident.Bond(player.getUUID(), after, now, today, rewarded));
		found.market().residents().set(found.index(), resident);
		registry.setDirty();
		if (player.level() instanceof ServerLevel level0) {
			level0.sendParticles(ParticleTypes.HEART, villager.getX(), villager.getY() + villager.getBbHeight() + 0.3, villager.getZ(), 3, 0.3, 0.2, 0.3, 0);
		}
		int newLevel = ResidentMath.friendshipLevel(after);
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.friendship.gift", name, likes, levelName(newLevel))
				.withStyle(ChatFormatting.LIGHT_PURPLE));
		TradeExpansion.LOGGER.info("{} gave {} to resident {} of market #{} (friendship {} -> {})", player.getPlainTextName(), favorite,
				resident.name(), found.market().id(), Math.round(points), Math.round(after));
		resident = thank(player, found.market(), registry, resident, newLevel);
		if (newLevel >= 2) askFavour(registry, found.market(), resident, player, today, now);
		return InteractionResult.SUCCESS;
	}

	private static boolean isFavorite(ItemStack held, Identifier favorite) {
		GoodsDefinition def = GoodsCatalog.get(favorite);
		return def != null && BuiltInRegistries.ITEM.getKey(held.getItem()).equals(def.item()) && held.getComponentsPatch().isEmpty();
	}

	/** Coins as thanks for each level reached for the first time. @return the resident with the levels thanked for */
	private static Resident thank(ServerPlayer player, Market market, MarketRegistry registry, Resident resident, int level) {
		Resident.Bond bond = resident.bond(player.getUUID());
		if (bond == null || level <= bond.rewarded()) return resident;
		long coins = 0;
		for (int l = bond.rewarded() + 1; l <= level; l++) coins += ResidentMath.THANKS[Math.min(l, ResidentMath.THANKS.length - 1)];
		Resident updated = resident.withBond(new Resident.Bond(bond.player(), bond.points(), bond.since(), bond.giftDay(), level));
		replace(market, resident, updated);
		registry.setDirty();
		if (coins > 0) Payments.receive(player, coins, false);
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.friendship.level_up", ResidentService.name(resident.name()),
				levelName(level), CoinItem.formatCopper(coins)).withStyle(ChatFormatting.GOLD));
		return updated;
	}

	/** From level 2, now and then (at most every few days) the resident asks a favour: a request for its favourite goods. */
	private static void askFavour(MarketRegistry registry, Market market, Resident resident, ServerPlayer player, long today, long now) {
		if (resident.favorite().isEmpty()) return;
		if (resident.requestDay() != Long.MIN_VALUE && today - resident.requestDay() < ResidentMath.REQUEST_INTERVAL_DAYS) return;
		if (market.requests().stream().anyMatch(r -> r.resident().isPresent() && r.resident().get().id().equals(resident.id()))) return;
		GoodsDefinition def = GoodsCatalog.get(resident.favorite().get());
		if (def == null) return;
		int quantity = Math.max(2, (int) Math.round(def.targetStock() / 2));
		Request request = QuestService.askFavour(registry, market, resident.favorite().get(), quantity, new Request.Asker(resident.id(), resident.name()), now);
		replace(market, resident, resident.withRequestDay(today));
		player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.friendship.favour", ResidentService.name(resident.name()),
				goodsName(resident.favorite().get()), quantity, CoinItem.formatCopper(request.reward())).withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	/** Z-3: a player did a resident's favour (delivered its request): the friendship grows as with a gift. */
	public static void onFavourDone(ServerPlayer player, Market market, Request.Asker asker, long now) {
		if (!enabled()) return;
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		for (Market m : registry.all()) {
			List<Resident> residents = m.residents();
			for (int i = 0; i < residents.size(); i++) {
				Resident r = residents.get(i);
				if (!r.id().equals(asker.id())) continue;
				Resident.Bond bond = r.bond(player.getUUID());
				double after = points(r, player.getUUID(), now) + config().giftPoints;
				r = r.withBond(new Resident.Bond(player.getUUID(), after, now, bond == null ? Long.MIN_VALUE : bond.giftDay(), bond == null ? 0 : bond.rewarded()));
				residents.set(i, r);
				registry.setDirty();
				player.sendSystemMessage(Component.translatable("message.ak_trade_expansion.friendship.favour_done", ResidentService.name(r.name()),
						levelName(ResidentMath.friendshipLevel(after))).withStyle(ChatFormatting.LIGHT_PURPLE));
				thank(player, m, registry, r, ResidentMath.friendshipLevel(after));
				return;
			}
		}
	}

	private static void replace(Market market, Resident old, Resident updated) {
		List<Resident> residents = market.residents();
		for (int i = 0; i < residents.size(); i++) {
			if (residents.get(i).id().equals(old.id())) {
				residents.set(i, updated);
				return;
			}
		}
	}
}
