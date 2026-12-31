package io.github.jonesbusy.ghluna.tui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The files of the local clone as a tree, the folders that are open, and the row under the cursor. Built from the
 * paths git lists, so ignored files and {@code .git} never appear. The cursor is clamped when read. {@code marked} holds
 * the changed files space marked for a commit.
 */
public record FileTree(Node root, Set<String> expanded, int cursor, Set<String> marked) {

    public FileTree {
        expanded = Set.copyOf(expanded);
        marked = Set.copyOf(marked);
    }

    public FileTree(Node root, Set<String> expanded, int cursor) {
        this(root, expanded, cursor, Set.of());
    }

    /** A file or a folder. {@code path} is relative to the clone, with {@code /} between names. */
    public record Node(String name, String path, boolean directory, List<Node> children) {

        public Node {
            children = List.copyOf(children);
        }
    }

    /** One visible row: a node and how deep it sits under the clone. */
    public record Row(Node node, int depth) {}

    public static final FileTree EMPTY = new FileTree(new Node("", "", true, List.of()), Set.of(), 0);

    /** Builds the tree from relative paths, folders first, then by name. */
    public static FileTree of(List<String> paths) {
        return EMPTY.withPaths(paths);
    }

    /** New paths from the clone: the open folders are kept, and the cursor stays on its file while it is listed. */
    public FileTree withPaths(List<String> paths) {
        return withPaths(paths, List.of());
    }

    /** As {@link #withPaths(List)}, with {@code folders} listed even when none of their files is known yet. */
    public FileTree withPaths(List<String> paths, List<String> folders) {
        Builder top = new Builder();
        for (String folder : folders) {
            Builder at = top;
            for (String name : folder.split("/")) {
                at = at.children.computeIfAbsent(name, key -> new Builder());
                at.directory = true;
            }
        }
        for (String path : paths) {
            Builder at = top;
            String[] names = path.split("/");
            for (int index = 0; index < names.length; index++) {
                if (names[index].isEmpty()) {
                    continue;
                }
                boolean folder = index < names.length - 1;
                at = at.children.computeIfAbsent(names[index], name -> new Builder());
                at.directory |= folder;
            }
        }
        return withRoot(top.build("", ""));
    }

    /** Apply a tree built in the background to the selection as it stands when the read finishes. */
    FileTree withRoot(Node replacement) {
        FileTree next = new FileTree(replacement, expanded, cursor, marked);
        Optional<String> shown = selected().map(row -> row.node().path());
        if (shown.isEmpty()) {
            return next;
        }
        List<Row> rows = next.rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).node().path().equals(shown.get())) {
                return new FileTree(next.root(), expanded, index, marked);
            }
        }
        return next;
    }

    public boolean isEmpty() {
        return root.children().isEmpty();
    }

    /** The rows on screen: the top level, and the content of every open folder. */
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        collect(root.children(), 0, rows);
        return rows;
    }

    private void collect(List<Node> nodes, int depth, List<Row> rows) {
        for (Node node : nodes) {
            rows.add(new Row(node, depth));
            if (node.directory() && expanded.contains(node.path())) {
                collect(node.children(), depth + 1, rows);
            }
        }
    }

    public int clampedCursor() {
        return Clamp.index(cursor, rows().size());
    }

    public Optional<Row> selected() {
        List<Row> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    public FileTree moved(int delta) {
        int last = Math.max(0, rows().size() - 1);
        return new FileTree(root, expanded, Math.min(Math.max(clampedCursor() + delta, 0), last), marked);
    }

    /** Left: closes the open folder under the cursor, or else moves to the folder that holds the row. */
    public FileTree folded() {
        Optional<Row> row = selected();
        if (row.isEmpty()) {
            return this;
        }
        Node node = row.get().node();
        if (node.directory() && expanded.contains(node.path())) {
            return withExpanded(node.path(), false);
        }
        int slash = node.path().lastIndexOf('/');
        if (slash < 0) {
            return this;
        }
        String parent = node.path().substring(0, slash);
        List<Row> rows = rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).node().path().equals(parent)) {
                return new FileTree(root, expanded, index, marked);
            }
        }
        return this;
    }

    /** Right: opens the folder under the cursor, or moves into a folder that is already open. */
    public FileTree unfolded() {
        Optional<Row> row = selected();
        if (row.isEmpty() || !row.get().node().directory()) {
            return this;
        }
        Node node = row.get().node();
        if (!expanded.contains(node.path())) {
            return withExpanded(node.path(), true);
        }
        return node.children().isEmpty() ? this : moved(1);
    }

    /** Enter: opens or closes the folder under the cursor. A file stays as it is: nothing is edited. */
    public FileTree toggled() {
        Optional<Row> row = selected();
        if (row.isEmpty() || !row.get().node().directory()) {
            return this;
        }
        String path = row.get().node().path();
        return withExpanded(path, !expanded.contains(path));
    }

    /** Every file of the tree, folders left out, in the order the tree shows them once all folders are open. */
    public List<String> paths() {
        List<String> paths = new ArrayList<>();
        collectFiles(root.children(), paths);
        return paths;
    }

    private static void collectFiles(List<Node> nodes, List<String> paths) {
        for (Node node : nodes) {
            if (node.directory()) {
                collectFiles(node.children(), paths);
            } else {
                paths.add(node.path());
            }
        }
    }

    /**
     * Opens the folders that hold {@code path} and puts the cursor on it, so the tree shows the file a jump opened. A
     * path the tree does not list leaves it as it is.
     */
    public FileTree revealed(String path) {
        Set<String> next = new HashSet<>(expanded);
        for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
            next.add(path.substring(0, slash));
        }
        FileTree opened = new FileTree(root, next, cursor, marked);
        List<Row> rows = opened.rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).node().path().equals(path)) {
                return new FileTree(root, next, index, marked);
            }
        }
        return this;
    }

    /** Closes every folder; the cursor goes to the top-level row that held it. */
    public FileTree collapsedAll() {
        Optional<String> top = selected().map(row -> {
            String path = row.node().path();
            int slash = path.indexOf('/');
            return slash < 0 ? path : path.substring(0, slash);
        });
        FileTree closed = new FileTree(root, Set.of(), 0, marked);
        if (top.isEmpty()) {
            return closed;
        }
        List<Row> rows = closed.rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).node().path().equals(top.get())) {
                return new FileTree(root, Set.of(), index, marked);
            }
        }
        return closed;
    }

    private FileTree withExpanded(String path, boolean open) {
        Set<String> next = new HashSet<>(expanded);
        if (open) {
            next.add(path);
        } else {
            next.remove(path);
        }
        return new FileTree(root, next, clampedCursor(), marked);
    }

    /** The changed file under the cursor or all changed files under the selected folder. */
    public List<String> selectedChanges(Set<String> changed) {
        Optional<Row> row = selected();
        if (row.isEmpty()) {
            return List.of();
        }
        Node node = row.get().node();
        String prefix = node.path() + "/";
        return changed.stream()
                .filter(path -> node.directory() ? path.startsWith(prefix) : path.equals(node.path()))
                .sorted()
                .toList();
    }

    public FileTree unmarked(List<String> paths) {
        Set<String> next = new HashSet<>(marked);
        next.removeAll(paths);
        return new FileTree(root, expanded, cursor, next);
    }

    public FileTree toggledMark(Set<String> changed) {
        List<String> paths = selectedChanges(changed);
        if (paths.isEmpty()) {
            return this;
        }
        Set<String> next = new HashSet<>(marked);
        if (next.containsAll(paths)) {
            paths.forEach(next::remove);
        } else {
            next.addAll(paths);
        }
        return new FileTree(root, expanded, cursor, next);
    }

    /** The marks of the files still changed, sorted: a file committed or reverted elsewhere drops out. */
    public List<String> markedAmong(Set<String> changed) {
        return marked.stream().filter(changed::contains).sorted().toList();
    }

    public FileTree withoutMarks() {
        return new FileTree(root, expanded, cursor, Set.of());
    }

    private static final class Builder {
        private final Map<String, Builder> children = new TreeMap<>();
        private boolean directory;

        Node build(String name, String path) {
            List<Node> nodes = new ArrayList<>();
            children.forEach(
                    (child, builder) -> nodes.add(builder.build(child, path.isEmpty() ? child : path + "/" + child)));
            nodes.sort(Comparator.comparing((Node node) -> !node.directory()).thenComparing(Node::name));
            return new Node(name, path, directory || !children.isEmpty(), nodes);
        }
    }
}
