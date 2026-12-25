package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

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
        List<String> running = AgentAnswerText.rows(answer, 60, false).stream()
                .map(CommentText.Row::text)
                .toList();
        List<String> ended = AgentAnswerText.rows(answer, 60, true).stream()
                .map(CommentText.Row::text)
                .toList();
        assertEquals(ended, running);
    }

    @Test
    void theWholeParagraphsAreNotLaidOutAgainForAWord() {
        String start = "First paragraph.\n\nSecond paragraph.\n\nThird";
        List<CommentText.Row> before = AgentAnswerText.rows(start, 60, false);
        List<CommentText.Row> after = AgentAnswerText.rows(start + " grows", 60, false);
        // The rows of the first two paragraphs are the very same objects: they were kept, not laid out again
        assertSame(before.getFirst(), after.getFirst());
        assertEquals("Third grows", after.getLast().text());
    }
}
