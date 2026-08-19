package dev.drygo.tally.api;

// Which of a theme's row textures a row wears. ELIMINATED falls back to NORMAL and
// SELF_ELIMINATED to SELF, so a board that never eliminates anyone ships two textures.
public enum RowState {
	NORMAL,
	ELIMINATED,
	SELF,
	SELF_ELIMINATED;

	// The two facts a state is made of, back out of it. A theme rule that says "red, when
	// eliminated" means both ELIMINATED and SELF_ELIMINATED, and asking the state directly is what
	// spares every caller from spelling out that pair.
	public boolean eliminated() {
		return this == ELIMINATED || this == SELF_ELIMINATED;
	}

	public boolean mine() {
		return this == SELF || this == SELF_ELIMINATED;
	}

	public static RowState of(boolean eliminated, boolean mine) {
		if (eliminated) {
			return mine ? SELF_ELIMINATED : ELIMINATED;
		}

		return mine ? SELF : NORMAL;
	}
}
