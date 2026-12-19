package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.GitHubAbuseLimitHandler;
import org.kohsuke.github.GitHubBuilder;
import org.kohsuke.github.GitHubRateLimitHandler;
import org.kohsuke.github.HttpException;
import org.kohsuke.github.authorization.AuthorizationProvider;

/** Shared setup for the read-only GitHub calls: one client builder, one mapping of HTTP errors. */
final class GitHubConnection {

    private GitHubConnection() {}

    static GitHub open(String endpoint, Token token) throws IOException {
        return new GitHubBuilder()
                .withEndpoint(endpoint)
                // Not withOAuthToken: the library then asks GitHub for the user's login before every first call
                .withAuthorizationProvider((AuthorizationProvider) () -> "token " + token.value())
                // Never block the UI for minutes: report limits as errors instead of waiting
                .withRateLimitHandler(GitHubRateLimitHandler.FAIL)
                .withAbuseLimitHandler(GitHubAbuseLimitHandler.FAIL)
                .build();
    }

    /** 401 becomes a {@link ViewerClient.RejectedTokenException}; other HTTP errors become an {@link IOException}. */
    static IOException failure(HttpException e, Token token) {
        if (e.getResponseCode() == 401) {
            return new ViewerClient.RejectedTokenException("GitHub rejected the token from " + token.source(), e);
        }
        return new IOException("GitHub answered HTTP " + e.getResponseCode() + " for " + stripQuery(e.getUrl()), e);
    }

    private static String stripQuery(String url) {
        if (url == null) {
            return "the request";
        }
        int query = url.indexOf('?');
        return query < 0 ? url : url.substring(0, query);
    }
}
