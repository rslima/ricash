package com.rslima.ricash.ledgers;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The tree walk shared by copying one ledger's accounts or envelopes into
 * another: parents before children, and nodes matched by name under the same
 * parent.
 */
public class TreeMerge {

    /**
     * Where a node sits for merge purposes: its parent and its name key
     * (see {@link #nameKey}). Build it through {@link #siblingKey}.
     */
    public record SiblingKey(String parentId, String name) {
    }

    public SiblingKey siblingKey(String parentId, String name) {
        return new SiblingKey(parentId, nameKey(name));
    }

    /** Names match case-insensitively, ignoring surrounding whitespace. */
    public String nameKey(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * The nodes reachable from the roots, breadth-first, so every parent comes
     * before its children. A node whose parent is not among {@code nodes}
     * counts as a root. Each node is queued once, by its parent, so nodes on a
     * stored parent cycle are never reached: the walk terminates and leaves
     * them out.
     */
    public <T> List<T> topDown(List<T> nodes, Function<T, String> id, Function<T, String> parentId) {
        final Set<String> ids = nodes.stream().map(id).collect(Collectors.toSet());
        // HashMap takes the null key, which collects the roots.
        final Map<String, List<T>> children = new HashMap<>();
        for (var node : nodes) {
            var parent = ids.contains(parentId.apply(node)) ? parentId.apply(node) : null;
            children.computeIfAbsent(parent, _ -> new ArrayList<>()).add(node);
        }

        final List<T> ordered = new ArrayList<>(nodes.size());
        final var queue = new ArrayDeque<>(children.getOrDefault(null, List.of()));
        while (!queue.isEmpty()) {
            var node = queue.removeFirst();
            ordered.add(node);
            queue.addAll(children.getOrDefault(id.apply(node), List.of()));
        }
        return ordered;
    }

    /**
     * The path of every node {@link #topDown} reaches, keyed by node id: the
     * name keys of its ancestors and itself, root first. Nodes of two ledgers
     * with equal paths sit at the same place in their trees.
     */
    public <T> Map<String, List<String>> paths(List<T> nodes, Function<T, String> id, Function<T, String> parentId,
                                               Function<T, String> name) {
        final Map<String, List<String>> paths = new HashMap<>();
        for (var node : topDown(nodes, id, parentId)) {
            var parentPath = paths.getOrDefault(parentId.apply(node), List.of());
            var path = new ArrayList<>(parentPath);
            path.add(nameKey(name.apply(node)));
            paths.put(id.apply(node), List.copyOf(path));
        }
        return paths;
    }
}
