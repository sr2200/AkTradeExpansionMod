package com.akf.tradeexpansion.adventure;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.bank.Payments;
import com.akf.tradeexpansion.compat.sparearth.Expeditions;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.AdventureMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.network.QuestResultS2C;
import com.akf.tradeexpansion.network.RecoverC2S;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.trade.TradeResult;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * AB-25 (v1.75): things lost by dying in a resource world of AK Spare Earth. With an expedition insurance in the inventory
 * they never touch the ground: the recovery man keeps them (one insurance is used up). Without, they drop as ever, and for
 * a fee he fetches what still lies there: the dropped things themselves, so nothing is ever there twice.
 */
public final class RecoveryService {
	/** Things shown on the request tab at most. */
	private static final int PREVIEW = 4;
	/** Seconds the chunks may take to load. */
	private static final int SEARCH_SECONDS = 15;
	/** Chunks around the place of the death that are searched. */
	private static final int SEARCH_CHUNKS = 1;

	/** Claims searched for now, and the seconds so far. */
	private static final Map<Long, Integer> SEARCHES = new HashMap<>();
	/** Players who died and were not told about their things yet. */
	private static final Set<UUID> UNTOLD = new HashSet<>();
	/** Things that lay around the player who dies right now before anything was dropped. */
	private static Set<UUID> lyingBefore = Set.of();

	private RecoveryService() {
	}

	private static TradeExpansionConfig.Adventure config() {
		return TradeExpansionConfig.get().adventure;
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SEARCHES.clear();
			UNTOLD.clear();
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> {
			if (!alive && UNTOLD.remove(player.getUUID())) tell(player);
		});
	}

	/** Whether the recovery man works: expeditions are possible and {@code adventure.recovery} is on. */
	public static boolean available() {
		return Expeditions.available() && config().recovery;
	}

	// ---- a death ----

	/**
	 * {@code player} is about to drop everything (not with keepInventory). In a resource world, insured: takes it all, so
	 * that nothing is left to drop.
	 */
	public static void beforeDrop(ServerPlayer player, ServerLevel level) {
		lyingBefore = Set.of();
		if (!available()) return;
		long generation = Expeditions.bridge().generation(level.getServer(), level.dimension());
		if (generation <= 0) return;
		if (!useInsurance(player)) {
			lyingBefore = around(player, level).stream().map(ItemEntity::getUUID).collect(Collectors.toSet());
			return;
		}
		Inventory inventory = player.getInventory();
		List<ItemStack> items = new ArrayList<>();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.removeItemNoUpdate(i);
			if (!stack.isEmpty()) items.add(stack);
		}
		RecoveryData.get(level.getServer()).add(player.getUUID(), level.dimension(), generation, player.blockPosition(),
				true, List.of(), items, 0);
		UNTOLD.add(player.getUUID());
		TradeExpansion.LOGGER.info("The insurance of {} keeps {} stacks lost in {}", player.getPlainTextName(), items.size(), level.dimension().identifier());
	}

	private static List<ItemEntity> around(ServerPlayer player, ServerLevel level) {
		return level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2), ItemEntity::isAlive);
	}

	/** {@code player} just dropped everything: remembers the things lying there. */
	public static void afterDrop(ServerPlayer player, ServerLevel level) {
		if (!available()) return;
		long generation = Expeditions.bridge().generation(level.getServer(), level.dimension());
		if (generation <= 0) return;
		List<ItemEntity> dropped = around(player, level).stream().filter(e -> !lyingBefore.contains(e.getUUID())).toList();
		lyingBefore = Set.of();
		if (dropped.isEmpty()) return;
		List<ItemStack> items = dropped.stream().map(e -> e.getItem().copy()).toList();
		RecoveryData.get(level.getServer()).add(player.getUUID(), level.dimension(), generation, player.blockPosition(), false,
				dropped.stream().map(ItemEntity::getUUID).toList(), items, fee(items));
		UNTOLD.add(player.getUUID());
	}

	/** Uses up one insurance; false without one, or with nothing else to lose. */
	private static boolean useInsurance(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		if (!inventory.hasAnyMatching(stack -> !stack.isEmpty() && (!stack.is(ModItems.EXPEDITION_INSURANCE) || stack.getCount() > 1))) return false;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.is(ModItems.EXPEDITION_INSURANCE)) continue;
			stack.shrink(1);
			return true;
		}
		return false;
	}

	private static void tell(ServerPlayer player) {
		RecoveryData data = RecoveryData.get(player.level().getServer());
		List<RecoveryData.Claim> mine = data.all().stream().filter(c -> c.player().equals(player.getUUID())).toList();
		if (mine.isEmpty()) return;
		RecoveryData.Claim last = mine.getLast();
		player.sendSystemMessage((last.kept() ? Component.translatable("message.ak_trade_expansion.recovery.insured", last.count())
				: Component.translatable("message.ak_trade_expansion.recovery.lost", last.count(), CoinItem.formatCopper(last.fee())))
				.withStyle(last.kept() ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
	}

	/** What fetching {@code items} costs: a base fee and a share of what they are worth (coins and things without a price: nothing). */
	public static long fee(List<ItemStack> items) {
		Map<Identifier, Double> prices = new HashMap<>();
		for (GoodsDefinition def : GoodsCatalog.all().values()) {
			if (def.components().isEmpty()) prices.merge(def.item(), def.basePrice() / Math.max(1, def.unit()), Math::min);
		}
		double value = 0;
		for (ItemStack stack : items) {
			if (stack.getItem() instanceof CoinItem) continue;
			value += prices.getOrDefault(BuiltInRegistries.ITEM.getKey(stack.getItem()), 0.0) * stack.getCount();
		}
		return AdventureMath.recoveryFee(value, config().recoveryBaseFee, config().recoveryFeeRate, config().recoveryMaxFee);
	}

	// ---- once a second ----

	static void tick(MinecraftServer server) {
		RecoveryData data = RecoveryData.get(server);
		SEARCHES.keySet().removeIf(id -> data.all().stream().noneMatch(c -> c.id() == id && !c.kept()));
		Expeditions.Bridge bridge = Expeditions.bridge();
		if (bridge == null) return;
		for (RecoveryData.Claim claim : data.all()) {
			if (claim.kept()) continue;
			long generation = bridge.generation(server, claim.dimension());
			ServerLevel level = server.getLevel(claim.dimension());
			if (generation >= 0 && generation != claim.generation()) {
				data.remove(claim.id());
				message(server, claim, Component.translatable("message.ak_trade_expansion.recovery.gone").withStyle(ChatFormatting.GRAY));
				refresh(server, claim.player());
				continue;
			}
			if (level == null || generation < 0) continue;
			Integer seconds = SEARCHES.get(claim.id());
			if (!entitiesLoaded(level, claim.pos())) {
				if (seconds == null) continue;
				if (seconds >= SEARCH_SECONDS) {
					SEARCHES.remove(claim.id());
					message(server, claim, Component.translatable("message.ak_trade_expansion.recovery.failed").withStyle(ChatFormatting.RED));
					refresh(server, claim.player());
				} else {
					SEARCHES.put(claim.id(), seconds + 1);
					load(level, claim.pos());
				}
				continue;
			}
			List<ItemEntity> there = there(level, claim);
			if (there.isEmpty()) { // picked up, burned, or gone with time
				data.remove(claim.id());
				if (seconds != null) message(server, claim, Component.translatable("message.ak_trade_expansion.recovery.nothing").withStyle(ChatFormatting.YELLOW));
				refresh(server, claim.player());
			} else if (seconds != null) {
				fetch(server, data, claim, there);
			}
		}
	}

	private static List<ItemEntity> there(ServerLevel level, RecoveryData.Claim claim) {
		List<ItemEntity> there = new ArrayList<>();
		for (UUID uuid : claim.entities()) {
			if (level.getEntity(uuid) instanceof ItemEntity e && e.isAlive() && !e.getItem().isEmpty()) there.add(e);
		}
		return there;
	}

	private static boolean entitiesLoaded(ServerLevel level, BlockPos pos) {
		int x = pos.getX() >> 4, z = pos.getZ() >> 4;
		for (int dx = -SEARCH_CHUNKS; dx <= SEARCH_CHUNKS; dx++) {
			for (int dz = -SEARCH_CHUNKS; dz <= SEARCH_CHUNKS; dz++) {
				if (!level.areEntitiesLoaded(ChunkPos.pack(x + dx, z + dz))) return false;
			}
		}
		return true;
	}

	/** Loads the chunks for a while (the ticket ends by itself). */
	private static void load(ServerLevel level, BlockPos pos) {
		level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(pos), SEARCH_CHUNKS + 1);
	}

	/** The things themselves go from the ground to the recovery man. */
	private static void fetch(MinecraftServer server, RecoveryData data, RecoveryData.Claim claim, List<ItemEntity> there) {
		SEARCHES.remove(claim.id());
		List<ItemStack> items = there.stream().map(e -> e.getItem().copy()).toList();
		there.forEach(ItemEntity::discard);
		data.remove(claim.id());
		RecoveryData.Claim kept = data.add(claim.player(), claim.dimension(), claim.generation(), claim.pos(), true, List.of(), items, fee(items));
		message(server, kept, Component.translatable("message.ak_trade_expansion.recovery.fetched", kept.count(), CoinItem.formatCopper(kept.fee()))
				.withStyle(ChatFormatting.GREEN));
		TradeExpansion.LOGGER.info("Fetched {} of {} things {} lost in {}", kept.count(), claim.count(), claim.player(), claim.dimension().identifier());
		refresh(server, claim.player());
	}

	private static void message(MinecraftServer server, RecoveryData.Claim claim, Component text) {
		ServerPlayer player = server.getPlayerList().getPlayer(claim.player());
		if (player != null) player.sendSystemMessage(text);
	}

	/** Sends the screen {@code uuid} has open what is to be fetched now. */
	private static void refresh(MinecraftServer server, UUID uuid) {
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player == null || !(player.containerMenu instanceof MarketMenu menu)) return;
		Market market = MarketRegistry.get(server).get(menu.marketId());
		if (market != null) ServerPlayNetworking.send(player, MarketSnapshotS2C.of(market, player, MarketClock.now(player.level())));
	}

	// ---- the request tab ----

	/** What the row of the request tab shows: the kept things, or else those lying there; {@code null} for no row. */
	public static MarketSnapshotS2C.RecoveryView view(ServerPlayer player) {
		RecoveryData data = RecoveryData.get(player.level().getServer());
		List<RecoveryData.Claim> claims = data.of(player.getUUID(), true); // to be had in any case, also when it was switched off
		boolean kept = !claims.isEmpty();
		if (!kept && available()) claims = data.of(player.getUUID(), false);
		if (claims.isEmpty()) return null;
		return new MarketSnapshotS2C.RecoveryView(kept, claims.stream().anyMatch(c -> SEARCHES.containsKey(c.id())),
				claims.stream().mapToInt(RecoveryData.Claim::count).sum(), claims.stream().mapToLong(RecoveryData.Claim::fee).sum(),
				claims.stream().flatMap(c -> c.items().stream()).limit(PREVIEW).toList());
	}

	/** "Receive" (what he has, for the fee) or "Have it fetched" (paid when received). */
	public static void handle(ServerPlayer player, RecoverC2S request) {
		MinecraftServer server = player.level().getServer();
		Market market = MarketRegistry.get(server).get(request.marketId());
		MarketMenu.Access access = MarketMenu.access(player, request.marketId(), market, request.expectedFee() >= 0);
		if (access != MarketMenu.Access.OK) {
			answer(player, access.result(), 0, 0);
			return;
		}
		RecoveryData data = RecoveryData.get(server);
		MarketSnapshotS2C.RecoveryView view = view(player);
		boolean card = request.useCard() && BankService.hasValidCard(player);
		if (view == null || view.searching()) {
			answer(player, TradeResult.NOT_AVAILABLE, 0, 0);
		} else if (view.fee() != request.expectedFee() || view.kept() != request.kept()) {
			answer(player, TradeResult.PRICE_CHANGED, 0, 0);
		} else if (!Payments.canPay(player, market, view.fee(), card)) {
			answer(player, TradeResult.INSUFFICIENT_FUNDS, 0, 0);
		} else if (view.kept()) {
			List<RecoveryData.Claim> claims = data.of(player.getUUID(), true);
			claims.forEach(c -> data.remove(c.id()));
			Payments.payWhile(player, market, view.fee(), card, () -> {
				for (RecoveryData.Claim claim : claims) {
					for (ItemStack stack : claim.items()) player.getInventory().placeItemBackInInventory(stack.copy(), Prediction.SERVER_ONLY);
				}
			});
			TradeExpansionConfig.logPlay("{} RECOVER {} items @market#{} fee={}{}", player.getPlainTextName(), view.items(), market.id(),
					CoinItem.formatCopper(view.fee()), card ? " (card)" : "");
			answer(player, TradeResult.SUCCESS, view.fee(), view.items());
			BankService.sendAccount(player);
		} else {
			for (RecoveryData.Claim claim : data.of(player.getUUID(), false)) {
				SEARCHES.put(claim.id(), 0);
				ServerLevel level = server.getLevel(claim.dimension());
				if (level != null) load(level, claim.pos());
			}
			answer(player, TradeResult.SUCCESS, 0, 0);
		}
		ServerPlayNetworking.send(player, MarketSnapshotS2C.of(market, player, MarketClock.now(player.level())));
	}

	/** @param count things received (0: he went to look for them) */
	private static void answer(ServerPlayer player, TradeResult result, long fee, int count) {
		ServerPlayNetworking.send(player, new QuestResultS2C(result, QuestResultS2C.Kind.RECOVER, fee, count));
	}
}
