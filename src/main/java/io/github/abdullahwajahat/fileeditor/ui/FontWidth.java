package io.github.abdullahwajahat.fileeditor.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Approximate pixel widths of Minecraft's default font, including the 1 pixel
 * gap after each character. Used to pad rows to a fixed width, size buttons and
 * cut long lines. Characters missing here use a typical width.
 */
public final class FontWidth {
    private FontWidth() {
    }

    public static int width(String text) {
        int total = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            total += advance(cp);
            i += Character.charCount(cp);
        }
        return total;
    }

    public static int advance(int cp) {
        return switch (cp) {
            case ' ' -> 4;
            case '!', '.', ',', ':', ';', '|', '\'', 'i' -> 2;
            case 'l', '`' -> 3;
            case 'I', 't', '[', ']', '"' -> 4;
            case 'f', 'k', '(', ')', '<', '>', '{', '}', '*' -> 5;
            case '@', '~' -> 7;
            case '\t' -> 16;
            default -> cp < 128 ? 6 : 8;
        };
    }

    /** Cuts {@code text} so it fits in {@code maxWidth} pixels, ending with "..." if cut. */
    public static String fit(String text, int maxWidth) {
        if (width(text) <= maxWidth) {
            return text;
        }
        int budget = maxWidth - width("...");
        int used = 0;
        int end = 0;
        while (end < text.length()) {
            int cp = text.codePointAt(end);
            int w = advance(cp);
            if (used + w > budget) {
                break;
            }
            used += w;
            end += Character.charCount(cp);
        }
        return text.substring(0, end) + "...";
    }

    /** Splits {@code text} into parts that each fit in {@code maxWidth} pixels, after a space where possible. */
    public static List<String> wrap(String text, int maxWidth) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        int used = 0;
        int afterSpace = -1;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int w = advance(cp);
            if (used + w > maxWidth && i > start) {
                int end = afterSpace > start ? afterSpace : i;
                parts.add(text.substring(start, end));
                start = end;
                used = width(text.substring(start, i));
                afterSpace = -1;
                continue;
            }
            used += w;
            i += Character.charCount(cp);
            if (cp == ' ') {
                afterSpace = i;
            }
        }
        parts.add(text.substring(start));
        return parts;
    }

    /** Spaces that fill roughly {@code pixels} pixels. */
    public static String spaces(int pixels) {
        return pixels <= 0 ? "" : " ".repeat(pixels / 4);
    }
}
