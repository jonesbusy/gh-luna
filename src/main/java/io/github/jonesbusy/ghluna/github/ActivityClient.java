package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.Activity;
import io.github.jonesbusy.ghluna.repo.Activity.Person;
import io.github.jonesbusy.ghluna.repo.Activity.Week;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The commit activity of one repository, read-only, from GitHub's statistics. GitHub computes them on first request and
 * answers {@code 202} with an empty body until they are ready, so each read is asked again after {@link #PAUSE}, up to
 * {@link #TRIES} times; past that the answer is {@link Read.NotReady}, which is not an error.
 *
 * <p>The wait blocks the calling thread, so a caller runs it off the UI thread and cancels it by interrupting that
 * thread: the wait then stops with an {@link IOException}.
 */
@Singleton
public class ActivityClient {

    /** Asks GitHub this many times before it reports the statistics not ready. */
    static final int TRIES = 4;

    /** How long GitHub is given between two asks. */
    static final Duration PAUSE = Duration.ofSeconds(3);

    /** What one read of the statistics gave: the activity, or GitHub still computing it. */
    public sealed interface Read {

        /** The statistics GitHub gave; an empty repository gives {@link Activity#EMPTY}. */
        record Ready(Activity activity) implements Read {}

        /** GitHub is still computing the statistics after {@link #TRIES} asks. */
        record NotReady() implements Read {}
    }

    /** Reads for the rows of a list wait for one of these: a screen of rows must not become a burst of requests. */
    static final int ROWS_AT_ONCE = 4;

    /** The requests a list leaves of the rate limit for what the user asks: under it, its rows are not read. */
    static final int RESERVE = 500;

    /** The rows of a list are not read for now: the rate limit is spent, or down to {@link #RESERVE}. */
    public static final class Limited extends IOException {
        Limited(String message) {
            super(message);
        }
    }

    private final GitHubHttp http;
    private final Duration pause;
    private final Semaphore rows = new Semaphore(ROWS_AT_ONCE);

    /** When the rate limit is restored, once a read for a row found it down to {@link #RESERVE}. */
    private volatile Instant sparedUntil = Instant.MIN;

    /** What GitHub counted, until the default branch or the week moves on. */
    private final Map<Counted, Activity> counted = new ConcurrentHashMap<>();

    /**
     * The same commit in a later week is another year: its first weeks have gone.
     *
     * @param version the head commit of the default branch, or the last push for a row of a list
     */
    private record Counted(String path, String version, LocalDate week) {}

    /** How one read asks GitHub: at once, or as a row of a list does. */
    @FunctionalInterface
    private interface Ask {
        GitHubHttp.Response get(String path) throws IOException;
    }

    @Inject
    public ActivityClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.pause = PAUSE;
    }

    ActivityClient(Supplier<Optional<Token>> tokens, String endpoint, Duration pause) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.pause = pause;
    }

    /**
     * Blocking. The commits of the last year by week, from {@code stats/participation}: its 52 weekly totals, the last
     * one the week of today. Its weeks carry no people. They are counted once per head commit of the default branch.
     */
    public Read lastYear(RepoRef repo) throws IOException {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        return lastYear(repo, head(repo), today, http::get);
    }

    /**
     * Blocking. As {@link #lastYear(RepoRef)}, for a row of a list: one call, and none while the repository's last push,
     * which the list gave, stays {@code pushed}. At most {@link #ROWS_AT_ONCE} of these ask at once.
     *
     * @throws Limited when the rate limit is spent or nearly: the other rows need not be asked either
     */
    public Read lastYear(RepoRef repo, Optional<Instant> pushed) throws IOException {
        return lastYear(repo, pushed.map(Instant::toString), LocalDate.now(ZoneOffset.UTC), this::getSparingly);
    }

    private Read lastYear(RepoRef repo, Optional<String> version, LocalDate today, Ask ask) throws IOException {
        String path = "/repos/" + repo.fullName() + "/stats/participation";
        return once(
                version.map(value -> new Counted(path, value, weekOf(today))),
                path,
                body -> lastYearOf(body.path("all"), today),
                ask);
    }

    private Read once(Optional<Counted> key, String path, Function<JsonNode, Activity> parse, Ask ask)
            throws IOException {
        Optional<Activity> known = key.map(counted::get);
        if (known.isPresent()) {
            return new Read.Ready(known.get());
        }
        Read read = read(path, parse, ask);
        if (key.isPresent() && read instanceof Read.Ready ready) {
            counted.put(key.get(), ready.activity());
        }
        return read;
    }

    private GitHubHttp.Response getSparingly(String path) throws IOException {
        try {
            rows.acquire();
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new IOException("The wait to ask GitHub was cancelled", cancelled);
        }
        try {
            if (Instant.now().isBefore(sparedUntil)) {
                throw new Limited("GitHub's rate limit is nearly spent until " + sparedUntil);
            }
            GitHubHttp.Response response = http.get(path);
            response.limit().filter(left -> left.remaining() < RESERVE).ifPresent(left -> sparedUntil = left.resetAt());
            if (refusedByLimit(response)) {
                throw new Limited(GitHubHttp.failure(response, path).getMessage());
            }
            return response;
        } finally {
            rows.release();
        }
    }

    /** A 403 is also how GitHub refuses one repository alone: only its message names the secondary limit. */
    private static boolean refusedByLimit(GitHubHttp.Response response) {
        return response.status() == 429
                || (response.status() == 403
                        && (response.limitResetAt().isPresent()
                                || response.message().toLowerCase(Locale.ROOT).contains("rate limit")));
    }

    /** The last commit of the default branch, or empty when GitHub names none: the statistics then say why. */
    private Optional<String> head(RepoRef repo) {
        try {
            GitHubHttp.Response response = http.get("/repos/" + repo.fullName() + "/commits?per_page=1");
            return response.ok()
                    ? Optional.of(Json.text(response.json().path(0), "sha")).filter(sha -> !sha.isEmpty())
                    : Optional.empty();
        } catch (IOException | RuntimeException unread) {
            return Optional.empty();
        }
    }

    /**
     * Blocking. The whole history by person and by week, from {@code stats/contributors}: at most {@link
     * Activity#CONTRIBUTOR_LIMIT} contributors, each with their commits by week. Merge commits are left out by GitHub.
     */
    public Read history(RepoRef repo) throws IOException {
        return read("/repos/" + repo.fullName() + "/stats/contributors", ActivityClient::historyOf, http::get);
    }

    private Read read(String path, Function<JsonNode, Activity> parse, Ask ask) throws IOException {
        for (int attempt = 1; ; attempt++) {
            GitHubHttp.Response response = ask.get(path);
            if (response.status() == 202) {
                if (attempt >= TRIES) {
                    return new Read.NotReady();
                }
                pause(path);
                continue;
            }
            if (response.status() == 204) {
                return new Read.Ready(Activity.EMPTY);
            }
            if (!response.ok()) {
                throw GitHubHttp.failure(response, path);
            }
            return new Read.Ready(parse.apply(response.json()));
        }
    }

    private void pause(String path) throws IOException {
        try {
            Thread.sleep(pause);
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new IOException(
                    "The wait for GitHub's statistics of " + path.split("\\?")[0] + " was cancelled", cancelled);
        }
    }

    /**
     * The 52 weekly totals of {@code stats/participation}, oldest first. The last one is the week of {@code today}: the
     * Sunday on or before it, in UTC.
     */
    static Activity lastYearOf(JsonNode all, LocalDate today) {
        if (!all.isArray() || all.isEmpty()) {
            return Activity.EMPTY;
        }
        LocalDate current = weekOf(today);
        List<Week> weeks = new ArrayList<>();
        int count = all.size();
        for (int index = 0; index < count; index++) {
            weeks.add(new Week(
                    current.minusWeeks(count - 1 - index), all.get(index).asInt(0)));
        }
        return new Activity(weeks, List.of(), false);
    }

    /** The contributors of {@code stats/contributors} with their weeks, and the total of each week over them. */
    static Activity historyOf(JsonNode contributors) {
        if (!contributors.isArray() || contributors.isEmpty()) {
            return Activity.EMPTY;
        }
        Map<LocalDate, Integer> totals = new TreeMap<>();
        List<Person> people = new ArrayList<>();
        for (JsonNode contributor : contributors) {
            List<Week> weeks = new ArrayList<>();
            for (JsonNode week : contributor.path("weeks")) {
                LocalDate start = weekStart(week.path("w").asLong(0));
                int commits = week.path("c").asInt(0);
                totals.merge(start, commits, Integer::sum);
                if (commits > 0) {
                    weeks.add(new Week(start, commits));
                }
            }
            String login = contributor.path("author").path("login").asText("");
            people.add(
                    login.isEmpty()
                            ? new Person("unknown", Optional.empty(), weeks)
                            : new Person(login, Optional.of(login), weeks));
        }
        List<Week> weeks = totals.entrySet().stream()
                .map(entry -> new Week(entry.getKey(), entry.getValue()))
                .toList();
        return new Activity(weeks, people, contributors.size() >= Activity.CONTRIBUTOR_LIMIT);
    }

    private static LocalDate weekOf(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
    }

    /** The Sunday, in UTC, of a week GitHub gives as the Unix time of its start. */
    private static LocalDate weekStart(long seconds) {
        return Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).toLocalDate();
    }
}
