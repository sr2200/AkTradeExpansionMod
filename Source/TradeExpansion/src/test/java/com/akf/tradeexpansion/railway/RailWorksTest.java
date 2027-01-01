package com.akf.tradeexpansion.railway;

import com.akf.tradeexpansion.core.RailPlanner;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** C-9: the saved railways under construction, the stakes and what was laid ({@code ak_trade_expansion:rail_works}). */
class RailWorksTest {
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static RailWorks parse(JsonElement json) {
		return RailWorks.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	private static RailWorks parse(String json) {
		return parse(JsonParser.parseString(json));
	}

	private static RailWorks again(RailWorks data) {
		return parse(RailWorks.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow());
	}

	private static RailWorks.Work work(UUID owner, RailWorks.State state) {
		return new RailWorks.Work(owner, "Steve", Level.OVERWORLD, 3, new BlockPos(1, 64, 2), new BlockPos(500, 70, -300),
				List.of(new BlockPos(100, 65, 0)), Optional.of(new RailPlanner.Cell(20, 66, 3, 3, 1)), 21, 900, 4, true, true, state,
				Optional.of(new BlockPos(44, 73, 44)),
				new RailWorks.Work.More(new RailOptions(true, false, true, false, true), false, 2, 5, 6, 7));
	}

	@Test
	void worksRoundTrip() {
		RailWorks data = parse("{}");
		data.works().add(work(A, RailWorks.State.BLOCKED));
		data.addStake(Level.NETHER, new BlockPos(-5, 40, 9), A);

		RailWorks again = again(data);
		assertEquals(List.of(new BlockPos(-5, 40, 9)), again.stakes(Level.NETHER, A));
		assertTrue(again.stakes(Level.OVERWORLD, A).isEmpty());
		RailWorks.Work w = again.work(A);
		assertEquals("Steve", w.ownerName);
		assertEquals(Level.OVERWORLD, w.dimension);
		assertEquals(3, w.toMarket);
		assertEquals(new BlockPos(1, 64, 2), w.station);
		assertEquals(new BlockPos(500, 70, -300), w.target);
		assertEquals(List.of(new BlockPos(100, 65, 0)), w.stakes);
		assertEquals(new RailPlanner.Cell(20, 66, 3, 3, 1), w.head);
		assertEquals(21, w.laid);
		assertEquals(900, w.estimate);
		assertEquals(4, w.sinceBooster);
		assertTrue(w.boosters);
		assertTrue(w.bridges);
		assertEquals(RailWorks.State.BLOCKED, w.state());
		assertEquals(new BlockPos(44, 73, 44), w.place());
		assertEquals(new RailOptions(true, false, true, false, true), w.options);
		assertFalse(w.approved);
		assertEquals(2, w.line);
		assertEquals(5, w.sinceLight);
		assertEquals(6, w.sincePillar);
		assertEquals(7, w.dug);
	}

	/** A railway that was being laid before v2.34 goes on without being asked again. */
	@Test
	void olderWorksTakeDefaults() {
		RailWorks.Work w = parse("""
				{"works": [{"owner": [0, 0, 0, 10], "dimension": "minecraft:overworld", "to_market": 2,
				"station": [0, 64, 0], "target": [9, 64, 0], "state": "from_the_future"}]}""").work(A);
		assertTrue(w.approved);
		assertEquals(RailOptions.NONE, w.options);
		assertEquals(0, w.line);
		assertEquals(RailWorks.State.BLOCKED, w.state()); // unknown: waits for the player
		assertEquals(w.station, w.at());
	}

	@Test
	void everyStateIsSaved() {
		for (RailWorks.State state : RailWorks.State.values()) {
			RailWorks data = parse("{}");
			data.works().add(work(A, state));
			assertEquals(state, again(data).work(A).state());
		}
	}

	@Test
	void linesRoundTrip() {
		RailWorks data = parse("{}");
		RailWorks.Work w = work(A, RailWorks.State.WORKING);
		RailLine line = data.line(w);
		assertEquals(line.id, w.line);
		assertSame(line, data.line(w));
		BlockPos below = new BlockPos(-30_000, -60, 29_999);
		line.add(below, RailLine.Kind.BLOCK);
		line.add(below.above(), RailLine.Kind.RAIL);
		line.add(below.north(), RailLine.Kind.TORCH);
		line.removing = true;
		line.total = 1;

		RailWorks again = again(data);
		RailLine l = again.removing(A);
		assertEquals(line.id, l.id);
		assertEquals(3, l.toMarket);
		assertEquals(w.station, l.station);
		assertEquals(w.target, l.target);
		assertEquals(line.parts(), l.parts());
		assertEquals(1, l.total);
		assertEquals(1, l.rails());
	}

	/** Several lines without the parts must not get in the way of each other. */
	@Test
	void linesWithoutParts() {
		String line = "{\"id\": %d, \"owner\": [0, 0, 0, 10], \"dimension\": \"minecraft:overworld\", \"to_market\": 2, \"station\": [0, 64, 0], \"target\": [9, 64, 0]}";
		RailWorks data = parse("{\"lines\": [" + line.formatted(1) + ", " + line.formatted(2) + "]}");
		assertEquals(2, data.lines().size());
		for (RailLine l : data.lines()) assertTrue(l.parts().isEmpty());
		assertNull(data.removing(A));
	}

	/** The kinds are saved by their ordinal: the order is part of the saved form (new ones go at the end). */
	@Test
	void kindsKeepTheirNumbers() {
		assertEquals(List.of("RAIL", "BLOCK", "REDSTONE_TORCH", "TORCH"),
				java.util.Arrays.stream(RailLine.Kind.values()).limit(4).map(Enum::name).toList());
	}

	@Test
	void onlyTheLatestLinesOfAPlayerAreKept() {
		UUID other = UUID.fromString("00000000-0000-0000-0000-00000000000b");
		RailWorks data = parse("{}");
		data.line(newWork(other));
		int first = data.line(newWork(A)).id;
		for (int i = 0; i < 50; i++) data.line(newWork(A));
		assertEquals(51, data.lines().size());
		assertTrue(data.lines().stream().noneMatch(l -> l.id == first));
		assertEquals(1, data.lines().stream().filter(l -> l.owner.equals(other)).count());
		assertEquals(51, data.lines().stream().map(l -> l.id).distinct().count());
	}

	private static RailWorks.Work newWork(UUID owner) {
		RailWorks.Work w = work(owner, RailWorks.State.WORKING);
		w.line = 0;
		return w;
	}

	@Test
	void stakes() {
		RailWorks data = parse("{}");
		BlockPos stake = new BlockPos(100, 65, 0);
		UUID other = UUID.fromString("00000000-0000-0000-0000-00000000000b");
		data.addStake(Level.OVERWORLD, stake, other);
		data.addStake(Level.OVERWORLD, stake, A); // placed anew: one stake at a place
		assertTrue(data.stakes(Level.OVERWORLD, other).isEmpty());
		assertEquals(List.of(stake), data.stakes(Level.OVERWORLD, A));
		RailWorks.Work w = work(A, RailWorks.State.WORKING);
		w.known = true;
		data.works().add(w);
		data.removeStake(Level.NETHER, stake); // another dimension
		assertEquals(1, w.stakes.size());
		assertTrue(w.known);
		data.removeStake(Level.OVERWORLD, stake);
		assertTrue(w.stakes.isEmpty());
		assertFalse(w.known); // the way is looked for again
		assertTrue(data.stakes(Level.OVERWORLD, A).isEmpty());
	}

	@Test
	void theStationIsMoved() {
		BlockPos to = new BlockPos(3, 64, 2);
		RailWorks.Work begun = work(A, RailWorks.State.NO_CHEST);
		begun.moveTo(to);
		assertEquals(to, begun.station);
		assertEquals(new BlockPos(20, 66, 3), begun.at()); // goes on where the rails end
		RailWorks.Work fresh = work(A, RailWorks.State.NO_CHEST);
		fresh.laid = 0;
		fresh.moveTo(to);
		assertEquals(to, fresh.at());
		assertEquals(RailWorks.State.WORKING, fresh.state());
	}
}
