package io.github.abdullahwajahat.fileeditor.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.abdullahwajahat.fileeditor.config.EditorConfig.AfterSave;
import io.github.abdullahwajahat.fileeditor.files.Glob;
import java.util.List;
import org.junit.jupiter.api.Test;

class EditorConfigTest {
    @Test
    void afterSaveUsesFirstMatchingRule() {
        EditorConfig config = new EditorConfig(".", 1024, List.of(), List.of(), true, 14, 16, 2, 100, true, 80,
                2.5, 0.4f, 400, true, 4.0, List.of(
                        new AfterSave(new Glob(List.of("plugins/Essentials/**")), "essentials reload"),
                        new AfterSave(new Glob(List.of("plugins/**")), "say saved {file}")));
        assertEquals("essentials reload", config.afterSaveCommand("plugins/Essentials/config.yml"));
        assertEquals("say saved plugins/Foo/a.yml", config.afterSaveCommand("plugins/Foo/a.yml"));
        assertNull(config.afterSaveCommand("server.properties"));
    }
}
