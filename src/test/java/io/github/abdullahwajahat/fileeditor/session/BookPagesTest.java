package io.github.abdullahwajahat.fileeditor.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BookPagesTest {
    @Test
    void roundTripKeepsIndentationAndBlankLines() {
        List<String> lines = List.of("root:", "  child: 1", "", "    deep:  two  spaces", "  - item");
        BookPages.Packed packed = BookPages.pack(lines, 100);
        assertEquals(lines.size(), packed.lineCount());
        assertEquals(lines, BookPages.unpack(packed.pages()));
    }

    @Test
    void splitsIntoPagesOnLineBoundaries() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            lines.add("key" + i + ": value " + i);
        }
        BookPages.Packed packed = BookPages.pack(lines, 100);
        assertEquals(60, packed.lineCount());
        assertTrue(packed.pages().size() > 1);
        for (String page : packed.pages()) {
            assertTrue(page.length() <= BookPages.MAX_PAGE_CHARS);
            assertTrue(page.split("\n", -1).length <= 13);
        }
        assertEquals(lines, BookPages.unpack(packed.pages()));
    }

    @Test
    void respectsMaxLinesAndOverlongLines() {
        List<String> lines = List.of("a", "b", "c", "d");
        assertEquals(2, BookPages.pack(lines, 2).lineCount());
        List<String> withLong = List.of("a", "x".repeat(2000), "c");
        BookPages.Packed packed = BookPages.pack(withLong, 100);
        assertEquals(1, packed.lineCount());
        assertEquals(0, BookPages.pack(List.of("x".repeat(2000)), 100).lineCount());
    }

    @Test
    void userAddedLineBreaksBecomeNewLines() {
        assertEquals(List.of("a", "new", "b", "c"), BookPages.unpack(List.of("a\nnew\nb", "c")));
        assertEquals(List.of("a", "b"), BookPages.unpack(List.of("a\r\nb")));
    }
}
