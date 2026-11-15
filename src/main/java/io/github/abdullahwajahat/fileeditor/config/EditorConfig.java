package io.github.abdullahwajahat.fileeditor.config;

import java.util.List;
import org.bukkit.configuration.file.FileConfiguration;

/** Values from config.yml, read once on enable and on /files reload. */
public record EditorConfig(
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
        double distance,
        float scale,
        int width,
        boolean cursor,
        double followDistance) {

    public static EditorConfig load(FileConfiguration c) {
        return new EditorConfig(
                c.getString("files.root", "."),
                Math.max(1, c.getLong("files.max-file-size-kb", 512)) * 1024L,
                List.copyOf(c.getStringList("files.blocked")),
                List.copyOf(c.getStringList("files.read-only")),
                c.getBoolean("backups.enabled", true),
                Math.max(0, c.getInt("backups.keep-days", 14)),
                clamp(c.getInt("editor.visible-rows", 16), 4, 40),
                clamp(c.getInt("editor.scroll-lines", 2), 1, 20),
                clamp(c.getInt("editor.undo-limit", 100), 1, 1000),
                c.getBoolean("editor.keep-indent", true),
                Math.max(1.0, Math.min(8.0, c.getDouble("screen.distance", 2.5))),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble("screen.scale", 0.4))),
                clamp(c.getInt("screen.width", 400), 160, 1200),
                c.getBoolean("screen.cursor", true),
                Math.max(1.0, c.getDouble("screen.follow-distance", 4.0)));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
