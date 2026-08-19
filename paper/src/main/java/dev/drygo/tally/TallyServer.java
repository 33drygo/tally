package dev.drygo.tally;

import dev.drygo.tally.api.LeaderboardRow;
import dev.drygo.tally.api.TallyPackets;
import dev.drygo.tally.api.TallyS2CPacket;
import dev.drygo.tally.board.manager.ChannelManager;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// The surface an event core drives Tally through. Nothing here mutates a leaderboard: the core owns
// the data and the sort order, Tally owns transport and rendering.
//
// Same class name and package as the Fabric mod's, so a core written for one platform reads the
// same on the other — only the player type changes.
public final class TallyServer {

    private TallyServer() {}

    // At any real event some players won't have the mod. Every send below skips them rather than
    // treating it as an error.
    public static boolean isInstalled(Player player) {
        return ChannelManager.isInstalled(player);
    }

    // Null when the player never handshook: either no Tally, or they joined before the core was
    // listening.
    public static Integer protocolVersion(Player player) {
        return ChannelManager.protocolVersion(player);
    }

    public static void addListener(TallyRequestListener listener) {
        ChannelManager.addListener(listener);
    }

    public static void removeListener(TallyRequestListener listener) {
        ChannelManager.removeListener(listener);
    }

    public static void createBoard(Player player, String boardId, String themeId) {
        send(player, new TallyS2CPacket.BoardCreate(boardId, themeId));
    }

    public static void showBoard(Player player, String boardId) {
        send(player, new TallyS2CPacket.BoardShow(boardId));
    }

    public static void hideBoards(Player player) {
        send(player, new TallyS2CPacket.BoardShow(""));
    }

    public static void removeBoard(Player player, String boardId) {
        send(player, new TallyS2CPacket.BoardRemove(boardId));
    }

    // Encoded once and sent as the same bytes to everyone, which keeps the cost O(1) in player
    // count. That is exactly why anything per-player belongs in sendSelf instead.
    public static void sendSnapshot(Collection<? extends Player> players, TallyS2CPacket.BoardSnapshot snapshot) {
        byte[] payload = TallyPackets.encode(snapshot);

        for (Player player : players) {
            ChannelManager.send(player, payload);
        }
    }

    // Who is on each team, for themes that draw member heads instead of a team texture. Send it
    // once when the board is created and again only when someone changes team — never per
    // snapshot. Like the snapshot it is identical for everyone, so it is encoded once too.
    //
    // Clients older than protocol v2 discard it and go on drawing team textures, so this is safe
    // to broadcast without checking who can understand it.
    public static void sendRoster(Collection<? extends Player> players, TallyS2CPacket.BoardRoster roster) {
        byte[] payload = TallyPackets.encode(roster);

        for (Player player : players) {
            ChannelManager.send(player, payload);
        }
    }

    public static void sendRoster(Player player, String boardId, Map<String, List<UUID>> members) {
        send(player, new TallyS2CPacket.BoardRoster(boardId, members));
    }

    public static void sendSelf(Player player, TallyS2CPacket.BoardSelf self) {
        send(player, self);
    }

    // row may be null for a spectator.
    public static void sendSelf(Player player, String boardId, int seq, LeaderboardRow row) {
        send(player, new TallyS2CPacket.BoardSelf(boardId, seq, row));
    }

    public static void send(Player player, TallyS2CPacket packet) {
        ChannelManager.send(player, TallyPackets.encode(packet));
    }
}
