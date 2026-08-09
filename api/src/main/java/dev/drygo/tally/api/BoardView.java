package dev.drygo.tally.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

// Cuts a full ranking down to the rows a board actually shows: the best 12-E plus the worst E.
//
// Every core needs this and it has one trap. When the ranking is shorter than the board, the two
// ends overlap, and a slice that does not account for it sends the same entry twice — which the
// client then draws twice, and animates against itself. It only bites once few entries are left,
// which at an event is the most-watched moment of the night. Hence: written once, here.
//
// The ranking must already be sorted the way the core wants it displayed. Tally never re-sorts,
// which is what stops ties from resolving differently on the two sides of the wire.
public final class BoardView {
	public static TallyS2CPacket.BoardSnapshot of(String boardId, int seq, List<LeaderboardRow> ranking,
	                                              int eliminationCount) {
		return new TallyS2CPacket.BoardSnapshot(boardId, seq, ranking.size(), eliminationCount,
				visibleRows(ranking, eliminationCount));
	}

	public static List<LeaderboardRow> visibleRows(List<LeaderboardRow> ranking, int eliminationCount) {
		Objects.requireNonNull(ranking, "ranking");

		if (eliminationCount < 0) {
			throw new IllegalArgumentException("eliminationCount must not be negative, got " + eliminationCount);
		}

		int zone = Math.min(Math.min(eliminationCount, TallyProtocol.MAX_ELIMINATED), ranking.size());
		int top = Math.min(TallyProtocol.MAX_ROWS - zone, ranking.size());

		List<LeaderboardRow> visible = new ArrayList<>(ranking.subList(0, top));

		if (zone > 0) {
			// The max is the trap: without it, a short ranking has its tail already included in
			// the top block and gets added a second time.
			visible.addAll(ranking.subList(Math.max(top, ranking.size() - zone), ranking.size()));
		}

		return visible;
	}

	private BoardView() {
	}
}
