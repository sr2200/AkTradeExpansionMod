package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.block.ShopShelfBlockEntity;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.currency.CoinType;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.core.ShopMath;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.menu.ShopMenu;
import com.akf.tradeexpansion.network.ShopRequestC2S;
import com.akf.tradeexpansion.network.ShopS2C;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.shop.ShopListing;
import com.akf.tradeexpansion.shop.ShopService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** Server cases of chapter 61 (player shops, design AA). */
final class ServerShopCases {
	private ServerShopCases() {
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("shop_shelf_sales", List.of("61-1", "61-3", "61-4", "61-5", "61-6"),
				"店の棚を市場の中に置くと持ち主になって「村人の客が買いに来ます」が出て、右クリックで店の画面が開き、品を入れると相場の 105% の値段が付いて"
						+ "相場（市場の買値と売値の真ん中）とレベルが画面に送られ、1日たつと ShopMath の見込みどおりの数が売れて品が減り、手数料を引いた売上が貯まり、"
						+ "売れた商品の相場が下がり、相場の 1.5 倍の値段では1日たっても売れず、「相場に合わせる」を ON にすると相場が動いた時に値段が同じ割合で変わり、"
						+ "開き直すと「前に見てから N個売れて」が出て、「受け取る」で売上が財布に入って棚の売上が 0 になること（画面の見た目は見ていない。時間は市場の時計を進めた）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					ServerLevel level = c.level();
					BlockPos pos = stall.east(2);
					ShopShelfBlockEntity shelf = placeShelf(c, player, pos);
					that(shelf.isOwner(player), "the placer does not own the shelf");
					that(c.gotMessage(player, "message.ak_trade_expansion.shop.placed"), "no placed message: %s", c.messages(player));

					ShopMenu menu = open(c, player, pos);
					Identifier goodsId = cheapGood(c, market);
					Item item = c.item(goodsId);
					int count = Math.min(64, new ItemStack(item).getMaxStackSize());
					shelf.container().setItem(0, new ItemStack(item, count));
					c.forget(player);
					menu.broadcastChanges();
					ShopListing listing = shelf.listing(0);
					ShopService.Reference ref = ShopService.reference(c.server(), market, shelf.container().getItem(0));
					that(ref.value() > 0 && ref.listed() && goodsId.equals(ref.goodsId()), "the market price of %s: %s", goodsId, ref);
					that(listing.price == ShopMath.tierPrice(ref.value(), ShopMath.Tier.NORMAL), "the price of new goods: %d (market %.2f)", listing.price, ref.value());
					var views = c.payloads(player, ShopS2C.class);
					that(!views.isEmpty() && views.getLast().inMarket() && views.getLast().entries().getFirst().price() == listing.price
							&& Math.abs(views.getLast().entries().getFirst().reference() - ref.value()) < 1e-6 && views.getLast().level() == market.level(),
							"the screen's view: %s", views);

					// 61-4: a day of customers
					TradeExpansionConfig.Shop config = TradeExpansionConfig.get().shop;
					GoodState state = market.good(goodsId);
					c.registry().addClockOffset(PriceModel.TICKS_PER_DAY);
					MarketUpkeep.touch(level, market);
					ref = ShopService.reference(c.server(), market, shelf.container().getItem(0));
					double pressure = state.pressure();
					double perDay = ShopMath.itemsPerDay(listing.price, ref.value(), config.dailyBudget, ShopMath.levelFactor(market.level()), config.maxPriceRatio);
					int expected = ShopMath.sell(perDay, 1.0, 0, count).items();
					long tillBefore = shelf.till();
					ShopService.update(level, shelf, false);
					int sold = count - shelf.container().getItem(0).getCount();
					that(expected > 0 && sold == expected, "sold %d in a day (expected %d, %.2f a day)", sold, expected, perDay);
					long net = ShopMath.net(sold * listing.price, config.feeRate);
					that(shelf.till() - tillBefore == net && listing.sold == sold, "takings %d (expected %d), sold %d", shelf.till() - tillBefore, net, listing.sold);
					that(state.pressure() > pressure, "the market price did not fall: X %.2f -> %.2f", pressure, state.pressure());

					// 61-4: too dear sells nothing
					long dear = (long) Math.ceil(ref.value() * config.maxPriceRatio) + 1;
					ShopService.handle(player, ShopRequestC2S.setPrice(pos, 0, dear, false));
					that(listing.price == dear && !listing.follow, "the price was not set: %d", listing.price);
					int left = shelf.container().getItem(0).getCount();
					c.registry().addClockOffset(PriceModel.TICKS_PER_DAY);
					ShopService.update(level, shelf, false);
					that(shelf.container().getItem(0).getCount() == left, "a price of %d (market %.2f) still sold", dear, ref.value());

					// 61-5: following the market
					MarketUpkeep.touch(level, market);
					ref = ShopService.reference(c.server(), market, shelf.container().getItem(0));
					long normal = ShopMath.tierPrice(ref.value(), ShopMath.Tier.NORMAL);
					ShopService.handle(player, ShopRequestC2S.setPrice(pos, 0, normal, true));
					that(listing.follow && Math.abs(listing.ratio - normal / ref.value()) < 1e-9, "follow: %s, ratio %.4f", listing.follow, listing.ratio);
					state.setPressure(market.params(goodsId).clampPressure(state.pressure() + 30));
					listing.carry = 0; // nothing sells in the few ticks below
					ShopService.Reference moved = ShopService.reference(c.server(), market, shelf.container().getItem(0));
					c.registry().addClockOffset(10);
					ShopService.update(level, shelf, false);
					ShopService.Reference now = ShopService.reference(c.server(), market, shelf.container().getItem(0));
					that(moved.value() < ref.value() && listing.price == ShopMath.ratioPrice(now.value(), listing.ratio),
							"the followed price: %d (market %.2f -> %.2f, ratio %.4f)", listing.price, ref.value(), now.value(), listing.ratio);

					// 61-6: told on opening, then collecting
					player.closeContainer();
					c.forget(player);
					open(c, player, pos);
					that(c.gotMessage(player, "message.ak_trade_expansion.shop.sold_while_away"), "no sold-while-away message: %s", c.messages(player));
					long balance = c.balance(player);
					long till = shelf.till();
					ShopService.handle(player, ShopRequestC2S.collect(pos));
					that(till > 0 && c.balance(player) == balance + till && shelf.till() == 0, "collecting %d: balance %d -> %d, till %d",
							till, balance, c.balance(player), shelf.till());
					player.closeContainer();
					shelf.container().clearContent();
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
				})));
		cases.add(partial("shop_shelf_owner", List.of("61-2", "61-7", "61-8"),
				"持ち主でない人が右クリックすると「○○の店です」が出て画面が開かず、壊す速さが 0 で、持ち主の画面からの要求でない値段の変更は効かず、"
						+ "棚はホッパーが使う Container ではなく、保存して読み直すと品・値段・売上・持ち主が残り、壊すと品と売上のコインが落ち、"
						+ "設定 shop.enabled を OFF にすると画面は開くが日がたっても売れないこと（ホッパーを実際に置いてはいない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					ServerLevel level = c.level();
					BlockPos pos = stall.west(2);
					ShopShelfBlockEntity shelf = placeShelf(c, player, pos);
					Identifier goodsId = cheapGood(c, market);
					Item item = c.item(goodsId);
					shelf.container().setItem(0, new ItemStack(item, 8));
					ShopService.prepare(level, shelf);
					long price = shelf.listing(0).price;

					// 61-2: another player
					ServerPlayer other = c.player(stall.south(3));
					c.emptyHand(other);
					c.forget(other);
					c.click(other, pos, Direction.SOUTH);
					that(!(other.containerMenu instanceof ShopMenu), "another player opened the shelf");
					that(c.gotMessage(other, "message.ak_trade_expansion.shop.not_owner"), "no not-owner message: %s", c.messages(other));
					float progress = level.getBlockState(pos).getDestroyProgress(other, level, pos);
					that(progress == 0, "another player can break the shelf (%.3f)", progress);
					that(level.getBlockState(pos).getDestroyProgress(player, level, pos) > 0, "the owner cannot break the shelf");
					ShopService.handle(other, ShopRequestC2S.setPrice(pos, 0, 1, false));
					that(shelf.listing(0).price == price, "another player changed the price: %d", shelf.listing(0).price);
					that(!((Object) shelf instanceof Container), "the shelf is a container (hoppers could take the goods)");

					// Saved and read again
					shelf.addTill(1234);
					var tag = shelf.saveWithFullMetadata(level.registryAccess());
					BlockEntity read = BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess());
					that(read instanceof ShopShelfBlockEntity r && r.till() == shelf.till() && r.listing(0).price == price
									&& r.container().getItem(0).getCount() == 8 && player.getUUID().equals(r.owner()),
							"read again: %s", read);

					// 61-8: shops turned off
					c.config(cfg -> cfg.shop.enabled = false);
					c.forget(player);
					ShopMenu menu = open(c, player, pos);
					that(menu != null && c.gotMessage(player, "message.ak_trade_expansion.shop.disabled"), "no disabled message: %s", c.messages(player));
					c.registry().addClockOffset(PriceModel.TICKS_PER_DAY * 3);
					ShopService.update(level, shelf, false);
					that(shelf.container().getItem(0).getCount() == 8, "sold while shops are off: %d left", shelf.container().getItem(0).getCount());
					player.closeContainer();
					c.config(cfg -> cfg.shop.enabled = true);

					// 61-7: breaking drops the goods and the takings
					long till = shelf.till();
					level.destroyBlock(pos, true, player);
					AABB box = new AABB(pos).inflate(2);
					List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, box);
					int goods = drops.stream().filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
					long coins = drops.stream().filter(e -> e.getItem().getItem() instanceof CoinItem)
							.mapToLong(e -> CoinType.valueTable()[((CoinItem) e.getItem().getItem()).type().ordinal()] * e.getItem().getCount()).sum();
					that(goods >= 8 && coins == till, "drops: %d goods, %d copper in coins (till %d)", goods, coins, till);
					drops.forEach(e -> e.discard());
				})));
		return cases;
	}

	/** A plain goods of {@code market} with a low market price (so that a day of customers buys several). */
	static Identifier cheapGood(ServerCtx c, Market market) {
		MarketUpkeep.touch(c.levelOf(market), market);
		Identifier best = null;
		double bestValue = Double.MAX_VALUE;
		for (Identifier id : market.regularGoods()) {
			GoodsDefinition def = GoodsCatalog.get(id);
			if (def == null || def.components().isPresent() || BuiltInRegistries.ITEM.getValue(def.item()) == Items.AIR) continue;
			ShopService.Reference ref = ShopService.reference(c.server(), market, new ItemStack(BuiltInRegistries.ITEM.getValue(def.item())));
			if (!id.equals(ref.goodsId()) || ref.value() < 2 || ref.value() >= bestValue) continue;
			best = id;
			bestValue = ref.value();
		}
		that(best != null && bestValue <= 50, "market #%d has no cheap goods (%s, %.2f)", market.id(), best, bestValue);
		return best;
	}

	/** {@code player} places a shop shelf at {@code pos} as a player would. */
	static ShopShelfBlockEntity placeShelf(ServerCtx c, ServerPlayer player, BlockPos pos) {
		c.emptyHand(player);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModBlocks.SHOP_SHELF.asItem()));
		c.click(player, pos.below(), Direction.UP);
		that(c.level().getBlockEntity(pos) instanceof ShopShelfBlockEntity, "the shop shelf was not placed at %s", pos);
		return (ShopShelfBlockEntity) c.level().getBlockEntity(pos);
	}

	/** Right-clicks the shelf: opens its screen (menu) on the server. */
	static ShopMenu open(ServerCtx c, ServerPlayer player, BlockPos pos) {
		c.emptyHand(player);
		c.click(player, pos, Direction.SOUTH);
		that(player.containerMenu instanceof ShopMenu, "the shop screen did not open");
		return (ShopMenu) player.containerMenu;
	}
}
