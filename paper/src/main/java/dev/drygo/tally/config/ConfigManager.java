package dev.drygo.tally.config;

import dev.drygo.tally.utils.ChatUtils;
import dev.drygo.tally.Tally;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

public class ConfigManager {
    private static Tally plugin;
    private static FileConfiguration messagesConfig;

    public static void init(Tally plugin) {
        ConfigManager.plugin = plugin;
    }

    public static void reloadAll() {
        loadConfig();
        reloadMessages();
        ChatUtils.reloadPrefix();
    }

    public static void loadConfig() {
        try {
            plugin.saveDefaultConfig();
            plugin.reloadConfig();
            plugin.getLogger().info("config.yml loaded.");
        } catch (Exception e) {
            plugin.getLogger().severe("Failed to load config.yml: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public static void reloadMessages() {
        try {
            File messagesFile = new File(plugin.getDataFolder(), "messages.yml");
            if (!messagesFile.exists()) {
                plugin.saveResource("messages.yml", false);
                plugin.getLogger().info("messages.yml created.");
            } else {
                plugin.getLogger().info("messages.yml loaded.");
            }
            messagesConfig = YamlConfiguration.loadConfiguration(messagesFile);
        } catch (Exception e) {
            plugin.getLogger().severe("Failed to load messages.yml: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public static FileConfiguration getMessageConfig() {
        return messagesConfig;
    }
}