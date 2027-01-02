package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.*;

import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.CommitDetail;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CodeJumpTest {
    private static final String BASE = "https://github.com/opencontainers/image-spec/blob/main/";
    private static final String GO = BASE + "specs-go/v1/descriptor.go#L2-L3";
    private static final String MD = BASE + "descriptor.md#properties";
    private static final String SHA = "4329584c1eb9d26844361a36020da1c71c41c47f";
    private static final String BODY = "[Go](" + GO + ") [urls](" + MD + ") oras-java 4329584";

    private AppModel issue(boolean clone, String body) {
        AppModel model;
        if (clone) {
            model = CloneFixtures.insideAClone(CloneFixtures.clean());
            model.update(Command.TAB_ISSUES);
            model.update(Command.OPEN);
        } else model = IssueFixtures.opening();
        long id = IssueFixtures.request(model);
        model.onIssueHead(id, IssueFixtures.issue(WorkItem.State.OPEN, "", List.of(), List.of(), body));
        model.onIssueComments(id, 7, List.of());
        model.onIssueLinked(id, 7, List.of());
        model.onIssueEvents(id, 7, List.of());
        return model;
    }

    private CommitClient.CommitRead commit(String sha) {
        var user = new CommitDetail.Person("Alice", "", "alice", TestClock.NOW);
        return new CommitClient.CommitRead(
                new CommitDetail(sha, "Fix", user, user, List.of(), Optional.empty()), List.of());
    }

    @Test
    void conversationAndReader() throws IOException {
        for (boolean clone : List.of(false, true)) {
            var model = issue(clone, BODY);
            var open = model.state().open();
            for (int mode = 0; mode < 3; mode++) {
                if (mode == 1) model.update(Command.OPEN);
                for (int i = 0; i < 3; i++) {
                    if (mode == 2) model.update(Command.NEXT_LINK);
                    var reader = model.state().reader();
                    if (mode != 2) {
                        model.update(Command.LINKED);
                        if (!clone && mode == 1 && i == 0)
                            ProfileGoldenTest.assertFrame("jump-code-80x24.txt", model.state(), 80, 24);
                        for (int step = 0; step < i; step++) model.update(Command.MOVE_DOWN);
                    }
                    var url = new Effect.OpenUrl(List.of(GO, MD, "https://github.com/octocat/gh-luna/commit/4329584")
                            .get(i));
                    assertEquals(url, model.update(Command.OPEN_BROWSER));
                    var effect = model.update(Command.OPEN);
                    if (i == 2) {
                        var load = assertInstanceOf(Effect.LoadCommitDiff.class, effect);
                        assertEquals(open.repo(), load.repo());
                        assertEquals("4329584", load.sha());
                        model.onCommitDiff(load.requestId(), commit(SHA));
                        assertInstanceOf(
                                CodeJump.Diff.class, model.state().jump().orElseThrow());
                    } else {
                        var load = assertInstanceOf(Effect.ReadBlob.class, effect);
                        assertEquals("opencontainers/image-spec", load.repo().fullName());
                        String path = i == 0 ? "specs-go/v1/descriptor.go" : "descriptor.md";
                        assertEquals("main/" + path, load.target());
                        model.onBlob(
                                load.requestId(),
                                new ContentClient.Blob(
                                        path,
                                        SHA,
                                        i == 0 ? "a\nb\nc" : "Intro\n\n## Properties\n" + "more\n\n".repeat(40)));
                        var file = assertInstanceOf(
                                CodeJump.File.class, model.state().jump().orElseThrow());
                        assertTrue(file.notice().isEmpty());
                        if (i == 0) assertEquals(2, file.end());
                        else assertTrue(file.file().scroll() > 0);
                    }
                    assertEquals(url, model.update(Command.OPEN_BROWSER));
                    model.update(Command.CLOSE_OVERLAY);
                    assertEquals(reader, model.state().reader());
                    assertEquals(open.repo(), model.state().open().repo());
                    assertEquals(open.path(), model.state().open().path());
                    assertTrue(model.state().jump().isEmpty());
                }
            }
        }
    }

    private static void find(AppModel model, String text) {
        model.update(Command.START_FILTER);
        text.codePoints().forEach(c -> model.update(new Action.Type(c)));
        model.update(Command.OPEN);
    }

    @Test
    void slashFindsTextInACommitOpenedFromALink() {
        var model = issue(false, "4329584");
        var load = assertInstanceOf(Effect.LoadCommitDiff.class, model.update(Command.LINKED));
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("/", "find")), "nothing read yet");
        var patch =
                new FileDiff("App.java", "", "modified", 2, 0, Optional.of("@@ -1,1 +1,3 @@\n one\n+needle\n+needle"));
        model.onCommitDiff(
                load.requestId(), new CommitClient.CommitRead(commit(SHA).detail(), List.of(patch)));
        find(model, "needle");
        int first = ((CodeJump.Diff) model.state().jump().orElseThrow()).diff().cursor();
        assertTrue(first > 0);
        model.update(Command.FORK);
        assertEquals(
                first + 1,
                ((CodeJump.Diff) model.state().jump().orElseThrow()).diff().cursor());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("2 of 2"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().jump().isPresent(), "esc clears the search first");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().jump().isEmpty());
        assertEquals(TextSearch.NONE, model.state().open().work().textSearch());
    }

    @Test
    void slashInAMarkdownFileOpenedFromTheCommentPopupLeavesThePopupAlone() {
        var model = issue(false, MD);
        model.update(Command.OPEN);
        var reader = model.state().reader();
        assertTrue(reader.isPresent());
        model.update(Command.NEXT_LINK);
        reader = model.state().reader();
        var load = assertInstanceOf(Effect.ReadBlob.class, model.update(Command.OPEN));
        model.onBlob(
                load.requestId(),
                new ContentClient.Blob("descriptor.md", SHA, "# Properties\n\n" + "more\n\n".repeat(40) + "needle"));
        find(model, "needle");
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("1 of 1"));
        assertTrue(((CodeJump.File) model.state().jump().orElseThrow()).file().scroll() > 0);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(TextSearch.NONE, model.state().jump().orElseThrow().search());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().jump().isEmpty());
        assertEquals(reader, model.state().reader());
    }

    @Test
    void missingAmbiguousAndLate() {
        var model = issue(false, "4329584");
        var load = assertInstanceOf(Effect.LoadCommitDiff.class, model.update(Command.LINKED));
        model.update(Command.CLOSE_OVERLAY);
        model.onCommitDiff(load.requestId(), commit(SHA));
        assertTrue(model.state().jump().isEmpty());
        load = assertInstanceOf(Effect.LoadCommitDiff.class, model.update(Command.LINKED));
        model.onCommitDiff(load.requestId(), commit("a".repeat(40)));
        assertInstanceOf(CodeJump.Failed.class, model.state().jump().orElseThrow());
        model.update(Command.CLOSE_OVERLAY);
        load = assertInstanceOf(Effect.LoadCommitDiff.class, model.update(Command.LINKED));
        model.onDiffFailure(load.requestId(), "Ambiguous SHA");
        assertInstanceOf(CodeJump.Failed.class, model.state().jump().orElseThrow());
        model = issue(false, MD);
        var blob = assertInstanceOf(Effect.ReadBlob.class, model.update(Command.LINKED));
        model.onBlob(blob.requestId(), new ContentClient.Blob("descriptor.md", SHA, "# Other"));
        assertFalse(assertInstanceOf(CodeJump.File.class, model.state().jump().orElseThrow())
                .notice()
                .isEmpty());
    }

    @Test
    void onlyStandaloneProseAndDistinctDestinations() {
        var model = issue(
                false,
                "4329584 4329584 octocat/gh-luna@4329584 other/repo@DEADBEE https://github.com/other/repo/commit/deadbee "
                        + "sha256:abcdef12 word4329584 abcdef12x `7654321` https://example.com/abcdef1 "
                        + "a".repeat(41) + " " + MD + " " + MD + " " + MD + "-1\n\n```\n7654321\n```");
        model.update(Command.LINKED);
        assertEquals(
                4,
                assertInstanceOf(
                                PullPopup.Links.class,
                                model.state().detailPopup().orElseThrow())
                        .others()
                        .size());
    }
}
