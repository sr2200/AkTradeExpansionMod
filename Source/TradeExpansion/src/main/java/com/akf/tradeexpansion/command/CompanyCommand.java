package com.akf.tradeexpansion.command;

import com.akf.tradeexpansion.company.CompanyMatches;
import com.akf.tradeexpansion.company.CompanyRanks;
import com.akf.tradeexpansion.core.CompanyMath;
import com.akf.tradeexpansion.data.RivalGuilds;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.trade.TradeResult;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /aktradeex company}: {@code challenge [guild]} (design AF-5): a guild challenges the player's company at the nearest
 * market now; {@code rank} and {@code points} (AF-8) set the company's rank and the trade points of its branch there.
 */
final class CompanyCommand {
	private CompanyCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> build(LiteralArgumentBuilder<CommandSourceStack> base) {
		return base.then(Commands.literal("challenge").executes(c -> challenge(c, null))
				.then(Commands.argument("guild", IdentifierArgument.id())
						.suggests(SuggestionProviders.serverOnly((server, c, b) -> SuggestionContext.suggestResource(RivalGuilds.all().keySet(), b)))
						.executes(c -> challenge(c, IdentifierArgument.getId(c, "guild")))))
				.then(Commands.literal("rank").then(Commands.argument("rank", IntegerArgument.integer(CompanyMath.RANK_NEW, CompanyMath.RANK_MAX))
						.executes(CompanyCommand::rank)))
				.then(Commands.literal("points").then(Commands.argument("points", IntegerArgument.integer(0, 1_000_000)).executes(CompanyCommand::points)));
	}

	private static int rank(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		int rank = IntegerArgument.getInteger(context, "rank");
		if (!CompanyRanks.set(context.getSource().getPlayerOrException(), rank)) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.company.none"));
			return 0;
		}
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.company.rank",
				Component.translatable("company.ak_trade_expansion.rank." + rank)), true);
		return 1;
	}

	private static int points(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		int points = IntegerArgument.getInteger(context, "points");
		Market market = TradeExpansionCommand.nearestMarket(player);
		if (market == null || !CompanyRanks.setPoints(player, market, points)) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.company.none"));
			return 0;
		}
		context.getSource().sendSuccess(() -> Component.translatable("command.ak_trade_expansion.company.points", points), true);
		return 1;
	}

	private static int challenge(CommandContext<CommandSourceStack> context, Identifier guild) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Market market = TradeExpansionCommand.nearestMarket(player);
		if (market == null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.no_market"));
			return 0;
		}
		TradeResult refused = CompanyMatches.challenge(player, market, guild);
		if (refused != null) {
			context.getSource().sendFailure(Component.translatable("command.ak_trade_expansion.company.no_challenge"));
			return 0;
		}
		return 1; // the challenge itself is told in the chat
	}
}
