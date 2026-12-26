package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An answer laid out while it arrives: the whole paragraphs once, the last one again. */
class AgentAnswerTextTest {

    @Test
    void theLastParagraphStartsAfterTheLastBlankLine() {
        assertEquals(0, AgentAnswerText.split("One paragraph, still coming"));
        assertEquals("First.\n\n".length(), AgentAnswerText.split("First.\n\nSecond"));
        assertEquals("A\n\nB\n\n".length(), AgentAnswerText.split("A\n\nB\n\nC"));
    }

    @Test
    void aFencedBlockIsNeverSplit() {
        String answer = "Code:\n\n```java\nint a;\n\nint b;\n```\nafter";
        assertEquals("Code:\n\n".length(), AgentAnswerText.split(answer));
    }

    @Test
    void anIndentedLineContinuesItsItem() {
        assertEquals(0, AgentAnswerText.split("1. first\n\n   more of it"));
    }

    @Test
    void whileItArrivesItReadsAsOnceItEnded() {
        String answer = "# Build\n\nIt uses **Maven**.\n\n- one\n- two";
        List<String> running = AgentAnswerText.rows(answer, 60, CommentText.Links.NONE, false).stream()
                .map(CommentText.Row::text)
                .toList();
        List<String> ended = AgentAnswerText.rows(answer, 60, CommentText.Links.NONE, true).stream()
                .map(CommentText.Row::text)
                .toList();
        assertEquals(ended, running);
    }

    @Test
    void theWholeParagraphsAreNotLaidOutAgainForAWord() {
        String start = "First paragraph.\n\nSecond paragraph.\n\nThird";
        List<CommentText.Row> before = AgentAnswerText.rows(start, 60, CommentText.Links.NONE, false);
        List<CommentText.Row> after = AgentAnswerText.rows(start + " grows", 60, CommentText.Links.NONE, false);
        // The rows of the first two paragraphs are the very same objects: they were kept, not laid out again
        assertSame(before.getFirst(), after.getFirst());
        assertEquals("Third grows", after.getLast().text());
    }

    @Test
    void aConversationIsLaidOutOnceForAllItsFrames() {
        AgentQuestion first = AgentQuestion.asked(
                1, PullFixtures.GH_LUNA, CloneFixtures.CLONE, AgentKind.CLAUDE, "One?", TestClock.NOW);
        AgentQuestion second = first.with(
                        List.of(new AgentEvent.TextAdded("First."), new AgentEvent.Done()), TestClock.NOW)
                .followedUp(2, "Two?", TestClock.NOW);
        List<CommentText.Row> rows = AgentAnswerText.rows(second, 60);
        assertSame(rows, AgentAnswerText.rows(second.withSeen(), 60));

        AgentQuestion more = second.with(List.of(new AgentEvent.TextAdded("Second.")), TestClock.NOW);
        assertEquals("Second.", AgentAnswerText.rows(more, 60).getLast().text());
        assertEquals(rows, AgentAnswerText.rows(second, 60));
    }
}
