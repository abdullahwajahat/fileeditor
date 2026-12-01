package io.github.abdullahwajahat.fileeditor.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Things an attacker would try. */
class SecurityTest {
    private static int players;

    @TempDir
    Path temp;

    private Path root;
    private Path data;
    private FileAccess owner;
    private FileAccess limited;
    private final String name = "player" + players++;

    @BeforeEach
    void setUp() throws IOException {
        root = Files.createDirectories(temp.resolve("server")).toRealPath();
        data = Files.createDirectories(root.resolve("plugins/FileEditor"));
        owner = access(null);
        limited = access(List.of("plugins/Shop", "/plugins\\Quests/**", "..", ""));
    }

    private FileAccess access(List<String> folders) throws IOException {
        EditorConfig config = new EditorConfig(List.of(), ".", 1 << 20, List.of("**/*.dat"), List.of("logs/**"),
                true, 14, 16, 2, 100, true, 80, 2.5, 0.4f, 400, true, 4.0, List.of());
        return new FileAccess(root, config, data, Logger.getAnonymousLogger(), folders);
    }

    private Path write(String path, String text) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    private static List<String> names(FileAccess files, Path dir) throws FileAccessException {
        return files.list(dir).stream().map(FileAccess.Entry::name).toList();
    }

    @Test
    void nobodyCanChangeWhatRunsOnTheMachine() throws IOException {
        for (String path : List.of("start.sh", "START.BAT", "run.cmd", "x.ps1", ".ssh/authorized_keys", ".bashrc",
                ".config/autostart/x.txt", "web/index.php", "web/a.phtml", "key.pem", "a.service", "user_jvm_args.txt",
                "log4j2.xml", "Dockerfile", "docker-compose.yml", "plugins/x.jar", "a.py", "x.so")) {
            Path file = root.resolve(path);
            assertThrows(FileAccessException.class, () -> owner.createBlank(file), path);
            write(path, "text");
            assertThrows(FileAccessException.class, () -> owner.open(file), path);
            assertFalse(owner.isSupported(file), path);
        }
        Path note = write("note.txt", "echo hacked");
        for (String to : List.of("note.sh", ".note", "note.jar", "log4j2.xml")) {
            assertThrows(FileAccessException.class, () -> owner.rename(note, to, name), to);
            assertThrows(FileAccessException.class, () -> owner.copy(note, to, name), to);
        }
        assertThrows(FileAccessException.class, () -> owner.rename(root.resolve("start.sh"), "start.txt", name));
        assertThrows(FileAccessException.class, () -> owner.createFolder(root, ".ssh2", name));
    }

    @Test
    void anUploadCannotBecomeAPlugin() throws Exception {
        Path upload = root.resolve("evil.schem");
        Files.write(upload, new byte[] {'P', 'K', 3, 4, 0});
        assertThrows(FileAccessException.class, () -> owner.rename(upload, "evil.jar", name));
        Path step = owner.rename(upload, "evil.zip", name);
        assertThrows(FileAccessException.class, () -> owner.rename(step, "evil.jar", name));
    }

    @Test
    void aDocumentOpenedEarlierIsCheckedAgainWhenSaved() throws Exception {
        TextDocument doc = owner.open(write("server.properties", "a=1"));
        doc.setLine(0, "a=2");
        assertThrows(FileAccessException.class, () -> limited.save(doc, name, true));
        assertEquals("a=1", Files.readString(doc.path()));
    }

    @Test
    void grantedPlayersOnlyReachTheirFolders() throws Exception {
        Path shop = write("plugins/Shop/prices/a.yml", "a: 1");
        write("plugins/Quests/q.yml", "q");
        for (String path : List.of("server.properties", "ops.json", "plugins/LuckPerms/config.yml", "plugins/x.yml",
                "plugins/Shopkeeper/x.yml", "plugins/FileEditor/backups/1/server.properties",
                "plugins/FileEditor/edits.log", "logs/latest.log")) {
            Path file = write(path, "secret");
            assertThrows(FileAccessException.class, () -> limited.open(file), path);
            assertThrows(FileAccessException.class, () -> limited.resolve(path), path);
            assertThrows(FileAccessException.class, () -> limited.trash(file, name), path);
            assertThrows(FileAccessException.class, () -> limited.rename(file, "z.yml", name), path);
            assertThrows(FileAccessException.class, () -> limited.copy(file, "z.yml", name), path);
            assertThrows(FileAccessException.class, () -> limited.createBlank(file.resolveSibling("new.yml")), path);
        }
        assertEquals(List.of("plugins"), names(limited, root));
        assertEquals(List.of("Quests", "Shop"), names(limited, root.resolve("plugins")));
        assertEquals(List.of(), names(limited, root.resolve("logs")));

        TextDocument doc = limited.open(shop);
        doc.setLine(0, "a: 2");
        limited.save(doc, name, false);
        Path renamed = limited.rename(shop, "b.yml", name);
        limited.trash(limited.copy(renamed, "c.yml", name), name);
        assertEquals("a: 2", Files.readString(renamed));
        assertTrue(owner.isSupported(root.resolve("server.properties")));
    }

    @Test
    void grantedPlayersCannotRemovePluginsOrFolders() throws IOException {
        write("plugins/Shop/a.yml", "a");
        Path jar = write("plugins/Shop/lib.jar", "x");
        Path binary = root.resolve("plugins/Shop/players.bin");
        Files.write(binary, new byte[] {0, 1});
        for (Path target : List.of(jar, binary, root.resolve("plugins/Shop"), root.resolve("plugins"))) {
            assertThrows(FileAccessException.class, () -> limited.trash(target, name), target.toString());
            assertThrows(FileAccessException.class, () -> limited.rename(target, "x.txt", name), target.toString());
        }
    }

    @Test
    void evenTheWholePluginsFolderDoesNotIncludeOurs() throws Exception {
        FileAccess all = access(List.of("plugins"));
        assertTrue(all.isSupported(write("plugins/Shop/a.yml", "a")));
        for (String path : List.of("edits.log", "backups/1/plugins/Shop/a.yml", "trash/1/plugins/Shop/a.yml")) {
            Path file = write("plugins/FileEditor/" + path, "x");
            assertThrows(FileAccessException.class, () -> all.open(file), path);
        }
        assertEquals(List.of("Shop"), names(all, root.resolve("plugins")));
    }

    @Test
    void noFoldersMeansNothing() throws IOException {
        FileAccess none = access(List.of());
        write("plugins/Shop/a.yml", "a");
        assertThrows(FileAccessException.class, () -> none.open(root.resolve("plugins/Shop/a.yml")));
    }

    @Test
    void windowsTricksAreRefused() throws Exception {
        if (File.separatorChar != '\\') {
            return;
        }
        for (String path : List.of("CON", "nul.txt", "COM1.yml", "a/PRN", "lpt9")) {
            assertThrows(FileAccessException.class, () -> owner.createBlank(root.resolve(path)), path);
        }
        owner.createBlank(root.resolve("console.txt"));
        write("plugins/LuckPermsConfiguration.yml", "secret");
        Path shortName = root.resolve("plugins/LUCKPE~1.YML");
        if (Files.exists(shortName)) {
            assertThrows(FileAccessException.class, () -> limited.open(shortName));
        }
        write("longfilename.service", "x");
        if (Files.exists(root.resolve("LONGFI~1.SER"))) {
            assertThrows(FileAccessException.class, () -> owner.open(root.resolve("LONGFI~1.SER")));
        }
    }

    @Test
    void linksObeyTheRulesOfWhatTheyLeadTo() throws IOException {
        Path secret = write("server.properties", "secret");
        Path link = Files.createDirectories(root.resolve("plugins/Shop")).resolve("link.yml");
        try {
            Files.createSymbolicLink(link, secret);
        } catch (IOException | UnsupportedOperationException e) {
            return;
        }
        assertThrows(FileAccessException.class, () -> limited.open(link));
    }

    @Test
    void namesCannotForgeLogLines() throws IOException {
        Path file = write("a.txt", "x");
        for (int c : new int[] {10, 13, 0x85, 0x2028, 0x2029, 0x202E, 0x200B, 7}) {
            String bad = "x" + (char) c + "y.txt";
            assertThrows(FileAccessException.class, () -> owner.rename(file, bad, name), Integer.toHexString(c));
        }
    }

    @Test
    void theServerCannotBeFloodedOrFilled() throws Exception {
        Path big = write("big.log", "x".repeat((1 << 20) + 1));
        assertThrows(FileAccessException.class, () -> owner.copy(big, "copy.log", name));
        Path lines = write("lines.txt", "\n".repeat(TextDocument.MAX_LINES + 2));
        assertThrows(FileAccessException.class, () -> owner.open(lines));
        TextDocument doc = owner.open(write("a.txt", "a\n"));
        assertThrows(TextDocument.TooBig.class, () -> {
            while (true) {
                doc.replaceLines(0, 0, doc.allLines());
            }
        });
        assertTrue(doc.lineCount() <= 2 * TextDocument.MAX_LINES);
        assertThrows(FileAccessException.class, () -> {
            for (int i = 0; i < 1000; i++) {
                owner.createFolder(root, "f" + i, name);
            }
        });
        try (Stream<Path> made = Files.list(root)) {
            assertTrue(made.count() < 300);
        }
        owner.createFolder(root, "other-player", name + "x");
    }
}
