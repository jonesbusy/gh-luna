package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Commit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The lanes of a commit graph, one row per commit in the order they are listed, a commit before its parents. A row is
 * worked out from the commits above it only, so the commits of the next page never change a row already drawn: a parent
 * that is not read yet keeps its lane open to the last row.
 *
 * @param rows one row per commit
 * @param open the lanes after the last row
 * @param seen the hashes of the commits drawn
 * @param colours how many lanes were started, which picks the colour of the next one
 * @param width the lanes of the widest row
 */
record CommitGraph(List<Row> rows, List<Lane> open, Set<String> seen, int colours, int width) {

    static final CommitGraph EMPTY = new CommitGraph(List.of(), List.of(), Set.of(), 0, 0);

    /** Those of {@code commits} not drawn yet: pages asked by number repeat some once a commit came in above them. */
    List<Commit> unseen(List<Commit> commits) {
        return commits.stream().filter(commit -> !seen.contains(commit.sha())).toList();
    }

    /** A commit, and a merge, which reads without colour too. */
    static final char COMMIT = '●';

    static final char MERGE = '○';

    /** A lane waiting for the commit {@code sha}; a free one waits for none and may be taken again. */
    record Lane(String sha, int colour) {

        static final Lane FREE = new Lane("", 0);

        boolean free() {
            return sha.isEmpty();
        }
    }

    /** One character of a row, in the colour of its lane. */
    record Cell(char symbol, int colour) {

        static final Cell BLANK = new Cell(' ', 0);
    }

    /**
     * The graph beside one commit: a lane every second cell, the links between them in the cells of both.
     *
     * @param lane the lane of the commit
     */
    record Row(List<Cell> cells, int lane) {

        Row {
            cells = List.copyOf(cells);
        }

        int lanes() {
            return (cells.size() + 1) / 2;
        }
    }

    CommitGraph {
        rows = List.copyOf(rows);
        open = List.copyOf(open);
        seen = Set.copyOf(seen);
    }

    static CommitGraph of(List<Commit> commits) {
        return EMPTY.with(commits);
    }

    /** The graph with {@code next} under the commits it has. */
    CommitGraph with(List<Commit> next) {
        Builder builder = new Builder(this);
        next.forEach(builder::add);
        return new CommitGraph(builder.rows, builder.lanes, builder.seen, builder.colours, builder.width);
    }

    private static final class Builder {

        private final List<Row> rows;
        private final List<Lane> lanes;
        private final Set<String> seen;
        private int colours;
        private int width;

        Builder(CommitGraph graph) {
            rows = new ArrayList<>(graph.rows);
            lanes = new ArrayList<>(graph.open);
            seen = new HashSet<>(graph.seen);
            colours = graph.colours;
            width = graph.width;
        }

        void add(Commit commit) {
            List<Lane> before = List.copyOf(lanes);
            Set<Integer> ending = new HashSet<>();
            int node = -1;
            for (int index = 0; index < before.size(); index++) {
                if (before.get(index).sha().equals(commit.sha())) {
                    if (node < 0) {
                        node = index;
                    } else {
                        ending.add(index);
                        lanes.set(index, Lane.FREE);
                    }
                }
            }
            if (node < 0) {
                node = freeLane(before);
                put(node, new Lane(commit.sha(), colours++));
            }
            int colour = lanes.get(node).colour();
            seen.add(commit.sha());
            // By date rather than by parent, a parent may come first: its row is drawn, so no lane waits for it
            List<String> parents = commit.parents().stream()
                    .distinct()
                    .filter(parent -> !seen.contains(parent))
                    .toList();
            lanes.set(node, parents.isEmpty() ? Lane.FREE : new Lane(parents.getFirst(), colour));
            Set<Integer> starting = new HashSet<>();
            Set<Integer> joining = new HashSet<>();
            for (String parent : parents.stream().skip(1).toList()) {
                int waiting = waitingFor(parent);
                if (waiting >= 0) {
                    joining.add(waiting);
                } else {
                    int lane = freeLane(before);
                    put(lane, new Lane(parent, colours++));
                    starting.add(lane);
                }
            }
            rows.add(
                    new Row(cells(before, node, colour, commit.parents().size() > 1, ending, starting, joining), node));
            width = Math.max(width, rows.getLast().lanes());
            while (!lanes.isEmpty() && lanes.getLast().free()) {
                lanes.removeLast();
            }
        }

        private void put(int index, Lane lane) {
            while (lanes.size() <= index) {
                lanes.add(Lane.FREE);
            }
            lanes.set(index, lane);
        }

        private int waitingFor(String sha) {
            for (int index = 0; index < lanes.size(); index++) {
                if (lanes.get(index).sha().equals(sha)) {
                    return index;
                }
            }
            return -1;
        }

        /** The first lane free both above and below the row: one that just ended would read as going on. */
        private int freeLane(List<Lane> before) {
            for (int index = 0; index < lanes.size(); index++) {
                if (lanes.get(index).free()
                        && (index >= before.size() || before.get(index).free())) {
                    return index;
                }
            }
            return lanes.size();
        }

        private List<Cell> cells(
                List<Lane> before,
                int node,
                int colour,
                boolean merge,
                Set<Integer> ending,
                Set<Integer> starting,
                Set<Integer> joining) {
            Set<Integer> linked = new HashSet<>(ending);
            linked.addAll(starting);
            linked.addAll(joining);
            int first = linked.stream().mapToInt(Integer::intValue).min().orElse(node);
            int last = linked.stream().mapToInt(Integer::intValue).max().orElse(node);
            int size = Math.max(lanes.size(), Math.max(node, last) + 1);
            while (size > node + 1 && size > last + 1 && lanes.get(size - 1).free()) {
                size--;
            }
            List<Cell> cells = new ArrayList<>(size * 2 - 1);
            for (int index = 0; index < size; index++) {
                if (index > 0) {
                    // The link between two lanes has the colour of the lane it goes to
                    boolean link = index > node ? index <= last : index > first;
                    cells.add(
                            link ? new Cell('─', colourOf(before, nearest(linked, node, index), colour)) : Cell.BLANK);
                }
                if (index == node) {
                    cells.add(new Cell(merge ? MERGE : COMMIT, colour));
                    continue;
                }
                boolean through = index > node ? index < last : index > first;
                boolean right = index > node;
                int own = colourOf(before, index, colour);
                if (ending.contains(index)) {
                    cells.add(new Cell(through ? '┴' : right ? '╯' : '╰', own));
                } else if (starting.contains(index)) {
                    cells.add(new Cell(through ? '┬' : right ? '╮' : '╭', own));
                } else if (joining.contains(index)) {
                    cells.add(new Cell(through ? '┼' : right ? '┤' : '├', own));
                } else if (index < lanes.size() && !lanes.get(index).free()) {
                    cells.add(new Cell(through ? '┼' : '│', own));
                } else {
                    cells.add(
                            through
                                    ? new Cell('─', colourOf(before, nearest(linked, node, index), colour))
                                    : Cell.BLANK);
                }
            }
            return cells;
        }

        /** The linked lane a link at {@code index} leads to, away from the commit. */
        private static int nearest(Set<Integer> linked, int node, int index) {
            return index > node
                    ? linked.stream()
                            .mapToInt(Integer::intValue)
                            .filter(lane -> lane >= index)
                            .min()
                            .orElse(index)
                    // The cell left of a lane belongs to the link that goes on to a lane before it
                    : linked.stream()
                            .mapToInt(Integer::intValue)
                            .filter(lane -> lane < index)
                            .max()
                            .orElse(index);
        }

        private int colourOf(List<Lane> before, int index, int fallback) {
            if (index < lanes.size() && !lanes.get(index).free()) {
                return lanes.get(index).colour();
            }
            return index < before.size() && !before.get(index).free()
                    ? before.get(index).colour()
                    : fallback;
        }
    }
}
