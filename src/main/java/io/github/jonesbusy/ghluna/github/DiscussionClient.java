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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The discussions of a repository. GraphQL only: REST's list ignores its order, state and category, and
 * starts with the oldest ones.
 */
@Singleton
public class DiscussionClient {

    /** The most GraphQL returns at once. */
    public static final int PAGE = 100;

    /** The login GitHub shows for a deleted account, which the API gives as no author. */
    static final String GHOST = "ghost";

    private static final String LIST_FIELDS = """
            id number title url closed locked viewerCanClose viewerCanReopen viewerCanUpdate viewerCanLabel isAnswered createdAt updatedAt upvoteCount
            author { login }
            category { id name isAnswerable }
            comments { totalCount }
            labels(first: 20) { nodes { name color } }""";

    /** Pages of 100 comments, and of 100 replies to one comment, read at most: GitHub gives them one after another. */
    static final int PAGES = 10;

    private static final String COMMENT_FIELDS = """
            id databaseId url createdAt body isAnswer isMinimized minimizedReason deletedAt
            upvoteCount viewerHasUpvoted viewerCanReact viewerCanUpvote viewerCanMinimize viewerCanUnminimize viewerCanDelete
            viewerCanMarkAsAnswer viewerCanUnmarkAsAnswer viewerDidAuthor viewerCanUpdate
            author { login }
            reactionGroups { content viewerHasReacted reactors { totalCount } }""";

    private static final String THREAD_FIELDS = COMMENT_FIELDS
            + " replies(first: 100) { totalCount pageInfo { hasNextPage endCursor } nodes { " + COMMENT_FIELDS + " } }";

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

    /**
     * A discussion with the comments read so far.
     *
     * @param comments the oldest first, each with its replies
     * @param total how many comments GitHub counts, without the replies
     * @param reading whether more of the same read follows
     */
    public record Conversation(DiscussionDetail detail, List<DiscussionComment> comments, int total, boolean reading) {

        public Conversation {
            comments = List.copyOf(comments);
        }

        public Conversation with(List<DiscussionComment> value) {
            return new Conversation(detail, value, total, reading);
        }
    }

    /**
     * Blocking. The discussion with its newest 100 comments and the thread of its answer, then the older comments, then
     * the replies past the first 100 of a comment. Each step is reported with those before it.
     */
    public void discussion(RepoRef repo, int number, Consumer<Conversation> report) throws IOException {
        JsonNode node = opened(repo, number);
        DiscussionDetail detail = detail(node);
        JsonNode connection = node.path("conversation");
        int total = connection.path("totalCount").asInt();
        JsonNode answer = node.path("answer");
        JsonNode answered = answer.path("replyTo").isObject() ? answer.path("replyTo") : answer;
        Map<String, String> moreReplies = new LinkedHashMap<>();
        Optional<DiscussionComment> answerThread =
                answered.isObject() ? Optional.of(thread(answered, moreReplies)) : Optional.empty();
        List<DiscussionComment> comments = threads(connection, moreReplies);
        Optional<String> before = previous(connection);
        for (int page = 2; before.isPresent() && page <= PAGES; page++) {
            report.accept(new Conversation(detail, withAnswer(comments, answerThread), total, true));
            ObjectNode variables = GitHubHttp.variables(repo);
            variables.put("number", number);
            variables.put("before", before.get());
            connection = http.graphql("""
                            query($owner: String!, $name: String!, $number: Int!, $before: String) {
                              repository(owner: $owner, name: $name) {
                                discussion(number: $number) {
                                  comments(last: 100, before: $before) {
                                    pageInfo { hasPreviousPage startCursor }
                                    nodes { %s }
                                  }
                                }
                              }
                            }""".formatted(THREAD_FIELDS), variables, "GitHub could not list the comments")
                    .path("data")
                    .path("repository")
                    .path("discussion")
                    .path("comments");
            comments.addAll(0, threads(connection, moreReplies));
            before = previous(connection);
        }
        List<DiscussionComment> all = withAnswer(comments, answerThread);
        for (Map.Entry<String, String> more : moreReplies.entrySet()) {
            report.accept(new Conversation(detail, all, total, true));
            List<DiscussionComment> replies = replies(more.getKey(), more.getValue());
            all.replaceAll(comment -> {
                if (!comment.id().equals(more.getKey())) {
                    return comment;
                }
                List<DiscussionComment> joined = new ArrayList<>(comment.replies());
                joined.addAll(replies);
                return comment.withReplies(joined);
            });
        }
        report.accept(new Conversation(detail, all, total, false));
    }

    private JsonNode opened(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        JsonNode reply =
                http.graphqlReply("""
                query($owner: String!, $name: String!, $number: Int!) {
                  repository(owner: $owner, name: $name) {
                    discussion(number: $number) {
                      %s
                      body stateReason activeLockReason viewerHasUpvoted viewerCanReact viewerCanUpvote viewerCanSubscribe viewerSubscription
                      reactionGroups { content viewerHasReacted reactors { totalCount } }
                      poll {
                        question totalVoteCount
                        options(first: 20, orderBy: {field: AUTHORED_ORDER, direction: ASC}) {
                          nodes { option totalVoteCount viewerHasVoted }
                        }
                      }
                      answer { %s replyTo { %s } }
                      conversation: comments(last: 100) {
                        totalCount
                        pageInfo { hasPreviousPage startCursor }
                        nodes { %s }
                      }
                    }
                  }
                }""".formatted(LIST_FIELDS, THREAD_FIELDS, THREAD_FIELDS, THREAD_FIELDS), variables);
        if (reply.path("errors").path(0).path("type").asText("").equals("NOT_FOUND")) {
            throw new IOException("#" + number + " is no longer a discussion of " + repo.fullName());
        }
        GitHubHttp.refuseErrors(reply, "GitHub could not read the discussion");
        return reply.path("data").path("repository").path("discussion");
    }

    /** The replies to the comment {@code id} after the page {@code cursor} ends. */
    private List<DiscussionComment> replies(String id, String cursor) throws IOException {
        List<DiscussionComment> replies = new ArrayList<>();
        Optional<String> after = Optional.of(cursor);
        for (int page = 2; after.isPresent() && page <= PAGES; page++) {
            ObjectNode variables = JsonNodeFactory.instance.objectNode();
            variables.put("id", id);
            variables.put("after", after.get());
            JsonNode connection = http.graphql(
                            """
                            query($id: ID!, $after: String) {
                              node(id: $id) {
                                ... on DiscussionComment {
                                  replies(first: 100, after: $after) {
                                    pageInfo { hasNextPage endCursor }
                                    nodes { %s }
                                  }
                                }
                              }
                            }""".formatted(COMMENT_FIELDS), variables, "GitHub could not list the replies")
                    .path("data")
                    .path("node")
                    .path("replies");
            connection.path("nodes").forEach(node -> replies.add(comment(node, List.of(), 0)));
            after = next(connection);
        }
        return replies;
    }

    /** The comments with the thread of the answer, which may be older than those read. */
    private static List<DiscussionComment> withAnswer(
            List<DiscussionComment> comments, Optional<DiscussionComment> answer) {
        List<DiscussionComment> all = new ArrayList<>(comments);
        answer.filter(thread -> comments.stream().noneMatch(one -> one.id().equals(thread.id())))
                .ifPresent(all::addFirst);
        return all;
    }

    private static List<DiscussionComment> threads(JsonNode connection, Map<String, String> moreReplies) {
        List<DiscussionComment> threads = new ArrayList<>();
        connection.path("nodes").forEach(node -> threads.add(thread(node, moreReplies)));
        return threads;
    }

    /** A comment with its first replies; where more follow, {@code moreReplies} gets its id and their cursor. */
    private static DiscussionComment thread(JsonNode node, Map<String, String> moreReplies) {
        JsonNode connection = node.path("replies");
        List<DiscussionComment> replies = new ArrayList<>();
        connection.path("nodes").forEach(reply -> replies.add(comment(reply, List.of(), 0)));
        next(connection).ifPresent(cursor -> moreReplies.put(text(node, "id"), cursor));
        return comment(node, replies, connection.path("totalCount").asInt());
    }

    private static DiscussionComment comment(JsonNode node, List<DiscussionComment> replies, int replyCount) {
        Comment.Moderation moderation = new Comment.Moderation(
                node.path("isMinimized").asBoolean(false),
                HideReason.of(text(node, "minimizedReason")),
                node.path(node.path("isMinimized").asBoolean() ? "viewerCanUnminimize" : "viewerCanMinimize")
                        .asBoolean(false),
                node.path("viewerCanDelete").asBoolean(false));
        return new DiscussionComment(
                new Comment(
                        login(node.path("author")),
                        instant(node, "createdAt"),
                        text(node, "body"),
                        false,
                        node.path("databaseId").asLong(),
                        text(node, "id"),
                        moderation,
                        reactions(node)),
                text(node, "url"),
                node.path("upvoteCount").asInt(),
                node.path("viewerHasUpvoted").asBoolean(false),
                node.path("isAnswer").asBoolean(false),
                node.hasNonNull("deletedAt"),
                replies,
                replyCount,
                permissions(node));
    }

    private static DiscussionDetail detail(JsonNode node) {
        Discussion discussion = discussion(node, false);
        String reason = text(node, "stateReason").toLowerCase(Locale.ROOT);
        Comment description = new Comment(
                discussion.author(),
                discussion.createdAt(),
                text(node, "body"),
                false,
                0,
                discussion.id(),
                Comment.Moderation.UNKNOWN,
                reactions(node));
        return new DiscussionDetail(
                discussion,
                description,
                Optional.of(reason).filter(words -> discussion.closed() && !words.isEmpty()),
                new Lock(discussion.locked(), LockReason.ofGraphql(text(node, "activeLockReason"))),
                node.path("viewerHasUpvoted").asBoolean(false),
                poll(node.path("poll")),
                permissions(node),
                node.path("viewerCanSubscribe").asBoolean(false),
                Subscription.of(text(node, "viewerSubscription")));
    }

    private static Optional<DiscussionDetail.Poll> poll(JsonNode node) {
        if (!node.isObject()) {
            return Optional.empty();
        }
        List<DiscussionDetail.Poll.Option> options = new ArrayList<>();
        node.path("options")
                .path("nodes")
                .forEach(option -> options.add(new DiscussionDetail.Poll.Option(
                        text(option, "option"),
                        option.path("totalVoteCount").asInt(),
                        option.path("viewerHasVoted").asBoolean(false))));
        return Optional.of(new DiscussionDetail.Poll(
                text(node, "question"), node.path("totalVoteCount").asInt(), options));
    }

    private static ReactionTally reactions(JsonNode node) {
        Map<Reaction, Integer> counts = new EnumMap<>(Reaction.class);
        Set<Reaction> mine = new HashSet<>();
        for (JsonNode group : node.path("reactionGroups")) {
            Reaction.of(text(group, "content")).ifPresent(reaction -> {
                counts.put(reaction, group.path("reactors").path("totalCount").asInt());
                if (group.path("viewerHasReacted").asBoolean(false)) {
                    mine.add(reaction);
                }
            });
        }
        return new ReactionTally(counts, mine);
    }

    private static Optional<String> previous(JsonNode connection) {
        JsonNode page = connection.path("pageInfo");
        return page.path("hasPreviousPage").asBoolean(false)
                ? Optional.of(text(page, "startCursor")).filter(cursor -> !cursor.isEmpty())
                : Optional.empty();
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
                instant(node, "updatedAt"),
                new Discussion.Access(
                        node.path("viewerCanClose").asBoolean(),
                        node.path("viewerCanReopen").asBoolean(),
                        node.path("viewerCanUpdate").asBoolean(),
                        node.path("viewerCanLabel").asBoolean()));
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

    private static DiscussionDetail.Permissions permissions(JsonNode node) {
        return new DiscussionDetail.Permissions(
                node.path("viewerCanReact").asBoolean(false),
                node.path("viewerCanUpvote").asBoolean(false),
                node.path("viewerCanMarkAsAnswer").asBoolean(),
                node.path("viewerCanUnmarkAsAnswer").asBoolean(),
                node.path("viewerDidAuthor").asBoolean()
                        && node.path("viewerCanUpdate").asBoolean());
    }

    public record Vote(int count, boolean mine, boolean canUpvote) {}

    public Vote upvote(String id, boolean add) throws IOException {
        String field = add ? "addUpvote" : "removeUpvote";
        JsonNode subject = http.graphql("""
                mutation($id: ID!) {
                  %s(input: {subjectId: $id}) { subject { upvoteCount viewerHasUpvoted viewerCanUpvote } }
                }
                """.formatted(field), Map.of("id", id))
                .path("data")
                .path(field)
                .path("subject");
        if (!subject.path("upvoteCount").isInt()
                || !subject.path("viewerHasUpvoted").isBoolean())
            throw new IOException("GitHub did not return the vote. Refresh with r");
        return new Vote(
                subject.path("upvoteCount").asInt(),
                subject.path("viewerHasUpvoted").asBoolean(),
                subject.path("viewerCanUpvote").asBoolean(false));
    }

    public String comment(String discussionId, String body, Optional<String> parent) throws IOException {
        if (body.isBlank()) throw new IllegalArgumentException("A comment needs text");
        ObjectNode variables = JsonNodeFactory.instance.objectNode();
        var input = variables.putObject("input");
        input.put("discussionId", discussionId).put("body", body);
        parent.ifPresent(id -> input.put("replyToId", id));
        String id = text(
                http.graphql("""
                mutation($input: AddDiscussionCommentInput!) {
                  addDiscussionComment(input: $input) { comment { id url } }
                }
                """, variables)
                        .path("data")
                        .path("addDiscussionComment")
                        .path("comment"),
                "id");
        if (id.isBlank()) throw new IOException("No comment returned. Refresh before retrying");
        return id;
    }

    public enum CommentAction {
        MARK("markDiscussionCommentAsAnswer"),
        UNMARK("unmarkDiscussionCommentAsAnswer"),
        DELETE("deleteDiscussionComment"),
        EDIT("updateDiscussionComment");
        private final String field;

        CommentAction(String field) {
            this.field = field;
        }
    }

    public void changeComment(String id, CommentAction action, String body) throws IOException {
        var input = JsonNodeFactory.instance.objectNode();
        if (action == CommentAction.EDIT) {
            if (body.isBlank()) throw new IllegalArgumentException("Write a comment");
            input.put("commentId", id).put("body", body);
        } else input.put("id", id);
        mutate(action.field, input);
    }

    private void mutate(String field, ObjectNode input) throws IOException {
        String type = Character.toUpperCase(field.charAt(0)) + field.substring(1) + "Input";
        ObjectNode variables = JsonNodeFactory.instance.objectNode();
        variables.set("input", input);
        http.graphql(
                "mutation($input: " + type + "!) { " + field + "(input: $input) { clientMutationId } }", variables);
    }

    public record Category(String id, String slug, String name, String description) {
        public IssueTemplate template(String title, String body) {
            return new IssueTemplate(id, name, description, title, body, List.of(), List.of(), Optional.empty());
        }
    }

    public record Destination(String repositoryId, List<Category> categories) {
        public Destination {
            categories = List.copyOf(categories);
        }
    }

    public Destination destinations(RepoRef repo) throws IOException {
        var repository =
                http.graphql("""
                query($owner: String!, $name: String!) {
                  repository(owner: $owner, name: $name) {
                    id
                    discussionCategories(first: 25, filterByAssignable: true) { nodes { id name description slug } }
                  }
                }
                """, GitHubHttp.variables(repo)).path("data").path("repository");
        List<Category> categories = new ArrayList<>();
        for (var node : repository.path("discussionCategories").path("nodes")) {
            categories.add(
                    new Category(text(node, "id"), text(node, "slug"), text(node, "name"), text(node, "description")));
        }
        return new Destination(text(repository, "id"), categories);
    }

    public IssueTemplate form(RepoRef repo, Category category) throws IOException {
        var response = http.get("/repos/" + repo.fullName() + "/contents/.github/DISCUSSION_TEMPLATE/"
                + GitHubHttp.segment(category.slug() + ".yml"));
        if (response.status() == 404) return category.template("", "");
        if (!response.ok()) throw new IOException("Cannot read the category form");
        String raw =
                new String(Base64.getMimeDecoder().decode(text(response.json(), "content")), StandardCharsets.UTF_8);
        var form = IssueTemplates.yaml(raw)
                .filter(node -> node.path("body").isArray())
                .orElseThrow(() -> new IOException("Cannot parse the category form"));
        return category.template(text(form, "title"), IssueForm.markdown(form.path("body")));
    }

    public Discussion create(String repo, String category, String title, String body) throws IOException {
        if (title.isBlank()) throw new IllegalArgumentException("A discussion needs a title");
        ObjectNode variables = JsonNodeFactory.instance.objectNode();
        variables
                .putObject("input")
                .put("repositoryId", repo)
                .put("categoryId", category)
                .put("title", title)
                .put("body", body);
        var node = http.graphql("""
                mutation($input: CreateDiscussionInput!) {
                  createDiscussion(input: $input) { discussion { %s } }
                }
                """.formatted(LIST_FIELDS), variables)
                .path("data")
                .path("createDiscussion")
                .path("discussion");
        if (node.path("number").asInt() == 0) throw new IOException("No discussion returned. Refresh before retrying");
        return discussion(node, false);
    }

    public enum Field {
        CLOSE,
        REOPEN,
        TITLE,
        BODY,
        CATEGORY,
        LOCK,
        UNLOCK,
        LABELS
    }

    public record Change(Field field, String value, List<String> add, List<String> remove) {
        public Change(Field field, String value) {
            this(field, value, List.of(), List.of());
        }
    }

    public DiscussionDetail manage(String id, Change change) throws IOException {
        var input = JsonNodeFactory.instance.objectNode();
        input.put("discussionId", id);
        switch (change.field()) {
            case CLOSE -> mutate("closeDiscussion", input.put("reason", change.value()));
            case REOPEN -> mutate("reopenDiscussion", input);
            case TITLE -> mutate("updateDiscussion", input.put("title", change.value()));
            case BODY -> mutate("updateDiscussion", input.put("body", change.value()));
            case CATEGORY -> mutate("updateDiscussion", input.put("categoryId", change.value()));
            case LOCK, UNLOCK -> {
                var lock = JsonNodeFactory.instance.objectNode().put("lockableId", id);
                if (!change.value().isEmpty()) lock.put("lockReason", change.value());
                mutate(change.field() == Field.LOCK ? "lockLockable" : "unlockLockable", lock);
            }
            case LABELS -> {
                labelChange(id, change.add(), "addLabelsToLabelable");
                labelChange(id, change.remove(), "removeLabelsFromLabelable");
            }
        }
        var head = http.graphql("""
                query($id: ID!) {
                  node(id: $id) { ... on Discussion {
                    %s
                    body stateReason activeLockReason viewerHasUpvoted viewerCanReact viewerCanUpvote viewerCanSubscribe viewerSubscription
                    reactionGroups { content viewerHasReacted reactors { totalCount } }
                  } }
                }
                """.formatted(LIST_FIELDS), Map.of("id", id))
                .path("data")
                .path("node");
        if (!id.equals(text(head, "id"))) throw new IOException("Change sent. Refresh to see the discussion");
        return detail(head);
    }

    private void labelChange(String id, List<String> ids, String field) throws IOException {
        if (ids.isEmpty()) return;
        var input = JsonNodeFactory.instance.objectNode().put("labelableId", id);
        var labels = input.putArray("labelIds");
        ids.forEach(labels::add);
        mutate(field, input);
    }

    public record Labels(Map<String, String> ids, Map<String, Integer> colors) {}

    public Labels labels(RepoRef repo) throws IOException {
        var vars = GitHubHttp.variables(repo);
        Map<String, String> ids = new LinkedHashMap<>();
        Map<String, Integer> colors = new HashMap<>();
        while (true) {
            var page = http.graphql("""
                query($owner:String!, $name:String!, $after:String) {
                  repository(owner:$owner,name:$name) {
                    labels(first:100,after:$after) { nodes { id name color } pageInfo { hasNextPage endCursor } }
                  }
                }
                """, vars).path("data").path("repository").path("labels");
            var nodes = page.path("nodes");
            for (var label : nodes) ids.put(text(label, "name"), text(label, "id"));
            colors.putAll(colors(nodes));
            var next = next(page);
            if (next.isEmpty()) return new Labels(Map.copyOf(ids), Map.copyOf(colors));
            vars.put("after", next.get());
        }
    }

    public Listed byTitle(RepoRef repo, String title) throws IOException {
        String quoted = title.replace("\\", "\\\\").replace("\"", "\\\"");
        return search("repo:" + repo.fullName() + " in:title \"" + quoted + "\"", Optional.empty(), 1);
    }
}
