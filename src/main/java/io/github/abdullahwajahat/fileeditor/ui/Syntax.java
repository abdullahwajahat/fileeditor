package io.github.abdullahwajahat.fileeditor.ui;

import java.util.Locale;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

/**
 * Light colouring for config files: comments grey, keys aqua, numbers and
 * booleans gold, quoted strings green. It works line by line and only aims to
 * make files easier to read, not to validate them.
 */
public final class Syntax {
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?([eE][-+]?\\d+)?");
    private static final TextColor KEY = NamedTextColor.AQUA;
    private static final TextColor COMMENT = NamedTextColor.GRAY;
    private static final TextColor PUNCT = NamedTextColor.DARK_GRAY;
    private static final TextColor TEXT = NamedTextColor.WHITE;

    public enum Kind { YAML, PROPERTIES, JSON, PLAIN }

    private Syntax() {
    }

    public static Kind kindOf(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        if (n.endsWith(".yml") || n.endsWith(".yaml")) {
            return Kind.YAML;
        }
        if (n.endsWith(".properties") || n.endsWith(".toml") || n.endsWith(".conf") || n.endsWith(".cfg")
                || n.endsWith(".ini")) {
            return Kind.PROPERTIES;
        }
        if (n.endsWith(".json") || n.endsWith(".json5") || n.endsWith(".mcmeta")) {
            return Kind.JSON;
        }
        return Kind.PLAIN;
    }

    public static Component highlight(String line, Kind kind) {
        return switch (kind) {
            case YAML -> keyValue(line, ':', "#");
            case PROPERTIES -> properties(line);
            case JSON -> json(line);
            case PLAIN -> Component.text(line, TEXT);
        };
    }

    private static Component properties(String line) {
        String trimmed = line.stripLeading();
        if (trimmed.startsWith("#") || trimmed.startsWith(";") || trimmed.startsWith("!")) {
            return Component.text(line, COMMENT);
        }
        if (trimmed.startsWith("[")) {
            return Component.text(line, NamedTextColor.GOLD);
        }
        int eq = line.indexOf('=');
        int colon = line.indexOf(':');
        char sep = eq >= 0 && (colon < 0 || eq < colon) ? '=' : ':';
        return keyValue(line, sep, "#");
    }

    /** "  - key: value  # comment" style lines. */
    private static Component keyValue(String line, char separator, String commentMark) {
        TextComponent.Builder b = Component.text();
        int i = 0;
        while (i < line.length() && Character.isWhitespace(line.charAt(i))) {
            i++;
        }
        b.append(Component.text(line.substring(0, i)));
        String rest = line.substring(i);
        if (rest.startsWith(commentMark)) {
            return b.append(Component.text(rest, COMMENT)).build();
        }
        while (rest.startsWith("- ") || rest.equals("-")) {
            b.append(Component.text(rest.substring(0, Math.min(2, rest.length())), NamedTextColor.GOLD));
            rest = rest.length() > 2 ? rest.substring(2) : "";
        }
        int sep = findSeparator(rest, separator);
        if (sep > 0) {
            b.append(Component.text(rest.substring(0, sep), KEY));
            b.append(Component.text(String.valueOf(separator), PUNCT));
            rest = rest.substring(sep + 1);
        }
        int comment = findInlineComment(rest, commentMark);
        String value = comment >= 0 ? rest.substring(0, comment) : rest;
        b.append(Component.text(value, valueColor(value)));
        if (comment >= 0) {
            b.append(Component.text(rest.substring(comment), COMMENT));
        }
        return b.build();
    }

    /** Separator outside quotes, followed by a space or the end (so URLs like http://x aren't split). */
    private static int findSeparator(String text, char separator) {
        char quote = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                if (i == 0) {
                    quote = c;
                }
            } else if (c == separator) {
                boolean endOrSpace = i + 1 >= text.length() || text.charAt(i + 1) == ' ';
                if (separator == '=' || endOrSpace) {
                    return i;
                }
            } else if (c == '#' && i > 0 && text.charAt(i - 1) == ' ') {
                return -1;
            }
        }
        return -1;
    }

    private static int findInlineComment(String text, String mark) {
        char quote = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (text.startsWith(mark, i) && (i == 0 || text.charAt(i - 1) == ' ')) {
                return i;
            }
        }
        return -1;
    }

    private static TextColor valueColor(String value) {
        String v = value.strip();
        if (v.isEmpty()) {
            return TEXT;
        }
        if (v.startsWith("\"") || v.startsWith("'")) {
            return NamedTextColor.GREEN;
        }
        String lower = v.toLowerCase(Locale.ROOT);
        if (lower.equals("true") || lower.equals("false") || lower.equals("yes") || lower.equals("no")
                || lower.equals("on") || lower.equals("off") || lower.equals("null") || lower.equals("~")
                || NUMBER.matcher(v).matches()) {
            return NamedTextColor.GOLD;
        }
        return TEXT;
    }

    private static Component json(String line) {
        TextComponent.Builder b = Component.text();
        int i = 0;
        int n = line.length();
        while (i < n) {
            char c = line.charAt(i);
            if (c == '"') {
                int end = i + 1;
                while (end < n && line.charAt(end) != '"') {
                    end += line.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(n, end + 1);
                int next = end;
                while (next < n && line.charAt(next) == ' ') {
                    next++;
                }
                boolean isKey = next < n && line.charAt(next) == ':';
                b.append(Component.text(line.substring(i, end), isKey ? KEY : NamedTextColor.GREEN));
                i = end;
            } else if ("{}[],:".indexOf(c) >= 0) {
                b.append(Component.text(String.valueOf(c), PUNCT));
                i++;
            } else {
                int end = i;
                while (end < n && "{}[],:\"".indexOf(line.charAt(end)) < 0) {
                    end++;
                }
                String word = line.substring(i, end);
                b.append(Component.text(word, valueColor(word)));
                i = end;
            }
        }
        return b.build();
    }
}
