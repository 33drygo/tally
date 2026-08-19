package dev.drygo.tally.client;

import dev.drygo.tally.client.board.ClientBoardManager;
import dev.drygo.tally.client.board.PreviewBoards;
import dev.drygo.tally.client.command.TallyClientCommand;
import dev.drygo.tally.client.hud.HudRegistration;
import dev.drygo.tally.client.network.TallyClientNetworking;
import dev.drygo.tally.client.theme.ThemeLoader;

import net.fabricmc.api.ClientModInitializer;

public class TallyClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		TallyClientNetworking.register();
		ClientBoardManager.register();
		ThemeLoader.register();
		HudRegistration.register();
		TallyClientCommand.register();
		PreviewBoards.register();
	}
}
