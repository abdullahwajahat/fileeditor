package io.github.abdullahwajahat.fileeditor.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Players who were given access in game with /files access add. They can use
 * FileEditor but can't give access to anyone; only players in config.yml can.
 *
 * <p>Kept in plugins/FileEditor/granted.txt, which the editor hides and protects
 * like config.yml. One player per line: UUID, name and who gave access, separated
 * by tabs. Only the UUID counts, so renaming an account changes nothing.
 */
public final class GrantedPlayers {
    public static final String FILE_NAME = "granted.txt";

    public record Grant(UUID id, String name, String grantedBy) {
    }

    private final Path file;
    private final Map<UUID, Grant> grants = new LinkedHashMap<>();

    /** Reads the file. Throws if it exists but can't be read or has a line that isn't a grant. */
    public GrantedPlayers(Path file) throws IOException {
        this.file = file;
        if (!Files.exists(file)) {
            return;
        }
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.split("\t", -1);
            try {
                UUID id = UUID.fromString(parts[0].strip());
                grants.put(id, new Grant(id, parts.length > 1 ? parts[1] : "?", parts.length > 2 ? parts[2] : "?"));
            } catch (IllegalArgumentException e) {
                throw new IOException(FILE_NAME + " has a line that doesn't start with a UUID: " + line, e);
            }
        }
    }

    public boolean contains(UUID id) {
        return grants.containsKey(id);
    }

    public List<Grant> all() {
        return List.copyOf(grants.values());
    }

    /** Grants matching a name or UUID. Two accounts can share a stored name if one was renamed. */
    public List<Grant> find(String nameOrId) {
        return grants.values().stream()
                .filter(g -> g.name().equalsIgnoreCase(nameOrId) || g.id().toString().equalsIgnoreCase(nameOrId))
                .toList();
    }

    /** Gives access, saving first so a grant never exists only in memory. */
    public void add(UUID id, String name, String grantedBy) throws IOException {
        Map<UUID, Grant> next = new LinkedHashMap<>(grants);
        next.put(id, new Grant(id, clean(name), clean(grantedBy)));
        save(next);
        grants.putAll(next);
    }

    /** Takes access away at once, even if saving then fails. */
    public void remove(UUID id) throws IOException {
        grants.remove(id);
        save(grants);
    }

    private void save(Map<UUID, Grant> next) throws IOException {
        List<String> lines = new ArrayList<>();
        for (Grant g : next.values()) {
            lines.add(g.id() + "\t" + g.name() + "\t" + g.grantedBy());
        }
        Path temp = Files.createTempFile(file.getParent(), ".granted-", ".tmp");
        try {
            Files.write(temp, lines, StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Names come from the game, but one must never be able to add a line of its own. */
    private static String clean(String text) {
        return text.replaceAll("\\p{Cntrl}", "");
    }
}
