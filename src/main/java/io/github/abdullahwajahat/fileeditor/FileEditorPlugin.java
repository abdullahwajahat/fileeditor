package io.github.abdullahwajahat.fileeditor;

import io.github.abdullahwajahat.fileeditor.command.FilesCommand;
import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.session.InputListener;
import io.github.abdullahwajahat.fileeditor.session.SessionManager;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Lets trusted players browse and edit server files on a floating screen of
 * text displays, without leaving the game.
 */
public final class FileEditorPlugin extends JavaPlugin {
    private EditorConfig editorConfig;
    private FileAccess files;
    private SessionManager sessions;
    private NamespacedKey bookKey;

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

        FilesCommand command = new FilesCommand(this);
        PluginCommand files = Objects.requireNonNull(getCommand("files"), "files command missing from plugin.yml");
        files.setExecutor(command);
        files.setTabCompleter(command);

        getServer().getScheduler().runTaskTimer(this, sessions::tick, 1L, 1L);

        FileAccess access = this.files;
        int keepDays = editorConfig.backupKeepDays();
        if (access != null && editorConfig.backupsEnabled()) {
            getServer().getScheduler().runTaskAsynchronously(this, () -> access.pruneBackups(keepDays));
        }
    }

    @Override
    public void onDisable() {
        if (sessions != null) {
            sessions.closeAll();
        }
    }

    /** Re-reads config.yml. Returns an error message, or null if it worked. */
    public String reloadSettings() {
        reloadConfig();
        editorConfig = EditorConfig.load(getConfig());
        try {
            Path serverDir = Path.of("").toAbsolutePath();
            files = new FileAccess(serverDir, editorConfig, getDataFolder().toPath(), getLogger());
            return null;
        } catch (IOException | RuntimeException e) {
            files = null;
            return e.getMessage();
        }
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
