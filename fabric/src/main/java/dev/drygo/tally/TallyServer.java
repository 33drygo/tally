package dev.drygo.tally;

import dev.drygo.tally.api.LeaderboardRow;
import dev.drygo.tally.api.TallyPackets;
import dev.drygo.tally.api.TallyS2CPacket;
import dev.drygo.tally.network.TallyPayload;
import dev.drygo.tally.network.TallyServerNetworking;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.Collection;

// The surface an event core drives Tally through. Nothing here mutates a leaderboard: the core
// owns the data and the sort order, Tally owns transport and rendering.
public final class TallyServer {
	// At any real event some players won't have the mod. Every send below skips them rather than
	// treating it as an error.
	public static boolean isInstalled(ServerPlayerEntity player) {
		return ServerPlayNetworking.canSend(player, TallyPayload.ID);
	}

	// Null when the player never handshook: either no Tally, or they joined before the core was
	// listening.
	public static Integer protocolVersion(ServerPlayerEntity player) {
		return TallyServerNetworking.protocolVersion(player);
	}

	public static void addListener(TallyRequestListener listener) {
		TallyServerNetworking.addListener(listener);
	}

	public static void removeListener(TallyRequestListener listener) {
		TallyServerNetworking.removeListener(listener);
	}

	public static void createBoard(ServerPlayerEntity player, String boardId, String themeId) {
		send(player, new TallyS2CPacket.BoardCreate(boardId, themeId));
	}

	public static void showBoard(ServerPlayerEntity player, String boardId) {
		send(player, new TallyS2CPacket.BoardShow(boardId));
	}

	public static void hideBoards(ServerPlayerEntity player) {
		send(player, new TallyS2CPacket.BoardShow(""));
	}

	public static void removeBoard(ServerPlayerEntity player, String boardId) {
		send(player, new TallyS2CPacket.BoardRemove(boardId));
	}

	// Encoded once and sent as the same bytes to everyone, which keeps the cost O(1) in player
	// count. That is exactly why anything per-player belongs in sendSelf instead.
	public static void sendSnapshot(Collection<ServerPlayerEntity> players, TallyS2CPacket.BoardSnapshot snapshot) {
		TallyPayload payload = new TallyPayload(TallyPackets.encode(snapshot));

		for (ServerPlayerEntity player : players) {
			if (isInstalled(player)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	public static void sendSelf(ServerPlayerEntity player, TallyS2CPacket.BoardSelf self) {
		send(player, self);
	}

	// row may be null for a spectator.
	public static void sendSelf(ServerPlayerEntity player, String boardId, int seq, LeaderboardRow row) {
		send(player, new TallyS2CPacket.BoardSelf(boardId, seq, row));
	}

	public static void send(ServerPlayerEntity player, TallyS2CPacket packet) {
		if (!isInstalled(player)) {
			return;
		}

		ServerPlayNetworking.send(player, new TallyPayload(TallyPackets.encode(packet)));
	}

	private TallyServer() {
	}
}
