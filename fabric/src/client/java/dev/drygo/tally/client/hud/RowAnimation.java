package dev.drygo.tally.client.hud;

import dev.drygo.tally.api.BoardLayout;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Rows slide to their new slot instead of snapping, and scores count up to their new figure.
//
// entryId is what makes this possible at all: it is the only thing that says the row now at index
// 3 is the same entry that was at index 5 a moment ago. Without it there is nothing to animate
// between, which is why it is the first field on the wire.
//
// Snapshots arrive at a few hertz; this is what fills the gaps. Raising the packet rate to make
// the board look smoother would be the wrong fix.
public final class RowAnimation {
	// Seconds to cover half the remaining distance. Short enough to feel immediate, long enough
	// to read as movement rather than a jump.
	private static final float SLIDE_HALF_LIFE = 0.07F;
	private static final float VALUE_HALF_LIFE = 0.12F;
	private static final float FADE_HALF_LIFE = 0.06F;

	private static final float SNAP = 0.001F;
	private static final float TICKS_PER_SECOND = 20.0F;

	private final Map<String, Float> slots = new HashMap<>();
	private final Map<String, Float> values = new HashMap<>();
	private final Map<String, Float> alphas = new HashMap<>();

	private String boardId;

	public void update(String boardId, List<BoardLayout.Entry> layout, float deltaTicks) {
		if (!boardId.equals(this.boardId)) {
			// Another board is on screen and its entries have nothing to do with the old ones.
			reset(boardId);
		}

		float delta = deltaTicks / TICKS_PER_SECOND;
		Set<String> present = new HashSet<>(layout.size());

		for (int slot = 0; slot < layout.size(); slot++) {
			BoardLayout.Entry entry = layout.get(slot);
			String id = entry.row().entryId();
			present.add(id);

			if (!slots.containsKey(id)) {
				// New rows appear where they belong and fade in. Sliding them in from an edge
				// would imply a movement that never happened.
				slots.put(id, (float) slot);
				values.put(id, (float) entry.row().value());
				alphas.put(id, 0.0F);
			}

			slots.put(id, approach(slots.get(id), slot, delta, SLIDE_HALF_LIFE));
			values.put(id, approach(values.get(id), entry.row().value(), delta, VALUE_HALF_LIFE));
			alphas.put(id, approach(alphas.get(id), 1.0F, delta, FADE_HALF_LIFE));
		}

		// Rows that left the board are dropped rather than faded out: fading one out means drawing
		// a thirteenth row, and the board's whole layout is built on there being at most twelve.
		slots.keySet().retainAll(present);
		values.keySet().retainAll(present);
		alphas.keySet().retainAll(present);
	}

	public float slotOf(String entryId) {
		return slots.getOrDefault(entryId, 0.0F);
	}

	public long valueOf(String entryId, long fallback) {
		Float value = values.get(entryId);

		return value == null ? fallback : Math.round(value);
	}

	public float alphaOf(String entryId) {
		return alphas.getOrDefault(entryId, 1.0F);
	}

	public void reset(String boardId) {
		this.boardId = boardId;
		slots.clear();
		values.clear();
		alphas.clear();
	}

	// Exponential smoothing rather than a fixed step per frame, so the movement looks identical at
	// 30 and at 240 fps. It also degrades correctly: a long frame after a lag spike lands very
	// near the target instead of overshooting it.
	private static float approach(float current, float target, float delta, float halfLife) {
		float moved = current + (target - current) * (1.0F - (float) Math.pow(0.5, delta / halfLife));

		return Math.abs(target - moved) < SNAP ? target : moved;
	}
}
