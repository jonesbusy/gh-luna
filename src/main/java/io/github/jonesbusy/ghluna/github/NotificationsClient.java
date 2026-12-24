package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The signed-in user's GitHub inbox, and the three changes the inbox makes on a thread: mark it read, mark it done, and
 * unsubscribe from it. Each change runs only after the user confirmed it.
 */
@Singleton
public class NotificationsClient {

    /** Threads per request: GitHub's largest page for notifications. */
    public static final int LIMIT = 50;

    private static final String WEB = "https://github.com/";

    /** The number at the end of a pull request, issue or commit link of the API. */
    /** A security alert's API address: its kind's path, then its number, or an advisory's GHSA identifier. */
    private static final Pattern ALERT = Pattern.compile(
            "/repos/[^/]+/[^/]+/(dependabot/alerts|code-scanning/alerts|secret-scanning/alerts|security-advisories)/"
                    + "(\\d{1,9}|GHSA(?:-[0-9a-zA-Z]{4}){3})$");

    private static final Pattern SUBJECT =
            Pattern.compile("/repos/[^/]+/[^/]+/(pulls|issues|commits|releases)/([^/?#]+)$");

    private final GitHubHttp http;

    @Inject
    public NotificationsClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    NotificationsClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /** GitHub refused the inbox to this token: fine-grained tokens and tokens without the scope cannot read it. */
    public static final class InboxRefused extends IOException {

        InboxRefused(String message) {
            super(message);
        }
    }

    /**
     * Blocking. The latest threads, newest first. With {@code all}, the ones already read too; a thread marked done is
     * never listed. GitHub lists done threads with {@code all=true} unless {@code is_done=false} says otherwise.
     */
    public List<Notification> list(boolean all) throws IOException {
        String path = "/notifications?all=" + all + "&is_done=false&per_page=" + LIMIT;
        GitHubHttp.Response response = http.get(path);
        if (response.status() == 403 || response.status() == 404) {
            throw new InboxRefused(refusal(response.message()));
        }
        if (!response.ok()) {
            throw GitHubHttp.listFailure(response, path);
        }
        List<Notification> threads = new ArrayList<>();
        response.json().forEach(node -> notification(node).ifPresent(threads::add));
        return threads;
    }

    /** Blocking. The thread stays in the inbox, read. */
    public void markRead(String id) throws IOException {
        http.send("PATCH", "/notifications/threads/" + thread(id), Optional.empty());
    }

    /** Blocking. The thread leaves the inbox until something new happens on it. GitHub has no call to undo it. */
    public void markDone(String id) throws IOException {
        http.send("DELETE", "/notifications/threads/" + thread(id), Optional.empty());
    }

    /**
     * Blocking. No more notifications from the thread until the user comments on it or is mentioned. A watched
     * repository still notifies.
     */
    public void unsubscribe(String id) throws IOException {
        http.send("DELETE", "/notifications/threads/" + thread(id) + "/subscription", Optional.empty());
    }

    /** A thread id goes into a path: GitHub's ids are digits, anything else is refused before it is sent. */
    private static String thread(String id) throws IOException {
        if (!id.matches("[0-9]{1,30}")) {
            throw new IOException("Not a GitHub thread id: " + id);
        }
        return id;
    }

    static String refusal(String message) {
        String reason = message.isBlank() ? "" : " (" + message + ")";
        return "GitHub refused the inbox to this token" + reason
                + ". It needs a classic token with the notifications or repo scope: fine-grained tokens cannot read"
                + " notifications. Run gh auth refresh -s notifications, or set GH_TOKEN to such a token.";
    }

    /** One thread, or empty when its repository cannot be named. */
    static Optional<Notification> notification(JsonNode node) {
        Optional<RepoRef> repo = RepoRef.parse(text(node.path("repository"), "full_name"));
        String id = text(node, "id");
        if (repo.isEmpty() || id.isEmpty()) {
            return Optional.empty();
        }
        JsonNode subject = node.path("subject");
        Notification.Subject kind = Notification.Subject.of(text(subject, "type"));
        String api = text(subject, "url");
        Matcher match = SUBJECT.matcher(api);
        OptionalInt number = OptionalInt.empty();
        OptionalLong release = OptionalLong.empty();
        String target = "";
        if (match.find()) {
            String part = match.group(1);
            String value = match.group(2);
            if (part.equals("commits")) {
                target = "commit/" + value;
            } else if (part.equals("releases")) {
                // The id names no page on github.com: the tag does, and only the release itself tells it
                if (value.matches("[0-9]{1,18}")) {
                    release = OptionalLong.of(Long.parseLong(value));
                }
            } else if (value.matches("[0-9]{1,9}")) {
                number = OptionalInt.of(Integer.parseInt(value));
                target = (part.equals("pulls") ? "pull/" : "issues/") + value;
            }
        }
        Optional<Notification.AlertLink> alert = alertLink(text(subject, "type"), api);
        String web = alert.flatMap(link -> link.id().map(alertId -> alertPage(repo.get(), link.kind(), alertId)))
                .orElse(webUrl(repo.get(), kind, target, text(subject, "title")));
        return Optional.of(new Notification(
                id,
                repo.get(),
                kind,
                number,
                release,
                text(subject, "title"),
                text(node, "reason"),
                node.path("unread").asBoolean(false),
                instant(node, "updated_at"),
                web,
                alert));
    }

    /**
     * The security alert a thread is about: the kind from its type, else from its link, and the alert when the link
     * names it. Empty for a thread about no repository alert, such as one of GitHub's global advisories.
     */
    static Optional<Notification.AlertLink> alertLink(String type, String api) {
        Matcher match = ALERT.matcher(api);
        Optional<SecurityKind> fromLink = Optional.empty();
        Optional<String> alertId = Optional.empty();
        if (match.find()) {
            fromLink = Optional.of(
                    switch (match.group(1)) {
                        case "dependabot/alerts" -> SecurityKind.DEPENDABOT;
                        case "code-scanning/alerts" -> SecurityKind.CODE_SCANNING;
                        case "secret-scanning/alerts" -> SecurityKind.SECRET_SCANNING;
                        default -> SecurityKind.ADVISORIES;
                    });
            alertId = Optional.of(match.group(2));
        }
        Optional<SecurityKind> kind = switch (type) {
            case "RepositoryVulnerabilityAlert", "RepositoryDependabotAlertsThread" ->
                Optional.of(SecurityKind.DEPENDABOT);
            case "CodeScanningAlert" -> Optional.of(SecurityKind.CODE_SCANNING);
            case "SecretScanningAlert" -> Optional.of(SecurityKind.SECRET_SCANNING);
            case "RepositoryAdvisory" -> Optional.of(SecurityKind.ADVISORIES);
            default -> fromLink;
        };
        Optional<String> named = kind.equals(fromLink) ? alertId : Optional.empty();
        return kind.map(found -> new Notification.AlertLink(found, named));
    }

    /** An alert's page on GitHub: {@code security/dependabot/12}, {@code security/advisories/GHSA-…}. */
    private static String alertPage(RepoRef repo, SecurityKind kind, String id) {
        return WEB + repo.fullName() + "/security/"
                + switch (kind) {
                    case DEPENDABOT -> "dependabot/";
                    case CODE_SCANNING -> "code-scanning/";
                    case SECRET_SCANNING -> "secret-scanning/";
                    case ADVISORIES -> "advisories/";
                }
                + id;
    }

    /**
     * The page to open. The API links a release by its id and gives a discussion or a CI run no link at all, so those
     * open the list they belong to.
     */
    private static String webUrl(RepoRef repo, Notification.Subject kind, String target, String title) {
        String base = WEB + repo.fullName() + "/";
        if (!target.isEmpty()) {
            return base + target;
        }
        return switch (kind) {
            case RELEASE -> base + "releases";
            case DISCUSSION -> base + "discussions?discussions_q=" + URLEncoder.encode(title, StandardCharsets.UTF_8);
            case CHECK_SUITE -> base + "actions";
            case ALERT -> base + "security";
            default -> base.substring(0, base.length() - 1);
        };
    }
}
