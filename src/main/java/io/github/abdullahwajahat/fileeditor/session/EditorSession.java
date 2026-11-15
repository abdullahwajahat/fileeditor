package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.ui.ElementSpec;
import io.github.abdullahwajahat.fileeditor.ui.Layout;
import io.github.abdullahwajahat.fileeditor.ui.Screen;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** One player's open editor: their screen, the current view and any chat prompt. */
public final class EditorSession {
    private static final long CLICK_COOLDOWN_MS = 120;
    private static final long DOUBLE_SNEAK_MS = 350;

    private final FileEditorPlugin plugin;
    private final Player player;
    private final Screen screen;
    private View view;
    private Component status = Component.empty();
    private String statusPlain = "";
    private volatile Consumer<String> pendingInput;
    private long lastClick;
    private long lastSneak;

    public EditorSession(FileEditorPlugin plugin, Player player) {
        this.plugin = plugin;
        this.player = player;
        EditorConfig c = plugin.editorConfig();
        this.screen = new Screen(plugin, player, c.distance(), c.scale(), c.cursor());
    }

    public Player player() {
        return player;
    }

    public FileAccess files() {
        return plugin.files();
    }

    public EditorConfig config() {
        return plugin.editorConfig();
    }

    public boolean canEdit() {
        return player.hasPermission("fileeditor.edit");
    }

    public Layout layout() {
        return new Layout(config().width(), config().visibleRows());
    }

    public View view() {
        return view;
    }

    public void show(View next) {
        view = next;
        render();
    }

    public void render() {
        Layout layout = layout();
        List<ElementSpec> out = new ArrayList<>();
        view.build(layout, out);
        Component statusText = pendingInput != null
                ? Component.text(" Waiting for your chat message...", NamedTextColor.AQUA)
                : Component.text(" ").append(status);
        out.add(layout.status(statusText, " " + (pendingInput != null ? "Waiting for your chat message..." : statusPlain)));
        screen.render(out);
    }

    public void info(String message) {
        setStatus(message, NamedTextColor.GRAY);
    }

    public void success(String message) {
        setStatus(message, NamedTextColor.GREEN);
    }

    public void error(String message) {
        setStatus(message, NamedTextColor.RED);
    }

    private void setStatus(String message, NamedTextColor color) {
        statusPlain = message;
        status = Component.text(message, color);
    }

    // ---- input from the listener ----

    public void click() {
        long now = System.currentTimeMillis();
        if (now - lastClick < CLICK_COOLDOWN_MS) {
            return;
        }
        lastClick = now;
        ElementSpec target = screen.hovered();
        if (target == null) {
            return;
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.35f, 1.6f);
        try {
            target.action().run();
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Error handling a FileEditor click", e);
            error("Something went wrong; see the server console.");
        }
        if (plugin.sessions().get(player) == this) {
            render();
        }
    }

    public void scroll(int notches) {
        view.scrollBy(notches * config().scrollLines(), layout());
        render();
    }

    /** Re-centres the screen on a quick double sneak. */
    public void sneak() {
        long now = System.currentTimeMillis();
        if (now - lastSneak < DOUBLE_SNEAK_MS) {
            recenter();
            lastSneak = 0;
        } else {
            lastSneak = now;
        }
    }

    public void recenter() {
        screen.recenter();
    }

    public void tick() {
        if (screen.drift() > config().followDistance()) {
            screen.recenter();
        }
        screen.updatePointer();
    }

    // ---- chat prompts ----

    public boolean awaitingInput() {
        return pendingInput != null;
    }

    /**
     * Asks the player to type something in chat. {@code suggestion}, if given,
     * is offered as a clickable link that puts that text in their chat box.
     */
    public void requestInput(String prompt, String suggestion, Consumer<String> handler) {
        pendingInput = handler;
        Component message = Component.text("[FileEditor] ", NamedTextColor.GOLD)
                .append(Component.text(prompt, NamedTextColor.WHITE));
        Component actions = Component.text("  ");
        if (suggestion != null && !suggestion.isEmpty()) {
            String text = suggestion.length() > 256 ? suggestion.substring(0, 256) : suggestion;
            actions = actions.append(Component.text("[Put current text in chat box]", NamedTextColor.AQUA)
                    .clickEvent(ClickEvent.suggestCommand(text))
                    .hoverEvent(HoverEvent.showText(Component.text("Open chat (T), then click this to edit the text."))))
                    .append(Component.text(" "));
        }
        actions = actions.append(Component.text("[Cancel]", NamedTextColor.RED)
                .clickEvent(ClickEvent.runCommand("/files cancel")));
        player.sendMessage(message);
        player.sendMessage(actions);
        player.sendMessage(Component.text("  Tip: start with ^4 to indent by 4 spaces, or send ^ alone for an empty line.",
                NamedTextColor.DARK_GRAY));
    }

    /** Runs on the main thread with the player's chat message. */
    public void submitInput(String text) {
        Consumer<String> handler = pendingInput;
        if (handler == null) {
            return;
        }
        pendingInput = null;
        try {
            handler.accept(text);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Error handling FileEditor chat input", e);
            error("Something went wrong; see the server console.");
        }
        if (plugin.sessions().get(player) == this) {
            render();
        }
    }

    public void cancelInput() {
        if (pendingInput != null) {
            pendingInput = null;
            info("Cancelled.");
            render();
        }
    }

    /** Asks the current view, then closes the session if it agrees. */
    public void requestClose() {
        if (view.confirmLeave()) {
            plugin.sessions().close(player);
        }
    }

    /** Removes the screen. Use {@link SessionManager#close} rather than calling this directly. */
    void destroy() {
        pendingInput = null;
        screen.destroy();
    }
}
