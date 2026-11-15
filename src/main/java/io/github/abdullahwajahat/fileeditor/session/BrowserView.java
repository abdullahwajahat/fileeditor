package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.files.FileAccessException;
import io.github.abdullahwajahat.fileeditor.files.TextDocument;
import io.github.abdullahwajahat.fileeditor.ui.ElementSpec;
import io.github.abdullahwajahat.fileeditor.ui.FontWidth;
import io.github.abdullahwajahat.fileeditor.ui.Layout;
import io.github.abdullahwajahat.fileeditor.ui.Layout.Button;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/** Lists one folder. Click a folder to open it, or a file to edit it. */
public final class BrowserView extends View {
    private final Path dir;
    private List<FileAccess.Entry> entries = List.of();

    public BrowserView(EditorSession session, Path dir) {
        super(session);
        this.dir = dir;
        reload();
    }

    private boolean hasParent() {
        return !dir.equals(session.files().root());
    }

    private void reload() {
        try {
            entries = session.files().list(dir);
        } catch (FileAccessException e) {
            entries = List.of();
            session.error(e.getMessage());
        }
    }

    @Override
    protected int itemCount() {
        return entries.size() + (hasParent() ? 1 : 0);
    }

    @Override
    public void build(Layout layout, List<ElementSpec> out) {
        String rel = session.files().relative(dir);
        String title = " Files: /" + rel;
        title = FontWidth.fit(title, layout.innerWidth());
        out.add(layout.title(Component.text(title, NamedTextColor.GOLD), title));

        int offset = hasParent() ? 1 : 0;
        for (int i = 0; i < layout.rows(); i++) {
            int index = scroll + i;
            int bg = i % 2 == 0 ? Layout.ROW_BG : Layout.ROW_ALT_BG;
            if (index >= itemCount()) {
                out.add(layout.row(i, Component.empty(), "", bg, 0, null));
            } else if (index == 0 && hasParent()) {
                out.add(layout.row(i, Component.text(" .. (up one folder)", NamedTextColor.YELLOW),
                        " .. (up one folder)", bg, Layout.ROW_HOVER, this::goUp));
            } else {
                FileAccess.Entry entry = entries.get(index - offset);
                out.add(entryRow(layout, i, entry, bg));
            }
        }

        List<Button> buttons = new ArrayList<>();
        buttons.add(scroll > 0 ? new Button("▲", () -> scrollBy(-layout.rows(), layout)) : Button.disabled("▲"));
        buttons.add(scroll + layout.rows() < itemCount()
                ? new Button("▼", () -> scrollBy(layout.rows(), layout)) : Button.disabled("▼"));
        buttons.add(hasParent() ? new Button("Up", this::goUp) : Button.disabled("Up"));
        buttons.add(session.canEdit() ? new Button("New file", this::newFile) : Button.disabled("New file"));
        buttons.add(new Button("Refresh", () -> {
            reload();
            session.info("Refreshed.");
        }));
        buttons.add(new Button("Close", session::requestClose));
        layout.buttons(buttons, out);
    }

    private ElementSpec entryRow(Layout layout, int row, FileAccess.Entry entry, int bg) {
        String name = entry.directory() ? " > " + entry.name() + "/" : "    " + entry.name();
        String info = entry.directory() ? "" : "  " + FileAccess.formatSize(entry.size())
                + (entry.readOnly() ? "  read-only" : "");
        name = FontWidth.fit(name, layout.innerWidth() - FontWidth.width(info));
        Component text = Component.text(name, entry.directory() ? NamedTextColor.YELLOW : NamedTextColor.WHITE)
                .append(Component.text(info, NamedTextColor.DARK_GRAY));
        return layout.row(row, text, name + info, bg, Layout.ROW_HOVER, () -> open(entry));
    }

    private void open(FileAccess.Entry entry) {
        if (entry.directory()) {
            session.show(new BrowserView(session, entry.path()));
            return;
        }
        try {
            TextDocument doc = session.files().open(entry.path());
            session.info("Opened " + doc.relativePath() + " (" + doc.lineCount() + " lines).");
            session.show(new EditorView(session, doc, dir));
        } catch (FileAccessException e) {
            session.error(e.getMessage());
        }
    }

    private void goUp() {
        Path parent = dir.getParent();
        if (parent != null && hasParent()) {
            session.show(new BrowserView(session, parent));
        }
    }

    private void newFile() {
        session.requestInput("Type a name for the new file in chat (for example notes.txt).", null, typed -> {
            String name = typed.strip();
            if (name.isEmpty() || name.contains("..")) {
                session.error("That is not a valid file name.");
                return;
            }
            try {
                Path target = dir.resolve(name).normalize();
                TextDocument doc = session.files().createBlank(target);
                session.info("New file " + doc.relativePath() + ". Click Save to create it.");
                session.show(new EditorView(session, doc, dir));
            } catch (FileAccessException | RuntimeException e) {
                session.error(e.getMessage() == null ? "That is not a valid file name." : e.getMessage());
            }
        });
    }
}
