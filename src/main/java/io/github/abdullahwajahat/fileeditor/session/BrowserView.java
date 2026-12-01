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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Lists one folder. Click an entry to select it and click it again to open it;
 * sneak and click another to select everything in between. Files that can't be
 * opened are greyed out but can be selected, renamed and deleted like any other.
 * Delete moves the selection to FileEditor's trash folder rather than erasing it.
 */
public final class BrowserView extends View {
    private final Path dir;
    private List<FileAccess.Entry> entries = List.of();
    private final FileSelection selection = new FileSelection();
    /** Whether each file shown so far can be opened; filled in as rows are drawn. */
    private final Map<Path, Boolean> supported = new HashMap<>();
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
        supported.clear();
        confirmDelete = false;
        selection.retain(paths());
    }

    /** Every listed entry, in the order shown. */
    private List<Path> paths() {
        return entries.stream().map(FileAccess.Entry::path).toList();
    }

    private List<FileAccess.Entry> selectedEntries() {
        return entries.stream().filter(e -> selection.contains(e.path())).toList();
    }

    private boolean canOpen(FileAccess.Entry entry) {
        return entry.directory() || supported.computeIfAbsent(entry.path(), session.files()::isSupported);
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
                out.add(entryRow(layout, i, entry, selection.contains(entry.path()) ? Layout.SELECTED_BG : bg));
            }
        }

        boolean edit = session.canEdit();
        List<FileAccess.Entry> chosen = selectedEntries();
        // The entry that Open, Duplicate and Rename act on; they need exactly one.
        FileAccess.Entry sel = chosen.size() == 1 ? chosen.get(0) : null;
        boolean canRename = edit && sel != null && !sel.readOnly();
        boolean canDelete = edit && chosen.stream().anyMatch(e -> !e.readOnly());

        List<Button> top = new ArrayList<>();
        top.add(scroll > 0 ? new Button("▲", () -> scrollBy(-layout.rows(), layout)) : Button.disabled("▲"));
        top.add(scroll + layout.rows() < itemCount()
                ? new Button("▼", () -> scrollBy(layout.rows(), layout)) : Button.disabled("▼"));
        top.add(hasParent() ? new Button("Up", this::goUp) : Button.disabled("Up"));
        top.add(sel != null && canOpen(sel) ? new Button("Open", () -> open(sel)) : Button.disabled("Open"));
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
        bottom.add(edit && sel != null && !sel.directory()
                && !session.files().isBlocked(sel.path(), false) ? new Button("Duplicate", () -> duplicate(sel))
                : Button.disabled("Duplicate"));
        bottom.add(canRename ? new Button("Rename", () -> rename(sel)) : Button.disabled("Rename"));
        bottom.add(canDelete ? Button.danger(confirmDelete ? "Confirm delete" : "Delete", () -> delete(chosen))
                : Button.disabled("Delete"));
        layout.buttons(1, bottom, out);
    }

    private ElementSpec entryRow(Layout layout, int row, FileAccess.Entry entry, int bg) {
        String name = entry.directory() ? " > " + entry.name() + "/" : "    " + entry.name();
        String info = entry.directory() ? "" : "  " + FileAccess.formatSize(entry.size())
                + (entry.readOnly() ? "  read-only" : "");
        name = FontWidth.fit(name, layout.innerWidth() - FontWidth.width(info));
        Component text = Component.text(name, entry.directory() ? NamedTextColor.YELLOW
                        : !canOpen(entry) ? NamedTextColor.DARK_GRAY
                        : entry.readOnly() ? NamedTextColor.GRAY : Syntax.fileColor(entry.name()))
                .append(Component.text(info, NamedTextColor.DARK_GRAY));
        return layout.row(row, text, name + info, bg, Layout.ROW_HOVER, () -> clickEntry(entry));
    }

    private void clickEntry(FileAccess.Entry entry) {
        confirmDelete = false;
        if (session.player().isSneaking()) {
            selection.extendTo(entry.path(), paths());
            session.info(selection.size() + " selected. Sneak-click to change the range.");
            return;
        }
        if (selection.isOnly(entry.path())) {
            open(entry);
            return;
        }
        selection.select(entry.path());
        session.info(entry.name() + " selected." + (canOpen(entry) ? " Click it again to open it."
                : " It can't be opened here."));
    }

    private void open(FileAccess.Entry entry) {
        if (entry.directory()) {
            session.show(new BrowserView(session, entry.path()));
            return;
        }
        if (!canOpen(entry)) {
            session.error(entry.name() + " can't be opened here (blocked, too big or not a text file).");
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
            up.selection.select(dir);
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
                selection.select(copy);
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
                selection.select(created);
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
                selection.select(renamed);
                session.success("Renamed to " + renamed.getFileName() + ".");
            } catch (FileAccessException e) {
                session.error(e.getMessage());
            }
        });
    }

    private void delete(List<FileAccess.Entry> chosen) {
        FileAccess.Entry first = chosen.get(0);
        if (!confirmDelete) {
            confirmDelete = true;
            String what = chosen.size() > 1 ? chosen.size() + " items"
                    : first.name() + (first.directory() ? " and everything in it" : "");
            session.error("Delete " + what + "? Click Confirm delete. (It goes to plugins/FileEditor/trash.)");
            return;
        }
        int deleted = 0;
        String problem = null;
        for (FileAccess.Entry entry : chosen) {
            try {
                session.files().trash(entry.path(), session.player().getName());
                deleted++;
            } catch (FileAccessException e) {
                if (problem == null) {
                    problem = chosen.size() > 1 ? entry.name() + ": " + e.getMessage() : e.getMessage();
                }
            }
        }
        // What couldn't be deleted is still listed, so it stays selected.
        reload();
        if (problem == null) {
            session.success((chosen.size() > 1 ? deleted + " items" : first.name())
                    + " moved to plugins/FileEditor/trash.");
        } else {
            session.error(chosen.size() > 1 ? deleted + " of " + chosen.size() + " deleted. " + problem : problem);
        }
    }
}
