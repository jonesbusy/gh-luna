package io.github.jonesbusy.ghluna.auth;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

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

    private final Function<String, String> environment;
    private final CommandRunner runner;

    @Inject
    public TokenSource() {
        this(System::getenv, TokenSource::runProcess);
    }

    TokenSource(Function<String, String> environment, CommandRunner runner) {
        this.environment = environment;
        this.runner = runner;
    }

    public Optional<Token> find() {
        String fromEnv = environment.apply(ENV_VARIABLE);
        if (fromEnv != null && !fromEnv.isBlank()) {
            return Optional.of(new Token(fromEnv.strip(), ENV_VARIABLE));
        }
        return runner.run(List.of("gh", "auth", "token"))
                .map(String::strip)
                .filter(value -> !value.isEmpty() && !value.contains("\n"))
                .map(value -> new Token(value, GH_SOURCE));
    }

    private static Optional<String> runProcess(List<String> command) {
        Process process;
        try {
            process = new ProcessBuilder(command)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .redirectInput(ProcessBuilder.Redirect.from(nullDevice()))
                    .start();
        } catch (IOException e) {
            // gh is not installed or not on the PATH
            return Optional.empty();
        }
        try (InputStream out = process.getInputStream()) {
            byte[] bytes = out.readNBytes(64 * 1024);
            if (!process.waitFor(GH_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return Optional.empty();
            }
            return process.exitValue() == 0 ? Optional.of(new String(bytes, StandardCharsets.UTF_8)) : Optional.empty();
        } catch (IOException e) {
            process.destroyForcibly();
            return Optional.empty();
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private static java.io.File nullDevice() {
        return new java.io.File(System.getProperty("os.name", "").startsWith("Windows") ? "NUL" : "/dev/null");
    }
}
