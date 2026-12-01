package io.github.abdullahwajahat.fileeditor.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Remembers which account each name in allowed-players belonged to when it first joined.
 * Without this, whoever takes an owner's old name after a rename would become an owner.
 */
public final class OwnerNames {
    public static final String FILE_NAME = "owners.txt";

    private final Path file;
    private final Map<String, UUID> accounts = new HashMap<>();

    public OwnerNames(Path file) throws IOException {
        this.file = file;
        if (!Files.exists(file)) {
            return;
        }
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String[] parts = line.strip().split("\\s+");
            if (parts.length != 2) {
                continue;
            }
            try {
                accounts.putIfAbsent(parts[0].toLowerCase(Locale.ROOT), UUID.fromString(parts[1]));
            } catch (IllegalArgumentException e) {
                throw new IOException(FILE_NAME + " has a bad line: " + line, e);
            }
        }
    }

    public boolean belongsTo(String name, UUID id) {
        return id.equals(accounts.get(name.toLowerCase(Locale.ROOT)));
    }

    /** Ties the name to this account unless it's already tied to one. */
    public void remember(String name, UUID id) throws IOException {
        String key = name.toLowerCase(Locale.ROOT);
        if (accounts.containsKey(key) || !key.matches("[\\w.*-]{1,32}")) {
            return;
        }
        Files.writeString(file, key + " " + id + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        accounts.put(key, id);
    }
}
