package com.akf.tradeexpansion.command;

import com.akf.tradeexpansion.TradeExpansion;
import com.akf.tradeexpansion.bank.BankAccounts;
import com.akf.tradeexpansion.bank.BankService;
import com.akf.tradeexpansion.config.ServerConfig;
import com.akf.tradeexpansion.config.TradeExpansionConfig;
import com.akf.tradeexpansion.core.GoodParams;
import com.akf.tradeexpansion.core.GoodState;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.data.GoodsCatalog;
import com.akf.tradeexpansion.data.GoodsDefinition;
import com.akf.tradeexpansion.item.CoinItem;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketFactory;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.market.MarketUpkeep;
import com.akf.tradeexpansion.market.PlacementGuide;
import com.akf.tradeexpansion.market.SettlementSpots;
import com.akf.tradeexpansion.market.Reputation;
import com.akf.tradeexpansion.market.TradeRoutes;
import com.akf.tradeexpansion.menu.MarketMenu;
import com.akf.tradeexpansion.staff.StaffService;
import com.akf.tradeexpansion.staff.StaffViews;
import com.akf.tradeexpansion.trade.TradeResult;
import com.akf.tradeexpansion.trade.TradeService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.serialization.MapCodec;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionSet;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * {@code /aktradeex} (alias {@code /ak_trade_expansion}), design 4-2 / 5-1 stage 8.
 * Everything except {@code balance} needs {@code command.permissionLevel}.
 */
public final class TradeExpansionCommand {
	private TradeExpansionCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralCommandNode<CommandSourceStack> root = dispatcher.register(Commands.literal("aktradeex")
				.then(Commands.literal("balance")
						.executes(TradeExpansionCommand::balance))
				.then(admin(Commands.literal("pay"))
						.then(Commands.argument("amount", LongArgument.longArg(0))
								.executes(TradeExpansionCommand::pay)))
				.then(admin(Commands.literal("give"))
						.then(Commands.argument("amount", LongArgument.longArg(0, 1_000_000_000L))
								.executes(TradeExpansionCommand::give)))
				.then(Commands.literal("bank")
						.then(Commands.literal("balance")
								.executes(TradeExpansionCommand::bankBalance))
						.then(admin(Commands.literal("set"))
								.then(Commands.argument("player", EntityArgument.player())
										.then(Commands.argument("amount", LongArgument.longArg(0, 1_000_000_000_000L))
												.executes(c -> bankChange(c, true)))))
						.then(admin(Commands.literal("add"))
								.then(Commands.argument("player", EntityArgument.player())
										.then(Commands.argument("amount", LongArgument.longArg(-1_000_000_000_000L, 1_000_000_000_000L))
												.executes(c -> bankChange(c, false))))))
				.then(admin(Commands.literal("reload"))
						.executes(TradeExpansionCommand::reload))
				.then(admin(Commands.literal("simulate"))
						.then(Commands.argument("goods", IdentifierArgument.id())
								.suggests(SuggestionProviders.serverOnly((server, c, b) -> SuggestionContext.suggestResource(GoodsCatalog.all().keySet(), b)))
								.then(Commands.literal("buy")
										.then(Commands.argument("count", IntegerArgument.integer(1, 2304))
												.executes(c -> simulate(c, true))))
								.then(Commands.literal("sell")
										.then(Commands.argument("count", IntegerArgument.integer(1, 2304))
												.executes(c -> simulate(c, false))))))
				.then(Commands.literal("reputation")
						.executes(TradeExpansionCommand::reputation)
						.then(admin(Commands.literal("set"))
								.then(Commands.argument("points", DoubleArgument.doubleArg(0, 1_000_000))
										.executes(TradeExpansionCommand::reputationSet))))
				// N (v0.36): development of the nearest market
				.then(Commands.literal("development")
						.executes(DevelopmentCommand::info)
						.then(Commands.literal("info").executes(DevelopmentCommand::info))
						.then(admin(Commands.literal("add"))
								.then(Commands.argument("points", DoubleArgument.doubleArg(-1_000_000_000, 1_000_000_000))
										.executes(DevelopmentCommand::add)))
						.then(admin(Commands.literal("complete")).executes(DevelopmentCommand::complete)))
				.then(Commands.literal("where")
						.executes(c -> where(c, 0))
						.then(Commands.literal("show").executes(c -> where(c, 1)))
						.then(Commands.literal("hide").executes(c -> where(c, 2)))
						.then(Commands.literal("suggest").executes(c -> where(c, 3))))
				.then(ConsumableCommand.build(admin(Commands.literal("consumable"))))
				.then(GoodsCommand.build(admin(Commands.literal("goods"))))
				.then(admin(Commands.literal("audit"))
						.executes(TradeExpansionCommand::audit)
						.then(Commands.literal("villagers").executes(c -> VillagerAudit.run(c.getSource()))))
				.then(RivalCommand.build(admin(Commands.literal("rivals"))))
				.then(CompanyCommand.build(admin(Commands.literal("company"))))
				.then(EventCommand.build(admin(Commands.literal("events"))))
				.then(admin(Commands.literal("staff"))
						.executes(TradeExpansionCommand::staffList)
						.then(Commands.literal("hurry").executes(TradeExpansionCommand::staffHurry)))
				.then(ClockCommand.build(admin(Commands.literal("clock"))))
				.then(admin(Commands.literal("market"))
						.then(Commands.literal("setx")
								.then(Commands.argument("goods", IdentifierArgument.id())
										.suggests(SuggestionProviders.serverOnly((server, c, b) -> SuggestionContext.suggestResource(GoodsCatalog.all().keySet(), b)))
										.then(Commands.argument("x", DoubleArgument.doubleArg(-10000, 10000))
												.executes(TradeExpansionCommand::marketSetX))))
						.then(Commands.literal("info")
								.executes(TradeExpansionCommand::marketInfo))
						.then(Commands.literal("advance")
								.then(Commands.argument("days", DoubleArgument.doubleArg(0, 100))
										.executes(TradeExpansionCommand::marketAdvance)))
						.then(withOptionalId(Commands.literal("reset"), TradeExpansionCommand::marketReset))
						.then(withOptionalId(Commands.literal("reroll"), TradeExpansionCommand::marketReroll))
						.then(Commands.literal("delete")
								.then(Commands.argument("id", LongArgument.longArg(1))
										.executes(TradeExpansionCommand::marketDelete)))
						.then(Commands.literal("name")
								.then(Commands.argument("id", LongArgument.longArg(1))
										.then(Commands.literal("reset").executes(c -> marketName(c, null)))
										.then(Commands.argument("name", StringArgument.greedyString())
												.executes(c -> marketName(c, StringArgument.getString(c, "name"))))))));
		dispatcher.register(Commands.literal("ak_trade_expansion").redirect(root));
	}

	/** Needs {@code command.permissionLevel} (design G). Read on every check, so {@code /aktradeex reload} applies. */
	private static <T extends ArgumentBuilder<CommandSourceStack, T>> T admin(T builder) {
		// 26.4 accepts only vanilla's permission checks in requires(): the configured level goes in as a PermissionCheck.
		return builder.requires(Commands.hasPermission(ConfiguredLevel.INSTANCE));
	}

	/**
	 * {@code command.permissionLevel} 0..4 → the permission constants, looked up on every check. Its codec is only used
	 * when the command tree is written out as a report (not sent to clients, which get only the commands they may use).
	 */
	private record ConfiguredLevel() implements PermissionCheck {
		static final ConfiguredLevel INSTANCE = new ConfiguredLevel();

		@Override
		public boolean check(PermissionSet permissions) {
			return permission().check(permissions);
		}

		@Override
		public MapCodec<ConfiguredLevel> codec() {
			return MapCodec.unit(INSTANCE);
		}
	}

	private static PermissionCheck permission() {
		return switch (TradeExpansionConfig.get().command.permissionLevel) {
			case 0 -> CommandPermissionLevels.LEVEL_ALL;
			case 1 -> CommandPermissionLevels.LEVEL_MODERATORS;
			case 3 -> CommandPermissionLevels.LEVEL_ADMINS;
			case 4 -> CommandPermissionLevels.LEVEL_OWNERS;
			default -> CommandPermissionLevels.LEVEL_GAMEMASTERS;
		};
	}

	/** {@code <literal>} acts on the nearest market, {@code <literal> <id>} on that market. */
	private static ArgumentBuilder<CommandSourceStack, ?> withOptionalId(ArgumentBuilder<CommandSourceStack, ?> literal,
			Function<Market, Function<CommandContext<CommandSourceStack>, Integer>> action) {
		return literal
				.executes(c -> run(c, nearestMarket(c.getSource().getPlayerOrException()), action))
				.then(Commands.argument("id", LongArgument.longArg(1))
						.executes(c -> run(c, MarketRegistry.get(c.getSource().getServer()).get(LongArgument.getLong(c, "id")), action)));
	}

	private static int run(CommandContext<CommandSourceStack> context, Market market,
			Function<Market, Function<CommandContext<CommandSourceStack>, Integer>> action) {
		if (market == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.no_market"));
			return 0;
		}
		return action.apply(market).apply(context);
	}

	private static int balance(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		long balance = WalletService.balance(player);
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.balance", CoinItem.formatCopper(balance)), false);
		return (int) Math.min(Integer.MAX_VALUE, balance);
	}

	private static int pay(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		long amount = LongArgument.getLong(context, "amount");
		if (!WalletService.pay(player, amount)) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.insufficient_funds",
					CoinItem.formatCopper(WalletService.balance(player)), CoinItem.formatCopper(amount)));
			return 0;
		}
		long balance = WalletService.balance(player);
		TradeExpansion.LOGGER.info("{} PAY {} (test command)", player.getPlainTextName(), CoinItem.formatCopper(amount));
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.paid",
				CoinItem.formatCopper(amount), CoinItem.formatCopper(balance)), false);
		return 1;
	}

	private static int give(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		long amount = LongArgument.getLong(context, "amount");
		WalletService.give(player, amount);
		long balance = WalletService.balance(player);
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.given",
				CoinItem.formatCopper(amount), CoinItem.formatCopper(balance)), false);
		return 1;
	}

	/** E-7: own bank balance. */
	private static int bankBalance(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		long balance = BankService.accounts(player).balance(player.getUUID()); // E-7: interest paid up to now
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.bank_balance", CoinItem.formatCopper(balance)), false);
		return (int) Math.min(Integer.MAX_VALUE, balance);
	}

	/** E-7: admin set / add of a player's bank balance. */
	private static int bankChange(CommandContext<CommandSourceStack> context, boolean set) throws CommandSyntaxException {
		ServerPlayer target = EntityArgument.getPlayer(context, "player");
		long amount = LongArgument.getLong(context, "amount");
		BankAccounts bank = BankService.accounts(target); // E-7: interest up to now before the change
		if (set) bank.set(target.getUUID(), amount);
		else bank.add(target.getUUID(), amount);
		long balance = bank.balance(target.getUUID());
		BankService.sendAccount(target);
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.bank_changed",
				target.getPlainTextName(), CoinItem.formatCopper(balance)), true);
		return 1;
	}

	private static int reload(CommandContext<CommandSourceStack> context) {
		ServerConfig.reload(context.getSource().getServer());
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.reloaded"), true);
		return 1;
	}

	/** The market whose center is nearest to the player in the same dimension. */
	static Market nearestMarket(ServerPlayer player) {
		return MarketRegistry.get(player.level().getServer()).nearestWithin(player.level().dimension(), player.blockPosition(), Double.MAX_VALUE);
	}

	/** M (v0.29): the player's reputation with the nearest market. */
	private static int reputation(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Market market = nearestMarket(player);
		if (market == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.no_market"));
			return 0;
		}
		long now = MarketClock.now(player.level());
		int level = Reputation.level(market, player.getUUID(), now);
		double points = Reputation.points(market, player.getUUID(), now);
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.reputation", MarketNames.title(market),
				Component.translatable("screen.ak_trade_expansion.reputation.level." + level), level, (long) Math.floor(points)), false);
		return level;
	}

	private static int reputationSet(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Market market = nearestMarket(player);
		if (market == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.no_market"));
			return 0;
		}
		long now = MarketClock.now(player.level());
		double points = DoubleArgument.getDouble(context, "points");
		market.setStanding(new Market.Standing(player.getUUID(), points, now));
		MarketRegistry.get(player.level().getServer()).setDirty();
		return reputation(context);
	}

	private static int marketInfo(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Market market = nearestMarket(player);
		if (market == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.no_market"));
			return 0;
		}
		MarketUpkeep.touch(player.level(), market);
		CommandSourceStack source = context.getSource();
		source.sendSuccess(() -> Component.literal(String.format("Market #%d (%s) center=%s stalls=%d distance=%.0f",
				market.id(), market.origin().getSerializedName(), market.center().toShortString(), market.stalls().size(),
				market.horizontalDistanceTo(player.blockPosition()))), false);
		source.sendSuccess(() -> Component.literal(" name=").append(MarketNames.name(market))
				.append(market.namer() == null ? "" : " namer=" + market.namer()), false);
		ServerLevel level = player.level();
		boolean noBeds = MarketFactory.usesVillagers(level);
		long beds = noBeds ? 0 : MarketFactory.countBeds(level, market.center());
		long villagerCount = MarketFactory.countVillagers(level, market.center());
		String counts = noBeds ? "villagers now: " + villagerCount : "beds now: " + beds + ", villagers now: " + villagerCount;
		source.sendSuccess(() -> Component.literal(String.format(" profile=%s level=%d (%s, measured level %d) goods=%d",
				market.profileId(), market.level(), counts, MarketFactory.measureLevel(level, market.center()), market.goods().size())), false);
		if (!market.shortages().isEmpty() || !market.requests().isEmpty()) {
			source.sendSuccess(() -> Component.literal(String.format(" shortages=%s requests=%s", market.shortages(), market.requests())), false);
		}
		if (!market.trends().isEmpty()) {
			source.sendSuccess(() -> Component.literal(" trends=" + market.trends()), false);
		}
		// C-5: trade routes, C-6: railways
		for (Component line : TradeRoutes.marketLines(MarketRegistry.get(level.getServer()), market,
				MarketClock.now(level))) {
			source.sendSuccess(() -> line, false);
		}
		market.goods().forEach((goodsId, state) -> {
			GoodParams p = market.params(goodsId);
			if (p == null) return;
			int unit = GoodsCatalog.get(goodsId).unit();
			source.sendSuccess(() -> Component.literal(String.format(" %s%s buy=%dc sell=%dc X=%.2f V=%.0f%% S=%.1f/%.0f (max %.0f)",
					goodsId, unit > 1 ? " /" + unit : "", PriceModel.buyPrice(p, state.pressure()), PriceModel.sellPrice(p, state.pressure()),
					state.pressure(), PriceModel.multiplier(p, state.pressure()) * 100, state.stock(), p.targetStock(), p.maxStock())), false);
		});
		return 1;
	}

	private static int marketAdvance(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Market market = nearestMarket(player);
		if (market == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.no_market"));
			return 0;
		}
		double days = DoubleArgument.getDouble(context, "days");
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		long now = MarketClock.now(player.level());
		market.refresh(now);
		market.elapse(days);
		registry.setDirty();
		TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.advanced", market.id(), days), true);
		return 1;
	}

	/** C-1: back to X = 0 and S = T; goods, price factors and level stay. */
	private static Function<CommandContext<CommandSourceStack>, Integer> marketReset(Market market) {
		return context -> {
			ServerLevel level = context.getSource().getServer().getLevel(market.dimension());
			long now = level == null ? market.lastUpdateGameTime() : MarketClock.now(level);
			market.refresh(now);
			market.goods().forEach((goodsId, state) -> {
				GoodParams p = market.params(goodsId);
				state.setPressure(0);
				if (p != null) state.setStock(p.targetStock());
			});
			MarketRegistry registry = MarketRegistry.get(context.getSource().getServer());
			registry.setDirty();
			TradeService.broadcast(context.getSource().getServer(), registry, Set.of(market.id()), now);
			context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.market_reset", market.id()), true);
			return 1;
		};
	}

	/** D-1: choose the profile and goods again with the current data packs and level. */
	private static Function<CommandContext<CommandSourceStack>, Integer> marketReroll(Market market) {
		return context -> {
			ServerLevel level = context.getSource().getServer().getLevel(market.dimension());
			if (level == null) return 0;
			MarketRegistry registry = MarketRegistry.get(context.getSource().getServer());
			MarketFactory.reroll(level, market, registry.linkedTo(market.dimension()));
			MarketUpkeep.touch(level, market);
			registry.setDirty();
			TradeService.broadcast(context.getSource().getServer(), registry, Set.of(market.id()), MarketClock.now(level));
			context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.market_rerolled",
					market.id(), String.valueOf(market.profileId()), market.goods().size()), true);
			return 1;
		};
	}

	/** Deletes a market; its stalls get a market again on next use (A-3, using their stored origin). */
	private static int marketDelete(CommandContext<CommandSourceStack> context) {
		long id = LongArgument.getLong(context, "id");
		Market market = MarketRegistry.get(context.getSource().getServer()).get(id);
		if (market != null) com.akf.tradeexpansion.board.AuctionService.onMarketDeleted(context.getSource().getServer(), market); // AE
		if (!MarketRegistry.get(context.getSource().getServer()).remove(id)) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.no_market"));
			return 0;
		}
		// A-4 (v0.77): whoever has the market's trade screen open sees it close, with the reason
		for (ServerPlayer viewer : context.getSource().getServer().getPlayerList().getPlayers()) {
			if (viewer.containerMenu instanceof MarketMenu menu && menu.marketId() == id) {
				viewer.closeContainer();
				viewer.sendSystemMessage(Component.translatable(TradeResult.MARKET_GONE.translationKey()).withStyle(net.minecraft.ChatFormatting.RED));
			}
		}
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.market_deleted", id), true);
		return 1;
	}

	/** C-1 (v0.19): {@code where} describes the spot, {@code show} draws the ranges, {@code hide} stops drawing. Open to everyone. */
	private static int where(CommandContext<CommandSourceStack> context, int action) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		switch (action) {
			case 1 -> {
				PlacementGuide.show(player);
				context.getSource().sendSuccess(() -> Component.translatable("message.ak_trade_expansion.where.shown"), false);
			}
			case 2 -> PlacementGuide.hide(player);
			case 3 -> SettlementSpots.describe(player).forEach(line -> context.getSource().sendSuccess(() -> line, false)); // AD-4
			default -> PlacementGuide.describe(player).forEach(line -> context.getSource().sendSuccess(() -> line, false));
		}
		return 1;
	}

	/** C-4: {@code market name <id> <name>|reset}; administrators may rename any market. */
	private static int marketName(CommandContext<CommandSourceStack> context, String raw) {
		long id = LongArgument.getLong(context, "id");
		MarketRegistry registry = MarketRegistry.get(context.getSource().getServer());
		Market market = registry.get(id);
		if (market == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.no_market"));
			return 0;
		}
		String name = MarketNames.sanitize(raw);
		if (raw != null && name == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.name_empty"));
			return 0;
		}
		MarketNames.rename(market, name, null);
		registry.setDirty();
		context.getSource().sendSuccess(() -> name == null
				? Component.translatable("command.ak_trade_expansion.name_reset", id, MarketNames.name(market))
				: Component.translatable("message.ak_trade_expansion.renamed", id, name), true);
		return 1;
	}

	/** Sets X of one good at the nearest market (testing, clamped like trades, B-2). */
	private static int marketSetX(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Market market = nearestMarket(player);
		Identifier goodsId = IdentifierArgument.getId(context, "goods");
		GoodState state = market == null ? null : market.good(goodsId);
		GoodParams p = market == null ? null : market.params(goodsId);
		if (state == null || p == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.not_traded", goodsId));
			return 0;
		}
		long now = MarketUpkeep.touch(player.level(), market);
		state.setPressure(p.clampPressure(DoubleArgument.getDouble(context, "x")));
		MarketRegistry registry = MarketRegistry.get(player.level().getServer());
		registry.setDirty();
		TradeService.broadcast(player.level().getServer(), registry, Set.of(market.id()), now);
		context.getSource().sendSuccess(() -> Component.literal(String.format("%s X=%.2f #%d", goodsId, state.pressure(), market.id())), true);
		return 1;
	}

	/** Q: {@code /aktradeex staff} lists every hired employee of the world. */
	private static int staffList(CommandContext<CommandSourceStack> context) {
		List<Component> lines = StaffViews.list(context.getSource().getServer());
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.staff.header", lines.size()), false);
		for (Component line : lines) context.getSource().sendSuccess(() -> line, false);
		return lines.size();
	}

	/** Q: {@code /aktradeex staff hurry} makes every employee take its next step now (test command). */
	private static int staffHurry(CommandContext<CommandSourceStack> context) {
		int n = StaffService.hurry(context.getSource().getServer());
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.staff.hurried", n), true);
		return n;
	}

	/** Craft loops that profit inside the nearest market (B-6, 5-2). */
	private static int audit(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Market market = nearestMarket(player);
		if (market == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.no_market"));
			return 0;
		}
		MarketUpkeep.touch(player.level(), market);
		List<AuditCommand.Finding> findings = AuditCommand.audit(player.level(), market);
		CommandSourceStack source = context.getSource();
		source.sendSuccess(() -> Component.translatable("command.ak_trade_expansion.audit", market.id(), findings.size()), false);
		findings.stream().limit(15).forEach(f -> source.sendSuccess(() -> Component.literal(String.format(" %s: %s buy %s -> sell %s (+%s)%s",
				f.recipe(), f.result(), CoinItem.formatCopper(f.cost()), CoinItem.formatCopper(f.sell()), CoinItem.formatCopper(f.profit()),
				market.shortages().keySet().stream().anyMatch(id -> f.result().endsWith(" " + id)) ? " [shortage]" : "")), false));
		return findings.size();
	}

	/** Price progression of n units at the nearest market without trading (5-2). */
	private static int simulate(CommandContext<CommandSourceStack> context, boolean buy) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Market market = nearestMarket(player);
		Identifier goodsId = IdentifierArgument.getId(context, "goods");
		int count = IntegerArgument.getInteger(context, "count");
		GoodState state = market == null ? null : market.good(goodsId);
		GoodParams p = market == null ? null : market.params(goodsId);
		if (state == null || p == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.not_traded", goodsId));
			return 0;
		}
		market.refresh(MarketClock.now(player.level()));
		double x = state.pressure();
		long first = buy ? PriceModel.buyPrice(p, x) : PriceModel.sellPrice(p, x);
		GoodsDefinition simulated = GoodsCatalog.get(goodsId);
		int unit = simulated == null ? 1 : simulated.unit();
		long total = buy ? PriceModel.sumBuy(p, x, count, unit, TradeExpansionConfig.get().trade.bulkDiscount()) : PriceModel.sumSell(p, x, count);
		double after = p.clampPressure(x + (buy ? -count : count));
		long last = buy ? PriceModel.buyPrice(p, p.clampPressure(x - (count - 1))) : PriceModel.sellPrice(p, p.clampPressure(x + (count - 1)));
		long next = buy ? PriceModel.buyPrice(p, after) : PriceModel.sellPrice(p, after);
		context.getSource().sendSuccess(() -> Component.literal(String.format(
				"%s %s x%d @market#%d: first=%dc last=%dc total=%s, X %.2f -> %.2f, next=%dc (stock %.1f, %s)",
				buy ? "BUY" : "SELL", goodsId, count, market.id(), first, last, CoinItem.formatCopper(total), x, after, next, state.stock(),
				buy ? (count <= Math.floor(state.stock()) ? "in stock" : "exceeds stock")
						: (count <= PriceModel.sellCapacity(p, state) ? "within capacity" : "exceeds capacity"))), false);
		return 1;
	}
}
