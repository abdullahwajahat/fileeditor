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

/**
 * The server console, live. The last row is an input line: click it, type a command
 * in chat, and it runs as the console. For owners only (players in allowed-players);
 * that is checked when the page opens, every tick, and again before a command runs.
 */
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
    /** True while showing the newest output; scrolling up stops it, so lines don't move while being read. */
    private boolean following = true;
    private int ticks;

    public ConsoleView(EditorSession session, FileEditorPlugin plugin, ConsoleLog log) {
        super(session);
        this.plugin = plugin;
        this.log = log;
        refresh();
    }

    @Override
    protected int itemCount() {
        return rows.size();
    }

    /** One content row is the input line. */
    private static int visibleRows(Layout layout) {
        return layout.rows() - 1;
    }

    private int lastScroll(Layout layout) {
        return Math.max(0, rows.size() - visibleRows(layout));
    }

    @Override
    public void scrollBy(int delta, Layout layout) {
        int last = lastScroll(layout);
        scroll = Math.max(0, Math.min(last, scroll + delta));
        following = scroll == last;
    }

    /** Takes in new output. Returns false if there was none. */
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
            scroll = Math.max(0, scroll - extra);
        }
        if (following) {
            scroll = lastScroll(layout);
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
        buttons.add(scroll > 0 ? new Button("▲", () -> scrollBy(-visible, layout)) : Button.disabled("▲"));
        buttons.add(!following ? new Button("▼", () -> scrollBy(visible, layout)) : Button.disabled("▼"));
        buttons.add(!following ? new Button("Latest", () -> scrollBy(rows.size(), layout)) : Button.disabled("Latest"));
        buttons.add(typing ? new Button("Cancel typing", session::cancelInput) : Button.disabled("Cancel typing"));
        buttons.add(new Button("Close", session::requestClose));
        layout.buttons(0, buttons, out);
    }

    private void askForCommand() {
        if (!session.awaitingInput()) {
            session.requestTypedInput("Type a console command in chat, without /.", this::run);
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
