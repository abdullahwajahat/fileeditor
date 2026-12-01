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
        EditorConfig config = new EditorConfig(List.of(), ".", maxBytes,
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
    void listsEveryFileButHidesBlockedFolders() throws Exception {
        Files.writeString(server.resolve("paper.jar"), "x");
        Files.createDirectories(server.resolve("libraries/a"));
        Files.writeString(server.resolve("ops.json"), "[]");
        List<String> names = files.list(files.root()).stream().map(FileAccess.Entry::name).toList();
        assertTrue(names.contains("ops.json"));
        assertTrue(names.contains("paper.jar"));
        assertFalse(names.contains("libraries"));
        assertThrows(FileAccessException.class, () -> files.open(files.root().resolve("paper.jar")));
    }

    @Test
    void refusesBinaryAndOversizedFiles() throws Exception {
        Files.write(server.resolve("data.bin"), new byte[] {1, 0, 2});
        assertThrows(FileAccessException.class, () -> files.open(files.root().resolve("data.bin")));
        Files.writeString(server.resolve("big.txt"), "x".repeat(2000));
        assertThrows(FileAccessException.class, () -> files.open(files.root().resolve("big.txt")));
        Files.write(server.resolve("controls.txt"), new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 'a'});
        assertThrows(FileAccessException.class, () -> files.open(files.root().resolve("controls.txt")));
    }

    @Test
    void opensLatin1AndSavesItBackTheSameWay() throws Exception {
        Path file = server.resolve("old.sk");
        byte[] original = {'#', ' ', 'c', 'a', 'f', (byte) 0xE9, '\n', 'o', 'n', ' ', 'j', 'o', 'i', 'n', ':', '\n'};
        Files.write(file, original);
        TextDocument doc = files.open(files.root().resolve("old.sk"));
        assertEquals(java.nio.charset.StandardCharsets.ISO_8859_1, doc.charset());
        assertEquals("# café", doc.line(0));
        doc.insertLine(2, "  send \"hi\"");
        files.save(doc, "tester", false);
        byte[] saved = Files.readAllBytes(file);
        assertEquals((byte) 0xE9, saved[5]);
        assertEquals("# café\non join:\n  send \"hi\"\n", new String(saved, java.nio.charset.StandardCharsets.ISO_8859_1));

        doc.setLine(0, "emoji 😀");
        assertThrows(FileAccessException.class, () -> files.save(doc, "tester", false));
    }

    @Test
    void opensUtf16WithByteOrderMark() throws Exception {
        Path file = server.resolve("wide.txt");
        byte[] text = "a: 1\nb: 2\n".getBytes(java.nio.charset.StandardCharsets.UTF_16LE);
        byte[] withBom = new byte[text.length + 2];
        withBom[0] = (byte) 0xFF;
        withBom[1] = (byte) 0xFE;
        System.arraycopy(text, 0, withBom, 2, text.length);
        Files.write(file, withBom);
        TextDocument doc = files.open(files.root().resolve("wide.txt"));
        assertEquals("b: 2", doc.line(1));
        doc.setLine(1, "b: 3");
        files.save(doc, "tester", false);
        byte[] saved = Files.readAllBytes(file);
        assertEquals((byte) 0xFF, saved[0]);
        assertEquals((byte) 0xFE, saved[1]);
        assertEquals("a: 1\nb: 3\n", new String(saved, 2, saved.length - 2, java.nio.charset.StandardCharsets.UTF_16LE));
    }

    @Test
    void ownConfigIsAlwaysHidden() throws Exception {
        Files.writeString(data.resolve("config.yml"), "allowed-players: []\n");
        List<String> names = files.list(files.root().resolve("plugins/FileEditor")).stream()
                .map(FileAccess.Entry::name).toList();
        assertFalse(names.contains("config.yml"));
        assertThrows(FileAccessException.class, () -> files.resolve("plugins/FileEditor/config.yml"));
        assertThrows(FileAccessException.class,
                () -> files.open(files.root().resolve("plugins/FileEditor/config.yml")));
        assertThrows(FileAccessException.class,
                () -> files.createBlank(files.root().resolve("plugins/FileEditor/config.yml")));
        // A copy or rename can't land on it either; a config.yml elsewhere is fine.
        Path other = files.root().resolve("plugins/FileEditor/x.yml");
        Files.writeString(other, "a: 1\n");
        assertThrows(FileAccessException.class, () -> files.copy(other, "config.yml", "t"));
        assertThrows(FileAccessException.class, () -> files.rename(other, "config.yml", "t"));
        Files.writeString(server.resolve("y.yml"), "a: 1\n");
        files.copy(files.root().resolve("y.yml"), "config.yml", "t");
        assertTrue(Files.exists(server.resolve("config.yml")));
    }

    @Test
    void accessFilesCannotBeReachedBySpellingThemDifferently() throws Exception {
        Path dir = files.root().resolve("plugins/FileEditor");
        for (boolean exist : new boolean[] {false, true}) {
            if (exist) {
                Files.writeString(dir.resolve("config.yml"), "original");
                Files.writeString(dir.resolve("granted.txt"), "original");
            }
            Path other = dir.resolve(exist ? "b.txt" : "a.txt");
            Files.writeString(other, "evil");
            for (String name : List.of("config.yml", "CONFIG.YML", "granted.txt", "Granted.TXT")) {
                refusesEverything(dir.resolve(name), other);
                assertThrows(FileAccessException.class, () -> files.resolve("plugins/FileEditor/./" + name), name);
                // Windows ignores trailing dots, so these would be the same files there.
                if (java.io.File.separatorChar == '\\') {
                    refusesEverything(dir.resolve(name + "."), other);
                    refusesEverything(dir.resolve(name + "..."), other);
                    refusesEverything(files.root().resolve("plugins/FileEditor./" + name), other);
                    assertThrows(FileAccessException.class, () -> files.resolve("plugins/FileEditor/" + name + "."), name);
                }
            }
            assertEquals("evil", Files.readString(other));
            List<String> names = files.list(dir).stream().map(FileAccess.Entry::name).toList();
            assertFalse(names.contains("config.yml"));
            assertFalse(names.contains("granted.txt"));
        }
        assertEquals("original", Files.readString(dir.resolve("config.yml")));
        assertEquals("original", Files.readString(dir.resolve("granted.txt")));
        // Files with these names anywhere else are ordinary.
        Files.writeString(server.resolve("granted.txt"), "x");
        assertTrue(files.isSupported(files.root().resolve("granted.txt")));
    }

    @Test
    void accessFilesCannotBeReachedThroughALink() throws Exception {
        Path config = Files.writeString(data.resolve("config.yml"), "original");
        Path link = files.root().resolve("link.yml");
        try {
            Files.createSymbolicLink(link, config);
        } catch (IOException | UnsupportedOperationException e) {
            assumeTrue(false, "symlinks not available here");
        }
        assertThrows(FileAccessException.class, () -> files.open(link));
        assertFalse(files.isSupported(link));
    }

    private void refusesEverything(Path target, Path other) {
        String name = target.toString();
        assertFalse(files.isSupported(target), name);
        assertThrows(FileAccessException.class, () -> files.open(target), name);
        assertThrows(FileAccessException.class, () -> files.createBlank(target), name);
        assertThrows(FileAccessException.class, () -> files.trash(target, "t"), name);
        assertThrows(FileAccessException.class, () -> files.rename(target, "stolen.txt", "t"), name);
        assertThrows(FileAccessException.class, () -> files.copy(target, "stolen.txt", "t"), name);
        if (target.getParent().equals(other.getParent())) {
            String plain = target.getFileName().toString();
            assertThrows(FileAccessException.class, () -> files.rename(other, plain, "t"), name);
            assertThrows(FileAccessException.class, () -> files.copy(other, plain, "t"), name);
            assertThrows(FileAccessException.class, () -> files.createFolder(other.getParent(), plain, "t"), name);
        }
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
    void isSupportedAgreesWithOpen() throws Exception {
        Files.writeString(server.resolve("ok.yml"), "a: 1\n");
        Files.writeString(server.resolve("empty.txt"), "");
        Files.write(server.resolve("latin1.sk"), new byte[] {'c', 'a', 'f', (byte) 0xE9, '\n'});
        Files.write(server.resolve("badutf16.txt"), new byte[] {(byte) 0xFF, (byte) 0xFE, 0x00, (byte) 0xD8, 'a', 0});
        Files.write(server.resolve("data.bin"), new byte[] {1, 0, 2});
        Files.writeString(server.resolve("big.txt"), "x".repeat(2000));
        Files.writeString(server.resolve("text.jar"), "plain text");
        List<String> openable = List.of("ok.yml", "empty.txt", "latin1.sk");
        for (FileAccess.Entry e : files.list(files.root())) {
            if (e.directory()) {
                continue;
            }
            boolean opens;
            try {
                files.open(e.path());
                opens = true;
            } catch (FileAccessException ex) {
                opens = false;
            }
            assertEquals(openable.contains(e.name()), opens, e.name());
            assertEquals(opens, files.isSupported(e.path()), e.name());
        }
        // The probe only reads the start of a file; a character cut in half there must not matter.
        FileAccess roomy = access(1 << 20);
        Files.writeString(server.resolve("long.txt"), "x".repeat(8191) + "é and more text");
        assertTrue(roomy.isSupported(roomy.root().resolve("long.txt")));
        assertFalse(files.isSupported(files.root().resolve("plugins")));
        assertFalse(files.isSupported(files.root().resolve("missing.txt")));
    }

    @Test
    void unsupportedFilesCanBeRenamedAndDeleted() throws Exception {
        Files.write(server.resolve("old.jar"), new byte[] {'P', 'K', 0, 1});
        Path jar = files.rename(files.root().resolve("old.jar"), "new.jar", "tester");
        Path off = files.rename(jar, "new.jar.disabled", "tester");
        assertThrows(FileAccessException.class, () -> files.rename(off, "back.jar", "tester"));
        jar = off;
        Path trashed = files.trash(jar, "tester");
        assertFalse(Files.exists(jar));
        assertTrue(Files.exists(trashed));

        // Protected places stay protected: blocked folders, read-only files and the own config.
        Files.createDirectories(server.resolve("libraries/a"));
        Files.writeString(server.resolve("libraries/a/x.jar"), "x");
        Files.createDirectories(server.resolve("logs"));
        Files.write(server.resolve("logs/old.log.gz"), new byte[] {1, 0});
        Files.writeString(data.resolve("config.yml"), "allowed-players: []\n");
        for (String path : List.of("libraries/a/x.jar", "logs/old.log.gz", "plugins/FileEditor/config.yml")) {
            Path file = files.root().resolve(path);
            assertThrows(FileAccessException.class, () -> files.trash(file, "tester"), path);
            assertThrows(FileAccessException.class, () -> files.rename(file, "x.bin", "tester"), path);
            assertTrue(Files.exists(file), path);
        }
        Files.write(data.resolve("evil.bin"), new byte[] {1, 0});
        Path evil = files.root().resolve("plugins/FileEditor/evil.bin");
        assertThrows(FileAccessException.class, () -> files.rename(evil, "config.yml", "tester"));
    }

    @Test
    void blockedTextCannotBeOpenedByRenamingOrDeletingIt() throws Exception {
        EditorConfig config = new EditorConfig(List.of(), ".", 1024, List.of("plugins/Secrets/*.yml"), List.of(),
                true, 14, 16, 2, 100, true, 80, 2.5, 0.4f, 400, true, 4.0, List.of());
        FileAccess access = new FileAccess(server, config, data, Logger.getAnonymousLogger());
        Files.createDirectories(server.resolve("plugins/Secrets"));
        Files.writeString(server.resolve("plugins/Secrets/token.yml"), "token: abc\n");
        Path secret = access.root().resolve("plugins/Secrets/token.yml");
        assertFalse(access.isSupported(secret));
        assertThrows(FileAccessException.class, () -> access.rename(secret, "token.txt", "tester"));
        Path other = access.rename(secret, "other.yml", "tester");
        Path trashed = access.trash(other, "tester");
        assertFalse(access.isSupported(trashed));
        assertThrows(FileAccessException.class, () -> access.open(trashed));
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
