package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import io.github.abdullahwajahat.fileeditor.console.ConsoleLog;
import io.github.abdullahwajahat.fileeditor.ui.ElementSpec;
import io.github.abdullahwajahat.fileeditor.ui.FontWidth;
import io.github.abdullahwajahat.fileeditor.ui.Layout;
import io.github.abdullahwajahat.fileeditor.ui.Layout.Button;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandException;

/** The server console, live. */
public final class ConsoleView extends View {
    /** New output is shown every this many ticks. */
    private static final int REFRESH_TICKS = 4;
    private static final int MAX_ROWS = 2000;

    private record Row(String text, NamedTextColor color) {
    }

    private final FileEditorPlugin plugin;
    private final ConsoleLog log;
    private final List<Row> rows = new ArrayList<>();
    private long seen;
    private boolean following = true;
    private int ticks;

    public ConsoleView(EditorSession session, FileEditorPlugin plugin, ConsoleLog log) {
        super(session);
        this.plugin = plugin;
        this.log = log;
        refresh();
        jumpTo(rows.size(), session.layout());
    }

    @Override
    protected int itemCount() {
        return rows.size();
    }

    @Override
    protected int visibleRows(Layout layout) {
        return layout.rows() - 1;
    }

    @Override
    public void scrollTo(int item, Layout layout) {
        super.scrollTo(item, layout);
        following = target() == maxScroll(layout);
    }

    private boolean refresh() {
        Layout layout = session.layout();
        List<ConsoleLog.Line> added = log.since(seen);
        for (ConsoleLog.Line line : added) {
            NamedTextColor color = switch (line.level()) {
                case ERROR -> NamedTextColor.RED;
                case WARN -> NamedTextColor.YELLOW;
                case INFO -> NamedTextColor.WHITE;
            };
            for (String part : FontWidth.wrap(line.text(), layout.innerWidth() - FontWidth.width(" "))) {
                rows.add(new Row(part, color));
            }
            seen = line.number();
        }
        int extra = rows.size() - MAX_ROWS;
        if (extra > 0) {
            rows.subList(0, extra).clear();
            itemsRemovedAbove(extra);
        }
        if (following) {
            scrollTo(rows.size(), layout);
        }
        return !added.isEmpty();
    }

    @Override
    public void tick() {
        if (!plugin.isOwner(session.player())) {
            plugin.sessions().close(session.player());
        } else if (++ticks % REFRESH_TICKS == 0 && refresh()) {
            session.render();
        }
    }

    @Override
    public void build(Layout layout, List<ElementSpec> out) {
        String name = " Console";
        String state = following ? "  live" : "  scrolled up, new output is below";
        out.add(layout.title(Component.text(name, NamedTextColor.GOLD)
                .append(Component.text(state, following ? NamedTextColor.GREEN : NamedTextColor.GRAY)), name + state));

        int visible = visibleRows(layout);
        for (int i = 0; i < visible; i++) {
            int index = scroll + i;
            if (index < rows.size()) {
                String text = " " + rows.get(index).text();
                out.add(layout.row(i, Component.text(text, rows.get(index).color()), text, Layout.ROW_BG, 0, null));
            } else {
                out.add(layout.row(i, Component.empty(), "", Layout.ROW_BG, 0, null));
            }
        }

        boolean typing = session.awaitingInput();
        String input = typing ? " > Type the command in chat, without /" : " > Click here to type a command";
        out.add(layout.row(visible, Component.text(input, typing ? NamedTextColor.AQUA : NamedTextColor.GREEN), input,
                Layout.SELECTED_BG, Layout.ROW_HOVER, this::askForCommand));

        List<Button> buttons = new ArrayList<>();
        buttons.add(Button.when("▲", scroll > 0, () -> scrollBy(-visible, layout)));
        buttons.add(Button.when("▼", !following, () -> scrollBy(visible, layout)));
        buttons.add(Button.when("Latest", !following, () -> scrollBy(rows.size(), layout)));
        buttons.add(Button.when("Cancel typing", typing, session::cancelInput));
        buttons.add(new Button("Close", session::requestClose));
        layout.buttons(0, buttons, out);
    }

    private void askForCommand() {
        if (!session.awaitingInput()) {
            session.requestInput("Type a console command in chat, without /.", null, this::run);
        }
    }

    private void run(String typed) {
        // The page may have been left, or access lost, between typing and now.
        if (session.view() != this || !plugin.isOwner(session.player())) {
            return;
        }
        String command = typed.strip();
        while (command.startsWith("/")) {
            command = command.substring(1).strip();
        }
        if (command.isEmpty()) {
            return;
        }
        plugin.getLogger().info(session.player().getName() + " runs as console: " + command);
        following = true;
        session.info("Ran: " + command);
        try {
            if (!plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(), command)) {
                session.error("Unknown command: " + command);
            }
        } catch (CommandException e) {
            session.error("The command failed: " + command);
            plugin.getLogger().log(Level.WARNING, "Console command failed: " + command, e);
        }
        refresh();
    }
}
