package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.kohsuke.github.GHFileNotFoundException;
import org.kohsuke.github.GHMyself;
import org.kohsuke.github.GHOrganization;
import org.kohsuke.github.GHPerson;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GitHub;
import org.kohsuke.github.HttpException;
import org.kohsuke.github.PagedIterable;

/**
 * Lists repositories for one scope (the signed-in user, one organisation or user, or everything) and the
 * organisations the user belongs to. Read-only: GET calls only.
 */
@Singleton
public class RepoLister {

    /** GitHub's maximum page size, so a long list costs as few calls as possible. */
    static final int PAGE_SIZE = 100;

    private final Supplier<Optional<Token>> tokens;
    private final Runnable rejected;
    private final String endpoint;

    @Inject
    public RepoLister(TokenSource tokens) {
        this(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    RepoLister(Supplier<Optional<Token>> tokens, String endpoint) {
        this(tokens, () -> {}, endpoint);
    }

    /** {@code rejected} runs when GitHub refuses the token, so the next call looks for a fresh one. */
    RepoLister(Supplier<Optional<Token>> tokens, Runnable rejected, String endpoint) {
        this.tokens = tokens;
        this.rejected = rejected;
        this.endpoint = endpoint;
    }

    /** Lists the repositories of one scope. Blocking: call it off the UI thread. */
    public RepoListing list(RepoScope scope) {
        return list(scope, page -> {});
    }

    /**
     * As {@link #list(RepoScope)}, but reports the list after every page, so a long list can show while it loads.
     * Each report is a {@link RepoListing.Partial}; the return value is the final {@link RepoListing.Listed}.
     */
    public RepoListing list(RepoScope scope, Consumer<RepoListing.Partial> progress) {
        if (scope instanceof RepoScope.Local) {
            return new RepoListing.Skipped();
        }
        Optional<Token> token = tokens.get();
        if (token.isEmpty()) {
            return new RepoListing.NoToken();
        }
        Token value = token.get();
        try {
            GitHub github = GitHubConnection.open(endpoint, value);
            GHMyself myself = github.getMyself();
            String login = myself.getLogin();
            PagedIterable<GHRepository> source;
            switch (scope) {
                case RepoScope.Local ignored -> throw new IllegalStateException("A local scope is never listed");
                case RepoScope.Personal ignored ->
                    source = myself.listRepositories(PAGE_SIZE, GHMyself.RepositoryListFilter.OWNER);
                case RepoScope.Everything ignored -> source = myself.listRepositories(PAGE_SIZE);
                case RepoScope.Owner owner -> {
                    Optional<GHPerson> person = resolveOwner(github, owner.login());
                    if (person.isEmpty()) {
                        return new RepoListing.Failed("No organisation or user named " + owner.login());
                    }
                    source = person.get().listRepositories(PAGE_SIZE);
                }
            }
            List<RepoRef> repos = new ArrayList<>();
            Map<RepoRef, RepoFlags> flags = new HashMap<>();
            Map<RepoRef, Instant> pushed = new HashMap<>();
            for (GHRepository repository : source) {
                RepoRef ref = toRef(repository);
                repos.add(ref);
                RepoFlags found = new RepoFlags(repository.isFork(), repository.isArchived(), repository.isPrivate());
                if (found.any()) {
                    flags.put(ref, found);
                }
                Optional.ofNullable(repository.getPushedAt()).ifPresent(at -> pushed.put(ref, at));
                if (repos.size() % PAGE_SIZE == 0) {
                    progress.accept(new RepoListing.Partial(login, value.source(), List.copyOf(repos), flags, pushed));
                }
            }
            return new RepoListing.Listed(login, value.source(), List.copyOf(repos), flags, pushed);
        } catch (HttpException e) {
            return failed(e, value);
        } catch (IOException e) {
            return new RepoListing.Failed(describe(e, value));
        } catch (RuntimeException e) {
            // Page iteration wraps the HTTP error, so look for it in the causes to keep the status code
            Optional<HttpException> http = causeOf(e, HttpException.class);
            return http.isPresent() ? failed(http.get(), value) : new RepoListing.Failed(describe(e, value));
        }
    }

    /** The organisations the signed-in user belongs to, for the scope dialog. */
    public RepoListing owners() {
        Optional<Token> token = tokens.get();
        if (token.isEmpty()) {
            return new RepoListing.NoToken();
        }
        Token value = token.get();
        try {
            GitHub github = GitHubConnection.open(endpoint, value);
            GHMyself myself = github.getMyself();
            List<String> organisations = myself.getAllOrganizations().stream()
                    .map(GHOrganization::getLogin)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
            return new RepoListing.Owners(myself.getLogin(), value.source(), organisations);
        } catch (HttpException e) {
            return failed(e, value);
        } catch (IOException e) {
            return new RepoListing.Failed(describe(e, value));
        } catch (RuntimeException e) {
            Optional<HttpException> http = causeOf(e, HttpException.class);
            return http.isPresent() ? failed(http.get(), value) : new RepoListing.Failed(describe(e, value));
        }
    }

    /** An organisation when the login is one, otherwise a user. Empty when neither exists or is visible. */
    private static Optional<GHPerson> resolveOwner(GitHub github, String login) throws IOException {
        try {
            return Optional.of(github.getOrganization(login));
        } catch (GHFileNotFoundException notAnOrganisation) {
            try {
                return Optional.of(github.getUser(login));
            } catch (GHFileNotFoundException notAUser) {
                return Optional.empty();
            }
        }
    }

    private RepoListing failed(HttpException e, Token token) {
        IOException failure = GitHubConnection.failure(e, token);
        if (failure instanceof ViewerClient.RejectedTokenException) {
            rejected.run();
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
