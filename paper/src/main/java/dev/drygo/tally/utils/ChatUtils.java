package dev.drygo.tally.utils;

import dev.drygo.tally.config.ConfigManager;
import dev.drygo.tally.Tally;
import lombok.Getter;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ChatUtils {
    @Getter
    public static String prefix;

    public static String formatColor(String message) {
        message = replaceHexColors(message);
        return ChatColor.translateAlternateColorCodes('&', message);
    }

    private static String replaceHexColors(String message) {
        Pattern hexPattern = Pattern.compile("#([A-Fa-f0-9]{6})");
        Matcher matcher = hexPattern.matcher(message);
        StringBuilder buffer = new StringBuilder();

        while (matcher.find()) {
            String hexColor = matcher.group(1);
            StringBuilder color = new StringBuilder("&x");
            for (char c : hexColor.toCharArray()) {
                color.append("&").append(c);
            }
            matcher.appendReplacement(buffer, color.toString());
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    public static String getMessage(String path, Player player) {

        String message = ConfigManager.getMessageConfig().isList(path)
                ? String.join("\n", ConfigManager.getMessageConfig().getStringList(path))
                : ConfigManager.getMessageConfig().getString(path);

        if (message == null || message.isEmpty()) {
            Tally.getInstance().getLogger().warning("[WARNING] Message not found: " + path);
            return ChatUtils.formatColor("&r" + getPrefix() + " #FF0000&l[ERROR] #FF3535Message not found: " + path);
        }

        message = message.replace("%player%", player != null ? player.getName() : "Unknown");

        message = message.replace("%prefix%", getPrefix());

        return ChatUtils.formatColor(message);
    }

    public static void reloadPrefix() {
        String prefix = ConfigManager.getMessageConfig().getString("prefix");
        if (prefix != null) {
            ChatUtils.prefix = prefix;
        } else {
            ChatUtils.prefix = ChatUtils.formatColor("#FFA9BC&lTally &cDefault Prefix &8»&r");
        }
    }
}