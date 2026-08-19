package dev.drygo.tally.network;

import dev.drygo.tally.Tally;
import dev.drygo.tally.TallyRequestListener;
import dev.drygo.tally.api.SyncRateLimiter;
import dev.drygo.tally.api.TallyC2SPacket;
import dev.drygo.tally.api.TallyPackets;
import dev.drygo.tally.api.TallyProtocol;
import dev.drygo.tally.api.TallyProtocolException;
import dev.drygo.tally.api.TallyS2CPacket;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

// Internal. Cores talk to TallyServer.
public final class TallyServerNetworking {
	private static final List<TallyRequestListener> LISTENERS = new CopyOnWriteArrayList<>();

	// Kept so /tally who can answer the question that actually comes up mid-event: is this
	// player's board broken because they lack the mod, or because they are on an old one.
	private static final Map<UUID, Integer> PROTOCOL_VERSIONS = new ConcurrentHashMap<>();

	// Answering a sync request costs the core a whole snapshot; sending one costs a client
	// nothing. The client throttles itself, but a modified client simply does not.
	private static final SyncRateLimiter SYNC_LIMITER = new SyncRateLimiter();

	public static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			PROTOCOL_VERSIONS.remove(handler.player.getUuid());
			SYNC_LIMITER.forget(handler.player.getUuid());
		});

		ServerPlayNetworking.registerGlobalReceiver(TallyPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();

			TallyC2SPacket packet;

			try {
				packet = TallyPackets.decodeC2S(payload.data());
			} catch (TallyProtocolException e) {
				// The client's problem, not a reason to drop the connection.
				Tally.LOGGER.warn("Discarding malformed packet from {}: {}", player.getName().getString(), e.getMessage());
				return;
			}

			switch (packet) {
				case TallyC2SPacket.Hello hello -> {
					PROTOCOL_VERSIONS.put(player.getUuid(), hello.protocolVersion());

					// Answered here rather than by the core, so the handshake completes even for a
					// core that registers no listener.
					ServerPlayNetworking.send(player, new TallyPayload(
							TallyPackets.encode(new TallyS2CPacket.HelloAck(TallyProtocol.PROTOCOL_VERSION))));

					for (TallyRequestListener listener : LISTENERS) {
						listener.onHello(player, hello.protocolVersion());
					}
				}
				case TallyC2SPacket.RequestSync request -> {
					// Dropped in silence: a line of log per refused request would be the very
					// flood this prevents. Hello is not limited — one per connection, fixed cost.
					if (!SYNC_LIMITER.allow(player.getUuid())) {
						return;
					}

					for (TallyRequestListener listener : LISTENERS) {
						listener.onSyncRequest(player, request.boardId());
					}
				}
			}
		});
	}

	// Null if the player never handshook.
	public static Integer protocolVersion(ServerPlayerEntity player) {
		return PROTOCOL_VERSIONS.get(player.getUuid());
	}

	public static void addListener(TallyRequestListener listener) {
		LISTENERS.add(listener);
	}

	public static void removeListener(TallyRequestListener listener) {
		LISTENERS.remove(listener);
	}

	private TallyServerNetworking() {
	}
}
