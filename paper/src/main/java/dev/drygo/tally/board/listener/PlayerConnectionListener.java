package dev.drygo.tally.board.listener;

import dev.drygo.tally.board.manager.ChannelManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public class PlayerConnectionListener implements Listener {

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ChannelManager.forget(event.getPlayer().getUniqueId());
    }
}
