package io.github.abdullahwajahat.fileeditor.files;

import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import java.util.List;
import java.util.Locale;

/** Which paths a player may touch. */
final class FileRules {
    // Not configurable: these run code on the machine, let someone log in to it, or
    // load into the server. Nobody needs to change them from inside the game.
    private static final Glob DANGEROUS = new Glob(List.of(
            "**/.*", "**/.*/**",
            "**/*.sh", "**/*.bash", "**/*.zsh", "**/*.bat", "**/*.cmd", "**/*.ps1", "**/*.psm1", "**/*.vbs",
            "**/*.exe", "**/*.com", "**/*.msi", "**/*.scr", "**/*.lnk", "**/*.reg", "**/*.dll", "**/*.so", "**/*.dylib",
            "**/*.py", "**/*.pl", "**/*.rb", "**/*.php*", "**/*.phtml", "**/*.jsp*", "**/*.asp*", "**/*.cgi",
            "**/*.service", "**/*.desktop", "**/*.jar", "**/*.class",
            "**/*.pem", "**/*.key", "**/*.p12", "**/*.pfx", "**/*.jks", "**/*.ppk", "**/id_rsa*", "**/id_ed25519*",
            "**/authorized_keys*", "**/*_args.txt", "**/log4j*", "**/dockerfile*", "**/docker-compose*",
            "**/procfile", "**/makefile", "**/crontab*"));

    private final Glob blocked;
    private final Glob readOnly;
    private final List<String> folders;

    /** @param folders the only folders this player may use, or null for all of them */
    FileRules(EditorConfig config, List<String> folders) {
        this.blocked = new Glob(config.blocked());
        this.readOnly = new Glob(config.readOnly());
        this.folders = folders == null ? null : folders.stream().map(FileRules::tidy).filter(f -> !f.isEmpty()).toList();
    }

    boolean limited() {
        return folders != null;
    }

    boolean blocked(String path, boolean folder) {
        return DANGEROUS.matches(path, folder) || blocked.matches(path, folder) || !inFolders(path, folder);
    }

    boolean readOnly(String path, boolean folder) {
        return readOnly.matches(path, folder);
    }

    private boolean inFolders(String path, boolean folder) {
        if (folders == null) {
            return true;
        }
        String p = path.toLowerCase(Locale.ROOT) + "/";
        for (String f : folders) {
            // Folders on the way to an allowed one have to be visible to get there.
            if (p.startsWith(f) && (folder || !p.equals(f)) || folder && f.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    private static String tidy(String folder) {
        String f = folder.strip().replace('\\', '/').toLowerCase(Locale.ROOT);
        while (f.startsWith("/")) {
            f = f.substring(1);
        }
        while (f.endsWith("/") || f.endsWith("*")) {
            f = f.substring(0, f.length() - 1);
        }
        return f.isEmpty() || f.equals(".") || f.contains("..") ? "" : f + "/";
    }
}
