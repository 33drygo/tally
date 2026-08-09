package dev.drygo.tally.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import dev.drygo.tally.TallyServer;
import dev.drygo.tally.api.TallyProtocol;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.command.permission.Permission;
import net.minecraft.command.permission.PermissionLevel;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

// Server-side diagnostics. Nothing here mutates a board: the core owns the data, and a second
// writer would be overwritten by the next snapshot — or worse, wouldn't be, and the board would
// stop matching the event.
//
// Deliberately NOT under /tally, which the client mod owns. Fabric only forwards a command to the
// server when the client dispatcher raises unknownCommand or parseException; an unrecognised
// subcommand under a root the client does own raises unknownArgument instead, which is not
// forwarded. Sharing the root would make this unreachable for anyone who has the mod installed —
// that is, for every admin who would want to run it.
public final class TallyCommand {
	// 1.21.11 replaced numeric permission levels with this; OWNERS is the old level 4.
	private static final Permission REQUIRED = new Permission.Level(PermissionLevel.OWNERS);

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				dispatcher.register(CommandManager.literal("tallyadmin")
						.requires(source -> source.getPermissions().hasPermission(REQUIRED))
						.then(CommandManager.literal("who")
								.then(CommandManager.argument("player", EntityArgumentType.player())
										.executes(TallyCommand::who)))));
	}

	private static int who(CommandContext<ServerCommandSource> context) throws CommandSyntaxException {
		ServerPlayerEntity target = EntityArgumentType.getPlayer(context, "player");
		String name = target.getName().getString();

		if (!TallyServer.isInstalled(target)) {
			context.getSource().sendFeedback(() -> Text.literal(name + " does not have Tally installed")
					.formatted(Formatting.RED), false);
			return 0;
		}

		Integer version = TallyServer.protocolVersion(target);

		if (version == null) {
			// Channel open but no handshake, which usually means they joined before the core
			// started listening.
			context.getSource().sendFeedback(() -> Text.literal(name + " has Tally but never handshook")
					.formatted(Formatting.YELLOW), false);
			return 0;
		}

		Formatting colour = version == TallyProtocol.PROTOCOL_VERSION ? Formatting.GREEN : Formatting.YELLOW;

		context.getSource().sendFeedback(() -> Text.literal(
				name + " has Tally, protocol v" + version + " (server speaks v" + TallyProtocol.PROTOCOL_VERSION + ")")
				.formatted(colour), false);

		return 1;
	}

	private TallyCommand() {
	}
}
