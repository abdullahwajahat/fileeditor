package io.github.abdullahwajahat.fileeditor.command;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import io.github.abdullahwajahat.fileeditor.console.ConsoleLog;
import io.github.abdullahwajahat.fileeditor.session.ConsoleView;
import io.github.abdullahwajahat.fileeditor.session.EditorSession;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/**
 * /console: opens the console page on the screen, where commands can be typed.
 *
 * <p>Only for players in allowed-players, not for players they gave access to. The
 * command itself never runs anything, so it doesn't matter if something else runs
 * it as an owner: that only opens the page in front of them.
 */
public final class ConsoleCommand implements TabExecutor {
    private final FileEditorPlugin plugin;
    private final ConsoleLog log;

    public ConsoleCommand(FileEditorPlugin plugin, ConsoleLog log) {
        this.plugin = plugin;
        this.log = log;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can open the console screen.");
            return true;
        }
        if (!plugin.isOwner(player)) {
            player.sendMessage(Component.text("You are not allowed to use the console.", NamedTextColor.RED));
            return true;
        }
        if (args.length > 0) {
            player.sendMessage(Component.text("Nothing was run. Use /console on its own, then click the line at the "
                    + "bottom to type a command.", NamedTextColor.YELLOW));
            return true;
        }
        EditorSession current = plugin.sessions().get(player);
        if (current != null && current.view() instanceof ConsoleView) {
            current.recenter();
            return true;
        }
        if (current != null && current.view() != null && !current.view().confirmLeave()) {
            current.render();
            player.sendMessage(Component.text("You have unsaved changes on the screen. Run the command "
                    + "again to discard them, or Save first.", NamedTextColor.YELLOW));
            return true;
        }
        EditorSession session = plugin.sessions().getOrCreate(player);
        session.info("Click the line above to type a command. Scroll to see older output.");
        session.show(new ConsoleView(session, plugin, log));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
