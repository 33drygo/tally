package dev.drygo.tally.client.board;

import dev.drygo.tally.api.BoardLayout;
import dev.drygo.tally.api.LeaderboardRow;
import dev.drygo.tally.api.TallyS2CPacket;

import java.util.List;

public final class ClientBoard {
	private final String boardId;

	private String themeId;
	private TallyS2CPacket.BoardSnapshot snapshot;
	private LeaderboardRow self;

	// Snapshot and self carry the same seq for a given update, so they need separate counters. One
	// shared counter with a "drop anything not greater" rule would throw away the self row that
	// pairs with each snapshot.
	private int lastSnapshotSeq = Integer.MIN_VALUE;
	private int lastSelfSeq = Integer.MIN_VALUE;

	private boolean syncRequested;
	private List<BoardLayout.Entry> layout = List.of();

	ClientBoard(String boardId) {
		this.boardId = boardId;
	}

	public String boardId() {
		return boardId;
	}

	public String themeId() {
		return themeId;
	}

	// False for a board built from a snapshot that arrived before its create: the data is kept,
	// but there is nothing to draw it with until the core answers the sync request.
	public boolean hasTheme() {
		return themeId != null;
	}

	public TallyS2CPacket.BoardSnapshot snapshot() {
		return snapshot;
	}

	public LeaderboardRow self() {
		return self;
	}

	public List<BoardLayout.Entry> layout() {
		return layout;
	}

	void applyTheme(String themeId) {
		this.themeId = themeId;
		this.syncRequested = false;
	}

	boolean applySnapshot(TallyS2CPacket.BoardSnapshot packet) {
		if (packet.seq() <= lastSnapshotSeq) {
			return false;
		}

		lastSnapshotSeq = packet.seq();
		snapshot = packet;
		recomputeLayout();

		return true;
	}

	boolean applySelf(TallyS2CPacket.BoardSelf packet) {
		if (packet.seq() <= lastSelfSeq) {
			return false;
		}

		lastSelfSeq = packet.seq();
		self = packet.row();
		recomputeLayout();

		return true;
	}

	// True only the first time, so a board stuck without a theme doesn't spam sync requests at
	// the snapshot rate.
	boolean shouldRequestSync() {
		if (hasTheme() || syncRequested) {
			return false;
		}

		syncRequested = true;

		return true;
	}

	private void recomputeLayout() {
		// On change rather than per frame: updates arrive at a few hertz, the renderer runs every
		// frame.
		layout = snapshot == null ? List.of() : BoardLayout.compute(snapshot, self);
	}
}
