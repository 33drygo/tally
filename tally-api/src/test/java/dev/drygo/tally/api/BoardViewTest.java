package dev.drygo.tally.api;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoardViewTest {
	private static List<LeaderboardRow> ranking(int entries) {
		List<LeaderboardRow> rows = new ArrayList<>(entries);

		for (int rank = 1; rank <= entries; rank++) {
			rows.add(new LeaderboardRow("team-" + rank, rank, "Team " + rank, entries - rank));
		}

		return rows;
	}

	private static List<Integer> ranksOf(List<LeaderboardRow> rows) {
		return rows.stream().map(LeaderboardRow::rank).toList();
	}

	@Test
	void showsTheTopAndTheWorstWithAGapBetween() {
		List<LeaderboardRow> visible = BoardView.visibleRows(ranking(50), 10);

		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 47, 48, 49, 50), ranksOf(visible));
	}

	@Test
	void threeEliminatedLeaveNineNormalRows() {
		List<LeaderboardRow> visible = BoardView.visibleRows(ranking(20), 3);

		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 18, 19, 20), ranksOf(visible));
	}

	@Test
	void zeroEliminatedIsAPlainTop() {
		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), ranksOf(BoardView.visibleRows(ranking(40), 0)));
	}

	@Test
	void aRankingShorterThanTheBoardIsNotDuplicated() {
		// The trap. Ten entries with four doomed: the worst four are already inside the top block,
		// and a naive slice would send ranks 7-10 twice.
		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), ranksOf(BoardView.visibleRows(ranking(10), 4)));
	}

	@Test
	void everyoneEliminatedStillFits() {
		assertEquals(List.of(1, 2, 3), ranksOf(BoardView.visibleRows(ranking(3), 3)));
	}

	@Test
	void emptyRankingProducesNoRows() {
		assertTrue(BoardView.visibleRows(ranking(0), 4).isEmpty());
	}

	// The two properties the wire and the renderer both depend on, across the whole space that
	// matters: a board never exceeds twelve rows, and never shows an entry twice.
	@Test
	void neverOverflowsAndNeverRepeats() {
		for (int entries = 0; entries <= 30; entries++) {
			for (int eliminated = 0; eliminated <= 15; eliminated++) {
				List<LeaderboardRow> visible = BoardView.visibleRows(ranking(entries), eliminated);
				String what = entries + " entries, " + eliminated + " eliminated";

				assertTrue(visible.size() <= TallyProtocol.MAX_ROWS, what + " overflowed the board");
				assertTrue(visible.size() <= entries, what + " invented rows");

				Set<String> seen = new HashSet<>();

				for (LeaderboardRow row : visible) {
					assertTrue(seen.add(row.entryId()), what + " repeated " + row.entryId());
				}
			}
		}
	}

	// Whoever is closest to being knocked out has to be on screen; that is the whole point of the
	// bottom block.
	@Test
	void theWorstEntryIsAlwaysVisibleWhenAnyoneFacesElimination() {
		for (int entries = 1; entries <= 30; entries++) {
			for (int eliminated = 1; eliminated <= 15; eliminated++) {
				List<LeaderboardRow> visible = BoardView.visibleRows(ranking(entries), eliminated);

				assertEquals(entries, visible.get(visible.size() - 1).rank(),
						entries + " entries, " + eliminated + " eliminated");
			}
		}
	}

	@Test
	void ofFillsInTheScopeFromTheRanking() {
		TallyS2CPacket.BoardSnapshot snapshot = BoardView.of("main", 7, ranking(50), 10);

		assertEquals("main", snapshot.boardId());
		assertEquals(7, snapshot.seq());
		assertEquals(50, snapshot.totalEntries());
		assertEquals(10, snapshot.eliminationCount());
		assertEquals(12, snapshot.rows().size());
	}

	@Test
	void negativeEliminationCountIsRejected() {
		assertThrows(IllegalArgumentException.class, () -> BoardView.visibleRows(ranking(10), -1));
	}
}
