package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.jonesbusy.ghluna.auth.Token;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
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
     * @param limit what is left of the rate limit the request counted against, when GitHub says it
     * @param scopes the {@code X-OAuth-Scopes} header: what a classic or OAuth token may do, absent for any other
     * @param pollInterval the {@code X-Poll-Interval} header: how long GitHub asks a poller to wait before it asks again
     */
    record Response(
            int status,
            Optional<String> etag,
            String body,
            Optional<String> location,
            Optional<String> link,
            Optional<Limit> limit,
            Optional<String> scopes,
            Optional<Duration> pollInterval) {

        boolean ok() {
            return status >= 200 && status < 300;
        }

        /** When the rate limit the request counted against is spent, the time GitHub restores it. */
        Optional<Instant> limitResetAt() {
            return limit.filter(left -> left.remaining() == 0).map(Limit::resetAt);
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

    /** The requests left of a rate limit, and when GitHub restores it. */
    record Limit(int remaining, Instant resetAt) {}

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
        HttpResponse<byte[]> response;
        try {
            response = client().send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", e);
        }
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
                limit(response),
                response.headers().firstValue("X-OAuth-Scopes"),
                pollInterval(response));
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

    /** The {@code X-RateLimit-Remaining} and {@code X-RateLimit-Reset} of an answer; empty when absent or broken. */
    private static Optional<Limit> limit(HttpResponse<?> response) {
        Optional<String> remaining = response.headers().firstValue("X-RateLimit-Remaining");
        Optional<String> reset = response.headers().firstValue("X-RateLimit-Reset");
        if (remaining.isEmpty() || reset.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Limit(
                    Integer.parseInt(remaining.get().trim()),
                    Instant.ofEpochSecond(Long.parseLong(reset.get().trim()))));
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
        Semaphore slots = new Semaphore(MAX_CONCURRENT);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<JsonNode>> pages = new ArrayList<>();
            for (int page = from; page <= to; page++) {
                String next = first + "&page=" + page;
                pages.add(pool.submit(() -> limited(slots, () -> send("GET", next, Optional.empty()))));
            }
            for (Future<JsonNode> page : pages) {
                entries(join(page), field).forEach(all::add);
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
            Throwable cause = e.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IOException(cause);
        }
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
        HttpResponse<InputStream> response;
        try {
            response = client().send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("The download from GitHub was interrupted", e);
        }
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                // The storage host's own error page says nothing useful, and its address holds a signature
                throw new IOException("GitHub's storage answered HTTP " + response.statusCode() + " for " + path);
            }
            Deque<String> lines = new ArrayDeque<>();
            int dropped = 0;
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                lines.addLast(line);
                if (lines.size() > maxLines) {
                    lines.removeFirst();
                    dropped++;
                }
            }
            return Optional.of(new Tail(List.copyOf(lines), dropped));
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
        return new IOException(
                message.isEmpty() ? statusOf(response, path) : message + " (" + statusOf(response, path) + ")");
    }

    private static String statusOf(Response response, String path) {
        return "GitHub answered HTTP " + response.status() + " for " + path.split("\\?")[0];
    }
}
