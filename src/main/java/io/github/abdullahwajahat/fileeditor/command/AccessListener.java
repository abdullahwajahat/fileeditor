package io.github.abdullahwajahat.fileeditor.command;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandSendEvent;

/**
 * Hides a command and its aliases from the command list (and tab-complete) of
 * every player who may not use it.
 */
public final class AccessListener implements Listener {
    private final Predicate<CommandSender> mayUse;
    private final Set<String> labels = new HashSet<>();

    public AccessListener(FileEditorPlugin plugin, PluginCommand command, Predicate<CommandSender> mayUse) {
        this.mayUse = mayUse;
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
        if (!mayUse.test(event.getPlayer())) {
            event.getCommands().removeIf(c -> labels.contains(c.toLowerCase(Locale.ROOT)));
        }
    }
}
