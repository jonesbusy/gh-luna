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

    @Test
    void withNoWordStartedTheSuggestionsAreTheKeys() {
        assertEquals(
                List.of("label:", "author:", "repo:", "branch:", "is:", "no:label"),
                FilterQuery.suggestions("", ListFilter.QUALIFIERS));
        assertEquals(List.of("owner:", "is:"), FilterQuery.suggestions("gh-luna ", PickerState.QUALIFIERS));
    }

    @Test
    void theWordBeingTypedNarrowsTheSuggestions() {
        assertEquals(
                List.of("is:fork", "is:archived", "is:private", "is:public", "is:cloned", "is:gone"),
                FilterQuery.suggestions("is:", PickerState.QUALIFIERS));
        assertEquals(List.of("is:private", "is:public"), FilterQuery.suggestions("luna -is:p", PickerState.QUALIFIERS));
        assertEquals(List.of("label:"), FilterQuery.suggestions("LA", ListFilter.QUALIFIERS));
        // A qualifier typed in full, or a word no qualifier starts with, suggests nothing
        assertEquals(List.of(), FilterQuery.suggestions("is:draft", ListFilter.QUALIFIERS));
        assertEquals(List.of(), FilterQuery.suggestions("fix", ListFilter.QUALIFIERS));
    }
}
