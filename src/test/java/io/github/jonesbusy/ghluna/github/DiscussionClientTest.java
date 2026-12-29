package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Scope;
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

    private static Scope scope(boolean closed) {
        return new Scope(closed, Optional.empty());
    }

    private List<DiscussionClient.Listed> read(boolean closed, int pages) throws IOException {
        List<DiscussionClient.Listed> reports = new ArrayList<>();
        client().discussions(REPO, scope(closed), pages, reports::add);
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

        IOException failure =
                assertThrows(IOException.class, () -> client().discussions(REPO, Scope.OPEN, 2, reports::add));

        assertEquals("Something went wrong", failure.getMessage());
        assertEquals(1, reports.size());
    }

    @Test
    void moreReadsTheNamedPageAlone() throws IOException {
        reply("POST", "/graphql", 200, page("", 5, "", node(2, IDEAS, "")));

        DiscussionClient.Listed more = client().more(REPO, scope(true), "c\"4&");

        assertEquals(List.of(2), numbers(more));
        assertEquals("c\"4&", variables(0).path("after").asText());
        assertEquals("[\"OPEN\",\"CLOSED\"]", variables(0).path("states").toString());
    }

    @Test
    void withoutATokenNothingIsAsked() {
        DiscussionClient signedOut = new DiscussionClient(Optional::empty, endpoint());
        assertThrows(SignInRequired.class, () -> signedOut.discussions(REPO, Scope.OPEN, 1, _ -> {}));
        assertTrue(requests.isEmpty());
    }

    @Test
    void oneCategoryIsAskedByItsIdAndLeavesOutThePinsOfTheOthers() throws IOException {
        reply("POST", "/graphql", 200, page(node(9, IDEAS, ""), 1, "", node(1, QUESTIONS, "")));
        DiscussionCategory questions = new DiscussionCategory("C_qa", "Q&A", true);
        List<DiscussionClient.Listed> reports = new ArrayList<>();

        client().discussions(REPO, new Scope(false, Optional.of(questions)), 1, reports::add);

        assertEquals("C_qa", variables(0).path("category").asText());
        assertEquals(List.of(1), numbers(reports.getFirst()));
    }

    @Test
    void theSearchReadsItsPagesByCursor() throws IOException {
        graphqlWhen.add(Map.entry(List.of("\"after\":\"s1\""), found(3, "", node(4, IDEAS, ""))));
        reply("POST", "/graphql", 200, found(3, "s1", node(8, QUESTIONS, "\"isAnswered\":true"), node(6, IDEAS, "")));

        DiscussionClient.Listed first = client().search("repo:o/r \"q&a\"", Optional.empty(), 1);
        assertEquals(List.of(8, 6), numbers(first));
        assertEquals(3, first.total());
        assertEquals(Optional.of("s1"), first.next());
        assertEquals("repo:o/r \"q&a\"", variables(0).path("terms").asText());

        assertEquals(List.of(4), numbers(client().search("repo:o/r", Optional.of("s1"), 1)));
        DiscussionClient.Listed all = client().search("repo:o/r", Optional.empty(), 5);
        assertEquals(List.of(8, 6, 4), numbers(all));
        assertTrue(all.next().isEmpty(), "it stops at the last page");
        assertEquals(4, requests.size());
    }

    private static String found(int total, String next, String... nodes) {
        return """
                {"data":{"search":{"discussionCount":%d,"pageInfo":{"hasNextPage":%s,"endCursor":"%s"},
                 "nodes":[%s]}}}""".formatted(total, !next.isEmpty(), next, String.join(",", nodes));
    }

    @Test
    void theCategoriesCarryWhatTheyAreFor() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"discussionCategories":{"nodes":[
                  {"id":"C_qa","name":"Q&A","description":"Ask for help","isAnswerable":true},
                  {"id":"C_ideas","name":"Ideas","description":null,"isAnswerable":false}]}}}}""");
        assertEquals(
                List.of(
                        new DiscussionCategory("C_qa", "Q&A", true, "Ask for help"),
                        new DiscussionCategory("C_ideas", "Ideas", false)),
                client().categories(REPO));
    }

    private static String comment(String id, String more, String replies) {
        return """
                {"id":"%s","databaseId":%d,"url":"https://github.com/d/1#%s","createdAt":"2026-12-02T10:00:00Z",
                 "body":"Text of %s","isAnswer":false,"isMinimized":false,"minimizedReason":null,"deletedAt":null,
                 "upvoteCount":0,"viewerHasUpvoted":false,"viewerCanMinimize":false,"viewerCanDelete":false,
                 "author":{"login":"hubot"},"reactionGroups":[],"replies":%s%s}""".formatted(id, id.hashCode() & 0xffff, id, id, replies, more.isEmpty() ? "" : "," + more);
    }

    private static String replies(int total, String next, String... nodes) {
        return """
                {"totalCount":%d,"pageInfo":{"hasNextPage":%s,"endCursor":"%s"},"nodes":[%s]}""".formatted(total, !next.isEmpty(), next, String.join(",", nodes));
    }

    private static final String NO_REPLIES = replies(0, "");

    private static String connection(int total, String previous, String... nodes) {
        return """
                {"totalCount":%d,"pageInfo":{"hasPreviousPage":%s,"startCursor":"%s"},"nodes":[%s]}""".formatted(total, !previous.isEmpty(), previous, String.join(",", nodes));
    }

    private static String discussion(String more, String conversation) {
        return "{\"data\":{\"repository\":{\"discussion\":"
                + node(
                        1,
                        QUESTIONS,
                        "\"body\":\"The question\"" + (more.isEmpty() ? "" : "," + more) + ",\"conversation\":"
                                + conversation)
                + "}}}";
    }

    private static String older(String connection) {
        return "{\"data\":{\"repository\":{\"discussion\":{\"comments\":" + connection + "}}}}";
    }

    private List<DiscussionClient.Conversation> open() throws IOException {
        List<DiscussionClient.Conversation> reports = new ArrayList<>();
        client().discussion(REPO, 1, reports::add);
        return reports;
    }

    private static List<String> ids(List<DiscussionComment> comments) {
        return comments.stream().map(DiscussionComment::id).toList();
    }

    @Test
    void aDiscussionCarriesItsFactsAndItsComments() throws IOException {
        String hidden =
                "\"isMinimized\":true,\"minimizedReason\":\"OFF_TOPIC\",\"upvoteCount\":2,\"viewerHasUpvoted\":true,"
                        + "\"reactionGroups\":[{\"content\":\"HEART\",\"viewerHasReacted\":true,\"reactors\":{\"totalCount\":3}}]";
        String deleted = "\"deletedAt\":\"2026-12-03T10:00:00Z\",\"author\":null,\"body\":\"\"";
        reply(
                "POST",
                "/graphql",
                200,
                discussion(
                        "\"closed\":true,\"stateReason\":\"OUTDATED\",\"locked\":true,\"activeLockReason\":\"TOO_HEATED\","
                                + "\"poll\":{\"question\":\"Which?\",\"totalVoteCount\":3,\"options\":{\"nodes\":["
                                + "{\"option\":\"One\",\"totalVoteCount\":2,\"viewerHasVoted\":true},"
                                + "{\"option\":\"Two\",\"totalVoteCount\":1,\"viewerHasVoted\":false}]}}",
                        connection(
                                2,
                                "",
                                comment("A", hidden, NO_REPLIES),
                                comment("B", deleted, replies(1, "", comment("B1", "", NO_REPLIES))))));

        List<DiscussionClient.Conversation> reports = open();

        assertEquals(1, reports.size());
        DiscussionDetail detail = reports.getFirst().detail();
        assertEquals("The question", detail.description().body());
        assertEquals(Optional.of("outdated"), detail.closedAs());
        assertEquals("locked as too heated", detail.lock().words());
        assertEquals(
                new DiscussionDetail.Poll(
                        "Which?",
                        3,
                        List.of(
                                new DiscussionDetail.Poll.Option("One", 2, true),
                                new DiscussionDetail.Poll.Option("Two", 1, false))),
                detail.poll().orElseThrow());
        DiscussionComment first = reports.getFirst().comments().get(0);
        assertEquals("hidden as off-topic", first.comment().moderation().hiddenWords());
        assertEquals(3, first.comment().reactions().count(Reaction.HEART));
        assertEquals(2, first.upvotes());
        assertTrue(first.upvoted());
        DiscussionComment second = reports.getFirst().comments().get(1);
        assertTrue(second.deleted());
        assertEquals("ghost", second.comment().author());
        assertEquals(List.of("B1"), ids(second.replies()));
        assertFalse(reports.getFirst().reading());
    }

    @Test
    void theNewestCommentsShowBeforeTheOlderOnesAreRead() throws IOException {
        graphqlWhen.add(
                Map.entry(List.of("\"before\":\"p1\""), older(connection(3, "", comment("A", "", NO_REPLIES)))));
        reply(
                "POST",
                "/graphql",
                200,
                discussion("", connection(3, "p1", comment("B", "", NO_REPLIES), comment("C", "", NO_REPLIES))));

        List<DiscussionClient.Conversation> reports = open();

        assertEquals(List.of("B", "C"), ids(reports.get(0).comments()));
        assertTrue(reports.get(0).reading());
        assertEquals(List.of("A", "B", "C"), ids(reports.get(1).comments()));
        assertFalse(reports.get(1).reading());
    }

    @Test
    void theOlderCommentsStopAtTheLimit() throws IOException {
        graphqlWhen.add(
                Map.entry(List.of("\"before\":"), older(connection(5000, "again", comment("A", "", NO_REPLIES)))));
        reply("POST", "/graphql", 200, discussion("", connection(5000, "p1", comment("B", "", NO_REPLIES))));

        List<DiscussionClient.Conversation> reports = open();

        assertEquals(DiscussionClient.PAGES, requests.size());
        assertFalse(reports.getLast().reading());
        assertEquals(5000, reports.getLast().total());
    }

    @Test
    void theRepliesPastTheFirstHundredAreReadFromTheirComment() throws IOException {
        graphqlWhen.add(Map.entry(
                List.of("\"id\":\"A\"", "\"after\":\"r1\""),
                "{\"data\":{\"node\":{\"replies\":" + replies(3, "", comment("A3", "", NO_REPLIES)) + "}}}"));
        String first = replies(3, "r1", comment("A1", "", NO_REPLIES), comment("A2", "", NO_REPLIES));
        reply("POST", "/graphql", 200, discussion("", connection(1, "", comment("A", "", first))));

        List<DiscussionClient.Conversation> reports = open();

        assertEquals(
                List.of("A1", "A2"), ids(reports.get(0).comments().getFirst().replies()));
        assertTrue(reports.get(0).reading());
        assertEquals(
                List.of("A1", "A2", "A3"),
                ids(reports.get(1).comments().getFirst().replies()));
    }

    @Test
    void theThreadOfAnOldAnswerComesWithTheFirstPageAndOnce() throws IOException {
        String thread = comment("A", "", replies(1, "", comment("A1", "\"isAnswer\":true", NO_REPLIES)));
        String answer = comment("A1", "\"isAnswer\":true,\"replyTo\":" + thread, NO_REPLIES);
        graphqlWhen.add(Map.entry(List.of("\"before\":\"p1\""), older(connection(2, "", thread))));
        reply(
                "POST",
                "/graphql",
                200,
                discussion("\"answer\":" + answer, connection(2, "p1", comment("B", "", NO_REPLIES))));

        List<DiscussionClient.Conversation> reports = open();

        assertEquals(List.of("A", "B"), ids(reports.get(0).comments()), "the parent of the reply marked as answer");
        assertTrue(reports.get(0).comments().getFirst().holdsAnswer());
        assertEquals(List.of("A", "B"), ids(reports.get(1).comments()));
    }

    @Test
    void aDiscussionThatIsGoneSaysSo() {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"discussion":null}},
                 "errors":[{"type":"NOT_FOUND","message":"Could not resolve to a Discussion with the number of 1."}]}""");
        IOException failure = assertThrows(IOException.class, this::open);
        assertEquals("#1 is no longer a discussion of " + REPO.fullName(), failure.getMessage());
    }

    @Test
    void permissionsAreReadForEachNode() throws IOException {
        String allowed = "\"viewerCanReact\":true,\"viewerCanUpvote\":true";
        reply(
                "POST",
                "/graphql",
                200,
                discussion(
                        allowed + ",\"viewerCanSubscribe\":true,\"viewerSubscription\":null",
                        connection(1, "", comment("C", "", replies(1, "", comment("R", allowed, NO_REPLIES))))));
        var read = open().getLast();
        assertTrue(read.detail().permissions().react());
        assertTrue(read.detail().canSubscribe());
        assertTrue(read.detail().subscription().isEmpty());
        assertFalse(read.comments().getFirst().permissions().react());
        assertTrue(read.comments().getFirst().replies().getFirst().permissions().upvote());
        assertTrue(bodies.getFirst().contains("viewerCanReact"));
    }

    @Test
    void voteUsesTheNodeAndReadsBackTheCount() throws IOException {
        for (boolean add : List.of(true, false)) {
            String field = add ? "addUpvote" : "removeUpvote";
            reply(
                    "POST",
                    "/graphql",
                    200,
                    "{\"data\":{\"" + field + "\":{\"subject\":{\"upvoteCount\":4,\"viewerHasUpvoted\":" + add
                            + ",\"viewerCanUpvote\":false}}}}");
            assertEquals(new DiscussionClient.Vote(4, add, false), client().upvote("DC_1", add));
            assertTrue(bodies.getLast().contains(field + "(input:"));
            assertEquals("DC_1", variables(bodies.size() - 1).path("id").asText());
        }
    }

    @Test
    void commentSendsTheParentOnlyForAReply() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"addDiscussionComment\":{\"comment\":{\"id\":\"DC_1\"}}}}");
        assertEquals("DC_1", client().comment("D_1", "Hello", Optional.empty()));
        assertFalse(variables(0).path("input").has("replyToId"));
        client().comment("D_1", "Hello", Optional.of("parent"));
        assertEquals("parent", variables(1).path("input").path("replyToId").asText());
    }

    @Test
    void commentEditsAndModerationUseTheGraphqlId() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{}}");
        for (var action : DiscussionClient.CommentAction.values()) {
            client().changeComment("DC_7", action, "new text");
            var input = variables(bodies.size() - 1).path("input");
            boolean edit = action == DiscussionClient.CommentAction.EDIT;
            assertEquals("DC_7", input.path(edit ? "commentId" : "id").asText());
            assertEquals(edit, input.has("body"));
        }
    }

    @Test
    void discussionFormsNeedNoIssueNameAndMissingFilesStartBlank() throws IOException {
        var category = new DiscussionClient.Category("C", "ask", "Ask", "");
        String yaml = "title: '[Ask] '\nbody:\n  - type: input\n    attributes:\n      label: Details";
        String path = "/repos/" + REPO.fullName() + "/contents/.github/DISCUSSION_TEMPLATE/ask.yml";
        reply(
                "GET",
                path,
                200,
                "{\"content\":\""
                        + java.util.Base64.getEncoder()
                                .encodeToString(yaml.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        + "\"}");
        assertTrue(client().form(REPO, category).body().contains("### Details"));
        reply("GET", path, 404, "{}");
        assertTrue(client().form(REPO, category).body().isEmpty());
        reply("GET", path, 200, "{\"content\":\"eA==\"}");
        assertThrows(IOException.class, () -> client().form(REPO, category));
    }

    @Test
    void createUsesBothNodeIds() throws IOException {
        reply(
                "POST",
                "/graphql",
                200,
                "{\"data\":{\"createDiscussion\":{\"discussion\":" + node(3, QUESTIONS, "") + "}}}");
        assertEquals(3, client().create("R", "C", "Question", "Text").number());
        assertEquals("C", variables(0).path("input").path("categoryId").asText());
        assertEquals("R", variables(0).path("input").path("repositoryId").asText());
    }

    @Test
    void managementOnlySendsTheSelectedFieldAndReadsBackTheHead() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"node\":" + node(1, QUESTIONS, "") + "}}");
        var result = client().manage("D_1", new DiscussionClient.Change(DiscussionClient.Field.TITLE, "Updated"));
        assertEquals(1, result.discussion().number());
        var input = variables(0).path("input");
        assertEquals(2, input.size());
        assertEquals("Updated", input.path("title").asText());
        assertEquals("D_1", input.path("discussionId").asText());
        assertFalse(bodies.getLast().contains("conversation:"));
    }

    @Test
    void titleIsOneQuotedSearchTerm() throws IOException {
        reply("POST", "/graphql", 200, found(0, ""));
        client().byTitle(REPO, "Say \"hello\"");
        assertEquals(
                "repo:" + REPO.fullName() + " in:title \"Say \\\"hello\\\"\"",
                variables(0).path("terms").asText());
    }
}
