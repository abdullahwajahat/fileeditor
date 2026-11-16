package io.github.abdullahwajahat.fileeditor.session;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class LineToolsTest {
    @Test
    void detectsIndentStyle() {
        assertEquals("  ", LineTools.indentUnit(List.of("a:", "  b: 1", "    c: 2"), 4));
        assertEquals("    ", LineTools.indentUnit(List.of("on join:", "    send \"hi\""), 2));
        assertEquals("\t", LineTools.indentUnit(List.of("on join:", "\tsend \"hi\""), 2));
        assertEquals("    ", LineTools.indentUnit(List.of("flat", "file"), 4));
    }

    @Test
    void indentsAndOutdents() {
        List<String> lines = List.of("a: 1", "", "  b: 2");
        assertEquals(List.of("  a: 1", "", "    b: 2"), LineTools.indent(lines, "  "));
        assertEquals(List.of("a: 1", "", "b: 2"), LineTools.outdent(lines, "  "));
        assertEquals(List.of("x", "y"), LineTools.outdent(List.of("\tx", "    y"), "\t"));
        assertEquals(List.of("z"), LineTools.outdent(List.of(" z"), "    "));
    }
}
