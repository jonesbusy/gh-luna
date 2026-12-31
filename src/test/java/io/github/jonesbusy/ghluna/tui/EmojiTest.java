package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class EmojiTest {

    private static String line(String body) {
        return CommentText.layout(body, 200).getFirst().text();
    }

    @Test
    void aShortcodeReadsAsItsEmoji() {
        assertEquals("✅ done 🎉", line(":white_check_mark: done :tada:"));
        assertEquals("👍🎉", line(":+1::tada:"));
        assertEquals("(🚀)", line("(:rocket:)"));
        assertEquals("⚠️ careful", line("### :warning: careful"));
    }

    @Test
    void whatGitHubReadsAsNoShortcodeStaysAsTyped() {
        for (String text : new String[] {":nope:", ":TADA:", "foo:tada:bar", "10:100:20", ":octocat:", "a : b : c"}) {
            assertEquals(text, line(text));
        }
    }

    @Test
    void aShortcodeInCodeOrInAnAddressStaysAsTyped() {
        assertEquals("write :tada: for 🎉", line("write `:tada:` for :tada:"));
        assertEquals("https://a.io/:tada:/x 🎉", line("https://a.io/:tada:/x :tada:"));
        assertEquals("🎉 (https://a.io/:tada:)", line("[:tada:](https://a.io/:tada:)"));
        assertEquals(
                "  :tada:",
                CommentText.layout("```\n:tada:\n```", 80).getFirst().text());
    }

    @Test
    void aLineFullOfColonsStaysLinear() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> line(":a".repeat(50_000)));
    }
}
