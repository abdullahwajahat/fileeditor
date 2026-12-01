package io.github.abdullahwajahat.fileeditor.session;

import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which entries of the file browser are selected. A plain click selects one
 * entry and makes it the anchor; a shift-click (sneak-click) selects everything
 * from the anchor to the clicked entry, in the order shown. Pure, so it is easy to test.
 */
public final class FileSelection {
    private final Set<Path> selected = new HashSet<>();
    private Path anchor;

    public boolean contains(Path path) {
        return selected.contains(path);
    }

    public int size() {
        return selected.size();
    }

    /** True if {@code path} is selected and nothing else is. */
    public boolean isOnly(Path path) {
        return selected.size() == 1 && selected.contains(path);
    }

    /** Selects just {@code path} and makes it the anchor. */
    public void select(Path path) {
        selected.clear();
        selected.add(path);
        anchor = path;
    }

    /**
     * Selects everything between the anchor and {@code path}, both included.
     * The anchor stays, so another shift-click replaces the range. Without an
     * anchor in {@code order} this is a plain {@link #select}.
     */
    public void extendTo(Path path, List<Path> order) {
        int from = anchor == null ? -1 : order.indexOf(anchor);
        int to = order.indexOf(path);
        if (from < 0 || to < 0) {
            select(path);
            return;
        }
        selected.clear();
        selected.addAll(order.subList(Math.min(from, to), Math.max(from, to) + 1));
    }

    /** Forgets entries that are no longer listed. */
    public void retain(Collection<Path> listed) {
        selected.retainAll(Set.copyOf(listed));
        if (anchor != null && !listed.contains(anchor)) {
            anchor = null;
        }
    }
}
