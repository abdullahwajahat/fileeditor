package io.github.abdullahwajahat.fileeditor.files;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class GlobTest {
    @Test
    void doubleStarMatchesAnyDepth() {
        Glob jars = new Glob(List.of("**/*.jar"));
        assertTrue(jars.matches("paper.jar", false));
        assertTrue(jars.matches("plugins/Foo.jar", false));
        assertTrue(jars.matches("plugins/a/b/Foo.JAR", false));
        assertFalse(jars.matches("plugins/Foo.jar.yml", false));
    }

    @Test
    void folderPatternAlsoHidesTheFolder() {
        Glob libs = new Glob(List.of("libraries/**"));
        assertTrue(libs.matches("libraries", true));
        assertTrue(libs.matches("libraries/com/x.jar", false));
        assertFalse(libs.matches("libraries", false));
        assertFalse(libs.matches("plugins/libraries.yml", false));
    }

    @Test
    void singleStarStaysInOneFolder() {
        Glob glob = new Glob(List.of("logs/*.log"));
        assertTrue(glob.matches("logs/latest.log", false));
        assertFalse(glob.matches("logs/old/a.log", false));
    }

    @Test
    void regexCharactersAreLiteral() {
        Glob glob = new Glob(List.of("a+b(1).txt"));
        assertTrue(glob.matches("a+b(1).txt", false));
        assertFalse(glob.matches("aab1.txt", false));
    }
}
