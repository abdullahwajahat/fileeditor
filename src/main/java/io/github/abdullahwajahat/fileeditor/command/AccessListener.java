package io.github.abdullahwajahat.fileeditor.command;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandSendEvent;

/**
 * Hides /files, /fe and /fileeditor from the command list (and tab-complete)
 * of every player who isn't in allowed-players.
 */
public final class AccessListener implements Listener {
    private final FileEditorPlugin plugin;
    private final Set<String> labels = new HashSet<>();

    public AccessListener(FileEditorPlugin plugin, PluginCommand command) {
        this.plugin = plugin;
        String namespace = plugin.getName().toLowerCase(Locale.ROOT) + ":";
        Set<String> names = new HashSet<>(command.getAliases());
        names.add(command.getName());
        for (String name : names) {
            String lower = name.toLowerCase(Locale.ROOT);
            labels.add(lower);
            labels.add(namespace + lower);
        }
    }

    @EventHandler
    public void onCommandSend(PlayerCommandSendEvent event) {
        if (!plugin.isAllowed(event.getPlayer())) {
            event.getCommands().removeIf(c -> labels.contains(c.toLowerCase(Locale.ROOT)));
        }
    }
}
