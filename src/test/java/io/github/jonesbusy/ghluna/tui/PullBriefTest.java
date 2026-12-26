package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.type;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.frame;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.MergeSettings;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** A read-only question about a pull request: the diff it waits for, and what the agent gets with the prompt. */
class PullBriefTest {

    private static final KeyMap.Hint OFFERED = new KeyMap.Hint(":", "ask agent");

    private static final List<FileDiff> FILES = List.of(
            file("src/App.java", "@@ -1 +1 @@\n-old\n+new"),
            new FileDiff("logo.png", "", "added", 0, 0, Optional.empty()));

    private static FileDiff file(String path, String patch) {
        return new FileDiff(path, "", "modified", 1, 1, Optional.of(patch));
    }

    private static PullRequest described(String body) {
        PullRequest pull = PullFixtures.clean();
        return new PullRequest(
                pull.repo(),
                pull.number(),
                pull.title(),
                pull.author(),
                pull.state(),
                pull.draft(),
                pull.base(),
                pull.head(),
                pull.headSha(),
                pull.mergeable(),
                pull.mergeState(),
                pull.adminAccess(),
                pull.url(),
                List.of(),
                List.of(),
                body,
                Map.of(),
                Optional.empty(),
                MergeSettings.UNKNOWN);
    }

    /** #42 open in the clone, before GitHub answered; the id of its read. */
    private static long open(AppModel model) {
        model.update(Command.TAB_PULLS);
        return PullFixtures.openedPull(model.update(Command.OPEN));
    }

    private static AppModel opened(PullRequest pull) {
        AppModel model = overview();
        model.onPullHead(open(model), pull);
        return model;
    }

    private static <T extends Effect> T in(Effect effect, Class<T> type) {
        return assertInstanceOf(Effect.Batch.class, effect).effects().stream()
                .filter(type::isInstance)
                .map(type::cast)
                .findFirst()
                .orElseThrow();
    }

    private static void found(AppModel model, Effect.FindAgents find, boolean tabs) {
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), tabs));
    }

    /** {@code :} on the pull request, up to the editor; the id its files are awaited under. */
    private static long asking(AppModel model, boolean tabs) {
        Effect effect = model.update(Command.AGENT);
        found(model, in(effect, Effect.FindAgents.class), tabs);
        var load = in(effect, Effect.LoadAgentPull.class);
        assertEquals(42, load.number());
        return load.requestId();
    }

    private static AppModel ready(PullRequest pull, List<FileDiff> files, boolean tabs) {
        AppModel model = opened(pull);
        model.agents().onAgentPullFiles(asking(model, tabs), Optional.of(files));
        return model;
    }

    private static String sent(AppModel model) {
        return assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE), "no worktree")
                .message()
                .orElseThrow();
    }

    private static AgentQuestion run(AppModel model) {
        return model.state().agents().runs().getLast();
    }

    @Test
    void thePullRequestAndItsDiffShowTheKey() {
        AppModel model = opened(described(""));
        assertTrue(AppView.hintsFor(model.state()).contains(OFFERED));
        assertAll(
                () -> assertTrue(frame(model, 80, 24).contains(" :  ask agent ")),
                () -> assertTrue(frame(model, 60, 16).contains(" :  ask agent ")));

        var load = assertInstanceOf(Effect.LoadDiff.class, model.update(Command.VIEW_DIFF));
        model.onDiff(load.requestId(), FILES);

        String diff = frame(model, 80, 24);
        assertTrue(diff.contains("· : ask agent ·"), diff);
        assertTrue(diff.contains(" :  ask agent "), diff);
    }

    @Test
    void theKeyIsNotOfferedWithoutACloneNorOverAQuestion() {
        AppModel remote = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        assertFalse(AppView.hintsFor(remote.state()).contains(OFFERED));
        remote.update(Command.VIEW_DIFF);
        assertFalse(AppView.hintsFor(remote.state()).contains(OFFERED));

        AppModel model = opened(described(""));
        model.update(Command.CLOSE);
        assertTrue(model.state().open().work().pull().orElseThrow().proposed().isPresent());
        assertFalse(AppView.hintsFor(model.state()).contains(OFFERED));
    }

    @Test
    void sumsUpThePullRequestWithoutAPrompt() {
        AppModel model = ready(described("Closes <!-- hidden --> #7"), FILES, true);

        String sent = sent(model);

        String shown = "octocat/gh-luna#42\n" + PullBrief.READ;
        assertEquals(shown, run(model).question(), "the diff does not show as typed");
        assertEquals(shown, AgentQuestion.shown(sent));
        assertTrue(sent.contains("change nothing"), sent);
        assertTrue(sent.contains(shown + "\n\n" + PullBrief.MARK), sent);
        assertTrue(sent.contains("Pull request: octocat/gh-luna#42\nTitle: Add the thing\nState: open\n"), sent);
        assertTrue(sent.contains("Base: main\nHead: feature at abc123\n"), sent);
        assertTrue(sent.contains("Description:\nCloses  #7\n"), sent);
        assertTrue(
                sent.contains("- modified src/App.java +1 -1\n- added logo.png +0 -0 (GitHub gave no diff)\n"), sent);
        assertTrue(sent.contains("Diff of src/App.java:\n@@ -1 +1 @@\n-old\n+new\n"), sent);
        assertFalse(sent.contains("not complete"), sent);
    }

    @Test
    void sendsTheQuestionTyped() {
        AppModel model = ready(described(""), FILES, true);
        type(model, "Is the cache thread safe?");

        String sent = sent(model);

        assertEquals("octocat/gh-luna#42\nIs the cache thread safe?", run(model).question());
        assertTrue(sent.contains("Description:\n(none)\n"), sent);
        assertFalse(sent.contains(PullBrief.READ), sent);
    }

    @Test
    void saysWhichBranchTheCloneIsOn() {
        AppModel model = overview();
        long clone = model.state().open().requestId();
        model.onGitStatus(clone, new GitStatus("other-work", Optional.empty(), 0, 0, 0, 0));
        model.onPullHead(open(model), described(""));
        model.agents().onAgentPullFiles(asking(model, true), Optional.of(FILES));

        assertTrue(sent(model).contains("The clone is on: other-work."));
    }

    @Test
    void waitsForThePullRequestAndItsDiff() {
        AppModel model = overview();
        long pull = open(model);
        long files = asking(model, true);
        assertEquals(Effect.NONE, model.update(Command.SAVE));
        model.agents().onAgentPullFiles(files, Optional.of(FILES));
        assertEquals(Effect.NONE, model.update(Command.SAVE), "the pull request is on its way");
        assertTrue(frame(model, 80, 24).contains("Still reading the pull request"));

        model.onPullHead(pull, described(""));
        assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
    }

    @Test
    void anAnswerToAnOlderQuestionIsDropped() {
        AppModel model = opened(described(""));
        long before = asking(model, true);
        model.update(Command.CLOSE_OVERLAY);
        model.agents().onAgentPullFiles(before, Optional.of(FILES));
        long now = asking(model, true);
        model.agents().onAgentPullFiles(before, Optional.of(FILES));
        assertEquals(Effect.NONE, model.update(Command.SAVE));

        model.agents().onAgentPullFiles(now, Optional.of(FILES));
        assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().agents().pull().isEmpty(), "not kept with the popup closed");
    }

    @Test
    void aDiffThatCouldNotBeReadIsSaid() {
        AppModel model = opened(described("Why"));
        model.agents().onAgentPullFiles(asking(model, true), Optional.empty());

        assertTrue(frame(model, 80, 24).contains("could not be read"));
        assertTrue(sent(model).contains("Its diff could not be read."));
    }

    @Test
    void aPullRequestThatCouldNotBeReadNeedsAPrompt() {
        AppModel model = overview();
        long pull = open(model);
        model.onPullFailure(pull, 42, PullScreen.Part.HEAD, "Not found");
        model.agents().onAgentPullFiles(asking(model, true), Optional.empty());

        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertTrue(frame(model, 80, 24).contains("type a question"));
        type(model, "What is it?");
        assertFalse(sent(model).contains(PullBrief.MARK));
    }

    @Test
    void theOpenDiffIsNotReadAgain() {
        AppModel model = opened(described(""));
        var load = assertInstanceOf(Effect.LoadDiff.class, model.update(Command.VIEW_DIFF));
        model.onDiff(load.requestId(), FILES);

        found(model, assertInstanceOf(Effect.FindAgents.class, model.update(Command.AGENT)), true);

        assertTrue(sent(model).contains("+new"));
        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(PullPopup.Diff.class, model.state().detailPopup().orElseThrow(), "Esc comes back to it");
    }

    @Test
    void aDiffStillReadingIsAskedFor() {
        AppModel model = opened(described(""));
        model.update(Command.VIEW_DIFF);
        asking(model, true);
    }

    @Test
    void writeGetsNoDiffAndNeedsAPrompt() {
        AppModel model = ready(described(""), FILES, true);
        model.update(Command.NEXT_TAB);
        assertEquals(Effect.NONE, model.update(Command.SAVE));
        type(model, "Fix it");

        model.update(Command.SAVE);

        assertEquals("octocat/gh-luna PR #42\nFix it", run(model).question());
        assertFalse(run(model).task().isEmpty());
    }

    @Test
    void aLargeDiffKeepsTheSmallFilesAndNamesTheOthers() {
        List<FileDiff> files = List.of(
                file("a/Huge.java", "+huge\n".repeat(10_000)),
                file("a/Large.java", "+large\n".repeat(5_000)),
                file("a/Small.java", "+small"),
                new FileDiff("a/Hidden.java", "", "modified", 9_000, 0, Optional.empty()));
        AppModel model = ready(described("d".repeat(50_000)), files, true);

        String shown = frame(model, 120, 24);
        assertTrue(shown.contains("1 cut: Large.java · 2 left out: Huge.java, Hidden.java"), shown);
        String sent = sent(model);
        String brief = sent.substring(sent.indexOf(PullBrief.MARK));
        assertTrue(brief.length() <= IssueBrief.MAX, "" + brief.length());
        assertTrue(brief.contains("Diff of a/Small.java:\n+small\n"));
        assertTrue(brief.contains("(cut for length)"));
        assertFalse(brief.contains("Diff of a/Huge.java"));
        assertTrue(brief.strip().endsWith("The diff is not complete. 2 files left out: a/Huge.java, a/Hidden.java"));
    }

    @Test
    void manyFilesStayUnderTheLimit() {
        List<FileDiff> files = IntStream.range(0, 100)
                .mapToObj(i -> file("dir/" + "p".repeat(300) + i, "+" + "x".repeat(2_000)))
                .toList();
        AppModel model = ready(described("d".repeat(50_000)), files, true);

        assertTrue(frame(model, 80, 24).contains("100+ files"));
        String sent = sent(model);
        String brief = sent.substring(sent.indexOf(PullBrief.MARK));
        assertTrue(brief.length() <= IssueBrief.MAX, "" + brief.length());
        assertTrue(brief.contains("(the first 100: there may be more)"));
    }

    @Test
    void herdrAppTakesALongerDiff() {
        AppModel model = ready(described(""), List.of(file("Large.java", "+large\n".repeat(5_000))), false);

        var ask = assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE));

        assertTrue(ask.prompt().contains("+large\n".repeat(5_000).strip()));
        assertFalse(ask.prompt().contains("(cut for length)"));
    }

    @Test
    void thePopupSaysWhatGoesWithThePrompt() {
        AppModel model = ready(described(""), FILES, true);
        assertAll(
                () -> assertGolden("agent-pull-60x16.txt", model, 60, 16),
                () -> assertGolden("agent-pull-80x24.txt", model, 80, 24));
    }
}
