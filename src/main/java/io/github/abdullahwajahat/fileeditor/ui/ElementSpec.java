package io.github.abdullahwajahat.fileeditor.ui;

import net.kyori.adventure.text.Component;

/**
 * One piece of text on the screen, described in screen pixels: x is the centre,
 * y is the bottom edge, (0, 0) is the middle of the screen and y grows upward.
 * Views describe the whole screen as a list of these on each render; the
 * {@link Screen} reuses the display entity with the same key.
 *
 * @param width      hit-box width in pixels
 * @param background ARGB background colour
 * @param hover      ARGB background while the cursor is on it (clickable elements only)
 * @param action     what a click does; null if it can't be clicked
 */
public record ElementSpec(String key, double x, double y, Component text, int width,
        int background, int hover, Runnable action) {

    public boolean clickable() {
        return action != null;
    }
}
