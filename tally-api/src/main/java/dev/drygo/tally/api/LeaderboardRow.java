package dev.drygo.tally.api;

import java.util.Objects;

// One entry of a leaderboard: a team or a player, whichever the core is ranking.
//
// entryId earns its place twice over. The client uses it to tell whether its own row is already
// on screen without leaning on rank, which stops being unique the moment a core ranks with ties.
// The renderer uses it to recognise a row across snapshots, which is what makes it possible to
// animate a row sliding to a new position instead of snapping.
//
// rank is the position in the full ranking, not the index on screen. display overrides how value
// is drawn; null means draw value itself.
public record LeaderboardRow(String entryId, int rank, String name, long value, String display, RowIcon icon) {
	public LeaderboardRow {
		if (entryId == null || entryId.isEmpty()) {
			throw new IllegalArgumentException("entryId must not be empty");
		}

		Objects.requireNonNull(name, "name");

		if (rank < 1) {
			throw new IllegalArgumentException("rank is 1-based, got " + rank);
		}

		if (icon == null) {
			icon = RowIcon.none();
		}
	}

	public LeaderboardRow(String entryId, int rank, String name, long value) {
		this(entryId, rank, name, value, null, RowIcon.none());
	}

	public boolean hasDisplay() {
		return display != null;
	}
}
