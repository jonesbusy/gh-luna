package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CommitDetailTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final CommitDetail.Person ALICE =
            new CommitDetail.Person("Alice Smith", "alice@example.com", "alice", AT);

    private static CommitDetail detail(String message, CommitDetail.Person committer) {
        return new CommitDetail("abc", message, ALICE, committer, List.of("p1"), Optional.empty());
    }

    @Test
    void theHeadlineIsTheFirstLineAndTheBodyTheRest() {
        CommitDetail detail = detail("Fix it\r\n\r\nBecause\nit broke\n", ALICE);
        assertEquals("Fix it", detail.headline());
        assertEquals("Because\nit broke", detail.body());
        assertEquals("", detail("One line", ALICE).body());
    }

    @Test
    void coAuthorsComeFromTheTrailersEachOnceAndNeverTheAuthor() {
        CommitDetail detail = detail("""
                Pair on it

                Co-authored-by: Bob <bob@example.com>
                co-authored-by: Bob <bob@example.com>
                Co-Authored-By: Carol <carol@example.com>
                Co-authored-by: Alice S. <ALICE@example.com>
                Signed-off-by: Dave <dave@example.com>""", ALICE);
        assertEquals(
                List.of("Bob <bob@example.com>", "Carol <carol@example.com>"),
                detail.coAuthors().stream().map(CommitDetail.Person::words).toList());
    }

    @Test
    void theCommitterIsNamedOnlyWhenSomeoneElseCommitted() {
        assertFalse(detail("x", ALICE).committedByAnother());
        assertFalse(detail("x", new CommitDetail.Person("Alice A.", "other@example.com", "alice", AT))
                .committedByAnother());
        assertTrue(detail("x", new CommitDetail.Person("GitHub", "noreply@github.com", "web-flow", AT))
                .committedByAnother());
        assertTrue(detail("x", new CommitDetail.Person("Bob", "bob@example.com", "", AT))
                .committedByAnother());
    }

    @Test
    void aPersonIsNamedWithTheirAccountOrTheirEmail() {
        assertEquals("Alice Smith (alice)", ALICE.words());
        assertEquals("Alice", new CommitDetail.Person("Alice", "a@example.com", "alice", AT).words());
        assertEquals("alice", new CommitDetail.Person("", "", "alice", AT).words());
        assertEquals("Bob <bob@example.com>", new CommitDetail.Person("Bob", "bob@example.com", "", AT).words());
        assertEquals("unknown", new CommitDetail.Person("", "", "", AT).words());
    }
}
