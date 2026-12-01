package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.ui.ElementSpec;
import io.github.abdullahwajahat.fileeditor.ui.Layout;
import java.util.List;

/** One page of the screen: the file browser, the text editor or the console. */
public abstract class View {
    protected final EditorSession session;
    protected int scroll;

    protected View(EditorSession session) {
        this.session = session;
    }

    /** Adds the title, content rows and buttons. The session adds the status line. */
    public abstract void build(Layout layout, List<ElementSpec> out);

    /** Number of scrollable items (lines or folder entries). */
    protected abstract int itemCount();

    public void scrollBy(int delta, Layout layout) {
        int max = Math.max(0, itemCount() - layout.rows());
        scroll = Math.max(0, Math.min(max, scroll + delta));
    }

    /** Called every tick while the view is on the screen. */
    public void tick() {
    }

    /** Called when the view is about to be left by Back or Close; false keeps it open. */
    public boolean confirmLeave() {
        return true;
    }
}
