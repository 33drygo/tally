package dev.drygo.tally;

import net.minecraft.server.network.ServerPlayerEntity;

// Hooks an event core implements to answer the client. Both are optional: Tally answers HELLO
// with a HELLO_ACK on its own, and these exist so the core can push boards already running.
public interface TallyRequestListener {
	// The core should send every active board: createBoard, a snapshot, the player's own row, and
	// whichever board should be visible. protocolVersion may differ from this server's.
	default void onHello(ServerPlayerEntity player, int protocolVersion) {
	}

	// The client received data for a board it knows nothing about. Reply with createBoard plus a
	// fresh snapshot and self row.
	default void onSyncRequest(ServerPlayerEntity player, String boardId) {
	}
}
