package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The releases of one repository, with their notes and the links of their files. Read-only: it makes no change.
 *
 * <p>A large repository has thousands of releases, so they are read as the issues are: pages of {@link #PER_PAGE}, the
 * first reported at once, {@link WorkClient#FIRST_PAGES} when the tab opens, then {@link WorkClient#MORE_PAGES} more
 * each time the user nears the end, up to {@link #LAST_PAGE}. Every page is saved by {@link ListCache} and asked again
 * with its ETag. One GraphQL request beside the pages counts the releases and names the latest one.
 */
@Singleton
public class ReleasesClient {

    /** Releases per page, the most GitHub gives. */
    public static final int PER_PAGE = 100;

    /** The last page GitHub lists: it gives the first ten thousand releases, and answers 422 past them. */
    public static final int LAST_PAGE = 100;

    private static final String WEB = "https://github.com/";

    /**
     * One report of the releases. {@code savedAt} is set when they come from a saved copy, {@code failure} when GitHub
     * could not answer, and then they are that saved copy, or the pages read before the failure.
     *
     * @param more whether GitHub has older releases than these
     * @param pages the pages of GitHub's list the releases come from: the next read starts after them
     * @param reading whether more reports of the same read follow
     * @param total how many releases GitHub counts, when it said
     */
    public record Listed(
            List<Release> releases,
            Optional<Instant> savedAt,
            Optional<String> failure,
            boolean more,
            int pages,
            boolean reading,
            OptionalInt total) {

        public Listed {
            releases = List.copyOf(releases);
        }
    }

    private final GitHubHttp http;
    private final ListCache cache;
    private final PagedList paged;

    @Inject
    public ReleasesClient(TokenSource tokens, ListCache cache) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.cache = cache;
        this.paged = new PagedList(http, cache, PER_PAGE, LAST_PAGE);
    }

    /** {@code perPage} is small in a test, so it reads many pages. */
    ReleasesClient(Supplier<Optional<Token>> tokens, String endpoint, ListCache cache, int perPage) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.cache = cache;
        this.paged = new PagedList(http, cache, perPage, LAST_PAGE);
    }

    /** Blocking. The first pages of releases, newest first, once they are all in. */
    public List<Release> releases(RepoRef repo) throws IOException {
        AtomicReference<Listed> last = new AtomicReference<>();
        releases(repo, WorkClient.FIRST_PAGES, last::set);
        return last.get().releases();
    }

    /**
     * Blocking. The first {@code pages} pages of releases, newest first, the one GitHub calls the latest marked: the
     * saved copy first, then each batch of pages as it arrives, the saved pages after it filling the end. Drafts are
     * listed only to a user who can push to the repository. A failure with nothing saved and nothing read is thrown.
     */
    public void releases(RepoRef repo, int pages, Consumer<Listed> reporter) throws IOException {
        Token token = http.token();
        String key = factsKey(repo);
        Facts saved =
                cache.read(token, key).map(entry -> Facts.of(entry.body())).orElse(Facts.NONE);
        AtomicReference<PagedList.Read> last = new AtomicReference<>();
        AtomicReference<Facts> shown = new AtomicReference<>(saved);
        Optional<Facts> fresh;
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Facts> facts = pool.submit(() -> fetchFacts(token, repo, key));
            try {
                paged.read(token, path(repo), pages, true, read -> {
                    last.set(read);
                    // The latest GitHub just named, once it is in: a saved one may be days old
                    Facts known = facts.isDone() ? joined(facts).orElse(saved) : saved;
                    shown.set(known);
                    reporter.accept(listed(repo, read, known));
                });
            } catch (IOException | RuntimeException failure) {
                facts.cancel(true);
                throw failure;
            }
            fresh = joined(facts);
        }
        if (fresh.isPresent() && !fresh.get().equals(shown.get())) {
            reporter.accept(listed(repo, last.get(), fresh.get()));
        }
    }

    /**
     * Blocking. The {@link WorkClient#MORE_PAGES} pages of releases after the {@code after} first, for a list scrolled
     * near its end. {@code latest} is the release already known as the latest, marked again if these pages hold it.
     */
    public Listed moreReleases(RepoRef repo, int after, OptionalLong latest) throws IOException {
        PagedList.Read read = paged.more(http.token(), path(repo), after, WorkClient.MORE_PAGES);
        return listed(repo, read, new Facts(latest, OptionalInt.empty()));
    }

    private String path(RepoRef repo) {
        return "/repos/" + repo.fullName() + "/releases?per_page=" + paged.perPage();
    }

    private static String factsKey(RepoRef repo) {
        return "/graphql#releases/" + repo.fullName();
    }

    /** The releases of the pages, each once: one published while they were read can be on two. */
    private static Listed listed(RepoRef repo, PagedList.Read read, Facts facts) {
        Set<Long> seen = new HashSet<>();
        List<Release> releases = new ArrayList<>();
        for (JsonNode body : read.bodies()) {
            for (JsonNode node : body) {
                if (seen.add(node.path("id").asLong())) {
                    releases.add(release(repo, node, facts.latest()));
                }
            }
        }
        return new Listed(
                releases, read.savedAt(), read.failure(), read.more(), read.pages(), read.reading(), facts.total());
    }

    /**
     * What GraphQL says about the releases that the REST listing does not: the one GitHub calls the latest, a choice of
     * the maintainers rather than always the newest, and how many there are.
     */
    private record Facts(OptionalLong latest, OptionalInt total) {

        static final Facts NONE = new Facts(OptionalLong.empty(), OptionalInt.empty());

        static Facts of(JsonNode body) {
            JsonNode repository = body.path("data").path("repository");
            JsonNode id = repository.path("latestRelease").path("databaseId");
            JsonNode count = repository.path("releases").path("totalCount");
            return new Facts(
                    id.canConvertToLong() ? OptionalLong.of(id.asLong()) : OptionalLong.empty(),
                    count.canConvertToInt() ? OptionalInt.of(count.asInt()) : OptionalInt.empty());
        }
    }

    private static final String FACTS_QUERY = """
            query($owner: String!, $name: String!) {
              repository(owner: $owner, name: $name) {
                latestRelease { databaseId }
                releases { totalCount }
              }
            }""";

    /** GitHub's facts about the releases, saved under {@code key} for the next open. */
    private Facts fetchFacts(Token token, RepoRef repo, String key) throws IOException {
        ObjectNode variables = GitHubHttp.JSON.createObjectNode();
        variables.put("owner", repo.owner());
        variables.put("name", repo.name());
        ObjectNode request = GitHubHttp.JSON.createObjectNode();
        request.put("query", FACTS_QUERY);
        request.set("variables", variables);
        Instant asked = Instant.now();
        GitHubHttp.Response response =
                http.exchange(token, "POST", "/graphql", Optional.of(request), Map.of(), GitHubHttp.TIMEOUT);
        if (!response.ok()) {
            throw GitHubHttp.listFailure(response, "/graphql");
        }
        JsonNode body = response.json();
        if (body.path("errors").isArray() && !body.path("errors").isEmpty()) {
            throw new IOException(body.path("errors").get(0).path("message").asText("GitHub refused the query"));
        }
        cache.write(token, key, new ListCache.Entry(Optional.empty(), asked, body));
        return Facts.of(body);
    }

    /** The facts GitHub gave, or nothing when it could not answer: the releases show without them. */
    private static Optional<Facts> joined(Future<Facts> facts) {
        try {
            return Optional.of(facts.get());
        } catch (ExecutionException failure) {
            return Optional.empty();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /**
     * Blocking. One release by its id, as a notification links it, for a release older than the ones {@link #releases}
     * lists. It is not marked as the latest: the latest is among the ones listed.
     */
    public Release release(RepoRef repo, long id) throws IOException {
        if (id <= 0) {
            throw new IOException("Not a GitHub release id: " + id);
        }
        JsonNode answer = http.send("GET", "/repos/" + repo.fullName() + "/releases/" + id, Optional.empty());
        return release(repo, answer, OptionalLong.empty());
    }

    /**
     * Blocking. The tags among {@code names} that a published release uses, in the order given, asked side by side,
     * {@link GitHubHttp#MAX_CONCURRENT} at most at once. GitHub answers 404 for a tag no release has.
     */
    public List<String> releasedTags(RepoRef repo, List<String> names) throws IOException {
        Token token = http.token();
        Semaphore slots = new Semaphore(GitHubHttp.MAX_CONCURRENT);
        List<String> released = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<GitHubHttp.Response>> answers = names.stream()
                    .map(name -> pool.submit(() -> GitHubHttp.limited(
                            slots,
                            () -> http.exchange(
                                    token,
                                    "GET",
                                    tagPath(repo, name),
                                    Optional.empty(),
                                    Map.of(),
                                    GitHubHttp.TIMEOUT))))
                    .toList();
            for (int index = 0; index < names.size(); index++) {
                GitHubHttp.Response response = GitHubHttp.join(answers.get(index));
                if (response.ok()) {
                    released.add(names.get(index));
                } else if (response.status() != 404) {
                    throw GitHubHttp.failure(response, tagPath(repo, names.get(index)));
                }
            }
        }
        return released;
    }

    private static String tagPath(RepoRef repo, String name) {
        return "/repos/" + repo.fullName() + "/releases/tags/" + GitHubHttp.segment(name);
    }

    static Release release(RepoRef repo, JsonNode node, OptionalLong latest) {
        long id = node.path("id").asLong();
        boolean draft = node.path("draft").asBoolean(false);
        String tag = text(node, "tag_name");
        List<Release.Asset> assets = new ArrayList<>();
        node.path("assets")
                .forEach(asset -> assets.add(new Release.Asset(
                        text(asset, "name"),
                        asset.path("size").asLong(),
                        asset.path("download_count").asInt(),
                        text(asset, "browser_download_url"),
                        false)));
        Instant published = instant(node, "published_at");
        return new Release(
                id,
                tag,
                text(node, "name").strip(),
                text(node, "body"),
                draft,
                node.path("prerelease").asBoolean(false),
                latest.isPresent() && latest.getAsLong() == id,
                node.path("author").path("login").asText(""),
                Instant.EPOCH.equals(published) ? instant(node, "created_at") : published,
                text(node, "target_commitish"),
                text(node, "html_url"),
                assets,
                draft || tag.isBlank() ? List.of() : sources(repo, tag));
    }

    /** The archives GitHub's release page links to: the same links work in a browser and with curl. */
    private static List<Release.Asset> sources(RepoRef repo, String tag) {
        String base = WEB + repo.fullName() + "/archive/refs/tags/"
                + URLEncoder.encode(tag, StandardCharsets.UTF_8)
                        .replace("+", "%20")
                        .replace("%2F", "/");
        return List.of(
                new Release.Asset("Source code (zip)", 0, 0, base + ".zip", true),
                new Release.Asset("Source code (tar.gz)", 0, 0, base + ".tar.gz", true));
    }
}
