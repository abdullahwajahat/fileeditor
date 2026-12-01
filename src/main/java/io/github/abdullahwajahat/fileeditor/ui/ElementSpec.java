package io.github.abdullahwajahat.fileeditor.ui;

import net.kyori.adventure.text.Component;

/**
 * One piece of text on the screen, described in screen pixels: x is the centre, y is the bottom edge, (0, 0) is
 * the middle of the screen and y grows upward.
 */
public record ElementSpec(String key, double x, double y, Component text, int width,
        int background, int hover, Runnable action) {

    public boolean clickable() {
        return action != null;
    }
}
