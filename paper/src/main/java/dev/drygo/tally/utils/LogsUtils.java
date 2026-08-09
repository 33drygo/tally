package dev.drygo.tally.utils;

import dev.drygo.tally.Tally;
import org.bukkit.Bukkit;

import java.util.List;

public class LogsUtils {
    public static void sendStartupMessage() {
        Tally plugin = Tally.getInstance();
        List<String> authors = plugin.getDescription().getAuthors();
        var console = Bukkit.getConsoleSender();
        console.sendMessage(ChatUtils.formatColor(" "));
        console.sendMessage(ChatUtils.formatColor("&c&lTally #a0ff72plugin enabled!"));
        console.sendMessage(ChatUtils.formatColor("#ffe94fVersion: #ffffff" + plugin.getDescription().getVersion()));
        console.sendMessage(ChatUtils.formatColor("#ffe94fDeveloped by: #ffffff" + String.join(", ", authors)));
        console.sendMessage(ChatUtils.formatColor(" "));
    }
    public static void sendShutdownMessage() {
        Tally plugin = Tally.getInstance();
        List<String> authors = plugin.getDescription().getAuthors();
        var console = Bukkit.getConsoleSender();
        console.sendMessage(ChatUtils.formatColor(" "));
        console.sendMessage(ChatUtils.formatColor("&c&lTally #ff7272plugin disabled!"));
        console.sendMessage(ChatUtils.formatColor("#ffe94fVersion: #ffffff" + plugin.getDescription().getVersion()));
        console.sendMessage(ChatUtils.formatColor("#ffe94fDeveloped by: #ffffff" + String.join(", ", authors)));
        console.sendMessage(ChatUtils.formatColor(" "));
    }
}
