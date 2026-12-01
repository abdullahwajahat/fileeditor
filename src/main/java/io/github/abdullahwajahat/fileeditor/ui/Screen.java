package io.github.abdullahwajahat.fileeditor.ui;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * A flat, upright panel of text displays floating in front of one player.
 *
 * <p>The displays are hidden from everyone else ({@code setVisibleByDefault(false)}
 * plus {@code showEntity}) and never saved to the world. Each tick the player's
 * line of sight is intersected with the panel's plane; the clickable element
 * under that point is the "hovered" one, and a click runs its action.
 */
public final class Screen {
    /** Scoreboard tag on every display, so strays are easy to find with /kill @e[tag=...]. */
    public static final String TAG = "fileeditor_display";
    /** One font pixel of a text display at scale 1 is 1/40 of a block. */
    private static final double BLOCKS_PER_PIXEL = 1.0 / 40.0;
    private static final int LINE_HEIGHT = 10;
    /** Width and height of the hitbox, in blocks. */
    private static final float GRIP_SIZE = 2f;

    private final Plugin plugin;
    private final Player player;
    private final double distance;
    private final float scale;
    private final double k;
    private final boolean showCursor;

    private World world;
    private Vector origin;
    private Vector right;
    private final Vector up = new Vector(0, 1, 0);
    private Vector normal;
    private float displayYaw;
    private Vector eyeAtOpen;

    private final Map<String, Element> elements = new LinkedHashMap<>();
    private Element hovered;
    private TextDisplay cursor;
    private Vector cursorPos;
    private boolean cursorVisible;
    private Interaction grip;

    private static final class Element {
        ElementSpec spec;
        TextDisplay display;
        boolean hovered;
        int appliedColor;

        boolean contains(double px, double py) {
            double half = spec.width() / 2.0;
            return px >= spec.x() - half && px <= spec.x() + half
                    && py >= spec.y() && py <= spec.y() + LINE_HEIGHT + 1;
        }
    }

    public Screen(Plugin plugin, Player player, double distance, float scale, boolean showCursor) {
        this.plugin = plugin;
        this.player = player;
        this.distance = distance;
        this.scale = scale;
        this.k = BLOCKS_PER_PIXEL * scale;
        this.showCursor = showCursor;
        place();
    }

    /** Moves the panel back in front of the player, facing them. */
    public void recenter() {
        despawnAll();
        place();
        for (Element el : elements.values()) {
            el.display = spawn(el.spec, el.hovered && el.spec.clickable() ? el.spec.hover() : el.spec.background());
            el.appliedColor = currentColor(el);
        }
        updatePointer();
    }

    /** How far the player's eyes have moved since the panel was placed. */
    public double drift() {
        Location eye = player.getEyeLocation();
        if (eye.getWorld() != world) {
            return Double.MAX_VALUE;
        }
        return eye.toVector().distance(eyeAtOpen);
    }

    /** Shows exactly these elements, reusing displays whose key is unchanged. */
    public void render(List<ElementSpec> specs) {
        Set<String> keep = new HashSet<>();
        for (ElementSpec spec : specs) {
            keep.add(spec.key());
            Element el = elements.get(spec.key());
            if (el == null || el.display == null || !el.display.isValid()) {
                if (el != null && el.display != null) {
                    el.display.remove();
                }
                el = new Element();
                el.spec = spec;
                el.display = spawn(spec, spec.background());
                el.appliedColor = spec.background();
                elements.put(spec.key(), el);
                continue;
            }
            ElementSpec old = el.spec;
            el.spec = spec;
            if (!old.text().equals(spec.text())) {
                el.display.text(spec.text());
            }
            if (old.x() != spec.x() || old.y() != spec.y()) {
                el.display.teleport(locationAt(spec.x(), spec.y()));
            }
            applyColor(el);
        }
        Iterator<Map.Entry<String, Element>> it = elements.entrySet().iterator();
        while (it.hasNext()) {
            Element el = it.next().getValue();
            if (!keep.contains(el.spec.key())) {
                if (el == hovered) {
                    hovered = null;
                }
                if (el.display != null) {
                    el.display.remove();
                }
                it.remove();
            }
        }
        updatePointer();
    }

    /** The clickable element under the player's crosshair, or null. */
    public ElementSpec hovered() {
        return hovered == null ? null : hovered.spec;
    }

    /** Recomputes what the player is looking at. Call every tick. */
    public void updatePointer() {
        double[] hit = pointer();
        Element found = null;
        if (hit != null) {
            for (Element el : elements.values()) {
                if (el.spec.clickable() && el.contains(hit[0], hit[1])) {
                    found = el;
                    break;
                }
            }
        }
        if (found != hovered) {
            if (hovered != null) {
                hovered.hovered = false;
                applyColor(hovered);
            }
            hovered = found;
            if (found != null) {
                found.hovered = true;
                applyColor(found);
            }
        }
        moveCursor(hit);
    }

    /** How high on the panel the player is looking, in pixels; null if they look away from it. */
    public Double pointerY() {
        double[] hit = pointer();
        return hit == null ? null : hit[1];
    }

    /**
     * Puts an invisible hitbox around the player's head, or takes it away. With their
     * eyes inside it, every click reaches the server wherever they look, and holding
     * the right button repeats the click, which is how a drag is noticed.
     */
    public void setGrip(boolean on) {
        if (!on) {
            if (grip != null) {
                grip.remove();
                grip = null;
            }
            return;
        }
        Location at = player.getEyeLocation().subtract(0, GRIP_SIZE / 2, 0);
        if (grip != null && grip.isValid() && grip.getWorld() == at.getWorld()) {
            if (grip.getLocation().distanceSquared(at) > 0.04) {
                grip.teleport(at);
            }
            return;
        }
        setGrip(false);
        grip = at.getWorld().spawn(at, Interaction.class, i -> {
            i.setPersistent(false);
            i.setVisibleByDefault(false);
            i.addScoreboardTag(TAG);
            i.setInteractionWidth(GRIP_SIZE);
            i.setInteractionHeight(GRIP_SIZE);
            i.setResponsive(false);
        });
        player.showEntity(plugin, grip);
    }

    /** Removes every display. The screen can't be used afterwards. */
    public void destroy() {
        despawnAll();
        elements.clear();
        hovered = null;
    }

    // ---- geometry ----

    private void place() {
        Location eye = player.getEyeLocation();
        world = eye.getWorld();
        eyeAtOpen = eye.toVector();
        float yaw = eye.getYaw();
        double rad = Math.toRadians(yaw);
        Vector forward = new Vector(-Math.sin(rad), 0, Math.cos(rad));
        origin = eye.toVector().add(forward.clone().multiply(distance));
        right = new Vector(-forward.getZ(), 0, forward.getX());
        normal = forward.clone().multiply(-1);
        // A text display's front faces along its yaw, so turn it to face the player.
        displayYaw = yaw + 180f;
    }

    private Location locationAt(double x, double y) {
        Vector v = origin.clone().add(right.clone().multiply(x * k)).add(up.clone().multiply(y * k));
        return new Location(world, v.getX(), v.getY(), v.getZ(), displayYaw, 0f);
    }

    /** Screen coordinates (pixels) of the crosshair on the panel, or null if not looking at it. */
    private double[] pointer() {
        Location eye = player.getEyeLocation();
        if (eye.getWorld() != world) {
            return null;
        }
        Vector o = eye.toVector();
        Vector d = eye.getDirection();
        double denom = d.dot(normal);
        if (denom > -1e-6) {
            return null;
        }
        double t = origin.clone().subtract(o).dot(normal) / denom;
        if (t <= 0 || t > 16) {
            return null;
        }
        Vector rel = o.add(d.multiply(t)).subtract(origin);
        return new double[] {rel.dot(right) / k, rel.dot(up) / k};
    }

    // ---- entities ----

    private TextDisplay spawn(ElementSpec spec, int argb) {
        TextDisplay display = world.spawn(locationAt(spec.x(), spec.y()), TextDisplay.class, d -> {
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.addScoreboardTag(TAG);
            d.setBillboard(Display.Billboard.FIXED);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(scale, scale, scale), new AxisAngle4f()));
            d.setLineWidth(10_000);
            d.setShadowed(false);
            d.setDefaultBackground(false);
            d.setBackgroundColor(Color.fromARGB(argb));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(0);
            d.text(spec.text());
        });
        player.showEntity(plugin, display);
        return display;
    }

    private int currentColor(Element el) {
        return el.hovered && el.spec.clickable() ? el.spec.hover() : el.spec.background();
    }

    private void applyColor(Element el) {
        int color = currentColor(el);
        if (color != el.appliedColor && el.display != null) {
            el.display.setBackgroundColor(Color.fromARGB(color));
            el.appliedColor = color;
        }
    }

    private void moveCursor(double[] hit) {
        if (!showCursor) {
            return;
        }
        if (hit == null) {
            if (cursor != null && cursorVisible) {
                cursor.text(Component.empty());
                cursorVisible = false;
            }
            return;
        }
        // Centre the glyph on the hit point and float it a little in front of the panel.
        Location loc = locationAt(hit[0], hit[1] - 4);
        loc.add(normal.clone().multiply(0.02));
        if (cursor == null || !cursor.isValid()) {
            cursor = world.spawn(loc, TextDisplay.class, d -> {
                d.setPersistent(false);
                d.setVisibleByDefault(false);
                d.addScoreboardTag(TAG);
                d.setBillboard(Display.Billboard.FIXED);
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                        new Vector3f(scale, scale, scale), new AxisAngle4f()));
                d.setDefaultBackground(false);
                d.setBackgroundColor(Color.fromARGB(0));
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTeleportDuration(1);
                d.text(Component.text("+", NamedTextColor.YELLOW));
            });
            player.showEntity(plugin, cursor);
            cursorPos = loc.toVector();
            cursorVisible = true;
            return;
        }
        if (!cursorVisible) {
            cursor.text(Component.text("+", NamedTextColor.YELLOW));
            cursorVisible = true;
        }
        if (cursorPos == null || cursorPos.distanceSquared(loc.toVector()) > 1e-6) {
            cursor.teleport(loc);
            cursorPos = loc.toVector();
        }
    }

    private void despawnAll() {
        setGrip(false);
        for (Element el : elements.values()) {
            if (el.display != null) {
                el.display.remove();
                el.display = null;
            }
        }
        if (cursor != null) {
            cursor.remove();
            cursor = null;
            cursorPos = null;
        }
    }
}
