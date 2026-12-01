package io.github.abdullahwajahat.fileeditor.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import io.github.abdullahwajahat.fileeditor.config.EditorConfig.AfterSave;
import io.github.abdullahwajahat.fileeditor.files.Glob;
import java.util.List;
import org.junit.jupiter.api.Test;

class EditorConfigTest {
    @Test
    void afterSaveUsesFirstMatchingRule() {
        EditorConfig config = config(List.of(), List.of(
                new AfterSave(new Glob(List.of("plugins/Essentials/**")), "essentials reload"),
                new AfterSave(new Glob(List.of("plugins/Skript/scripts/**")), "sk reload {name}"),
                new AfterSave(new Glob(List.of("plugins/**")), "say saved {file}")));
        assertEquals("essentials reload", config.afterSaveCommand("plugins/Essentials/config.yml"));
        assertEquals("sk reload shop", config.afterSaveCommand("plugins/Skript/scripts/shop.sk"));
        assertEquals("say saved plugins/Foo/a.yml", config.afterSaveCommand("plugins/Foo/a.yml"));
        assertNull(config.afterSaveCommand("server.properties"));
        for (String sneaky : List.of("plugins/Skript/scripts/a b.sk", "plugins/Skript/scripts/a;op me.sk", "plugins/a\nb")) {
            assertNull(config.afterSaveCommand(sneaky));
        }
    }

    @Test
    void onlyListedPlayersAreAllowed() {
        UUID listed = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        EditorConfig config = config(List.of(listed.toString(), "trustedname"), List.of());
        assertTrue(config.isAllowed(listed, "SomeName"));
        assertTrue(config.isAllowed(UUID.randomUUID(), "TrustedName"));
        assertFalse(config.isAllowed(UUID.randomUUID(), "Stranger"));
        assertFalse(config(List.of(), List.of()).isAllowed(listed, "Anyone"));
    }

    private static EditorConfig config(List<String> allowed, List<AfterSave> afterSave) {
        return new EditorConfig(allowed, ".", 1024, List.of(), List.of(), true, 14, 16, 2, 100, true, 80,
                2.5, 0.4f, 400, true, 4.0, afterSave);
    }
}
