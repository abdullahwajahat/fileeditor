package io.github.abdullahwajahat.fileeditor.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TemplatesTest {
    private static Templates.Template find(String extension) {
        return Templates.ALL.stream().filter(t -> t.extension().equals(extension)).findFirst().orElseThrow();
    }

    @Test
    void addsTheExtensionOnlyWhenMissing() {
        Templates.Template skript = find(".sk");
        assertEquals("shop.sk", skript.fileName("shop"));
        assertEquals("shop.sk", skript.fileName("shop.sk"));
        assertEquals("shop.txt", skript.fileName("shop.txt"));
        assertEquals("notes", find("").fileName("notes"));
    }

    @Test
    void fillsInTheName() {
        assertTrue(find(".sk").linesFor("shop.sk").contains("command /shop:"));
        assertEquals("# rewards", find(".yml").linesFor("rewards.yml").get(0));
    }
}
