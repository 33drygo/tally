package dev.drygo.tally.client.board;

import dev.drygo.tally.api.BoardLayout;
import dev.drygo.tally.api.LeaderboardRow;
import dev.drygo.tally.api.TallyS2CPacket;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ClientBoard {
	// The first retry waits a second, then each one waits twice as long, up to ten. Long enough
	// that a core answering normally is never asked twice, short enough that a board is not left
	// blank for a noticeable part of an event.
	private static final int FIRST_RETRY_TICKS = 20;
	private static final int MAX_RETRY_TICKS = 200;

	private final String boardId;

	private String themeId;
	private TallyS2CPacket.BoardSnapshot snapshot;
	private LeaderboardRow self;

	// Kept apart from the snapshot because it changes on its own schedule — a roster arrives when
	// someone changes team, a snapshot several times a second. It also legitimately arrives before
	// the first snapshot, and covers entries that are nowhere near the visible twelve.
	private Map<String, List<UUID>> roster = Map.of();

	// Snapshot and self carry the same seq for a given update, so they need separate counters. One
	// shared counter with a "drop anything not greater" rule would throw away the self row that
	// pairs with each snapshot.
	private int lastSnapshotSeq = Integer.MIN_VALUE;
	private int lastSelfSeq = Integer.MIN_VALUE;

	private boolean syncRequested;
	private int retryCountdown;
	private int retryInterval;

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

	// Empty for an entry with no roster, and for every entry when no roster ever arrived — which
	// is the normal case for a core that does not use them.
	public List<UUID> membersOf(String entryId) {
		return roster.getOrDefault(entryId, List.of());
	}

	public boolean hasRoster() {
		return !roster.isEmpty();
	}

	void applyTheme(String themeId) {
		this.themeId = themeId;
		this.syncRequested = false;
		this.retryCountdown = 0;
		this.retryInterval = 0;
	}

	// No seq of its own: rosters are rare and TCP already delivers them in order, so the last one
	// to arrive is the current one. It replaces the previous roster outright rather than merging,
	// which is what makes a player leaving a team actually disappear from it.
	void applyRoster(TallyS2CPacket.BoardRoster packet) {
		roster = packet.members();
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
	// the snapshot rate. Every request after this one comes from tickSync.
	boolean shouldRequestSync() {
		if (hasTheme() || syncRequested) {
			return false;
		}

		syncRequested = true;
		retryInterval = FIRST_RETRY_TICKS;
		retryCountdown = FIRST_RETRY_TICKS;

		return true;
	}

	// Called once per client tick. The first request can be lost — a core that reloads, or one
	// whose listener registers a moment after the player joins, never sees it — and without a
	// retry the board stays blank until someone thinks to run /tally resync by hand.
	//
	// Unbounded on purpose: at the ten-second ceiling this is one ~30-byte packet, and giving up
	// would put the board right back in the state this exists to get it out of. The server caps
	// what it will answer, so a client stuck here cannot cost a core anything either.
	boolean tickSync() {
		if (hasTheme() || !syncRequested) {
			return false;
		}

		if (--retryCountdown > 0) {
			return false;
		}

		retryInterval = Math.min(retryInterval * 2, MAX_RETRY_TICKS);
		retryCountdown = retryInterval;

		return true;
	}

	private void recomputeLayout() {
		// On change rather than per frame: updates arrive at a few hertz, the renderer runs every
		// frame.
		layout = snapshot == null ? List.of() : BoardLayout.compute(snapshot, self);
	}
}
