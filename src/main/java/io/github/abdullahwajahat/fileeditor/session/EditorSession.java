package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import io.github.abdullahwajahat.fileeditor.config.EditorConfig;
import io.github.abdullahwajahat.fileeditor.files.FileAccess;
import io.github.abdullahwajahat.fileeditor.ui.ElementSpec;
import io.github.abdullahwajahat.fileeditor.ui.FontWidth;
import io.github.abdullahwajahat.fileeditor.ui.Layout;
import io.github.abdullahwajahat.fileeditor.ui.Screen;
import io.github.abdullahwajahat.fileeditor.ui.ScrollBar;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.WritableBookMeta;
import org.bukkit.persistence.PersistentDataType;

/** One player's open editor: their screen, the current view, any chat prompt and any book edit. */
public final class EditorSession {
    private static final long CLICK_COOLDOWN_MS = 120;
    private static final long DOUBLE_SNEAK_MS = 350;

    private final FileEditorPlugin plugin;
    private final Player player;
    private final Screen screen;
    private View view;
    private String statusText = "";
    private NamedTextColor statusColor = NamedTextColor.GRAY;
    private volatile Prompt pendingInput;
    /** The last chat message taken as an answer, so the second chat event for it is hidden too. */
    private String claimedText;
    private long claimedAt;
    private BookEdit bookEdit;
    private List<String> clipboard = List.of();
    private long lastClick;
    private long lastSneak;
    private final ScrollDrag drag = new ScrollDrag();
    private boolean wasOnBar;
    /** The hotbar slot to put back when the screen closes; scrolling moves it. */
    private final int originalSlot;

    /** @param typedOnly only takes chat the player's own client sent, and ends if another page is shown */
    private record Prompt(Consumer<String> handler, boolean typedOnly) {
    }

    /** A Book and Quill handed to the player; its pages replace lines once they click Done. */
    private record BookEdit(Consumer<List<String>> onDone, int slot, int previousSlot) {
    }

    public EditorSession(FileEditorPlugin plugin, Player player) {
        this.plugin = plugin;
        this.player = player;
        EditorConfig c = plugin.editorConfig();
        this.screen = new Screen(plugin, player, c.distance(), c.scale(), c.cursor());
        this.originalSlot = player.getInventory().getHeldItemSlot();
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

    /** Everyone in allowed-players can edit; nobody else ever gets a session. */
    public boolean canEdit() {
        return plugin.isAllowed(player);
    }

    /** Lines copied or cut with Copy/Cut, kept while the screen is open (also across files). */
    public List<String> clipboard() {
        return clipboard;
    }

    public void setClipboard(List<String> lines) {
        clipboard = List.copyOf(lines);
    }

    public Layout layout() {
        return new Layout(config().width(), config().visibleRows());
    }

    public View view() {
        return view;
    }

    public void show(View next) {
        Prompt prompt = pendingInput;
        if (view != next && prompt != null && prompt.typedOnly()) {
            pendingInput = null;
        }
        drag.stop();
        view = next;
        render();
    }

    public void render() {
        Layout layout = layout();
        List<ElementSpec> out = new ArrayList<>();
        view.build(layout, out);
        String text;
        NamedTextColor color;
        if (pendingInput != null) {
            text = "Waiting for your chat message... (/files cancel to stop)";
            color = NamedTextColor.AQUA;
        } else if (bookEdit != null) {
            text = "Right-click the book in your hand, edit it, then click Done.";
            color = NamedTextColor.AQUA;
        } else if (drag.active()) {
            text = drag.held() ? "Scrolling. Let go of the button to stop." : "Scrolling. Click again to let go.";
            color = NamedTextColor.AQUA;
        } else if (wasOnBar) {
            text = "Hold right-click and drag, or left-click to grab and again to let go.";
            color = NamedTextColor.GRAY;
        } else {
            text = statusText;
            color = statusColor;
        }
        String fitted = FontWidth.fit(" " + text, layout.innerWidth());
        out.add(layout.status(Component.text(fitted, color), fitted));
        layout.scrollBar(view.scrollBar(layout), drag.active(), out);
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
        statusText = message;
        statusColor = color;
    }

    // ---- input from the listener ----

    /** A click, or (right button only) the repeat the client sends while it is held. */
    public void click(boolean right) {
        Layout layout = layout();
        ScrollBar bar = view.scrollBar(layout);
        Double y = screen.pointerY();
        boolean onBar = y != null && bar.needed() && bookEdit == null && Layout.isScrollBar(screen.hovered());
        if (drag.press(right, onBar ? bar : null, y == null ? 0 : layout.contentRowAt(y))) {
            render();
            return;
        }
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
        if (view != null) {
            tickScroll();
            // Last, because the view may close this session.
            view.tick();
        }
    }

    /** Follows a drag of the scroll bar and moves the view a step toward where it was scrolled to. */
    private void tickScroll() {
        boolean wasDragging = drag.active();
        drag.tick();
        Layout layout = layout();
        Double y = screen.pointerY();
        if (drag.active()) {
            ScrollBar bar = view.scrollBar(layout);
            if (!bar.needed() || bookEdit != null || y == null && !drag.held()) {
                drag.stop();
            } else if (y != null) {
                view.scrollTo(drag.scrollFor(bar, layout.contentRowAt(y)), layout);
            }
        }
        boolean onBar = Layout.isScrollBar(screen.hovered());
        screen.setGrip(bookEdit == null && (drag.active() || onBar));
        boolean changed = onBar != wasOnBar || wasDragging != drag.active();
        wasOnBar = onBar;
        if (view.glide(layout) || changed) {
            render();
        }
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
        request(prompt, suggestion, new Prompt(handler, false));
    }

    /**
     * Like {@link #requestInput}, but only takes what the player types themselves,
     * never chat another plugin sends as them (such as Essentials' /sudo).
     */
    public void requestTypedInput(String prompt, Consumer<String> handler) {
        request(prompt, null, new Prompt(handler, true));
    }

    private void request(String prompt, String suggestion, Prompt pending) {
        pendingInput = pending;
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
    }

    /**
     * Called by both chat events (off the main thread) for every message the
     * player sends. Returns true if the message answers a prompt, in which case
     * the caller must cancel the event so no other plugin (Discord bridges,
     * chat loggers) shows or relays it.
     *
     * <p>Paper fires the old AsyncPlayerChatEvent and then the new AsyncChatEvent
     * for the same message. The first one to arrive takes the answer; the second
     * recognises the same text and is cancelled too, without using it twice.
     *
     * @param typed true if the player's client sent it. That chat is handled off the
     *              main thread; chat a plugin sends as the player is not.
     */
    public synchronized boolean claimChat(String text, boolean typed) {
        long now = System.currentTimeMillis();
        if (claimedText != null && now - claimedAt < 2000 && claimedText.equals(text)) {
            claimedText = null;
            return true;
        }
        Prompt prompt = pendingInput;
        if (prompt == null || prompt.typedOnly() && !typed) {
            return false;
        }
        pendingInput = null;
        claimedText = text;
        claimedAt = now;
        plugin.getServer().getScheduler().runTask(plugin, () -> deliverInput(prompt.handler(), text));
        return true;
    }

    /** Runs on the main thread with the player's answer. */
    private void deliverInput(Consumer<String> handler, String text) {
        if (plugin.sessions().get(player) != this) {
            return;
        }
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

    /** Cancels a chat prompt or a book edit, whichever is active. */
    public void cancelInput() {
        boolean cancelled = false;
        if (pendingInput != null) {
            pendingInput = null;
            cancelled = true;
        }
        if (bookEdit != null) {
            endBook();
            cancelled = true;
        }
        if (cancelled) {
            info("Cancelled.");
            render();
        }
    }

    // ---- Book and Quill editing ----

    public boolean inBookMode() {
        return bookEdit != null;
    }

    /**
     * Puts a Book and Quill with {@code pages} in an empty hotbar slot and
     * selects it. {@code onDone} gets the edited pages when the player clicks Done.
     * Returns false if the hotbar is full.
     */
    public boolean startBook(String title, List<String> pages, Consumer<List<String>> onDone) {
        PlayerInventory inv = player.getInventory();
        int held = inv.getHeldItemSlot();
        int slot = isEmpty(inv.getItem(held)) ? held : -1;
        for (int i = 0; i < 9 && slot < 0; i++) {
            if (isEmpty(inv.getItem(i))) {
                slot = i;
            }
        }
        if (slot < 0) {
            return false;
        }
        ItemStack book = new ItemStack(Material.WRITABLE_BOOK);
        book.editMeta(WritableBookMeta.class, meta -> {
            meta.setPages(pages);
            meta.displayName(Component.text(title, NamedTextColor.GOLD));
            meta.getPersistentDataContainer().set(plugin.bookKey(), PersistentDataType.BYTE, (byte) 1);
        });
        inv.setItem(slot, book);
        bookEdit = new BookEdit(onDone, slot, held);
        inv.setHeldItemSlot(slot);
        player.sendMessage(Component.text("[FileEditor] ", NamedTextColor.GOLD)
                .append(Component.text("Right-click the book in your hand, edit the text, then click Done. ",
                        NamedTextColor.WHITE))
                .append(Component.text("[Cancel]", NamedTextColor.RED)
                        .clickEvent(ClickEvent.runCommand("/files cancel"))));
        return true;
    }

    /** Called (on the main thread) with the pages from the book the player finished. */
    public void finishBook(List<String> pages) {
        BookEdit edit = bookEdit;
        if (edit == null) {
            return;
        }
        endBook();
        try {
            edit.onDone().accept(pages);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Error applying a FileEditor book", e);
            error("Something went wrong; see the server console.");
        }
        if (plugin.sessions().get(player) == this) {
            render();
        }
    }

    /** Takes the editor book back and reselects the slot the player had before. */
    private void endBook() {
        BookEdit edit = bookEdit;
        bookEdit = null;
        plugin.removeEditorBooks(player);
        if (edit != null && player.getInventory().getHeldItemSlot() == edit.slot()) {
            player.getInventory().setHeldItemSlot(edit.previousSlot());
        }
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir() || item.getAmount() <= 0;
    }

    /** Asks the current view, then closes the session if it agrees. */
    public void requestClose() {
        if (view.confirmLeave()) {
            plugin.sessions().close(player);
        }
    }

    /** Removes the screen and any editor book. Use {@link SessionManager#close} rather than calling this. */
    void destroy() {
        pendingInput = null;
        if (bookEdit != null) {
            endBook();
        }
        player.getInventory().setHeldItemSlot(originalSlot);
        screen.destroy();
    }
}
