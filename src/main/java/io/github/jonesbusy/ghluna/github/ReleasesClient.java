package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Supplier;

/** The releases of one repository, with their notes and the links of their files. Read-only: it makes no change. */
@Singleton
public class ReleasesClient {

    /** Releases per request: the first page GitHub returns, newest first. */
    public static final int LIMIT = 30;

    private static final String WEB = "https://github.com/";

    private final GitHubHttp http;

    @Inject
    public ReleasesClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    ReleasesClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /**
     * Blocking. The latest releases, newest first, the one GitHub calls the latest marked. Drafts are listed only to a
     * user who can push to the repository.
     */
    public List<Release> releases(RepoRef repo) throws IOException {
        JsonNode answer =
                http.send("GET", "/repos/" + repo.fullName() + "/releases?per_page=" + LIMIT, Optional.empty());
        OptionalLong latest = answer.isEmpty() ? OptionalLong.empty() : latest(repo);
        List<Release> releases = new ArrayList<>();
        answer.forEach(node -> releases.add(release(repo, node, latest)));
        return releases;
    }

    /**
     * The id of the release GitHub marks as the latest. It is a choice of the maintainers, not always the newest, so it
     * is asked for rather than guessed. Without one, or when GitHub will not say, no release is marked.
     */
    private OptionalLong latest(RepoRef repo) throws IOException {
        GitHubHttp.Response response;
        try {
            response = http.exchange(
                    http.token(),
                    "GET",
                    "/repos/" + repo.fullName() + "/releases/latest",
                    Optional.empty(),
                    Map.of(),
                    GitHubHttp.TIMEOUT);
        } catch (ViewerClient.RejectedTokenException rejected) {
            throw rejected;
        } catch (IOException silent) {
            return OptionalLong.empty();
        }
        if (!response.ok()) {
            return OptionalLong.empty();
        }
        JsonNode id = response.json().path("id");
        return id.isNumber() ? OptionalLong.of(id.asLong()) : OptionalLong.empty();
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

    private static Instant instant(JsonNode node, String field) {
        if (!node.hasNonNull(field)) {
            return Instant.EPOCH;
        }
        try {
            return Instant.parse(node.get(field).asText());
        } catch (DateTimeParseException unreadable) {
            return Instant.EPOCH;
        }
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).isTextual() ? node.get(field).asText() : "";
    }
}
