package io.github.abdullahwajahat.fileeditor;

import io.github.abdullahwajahat.fileeditor.command.AccessListener;
import io.github.abdullahwajahat.fileeditor.command.ConsoleCommand;
import io.github.abdullahwajahat.fileeditor.command.FilesCommand;
import io.github.abdullahwajahat.fileeditor.config.AccessControl;
import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import io.github.abdullahwajahat.fileeditor.config.GrantedPlayers;
import io.github.abdullahwajahat.fileeditor.console.ConsoleAppender;
import io.github.abdullahwajahat.fileeditor.console.ConsoleFeed;
import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.session.InputListener;
import io.github.abdullahwajahat.fileeditor.session.SessionManager;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.logging.Level;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Lets the players listed in config.yml browse and edit server files on a
 * floating screen of text displays, without leaving the game.
 */
public final class FileEditorPlugin extends JavaPlugin {
    private EditorConfig editorConfig;
    private AccessControl access;
    private FileAccess files;
    private SessionManager sessions;
    private NamespacedKey bookKey;
    /** Stops listening to the console; null if that couldn't be started. */
    private Runnable stopConsole;

    @Override
    public void onEnable() {
        bookKey = new NamespacedKey(this, "editor_book");
        saveDefaultConfig();
        String error = reloadSettings();
        if (error != null) {
            getLogger().severe("File access is disabled until this is fixed: " + error);
        }

        sessions = new SessionManager(this);
        getServer().getPluginManager().registerEvents(new InputListener(this), this);

        PluginCommand files = Objects.requireNonNull(getCommand("files"), "files command missing from plugin.yml");
        FilesCommand command = new FilesCommand(this);
        files.setExecutor(command);
        files.setTabCompleter(command);
        getServer().getPluginManager().registerEvents(new AccessListener(this, files, this::isAllowed), this);

        ConsoleFeed feed = new ConsoleFeed();
        PluginCommand console = Objects.requireNonNull(getCommand("console"), "console command missing from plugin.yml");
        ConsoleCommand consoleCommand = new ConsoleCommand(this, feed);
        console.setExecutor(consoleCommand);
        console.setTabCompleter(consoleCommand);
        getServer().getPluginManager().registerEvents(consoleCommand, this);
        getServer().getPluginManager().registerEvents(new AccessListener(this, console, this::isOwner), this);
        try {
            stopConsole = ConsoleAppender.attach(feed::add);
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.WARNING, "/console can run commands but can't show their output here", e);
        }

        getServer().getScheduler().runTaskTimer(this, sessions::tick, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, consoleCommand::tick, 1L, 1L);

        FileAccess access = this.files;
        int keepDays = editorConfig.backupKeepDays();
        if (access != null && editorConfig.backupsEnabled()) {
            getServer().getScheduler().runTaskAsynchronously(this, () -> access.pruneBackups(keepDays));
        }
    }

    @Override
    public void onDisable() {
        if (stopConsole != null) {
            stopConsole.run();
        }
        if (sessions != null) {
            sessions.closeAll();
        }
    }

    /**
     * Re-reads config.yml and refreshes everyone's command list (so the
     * commands appear or disappear for players added or removed). Returns an
     * error message, or null if it worked.
     */
    public String reloadSettings() {
        reloadConfig();
        editorConfig = EditorConfig.load(getConfig());
        if (editorConfig.allowedPlayers().isEmpty()) {
            getLogger().warning("No one can use FileEditor yet: add player UUIDs or names to "
                    + "allowed-players in plugins/FileEditor/config.yml, then run /files reload from the console.");
        }
        GrantedPlayers granted = null;
        try {
            granted = new GrantedPlayers(getDataFolder().toPath().resolve(GrantedPlayers.FILE_NAME));
        } catch (IOException e) {
            getLogger().severe("Players given access in game have none until this is fixed: " + e.getMessage());
        }
        access = new AccessControl(editorConfig, granted);
        for (Player player : getServer().getOnlinePlayers()) {
            player.updateCommands();
        }
        try {
            Path serverDir = Path.of("").toAbsolutePath();
            files = new FileAccess(serverDir, editorConfig, getDataFolder().toPath(), getLogger());
            return null;
        } catch (IOException | RuntimeException e) {
            files = null;
            return e.getMessage();
        }
    }

    /**
     * Only players in allowed-players, and players they gave access to, may use
     * FileEditor. The console may only reload.
     */
    public boolean isAllowed(CommandSender sender) {
        return sender instanceof Player player && access != null
                && access.isAllowed(player.getUniqueId(), player.getName());
    }

    /** Only players in allowed-players may give access to others. */
    public boolean isOwner(CommandSender sender) {
        return sender instanceof Player player && access != null
                && access.isOwner(player.getUniqueId(), player.getName());
    }

    public AccessControl access() {
        return access;
    }

    public EditorConfig editorConfig() {
        return editorConfig;
    }

    /** Null if files.root is invalid. */
    public FileAccess files() {
        return files;
    }

    public SessionManager sessions() {
        return sessions;
    }

    // ---- the Book and Quill handed out by the Book button ----

    /** Marks the editor's Book and Quill so it can be recognised and taken back. */
    public NamespacedKey bookKey() {
        return bookKey;
    }

    public boolean isEditorBook(ItemStack item) {
        return item != null && item.getType() == Material.WRITABLE_BOOK && item.hasItemMeta()
                && isEditorBook(item.getItemMeta());
    }

    public boolean isEditorBook(ItemMeta meta) {
        return meta != null && meta.getPersistentDataContainer().has(bookKey, PersistentDataType.BYTE);
    }

    /** Removes every editor book from the player's inventory and cursor. */
    public void removeEditorBooks(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isEditorBook(inv.getItem(i))) {
                inv.setItem(i, null);
            }
        }
        if (isEditorBook(player.getItemOnCursor())) {
            player.setItemOnCursor(null);
        }
    }
}
