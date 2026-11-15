package io.github.abdullahwajahat.fileeditor.ui;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Where things go on the panel and how they look. Rows from top to bottom:
 * title, {@code rows} content rows, status line, buttons.
 */
public final class Layout {
    public static final int ROW_SPACING = 11;
    private static final int BUTTON_GAP = 4;

    public static final int TITLE_BG = 0xD0182838;
    public static final int ROW_BG = 0x90000000;
    public static final int ROW_ALT_BG = 0x90101010;
    public static final int ROW_HOVER = 0xC0304860;
    public static final int SELECTED_BG = 0xD0285080;
    public static final int STATUS_BG = 0xB0101820;
    public static final int BUTTON_BG = 0xD0303030;
    public static final int BUTTON_HOVER = 0xE0407040;

    private final int width;
    private final int rows;

    public record Button(String label, Runnable action) {
        /** A greyed-out button that can't be clicked. */
        public static Button disabled(String label) {
            return new Button(label, null);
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

    private double rowY(int index) {
        double top = (rows + 3) * ROW_SPACING / 2.0;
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

    /** A row of buttons centred under the panel. */
    public void buttons(List<Button> buttons, List<ElementSpec> out) {
        int[] widths = new int[buttons.size()];
        int total = 0;
        for (int i = 0; i < buttons.size(); i++) {
            widths[i] = FontWidth.width(" " + buttons.get(i).label() + " ") + 2;
            total += widths[i];
        }
        total += BUTTON_GAP * Math.max(0, buttons.size() - 1);
        double x = -total / 2.0;
        double y = rowY(rows + 2);
        for (int i = 0; i < buttons.size(); i++) {
            Button b = buttons.get(i);
            Component label = Component.text(" " + b.label() + " ",
                    b.action() == null ? NamedTextColor.DARK_GRAY : NamedTextColor.WHITE);
            out.add(new ElementSpec("button" + i + ":" + b.label(), x + widths[i] / 2.0, y, label, widths[i],
                    BUTTON_BG, BUTTON_HOVER, b.action()));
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
