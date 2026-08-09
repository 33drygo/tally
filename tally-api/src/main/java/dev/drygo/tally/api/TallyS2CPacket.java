package dev.drygo.tally.api;

import java.util.List;
import java.util.Objects;

public sealed interface TallyS2CPacket {
	byte id();

	// themeId is namespace:name, resolved by the client to
	// assets/<namespace>/tally/themes/<name>.json.
	record BoardCreate(String boardId, String themeId) implements TallyS2CPacket {
		public BoardCreate {
			requireBoardId(boardId);

			if (themeId == null || themeId.isEmpty()) {
				throw new IllegalArgumentException("themeId must not be empty");
			}
		}

		@Override
		public byte id() {
			return TallyProtocol.BOARD_CREATE;
		}
	}

	// The shared view: the best 12-E rows plus the worst E. Identical for every player, so the
	// core encodes it once and broadcasts the same bytes. Anything per-player goes in BoardSelf.
	//
	// totalEntries is what turns a row's rank into "is this one in the elimination zone".
	// eliminationCount is the real total, not clamped; the client clamps it for layout and can
	// use the true figure for text.
	record BoardSnapshot(String boardId, int seq, int totalEntries, int eliminationCount,
	                     List<LeaderboardRow> rows) implements TallyS2CPacket {
		public BoardSnapshot {
			requireBoardId(boardId);
			Objects.requireNonNull(rows, "rows");

			if (rows.size() > TallyProtocol.MAX_ROWS) {
				throw new IllegalArgumentException(
						"a board renders at most " + TallyProtocol.MAX_ROWS + " rows, got " + rows.size());
			}

			if (totalEntries < 0) {
				throw new IllegalArgumentException("totalEntries must not be negative, got " + totalEntries);
			}

			if (eliminationCount < 0) {
				throw new IllegalArgumentException("eliminationCount must not be negative, got " + eliminationCount);
			}

			rows = List.copyOf(rows);
		}

		@Override
		public byte id() {
			return TallyProtocol.BOARD_SNAPSHOT;
		}
	}

	// The receiving player's own row. It replaces one of the snapshot's rows rather than adding a
	// thirteenth. A null row means a spectator, or someone who has not scored yet.
	record BoardSelf(String boardId, int seq, LeaderboardRow row) implements TallyS2CPacket {
		public BoardSelf {
			requireBoardId(boardId);
		}

		public boolean present() {
			return row != null;
		}

		@Override
		public byte id() {
			return TallyProtocol.BOARD_SELF;
		}
	}

	// Only one board is visible at a time; the rest stay registered. An empty boardId hides
	// everything.
	record BoardShow(String boardId) implements TallyS2CPacket {
		public BoardShow {
			Objects.requireNonNull(boardId, "boardId");
		}

		public boolean hidesEverything() {
			return boardId.isEmpty();
		}

		@Override
		public byte id() {
			return TallyProtocol.BOARD_SHOW;
		}
	}

	record BoardRemove(String boardId) implements TallyS2CPacket {
		public BoardRemove {
			requireBoardId(boardId);
		}

		@Override
		public byte id() {
			return TallyProtocol.BOARD_REMOVE;
		}
	}

	record HelloAck(int protocolVersion) implements TallyS2CPacket {
		@Override
		public byte id() {
			return TallyProtocol.HELLO_ACK;
		}
	}

	private static void requireBoardId(String boardId) {
		if (boardId == null || boardId.isEmpty()) {
			throw new IllegalArgumentException("boardId must not be empty");
		}
	}
}
