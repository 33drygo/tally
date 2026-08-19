package dev.drygo.tally.client.board;

import dev.drygo.tally.Tally;
import dev.drygo.tally.api.TallyProtocol;
import dev.drygo.tally.api.TallyS2CPacket;
import dev.drygo.tally.client.network.TallyClientNetworking;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import java.util.HashMap;
import java.util.Map;

public final class ClientBoardManager {
	private static final Map<String, ClientBoard> BOARDS = new HashMap<>();

	private static String visibleBoardId;

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
	}

	// Null when nothing is on screen, or when the visible board has no theme yet.
	public static ClientBoard visible() {
		if (visibleBoardId == null) {
			return null;
		}

		ClientBoard board = BOARDS.get(visibleBoardId);

		return board != null && board.hasTheme() ? board : null;
	}

	public static ClientBoard get(String boardId) {
		return BOARDS.get(boardId);
	}

	// What the core last asked to show, even if that board has no theme yet.
	public static String visibleBoardId() {
		return visibleBoardId;
	}

	public static Map<String, ClientBoard> boards() {
		return Map.copyOf(BOARDS);
	}

	public static void handle(TallyS2CPacket packet) {
		switch (packet) {
			case TallyS2CPacket.BoardCreate create ->
					BOARDS.computeIfAbsent(create.boardId(), ClientBoard::new).applyTheme(create.themeId());

			case TallyS2CPacket.BoardSnapshot snapshot -> {
				// Kept even when the create has not arrived: dropping it would leave a stale board
				// on screen for as long as the round trip takes.
				ClientBoard board = BOARDS.computeIfAbsent(snapshot.boardId(), ClientBoard::new);
				board.applySnapshot(snapshot);
				requestSyncIfUnknown(board);
			}

			case TallyS2CPacket.BoardRoster roster -> {
				ClientBoard board = BOARDS.computeIfAbsent(roster.boardId(), ClientBoard::new);
				board.applyRoster(roster);
				requestSyncIfUnknown(board);
			}

			case TallyS2CPacket.BoardSelf self -> {
				ClientBoard board = BOARDS.computeIfAbsent(self.boardId(), ClientBoard::new);
				board.applySelf(self);
				requestSyncIfUnknown(board);
			}

			case TallyS2CPacket.BoardShow show -> {
				if (show.hidesEverything()) {
					visibleBoardId = null;
					return;
				}

				visibleBoardId = show.boardId();
				requestSyncIfUnknown(BOARDS.computeIfAbsent(show.boardId(), ClientBoard::new));
			}

			case TallyS2CPacket.BoardRemove remove -> {
				BOARDS.remove(remove.boardId());

				if (remove.boardId().equals(visibleBoardId)) {
					visibleBoardId = null;
				}
			}

			case TallyS2CPacket.HelloAck ack -> {
				if (ack.protocolVersion() != TallyProtocol.PROTOCOL_VERSION) {
					Tally.LOGGER.warn("Server speaks Tally protocol v{}, this client speaks v{}",
							ack.protocolVersion(), TallyProtocol.PROTOCOL_VERSION);
				}
			}
		}
	}

	// Disconnect only. Respawns and dimension changes must not clear anything.
	public static void clear() {
		BOARDS.clear();
		visibleBoardId = null;
	}

	// Retries for every board still waiting on a theme. requestSync checks the channel itself, so
	// a board left over from a core that went quiet costs nothing while there is nowhere to ask.
	private static void tick() {
		for (ClientBoard board : BOARDS.values()) {
			if (board.tickSync()) {
				TallyClientNetworking.requestSync(board.boardId());
			}
		}
	}

	private static void requestSyncIfUnknown(ClientBoard board) {
		if (board.shouldRequestSync()) {
			TallyClientNetworking.requestSync(board.boardId());
		}
	}

	private ClientBoardManager() {
	}
}
