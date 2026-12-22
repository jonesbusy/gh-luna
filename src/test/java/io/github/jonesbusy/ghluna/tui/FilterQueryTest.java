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
    void aQuotedPhraseWithAColonIsPlainText() {
        assertEquals(
                List.of(new Term(Optional.empty(), "feat: list", false), new Term(Optional.empty(), "fix: x", true)),
                FilterQuery.parse("\"feat: list\" -\"fix: x\"").terms());
    }

    @Test
    void noCompletionInsideAnOpenQuote() {
        assertEquals("\"fix re", FilterQuery.complete("\"fix re", ListFilter.QUALIFIERS));
    }

    @Test
    void aBareMinusOrALeadingColonIsPlainText() {
        assertEquals(
                List.of(new Term(Optional.empty(), "-", false), new Term(Optional.empty(), ":bug", false)),
                FilterQuery.parse("- :bug").terms());
    }

    @Test
    void aQualifierWithNoValueYetIsLeftOut() {
        // Half typed: the list must not empty while the value is still to come
        assertEquals(
                List.of(new Term(Optional.empty(), "fix", false)),
                FilterQuery.parse("fix label: -is:").terms());
    }

    @Test
    void anEmptyKeywordHasNoTerms() {
        assertTrue(FilterQuery.parse("   ").isEmpty());
    }

    @Test
    void withNoWordStartedTheSuggestionsAreTheKeys() {
        assertEquals(
                List.of("label:", "author:", "repo:", "branch:", "is:", "review:", "no:label"),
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

    @Test
    void tabCompletesAsFarAsTheQualifiersAgree() {
        assertEquals("is:fork ", FilterQuery.complete("is:f", PickerState.QUALIFIERS));
        assertEquals("luna -is:p", FilterQuery.complete("luna -is:p", PickerState.QUALIFIERS));
        assertEquals("luna -is:archived ", FilterQuery.complete("luna -is:a", PickerState.QUALIFIERS));
        assertEquals("is:", FilterQuery.complete("i", PickerState.QUALIFIERS));
        // A key that waits for a value gets no space
        assertEquals("label:", FilterQuery.complete("la", ListFilter.QUALIFIERS));
        assertEquals("no:label ", FilterQuery.complete("n", ListFilter.QUALIFIERS));
    }

    @Test
    void tabLeavesTheKeywordAloneWhenNoQualifierFits() {
        assertEquals("", FilterQuery.complete("", ListFilter.QUALIFIERS));
        assertEquals("fix ", FilterQuery.complete("fix ", ListFilter.QUALIFIERS));
        assertEquals("-", FilterQuery.complete("-", ListFilter.QUALIFIERS));
        assertEquals("fix", FilterQuery.complete("fix", ListFilter.QUALIFIERS));
        assertEquals("is:draft", FilterQuery.complete("is:draft", ListFilter.QUALIFIERS));
    }
}
