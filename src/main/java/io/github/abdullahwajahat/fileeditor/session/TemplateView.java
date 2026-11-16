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
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/** The New file screen: pick a type, then type a name in chat. The file is created on Save. */
public final class TemplateView extends View {
    private final Path dir;

    public TemplateView(EditorSession session, Path dir) {
        super(session);
        this.dir = dir;
    }

    @Override
    protected int itemCount() {
        return Templates.ALL.size();
    }

    @Override
    public void build(Layout layout, List<ElementSpec> out) {
        String title = FontWidth.fit(" New file in /" + session.files().relative(dir) + " - pick a type",
                layout.innerWidth());
        out.add(layout.title(Component.text(title, NamedTextColor.GOLD), title));
        for (int i = 0; i < layout.rows(); i++) {
            int index = scroll + i;
            int bg = i % 2 == 0 ? Layout.ROW_BG : Layout.ROW_ALT_BG;
            if (index >= Templates.ALL.size()) {
                out.add(layout.row(i, Component.empty(), "", bg, 0, null));
                continue;
            }
            Templates.Template template = Templates.ALL.get(index);
            String label = "  + " + template.label();
            out.add(layout.row(i,
                    Component.text(label, Syntax.fileColor("x" + template.extension())),
                    label, bg, Layout.ROW_HOVER, () -> pick(template)));
        }
        layout.buttons(0, List.of(new Button("Back", () -> session.show(new BrowserView(session, dir)))), out);
    }

    private void pick(Templates.Template template) {
        String hint = template.extension().isEmpty() ? "" : " (" + template.extension() + " is added if you leave it out)";
        session.requestInput("Type a name for the new file in chat" + hint + ".", null, typed -> {
            try {
                String name = FileAccess.checkName(template.fileName(typed));
                TextDocument doc = session.files().createBlank(dir.resolve(name).normalize(),
                        template.linesFor(name));
                session.info("New file " + doc.relativePath() + ". Edit it, then click Save to create it.");
                session.show(new EditorView(session, doc, dir));
            } catch (FileAccessException e) {
                session.error(e.getMessage());
            }
        });
    }
}
