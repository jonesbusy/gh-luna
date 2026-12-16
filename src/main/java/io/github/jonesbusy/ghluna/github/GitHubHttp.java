package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The REST calls the GitHub client library does not make well: one place builds the request, maps a 401 to {@link
 * ViewerClient.RejectedTokenException}, and keeps GitHub's own {@code message} in an error.
 */
final class GitHubHttp {

    static final ObjectMapper JSON = new ObjectMapper();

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

    /** An answer, whatever its status. */
    record Response(int status, Optional<String> etag, String body) {

        boolean ok() {
            return status >= 200 && status < 300;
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

    /** Blocking. Any answer but a 401 is returned for the caller to read. */
    Response exchange(
            Token token,
            String method,
            String path,
            Optional<JsonNode> body,
            Map<String, String> headers,
            Duration timeout)
            throws IOException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(endpoint + path))
                .timeout(timeout)
                .header("Accept", "application/vnd.github+json")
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
        HttpResponse<String> response;
        try {
            response = client().send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", e);
        }
        if (response.statusCode() == 401) {
            rejected.run();
            throw new ViewerClient.RejectedTokenException("GitHub rejected the token from " + token.source());
        }
        return new Response(response.statusCode(), response.headers().firstValue("ETag"), response.body());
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
     * GitHub's reason, as the screens show it after a refused change, or the status and the path when GitHub gave no
     * reason. The path goes without its query, which may hold search terms.
     */
    static IOException failure(Response response, String path) {
        String message = response.message();
        return new IOException(message.isEmpty() ? statusOf(response, path) : message);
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
