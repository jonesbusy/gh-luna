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
 */
public record Tab(String pane, String terminal, String name, Optional<String> owner) {
    public Tab(String pane, String terminal, String name) {
        this(pane, terminal, name, Optional.empty());
    }

    /** How the agent of a tab stands, by Herdr: never proof that a message arrived or that an answer ended. */
    public enum State {
        READY,
        /** Waiting for the user, such as a question of its own. */
        BLOCKED,
        /** Still starting. */
        STARTING,
        /** The tab, or the agent in it, is gone. */
        GONE
    }

    /**
     * One look at the agent of a tab.
     *
     * @param working whether it answers now
     * @param changes Herdr's counter, another number each time the agent starts or ends an answer, typed in the tab or
     *     not: the same number means its record has nothing new. 0 when Herdr gives none
     */
    public record Look(State state, boolean working, long changes) {}

    /** What became of a message sent to a tab. */
    public enum Sent {
        SENT,
        /** Refused before anything was typed: the agent waits for the user. */
        BLOCKED,
        GONE
    }

    /** What Herdr gives as an id, and nothing an option parser would read otherwise. */
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9:_.-]{0,127}");

    public Tab {
        for (String id : new String[] {pane, terminal, name}) {
            if (id == null || !ID.matcher(id).matches()) {
                throw new IllegalArgumentException("Herdr gave an id gh-luna does not use: " + id);
            }
        }
    }
}
