package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.ui.ScrollBar;

/**
 * Dragging the scroll bar. While the right button is held, the client repeats the
 * click every 4 ticks, so the drag lasts until the clicks stop. The client never
 * says when the left button is released, so a left click grabs the thumb and the
 * next one lets go.
 */
final class ScrollDrag {
    /** Held clicks come every 4 ticks; twice that allows for one being late. */
    static final int HOLD_TIMEOUT = 8;
    /** After a held drag, clicks this soon are the same hold, not a new click. */
    static final int AFTER_HOLD = 5;
    /** One left click can reach the server as more than one event. */
    private static final int SAME_CLICK = 2;

    private enum Mode { NONE, HELD, GRABBED }

    private Mode mode = Mode.NONE;
    private double grabbedAt;
    private int now;
    private int lastHold;
    private int lastLeft = -100;
    private int ignoreRightUntil = -100;

    boolean active() {
        return mode != Mode.NONE;
    }

    boolean held() {
        return mode == Mode.HELD;
    }

    /**
     * Handles a click. Returns false if it has nothing to do with the bar.
     *
     * @param bar null unless the click is on a scroll bar
     * @param row where on the bar, in rows from its top
     */
    boolean press(boolean right, ScrollBar bar, double row) {
        if (mode == Mode.HELD) {
            if (right) {
                lastHold = now;
            }
            return true;
        }
        if (right ? now <= ignoreRightUntil : now - lastLeft <= SAME_CLICK) {
            if (right) {
                ignoreRightUntil = now + AFTER_HOLD;
            }
            return true;
        }
        if (mode == Mode.GRABBED) {
            mode = Mode.NONE;
            if (right) {
                ignoreRightUntil = now + AFTER_HOLD;
            } else {
                lastLeft = now;
            }
            return true;
        }
        if (bar == null) {
            return false;
        }
        // Beside the thumb, the thumb's middle jumps to the cursor.
        grabbedAt = bar.onThumb(row) ? row - bar.thumbTop() : bar.thumbRows() / 2.0;
        if (right) {
            mode = Mode.HELD;
            lastHold = now;
        } else {
            mode = Mode.GRABBED;
            lastLeft = now;
        }
        return true;
    }

    /** Call every tick. */
    void tick() {
        now++;
        if (mode == Mode.HELD && now - lastHold > HOLD_TIMEOUT) {
            stop();
        }
    }

    /** What to scroll to with the cursor at {@code row}. */
    int scrollFor(ScrollBar bar, double row) {
        return bar.scrollFor(row - grabbedAt);
    }

    void stop() {
        if (mode == Mode.HELD) {
            ignoreRightUntil = now + AFTER_HOLD;
        }
        mode = Mode.NONE;
    }
}
