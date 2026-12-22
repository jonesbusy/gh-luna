package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.auth.Token;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;

/** {@link ViewerClient} over {@link GitHubHttp}: one {@code GET /user} with the token it is given. */
@Singleton
public class GitHubViewerClient implements ViewerClient {

    static final String DEFAULT_ENDPOINT = "https://api.github.com";

    private static final String USER = "/user";

    private final GitHubHttp http;

    @Inject
    public GitHubViewerClient() {
        this(DEFAULT_ENDPOINT);
    }

    GitHubViewerClient(String endpoint) {
        // The token comes with each call, and the caller drops one GitHub rejects
        this.http = new GitHubHttp(Optional::empty, () -> {}, endpoint);
    }

    @Override
    public Viewer viewer(Token token) throws IOException {
        GitHubHttp.Response response =
                http.exchange(token, "GET", USER, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
        if (!response.ok()) {
            throw GitHubHttp.listFailure(response, USER);
        }
        JsonNode user = response.json();
        String login = Json.text(user, "login");
        if (login.isEmpty()) {
            throw new IOException("GitHub did not say who the token belongs to");
        }
        String name = Json.text(user, "name");
        return new Viewer(login, name.isEmpty() ? null : name);
    }
}
