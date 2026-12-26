package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.type;
import static io.github.jonesbusy.ghluna.tui.IssueBriefTest.asking;
import static io.github.jonesbusy.ghluna.tui.IssueBriefTest.launched;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.frame;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.JobLog;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** An agent started from the log of a failed job: the two modes, and what it gets with the prompt. */
class JobBriefTest {

    private static final KeyMap.Hint OFFERED = new KeyMap.Hint(":", "explain or fix");

    /** The log of the failed job of a run, holding {@code log}. */
    private static AppModel onLog(JobLog log) {
        AppModel model = ActionsTest.onRun();
        var load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 80, 24));
        model.onJobLog(load.requestId(), LogText.clean(log));
        return model;
    }

    private static String brief(AppModel model) {
        return JobBrief.shown(model.state()).orElseThrow().text();
    }

    private static String question(AppModel model) {
        return model.state().agents().latest().orElseThrow().question();
    }

    @Test
    void readOnlyExplainsTheFailureInTheClone() {
        AppModel model = ActionsTest.onLog();
        assertTrue(AppView.hintsFor(model.state()).contains(OFFERED));
        asking(model, true);

        var ask = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE), "no worktree");

        String shown = "octocat/gh-luna failed job test\n" + JobBrief.READ;
        assertEquals(shown, question(model), "the log does not show as typed");
        String sent = ask.message().orElseThrow();
        assertEquals(shown, AgentQuestion.shown(sent));
        assertTrue(sent.contains("change nothing"), sent);
        assertTrue(sent.contains(shown + "\n\n" + JobBrief.MARK), sent);
        assertTrue(sent.contains("Job: test\nWorkflow: CI\n"), sent);
        assertTrue(sent.contains("Commit: abc1234def5678\nFailed step: Run ./mvnw verify\n"), sent);
        assertTrue(sent.contains("Failures: 1\n✗ Process completed with exit code 1.\n"), sent);
        assertFalse(sent.contains("actions/checkout"), "another step");
    }

    @Test
    void tabFixesItInAWorktree() {
        AppModel model = asking(ActionsTest.onLog(), true);
        model.update(Command.NEXT_TAB);
        assertTrue(frame(model, 80, 24).contains("● Write: fix"));

        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));

        assertEquals("failed job test", prepare.task().context());
        String sent = launched(model, prepare).message().orElseThrow();
        assertTrue(
                sent.startsWith("octocat/gh-luna failed job test\n" + JobBrief.WRITE + "\n\n" + JobBrief.MARK), sent);
    }

    @Test
    void tabKeepsThePrompt() {
        AppModel model = asking(ActionsTest.onLog(), true);
        type(model, "Is it flaky?");
        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);

        model.update(Command.SAVE);

        assertEquals("octocat/gh-luna failed job test\nIs it flaky?", question(model));
    }

    @Test
    void herdrAppExplainsOnly() {
        AppModel model = asking(ActionsTest.onLog(), false);
        model.update(Command.NEXT_TAB);
        var ask = assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE));
        assertTrue(ask.prompt().contains(JobBrief.MARK));
    }

    @Test
    void theLogOfACheckNamesItsPullRequest() {
        AppModel model = overview();
        model.update(Command.TAB_PULLS);
        model.onPullDetail(PullFixtures.openedPull(model.update(Command.OPEN)), ActionsTest.checkedPull());
        model.update(Command.CHECKS);
        var load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN));
        assertFalse(AppView.hintsFor(model.state()).contains(OFFERED), "its log is on its way");
        model.onJobLog(load.requestId(), LogText.clean(ActionsTest.log()));

        assertTrue(AppView.hintsFor(model.state()).contains(OFFERED));
        assertTrue(frame(model, 80, 24).contains("· : explain or fix ·"), "in the popup too");
        assertTrue(brief(model).contains("Job: build\nPull request: #42 "), brief(model));
    }

    @Test
    void theLogPopupKeepsTheKeyOnANarrowTerminal() {
        assertTrue(frame(ActionsTest.onLog(), 60, 16).contains("· : explain or fix · esc back"));
    }

    @Test
    void theLogOfAFailedJobIsNotOfferedWithoutAClone() {
        AppModel model = ActionsTest.pullWithChecks();
        model.update(Command.CHECKS);
        var load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN));
        model.onJobLog(load.requestId(), LogText.clean(ActionsTest.log()));

        assertFalse(AppView.hintsFor(model.state()).contains(OFFERED));
        assertFalse(frame(model, 80, 24).contains("explain or fix"));
    }

    @Test
    void aJobThatPassedIsNotOffered() {
        AppModel model = ActionsTest.onRun();
        model.update(Command.HOME);
        var load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN));
        model.onJobLog(
                load.requestId(),
                LogText.clean(new JobLog(
                        List.of("fine"), 0, ActionsTest.jobs().getFirst().steps())));

        assertTrue(JobBrief.shown(model.state()).isEmpty());
        assertFalse(AppView.hintsFor(model.state()).contains(OFFERED));
    }

    @Test
    void aLongLogKeepsItsEnd() {
        List<String> lines = new ArrayList<>(ActionsTest.log().lines());
        lines.addAll(
                lines.size() - 1,
                IntStream.range(0, 2_000)
                        .mapToObj(i -> "2026-12-12T12:57:00.0Z line " + i + " \u001B[31mred")
                        .toList());
        String text = brief(onLog(new JobLog(lines, 0, ActionsTest.log().steps())));

        assertTrue(text.length() <= IssueBrief.MAX, "" + text.length());
        assertTrue(text.contains("earlier lines left out for length)\n"), text);
        assertTrue(text.contains("line 1999 red\n"));
        assertFalse(text.contains("line 0 red\n"));
        assertTrue(text.endsWith("✗ Process completed with exit code 1.\n"));
    }

    @Test
    void aLogWithoutStepsGoesWhole() {
        String text = brief(onLog(new JobLog(ActionsTest.log().lines(), 7, List.of())));

        assertFalse(text.contains("Failed step:"));
        assertTrue(text.contains("(7 earlier lines left out for length)\n▸ Run actions/checkout@v4\n"), text);
    }

    @Test
    void oneHugeLineIsCutAtItsStart() {
        String text = brief(onLog(new JobLog(List.of("😀".repeat(20_000) + "!"), 0, List.of())));

        assertTrue(text.length() <= IssueBrief.MAX, "" + text.length());
        assertTrue(text.endsWith("😀!\n"));
        assertEquals(
                0, text.codePoints().filter(c -> c >= 0xD800 && c <= 0xDFFF).count());
    }

    @Test
    void thePopupSaysWhichModeIsOn() {
        AppModel model = asking(ActionsTest.onLog(), true);
        assertAll(
                () -> assertGolden("agent-job-explain-60x16.txt", model, 60, 16),
                () -> assertGolden("agent-job-explain-80x24.txt", model, 80, 24));
        model.update(Command.NEXT_TAB);
        assertAll(
                () -> assertGolden("agent-job-fix-60x16.txt", model, 60, 16),
                () -> assertGolden("agent-job-fix-80x24.txt", model, 80, 24));
    }
}
