package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankAccounts;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.SpecialtyPrices;
import com.akf.tradeexpansion.network.NotebookS2C;
import com.akf.tradeexpansion.notebook.Encyclopedia;
import com.akf.tradeexpansion.notebook.Ledger;
import com.akf.tradeexpansion.notebook.LedgerService;
import com.akf.tradeexpansion.notebook.MerchantRanks;
import com.akf.tradeexpansion.registry.ModItems;
import com.akf.tradeexpansion.staff.StaffRequests;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;

/** Server cases of chapter 52 (specialties, W-3), 53 (the encyclopedia, W-2) and 54 (the merchant's rank, W-1). */
final class ServerMerchantCases {
	private static final Identifier SPICE = TradeExpansion.id("spice");
	private static final Identifier DESERT = TradeExpansion.id("desert_village");

	private ServerMerchantCases() {
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		specialties(cases);
		encyclopediaAndRank(cases);
		return cases;
	}

	// ---- 52. specialties

	private static void specialties(List<ServerCase> cases) {
		cases.add(partial("specialty", List.of("52-2", "52-3", "52-4"),
				"2つの市場（1,000ブロック）のAを砂漠の村にすると、どちらの市場にも香辛料が並び、Aでは在庫があって買え、Bは在庫を持たず（目標在庫と入荷が0）買えず、"
						+ "Bの基準値段がAからの距離の分（1,000ブロックで約1.3倍）高く、Bで香辛料を売るとお金が増えて図鑑に記録され、売った分をBで買い戻せず、"
						+ "設定 merchant.specialtyBonusPer1000 を 0 にするとBの倍率が1になること（Aの種類は試験のために書き換えた）",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0, 1000}, (c, player, m) -> {
					Market a = m.get(0), b = m.get(1);
					Identifier profileA = a.profileId();
					try {
						a.setProfileId(DESERT);
						SpecialtyPrices.invalidate();
						that(a.good(SPICE) != null && b.good(SPICE) != null, "the spices are not at both markets: A %s, B %s", a.good(SPICE), b.good(SPICE));
						GoodParams pa = a.params(SPICE), pb = b.params(SPICE);
						that(pa.targetStock() > 0 && pa.restockPerDay() > 0, "the origin does not stock the spices: %s", pa);
						that(pb.targetStock() == 0 && pb.restockPerDay() == 0, "the other market stocks the spices: %s", pb);
						// 52-3: the price rises with the distance from the origin
						double dx = a.center().getX() - b.center().getX(), dz = a.center().getZ() - b.center().getZ();
						double distance = Math.sqrt(dx * dx + dz * dz);
						double expected = Math.min(2.0, 1 + 0.3 * distance / 1000);
						double multiplier = SpecialtyPrices.multiplier(b, SPICE);
						that(Math.abs(multiplier - expected) < 1e-6 && multiplier > 1.2, "multiplier at B %.4f, expected %.4f (%.0f blocks)", multiplier, expected, distance);
						that(SpecialtyPrices.multiplier(a, SPICE) == 1.0, "the origin's multiplier is not 1");
						Identifier profileB = b.profileId();
						b.setProfileId(DESERT);
						SpecialtyPrices.invalidate();
						double asOrigin = b.params(SPICE).basePrice();
						b.setProfileId(profileB);
						SpecialtyPrices.invalidate();
						double far = b.params(SPICE).basePrice();
						that(Math.abs(far / asOrigin - multiplier) < 1e-6, "B's base price %.3f is not %.3f x %.4f", far, asOrigin, multiplier);

						// 52-2: bought at the origin only
						a.good(SPICE).setStock(16);
						c.emptyInventory(player);
						c.giveMoney(player, 10_000);
						c.trade(player, a, SPICE, true, 2);
						that(count(player) == 2, "could not buy spices at the origin: %d", count(player));
						ServerChapterCases.openAt(c, player, m, 1);
						b.good(SPICE).setStock(0);
						c.trade(player, b, SPICE, true, 1);
						that(count(player) == 2 && b.good(SPICE).stock() < 1, "bought spices at the other market: %d", count(player));

						// 52-4: sold at the other market, and recorded in the encyclopedia
						long before = ServerChapterCases.walletBalance(player);
						long total = c.trade(player, b, SPICE, false, 2);
						that(count(player) == 0 && ServerChapterCases.walletBalance(player) == before + total && total > 0,
								"selling the spices at B: %d left, wallet %d -> %d (expected +%d)", count(player), before,
								ServerChapterCases.walletBalance(player), total);
						Ledger.Book book = Ledger.get(c.server()).find(player.getUUID());
						that(book != null && book.seen().contains(SPICE), "the spices are not in the encyclopedia");
						// 52-2: what was sold at B is not sold back (B only buys the spices; not in its buy list)
						c.trade(player, b, SPICE, true, 1);
						that(count(player) == 0 && b.good(SPICE).stock() >= 1, "bought back the spices sold at B: %d", count(player));
						that(!b.sells(SPICE, GoodsCatalog.get(SPICE)) && a.sells(SPICE, GoodsCatalog.get(SPICE)),
								"B sells the spices or A does not");

						c.config(cfg -> cfg.merchant.specialtyBonusPer1000 = 0);
						that(SpecialtyPrices.multiplier(b, SPICE) == 1.0, "with specialtyBonusPer1000 = 0 the multiplier is %s", SpecialtyPrices.multiplier(b, SPICE));
						c.config(cfg -> cfg.merchant.specialtyBonusPer1000 = new TradeExpansionConfig.Merchant().specialtyBonusPer1000);
					} finally {
						a.setProfileId(profileA);
						SpecialtyPrices.invalidate();
					}
				})));
	}

	private static int count(ServerPlayer player) {
		return player.getInventory().countItem(ModItems.SPICE);
	}

	// ---- 53. the encyclopedia, 54. the merchant's rank

	private static void encyclopediaAndRank(List<ServerCase> cases) {
		cases.add(partial("encyclopedia_and_rank", List.of("53-1", "53-2", "53-4", "53-5", "54-1", "54-2", "54-3", "54-5", "54-6"),
				"新しいプレイヤーが品を1つ買うと図鑑に記録されてチャットに「図鑑に記録」が出て、同じ品をもう一度買っても出ず、手帳のデータの図鑑でその品が記録済み、「古銭・骨董品」の分類に古い金貨と骨董品12種だけがあって見つかる遺跡のヒントが付き、"
						+ "取引高・市場・図鑑を行商人の条件ちょうどにして依頼を1つ納めると位が「行商人」に上がってチャットに出て、荷箱の報酬が1割増え、"
						+ "商人で雇い人の上限が1人増え、豪商で納品依頼の報酬が1割増え、大商人で利息の上限が1.5倍になり、条件を0に戻しても位が下がらず、"
						+ "帳簿を書き出して読み直しても位・取引高・依頼・市場・図鑑が残り、v1.08 の帳簿（図鑑と取引高がない）を読むと、持っている品と日ごとの記録から図鑑と取引高が始まり、"
						+ "merchant.ranks を OFF にすると位が0として扱われて特典がなくなること（条件の数字は試験のために帳簿を書き換えた）",
				ctx -> ServerChapterCases.markets(ctx, new int[] {0, 600}, (c, player, m) -> {
					Market a = m.get(0), b = m.get(1);
					var server = c.server();
					UUID me = player.getUUID();
					Ledger ledger = Ledger.get(server);
					that(ledger.find(me) == null || ledger.find(me).seen().isEmpty(), "a new player already has goods in the encyclopedia");
					Identifier good = c.tradableGood(a, 2, 0);
					c.giveMoney(player, 100_000);

					// 53-1: a goods traded is recorded once
					c.forget(player);
					long total = c.trade(player, a, good, true, 1);
					Ledger.Book book = ledger.find(me);
					that(book != null && book.seen().contains(good) && Encyclopedia.count(book) == 1, "after the first trade: %s", book == null ? null : book.seen());
					that(c.gotMessage(player, "message.ak_trade_expansion.encyclopedia.recorded"), "no message about the encyclopedia");
					that(book.volume() == total && book.marketCount() == 1, "volume %d (expected %d), markets %d", book.volume(), total, book.marketCount());
					c.forget(player);
					c.trade(player, a, good, true, 1);
					that(!c.gotMessage(player, "message.ak_trade_expansion.encyclopedia.recorded"), "the same goods was recorded twice");

					// 53-2 / 53-4: the notebook's encyclopedia and rank pages
					c.forget(player);
					LedgerService.send(player, true);
					List<NotebookS2C> sent = c.payloads(player, NotebookS2C.class);
					that(!sent.isEmpty(), "no notebook sent");
					NotebookS2C notebook = sent.getLast();
					boolean known = notebook.encyclopedia().stream().flatMap(cat -> cat.entries().stream()).anyMatch(e -> e.goods().equals(good) && e.known());
					boolean unknown = notebook.encyclopedia().stream().flatMap(cat -> cat.entries().stream()).anyMatch(e -> !e.known() && !e.where().isEmpty());
					that(known && unknown, "the encyclopedia page: traded goods known %s, unknown goods with a hint %s", known, unknown);
					that(notebook.encyclopedia().stream().anyMatch(cat -> cat.id().equals(TradeExpansion.id("specialty"))), "no specialty category");
					// 53-5: the ancient coin and the 12 antiques have their own category (their only one), with the ruins as hints
					var antiques = notebook.encyclopedia().stream().filter(cat -> cat.id().equals(Encyclopedia.ANTIQUES)).toList();
					that(antiques.size() == 1 && antiques.getFirst().entries().size() == 13
							&& antiques.getFirst().entries().stream().allMatch(e -> !e.known() && !e.where().isEmpty()), "the antiques' category: %s", antiques);
					Identifier coin = TradeExpansion.id("ancient_coin"), key = Identifier.withDefaultNamespace("trial_key");
					that(notebook.encyclopedia().stream().filter(cat -> cat.entries().stream().anyMatch(e -> e.goods().equals(coin))).count() == 1,
							"the ancient coin is in several categories");
					that(Encyclopedia.goods().stream().noneMatch(id -> id.getPath().equals(key.getPath())), "the encyclopedia lists the trial key");
					that(notebook.encyclopedia().stream().noneMatch(cat -> cat.id().equals(com.akf.tradeexpansion.data.GoodsGroups.RELICS)), "a relics category");
					that(notebook.rank().enabled() && notebook.rank().rank() == 0 && notebook.rank().requirements().size() == 5,
							"the rank page: %s", notebook.rank());

					// 54-1 / 54-2: the requirements of the peddler, the last one met by delivering a request
					var need = MerchantRanks.requirement(MerchantRanks.PEDDLER);
					set(book, "volume", need.volume());
					markets(book).add(a.id());
					markets(book).add(b.id());
					for (Identifier id : Encyclopedia.goods()) {
						if (Encyclopedia.count(book) >= need.goods()) break;
						seen(book).add(id);
					}
					that(book.rank() == 0, "risen before the last requirement");
					c.forget(player);
					LedgerService.onRequestDelivered(player, null, 0, 10);
					that(book.rank() == MerchantRanks.PEDDLER && book.requests() == 1, "after the request: rank %d, requests %d", book.rank(), book.requests());
					that(c.gotMessage(player, "message.ak_trade_expansion.rank.up") && c.gotMessage(player, "message.ak_trade_expansion.rank.perk"),
							"no message about the rank");

					// 54-3: the perks
					int staff = TradeExpansionConfig.get().staff.maxPerPlayer;
					that(MerchantRanks.cargoReward(server, me, 100) == 110, "peddler: cargo reward %d", MerchantRanks.cargoReward(server, me, 100));
					that(StaffRequests.maxPerPlayer(server, me) == staff, "peddler: staff limit %d", StaffRequests.maxPerPlayer(server, me));
					set(book, "rank", MerchantRanks.MERCHANT);
					that(StaffRequests.maxPerPlayer(server, me) == staff + 1, "merchant: staff limit %d", StaffRequests.maxPerPlayer(server, me));
					that(MerchantRanks.requestReward(server, me, 100) == 100, "merchant: request reward raised");
					set(book, "rank", MerchantRanks.WEALTHY);
					that(MerchantRanks.requestReward(server, me, 100) == 110, "wealthy: request reward %d", MerchantRanks.requestReward(server, me, 100));
					long cap = TradeExpansionConfig.get().bank.interestMaxBalance;
					BankAccounts bank = BankAccounts.get(server);
					that(BankService.interestCap(player, bank) == cap, "wealthy: interest cap %d", BankService.interestCap(player, bank));
					set(book, "rank", MerchantRanks.GREAT);
					that(BankService.interestCap(player, bank) == (long) (cap * 1.5), "great: interest cap %d (expected %d)", BankService.interestCap(player, bank),
							(long) (cap * 1.5));

					// 54-5: never lower
					set(book, "volume", 0L);
					LedgerService.onRequestDelivered(player, null, 0, 10);
					that(book.rank() == MerchantRanks.GREAT, "the rank went down: %d", book.rank());

					// 54-6: saved; an older ledger starts the encyclopedia and the volume from what it knows
					Tag saved = Ledger.CODEC.encodeStart(NbtOps.INSTANCE, ledger).getOrThrow();
					Ledger loaded = Ledger.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
					Ledger.Book again = loaded.find(me);
					that(again != null && again.rank() == book.rank() && again.volume() == book.volume() && again.requests() == book.requests()
							&& again.marketCount() == book.marketCount() && again.seen().equals(book.seen()), "after saving and loading: %s", again);
					CompoundTag old = ((CompoundTag) saved).copy();
					ListTag players = old.getListOrEmpty("players");
					for (int i = 0; i < players.size(); i++) {
						CompoundTag entry = players.getCompoundOrEmpty(i);
						entry.remove("seen_goods");
						entry.remove("volume");
					}
					Ledger.Book seeded = Ledger.CODEC.parse(NbtOps.INSTANCE, old).getOrThrow().find(me);
					long days = book.days().stream().mapToLong(d -> d.sales() + d.purchases()).sum();
					that(seeded != null && seeded.seen().contains(good) && seeded.volume() == days && days > 0,
							"an older ledger: seen %s, volume %d (days %d)", seeded == null ? null : seeded.seen(), seeded == null ? -1 : seeded.volume(), days);

					// 54-6: off
					c.config(cfg -> cfg.merchant.ranks = false);
					that(MerchantRanks.rank(server, me) == 0 && MerchantRanks.cargoReward(server, me, 100) == 100
							&& StaffRequests.maxPerPlayer(server, me) == staff, "with ranks off the perks stay");
					c.config(cfg -> cfg.merchant.ranks = true);
					player.getInventory().clearContent();
					player.getInventory().add(new ItemStack(ModItems.MERCHANT_NOTEBOOK));
				})));
	}

	// ---- the ledger's private figures (a test set-up only)

	private static void set(Ledger.Book book, String name, Object value) {
		try {
			Field f = Ledger.Book.class.getDeclaredField(name);
			f.setAccessible(true);
			if (value instanceof Long l && f.getType() == long.class) f.setLong(book, l);
			else if (value instanceof Integer i && f.getType() == int.class) f.setInt(book, i);
			else f.set(book, value);
		} catch (ReflectiveOperationException e) {
			throw new AutotestCheck.Failed("cannot set the ledger's " + name + ": " + e);
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> Set<T> field(Ledger.Book book, String name) {
		try {
			Field f = Ledger.Book.class.getDeclaredField(name);
			f.setAccessible(true);
			return (Set<T>) f.get(book);
		} catch (ReflectiveOperationException e) {
			throw new AutotestCheck.Failed("cannot read the ledger's " + name + ": " + e);
		}
	}

	private static Set<Long> markets(Ledger.Book book) {
		return field(book, "markets");
	}

	private static Set<Identifier> seen(Ledger.Book book) {
		return field(book, "seen");
	}
}
