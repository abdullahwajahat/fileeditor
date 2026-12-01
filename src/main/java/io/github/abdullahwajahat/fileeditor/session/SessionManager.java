package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;

/** Open editor sessions by player. Chat events read it off the main thread. */
public final class SessionManager {
    private final FileEditorPlugin plugin;
    private final Map<UUID, EditorSession> sessions = new ConcurrentHashMap<>();

    public SessionManager(FileEditorPlugin plugin) {
        this.plugin = plugin;
    }

    public EditorSession get(Player player) {
        return sessions.get(player.getUniqueId());
    }

    /** Returns the player's session, starting one (with no view yet) if needed. */
    public EditorSession getOrCreate(Player player) {
        return sessions.computeIfAbsent(player.getUniqueId(), id -> new EditorSession(plugin, player));
    }

    public void close(Player player) {
        EditorSession session = sessions.remove(player.getUniqueId());
        if (session != null) {
            session.destroy();
        }
    }

    public void closeAll() {
        for (EditorSession session : new ArrayList<>(sessions.values())) {
            close(session.player());
        }
    }

    public void tick() {
        for (EditorSession session : new ArrayList<>(sessions.values())) {
            // Also closes the screen of a player whose access was just taken away.
            if (!session.player().isOnline() || !plugin.isAllowed(session.player())) {
                close(session.player());
            } else {
                session.tick();
            }
        }
    }
}
