package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BranchNameTest {

    @Test
    void theSuggestionIsTheNumberAndTheTitleInKebabCase() {
        assertEquals("7-crash-on-start", BranchName.suggested(7, "Crash on start"));
        assertEquals("7-fix-readme-md-s-links", BranchName.suggested(7, "  Fix: `README.md`'s links!! "));
        assertEquals("7-ete-a-geneve", BranchName.suggested(7, "Été à Genève"));
        assertEquals("7", BranchName.suggested(7, "???"));
    }

    @Test
    void aLongTitleIsCutWithoutADashAtTheEnd() {
        assertEquals(
                BranchName.SUGGESTED_LENGTH,
                BranchName.suggested(7, "a".repeat(200)).length());
        assertEquals("7-" + "a".repeat(57), BranchName.suggested(7, "a".repeat(57) + " bcd"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                " ",
                "a b",
                "-a",
                "/a",
                "a/",
                "a//b",
                "a..b",
                "a.",
                ".a",
                "a/.b",
                "a.lock",
                "a.lock/b",
                "a~1",
                "a^",
                "a:b",
                "a?",
                "a*",
                "a[",
                "a\\b",
                "a@{b",
                "@",
                "HEAD"
            })
    void aNameGitRefusesIsRefused(String name) {
        assertTrue(BranchName.refusal(name).isPresent());
    }

    @ParameterizedTest
    @ValueSource(strings = {"7-crash", "feat/7-crash", "v1.2", "a@b", "été"})
    void aNameGitTakesIsTaken(String name) {
        assertEquals(Optional.empty(), BranchName.refusal(name));
    }
}
