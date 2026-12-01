package io.github.abdullahwajahat.fileeditor.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScrollBarTest {
    @Test
    void onlyNeededWhenSomethingIsHidden() {
        assertFalse(new ScrollBar(16, 0, 0).needed());
        assertFalse(new ScrollBar(16, 16, 0).needed());
        assertTrue(new ScrollBar(16, 17, 0).needed());
    }

    @Test
    void theThumbStaysOnTheBarAndReachesBothEnds() {
        for (int rows : new int[] {1, 4, 15, 16, 40}) {
            for (int items : new int[] {0, 1, rows, rows + 1, rows * 2, rows * 3 + 1, 100, 1000, 100_000}) {
                ScrollBar start = new ScrollBar(rows, items, 0);
                int last = -1;
                for (int scroll = 0; scroll <= start.maxScroll(); scroll += Math.max(1, start.maxScroll() / 200)) {
                    ScrollBar bar = new ScrollBar(rows, items, scroll);
                    assertTrue(bar.thumbRows() >= 1 && bar.thumbTop() >= 0, bar.toString());
                    assertTrue(bar.thumbTop() + bar.thumbRows() <= rows, bar.toString());
                    assertTrue(bar.thumbTop() >= last, bar.toString());
                    last = bar.thumbTop();
                }
                assertEquals(0, start.thumbTop());
                ScrollBar end = new ScrollBar(rows, items, start.maxScroll());
                if (end.needed()) {
                    assertEquals(rows, end.thumbTop() + end.thumbRows(), end.toString());
                }
            }
        }
    }

    @Test
    void draggingCoversEverythingAndNothingMore() {
        ScrollBar bar = new ScrollBar(16, 100, 30);
        assertEquals(0, bar.scrollFor(0));
        assertEquals(0, bar.scrollFor(-50));
        assertEquals(84, bar.scrollFor(16 - bar.thumbRows()));
        assertEquals(84, bar.scrollFor(1000));
        int last = -1;
        for (double top = 0; top <= 16; top += 0.05) {
            assertTrue(bar.scrollFor(top) >= last);
            last = bar.scrollFor(top);
        }
        assertEquals(0, new ScrollBar(16, 5, 0).scrollFor(8));
        assertEquals(1, new ScrollBar(1, 2, 0).maxScroll());
    }

    @Test
    void knowsWhatIsOnTheThumb() {
        ScrollBar bar = new ScrollBar(16, 64, 24);
        assertEquals(4, bar.thumbRows());
        assertEquals(6, bar.thumbTop());
        assertFalse(bar.onThumb(5.9));
        assertTrue(bar.onThumb(6) && bar.onThumb(9.99));
        assertFalse(bar.onThumb(10));
    }
}
