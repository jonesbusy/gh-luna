package io.github.jonesbusy.ghluna.tui;

import java.util.List;

/**
 * What the confirmation that removes a finished Write task does with its worktree.
 *
 * @param lost the uncommitted files that go with it, once the user is asked about them; empty when git named none
 */
public record WorktreeChoice(Mode mode, List<String> lost) {

    public enum Mode {
        /** Only the tab closes, as unless asked otherwise. */
        KEEP,
        /** The worktree goes too, unless it holds uncommitted work. */
        REMOVE,
        /** Asked a second time: the worktree goes with its uncommitted work. */
        DISCARD
    }

    static final WorktreeChoice KEEP = new WorktreeChoice(Mode.KEEP, List.of());

    public WorktreeChoice {
        lost = List.copyOf(lost);
    }

    static WorktreeChoice discarding(List<String> lost) {
        return new WorktreeChoice(Mode.DISCARD, lost);
    }

    /** {@code space} ticks and unticks the worktree; the second question is only answered or cancelled. */
    WorktreeChoice toggled() {
        return switch (mode) {
            case KEEP -> new WorktreeChoice(Mode.REMOVE, List.of());
            case REMOVE -> KEEP;
            case DISCARD -> this;
        };
    }

    /** Whether the confirmation has a worktree to tick for {@code runs}. */
    static boolean offered(List<AgentQuestion> runs, WorktreeChoice choice) {
        return choice.mode() != Mode.DISCARD && runs.stream().anyMatch(AgentQuestion::hasWorktree);
    }
}
