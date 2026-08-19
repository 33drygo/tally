package dev.drygo.tally.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public sealed interface TallyS2CPacket {
	// The entry count is a u8 on the wire. A roster covers the whole ranking rather than the
	// twelve visible rows, so this is the real ceiling on how many entries one board can name.
	int MAX_ROSTER_ENTRIES = 255;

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

	// Who is on each team, so a theme can draw a row of member heads where the team texture would
	// otherwise go. Sent on its own rather than inside a row because a roster changes when someone
	// joins a team, not five times a second: riding along in every snapshot would repeat sixteen
	// bytes per member, per row, forever.
	//
	// Being its own packet is also what keeps older clients working. They meet an unknown id,
	// discard this payload alone, and go on drawing team textures.
	//
	// Replaces the board's roster outright, like every other Tally packet. Entries the client
	// knows nothing about yet are kept: the roster may legitimately arrive before the snapshot
	// that puts those entries on screen, and it covers the whole ranking rather than the twelve
	// visible rows.
	record BoardRoster(String boardId, Map<String, List<UUID>> members) implements TallyS2CPacket {
		public BoardRoster {
			requireBoardId(boardId);
			Objects.requireNonNull(members, "members");

			if (members.size() > MAX_ROSTER_ENTRIES) {
				throw new IllegalArgumentException(
						"a roster carries at most " + MAX_ROSTER_ENTRIES + " entries, got " + members.size());
			}

			Map<String, List<UUID>> copy = new LinkedHashMap<>();

			for (Map.Entry<String, List<UUID>> entry : members.entrySet()) {
				if (entry.getKey() == null || entry.getKey().isEmpty()) {
					throw new IllegalArgumentException("entryId must not be empty");
				}

				List<UUID> uuids = List.copyOf(entry.getValue());

				if (uuids.size() > TallyProtocol.MAX_MEMBERS) {
					throw new IllegalArgumentException("entry '" + entry.getKey() + "' lists " + uuids.size()
							+ " members, more than the " + TallyProtocol.MAX_MEMBERS + " a roster allows");
				}

				copy.put(entry.getKey(), uuids);
			}

			members = Map.copyOf(copy);
		}

		public List<UUID> membersOf(String entryId) {
			return members.getOrDefault(entryId, List.of());
		}

		@Override
		public byte id() {
			return TallyProtocol.BOARD_ROSTER;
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
