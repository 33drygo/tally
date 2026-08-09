package dev.drygo.tally.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public final class TallyNetworking {
	// Called from the common main entrypoint, which also runs on the client — which is why this
	// lives here. Both sides need both registries: the client to decode what the core sends and
	// to send its own handshake, the server the mirror of that.
	public static void registerPayloadTypes() {
		PayloadTypeRegistry.playS2C().register(TallyPayload.ID, TallyPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(TallyPayload.ID, TallyPayload.CODEC);
	}

	private TallyNetworking() {
	}
}
