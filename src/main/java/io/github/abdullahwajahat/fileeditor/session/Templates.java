package io.github.abdullahwajahat.fileeditor.session;

import java.util.List;
import java.util.Locale;

/** The starting points offered by New file. {name} in the lines becomes the file name. */
public final class Templates {
    /** @param extension added to the typed name when it has none ("" for none) */
    public record Template(String label, String extension, List<String> lines) {
        /** Adds the extension if the typed name has none. */
        public String fileName(String typed) {
            String name = typed.strip();
            if (extension.isEmpty() || name.toLowerCase(Locale.ROOT).endsWith(extension)) {
                return name;
            }
            return name.contains(".") ? name : name + extension;
        }

        /** The template's lines for a file called {@code fileName}. */
        public List<String> linesFor(String fileName) {
            int dot = fileName.lastIndexOf('.');
            String name = dot > 0 ? fileName.substring(0, dot) : fileName;
            return lines.stream().map(l -> l.replace("{name}", name)).toList();
        }
    }

    public static final List<Template> ALL = List.of(
            new Template("Empty file (type any name, e.g. notes.txt)", "", List.of("")),
            new Template("YAML config (.yml)", ".yml", List.of(
                    "# {name}",
                    "settings:",
                    "  enabled: true",
                    "  message: \"Hello!\"")),
            new Template("Skript script (.sk)", ".sk", List.of(
                    "# {name}",
                    "",
                    "command /{name}:",
                    "    trigger:",
                    "        send \"Hello, %player%!\" to player",
                    "",
                    "on join:",
                    "    send \"Welcome, %player%!\" to player")),
            new Template("JSON (.json)", ".json", List.of(
                    "{",
                    "  \"enabled\": true",
                    "}")),
            new Template("Properties (.properties)", ".properties", List.of(
                    "# {name}",
                    "key=value")),
            new Template("Text (.txt)", ".txt", List.of("")),
            new Template("Markdown notes (.md)", ".md", List.of(
                    "# {name}",
                    "",
                    "- ")));

    private Templates() {
    }
}
