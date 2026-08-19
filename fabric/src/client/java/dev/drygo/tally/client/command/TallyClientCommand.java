package dev.drygo.tally.client.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;

import dev.drygo.tally.api.BoardLayout;
import dev.drygo.tally.api.TallyS2CPacket;
import dev.drygo.tally.client.board.ClientBoard;
import dev.drygo.tally.client.board.ClientBoardManager;
import dev.drygo.tally.client.board.PreviewBoards;
import dev.drygo.tally.client.network.TallyClientNetworking;
import dev.drygo.tally.client.theme.ThemeLoader;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.MinecraftClient;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.IdentifierArgumentType;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// All of /tally lives here because board state does: the server knows what it sent, only the
// client knows what it currently holds and draws.
//
// The server's diagnostics deliberately sit under their own root, /tallyadmin. Fabric forwards a
// command to the server only when the client dispatcher raises unknownCommand or parseException,
// and an unrecognised subcommand under a root the client owns raises unknownArgument instead,
// which is not forwarded. Hanging them off this root would make them unreachable for anyone with
// the mod installed — that is, for every admin who would want to run them. See
// dev.drygo.tally.command.TallyCommand.
public final class TallyClientCommand {
	private static final int DEFAULT_ENTRIES = 50;
	private static final int DEFAULT_ELIMINATED = 10;

	private static final SuggestionProvider<FabricClientCommandSource> BOARD_IDS =
			(context, builder) -> CommandSource.suggestMatching(ClientBoardManager.boards().keySet(), builder);

	private static final SuggestionProvider<FabricClientCommandSource> THEME_IDS =
			(context, builder) -> CommandSource.suggestMatching(availableThemes(), builder);

	public static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommandManager.literal("tally")
						.then(ClientCommandManager.literal("list")
								.executes(TallyClientCommand::list))
						// greedyString, not string(): Brigadier's unquoted strings reject ':', and
						// board ids are identifiers. Safe as the trailing argument.
						.then(ClientCommandManager.literal("info")
								.then(ClientCommandManager.argument("board", StringArgumentType.greedyString())
										.suggests(BOARD_IDS)
										.executes(TallyClientCommand::info)))
						.then(ClientCommandManager.literal("resync")
								.then(ClientCommandManager.argument("board", StringArgumentType.greedyString())
										.suggests(BOARD_IDS)
										.executes(TallyClientCommand::resync)))
						// A sibling of preview rather than a child of it: as a child it sits beside
						// the theme argument and Brigadier warns about the ambiguity on every start.
						.then(ClientCommandManager.literal("stop")
								.executes(TallyClientCommand::previewStop))
						.then(ClientCommandManager.literal("live")
								.executes(context -> live(context, null))
								.then(ClientCommandManager.argument("interval_ticks", IntegerArgumentType.integer(1, 200))
										.executes(context -> live(context,
												IntegerArgumentType.getInteger(context, "interval_ticks")))))
						.then(ClientCommandManager.literal("preview")
								.then(ClientCommandManager.argument("theme", IdentifierArgumentType.identifier())
										.suggests(THEME_IDS)
										.executes(context -> preview(context, DEFAULT_ENTRIES, DEFAULT_ELIMINATED, null))
										.then(ClientCommandManager.argument("entries", IntegerArgumentType.integer(1))
												.executes(context -> preview(context,
														IntegerArgumentType.getInteger(context, "entries"),
														DEFAULT_ELIMINATED, null))
												.then(ClientCommandManager.argument("eliminated", IntegerArgumentType.integer(0))
														.executes(context -> preview(context,
																IntegerArgumentType.getInteger(context, "entries"),
																IntegerArgumentType.getInteger(context, "eliminated"), null))
														.then(ClientCommandManager.argument("self_rank", IntegerArgumentType.integer(0))
																.executes(context -> preview(context,
																		IntegerArgumentType.getInteger(context, "entries"),
																		IntegerArgumentType.getInteger(context, "eliminated"),
																		IntegerArgumentType.getInteger(context, "self_rank"))))))))));
	}

	private static int list(CommandContext<FabricClientCommandSource> context) {
		Map<String, ClientBoard> boards = ClientBoardManager.boards();
		FabricClientCommandSource source = context.getSource();

		if (boards.isEmpty()) {
			source.sendFeedback(Text.literal("No boards loaded.").formatted(Formatting.GRAY));
			return 0;
		}

		source.sendFeedback(Text.literal("Tally boards (" + boards.size() + ")").formatted(Formatting.GOLD));

		for (ClientBoard board : boards.values()) {
			boolean visible = board.boardId().equals(ClientBoardManager.visibleBoardId());
			StringBuilder line = new StringBuilder("  ").append(board.boardId());

			if (board.hasTheme()) {
				line.append("  ").append(board.themeId());
			} else {
				// Waiting on the core to answer a sync request.
				line.append("  (no theme yet)");
			}

			TallyS2CPacket.BoardSnapshot snapshot = board.snapshot();

			if (snapshot != null) {
				line.append("  ").append(snapshot.rows().size()).append(" rows")
						.append("  ").append(snapshot.eliminationCount()).append('/')
						.append(snapshot.totalEntries()).append(" eliminated");
			}

			if (visible) {
				line.append("  [visible]");
			}

			source.sendFeedback(Text.literal(line.toString())
					.formatted(visible ? Formatting.WHITE : Formatting.GRAY));
		}

		return boards.size();
	}

	private static int info(CommandContext<FabricClientCommandSource> context) {
		String boardId = StringArgumentType.getString(context, "board");
		FabricClientCommandSource source = context.getSource();
		ClientBoard board = ClientBoardManager.get(boardId);

		if (board == null) {
			source.sendError(Text.literal("No board '" + boardId + "' on this client."));
			return 0;
		}

		source.sendFeedback(Text.literal("Board " + boardId).formatted(Formatting.GOLD));
		source.sendFeedback(Text.literal("  theme  " + (board.hasTheme() ? board.themeId() : "(none)"))
				.formatted(Formatting.GRAY));

		TallyS2CPacket.BoardSnapshot snapshot = board.snapshot();

		if (snapshot == null) {
			source.sendFeedback(Text.literal("  no snapshot received yet").formatted(Formatting.GRAY));
			return 1;
		}

		source.sendFeedback(Text.literal("  seq    " + snapshot.seq()).formatted(Formatting.GRAY));
		source.sendFeedback(Text.literal("  scope  " + snapshot.totalEntries() + " entries, "
				+ snapshot.eliminationCount() + " facing elimination").formatted(Formatting.GRAY));
		source.sendFeedback(Text.literal("  self   "
				+ (board.self() == null ? "spectator" : board.self().name() + " (#" + board.self().rank() + ")"))
				.formatted(Formatting.GRAY));

		for (BoardLayout.Entry entry : board.layout()) {
			int members = board.membersOf(entry.row().entryId()).size();

			// Same derivation the renderer runs, so what prints here is exactly what is on screen.
			source.sendFeedback(Text.literal(String.format("  #%-4d %-28s %10s  %s%s",
					entry.row().rank(),
					entry.row().name(),
					entry.row().hasDisplay() ? entry.row().display() : Long.toString(entry.row().value()),
					entry.state(),
					// Only when there is a roster at all, so the common board reads as it did.
					board.hasRoster() ? "  " + members + " members" : "")).formatted(colourOf(entry)));
		}

		return 1;
	}

	private static int resync(CommandContext<FabricClientCommandSource> context) {
		String boardId = StringArgumentType.getString(context, "board");

		TallyClientNetworking.requestSync(boardId);
		context.getSource().sendFeedback(Text.literal("Asked the server to resend " + boardId)
				.formatted(Formatting.GRAY));

		return 1;
	}

	private static int preview(CommandContext<FabricClientCommandSource> context, int entries, int eliminated,
	                           Integer selfRank) {
		// IdentifierArgumentType's own getter is typed to the server's command source, but the
		// argument type itself is source-agnostic, so the value is read straight off the context.
		Identifier theme = context.getArgument("theme", Identifier.class);
		int rank = selfRank == null ? Math.max(1, entries / 2) : selfRank;

		int rows = PreviewBoards.show(theme.toString(), entries, eliminated, rank);

		context.getSource().sendFeedback(Text.literal("Previewing " + theme + " - " + rows + " rows, "
				+ entries + " entries, " + eliminated + " eliminated, "
				+ (rank >= 1 && rank <= entries ? "you at #" + rank : "as a spectator"))
				.formatted(Formatting.GREEN));
		context.getSource().sendFeedback(Text.literal("Edit the pack and press F3+T, then run this again.")
				.formatted(Formatting.DARK_GRAY));

		return rows;
	}

	private static int live(CommandContext<FabricClientCommandSource> context, Integer intervalTicks) {
		Boolean running = PreviewBoards.toggleLive(intervalTicks);

		if (running == null) {
			context.getSource().sendError(Text.literal("Start a preview first: /tally preview <theme>"));
			return 0;
		}

		if (!running) {
			context.getSource().sendFeedback(Text.literal("Live churn stopped.").formatted(Formatting.GRAY));
			return 0;
		}

		context.getSource().sendFeedback(Text.literal("Live churn on, every "
				+ PreviewBoards.intervalTicks() + " ticks. Rows slide and scores count up between updates.")
				.formatted(Formatting.GREEN));

		return 1;
	}

	private static int previewStop(CommandContext<FabricClientCommandSource> context) {
		if (!PreviewBoards.active()) {
			context.getSource().sendError(Text.literal("No preview running."));
			return 0;
		}

		PreviewBoards.stop();
		context.getSource().sendFeedback(Text.literal("Preview stopped.").formatted(Formatting.GRAY));

		return 1;
	}

	private static Formatting colourOf(BoardLayout.Entry entry) {
		return switch (entry.state()) {
			case NORMAL -> Formatting.WHITE;
			case ELIMINATED -> Formatting.RED;
			case SELF -> Formatting.GREEN;
			case SELF_ELIMINATED -> Formatting.LIGHT_PURPLE;
		};
	}

	// Every theme the loaded packs actually contain, so a designer sees their own.
	private static List<String> availableThemes() {
		List<String> themes = new ArrayList<>();
		themes.add(ThemeLoader.DEFAULT_THEME_ID);

		MinecraftClient.getInstance().getResourceManager()
				.findResources("tally/themes", path -> path.getPath().endsWith(".json"))
				.keySet()
				.forEach(path -> {
					String name = path.getPath().substring("tally/themes/".length(), path.getPath().length() - ".json".length());
					String id = path.getNamespace() + ":" + name;

					if (!themes.contains(id)) {
						themes.add(id);
					}
				});

		return themes;
	}

	private TallyClientCommand() {
	}
}
