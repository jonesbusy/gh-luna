package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.FilterQuery.Term;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FilterQueryTest {

    @Test
    void splitsWordsQualifiersAndNegations() {
        assertEquals(
                List.of(
                        new Term(Optional.empty(), "fix", false),
                        new Term(Optional.of("label"), "bug", false),
                        new Term(Optional.of("is"), "draft", true)),
                FilterQuery.parse("Fix  label:Bug -is:draft").terms());
    }

    @Test
    void quotesKeepSpacesInAValue() {
        assertEquals(
                List.of(new Term(Optional.of("label"), "good first issue", false)),
                FilterQuery.parse("label:\"good first issue\"").terms());
        // While typing, an unclosed quote runs to the end
        assertEquals(
                List.of(new Term(Optional.empty(), "two words", false)),
                FilterQuery.parse("\"two words").terms());
    }

    @Test
    void aBareColonOrMinusIsPlainText() {
        assertEquals(
                List.of(new Term(Optional.empty(), "label:", false), new Term(Optional.empty(), "-", false)),
                FilterQuery.parse("label: -").terms());
        assertEquals("label:", FilterQuery.parse("label:").terms().get(0).text());
    }

    @Test
    void anEmptyKeywordHasNoTerms() {
        assertTrue(FilterQuery.parse("   ").isEmpty());
    }
}
