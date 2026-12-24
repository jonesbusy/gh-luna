package io.github.jonesbusy.ghluna.auth;

import io.github.jonesbusy.ghluna.process.Processes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Finds a GitHub token without storing one.
 *
 * <p>Order: the {@code GH_TOKEN} environment variable (scripting fallback, same name as the {@code gh} CLI), then
 * {@code gh auth token}. The device-flow login of the gh-luna GitHub App comes in a later phase.
 */
@Singleton
public class TokenSource {

    static final String ENV_VARIABLE = "GH_TOKEN";
    static final String GH_SOURCE = "gh auth token";
    private static final Duration GH_TIMEOUT = Duration.ofSeconds(10);

    /** Runs a command and returns its standard output, or empty when it fails. */
    @FunctionalInterface
    interface CommandRunner {
        Optional<String> run(List<String> command);
    }

    /**
     * How long the token {@code gh} gave is reused. Every GitHub call asks for a token: without this, each one would
     * start {@code gh} again. Short enough that {@code gh auth switch} is picked up soon.
     */
    static final Duration GH_REUSE = Duration.ofMinutes(5);

    private final Function<String, String> environment;
    private final CommandRunner runner;
    private final LongSupplier nanoTime;

    private Optional<Token> fromGh = Optional.empty();
    private long fromGhAt;

    @Inject
    public TokenSource() {
        this(System::getenv, TokenSource::runProcess, System::nanoTime);
    }

    TokenSource(Function<String, String> environment, CommandRunner runner) {
        this(environment, runner, System::nanoTime);
    }

    TokenSource(Function<String, String> environment, CommandRunner runner, LongSupplier nanoTime) {
        this.environment = environment;
        this.runner = runner;
        this.nanoTime = nanoTime;
    }

    /** Worker threads ask at the same time: one {@code gh} answers them all. A missing token is never reused. */
    public synchronized Optional<Token> find() {
        String fromEnv = environment.apply(ENV_VARIABLE);
        if (fromEnv != null && !fromEnv.isBlank()) {
            return Optional.of(new Token(fromEnv.strip(), ENV_VARIABLE));
        }
        long now = nanoTime.getAsLong();
        if (fromGh.isPresent() && now - fromGhAt < GH_REUSE.toNanos()) {
            return fromGh;
        }
        fromGh = runner.run(List.of("gh", "auth", "token", "--hostname", "github.com"))
                .map(String::strip)
                .filter(value -> !value.isEmpty() && !value.contains("\n"))
                .map(value -> new Token(value, GH_SOURCE));
        fromGhAt = now;
        return fromGh;
    }

    /** Drops the reused token, after GitHub rejected it: the next call asks {@code gh} again. */
    public synchronized void forget() {
        fromGh = Optional.empty();
    }

    private static Optional<String> runProcess(List<String> command) {
        try {
            Processes.Result result = Processes.run(command, Optional.empty(), Map.of(), false, GH_TIMEOUT);
            return result.ok() ? Optional.of(result.output()) : Optional.empty();
        } catch (IOException e) {
            // gh is not installed, not on the PATH, or did not answer in time
            return Optional.empty();
        }
    }
}
