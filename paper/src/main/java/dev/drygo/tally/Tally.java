package dev.drygo.tally;

import co.aikar.commands.PaperCommandManager;
import dev.drygo.tally.board.listener.PlayerConnectionListener;
import dev.drygo.tally.board.manager.ChannelManager;
import dev.drygo.tally.command.CommandMessages;
import dev.drygo.tally.command.TallyCommand;
import dev.drygo.tally.config.ConfigManager;
import dev.drygo.tally.utils.LogsUtils;
import lombok.Getter;
import org.bukkit.plugin.java.JavaPlugin;

public class Tally extends JavaPlugin {
    @Getter
    private static Tally instance;
    @Getter
    private static PaperCommandManager commandManager;

    @Override
    public void onEnable() {
        instance = this;
        ConfigManager.init(this);
        ConfigManager.reloadAll();

        commandManager = new PaperCommandManager(this);
        CommandMessages.setup();

        registerCommands();
        registerListeners();
        initManagers();

        LogsUtils.sendStartupMessage();
    }

    @Override
    public void onDisable() {
        ChannelManager.shutdown();
        LogsUtils.sendShutdownMessage();
    }

    private void registerCommands() {
        commandManager.registerCommand(new TallyCommand());
    }

    private void registerListeners() {
        getServer().getPluginManager().registerEvents(new PlayerConnectionListener(), this);
    }

    private void initManagers() {
        ChannelManager.init();
    }

    public static void reload() {
        ConfigManager.reloadAll();
        CommandMessages.setup();
    }
}
