package com.akf.tradeexpansion.test.server;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.FacilityLevelMath;
import com.akf.tradeexpansion.data.FacilityCatalog;
import com.akf.tradeexpansion.development.Development;
import com.akf.tradeexpansion.development.Facility;
import com.akf.tradeexpansion.development.FacilityBuilder;
import com.akf.tradeexpansion.development.FacilityEffects;
import com.akf.tradeexpansion.development.FacilityKind;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.network.DevelopmentRequestC2S;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.trade.TradeResult;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

import static com.akf.tradeexpansion.test.server.AutotestCheck.equal;
import static com.akf.tradeexpansion.test.server.AutotestCheck.that;
import static com.akf.tradeexpansion.test.server.ServerCase.partial;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.breakBlock;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.build;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.buildAndComplete;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.builder;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.dev;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.facility;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.points;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.town;
import static com.akf.tradeexpansion.test.server.ServerDevelopmentCases.view;

/** Checklist 44 (v0.86, design N-11): raising the buildings to level 2 and 3. */
final class ServerLevelCases {
	private static final Identifier WAREHOUSE = TradeExpansion.id("warehouse");
	private static final Identifier INN = TradeExpansion.id("inn");
	private static final Identifier FOUNTAIN = TradeExpansion.id("fountain");

	private ServerLevelCases() {
	}

	/** AC-1: a villager of {@code profession} at {@code level} that stays where it is put. */
	private static Villager worker(ServerCtx c, BlockPos pos, net.minecraft.resources.ResourceKey<net.minecraft.world.entity.npc.villager.VillagerProfession> profession, int level) {
		Villager v = net.minecraft.world.entity.EntityTypes.VILLAGER.spawn(c.level(), pos, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		that(v != null, "no villager was spawned");
		v.setNoAi(true);
		v.setVillagerData(v.getVillagerData().withProfession(c.level().registryAccess(), profession).withLevel(level));
		return v;
	}

	static List<ServerCase> all() {
		List<ServerCase> cases = new ArrayList<>();
		cases.add(partial("facility_upgrade_level2", List.of("44-2", "44-3", "44-5"),
				"完成した倉庫を「大きな蔵」で Lv2 に上げると、建てる時と同じ発展度が減って工事中になり、工事中も効果が続き、終わると「Lv2 になりました」が届いて Lv2 になること。"
						+ "建物の飾りが増え、チェストに入れた物は残り、在庫の上限の倍率が 1.5 → 1.875、補充の速さが 1.5 → 1.625 になること（画面の表示と見た目そのものは見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					buildAndComplete(c, player, market, WAREHOUSE);
					Facility f = market.facilities().get(WAREHOUSE);
					equal(1, f.level(), "level of a new warehouse");
					BlockPos chest = chestIn(c, f.box());
					((ChestBlockEntity) c.level().getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 3));
					int blocks = solidBlocks(c, f.box());
					long cost = FacilityCatalog.get(WAREHOUSE).cost();
					equal(cost, FacilityBuilder.cost(market, WAREHOUSE), "cost of raising the warehouse to level 2");
					double before = points(c, market);
					TradeResult r = upgrade(c, player, market, WAREHOUSE, 0);
					that(r == TradeResult.SUCCESS, "raising the warehouse gave %s", r);
					that(Math.abs(points(c, market) - (before - cost)) < 1e-6, "raising spent %s points, expected %d", before - points(c, market), cost);
					that(f.upgrading() && f.complete(), "the warehouse is not being raised (or lost its effect): %s", f.state());
					that(market.hasFacility(FacilityKind.WAREHOUSE), "the warehouse lost its effect while being raised");
					that(f.branch().equals("a"), "direction of the warehouse: %s", f.branch());
					that(upgrade(c, player, market, WAREHOUSE, 0) == TradeResult.ALREADY_BUILT, "raising it again while it is being raised did not fail");
					c.forget(player);
					c.command(player, "aktradeex development complete");
					equal(2, f.level(), "level after the raise");
					that(!f.upgrading(), "the raise did not end");
					that(c.gotMessage(player, "message.ak_trade_expansion.facility.upgraded"), "no \"is now Lv2\" message: %s", c.messages(player));
					that(solidBlocks(c, f.box()) > blocks, "no decorations were added (%d blocks, before %d)", solidBlocks(c, f.box()), blocks);
					ItemStack kept = ((ChestBlockEntity) c.level().getBlockEntity(chest)).getItem(0);
					that(kept.is(Items.DIAMOND) && kept.getCount() == 3, "the chest lost what was in it: %s", kept);
					double stock = Development.config().warehouseStockMultiplier;
					double restock = Development.config().warehouseRestockMultiplier;
					that(Math.abs(FacilityEffects.raise(market, FacilityKind.WAREHOUSE, 0, stock) - FacilityLevelMath.raise(stock, 1.75)) < 1e-9,
							"stock multiplier at level 2 (a): %s", FacilityEffects.raise(market, FacilityKind.WAREHOUSE, 0, stock));
					that(Math.abs(FacilityEffects.raise(market, FacilityKind.WAREHOUSE, 1, restock) - FacilityLevelMath.raise(restock, 1.25)) < 1e-9,
							"restock multiplier at level 2 (a): %s", FacilityEffects.raise(market, FacilityKind.WAREHOUSE, 1, restock));
					MarketSnapshotS2C.FacilityView view = facility(view(c, player, stall), WAREHOUSE);
					equal(2, view.level(), "level on the development tab");
					that(view.branch().equals("a"), "direction on the development tab: %s", view.branch());
					equal(FacilityLevelMath.scaled(cost, 1.5), view.cost(), "cost of level 3 on the development tab");
				})));
		cases.add(partial("facility_upgrade_level3_tall", List.of("44-4", "44-5", "45-8"),
				"宿屋を「大部屋」で Lv2・Lv3 に上げると、そのたびに村人が増え（2人 → 4人 → 5人の分）、上が空いている Lv3 は2階建てになって建物の高さが 4 増えること。"
						+ "Lv2 で進捗「普請」、2階建てで進捗「二階建て」が取れること（「立派な村」は見ていない）。"
						+ "上をふさいだ倉庫は2階なしで Lv3 になり、そのことがチャットに出ること。Lv3 はそれ以上上げられないこと（2階の見た目そのものは見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					// a donation: the advancements of the levels count the villages the player helped develop
					c.giveMoney(player, 1_000);
					ServerDevelopmentCases.donate(c, player, market, 100, false);
					buildAndComplete(c, player, market, INN);
					Facility inn = market.facilities().get(INN);
					int villagers = villagers(c, market);
					that(upgrade(c, player, market, INN, 0) == TradeResult.SUCCESS, "raising the inn to level 2 failed");
					c.command(player, "aktradeex development complete");
					int base = Development.config().innVillagers;
					int two = FacilityLevelMath.count(base, 1.75) - base;
					equal(villagers + two, villagers(c, market), "villagers after the inn's level 2");
					ServerAdvancementCases.done(c, player, "renovation", "after raising the inn to level 2");
					BoundingBox low = inn.box();
					that(upgrade(c, player, market, INN, 0) == TradeResult.SUCCESS, "raising the inn to level 3 failed");
					that(inn.upgradeTall(), "the inn with free space above does not get a second storey");
					c.command(player, "aktradeex development complete");
					equal(3, inn.level(), "level of the inn");
					that(inn.tall(), "the inn has no second storey");
					equal(low.getYSpan() + 4, inn.box().getYSpan(), "height of the inn with its second storey");
					ServerAdvancementCases.done(c, player, "upper_storey", "after raising the inn to level 3 with its second storey");
					c.clearAfter(inn.box());
					equal(villagers + FacilityLevelMath.count(base, 2.5) - base, villagers(c, market), "villagers after the inn's level 3");
					that(inn.core() != null && c.level().getBlockState(inn.core()).is(ModBlocks.FACILITY_SIGN),
							"the inn's sign is gone after the second storey");
					that(upgrade(c, player, market, INN, 0) == TradeResult.MAX_LEVEL, "raising a level 3 building did not say \"top level\"");

					// The warehouse: a block over it, no second storey.
					c.forget(player);
					buildAndComplete(c, player, market, WAREHOUSE);
					Facility wh = market.facilities().get(WAREHOUSE);
					that(upgrade(c, player, market, WAREHOUSE, 1) == TradeResult.SUCCESS, "raising the warehouse to level 2 failed");
					c.command(player, "aktradeex development complete");
					BoundingBox box = wh.box();
					BlockPos above = new BlockPos((box.minX() + box.maxX()) / 2, box.maxY() + 2, (box.minZ() + box.maxZ()) / 2);
					c.level().setBlockAndUpdate(above, Blocks.STONE.defaultBlockState());
					c.atCleanUp(() -> c.level().setBlockAndUpdate(above, Blocks.AIR.defaultBlockState()));
					c.forget(player);
					that(upgrade(c, player, market, WAREHOUSE, 1) == TradeResult.SUCCESS, "raising the covered warehouse to level 3 failed");
					that(!wh.upgradeTall(), "the covered warehouse gets a second storey");
					that(c.gotMessage(player, "message.ak_trade_expansion.facility.upgrade.no_room"), "no \"no room above\" message: %s", c.messages(player));
					c.command(player, "aktradeex development complete");
					equal(3, wh.level(), "level of the covered warehouse");
					equal(box.getYSpan(), wh.box().getYSpan(), "height of the warehouse without a second storey");
					that(c.level().getBlockState(above).is(Blocks.STONE), "the block over the warehouse was removed");
				})));
		cases.add(partial("facility_upgrade_checks", List.of("44-2", "44-7"),
				"建っていない建物は「完成した建物だけ」で上げられず、評判・同時の工事の数・発展度が足りないと建てる時と同じ理由で上げられず、Lv1 の方向は 0 か 1 だけなこと。"
						+ "噴水を「にぎわう広場」にすると、噴水の評判の倍率は少し、発展度は +15% になること。upgradeEnabled を OFF にすると上げられず、効果は Lv1 と同じになること（ボタンの表示は見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					that(upgrade(c, player, market, WAREHOUSE, 0) == TradeResult.NOT_BUILT, "raising a building that is not built did not say so");
					buildAndComplete(c, player, market, FOUNTAIN);
					TradeResult third = dev(c, player, market, DevelopmentRequestC2S.Action.UPGRADE, 2, FOUNTAIN.toString()).result();
					that(third == TradeResult.INVALID_REQUEST, "a third direction gave %s", third);
					c.command(player, "aktradeex reputation set 0");
					that(upgrade(c, player, market, FOUNTAIN, 1) == TradeResult.REPUTATION_TOO_LOW, "raising with no reputation did not fail");
					builder(c, player, market);
					double points = points(c, market);
					market.setDevelopment(0, c.now());
					that(upgrade(c, player, market, FOUNTAIN, 1) == TradeResult.NOT_ENOUGH_POINTS, "raising with no points did not fail");
					market.setDevelopment(points, c.now());
					that(upgrade(c, player, market, FOUNTAIN, 1) == TradeResult.SUCCESS, "raising the fountain failed");
					c.command(player, "aktradeex development complete");
					double rep = Development.config().fountainReputationMultiplier;
					that(Math.abs(FacilityEffects.raise(market, FacilityKind.FOUNTAIN, 0, rep) - FacilityLevelMath.raise(rep, 1.25)) < 1e-9,
							"the fountain's reputation multiplier at level 2 (b): %s", FacilityEffects.raise(market, FacilityKind.FOUNTAIN, 0, rep));
					that(Math.abs(FacilityEffects.perk(market, FacilityKind.Perk.DEVELOPMENT) - (1 + Development.config().upgradePerkBonus)) < 1e-9,
							"more points with the busy square: %s", FacilityEffects.perk(market, FacilityKind.Perk.DEVELOPMENT));
					that(FacilityEffects.perk(market, FacilityKind.Perk.REPUTATION) == 1.0, "the busy square gives more reputation");
					// Points gained: the park's bonus is not built, the square adds 15 %.
					double now = points(c, market);
					double added = Development.add(market, player, 100, c.now());
					that(Math.abs(added - 100 * (1 + Development.config().upgradePerkBonus) * Development.vigorMultiplier(market)) < 1e-6,
							"points added with the busy square: %s", added);
					that(points(c, market) > now, "no points were added");
					// Off: no raise, the effects of level 1.
					c.config(cfg -> cfg.development.upgradeEnabled = false);
					that(upgrade(c, player, market, FOUNTAIN, 0) == TradeResult.NOT_AVAILABLE, "raising with the levels off did not fail");
					that(FacilityEffects.raise(market, FacilityKind.FOUNTAIN, 0, rep) == rep, "the fountain is stronger with the levels off");
					that(FacilityEffects.perk(market, FacilityKind.Perk.DEVELOPMENT) == 1.0, "the busy square adds points with the levels off");
					that(!view(c, player, stall).levels().enabled(), "the development tab shows the levels while they are off");
				})));
		cases.add(partial("facility_rebuilt_at_level", List.of("44-6"),
				"Lv2 の倉庫の看板を壊すと壊れ、建て直す費用は建てた分と Lv2 に上げた分の合計の半分で、建て直すと Lv2 のまま、Lv2 の見た目で建つこと（見た目そのものは見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					buildAndComplete(c, player, market, WAREHOUSE);
					Facility f = market.facilities().get(WAREHOUSE);
					that(upgrade(c, player, market, WAREHOUSE, 1) == TradeResult.SUCCESS, "raising the warehouse failed");
					c.command(player, "aktradeex development complete");
					int blocks = solidBlocks(c, f.box());
					BoundingBox old = f.box();
					that(breakBlock(player, f.core()), "the sign could not be broken");
					that(f.state() == Facility.State.DESTROYED, "the warehouse is not destroyed");
					equal(2, f.level(), "level of the destroyed warehouse");
					long cost = FacilityCatalog.get(WAREHOUSE).cost();
					long expected = FacilityLevelMath.scaled(cost, FacilityLevelMath.totalFactor(2, Development.config().upgradeCostMultipliers)
							* Development.config().rebuildCostRatio);
					equal(expected, FacilityBuilder.cost(market, WAREHOUSE), "cost of rebuilding the level 2 warehouse");
					that(build(c, player, market, WAREHOUSE) == TradeResult.SUCCESS, "rebuilding the warehouse failed");
					c.clearAfter(old);
					c.command(player, "aktradeex development complete");
					that(f.complete(), "the rebuilt warehouse did not complete");
					equal(2, f.level(), "level of the rebuilt warehouse");
					that(f.branch().equals("b"), "direction of the rebuilt warehouse: %s", f.branch());
					equal(blocks, solidBlocks(c, f.box()), "blocks of the rebuilt warehouse (the level 2 look)");
				})));
		cases.add(partial("facility_grand_village", List.of("45-8"),
				"村の5つの建物（依頼所・倉庫・宿屋・酒場・噴水広場）を4つまで Lv3 にしても進捗「立派な村」は取れず、5つ目を Lv3 にすると取れること"
						+ "（進捗の画面での並びは見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					// the advancements of the levels count the villages the player helped develop
					c.giveMoney(player, 1_000);
					ServerDevelopmentCases.donate(c, player, market, 100, false);
					List<Identifier> kinds = List.of(TradeExpansion.id("quest_hall"), WAREHOUSE, INN, TradeExpansion.id("tavern"), FOUNTAIN);
					for (Identifier id : kinds) buildAndComplete(c, player, market, id);
					for (int i = 0; i < kinds.size(); i++) {
						Identifier id = kinds.get(i);
						for (int lv = 2; lv <= 3; lv++) {
							if (points(c, market) < 20_000) builder(c, player, market);
							TradeResult r = upgrade(c, player, market, id, i % 2);
							that(r == TradeResult.SUCCESS, "raising %s to level %d gave %s", id, lv, r);
							c.command(player, "aktradeex development complete");
							equal(lv, market.facilities().get(id).level(), "level of " + id);
						}
						c.clearAfter(market.facilities().get(id).box()); // the tall look is higher than the site that was cleared
						if (i < kinds.size() - 1) ServerAdvancementCases.notYet(c, player, "grand_village");
					}
					ServerAdvancementCases.done(c, player, "grand_village", "after raising all five buildings to level 3");
				})));
		cases.add(partial("museum_donation", List.of("63-23"),
				"博物館を建てて看板を土器の破片で右クリックすると、破片が1つ減って展示に入り、発展度と評判が上がって進捗「学芸員」が取れること。同じ品をもう一度では減らず断られ、"
						+ "鍛冶型・レコードも寄贈でき、商品でも遺物でもない品では展示に入らないこと。部門の最後の1つでは発展度が設定の倍率（10倍）だけ多く入り、進捗「収集品の完成」が取れること。"
						+ "展示は保存し直しても残ること（看板の見た目・音・チャットの文の見た目は見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					Identifier museumId = TradeExpansion.id("museum");
					buildAndComplete(c, player, market, museumId);
					Facility f = market.facilities().get(museumId);
					var sherds = com.akf.tradeexpansion.adventure.Museum.Section.SHERDS;
					List<String> sherdItems = sherds.items();
					that(sherdItems.size() >= 2, "only %d pottery sherds can be donated", sherdItems.size());
					net.minecraft.world.item.Item sherd = BuiltInRegistries.ITEM.getValue(Identifier.parse(sherdItems.get(0)));
					ServerAdvancementCases.notYet(c, player, "museum_donated");
					double dev0 = points(c, market);
					double rep0 = com.akf.tradeexpansion.market.Reputation.points(market, player.getUUID(), c.now());
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(sherd, 2));
					c.forget(player);
					c.click(player, f.core(), net.minecraft.core.Direction.UP);
					that(c.gotMessage(player, "message.ak_trade_expansion.museum.donated"), "no \"donated\" message: %s", c.messages(player));
					that(market.museum().equals(List.of(sherdItems.get(0))), "the museum shows %s", market.museum());
					that(player.getMainHandItem().getCount() == 1, "the sherd was not taken: %s", player.getMainHandItem());
					double dev1 = points(c, market);
					double rep1 = com.akf.tradeexpansion.market.Reputation.points(market, player.getUUID(), c.now());
					that(dev1 > dev0 && rep1 > rep0, "development %s -> %s, reputation %s -> %s", dev0, dev1, rep0, rep1);
					ServerAdvancementCases.done(c, player, "museum_donated", "after the first donation");

					// The same sherd again: refused, nothing taken.
					c.forget(player);
					c.click(player, f.core(), net.minecraft.core.Direction.UP);
					that(c.gotMessage(player, "message.ak_trade_expansion.museum.already"), "no \"already shown\" message: %s", c.messages(player));
					that(player.getMainHandItem().getCount() == 1 && market.museum().size() == 1, "the same sherd was taken again");

					// A trim template and a disc; a plain item is no relic.
					for (String id : List.of(com.akf.tradeexpansion.adventure.Museum.Section.TRIMS.items().get(0),
							com.akf.tradeexpansion.adventure.Museum.Section.DISCS.items().get(0))) {
						player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id))));
						c.click(player, f.core(), net.minecraft.core.Direction.UP);
						that(market.museum().contains(id) && player.getMainHandItem().isEmpty(), "%s was not donated: %s", id, market.museum());
					}
					that(com.akf.tradeexpansion.adventure.Museum.sectionOf(new ItemStack(Items.DIRT)) == null, "dirt is a relic");
					player.closeContainer();

					// The last sherd completes the section: x10.
					ServerAdvancementCases.notYet(c, player, "museum_collection");
					for (int i = 1; i < sherdItems.size() - 1; i++) market.museum().add(sherdItems.get(i));
					String last = sherdItems.get(sherdItems.size() - 1);
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(last))));
					double dev2 = points(c, market);
					c.forget(player);
					c.click(player, f.core(), net.minecraft.core.Direction.UP);
					double dev3 = points(c, market);
					that(c.gotMessage(player, "message.ak_trade_expansion.museum.complete"), "no \"section complete\" message: %s", c.messages(player));
					that(dev3 - dev2 > (dev1 - dev0) * 5, "the completing exhibit gave %s development points, the first %s", dev3 - dev2, dev1 - dev0);
					that(com.akf.tradeexpansion.adventure.Museum.shown(market, sherds) == sherdItems.size(), "the sherds are not complete");
					ServerAdvancementCases.done(c, player, "museum_collection", "after completing the sherds");
					player.closeContainer();

					// Saved and loaded again
					var encoded = Market.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, market).getOrThrow();
					Market back = Market.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, encoded).getOrThrow();
					that(back.museum().equals(market.museum()), "the museum after loading: %s", back.museum());
				})));
		cases.add(partial("door_step", List.of("63-71"),
				"博物館・銀行・村役場・礼拝堂・駅舎・鋳造所・商人組合の会館を建てると、1階の扉の前後が空いていること。前の版の段（扉の前の階段ブロック）が残っている建物から、"
						+ "段だけが無くなり、2回目は何も変えないこと。違うブロックの階段と、向きの違う階段は残ること",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					for (String kind : List.of("museum", "bank", "town_hall", "chapel", "station", "mint", "guild_hall")) {
						Identifier id = TradeExpansion.id(kind);
						buildAndComplete(c, player, market, id);
						Facility f = market.facilities().get(id);
						int floor = f.origin().getY();
						net.minecraft.core.BlockPos door = null;
						for (var p : net.minecraft.core.BlockPos.betweenClosed(f.box().minX(), floor + 1, f.box().minZ(), f.box().maxX(), floor + 1, f.box().maxZ())) {
							if (c.level().getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) door = p.immutable();
						}
						that(door != null, "%s has no door", kind);
						var facing = c.level().getBlockState(door).getValue(net.minecraft.world.level.block.DoorBlock.FACING);
						var front = door.relative(facing.getOpposite());
						for (var p : List.of(front, front.above(), door.relative(facing), door.relative(facing).above())) {
							that(c.level().getBlockState(p).getCollisionShape(c.level(), p).max(net.minecraft.core.Direction.Axis.Y) < 0.2, "%s: %s blocks the door at %s", kind,
									c.level().getBlockState(p), p);
						}
						// the stair the building itself is made of, as the old versions put it there
						net.minecraft.world.level.block.state.BlockState own = null;
						for (var p : net.minecraft.core.BlockPos.betweenClosed(f.box().minX(), floor + 3, f.box().minZ(), f.box().maxX(), f.box().maxY(), f.box().maxZ())) {
							var s = c.level().getBlockState(p);
							if (s.getBlock() instanceof net.minecraft.world.level.block.StairBlock) own = s.getBlock().defaultBlockState();
						}
						if (own == null) continue; // a style with a flat roof of slabs
						var facingProperty = net.minecraft.world.level.block.StairBlock.FACING;
						c.level().setBlockAndUpdate(front, own.setValue(facingProperty, facing.getOpposite()));
						that(!FacilityBuilder.clearDoorStep(c.level(), market, f), "%s: a stair facing away was removed", kind);
						c.level().setBlockAndUpdate(front, net.minecraft.world.level.block.Blocks.PURPUR_STAIRS.defaultBlockState().setValue(facingProperty, facing));
						that(!FacilityBuilder.clearDoorStep(c.level(), market, f), "%s: a player's stair was removed", kind);
						c.level().setBlockAndUpdate(front, own.setValue(facingProperty, facing));
						that(FacilityBuilder.clearDoorStep(c.level(), market, f), "%s: the old step stayed", kind);
						that(c.level().getBlockState(front).isAir(), "%s: in front of the door is %s", kind, c.level().getBlockState(front));
						that(!FacilityBuilder.clearDoorStep(c.level(), market, f), "%s: removed twice", kind);
					}
				})));
		cases.add(partial("old_attics_lit", List.of("22-62"),
				"前の版で建てた銀行・博物館・村役場・時計塔（屋根裏に明かりが無い）に、見た目どおりの所へランタンが足されること。2回目と、プレイヤーが別の明かりを置いてある時は何も足さないこと",
				ctx -> town(ctx, (c0, player, market, stall) -> {
					builder(c0, player, market);
					java.util.Map<Facility, net.minecraft.core.BlockPos> lanterns = new java.util.LinkedHashMap<>();
					for (String kind : List.of("bank", "museum", "town_hall", "clock_tower")) {
						Identifier id = TradeExpansion.id(kind);
						buildAndComplete(c0, player, market, id);
						Facility f = market.facilities().get(id);
						f.setDoorStepChecked(); // the check after loading stays out of it
						ServerLookCases.awaitLight(c0, f.box());
						for (var p : net.minecraft.core.BlockPos.betweenClosed(f.box().minX(), f.origin().getY() + 5, f.box().minZ(), f.box().maxX(), f.box().maxY(), f.box().maxZ())) {
							var s = c0.level().getBlockState(p);
							if (s.getBlock() instanceof net.minecraft.world.level.block.LanternBlock && !s.getValue(net.minecraft.world.level.block.LanternBlock.HANGING)
									&& !c0.level().canSeeSky(p)) lanterns.put(f, p.immutable());
						}
						that(lanterns.containsKey(f), "%s has no lantern in its attic", kind);
						c0.level().setBlock(lanterns.get(f), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
					}
					ctx.later(2, c -> lanterns.forEach((f, p) -> {
						ServerLookCases.awaitLight(c, f.box()); // the light is gone
						that(FacilityBuilder.lightAttic(c.level(), market, f) == 1, "%s: the dark attic got no lantern", f.id());
						that(c.level().getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.LanternBlock, "%s: %s at %s", f.id(), c.level().getBlockState(p), p);
						that(FacilityBuilder.lightAttic(c.level(), market, f) == 0, "%s: lit twice", f.id());
						c.level().setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
						c.level().setBlock(p.east(), net.minecraft.world.level.block.Blocks.TORCH.defaultBlockState(), 3);
					}));
					ctx.later(2, c -> lanterns.forEach((f, p) -> {
						ServerLookCases.awaitLight(c, f.box());
						that(FacilityBuilder.lightAttic(c.level(), market, f) == 0, "%s: a lantern beside the player's torch", f.id());
					}));
				})));
		cases.add(partial("first_step_turned", List.of("45-3"),
				"前の版で建てた2階建ての銀行と学舎（階段の1段目が奥を向き、学舎は横に椅子がある）の1段目が部屋の方へ向き、椅子が無くなること。2回目と、違うブロックの階段に替えてある時は何も変えないこと",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					for (String kind : List.of("bank", "school")) {
						Identifier id = TradeExpansion.id(kind);
						buildAndComplete(c, player, market, id);
						Facility f = market.facilities().get(id);
						f.startUpgrade("a", false, 0);
						f.finishUpgrade(false);
						f.startUpgrade("a", true, 0);
						f.finishUpgrade(true);
						var facing = net.minecraft.world.level.block.StairBlock.FACING;
						var template = FacilityBuilder.template(c.server(), com.akf.tradeexpansion.data.FacilityCatalog.get(id), f).orElseThrow();
						var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings().setRotation(f.rotation());
						template.placeInWorld(c.level(), f.origin(), f.origin(), settings, net.minecraft.util.RandomSource.create(1), 2);
						// the way up in the world: the look's steps go to the back (south before turning)
						var up = f.rotation().rotate(net.minecraft.core.Direction.SOUTH);
						var side = f.rotation().rotate(net.minecraft.core.Direction.EAST);
						net.minecraft.core.BlockPos step = null;
						for (var p : net.minecraft.core.BlockPos.betweenClosed(f.box().minX(), f.origin().getY() + 1, f.box().minZ(), f.box().maxX(), f.origin().getY() + 1, f.box().maxZ())) {
							var s = c.level().getBlockState(p);
							var next = c.level().getBlockState(p.relative(up).above());
							if (s.getBlock() instanceof net.minecraft.world.level.block.StairBlock && s.getValue(facing) == side && next.is(s.getBlock())
									&& next.getValue(facing) == up) step = p.immutable();
						}
						that(step != null, "%s has no first step facing its side wall", kind);
						var now = c.level().getBlockState(step);
						that(!FacilityBuilder.turnFirstStep(c.level(), market, f), "%s: a new building was changed", kind);
						var beside = step.relative(side.getOpposite());
						c.level().setBlock(step, now.setValue(facing, up), 2);
						if (kind.equals("school")) c.level().setBlock(beside, now.setValue(facing, up.getOpposite()), 2);
						that(FacilityBuilder.turnFirstStep(c.level(), market, f), "%s: the old step stayed", kind);
						that(c.level().getBlockState(step).getValue(facing) == side, "%s: the step is %s", kind, c.level().getBlockState(step));
						that(c.level().getBlockState(beside).getCollisionShape(c.level(), beside).max(net.minecraft.core.Direction.Axis.Y) < 0.2, "%s: beside the step is %s", kind,
								c.level().getBlockState(beside));
						that(!FacilityBuilder.turnFirstStep(c.level(), market, f), "%s: turned twice", kind);
						c.level().setBlock(step, net.minecraft.world.level.block.Blocks.BLACKSTONE_STAIRS.defaultBlockState().setValue(facing, up), 2);
						that(!FacilityBuilder.turnFirstStep(c.level(), market, f), "%s: a player's stair was turned", kind);
					}
				})));
		cases.add(partial("museum_frames", List.of("63-36"),
				"博物館に古い金貨・骨董品（砂の王の杯）・そのほかの遺物（試練の鍵）を寄贈でき、部門「古銭・骨董品」「そのほかの遺物」に数えられること。"
						+ "寄贈した品が博物館の中の壁に固定の額縁で掛かり（展示と同じ数・同じ品）、プレイヤーが叩いても額縁が壊れず品が落ちないこと。"
						+ "展示3つで評判の上がり方が 1.03 倍になること。額縁が無くなっても看板を右クリックすると掛け直されること（額縁の見た目・並び方は見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					Identifier museumId = TradeExpansion.id("museum");
					buildAndComplete(c, player, market, museumId);
					Facility f = market.facilities().get(museumId);
					that(com.akf.tradeexpansion.adventure.Museum.fameMultiplier(market) == 1.0, "fame of an empty museum: %s",
							com.akf.tradeexpansion.adventure.Museum.fameMultiplier(market));
					List<net.minecraft.world.item.Item> gifts = List.of(com.akf.tradeexpansion.registry.ModItems.ANCIENT_COIN,
							com.akf.tradeexpansion.registry.ModItems.ANTIQUE_GOBLET, Items.TRIAL_KEY);
					var sections = List.of(com.akf.tradeexpansion.adventure.Museum.Section.ANTIQUES, com.akf.tradeexpansion.adventure.Museum.Section.ANTIQUES,
							com.akf.tradeexpansion.adventure.Museum.Section.OTHER_RELICS);
					for (int i = 0; i < gifts.size(); i++) {
						ItemStack gift = new ItemStack(gifts.get(i));
						that(com.akf.tradeexpansion.adventure.Museum.sectionOf(gift) == sections.get(i), "%s is in the section %s",
								gift, com.akf.tradeexpansion.adventure.Museum.sectionOf(gift));
						player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, gift);
						c.click(player, f.core(), net.minecraft.core.Direction.UP);
						player.closeContainer();
						that(player.getMainHandItem().isEmpty(), "%s was not donated: %s", gift, market.museum());
					}
					equal(2, com.akf.tradeexpansion.adventure.Museum.shown(market, com.akf.tradeexpansion.adventure.Museum.Section.ANTIQUES), "coins and antiques shown");
					equal(1, com.akf.tradeexpansion.adventure.Museum.shown(market, com.akf.tradeexpansion.adventure.Museum.Section.OTHER_RELICS), "other relics shown");
					that(com.akf.tradeexpansion.adventure.Museum.Section.OTHER_RELICS.items().stream().noneMatch(
							id -> com.akf.tradeexpansion.adventure.Museum.Section.SHERDS.items().contains(id)), "a sherd is among the other relics");
					var frames = com.akf.tradeexpansion.adventure.Museum.frames(c.level(), f.box());
					equal(3, frames.size(), "frames in the museum");
					java.util.Set<String> framed = new java.util.HashSet<>();
					for (var frame : frames) {
						framed.add(BuiltInRegistries.ITEM.getKey(frame.getItem().getItem()).toString());
						that(((com.akf.tradeexpansion.mixin.ItemFrameAccessor) frame).tradeExpansion$isFixed(), "a frame is not fixed");
						that(f.box().isInside(frame.getPos()), "a frame hangs outside the museum at %s", frame.getPos());
					}
					that(framed.equals(new java.util.HashSet<>(market.museum())), "framed %s, exhibits %s", framed, market.museum());
					var first = frames.getFirst();
					first.hurtServer(c.level(), c.level().damageSources().playerAttack(player), 5);
					that(first.isAlive() && !first.getItem().isEmpty(), "a player broke a museum frame");
					double fame = com.akf.tradeexpansion.adventure.Museum.fameMultiplier(market);
					that(Math.abs(fame - 1.03) < 1e-9, "fame with 3 exhibits: %s", fame);
					com.akf.tradeexpansion.adventure.Museum.removeFrames(c.level(), f);
					equal(0, com.akf.tradeexpansion.adventure.Museum.frames(c.level(), f.box()).size(), "frames after taking them down");
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
					c.click(player, f.core(), net.minecraft.core.Direction.UP);
					player.closeContainer();
					equal(3, com.akf.tradeexpansion.adventure.Museum.frames(c.level(), f.box()).size(), "frames hung again by the sign");
					com.akf.tradeexpansion.adventure.Museum.removeFrames(c.level(), f); // leave no entities for the other cases
				})));
		cases.add(partial("haul_demand", List.of("63-38"),
				"火の付いたネザーへの門が近くにある地上の市場ではネザーの品（ネザー水晶）の基準価格が 1.3 倍になり、門が無くなると戻ること。博物館のある市場では遺物（試練の鍵）が 1.25 倍、"
						+ "前線の市場ではモブの素材（骨）が 1.15 倍になり、スナップショットに倍率と理由が入ること。設定 adventure.haul を切ると倍率が無くなること（ツールチップの見た目は見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					var H = com.akf.tradeexpansion.market.HaulDemand.Reason.NONE;
					Identifier quartz = TradeExpansion.id("quartz");
					Identifier key = TradeExpansion.id("trial_key");
					Identifier bone = TradeExpansion.id("bone");
					that(com.akf.tradeexpansion.market.HaulDemand.reason(market, quartz) == H, "quartz fetches more without a portal");
					net.minecraft.core.BlockPos portal = market.center().above(3).east(6);
					var portalState = net.minecraft.world.level.block.Blocks.NETHER_PORTAL.defaultBlockState();
					c.level().setBlock(portal, portalState, net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
					try {
						com.akf.tradeexpansion.market.HaulDemand.check(c.level(), market, c.now(), true);
						that(com.akf.tradeexpansion.market.HaulDemand.reason(market, quartz) == com.akf.tradeexpansion.market.HaulDemand.Reason.PORTAL,
								"quartz near a portal: %s", com.akf.tradeexpansion.market.HaulDemand.reason(market, quartz));
						double near = com.akf.tradeexpansion.market.HaulDemand.multiplier(market, quartz);
						that(Math.abs(near - 1.3) < 1e-9, "quartz near a portal × %s", near);
						that(com.akf.tradeexpansion.market.HaulDemand.multiplier(market, bone) == 1.0, "bone near a portal (not a frontier)");
					} finally {
						c.level().setBlock(portal, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS
								| net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
					}
					com.akf.tradeexpansion.market.HaulDemand.check(c.level(), market, c.now(), true);
					that(com.akf.tradeexpansion.market.HaulDemand.multiplier(market, quartz) == 1.0, "quartz after the portal is gone");

					builder(c, player, market);
					buildAndComplete(c, player, market, TradeExpansion.id("museum"));
					double relic = com.akf.tradeexpansion.market.HaulDemand.multiplier(market, key);
					that(Math.abs(relic - 1.25) < 1e-9, "a trial key at a market with a museum × %s", relic);
					String frontier = market.frontier();
					market.setFrontier("minecraft:fortress");
					try {
						double mob = com.akf.tradeexpansion.market.HaulDemand.multiplier(market, bone);
						that(Math.abs(mob - 1.15) < 1e-9, "a bone at a frontier market × %s", mob);
						if (market.good(key) != null) {
							c.openStall(player, stall);
							var snapshot = c.lastSnapshot(player);
							var view = snapshot.goods().stream().filter(g -> g.goods().equals(key)).findFirst().orElseThrow();
							that(Math.abs(view.haulMultiplier() - 1.25) < 1e-9 && view.haulReason() == com.akf.tradeexpansion.market.HaulDemand.Reason.MUSEUM.ordinal(),
									"the snapshot's haul of the trial key: %s / %s", view.haulMultiplier(), view.haulReason());
							player.closeContainer();
						}
						double withHaul = market.basePriceFor(key);
						c.config(cfg -> cfg.adventure.haul = false);
						double without = market.basePriceFor(key);
						that(Math.abs(withHaul / without - 1.25) < 1e-6, "B of the trial key %s with, %s without", withHaul, without);
						that(com.akf.tradeexpansion.market.HaulDemand.multiplier(market, bone) == 1.0, "a bone with adventure.haul off");
					} finally {
						market.setFrontier(frontier);
					}
				})));
		cases.add(partial("village_work", List.of("64-1"),
				"市場の規模を測る時に村人の職業とレベルの合計が数えられ（農民 Lv3 と漁師 Lv2 を足すと農民 +3・漁師 +2、無職は数えない）、職業に合う品（小麦・タラ）の入荷の倍率が "
						+ "1 + 0.1 × レベルの合計になり、合わない品（ダイヤモンド）は変わらないこと。上限（villager.productionMax）で止まり、スナップショットに倍率が入り、"
						+ "設定 villager.production を切ると倍率が無くなること（ツールチップの見た目と、品不足の起きにくさは見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					Identifier wheat = TradeExpansion.id("wheat");
					Identifier cod = TradeExpansion.id("cod");
					Identifier diamond = TradeExpansion.id("diamond");
					var before = new java.util.HashMap<>(market.villageWork());
					var beforeSkilled = new java.util.HashMap<>(market.villageSkilled());
					var counted0 = com.akf.tradeexpansion.market.VillageWork.count(c.level(), market.center()).work();
					List<Villager> spawned = new ArrayList<>();
					try {
						spawned.add(worker(c, stall.offset(3, 0, 3), net.minecraft.world.entity.npc.villager.VillagerProfession.FARMER, 3));
						spawned.add(worker(c, stall.offset(-3, 0, 3), net.minecraft.world.entity.npc.villager.VillagerProfession.FISHERMAN, 2));
						spawned.add(worker(c, stall.offset(3, 0, -3), net.minecraft.world.entity.npc.villager.VillagerProfession.NONE, 1));
						var counted = com.akf.tradeexpansion.market.VillageWork.count(c.level(), market.center()).work();
						equal(counted0.getOrDefault("farmer", 0) + 3, counted.getOrDefault("farmer", 0), "farmer levels");
						equal(counted0.getOrDefault("fisherman", 0) + 2, counted.getOrDefault("fisherman", 0), "fisherman levels");
						that(!counted.containsKey("none"), "jobless villagers counted: %s", counted);
						// only the spawned ones, so the expected multipliers are exact
						market.setVillageWork(java.util.Map.of("farmer", 3, "fisherman", 2), java.util.Map.of());
						double w = com.akf.tradeexpansion.market.VillageWork.restockMultiplier(market, wheat);
						that(Math.abs(w - 1.3) < 1e-9, "wheat × %s", w);
						double f = com.akf.tradeexpansion.market.VillageWork.restockMultiplier(market, cod);
						that(Math.abs(f - 1.2) < 1e-9, "cod × %s", f);
						that(com.akf.tradeexpansion.market.VillageWork.restockMultiplier(market, diamond) == 1.0, "diamond changes");
						market.setVillageWork(java.util.Map.of("farmer", 40), java.util.Map.of());
						that(Math.abs(com.akf.tradeexpansion.market.VillageWork.restockMultiplier(market, wheat) - 2.0) < 1e-9, "wheat not capped at ×2");
						market.setVillageWork(java.util.Map.of("farmer", 3, "fisherman", 2), java.util.Map.of());
						Identifier listed = market.goods().keySet().stream().filter(id -> com.akf.tradeexpansion.market.VillageWork.restockMultiplier(market, id) > 1.0)
								.findFirst().orElse(null);
						if (listed != null) {
							double on = market.params(listed).restockPerDay();
							c.openStall(player, stall);
							var view = c.lastSnapshot(player).goods().stream().filter(g -> g.goods().equals(listed)).findFirst().orElseThrow();
							that(view.workMultiplier() > 1.0, "the snapshot's work multiplier of %s: %s", listed, view.workMultiplier());
							player.closeContainer();
							c.config(cfg -> cfg.villager.production = false);
							double off = market.params(listed).restockPerDay();
							c.config(cfg -> cfg.villager.production = true);
							double expect = com.akf.tradeexpansion.market.VillageWork.restockMultiplier(market, listed);
							that(off == 0 || Math.abs(on / off - expect) < 1e-6, "r of %s: %s with, %s without (× %s)", listed, on, off, expect);
						}
						c.config(cfg -> cfg.villager.production = false);
						that(com.akf.tradeexpansion.market.VillageWork.restockMultiplier(market, wheat) == 1.0, "wheat with villager.production off");
					} finally {
						c.config(cfg -> cfg.villager.production = true);
						spawned.forEach(Villager::discard);
						market.setVillageWork(before, beforeSkilled);
					}
				})));
		cases.add(partial("village_partly_loaded", List.of("64-15"),
				"村の一部（ベッドのあるチャンク）が読み込まれていない間に市場の規模を測り直しても、村人の数と仕事が前の値のままで、測った時刻も進まない（次に開いた時に測り直す）こと。"
						+ "読み込まれていない所が無ければ、減った数に数え直すこと",
				ctx -> town(ctx, (c, player, market, stall) -> {
					var world = c.level();
					List<Villager> spawned = new ArrayList<>();
					var work0 = new java.util.HashMap<>(market.villageWork());
					var skilled0 = new java.util.HashMap<>(market.villageSkilled());
					int people0 = market.villagePeople();
					BlockPos bed = null;
					int radius0 = TradeExpansionConfig.get().market.levelRadius;
					try {
						// the test area is loaded farther than 64 blocks: look for a chunk that is not, and widen the village to it
						for (int d = 16; d <= 1024 && bed == null; d += 16) {
							BlockPos p = market.center().offset(-d, 0, 0);
							if (!world.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.pack(p.getX() >> 4, p.getZ() >> 4))) bed = p;
						}
						that(bed != null, "every chunk around the market is loaded");
						int wide = market.center().getX() - bed.getX() + 8;
						c.config(cfg -> cfg.market.levelRadius = wide);
						for (int i = 0; i < 3; i++) {
							spawned.add(worker(c, stall.offset(3, 0, i - 1), net.minecraft.world.entity.npc.villager.VillagerProfession.FARMER, 4));
						}
						com.akf.tradeexpansion.market.MarketFactory.resize(world, market, List.of());
						int full = market.villagePeople();
						var work = java.util.Map.copyOf(market.villageWork());
						that(full >= 3 && work.getOrDefault("farmer", 0) >= 12, "3 farmers counted as %d people, %s", full, work);
						int goods = market.regularGoods().size();
						world.getPoiManager().add(bed, net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME);
						spawned.get(0).discard();
						spawned.get(1).discard();
						market.setLastLevelCheckGameTime(-5);
						com.akf.tradeexpansion.market.MarketFactory.resize(world, market, List.of());
						equal(full, market.villagePeople(), "people while a bed's chunk is not loaded");
						that(market.villageWork().equals(work), "work while a bed's chunk is not loaded: %s, before %s", market.villageWork(), work);
						equal(goods, market.regularGoods().size(), "goods while a bed's chunk is not loaded");
						equal(-5L, market.lastLevelCheckGameTime(), "the time of the last measuring");
						world.getPoiManager().remove(bed);
						bed = null;
						com.akf.tradeexpansion.market.MarketFactory.resize(world, market, List.of());
						equal(full - 2, market.villagePeople(), "people with the village loaded");
						that(market.lastLevelCheckGameTime() != -5L, "the time of the last measuring stays with the village loaded");
					} finally {
						c.config(cfg -> cfg.market.levelRadius = radius0);
						if (bed != null && world.getPoiManager().exists(bed, h -> true)) world.getPoiManager().remove(bed);
						spawned.forEach(Villager::discard);
						market.setVillageWork(work0, skilled0);
						market.setVillagePeople(people0);
					}
				})));
		cases.add(ServerCase.partial("staple_goods", List.of("70-1", "70-2"),
				"新しい市場が鉄・金インゴット・革を必ず扱い、商品数はその分だけ多いこと。前からある市場（3品が無い・休止中・本日の掘り出し物のどれか）にも足されて、休止中の品は前の状態のまま戻ること。"
						+ "市場が縮んでも3品は残ること。設定 market.staples を空にすると目標の商品数が3つ減り、市場の規模を測り直した時に商品も減ること（ワールドを開いた時に足す所は見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					var factory = List.of("iron_ingot", "gold_ingot", "leather").stream().map(TradeExpansion::id).toList();
					that(market.regularGoods().containsAll(factory), "a new market lacks a staple: %s", market.regularGoods());
					com.akf.tradeexpansion.market.MarketFactory.resize(c.level(), market, List.of());
					int target = com.akf.tradeexpansion.market.MarketFactory.goodsTarget(market, market.level());
					equal(target, market.regularGoods().size(), "goods with the staples");
					// a market from before: one never listed, one shelved, one today's special
					double factor = market.good(factory.get(1)).priceFactor();
					market.removeGood(factory.get(0));
					market.shelve(factory.get(1));
					market.specials().add(factory.get(2));
					that(com.akf.tradeexpansion.market.MarketFactory.ensureStaples(c.level(), market, List.of()), "nothing was added");
					that(market.regularGoods().containsAll(factory), "an old market lacks a staple: %s", market.regularGoods());
					that(market.good(factory.get(1)).priceFactor() == factor && !market.shelvedGoods().contains(factory.get(1)), "the shelved good did not come back as it was");
					that(!market.isSpecial(factory.get(2)), "a staple is still a special");
					equal(target, market.regularGoods().size(), "goods after adding the staples");
					that(!com.akf.tradeexpansion.market.MarketFactory.ensureStaples(c.level(), market, List.of()), "added twice");
					// it shrinks: the staples (now the last in the list) stay
					var saved = TradeExpansionConfig.get().market;
					int min = saved.minGoods, max = saved.maxGoods;
					try {
						c.config(cfg -> { cfg.market.minGoods = 4; cfg.market.maxGoods = 4; });
						com.akf.tradeexpansion.market.MarketFactory.resize(c.level(), market, List.of());
						int small = com.akf.tradeexpansion.market.MarketFactory.goodsTarget(market, market.level());
						that(small < target, "the target did not shrink: %s", small);
						equal(small, market.regularGoods().size(), "goods of the smaller market");
						that(market.regularGoods().containsAll(factory), "a staple was shelved: %s", market.regularGoods());
						c.config(cfg -> cfg.market.staples = new ArrayList<>());
						equal(small - 3, com.akf.tradeexpansion.market.MarketFactory.goodsTarget(market, market.level()), "goods target without staples");
						com.akf.tradeexpansion.market.MarketFactory.resize(c.level(), market, List.of());
						equal(small - 3, market.regularGoods().size(), "goods without staples");
					} finally {
						c.config(cfg -> {
							cfg.market.minGoods = min;
							cfg.market.maxGoods = max;
							cfg.market.staples = new ArrayList<>(factory.stream().map(Identifier::toString).toList());
						});
						com.akf.tradeexpansion.market.MarketFactory.resize(c.level(), market, List.of());
					}
				})));
		cases.add(partial("village_trait", List.of("64-4"),
				"職業に合う品の基準価格が 1 − 0.01 × レベルの合計（最大 15% 引き）になり（農民 Lv10 で小麦 ×0.9、基準価格の比でも）、一番多い職業の系統が村の特徴（農の村・鍛冶の村）になってスナップショットに入ること。"
						+ "熟練者（Lv4 以上）の防具鍛冶2人を置いて市場の規模を測り直すと熟練の数が数えられ、品の数の目標が2つ増えて防具鍛冶の品が並ぶこと。設定 villager.production を切ると値段・特徴・増える品が無くなること"
						+ "（タイトルのツールチップの見た目は見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					Identifier wheat = TradeExpansion.id("wheat");
					var before = new java.util.HashMap<>(market.villageWork());
					var beforeSkilled = new java.util.HashMap<>(market.villageSkilled());
					List<Villager> spawned = new ArrayList<>();
					try {
						market.setVillageWork(java.util.Map.of("farmer", 10), java.util.Map.of());
						double p = com.akf.tradeexpansion.market.VillageWork.priceMultiplier(market, wheat);
						that(Math.abs(p - 0.9) < 1e-9, "wheat price × %s", p);
						equal(1, com.akf.tradeexpansion.market.VillageWork.trait(market).equals("farm") ? 1 : 0, "the trait is farm");
						market.setVillageWork(java.util.Map.of("farmer", 60), java.util.Map.of());
						that(Math.abs(com.akf.tradeexpansion.market.VillageWork.priceMultiplier(market, wheat) - 0.85) < 1e-9, "wheat not capped at ×0.85");
						market.setVillageWork(java.util.Map.of("farmer", 10), java.util.Map.of());
						c.openStall(player, stall);
						that("farm".equals(c.lastSnapshot(player).villageTrait()), "the snapshot's trait: %s", c.lastSnapshot(player).villageTrait());
						player.closeContainer();
						double withWork = market.basePriceFor(wheat); // after the stall touched the market (shortages, trends)
						c.config(cfg -> cfg.villager.production = false);
						double without = market.basePriceFor(wheat);
						that(Math.abs(withWork / without - 0.9) < 1e-6, "B of wheat %s with, %s without", withWork, without);
						that(com.akf.tradeexpansion.market.VillageWork.trait(market).isEmpty(), "a trait with villager.production off");
						c.config(cfg -> cfg.villager.production = true);

						// skilled armorers add their goods
						var armor = com.akf.tradeexpansion.core.VillageWorkMath.GOODS.get("armorer").stream().map(TradeExpansion::id).toList();
						long listedBefore = armor.stream().filter(market.regularGoods()::contains).count();
						int skilled0 = com.akf.tradeexpansion.market.VillageWork.count(c.level(), market.center()).skilled().values().stream().mapToInt(Integer::intValue).sum();
						spawned.add(worker(c, stall.offset(3, 0, 3), net.minecraft.world.entity.npc.villager.VillagerProfession.ARMORER, 4));
						spawned.add(worker(c, stall.offset(-3, 0, 3), net.minecraft.world.entity.npc.villager.VillagerProfession.ARMORER, 5));
						com.akf.tradeexpansion.market.MarketFactory.resize(c.level(), market, List.of());
						that(market.villageSkilled().getOrDefault("armorer", 0) >= 2, "skilled armorers: %s", market.villageSkilled());
						equal(Math.min(skilled0 + 2, 3), com.akf.tradeexpansion.market.VillageWork.extraGoods(market), "extra goods");
						long listedAfter = armor.stream().filter(market.regularGoods()::contains).count();
						that(listedAfter >= Math.min(armor.size(), listedBefore + 2), "armorer goods listed %s -> %s: %s", listedBefore, listedAfter, market.regularGoods());
						int target = com.akf.tradeexpansion.market.MarketFactory.goodsTarget(market, market.level());
						c.config(cfg -> cfg.villager.production = false);
						equal(target - Math.min(skilled0 + 2, 3), com.akf.tradeexpansion.market.MarketFactory.goodsTarget(market, market.level()), "goods target with production off");
					} finally {
						c.config(cfg -> cfg.villager.production = true);
						spawned.forEach(Villager::discard);
						market.setVillageWork(before, beforeSkilled);
					}
				})));
		cases.add(partial("village_shopping", List.of("64-6"),
				"市場の規模を測る時に無職を含めた村人の数が数えられ、村人の数 × 1人の量（パン 0.2個）を毎日買う品（パン）は、基準価格が買い続けた時の相場の分（上限 ×1.2）上がり、"
						+ "入荷が1日に買う分だけ遅く（元の 1/4 まで）、余った在庫の減りが速くなること。要らない品（ダイヤモンド）は変わらず、スナップショットに1日の量と倍率が入り、"
						+ "設定 villager.shopping を切ると元に戻ること（ツールチップの見た目と、長く遊んだ時の在庫の減り方は見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					Identifier bread = TradeExpansion.id("bread");
					Identifier diamond = TradeExpansion.id("diamond");
					int people0 = market.villagePeople();
					List<Villager> spawned = new ArrayList<>();
					try {
						int counted0 = com.akf.tradeexpansion.market.VillageWork.count(c.level(), market.center()).people();
						spawned.add(worker(c, stall.offset(3, 0, 3), net.minecraft.world.entity.npc.villager.VillagerProfession.NONE, 1));
						spawned.add(worker(c, stall.offset(-3, 0, 3), net.minecraft.world.entity.npc.villager.VillagerProfession.FARMER, 1));
						equal(counted0 + 2, com.akf.tradeexpansion.market.VillageWork.count(c.level(), market.center()).people(), "villagers counted");
						market.setVillagePeople(20);
						that(Math.abs(com.akf.tradeexpansion.market.VillageWork.shoppingPerDay(market, bread) - 4.0) < 1e-9, "bread a day: %s",
								com.akf.tradeexpansion.market.VillageWork.shoppingPerDay(market, bread));
						that(com.akf.tradeexpansion.market.VillageWork.shoppingPerDay(market, diamond) == 0, "diamond is bought");
						if (market.good(bread) == null) market.addGood(bread, new com.akf.tradeexpansion.core.GoodState(1.0, 0, 16, 0L));
						c.openStall(player, stall); // touches the market first (shortages, trends), so B stays put below
						var view = c.lastSnapshot(player).goods().stream().filter(g -> g.goods().equals(bread)).findFirst().orElseThrow();
						that(Math.abs(view.shoppingPerDay() - 4.0) < 1e-9 && view.shoppingPriceMultiplier() > 1.0, "the snapshot's shopping: %s / %s",
								view.shoppingPerDay(), view.shoppingPriceMultiplier());
						player.closeContainer();
						var on = market.params(bread);
						c.config(cfg -> cfg.villager.shopping = false);
						var off = market.params(bread);
						c.config(cfg -> cfg.villager.shopping = true);
						double rise = on.basePrice() / off.basePrice();
						that(rise > 1.0 && rise <= 1.2 + 1e-6, "B of bread %s with, %s without", on.basePrice(), off.basePrice());
						that(Math.abs(rise - view.shoppingPriceMultiplier()) < 1e-3, "rise %s, shown %s", rise, view.shoppingPriceMultiplier());
						double r = com.akf.tradeexpansion.core.VillageWorkMath.shoppingRestock(off.restockPerDay(), 4.0);
						that(Math.abs(on.restockPerDay() - r) < 1e-9, "r of bread %s with, %s without", on.restockPerDay(), off.restockPerDay());
						that(Math.abs(on.consumePerDay() - (off.consumePerDay() + 4.0)) < 1e-9, "c of bread %s with, %s without", on.consumePerDay(), off.consumePerDay());
					} finally {
						c.config(cfg -> cfg.villager.shopping = true);
						spawned.forEach(Villager::discard);
						market.setVillagePeople(people0);
					}
				})));
		cases.add(partial("village_goals", List.of("64-10", "64-13", "64-14"),
				"村人が3人以上いる市場は、触れた時に作業目標を1つ出すこと。資材は足りない分だけ受け取り（骨粉 40個のうち 32個）、コインは残りの額まで（1,000c のうち 500c）受け取ること。"
						+ "全部そろうと作業場（畑）が Lv1 になり、手伝った人に発展度 300・評判 60 が入り、完成のチャットが届き、別の目標が出ること。畑の品（小麦）の目標在庫と入荷が ×1.25 になり、"
						+ "村人の仕事に農民 Lv5 分として数えられ（村の特徴にも）、市場の品の数の目標が1つ増え、スナップショットに目標と作業場が入ること。"
						+ "設定 villager.goals を切ると目標が出ず効果も無くなること。完成すると、いちばん多く手伝った人の名前で掲示板のニュースに出ること。"
						+ "作業場の飾りが市場の近くの空き地（屋台の隣でなく、ほかの飾りと重ならない所）に置かれ、畑の飾りに耕地・水・小麦があり、6つの作業目標どれにも飾りがあり、設定 villager.goalDecor を切ると置かれないこと（画面の表示と、長く遊んだ時の目標の替わり方、飾りの見た目は見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					Identifier farm = TradeExpansion.id("farm");
					Identifier wheat = TradeExpansion.id("wheat");
					c.config(cfg -> cfg.villager.goalDecor = false); // the decor is checked on its own below (it changes the shared world)
					int people0 = market.villagePeople();
					var sites0 = new java.util.LinkedHashMap<>(market.workSites());
					Market.Goal goal0 = market.goal();
					var feats0 = new java.util.ArrayList<>(market.feats());
					long now = c.now();
					long today = Math.floorDiv(now, com.akf.tradeexpansion.core.PriceModel.TICKS_PER_DAY);
					try {
						market.workSites().clear();
						market.setGoal(null);
						market.setVillagePeople(2);
						that(!com.akf.tradeexpansion.development.WorkGoalService.refresh(c.level(), market, now) && market.goal() == null, "a goal with 2 villagers: %s", market.goal());
						market.setVillagePeople(5);
						that(com.akf.tradeexpansion.development.WorkGoalService.refresh(c.level(), market, now) && market.goal() != null, "no goal with 5 villagers");
						equal(1, market.goal().level(), "level of the first goal");
						that(!com.akf.tradeexpansion.development.WorkGoalService.refresh(c.level(), market, now), "the goal changed on the same day");

						market.setGoal(new Market.Goal(farm, 1, today, java.util.Map.of(), 0, List.of()));
						c.openStall(player, stall);
						c.emptyInventory(player);
						ServerCases.giveItemsOutsideHotbar(player, Items.BONE_MEAL, 40);
						var r = dev(c, player, market, DevelopmentRequestC2S.Action.GOAL_ITEMS, 0, "");
						that(r.result() == TradeResult.SUCCESS, "giving materials gave %s", r.result());
						equal(32, r.amount(), "materials taken");
						equal(32, market.goal().given().getOrDefault("minecraft:bone_meal", 0), "bone meal given");
						equal(8, player.getInventory().countItem(Items.BONE_MEAL), "bone meal left");
						that(dev(c, player, market, DevelopmentRequestC2S.Action.GOAL_ITEMS, 0, "").result() == TradeResult.NOTHING_TO_DONATE, "giving bone meal again was taken");
						c.giveMoney(player, 1_000);
						long money = c.balance(player);
						r = dev(c, player, market, DevelopmentRequestC2S.Action.GOAL_COINS, 1_000, "");
						that(r.result() == TradeResult.SUCCESS, "giving coins gave %s", r.result());
						equal(500, r.amount(), "coins taken");
						equal(money - 500, c.balance(player), "money after giving coins");
						that(market.goal() != null && market.goal().id().equals(farm) && market.workSites().isEmpty(), "finished too early: %s", market.goal());

						double points = points(c, market);
						double rep = com.akf.tradeexpansion.market.Reputation.points(market, player.getUUID(), c.now());
						ServerCases.giveItemsOutsideHotbar(player, Items.WHEAT_SEEDS, 64);
						ServerCases.giveItemsOutsideHotbar(player, Items.IRON_HOE, 1);
						ServerCases.giveItemsOutsideHotbar(player, Items.STONE_HOE, 1);
						r = dev(c, player, market, DevelopmentRequestC2S.Action.GOAL_ITEMS, 0, "");
						that(r.result() == TradeResult.SUCCESS && r.amount() == 66, "giving the rest gave %s (%s)", r.result(), r.amount());
						equal(1, market.workSites().getOrDefault(farm, 0), "farm level");
						that(market.goal() != null && !market.goal().id().equals(farm), "the next goal: %s", market.goal());
						that(Math.abs(points(c, market) - points - 300) < 1e-6, "development +%s", points(c, market) - points);
						double gained = com.akf.tradeexpansion.market.Reputation.points(market, player.getUUID(), c.now()) - rep;
						that(gained > 0 && Math.abs(gained - 60) < 1e-6, "reputation +%s", gained);
						that(c.gotMessage(player, "message.ak_trade_expansion.work_goal.finished"), "no finished message: %s", c.messages(player));
						// 64-13: the news on the board, named after the one who gave the most
						that(market.feats().stream().anyMatch(f -> f.kind() == com.akf.tradeexpansion.adventure.Feat.Kind.WORK_GOAL
								&& f.player().equals(player.getPlainTextName()) && f.structure().equals(java.util.Optional.of(farm))), "no work goal feat: %s", market.feats());
						c.forget(player);
						com.akf.tradeexpansion.board.BoardService.handle(player, new com.akf.tradeexpansion.network.BoardRequestC2S(market.id()));
						var boards = c.payloads(player, com.akf.tradeexpansion.network.BoardS2C.class);
						that(!boards.isEmpty() && boards.getLast().feats().stream().anyMatch(f -> f.kind() == com.akf.tradeexpansion.adventure.Feat.Kind.WORK_GOAL.ordinal()
								&& f.marketId() == market.id() && f.daysAgo() == 0), "no work goal news on the board: %s", boards.isEmpty() ? "none" : boards.getLast().feats());
						market.setVillagePeople(5); // resize counted the test's villagers again

						that(Math.abs(com.akf.tradeexpansion.development.WorkGoalService.stockMultiplier(market, wheat) - 1.25) < 1e-9, "wheat T × %s", com.akf.tradeexpansion.development.WorkGoalService.stockMultiplier(market, wheat));
						that(Math.abs(com.akf.tradeexpansion.development.WorkGoalService.restockMultiplier(market, wheat) - 1.25) < 1e-9, "wheat r × %s", com.akf.tradeexpansion.development.WorkGoalService.restockMultiplier(market, wheat));
						that(com.akf.tradeexpansion.development.WorkGoalService.restockMultiplier(market, TradeExpansion.id("diamond")) == 1.0, "diamond changes");
						equal(5, com.akf.tradeexpansion.development.WorkGoalService.work(market, wheat), "wheat work");
						equal(5, com.akf.tradeexpansion.development.WorkGoalService.traitWork(market).getOrDefault("farmer", 0), "farmer levels of the trait");
						equal(1, com.akf.tradeexpansion.development.WorkGoalService.extraGoods(market), "extra goods");
						that(market.regularGoods().contains(wheat) || market.regularGoods().stream().anyMatch(com.akf.tradeexpansion.development.WorkGoalService.goods(market)::contains),
								"no farm goods listed: %s", market.regularGoods());
						var view = view(c, player, stall);
						that(view.goal().isPresent() && view.goal().get().id().equals(market.goal().id()), "the snapshot's goal: %s", view.goal());
						that(view.sites().size() == 1 && view.sites().getFirst().id().equals(farm) && view.sites().getFirst().level() == 1, "the snapshot's sites: %s", view.sites());
						player.closeContainer();
						if (market.good(wheat) == null) market.addGood(wheat, new com.akf.tradeexpansion.core.GoodState(1.0, 0, 16, 0L));
						c.config(cfg -> {
							cfg.villager.production = false; // only the site's multipliers
							cfg.villager.shopping = false;
						});
						var on = market.params(wheat);
						c.config(cfg -> cfg.villager.goals = false);
						var off = market.params(wheat);
						that(Math.abs(on.targetStock() / off.targetStock() - 1.25) < 1e-6, "T of wheat %s with, %s without", on.targetStock(), off.targetStock());
						that(off.restockPerDay() == 0 || Math.abs(on.restockPerDay() / off.restockPerDay() - 1.25) < 1e-6, "r of wheat %s with, %s without",
								on.restockPerDay(), off.restockPerDay());
						that(!com.akf.tradeexpansion.development.WorkGoalService.enabled(market), "goals with villager.goals off");
						equal(0, com.akf.tradeexpansion.development.WorkGoalService.extraGoods(market), "extra goods with villager.goals off");
						that(com.akf.tradeexpansion.development.WorkGoalService.stockMultiplier(market, wheat) == 1.0, "wheat T with villager.goals off");
						c.config(cfg -> cfg.villager.goals = true);
						workSiteDecor(c, market, farm);
					} finally {
						market.workSites().clear();
						market.workSites().putAll(sites0);
						market.feats().clear();
						market.feats().addAll(feats0);
						market.setGoal(goal0);
						market.setVillagePeople(people0);
					}
				})));
		cases.add(partial("village_carts", List.of("64-8"),
				"村人のいる市場は1日に1回、近くの市場へ荷車を出し、こちらの目標在庫より多い品を相手の足りない分だけ運び（相手の目標まで）、運んだ分だけ"
						+ "こちらの安値と相手の高値が 0.5 ずつ戻る（0 を越えない）こと。帰りに相手の余りを持ち帰り、両方の市場に行き先と数が残り、スナップショットに入ること。"
						+ "同じ日の2回目は運ばず、設定 villager.transport を切ると運ばないこと（ツールチップの見た目と、長く遊んだ時の在庫の動きは見ていない）",
				ctx -> {
					BlockPos stall = ctx.center();
					BlockPos otherStall = stall.east(320); // beyond distance.minNewMarketDistance (256), within villager.transportRange (512)
					ctx.village(stall, 3, 0);
					ctx.floor(otherStall);
					ctx.village(otherStall, 3, 0);
					ctx.later(ServerCases.SETTLE, c -> {
						c.config(cfg -> cfg.market.newMarketRequires = com.akf.tradeexpansion.config.TradeExpansionConfig.NewMarketRequires.BEDS);
						ServerPlayer player = c.player(stall.south(2));
						c.placeStall(player, stall);
						Market a = c.marketAt(stall);
						ServerPlayer other = c.player(otherStall.south(2));
						c.placeStall(other, otherStall);
						Market b = c.marketAt(otherStall);
						that(a != null && b != null && a != b, "the markets were not founded: %s / %s %s", a, b, c.messages(other));
						long now = c.now();
						long today = Math.floorDiv(now, com.akf.tradeexpansion.core.PriceModel.TICKS_PER_DAY);
						var registry = com.akf.tradeexpansion.market.MarketRegistry.get(c.server());
						a.refresh(now);
						b.refresh(now);
						// every shared good at its target, so only the goods set below move
						Identifier there = null;
						Identifier back = null;
						for (Identifier id : a.goods().keySet()) {
							var def = com.akf.tradeexpansion.data.GoodsCatalog.get(id);
							var pa = a.params(id);
							var pb = b.params(id);
							if (def == null || pa == null || pb == null) continue;
							a.good(id).setStock(pa.targetStock());
							b.good(id).setStock(pb.targetStock());
							a.good(id).setPressure(0);
							b.good(id).setPressure(0);
							boolean fits = def.unit() == 1 && def.autoAdd().isEmpty() && !a.isSpecial(id) && !b.isSpecial(id) && pa.maxStock() < 1e9
									&& pb.maxStock() < 1e9 && pa.maxStock() >= pa.targetStock() + 10 && pb.maxStock() >= pb.targetStock() + 10
									&& pa.targetStock() >= 8 && pb.targetStock() >= 8;
							if (fits && there == null) there = id;
							else if (fits && back == null) back = id;
						}
						that(there != null && back != null, "no two goods both markets deal in: %s / %s", a.goods().keySet(), b.goods().keySet());
						var gThere = there;
						var gBack = back;
						double ta = a.params(gThere).targetStock();
						double tb = b.params(gThere).targetStock();
						a.good(gThere).setStock(ta + 10);
						a.good(gThere).setPressure(6);
						b.good(gThere).setStock(tb - 8);
						b.good(gThere).setPressure(-3);
						b.good(gBack).setStock(b.params(gBack).targetStock() + 5);
						a.good(gBack).setStock(a.params(gBack).targetStock() - 5);
						a.setVillagePeople(200);
						a.setCartDay(today - 1);
						that(com.akf.tradeexpansion.market.VillageCarts.apply(registry, a, now), "the carts did not run");
						that(Math.abs(a.good(gThere).stock() - (ta + 2)) < 1e-6 && Math.abs(b.good(gThere).stock() - tb) < 1e-6,
								"%s stock: %s / %s", gThere, a.good(gThere).stock(), b.good(gThere).stock());
						that(Math.abs(a.good(gThere).pressure() - 2) < 1e-6 && b.good(gThere).pressure() == 0,
								"%s pressure: %s / %s", gThere, a.good(gThere).pressure(), b.good(gThere).pressure());
						that(Math.abs(b.good(gBack).stock() - b.params(gBack).targetStock()) < 1e-6, "%s brought back: %s", gBack, b.good(gBack).stock());
						var cart = a.cart();
						that(cart != null && cart.partner() == b.id() && cart.sent() == 8 && cart.received() == 5 && cart.day() == today, "cart of a: %s", cart);
						that(b.cart() != null && b.cart().partner() == a.id() && b.cart().sent() == 5 && b.cart().received() == 8, "cart of b: %s", b.cart());
						that(!com.akf.tradeexpansion.market.VillageCarts.apply(registry, a, now), "the carts ran twice in a day");
						c.openStall(player, stall);
						var view = c.lastSnapshot(player).cart();
						that(view.isPresent() && view.get().sent() == 8 && view.get().received() == 5 && view.get().daysAgo() == 0, "the snapshot's cart: %s", view);
						player.closeContainer();
						// off: nothing moves
						a.good(gThere).setStock(ta + 10);
						b.good(gThere).setStock(tb - 8);
						a.setCartDay(today - 1);
						c.config(cfg -> cfg.villager.transport = false);
						com.akf.tradeexpansion.market.VillageCarts.apply(registry, a, now);
						that(Math.abs(b.good(gThere).stock() - (tb - 8)) < 1e-6, "carts ran with villager.transport off: %s", b.good(gThere).stock());
					});
				}));
		cases.add(partial("merchant_crest", List.of("62-1", "62-2", "62-3"),
				"自分が建てた倉庫の看板を模様のある旗で右クリックすると、建てた人と紋が覚えられて進捗「わが紋」が取れ、Lv2 に上げると建物の旗がすべてその旗（色と模様）になり、"
						+ "旗が物として落ちないこと。同じ旗でもう一度右クリックすると紋が外れて建物の元の旗に戻り、もう一度で掲げ直せること。"
						+ "そのあと建てた宿屋にも同じ紋が付き、ほかのプレイヤーが看板を旗で右クリックしても紋は変わらず断られること（見た目そのものは見ていない）",
				ctx -> town(ctx, (c, player, market, stall) -> {
					builder(c, player, market);
					buildAndComplete(c, player, market, WAREHOUSE);
					Facility f = market.facilities().get(WAREHOUSE);
					that(player.getUUID().equals(f.builder()), "the warehouse's builder is %s", f.builder());
					that(f.crest() == null, "a new warehouse has a crest");
					var pattern = c.level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BANNER_PATTERN)
							.getOrThrow(net.minecraft.world.level.block.entity.BannerPatterns.STRIPE_TOP);
					var patterns = new net.minecraft.world.level.block.entity.BannerPatternLayers(List.of(
							new net.minecraft.world.level.block.entity.BannerPatternLayers.Layer(pattern, net.minecraft.world.item.DyeColor.YELLOW)));
					ItemStack banner = new ItemStack(Items.BANNER.lime());
					banner.set(net.minecraft.core.component.DataComponents.BANNER_PATTERNS, patterns);
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, banner.copy());
					c.forget(player);
					c.click(player, f.core(), net.minecraft.core.Direction.UP);
					that(c.gotMessage(player, "message.ak_trade_expansion.crest.raised") || c.gotMessage(player, "message.ak_trade_expansion.crest.raised_later"),
							"no \"crest put up\" message: %s", c.messages(player));
					var crest = new com.akf.tradeexpansion.development.MerchantCrest.Crest(net.minecraft.world.item.DyeColor.LIME, patterns);
					that(crest.equals(f.crest()), "crest of the warehouse: %s", f.crest());
					var book = com.akf.tradeexpansion.notebook.Ledger.get(c.server()).find(player.getUUID());
					that(book != null && crest.equals(book.crest()), "the player's crest is not remembered");
					that(player.getMainHandItem().is(Items.BANNER.lime()) && player.getMainHandItem().getCount() == 1, "the banner was used up: %s", player.getMainHandItem());
					ServerAdvancementCases.done(c, player, "merchant_crest", "after putting up the crest");
					that(upgrade(c, player, market, WAREHOUSE, 1) == TradeResult.SUCCESS, "raising the warehouse to level 2 failed");
					c.command(player, "aktradeex development complete");
					equal(2, f.level(), "level after the raise");
					int[] seen = banners(c, f.box(), crest);
					that(seen[0] > 0, "the warehouse at level 2 has no banners");
					equal(seen[0], seen[1], "banners with the crest at level 2");
					AABB area = AABB.of(f.box()).inflate(4);
					that(c.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area, e -> e.getItem().getItem() instanceof net.minecraft.world.item.BannerItem).isEmpty(),
							"banners dropped as items when the warehouse was raised");

					c.forget(player);
					c.click(player, f.core(), net.minecraft.core.Direction.UP);
					that(c.gotMessage(player, "message.ak_trade_expansion.crest.removed"), "no \"crest taken down\" message: %s", c.messages(player));
					that(f.crest() == null && book.crest() == null, "the crest stayed after taking it down");
					seen = banners(c, f.box(), crest);
					equal(0, seen[1], "banners with the crest after taking it down");
					that(seen[0] > 0, "the banners are gone after taking the crest down");
					c.forget(player);
					c.click(player, f.core(), net.minecraft.core.Direction.UP);
					that(c.gotMessage(player, "message.ak_trade_expansion.crest.raised"), "no \"crest put up\" message the second time: %s", c.messages(player));
					seen = banners(c, f.box(), crest);
					equal(seen[0], seen[1], "banners with the crest after putting it up again");

					buildAndComplete(c, player, market, INN);
					Facility inn = market.facilities().get(INN);
					that(crest.equals(inn.crest()), "the inn built next has no crest: %s", inn.crest());

					ServerPlayer other = c.player(stall.above());
					other.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BANNER.red()));
					c.click(other, f.core(), net.minecraft.core.Direction.UP);
					that(c.gotMessage(other, "message.ak_trade_expansion.crest.not_builder"), "no \"not your building\" message: %s", c.messages(other));
					that(crest.equals(f.crest()), "another player changed the crest: %s", f.crest());
				})));
		return cases;
	}

	static TradeResult upgrade(ServerCtx c, ServerPlayer player, Market market, Identifier id, int branch) {
		return dev(c, player, market, DevelopmentRequestC2S.Action.UPGRADE, branch, id.toString()).result();
	}

	/** Banners in the box: {all, with the crest}. */
	private static int[] banners(ServerCtx c, BoundingBox box, com.akf.tradeexpansion.development.MerchantCrest.Crest crest) {
		int[] n = new int[2];
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (!(c.level().getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.AbstractBannerBlock b)) continue;
			n[0]++;
			if (b.getColor() == crest.base() && c.level().getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.BannerBlockEntity be
					&& be.getPatterns().equals(crest.patterns())) {
				n[1]++;
			}
		}
		return n;
	}

	private static BlockPos chestIn(ServerCtx c, BoundingBox box) {
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (c.level().getBlockEntity(p) instanceof ChestBlockEntity) return p.immutable();
		}
		throw new AutotestCheck.Failed("the building has no chest");
	}

	private static int solidBlocks(ServerCtx c, BoundingBox box) {
		int n = 0;
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (!c.level().getBlockState(p).isAir()) n++;
		}
		return n;
	}

	private static int villagers(ServerCtx c, Market market) {
		return c.level().getEntitiesOfClass(Villager.class, new AABB(market.center()).inflate(48, 12, 48)).size();
	}

	/**
	 * 64-14 (v1.57): the decor of each work site goes up on a free place near the market (not next to the stall, not
	 * over another one), with the blocks of its data (the farm's field, water and crops), and not with
	 * {@code villager.goalDecor} off. Everything put up is taken down again.
	 */
	private static void workSiteDecor(ServerCtx c, Market market, Identifier farm) {
		List<com.akf.tradeexpansion.development.WorkSiteDecor.Placed> placed = new java.util.ArrayList<>();
		try {
			that(com.akf.tradeexpansion.development.WorkSiteDecor.onSiteRaised(c.level(), market, farm) == null, "decor with villager.goalDecor off");
			c.config(cfg -> cfg.villager.goalDecor = true);
			var first = com.akf.tradeexpansion.development.WorkSiteDecor.onSiteRaised(c.level(), market, farm);
			that(first != null, "no decor for the farm");
			placed.add(first);
			int farmland = 0, water = 0, wheat = 0;
			for (BlockPos p : BlockPos.betweenClosed(first.box().minX(), first.box().minY(), first.box().minZ(), first.box().maxX(), first.box().maxY(), first.box().maxZ())) {
				var state = c.level().getBlockState(p);
				if (state.is(net.minecraft.world.level.block.Blocks.FARMLAND)) farmland++;
				if (state.is(net.minecraft.world.level.block.Blocks.WATER)) water++;
				if (state.is(net.minecraft.world.level.block.Blocks.WHEAT)) wheat++;
			}
			equal(14, farmland, "farmland of the farm's decor");
			equal(1, water, "water of the farm's decor");
			equal(5, wheat, "wheat of the farm's decor");
			int radius = com.akf.tradeexpansion.development.Development.siteRadius(market);
			BlockPos center = market.center();
			for (Identifier id : com.akf.tradeexpansion.data.WorkGoals.all().keySet()) {
				that(com.akf.tradeexpansion.data.WorkGoals.get(id).decor().isPresent(), "no decor in the data of %s", id);
				var next = com.akf.tradeexpansion.development.WorkSiteDecor.onSiteRaised(c.level(), market, id);
				that(next != null, "no place for the decor of %s", id);
				for (var other : placed) that(!other.box().intersects(next.box()), "the decor of %s %s is over another %s", id, next.box(), other.box());
				placed.add(next);
			}
			for (var p : placed) {
				var box = p.box();
				double dx = (box.minX() + box.maxX()) / 2.0 - center.getX();
				double dz = (box.minZ() + box.maxZ()) / 2.0 - center.getZ();
				double distance = Math.sqrt(dx * dx + dz * dz);
				that(distance >= com.akf.tradeexpansion.development.WorkSiteDecor.MIN_DISTANCE - 3 && distance <= radius + 8,
						"a decor %s is %.1f from the center (radius %d)", box, distance, radius);
				for (BlockPos s : market.stalls()) that(!box.inflatedBy(1).isInside(s), "a decor %s is at the stall %s", box, s);
			}
		} finally {
			for (int i = placed.size() - 1; i >= 0; i--) {
				var before = new java.util.ArrayList<>(placed.get(i).before().entrySet());
				for (int j = before.size() - 1; j >= 0; j--) c.level().setBlock(before.get(j).getKey(), before.get(j).getValue(), 2 | 16);
			}
		}
	}
}
