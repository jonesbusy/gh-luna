package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * The agent popup, over any screen, one step at a time: the agents are looked for and the folder checked, the folder
 * is trusted, the agent chosen when several are installed, the question typed and proposed, then the run shows. Esc
 * closes it, or goes back from the question to the agents, and a run goes on behind it.
 */
public sealed interface AgentPopup {

    /**
     * The agents are looked for and the clone checked, off the screen's thread.
     *
     * @param follows the run a follow-up continues, here and in the steps after; empty for a new question
     */
    record Looking(long requestId, RepoRef repo, Path folder, Optional<Long> follows) implements AgentPopup {}

    /** Nothing can be asked here, and why: no backend, no agent, no clone, or a folder git may not run in. */
    record Refused(String message) implements AgentPopup {}

    /**
     * Whether coding agents may run in the clone: asked before the first question, and again when a file that can make
     * one run something changed.
     *
     * @param seen what the user is shown, which is what gets trusted
     * @param installed the agents found, for the editor that follows
     * @param saving whether Enter was pressed and the answer is being kept
     * @param tabs whether the conversation runs in a tab of Herdr
     */
    record Trusting(
            long requestId,
            RepoRef repo,
            AgentTrust.Inspection seen,
            List<AgentKind> installed,
            Optional<Long> follows,
            boolean saving,
            boolean tabs)
            implements AgentPopup {

        public Trusting {
            installed = List.copyOf(installed);
        }

        Trusting asSaving() {
            return new Trusting(requestId, repo, seen, installed, follows, true, tabs);
        }
    }

    record Delegation(boolean write, boolean editingBase, TextEdit other, String context, Optional<AgentTask> task) {
        static Delegation fresh(String context) {
            return new Delegation(true, false, TextEdit.of("HEAD").end(), context, Optional.empty());
        }
    }

    /**
     * Which agent answers, asked before the question when several are installed. Esc on the question comes back here.
     *
     * @param editor the question to go on with, on the agent chosen; what was typed in it is kept
     * @param discarding whether Esc was pressed once with a question typed: once more drops it
     */
    record Choosing(Asking editor, int cursor, boolean discarding) implements AgentPopup {

        public Choosing {
            cursor = Math.min(Math.max(cursor, 0), editor.installed().size() - 1);
        }

        /** The cursor on the agent {@code editor} is on. */
        static Choosing of(Asking editor) {
            return new Choosing(editor, editor.installed().indexOf(editor.kind()), false);
        }

        List<AgentKind> choices() {
            return editor.installed();
        }

        Choosing moved(int delta) {
            return new Choosing(editor, cursor + delta, false);
        }

        Choosing askingToDiscard() {
            return new Choosing(editor, cursor, true);
        }

        /** The question, on the agent under the cursor. */
        Asking chosen() {
            return editor.withKind(choices().get(cursor));
        }
    }

    /**
     * The question being typed, then proposed: Ctrl+S names what is sent and to which agent, Enter starts it, Esc goes
     * back to the text.
     *
     * @param installed the agents found, at least one. A follow-up has its own agent alone
     * @param note why Ctrl+S did not propose, or that the trust could not be kept
     * @param discarding whether Esc was pressed once on a question typed: once more drops it
     * @param tabs whether the conversation runs in a tab of Herdr, in the agent's own interface, rather than hidden
     */
    record Asking(
            RepoRef repo,
            Path folder,
            List<AgentKind> installed,
            AgentKind kind,
            Optional<Long> follows,
            TextEdit edit,
            boolean proposed,
            boolean discarding,
            Optional<String> note,
            boolean tabs,
            Optional<Delegation> delegation)
            implements AgentPopup {

        public Asking {
            installed = List.copyOf(installed);
            if (installed.isEmpty()) {
                throw new IllegalArgumentException("No agent to ask");
            }
        }

        static Asking of(
                RepoRef repo,
                Path folder,
                List<AgentKind> installed,
                AgentKind kind,
                Optional<Long> follows,
                Optional<String> note,
                boolean tabs) {
            return new Asking(
                    repo,
                    folder,
                    installed,
                    kind,
                    follows,
                    TextEdit.of(""),
                    false,
                    false,
                    note,
                    tabs,
                    Optional.empty());
        }

        Asking delegate(Delegation plan) {
            return new Asking(
                    repo, folder, installed, kind, follows, edit, false, false, note, tabs, Optional.of(plan));
        }

        Asking switchField() {
            Delegation d = delegation.orElseThrow();
            return with(d.other())
                    .delegate(new Delegation(d.write(), !d.editingBase(), edit, d.context(), Optional.empty()));
        }

        Asking toggleMode() {
            Delegation d = delegation.orElseThrow();
            Asking prompt = d.editingBase() ? switchField() : this;
            return prompt.delegate(new Delegation(
                    !d.write(), false, prompt.delegation().get().other(), d.context(), Optional.empty()));
        }

        boolean write() {
            return delegation.filter(Delegation::write).isPresent();
        }

        boolean inTab() {
            return tabs;
        }

        /** Whether the keys type the question. */
        boolean writing() {
            return !proposed;
        }

        Asking with(TextEdit value) {
            return new Asking(
                    repo, folder, installed, kind, follows, value, false, false, Optional.empty(), tabs, delegation);
        }

        Asking withNote(String value) {
            return new Asking(
                    repo, folder, installed, kind, follows, edit, false, false, Optional.of(value), tabs, delegation);
        }

        Asking asProposed(boolean value) {
            Optional<Delegation> plan = delegation;
            if (value && write() && follows.isEmpty()) {
                Delegation d = plan.orElseThrow();
                plan = Optional.of(new Delegation(
                        true,
                        false,
                        d.other(),
                        d.context(),
                        Optional.of(AgentTask.plan(repo, folder, kind, d.context()))));
            }
            return new Asking(repo, folder, installed, kind, follows, edit, value, false, Optional.empty(), tabs, plan);
        }

        Asking askingToDiscard() {
            return new Asking(repo, folder, installed, kind, follows, edit, false, true, note, tabs, delegation);
        }

        /** Whether the agent was chosen among several, in {@link Choosing}. */
        boolean several() {
            return installed.size() > 1;
        }

        Asking withKind(AgentKind value) {
            return new Asking(repo, folder, installed, value, follows, edit, false, false, note, tabs, delegation);
        }
    }

    /**
     * A run, as it arrives and once it ended.
     *
     * @param runId the run shown, matched by id
     * @param scroll the first row shown when {@code following} is off
     * @param following whether the view stays on the last rows as the answer grows
     * @param opening whether the conversation opens in the agent's own interface
     * @param note what the last copy said
     */
    record Showing(long runId, int scroll, boolean following, Opening opening, Optional<String> note)
            implements AgentPopup {

        /** The way to the agent's own interface: asked first, then waited for. */
        enum Opening {
            NO,
            PROPOSED,
            WAITING
        }

        static Showing of(long runId) {
            return new Showing(runId, 0, true, Opening.NO, Optional.empty());
        }

        Showing scrolled(int value, boolean follow) {
            return new Showing(runId, Math.max(0, value), follow, opening, Optional.empty());
        }

        Showing withNote(String value) {
            return new Showing(runId, scroll, following, opening, Optional.of(value));
        }

        Showing withOpening(Opening value) {
            return new Showing(runId, scroll, following, value, Optional.empty());
        }
    }
}
