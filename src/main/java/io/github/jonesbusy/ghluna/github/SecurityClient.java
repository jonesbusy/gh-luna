package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.GitHubHttp.JSON;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A repository's security alerts and advisories, one {@link SecurityKind} at a time, one read alone, and the pull request
 * that fixes a Dependabot alert. Its one change is {@link #dismiss}, which the user confirms first. A secret scanning
 * alert's secret is never read.
 */
@Singleton
public class SecurityClient {

    /** Alerts per page, the most GitHub gives. */
    static final int PER_PAGE = 100;

    /** Dependabot's pull requests a search reads to find the one that bumps the alert's package. */
    static final int SEARCHED_PULLS = 20;

    private static final Pattern NEXT = Pattern.compile("<([^>]+)>\\s*;\\s*rel=\"next\"");

    /** An alert's number, or an advisory's GHSA identifier: nothing else goes in a path. */
    private static final Pattern ALERT_ID = Pattern.compile("\\d+");

    private static final Pattern GHSA_ID = Pattern.compile("GHSA(-[0-9a-zA-Z]{4}){3}");

    /**
     * One page of the alerts of one kind, as GitHub listed it.
     *
     * @param next the path of the page after it, from the {@code Link} header's {@code rel="next"}, one for each list
     *     that has more: secret scanning lists its default and its generic secrets apart, each paged on its own. Empty
     *     once every list is read. Only a path on the API itself is kept, so the token never leaves it
     */
    public record Listed(List<SecurityAlert> alerts, List<String> next) {

        public Listed {
            alerts = List.copyOf(alerts);
            next = List.copyOf(next);
        }

        /** A list with no page after it. */
        public Listed(List<SecurityAlert> alerts) {
            this(alerts, List.of());
        }

        /** One list's page, with the path of the one after it when there is one. */
        public Listed(List<SecurityAlert> alerts, Optional<String> next) {
            this(alerts, next.stream().toList());
        }

        /** Whether GitHub holds more alerts than the ones read: the pages after them are {@link #next}. */
        public boolean more() {
            return !next.isEmpty();
        }

        /** The alerts of both, each once, and the pages after each. */
        Listed and(Listed other) {
            Set<String> read = new HashSet<>();
            List<SecurityAlert> all = new ArrayList<>();
            Stream.concat(alerts.stream(), other.alerts.stream())
                    .filter(alert -> read.add(alert.id()))
                    .forEach(all::add);
            return new Listed(
                    all, Stream.concat(next.stream(), other.next.stream()).toList());
        }
    }

    private final GitHubHttp http;
    private final String endpoint;

    @Inject
    public SecurityClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.endpoint = GitHubViewerClient.DEFAULT_ENDPOINT;
    }

    SecurityClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.endpoint = endpoint;
    }

    /**
     * Blocking. The first page of the open alerts of {@code kind}, or of every advisory whatever its state, in GitHub's
     * order, newest first, with the path of the next page when there is one: {@link #more} reads it.
     */
    public Listed alerts(RepoRef repo, SecurityKind kind) throws IOException {
        return alerts(repo, kind, false);
    }

    /**
     * Blocking. As {@link #alerts(RepoRef, SecurityKind)}, with the closed alerts too when {@code closed}: dismissed,
     * fixed and auto-dismissed ones for Dependabot, dismissed and fixed ones for code scanning, resolved ones for secret
     * scanning. GitHub lists every state when none is asked, so they come in one list, paged as the open ones are. The
     * advisories are listed in every state anyway.
     */
    public Listed alerts(RepoRef repo, SecurityKind kind, boolean closed) throws IOException {
        return switch (kind) {
            case DEPENDABOT -> dependabotAlerts(repo, closed);
            case CODE_SCANNING -> codeScanningAlerts(repo, closed);
            case SECRET_SCANNING -> secretScanningAlerts(repo, closed);
            case ADVISORIES -> advisories(repo);
        };
    }

    /** The query that asks for the open alerts only, or for every state. */
    private static String states(boolean closed) {
        return closed ? "?per_page=" + PER_PAGE : "?state=open&per_page=" + PER_PAGE;
    }

    /**
     * Blocking. The first page of the open Dependabot alerts of the repository, newest first, or of all of them with
     * {@code closed}. A refusal says what the token or the repository lacks.
     */
    public Listed dependabotAlerts(RepoRef repo) throws IOException {
        return dependabotAlerts(repo, false);
    }

    private Listed dependabotAlerts(RepoRef repo, boolean closed) throws IOException {
        return listed(
                SecurityKind.DEPENDABOT,
                "/repos/" + repo.fullName() + "/dependabot/alerts" + states(closed),
                SecurityClient::dependabotAlert);
    }

    /**
     * Blocking. The first page of the open code scanning alerts of the repository, on its default branch, newest
     * first, or of all of them with {@code closed}. A refusal says what the token or the repository lacks, or that no
     * tool has analysed it yet.
     */
    public Listed codeScanningAlerts(RepoRef repo) throws IOException {
        return codeScanningAlerts(repo, false);
    }

    private Listed codeScanningAlerts(RepoRef repo, boolean closed) throws IOException {
        return listed(
                SecurityKind.CODE_SCANNING,
                "/repos/" + repo.fullName() + "/code-scanning/alerts" + states(closed),
                SecurityClient::codeScanningAlert);
    }

    /**
     * Blocking. The first page of the open secret scanning alerts of the repository, newest first, or of all of them
     * with {@code closed}. GitHub is asked to hide each secret ({@code hide_secret=true}), and its field is never read
     * anyway, nor a resolution's comment. A refusal says what the token or the repository lacks.
     */
    public Listed secretScanningAlerts(RepoRef repo) throws IOException {
        return secretScanningAlerts(repo, false);
    }

    /**
     * GitHub lists the default patterns alone unless {@code secret_type} names others, and then only the ones it names:
     * the generic secrets are a second list, with its own pages.
     */
    private Listed secretScanningAlerts(RepoRef repo, boolean closed) throws IOException {
        String path = "/repos/" + repo.fullName() + "/secret-scanning/alerts" + states(closed) + "&hide_secret=true";
        return more(
                SecurityKind.SECRET_SCANNING,
                List.of(path, path + "&secret_type=" + String.join(",", SecretScanningAlert.GENERIC_TYPES)));
    }

    /**
     * Blocking. The first page of every repository security advisory, whatever its state (triage, draft, published,
     * closed, withdrawn), newest first. GitHub shows them to an admin or a security manager of the repository only; a
     * refusal says so.
     */
    public Listed advisories(RepoRef repo) throws IOException {
        return listed(
                SecurityKind.ADVISORIES,
                "/repos/" + repo.fullName() + "/security-advisories?per_page=" + PER_PAGE,
                SecurityClient::advisory);
    }

    /**
     * Blocking. One alert or advisory read alone, by its {@link SecurityAlert#id}, which says more than the list: a
     * code scanning alert's list leaves out its rule's help, and a secret scanning alert's gives only the first place the
     * secret was found, so the first page of its places is read too; the alert keeps the first place when they cannot
     * be read. An advisory's list already holds all of it.
     */
    public SecurityAlert alert(RepoRef repo, SecurityKind kind, String id) throws IOException {
        Pattern valid = kind == SecurityKind.ADVISORIES ? GHSA_ID : ALERT_ID;
        if (!valid.matcher(id).matches()) {
            throw new IOException("Not an identifier of " + kind.title() + ": " + id);
        }
        String base = "/repos/" + repo.fullName() + "/"
                + switch (kind) {
                    case DEPENDABOT -> "dependabot/alerts/";
                    case CODE_SCANNING -> "code-scanning/alerts/";
                    case SECRET_SCANNING -> "secret-scanning/alerts/";
                    case ADVISORIES -> "security-advisories/";
                }
                + id;
        String path = base + (kind == SecurityKind.SECRET_SCANNING ? "?hide_secret=true" : "");
        GitHubHttp.Response answer = http.get(path);
        if (!answer.ok()) {
            throw refused(kind, answer, path);
        }
        return switch (kind) {
            case DEPENDABOT -> dependabotAlert(answer.json());
            case CODE_SCANNING -> codeScanningAlert(answer.json());
            case SECRET_SCANNING -> withLocations(secretScanningAlert(answer.json()), base + "/locations");
            case ADVISORIES -> advisory(answer.json());
        };
    }

    /**
     * Blocking. Dismisses an open alert with {@code reason}, and the comment when there is one: Dependabot's and code
     * scanning's become {@code dismissed}, a secret scanning alert {@code resolved}. Only a {@link NumberedAlert} can be:
     * GitHub does not dismiss a repository security advisory. The answer is the alert as GitHub now has it, read by the
     * same parser as a read, so a secret's value is still never read; the comment is not read back either. A refusal
     * says which scope or permission writes them.
     */
    public NumberedAlert dismiss(RepoRef repo, NumberedAlert alert, DismissReason reason, Optional<String> comment)
            throws IOException {
        if (reason.kind() != alert.kind()) {
            throw new IOException("Not a reason to dismiss a " + alert.kind().singular() + ": " + reason.label());
        }
        String note = comment.map(String::strip).orElse("");
        if (note.codePointCount(0, note.length()) > DismissReason.MAX_COMMENT) {
            throw new IOException("A comment holds " + DismissReason.MAX_COMMENT + " characters at most");
        }
        ObjectNode body = JSON.createObjectNode();
        String base = "/repos/" + repo.fullName() + "/";
        String path = switch (alert) {
            case DependabotAlert dependabot -> {
                body.put("state", "dismissed");
                body.put("dismissed_reason", reason.value());
                if (!note.isEmpty()) {
                    body.put("dismissed_comment", note);
                }
                yield base + "dependabot/alerts/" + dependabot.number();
            }
            case CodeScanningAlert scanning -> {
                body.put("state", "dismissed");
                body.put("dismissed_reason", reason.value());
                if (!note.isEmpty()) {
                    body.put("dismissed_comment", note);
                }
                yield base + "code-scanning/alerts/" + scanning.number();
            }
            case SecretScanningAlert secret -> {
                body.put("state", "resolved");
                body.put("resolution", reason.value());
                if (!note.isEmpty()) {
                    body.put("resolution_comment", note);
                }
                yield base + "secret-scanning/alerts/" + secret.number() + "?hide_secret=true";
            }
        };
        GitHubHttp.Response answer =
                http.exchange(http.token(), "PATCH", path, Optional.of(body), Map.of(), GitHubHttp.TIMEOUT);
        if (!answer.ok()) {
            throw refused(alert.kind(), answer, path, true);
        }
        return switch (alert) {
            case DependabotAlert ignored -> dependabotAlert(answer.json());
            case CodeScanningAlert ignored -> codeScanningAlert(answer.json());
            case SecretScanningAlert ignored -> secretScanningAlert(answer.json());
        };
    }

    /** Dismissals sent at once when several alerts are dismissed together: a few, so GitHub's limits are spared. */
    static final int DISMISS_PARALLEL = 4;

    /**
     * Blocking. Dismisses each of {@code alerts} with the same reason and comment, which the user confirmed once, {@link
     * #DISMISS_PARALLEL} at a time, and reports each one as it answers to {@code each}: GitHub's alert, or why it was
     * refused. A refusal leaves the others to go on, and the ones already dismissed stay so.
     */
    public void dismissAll(
            RepoRef repo,
            List<NumberedAlert> alerts,
            DismissReason reason,
            Optional<String> comment,
            BiConsumer<NumberedAlert, Result> each)
            throws InterruptedException {
        Semaphore slots = new Semaphore(DISMISS_PARALLEL);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (NumberedAlert alert : alerts) {
                slots.acquire();
                pool.submit(() -> {
                    try {
                        each.accept(
                                alert,
                                new Result(Optional.of(dismiss(repo, alert, reason, comment)), Optional.empty()));
                    } catch (IOException | RuntimeException failure) {
                        String message = failure.getMessage() == null ? failure.toString() : failure.getMessage();
                        each.accept(alert, new Result(Optional.empty(), Optional.of(message)));
                    } finally {
                        slots.release();
                    }
                });
            }
        }
    }

    /**
     * What GitHub answered for one alert of {@link #dismissAll}: the alert as it now is, or why it was refused.
     *
     * @param alert the alert dismissed, empty when refused
     * @param failure why GitHub refused it, empty when dismissed
     */
    public record Result(Optional<NumberedAlert> alert, Optional<String> failure) {}

    /**
     * Blocking. Reopens a dismissed Dependabot or code scanning alert, or a resolved secret scanning alert, which the
     * user confirmed first: {@code PATCH} with {@code state} {@code open}. A fixed or auto-dismissed alert is refused
     * before any request: GitHub reopens those itself when the vulnerability comes back. The answer is read by the same
     * parser as a read, so a secret's value, and the comment of its resolution, are never read.
     */
    public NumberedAlert reopen(RepoRef repo, NumberedAlert alert) throws IOException {
        if (!reopenable(alert)) {
            throw new IOException(alert.reference() + " is " + alert.state().replace('_', ' ')
                    + ": only a dismissed or resolved alert can be reopened");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("state", "open");
        String base = "/repos/" + repo.fullName() + "/";
        String path = switch (alert) {
            case DependabotAlert dependabot -> base + "dependabot/alerts/" + dependabot.number();
            case CodeScanningAlert scanning -> base + "code-scanning/alerts/" + scanning.number();
            case SecretScanningAlert secret -> base + "secret-scanning/alerts/" + secret.number() + "?hide_secret=true";
        };
        GitHubHttp.Response answer =
                http.exchange(http.token(), "PATCH", path, Optional.of(body), Map.of(), GitHubHttp.TIMEOUT);
        if (!answer.ok()) {
            throw refused(alert.kind(), answer, path, "reopen");
        }
        return switch (alert) {
            case DependabotAlert ignored -> dependabotAlert(answer.json());
            case CodeScanningAlert ignored -> codeScanningAlert(answer.json());
            case SecretScanningAlert ignored -> secretScanningAlert(answer.json());
        };
    }

    /**
     * Whether {@link #reopen} takes {@code alert}: a dismissed Dependabot or code scanning alert, or a resolved secret.
     * Not a fixed or auto-dismissed one, which GitHub reopens itself.
     */
    public static boolean reopenable(NumberedAlert alert) {
        return alert.state().equals("dismissed") || alert.state().equals("resolved");
    }

    /** The first page of the places a secret was found, in place of the one place the alert names. */
    private SecretScanningAlert withLocations(SecretScanningAlert alert, String base) {
        String path = base + "?per_page=" + PER_PAGE;
        try {
            GitHubHttp.Response answer = http.get(path);
            if (!answer.ok()) {
                throw refused(SecurityKind.SECRET_SCANNING, answer, path);
            }
            List<SecretScanningAlert.Location> places = new ArrayList<>();
            answer.json().forEach(place -> places.add(location(text(place, "type"), place.path("details"))));
            boolean more = answer.link().flatMap(this::nextPage).isPresent();
            return alert.withLocations(places, more);
        } catch (IOException | RuntimeException unread) {
            // GitHub has more places than the alert names, as far as we know
            return alert.withLocations(alert.locations(), true);
        }
    }

    /**
     * Blocking. The pages of alerts of {@code kind} that {@code next} names, as {@link Listed#next} gave them, one for
     * each list that has more, read side by side and joined. Only a path on the API itself is read.
     */
    public Listed more(SecurityKind kind, List<String> next) throws IOException {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Listed>> pages = next.stream()
                    .map(page -> pool.submit(() -> more(kind, page)))
                    .toList();
            return GitHubHttp.joinAll(pool, pages).stream().reduce(new Listed(List.of()), Listed::and);
        }
    }

    /**
     * Blocking. The page of alerts of {@code kind} that {@code next} names, as {@link Listed#next} gave it: GitHub pages
     * Dependabot's with a cursor, so a page can only be asked once the one before it named it. Only a path on the API
     * itself is read.
     */
    public Listed more(SecurityKind kind, String next) throws IOException {
        if (!next.startsWith("/") || next.startsWith("//")) {
            throw new IOException("Not a page of " + kind.title() + " on GitHub's API");
        }
        // Defensive: a secret's next page is asked with its value hidden too, whatever the link kept of the query
        String path = kind == SecurityKind.SECRET_SCANNING && !next.contains("hide_secret=true")
                ? next + (next.contains("?") ? "&" : "?") + "hide_secret=true"
                : next;
        return listed(
                kind,
                path,
                switch (kind) {
                    case DEPENDABOT -> SecurityClient::dependabotAlert;
                    case CODE_SCANNING -> SecurityClient::codeScanningAlert;
                    case SECRET_SCANNING -> SecurityClient::secretScanningAlert;
                    case ADVISORIES -> SecurityClient::advisory;
                });
    }

    /** One page of a list of alerts, with the next one the {@code Link} header names. */
    private Listed listed(SecurityKind kind, String path, Function<JsonNode, SecurityAlert> parse) throws IOException {
        GitHubHttp.Response answer = http.get(path);
        if (!answer.ok()) {
            throw refused(kind, answer, path);
        }
        List<SecurityAlert> alerts = new ArrayList<>();
        answer.json().forEach(alert -> alerts.add(parse.apply(alert)));
        return new Listed(alerts, answer.link().flatMap(this::nextPage));
    }

    /**
     * The path of the {@code rel="next"} page a {@code Link} header names, relative to the endpoint. A link elsewhere is
     * not followed, so the token never leaves GitHub's API.
     */
    Optional<String> nextPage(String link) {
        Matcher next = NEXT.matcher(link);
        if (!next.find()) {
            return Optional.empty();
        }
        String url = next.group(1);
        return url.startsWith(endpoint + "/") ? Optional.of(url.substring(endpoint.length())) : Optional.empty();
    }

    /**
     * Why GitHub refused a list of alerts, in words that say what to fix: the token's scope or permission, the
     * repository's settings, or the user's access. GitHub's own reason is kept, and the token never is.
     */
    static IOException refused(SecurityKind kind, GitHubHttp.Response answer, String path) {
        return refused(kind, answer, path, false);
    }

    /**
     * As {@link #refused(SecurityKind, GitHubHttp.Response, String)}, for a read or, with {@code write}, a dismissal:
     * writing the alerts needs the same scope, the fine-grained permission set to "Read and write", and the access.
     */
    static IOException refused(SecurityKind kind, GitHubHttp.Response answer, String path, boolean write) {
        return refused(kind, answer, path, write ? "dismiss" : "read");
    }

    /**
     * As {@link #refused(SecurityKind, GitHubHttp.Response, String, boolean)}, naming the change refused: {@code read},
     * or a write such as {@code dismiss} or {@code reopen}, which needs the same scope and "Read and write".
     */
    static IOException refused(SecurityKind kind, GitHubHttp.Response answer, String path, String verb) {
        boolean write = !verb.equals("read");
        String message = answer.message();
        String permission = write ? "\" permission set to Read and write" : "\" read permission";
        String lower = message.toLowerCase(Locale.ROOT);
        String what = kind.title();
        if (lower.contains("no analysis found")) {
            return new IOException(message.strip()
                    + ": no tool has analysed the repository yet. Set up code scanning (CodeQL's default setup, say) in"
                    + " its security settings on GitHub.");
        }
        if (lower.contains("advanced security must be enabled") || lower.contains("code security must be enabled")) {
            return new IOException(message.strip()
                    + " Turn on GitHub Code Security (Advanced Security) in the repository's settings on GitHub.");
        }
        if (kind == SecurityKind.SECRET_SCANNING && lower.contains("secret scanning is disabled")) {
            // GitHub words a missing access the same way: say both
            return new IOException(message.strip()
                    + " Turn secret scanning on in the repository's security settings on GitHub. If it is on, they"
                    + " need admin access to the repository, and a token with the security_events scope or the \""
                    + kind.permission() + permission + ".");
        }
        if (lower.contains("disabled") || lower.contains("not enabled")) {
            return new IOException(message.strip() + " Turn them on in the repository's security settings on GitHub.");
        }
        if (answer.status() == 403) {
            if (answer.scopes().isPresent()
                    && !classicReads(kind, answer.scopes().get())) {
                return new IOException("The token cannot " + verb + " " + what + ": it needs the " + kind.scope()
                        + " scope (with gh: gh auth refresh -s " + kind.scope() + ")");
            }
            return new IOException((write ? "GitHub refused to " + verb + " the " : "GitHub refused the ") + what
                    + (message.isEmpty() ? "" : " (" + message + ")")
                    + ": a classic token needs the " + kind.scope() + (write ? " (or repo)" : "")
                    + " scope, a fine-grained token the \"" + kind.permission() + permission
                    + ", and you need " + kind.access() + " to the repository");
        }
        if (answer.status() == 404) {
            return new IOException("GitHub shows no " + what + " here (HTTP 404): they need " + kind.access()
                    + " to the repository, and a token with the " + kind.scope() + " scope or the \""
                    + kind.permission() + permission);
        }
        return write ? GitHubHttp.failure(answer, path) : GitHubHttp.listFailure(answer, path);
    }

    /** Whether a classic token's scopes read {@code kind}: {@code repo} reads them all. */
    private static boolean classicReads(SecurityKind kind, String scopes) {
        return hasScope(scopes, "repo")
                || hasScope(scopes, kind.scope())
                || (kind == SecurityKind.ADVISORIES && hasScope(scopes, "repository_advisories:read"));
    }

    private static boolean hasScope(String scopes, String scope) {
        for (String granted : scopes.split(",")) {
            if (granted.strip().equals(scope)) {
                return true;
            }
        }
        return false;
    }

    static DependabotAlert dependabotAlert(JsonNode alert) {
        JsonNode dependency = alert.path("dependency");
        JsonNode advisory = alert.path("security_advisory");
        JsonNode vulnerability = alert.path("security_vulnerability");
        String severity = text(vulnerability, "severity");
        List<String> ids = new ArrayList<>();
        String ghsa = text(advisory, "ghsa_id");
        if (!ghsa.isEmpty()) {
            ids.add(ghsa);
        }
        String cve = text(advisory, "cve_id");
        if (!cve.isEmpty()) {
            ids.add(cve);
        }
        return new DependabotAlert(
                alert.path("number").asInt(),
                text(alert, "state"),
                AlertSeverity.of(severity.isEmpty() ? text(advisory, "severity") : severity),
                text(dependency.path("package"), "name"),
                text(dependency.path("package"), "ecosystem"),
                text(dependency, "manifest_path"),
                text(dependency, "scope"),
                text(advisory, "summary"),
                text(advisory, "description"),
                ids,
                text(vulnerability, "vulnerable_version_range"),
                Optional.of(text(vulnerability.path("first_patched_version"), "identifier"))
                        .filter(version -> !version.isEmpty()),
                cvss(advisory),
                instant(alert, "created_at"),
                text(alert, "html_url"),
                epss(advisory),
                text(dependency, "relationship"),
                closure(alert));
    }

    /**
     * How a Dependabot or code scanning alert was closed: who dismissed it, when, why and with which comment, or when
     * it was fixed or dismissed by Dependabot. Empty for an open one.
     */
    private static Optional<AlertClosure> closure(JsonNode alert) {
        String state = text(alert, "state");
        return switch (state) {
            case "dismissed" ->
                Optional.of(new AlertClosure(
                        state,
                        text(alert.path("dismissed_by"), "login"),
                        instant(alert, "dismissed_at"),
                        text(alert, "dismissed_reason"),
                        text(alert, "dismissed_comment")));
            case "fixed" -> Optional.of(new AlertClosure(state, "", instant(alert, "fixed_at"), "", ""));
            case "auto_dismissed" ->
                Optional.of(new AlertClosure(state, "", instant(alert, "auto_dismissed_at"), "", ""));
            default -> Optional.empty();
        };
    }

    /**
     * The advisory's EPSS rating, the first GitHub gives: {@code percentage} is the chance from 0 to 1 and {@code
     * percentile} may come as a number or as text. Empty when it is missing, never a zero.
     */
    private static Optional<DependabotAlert.Epss> epss(JsonNode advisory) {
        for (JsonNode rating : advisory.path("epss")) {
            JsonNode percentage = rating.path("percentage");
            if (percentage.isNull() || percentage.isMissingNode()) {
                continue;
            }
            double probability = percentage.asDouble(Double.NaN);
            double percentile = rating.path("percentile").asDouble(Double.NaN);
            if (!Double.isNaN(probability)) {
                return Optional.of(new DependabotAlert.Epss(probability, Double.isNaN(percentile) ? -1 : percentile));
            }
        }
        return Optional.empty();
    }

    static CodeScanningAlert codeScanningAlert(JsonNode alert) {
        JsonNode rule = alert.path("rule");
        JsonNode tool = alert.path("tool");
        JsonNode instance = alert.path("most_recent_instance");
        JsonNode location = instance.path("location");
        String securitySeverity = text(rule, "security_severity_level");
        String ruleSeverity = text(rule, "severity");
        List<String> tags = new ArrayList<>();
        rule.path("tags").forEach(tag -> tags.add(tag.asText()));
        String help = text(rule, "help");
        return new CodeScanningAlert(
                alert.path("number").asInt(),
                text(alert, "state"),
                AlertSeverity.ofCodeScanning(securitySeverity, ruleSeverity),
                text(rule, "id"),
                text(rule, "name"),
                ruleSeverity,
                securitySeverity,
                text(rule, "description"),
                help.isBlank() ? text(rule, "full_description") : help,
                tags,
                text(tool, "name"),
                text(tool, "version"),
                new CodeScanningAlert.Instance(
                        text(instance, "ref"),
                        text(instance, "commit_sha"),
                        text(location, "path"),
                        location.path("start_line").asInt(0),
                        location.path("end_line").asInt(0),
                        text(instance.path("message"), "text")),
                instant(alert, "created_at"),
                text(alert, "html_url"),
                closure(alert));
    }

    /**
     * A secret scanning alert, without its secret: the {@code secret} field is never read, nor any other that may hold
     * it (the comments of a bypass request or a resolution, the {@code metadata}).
     */
    static SecretScanningAlert secretScanningAlert(JsonNode alert) {
        String validity = text(alert, "validity");
        boolean publiclyLeaked = alert.path("publicly_leaked").asBoolean(false);
        Optional<SecretScanningAlert.Bypass> bypass =
                alert.path("push_protection_bypassed").asBoolean(false)
                        ? Optional.of(new SecretScanningAlert.Bypass(
                                text(alert.path("push_protection_bypassed_by"), "login"),
                                instant(alert, "push_protection_bypassed_at")))
                        : Optional.empty();
        Optional<SecretScanningAlert.Resolution> resolution = Optional.of(text(alert, "resolution"))
                .filter(reason -> !reason.isBlank())
                .map(reason -> new SecretScanningAlert.Resolution(
                        reason, text(alert.path("resolved_by"), "login"), instant(alert, "resolved_at")));
        JsonNode first = alert.path("first_location_detected");
        List<SecretScanningAlert.Location> locations = first.isObject() ? List.of(location("", first)) : List.of();
        return new SecretScanningAlert(
                alert.path("number").asInt(),
                text(alert, "state"),
                AlertSeverity.ofSecretScanning(validity, publiclyLeaked),
                text(alert, "secret_type"),
                text(alert, "secret_type_display_name"),
                text(alert, "provider"),
                validity,
                publiclyLeaked,
                alert.path("multi_repo").asBoolean(false),
                bypass,
                resolution,
                locations,
                alert.path("has_more_locations").asBoolean(false),
                instant(alert, "created_at"),
                instant(alert, "updated_at"),
                text(alert, "html_url"));
    }

    /**
     * A repository security advisory, whatever its state. Its description may be private (a draft, one in triage): it
     * goes to the screen of the user who can read it, never to a log or a message.
     */
    static SecurityAdvisory advisory(JsonNode advisory) {
        List<SecurityAdvisory.Cwe> cwes = new ArrayList<>();
        advisory.path("cwes")
                .forEach(cwe -> cwes.add(new SecurityAdvisory.Cwe(text(cwe, "cwe_id"), text(cwe, "name"))));
        if (cwes.isEmpty()) {
            advisory.path("cwe_ids").forEach(id -> cwes.add(new SecurityAdvisory.Cwe(id.asText(), "")));
        }
        List<SecurityAdvisory.Vulnerability> vulnerabilities = new ArrayList<>();
        for (JsonNode vulnerability : advisory.path("vulnerabilities")) {
            List<String> functions = new ArrayList<>();
            vulnerability.path("vulnerable_functions").forEach(function -> functions.add(function.asText()));
            vulnerabilities.add(new SecurityAdvisory.Vulnerability(
                    text(vulnerability.path("package"), "ecosystem"),
                    text(vulnerability.path("package"), "name"),
                    text(vulnerability, "vulnerable_version_range"),
                    text(vulnerability, "patched_versions"),
                    functions));
        }
        List<SecurityAdvisory.Credit> credits = new ArrayList<>();
        JsonNode detailed = advisory.path("credits_detailed");
        if (detailed.isArray() && !detailed.isEmpty()) {
            detailed.forEach(credit -> credits.add(new SecurityAdvisory.Credit(
                    text(credit.path("user"), "login"), text(credit, "type"), text(credit, "state"))));
        } else {
            advisory.path("credits")
                    .forEach(credit ->
                            credits.add(new SecurityAdvisory.Credit(text(credit, "login"), text(credit, "type"))));
        }
        String cve = text(advisory, "cve_id");
        if (cve.isEmpty()) {
            for (JsonNode identifier : advisory.path("identifiers")) {
                if (text(identifier, "type").equals("CVE")) {
                    cve = text(identifier, "value");
                }
            }
        }
        return new SecurityAdvisory(
                text(advisory, "ghsa_id"),
                cve,
                text(advisory, "state"),
                AlertSeverity.of(text(advisory, "severity")),
                text(advisory, "summary"),
                text(advisory, "description"),
                cvss(advisory),
                cwes,
                vulnerabilities,
                credits,
                text(advisory.path("author"), "login"),
                text(advisory.path("publisher"), "login"),
                instant(advisory, "created_at"),
                instant(advisory, "updated_at"),
                instant(advisory, "published_at"),
                instant(advisory, "closed_at"),
                text(advisory, "html_url"),
                // GitHub gives a submission only to an advisory a private vulnerability report opened
                advisory.path("submission").isObject());
    }

    /** The places a location's details name by a field of their own: {@code issue_comment_url} for an issue comment. */
    private static final List<String> PLACES = List.of(
            "issue_title",
            "issue_body",
            "issue_comment",
            "discussion_title",
            "discussion_body",
            "discussion_comment",
            "pull_request_title",
            "pull_request_body",
            "pull_request_comment",
            "pull_request_review",
            "pull_request_review_comment");

    /** An API address of an issue or a pull request, which its page on GitHub follows. */
    private static final Pattern API_ITEM = Pattern.compile("/repos/([^/]+/[^/]+)/(issues|pulls)/(\\d+)$");

    /**
     * One place a secret was found, from its {@code details}: only where it is, never what it says. The alert's first
     * place has no {@code type}: it is told by its fields.
     */
    static SecretScanningAlert.Location location(String type, JsonNode details) {
        String kind = type;
        if (kind.isBlank()) {
            kind = details.has("page_url")
                    ? "wiki_commit"
                    : details.has("job_id")
                            ? "actions_log"
                            : details.has("commit_sha") && details.has("path")
                                    ? "commit"
                                    : PLACES.stream()
                                            .filter(place -> details.has(place + "_url"))
                                            .findFirst()
                                            .orElse("");
        }
        String web = text(details, "html_url");
        if (web.isBlank()) {
            web = text(details, "page_url");
        }
        if (web.isBlank() && !kind.isBlank()) {
            Matcher item = API_ITEM.matcher(text(details, kind + "_url"));
            if (item.find()) {
                web = "https://github.com/" + item.group(1) + "/"
                        + (item.group(2).equals("pulls") ? "pull" : "issues") + "/" + item.group(3);
            }
        }
        return new SecretScanningAlert.Location(
                kind,
                text(details, "path"),
                details.path("start_line").asInt(0),
                details.path("end_line").asInt(0),
                text(details, "commit_sha"),
                web);
    }

    /** The newest CVSS rating the advisory has: version 4, then 3, then the older single field. */
    private static Optional<DependabotAlert.Cvss> cvss(JsonNode advisory) {
        JsonNode severities = advisory.path("cvss_severities");
        for (JsonNode rating : List.of(severities.path("cvss_v4"), severities.path("cvss_v3"), advisory.path("cvss"))) {
            double score = rating.path("score").asDouble(0);
            String vector = text(rating, "vector_string");
            if (score > 0 || !vector.isEmpty()) {
                return Optional.of(new DependabotAlert.Cvss(score, vector));
            }
        }
        return Optional.empty();
    }

    /**
     * Blocking. The pull request that fixes a Dependabot alert: the one GitHub links to it (GraphQL's {@code
     * dependabotUpdate}, which REST does not give), otherwise Dependabot's latest pull request that names the package in
     * its title, found by a search, open ones first. Without either, why Dependabot opened none, when GitHub said.
     */
    public FixingPull fixingPull(RepoRef repo, DependabotAlert alert) throws IOException {
        Optional<String> error = Optional.empty();
        try {
            JsonNode update = dependabotUpdate(repo, alert.number());
            JsonNode pull = update.path("pullRequest");
            if (pull.isObject()) {
                return FixingPull.linked(pull(pull));
            }
            error = Optional.of(text(update.path("error"), "title")).filter(title -> !title.isEmpty());
        } catch (ViewerClient.RejectedTokenException | SignInRequired token) {
            throw token;
        } catch (IOException unreadable) {
            // GraphQL may not know the alert (a token without its permission there): the search can still find it
        }
        Optional<FixingPull.Pull> found = searchPull(repo, alert.packageName());
        if (found.isPresent()) {
            return FixingPull.found(found.get());
        }
        return error.map(FixingPull::failed).orElse(FixingPull.NONE);
    }

    /** Dependabot alerts a query asks about, by aliases: GitHub's list does not say which has a fixing pull request. */
    static final int FIXES_PER_QUERY = 100;

    /**
     * Blocking. Whether each Dependabot alert of {@code numbers} has a pull request GitHub links to it (GraphQL's {@code
     * dependabotUpdate}), {@link #FIXES_PER_QUERY} alerts a query, one {@code vulnerabilityAlert} alias each. An alert
     * GitHub does not answer about is left out, so it stays unknown.
     */
    public Map<Integer, Boolean> fixes(RepoRef repo, List<Integer> numbers) throws IOException {
        Map<Integer, Boolean> found = new HashMap<>();
        for (int from = 0; from < numbers.size(); from += FIXES_PER_QUERY) {
            List<Integer> chunk = numbers.subList(from, Math.min(numbers.size(), from + FIXES_PER_QUERY));
            StringBuilder query = new StringBuilder("query($owner: String!, $name: String!) {\n")
                    .append("  repository(owner: $owner, name: $name) {\n");
            for (int number : chunk) {
                query.append("    a")
                        .append(number)
                        .append(": vulnerabilityAlert(number: ")
                        .append(number)
                        .append(") { dependabotUpdate { pullRequest { number } } }\n");
            }
            query.append("  }\n}");
            ObjectNode variables = JSON.createObjectNode();
            variables.put("owner", repo.owner());
            variables.put("name", repo.name());
            ObjectNode body = JSON.createObjectNode();
            body.put("query", query.toString());
            body.set("variables", variables);
            JsonNode reply = http.send("POST", "/graphql", Optional.of(body));
            JsonNode data = reply.path("data").path("repository");
            if (!data.isObject()) {
                JsonNode errors = reply.path("errors");
                throw new IOException(
                        errors.isArray() && !errors.isEmpty()
                                ? errors.get(0).path("message").asText("GitHub refused the query")
                                : "GitHub refused the query");
            }
            for (int number : chunk) {
                JsonNode alert = data.path("a" + number);
                if (alert.isObject()) {
                    found.put(
                            number,
                            alert.path("dependabotUpdate").path("pullRequest").isObject());
                }
            }
        }
        return found;
    }

    private JsonNode dependabotUpdate(RepoRef repo, int number) throws IOException {
        ObjectNode variables = JSON.createObjectNode();
        variables.put("owner", repo.owner());
        variables.put("name", repo.name());
        variables.put("number", number);
        ObjectNode body = JSON.createObjectNode();
        body.put("query", """
                query($owner: String!, $name: String!, $number: Int!) {
                  repository(owner: $owner, name: $name) {
                    vulnerabilityAlert(number: $number) {
                      dependabotUpdate {
                        pullRequest { number title state url }
                        error { title }
                      }
                    }
                  }
                }""");
        body.set("variables", variables);
        JsonNode reply = http.send("POST", "/graphql", Optional.of(body));
        JsonNode errors = reply.path("errors");
        if (errors.isArray() && !errors.isEmpty()) {
            throw new IOException(errors.get(0).path("message").asText("GitHub refused the query"));
        }
        return reply.path("data").path("repository").path("vulnerabilityAlert").path("dependabotUpdate");
    }

    private static FixingPull.Pull pull(JsonNode pull) {
        return new FixingPull.Pull(
                pull.path("number").asInt(),
                text(pull, "title"),
                text(pull, "state").toLowerCase(Locale.ROOT),
                text(pull, "url"));
    }

    /** Dependabot's newest pull request whose title names the package, an open one first. */
    private Optional<FixingPull.Pull> searchPull(RepoRef repo, String packageName) throws IOException {
        if (packageName.isBlank()) {
            return Optional.empty();
        }
        String terms = "repo:" + repo.fullName() + " is:pr author:app/dependabot in:title \""
                + packageName.replace("\"", "") + "\"";
        String path = "/search/issues?q=" + URLEncoder.encode(terms, StandardCharsets.UTF_8)
                + "&sort=created&order=desc&per_page=" + SEARCHED_PULLS;
        GitHubHttp.Response answer = http.get(path);
        if (!answer.ok()) {
            throw GitHubHttp.searchFailure(answer, path);
        }
        List<FixingPull.Pull> pulls = new ArrayList<>();
        String name = packageName.toLowerCase(Locale.ROOT);
        for (JsonNode item : answer.json().path("items")) {
            String title = text(item, "title");
            if (!title.toLowerCase(Locale.ROOT).contains(name)) {
                continue;
            }
            String state = item.path("pull_request").hasNonNull("merged_at") ? "merged" : text(item, "state");
            pulls.add(new FixingPull.Pull(item.path("number").asInt(), title, state, text(item, "html_url")));
        }
        return pulls.stream()
                .filter(pull -> pull.state().equals("open"))
                .findFirst()
                .or(() -> pulls.stream().findFirst());
    }
}
