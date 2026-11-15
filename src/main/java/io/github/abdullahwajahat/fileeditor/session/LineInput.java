package io.github.abdullahwajahat.fileeditor.session;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a chat message into a file line.
 *
 * <p>The Minecraft client trims chat messages and squashes repeated spaces, so
 * indentation can't be typed. By default the edited line keeps the indentation
 * it had. A message starting with {@code ^N } sets the indentation to N spaces
 * instead, and {@code ^} alone gives an empty line.
 */
public final class LineInput {
    private static final Pattern INDENT = Pattern.compile("^\\^(\\d{1,3})?(?: (.*))?$", Pattern.DOTALL);

    private LineInput() {
    }

    public static String apply(String indentSource, String typed, boolean keepIndent) {
        Matcher m = INDENT.matcher(typed);
        if (m.matches()) {
            int indent = m.group(1) == null ? 0 : Math.min(200, Integer.parseInt(m.group(1)));
            String text = m.group(2) == null ? "" : m.group(2).strip();
            return text.isEmpty() && m.group(1) == null ? "" : " ".repeat(indent) + text;
        }
        String text = typed.strip();
        return keepIndent ? leadingWhitespace(indentSource) + text : text;
    }

    public static String leadingWhitespace(String line) {
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
            i++;
        }
        return line.substring(0, i);
    }
}
