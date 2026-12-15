package io.github.jonesbusy.ghluna.tui;

import java.util.List;

/** What a rename or a label change will write, fixed when it is proposed so the confirm line names it exactly. */
public sealed interface PullChange {

    record Title(String title) implements PullChange {}

    /** The whole description, as typed: GitHub keeps it as Markdown. */
    record Body(String body) implements PullChange {}

    /** Only the labels the user changed: the others stay as GitHub has them. */
    record Labels(List<String> added, List<String> removed) implements PullChange {

        public Labels {
            added = List.copyOf(added);
            removed = List.copyOf(removed);
        }
    }
}
