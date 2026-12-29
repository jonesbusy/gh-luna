package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The discussions of a repository, read from a local fake API. */
class DiscussionClientTest extends FakeGitHub {

    private static final String QUESTIONS = "{\"id\":\"C_qa\",\"name\":\"Q&A\",\"isAnswerable\":true}";
    private static final String IDEAS = "{\"id\":\"C_ideas\",\"name\":\"Ideas\",\"isAnswerable\":false}";

    private DiscussionClient client() {
        return new DiscussionClient(() -> Optional.of(TOKEN), endpoint());
    }

    private static String node(int number, String category, String more) {
        return """
                {"id":"D_%d","number":%d,"title":"Discussion %d","url":"https://github.com/d/%d","closed":false,
                 "locked":false,"isAnswered":null,"createdAt":"2026-12-01T10:00:00Z","updatedAt":"2026-12-02T10:00:00Z",
                 "upvoteCount":4,"author":{"login":"mona"},"category":%s,"comments":{"totalCount":12},
                 "labels":{"nodes":[{"name":"area/rest","color":"0366d6"}]}%s}""".formatted(number, number, number, number, category, more.isEmpty() ? "" : "," + more);
    }

    private static String page(String pinned, int total, String next, String... nodes) {
        return """
                {"data":{"repository":{"pinnedDiscussions":{"nodes":[%s]},"discussions":{"totalCount":%d,
                 "pageInfo":{"hasNextPage":%s,"endCursor":%s},"nodes":[%s]}}}}""".formatted(
                        pinned.isEmpty() ? "" : "{\"discussion\":" + pinned + "}",
                        total,
                        !next.isEmpty(),
                        next.isEmpty() ? "null" : "\"" + next + "\"",
                        String.join(",", nodes));
    }

    private List<DiscussionClient.Listed> read(boolean closed, int pages) throws IOException {
        List<DiscussionClient.Listed> reports = new ArrayList<>();
        client().discussions(REPO, closed, pages, reports::add);
        return reports;
    }

    private static List<Integer> numbers(DiscussionClient.Listed listed) {
        return listed.discussions().stream().map(Discussion::number).toList();
    }

    private JsonNode variables(int request) throws IOException {
        return new ObjectMapper().readTree(bodies.get(request)).path("variables");
    }

    @Test
    void readsWhatARowShows() throws IOException {
        reply("POST", "/graphql", 200, page("", 1, "", node(7, IDEAS, "")));

        DiscussionClient.Listed listed = read(false, 1).getFirst();

        assertEquals(
                new Discussion(
                        "D_7",
                        7,
                        "Discussion 7",
                        "https://github.com/d/7",
                        "mona",
                        new DiscussionCategory("C_ideas", "Ideas", false),
                        false,
                        false,
                        false,
                        false,
                        12,
                        4,
                        List.of("area/rest"),
                        Map.of("area/rest", 0x0366d6),
                        Instant.parse("2026-12-01T10:00:00Z"),
                        Instant.parse("2026-12-02T10:00:00Z")),
                listed.discussions().getFirst());
        assertEquals(1, listed.total());
        assertTrue(listed.next().isEmpty());
        assertFalse(listed.reading());
        assertEquals(List.of("POST /graphql"), requests, "GraphQL only: REST ignores the order and the state");
    }

    @Test
    void aCategoryWithoutAnswersIsNeitherAnsweredNorUnanswered() throws IOException {
        reply(
                "POST",
                "/graphql",
                200,
                page(
                        "",
                        3,
                        "",
                        node(1, IDEAS, ""),
                        node(2, QUESTIONS, "\"isAnswered\":false"),
                        node(3, QUESTIONS, "\"isAnswered\":true")));

        List<Discussion> found = read(false, 1).getFirst().discussions();

        assertFalse(found.get(0).answered() || found.get(0).unanswered());
        assertTrue(found.get(1).unanswered());
        assertTrue(found.get(2).answered());
    }

    @Test
    void aDeletedAuthorReadsAsGhost() throws IOException {
        reply("POST", "/graphql", 200, page("", 1, "", node(1, IDEAS, "\"author\":null")));
        assertEquals("ghost", read(false, 1).getFirst().discussions().getFirst().author());
    }

    @Test
    void thePinnedOnesComeFirstAndOnce() throws IOException {
        reply("POST", "/graphql", 200, page(node(9, IDEAS, ""), 2, "", node(1, IDEAS, ""), node(9, IDEAS, "")));

        DiscussionClient.Listed listed = read(false, 1).getFirst();

        assertEquals(List.of(9, 1), numbers(listed));
        assertTrue(listed.discussions().getFirst().pinned());
        assertFalse(listed.discussions().getLast().pinned());
    }

    @Test
    void aClosedPinnedDiscussionShowsOnlyWithTheClosedOnes() throws IOException {
        reply("POST", "/graphql", 200, page(node(9, IDEAS, "\"closed\":true"), 1, "", node(1, IDEAS, "")));

        assertEquals(List.of(1), numbers(read(false, 1).getFirst()));
        assertEquals("[\"OPEN\"]", variables(0).path("states").toString());

        assertEquals(List.of(9, 1), numbers(read(true, 1).getFirst()));
        assertEquals("[\"OPEN\",\"CLOSED\"]", variables(1).path("states").toString());
    }

    @Test
    void thePagesAreReadByCursorAndReportedAsTheyArrive() throws IOException {
        graphqlWhen.add(
                Map.entry(List.of("\"after\":\"c1\""), page("", 5, "c2", node(3, IDEAS, ""), node(2, IDEAS, ""))));
        reply("POST", "/graphql", 200, page("", 5, "c1", node(5, IDEAS, ""), node(3, IDEAS, "")));

        List<DiscussionClient.Listed> reports = read(false, 2);

        assertEquals(List.of(5, 3), numbers(reports.get(0)));
        assertTrue(reports.get(0).reading());
        assertEquals(List.of(5, 3, 2), numbers(reports.get(1)), "one that moved between two pages is listed once");
        assertFalse(reports.get(1).reading());
        assertEquals(Optional.of("c2"), reports.get(1).next());
        assertFalse(bodies.get(1).contains("pinnedDiscussions"), "the first page has them");
    }

    @Test
    void aFailedPageKeepsTheReportsBeforeIt() {
        graphqlWhen.add(
                Map.entry(List.of("\"after\":\"c1\""), "{\"errors\":[{\"message\":\"Something went wrong\"}]}"));
        reply("POST", "/graphql", 200, page("", 5, "c1", node(5, IDEAS, "")));
        List<DiscussionClient.Listed> reports = new ArrayList<>();

        IOException failure = assertThrows(IOException.class, () -> client().discussions(REPO, false, 2, reports::add));

        assertEquals("Something went wrong", failure.getMessage());
        assertEquals(1, reports.size());
    }

    @Test
    void moreReadsTheNamedPageAlone() throws IOException {
        reply("POST", "/graphql", 200, page("", 5, "", node(2, IDEAS, "")));

        DiscussionClient.Listed more = client().more(REPO, true, "c\"4&");

        assertEquals(List.of(2), numbers(more));
        assertEquals("c\"4&", variables(0).path("after").asText());
        assertEquals("[\"OPEN\",\"CLOSED\"]", variables(0).path("states").toString());
    }

    @Test
    void withoutATokenNothingIsAsked() {
        DiscussionClient signedOut = new DiscussionClient(Optional::empty, endpoint());
        assertThrows(SignInRequired.class, () -> signedOut.discussions(REPO, false, 1, _ -> {}));
        assertTrue(requests.isEmpty());
    }
}
