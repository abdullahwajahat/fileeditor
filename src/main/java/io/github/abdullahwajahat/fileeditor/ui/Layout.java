package io.github.abdullahwajahat.fileeditor.ui;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Where things go on the panel and how they look. Rows from top to bottom:
 * title, {@code rows} content rows, status line, two rows of buttons.
 */
public final class Layout {
    public static final int ROW_SPACING = 11;
    private static final int BUTTON_GAP = 4;
    private static final int BAR_GAP = 2;
    /** Two spaces plus the pixel of background on each side. */
    private static final int BAR_WIDTH = 10;
    private static final String BAR_KEY = "scrollbar";

    public static final int TITLE_BG = 0xD0182838;
    public static final int ROW_BG = 0x90000000;
    public static final int ROW_ALT_BG = 0x90101010;
    public static final int ROW_HOVER = 0xC0304860;
    public static final int SELECTED_BG = 0xD0285080;
    public static final int MATCH_BG = 0xD0604010;
    public static final int STATUS_BG = 0xB0101820;
    public static final int BUTTON_BG = 0xD0303030;
    public static final int BUTTON_HOVER = 0xE0407040;
    public static final int DANGER_BG = 0xD0602020;
    public static final int DANGER_HOVER = 0xE0903030;
    public static final int TRACK_BG = 0x90202020;
    public static final int TRACK_HOVER = 0xB0404040;
    public static final int THUMB_BG = 0xD0707880;
    public static final int THUMB_HOVER = 0xF0A0B8D0;

    private final int width;
    private final int rows;

    /** A button; {@code action} null means greyed out. {@code danger} colours it red. */
    public record Button(String label, Runnable action, boolean danger) {
        public Button(String label, Runnable action) {
            this(label, action, false);
        }

        public static Button disabled(String label) {
            return new Button(label, null, false);
        }

        public static Button danger(String label, Runnable action) {
            return new Button(label, action, true);
        }
    }

    public Layout(int width, int rows) {
        this.width = width;
        this.rows = rows;
    }

    public int width() {
        return width;
    }

    public int rows() {
        return rows;
    }

    /** Rows of buttons under the status line. */
    public static final int BUTTON_LINES = 3;

    private double rowY(int index) {
        double top = (rows + 2 + BUTTON_LINES) * ROW_SPACING / 2.0;
        return top - (index + 1) * ROW_SPACING;
    }

    public ElementSpec title(Component text, String plain) {
        return fullRow("title", rowY(0), text, plain, TITLE_BG, 0, null);
    }

    /** Content row {@code index} (0-based from the top). */
    public ElementSpec row(int index, Component text, String plain, int background, int hover, Runnable action) {
        return fullRow("row" + index, rowY(index + 1), text, plain, background, hover, action);
    }

    public ElementSpec status(Component text, String plain) {
        return fullRow("status", rowY(rows + 1), text, plain, STATUS_BG, 0, null);
    }

    /** The scroll bar, right of the content rows. Adds nothing if there is nothing to scroll. */
    public void scrollBar(ScrollBar bar, boolean dragging, List<ElementSpec> out) {
        if (!bar.needed()) {
            return;
        }
        double x = width / 2.0 + 1 + BAR_GAP + BAR_WIDTH / 2.0;
        for (int i = 0; i < bar.rows(); i++) {
            boolean thumb = bar.onThumb(i);
            int background = thumb ? (dragging ? THUMB_HOVER : THUMB_BG) : TRACK_BG;
            // Clicks on it are handled by the session, which also knows about dragging.
            out.add(new ElementSpec(BAR_KEY + i, x, rowY(i + 1), Component.text("  "), BAR_WIDTH,
                    background, thumb ? THUMB_HOVER : TRACK_HOVER, () -> { }));
        }
    }

    public static boolean isScrollBar(ElementSpec element) {
        return element != null && element.key().startsWith(BAR_KEY);
    }

    /** Which content row the height {@code y} is at, counted from the top; may be outside them. */
    public double contentRowAt(double y) {
        return (rowY(0) - y) / ROW_SPACING;
    }

    /** A row of buttons centred under the panel; {@code line} is 0 to BUTTON_LINES - 1. */
    public void buttons(int line, List<Button> buttons, List<ElementSpec> out) {
        int[] widths = new int[buttons.size()];
        int total = 0;
        for (int i = 0; i < buttons.size(); i++) {
            widths[i] = FontWidth.width(" " + buttons.get(i).label() + " ") + 2;
            total += widths[i];
        }
        total += BUTTON_GAP * Math.max(0, buttons.size() - 1);
        double x = -total / 2.0;
        double y = rowY(rows + 2 + line);
        for (int i = 0; i < buttons.size(); i++) {
            Button b = buttons.get(i);
            Component label = Component.text(" " + b.label() + " ",
                    b.action() == null ? NamedTextColor.DARK_GRAY : NamedTextColor.WHITE);
            int bg = b.danger() && b.action() != null ? DANGER_BG : BUTTON_BG;
            int hover = b.danger() ? DANGER_HOVER : BUTTON_HOVER;
            out.add(new ElementSpec("button" + line + "_" + i + ":" + b.label(), x + widths[i] / 2.0, y, label,
                    widths[i], bg, hover, b.action()));
            x += widths[i] + BUTTON_GAP;
        }
    }

    /** Text width available inside a full row. */
    public int innerWidth() {
        return width - 4;
    }

    /** Pads a row with spaces so every row has the same width and left edge. */
    private ElementSpec fullRow(String key, double y, Component text, String plain, int background, int hover,
            Runnable action) {
        int pad = width - FontWidth.width(plain);
        Component padded = pad >= 4 ? text.append(Component.text(FontWidth.spaces(pad))) : text;
        return new ElementSpec(key, 0, y, padded, width + 2, background, hover, action);
    }
}
