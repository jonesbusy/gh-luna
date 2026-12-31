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
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The commit activity of one repository, read-only, from GitHub's statistics. GitHub computes them on first request and
 * answers {@code 202} with an empty body until they are ready, so each read is asked again with increasing delays, up to
 * {@link #TRIES} times; past that the answer is {@link Read.NotReady}, which is not an error.
 *
 * <p>The wait blocks the calling thread, so a caller runs it off the UI thread and cancels it by interrupting that
 * thread: the wait then stops with an {@link IOException}.
 */
@Singleton
public class ActivityClient {

    /** Asks GitHub this many times before it reports the statistics not ready. */
    static final int TRIES = 4;

    /** First delay. Waiting 1, 3 and 5 seconds keeps the last attempt at nine seconds. */
    static final Duration PAUSE = Duration.ofSeconds(1);

    /** What one read of the statistics gave: the activity, or GitHub still computing it. */
    public sealed interface Read {

        /** The statistics GitHub gave; an empty repository gives {@link Activity#EMPTY}. */
        record Ready(Activity activity) implements Read {}

        /** GitHub is still computing the statistics after {@link #TRIES} asks. */
        record NotReady() implements Read {}
    }

    private final GitHubHttp http;
    private final Duration pause;

    /** What GitHub counted, until the default branch or the week moves on. */
    private final Map<Counted, Activity> counted = new ConcurrentHashMap<>();

    /** The same commit in a later week is another year: its first weeks have gone. */
    private record Counted(String path, String head, LocalDate week) {}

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
        return once(
                repo,
                "/repos/" + repo.fullName() + "/stats/participation",
                today,
                body -> lastYearOf(body.path("all"), today));
    }

    private Read once(RepoRef repo, String path, LocalDate today, Function<JsonNode, Activity> parse)
            throws IOException {
        Optional<Counted> key = head(repo).map(head -> new Counted(path, head, weekOf(today)));
        Optional<Activity> known = key.map(counted::get);
        if (known.isPresent()) {
            return new Read.Ready(known.get());
        }
        Read read = read(path, parse);
        if (key.isPresent() && read instanceof Read.Ready ready) {
            counted.put(key.get(), ready.activity());
        }
        return read;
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
     * Blocking. The whole history by person and by week, from {@code stats/contributors}: the most active
     * contributors, as many as GitHub lists ({@link Activity#cutAt}), each with their commits by week. It is counted once
     * per head commit of the default branch.
     */
    public Read history(RepoRef repo) throws IOException {
        return once(
                repo,
                "/repos/" + repo.fullName() + "/stats/contributors",
                LocalDate.now(ZoneOffset.UTC),
                ActivityClient::historyOf);
    }

    private Read read(String path, Function<JsonNode, Activity> parse) throws IOException {
        for (int attempt = 1; ; attempt++) {
            GitHubHttp.Response response = http.get(path);
            if (response.status() == 202) {
                if (attempt >= TRIES) {
                    return new Read.NotReady();
                }
                pause(path, attempt);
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

    private void pause(String path, int attempt) throws IOException {
        try {
            Thread.sleep(pause.multipliedBy(2L * attempt - 1));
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
        return new Activity(weeks, people, Activity.cutAt(contributors.size()));
    }

    private static LocalDate weekOf(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
    }

    /** The Sunday, in UTC, of a week GitHub gives as the Unix time of its start. */
    private static LocalDate weekStart(long seconds) {
        return Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).toLocalDate();
    }
}
