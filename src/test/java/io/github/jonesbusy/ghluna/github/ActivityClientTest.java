package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.Activity;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the activity client against a local fake API: no network, no real token. */
class ActivityClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String PARTICIPATION = "GET /repos/octocat/gh-luna/stats/participation";
    private static final String CONTRIBUTORS = "GET /repos/octocat/gh-luna/stats/contributors";
    private static final String COMMITS = "GET /repos/octocat/gh-luna/commits";
    private static final Duration NO_PAUSE = Duration.ZERO;

    /** The answers of one path, in order: the last one repeats once the list is spent. */
    private final Map<String, Deque<Reply>> replies = new HashMap<>();

    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private HttpServer server;

    private record Reply(int status, String body) {}

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key =
                    exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
            requests.add(key);
            Deque<Reply> queue = replies.get(key);
            Reply reply = queue == null
                    ? new Reply(404, "{\"message\":\"Not Found\"}")
                    : queue.size() > 1 ? queue.poll() : queue.peek();
            if (reply.status() == 204) {
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            }
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void answer(String key, Reply... answers) {
        replies.put(key, new ArrayDeque<>(List.of(answers)));
    }

    private ActivityClient client(Duration pause) {
        return new ActivityClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort(),
                pause);
    }

    /** Contributors as GitHub lists them: one entry per person, the weeks they committed in. */
    private static String contributors(int count) {
        StringBuilder list = new StringBuilder("[");
        for (int index = 0; index < count; index++) {
            if (index > 0) {
                list.append(',');
            }
            list.append("{\"author\":{\"login\":\"user")
                    .append(index)
                    .append("\"},\"total\":2,\"weeks\":[")
                    .append("{\"w\":1767225600,\"a\":1,\"d\":0,\"c\":2},")
                    .append("{\"w\":1767830400,\"a\":0,\"d\":0,\"c\":0}]}");
        }
        return list.append(']').toString();
    }

    private static String fiftyTwo(int lastWeek) {
        StringBuilder all = new StringBuilder("[");
        for (int index = 0; index < 52; index++) {
            if (index > 0) {
                all.append(',');
            }
            all.append(index == 51 ? lastWeek : 0);
        }
        return "{\"all\":" + all.append("],\"owner\":[]}");
    }

    @Test
    void lastYearIsReadFromTheParticipationWithFiftyTwoWeeks() throws IOException {
        answer(PARTICIPATION, new Reply(200, fiftyTwo(7)));

        Activity.Week last =
                assertReady(client(NO_PAUSE).lastYear(REPO)).weeks().getLast();

        assertEquals(7, last.commits());
        assertEquals(List.of(COMMITS, PARTICIPATION), requests);
        assertFalse(last.start().isAfter(LocalDate.now(ZoneOffset.UTC)));
        assertEquals(DayOfWeek.SUNDAY, last.start().getDayOfWeek());
    }

    @Test
    void theLastYearIsCountedOncePerHeadCommit() throws IOException {
        answer(COMMITS, head("aaa"), head("aaa"), head("bbb"));
        answer(PARTICIPATION, new Reply(200, fiftyTwo(7)), new Reply(200, fiftyTwo(8)));
        ActivityClient client = client(NO_PAUSE);

        Activity first = assertReady(client.lastYear(REPO));
        assertEquals(first, assertReady(client.lastYear(REPO)));
        assertEquals(List.of(COMMITS, PARTICIPATION, COMMITS), requests);

        assertEquals(8, assertReady(client.lastYear(REPO)).weeks().getLast().commits());
    }

    @Test
    void aCountNotReadyIsAskedAgainForTheSameHeadCommit() throws IOException {
        answer(COMMITS, head("aaa"));
        answer(PARTICIPATION, new Reply(202, "{}"));
        ActivityClient client = client(NO_PAUSE);
        assertInstanceOf(ActivityClient.Read.NotReady.class, client.lastYear(REPO));

        answer(PARTICIPATION, new Reply(200, fiftyTwo(7)));

        assertEquals(7, assertReady(client.lastYear(REPO)).weeks().getLast().commits());
    }

    @Test
    void theHistoryIsCountedOncePerHeadCommitApartFromTheLastYear() throws IOException {
        answer(COMMITS, head("aaa"), head("aaa"), head("aaa"), head("bbb"));
        answer(CONTRIBUTORS, new Reply(200, contributors(2)), new Reply(200, contributors(3)));
        answer(PARTICIPATION, new Reply(200, fiftyTwo(7)));
        ActivityClient client = client(NO_PAUSE);

        assertEquals(2, assertReady(client.history(REPO)).people().size());
        assertEquals(7, assertReady(client.lastYear(REPO)).weeks().getLast().commits());
        assertEquals(2, assertReady(client.history(REPO)).people().size());
        assertEquals(1, Collections.frequency(requests, CONTRIBUTORS));

        assertEquals(3, assertReady(client.history(REPO)).people().size());
    }

    private static Reply head(String sha) {
        return new Reply(200, "[{\"sha\":\"" + sha + "\"}]");
    }

    @Test
    void history202ThenAnswerIsAskedAgain() throws IOException {
        answer(CONTRIBUTORS, new Reply(202, "{}"), new Reply(200, contributors(2)));

        Activity activity = assertReady(client(NO_PAUSE).history(REPO));

        assertEquals(2, Collections.frequency(requests, CONTRIBUTORS));
        assertEquals(2, activity.people().size());
        assertEquals("user0", activity.people().getFirst().name());
        assertEquals(Optional.of("user0"), activity.people().getFirst().login());
        assertEquals(4, activity.commits(Activity.Period.ALL, LocalDate.of(2026, 12, 30)));
    }

    @Test
    void stillComputingAfterTheLastTryIsNotReady() throws IOException {
        answer(PARTICIPATION, new Reply(202, "{}"));

        ActivityClient.Read read = client(NO_PAUSE).lastYear(REPO);

        assertInstanceOf(ActivityClient.Read.NotReady.class, read);
        assertEquals(ActivityClient.TRIES, Collections.frequency(requests, PARTICIPATION));
    }

    @Test
    void anEmptyRepositoryGivesAnEmptyActivity() throws IOException {
        answer(CONTRIBUTORS, new Reply(204, ""));
        answer(PARTICIPATION, new Reply(200, "{\"all\":[],\"owner\":[]}"));

        assertEquals(Activity.EMPTY, assertReady(client(NO_PAUSE).history(REPO)));
        assertEquals(Activity.EMPTY, assertReady(client(NO_PAUSE).lastYear(REPO)));
    }

    @Test
    void contributorsAtTheLimitAreReportedAsCut() throws IOException {
        answer(CONTRIBUTORS, new Reply(200, contributors(Activity.CONTRIBUTOR_LIMIT)));

        Activity activity = assertReady(client(NO_PAUSE).history(REPO));

        assertEquals(Activity.CONTRIBUTOR_LIMIT, activity.people().size());
        assertTrue(activity.contributorsCut());
    }

    @Test
    void fewerContributorsThanTheLimitAreNotCut() throws IOException {
        answer(CONTRIBUTORS, new Reply(200, contributors(3)));

        assertFalse(assertReady(client(NO_PAUSE).history(REPO)).contributorsCut());
    }

    /** GitHub lists 100 contributors for most repositories and up to 500 for others: in between, the list is whole. */
    @Test
    void moreContributorsThanTheFirstLimitAreCutOnlyAtTheSecond() {
        assertFalse(Activity.cutAt(99));
        assertTrue(Activity.cutAt(100));
        assertFalse(Activity.cutAt(274));
        assertTrue(Activity.cutAt(499));
        assertTrue(Activity.cutAt(500));
    }

    @Test
    void theWaitStopsWhenCancelled() throws Exception {
        answer(CONTRIBUTORS, new Reply(202, "{}"));
        ActivityClient slow = client(Duration.ofMinutes(10));
        var pool = Executors.newVirtualThreadPerTaskExecutor();
        Future<ActivityClient.Read> read = pool.submit(() -> slow.history(REPO));
        while (!requests.contains(CONTRIBUTORS)) {
            Thread.sleep(10);
        }

        read.cancel(true);
        pool.shutdownNow();

        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        assertTrue(read.isCancelled());
        assertEquals(1, Collections.frequency(requests, CONTRIBUTORS));
    }

    @Test
    void aFailureIsAnErrorNotNotReady() {
        answer(CONTRIBUTORS, new Reply(500, "{\"message\":\"Server Error\"}"));

        IOException failure =
                assertThrows(IOException.class, () -> client(NO_PAUSE).history(REPO));

        assertTrue(failure.getMessage().contains("Server Error"));
    }

    private static Activity assertReady(ActivityClient.Read read) {
        return assertInstanceOf(ActivityClient.Read.Ready.class, read).activity();
    }
}
