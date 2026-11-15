package io.github.abdullahwajahat.fileeditor.session;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LineInputTest {
    @Test
    void keepsOriginalIndentation() {
        assertEquals("    port: 25566", LineInput.apply("    port: 25565", "port: 25566", true));
        assertEquals("\tx", LineInput.apply("\told", " x ", true));
        assertEquals("port: 1", LineInput.apply("    port: 0", "port: 1", false));
    }

    @Test
    void caretSetsIndentation() {
        assertEquals("  a: b", LineInput.apply("        old", "^2 a: b", true));
        assertEquals("a: b", LineInput.apply("    old", "^ a: b", true));
        assertEquals("", LineInput.apply("    old", "^", true));
        assertEquals("    ", LineInput.apply("", "^4", true));
    }

    @Test
    void caretInsideTextIsNormal() {
        assertEquals("  x^2", LineInput.apply("  old", "x^2", true));
        assertEquals("  ^abc", LineInput.apply("  old", "^abc", true));
    }
}
