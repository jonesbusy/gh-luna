package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.github.FeedEvent.Kind;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** The kind of an event, which the feed's {@code type:} filter names. */
class FeedEventKindTest {

    private static Kind kindOf(String type) throws IOException {
        String json = """
                {"id":"1","type":"%s","actor":{"login":"monalisa"},"repo":{"name":"octocat/gh-luna"},
                "created_at":"2026-12-12T08:00:00Z","payload":{}}""".formatted(type);
        return FeedClient.event(GitHubHttp.JSON.readTree(json)).orElseThrow().kind();
    }

    @Test
    void eachEventTypeHasTheKindAFilterNames() throws IOException {
        assertEquals(Kind.STAR, kindOf("WatchEvent"));
        assertEquals(Kind.FORK, kindOf("ForkEvent"));
        assertEquals(Kind.PUSH, kindOf("PushEvent"));
        assertEquals(Kind.CREATE, kindOf("CreateEvent"));
        assertEquals(Kind.DELETE, kindOf("DeleteEvent"));
        assertEquals(Kind.PULL, kindOf("PullRequestEvent"));
        assertEquals(Kind.REVIEW, kindOf("PullRequestReviewEvent"));
        assertEquals(Kind.REVIEW, kindOf("PullRequestReviewCommentEvent"));
        assertEquals(Kind.COMMENT, kindOf("IssueCommentEvent"));
        assertEquals(Kind.COMMENT, kindOf("CommitCommentEvent"));
        assertEquals(Kind.OTHER, kindOf("SponsorshipEvent"), "a type GitHub adds later still has a kind");
    }

    @Test
    void everyKindHasItsOwnWord() {
        assertEquals(
                Kind.values().length,
                java.util.Arrays.stream(Kind.values())
                        .map(Kind::word)
                        .distinct()
                        .count());
    }
}
