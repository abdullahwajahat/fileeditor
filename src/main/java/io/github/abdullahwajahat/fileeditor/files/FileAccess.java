package io.github.abdullahwajahat.fileeditor.files;

import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import io.github.abdullahwajahat.fileeditor.config.GrantedPlayers;
import io.github.abdullahwajahat.fileeditor.config.OwnerNames;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Every file read and write goes through here. */
public final class FileAccess {
    private static final DateTimeFormatter BACKUP_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private final Path root;
    private final FileRules rules;
    private final long maxBytes;
    private final boolean backups;
    private final Path backupDir;
    private final Path trashDir;
    private final Path dataDir;
    private final Path auditLog;
    private final int historyLimit;
    private final Logger logger;

    private static final int MAX_TREE_ENTRIES = 2000;

    private static final int PROBE_BYTES = 8192;

    private static final String OWN_CONFIG = "config.yml";
    private static final int MAX_LISTED = 5000;
    private static final int MAX_PER_MINUTE = 200;
    private static final Map<String, Deque<Long>> RECENT = new HashMap<>();
    private static final Pattern DEVICE = Pattern.compile("(?i)(con|prn|aux|nul|conin\\$|conout\\$|(com|lpt)[0-9\u00b9\u00b2\u00b3])(\\..*)?");

    public record Entry(Path path, String name, boolean directory, long size, boolean readOnly) {
    }

    public enum SaveResult { SAVED, CHANGED_ON_DISK }

    public FileAccess(Path serverDir, EditorConfig config, Path dataFolder, Logger logger) throws IOException {
        this(serverDir, config, dataFolder, logger, null);
    }

    /** @param folders the only folders this player may use, or null if they're an owner */
    public FileAccess(Path serverDir, EditorConfig config, Path dataFolder, Logger logger, List<String> folders)
            throws IOException {
        this.root = serverDir.resolve(config.root()).toAbsolutePath().normalize().toRealPath();
        if (!Files.isDirectory(root)) {
            throw new IOException("files.root is not a folder: " + root);
        }
        this.rules = new FileRules(config, folders);
        this.maxBytes = config.maxFileBytes();
        this.backups = config.backupsEnabled();
        Path data = dataFolder.toAbsolutePath().normalize();
        Files.createDirectories(data);
        this.dataDir = data.toRealPath();
        this.backupDir = dataDir.resolve("backups");
        this.trashDir = dataDir.resolve("trash");
        this.auditLog = dataDir.resolve("edits.log");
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
        if (isHidden(path) || rules.limited() && isBlocked(path, Files.isDirectory(path))) {
            throw new FileAccessException("No such file or folder.");
        }
        if (Files.exists(path) && isBlocked(path, Files.isDirectory(path))) {
            throw new FileAccessException("That path is blocked in the FileEditor config.");
        }
        return path;
    }

    public boolean isHidden(Path path) {
        Path full = path.toAbsolutePath().normalize();
        Path name = full.getFileName();
        return name != null && dataDir.equals(full.getParent())
                && (name.toString().equalsIgnoreCase(OWN_CONFIG)
                        || name.toString().equalsIgnoreCase(GrantedPlayers.FILE_NAME)
                        || name.toString().equalsIgnoreCase(OwnerNames.FILE_NAME));
    }

    /** Throws unless path is inside root. */
    public void checkInside(Path path) throws FileAccessException {
        Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.startsWith(root)) {
            throw new FileAccessException("That path is outside the folder you can edit.");
        }
        // Windows ignores dots at the end of a name, so "config.yml." would be config.yml
        // without matching any rule written for it.
        if (File.separatorChar == '\\') {
            for (Path part : root.relativize(normalized)) {
                if (part.toString().endsWith(".")) {
                    throw new FileAccessException("Names can't end with a dot.");
                }
                // CON, NUL, COM1 and so on are devices; reading one would hang the server.
                if (DEVICE.matcher(part.toString()).matches()) {
                    throw new FileAccessException("Windows doesn't allow that name.");
                }
            }
        }
        try {
            Path existing = normalized;
            while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
                existing = existing.getParent();
            }
            Path real = existing == null ? null : existing.toRealPath();
            if (real == null || !real.startsWith(root)) {
                throw new FileAccessException("That path leads outside the folder you can edit.");
            }
            // By real path, so no other spelling or link can reach the access files.
            if (isHidden(real)) {
                throw new FileAccessException("No such file or folder.");
            }
            // A link or a Windows short name (SERVER~1.PRO) has to obey the rules of what it leads to.
            if (!real.toString().equalsIgnoreCase(existing.toString())) {
                boolean folder = Files.isDirectory(real);
                if (isBlocked(real, folder) || isReadOnly(real, folder) || isInBlockedFolder(real)) {
                    throw new FileAccessException("That leads to something you can't open here.");
                }
            }
        } catch (IOException e) {
            throw new FileAccessException("Could not check that path: " + e.getMessage(), e);
        }
    }

    public boolean isBlocked(Path path, boolean directory) {
        if (isHidden(path)) {
            return true;
        }
        String rel = relative(path);
        if (!rel.isEmpty() && rules.blocked(rel, directory)) {
            return true;
        }
        Path full = path.toAbsolutePath().normalize();
        // Copies of everyone's files are in here.
        if (rules.limited() && full.startsWith(dataDir)) {
            return true;
        }
        // Blocked files stay blocked in the trash and backups, where their path is different.
        for (Path store : List.of(trashDir, backupDir)) {
            int original = store.getNameCount() + 1;
            if (full.startsWith(store) && full.getNameCount() > original) {
                return rules.blocked(full.subpath(original, full.getNameCount()).toString().replace('\\', '/'), directory);
            }
        }
        return false;
    }

    private boolean isInBlockedFolder(Path path) {
        Path folder = path.toAbsolutePath().normalize().getParent();
        while (folder != null && folder.startsWith(root) && !folder.equals(root)) {
            if (isBlocked(folder, true)) {
                return true;
            }
            folder = folder.getParent();
        }
        return false;
    }

    public boolean isReadOnly(Path path) {
        return isReadOnly(path, false);
    }

    public boolean isReadOnly(Path path, boolean directory) {
        String rel = relative(path);
        return !rel.isEmpty() && rules.readOnly(rel, directory);
    }

    // ---- file management ----

    public static String checkName(String typed) throws FileAccessException {
        String name = typed == null ? "" : typed.strip();
        if (name.isEmpty() || name.equals(".") || name.equals("..") || name.length() > 255) {
            throw new FileAccessException("That is not a valid name.");
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                    || c == '\u2028' || c == '\u2029' || "/\\<>:\"|?*".indexOf(c) >= 0) {
                throw new FileAccessException("Names can't contain / \\ < > : \" | ? or *.");
            }
        }
        return name;
    }

    public Path trash(Path target, String playerName) throws FileAccessException {
        throttle(playerName);
        checkMovable(target);
        Path dest = trashDir.resolve(LocalDateTime.now().format(BACKUP_STAMP)).resolve(relative(target));
        try {
            Files.createDirectories(dest.getParent());
            Files.move(target, dest);
        } catch (IOException e) {
            throw new FileAccessException("Could not delete: " + e.getMessage(), e);
        }
        audit(playerName + " deleted " + relative(target) + " (moved to " + relative(dest) + ")");
        return dest;
    }

    public Path rename(Path target, String newName, String playerName) throws FileAccessException {
        throttle(playerName);
        String name = checkName(newName);
        checkMovable(target);
        Path dest = target.resolveSibling(name).normalize();
        checkInside(dest);
        boolean directory = Files.isDirectory(target);
        if (Files.exists(dest, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileAccessException("Something called " + name + " already exists there.");
        }
        // Files that can't be opened may take a blocked name, but never become something that
        // runs: an uploaded schematic must not turn into a plugin.
        boolean blockedName = isBlocked(dest, directory)
                && (directory || isHidden(dest) || isSupported(target) || !sameType(target, dest));
        if (blockedName || isReadOnly(dest, directory)) {
            throw new FileAccessException("That name is blocked or read-only in the FileEditor config.");
        }
        if (!directory && isBlocked(target, false) && !isBlocked(dest, false) && hasSupportedContent(target)) {
            throw new FileAccessException("That file is blocked, so it can't get a name that would let it be opened.");
        }
        try {
            Files.move(target, dest);
        } catch (IOException e) {
            throw new FileAccessException("Could not rename: " + e.getMessage(), e);
        }
        audit(playerName + " renamed " + relative(target) + " to " + relative(dest));
        return dest;
    }

    public Path createFolder(Path parent, String name, String playerName) throws FileAccessException {
        throttle(playerName);
        String checked = checkName(name);
        Path dest = parent.resolve(checked).normalize();
        checkInside(dest);
        if (Files.exists(dest, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileAccessException("Something called " + checked + " already exists there.");
        }
        if (isBlocked(dest, true) || isReadOnly(dest, true)) {
            throw new FileAccessException("That name is blocked or read-only in the FileEditor config.");
        }
        try {
            Files.createDirectory(dest);
        } catch (IOException e) {
            throw new FileAccessException("Could not create the folder: " + e.getMessage(), e);
        }
        audit(playerName + " created folder " + relative(dest));
        return dest;
    }

    /**
     * Throws unless target may be renamed or deleted: it must be inside root, not root itself, not FileEditor's
     * own data, and not read-only.
     */
    private void checkMovable(Path target) throws FileAccessException {
        checkInside(target);
        Path path = target.toAbsolutePath().normalize();
        if (path.equals(root)) {
            throw new FileAccessException("The top folder can't be renamed or deleted.");
        }
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileAccessException("That no longer exists.");
        }
        if (dataDir.startsWith(path) || path.startsWith(backupDir) || path.startsWith(trashDir)) {
            throw new FileAccessException("FileEditor's own backups and trash can't be changed here.");
        }
        boolean directory = Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
        boolean locked = directory ? isBlocked(path, true) : isHidden(path) || isInBlockedFolder(path);
        // Players given access only manage text files; deleting a login plugin's jar or
        // folder would be a way to take over.
        if (rules.limited() && (directory || !isSupported(path))) {
            throw new FileAccessException("You can only rename and delete text files.");
        }
        if (locked || isReadOnly(path, directory)) {
            throw new FileAccessException("That is blocked or read-only in the FileEditor config.");
        }
        if (!directory) {
            return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            int[] count = {0};
            for (Path p : (Iterable<Path>) walk::iterator) {
                if (++count[0] > MAX_TREE_ENTRIES) {
                    throw new FileAccessException("That folder holds more than " + MAX_TREE_ENTRIES
                            + " files; change it from the server's file manager instead.");
                }
                boolean dir = Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS);
                if (!p.equals(path) && (isBlocked(p, dir) || isReadOnly(p, dir))) {
                    throw new FileAccessException("That folder contains protected files (" + relative(p)
                            + "), so it can't be renamed or deleted here.");
                }
            }
        } catch (IOException | UncheckedIOException e) {
            throw new FileAccessException("Could not check that folder: " + e.getMessage(), e);
        }
    }

    public List<Entry> list(Path dir) throws FileAccessException {
        checkInside(dir);
        if (!Files.isDirectory(dir)) {
            throw new FileAccessException("That folder no longer exists.");
        }
        List<Entry> entries = new ArrayList<>();
        boolean inBlockedFolder = isBlocked(dir, true) || isInBlockedFolder(dir);
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path child : stream) {
                if (entries.size() >= MAX_LISTED) {
                    break;
                }
                boolean directory = Files.isDirectory(child);
                boolean hide = directory || rules.limited() ? isBlocked(child, directory) : isHidden(child);
                if (hide || inBlockedFolder) {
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

    public TextDocument open(Path file) throws FileAccessException {
        checkOpenable(file);
        try {
            checkSize(file);
            byte[] bytes = Files.readAllBytes(file);
            Decoded decoded = decodeText(bytes);
            if (decoded.text().lines().limit(TextDocument.MAX_LINES + 1L).count() > TextDocument.MAX_LINES) {
                throw new FileAccessException("That file has more than " + TextDocument.MAX_LINES + " lines.");
            }
            long modified = Files.getLastModifiedTime(file).toMillis();
            return TextDocument.parse(file, relative(file), decoded.text(), decoded.charset(), isReadOnly(file),
                    modified, bytes.length, historyLimit);
        } catch (NoSuchFileException e) {
            throw new FileAccessException("That file no longer exists.");
        } catch (IOException e) {
            throw new FileAccessException("Could not read that file: " + e.getMessage(), e);
        }
    }

    public boolean isSupported(Path file) {
        try {
            checkOpenable(file);
            return hasSupportedContent(file);
        } catch (FileAccessException e) {
            return false;
        }
    }

    private void checkOpenable(Path file) throws FileAccessException {
        checkInside(file);
        if (Files.isDirectory(file)) {
            throw new FileAccessException("That is a folder, not a file.");
        }
        if (isBlocked(file, false)) {
            throw new FileAccessException("That file is blocked in the FileEditor config.");
        }
    }

    private void checkSize(Path file) throws FileAccessException, IOException {
        long size = Files.size(file);
        if (size > maxBytes) {
            throw new FileAccessException("That file is " + formatSize(size) + "; the limit is "
                    + formatSize(maxBytes) + ".");
        }
        // Reading a pipe or device would hang the server.
        if (!Files.isRegularFile(file)) {
            throw new FileAccessException("That is not a regular file, so it can't be edited here.");
        }
    }

    private boolean hasSupportedContent(Path file) {
        try {
            checkSize(file);
            byte[] head;
            try (InputStream in = Files.newInputStream(file)) {
                head = in.readNBytes(PROBE_BYTES);
            }
            boolean utf16 = head.length >= 2 && ((head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xFE
                    || (head[0] & 0xFF) == 0xFE && (head[1] & 0xFF) == 0xFF);
            // Only UTF-16 is refused for anything past the probed bytes.
            decodeText(utf16 ? Files.readAllBytes(file) : head);
            return true;
        } catch (FileAccessException | IOException e) {
            return false;
        }
    }

    public TextDocument createBlank(Path file) throws FileAccessException {
        return createBlank(file, List.of(""));
    }

    public TextDocument createBlank(Path file, List<String> lines) throws FileAccessException {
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
        return TextDocument.blank(file, relative(file), lines, historyLimit);
    }

    public Path copy(Path source, String newName, String playerName) throws FileAccessException {
        throttle(playerName);
        String name = checkName(newName);
        checkInside(source);
        if (!Files.isRegularFile(source) || isBlocked(source, false)) {
            throw new FileAccessException("Only files can be duplicated.");
        }
        try {
            checkSize(source);
        } catch (IOException e) {
            throw new FileAccessException("Could not copy: " + e.getMessage(), e);
        }
        Path dest = source.resolveSibling(name).normalize();
        checkInside(dest);
        if (Files.exists(dest, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileAccessException("Something called " + name + " already exists there.");
        }
        if (isBlocked(dest, false) || isReadOnly(dest, false)) {
            throw new FileAccessException("That name is blocked or read-only in the FileEditor config.");
        }
        try {
            Files.copy(source, dest);
        } catch (IOException e) {
            throw new FileAccessException("Could not copy: " + e.getMessage(), e);
        }
        audit(playerName + " copied " + relative(source) + " to " + relative(dest));
        return dest;
    }

    public SaveResult save(TextDocument doc, String playerName, boolean force) throws FileAccessException {
        Path file = doc.path();
        throttle(playerName);
        checkInside(file);
        if (isBlocked(file, false) || isInBlockedFolder(file)) {
            throw new FileAccessException("You can't save there.");
        }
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

            byte[] bytes = encode(doc.serialize(), doc.charset());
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

    public void pruneBackups(int keepDays) {
        prune(backupDir, keepDays);
        prune(trashDir, keepDays);
    }

    private void prune(Path dir, int keepDays) {
        if (keepDays <= 0 || !Files.isDirectory(dir)) {
            return;
        }
        Instant cutoff = Instant.now().minusSeconds(keepDays * 86_400L);
        try (DirectoryStream<Path> stamps = Files.newDirectoryStream(dir)) {
            for (Path stamp : stamps) {
                if (Files.isDirectory(stamp) && Files.getLastModifiedTime(stamp).toInstant().isBefore(cutoff)) {
                    deleteTree(stamp);
                }
            }
        } catch (IOException e) {
            logger.log(Level.WARNING, "Could not clean old backups", e);
        }
    }

    private static boolean sameType(Path a, Path b) {
        return extension(a).equals(extension(b)) && !extension(a).isEmpty();
    }

    private static String extension(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private static synchronized void throttle(String player) throws FileAccessException {
        long now = System.currentTimeMillis();
        Deque<Long> times = RECENT.computeIfAbsent(player, k -> new ArrayDeque<>());
        while (!times.isEmpty() && now - times.peekFirst() > 60_000) {
            times.removeFirst();
        }
        if (times.size() >= MAX_PER_MINUTE) {
            throw new FileAccessException("That's a lot of changes at once. Wait a minute.");
        }
        times.addLast(now);
    }

    private void audit(String text) {
        // File names can hold line breaks, which would let someone write fake log lines.
        String message = text.replaceAll("[\\p{Cntrl}\\p{Cf}\u0085\u2028\u2029]", "?");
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

    /** File text plus the encoding it was read with, so Save writes it back the same way. */
    record Decoded(String text, Charset charset) {
    }

    /**
     * Reads any text file: UTF-16 (with its byte order mark), UTF-8, or else
     * Latin-1, which maps every byte to one character, so older .sk or
     * .properties files saved on Windows open and save back byte for byte.
     * Files with NUL bytes or many control characters are treated as binary.
     */
    static Decoded decodeText(byte[] bytes) throws FileAccessException {
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            return new Decoded(strictDecode(bytes, StandardCharsets.UTF_16LE, "UTF-16"), StandardCharsets.UTF_16LE);
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return new Decoded(strictDecode(bytes, StandardCharsets.UTF_16BE, "UTF-16"), StandardCharsets.UTF_16BE);
        }
        int probe = Math.min(bytes.length, PROBE_BYTES);
        int control = 0;
        for (int i = 0; i < probe; i++) {
            int b = bytes[i] & 0xFF;
            if (b == 0) {
                throw new FileAccessException("That looks like a binary file, so it can't be edited here.");
            }
            if (b < 0x20 && b != '\t' && b != '\n' && b != '\r' && b != '\f' && b != 0x1B) {
                control++;
            }
        }
        if (probe > 0 && control * 20 > probe) {
            throw new FileAccessException("That looks like a binary file, so it can't be edited here.");
        }
        try {
            return new Decoded(strictDecode(bytes, StandardCharsets.UTF_8, "UTF-8"), StandardCharsets.UTF_8);
        } catch (FileAccessException notUtf8) {
            return new Decoded(new String(bytes, StandardCharsets.ISO_8859_1), StandardCharsets.ISO_8859_1);
        }
    }

    private static String strictDecode(byte[] bytes, Charset charset, String name) throws FileAccessException {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new FileAccessException("That file is not valid " + name + " text.");
        }
    }

    static byte[] encode(String text, Charset charset) throws FileAccessException {
        try {
            ByteBuffer buffer = charset.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(text));
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            return bytes;
        } catch (CharacterCodingException e) {
            throw new FileAccessException("This file uses the " + displayName(charset) + " encoding, which can't "
                    + "hold some characters you typed (like emoji). Remove them and save again.");
        }
    }

    public static String displayName(Charset charset) {
        if (charset.equals(StandardCharsets.ISO_8859_1)) {
            return "Latin-1";
        }
        if (charset.equals(StandardCharsets.UTF_16LE) || charset.equals(StandardCharsets.UTF_16BE)) {
            return "UTF-16";
        }
        return charset.name();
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
