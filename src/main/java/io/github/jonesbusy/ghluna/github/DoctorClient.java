package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.Quota;
import io.github.jonesbusy.ghluna.agent.TerminalBackend;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.process.Executables;
import io.github.jonesbusy.ghluna.process.Processes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;
import org.eclipse.microprofile.config.ConfigProvider;

/**
 * Reads what the doctor popup shows. Read-only: {@code GET /user} for the account and the token's scopes, {@code GET
 * /rate_limit}, which does not count against a limit, {@code --version} of the local tools, and the quotas the agents say.
 */
@Singleton
public class DoctorClient {

    /** The variables gh-luna reads besides the token, whose value is never shown. */
    static final List<String> VARIABLES =
            List.of("GH_LUNA_THEME", "TERM", "COLORTERM", "NO_COLOR", "VISUAL", "EDITOR", "XDG_CACHE_HOME");

    private static final Duration TOOL_TIMEOUT = Duration.ofSeconds(5);

    /** Runs {@code <tool> --version} and gives its output, or empty when it fails. */
    @FunctionalInterface
    interface VersionRunner {
        Optional<String> run(Path tool);
    }

    private final Supplier<Optional<Token>> tokens;
    private final GitHubHttp http;
    private final Function<String, String> environment;
    private final VersionRunner versions;
    private final Supplier<String> version;
    private final Function<Boolean, Diagnosis.Agents> agents;

    @Inject
    public DoctorClient(TokenSource tokens, Agents agents) {
        this(
                tokens::find,
                tokens::forget,
                GitHubViewerClient.DEFAULT_ENDPOINT,
                System::getenv,
                DoctorClient::runVersion,
                () -> ConfigProvider.getConfig()
                        .getOptionalValue("quarkus.application.version", String.class)
                        .orElse("unknown"),
                fresh -> agents(agents, fresh));
    }

    DoctorClient(
            Supplier<Optional<Token>> tokens,
            Runnable rejected,
            String endpoint,
            Function<String, String> environment,
            VersionRunner versions,
            Supplier<String> version,
            Function<Boolean, Diagnosis.Agents> agents) {
        this.tokens = tokens;
        this.http = new GitHubHttp(tokens, rejected, endpoint);
        this.environment = environment;
        this.versions = versions;
        this.version = version;
        this.agents = agents;
    }

    /**
     * Blocking. Never throws: what could not be read is said in the diagnosis.
     *
     * @param fresh whether to ask the agents for their quotas again even when they were a moment ago
     */
    public Diagnosis diagnose(boolean fresh) {
        Optional<Token> token = tokens.get();
        Diagnosis.Account account = token.map(this::account).orElseGet(Diagnosis.Account.NoToken::new);
        List<Diagnosis.RateLimit> limits = List.of();
        Optional<String> limitsProblem = Optional.empty();
        if (account instanceof Diagnosis.Account.SignedIn) {
            try {
                limits = limits(token.get());
            } catch (IOException | RuntimeException failure) {
                limitsProblem = Optional.of(safe(failure, token.get()));
            }
        }
        return new Diagnosis(account, limits, limitsProblem, tools(), agents.apply(fresh), environment());
    }

    private Diagnosis.Account account(Token token) {
        Diagnosis.TokenKind kind = Diagnosis.TokenKind.of(token.value());
        try {
            GitHubHttp.Response answer =
                    http.exchange(token, "GET", "/user", Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
            if (!answer.ok()) {
                return new Diagnosis.Account.Failed(
                        token.source(), kind, safe(GitHubHttp.failure(answer, "/user"), token));
            }
            String login = Json.text(answer.json(), "login");
            return new Diagnosis.Account.SignedIn(
                    token.source(), kind, login, answer.scopes().map(DoctorClient::scopes));
        } catch (ViewerClient.RejectedTokenException rejected) {
            return new Diagnosis.Account.Rejected(token.source(), kind);
        } catch (IOException | RuntimeException failure) {
            return new Diagnosis.Account.Failed(token.source(), kind, safe(failure, token));
        }
    }

    /** {@code X-OAuth-Scopes}: the scopes, separated by commas. */
    static List<String> scopes(String header) {
        return Arrays.stream(header.split(","))
                .map(String::strip)
                .filter(scope -> !scope.isEmpty())
                .toList();
    }

    private List<Diagnosis.RateLimit> limits(Token token) throws IOException {
        GitHubHttp.Response answer =
                http.exchange(token, "GET", "/rate_limit", Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
        if (!answer.ok()) {
            throw GitHubHttp.failure(answer, "/rate_limit");
        }
        JsonNode resources = answer.json().path("resources");
        List<Diagnosis.RateLimit> limits = new ArrayList<>();
        for (String name : List.of("core", "search", "code_search", "graphql")) {
            JsonNode limit = resources.path(name);
            if (limit.isObject()) {
                limits.add(new Diagnosis.RateLimit(
                        name,
                        limit.path("remaining").asInt(),
                        limit.path("limit").asInt(),
                        Instant.ofEpochSecond(limit.path("reset").asLong())));
            }
        }
        return limits;
    }

    private List<Diagnosis.Tool> tools() {
        return List.of(
                tool("git", "clones, branches, commits and pushes"),
                tool("gh", "the token, when GH_TOKEN is not set"),
                tool("herdr", "interactive agent tabs"));
    }

    /** Side by side: an agent takes up to a second to say its version, and more for its quota. */
    static Diagnosis.Agents agents(Agents agents, boolean fresh) {
        List<CompletableFuture<Diagnosis.Agent>> known = Arrays.stream(AgentKind.values())
                .map(kind -> agent(agents, kind, fresh))
                .toList();
        return new Diagnosis.Agents(
                agents.backend().map(TerminalBackend::title),
                known.stream().map(CompletableFuture::join).toList());
    }

    private static CompletableFuture<Diagnosis.Agent> agent(Agents agents, AgentKind kind, boolean fresh) {
        Optional<Path> found = agents.find(kind);
        CompletableFuture<Optional<Quota>> quota = CompletableFuture.supplyAsync(
                () -> found.map(_ -> agents.quota(kind, Optional.empty(), fresh)), Thread::startVirtualThread);
        return CompletableFuture.supplyAsync(() -> agents.version(kind), Thread::startVirtualThread)
                .thenApply(version -> new Diagnosis.Tool(
                        kind.title(),
                        found.map(Path::toString),
                        version,
                        Executables.windows()
                                ? "no " + kind.program() + ".exe on the PATH; a .cmd does not count"
                                : ""))
                .thenCombine(quota, Diagnosis.Agent::new);
    }

    private Diagnosis.Tool tool(String name, String usedFor) {
        Optional<Path> path = onPath(name, environment.apply("PATH"), Executables.windows());
        Optional<String> found = path.flatMap(versions::run)
                .flatMap(output -> output.lines()
                        .map(String::strip)
                        .filter(line -> !line.isEmpty())
                        .findFirst());
        return new Diagnosis.Tool(name, path.map(Path::toString), found, usedFor);
    }

    /** The program gh-luna runs for {@code name}: relative folders of {@code path} are skipped, as when it runs. */
    static Optional<Path> onPath(String name, String path, boolean windows) {
        return Executables.onPath(name, path, windows);
    }

    private Diagnosis.Environment environment() {
        String system = System.getProperty("os.name", "unknown") + " "
                + System.getProperty("os.version", "") + " ("
                + System.getProperty("os.arch", "") + ")";
        List<Diagnosis.Variable> variables = VARIABLES.stream()
                .map(name -> new Diagnosis.Variable(
                        name, Optional.ofNullable(environment.apply(name)).filter(value -> !value.isBlank())))
                .toList();
        return new Diagnosis.Environment(version.get(), system.strip(), variables);
    }

    private static Optional<String> runVersion(Path tool) {
        try {
            Processes.Result result = Processes.run(
                    List.of(tool.toString(), "--version"), Optional.empty(), Map.of(), true, TOOL_TIMEOUT);
            return result.ok() ? Optional.of(result.output()) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** The first line of the failure, with the token masked should a library have put it there. */
    private static String safe(Exception failure, Token token) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) {
            message = failure.getClass().getSimpleName();
        }
        String masked = message.replace(token.value(), "***");
        return masked.lines().findFirst().orElse(masked);
    }
}
