package io.github.jonesbusy.ghluna.agent;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A tab gh-luna opened in Herdr for a conversation, as Herdr named it. The pane id alone is not enough to close it later:
 * Herdr gives a closed pane's id to the next one, so its terminal id, which is never given again, must match too.
 *
 * @param pane Herdr's id of the pane, such as {@code w1:p4}
 * @param terminal Herdr's id of the terminal in that pane, such as {@code term_66377bd538b1a2}
 * @param name the agent's name in Herdr, which gh-luna gave it
 * @param owner the identity on a managed pane, which says that it is gh-luna's
 * @param awaitingThread whether Codex still has to show its new or requested conversation
 * @param thread the conversation the tab must show, for an agent whose title says which one it shows
 */
public record Tab(
        String pane,
        String terminal,
        String name,
        Optional<String> owner,
        Optional<String> thread,
        boolean awaitingThread) {

    public Tab(String pane, String terminal, String name, Optional<String> owner, Optional<String> thread) {
        this(pane, terminal, name, owner, thread, false);
    }

    Tab awaiting(Optional<String> resume) {
        return new Tab(pane, terminal, name, owner, resume, true);
    }

    /** How the agent of a tab stands, by Herdr: never proof that a message arrived or that an answer ended. */
    public enum State {
        READY,
        /** Waiting for the user, such as a question of its own. */
        BLOCKED,
        /** Still starting. */
        STARTING,
        /** The tab, or the agent in it, is gone, or shows another conversation the user started there. */
        GONE
    }

    /**
     * One look at the agent of a tab.
     *
     * @param working whether it answers now
     * @param changes Herdr's counter, another number each time the agent starts or ends an answer, typed in the tab or
     *     not: the same number means its record has nothing new. 0 when Herdr gives none
     */
    public record Look(State state, boolean working, long changes) {

        /** Whether its agent works, starts or waits for the user, so its tab must not close. */
        public boolean busy() {
            return working || state == State.BLOCKED || state == State.STARTING;
        }
    }

    /** What became of a message sent to a tab. */
    public enum Sent {
        SENT,
        /** Refused before anything was typed: the agent waits for the user. */
        BLOCKED,
        GONE,
        /** Handed over, and nothing says whether it arrived: it may have, so it must not go again by itself. */
        UNCERTAIN
    }

    /** What Herdr gives as an id, and nothing an option parser would read otherwise. */
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9:_.-]{0,127}");

    public Tab(String pane, String terminal, String name) {
        this(pane, terminal, name, Optional.empty());
    }

    public Tab(String pane, String terminal, String name, Optional<String> owner) {
        this(pane, terminal, name, owner, Optional.empty());
    }

    public boolean writable() {
        return owner.filter(value -> value.startsWith("W1.") || value.startsWith("W2.") || value.startsWith("W3."))
                .isPresent();
    }

    Tab showing(String session) {
        return new Tab(pane, terminal, name, owner, Optional.of(session));
    }

    public Tab {
        for (String id : new String[] {pane, terminal, name}) {
            id(id);
        }
    }

    /** {@code id} when Herdr may have given it. */
    static String id(String id) {
        if (id == null || !ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Herdr gave an id gh-luna does not use: " + id);
        }
        return id;
    }
}
