package io.github.abdullahwajahat.fileeditor.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class FontWidthTest {
    @Test
    void wrappingLosesNothingAndAlwaysFits() {
        for (String text : List.of("", "short", "some words that need more than one row to fit",
                "nospacesatallinthisverylongwordthatmustbecut", "   leading and   double  spaces   ",
                "mixed averyveryverylongwordinthemiddle of it", "emoji 😀😀😀😀 end")) {
            for (int width : new int[] {8, 30, 60, 400}) {
                List<String> parts = FontWidth.wrap(text, width);
                assertEquals(text, String.join("", parts), text);
                for (String part : parts) {
                    assertTrue(FontWidth.width(part) <= width, part);
                }
            }
        }
    }

    @Test
    void breaksAfterSpacesWhenItCan() {
        assertEquals(List.of("aaa ", "bbb"), FontWidth.wrap("aaa bbb", FontWidth.width("aaa bb")));
        assertEquals(List.of("aaa bbb"), FontWidth.wrap("aaa bbb", FontWidth.width("aaa bbb")));
    }

    @Test
    void neverLoopsForeverOnACharacterWiderThanTheRow() {
        assertEquals(List.of("a", "b"), FontWidth.wrap("ab", 1));
    }
}
