package dev.drygo.tally.api;

import java.util.ArrayList;
import java.util.List;

// Snapshot plus the viewer's own row -> the exact rows to draw, top to bottom.
//
// Pure and platform-free, so the renderer, the preview command and the tests all agree on what a
// board looks like.
//
// One block of normal rows with an elimination zone of E rows pinned to the bottom, where
// E = min(eliminationCount, 4). There is no separate "top mode": E = 0 produces a plain top,
// which also lets the zone grow from 0 to 4 live as an event nears its cut, with no mode switch.
public final class BoardLayout {
	public record Entry(LeaderboardRow row, RowState state) {
	}

	// self is null for a spectator.
	public static List<Entry> compute(TallyS2CPacket.BoardSnapshot snapshot, LeaderboardRow self) {
		List<LeaderboardRow> rows = new ArrayList<>(snapshot.rows());

		int eliminationZone = Math.min(Math.min(snapshot.eliminationCount(), TallyProtocol.MAX_ELIMINATED), rows.size());
		int normalSlots = rows.size() - eliminationZone;

		// Matching on entryId rather than rank matters: rank stops being unique the moment a core
		// ranks with ties.
		if (self != null && !containsEntry(rows, self.entryId())) {
			int slot = isEliminated(self, snapshot)
					// The least bad of the zone, so the viewer sees who is below them.
					? normalSlots
					// The last row not facing elimination.
					: normalSlots - 1;

			if (slot >= 0 && slot < rows.size()) {
				rows.set(slot, self);
			}
		}

		List<Entry> entries = new ArrayList<>(rows.size());

		for (LeaderboardRow row : rows) {
			boolean eliminated = isEliminated(row, snapshot);
			boolean mine = self != null && row.entryId().equals(self.entryId());

			entries.add(new Entry(row, state(eliminated, mine)));
		}

		return entries;
	}

	// Derived from rank against the full ranking, not from where the row landed on screen, which
	// is what keeps a substituted row wearing the right texture.
	public static boolean isEliminated(LeaderboardRow row, TallyS2CPacket.BoardSnapshot snapshot) {
		if (snapshot.eliminationCount() <= 0) {
			return false;
		}

		return row.rank() > snapshot.totalEntries() - snapshot.eliminationCount();
	}

	private static RowState state(boolean eliminated, boolean mine) {
		if (eliminated) {
			return mine ? RowState.SELF_ELIMINATED : RowState.ELIMINATED;
		}

		return mine ? RowState.SELF : RowState.NORMAL;
	}

	private static boolean containsEntry(List<LeaderboardRow> rows, String entryId) {
		for (LeaderboardRow row : rows) {
			if (row.entryId().equals(entryId)) {
				return true;
			}
		}

		return false;
	}

	private BoardLayout() {
	}
}
