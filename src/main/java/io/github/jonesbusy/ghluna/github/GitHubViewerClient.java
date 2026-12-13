package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.auth.Token;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import org.kohsuke.github.GHMyself;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.GitHubAbuseLimitHandler;
import org.kohsuke.github.GitHubBuilder;
import org.kohsuke.github.GitHubRateLimitHandler;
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
            GitHub github = new GitHubBuilder()
                    .withEndpoint(endpoint)
                    .withOAuthToken(token.value())
                    // Never block the UI for minutes: report limits as errors instead of waiting
                    .withRateLimitHandler(GitHubRateLimitHandler.FAIL)
                    .withAbuseLimitHandler(GitHubAbuseLimitHandler.FAIL)
                    .build();
            GHMyself myself = github.getMyself();
            return new Viewer(myself.getLogin(), myself.getName());
        } catch (HttpException e) {
            if (e.getResponseCode() == 401) {
                throw new RejectedTokenException("GitHub rejected the token from " + token.source(), e);
            }
            throw new IOException("GitHub answered HTTP " + e.getResponseCode() + " for " + stripQuery(e.getUrl()), e);
        }
    }

    private static String stripQuery(String url) {
        if (url == null) {
            return "the request";
        }
        int query = url.indexOf('?');
        return query < 0 ? url : url.substring(0, query);
    }
}
