package io.github.abdullahwajahat.fileeditor.files;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Small glob matcher for paths written with "/". Java's PathMatcher uses the
 * platform's separator, so the same config would behave differently on Windows.
 *
 * <ul>
 *   <li>{@code *} matches anything inside one folder name</li>
 *   <li>{@code **} matches across folders; {@code **}{@code /} may also match nothing</li>
 *   <li>{@code ?} matches one character</li>
 * </ul>
 *
 * Matching ignores case, so "Logs/x" is blocked by "logs/**" on Windows too.
 */
public final class Glob {
    private final List<Pattern> patterns;

    public Glob(List<String> globs) {
        this.patterns = globs.stream().map(Glob::toRegex).toList();
    }

    /** {@code relativePath} uses "/" and has no leading slash. */
    public boolean matches(String relativePath, boolean directory) {
        for (Pattern p : patterns) {
            if (p.matcher(relativePath).matches()) {
                return true;
            }
            // "libraries/**" should also hide the "libraries" folder itself.
            if (directory && p.matcher(relativePath + "/").matches()) {
                return true;
            }
        }
        return false;
    }

    static Pattern toRegex(String glob) {
        String g = glob.replace('\\', '/');
        while (g.startsWith("/")) {
            g = g.substring(1);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < g.length(); i++) {
            char ch = g.charAt(i);
            if (ch == '*') {
                boolean doubleStar = i + 1 < g.length() && g.charAt(i + 1) == '*';
                if (doubleStar) {
                    i++;
                    if (i + 1 < g.length() && g.charAt(i + 1) == '/') {
                        i++;
                        sb.append("(?:.*/)?");
                    } else {
                        sb.append(".*");
                    }
                } else {
                    sb.append("[^/]*");
                }
            } else if (ch == '?') {
                sb.append("[^/]");
            } else {
                sb.append(Pattern.quote(String.valueOf(ch)));
            }
        }
        return Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
