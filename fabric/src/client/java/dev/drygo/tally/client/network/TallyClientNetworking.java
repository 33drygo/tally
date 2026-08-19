package dev.drygo.tally.client.network;

import dev.drygo.tally.Tally;
import dev.drygo.tally.api.TallyC2SPacket;
import dev.drygo.tally.api.TallyPackets;
import dev.drygo.tally.api.TallyProtocol;
import dev.drygo.tally.api.TallyProtocolException;
import dev.drygo.tally.api.TallyS2CPacket;
import dev.drygo.tally.client.board.ClientBoardManager;
import dev.drygo.tally.client.hud.PlayerSkins;
import dev.drygo.tally.network.TallyPayload;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class TallyClientNetworking {
	private static boolean helloSent;

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(TallyPayload.ID, (payload, context) -> {
			TallyS2CPacket packet;

			try {
				packet = TallyPackets.decodeS2C(payload.data());
			} catch (TallyProtocolException e) {
				Tally.LOGGER.warn("Discarding malformed packet from the server: {}", e.getMessage());
				return;
			}

			ClientBoardManager.handle(packet);
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ClientBoardManager.clear();
			PlayerSkins.clear();
			helloSent = false;
		});

		// Sent from a tick rather than the join event because the server's channel registration
		// races it: on Paper the channel list arrives in its own packet, so canSend can still be
		// false at join and become true a moment later.
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (helloSent || client.getNetworkHandler() == null || !ClientPlayNetworking.canSend(TallyPayload.ID)) {
				return;
			}

			helloSent = true;
			send(new TallyC2SPacket.Hello(TallyProtocol.PROTOCOL_VERSION));
		});
	}

	public static void requestSync(String boardId) {
		send(new TallyC2SPacket.RequestSync(boardId));
	}

	private static void send(TallyC2SPacket packet) {
		if (!ClientPlayNetworking.canSend(TallyPayload.ID)) {
			return;
		}

		ClientPlayNetworking.send(new TallyPayload(TallyPackets.encode(packet)));
	}

	private TallyClientNetworking() {
	}
}
