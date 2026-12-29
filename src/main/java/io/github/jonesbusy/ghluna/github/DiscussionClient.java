package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.colors;
import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.names;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The discussions of a repository, read-only. GraphQL only: REST's list ignores its order, state and category, and
 * starts with the oldest ones.
 */
@Singleton
public class DiscussionClient {

    /** The most GraphQL returns at once. */
    public static final int PAGE = 100;

    /** The login GitHub shows for a deleted account, which the API gives as no author. */
    static final String GHOST = "ghost";

    private static final String LIST_FIELDS = """
            id number title url closed locked isAnswered createdAt updatedAt upvoteCount
            author { login }
            category { id name isAnswerable }
            comments { totalCount }
            labels(first: 20) { nodes { name color } }""";

    private final GitHubHttp http;

    @Inject
    public DiscussionClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    DiscussionClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /**
     * Which discussions to list.
     *
     * @param closed whether the closed ones are listed too, not only the open ones
     * @param category the one category to list, empty for all of them
     */
    public record Scope(boolean closed, Optional<DiscussionCategory> category) {

        public static final Scope OPEN = new Scope(false, Optional.empty());

        public boolean holds(Discussion discussion) {
            return (closed || !discussion.closed())
                    && category.map(DiscussionCategory::id)
                            .map(discussion.category().id()::equals)
                            .orElse(true);
        }
    }

    /**
     * Discussions as GitHub lists them, the most recently updated first.
     *
     * @param total how many GitHub counts in the scope asked
     * @param next the cursor of the page after them, empty at the end
     * @param reading whether more of the same read follows
     */
    public record Listed(List<Discussion> discussions, int total, Optional<String> next, boolean reading) {

        public Listed {
            discussions = List.copyOf(discussions);
        }
    }

    /**
     * Blocking. The first {@code pages} pages of the discussions, the pinned ones first. GitHub names a page by the
     * cursor of the one before, so they are read one after another, and each is reported as it arrives, with those
     * before it.
     */
    public void discussions(RepoRef repo, Scope scope, int pages, Consumer<Listed> report) throws IOException {
        List<Discussion> all = new ArrayList<>();
        Set<Integer> listed = new HashSet<>();
        Optional<String> cursor = Optional.empty();
        for (int page = 1; page <= Math.max(1, pages); page++) {
            JsonNode repository = page(repo, scope, cursor);
            for (JsonNode pin : repository.path("pinnedDiscussions").path("nodes")) {
                Discussion pinned = discussion(pin.path("discussion"), true);
                if (scope.holds(pinned) && listed.add(pinned.number())) {
                    all.add(pinned);
                }
            }
            Listed read = listed(repository.path("discussions"));
            read.discussions().stream().filter(one -> listed.add(one.number())).forEach(all::add);
            cursor = read.next();
            boolean last = page >= pages || cursor.isEmpty();
            report.accept(new Listed(all, read.total(), cursor, !last));
            if (last) {
                return;
            }
        }
    }

    /** Blocking. The page of discussions {@code after} names, as {@link Listed#next} gave it. */
    public Listed more(RepoRef repo, Scope scope, String after) throws IOException {
        return listed(page(repo, scope, Optional.of(after)).path("discussions"));
    }

    /**
     * Blocking. {@code pages} pages of what GitHub's search finds for {@code terms}, which name the repository, from the
     * page {@code after} names or the first one. It lists 1000 at most, and ignores any order asked.
     */
    public Listed search(String terms, Optional<String> after, int pages) throws IOException {
        List<Discussion> all = new ArrayList<>();
        Optional<String> cursor = after;
        int total = 0;
        for (int page = 1; page <= pages; page++) {
            ObjectNode variables = JsonNodeFactory.instance.objectNode();
            variables.put("terms", terms);
            cursor.ifPresent(from -> variables.put("after", from));
            JsonNode found = http.graphql(
                            """
                            query($terms: String!, $after: String) {
                              search(type: DISCUSSION, first: %d, after: $after, query: $terms) {
                                discussionCount
                                pageInfo { hasNextPage endCursor }
                                nodes { ... on Discussion { %s } }
                              }
                            }""".formatted(PAGE, LIST_FIELDS), variables, "GitHub could not search the discussions")
                    .path("data")
                    .path("search");
            found.path("nodes").forEach(node -> all.add(discussion(node, false)));
            total = found.path("discussionCount").asInt();
            cursor = next(found);
            if (cursor.isEmpty()) {
                break;
            }
        }
        return new Listed(all, total, cursor, false);
    }

    /** Blocking. The categories of the discussions, in GitHub's order: a repository has 25 at most. */
    public List<DiscussionCategory> categories(RepoRef repo) throws IOException {
        JsonNode nodes = http.graphql("""
                        query($owner: String!, $name: String!) {
                          repository(owner: $owner, name: $name) {
                            discussionCategories(first: 25) { nodes { id name description isAnswerable } }
                          }
                        }""", GitHubHttp.variables(repo), "GitHub could not list the categories")
                .path("data")
                .path("repository")
                .path("discussionCategories")
                .path("nodes");
        List<DiscussionCategory> categories = new ArrayList<>();
        nodes.forEach(node -> categories.add(category(node)));
        return categories;
    }

    private JsonNode page(RepoRef repo, Scope scope, Optional<String> after) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        after.ifPresent(cursor -> variables.put("after", cursor));
        ArrayNode states = variables.putArray("states").add("OPEN");
        if (scope.closed()) {
            states.add("CLOSED");
        }
        scope.category().ifPresent(category -> variables.put("category", category.id()));
        String pinned = after.isPresent()
                ? ""
                : "pinnedDiscussions(first: 10) { nodes { discussion { " + LIST_FIELDS + " } } }";
        return http.graphql(
                        """
                        query($owner: String!, $name: String!, $after: String, $states: [DiscussionState!],
                            $category: ID) {
                          repository(owner: $owner, name: $name) {
                            %s
                            discussions(first: %d, after: $after, states: $states, categoryId: $category,
                                orderBy: {field: UPDATED_AT, direction: DESC}) {
                              totalCount
                              pageInfo { hasNextPage endCursor }
                              nodes { %s }
                            }
                          }
                        }""".formatted(pinned, PAGE, LIST_FIELDS), variables, "GitHub could not list the discussions")
                .path("data")
                .path("repository");
    }

    private static Listed listed(JsonNode connection) {
        List<Discussion> discussions = new ArrayList<>();
        connection.path("nodes").forEach(node -> discussions.add(discussion(node, false)));
        return new Listed(discussions, connection.path("totalCount").asInt(), next(connection), false);
    }

    private static Optional<String> next(JsonNode connection) {
        JsonNode page = connection.path("pageInfo");
        return page.path("hasNextPage").asBoolean(false)
                ? Optional.of(text(page, "endCursor")).filter(cursor -> !cursor.isEmpty())
                : Optional.empty();
    }

    private static Discussion discussion(JsonNode node, boolean pinned) {
        JsonNode labels = node.path("labels").path("nodes");
        return new Discussion(
                text(node, "id"),
                node.path("number").asInt(),
                text(node, "title"),
                text(node, "url"),
                login(node.path("author")),
                category(node.path("category")),
                node.path("closed").asBoolean(false),
                node.path("isAnswered").asBoolean(false),
                node.path("locked").asBoolean(false),
                pinned,
                node.path("comments").path("totalCount").asInt(),
                node.path("upvoteCount").asInt(),
                names(labels),
                colors(labels),
                instant(node, "createdAt"),
                instant(node, "updatedAt"));
    }

    private static DiscussionCategory category(JsonNode node) {
        return new DiscussionCategory(
                text(node, "id"),
                text(node, "name"),
                node.path("isAnswerable").asBoolean(false),
                text(node, "description"));
    }

    private static String login(JsonNode author) {
        String login = text(author, "login");
        return login.isEmpty() ? GHOST : login;
    }
}
