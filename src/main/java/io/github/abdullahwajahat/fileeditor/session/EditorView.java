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
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Shows a file's lines. Click a line to select it, click it again (or Edit) to
 * retype it in chat, or use Book to edit many lines at once in a Book and Quill.
 * Nothing touches the disk until Save.
 */
public final class EditorView extends View {
    private final TextDocument doc;
    private final Path returnDir;
    private final Syntax.Kind syntax;
    private int selected = -1;
    private String query;
    /** Set after a first Back/Close with unsaved changes; the second click discards them. */
    private boolean confirmDiscard;
    /** Set after Save found the file changed on disk; the second click overwrites. */
    private boolean confirmOverwrite;
    /** Offered after a save when config.yml has an after-save rule for this file. */
    private String reloadCommand;

    public EditorView(EditorSession session, TextDocument doc, Path returnDir) {
        super(session);
        this.doc = doc;
        this.returnDir = returnDir;
        this.syntax = Syntax.kindOf(doc.path().getFileName().toString());
    }

    private boolean editable() {
        return session.canEdit() && !doc.readOnly() && !session.inBookMode();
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
        String needle = query == null ? null : query.toLowerCase(Locale.ROOT);
        for (int i = 0; i < layout.rows(); i++) {
            int index = scroll + i;
            int bg = i % 2 == 0 ? Layout.ROW_BG : Layout.ROW_ALT_BG;
            if (index >= doc.lineCount()) {
                out.add(layout.row(i, Component.empty(), "", bg, 0, null));
                continue;
            }
            String number = String.format("%" + digits + "d ", index + 1);
            String line = doc.line(index);
            String body = FontWidth.fit(line.replace("\t", "    "),
                    layout.innerWidth() - FontWidth.width(number) - 4);
            Component text = Component.text(number, NamedTextColor.DARK_GRAY).append(Syntax.highlight(body, syntax));
            int rowBg = bg;
            if (index == selected) {
                rowBg = Layout.SELECTED_BG;
            } else if (needle != null && !needle.isEmpty() && line.toLowerCase(Locale.ROOT).contains(needle)) {
                rowBg = Layout.MATCH_BG;
            }
            final int target = index;
            out.add(layout.row(i, text, number + body, rowBg, Layout.ROW_HOVER, () -> clickLine(target)));
        }

        boolean hasSelection = selected >= 0 && selected < doc.lineCount();
        boolean edit = editable();
        List<Button> top = new ArrayList<>();
        top.add(scroll > 0 ? new Button("▲", () -> scrollBy(-layout.rows(), layout)) : Button.disabled("▲"));
        top.add(scroll + layout.rows() < doc.lineCount()
                ? new Button("▼", () -> scrollBy(layout.rows(), layout)) : Button.disabled("▼"));
        top.add(edit && hasSelection ? new Button("Edit", this::editSelected) : Button.disabled("Edit"));
        top.add(edit ? new Button("Insert", this::insertLine) : Button.disabled("Insert"));
        top.add(edit ? new Button("Blank", this::insertBlank) : Button.disabled("Blank"));
        top.add(edit && hasSelection ? Button.danger("Delete", this::deleteSelected) : Button.disabled("Delete"));
        top.add(edit && doc.canUndo() ? new Button("Undo", this::undo) : Button.disabled("Undo"));
        layout.buttons(0, top, out);

        List<Button> bottom = new ArrayList<>();
        if (session.inBookMode()) {
            bottom.add(Button.danger("Cancel book", session::cancelInput));
        } else {
            bottom.add(new Button("Find", this::find));
            bottom.add(query != null ? new Button("Next", this::findNext) : Button.disabled("Next"));
            bottom.add(edit ? new Button("Book", this::startBook) : Button.disabled("Book"));
            bottom.add(edit && doc.dirty() ? new Button(confirmOverwrite ? "Overwrite" : "Save", this::save)
                    : Button.disabled("Save"));
            if (reloadCommand != null && !doc.dirty()) {
                bottom.add(new Button("Reload", this::runReload));
            }
            bottom.add(confirmDiscard ? Button.danger("Discard", this::back) : new Button("Back", this::back));
        }
        layout.buttons(1, bottom, out);
    }

    private void clickLine(int line) {
        confirmDiscard = false;
        if (session.inBookMode()) {
            return;
        }
        if (line == selected && editable()) {
            editSelected();
            return;
        }
        selected = line;
        session.info("Line " + (line + 1) + " selected." + (editable() ? " Click it again to edit." : ""));
    }

    // ---- single-line editing (chat) ----

    private void editSelected() {
        if (selected < 0 || selected >= doc.lineCount()) {
            return;
        }
        final int line = selected;
        String current = doc.line(line);
        if (current.length() > 256) {
            session.error("Line " + (line + 1) + " is too long for chat (256 characters). Use Book instead.");
            return;
        }
        session.requestInput("Type the new text for line " + (line + 1)
                + " in chat. (^4 text = indent by 4, ^ alone = empty line)", current.strip(), typed -> {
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
        session.requestInput("Type the text for the new line " + (at + 1)
                + " in chat. (^4 text = indent by 4)", null, typed -> {
                    int position = Math.min(at, doc.lineCount());
                    doc.insertLine(position,
                            LineInput.apply(indentSource(position), typed, session.config().keepIndent()));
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

    // ---- many lines at once (Book and Quill) ----

    private void startBook() {
        int start = selected >= 0 && selected < doc.lineCount() ? selected : scroll;
        List<String> lines = doc.lines(start, doc.lineCount() - start);
        BookPages.Packed packed = BookPages.pack(lines, session.config().bookLines());
        if (packed.lineCount() == 0) {
            session.error("Line " + (start + 1) + " is too long for a book page (1024 characters).");
            return;
        }
        final int count = packed.lineCount();
        final List<String> original = lines.subList(0, count);
        String title = "Lines " + (start + 1) + "-" + (start + count) + " of " + doc.path().getFileName();
        boolean started = session.startBook(title, packed.pages(), pages -> applyBook(start, count, original, pages));
        if (!started) {
            session.error("Empty one hotbar slot first; the book goes there.");
            return;
        }
        select(start);
        session.info("Editing lines " + (start + 1) + "-" + (start + count) + " in a book.");
    }

    private void applyBook(int start, int count, List<String> original, List<String> pages) {
        if (start + count > doc.lineCount() || !doc.lines(start, count).equals(original)) {
            session.error("The file changed while the book was out; the book was not applied.");
            return;
        }
        List<String> edited = BookPages.unpack(pages);
        if (edited.equals(original)) {
            session.info("The book had no changes.");
            return;
        }
        doc.replaceLines(start, count, edited);
        select(start);
        changed("Lines " + (start + 1) + "-" + (start + count) + " replaced with " + edited.size() + " lines from the book.");
    }

    // ---- find ----

    private void find() {
        session.requestInput("Type text to find, or :number to go to a line (e.g. :120).", query, typed -> {
            String text = typed.strip();
            if (text.startsWith(":") && text.length() > 1) {
                try {
                    int line = Integer.parseInt(text.substring(1).strip());
                    int target = Math.max(1, Math.min(doc.lineCount(), line)) - 1;
                    reveal(target);
                    session.info("Line " + (target + 1) + ".");
                } catch (NumberFormatException e) {
                    session.error("After : type a line number, like :120.");
                }
                return;
            }
            if (text.isEmpty()) {
                query = null;
                session.info("Search cleared.");
                return;
            }
            query = text;
            findNext();
        });
    }

    private void findNext() {
        if (query == null || query.isEmpty()) {
            return;
        }
        String needle = query.toLowerCase(Locale.ROOT);
        int n = doc.lineCount();
        int from = selected >= 0 ? selected + 1 : scroll;
        int matches = 0;
        int first = -1;
        for (int i = 0; i < n; i++) {
            int index = (from + i) % n;
            if (doc.line(index).toLowerCase(Locale.ROOT).contains(needle)) {
                matches++;
                if (first < 0) {
                    first = index;
                }
            }
        }
        if (first < 0) {
            session.error("\"" + query + "\" was not found.");
            return;
        }
        reveal(first);
        session.info("\"" + query + "\" on line " + (first + 1) + " (" + matches + " matching line"
                + (matches == 1 ? "" : "s") + "). Next finds the following one.");
    }

    // ---- save, reload, leave ----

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
            reloadCommand = session.config().afterSaveCommand(doc.relativePath());
            String backup = replacing && session.config().backupsEnabled() ? " Old version backed up." : "";
            String reload = reloadCommand != null ? " Click Reload to run /" + reloadCommand + "." : "";
            session.success("Saved " + doc.relativePath() + "." + backup + reload);
        } catch (FileAccessException e) {
            session.error(e.getMessage());
        }
    }

    private void runReload() {
        String command = reloadCommand;
        if (command == null) {
            return;
        }
        boolean ran = session.player().performCommand(command);
        if (ran) {
            session.success("Ran /" + command + ".");
        } else {
            session.error("/" + command + " failed or isn't a command here.");
        }
    }

    private void back() {
        if (confirmLeave()) {
            session.show(new BrowserView(session, returnDir));
        }
    }

    @Override
    public boolean confirmLeave() {
        if (session.inBookMode()) {
            session.error("Finish or cancel the book first.");
            return false;
        }
        boolean unsaved = doc.existsOnDisk()
                ? doc.dirty()
                : doc.lineCount() > 1 || !doc.line(0).isEmpty();
        if (unsaved && !confirmDiscard) {
            confirmDiscard = true;
            session.error("You have unsaved changes. Click Discard to throw them away, or Save first.");
            return false;
        }
        return true;
    }

    private void changed(String message) {
        confirmDiscard = false;
        confirmOverwrite = false;
        reloadCommand = null;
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

    /** Selects a line and scrolls just enough to show it. */
    private void select(int line) {
        selected = line;
        Layout layout = session.layout();
        if (line < scroll) {
            scroll = line;
        } else if (line >= scroll + layout.rows()) {
            scroll = line - layout.rows() + 1;
        }
    }

    /** Selects a line and scrolls it to the middle of the screen. */
    private void reveal(int line) {
        selected = line;
        Layout layout = session.layout();
        int max = Math.max(0, doc.lineCount() - layout.rows());
        scroll = Math.max(0, Math.min(max, line - layout.rows() / 2));
    }
}
