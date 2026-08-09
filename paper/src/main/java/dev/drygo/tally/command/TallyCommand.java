package dev.drygo.tally.command;

import co.aikar.commands.BaseCommand;
import co.aikar.commands.annotation.CommandAlias;
import co.aikar.commands.annotation.CommandCompletion;
import co.aikar.commands.annotation.CommandPermission;
import co.aikar.commands.annotation.Default;
import co.aikar.commands.annotation.Subcommand;
import co.aikar.commands.annotation.Syntax;
import co.aikar.commands.bukkit.contexts.OnlinePlayer;
import dev.drygo.tally.Tally;
import dev.drygo.tally.TallyServer;
import dev.drygo.tally.api.TallyProtocol;
import dev.drygo.tally.utils.ChatUtils;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

@CommandAlias("tallyadmin")
@CommandPermission("tally.admin")
public class TallyCommand extends BaseCommand {

    @Default
    @Subcommand("help")
    public void onHelp(CommandSender sender) {
        sender.sendMessage(ChatUtils.getMessage("help", null));
    }

    @Subcommand("reload")
    public void onReload(CommandSender sender) {
        Tally.reload();
        sender.sendMessage(ChatUtils.getMessage("reload.success", null));
    }

    @Subcommand("who")
    @CommandPermission("tally.who")
    @Syntax("<player>")
    @CommandCompletion("@players")
    public void onWho(CommandSender sender, OnlinePlayer target) {
        Player player = target.getPlayer();
        String name = player.getName();

        if (!TallyServer.isInstalled(player)) {
            sender.sendMessage(describe("who.not_installed", name, 0));
            return;
        }

        Integer version = TallyServer.protocolVersion(player);

        // Channel open but no handshake: usually they joined before the core started listening.
        if (version == null) {
            sender.sendMessage(describe("who.no_handshake", name, 0));
            return;
        }

        String path = version == TallyProtocol.PROTOCOL_VERSION ? "who.ok" : "who.mismatch";
        sender.sendMessage(describe(path, name, version));
    }

    private String describe(String path, String target, int version) {
        return ChatUtils.getMessage(path, null)
                .replace("%target%", target)
                .replace("%version%", String.valueOf(version))
                .replace("%server%", String.valueOf(TallyProtocol.PROTOCOL_VERSION));
    }
}
