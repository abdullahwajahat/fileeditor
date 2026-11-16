package io.github.abdullahwajahat.fileeditor.config;

import io.github.abdullahwajahat.fileeditor.files.Glob;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.configuration.file.FileConfiguration;

/** Values from config.yml, read once on enable and on /files reload. */
public record EditorConfig(
        List<String> allowedPlayers,
        String root,
        long maxFileBytes,
        List<String> blocked,
        List<String> readOnly,
        boolean backupsEnabled,
        int backupKeepDays,
        int visibleRows,
        int scrollLines,
        int undoLimit,
        boolean keepIndent,
        int bookLines,
        double distance,
        float scale,
        int width,
        boolean cursor,
        double followDistance,
        List<AfterSave> afterSave) {

    /** A command offered (as a Reload button) after saving a file matching {@code glob}. */
    public record AfterSave(Glob glob, String command) {
    }

    /**
     * Whether this player may use FileEditor at all. Entries in allowed-players
     * are UUIDs or player names; UUIDs are safer because names can change.
     */
    public boolean isAllowed(UUID id, String name) {
        String uuid = id.toString().toLowerCase(Locale.ROOT);
        String lowerName = name.toLowerCase(Locale.ROOT);
        for (String entry : allowedPlayers) {
            if (entry.equals(uuid) || entry.equals(lowerName)) {
                return true;
            }
        }
        return false;
    }

    /** The after-save command for a file, with {file} and {name} filled in, or null. */
    public String afterSaveCommand(String relativePath) {
        String fileName = relativePath.substring(relativePath.lastIndexOf('/') + 1);
        int dot = fileName.lastIndexOf('.');
        String name = dot > 0 ? fileName.substring(0, dot) : fileName;
        for (AfterSave rule : afterSave) {
            if (rule.glob().matches(relativePath, false)) {
                return rule.command().replace("{file}", relativePath).replace("{name}", name);
            }
        }
        return null;
    }

    public static EditorConfig load(FileConfiguration c) {
        List<String> allowed = new ArrayList<>();
        for (String entry : c.getStringList("allowed-players")) {
            if (entry != null && !entry.isBlank()) {
                allowed.add(entry.strip().toLowerCase(Locale.ROOT));
            }
        }
        return new EditorConfig(
                List.copyOf(allowed),
                c.getString("files.root", "."),
                Math.max(1, c.getLong("files.max-file-size-kb", 1024)) * 1024L,
                List.copyOf(c.getStringList("files.blocked")),
                List.copyOf(c.getStringList("files.read-only")),
                c.getBoolean("backups.enabled", true),
                Math.max(0, c.getInt("backups.keep-days", 14)),
                clamp(c.getInt("editor.visible-rows", 16), 4, 40),
                clamp(c.getInt("editor.scroll-lines", 2), 1, 20),
                clamp(c.getInt("editor.undo-limit", 100), 1, 1000),
                c.getBoolean("editor.keep-indent", true),
                clamp(c.getInt("editor.book-lines", 80), 1, 1000),
                Math.max(1.0, Math.min(8.0, c.getDouble("screen.distance", 2.5))),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble("screen.scale", 0.4))),
                clamp(c.getInt("screen.width", 400), 160, 1200),
                c.getBoolean("screen.cursor", true),
                Math.max(1.0, c.getDouble("screen.follow-distance", 4.0)),
                afterSave(c.getMapList("after-save")));
    }

    private static List<AfterSave> afterSave(List<Map<?, ?>> entries) {
        List<AfterSave> rules = new ArrayList<>();
        for (Map<?, ?> entry : entries) {
            Object path = entry.get("path");
            Object command = entry.get("command");
            if (path == null || command == null || command.toString().isBlank()) {
                continue;
            }
            String cmd = command.toString().strip();
            while (cmd.startsWith("/")) {
                cmd = cmd.substring(1);
            }
            rules.add(new AfterSave(new Glob(List.of(path.toString())), cmd));
        }
        return List.copyOf(rules);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
