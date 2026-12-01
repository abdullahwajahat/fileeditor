package io.github.abdullahwajahat.fileeditor.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ConsoleFeedTest {
    private static ConsoleFeed open() {
        ConsoleFeed feed = new ConsoleFeed();
        feed.setOpen(true);
        return feed;
    }

    @Test
    void keepsNothingWhileNobodyWatches() {
        ConsoleFeed feed = new ConsoleFeed();
        feed.add("before");
        feed.setOpen(true);
        feed.add("during");
        feed.setOpen(false);
        feed.add("after");
        feed.setOpen(true);
        assertEquals(List.of(), feed.take(10));
    }

    @Test
    void givesLinesInOrderAFewAtATime() {
        ConsoleFeed feed = open();
        feed.add("a\nb\r\nc");
        feed.add("d");
        assertEquals(List.of("a", "b", "c"), feed.take(3));
        assertEquals(List.of("d"), feed.take(3));
        assertEquals(List.of(), feed.take(3));
    }

    @Test
    void aFloodIsCutOffAndReported() {
        ConsoleFeed feed = open();
        for (int i = 0; i < ConsoleFeed.MAX_WAITING + 7; i++) {
            feed.add("line " + i);
        }
        List<String> all = feed.take(1000);
        assertEquals(ConsoleFeed.MAX_WAITING + 1, all.size());
        assertTrue(all.get(all.size() - 1).contains("7 more lines"));
        assertEquals(List.of(), feed.take(10));
    }

    @Test
    void removesColoursAndControlCharacters() {
        String esc = String.valueOf((char) 27);
        String section = String.valueOf((char) 0xA7);
        assertEquals("red and gold", ConsoleFeed.clean(esc + "[0;31mred" + esc + "[m and " + section + "6gold"));
        assertEquals("a    b", ConsoleFeed.clean("a\tb" + (char) 7));
        assertEquals(ConsoleFeed.MAX_LENGTH + 3, ConsoleFeed.clean("x".repeat(5000)).length());
    }
}
