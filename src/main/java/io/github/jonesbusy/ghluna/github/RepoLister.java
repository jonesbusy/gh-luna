package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.kohsuke.github.GHMyself;
import org.kohsuke.github.GHOrganization;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.HttpException;

/**
 * Lists repositories for one scope (the signed-in user, one organisation or user, or everything) and the
 * organisations the user belongs to. Read-only: GET calls only.
 */
@Singleton
public class RepoLister {

    /** GitHub's maximum page size, so a long list costs as few calls as possible. */
    static final int PAGE_SIZE = 100;

    /**
     * The last page GitHub lists by number: it gives the first ten thousand entries of a list, and answers 422 past
     * them.
     */
    static final int LAST_PAGE = 100;

    /**
     * Pages asked side by side: the whole list is read, so more at once than for a list read as it is scrolled, still
     * well under GitHub's limit on concurrent requests.
     */
    static final int PARALLEL = 8;

    /** Repositories a search gives in one answer, the most GitHub gives. */
    public static final int FOUND = 100;

    private static final String USER = "/user";

    private static final DateTimeFormatter SAVED_AT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final Supplier<Optional<Token>> tokens;
    private final Runnable rejected;
    private final String endpoint;
    private final ListCache cache;
    private final GitHubHttp http;
    private final PagedList paged;
    private final int perPage;

    @Inject
    public RepoLister(TokenSource tokens, ListCache cache) {
        this(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT, cache, PAGE_SIZE);
    }

    RepoLister(Supplier<Optional<Token>> tokens, String endpoint, ListCache cache) {
        this(tokens, () -> {}, endpoint, cache, PAGE_SIZE);
    }

    /**
     * {@code rejected} runs when GitHub refuses the token, so the next call looks for a fresh one. {@code perPage} is
     * small in a test, so it reads many pages.
     */
    RepoLister(Supplier<Optional<Token>> tokens, Runnable rejected, String endpoint, ListCache cache, int perPage) {
        this.tokens = tokens;
        this.rejected = rejected;
        this.endpoint = endpoint;
        this.cache = cache;
        this.perPage = perPage;
        this.http = new GitHubHttp(tokens, rejected, endpoint);
        this.paged = new PagedList(http, cache, perPage, LAST_PAGE, PARALLEL);
    }

    /** Lists the repositories of one scope. Blocking: call it off the UI thread. */
    public RepoListing list(RepoScope scope) {
        return list(scope, page -> {});
    }

    /**
     * As {@link #list(RepoScope)}, but reports the list as it grows, so a long list shows while it loads. The saved copy
     * comes first, when there is one; then the first page, then batches of pages read side by side, each with the saved
     * pages after it, so the list does not shrink while it is confirmed. Each report is a {@link RepoListing.Partial};
     * the return value is the final {@link RepoListing.Listed}. Every page is saved and asked with its ETag: an
     * unchanged list costs no rate limit.
     */
    public RepoListing list(RepoScope scope, Consumer<RepoListing.Partial> progress) {
        if (scope instanceof RepoScope.Local) {
            return new RepoListing.Skipped();
        }
        Optional<Token> token = tokens.get();
        if (token.isEmpty()) {
            return new RepoListing.NoToken();
        }
        Token value = token.get();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            // Asked beside the pages: the login saved last time labels the saved copy, shown before GitHub answers
            Optional<String> savedLogin = cache.read(value, USER).map(entry -> loginOf(entry.body()));
            Future<String> asked = pool.submit(() -> login(value));
            Optional<String> path = switch (scope) {
                case RepoScope.Local ignored -> throw new IllegalStateException("A local scope is never listed");
                case RepoScope.Personal ignored -> Optional.of("/user/repos?type=owner&per_page=" + perPage);
                case RepoScope.Everything ignored -> Optional.of("/user/repos?per_page=" + perPage);
                case RepoScope.Starred ignored -> Optional.of("/user/starred?per_page=" + perPage);
                case RepoScope.Owner owner -> ownerPath(value, owner.login());
            };
            if (path.isEmpty()) {
                joined(asked);
                return new RepoListing.Failed("No organisation or user named " + ((RepoScope.Owner) scope).login());
            }
            AtomicReference<PagedList.Read> last = new AtomicReference<>();
            paged.read(value, path.get(), paged.lastPage(), true, read -> {
                if (!read.reading()) {
                    last.set(read);
                    return;
                }
                try {
                    String login = savedLogin.isPresent() ? savedLogin.get() : joined(asked);
                    progress.accept(partial(login, value, read.bodies()));
                } catch (IOException failure) {
                    // No login to show the pages with: the same failure ends the list once the read is over
                }
            });
            String login = joined(asked);
            PagedList.Read read = last.get();
            RepoListing.Partial found = partial(login, value, read.bodies());
            Optional<String> notice = read.failure()
                    .map(reason -> read.savedAt()
                            .map(savedAt -> "Saved copy from " + SAVED_AT.format(savedAt) + ": " + reason)
                            .orElse("GitHub stopped after " + found.repos().size() + ": " + reason));
            if (notice.isEmpty() && read.more()) {
                notice = Optional.of("GitHub lists the first " + found.repos().size() + " only");
            }
            return new RepoListing.Listed(
                    login,
                    value.source(),
                    found.repos(),
                    found.flags(),
                    found.pushed(),
                    notice.map(text -> text.replace(value.value(), "***")));
        } catch (ViewerClient.RejectedTokenException e) {
            return new RepoListing.Rejected(value.source());
        } catch (IOException e) {
            return new RepoListing.Failed(describe(e, value));
        } catch (RuntimeException e) {
            return new RepoListing.Failed(describe(e, value));
        }
    }

    /** The answer of a call run on another thread, with the exception a direct call throws. */
    private static <T> T joined(Future<T> future) throws IOException {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException io) {
                throw io;
            }
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IOException(e.getCause());
        }
    }

    /** The login of the token's user, saved so the next list shows its saved copy before GitHub answers. */
    private String login(Token token) throws IOException {
        JsonNode body = paged.fetch(token, USER, cache.read(token, USER));
        String login = loginOf(body);
        if (login.isEmpty()) {
            throw new IOException("GitHub did not say who the token belongs to");
        }
        return login;
    }

    private static String loginOf(JsonNode user) {
        return user.path("login").asText("");
    }

    /**
     * The repositories of an organisation, or of a user when the login is not one; empty when neither exists or is
     * visible. A list saved before says which it is without asking.
     */
    private Optional<String> ownerPath(Token token, String login) throws IOException {
        String name = URLEncoder.encode(login, StandardCharsets.UTF_8);
        String organisation = "/orgs/" + name + "/repos?per_page=" + perPage;
        String user = "/users/" + name + "/repos?per_page=" + perPage;
        if (cache.read(token, organisation).isPresent()) {
            return Optional.of(organisation);
        }
        if (cache.read(token, user).isPresent()) {
            return Optional.of(user);
        }
        for (String kind : List.of("/orgs/", "/users/")) {
            GitHubHttp.Response response =
                    http.exchange(token, "GET", kind + name, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
            if (response.ok()) {
                return Optional.of(kind.equals("/orgs/") ? organisation : user);
            }
            if (response.status() != 404) {
                throw GitHubHttp.listFailure(response, kind + name);
            }
        }
        return Optional.empty();
    }

    /** The repositories of the pages, each once: one created or renamed while they were read can be on two. */
    private static RepoListing.Partial partial(String login, Token token, List<JsonNode> bodies) {
        Set<RepoRef> seen = new HashSet<>();
        List<RepoRef> repos = new ArrayList<>();
        Map<RepoRef, RepoFlags> flags = new HashMap<>();
        Map<RepoRef, Instant> pushed = new HashMap<>();
        for (JsonNode body : bodies) {
            for (JsonNode node : body) {
                described(node, flags, pushed).filter(seen::add).ifPresent(repos::add);
            }
        }
        return new RepoListing.Partial(login, token.source(), repos, flags, pushed);
    }

    /**
     * Blocking. The first page of what GitHub's repository search finds for {@code terms}, {@link #FOUND} repositories
     * in its best-match order, with how many it found in all. The terms are sent as they are. Not saved: each search is
     * asked of GitHub, against the search rate limit.
     *
     * @throws SearchLimited when the search rate limit is spent
     * @throws SignInRequired when there is no token
     */
    public FoundRepos search(String terms) throws IOException {
        String path =
                "/search/repositories?q=" + URLEncoder.encode(terms, StandardCharsets.UTF_8) + "&per_page=" + FOUND;
        GitHubHttp.Response response =
                http.exchange(http.token(), "GET", path, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
        if (!response.ok()) {
            if ((response.status() == 403 || response.status() == 429)
                    && response.limitResetAt().isPresent()) {
                throw new SearchLimited(response.limitResetAt().get());
            }
            throw GitHubHttp.listFailure(response, path);
        }
        JsonNode body = response.json();
        List<RepoRef> repos = new ArrayList<>();
        Map<RepoRef, RepoFlags> flags = new HashMap<>();
        Map<RepoRef, Instant> pushed = new HashMap<>();
        Map<RepoRef, Integer> stars = new HashMap<>();
        for (JsonNode node : body.path("items")) {
            Optional<RepoRef> ref = described(node, flags, pushed);
            if (ref.isPresent() && !stars.containsKey(ref.get())) {
                repos.add(ref.get());
                stars.put(ref.get(), node.path("stargazers_count").asInt(0));
            }
        }
        return new FoundRepos(
                repos,
                flags,
                pushed,
                stars,
                Math.max(repos.size(), body.path("total_count").asInt(0)));
    }

    /**
     * The repository a node of GitHub's answer names, its flags and last push put in the maps; empty when it names
     * none.
     */
    private static Optional<RepoRef> described(
            JsonNode node, Map<RepoRef, RepoFlags> flags, Map<RepoRef, Instant> pushed) {
        String owner = node.path("owner").path("login").asText("");
        String name = node.path("name").asText("");
        if (owner.isEmpty() || name.isEmpty()) {
            return Optional.empty();
        }
        RepoRef ref = new RepoRef(owner, name);
        RepoFlags found = new RepoFlags(
                node.path("fork").asBoolean(false),
                node.path("archived").asBoolean(false),
                node.path("private").asBoolean(false));
        if (found.any()) {
            flags.put(ref, found);
        }
        Instant at = Json.instant(node, "pushed_at");
        if (!Instant.EPOCH.equals(at)) {
            pushed.put(ref, at);
        }
        return Optional.of(ref);
    }

    /** The organisations the signed-in user belongs to, for the scope dialog. */
    public RepoListing owners() {
        Optional<Token> token = tokens.get();
        if (token.isEmpty()) {
            return new RepoListing.NoToken();
        }
        Token value = token.get();
        try {
            GitHub github = GitHubConnection.open(endpoint, value);
            GHMyself myself = github.getMyself();
            List<String> organisations = myself.getAllOrganizations().stream()
                    .map(GHOrganization::getLogin)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
            return new RepoListing.Owners(myself.getLogin(), value.source(), organisations);
        } catch (HttpException e) {
            return failed(e, value);
        } catch (IOException e) {
            return new RepoListing.Failed(describe(e, value));
        } catch (RuntimeException e) {
            Optional<HttpException> http = causeOf(e, HttpException.class);
            return http.isPresent() ? failed(http.get(), value) : new RepoListing.Failed(describe(e, value));
        }
    }

    private RepoListing failed(HttpException e, Token token) {
        IOException failure = GitHubConnection.failure(e, token);
        if (failure instanceof ViewerClient.RejectedTokenException) {
            rejected.run();
            return new RepoListing.Rejected(token.source());
        }
        return new RepoListing.Failed(describe(failure, token));
    }

    private static <T extends Throwable> Optional<T> causeOf(Throwable e, Class<T> type) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return Optional.of(type.cast(cause));
            }
        }
        return Optional.empty();
    }

    private static String describe(Exception e, Token token) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            message = e.getClass().getSimpleName();
        }
        // Defensive: never surface the secret, even if a library put it in a message
        return message.replace(token.value(), "***").lines().findFirst().orElse(message);
    }
}
