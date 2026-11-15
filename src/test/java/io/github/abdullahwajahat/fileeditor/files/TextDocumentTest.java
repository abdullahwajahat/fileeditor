package io.github.abdullahwajahat.fileeditor.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class TextDocumentTest {
    private static TextDocument parse(String content) {
        return TextDocument.parse(Path.of("x"), "x", content, false, 0, content.length(), 10);
    }

    @Test
    void roundTripsLineEndingsAndBom() {
        for (String content : new String[] {"", "\n", "a", "a\n", "a\r\nb\r\n", "a\n\nb", "﻿key: v\n"}) {
            assertEquals(content, parse(content).serialize(), () -> "content " + content.replace("\n", "\\n"));
        }
    }

    @Test
    void editsAndUndo() {
        TextDocument doc = parse("a\nb\nc\n");
        assertFalse(doc.dirty());
        doc.setLine(1, "B");
        doc.insertLine(3, "d");
        doc.removeLine(0);
        assertEquals("B\nc\nd\n", doc.serialize());
        assertTrue(doc.dirty());
        doc.undo();
        doc.undo();
        doc.undo();
        assertEquals("a\nb\nc\n", doc.serialize());
        assertFalse(doc.dirty());
        assertFalse(doc.canUndo());
    }

    @Test
    void replaceLinesIsOneUndoStep() {
        TextDocument doc = parse("a\nb\nc\nd\n");
        doc.replaceLines(1, 2, java.util.List.of("x", "y", "z"));
        assertEquals("a\nx\ny\nz\nd\n", doc.serialize());
        doc.undo();
        assertEquals("a\nb\nc\nd\n", doc.serialize());
        doc.replaceLines(0, 4, java.util.List.of());
        assertEquals(1, doc.lineCount());
    }

    @Test
    void deletingTheLastLineLeavesOneEmptyLine() {
        TextDocument doc = parse("only\n");
        doc.removeLine(0);
        assertEquals(1, doc.lineCount());
        assertEquals("", doc.line(0));
    }

    @Test
    void undoHistoryIsCapped() {
        TextDocument doc = TextDocument.parse(Path.of("x"), "x", "0\n", false, 0, 2, 3);
        for (int i = 1; i <= 5; i++) {
            doc.setLine(0, String.valueOf(i));
        }
        int undone = 0;
        while (doc.undo()) {
            undone++;
        }
        assertEquals(3, undone);
        assertEquals("2", doc.line(0));
    }
}
