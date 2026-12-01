package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.ui.ElementSpec;
import io.github.abdullahwajahat.fileeditor.ui.Layout;
import io.github.abdullahwajahat.fileeditor.ui.ScrollBar;
import java.util.List;

/** One page of the screen: the file browser, the text editor or the console. */
public abstract class View {
    /** How much of the remaining way a glide covers each tick. */
    private static final double GLIDE = 0.4;

    protected final EditorSession session;
    protected int scroll;
    private int target;

    protected View(EditorSession session) {
        this.session = session;
    }

    public abstract void build(Layout layout, List<ElementSpec> out);

    protected abstract int itemCount();

    protected int visibleRows(Layout layout) {
        return layout.rows();
    }

    protected final int maxScroll(Layout layout) {
        return Math.max(0, itemCount() - visibleRows(layout));
    }

    protected final int target() {
        return target;
    }

    public final void scrollBy(int delta, Layout layout) {
        scrollTo(target + delta, layout);
    }

    public void scrollTo(int item, Layout layout) {
        int max = maxScroll(layout);
        target = Math.max(0, Math.min(max, item));
        scroll = Math.min(scroll, max);
    }

    /** Like scrollTo, but at once. */
    protected final void jumpTo(int item, Layout layout) {
        scrollTo(item, layout);
        scroll = target;
    }

    protected final void itemsRemovedAbove(int count) {
        scroll = Math.max(0, scroll - count);
        target = Math.max(0, target - count);
    }

    public final boolean glide(Layout layout) {
        int before = scroll;
        if (target > maxScroll(layout)) {
            scrollTo(target, layout);
        }
        int left = target - scroll;
        int step = (int) Math.ceil(Math.abs(left) * GLIDE);
        scroll += left > 0 ? step : -step;
        return scroll != before;
    }

    public final ScrollBar scrollBar(Layout layout) {
        return new ScrollBar(visibleRows(layout), itemCount(), scroll);
    }

    /** Called every tick while the view is on the screen. */
    public void tick() {
    }

    public boolean confirmLeave() {
        return true;
    }
}
