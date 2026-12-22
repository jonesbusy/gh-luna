package io.github.jonesbusy.ghluna.github;

import java.time.Instant;

/**
 * Something that happened to a pull request or an issue between its comments, as GitHub's timeline shows it: a label
 * added, an assignee, a reference from elsewhere, a close, a rename, a push. Events of one kind made together by one
 * person are one event, as GitHub groups them.
 *
 * @param actor who did it: a login, or a commit's author name for pushed commits
 * @param words what they did, after their name: {@code labelled bug, docs}
 */
public record TimelineEvent(Kind kind, Instant at, String actor, String words) {

    /** What sort of event it is: each has its own sign, so the conversation reads without colour. */
    public enum Kind {
        LABEL("◇"),
        ASSIGN("@"),
        REFERENCE("↗"),
        CLOSE("✗"),
        REOPEN("↺"),
        RENAME("✎"),
        REVIEW("◎"),
        COMMIT("●"),
        FORCE_PUSH("⇡"),
        MERGE("✓"),
        OTHER("○");

        private final String sign;

        Kind(String sign) {
            this.sign = sign;
        }

        public String sign() {
            return sign;
        }
    }
}
