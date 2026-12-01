package io.github.abdullahwajahat.fileeditor.files;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/**
 * An open text file: its lines plus what is needed to write it back the way it was (encoding, line separator,
 * final newline, byte order mark).
 */
public final class TextDocument {
    static final int MAX_LINES = 50_000;
    private static final long MAX_CHARS = 4_000_000;

    /** The text would get so big that it could take the server down. */
    public static final class TooBig extends RuntimeException {
        private static final long serialVersionUID = 1L;

        TooBig() {
            super("That would make the file too big.");
        }
    }

    private final Path path;
    private final String relativePath;
    private final boolean readOnly;
    private final Charset charset;
    private final String separator;
    private final boolean trailingNewline;
    private final boolean bom;
    private final int historyLimit;

    private final List<String> lines;
    private List<String> savedLines;
    private final Deque<List<String>> history = new ArrayDeque<>();
    private final Deque<List<String>> redo = new ArrayDeque<>();

    private boolean existsOnDisk;
    private long diskModified;
    private long diskSize;

    private TextDocument(Path path, String relativePath, boolean readOnly, Charset charset, String separator,
            boolean trailingNewline, boolean bom, List<String> lines, boolean existsOnDisk,
            long diskModified, long diskSize, int historyLimit) {
        this.path = path;
        this.relativePath = relativePath;
        this.readOnly = readOnly;
        this.charset = charset;
        this.separator = separator;
        this.trailingNewline = trailingNewline;
        this.bom = bom;
        this.lines = lines;
        this.savedLines = List.copyOf(lines);
        this.existsOnDisk = existsOnDisk;
        this.diskModified = diskModified;
        this.diskSize = diskSize;
        this.historyLimit = historyLimit;
    }

    public static TextDocument parse(Path path, String relativePath, String content, boolean readOnly,
            long diskModified, long diskSize, int historyLimit) {
        return parse(path, relativePath, content, StandardCharsets.UTF_8, readOnly, diskModified, diskSize,
                historyLimit);
    }

    public static TextDocument parse(Path path, String relativePath, String content, Charset charset,
            boolean readOnly, long diskModified, long diskSize, int historyLimit) {
        boolean bom = content.startsWith("﻿");
        if (bom) {
            content = content.substring(1);
        }
        String separator = content.contains("\r\n") ? "\r\n" : "\n";
        String text = content.replace("\r\n", "\n");
        boolean trailing = text.endsWith("\n");
        if (trailing) {
            text = text.substring(0, text.length() - 1);
        }
        List<String> lines = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
        return new TextDocument(path, relativePath, readOnly, charset, separator, trailing, bom, lines,
                true, diskModified, diskSize, historyLimit);
    }

    public static TextDocument blank(Path path, String relativePath, List<String> initial, int historyLimit) {
        List<String> lines = new ArrayList<>(initial);
        if (lines.isEmpty()) {
            lines.add("");
        }
        return new TextDocument(path, relativePath, false, StandardCharsets.UTF_8, "\n", true, false, lines,
                false, 0L, 0L, historyLimit);
    }

    public static TextDocument blank(Path path, String relativePath, int historyLimit) {
        return blank(path, relativePath, List.of(""), historyLimit);
    }

    public String serialize() {
        String body = String.join(separator, lines) + (trailingNewline ? separator : "");
        return bom ? "﻿" + body : body;
    }

    public Path path() {
        return path;
    }

    public String relativePath() {
        return relativePath;
    }

    public boolean readOnly() {
        return readOnly;
    }

    public Charset charset() {
        return charset;
    }

    public int lineCount() {
        return lines.size();
    }

    public String line(int index) {
        return lines.get(index);
    }

    public List<String> lines(int start, int count) {
        return List.copyOf(lines.subList(start, Math.min(lines.size(), start + count)));
    }

    public List<String> allLines() {
        return List.copyOf(lines);
    }

    public boolean dirty() {
        return !existsOnDisk || !lines.equals(savedLines);
    }

    public boolean existsOnDisk() {
        return existsOnDisk;
    }

    public long diskModified() {
        return diskModified;
    }

    public long diskSize() {
        return diskSize;
    }

    public void setLine(int index, String text) {
        checkFits(List.of(text));
        snapshot();
        lines.set(index, text);
    }

    public void insertLine(int index, String text) {
        checkFits(List.of(text));
        snapshot();
        lines.add(index, text);
    }

    public void removeLine(int index) {
        snapshot();
        lines.remove(index);
        if (lines.isEmpty()) {
            lines.add("");
        }
    }

    public void replaceLines(int start, int count, List<String> replacement) {
        checkFits(replacement);
        snapshot();
        lines.subList(start, start + count).clear();
        lines.addAll(start, replacement);
        if (lines.isEmpty()) {
            lines.add("");
        }
    }

    private void checkFits(List<String> added) {
        long chars = 0;
        for (String line : lines) {
            chars += line.length() + 1;
        }
        for (String line : added) {
            chars += line.length() + 1;
        }
        if (lines.size() + (long) added.size() > 2L * MAX_LINES || chars > 2 * MAX_CHARS) {
            throw new TooBig();
        }
    }

    public boolean canUndo() {
        return !history.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public boolean undo() {
        List<String> previous = history.pollLast();
        if (previous == null) {
            return false;
        }
        redo.addLast(List.copyOf(lines));
        restore(previous);
        return true;
    }

    public boolean redo() {
        List<String> next = redo.pollLast();
        if (next == null) {
            return false;
        }
        history.addLast(List.copyOf(lines));
        restore(next);
        return true;
    }

    public void markSaved(long modified, long size) {
        savedLines = List.copyOf(lines);
        existsOnDisk = true;
        diskModified = modified;
        diskSize = size;
    }

    public int savedLineCount() {
        return savedLines.size();
    }

    private void restore(List<String> snapshot) {
        lines.clear();
        lines.addAll(snapshot);
    }

    private void snapshot() {
        history.addLast(List.copyOf(lines));
        while (history.size() > historyLimit) {
            history.removeFirst();
        }
        redo.clear();
    }
}
