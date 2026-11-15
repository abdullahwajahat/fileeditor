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

/**
 * Shows a file's lines. Click a line to select it, click it again (or Edit) to
 * retype it in chat. Insert, Blank, Delete and Undo work on the selected line;
 * nothing touches the disk until Save.
 */
public final class EditorView extends View {
    private final TextDocument doc;
    private final Path returnDir;
    private int selected = -1;
    /** Set after a first Back/Close with unsaved changes; the second click discards them. */
    private boolean confirmDiscard;
    /** Set after Save found the file changed on disk; the second click overwrites. */
    private boolean confirmOverwrite;

    public EditorView(EditorSession session, TextDocument doc, Path returnDir) {
        super(session);
        this.doc = doc;
        this.returnDir = returnDir;
    }

    private boolean editable() {
        return session.canEdit() && !doc.readOnly();
    }

    @Override
    protected int itemCount() {
        return doc.lineCount();
    }

    @Override
    public void build(Layout layout, List<ElementSpec> out) {
        String flags = (doc.dirty() ? "  *unsaved" : "") + (doc.readOnly() ? "  [read-only]" : "")
                + (!session.canEdit() ? "  [view only]" : "");
        String position = "  " + (selected >= 0 ? "Ln " + (selected + 1) + "/" : "") + doc.lineCount() + " lines";
        String name = FontWidth.fit(" " + doc.relativePath(),
                layout.innerWidth() - FontWidth.width(flags + position));
        Component title = Component.text(name, NamedTextColor.GOLD)
                .append(Component.text(flags, NamedTextColor.RED))
                .append(Component.text(position, NamedTextColor.GRAY));
        out.add(layout.title(title, name + flags + position));

        int digits = Math.max(3, String.valueOf(doc.lineCount()).length());
        for (int i = 0; i < layout.rows(); i++) {
            int index = scroll + i;
            int bg = i % 2 == 0 ? Layout.ROW_BG : Layout.ROW_ALT_BG;
            if (index >= doc.lineCount()) {
                out.add(layout.row(i, Component.empty(), "", bg, 0, null));
                continue;
            }
            String number = String.format("%" + digits + "d ", index + 1);
            String body = doc.line(index).replace("\t", "    ");
            body = FontWidth.fit(body, layout.innerWidth() - FontWidth.width(number) - 4);
            Component text = Component.text(number, NamedTextColor.DARK_GRAY)
                    .append(Component.text(body, NamedTextColor.WHITE));
            int rowBg = index == selected ? Layout.SELECTED_BG : bg;
            final int line = index;
            out.add(layout.row(i, text, number + body, rowBg, Layout.ROW_HOVER, () -> clickLine(line)));
        }

        boolean hasSelection = selected >= 0 && selected < doc.lineCount();
        boolean edit = editable();
        List<Button> buttons = new ArrayList<>();
        buttons.add(scroll > 0 ? new Button("▲", () -> scrollBy(-layout.rows(), layout)) : Button.disabled("▲"));
        buttons.add(scroll + layout.rows() < doc.lineCount()
                ? new Button("▼", () -> scrollBy(layout.rows(), layout)) : Button.disabled("▼"));
        buttons.add(edit && hasSelection ? new Button("Edit", this::editSelected) : Button.disabled("Edit"));
        buttons.add(edit ? new Button("Insert", this::insertLine) : Button.disabled("Insert"));
        buttons.add(edit ? new Button("Blank", this::insertBlank) : Button.disabled("Blank"));
        buttons.add(edit && hasSelection ? new Button("Delete", this::deleteSelected) : Button.disabled("Delete"));
        buttons.add(edit && doc.canUndo() ? new Button("Undo", this::undo) : Button.disabled("Undo"));
        buttons.add(edit && doc.dirty() ? new Button(confirmOverwrite ? "Overwrite" : "Save", this::save)
                : Button.disabled("Save"));
        buttons.add(new Button(confirmDiscard ? "Discard" : "Back", this::back));
        layout.buttons(buttons, out);
    }

    private void clickLine(int line) {
        confirmDiscard = false;
        if (line == selected && editable()) {
            editSelected();
            return;
        }
        selected = line;
        session.info("Line " + (line + 1) + " selected." + (editable() ? " Click it again to edit." : ""));
    }

    private void editSelected() {
        if (selected < 0 || selected >= doc.lineCount()) {
            return;
        }
        final int line = selected;
        String current = doc.line(line);
        if (current.length() > 256) {
            session.error("Line " + (line + 1) + " is longer than chat allows (256 characters).");
            return;
        }
        session.requestInput("Type the new text for line " + (line + 1) + " in chat.", current.strip(), typed -> {
            if (line >= doc.lineCount()) {
                session.error("That line no longer exists.");
                return;
            }
            doc.setLine(line, LineInput.apply(doc.line(line), typed, session.config().keepIndent()));
            changed("Line " + (line + 1) + " changed.");
        });
    }

    private void insertLine() {
        final int at = insertPosition();
        session.requestInput("Type the text for the new line " + (at + 1) + " in chat.", null, typed -> {
            int position = Math.min(at, doc.lineCount());
            doc.insertLine(position, LineInput.apply(indentSource(position), typed, session.config().keepIndent()));
            select(position);
            changed("Line " + (position + 1) + " inserted.");
        });
    }

    private void insertBlank() {
        int at = insertPosition();
        doc.insertLine(at, "");
        select(at);
        changed("Empty line " + (at + 1) + " inserted.");
    }

    private void deleteSelected() {
        if (selected < 0 || selected >= doc.lineCount()) {
            return;
        }
        int line = selected;
        doc.removeLine(line);
        selected = Math.min(line, doc.lineCount() - 1);
        changed("Line " + (line + 1) + " deleted.");
    }

    private void undo() {
        if (doc.undo()) {
            selected = Math.min(selected, doc.lineCount() - 1);
            changed("Undone.");
        }
    }

    private void save() {
        boolean force = confirmOverwrite;
        confirmOverwrite = false;
        boolean replacing = doc.existsOnDisk();
        try {
            FileAccess.SaveResult result = session.files().save(doc, session.player().getName(), force);
            if (result == FileAccess.SaveResult.CHANGED_ON_DISK) {
                confirmOverwrite = true;
                session.error("The file changed on disk after you opened it. Click Overwrite to replace it anyway.");
                return;
            }
            confirmDiscard = false;
            String backup = replacing && session.config().backupsEnabled() ? " Old version backed up." : "";
            session.success("Saved " + doc.relativePath() + " (" + doc.lineCount() + " lines)." + backup);
        } catch (FileAccessException e) {
            session.error(e.getMessage());
        }
    }

    private void back() {
        if (confirmLeave()) {
            session.show(new BrowserView(session, returnDir));
        }
    }

    @Override
    public boolean confirmLeave() {
        boolean unsaved = doc.existsOnDisk()
                ? doc.dirty()
                : doc.lineCount() > 1 || !doc.line(0).isEmpty();
        if (unsaved && !confirmDiscard) {
            confirmDiscard = true;
            session.error("You have unsaved changes. Click again to discard them, or Save first.");
            return false;
        }
        return true;
    }

    private void changed(String message) {
        confirmDiscard = false;
        confirmOverwrite = false;
        session.info(message);
    }

    /** New lines go below the selected line, or at the end if nothing is selected. */
    private int insertPosition() {
        return selected >= 0 && selected < doc.lineCount() ? selected + 1 : doc.lineCount();
    }

    /** A new line copies the indentation of the line above it. */
    private String indentSource(int position) {
        return position > 0 ? doc.line(position - 1) : "";
    }

    private void select(int line) {
        selected = line;
        Layout layout = session.layout();
        if (line < scroll) {
            scroll = line;
        } else if (line >= scroll + layout.rows()) {
            scroll = line - layout.rows() + 1;
        }
    }
}
