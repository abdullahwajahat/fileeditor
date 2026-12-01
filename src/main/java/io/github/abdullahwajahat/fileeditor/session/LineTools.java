package io.github.abdullahwajahat.fileeditor.session;

import java.util.ArrayList;
import java.util.List;

/** Text operations behind the Indent and Outdent buttons. */
public final class LineTools {
    private LineTools() {
    }

    public static String indentUnit(List<String> lines, int fallback) {
        int smallest = Integer.MAX_VALUE;
        int scanned = 0;
        for (String line : lines) {
            if (++scanned > 2000) {
                break;
            }
            if (line.startsWith("\t")) {
                return "\t";
            }
            int spaces = 0;
            while (spaces < line.length() && line.charAt(spaces) == ' ') {
                spaces++;
            }
            if (spaces > 0 && spaces < line.length() && spaces < smallest) {
                smallest = spaces;
            }
        }
        int width = smallest >= 2 && smallest <= 8 ? smallest : fallback;
        return " ".repeat(width);
    }

    public static List<String> indent(List<String> lines, String unit) {
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            out.add(line.isBlank() ? line : unit + line);
        }
        return out;
    }

    public static List<String> outdent(List<String> lines, String unit) {
        int width = unit.equals("\t") ? 4 : unit.length();
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            if (line.startsWith("\t")) {
                out.add(line.substring(1));
                continue;
            }
            int remove = 0;
            while (remove < width && remove < line.length() && line.charAt(remove) == ' ') {
                remove++;
            }
            out.add(line.substring(remove));
        }
        return out;
    }
}
