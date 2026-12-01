package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import io.github.abdullahwajahat.fileeditor.ui.Screen;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.meta.WritableBookMeta;

/**
 * Turns normal player actions into screen input while a screen is open:
 * clicking presses what you look at, scrolling the hotbar scrolls, a double
 * sneak re-centres, and chat answers prompts. Clicks are cancelled so they
 * don't break blocks or hit mobs. Also keeps the editor's Book and Quill from
 * leaving the player's hotbar.
 */
public final class InputListener implements Listener {
    private final FileEditorPlugin plugin;

    public InputListener(FileEditorPlugin plugin) {
        this.plugin = plugin;
    }

    private EditorSession session(Player player) {
        return plugin.sessions().get(player);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        EditorSession session = session(event.getPlayer());
        if (session == null || event.getAction() == Action.PHYSICAL) {
            return;
        }
        // Right-clicking the editor book must reach the game so the book opens.
        if (session.inBookMode() && event.getAction().isRightClick() && plugin.isEditorBook(event.getItem())) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.OFF_HAND) {
            session.click(event.getAction().isRightClick());
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        EditorSession session = session(event.getPlayer());
        if (session == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) {
            session.click(true);
        }
    }

    /** Left-clicking while a mob is in reach is an attack, not an interact. */
    @EventHandler(priority = EventPriority.LOW)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player) {
            EditorSession session = session(player);
            if (session != null) {
                event.setCancelled(true);
                session.click(false);
            }
        }
    }

    /** Comes before the damage, and also for things that can't be damaged, like the scroll bar's hitbox. */
    @EventHandler(priority = EventPriority.LOW)
    public void onPreAttack(PrePlayerAttackEntityEvent event) {
        EditorSession session = session(event.getPlayer());
        if (session != null) {
            event.setCancelled(true);
            session.click(false);
        }
    }

    /** The scroll bar's hitbox is around the player's head; arrows must not stop at it. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (event.getHitEntity() instanceof Interaction hit && hit.getScoreboardTags().contains(Screen.TAG)) {
            event.setCancelled(true);
        }
    }

    /** Backup for creative mode, where a click can break a block instantly. */
    @EventHandler(priority = EventPriority.LOW)
    public void onBreak(BlockBreakEvent event) {
        if (session(event.getPlayer()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onScroll(PlayerItemHeldEvent event) {
        EditorSession session = session(event.getPlayer());
        if (session == null) {
            return;
        }
        // Otherwise the slot really moves and is put back when the screen closes. Cancelling
        // would make the server count a fast scroll's next steps from a slot the client has left.
        if (session.inBookMode()) {
            event.setCancelled(true);
        }
        int delta = event.getNewSlot() - event.getPreviousSlot();
        if (delta > 4) {
            delta -= 9;
        } else if (delta < -4) {
            delta += 9;
        }
        if (delta != 0) {
            session.scroll(delta);
        }
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent event) {
        EditorSession session = session(event.getPlayer());
        if (session != null && event.isSneaking()) {
            session.sneak();
        }
    }

    /**
     * Answers to chat prompts must never reach other players or other plugins
     * (Discord bridges such as DiscordSRV, chat loggers). Paper fires the old
     * AsyncPlayerChatEvent first and the new AsyncChatEvent after it, and many
     * bridges listen to the old one, so the answer is cancelled in both, at the
     * earliest priority, before any other plugin sees it.
     */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLegacyChat(org.bukkit.event.player.AsyncPlayerChatEvent event) {
        EditorSession session = session(event.getPlayer());
        if (session != null && session.claimChat(event.getMessage(), event.isAsynchronous())) {
            event.setCancelled(true);
            try {
                event.getRecipients().clear();
            } catch (UnsupportedOperationException ignored) {
                // Some forks make the set read-only; cancelling is what matters.
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        EditorSession session = session(event.getPlayer());
        if (session == null) {
            return;
        }
        String text = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        if (session.claimChat(text, event.isAsynchronous())) {
            event.setCancelled(true);
            try {
                event.viewers().clear();
            } catch (UnsupportedOperationException ignored) {
                // Read-only on some forks; cancelling is what matters.
            }
        }
    }

    // ---- the editor's Book and Quill ----

    /** The player clicked Done (or Sign) in the editor book: take its pages, never change the item. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onEditBook(PlayerEditBookEvent event) {
        if (!plugin.isEditorBook(event.getPreviousBookMeta())) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        // Read through WritableBookMeta: its plain-text getPages() is not deprecated.
        WritableBookMeta edited = event.getNewBookMeta();
        List<String> pages = List.copyOf(edited.getPages());
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            EditorSession session = session(player);
            if (session != null && session.inBookMode()) {
                session.finishBook(pages);
            } else {
                plugin.removeEditorBooks(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (plugin.isEditorBook(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryClick(InventoryClickEvent event) {
        boolean involvesBook = plugin.isEditorBook(event.getCurrentItem()) || plugin.isEditorBook(event.getCursor());
        if (!involvesBook && event.getClick() == ClickType.NUMBER_KEY && event.getWhoClicked() instanceof Player p) {
            involvesBook = plugin.isEditorBook(p.getInventory().getItem(event.getHotbarButton()));
        }
        if (!involvesBook && event.getClick() == ClickType.SWAP_OFFHAND && event.getWhoClicked() instanceof Player p) {
            involvesBook = plugin.isEditorBook(p.getInventory().getItemInOffHand());
        }
        if (involvesBook) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (plugin.isEditorBook(event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (plugin.isEditorBook(event.getMainHandItem()) || plugin.isEditorBook(event.getOffHandItem())) {
            event.setCancelled(true);
        }
    }

    /** Removes an editor book left over from a crash or restart. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.removeEditorBooks(event.getPlayer());
    }

    // ---- closing ----

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.sessions().close(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(plugin::isEditorBook);
        plugin.sessions().close(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        EditorSession session = session(event.getPlayer());
        if (session != null) {
            session.recenter();
        }
    }
}
