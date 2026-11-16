package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.files.FileAccessException;
import io.github.abdullahwajahat.fileeditor.files.TextDocument;
import io.github.abdullahwajahat.fileeditor.ui.ElementSpec;
import io.github.abdullahwajahat.fileeditor.ui.FontWidth;
import io.github.abdullahwajahat.fileeditor.ui.Layout;
import io.github.abdullahwajahat.fileeditor.ui.Layout.Button;
import io.github.abdullahwajahat.fileeditor.ui.Syntax;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Shows a file's lines and edits them.
 *
 * <p>Click a line to select it; sneak and click another line to select a range.
 * Click a selected line again (or Edit) to retype it in chat; Edit on a range,
 * or Book, opens the lines in a Book and Quill. Nothing touches the disk until Save.
 */
public final class EditorView extends View {
    private final TextDocument doc;
    private final Path returnDir;
    private final Syntax.Kind syntax;
    /** Where the selection started and where it ends now; -1 when nothing is selected. */
    private int anchor = -1;
    private int cursor = -1;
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

    // ---- selection ----

    private boolean hasSelection() {
        return cursor >= 0 && cursor < doc.lineCount() && anchor >= 0 && anchor < doc.lineCount();
    }

    private int selStart() {
        return Math.min(anchor, cursor);
    }

    private int selEnd() {
        return Math.max(anchor, cursor);
    }

    private int selCount() {
        return hasSelection() ? selEnd() - selStart() + 1 : 0;
    }

    private void selectRange(int from, int to) {
        anchor = from;
        cursor = to;
        reveal(to, false);
    }

    private void selectLine(int line) {
        selectRange(line, line);
    }

    /** Keeps the selection inside the file after lines were removed. */
    private void clampSelection() {
        int last = doc.lineCount() - 1;
        if (anchor > last || cursor > last) {
            anchor = Math.min(anchor, last);
            cursor = Math.min(cursor, last);
        }
        scrollBy(0, session.layout());
    }

    // ---- drawing ----

    @Override
    public void build(Layout layout, List<ElementSpec> out) {
        String encoding = doc.charset().equals(StandardCharsets.UTF_8) ? ""
                : "  [" + FileAccess.displayName(doc.charset()) + "]";
        String flags = (doc.dirty() ? "  *unsaved" : "") + (doc.readOnly() ? "  [read-only]" : "") + encoding;
        String position = "  " + (hasSelection()
                ? (selCount() > 1 ? "Ln " + (selStart() + 1) + "-" + (selEnd() + 1) : "Ln " + (cursor + 1)) + "/"
                : "") + doc.lineCount();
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
            if (hasSelection() && index >= selStart() && index <= selEnd()) {
                rowBg = Layout.SELECTED_BG;
            } else if (needle != null && !needle.isEmpty() && line.toLowerCase(Locale.ROOT).contains(needle)) {
                rowBg = Layout.MATCH_BG;
            }
            final int target = index;
            out.add(layout.row(i, text, number + body, rowBg, Layout.ROW_HOVER, () -> clickLine(target)));
        }

        boolean edit = editable();
        boolean sel = hasSelection() && edit;
        boolean book = session.inBookMode();

        List<Button> row0 = new ArrayList<>();
        row0.add(scroll > 0 ? new Button("▲", () -> scrollBy(-layout.rows(), layout)) : Button.disabled("▲"));
        row0.add(scroll + layout.rows() < doc.lineCount()
                ? new Button("▼", () -> scrollBy(layout.rows(), layout)) : Button.disabled("▼"));
        row0.add(!book ? new Button("Find", this::find) : Button.disabled("Find"));
        row0.add(!book && query != null ? new Button("Next", this::findNext) : Button.disabled("Next"));
        row0.add(edit && doc.canUndo() ? new Button("Undo", this::undo) : Button.disabled("Undo"));
        row0.add(edit && doc.canRedo() ? new Button("Redo", this::redo) : Button.disabled("Redo"));
        row0.add(confirmDiscard ? Button.danger("Discard", this::back) : new Button("Back", this::back));
        layout.buttons(0, row0, out);

        List<Button> row1 = new ArrayList<>();
        row1.add(sel ? new Button("Edit", this::edit) : Button.disabled("Edit"));
        row1.add(edit ? new Button("Insert", this::insertLine) : Button.disabled("Insert"));
        row1.add(edit ? new Button("Blank", this::insertBlank) : Button.disabled("Blank"));
        row1.add(sel ? Button.danger("Delete", this::deleteSelection) : Button.disabled("Delete"));
        row1.add(hasSelection() && !book ? new Button("Copy", this::copy) : Button.disabled("Copy"));
        row1.add(sel ? new Button("Cut", this::cut) : Button.disabled("Cut"));
        row1.add(edit && !session.clipboard().isEmpty() ? new Button("Paste", this::paste) : Button.disabled("Paste"));
        row1.add(sel ? new Button("Duplicate", this::duplicate) : Button.disabled("Duplicate"));
        layout.buttons(1, row1, out);

        List<Button> row2 = new ArrayList<>();
        if (book) {
            row2.add(Button.danger("Cancel book", session::cancelInput));
        } else {
            row2.add(sel && selStart() > 0 ? new Button("Move up", this::moveUp) : Button.disabled("Move up"));
            row2.add(sel && selEnd() < doc.lineCount() - 1 ? new Button("Move down", this::moveDown)
                    : Button.disabled("Move down"));
            row2.add(sel ? new Button("Indent", this::indent) : Button.disabled("Indent"));
            row2.add(sel ? new Button("Outdent", this::outdent) : Button.disabled("Outdent"));
            row2.add(edit ? new Button("Book", this::startBook) : Button.disabled("Book"));
            row2.add(edit && doc.dirty() ? new Button(confirmOverwrite ? "Overwrite" : "Save", this::save)
                    : Button.disabled("Save"));
            if (reloadCommand != null && !doc.dirty()) {
                row2.add(new Button("Reload", this::runReload));
            }
        }
        layout.buttons(2, row2, out);
    }

    // ---- clicking lines ----

    private void clickLine(int line) {
        confirmDiscard = false;
        if (session.inBookMode()) {
            return;
        }
        if (hasSelection() && session.player().isSneaking()) {
            cursor = line;
            session.info("Lines " + (selStart() + 1) + "-" + (selEnd() + 1) + " selected (" + selCount()
                    + "). Sneak-click to change the range.");
            return;
        }
        if (hasSelection() && selCount() == 1 && cursor == line && editable()) {
            editLine(line);
            return;
        }
        anchor = line;
        cursor = line;
        session.info("Ln " + (line + 1) + ": " + doc.line(line).strip());
    }

    // ---- editing ----

    /** Edit retypes one line in chat; with several lines selected it opens them in a book. */
    private void edit() {
        if (selCount() > 1) {
            startBook();
        } else if (hasSelection()) {
            editLine(cursor);
        }
    }

    private void editLine(int line) {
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
                    selectLine(position);
                    changed("Line " + (position + 1) + " inserted.");
                });
    }

    private void insertBlank() {
        int at = insertPosition();
        doc.insertLine(at, "");
        selectLine(at);
        changed("Empty line " + (at + 1) + " inserted.");
    }

    private void deleteSelection() {
        int start = selStart();
        int count = selCount();
        doc.replaceLines(start, count, List.of());
        selectLine(Math.min(start, doc.lineCount() - 1));
        changed(count == 1 ? "Line " + (start + 1) + " deleted." : count + " lines deleted.");
    }

    private void copy() {
        session.setClipboard(doc.lines(selStart(), selCount()));
        session.info(selCount() + " line" + (selCount() == 1 ? "" : "s")
                + " copied. Select where to put them and click Paste (works in other files too).");
    }

    private void cut() {
        int count = selCount();
        session.setClipboard(doc.lines(selStart(), count));
        int start = selStart();
        doc.replaceLines(start, count, List.of());
        selectLine(Math.min(start, doc.lineCount() - 1));
        changed(count + " line" + (count == 1 ? "" : "s") + " cut. Click Paste to put them somewhere else.");
    }

    private void paste() {
        List<String> lines = session.clipboard();
        int at = insertPosition();
        doc.replaceLines(at, 0, lines);
        selectRange(at, at + lines.size() - 1);
        changed(lines.size() + " line" + (lines.size() == 1 ? "" : "s") + " pasted below.");
    }

    private void duplicate() {
        int start = selStart();
        int count = selCount();
        int at = selEnd() + 1;
        doc.replaceLines(at, 0, doc.lines(start, count));
        selectRange(at, at + count - 1);
        changed(count == 1 ? "Line duplicated." : count + " lines duplicated.");
    }

    private void moveUp() {
        int start = selStart();
        int count = selCount();
        List<String> block = new ArrayList<>(doc.lines(start, count));
        block.add(doc.line(start - 1));
        doc.replaceLines(start - 1, count + 1, block);
        anchor--;
        cursor--;
        reveal(selStart(), false);
        changed("Moved up.");
    }

    private void moveDown() {
        int start = selStart();
        int count = selCount();
        List<String> block = new ArrayList<>();
        block.add(doc.line(start + count));
        block.addAll(doc.lines(start, count));
        doc.replaceLines(start, count + 1, block);
        anchor++;
        cursor++;
        reveal(selEnd(), false);
        changed("Moved down.");
    }

    private void indent() {
        String unit = indentUnit();
        doc.replaceLines(selStart(), selCount(), LineTools.indent(doc.lines(selStart(), selCount()), unit));
        changed("Indented by " + describe(unit) + ".");
    }

    private void outdent() {
        List<String> before = doc.lines(selStart(), selCount());
        List<String> after = LineTools.outdent(before, indentUnit());
        if (after.equals(before)) {
            session.info("Nothing to outdent.");
            return;
        }
        doc.replaceLines(selStart(), selCount(), after);
        changed("Outdented.");
    }

    private String indentUnit() {
        int fallback = syntax == Syntax.Kind.YAML || syntax == Syntax.Kind.JSON ? 2 : 4;
        return LineTools.indentUnit(doc.allLines(), fallback);
    }

    private static String describe(String unit) {
        return unit.equals("\t") ? "a tab" : unit.length() + " spaces";
    }

    private void undo() {
        if (doc.undo()) {
            clampSelection();
            changed("Undone.");
        }
    }

    private void redo() {
        if (doc.redo()) {
            clampSelection();
            changed("Redone.");
        }
    }

    // ---- many lines at once (Book and Quill) ----

    /**
     * With a range selected, puts exactly those lines in a book; otherwise the
     * lines from the selected line (or the top of the screen) onward, up to book-lines.
     */
    private void startBook() {
        int start;
        List<String> lines;
        BookPages.Packed packed;
        if (selCount() > 1) {
            start = selStart();
            lines = doc.lines(start, selCount());
            packed = BookPages.pack(lines, lines.size());
            if (packed.lineCount() < lines.size()) {
                session.error("Those " + lines.size() + " lines don't fit in one book; only "
                        + packed.lineCount() + " do. Select fewer lines.");
                return;
            }
        } else {
            start = hasSelection() ? cursor : scroll;
            lines = doc.lines(start, doc.lineCount() - start);
            packed = BookPages.pack(lines, session.config().bookLines());
        }
        if (packed.lineCount() == 0) {
            session.error("Line " + (start + 1) + " is too long for a book page (1024 characters).");
            return;
        }
        final int first = start;
        final int count = packed.lineCount();
        final List<String> original = lines.subList(0, count);
        String title = "Lines " + (first + 1) + "-" + (first + count) + " of " + doc.path().getFileName();
        boolean started = session.startBook(title, packed.pages(), pages -> applyBook(first, count, original, pages));
        if (!started) {
            session.error("Empty one hotbar slot first; the book goes there.");
            return;
        }
        selectRange(first, first + count - 1);
        session.info("Editing lines " + (first + 1) + "-" + (first + count) + " in a book.");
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
        selectRange(start, start + Math.max(0, edited.size() - 1));
        changed("Lines " + (start + 1) + "-" + (start + count) + " replaced with " + edited.size()
                + " lines from the book.");
    }

    // ---- find ----

    private void find() {
        session.requestInput("Type text to find, or :number to go to a line (e.g. :120).", query, typed -> {
            String text = typed.strip();
            if (text.startsWith(":") && text.length() > 1) {
                try {
                    int line = Integer.parseInt(text.substring(1).strip());
                    int target = Math.max(1, Math.min(doc.lineCount(), line)) - 1;
                    anchor = target;
                    cursor = target;
                    reveal(target, true);
                    session.info("Ln " + (target + 1) + ": " + doc.line(target).strip());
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
        int from = hasSelection() ? cursor + 1 : scroll;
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
        anchor = first;
        cursor = first;
        reveal(first, true);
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

    /** New lines go below the selection, or at the end if nothing is selected. */
    private int insertPosition() {
        return hasSelection() ? selEnd() + 1 : doc.lineCount();
    }

    /** A new line copies the indentation of the line above it. */
    private String indentSource(int position) {
        return position > 0 ? doc.line(position - 1) : "";
    }

    /** Scrolls so {@code line} is visible: just enough, or into the middle when {@code center}. */
    private void reveal(int line, boolean center) {
        Layout layout = session.layout();
        int max = Math.max(0, doc.lineCount() - layout.rows());
        if (center) {
            scroll = Math.max(0, Math.min(max, line - layout.rows() / 2));
        } else if (line < scroll) {
            scroll = line;
        } else if (line >= scroll + layout.rows()) {
            scroll = Math.min(max, line - layout.rows() + 1);
        }
    }
}
