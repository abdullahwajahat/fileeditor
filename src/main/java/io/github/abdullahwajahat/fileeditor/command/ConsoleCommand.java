package io.github.abdullahwajahat.fileeditor.command;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import io.github.abdullahwajahat.fileeditor.console.ConsoleFeed;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandException;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * /console &lt;command&gt;     run a command as the console and see what it prints
 * /console               turn a live view of the console on or off
 *
 * <p>Only for players in allowed-players, not for players they gave access to. It
 * must come from the player's own client: commands run as them by /execute, a
 * command block or a plugin are refused, so nobody can use it through an owner.
 * (A plugin can still fake a sent command with Player.chat, but plugins can already
 * do anything the console can.)
 */
public final class ConsoleCommand implements TabExecutor, Listener {
    /** How long a command's output is shown, in ticks. */
    private static final int OUTPUT_TICKS = 60;
    private static final int LINES_PER_TICK = 10;

    private final FileEditorPlugin plugin;
    private final ConsoleFeed feed;
    /** Players with the live view on. */
    private final Set<UUID> live = new HashSet<>();
    /** Ticks left for players who are only shown a command's output. */
    private final Map<UUID, Integer> output = new HashMap<>();
    /** Players whose client sent /console and whose command hasn't run yet. */
    private final Set<UUID> typed = new HashSet<>();

    public ConsoleCommand(FileEditorPlugin plugin, ConsoleFeed feed) {
        this.plugin = plugin;
        this.feed = feed;
    }

    /** Only fired for commands a player's client sends, and the command runs right after it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommandSent(PlayerCommandPreprocessEvent event) {
        String label = event.getMessage().split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (label.equals("/console") || label.equals("/fileeditor:console")) {
            typed.add(event.getPlayer().getUniqueId());
        } else {
            typed.remove(event.getPlayer().getUniqueId());
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players use /console; you can run commands directly.");
            return true;
        }
        boolean sentByClient = typed.remove(player.getUniqueId());
        if (!plugin.isOwner(player)) {
            player.sendMessage(Component.text("You are not allowed to use the console.", NamedTextColor.RED));
            return true;
        }
        if (!sentByClient) {
            plugin.getLogger().warning("Refused /console for " + player.getName()
                    + ": something else ran it as them. Arguments: " + String.join(" ", args));
            player.sendMessage(Component.text("Something tried to run /console as you and was refused.",
                    NamedTextColor.RED));
            return true;
        }
        String line = String.join(" ", args).strip();
        while (line.startsWith("/")) {
            line = line.substring(1).strip();
        }
        if (line.isEmpty()) {
            toggleLive(player);
        } else {
            run(player, line);
        }
        return true;
    }

    private void toggleLive(Player player) {
        boolean on = live.add(player.getUniqueId());
        if (!on) {
            live.remove(player.getUniqueId());
        }
        updateFeed();
        player.sendMessage(Component.text(on
                ? "Live console on. Run /console again to turn it off, or /console <command> to run a command."
                : "Live console off.", NamedTextColor.GOLD));
    }

    private void run(Player player, String line) {
        plugin.getLogger().info(player.getName() + " runs as console: " + line);
        output.put(player.getUniqueId(), OUTPUT_TICKS);
        updateFeed();
        player.sendMessage(Component.text("> " + line, NamedTextColor.GOLD));
        // On the next tick, so it isn't run from inside the player's own command.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!plugin.isOwner(player)) {
                return;
            }
            try {
                if (!plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(), line)) {
                    player.sendMessage(Component.text("Unknown command.", NamedTextColor.RED));
                }
            } catch (CommandException e) {
                player.sendMessage(Component.text("The command failed; see the server log.", NamedTextColor.RED));
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Console command failed: " + line, e);
            }
        });
    }

    /** Every tick: shows new console lines to whoever is watching and still an owner. */
    public void tick() {
        // A command runs in the tick its client sent it, so anything left over was never run.
        typed.clear();
        if (live.isEmpty() && output.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, Integer>> it = output.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> entry = it.next();
            entry.setValue(entry.getValue() - 1);
            if (entry.getValue() <= 0 || !mayWatch(entry.getKey())) {
                it.remove();
            }
        }
        live.removeIf(id -> !mayWatch(id));
        Set<UUID> watching = new HashSet<>(live);
        watching.addAll(output.keySet());
        List<String> lines = watching.isEmpty() ? List.of() : feed.take(LINES_PER_TICK);
        for (UUID id : watching) {
            Player player = plugin.getServer().getPlayer(id);
            for (String text : lines) {
                player.sendMessage(Component.text(text, NamedTextColor.GRAY));
            }
        }
        updateFeed();
    }

    private boolean mayWatch(UUID id) {
        Player player = plugin.getServer().getPlayer(id);
        return player != null && plugin.isOwner(player);
    }

    private void updateFeed() {
        feed.setOpen(!live.isEmpty() || !output.isEmpty());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        live.remove(id);
        output.remove(id);
        typed.remove(id);
        updateFeed();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
