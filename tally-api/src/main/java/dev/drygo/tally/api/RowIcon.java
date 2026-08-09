package dev.drygo.tally.api;

import java.util.Objects;
import java.util.UUID;

// Per row rather than per board, so TEAM and PLAYER boards share one shape and can even mix.
public sealed interface RowIcon {
	byte NONE_ID = 0;
	byte PLAYER_HEAD_ID = 1;
	byte TEXTURE_ID = 2;

	byte id();

	static RowIcon none() {
		return None.INSTANCE;
	}

	static RowIcon playerHead(UUID uuid) {
		return new PlayerHead(uuid);
	}

	static RowIcon texture(String identifier) {
		return new Texture(identifier);
	}

	record None() implements RowIcon {
		static final None INSTANCE = new None();

		@Override
		public byte id() {
			return NONE_ID;
		}
	}

	// Costs nothing beyond the UUID: the client already has the skin cached.
	record PlayerHead(UUID uuid) implements RowIcon {
		public PlayerHead {
			Objects.requireNonNull(uuid, "uuid");
		}

		@Override
		public byte id() {
			return PLAYER_HEAD_ID;
		}
	}

	// A namespace:path from the event's resource pack, usually a team logo. The texture itself
	// never crosses the network.
	record Texture(String identifier) implements RowIcon {
		public Texture {
			if (identifier == null || identifier.isEmpty()) {
				throw new IllegalArgumentException("icon texture identifier must not be empty");
			}
		}

		@Override
		public byte id() {
			return TEXTURE_ID;
		}
	}
}
