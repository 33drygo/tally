package dev.drygo.tally.board.manager;

import dev.drygo.tally.Tally;
import dev.drygo.tally.TallyRequestListener;
import dev.drygo.tally.api.SyncRateLimiter;
import dev.drygo.tally.api.TallyC2SPacket;
import dev.drygo.tally.api.TallyPackets;
import dev.drygo.tally.api.TallyProtocol;
import dev.drygo.tally.api.TallyProtocolException;
import dev.drygo.tally.api.TallyS2CPacket;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

// The only place that touches Bukkit plugin messaging. Cores talk to TallyServer.
public final class ChannelManager {
    private static final List<TallyRequestListener> LISTENERS = new CopyOnWriteArrayList<>();

    // Protocol version per player, learned from their handshake. Kept so /tallyadmin who can answer
    // the question that comes up mid-event: is this board broken because they lack the mod, or
    // because they are on an old one.
    private static final Map<UUID, Integer> PROTOCOL_VERSIONS = new ConcurrentHashMap<>();

    // Answering a sync request costs the core a whole snapshot; sending one costs a client
    // nothing. The client throttles itself, but a modified client simply does not.
    private static final SyncRateLimiter SYNC_LIMITER = new SyncRateLimiter();

    private ChannelManager() {}

    public static void init() {
        Tally plugin = Tally.getInstance();

        // Registering the incoming channel is what makes Bukkit advertise it in minecraft:register
        // on join, which in turn is what makes the client's canSend check pass.
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, TallyProtocol.CHANNEL);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, TallyProtocol.CHANNEL, ChannelManager::receive);
    }

    public static void shutdown() {
        Tally plugin = Tally.getInstance();

        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin);
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin);

        PROTOCOL_VERSIONS.clear();
        SYNC_LIMITER.clear();
        LISTENERS.clear();
    }

    public static boolean isInstalled(Player player) {
        return player.getListeningPluginChannels().contains(TallyProtocol.CHANNEL);
    }

    // Null when the player never handshook.
    public static Integer protocolVersion(Player player) {
        return PROTOCOL_VERSIONS.get(player.getUniqueId());
    }

    public static void forget(UUID playerId) {
        PROTOCOL_VERSIONS.remove(playerId);
        SYNC_LIMITER.forget(playerId);
    }

    public static void addListener(TallyRequestListener listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(TallyRequestListener listener) {
        LISTENERS.remove(listener);
    }

    // Raw bytes, unframed. Fabric writes the payload the same way, which is what lets one client
    // implementation serve both platforms.
    public static void send(Player player, byte[] payload) {
        if (!isInstalled(player)) {
            return;
        }

        player.sendPluginMessage(Tally.getInstance(), TallyProtocol.CHANNEL, payload);
    }

    private static void receive(String channel, Player player, byte[] message) {
        TallyC2SPacket packet;

        try {
            packet = TallyPackets.decodeC2S(message);
        } catch (TallyProtocolException e) {
            // The client's problem, not a reason to drop anyone.
            Tally.getInstance().getLogger().warning("Discarding malformed packet from " + player.getName() + ": " + e.getMessage());
            return;
        }

        if (packet instanceof TallyC2SPacket.Hello hello) {
            PROTOCOL_VERSIONS.put(player.getUniqueId(), hello.protocolVersion());

            // Answered here rather than by the core, so the handshake completes even for a core
            // that registers no listener.
            send(player, TallyPackets.encode(new TallyS2CPacket.HelloAck(TallyProtocol.PROTOCOL_VERSION)));

            for (TallyRequestListener listener : LISTENERS) {
                listener.onHello(player, hello.protocolVersion());
            }

            return;
        }

        if (packet instanceof TallyC2SPacket.RequestSync request) {
            // Dropped in silence: a line of log per refused request would be the very flood this
            // prevents. Hello is not limited — one per connection, fixed cost.
            if (!SYNC_LIMITER.allow(player.getUniqueId())) {
                return;
            }

            for (TallyRequestListener listener : LISTENERS) {
                listener.onSyncRequest(player, request.boardId());
            }
        }
    }
}
