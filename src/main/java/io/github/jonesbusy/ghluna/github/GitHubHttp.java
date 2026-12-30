package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Flow;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

/**
 * Every call to GitHub, REST and GraphQL: one place builds the request, sets its timeout, maps a 401 to {@link
 * ViewerClient.RejectedTokenException}, and keeps GitHub's own {@code message} in an error.
 */
final class GitHubHttp {

    static final ObjectMapper JSON = new ObjectMapper();

    /**
     * Requests one list sends at once at most. A long conversation is read whole and side by side, but a thread of
     * thousands of comments must stay well under GitHub's limit of a hundred concurrent requests.
     */
    static final int MAX_CONCURRENT = 20;

    /** How long one answer may take; a fork sync gets more, since GitHub merges before it answers. */
    static final Duration TIMEOUT = Duration.ofSeconds(30);

    /**
     * How many times the time to answer the whole answer may take. A request's own timeout ends with its headers: a
     * connection that dies in the middle of the body would otherwise be waited for without end.
     */
    private static final int BODY_FACTOR = 4;

    /** How long a job's log may take to arrive: it can hold hundreds of megabytes. */
    private static final Duration DOWNLOAD_LIMIT = Duration.ofMinutes(5);

    /**
     * Shared by every caller, and built on first use rather than in a static initializer: native-image would otherwise
     * run the initializer at build time and fail on an {@link HttpClient} in the image heap.
     */
    private static HttpClient client;

    private static synchronized HttpClient client() {
        if (client == null) {
            client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(15))
                    .build();
        }
        return client;
    }

    /**
     * An answer, whatever its status.
     *
     * @param limitResetAt when the rate limit the request counted against is spent, the time GitHub restores it
     * @param scopes the {@code X-OAuth-Scopes} header: what a classic or OAuth token may do, absent for any other
     * @param pollInterval the {@code X-Poll-Interval} header: how long GitHub asks a poller to wait before it asks again
     */
    record Response(
            int status,
            Optional<String> etag,
            String body,
            Optional<String> location,
            Optional<String> link,
            Optional<Instant> limitResetAt,
            Optional<String> scopes,
            Optional<Duration> pollInterval) {

        boolean ok() {
            return successful(status);
        }

        JsonNode json() throws IOException {
            return body.isBlank() ? JSON.missingNode() : JSON.readTree(body);
        }

        /** GitHub's {@code message} field, or empty when the body is not JSON or has none. */
        String message() {
            try {
                return JSON.readTree(body).path("message").asText("");
            } catch (JsonProcessingException e) {
                return "";
            }
        }
    }

    private final Supplier<Optional<Token>> tokens;
    private final Runnable rejected;
    private final String endpoint;

    /** {@code rejected} runs when GitHub refuses the token, so the next call looks for a fresh one. */
    GitHubHttp(Supplier<Optional<Token>> tokens, Runnable rejected, String endpoint) {
        this.tokens = tokens;
        this.rejected = rejected;
        this.endpoint = endpoint;
    }

    Token token() throws SignInRequired {
        return tokens.get().orElseThrow(SignInRequired::new);
    }

    /**
     * Blocking. Any answer but a 401 is returned for the caller to read. A renamed or moved repository answers with a
     * permanent or method-keeping redirect to the API itself: that one is followed once, with the same request.
     */
    Response exchange(
            Token token,
            String method,
            String path,
            Optional<JsonNode> body,
            Map<String, String> headers,
            Duration timeout)
            throws IOException {
        Response response = exchangeAt(URI.create(endpoint + path), token, method, body, headers, timeout);
        if (response.status() == 301 || response.status() == 307 || response.status() == 308) {
            Optional<URI> moved = response.location()
                    .map(location -> URI.create(endpoint).resolve(location))
                    .filter(this::sameOrigin);
            if (moved.isPresent()) {
                return exchangeAt(moved.get(), token, method, body, headers, timeout);
            }
        }
        return response;
    }

    private Response exchangeAt(
            URI target,
            Token token,
            String method,
            Optional<JsonNode> body,
            Map<String, String> headers,
            Duration timeout)
            throws IOException {
        HttpRequest.Builder request = HttpRequest.newBuilder(target)
                .timeout(timeout)
                .header("Accept", "application/vnd.github+json")
                .header("Accept-Encoding", "gzip")
                .header("Authorization", "Bearer " + token.value())
                .header("X-GitHub-Api-Version", "2022-11-28")
                .method(
                        method,
                        body.map(json -> HttpRequest.BodyPublishers.ofString(json.toString()))
                                .orElse(HttpRequest.BodyPublishers.noBody()));
        if (body.isPresent()) {
            request.header("Content-Type", "application/json");
        }
        // Set, not added: a call may ask for another API version than the default one above
        headers.forEach(request::setHeader);
        HttpResponse<byte[]> response =
                answer(request.build(), HttpResponse.BodyHandlers.ofByteArray(), timeout.multipliedBy(BODY_FACTOR));
        if (response.statusCode() == 401) {
            rejected.run();
            throw new ViewerClient.RejectedTokenException("GitHub rejected the token from " + token.source());
        }
        return new Response(
                response.statusCode(),
                response.headers().firstValue("ETag"),
                text(response),
                response.headers().firstValue("Location"),
                response.headers().firstValue("Link"),
                limitResetAt(response),
                response.headers().firstValue("X-OAuth-Scopes"),
                pollInterval(response));
    }

    /** Blocking. The answer to {@code request} with its whole body, given up once it took {@code limit}. */
    private static <T> HttpResponse<T> answer(HttpRequest request, HttpResponse.BodyHandler<T> handler, Duration limit)
            throws IOException {
        CompletableFuture<HttpResponse<T>> answer = client().sendAsync(request, handler);
        try {
            return answer.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            answer.cancel(true);
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", e);
        } catch (TimeoutException e) {
            answer.cancel(true);
            throw new HttpTimeoutException("GitHub's answer did not arrive in time");
        } catch (ExecutionException e) {
            throw rethrown(e);
        }
    }

    /** The body as text. Java's client does not unpack gzip by itself, and an answer without a body may still name it. */
    private static String text(HttpResponse<byte[]> response) throws IOException {
        byte[] body = response.body();
        boolean packed = response.headers()
                .firstValue("Content-Encoding")
                .filter("gzip"::equalsIgnoreCase)
                .isPresent();
        if (!packed || body.length == 0) {
            return new String(body, StandardCharsets.UTF_8);
        }
        try (InputStream unpacked = new GZIPInputStream(new ByteArrayInputStream(body))) {
            return new String(unpacked.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The {@code X-Poll-Interval} of an answer, in seconds; empty when absent, broken or not positive. */
    private static Optional<Duration> pollInterval(HttpResponse<?> response) {
        try {
            return response.headers()
                    .firstValue("X-Poll-Interval")
                    .map(seconds -> Duration.ofSeconds(Long.parseLong(seconds.trim())))
                    .filter(interval -> interval.isPositive());
        } catch (NumberFormatException broken) {
            return Optional.empty();
        }
    }

    /** The {@code X-RateLimit-Reset} of an answer that spent the last request of its rate limit. */
    private static Optional<Instant> limitResetAt(HttpResponse<?> response) {
        if (!response.headers().firstValue("X-RateLimit-Remaining").orElse("").equals("0")) {
            return Optional.empty();
        }
        try {
            return response.headers()
                    .firstValue("X-RateLimit-Reset")
                    .map(seconds -> Instant.ofEpochSecond(Long.parseLong(seconds.trim())));
        } catch (NumberFormatException broken) {
            return Optional.empty();
        }
    }

    /** Blocking. The JSON of a successful answer; otherwise an error with GitHub's reason. */
    JsonNode send(String method, String path, Optional<JsonNode> body) throws IOException {
        Response response = exchange(token(), method, path, body, Map.of(), TIMEOUT);
        if (response.ok()) {
            return response.json();
        }
        throw failure(response, path);
    }

    /** Blocking. One PATCH: only the fields named change, given as field, value, field, value. */
    void patch(String path, String... fieldsAndValues) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        for (int index = 0; index < fieldsAndValues.length; index += 2) {
            String field = fieldsAndValues[index];
            body.put(field, Objects.requireNonNull(fieldsAndValues[index + 1], field));
        }
        send("PATCH", path, Optional.of(body));
    }

    /** A POST whose answer is read; a refusal carries GitHub's first reason. */
    JsonNode posted(String path, ObjectNode body) throws IOException {
        Response response = exchange(token(), "POST", path, Optional.of(body), Map.of(), TIMEOUT);
        if (!response.ok()) {
            String detail = validationDetail(response);
            IOException failure = failure(response, path);
            throw detail.isEmpty() ? failure : new IOException(failure.getMessage() + ": " + detail);
        }
        return response.json();
    }

    /** A write whose answer says nothing but whether it worked; a refusal carries GitHub's first reason. */
    void write(String method, String path, Optional<JsonNode> body) throws IOException {
        Response response = exchange(token(), method, path, body, Map.of(), TIMEOUT);
        if (!response.ok()) {
            String detail = validationDetail(response);
            IOException failure = failure(response, path);
            throw detail.isEmpty() ? failure : new IOException(failure.getMessage() + ": " + detail);
        }
    }

    /** The first reason GitHub gives under "Validation Failed", which says nothing by itself. */
    private static String validationDetail(Response response) {
        try {
            for (JsonNode error : response.json().path("errors")) {
                String message = error.path("message").asText("");
                if (!message.isBlank()) {
                    return message;
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            return "";
        }
        return "";
    }

    /**
     * Blocking. The answer to one GraphQL call. GitHub answers a refused call with 200 and an error list: its first
     * message is the reason, or {@code refused} when it has none.
     */
    JsonNode graphql(String query, ObjectNode variables, String refused) throws IOException {
        JsonNode reply = graphqlReply(query, variables);
        refuseErrors(reply, refused);
        return reply;
    }

    /** Blocking. As {@link #graphql(String, ObjectNode, String)}, for a call that needs no refusal of its own. */
    JsonNode graphql(String query, ObjectNode variables) throws IOException {
        return graphql(query, variables, "GitHub refused the change");
    }

    /** Blocking. As {@link #graphql(String, ObjectNode)}, with text variables only. */
    JsonNode graphql(String query, Map<String, String> variables) throws IOException {
        ObjectNode values = JSON.createObjectNode();
        variables.forEach(values::put);
        return graphql(query, values);
    }

    /**
     * Blocking. The {@code data} of a query whose parts may fail on their own, such as one reference to nothing: the
     * missing parts are null. Only a query with no data at all is refused.
     */
    JsonNode partialGraphql(String query, ObjectNode variables, String refused) throws IOException {
        JsonNode reply = graphqlReply(query, variables);
        if (!reply.path("data").isObject()) {
            refuseErrors(reply, refused);
            throw new IOException(refused);
        }
        return reply.path("data");
    }

    /** Throws when a GraphQL answer carries errors, for a call that needs all of its data. */
    static void refuseErrors(JsonNode reply, String refused) throws IOException {
        JsonNode errors = reply.path("errors");
        if (errors.isArray() && !errors.isEmpty()) {
            String message = errors.get(0).path("message").asText("");
            throw new IOException(message.isEmpty() ? refused : message);
        }
    }

    /** Blocking. A GraphQL answer as GitHub gave it, its {@code errors} for the caller to read. */
    JsonNode graphqlReply(String query, ObjectNode variables) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("query", query);
        body.set("variables", variables);
        return send("POST", "/graphql", Optional.of(body));
    }

    /** The GraphQL id of the pull request, which the auto-merge and draft mutations take instead of its number. */
    String pullId(RepoRef repo, int number) throws IOException {
        String id =
                Json.text(send("GET", "/repos/" + repo.fullName() + "/pulls/" + number, Optional.empty()), "node_id");
        if (id.isEmpty()) {
            throw new IOException("GitHub gave no id for #" + number);
        }
        return id;
    }

    /** The variables of a GraphQL query on a repository: {@code $owner} and {@code $name}. */
    static ObjectNode variables(RepoRef repo) {
        ObjectNode variables = JSON.createObjectNode();
        variables.put("owner", repo.owner());
        variables.put("name", repo.name());
        return variables;
    }

    /**
     * Blocking. The entries of a list GitHub gives oldest first (reviews), which has no order to ask for, in GitHub's
     * order: every page, the ones after the first side by side, or the last {@code maxPages} of a longer list, so
     * that the newest are never the ones left out.
     */
    JsonNode newest(String path, int perPage, int maxPages) throws IOException {
        String first = firstPage(path, perPage);
        Response answer = get(first);
        if (!answer.ok()) {
            throw failure(answer, first);
        }
        int last = answer.link().map(GitHubHttp::lastPage).orElse(1);
        int from = Math.max(1, last - maxPages + 1);
        ArrayNode all = JSON.createArrayNode();
        if (from == 1) {
            answer.json().forEach(all::add);
        }
        pages(first, Math.max(2, from), last, "").forEach(all::add);
        return all;
    }

    /**
     * Blocking. Every entry of a paged list, in GitHub's order: the first page names the last one in its {@code Link}
     * header, and the pages after it are read side by side, {@link #MAX_CONCURRENT} at most at once, up to {@code
     * maxPages}.
     */
    JsonNode every(String path, int perPage, int maxPages) throws IOException {
        return every(path, "", perPage, maxPages);
    }

    /**
     * Blocking. As {@link #every(String, int, int)}, for a list GitHub wraps in an object: the entries of each page are
     * its {@code field} ({@code workflows}, {@code jobs}), or the page itself when {@code field} is empty.
     */
    JsonNode every(String path, String field, int perPage, int maxPages) throws IOException {
        String first = firstPage(path, perPage);
        Response answer = get(first);
        if (!answer.ok()) {
            throw failure(answer, first);
        }
        return every(first, answer, field, maxPages);
    }

    /** The address of the first page of {@code path}, {@code perPage} entries a page. */
    static String firstPage(String path, int perPage) {
        return path + (path.contains("?") ? "&" : "?") + "per_page=" + perPage;
    }

    /**
     * Blocking. As {@link #every(String, String, int, int)}, from the successful {@code answer} already read for
     * {@code first}: only the pages after it are asked.
     */
    JsonNode every(String first, Response answer, String field, int maxPages) throws IOException {
        int last = Math.min(answer.link().map(GitHubHttp::lastPage).orElse(1), maxPages);
        ArrayNode all = JSON.createArrayNode();
        entries(answer.json(), field).forEach(all::add);
        pages(first, 2, last, field).forEach(all::add);
        return all;
    }

    /**
     * Blocking. The entries of pages {@code from} to {@code to} of {@code first}, in page order, read side by side,
     * {@link #MAX_CONCURRENT} at most at once. None when {@code from} is past {@code to}.
     */
    private ArrayNode pages(String first, int from, int to, String field) throws IOException {
        ArrayNode all = JSON.createArrayNode();
        if (from > to) {
            return all;
        }
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            int next = from;
            while (next <= to) {
                int end = Math.min(next + MAX_CONCURRENT - 1, to);
                List<Future<JsonNode>> batch = new ArrayList<>();
                for (int page = next; page <= end; page++) {
                    String address = first + "&page=" + page;
                    batch.add(pool.submit(() -> send("GET", address, Optional.empty())));
                }
                for (JsonNode page : joinAll(pool, batch)) {
                    entries(page, field).forEach(all::add);
                }
                next = end + 1;
            }
        }
        return all;
    }

    private static JsonNode entries(JsonNode page, String field) {
        return field.isEmpty() ? page : page.path(field);
    }

    /** A call that waits for one of the {@code slots} first, so only so many run at once. */
    static <T> T limited(Semaphore slots, Callable<T> call) throws Exception {
        slots.acquire();
        try {
            return call.call();
        } finally {
            slots.release();
        }
    }

    /** A name as one path segment: a space, a slash or a colon would otherwise change the path. */
    static String segment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** A branch, a tag or a commit in a path or a query, encoded whole. */
    static String ref(String name) {
        return URLEncoder.encode(name, StandardCharsets.UTF_8);
    }

    /** A branch name in a path: each part encoded, the slashes kept, as GitHub reads them. */
    static String branchPath(String branch) {
        return segment(branch).replace("%2F", "/");
    }

    /** A path whose parts are each encoded, the slashes between them kept. Empty trailing parts are dropped. */
    static String segments(String path) {
        return Arrays.stream(path.split("/")).map(GitHubHttp::segment).collect(Collectors.joining("/"));
    }

    /** Blocking. A plain GET of {@code path} with the current token, whatever its status. */
    Response get(String path) throws IOException {
        return exchange(token(), "GET", path, Optional.empty(), Map.of(), TIMEOUT);
    }

    /** The answer of a call run on another thread, with its own exception, so callers see what a direct call throws. */
    static <T> T join(Future<T> future) throws IOException {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", e);
        } catch (ExecutionException e) {
            throw rethrown(e);
        }
    }

    /** What made a call on another thread fail: thrown when unchecked, else returned to be thrown. */
    private static IOException rethrown(ExecutionException failure) {
        return switch (failure.getCause()) {
            case IOException io -> io;
            case RuntimeException runtime -> throw runtime;
            case Throwable other -> new IOException(other);
        };
    }

    /**
     * The answers of calls run on {@code pool}, in the order they were asked. The first failure stops the calls still
     * waiting: a refusal, such as a rate limit, would only be repeated by them.
     */
    static <T> List<T> joinAll(ExecutorService pool, List<Future<T>> asked) throws IOException {
        List<T> answers = new ArrayList<>();
        try {
            for (Future<T> one : asked) {
                answers.add(join(one));
            }
        } catch (IOException | RuntimeException failure) {
            pool.shutdownNow();
            throw failure;
        }
        return answers;
    }

    /** The page {@code rel="last"} of a {@code Link} header names, or 1 when there is none. */
    static int lastPage(String link) {
        for (String part : link.split(",")) {
            if (part.contains("rel=\"last\"")) {
                Matcher page = LAST_PAGE.matcher(part);
                if (page.find()) {
                    return Integer.parseInt(page.group(1));
                }
            }
        }
        return 1;
    }

    /** Whether a {@code Link} header names a {@code rel="next"} page. */
    static boolean hasNext(String link) {
        return link.contains("rel=\"next\"");
    }

    private static final Pattern LAST_PAGE = Pattern.compile("[?&]page=(\\d+)");

    /**
     * The last lines of a text GitHub serves, and how many came before them.
     *
     * @param dropped the lines left out at the start, to keep the text in memory
     */
    record Tail(List<String> lines, int dropped) {

        Tail {
            lines = List.copyOf(lines);
        }
    }

    /**
     * Blocking. A text GitHub hands out through a redirect, as it does for a job's log: the token goes to GitHub only,
     * never to the host the redirect names. Only the last {@code maxLines} lines are kept. Empty when GitHub has
     * nothing at {@code path} (404 or 410).
     */
    Optional<Tail> download(String path, int maxLines) throws IOException {
        return download(path, maxLines, DOWNLOAD_LIMIT);
    }

    /** Blocking. As {@link #download(String, int)}, given up once the text took {@code limit} to arrive. */
    Optional<Tail> download(String path, int maxLines, Duration limit) throws IOException {
        Response answer = get(path);
        if (answer.status() == 404 || answer.status() == 410) {
            return Optional.empty();
        }
        if (answer.status() != 301 && answer.status() != 302 && answer.status() != 307) {
            throw answer.ok()
                    ? new IOException("GitHub sent no link to " + path.split("\\?")[0])
                    : failure(answer, path);
        }
        URI target = answer.location()
                .map(URI::create)
                .filter(this::trusted)
                .orElseThrow(() -> new IOException("GitHub sent no secure link to " + path.split("\\?")[0]));
        HttpRequest request =
                HttpRequest.newBuilder(target).timeout(TIMEOUT).GET().build();
        TailLines tail = new TailLines(maxLines);
        HttpResponse<Tail> response = answer(
                request,
                info -> successful(info.statusCode())
                        ? HttpResponse.BodySubscribers.fromLineSubscriber(
                                tail, TailLines::tail, StandardCharsets.UTF_8, null)
                        : HttpResponse.BodySubscribers.replacing(new Tail(List.of(), 0)),
                limit);
        if (!successful(response.statusCode())) {
            // The storage host's own error page says nothing useful, and its address holds a signature
            throw new IOException("GitHub's storage answered HTTP " + response.statusCode() + " for " + path);
        }
        return Optional.of(response.body());
    }

    private static boolean successful(int status) {
        return status >= 200 && status < 300;
    }

    /** Keeps the last lines of a text as it arrives. */
    private static final class TailLines implements Flow.Subscriber<String> {

        private final Deque<String> lines = new ArrayDeque<>();
        private final int most;
        private int dropped;

        TailLines(int most) {
            this.most = most;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(String line) {
            lines.addLast(line);
            if (lines.size() > most) {
                lines.removeFirst();
                dropped++;
            }
        }

        @Override
        public void onError(Throwable failure) {
            // The body fails with it: the answer's own future says so
        }

        @Override
        public void onComplete() {
            // The lines are read once the body is complete
        }

        Tail tail() {
            return new Tail(List.copyOf(lines), dropped);
        }
    }

    /** A link to follow: over HTTPS, or back to the endpoint itself (a local endpoint in tests). */
    private boolean trusted(URI target) {
        return "https".equalsIgnoreCase(target.getScheme()) || sameOrigin(target);
    }

    /** Whether the link points back to the endpoint: the only host the token is sent to. */
    private boolean sameOrigin(URI target) {
        URI origin = URI.create(endpoint);
        return target.getScheme() != null
                && target.getScheme().equalsIgnoreCase(origin.getScheme())
                && target.getHost() != null
                && target.getHost().equalsIgnoreCase(origin.getHost())
                && target.getPort() == origin.getPort();
    }

    /**
     * GitHub's reason, as the screens show it after a refused change, or the status and the path when GitHub gave no
     * reason. The path goes without its query, which may hold search terms.
     */
    static IOException failure(Response response, String path) {
        String message = response.message();
        return new IOException(message.isEmpty() ? statusOf(response, path) : message);
    }

    /** A search GitHub refused: {@link SearchLimited} when its rate limit ran out, else {@link #listFailure}. */
    static IOException searchFailure(Response response, String path) {
        if ((response.status() == 403 || response.status() == 429)
                && response.limitResetAt().isPresent()) {
            return new SearchLimited(response.limitResetAt().get());
        }
        return listFailure(response, path);
    }

    /** GitHub's reason with the status and the path: for a list that could not be read, where a bare reason is vague. */
    static IOException listFailure(Response response, String path) {
        String message = response.message();
        String reason = message.isEmpty() ? statusOf(response, path) : message + " (" + statusOf(response, path) + ")";
        return response.status() == 422 ? new Unprocessable(reason) : new IOException(reason);
    }

    /** GitHub understood the request and refused what it names, such as an account it cannot search. */
    static final class Unprocessable extends IOException {

        Unprocessable(String message) {
            super(message);
        }
    }

    private static String statusOf(Response response, String path) {
        return "GitHub answered HTTP " + response.status() + " for " + path.split("\\?")[0];
    }
}
