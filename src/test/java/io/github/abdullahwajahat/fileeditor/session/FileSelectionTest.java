package io.github.abdullahwajahat.fileeditor.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class FileSelectionTest {
    private static final List<Path> ORDER =
            List.of(Path.of("a"), Path.of("b"), Path.of("c"), Path.of("d"), Path.of("e"));
    private final FileSelection selection = new FileSelection();

    private String selected() {
        StringBuilder sb = new StringBuilder();
        for (Path p : ORDER) {
            if (selection.contains(p)) {
                sb.append(p);
            }
        }
        assertEquals(sb.length(), selection.size());
        return sb.toString();
    }

    @Test
    void shiftClickSelectsBothEndsAndEverythingBetween() {
        selection.select(Path.of("b"));
        selection.extendTo(Path.of("d"), ORDER);
        assertEquals("bcd", selected());
    }

    @Test
    void theFirstClickedFileStaysTheAnchor() {
        selection.select(Path.of("c"));
        selection.extendTo(Path.of("e"), ORDER);
        assertEquals("cde", selected());
        selection.extendTo(Path.of("a"), ORDER);
        assertEquals("abc", selected());
        selection.extendTo(Path.of("c"), ORDER);
        assertTrue(selection.isOnly(Path.of("c")));
    }

    @Test
    void plainClickReplacesTheRangeAndMovesTheAnchor() {
        selection.select(Path.of("a"));
        selection.extendTo(Path.of("e"), ORDER);
        assertFalse(selection.isOnly(Path.of("b")));
        selection.select(Path.of("b"));
        assertTrue(selection.isOnly(Path.of("b")));
        selection.extendTo(Path.of("c"), ORDER);
        assertEquals("bc", selected());
    }

    @Test
    void shiftClickWithoutAnAnchorSelectsOneFile() {
        selection.extendTo(Path.of("c"), ORDER);
        assertTrue(selection.isOnly(Path.of("c")));
        selection.extendTo(Path.of("d"), ORDER);
        assertEquals("cd", selected());
    }

    @Test
    void entriesThatDisappearAreForgotten() {
        selection.select(Path.of("a"));
        selection.extendTo(Path.of("c"), ORDER);
        selection.retain(ORDER.subList(1, 5));
        assertEquals("bc", selected());
        selection.extendTo(Path.of("e"), ORDER.subList(1, 5));
        assertTrue(selection.isOnly(Path.of("e")));
    }
}
