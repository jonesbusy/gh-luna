package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.kohsuke.github.GHFileNotFoundException;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.HttpException;

/** Repository facts, forks, and fork sync: the write here needs a token that can write the fork's contents. */
@Singleton
public class RepoInfoClient {

    private static final Pattern MESSAGE = Pattern.compile("\"message\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    private final Supplier<Optional<Token>> tokens;
    private final String endpoint;
    private final HttpClient http;

    @Inject
    public RepoInfoClient(TokenSource tokens) {
        this(tokens::find, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    RepoInfoClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.tokens = tokens;
        this.endpoint = endpoint;
        this.http =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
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
        Token token = tokens.get().orElseThrow(() -> new IOException("Sign in to sync the fork"));
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(endpoint + "/repos/" + fork.fullName() + "/merge-upstream"))
                .timeout(Duration.ofSeconds(60))
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + token.value())
                .header("X-GitHub-Api-Version", "2022-11-28")
                .POST(HttpRequest.BodyPublishers.ofString("{\"branch\":\"" + json(branch) + "\"}"))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Fork sync was interrupted", e);
        }
        String message = message(response.body());
        return switch (response.statusCode()) {
            case 200 -> message.isEmpty() ? "Fork synced." : message;
            case 401 -> throw new IOException("GitHub rejected the token from " + token.source());
            case 403 -> throw new IOException("GitHub refused the sync: the token cannot write to " + fork.fullName());
            case 404 -> throw new IOException("GitHub cannot find " + fork.fullName() + " or the branch " + branch);
            case 409 -> throw new IOException("Sync conflicts with the upstream: resolve it on GitHub or locally");
            default ->
                throw new IOException(message.isEmpty() ? "GitHub answered HTTP " + response.statusCode() : message);
        };
    }

    private static RepoInfo unavailable(Exception e, Token token) {
        return new RepoInfo.Unavailable(reason(e, token));
    }

    private static String reason(Exception e, Token token) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return message.replace(token.value(), "***").lines().findFirst().orElse(message);
    }

    private static String message(String body) {
        Matcher matcher = MESSAGE.matcher(body);
        return matcher.find() ? matcher.group(1).replace("\\\"", "\"") : "";
    }

    private static String json(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
