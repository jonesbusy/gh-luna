package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.auth.Token;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import org.kohsuke.github.GHMyself;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.HttpException;

/** {@link ViewerClient} backed by the Quarkiverse GitHub client ({@code GET /user}). */
@Singleton
public class GitHubViewerClient implements ViewerClient {

    static final String DEFAULT_ENDPOINT = "https://api.github.com";

    private final String endpoint;

    @Inject
    public GitHubViewerClient() {
        this(DEFAULT_ENDPOINT);
    }

    GitHubViewerClient(String endpoint) {
        this.endpoint = endpoint;
    }

    @Override
    public Viewer viewer(Token token) throws IOException {
        try {
            GitHub github = GitHubConnection.open(endpoint, token);
            GHMyself myself = github.getMyself();
            return new Viewer(myself.getLogin(), myself.getName());
        } catch (HttpException e) {
            throw GitHubConnection.failure(e, token);
        }
    }
}
