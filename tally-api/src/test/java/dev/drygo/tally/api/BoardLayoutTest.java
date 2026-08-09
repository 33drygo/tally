package dev.drygo.tally.api;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoardLayoutTest {
	// 50 entries with 10 facing elimination: ranks 1-8 up top and the worst four, 47-50, pinned to
	// the bottom. The gap in the middle is the point.
	private static TallyS2CPacket.BoardSnapshot eliminationBoard() {
		List<LeaderboardRow> rows = new ArrayList<>();

		for (int rank = 1; rank <= 8; rank++) {
			rows.add(row(rank));
		}

		for (int rank = 47; rank <= 50; rank++) {
			rows.add(row(rank));
		}

		return new TallyS2CPacket.BoardSnapshot("main", 1, 50, 10, rows);
	}

	private static LeaderboardRow row(int rank) {
		return new LeaderboardRow("team-" + rank, rank, "Team " + rank, 100L - rank);
	}

	@Test
	void bottomFourWearTheEliminatedTexture() {
		List<BoardLayout.Entry> layout = BoardLayout.compute(eliminationBoard(), null);

		assertEquals(12, layout.size());

		for (int i = 0; i < 8; i++) {
			assertEquals(RowState.NORMAL, layout.get(i).state(), "row " + i);
		}

		for (int i = 8; i < 12; i++) {
			assertEquals(RowState.ELIMINATED, layout.get(i).state(), "row " + i);
		}
	}

	@Test
	void spectatorGetsTheBoardUntouched() {
		List<BoardLayout.Entry> layout = BoardLayout.compute(eliminationBoard(), null);

		assertEquals(8, layout.get(7).row().rank());
		assertEquals(47, layout.get(8).row().rank());
		assertTrue(layout.stream().noneMatch(entry ->
				entry.state() == RowState.SELF || entry.state() == RowState.SELF_ELIMINATED));
	}

	@Test
	void offscreenSelfReplacesTheLastSafeRow() {
		LeaderboardRow self = row(25);

		List<BoardLayout.Entry> layout = BoardLayout.compute(eliminationBoard(), self);

		assertEquals(12, layout.size(), "the self row replaces a row rather than adding a 13th");
		assertSame(self, layout.get(7).row());
		assertEquals(RowState.SELF, layout.get(7).state());
		// The row it displaced is gone, and the elimination block is untouched.
		assertEquals(47, layout.get(8).row().rank());
	}

	@Test
	void offscreenEliminatedSelfReplacesTheLeastBadOfTheZone() {
		LeaderboardRow self = row(43);

		List<BoardLayout.Entry> layout = BoardLayout.compute(eliminationBoard(), self);

		assertSame(self, layout.get(8).row(), "an eliminated viewer belongs in the elimination block");
		assertEquals(RowState.SELF_ELIMINATED, layout.get(8).state());
		assertEquals(8, layout.get(7).row().rank(), "the safe block is left alone");
	}

	@Test
	void visibleSelfIsHighlightedInPlace() {
		LeaderboardRow self = row(3);

		List<BoardLayout.Entry> layout = BoardLayout.compute(eliminationBoard(), self);

		assertEquals(RowState.SELF, layout.get(2).state());
		assertEquals(8, layout.get(7).row().rank(), "nothing is substituted when the viewer is already on screen");
	}

	@Test
	void selfIsMatchedByEntryIdNotByRank() {
		// A core ranking with ties hands out the same rank twice. Matching on rank would highlight
		// whichever row happened to share the number.
		List<LeaderboardRow> rows = List.of(
				new LeaderboardRow("alice", 1, "Alice", 10L),
				new LeaderboardRow("bob", 2, "Bob", 5L),
				new LeaderboardRow("carol", 2, "Carol", 5L));

		TallyS2CPacket.BoardSnapshot snapshot = new TallyS2CPacket.BoardSnapshot("main", 1, 3, 0, rows);

		List<BoardLayout.Entry> layout = BoardLayout.compute(snapshot, rows.get(2));

		assertEquals(RowState.NORMAL, layout.get(1).state(), "Bob shares Carol's rank but is not the viewer");
		assertEquals(RowState.SELF, layout.get(2).state());
	}

	@Test
	void threeEliminatedTakeOnlyThreeRows() {
		List<LeaderboardRow> rows = new ArrayList<>();

		for (int rank = 1; rank <= 9; rank++) {
			rows.add(row(rank));
		}

		for (int rank = 18; rank <= 20; rank++) {
			rows.add(row(rank));
		}

		TallyS2CPacket.BoardSnapshot snapshot = new TallyS2CPacket.BoardSnapshot("main", 1, 20, 3, rows);

		List<BoardLayout.Entry> layout = BoardLayout.compute(snapshot, null);

		assertEquals(RowState.NORMAL, layout.get(8).state(), "the ninth row is still a safe row");

		for (int i = 9; i < 12; i++) {
			assertEquals(RowState.ELIMINATED, layout.get(i).state(), "row " + i);
		}
	}

	@Test
	void zeroEliminatedIsAPlainTop() {
		List<LeaderboardRow> rows = new ArrayList<>();

		for (int rank = 1; rank <= 12; rank++) {
			rows.add(row(rank));
		}

		TallyS2CPacket.BoardSnapshot snapshot = new TallyS2CPacket.BoardSnapshot("main", 1, 40, 0, rows);
		LeaderboardRow self = row(30);

		List<BoardLayout.Entry> layout = BoardLayout.compute(snapshot, self);

		assertTrue(layout.stream().noneMatch(entry -> entry.state() == RowState.ELIMINATED));
		assertSame(self, layout.get(11).row(), "with no elimination zone the viewer takes the last row");
		assertEquals(RowState.SELF, layout.get(11).state());
	}

	@Test
	void eliminationZoneNeverExceedsFourEvenWhenTenAreDoomed() {
		List<BoardLayout.Entry> layout = BoardLayout.compute(eliminationBoard(), null);

		assertEquals(4, layout.stream().filter(entry -> entry.state() == RowState.ELIMINATED).count());
	}

	@Test
	void boardSmallerThanTheEliminationZoneStillLaysOut() {
		// Three entries, all three facing elimination: there is no safe row to fall back to.
		List<LeaderboardRow> rows = List.of(row(1), row(2), row(3));
		TallyS2CPacket.BoardSnapshot snapshot = new TallyS2CPacket.BoardSnapshot("main", 1, 3, 3, rows);

		List<BoardLayout.Entry> layout = BoardLayout.compute(snapshot, null);

		assertEquals(3, layout.size());
		assertTrue(layout.stream().allMatch(entry -> entry.state() == RowState.ELIMINATED));
	}
}
