package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.files.FileAccessException;
import io.github.abdullahwajahat.fileeditor.files.TextDocument;
import io.github.abdullahwajahat.fileeditor.ui.ElementSpec;
import io.github.abdullahwajahat.fileeditor.ui.FontWidth;
import io.github.abdullahwajahat.fileeditor.ui.Layout;
import io.github.abdullahwajahat.fileeditor.ui.Layout.Button;
import io.github.abdullahwajahat.fileeditor.ui.Syntax;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Lists one folder. Click an entry to select it and click it again to open it.
 * Rename and Delete act on the selected entry; Delete moves it to FileEditor's
 * trash folder rather than erasing it.
 */
public final class BrowserView extends View {
    private final Path dir;
    private List<FileAccess.Entry> entries = List.of();
    private Path selected;
    /** Set after the first Delete click; the second click deletes. */
    private boolean confirmDelete;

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
        if (selected != null && entries.stream().noneMatch(e -> e.path().equals(selected))) {
            selected = null;
        }
    }

    private FileAccess.Entry selectedEntry() {
        for (FileAccess.Entry e : entries) {
            if (e.path().equals(selected)) {
                return e;
            }
        }
        return null;
    }

    @Override
    protected int itemCount() {
        return entries.size() + (hasParent() ? 1 : 0);
    }

    @Override
    public void build(Layout layout, List<ElementSpec> out) {
        String rel = session.files().relative(dir);
        String count = "  " + entries.size() + " items";
        String title = FontWidth.fit(" Files: /" + rel, layout.innerWidth() - FontWidth.width(count));
        out.add(layout.title(Component.text(title, NamedTextColor.GOLD)
                .append(Component.text(count, NamedTextColor.GRAY)), title + count));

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
                out.add(entryRow(layout, i, entry, entry.path().equals(selected) ? Layout.SELECTED_BG : bg));
            }
        }

        boolean edit = session.canEdit();
        FileAccess.Entry sel = selectedEntry();
        boolean canChange = edit && sel != null && !sel.readOnly();

        List<Button> top = new ArrayList<>();
        top.add(scroll > 0 ? new Button("▲", () -> scrollBy(-layout.rows(), layout)) : Button.disabled("▲"));
        top.add(scroll + layout.rows() < itemCount()
                ? new Button("▼", () -> scrollBy(layout.rows(), layout)) : Button.disabled("▼"));
        top.add(hasParent() ? new Button("Up", this::goUp) : Button.disabled("Up"));
        top.add(sel != null ? new Button("Open", () -> open(sel)) : Button.disabled("Open"));
        top.add(new Button("Refresh", () -> {
            reload();
            session.info("Refreshed.");
        }));
        top.add(new Button("Close", session::requestClose));
        layout.buttons(0, top, out);

        List<Button> bottom = new ArrayList<>();
        bottom.add(edit ? new Button("New file", () -> session.show(new TemplateView(session, dir)))
                : Button.disabled("New file"));
        bottom.add(edit ? new Button("New folder", this::newFolder) : Button.disabled("New folder"));
        bottom.add(edit && sel != null && !sel.directory() ? new Button("Duplicate", () -> duplicate(sel))
                : Button.disabled("Duplicate"));
        bottom.add(canChange ? new Button("Rename", () -> rename(sel)) : Button.disabled("Rename"));
        bottom.add(canChange ? Button.danger(confirmDelete ? "Confirm delete" : "Delete", () -> delete(sel))
                : Button.disabled("Delete"));
        layout.buttons(1, bottom, out);
    }

    private ElementSpec entryRow(Layout layout, int row, FileAccess.Entry entry, int bg) {
        String name = entry.directory() ? " > " + entry.name() + "/" : "    " + entry.name();
        String info = entry.directory() ? "" : "  " + FileAccess.formatSize(entry.size())
                + (entry.readOnly() ? "  read-only" : "");
        name = FontWidth.fit(name, layout.innerWidth() - FontWidth.width(info));
        Component text = Component.text(name, entry.directory() ? NamedTextColor.YELLOW
                        : entry.readOnly() ? NamedTextColor.GRAY : Syntax.fileColor(entry.name()))
                .append(Component.text(info, NamedTextColor.DARK_GRAY));
        return layout.row(row, text, name + info, bg, Layout.ROW_HOVER, () -> clickEntry(entry));
    }

    private void clickEntry(FileAccess.Entry entry) {
        confirmDelete = false;
        if (entry.path().equals(selected)) {
            open(entry);
            return;
        }
        selected = entry.path();
        session.info(entry.name() + " selected. Click it again to open it.");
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
            BrowserView up = new BrowserView(session, parent);
            up.selected = dir;
            session.show(up);
        }
    }

    private void duplicate(FileAccess.Entry entry) {
        String name = entry.name();
        int dot = name.lastIndexOf('.');
        String suggestion = dot > 0 ? name.substring(0, dot) + "-copy" + name.substring(dot) : name + "-copy";
        session.requestInput("Type a name for the copy of " + name + " in chat.", suggestion, typed -> {
            try {
                Path copy = session.files().copy(entry.path(), typed, session.player().getName());
                reload();
                selected = copy;
                session.success("Copied to " + copy.getFileName() + ".");
            } catch (FileAccessException e) {
                session.error(e.getMessage());
            }
        });
    }

    private void newFolder() {
        session.requestInput("Type a name for the new folder in chat.", null, typed -> {
            try {
                Path created = session.files().createFolder(dir, typed, session.player().getName());
                reload();
                selected = created;
                session.success("Created folder " + created.getFileName() + ".");
            } catch (FileAccessException e) {
                session.error(e.getMessage());
            }
        });
    }

    private void rename(FileAccess.Entry entry) {
        session.requestInput("Type the new name for " + entry.name() + " in chat.", entry.name(), typed -> {
            try {
                Path renamed = session.files().rename(entry.path(), typed, session.player().getName());
                reload();
                selected = renamed;
                session.success("Renamed to " + renamed.getFileName() + ".");
            } catch (FileAccessException e) {
                session.error(e.getMessage());
            }
        });
    }

    private void delete(FileAccess.Entry entry) {
        if (!confirmDelete) {
            confirmDelete = true;
            session.error("Delete " + entry.name() + (entry.directory() ? " and everything in it" : "")
                    + "? Click Confirm delete. (It goes to plugins/FileEditor/trash.)");
            return;
        }
        confirmDelete = false;
        try {
            session.files().trash(entry.path(), session.player().getName());
            selected = null;
            reload();
            session.success(entry.name() + " moved to plugins/FileEditor/trash.");
        } catch (FileAccessException e) {
            session.error(e.getMessage());
        }
    }
}
