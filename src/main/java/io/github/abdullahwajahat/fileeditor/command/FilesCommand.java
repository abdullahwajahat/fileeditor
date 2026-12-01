package io.github.abdullahwajahat.fileeditor.command;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.files.FileAccessException;
import io.github.abdullahwajahat.fileeditor.files.TextDocument;
import io.github.abdullahwajahat.fileeditor.session.BrowserView;
import io.github.abdullahwajahat.fileeditor.session.EditorSession;
import io.github.abdullahwajahat.fileeditor.session.EditorView;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/**
 * /files                 open the screen (or bring it back in front of you)
 * /files &lt;path&gt;          open a folder or file directly
 * /files close|recenter|cancel|reload
 *
 * <p>Only players in allowed-players may use any of it; the console may reload.
 */
public final class FilesCommand implements TabExecutor {
    private static final List<String> SUBCOMMANDS = List.of("close", "recenter", "cancel", "reload");

    private final FileEditorPlugin plugin;

    public FilesCommand(FileEditorPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 1 ? args[0].toLowerCase(Locale.ROOT) : "";

        if (sub.equals("reload") && (sender instanceof ConsoleCommandSender || plugin.isAllowed(sender))) {
            plugin.sessions().closeAll();
            String error = plugin.reloadSettings();
            sender.sendMessage(error == null
                    ? Component.text("FileEditor config reloaded (" + plugin.editorConfig().allowedPlayers().size()
                            + " allowed players). Open screens were closed.", NamedTextColor.GREEN)
                    : Component.text("Reload failed: " + error, NamedTextColor.RED));
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("The console can only use /files reload.");
            return true;
        }
        if (!plugin.isAllowed(player)) {
            player.sendMessage(Component.text("You are not allowed to use FileEditor.", NamedTextColor.RED));
            return true;
        }
        if (plugin.files() == null) {
            player.sendMessage(Component.text("FileEditor is not set up; check files.root in its config.",
                    NamedTextColor.RED));
            return true;
        }

        EditorSession existing = plugin.sessions().get(player);
        switch (sub) {
            case "close" -> {
                if (existing != null) {
                    existing.requestClose();
                }
                return true;
            }
            case "recenter" -> {
                if (existing != null) {
                    existing.recenter();
                }
                return true;
            }
            case "cancel" -> {
                if (existing != null) {
                    existing.cancelInput();
                }
                return true;
            }
            default -> {
            }
        }

        if (args.length == 0) {
            if (existing != null) {
                existing.recenter();
            } else {
                EditorSession session = plugin.sessions().getOrCreate(player);
                session.info("Aim and click. Scroll the hotbar to scroll. Double-sneak to re-centre.");
                session.show(new BrowserView(session, plugin.files().root()));
            }
            return true;
        }

        openPath(player, String.join(" ", args));
        return true;
    }

    private void openPath(Player player, String typed) {
        FileAccess files = plugin.files();
        try {
            Path path = files.resolve(typed);
            if (!Files.exists(path)) {
                player.sendMessage(Component.text("No such file or folder: " + typed, NamedTextColor.RED));
                return;
            }
            EditorSession current = plugin.sessions().get(player);
            if (current != null && current.view() != null && !current.view().confirmLeave()) {
                current.render();
                player.sendMessage(Component.text("You have unsaved changes on the screen. Run the command "
                        + "again to discard them, or Save first.", NamedTextColor.YELLOW));
                return;
            }
            if (Files.isDirectory(path)) {
                EditorSession session = plugin.sessions().getOrCreate(player);
                session.show(new BrowserView(session, path));
                return;
            }
            TextDocument doc = files.open(path);
            EditorSession session = plugin.sessions().getOrCreate(player);
            session.info("Opened " + doc.relativePath() + " (" + doc.lineCount() + " lines).");
            session.show(new EditorView(session, doc, path.getParent()));
        } catch (FileAccessException e) {
            player.sendMessage(Component.text(e.getMessage(), NamedTextColor.RED));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1 || plugin.files() == null || !plugin.isAllowed(sender)) {
            return List.of();
        }
        String typed = args[0].replace('\\', '/');
        List<String> out = new ArrayList<>();
        for (String sub : SUBCOMMANDS) {
            if (sub.startsWith(typed.toLowerCase(Locale.ROOT))) {
                out.add(sub);
            }
        }
        int slash = typed.lastIndexOf('/');
        String folder = slash >= 0 ? typed.substring(0, slash + 1) : "";
        String prefix = typed.substring(folder.length()).toLowerCase(Locale.ROOT);
        try {
            Path dir = plugin.files().resolve(folder);
            for (FileAccess.Entry entry : plugin.files().list(dir)) {
                if (entry.name().toLowerCase(Locale.ROOT).startsWith(prefix) && !entry.name().contains(" ")
                        && !plugin.files().isBlocked(entry.path(), entry.directory())) {
                    out.add(folder + entry.name() + (entry.directory() ? "/" : ""));
                }
                if (out.size() >= 50) {
                    break;
                }
            }
        } catch (FileAccessException ignored) {
            // Nothing to suggest.
        }
        return out;
    }
}
