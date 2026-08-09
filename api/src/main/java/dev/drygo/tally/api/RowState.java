package dev.drygo.tally.api;

// Which of a theme's row textures a row wears. ELIMINATED falls back to NORMAL and
// SELF_ELIMINATED to SELF, so a board that never eliminates anyone ships two textures.
public enum RowState {
	NORMAL,
	ELIMINATED,
	SELF,
	SELF_ELIMINATED
}
