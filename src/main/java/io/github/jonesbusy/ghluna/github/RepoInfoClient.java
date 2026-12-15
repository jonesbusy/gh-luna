package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.kohsuke.github.GHFileNotFoundException;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.HttpException;

/** Repository facts, forks, and fork sync: the write here needs a token that can write the fork's contents. */
@Singleton
public class RepoInfoClient {

    /** GitHub merges before it answers a fork sync. */
    private static final Duration SYNC_TIMEOUT = Duration.ofSeconds(60);

    private final Supplier<Optional<Token>> tokens;
    private final String endpoint;
    private final GitHubHttp http;

    @Inject
    public RepoInfoClient(TokenSource tokens) {
        this(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    RepoInfoClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this(tokens, () -> {}, endpoint);
    }

    private RepoInfoClient(Supplier<Optional<Token>> tokens, Runnable rejected, String endpoint) {
        this.tokens = tokens;
        this.endpoint = endpoint;
        this.http = new GitHubHttp(tokens, rejected, endpoint);
    }

    /** Blocking: call it off the UI thread. */
    public RepoInfo details(RepoRef repo) {
        Optional<Token> token = tokens.get();
        if (token.isEmpty()) {
            return new RepoInfo.Unavailable("Sign in to see whether this is a fork");
        }
        Token value = token.get();
        try {
            GitHub github = GitHubConnection.open(endpoint, value);
            GHRepository found = github.getRepository(repo.fullName());
            Optional<RepoRef> parent = Optional.empty();
            if (found.isFork() && found.getParent() != null) {
                parent = Optional.of(RepoRef.parse(found.getParent().getFullName())
                        .orElseThrow(() -> new IllegalStateException("GitHub returned an unexpected parent name")));
            }
            Optional<RepoRef> source = Optional.empty();
            if (found.isFork() && found.getSource() != null) {
                source = RepoRef.parse(found.getSource().getFullName());
            }
            return new RepoInfo.Details(
                    repo, found.isFork(), parent, found.getDefaultBranch(), source, found.isArchived());
        } catch (HttpException e) {
            return unavailable(GitHubConnection.failure(e, value), value);
        } catch (IOException e) {
            return unavailable(e, value);
        } catch (RuntimeException e) {
            return unavailable(e, value);
        }
    }

    /** At most this many forks are read from the list: a popular repository has thousands. */
    static final int FORK_LIMIT = 300;

    /**
     * Forks of {@code repo}, read-only: the user's fork under {@code login} first, then the first {@link #FORK_LIMIT}
     * forks GitHub lists. Blocking: call it off the UI thread.
     */
    public RepoForks forks(RepoRef repo, Optional<String> login) {
        Optional<Token> token = tokens.get();
        if (token.isEmpty()) {
            return RepoForks.failed("Sign in to look for forks");
        }
        Token value = token.get();
        try {
            GitHub github = GitHubConnection.open(endpoint, value);
            Set<RepoRef> found = new LinkedHashSet<>();
            if (login.isPresent()) {
                ownFork(github, repo, new RepoRef(login.get(), repo.name())).ifPresent(found::add);
            }
            int read = 0;
            for (GHRepository fork :
                    github.getRepository(repo.fullName()).listForks().withPageSize(100)) {
                RepoRef.parse(fork.getFullName()).ifPresent(found::add);
                if (++read >= FORK_LIMIT) {
                    break;
                }
            }
            return RepoForks.of(List.copyOf(found));
        } catch (HttpException e) {
            return RepoForks.failed(reason(GitHubConnection.failure(e, value), value));
        } catch (IOException | RuntimeException e) {
            return RepoForks.failed(reason(e, value));
        }
    }

    /** The repository with the same name under the user, when it is a fork of {@code repo}. */
    private static Optional<RepoRef> ownFork(GitHub github, RepoRef repo, RepoRef candidate) throws IOException {
        if (candidate.equals(repo)) {
            return Optional.empty();
        }
        try {
            GHRepository found = github.getRepository(candidate.fullName());
            if (!found.isFork()) {
                return Optional.empty();
            }
            boolean parent = found.getParent() != null
                    && repo.fullName().equalsIgnoreCase(found.getParent().getFullName());
            boolean source = found.getSource() != null
                    && repo.fullName().equalsIgnoreCase(found.getSource().getFullName());
            return parent || source ? RepoRef.parse(found.getFullName()) : Optional.empty();
        } catch (GHFileNotFoundException e) {
            return Optional.empty();
        }
    }

    /** Returns GitHub's message on success. Throws with a readable reason otherwise. */
    public String syncFork(RepoRef fork, String branch) throws IOException {
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        body.put("branch", branch);
        GitHubHttp.Response response = http.exchange(
                http.token(),
                "POST",
                "/repos/" + fork.fullName() + "/merge-upstream",
                Optional.of(body),
                Map.of(),
                SYNC_TIMEOUT);
        String message = response.message();
        return switch (response.status()) {
            case 200 -> message.isEmpty() ? "Fork synced." : message;
            case 403 -> throw new IOException("GitHub refused the sync: the token cannot write to " + fork.fullName());
            case 404 -> throw new IOException("GitHub cannot find " + fork.fullName() + " or the branch " + branch);
            case 409 -> throw new IOException("Sync conflicts with the upstream: resolve it on GitHub or locally");
            default -> throw new IOException(message.isEmpty() ? "GitHub answered HTTP " + response.status() : message);
        };
    }

    private static RepoInfo unavailable(Exception e, Token token) {
        return new RepoInfo.Unavailable(reason(e, token));
    }

    private static String reason(Exception e, Token token) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return message.replace(token.value(), "***").lines().findFirst().orElse(message);
    }
}
