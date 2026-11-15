package io.github.abdullahwajahat.fileeditor.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileAccessTest {
    @TempDir
    Path temp;

    private Path server;
    private Path data;
    private FileAccess files;

    @BeforeEach
    void setUp() throws IOException {
        server = Files.createDirectories(temp.resolve("server"));
        data = Files.createDirectories(server.resolve("plugins/FileEditor"));
        files = access(1024);
    }

    private FileAccess access(long maxBytes) throws IOException {
        EditorConfig config = new EditorConfig(".", maxBytes,
                List.of("**/*.jar", "libraries/**"), List.of("logs/**"),
                true, 14, 16, 2, 100, true, 80, 2.5, 0.4f, 400, true, 4.0, List.of());
        return new FileAccess(server, config, data, Logger.getAnonymousLogger());
    }

    @Test
    void refusesPathsOutsideRoot() {
        assertThrows(FileAccessException.class, () -> files.resolve("../secret.txt"));
        assertThrows(FileAccessException.class, () -> files.resolve("plugins/../../secret.txt"));
    }

    @Test
    void leadingSlashMeansRoot() throws Exception {
        Files.writeString(server.resolve("server.properties"), "motd=hi\n");
        assertEquals(files.root().resolve("server.properties"), files.resolve("/server.properties"));
    }

    @Test
    void refusesSymlinkLeadingOutside() throws Exception {
        Path outside = Files.createDirectories(temp.resolve("outside"));
        Files.writeString(outside.resolve("secret.txt"), "x");
        Path link = server.resolve("escape");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (IOException | UnsupportedOperationException e) {
            assumeTrue(false, "symlinks not available here");
        }
        assertThrows(FileAccessException.class, () -> files.open(link.resolve("secret.txt")));
        assertThrows(FileAccessException.class, () -> files.resolve("escape/secret.txt"));
    }

    @Test
    void hidesBlockedEntries() throws Exception {
        Files.writeString(server.resolve("paper.jar"), "x");
        Files.createDirectories(server.resolve("libraries/a"));
        Files.writeString(server.resolve("ops.json"), "[]");
        List<String> names = files.list(files.root()).stream().map(FileAccess.Entry::name).toList();
        assertTrue(names.contains("ops.json"));
        assertFalse(names.contains("paper.jar"));
        assertFalse(names.contains("libraries"));
        assertThrows(FileAccessException.class, () -> files.open(files.root().resolve("paper.jar")));
    }

    @Test
    void refusesBinaryAndOversizedFiles() throws Exception {
        Files.write(server.resolve("data.bin"), new byte[] {1, 0, 2});
        assertThrows(FileAccessException.class, () -> files.open(files.root().resolve("data.bin")));
        Files.writeString(server.resolve("big.txt"), "x".repeat(2000));
        assertThrows(FileAccessException.class, () -> files.open(files.root().resolve("big.txt")));
        Files.write(server.resolve("latin1.txt"), new byte[] {(byte) 0xE9, 'a'});
        assertThrows(FileAccessException.class, () -> files.open(files.root().resolve("latin1.txt")));
    }

    @Test
    void readOnlyFilesCannotBeSaved() throws Exception {
        Files.createDirectories(server.resolve("logs"));
        Files.writeString(server.resolve("logs/latest.log"), "line\n");
        TextDocument doc = files.open(files.root().resolve("logs/latest.log"));
        assertTrue(doc.readOnly());
        doc.setLine(0, "changed");
        assertThrows(FileAccessException.class, () -> files.save(doc, "tester", false));
        assertEquals("line\n", Files.readString(server.resolve("logs/latest.log")));
    }

    @Test
    void saveKeepsFormattingAndMakesBackup() throws Exception {
        Path file = server.resolve("config.yml");
        Files.writeString(file, "a: 1\r\nb: 2\r\n", StandardCharsets.UTF_8);
        TextDocument doc = files.open(files.root().resolve("config.yml"));
        doc.setLine(1, "b: 3");
        assertEquals(FileAccess.SaveResult.SAVED, files.save(doc, "tester", false));
        assertEquals("a: 1\r\nb: 3\r\n", Files.readString(file));
        assertFalse(doc.dirty());

        Path backups = data.resolve("backups");
        try (Stream<Path> walk = Files.walk(backups)) {
            Path backup = walk.filter(p -> p.getFileName().toString().equals("config.yml")).findFirst().orElseThrow();
            assertEquals("a: 1\r\nb: 2\r\n", Files.readString(backup));
        }
        assertTrue(Files.readString(data.resolve("edits.log")).contains("tester saved config.yml"));
    }

    @Test
    void detectsChangesMadeOnDiskAfterOpening() throws Exception {
        Path file = server.resolve("config.yml");
        Files.writeString(file, "a: 1\n");
        TextDocument doc = files.open(files.root().resolve("config.yml"));
        Files.writeString(file, "a: 1\nb: 2\n");
        Files.setLastModifiedTime(file, FileTime.fromMillis(doc.diskModified() + 5000));
        doc.setLine(0, "a: 9");
        assertEquals(FileAccess.SaveResult.CHANGED_ON_DISK, files.save(doc, "tester", false));
        assertEquals("a: 1\nb: 2\n", Files.readString(file));
        assertEquals(FileAccess.SaveResult.SAVED, files.save(doc, "tester", true));
        assertEquals("a: 9\n", Files.readString(file));
    }

    @Test
    void deleteMovesToTrash() throws Exception {
        Files.createDirectories(server.resolve("plugins/Old"));
        Files.writeString(server.resolve("plugins/Old/config.yml"), "a: 1\n");
        Path trashed = files.trash(files.root().resolve("plugins/Old"), "tester");
        assertFalse(Files.exists(server.resolve("plugins/Old")));
        assertEquals("a: 1\n", Files.readString(trashed.resolve("config.yml")));
        assertTrue(trashed.startsWith(data.toRealPath().resolve("trash")));
        assertTrue(Files.readString(data.resolve("edits.log")).contains("tester deleted plugins/Old"));
    }

    @Test
    void refusesToMoveProtectedThings() throws Exception {
        Files.createDirectories(server.resolve("plugins/Foo"));
        Files.writeString(server.resolve("plugins/Foo.jar"), "x");
        Files.createDirectories(server.resolve("logs"));
        Files.writeString(server.resolve("logs/latest.log"), "x");
        // A folder holding a blocked jar, a read-only folder, the root and FileEditor's own folder.
        assertThrows(FileAccessException.class, () -> files.trash(files.root().resolve("plugins"), "tester"));
        assertThrows(FileAccessException.class, () -> files.trash(files.root().resolve("logs"), "tester"));
        assertThrows(FileAccessException.class, () -> files.trash(files.root(), "tester"));
        assertThrows(FileAccessException.class,
                () -> files.rename(files.root().resolve("plugins/FileEditor"), "x", "tester"));
        assertTrue(Files.exists(server.resolve("plugins/Foo.jar")));
    }

    @Test
    void renamesAndCreatesFolders() throws Exception {
        Files.writeString(server.resolve("a.txt"), "x");
        Path renamed = files.rename(files.root().resolve("a.txt"), "b.txt", "tester");
        assertEquals("b.txt", renamed.getFileName().toString());
        assertTrue(Files.exists(server.resolve("b.txt")));
        assertThrows(FileAccessException.class, () -> files.rename(renamed, "../c.txt", "tester"));
        assertThrows(FileAccessException.class, () -> files.rename(renamed, "c.jar", "tester"));
        Files.writeString(server.resolve("d.txt"), "x");
        assertThrows(FileAccessException.class, () -> files.rename(renamed, "d.txt", "tester"));

        Path folder = files.createFolder(files.root(), "notes", "tester");
        assertTrue(Files.isDirectory(folder));
        assertThrows(FileAccessException.class, () -> files.createFolder(files.root(), "notes", "tester"));
        assertThrows(FileAccessException.class, () -> files.createFolder(files.root(), "a/b", "tester"));
    }

    @Test
    void createsNewFiles() throws Exception {
        Path target = files.root().resolve("plugins/notes.txt");
        TextDocument doc = files.createBlank(target);
        doc.setLine(0, "hello");
        files.save(doc, "tester", false);
        assertEquals("hello\n", Files.readString(target));
        assertThrows(FileAccessException.class, () -> files.createBlank(target));
        assertThrows(FileAccessException.class, () -> files.createBlank(files.root().resolve("x.jar")));
    }
}
