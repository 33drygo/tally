package dev.drygo.tally;

import dev.drygo.tally.command.TallyCommand;
import dev.drygo.tally.network.TallyNetworking;
import dev.drygo.tally.network.TallyServerNetworking;

import net.fabricmc.api.ModInitializer;

import net.minecraft.util.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Tally implements ModInitializer {
	public static final String MOD_ID = "tally";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		// Runs on the dedicated server and on the client alike, which is what both sides need for
		// the payload type to be registered before anything is sent.
		TallyNetworking.registerPayloadTypes();
		TallyServerNetworking.register();
		TallyCommand.register();
	}

	public static Identifier id(String path) {
		return Identifier.of(MOD_ID, path);
	}
}
