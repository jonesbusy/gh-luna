package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * The agent popup, over any screen, one step at a time: the agents are looked for and the folder checked, the folder
 * is trusted, the question typed and proposed, then the run shows. Esc closes it, and a run goes on behind it.
 */
public sealed interface AgentPopup {

    /** The agents are looked for and the clone checked, off the screen's thread. */
    record Looking(long requestId, RepoRef repo, Path folder) implements AgentPopup {}

    /** Nothing can be asked here, and why: no backend, no agent, no clone, or a folder git may not run in. */
    record Refused(String message) implements AgentPopup {}

    /**
     * Whether coding agents may run in the clone: asked before the first question, and again when a file that can make
     * one run something changed.
     *
     * @param seen what the user is shown, which is what gets trusted
     * @param installed the agents found, for the editor that follows
     * @param saving whether Enter was pressed and the answer is being kept
     */
    record Trusting(long requestId, RepoRef repo, AgentTrust.Inspection seen, List<AgentKind> installed, boolean saving)
            implements AgentPopup {

        public Trusting {
            installed = List.copyOf(installed);
        }

        Trusting asSaving() {
            return new Trusting(requestId, repo, seen, installed, true);
        }
    }

    /**
     * The question being typed, then proposed: Ctrl+S names what is sent and to which agent, Enter starts it, Esc goes
     * back to the text.
     *
     * @param installed the agents found, at least one; Tab picks another
     * @param note why Ctrl+S did not propose, or that the trust could not be kept
     * @param discarding whether Esc was pressed once on a question typed: once more drops it
     */
    record Asking(
            RepoRef repo,
            Path folder,
            List<AgentKind> installed,
            AgentKind kind,
            TextEdit edit,
            boolean proposed,
            boolean discarding,
            Optional<String> note)
            implements AgentPopup {

        public Asking {
            installed = List.copyOf(installed);
            if (installed.isEmpty()) {
                throw new IllegalArgumentException("No agent to ask");
            }
        }

        static Asking of(RepoRef repo, Path folder, List<AgentKind> installed, AgentKind kind, Optional<String> note) {
            return new Asking(repo, folder, installed, kind, TextEdit.of(""), false, false, note);
        }

        /** Whether the keys type the question. */
        boolean writing() {
            return !proposed;
        }

        Asking with(TextEdit value) {
            return new Asking(repo, folder, installed, kind, value, false, false, Optional.empty());
        }

        Asking withNote(String value) {
            return new Asking(repo, folder, installed, kind, edit, false, false, Optional.of(value));
        }

        Asking asProposed(boolean value) {
            return new Asking(repo, folder, installed, kind, edit, value, false, Optional.empty());
        }

        Asking askingToDiscard() {
            return new Asking(repo, folder, installed, kind, edit, false, true, note);
        }

        /** The next agent installed, round. */
        Asking nextAgent(int step) {
            int at = installed.indexOf(kind);
            AgentKind next = installed.get(Math.floorMod(at + step, installed.size()));
            return new Asking(repo, folder, installed, next, edit, false, false, note);
        }
    }

    /**
     * A run, as it arrives and once it ended.
     *
     * @param runId the run shown, matched by id
     * @param scroll the first row shown when {@code following} is off
     * @param following whether the view stays on the last rows as the answer grows
     * @param note what the last copy said
     */
    record Showing(long runId, int scroll, boolean following, Optional<String> note) implements AgentPopup {

        static Showing of(long runId) {
            return new Showing(runId, 0, true, Optional.empty());
        }

        Showing scrolled(int value, boolean follow) {
            return new Showing(runId, Math.max(0, value), follow, Optional.empty());
        }

        Showing withNote(String value) {
            return new Showing(runId, scroll, following, Optional.of(value));
        }
    }
}
