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
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.menu.ShopBuyMenu;
import com.akf.tradeexpansion.notebook.Ledger;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.menu.ShopMenu;
import com.akf.tradeexpansion.network.BankRequestC2S;
import com.akf.tradeexpansion.network.ShopBuyC2S;
import com.akf.tradeexpansion.network.ShopBuyS2C;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.GameType;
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
					// The market price at rest (X 0, where it recovers to): it hardly moves during the day below. A price moved
					// by earlier cases came back during the day, and a cheap good's whole-coin price could end up past
					// maxPriceRatio of it and sell nothing (it failed now and then).
					market.good(goodsId).setPressure(0);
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
					that(expected > 0 && sold == expected, "sold %d %s in a day (expected %d, %.2f a day; %dc, market %.2f)", sold, goodsId, expected, perDay,
							listing.price, ref.value());
					long net = ShopMath.net(sold * listing.price, config.feeRate);
					that(shelf.till() - tillBefore == net && listing.sold == sold, "takings %d (expected %d), sold %d", shelf.till() - tillBefore, net, listing.sold);
					that(state.pressure() > pressure, "the market price did not fall: X %.2f -> %.2f", pressure, state.pressure());

					// 61-4: too dear sells nothing
					// Twice the limit: the market price recovers during the day (a cheap good's limit is only a coin or two above it).
					long dear = (long) Math.ceil(ref.value() * config.maxPriceRatio * 2) + 1;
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
				"持ち主でない人が右クリックすると品を入れる画面ではなく買う画面が開き、壊す速さが 0 で、持ち主の画面からの要求でない値段の変更は効かず、"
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
					that(other.containerMenu instanceof ShopBuyMenu, "another player did not get the buy screen: %s", other.containerMenu);
					other.closeContainer();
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
					// Shift-click: to the player and back, nothing lost or doubled.
					int carried = player.getInventory().countItem(item);
					menu.quickMoveStack(player, 0);
					that(shelf.container().getItem(0).isEmpty() && player.getInventory().countItem(item) == carried + 8,
							"shift-click from the shelf: %d in the inventory (%d before)", player.getInventory().countItem(item), carried);
					for (int i = ShopShelfBlockEntity.SLOTS; i < menu.slots.size() && shelf.container().getItem(0).isEmpty(); i++) {
						if (menu.getSlot(i).getItem().is(item)) menu.quickMoveStack(player, i);
					}
					int moved = shelf.container().getItem(0).getCount();
					that(moved >= 8 && player.getInventory().countItem(item) == carried + 8 - moved,
							"shift-click to the shelf: %d on it, %d in the inventory", moved, player.getInventory().countItem(item));
					shelf.container().getItem(0).setCount(8);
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
		cases.add(partial("shop_shelf_buy", List.of("61-10", "61-11", "61-12"),
				"持ち主でない人が右クリックすると買う画面が開いて値段と在庫が送られ、1個・まとめて（あるだけ）・数を入れて買え、"
						+ "現金なら所持金から、カードなら口座からカード手数料込みで払い、品が持ち物に入って棚から減り、持ち主の売上に手数料 5% を引いた額が入って"
						+ "持ち主に「○○が…買いました」が出て、市場の相場は動かないこと。在庫より多い・値段や品が変わった・お金が足りない・カードが無い・持ち物がいっぱい・"
						+ "クリエイティブは断られて何も変わらないこと（画面の見た目は見ていない）",
				ctx -> {
					ctx.config(cfg -> cfg.bank.minMarketLevel = 1);
					ServerCases.withMarket(ctx, (c, player, market, stall) -> {
						ServerLevel level = c.level();
						BlockPos pos = stall.north(2);
						ShopShelfBlockEntity shelf = placeShelf(c, player, pos);
						Identifier goodsId = cheapGood(c, market);
						Item item = c.item(goodsId);
						int max = new ItemStack(item).getMaxStackSize();
						that(max >= 8, "the cheap goods %s do not stack", goodsId);
						shelf.container().setItem(0, new ItemStack(item, max));
						ShopService.prepare(level, shelf);
						ShopListing listing = shelf.listing(0);
						long price = listing.price;
						GoodState state = market.good(goodsId);
						TradeExpansionConfig.Shop config = TradeExpansionConfig.get().shop;

						// A buyer with money and a card
						ServerPlayer other = c.player(stall.south(3));
						c.openStall(other, stall);
						c.giveMoney(other, 20_000);
						BankService.handle(other, new BankRequestC2S(market.id(), BankRequestC2S.Action.DEPOSIT, 10_000));
						BankService.handle(other, new BankRequestC2S(market.id(), BankRequestC2S.Action.ISSUE_CARD, 0));
						that(BankService.hasValidCard(other), "the buyer has no card");
						other.closeContainer();

						// 61-10: the buy screen and its view
						c.emptyHand(other);
						c.forget(other);
						c.click(other, pos, Direction.SOUTH);
						that(other.containerMenu instanceof ShopBuyMenu, "the buy screen did not open: %s", other.containerMenu);
						ShopBuyMenu menu = (ShopBuyMenu) other.containerMenu;
						menu.broadcastChanges();
						var views = c.payloads(other, ShopBuyS2C.class);
						that(!views.isEmpty() && views.getLast().offers().size() == 1 && views.getLast().offers().getFirst().price() == price
										&& views.getLast().offers().getFirst().stack().getCount() == max && views.getLast().card(),
								"the buy screen's view: %s", views);

						// 61-11: one in cash
						Identifier itemId = BuiltInRegistries.ITEM.getKey(item);
						double pressure = state.pressure();
						long money = c.balance(other);
						long till = shelf.till();
						c.forget(player);
						ShopService.buy(other, new ShopBuyC2S(pos, 0, itemId, 1, price, false));
						that(lastOk(c, other), "buying one: %s", lastMessage(c, other));
						that(c.balance(other) == money - price && c.count(other, item) == 1 && shelf.container().getItem(0).getCount() == max - 1,
								"after buying one: money %d -> %d, %d in the inventory, %d on the shelf", money, c.balance(other), c.count(other, item),
								shelf.container().getItem(0).getCount());
						that(shelf.till() - till == ShopMath.net(price, config.feeRate) && listing.sold == 1, "takings +%d (price %d), sold %d",
								shelf.till() - till, price, listing.sold);
						that(c.gotMessage(player, "message.ak_trade_expansion.shop.bought_by"), "the owner was not told: %s", c.messages(player));
						that(state.pressure() == pressure, "the market price moved: X %.4f -> %.4f", pressure, state.pressure());

						// 61-11: several by card (the bank pays with the card fee)
						long bank = BankService.accounts(other).balance(other.getUUID());
						money = c.balance(other);
						ShopService.buy(other, new ShopBuyC2S(pos, 0, itemId, 3, price, true));
						that(lastOk(c, other), "buying three by card: %s", lastMessage(c, other));
						long charge = BankService.cardCharge(market, 3 * price);
						that(BankService.accounts(other).balance(other.getUUID()) == bank - charge && c.balance(other) == money && c.count(other, item) == 4,
								"by card: bank %d -> %d (charge %d), money %d -> %d, %d in the inventory", bank,
								BankService.accounts(other).balance(other.getUUID()), charge, money, c.balance(other), c.count(other, item));

						// 61-12: refused, nothing changes
						int stock = shelf.container().getItem(0).getCount();
						refused(c, other, new ShopBuyC2S(pos, 0, itemId, stock + 1, price, false), TradeResult.INSUFFICIENT_STOCK);
						refused(c, other, new ShopBuyC2S(pos, 0, itemId, 1, price + 1, false), TradeResult.PRICE_CHANGED);
						refused(c, other, new ShopBuyC2S(pos, 0, BuiltInRegistries.ITEM.getKey(Items.STONE), 1, price, false), TradeResult.PRICE_CHANGED);
						long all = c.balance(other);
						WalletService.pay(other, all);
						refused(c, other, new ShopBuyC2S(pos, 0, itemId, 1, price, false), TradeResult.INSUFFICIENT_FUNDS);
						c.giveMoney(other, all);
						other.setGameMode(GameType.CREATIVE);
						refused(c, other, new ShopBuyC2S(pos, 0, itemId, 1, price, false), TradeResult.CREATIVE_NOT_ALLOWED);
						other.setGameMode(GameType.SURVIVAL);
						Inventory inv = other.getInventory();
						for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
							ItemStack s = inv.getItem(i);
							if (s.isEmpty() || s.is(item)) inv.setItem(i, new ItemStack(Items.STONE, 64));
						}
						refused(c, other, new ShopBuyC2S(pos, 0, itemId, 1, price, true), TradeResult.INVENTORY_FULL);
						for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
							if (inv.getItem(i).is(Items.STONE) || inv.getItem(i).is(ModItems.BANK_CARD)) inv.setItem(i, ItemStack.EMPTY);
						}
						refused(c, other, new ShopBuyC2S(pos, 0, itemId, 1, price, true), TradeResult.CARD_INVALID);

						// 61-11: "buy a stack" takes all there is when fewer than a stack
						stock = shelf.container().getItem(0).getCount();
						c.giveMoney(other, stock * price);
						ShopService.buy(other, new ShopBuyC2S(pos, 0, itemId, stock, price, false));
						that(lastOk(c, other) && shelf.container().getItem(0).isEmpty(), "buying all %d: %s", stock, lastMessage(c, other));
						menu.broadcastChanges();
						that(c.payloads(other, ShopBuyS2C.class).getLast().offers().isEmpty(), "the sold-out slot is still offered");
						other.closeContainer();
						level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
					});
				}));
		cases.add(partial("shop_records", List.of("61-14", "61-15"),
				"村人の客に売れると、持ち主の帳簿の今日の売上・品ごとの行（商品の ID）と商人の位の取引高が手数料を引いた額だけ増え、店の売上の合計が増えて進捗「いらっしゃいませ」が付き、"
						+ "ほかのプレイヤーが買うと帳簿に入って進捗「お客さまは旅の商人」が付き、市場の商品でない品は品の ID で帳簿に入り、店の売上の合計が 10,000c になると進捗「商売繁盛」が付くこと"
						+ "（手帳の画面・日報の文は見ていない）",
				ctx -> ServerCases.withMarket(ctx, (c, player, market, stall) -> {
					ServerLevel level = c.level();
					BlockPos pos = stall.east(3);
					ShopShelfBlockEntity shelf = placeShelf(c, player, pos);
					Identifier goodsId = cheapGood(c, market);
					Item item = c.item(goodsId);
					// A price moved by the cases before would make the shelf's (market) price too dear to sell within a day.
					market.good(goodsId).setPressure(0);
					shelf.container().setItem(0, new ItemStack(item, new ItemStack(item).getMaxStackSize()));
					ShopService.prepare(level, shelf);
					Ledger.Book book = Ledger.get(c.server()).book(player.getUUID());
					long volume = book.volume(), takings = book.shopTakings(), till = shelf.till();

					// 61-14: a day of villager customers
					c.registry().addClockOffset(PriceModel.TICKS_PER_DAY);
					ShopService.update(level, shelf, false);
					long net = shelf.till() - till;
					that(net > 0, "no %s sold in a day (%dc, market %.2f)", goodsId, shelf.listing(0).price,
							ShopService.reference(c.server(), market, new ItemStack(item)).value());
					that(book.volume() - volume == net && book.shopTakings() - takings == net, "volume +%d, shop takings +%d (takings %d)",
							book.volume() - volume, book.shopTakings() - takings, net);
					var day = book.days().getLast();
					that(day.goods().stream().anyMatch(g -> g.goods().equals(goodsId.toString()) && g.sales() >= net), "the day's goods: %s", day.goods());
					ServerAdvancementCases.done(c, player, "shopkeeper", "after a sale from the shop");

					// 61-15: another player buys
					ServerPlayer other = c.player(stall.south(3));
					c.giveMoney(other, 10_000);
					c.emptyHand(other);
					c.click(other, pos, Direction.SOUTH);
					long price = shelf.listing(0).price;
					volume = book.volume();
					ShopService.buy(other, new ShopBuyC2S(pos, 0, BuiltInRegistries.ITEM.getKey(item), 2, price, false));
					that(lastOk(c, other), "buying two: %s", lastMessage(c, other));
					that(book.shopCustomerItems() == 2 && book.volume() - volume == ShopMath.net(2 * price, TradeExpansionConfig.get().shop.feeRate),
							"after another player bought two: %d items, volume +%d", book.shopCustomerItems(), book.volume() - volume);
					ServerAdvancementCases.done(c, player, "shop_customer", "after another player bought");
					other.closeContainer();

					// 61-15: goods that are not the market's are kept under the item; 10,000c in total
					LedgerService.onShopSale(c.server(), player.getUUID(), BuiltInRegistries.ITEM.getKey(Items.DIAMOND_SWORD), 1, 10_000, false);
					that(book.days().getLast().goods().stream().anyMatch(g -> g.goods().equals("minecraft:diamond_sword")), "the item is not in the day's goods");
					that(book.shopTakings() >= 10_000, "shop takings %d", book.shopTakings());
					ServerAdvancementCases.done(c, player, "thriving_shop", "after 10,000c of shop takings");
					shelf.container().clearContent();
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
				})));
		return cases;
	}

	/** The last purchase answered to {@code player} went through. */
	private static boolean lastOk(ServerCtx c, ServerPlayer player) {
		var views = c.payloads(player, ShopBuyS2C.class);
		return !views.isEmpty() && views.getLast().ok();
	}

	private static String lastMessage(ServerCtx c, ServerPlayer player) {
		var views = c.payloads(player, ShopBuyS2C.class);
		return views.isEmpty() ? "(no answer)" : views.getLast().message().getString();
	}

	/** {@code request} is refused with {@code result} and changes nothing. */
	private static void refused(ServerCtx c, ServerPlayer player, ShopBuyC2S request, TradeResult result) {
		ShopShelfBlockEntity shelf = (ShopShelfBlockEntity) c.level().getBlockEntity(request.pos());
		String before = c.fingerprint(player) + " stock=" + shelf.container().getItem(request.slot()).getCount() + " till=" + shelf.till();
		c.forget(player);
		ShopService.buy(player, request);
		var views = c.payloads(player, ShopBuyS2C.class);
		that(!views.isEmpty() && !views.getLast().ok() && views.getLast().message().getContents() instanceof TranslatableContents t
				&& t.getKey().equals(result.translationKey()), "expected %s, got %s", result, lastMessage(c, player));
		String after = c.fingerprint(player) + " stock=" + shelf.container().getItem(request.slot()).getCount() + " till=" + shelf.till();
		that(before.equals(after), "a refused purchase (%s) changed something:%n%s%n%s", result, before, after);
	}

	/** A plain goods of {@code market} with a low market price (so that a day of customers buys several). */
	static Identifier cheapGood(ServerCtx c, Market market) {
		MarketUpkeep.touch(c.levelOf(market), market);
		// A good that is dear only for now (a shortage, a trend) could fall back during the day the cases let pass, below
		// what its shelf price can sell for (shop.maxPriceRatio): it sold nothing now and then.
		market.clearShortages();
		market.trends().clear();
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
