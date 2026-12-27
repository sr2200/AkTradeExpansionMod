package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.block.ShopShelfBlockEntity;
import com.akf.tradeexpansion.client.ShopBuyScreen;
import com.akf.tradeexpansion.client.ShopScreen;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.core.ShopMath;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.shop.ShopService;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Client cases of player shops (design AA): the shop shelf's screen with the market price, the three suggested prices
 * and the takings (checklist 61-3), a suggested price pressed (sent to the server), and the screen at every size in
 * Japanese and English (61-9); another player's shelf bought from (61-10, 61-13). The shelf is placed and stocked on the
 * server and removed at the end.
 */
final class ClientShopCases {
	private ClientShopCases() {
	}

	private static final String S = "screen.ak_trade_expansion.shop.";
	private static final int[][] SIZES = {{854, 480, 0}, {1920, 1080, 1}, {1920, 1080, 2}, {1920, 1080, 3}, {1920, 1080, 4}};
	private static final long TILL = 1_234;

	private static String text(String key, Object... args) {
		return Component.translatable(key, args).getString();
	}

	private static String squeeze(String s) {
		return s.replaceAll("\\s", "").replace("…", "");
	}

	private static void resize(ClientGameTestContext context, int[] size) {
		context.getInput().resizeWindow(size[0], size[1]);
		context.runOnClient(client -> {
			client.options.guiScale().set(size[2]);
			client.resizeGui();
		});
		context.waitTicks(3);
	}

	private static void resetWindow(ClientGameTestContext context) {
		context.getInput().resizeWindow(854, 480);
		context.runOnClient(client -> {
			client.options.guiScale().set(0);
			client.resizeGui();
		});
		ClientChecklistTests.setLanguage(context, ClientChecklistTests.LANGUAGE);
		mouseAway(context);
		context.setScreen(() -> null);
	}

	/** A plain goods of the market with a low market price. */
	private static Identifier cheapGood(MinecraftServer server, Market market) {
		Identifier best = null;
		double bestValue = Double.MAX_VALUE;
		for (Identifier id : market.regularGoods()) {
			GoodsDefinition def = GoodsCatalog.get(id);
			if (def == null || def.components().isPresent() || BuiltInRegistries.ITEM.getValue(def.item()) == Items.AIR) continue;
			ShopService.Reference ref = ShopService.reference(server, market, new ItemStack(BuiltInRegistries.ITEM.getValue(def.item())));
			if (!id.equals(ref.goodsId()) || ref.value() < 2 || ref.value() >= bestValue) continue;
			best = id;
			bestValue = ref.value();
		}
		check(best != null, "market #%d has no cheap goods", market.id());
		return best;
	}

	/** The shelf placed next to the stall, owned by the player, with goods in slot 0 and takings. */
	private static BlockPos placeShelf(Session s) {
		BlockPos stall = s.stall;
		return s.world.getServer().computeOnServer(server -> {
			ServerLevel level = server.overworld();
			BlockPos pos = null;
			for (BlockPos p : List.of(stall.east(2), stall.west(2), stall.north(2), stall.east(3), stall.west(3))) {
				if (level.getBlockState(p).isAir()) {
					pos = p;
					break;
				}
			}
			check(pos != null, "no room for the shop shelf next to %s", stall);
			level.setBlock(pos, ModBlocks.SHOP_SHELF.defaultBlockState(), 3);
			ShopShelfBlockEntity shelf = (ShopShelfBlockEntity) level.getBlockEntity(pos);
			shelf.setOwner(player(server));
			ShopService.update(level, shelf, false);
			Market market = market(server, stall);
			Item item = BuiltInRegistries.ITEM.getValue(GoodsCatalog.get(cheapGood(server, market)).item());
			shelf.container().setItem(0, new ItemStack(item, 32));
			ShopService.prepare(level, shelf);
			shelf.addTill(TILL);
			return pos;
		});
	}

	private static ShopScreen open(Session s, BlockPos pos) {
		ClientGameTestContext context = s.context;
		context.setScreen(() -> null);
		s.world.getServer().runOnServer(server -> {
			ServerLevel level = server.overworld();
			ShopService.open(level, player(server), (ShopShelfBlockEntity) level.getBlockEntity(pos));
		});
		context.waitForScreen(ShopScreen.class);
		ShopScreen screen = context.computeOnClient(client -> (ShopScreen) client.gui.screen());
		context.waitFor(client -> get(screen, "data") != null, 100);
		context.waitTicks(2);
		return screen;
	}

	private static String panel(ClientGameTestContext context, ShopScreen screen) {
		mouseAway(context);
		int px = context.computeOnClient(c -> leftPos(screen) + constant(ShopScreen.class, "PANEL_X"));
		return squeeze(String.join("", strings(TextRecorder.capture(context).stream().filter(t -> t.x0() >= px).toList())));
	}

	private static void removeShelf(Session s, BlockPos pos) {
		s.world.getServer().runOnServer(server -> {
			ServerLevel level = server.overworld();
			if (level.getBlockEntity(pos) instanceof ShopShelfBlockEntity shelf) {
				shelf.container().clearContent();
				shelf.takeTill();
			}
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		});
	}

	/**
	 * 61-3: the panel shows the selected goods' market price and the takings; the three suggested buttons show their
	 * price; pressing "高く売る" sets the slot's price on the server to 120% of the market price. 61-9: the screen at
	 * every size in Japanese and English has no overlapping text.
	 */
	static void screen(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos pos = placeShelf(s);
		List<String> problems = new ArrayList<>();
		try {
			ShopScreen screen = open(s, pos);
			double reference = s.world.getServer().computeOnServer(server -> {
				ServerLevel level = server.overworld();
				ShopShelfBlockEntity shelf = (ShopShelfBlockEntity) level.getBlockEntity(pos);
				return ShopService.reference(server, market(server, s.stall), shelf.container().getItem(0)).value();
			});
			String panel = panel(context, screen);
			String ref = squeeze(text(S + "reference", CoinItem.formatCopper(Math.round(reference))));
			check(panel.contains(ref), "the panel does not show \"%s\": %s", ref, panel);
			for (String line : List.of(text(S + "reference.unlisted", CoinItem.formatCopper(1234)), text(S + "reference.unknown"))) { // v1.86: not shrunk
				int width = context.computeOnClient(c -> c.font.width(line));
				check(width <= constant(ShopScreen.class, "PANEL_W") - 8, "\"%s\" is %s wide: it is shrunk", line, width);
			}
			String till = squeeze(text(S + "till", CoinItem.formatCopper(TILL)));
			check(panel.contains(till), "the panel does not show the takings \"%s\": %s", till, panel);
			Button[] tiers = context.computeOnClient(c -> (Button[]) get(screen, "tierButtons"));
			for (ShopMath.Tier tier : ShopMath.Tier.values()) {
				String label = context.computeOnClient(c -> tiers[tier.ordinal()].getMessage().getString());
				String price = CoinItem.formatCopper(ShopMath.tierPrice(reference, tier));
				check(label.contains(price), "the %s button does not show %s: %s", tier, price, label);
			}
			screenshot(context, result, "61-3_shop_screen");

			// Pressing a suggested price sets it on the server.
			long high = ShopMath.tierPrice(reference, ShopMath.Tier.HIGH);
			clickWidget(context, tiers[ShopMath.Tier.HIGH.ordinal()]);
			context.waitTicks(5);
			long serverPrice = s.world.getServer().computeOnServer(server ->
					((ShopShelfBlockEntity) server.overworld().getBlockEntity(pos)).listing(0).price);
			check(serverPrice == high, "after \"高く売る\" the price is %d, not %d", serverPrice, high);
			String box = context.computeOnClient(c -> ((net.minecraft.client.gui.components.EditBox) get(screen, "priceBox")).getValue());
			check(box.equals(Long.toString(high)), "the price box shows %s, not %d", box, high);
			context.setScreen(() -> null);

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				ShopScreen sized = open(s, pos);
				for (int[] size : SIZES) {
					resize(context, size);
					String where = String.format("%s %dx%d GUI %s shop", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					if (language.equals("en_us") && size == SIZES[0]) screenshot(context, result, "61-9_shop_en");
				}
				context.setScreen(() -> null);
			}
		} finally {
			resetWindow(context);
			removeShelf(s, pos);
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static final String B = "screen.ak_trade_expansion.shop_buy.";

	/** A shelf of another player next to the stall, with two goods for sale. */
	private static BlockPos placeOthersShelf(Session s) {
		BlockPos stall = s.stall;
		return s.world.getServer().computeOnServer(server -> {
			ServerLevel level = server.overworld();
			BlockPos pos = null;
			for (BlockPos p : List.of(stall.north(2), stall.east(2), stall.west(2), stall.east(3), stall.west(3))) {
				if (level.getBlockState(p).isAir()) {
					pos = p;
					break;
				}
			}
			check(pos != null, "no room for the shop shelf next to %s", stall);
			level.setBlock(pos, ModBlocks.SHOP_SHELF.defaultBlockState(), 3);
			ShopShelfBlockEntity shelf = (ShopShelfBlockEntity) level.getBlockEntity(pos);
			shelf.setOwner(UUID.nameUUIDFromBytes("autotest-shopkeeper".getBytes()), "Shopkeeper");
			ShopService.update(level, shelf, false);
			Market market = market(server, stall);
			Item item = BuiltInRegistries.ITEM.getValue(GoodsCatalog.get(cheapGood(server, market)).item());
			shelf.container().setItem(0, new ItemStack(item, 20));
			shelf.container().setItem(4, new ItemStack(Items.DIAMOND_SWORD));
			ShopService.prepare(level, shelf);
			if (shelf.listing(4).price <= 0) shelf.listing(4).price = 500;
			WalletService.give(player(server), 100_000);
			return pos;
		});
	}

	/**
	 * 61-10: another player's shelf opens the buy screen with the goods, their price and stock; "1個買う" buys one (the
	 * shelf has one fewer, the status line says so). 61-13: the buy screen at every size in Japanese and English has no
	 * overlapping text.
	 */
	static void buyScreen(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		BlockPos pos = placeOthersShelf(s);
		List<String> problems = new ArrayList<>();
		try {
			ShopBuyScreen screen = openBuy(s, pos);
			long serverMoney = s.world.getServer().computeOnServer(server -> WalletService.balance(player(server)));
			long clientMoney = context.computeOnClient(c -> WalletService.balance(c.player));
			check(serverMoney == clientMoney, "the client sees %d in cash, the server %d (the inventory does not sync)", clientMoney, serverMoney);
			long price = s.world.getServer().computeOnServer(server ->
					((ShopShelfBlockEntity) server.overworld().getBlockEntity(pos)).listing(0).price);
			String all = squeeze(String.join("", strings(TextRecorder.capture(context))));
			String row = squeeze(text(B + "row", CoinItem.formatCopper(price), 20));
			check(all.contains(row), "the list does not show \"%s\": %s", row, all);
			String each = squeeze(text(B + "price", CoinItem.formatCopper(price)));
			check(all.contains(each), "the panel does not show \"%s\": %s", each, all);
			screenshot(context, result, "61-10_shop_buy");

			Button one = context.computeOnClient(c -> (Button) get(screen, "oneButton"));
			clickWidget(context, one);
			context.waitTicks(5);
			int left = s.world.getServer().computeOnServer(server ->
					((ShopShelfBlockEntity) server.overworld().getBlockEntity(pos)).container().getItem(0).getCount());
			check(left == 19, "after \"1個買う\" the shelf has %d, not 19", left);
			context.waitTicks(2);
			mouseAway(context);
			String after = squeeze(String.join("", strings(TextRecorder.capture(context))));
			check(after.contains(squeeze(text(B + "row", CoinItem.formatCopper(price), 19))), "the list was not updated: %s", after);
			String funds = squeeze(text(B + "funds", CoinItem.formatCopper(serverMoney - price)));
			check(after.contains(funds), "the cash shown is not \"%s\": %s", funds, after);
			Component name = s.world.getServer().computeOnServer(server ->
					((ShopShelfBlockEntity) server.overworld().getBlockEntity(pos)).container().getItem(0).getHoverName());
			String bought = squeeze(Component.translatable("message.ak_trade_expansion.shop.bought", name, 1, CoinItem.formatCopper(price)).getString());
			check(after.contains(bought), "no purchase message \"%s\": %s", bought, after);
			context.setScreen(() -> null);

			for (String language : List.of(ClientChecklistTests.LANGUAGE, "en_us")) {
				ClientChecklistTests.setLanguage(context, language);
				openBuy(s, pos);
				for (int[] size : SIZES) {
					resize(context, size);
					String where = String.format("%s %dx%d GUI %s shop buy", language, size[0], size[1], size[2] == 0 ? "auto" : size[2]);
					ClientChecklistTests.checkLayout(context, result, where, false, problems, null);
					if (language.equals("en_us") && size == SIZES[0]) screenshot(context, result, "61-13_shop_buy_en");
				}
				context.setScreen(() -> null);
			}
		} finally {
			resetWindow(context);
			removeShelf(s, pos);
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
	}

	private static ShopBuyScreen openBuy(Session s, BlockPos pos) {
		ClientGameTestContext context = s.context;
		context.setScreen(() -> null);
		s.world.getServer().runOnServer(server -> {
			ServerLevel level = server.overworld();
			ShopService.open(level, player(server), (ShopShelfBlockEntity) level.getBlockEntity(pos));
		});
		context.waitForScreen(ShopBuyScreen.class);
		ShopBuyScreen screen = context.computeOnClient(client -> (ShopBuyScreen) client.gui.screen());
		context.waitFor(client -> get(screen, "data") != null, 100);
		context.waitTicks(2);
		mouseAway(context);
		return screen;
	}

	/**
	 * 61-1: the shop shelf as it looks in the world (its own textures), turned towards the player: a screenshot for a
	 * person to look at, and the block model uses no missing texture (the shelf's state has a model of its own).
	 */
	static void look(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		context.setScreen(() -> null);
		BlockPos pos = s.world.getServer().computeOnServer(server -> {
			ServerLevel level = server.overworld();
			var player = player(server);
			BlockPos found = null;
			for (BlockPos p : List.of(s.stall.east(2), s.stall.west(2), s.stall.north(2), s.stall.east(3), s.stall.west(3))) {
				if (level.getBlockState(p).isAir()) {
					found = p;
					break;
				}
			}
			check(found != null, "no room for the shop shelf next to %s", s.stall);
			double dx = player.getX() - (found.getX() + 0.5);
			double dz = player.getZ() - (found.getZ() + 0.5);
			net.minecraft.core.Direction facing = Math.abs(dx) > Math.abs(dz)
					? (dx > 0 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST)
					: (dz > 0 ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.NORTH);
			level.setBlock(found, ModBlocks.SHOP_SHELF.defaultBlockState()
					.setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, facing), 3);
			return found;
		});
		double[] home = s.world.getServer().computeOnServer(server -> {
			var player = player(server);
			return new double[] {player.getX(), player.getY(), player.getZ()};
		});
		try {
			// Stand in front of the counter, a little to the side, to see the front, the goods and the awning.
			s.world.getServer().runOnServer(server -> {
				var facing = server.overworld().getBlockState(pos).getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
				BlockPos at = pos.relative(facing, 3).relative(facing.getClockWise(), 1);
				player(server).teleportTo(server.overworld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
			});
			context.waitTicks(5);
			context.getInput().lookAt(pos.below());
			context.waitTicks(10);
			String model = context.computeOnClient(client -> client.getModelManager().getBlockStateModelSet()
					.get(client.level.getBlockState(pos)).toString());
			check(!model.contains("missing"), "the shop shelf has no model: %s", model);
			screenshot(context, result, "61-1_shop_shelf_look");
		} finally {
			s.world.getServer().runOnServer(server -> {
				server.overworld().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
				player(server).teleportTo(server.overworld(), home[0], home[1], home[2], java.util.Set.of(), 0, 0, true);
			});
			context.waitTicks(5);
		}
	}
}
