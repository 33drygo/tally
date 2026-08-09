package dev.drygo.tally.api;

import java.util.Objects;

public sealed interface TallyC2SPacket {
	byte id();

	// Sent once on join so the core can push the boards already running.
	record Hello(int protocolVersion) implements TallyC2SPacket {
		@Override
		public byte id() {
			return TallyProtocol.HELLO;
		}
	}

	// Sent whenever the client receives data for a board it has no theme for. This one packet is
	// the whole recovery story: installing the mod mid-match, a plugin reload and join-time races
	// all repair themselves through it.
	record RequestSync(String boardId) implements TallyC2SPacket {
		public RequestSync {
			Objects.requireNonNull(boardId, "boardId");
		}

		@Override
		public byte id() {
			return TallyProtocol.REQUEST_SYNC;
		}
	}
}
