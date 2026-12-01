package io.github.abdullahwajahat.fileeditor.ui;

/**
 * Where the scroll bar's thumb is. Positions are counted in rows from the top of
 * the bar and may lie between two rows.
 *
 * @param rows   rows shown at once, which is also the bar's height
 * @param items  rows there are in total
 * @param scroll the first one shown
 */
public record ScrollBar(int rows, int items, int scroll) {
    /** False if everything fits, so there is nothing to scroll. */
    public boolean needed() {
        return items > rows;
    }

    public int maxScroll() {
        return Math.max(0, items - rows);
    }

    /** How many rows tall the thumb is. */
    public int thumbRows() {
        return Math.min(rows, Math.max(1, (int) Math.round(rows * (double) rows / Math.max(1, items))));
    }

    /** The first row the thumb covers. */
    public int thumbTop() {
        int space = rows - thumbRows();
        return maxScroll() == 0 ? 0 : Math.min(space, (int) Math.round(scroll * (double) space / maxScroll()));
    }

    public boolean onThumb(double row) {
        return row >= thumbTop() && row < thumbTop() + thumbRows();
    }

    /** What to scroll to so that the thumb's top is at {@code top}. */
    public int scrollFor(double top) {
        int space = rows - thumbRows();
        double part = space == 0 ? 0 : Math.max(0, Math.min(1, top / space));
        return (int) Math.round(part * maxScroll());
    }
}
