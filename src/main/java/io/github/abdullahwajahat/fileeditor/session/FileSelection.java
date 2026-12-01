package io.github.abdullahwajahat.fileeditor.session;

import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Which entries of the file browser are selected. */
public final class FileSelection {
    private final Set<Path> selected = new HashSet<>();
    private Path anchor;

    public boolean contains(Path path) {
        return selected.contains(path);
    }

    public int size() {
        return selected.size();
    }

    public boolean isOnly(Path path) {
        return selected.size() == 1 && selected.contains(path);
    }

    public void select(Path path) {
        selected.clear();
        selected.add(path);
        anchor = path;
    }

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

    public void retain(Collection<Path> listed) {
        selected.retainAll(Set.copyOf(listed));
        if (anchor != null && !listed.contains(anchor)) {
            anchor = null;
        }
    }
}
