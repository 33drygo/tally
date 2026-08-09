package dev.drygo.tally.client.hud;

// The player's choice, not the event's: a core picks which board is visible, but has no business
// moving someone's HUD around.
//
// Default is the right edge, vertically centred — the vanilla scoreboard sidebar's spot, where
// players already look for this, and which Tally replaces rather than competes with.
public final class HudPlacement {
	public enum Anchor {
		LEFT,
		RIGHT
	}

	// Mutable statics for now; a config screen and a persisted file come later.
	public static Anchor anchor = Anchor.RIGHT;
	public static int offsetX = 4;
	public static int offsetY = 0;
	public static float scale = 1.0F;

	private HudPlacement() {
	}
}
