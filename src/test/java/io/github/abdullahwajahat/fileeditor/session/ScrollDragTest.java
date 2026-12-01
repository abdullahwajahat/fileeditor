package io.github.abdullahwajahat.fileeditor.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.abdullahwajahat.fileeditor.ui.ScrollBar;
import org.junit.jupiter.api.Test;

class ScrollDragTest {
    /** 16 rows of 64, thumb 4 rows tall at row 6. */
    private static final ScrollBar BAR = new ScrollBar(16, 64, 24);
    private static final boolean RIGHT = true;
    private static final boolean LEFT = false;

    private final ScrollDrag drag = new ScrollDrag();

    private void ticks(int count) {
        for (int i = 0; i < count; i++) {
            drag.tick();
        }
    }

    @Test
    void otherClicksAreLeftAlone() {
        assertFalse(drag.press(LEFT, null, 0));
        assertFalse(drag.press(RIGHT, null, 0));
        assertFalse(drag.active());
    }

    @Test
    void holdingTheRightButtonDragsUntilItIsLetGo() {
        assertTrue(drag.press(RIGHT, BAR, 7));
        for (int i = 0; i < 50; i++) {
            ticks(4);
            assertTrue(drag.press(RIGHT, null, 0));
            assertTrue(drag.held());
        }
        ticks(ScrollDrag.HOLD_TIMEOUT);
        assertTrue(drag.active());
        ticks(1);
        assertFalse(drag.active());
    }

    @Test
    void theRestOfAHoldNeverClicksWhatIsUnderTheCursor() {
        drag.press(RIGHT, BAR, 7);
        ticks(ScrollDrag.HOLD_TIMEOUT + 2);
        assertFalse(drag.active());
        for (int i = 0; i < 10; i++) {
            assertTrue(drag.press(RIGHT, null, 0));
            assertFalse(drag.active());
            ticks(4);
        }
        ticks(ScrollDrag.AFTER_HOLD);
        assertFalse(drag.press(RIGHT, null, 0));
        drag.press(RIGHT, BAR, 7);
        drag.stop();
        assertTrue(drag.press(RIGHT, null, 0));
    }

    @Test
    void leftClickGrabsAndTheNextOneLetsGo() {
        assertTrue(drag.press(LEFT, BAR, 7));
        assertTrue(drag.press(LEFT, BAR, 7));
        assertTrue(drag.active());
        ticks(200);
        assertTrue(drag.active());
        assertTrue(drag.press(LEFT, null, 0));
        assertFalse(drag.active());
        assertTrue(drag.press(LEFT, BAR, 7));
        assertFalse(drag.active());
        ticks(5);
        assertFalse(drag.press(LEFT, null, 0));
    }

    @Test
    void rightClickAlsoLetsGoOfAGrab() {
        drag.press(LEFT, BAR, 7);
        ticks(10);
        assertTrue(drag.press(RIGHT, BAR, 7));
        assertFalse(drag.active());
        ticks(4);
        assertTrue(drag.press(RIGHT, BAR, 7));
        assertFalse(drag.active());
    }

    @Test
    void strayLeftEventsDoNotEndAHold() {
        drag.press(RIGHT, BAR, 7);
        assertTrue(drag.press(LEFT, BAR, 7));
        assertTrue(drag.held());
    }

    @Test
    void theThumbFollowsTheCursorFromWhereItWasGrabbed() {
        drag.press(LEFT, BAR, 7.5);
        assertEquals(24, drag.scrollFor(BAR, 7.5));
        assertEquals(28, drag.scrollFor(BAR, 8.5));
        assertEquals(0, drag.scrollFor(BAR, -3));
        assertEquals(48, drag.scrollFor(BAR, 40));
    }

    @Test
    void clickingBesideTheThumbBringsItToTheCursor() {
        drag.press(LEFT, BAR, 14);
        assertEquals(48, drag.scrollFor(BAR, 14));
        ScrollDrag up = new ScrollDrag();
        up.press(LEFT, BAR, 3);
        assertEquals(4, up.scrollFor(BAR, 3));
    }
}
