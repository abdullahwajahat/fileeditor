package io.github.abdullahwajahat.fileeditor.console;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The last lines the console printed, so the console page can show what happened
 * before it was opened. Any thread may add lines. Holds a limited number, so a
 * flood of log messages can't use up memory.
 */
public final class ConsoleLog {
    static final int MAX_LINES = 1000;
    static final int MAX_LENGTH = 1000;
    private static final Pattern ANSI = Pattern.compile("\u001B\\[[0-9;?]*[ -/]*[@-~]");
    private static final Pattern COLOR = Pattern.compile("§.");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    public enum Level { INFO, WARN, ERROR }

    /** @param number counts up from 1, so a reader can ask for what it hasn't seen */
    public record Line(long number, Level level, String text) {
    }

    private final Deque<Line> lines = new ArrayDeque<>();
    private long last;

    public synchronized void add(Level level, String message) {
        for (String text : String.valueOf(message).split("\\R")) {
            lines.addLast(new Line(++last, level, clean(text)));
            if (lines.size() > MAX_LINES) {
                lines.removeFirst();
            }
        }
    }

    /** Lines after number {@code seen} that are still held, oldest first. */
    public synchronized List<Line> since(long seen) {
        List<Line> out = new ArrayList<>();
        if (seen < last) {
            for (Line line : lines) {
                if (line.number() > seen) {
                    out.add(line);
                }
            }
        }
        return out;
    }

    /** Plain text: no terminal or Minecraft colour codes, and not endlessly long. */
    static String clean(String line) {
        String text = line.length() > MAX_LENGTH * 2 ? line.substring(0, MAX_LENGTH * 2) : line;
        text = COLOR.matcher(ANSI.matcher(text).replaceAll("")).replaceAll("");
        text = CONTROL.matcher(text.replace("\t", "    ")).replaceAll("");
        return text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) + "..." : text;
    }
}
