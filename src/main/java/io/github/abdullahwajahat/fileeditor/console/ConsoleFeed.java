package io.github.abdullahwajahat.fileeditor.console;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Console lines waiting to be shown to players. Any thread may add lines; the
 * main thread takes a few each tick. Holds a limited number, so a flood of log
 * messages can't use up memory or drown the player's chat.
 */
public final class ConsoleFeed {
    static final int MAX_WAITING = 200;
    static final int MAX_LENGTH = 500;
    private static final Pattern ANSI = Pattern.compile("\u001B\\[[0-9;?]*[ -/]*[@-~]");
    private static final Pattern COLOR = Pattern.compile("§.");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final Deque<String> waiting = new ArrayDeque<>();
    private boolean open;
    private int dropped;

    /** Nothing is kept while closed, which is whenever nobody is watching. */
    public synchronized void setOpen(boolean open) {
        this.open = open;
        if (!open) {
            waiting.clear();
            dropped = 0;
        }
    }

    public synchronized void add(String message) {
        if (!open || message == null) {
            return;
        }
        for (String line : message.split("\\R")) {
            if (waiting.size() >= MAX_WAITING) {
                dropped++;
            } else {
                waiting.add(clean(line));
            }
        }
    }

    /** Takes up to {@code max} lines, oldest first, then a note if any had to be skipped. */
    public synchronized List<String> take(int max) {
        List<String> out = new ArrayList<>();
        while (out.size() < max && !waiting.isEmpty()) {
            out.add(waiting.poll());
        }
        if (waiting.isEmpty() && dropped > 0) {
            out.add("... " + dropped + " more lines, see the server log");
            dropped = 0;
        }
        return out;
    }

    /** Plain text: no terminal or Minecraft colour codes, and not endlessly long. */
    static String clean(String line) {
        String text = COLOR.matcher(ANSI.matcher(line).replaceAll("")).replaceAll("");
        text = CONTROL.matcher(text.replace("\t", "    ")).replaceAll("");
        return text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) + "..." : text;
    }
}
