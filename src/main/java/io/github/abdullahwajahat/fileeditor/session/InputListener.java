package io.github.abdullahwajahat.fileeditor.session;

import io.github.abdullahwajahat.fileeditor.FileEditorPlugin;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Turns normal player actions into screen input while a screen is open:
 * clicking presses what you look at, scrolling the hotbar scrolls, a double
 * sneak re-centres, and chat answers prompts. Clicks are cancelled so they
 * don't break blocks or hit mobs.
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
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.OFF_HAND) {
            session.click();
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
            session.click();
        }
    }

    /** Left-clicking while a mob is in reach is an attack, not an interact. */
    @EventHandler(priority = EventPriority.LOW)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player) {
            EditorSession session = session(player);
            if (session != null) {
                event.setCancelled(true);
                session.click();
            }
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
        event.setCancelled(true);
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

    /** Runs off the main thread; the message is handed to the main thread. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        EditorSession session = session(event.getPlayer());
        if (session == null || !session.awaitingInput()) {
            return;
        }
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (plugin.sessions().get(event.getPlayer()) == session) {
                session.submitInput(text);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.sessions().close(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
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
