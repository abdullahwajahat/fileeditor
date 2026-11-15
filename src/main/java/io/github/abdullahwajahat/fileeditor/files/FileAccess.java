package io.github.abdullahwajahat.fileeditor.files;

import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Every file read and write goes through here. It keeps players inside the
 * configured root folder (including through symlinks), hides blocked paths,
 * refuses binary or oversized files, backs files up before overwriting them
 * and records each save in edits.log.
 */
public final class FileAccess {
    private static final DateTimeFormatter BACKUP_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private final Path root;
    private final Glob blocked;
    private final Glob readOnly;
    private final long maxBytes;
    private final boolean backups;
    private final Path backupDir;
    private final Path auditLog;
    private final int historyLimit;
    private final Logger logger;

    public record Entry(Path path, String name, boolean directory, long size, boolean readOnly) {
    }

    public enum SaveResult { SAVED, CHANGED_ON_DISK }

    public FileAccess(Path serverDir, EditorConfig config, Path dataFolder, Logger logger) throws IOException {
        this.root = serverDir.resolve(config.root()).toAbsolutePath().normalize().toRealPath();
        if (!Files.isDirectory(root)) {
            throw new IOException("files.root is not a folder: " + root);
        }
        this.blocked = new Glob(config.blocked());
        this.readOnly = new Glob(config.readOnly());
        this.maxBytes = config.maxFileBytes();
        this.backups = config.backupsEnabled();
        this.backupDir = dataFolder.resolve("backups").toAbsolutePath().normalize();
        this.auditLog = dataFolder.resolve("edits.log").toAbsolutePath().normalize();
        this.historyLimit = config.undoLimit();
        this.logger = logger;
    }

    public Path root() {
        return root;
    }

    /** Path relative to root with "/" separators; "" for root itself. */
    public String relative(Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }

    /** Turns a player-typed path ("plugins/Foo/config.yml") into a checked absolute path. */
    public Path resolve(String typed) throws FileAccessException {
        String cleaned = typed.trim().replace('\\', '/');
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        Path path;
        try {
            path = root.resolve(cleaned).normalize();
        } catch (RuntimeException e) {
            throw new FileAccessException("That is not a valid path.");
        }
        checkInside(path);
        if (Files.exists(path) && isBlocked(path, Files.isDirectory(path))) {
            throw new FileAccessException("That path is blocked in the FileEditor config.");
        }
        return path;
    }

    /**
     * Throws unless {@code path} is inside root. Existing paths are checked by
     * their real location so a symlink can't lead outside; new paths are checked
     * through their parent folder.
     */
    public void checkInside(Path path) throws FileAccessException {
        Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.startsWith(root)) {
            throw new FileAccessException("That path is outside the folder you can edit.");
        }
        try {
            Path existing = normalized;
            while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
                existing = existing.getParent();
            }
            if (existing == null || !existing.toRealPath().startsWith(root)) {
                throw new FileAccessException("That path leads outside the folder you can edit.");
            }
        } catch (IOException e) {
            throw new FileAccessException("Could not check that path: " + e.getMessage(), e);
        }
    }

    public boolean isBlocked(Path path, boolean directory) {
        String rel = relative(path);
        return !rel.isEmpty() && blocked.matches(rel, directory);
    }

    public boolean isReadOnly(Path path) {
        String rel = relative(path);
        return !rel.isEmpty() && readOnly.matches(rel, false);
    }

    /** Folders first, then files, both by name. Blocked entries are left out. */
    public List<Entry> list(Path dir) throws FileAccessException {
        checkInside(dir);
        if (!Files.isDirectory(dir)) {
            throw new FileAccessException("That folder no longer exists.");
        }
        List<Entry> entries = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path child : stream) {
                boolean directory = Files.isDirectory(child);
                if (isBlocked(child, directory)) {
                    continue;
                }
                long size = -1;
                if (!directory) {
                    try {
                        size = Files.size(child);
                    } catch (IOException ignored) {
                        // Shown without a size.
                    }
                }
                entries.add(new Entry(child, child.getFileName().toString(), directory, size,
                        !directory && isReadOnly(child)));
            }
        } catch (IOException e) {
            throw new FileAccessException("Could not list that folder: " + e.getMessage(), e);
        }
        entries.sort(Comparator.comparing(Entry::directory).reversed()
                .thenComparing(e -> e.name().toLowerCase(Locale.ROOT)));
        return entries;
    }

    /** Loads a UTF-8 text file. Binary, oversized and non-UTF-8 files are refused. */
    public TextDocument open(Path file) throws FileAccessException {
        checkInside(file);
        if (Files.isDirectory(file)) {
            throw new FileAccessException("That is a folder, not a file.");
        }
        if (isBlocked(file, false)) {
            throw new FileAccessException("That file is blocked in the FileEditor config.");
        }
        try {
            long size = Files.size(file);
            if (size > maxBytes) {
                throw new FileAccessException("That file is " + formatSize(size) + "; the limit is "
                        + formatSize(maxBytes) + ".");
            }
            byte[] bytes = Files.readAllBytes(file);
            String text = decodeText(bytes);
            long modified = Files.getLastModifiedTime(file).toMillis();
            return TextDocument.parse(file, relative(file), text, isReadOnly(file), modified, bytes.length,
                    historyLimit);
        } catch (NoSuchFileException e) {
            throw new FileAccessException("That file no longer exists.");
        } catch (IOException e) {
            throw new FileAccessException("Could not read that file: " + e.getMessage(), e);
        }
    }

    /** Returns an empty document for a file that does not exist yet. */
    public TextDocument createBlank(Path file) throws FileAccessException {
        checkInside(file);
        if (Files.exists(file)) {
            throw new FileAccessException("A file or folder with that name already exists.");
        }
        if (isBlocked(file, false)) {
            throw new FileAccessException("That name is blocked in the FileEditor config.");
        }
        if (isReadOnly(file)) {
            throw new FileAccessException("You can't create files there (read-only).");
        }
        return TextDocument.blank(file, relative(file), historyLimit);
    }

    /**
     * Writes the document. Unless {@code force} is set, refuses when the file
     * changed on disk after it was opened, so a newer version is not lost silently.
     */
    public SaveResult save(TextDocument doc, String playerName, boolean force) throws FileAccessException {
        Path file = doc.path();
        checkInside(file);
        if (doc.readOnly() || isReadOnly(file)) {
            throw new FileAccessException("This file is read-only.");
        }
        try {
            boolean exists = Files.exists(file);
            if (!force && exists && doc.existsOnDisk()) {
                long modified = Files.getLastModifiedTime(file).toMillis();
                long size = Files.size(file);
                if (modified != doc.diskModified() || size != doc.diskSize()) {
                    return SaveResult.CHANGED_ON_DISK;
                }
            }
            if (!force && exists && !doc.existsOnDisk()) {
                return SaveResult.CHANGED_ON_DISK;
            }

            String backupNote = "";
            if (exists && backups) {
                Path backup = backupDir.resolve(LocalDateTime.now().format(BACKUP_STAMP)).resolve(doc.relativePath());
                Files.createDirectories(backup.getParent());
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                backupNote = " backup=" + relative(backup);
            }

            byte[] bytes = doc.serialize().getBytes(StandardCharsets.UTF_8);
            Path parent = file.getParent();
            Files.createDirectories(parent);
            Path temp = Files.createTempFile(parent, ".fileeditor-", ".tmp");
            try {
                Files.write(temp, bytes);
                copyPermissions(file, temp);
                try {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }

            int before = doc.existsOnDisk() ? doc.savedLineCount() : 0;
            doc.markSaved(Files.getLastModifiedTime(file).toMillis(), bytes.length);
            audit(playerName + " saved " + doc.relativePath() + " (" + before + " -> " + doc.lineCount()
                    + " lines, " + bytes.length + " bytes)" + backupNote);
            return SaveResult.SAVED;
        } catch (IOException e) {
            throw new FileAccessException("Could not save: " + e.getMessage(), e);
        }
    }

    /** Deletes backup folders older than {@code keepDays}. Safe to run off the main thread. */
    public void pruneBackups(int keepDays) {
        if (keepDays <= 0 || !Files.isDirectory(backupDir)) {
            return;
        }
        Instant cutoff = Instant.now().minusSeconds(keepDays * 86_400L);
        try (DirectoryStream<Path> stamps = Files.newDirectoryStream(backupDir)) {
            for (Path stamp : stamps) {
                if (Files.isDirectory(stamp) && Files.getLastModifiedTime(stamp).toInstant().isBefore(cutoff)) {
                    deleteTree(stamp);
                }
            }
        } catch (IOException e) {
            logger.log(Level.WARNING, "Could not clean old backups", e);
        }
    }

    private void audit(String message) {
        logger.info(message);
        String line = Instant.now() + " " + message + System.lineSeparator();
        try {
            Files.createDirectories(auditLog.getParent());
            Files.writeString(auditLog, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            logger.log(Level.WARNING, "Could not write edits.log", e);
        }
    }

    static String decodeText(byte[] bytes) throws FileAccessException {
        int probe = Math.min(bytes.length, 8192);
        for (int i = 0; i < probe; i++) {
            if (bytes[i] == 0) {
                throw new FileAccessException("That looks like a binary file, so it can't be edited here.");
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new FileAccessException("That file is not UTF-8 text, so it can't be edited safely here.");
        }
    }

    public static String formatSize(long bytes) {
        if (bytes < 0) {
            return "?";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static void copyPermissions(Path from, Path to) {
        try {
            if (Files.exists(from)) {
                Set<PosixFilePermission> perms = Files.getPosixFilePermissions(from);
                Files.setPosixFilePermissions(to, perms);
            }
        } catch (UnsupportedOperationException | IOException ignored) {
            // Not a POSIX file system (Windows); nothing to keep.
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).toList();
            for (Path p : paths) {
                Files.deleteIfExists(p);
            }
        }
    }
}
