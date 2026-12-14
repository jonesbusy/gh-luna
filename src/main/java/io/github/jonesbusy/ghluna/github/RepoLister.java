package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.kohsuke.github.GHMyself;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.HttpException;

/**
 * Lists the repositories the token can reach ({@code GET /user/repos}, default affiliations: owner, collaborator and
 * organisation member). Read-only.
 */
@Singleton
public class RepoLister {

    /** GitHub's maximum page size, so a long list costs as few calls as possible. */
    static final int PAGE_SIZE = 100;

    private final Supplier<Optional<Token>> tokens;
    private final String endpoint;

    @Inject
    public RepoLister(TokenSource tokens) {
        this(tokens::find, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    RepoLister(Supplier<Optional<Token>> tokens, String endpoint) {
        this.tokens = tokens;
        this.endpoint = endpoint;
    }

    /** Finds a token, then lists the repositories it can reach. Blocking: call it off the UI thread. */
    public RepoListing list() {
        return list(page -> {});
    }

    /**
     * As {@link #list()}, but reports the list after every page, so a long list can show while it loads. Each report
     * is a {@link RepoListing.Partial}; the return value is the final {@link RepoListing.Listed}.
     */
    public RepoListing list(Consumer<RepoListing.Partial> progress) {
        Optional<Token> token = tokens.get();
        if (token.isEmpty()) {
            return new RepoListing.NoToken();
        }
        try {
            GitHub github = GitHubConnection.open(endpoint, token.get());
            GHMyself myself = github.getMyself();
            String login = myself.getLogin();
            String source = token.get().source();
            List<RepoRef> repos = new ArrayList<>();
            for (GHRepository repository : myself.listRepositories(PAGE_SIZE)) {
                repos.add(toRef(repository));
                if (repos.size() % PAGE_SIZE == 0) {
                    progress.accept(new RepoListing.Partial(login, source, List.copyOf(repos)));
                }
            }
            return new RepoListing.Listed(login, source, List.copyOf(repos));
        } catch (HttpException e) {
            return failed(e, token.get());
        } catch (IOException e) {
            return new RepoListing.Failed(describe(e, token.get()));
        } catch (RuntimeException e) {
            // Page iteration wraps the HTTP error, so look for it in the causes to keep the status code
            Optional<HttpException> http = causeOf(e, HttpException.class);
            return http.isPresent()
                    ? failed(http.get(), token.get())
                    : new RepoListing.Failed(describe(e, token.get()));
        }
    }

    private static RepoListing failed(HttpException e, Token token) {
        IOException failure = GitHubConnection.failure(e, token);
        if (failure instanceof ViewerClient.RejectedTokenException) {
            return new RepoListing.Rejected(token.source());
        }
        return new RepoListing.Failed(describe(failure, token));
    }

    private static <T extends Throwable> Optional<T> causeOf(Throwable e, Class<T> type) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return Optional.of(type.cast(cause));
            }
        }
        return Optional.empty();
    }

    private static RepoRef toRef(GHRepository repository) {
        return new RepoRef(repository.getOwnerName(), repository.getName());
    }

    private static String describe(Exception e, Token token) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            message = e.getClass().getSimpleName();
        }
        // Defensive: never surface the secret, even if a library put it in a message
        return message.replace(token.value(), "***").lines().findFirst().orElse(message);
    }
}
