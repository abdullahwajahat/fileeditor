package io.github.abdullahwajahat.fileeditor.files;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/**
 * An open text file: its lines plus what is needed to write it back the way it
 * was (line separator, final newline, byte order mark).
 */
public final class TextDocument {
    private final Path path;
    private final String relativePath;
    private final boolean readOnly;
    private final String separator;
    private final boolean trailingNewline;
    private final boolean bom;
    private final int historyLimit;

    private final List<String> lines;
    private List<String> savedLines;
    private final Deque<List<String>> history = new ArrayDeque<>();

    private boolean existsOnDisk;
    private long diskModified;
    private long diskSize;

    private TextDocument(Path path, String relativePath, boolean readOnly, String separator,
            boolean trailingNewline, boolean bom, List<String> lines, boolean existsOnDisk,
            long diskModified, long diskSize, int historyLimit) {
        this.path = path;
        this.relativePath = relativePath;
        this.readOnly = readOnly;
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

    /** Splits file text into lines, remembering its line separator and final newline. */
    public static TextDocument parse(Path path, String relativePath, String content, boolean readOnly,
            long diskModified, long diskSize, int historyLimit) {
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
        return new TextDocument(path, relativePath, readOnly, separator, trailing, bom, lines,
                true, diskModified, diskSize, historyLimit);
    }

    /** A file that does not exist yet; it is created on the first save. */
    public static TextDocument blank(Path path, String relativePath, int historyLimit) {
        List<String> lines = new ArrayList<>();
        lines.add("");
        return new TextDocument(path, relativePath, false, "\n", true, false, lines, false, 0L, 0L,
                historyLimit);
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

    public int lineCount() {
        return lines.size();
    }

    public String line(int index) {
        return lines.get(index);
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
        snapshot();
        lines.set(index, text);
    }

    public void insertLine(int index, String text) {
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

    /** Replaces {@code count} lines starting at {@code start} with {@code replacement}, as one undo step. */
    public void replaceLines(int start, int count, List<String> replacement) {
        snapshot();
        lines.subList(start, start + count).clear();
        lines.addAll(start, replacement);
        if (lines.isEmpty()) {
            lines.add("");
        }
    }

    public List<String> lines(int start, int count) {
        return List.copyOf(lines.subList(start, Math.min(lines.size(), start + count)));
    }

    public boolean canUndo() {
        return !history.isEmpty();
    }

    public boolean undo() {
        List<String> previous = history.pollLast();
        if (previous == null) {
            return false;
        }
        lines.clear();
        lines.addAll(previous);
        return true;
    }

    /** Called after the file was written. */
    public void markSaved(long modified, long size) {
        savedLines = List.copyOf(lines);
        existsOnDisk = true;
        diskModified = modified;
        diskSize = size;
    }

    public int savedLineCount() {
        return savedLines.size();
    }

    private void snapshot() {
        history.addLast(List.copyOf(lines));
        while (history.size() > historyLimit) {
            history.removeFirst();
        }
    }
}
