package io.github.abdullahwajahat.fileeditor.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ConsoleLogTest {
    private static List<String> texts(List<ConsoleLog.Line> lines) {
        return lines.stream().map(ConsoleLog.Line::text).toList();
    }

    @Test
    void readersGetOnlyWhatTheyHaveNotSeen() {
        ConsoleLog log = new ConsoleLog();
        log.add(ConsoleLog.Level.INFO, "a\nb\r\nc");
        List<ConsoleLog.Line> first = log.since(0);
        assertEquals(List.of("a", "b", "c"), texts(first));
        long seen = first.get(2).number();
        assertEquals(List.of(), log.since(seen));
        log.add(ConsoleLog.Level.WARN, "d");
        assertEquals(List.of("d"), texts(log.since(seen)));
        assertEquals(ConsoleLog.Level.WARN, log.since(seen).get(0).level());
        assertEquals(4, log.since(0).size());
    }

    @Test
    void keepsOnlyTheNewestLines() {
        ConsoleLog log = new ConsoleLog();
        for (int i = 1; i <= ConsoleLog.MAX_LINES + 50; i++) {
            log.add(ConsoleLog.Level.INFO, "line " + i);
        }
        List<ConsoleLog.Line> all = log.since(0);
        assertEquals(ConsoleLog.MAX_LINES, all.size());
        assertEquals("line 51", all.get(0).text());
        assertEquals("line " + (ConsoleLog.MAX_LINES + 50), all.get(all.size() - 1).text());
        log.add(ConsoleLog.Level.INFO, "x\n".repeat(5000));
        assertEquals(ConsoleLog.MAX_LINES, log.since(0).size());
    }

    @Test
    void removesColoursAndControlCharacters() {
        String esc = String.valueOf((char) 27);
        String section = String.valueOf((char) 0xA7);
        assertEquals("red and gold", ConsoleLog.clean(esc + "[0;31mred" + esc + "[m and " + section + "6gold"));
        assertEquals("a    b", ConsoleLog.clean("a\tb" + (char) 7));
        assertTrue(ConsoleLog.clean("x".repeat(100_000)).length() <= ConsoleLog.MAX_LENGTH + 3);
    }
}
