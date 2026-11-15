package io.github.abdullahwajahat.fileeditor.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class SyntaxTest {
    private static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    /** Colour of the child component whose text is exactly {@code part}. */
    private static TextColor colorOf(Component c, String part) {
        for (Component child : c.children()) {
            if (child instanceof TextComponent t && t.content().equals(part)) {
                return t.color();
            }
        }
        return null;
    }

    @Test
    void neverChangesTheText() {
        String[] lines = {"  key: value # note", "- item", "# comment", "url: http://x.y:80/z", "",
                "  \"a\": [1, true, \"s\"],", "motd=Hello: world", "[section]", "weird \"quote: x"};
        for (Syntax.Kind kind : Syntax.Kind.values()) {
            for (String line : lines) {
                assertEquals(line, plain(Syntax.highlight(line, kind)), kind + ": " + line);
            }
        }
    }

    @Test
    void coloursYamlParts() {
        Component c = Syntax.highlight("  port: 25565 # default", Syntax.Kind.YAML);
        assertEquals(NamedTextColor.AQUA, colorOf(c, "port"));
        assertEquals(NamedTextColor.GOLD, colorOf(c, " 25565 "));
        assertEquals(NamedTextColor.GRAY, colorOf(c, "# default"));
        assertEquals(NamedTextColor.GRAY, colorOf(Syntax.highlight("# hi", Syntax.Kind.YAML), "# hi"));
    }

    @Test
    void urlIsNotSplitAsKey() {
        Component c = Syntax.highlight("http://example.com", Syntax.Kind.YAML);
        assertEquals(NamedTextColor.WHITE, colorOf(c, "http://example.com"));
    }

    @Test
    void picksKindFromExtension() {
        assertEquals(Syntax.Kind.YAML, Syntax.kindOf("config.YML"));
        assertEquals(Syntax.Kind.PROPERTIES, Syntax.kindOf("server.properties"));
        assertEquals(Syntax.Kind.JSON, Syntax.kindOf("ops.json"));
        assertEquals(Syntax.Kind.PLAIN, Syntax.kindOf("notes.txt"));
    }
}
