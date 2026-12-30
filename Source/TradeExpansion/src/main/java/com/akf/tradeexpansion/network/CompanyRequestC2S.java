package com.akf.tradeexpansion.network;

import com.akf.tradeexpansion.TradeExpansion;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * The company page of the staff tab (design AF-6, F-2).
 *
 * @param amount  DEPOSIT / WITHDRAW: copper (WITHDRAW 0 = all the funds)
 * @param name    FOUND / RENAME: the company's name; POLICY / TREND: the goods group's id
 * @param useCard paid from, or paid out into, the bank account
 */
public record CompanyRequestC2S(long marketId, Action action, long amount, String name, boolean useCard) implements CustomPacketPayload {
	public enum Action {
		/** Only asks for the page. */
		LIST,
		/** Founds a company with its headquarters at this market. */
		FOUND,
		/** Opens a branch at this market. */
		OPEN,
		/** Closes the branch at this market for good (not the headquarters). */
		CLOSE,
		/** Makes the branch at this market the headquarters. */
		MOVE,
		DEPOSIT,
		WITHDRAW,
		RENAME,
		/** Takes the banner in the main hand (or the crest of the player's buildings, N-14) as the company's crest. */
		CREST,
		/** Gives the company up; its funds are paid out. */
		DISSOLVE,
		/** AF-5: takes a guild's challenge ({@code amount}: the goal shown, so that another one is not taken by mistake). */
		MATCH_ACCEPT,
		MATCH_DECLINE,
		/** AF-8: the goods group {@code name} becomes the policy of the branch at this market. */
		POLICY,
		/** AF-8: the goods group {@code name} is to be in fashion next at this market. */
		TREND,
		/** AF-10: buys a statue of the company. */
		STATUE
	}

	private static final int MAX_NAME = 256;

	public static final Type<CompanyRequestC2S> TYPE = new Type<>(TradeExpansion.id("company_request"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CompanyRequestC2S> CODEC = StreamCodec.ofMember(CompanyRequestC2S::write, CompanyRequestC2S::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarLong(marketId);
		buf.writeEnum(action);
		buf.writeVarLong(amount);
		buf.writeUtf(name, MAX_NAME);
		buf.writeBoolean(useCard);
	}

	private static CompanyRequestC2S read(RegistryFriendlyByteBuf buf) {
		return new CompanyRequestC2S(buf.readVarLong(), buf.readEnum(Action.class), buf.readVarLong(), buf.readUtf(MAX_NAME), buf.readBoolean());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
