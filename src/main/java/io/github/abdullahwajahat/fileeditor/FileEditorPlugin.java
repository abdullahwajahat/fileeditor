package io.github.abdullahwajahat.fileeditor;

import io.github.abdullahwajahat.fileeditor.command.FilesCommand;
import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.session.InputListener;
import io.github.abdullahwajahat.fileeditor.session.SessionManager;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Lets trusted players browse and edit server files on a floating screen of
 * text displays, without leaving the game.
 */
public final class FileEditorPlugin extends JavaPlugin {
    private EditorConfig editorConfig;
    private FileAccess files;
    private SessionManager sessions;

    @Override
    public void onEnable() {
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
}
