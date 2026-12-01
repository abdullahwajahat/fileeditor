package io.github.abdullahwajahat.fileeditor.command;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import io.github.abdullahwajahat.fileeditor.config.AccessControl;
import io.github.abdullahwajahat.fileeditor.config.GrantedPlayers;
import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.files.FileAccessException;
import io.github.abdullahwajahat.fileeditor.files.TextDocument;
import io.github.abdullahwajahat.fileeditor.session.BrowserView;
import io.github.abdullahwajahat.fileeditor.session.ConsoleView;
import io.github.abdullahwajahat.fileeditor.session.EditorSession;
import io.github.abdullahwajahat.fileeditor.session.EditorView;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

// /files [path | close | recenter | cancel | reload], and /files access for owners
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
        if (args.length > 0 && args[0].equalsIgnoreCase("access")) {
            manageAccess(player, args);
            return true;
        }
        if (plugin.files(player) == null) {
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
            if (existing != null && !(existing.view() instanceof ConsoleView)) {
                existing.recenter();
            } else {
                EditorSession session = plugin.sessions().getOrCreate(player);
                session.info("Aim and click. Scroll the hotbar to scroll. Double-sneak to re-centre.");
                session.show(new BrowserView(session, plugin.files(player).root()));
            }
            return true;
        }

        openPath(player, String.join(" ", args));
        return true;
    }

    private void manageAccess(Player player, String[] args) {
        if (!plugin.isOwner(player)) {
            player.sendMessage(Component.text("Only players listed in FileEditor's config.yml can manage access.",
                    NamedTextColor.RED));
            return;
        }
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        UUID id = player.getUniqueId();
        String name = player.getName();
        try {
            if (action.equals("add") && args.length == 3) {
                OfflinePlayer target = findPlayer(args[2]);
                if (target == null) {
                    player.sendMessage(Component.text("No player called " + args[2] + " has joined this server.",
                            NamedTextColor.RED));
                    return;
                }
                String targetName = target.getName() == null ? args[2] : target.getName();
                String code = plugin.access().requestGrant(id, name, target.getUniqueId(), targetName);
                player.sendMessage(Component.text("To give " + targetName + " access, type this within a minute: "
                        + "/files access confirm " + code, NamedTextColor.GOLD));
            } else if (action.equals("confirm") && args.length == 3) {
                GrantedPlayers.Grant added = plugin.access().confirmGrant(id, name, args[2]);
                String targetName = added.name();
                plugin.getLogger().info(name + " gave " + targetName + " access to FileEditor");
                player.sendMessage(Component.text(targetName + " can now use /files. They can't give access "
                        + "to anyone else.", NamedTextColor.GREEN));
                if (plugin.grantsNothing()) {
                    player.sendMessage(Component.text("They can't open anything yet: list the folders they may use "
                            + "under granted-folders in config.yml.", NamedTextColor.YELLOW));
                }
                notifyTarget(added.id(), name + " gave you access to FileEditor. Open it with /files.");
            } else if (action.equals("remove") && args.length == 3) {
                GrantedPlayers.Grant removed = plugin.access().revoke(id, name, args[2]);
                plugin.getLogger().info(name + " took away " + removed.name() + "'s access to FileEditor");
                player.sendMessage(Component.text(removed.name() + " can no longer use /files.",
                        NamedTextColor.GREEN));
                notifyTarget(removed.id(), "Your access to FileEditor was taken away.");
            } else if (action.equals("list") && args.length == 2) {
                List<GrantedPlayers.Grant> all = plugin.access().list(id, name);
                player.sendMessage(Component.text(all.isEmpty() ? "Nobody was given access in game."
                        : "Given access in game:", NamedTextColor.GOLD));
                for (GrantedPlayers.Grant g : all) {
                    player.sendMessage(Component.text("  " + g.name() + " (" + g.id() + "), by " + g.grantedBy(),
                            NamedTextColor.GRAY));
                }
            } else {
                player.sendMessage(Component.text("/files access add <player>, /files access remove <player> "
                        + "or /files access list", NamedTextColor.GRAY));
            }
        } catch (AccessControl.Refused e) {
            player.sendMessage(Component.text(e.getMessage(), NamedTextColor.RED));
        }
    }

    /** An online player, or one this server already knows; never looks names up over the network. */
    private OfflinePlayer findPlayer(String name) {
        Player online = plugin.getServer().getPlayerExact(name);
        return online != null ? online : plugin.getServer().getOfflinePlayerIfCached(name);
    }

    private void notifyTarget(UUID id, String message) {
        Player target = plugin.getServer().getPlayer(id);
        if (target != null) {
            target.updateCommands();
            target.sendMessage(Component.text(message, NamedTextColor.GOLD));
        }
    }

    private List<String> completeAccess(Player player, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 2) {
            options.addAll(List.of("add", "remove", "list"));
        } else if (args.length == 3 && args[1].equalsIgnoreCase("add")) {
            for (Player online : plugin.getServer().getOnlinePlayers()) {
                if (player.canSee(online) && !plugin.isAllowed(online)) {
                    options.add(online.getName());
                }
            }
        } else if (args.length == 3 && args[1].equalsIgnoreCase("remove")) {
            try {
                for (GrantedPlayers.Grant g : plugin.access().list(player.getUniqueId(), player.getName())) {
                    options.add(g.name());
                }
            } catch (AccessControl.Refused ignored) {
                // Nothing to suggest.
            }
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(typed));
        return options;
    }

    private void openPath(Player player, String typed) {
        FileAccess files = plugin.files(player);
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
        if (args.length > 1 && args[0].equalsIgnoreCase("access") && plugin.isOwner(sender)) {
            return completeAccess((Player) sender, args);
        }
        if (args.length != 1 || plugin.files(sender) == null || !plugin.isAllowed(sender)) {
            return List.of();
        }
        String typed = args[0].replace('\\', '/');
        List<String> out = new ArrayList<>();
        if (plugin.isOwner(sender) && "access".startsWith(typed.toLowerCase(Locale.ROOT))) {
            out.add("access");
        }
        for (String sub : SUBCOMMANDS) {
            if (sub.startsWith(typed.toLowerCase(Locale.ROOT))) {
                out.add(sub);
            }
        }
        int slash = typed.lastIndexOf('/');
        String folder = slash >= 0 ? typed.substring(0, slash + 1) : "";
        String prefix = typed.substring(folder.length()).toLowerCase(Locale.ROOT);
        try {
            FileAccess files = plugin.files(sender);
            Path dir = files.resolve(folder);
            for (FileAccess.Entry entry : files.list(dir)) {
                if (entry.name().toLowerCase(Locale.ROOT).startsWith(prefix) && !entry.name().contains(" ")
                        && !files.isBlocked(entry.path(), entry.directory())) {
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
